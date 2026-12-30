/*
 * Copyright (c) 2026 Ronova
 * VReader.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.vault

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** Чтение расшифрованного файла с любого места: без временных копий на диске. */
interface VReader : Closeable {
    val size: Long

    /** Сколько байт прочитано; -1 — конец файла. */
    fun readAt(pos: Long, dst: ByteArray, off: Int, len: Int): Int
}

/** Расшифровывает в памяти только тот блок, который сейчас нужен. Один экземпляр — один поток чтения. */
class BlockReader(
    file: File,
    override val size: Long,
    private val plainBlock: Int,
    private val cipherBlock: Int,
    private val header: Int,
    private val decrypt: (index: Long, data: ByteArray) -> ByteArray,
    private val onClose: () -> Unit,
) : VReader {
    private val raf = RandomAccessFile(file, "r")

    // упреждающее чтение шифротекста (~256 КБ), чтобы не дёргать накопитель каждые 4 КБ
    private val perWindow = maxOf(1, 256 * 1024 / cipherBlock)
    private val window = ByteArray(perWindow * cipherBlock)
    private var windowStart = -1L
    private var windowLen = 0
    private var index = -1L
    private var plain = ByteArray(0)

    private fun block(i: Long): ByteArray {
        if (i == index) return plain
        if (windowStart < 0 || i < windowStart || i >= windowStart + perWindow) {
            windowStart = -1
            raf.seek(header + i * cipherBlock)
            var n = 0
            while (n < window.size) {
                val r = raf.read(window, n, window.size - n)
                if (r < 0) break
                n += r
            }
            windowLen = n
            windowStart = i
        }
        val from = ((i - windowStart) * cipherBlock).toInt()
        val len = minOf(cipherBlock, windowLen - from)
        if (len <= 0) throw IOException("Corrupted file")
        plain = decrypt(i, window.copyOfRange(from, from + len))
        index = i
        return plain
    }

    override fun readAt(pos: Long, dst: ByteArray, off: Int, len: Int): Int {
        if (pos >= size) return -1
        val data = block(pos / plainBlock)
        val from = (pos % plainBlock).toInt()
        val n = minOf(len, data.size - from)
        if (n <= 0) throw IOException("Corrupted file")
        System.arraycopy(data, from, dst, off, n)
        return n
    }

    override fun close() {
        plain.fill(0)
        raf.close()
        onClose()
    }
}
