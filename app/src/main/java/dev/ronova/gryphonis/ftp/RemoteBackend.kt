/*
 * Copyright (c) 2026 Ronova
 * RemoteBackend.kt is part of Gryphonis.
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

import java.io.InputStream

/** Протокол удалённого подключения. */
enum class RemoteProtocol(val id: String) {
    FTP("ftp"), SFTP("sftp"), WEBDAV("webdav"), SMB("smb");

    companion object {
        fun fromId(id: String?): RemoteProtocol = values().firstOrNull { it.id == id } ?: FTP
        fun defaultPort(p: RemoteProtocol): Int = when (p) {
            FTP -> 21
            SFTP -> 22
            WEBDAV -> 443
            SMB -> 445
        }
    }
}

/** Хранилище отпечатков ключей SFTP-серверов («доверие при первом подключении»). */
interface HostKeyStore {
    fun get(id: String): String?
    fun put(id: String, fingerprint: String)
    fun forget(id: String)
}

/**
 * Что нужно от протокола, чтобы работал общий код клиента (списки, копирование, удаление, стриминг).
 * Методы блокирующие — вызывать из IO. FTP устроен иначе и остаётся в RemoteSession как есть.
 */
interface RemoteBackend {
    fun connect()

    /** Переподключается, если соединение оборвалось. */
    fun ensureConnected()

    /** Папка, с которой удобно начинать («~» у SFTP). */
    fun home(): String

    fun list(path: String): List<RemoteItem>
    fun mkdir(path: String)
    fun rename(from: String, to: String)
    fun deleteFile(path: String)
    fun deleteDir(path: String)

    /** Читает файл потоком с байта [offset]; закрытие потока освобождает ресурсы. */
    fun openRead(path: String, offset: Long): InputStream

    /** Записывает файл (перезаписывая). [size] — известный размер, нужен WebDAV-серверам без chunked. */
    fun write(path: String, input: InputStream, size: Long)

    fun close()
}
