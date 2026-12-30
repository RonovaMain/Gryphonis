/*
 * Copyright (c) 2026 Ronova
 * SftpBackend.kt is part of Gryphonis.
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

import android.util.Base64
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import com.jcraft.jsch.SftpProgressMonitor
import com.jcraft.jsch.UserInfo
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/**
 * SFTP (SSH). Вход по паролю или по закрытому ключу ([keyPath], пароль тогда — фраза-пароль ключа).
 * Ключ сервера запоминается при первом подключении; если он потом изменился, подключение отклоняется.
 */
class SftpBackend(
    private val host: String,
    private val port: Int,
    private val user: String,
    private val pass: String,
    private val keyPath: String,
    private val hostKeys: HostKeyStore?,
) : RemoteBackend {

    private var session: Session? = null
    private var channel: ChannelSftp? = null
    private var homeDir = "/"

    private fun wrap(e: Exception): IOException {
        val m = e.message ?: e.javaClass.simpleName
        return when {
            m.contains("HostKey has been changed", ignoreCase = true) ->
                IOException("Server key has changed — possible interception. If the server was reinstalled, use “Forget server key”.")
            m.contains("Auth fail", ignoreCase = true) || m.contains("Auth cancel", ignoreCase = true) ->
                IOException("Authentication failed")
            else -> IOException(m, e)
        }
    }

    override fun connect() {
        close()
        try {
            val jsch = JSch()
            if (keyPath.isNotBlank()) {
                if (pass.isNotEmpty()) jsch.addIdentity(keyPath, pass) else jsch.addIdentity(keyPath)
            }
            jsch.setHostKeyRepository(TofuRepository(hostKeys))
            val s = jsch.getSession(user, host, port)
            if (keyPath.isBlank() && pass.isNotEmpty()) s.setPassword(pass)
            s.setConfig("StrictHostKeyChecking", "yes")
            s.setConfig("PreferredAuthentications", "publickey,keyboard-interactive,password")
            s.setTimeout(30_000)
            s.connect(15_000)
            val ch = s.openChannel("sftp") as ChannelSftp
            ch.connect(15_000)
            session = s
            channel = ch
            homeDir = try {
                ch.pwd()
            } catch (e: Exception) {
                "/"
            }
        } catch (e: JSchException) {
            close()
            throw wrap(e)
        } catch (e: SftpException) {
            close()
            throw wrap(e)
        }
    }

    override fun ensureConnected() {
        val s = session
        val c = channel
        if (s != null && s.isConnected && c != null && c.isConnected) return
        connect()
    }

    override fun home(): String = homeDir

    private fun ch(): ChannelSftp = channel ?: throw IOException("Not connected")

    override fun list(path: String): List<RemoteItem> {
        try {
            val raw: java.util.Vector<*> = ch().ls(path)
            val out = ArrayList<RemoteItem>()
            for (o in raw) {
                val e = o as ChannelSftp.LsEntry
                val name = e.filename
                if (name == "." || name == "..") continue
                val full = joinRemote(path, name)
                val a = e.attrs
                var isDir = a.isDir
                if (a.isLink) {
                    isDir = try {
                        ch().stat(full).isDir
                    } catch (ex: Exception) {
                        false
                    }
                }
                out.add(RemoteItem(name, full, isDir, a.getSize(), a.getMTime() * 1000L))
            }
            return out
        } catch (e: SftpException) {
            throw IOException("Cannot open $path: ${e.message}", e)
        }
    }

    override fun mkdir(path: String) {
        try {
            ch().mkdir(path)
        } catch (e: SftpException) {
            throw IOException("Cannot create folder: ${e.message}", e)
        }
    }

    override fun rename(from: String, to: String) {
        try {
            ch().rename(from, to)
        } catch (e: SftpException) {
            throw IOException("Cannot rename: ${e.message}", e)
        }
    }

    override fun deleteFile(path: String) {
        try {
            ch().rm(path)
        } catch (e: SftpException) {
            throw IOException("Cannot delete: ${e.message}", e)
        }
    }

    override fun deleteDir(path: String) {
        try {
            ch().rmdir(path)
        } catch (e: SftpException) {
            throw IOException("Cannot delete folder: ${e.message}", e)
        }
    }

    override fun openRead(path: String, offset: Long): InputStream {
        val s = session ?: throw IOException("Not connected")
        val c = try {
            val x = s.openChannel("sftp") as ChannelSftp
            x.connect(15_000)
            x
        } catch (e: JSchException) {
            throw wrap(e)
        }
        try {
            val monitor: SftpProgressMonitor? = null
            val input = if (offset > 0) c.get(path, monitor, offset) else c.get(path)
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
            throw if (e is IOException) e else IOException(e.message ?: e.javaClass.simpleName, e)
        }
    }

    override fun write(path: String, input: InputStream, size: Long) {
        try {
            ch().put(input, path, ChannelSftp.OVERWRITE)
        } catch (e: SftpException) {
            throw IOException("Upload failed: ${e.message}", e)
        }
    }

    override fun close() {
        try {
            channel?.disconnect()
        } catch (_: Exception) {
        }
        try {
            session?.disconnect()
        } catch (_: Exception) {
        }
        channel = null
        session = null
    }

    /** «Доверие при первом подключении»: отпечаток запоминается, а при несовпадении соединение не устанавливается. */
    private class TofuRepository(private val store: HostKeyStore?) : HostKeyRepository {
        private fun fingerprint(key: ByteArray): String =
            Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(key), Base64.NO_WRAP)

        override fun check(host: String?, key: ByteArray?): Int {
            val st = store
            if (st == null || host == null || key == null) return HostKeyRepository.OK
            val now = fingerprint(key)
            val saved = st.get(host)
            if (saved == null) {
                st.put(host, now)
                return HostKeyRepository.OK
            }
            return if (saved == now) HostKeyRepository.OK else HostKeyRepository.CHANGED
        }

        override fun add(hostkey: HostKey?, ui: UserInfo?) {}

        override fun remove(host: String?, type: String?) {}

        override fun remove(host: String?, type: String?, key: ByteArray?) {}

        override fun getKnownHostsRepositoryID(): String = "gryphonis"

        override fun getHostKey(): Array<HostKey> = emptyArray()

        override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
    }
}
