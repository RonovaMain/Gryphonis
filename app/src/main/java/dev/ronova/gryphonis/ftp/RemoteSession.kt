/*
 * Copyright (c) 2026 Ronova
 * RemoteSession.kt is part of Gryphonis.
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

import dev.ronova.gryphonis.data.FileOps
import dev.ronova.gryphonis.data.ProgressTracker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

data class RemoteItem(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
    val modified: Long,
)

fun joinRemote(dir: String, name: String): String = if (dir.endsWith("/")) dir + name else "$dir/$name"

fun parentRemote(path: String): String {
    val t = path.trimEnd('/')
    val i = t.lastIndexOf('/')
    return if (i <= 0) "/" else t.substring(0, i)
}

/** Одна активная FTP-сессия (клиент). Все методы блокирующие — вызывать из IO. */
object RemoteSession {
    private val lock = Any()
    private var client: FTPClient? = null
    private var host = ""
    private var port = 21
    private var user = ""
    private var pass = ""

    // SFTP и WebDAV идут через общий код; FTP остаётся на собственной реализации ниже
    private var backend: RemoteBackend? = null

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    @Volatile
    var cwd: String = "/"

    @Volatile
    var label: String = ""

    private class Creds(val host: String, val port: Int, val user: String, val pass: String)

    private fun open(): FTPClient = openWith(host, port, user, pass)

    private fun openWith(host: String, port: Int, user: String, pass: String): FTPClient {
        val c = FTPClient()
        c.connectTimeout = 15_000
        c.defaultTimeout = 30_000
        c.controlEncoding = "UTF-8"
        try {
            c.connect(host, port)
            if (!FTPReply.isPositiveCompletion(c.replyCode)) throw IOException(c.replyString.trim())
            if (!c.login(user, pass)) throw IOException("Login failed: " + c.replyString.trim())
            c.enterLocalPassiveMode()
            c.setFileType(FTP.BINARY_FILE_TYPE)
            c.bufferSize = 256 * 1024
            return c
        } catch (e: Exception) {
            try {
                c.disconnect()
            } catch (_: Exception) {
            }
            throw e
        }
    }

    private fun ensure(): FTPClient {
        val c = client
        if (c != null && c.isConnected) {
            try {
                if (c.sendNoOp()) return c
            } catch (_: Exception) {
            }
            try {
                c.disconnect()
            } catch (_: Exception) {
            }
        }
        if (host.isEmpty()) throw IOException("Not connected")
        val n = open()
        client = n
        return n
    }

    fun connect(h: String, p: Int, u: String, pw: String) = connect(RemoteProtocol.FTP, h, p, u, pw)

    fun connect(
        protocol: RemoteProtocol,
        h: String,
        p: Int,
        u: String,
        pw: String,
        keyPath: String = "",
        hostKeys: HostKeyStore? = null,
        startPath: String = "/",
    ) {
        synchronized(lock) {
            disconnectLocked()
            if (protocol == RemoteProtocol.FTP) {
                host = h
                port = p
                user = u
                pass = pw
                client = open()
                cwd = "/"
                label = "$h:$p"
                _connected.value = true
            } else {
                val b: RemoteBackend = when (protocol) {
                    RemoteProtocol.SFTP -> SftpBackend(h, p, u, pw, keyPath, hostKeys)
                    RemoteProtocol.SMB -> SmbBackend(h, p, u, pw, startPath)
                    else -> WebDavBackend(h, u, pw)
                }
                b.connect()
                backend = b
                cwd = "/"
                label = when (protocol) {
                    RemoteProtocol.SFTP -> (if (u.isEmpty()) "" else "$u@") + "$h:$p"
                    RemoteProtocol.SMB -> "smb://" + h + (if (p == 445) "" else ":$p")
                    else -> h
                }
                _connected.value = true
            }
        }
    }

    /** Папка, с которой начинать: у SFTP — домашняя, у остальных — корень. */
    fun home(): String = synchronized(lock) { backend?.home() ?: "/" }

    fun disconnect() {
        synchronized(lock) { disconnectLocked() }
    }

