/*
 * Copyright (c) 2026 Ronova
 * Conflicts.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.ronova.gryphonis.ftp.RemoteItem
import dev.ronova.gryphonis.ftp.RemoteSession
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Side(val folder: Boolean, val size: Long, val date: Long)

fun File.side() = Side(isDirectory, length(), lastModified())

/** [key] — по чему вызывающий узнаёт источник (путь или Uri). */
data class Conflict(
    val key: String,
    val name: String,
    val old: Side,
    val new: Side,
    val canReplace: Boolean = old.folder == new.folder,
)

/** Один вопрос «такой файл уже есть» на всё приложение: локально, по сети и в сейфе. */
object Conflicts {
    data class Request(
        val items: List<Conflict>,
        val choices: List<ConflictChoice>,
        val done: (Map<String, ConflictChoice>) -> Unit,
    )

    var pending by mutableStateOf<Request?>(null)
        private set

    fun ask(items: List<Conflict>, done: (Map<String, ConflictChoice>) -> Unit) {
        if (items.isEmpty()) done(emptyMap()) else if (pending == null) pending = Request(items, emptyList(), done)
    }

    fun resolve(choice: ConflictChoice, all: Boolean) {
        val r = pending ?: return
        val n = if (all) r.items.size - r.choices.size else 1
        val next = r.copy(choices = r.choices + List(n) { choice })
        if (next.choices.size < next.items.size) {
            pending = next
        } else {
            pending = null
            next.done(next.items.map { it.key }.zip(next.choices).toMap())
        }
    }

    fun cancel() {
        pending = null
    }

    /** Отправка на сервер. [go] получает то, что не пропущено, и пути тех, что заменяют. */
    fun upload(scope: CoroutineScope, files: List<File>, dir: String, go: (List<File>, Set<String>) -> Unit) {
        scope.launch {
            // если список не получить, спрашивать нечего: сама отправка без разрешения ничего не заменит
            val there = withContext(Dispatchers.IO) { runCatching { RemoteSession.list(dir) }.getOrDefault(emptyList()) }
            val found = files.mapNotNull { f ->
                there.firstOrNull { it.name.equals(f.name, ignoreCase = true) }?.let {
                    Conflict(f.absolutePath, f.name, Side(it.isDir, it.size, it.modified), f.side())
                }
            }
            ask(found) { c ->
                val list = files.filter { c[it.absolutePath] != ConflictChoice.SKIP }
                if (list.isNotEmpty()) go(list, c.filterValues { it == ConflictChoice.REPLACE }.keys)
            }
        }
    }

    /** Скачивание с сервера. [go] получает, что качать, и имена, которые заменяют локальные. */
    fun download(items: List<RemoteItem>, dest: File, go: (List<RemoteItem>, Set<String>) -> Unit) {
        val found = items.filter { File(dest, it.name).exists() }.map {
            Conflict(it.path, it.name, File(dest, it.name).side(), Side(it.isDir, it.size, it.modified))
        }
        ask(found) { c ->
            val list = items.filter { c[it.path] != ConflictChoice.SKIP }
            val replace = list.filter { c[it.path] == ConflictChoice.REPLACE }.map { it.name }.toSet()
            if (list.isNotEmpty()) go(list, replace)
        }
    }
}
