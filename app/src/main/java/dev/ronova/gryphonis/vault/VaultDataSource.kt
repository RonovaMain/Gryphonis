/*
 * Copyright (c) 2026 Ronova
 * VaultDataSource.kt is part of Gryphonis.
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

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException

/** Источник для ExoPlayer: отдаёт расшифрованные байты прямо из тома, с перемоткой. */
@androidx.annotation.OptIn(UnstableApi::class)
class VaultDataSource(private val volumeId: String) : BaseDataSource(false) {
    private var reader: VReader? = null
    private var uri: Uri? = null
    private var pos = 0L
    private var left = 0L

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val r = try {
            Vaults.openReader(volumeId, dataSpec.uri.getQueryParameter("p").orEmpty())
        } catch (e: Exception) {
            throw IOException(e)
        }
        reader = r
        uri = dataSpec.uri
        pos = dataSpec.position
        if (pos > r.size) throw IOException("Position out of range")
        left = r.size - pos
        if (dataSpec.length != C.LENGTH_UNSET.toLong()) left = minOf(left, dataSpec.length)
        transferStarted(dataSpec)
        return left
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (left <= 0) return C.RESULT_END_OF_INPUT
        val n = try {
            reader?.readAt(pos, buffer, offset, minOf(length.toLong(), left).toInt()) ?: -1
        } catch (e: Exception) {
            throw IOException(e)
        }
        if (n <= 0) return C.RESULT_END_OF_INPUT
        pos += n
        left -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        val wasOpen = uri != null
        uri = null
        reader?.close()
        reader = null
        if (wasOpen) transferEnded()
    }
}
