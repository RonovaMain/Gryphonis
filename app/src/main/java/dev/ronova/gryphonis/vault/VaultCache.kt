/*
 * Copyright (c) 2026 Ronova
 * VaultCache.kt is part of Gryphonis.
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

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.lazy.grid.LazyGridState
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

fun VReader.readWhole(): ByteArray {
    if (size > 150L * 1024 * 1024) throw IOException("File is too large")
    val a = ByteArray(size.toInt())
    var p = 0
    while (p < a.size) {
        val n = readAt(p.toLong(), a, p, a.size - p)
        if (n <= 0) throw IOException("Corrupted file")
        p += n
    }
    return a
}

/** Только оперативная память: превью, открытая папка и позиция списка. Стирается при закрытии тома. */
object VaultCache {
    val paths = ConcurrentHashMap<String, String>()
    val scroll = ConcurrentHashMap<String, LazyGridState>()
    val listings = ConcurrentHashMap<String, List<VEntry>>()
    val thumbs = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val gate = Semaphore(3)
    private const val SIDE = 320

    fun key(id: String, e: VEntry) = "$id|${e.path}|${e.modified}|${e.size}"

    fun clear(id: String) {
        thumbs.evictAll()
        paths.remove(id)
        listings.keys.removeAll { it.startsWith("$id|") }
        scroll.keys.removeAll { it.startsWith("$id|") }
    }

    suspend fun thumb(id: String, e: VEntry, video: Boolean): Bitmap? = withContext(Dispatchers.IO) {
        gate.withPermit {
            thumbs.get(key(id, e)) ?: runCatching {
                Vaults.openReader(id, e.path).use { if (video) frame(it) else photo(it.readWhole()) }
            }.getOrNull()?.also { thumbs.put(key(id, e), it) }
        }
    }

    private fun photo(bytes: ByteArray): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { d, info, _ ->
                d.setTargetSampleSize(maxOf(1, minOf(info.size.width, info.size.height) / SIDE))
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        o.inSampleSize = maxOf(1, minOf(o.outWidth, o.outHeight) / SIDE)
        o.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    }

    private fun frame(r: VReader): Bitmap? {
        val source = object : MediaDataSource() {
            @Synchronized
            override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int =
                if (size == 0) 0 else r.readAt(position, buffer, offset, size)

            override fun getSize() = r.size
            override fun close() {}
        }
        val m = MediaMetadataRetriever()
        return try {
            m.setDataSource(source)
            if (Build.VERSION.SDK_INT >= 27) {
                m.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, SIDE, SIDE)
            } else {
                m.frameAtTime?.let { Bitmap.createScaledBitmap(it, SIDE, maxOf(1, SIDE * it.height / it.width), true) }
            }
        } finally {
            m.release()
        }
    }
}
