/*
 * Copyright (c) 2026 Ronova
 * MediaRef.kt is part of Gryphonis.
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

import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * Один элемент очереди просмотрщика или плеера: либо обычный файл на телефоне,
 * либо файл из архива / с FTP, который читается потоком.
 * [id] — строка, которой экраны обмениваются между собой: путь к файлу или адрес gstream:.
 */
class MediaRef private constructor(val id: String, val file: File?, val stream: StreamSource?) {
    val name: String get() = file?.name ?: stream!!.name
    val extension: String get() = name.substringAfterLast('.', "").lowercase()
    val nameWithoutExtension: String get() = name.substringBeforeLast('.')
    val isLocal: Boolean get() = file != null

    /** Адрес для ExoPlayer. */
    val uri: Uri get() = file?.let { Uri.fromFile(it) } ?: stream!!.toUri()

    /** Что отдавать Coil в качестве модели. */
    val model: Any get() = file ?: stream!!

    fun open(): InputStream = if (file != null) FileInputStream(file) else stream!!.open(0)

    companion object {
        fun of(id: String): MediaRef {
            val s = StreamSource.parse(id)
            return if (s != null) MediaRef(id, null, s) else MediaRef(id, File(id), null)
        }
    }
}

/** Очередь для просмотрщика: порядок как в списке; выбранный файл всегда внутри. */
fun queueRefs(start: String, queue: List<String>): List<MediaRef> {
    val list = queue.map { MediaRef.of(it) }
    return when {
        list.isEmpty() -> listOf(MediaRef.of(start))
        list.any { it.id == start } -> list
        else -> listOf(MediaRef.of(start)) + list
    }
}

/** Подпись по id: для плеера, который знает только строку. */
fun displayNameOf(id: String): String = MediaRef.of(id).nameWithoutExtension