    private fun disconnectLocked() {
        backend?.close()
        backend = null
        val c = client
        client = null
        host = ""
        _connected.value = false
        if (c != null) {
            try {
                if (c.isConnected) c.logout()
            } catch (_: Exception) {
            }
            try {
                c.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    // ------------------------------------------------------------------ streaming

    /**
     * Читает файл с сервера потоком, начиная с байта [offset], без сохранения на телефон.
     * Для каждого потока открывается своё соединение, поэтому основная сессия остаётся свободной
     * для списков и операций. Закрытие потока закрывает соединение.
     */
    fun openStream(path: String, offset: Long = 0L): InputStream {
        val b = synchronized(lock) { backend?.also { it.ensureConnected() } }
        if (b != null) return b.openRead(path, offset)
        val cr = synchronized(lock) {
            if (host.isEmpty()) throw IOException("Not connected")
            Creds(host, port, user, pass)
        }
        if (offset > 0) {
            try {
                return retrieveFrom(cr, path, offset, 0L)
            } catch (e: IOException) {
                // сервер не умеет докачку (REST): читаем с начала и пропускаем лишнее
            }
            return retrieveFrom(cr, path, 0L, offset)
        }
        return retrieveFrom(cr, path, 0L, 0L)
    }

    private fun retrieveFrom(cr: Creds, path: String, restart: Long, skip: Long): InputStream {
        val c = openWith(cr.host, cr.port, cr.user, cr.pass)
        try {
            c.soTimeout = 30_000
            @Suppress("DEPRECATION")
            c.setDataTimeout(30_000)
            if (restart > 0) c.restartOffset = restart
            val input = c.retrieveFileStream(path) ?: throw IOException(c.replyString.trim())
            var left = skip
            while (left > 0) {
                val n = input.skip(left)
                if (n > 0) {
                    left -= n
                } else {
                    if (input.read() < 0) break
                    left--
                }
            }
            return object : FilterInputStream(input) {
                override fun close() {
                    try {
                        super.close()
                    } catch (_: Exception) {
                    }
                    try {
                        c.disconnect()
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (e: Exception) {
            try {
                c.disconnect()
            } catch (_: Exception) {
            }
            throw e
        }
    }

    // ------------------------------------------------------------------ browsing

    fun list(path: String): List<RemoteItem> = synchronized(lock) {
        val b = backend
        if (b != null) {
            b.ensureConnected()
            b.list(path)
        } else {
            listRaw(ensure(), path)
        }
    }

    private fun listRaw(c: FTPClient, path: String): List<RemoteItem> {
        if (!c.changeWorkingDirectory(path)) throw IOException("Cannot open $path: " + c.replyString.trim())
        val arr = c.listFiles() ?: return emptyList()
        return arr.filterNotNull()
            .filter { it.name != "." && it.name != ".." }
            .map { f ->
                val name = f.name.substringAfterLast('/')
                RemoteItem(name, joinRemote(path, name), f.isDirectory, f.size, f.timestamp?.timeInMillis ?: 0L)
            }
    }

    fun mkdir(path: String) {
        synchronized(lock) {
            val b = backend
            if (b != null) {
                b.ensureConnected()
                b.mkdir(path)
                return
            }
            if (!ensure().makeDirectory(path)) throw IOException("Cannot create folder: $path")
        }
    }

    fun rename(from: String, to: String) {
        synchronized(lock) {
            val b = backend
            if (b != null) {
                b.ensureConnected()
                b.rename(from, to)
                return
            }
            if (!ensure().rename(from, to)) throw IOException("Cannot rename: $from")
        }
    }

    fun delete(items: List<RemoteItem>, t: ProgressTracker) {
        synchronized(lock) {
            val b = backend
            if (b != null) {
                b.ensureConnected()
                genDelete(b, items, t)
                return
            }
            val c = ensure()
            t.begin(items.size.toLong(), items.size)
            for (it in items) {
                t.check()
                t.file(it.name)
                deleteRec(c, it, t)
                t.add(1)
                t.fileDone()
            }
        }
    }

    private fun deleteRec(c: FTPClient, item: RemoteItem, t: ProgressTracker) {
        t.check()
        if (item.isDir) {
            for (child in listRaw(c, item.path)) deleteRec(c, child, t)
            if (!c.removeDirectory(item.path)) throw IOException("Cannot delete folder: ${item.name}")
        } else {
            if (!c.deleteFile(item.path)) throw IOException("Cannot delete: ${item.name}")
        }
    }

    // ------------------------------------------------------------------ download

    fun download(items: List<RemoteItem>, destDir: File, t: ProgressTracker) {
        synchronized(lock) {
            val b = backend
            if (b != null) {
                b.ensureConnected()
                genDownload(b, items, destDir, t)
                return
            }
            val c = ensure()
            var bytes = 0L
            var files = 0
            for (item in items) {
                if (item.isDir) {
                    val (b, n) = scanRemote(c, item.path, t)
                    bytes += b
                    files += n
                } else {
                    bytes += item.size
                    files += 1
                }
            }
            t.begin(bytes, files)
            for (item in items) downloadRec(c, item, destDir, t)
        }
    }

    private fun scanRemote(c: FTPClient, path: String, t: ProgressTracker): Pair<Long, Int> {
        t.check()
        var bytes = 0L
        var files = 0
        for (child in listRaw(c, path)) {
            if (child.isDir) {
                val (b, n) = scanRemote(c, child.path, t)
                bytes += b
                files += n
            } else {
                bytes += child.size
                files += 1
            }
        }
        return bytes to files
    }

    private fun downloadRec(c: FTPClient, item: RemoteItem, destDir: File, t: ProgressTracker) {
        t.check()
        val target = FileOps.uniqueTarget(destDir, item.name)
        if (item.isDir) {
            if (!target.mkdirs()) throw IOException("Cannot create folder: ${target.name}")
            for (child in listRaw(c, item.path)) downloadRec(c, child, target, t)
        } else {
            t.file(item.name)
            retrieve(c, item.path, target, t)
            t.fileDone()
        }
    }

    private fun retrieve(c: FTPClient, remote: String, local: File, t: ProgressTracker) {
        val input = c.retrieveFileStream(remote) ?: throw IOException(c.replyString.trim())
        try {
            FileOutputStream(local).use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    t.add(n.toLong())
                }
            }
        } catch (e: Throwable) {
            try {
                input.close()
            } catch (_: Exception) {
            }
            try {
                c.disconnect()
            } catch (_: Exception) {
            }
            local.delete()
            throw e
        }
        input.close()
        if (!c.completePendingCommand()) throw IOException("Download failed: " + c.replyString.trim())
    }

    // ------------------------------------------------------------------ upload

    /** Имя на сервере для каждого файла: чужое не затирается, если путь не перечислен в [replace]. */
    private fun remoteNames(files: List<File>, there: List<RemoteItem>, replace: Set<String>): List<Pair<File, String>> {
        val taken = there.map { it.name.lowercase() }.toHashSet()
        val written = HashSet<String>()
        return files.map { f ->
            var name = f.name
            if (f.absolutePath !in replace || name.lowercase() in written) {
                val dot = if (f.isDirectory) -1 else f.name.lastIndexOf('.')
                val base = if (dot > 0) f.name.substring(0, dot) else f.name
                val ext = if (dot > 0) f.name.substring(dot) else ""
                var i = 1
                while (name.lowercase() in taken) name = "$base (${i++})$ext"
            }
            taken.add(name.lowercase())
            written.add(name.lowercase())
            f to name
        }
    }

    fun upload(files: List<File>, remoteDir: String, t: ProgressTracker, replace: Set<String> = emptySet()) {
        synchronized(lock) {
            val b = backend
            if (b != null) {
                b.ensureConnected()
                genUpload(b, remoteNames(files, b.list(remoteDir), replace), remoteDir, t)
                return
            }
            val c = ensure()
            val stats = files.map { FileOps.scan(it, t) }
            t.begin(stats.sumOf { it.bytes }, stats.sumOf { it.files })
            for ((f, name) in remoteNames(files, listRaw(c, remoteDir), replace)) uploadRec(c, f, remoteDir, t, name)
        }
    }

    private fun uploadRec(c: FTPClient, local: File, remoteDir: String, t: ProgressTracker, name: String = local.name) {
        t.check()
        if (FileOps.isSymlink(local)) return
        val remote = joinRemote(remoteDir, name)
        if (local.isDirectory) {
            c.makeDirectory(remote)
            local.listFiles()?.forEach { uploadRec(c, it, remote, t) }
        } else {
            t.file(local.name)
            store(c, local, remote, t)
            t.fileDone()
        }
    }

    private fun store(c: FTPClient, local: File, remote: String, t: ProgressTracker) {
        val out = c.storeFileStream(remote) ?: throw IOException(c.replyString.trim())
        try {
            FileInputStream(local).use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    t.add(n.toLong())
                }
            }
        } catch (e: Throwable) {
            try {
                out.close()
            } catch (_: Exception) {
            }
            try {
                c.disconnect()
            } catch (_: Exception) {
            }
            throw e
        }
        out.close()
        if (!c.completePendingCommand()) throw IOException("Upload failed: " + c.replyString.trim())
    }

    // ------------------------------------------------------------------ SFTP / WebDAV (общий код)

    private fun genDelete(b: RemoteBackend, items: List<RemoteItem>, t: ProgressTracker) {
        t.begin(items.size.toLong(), items.size)
        for (it in items) {
            t.check()
            t.file(it.name)
            genDeleteRec(b, it, t)
            t.add(1)
            t.fileDone()
        }
    }

    private fun genDeleteRec(b: RemoteBackend, item: RemoteItem, t: ProgressTracker) {
        t.check()
        if (item.isDir) {
            for (child in b.list(item.path)) genDeleteRec(b, child, t)
            b.deleteDir(item.path)
        } else {
            b.deleteFile(item.path)
        }
    }

    private fun genScan(b: RemoteBackend, path: String, t: ProgressTracker): Pair<Long, Int> {
        t.check()
        var bytes = 0L
        var files = 0
        for (child in b.list(path)) {
            if (child.isDir) {
                val (x, n) = genScan(b, child.path, t)
                bytes += x
                files += n
            } else {
                bytes += child.size
                files += 1
            }
        }
        return bytes to files
    }

    private fun genDownload(b: RemoteBackend, items: List<RemoteItem>, destDir: File, t: ProgressTracker) {
        var bytes = 0L
        var files = 0
        for (item in items) {
            if (item.isDir) {
                val (x, n) = genScan(b, item.path, t)
                bytes += x
                files += n
            } else {
                bytes += item.size
                files += 1
            }
        }
        t.begin(bytes, files)
        for (item in items) genDownloadRec(b, item, destDir, t)
    }

    private fun genDownloadRec(b: RemoteBackend, item: RemoteItem, destDir: File, t: ProgressTracker) {
        t.check()
        val target = FileOps.uniqueTarget(destDir, item.name)
        if (item.isDir) {
            if (!target.mkdirs()) throw IOException("Cannot create folder: ${target.name}")
            for (child in b.list(item.path)) genDownloadRec(b, child, target, t)
            return
        }
        t.file(item.name)
        try {
            b.openRead(item.path, 0L).use { input ->
                FileOutputStream(target).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        t.check()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        t.add(n.toLong())
                    }
                }
            }
        } catch (e: Throwable) {
            target.delete()
            throw e
        }
        t.fileDone()
    }

    private fun genUpload(b: RemoteBackend, named: List<Pair<File, String>>, remoteDir: String, t: ProgressTracker) {
        val files = named.map { it.first }
        val stats = files.map { FileOps.scan(it, t) }
        t.begin(stats.sumOf { it.bytes }, stats.sumOf { it.files })
        for ((f, name) in named) genUploadRec(b, f, remoteDir, t, name)
    }

    private fun genUploadRec(
        b: RemoteBackend,
        local: File,
        remoteDir: String,
        t: ProgressTracker,
        name: String = local.name,
    ) {
        t.check()
        if (FileOps.isSymlink(local)) return
        val remote = joinRemote(remoteDir, name)
        if (local.isDirectory) {
            try {
                b.mkdir(remote)
            } catch (_: IOException) {
                // папка уже может существовать
            }
            local.listFiles()?.forEach { genUploadRec(b, it, remote, t) }
            return
        }
        t.file(local.name)
        FileInputStream(local).use { fin ->
            val counting = object : FilterInputStream(fin) {
                override fun read(): Int {
                    val r = super.read()
                    if (r >= 0) t.add(1)
                    return r
                }

                override fun read(buffer: ByteArray, off: Int, len: Int): Int {
                    t.check()
                    val n = super.read(buffer, off, len)
                    if (n > 0) t.add(n.toLong())
                    return n
                }
            }
            b.write(remote, counting, local.length())
        }
        t.fileDone()
    }
}
