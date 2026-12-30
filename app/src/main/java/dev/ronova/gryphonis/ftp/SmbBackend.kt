/*
 * Copyright (c) 2026 Ronova
 * SmbBackend.kt is part of Gryphonis.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package dev.ronova.gryphonis.ftp

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File as SmbFile
import java.io.IOException
import java.io.InputStream
import java.util.EnumSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * SMB 2/3: общие папки Windows, Samba, NAS (Synology, Keenetic, роутеры с USB).
 * Пути вида «/Общая_папка/подпапка/файл»: первый сегмент — имя общей папки (share).
 * Список общих папок сервер по SMB2 сам не отдаёт, поэтому в корне «/» показываются те,
 * что указаны в профиле или уже открывались.
 *
 * Пользователь: «имя», «ДОМЕН\имя» или пусто (гостевой доступ).
 */
class SmbBackend(
    private val host: String,
    private val port: Int,
    rawUser: String,
    private val pass: String,
    startPath: String,
) : RemoteBackend {

    private val domain: String?
    private val user: String

    init {
        val u = rawUser.trim()
        val i = u.indexOf('\\')
        if (i > 0) {
            domain = u.substring(0, i)
            user = u.substring(i + 1)
        } else {
            domain = null
            user = u
        }
    }

    /** Известные общие папки (для корня «/»), в порядке появления. */
    private val knownShares = LinkedHashSet<String>()

    init {
        split(startPath)?.first?.let { knownShares.add(it) }
    }

    private val lock = Any()
    private var client: SMBClient? = null
    private var connection: Connection? = null
    private var session: Session? = null
    private val shares = ConcurrentHashMap<String, DiskShare>()

    private fun config(): SmbConfig = SmbConfig.builder()
        .withTimeout(30, TimeUnit.SECONDS)
        .withSoTimeout(30, TimeUnit.SECONDS)
        .withSecurityProvider(BCSecurityProvider())
        .build()

    override fun connect() {
        synchronized(lock) {
            closeLocked()
            val c = SMBClient(config())
            try {
                val conn = c.connect(host, port)
                val auth = if (user.isEmpty()) {
                    AuthenticationContext.guest()
                } else {
                    AuthenticationContext(user, pass.toCharArray(), domain)
                }
                val s = conn.authenticate(auth)
                client = c
                connection = conn
                session = s
            } catch (e: Exception) {
                try {
                    c.close()
                } catch (_: Exception) {
                }
                throw e
            }
            // проверяем сразу: открывается ли общая папка из профиля
            knownShares.firstOrNull()?.let { shareLocked(it) }
        }
    }

    override fun ensureConnected() {
        synchronized(lock) {
            val alive = connection?.isConnected == true && session != null
            if (!alive) connect()
        }
    }

    override fun home(): String = knownShares.firstOrNull()?.let { "/$it" } ?: "/"

    /** «/share/a/b» → («share», «a\b»); корень «/» → null. */
    private fun split(path: String): Pair<String, String>? {
        val parts = path.trim().trim('/').split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        return parts.first() to parts.drop(1).joinToString("\\")
    }

    private fun shareLocked(name: String): DiskShare {
        shares[name]?.let { if (it.isConnected) return it }
        val s = session ?: throw IOException("Not connected")
        val share = s.connectShare(name) as? DiskShare
            ?: throw IOException("\\\\$host\\$name is not a folder share")
        shares[name] = share
        knownShares.add(name)
        return share
    }

    private fun target(path: String): Pair<DiskShare, String> {
        val (shareName, rel) = split(path) ?: throw IOException("Choose a shared folder")
        return synchronized(lock) { shareLocked(shareName) } to rel
    }

    override fun list(path: String): List<RemoteItem> {
        val parts = split(path)
        if (parts == null) {
            return synchronized(lock) { knownShares.toList() }.map { RemoteItem(it, "/$it", true, 0L, 0L) }
        }
        val (share, rel) = target(path)
        val base = if (path.endsWith("/")) path.trimEnd('/') else path
        return share.list(rel)
            .filter { it.fileName != "." && it.fileName != ".." }
            .map { info ->
                val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                RemoteItem(
                    name = info.fileName,
                    path = joinRemote(base.ifEmpty { "/" }, info.fileName),
                    isDir = isDir,
                    size = if (isDir) 0L else info.endOfFile,
                    modified = info.lastWriteTime.toEpochMillis(),
                )
            }
    }

    override fun mkdir(path: String) {
        val (share, rel) = target(path)
        if (rel.isEmpty()) throw IOException("Cannot create a share")
        share.mkdir(rel)
    }

    override fun rename(from: String, to: String) {
        val (share, rel) = target(from)
        val (toShare, toRel) = split(to) ?: throw IOException("Bad target")
        if (toShare != split(from)?.first) throw IOException("Cannot move between shares")
        if (rel.isEmpty() || toRel.isEmpty()) throw IOException("Cannot rename a share")
        share.open(
            rel,
            EnumSet.of(AccessMask.DELETE, AccessMask.GENERIC_READ),
            EnumSet.noneOf(FileAttributes::class.java),
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            EnumSet.noneOf(SMB2CreateOptions::class.java),
        ).use { it.rename(toRel) }
    }

    override fun deleteFile(path: String) {
        val (share, rel) = target(path)
        share.rm(rel)
    }

    override fun deleteDir(path: String) {
        val (share, rel) = target(path)
        if (rel.isEmpty()) throw IOException("Cannot delete a share")
        share.rmdir(rel, true)
    }

    override fun openRead(path: String, offset: Long): InputStream {
        val (share, rel) = target(path)
        val f = share.openFile(
            rel,
            EnumSet.of(AccessMask.GENERIC_READ),
            EnumSet.noneOf(FileAttributes::class.java),
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            EnumSet.noneOf(SMB2CreateOptions::class.java),
        )
        return SmbReadStream(f, offset)
    }

    override fun write(path: String, input: InputStream, size: Long) {
        val (share, rel) = target(path)
        if (rel.isEmpty()) throw IOException("Choose a folder inside the share")
        share.openFile(
            rel,
            EnumSet.of(AccessMask.GENERIC_WRITE),
            EnumSet.noneOf(FileAttributes::class.java),
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OVERWRITE_IF,
            EnumSet.noneOf(SMB2CreateOptions::class.java),
        ).use { f ->
            f.outputStream.use { out ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                }
            }
        }
    }

    override fun close() {
        synchronized(lock) { closeLocked() }
    }

    private fun closeLocked() {
        for (s in shares.values) {
            try {
                s.close()
            } catch (_: Exception) {
            }
        }
        shares.clear()
        try {
            session?.close()
        } catch (_: Exception) {
        }
        try {
            connection?.close()
        } catch (_: Exception) {
        }
        try {
            client?.close()
        } catch (_: Exception) {
        }
        session = null
        connection = null
        client = null
    }
}

/** Чтение файла SMB с любого места (нужно для перемотки видео и докачки). */
private class SmbReadStream(private val file: SmbFile, start: Long) : InputStream() {
    private var pos = start
    private var closed = false

    override fun read(): Int {
        val one = ByteArray(1)
        val n = read(one, 0, 1)
        return if (n <= 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (closed) throw IOException("Stream closed")
        if (len == 0) return 0
        val n = file.read(b, pos, off, minOf(len, 1024 * 1024))
        if (n <= 0) return -1
        pos += n
        return n
    }

    override fun skip(n: Long): Long {
        if (n <= 0) return 0
        pos += n
        return n
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            file.close()
        } catch (_: Exception) {
        }
    }
}
