/*
 * Copyright (c) 2026 Ronova
 * StreamMediaDataSource.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.stream

import android.media.MediaDataSource
import java.io.InputStream

/** Для MediaMetadataRetriever: теги и обложка музыки из архива или с FTP без копирования файла. */
class StreamMediaDataSource(private val src: StreamSource) : MediaDataSource() {

    private var stream: InputStream? = null
    private var pos = -1L
    private var total = src.size.takeIf { it > 0 } ?: -1L

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (size == 0) return 0
        if (total in 1..position) return -1
        var s = stream
        if (s == null || position != pos) {
            s?.close()
            s = src.open(position)
            stream = s
            pos = position
        }
        val r = s.read(buffer, offset, size)
        if (r > 0) pos += r
        return r
    }

    override fun getSize(): Long = total

    @Synchronized
    override fun close() {
        try {
            stream?.close()
        } catch (_: Exception) {
        }
        stream = null
    }
}
