/*
 * Copyright (c) 2026 Ronova
 * CleanupSession.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.ronova.gryphonis.data.CleanupScan
import dev.ronova.gryphonis.data.DupGroup
import dev.ronova.gryphonis.data.OldFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/** Один раздел чистки: результаты, ход поиска и отмеченное. */
class CleanupSection<T> {
    var items by mutableStateOf<List<T>?>(null)
    var busy by mutableStateOf(false)
    var stage by mutableIntStateOf(0)
    var done by mutableIntStateOf(0)
    var total by mutableIntStateOf(0)
    var selected by mutableStateOf<Set<String>>(emptySet())
    internal var job: Job? = null
}

/**
 * Поиск лишнего в папке [root]. Живёт во ViewModel, поэтому результаты и отмеченное не пропадают,
 * когда поверх экрана открывают файл для просмотра.
 */
class CleanupSession(val root: File, private val scope: CoroutineScope) {
    val dupes = CleanupSection<DupGroup>()
    val empty = CleanupSection<File>()
    val large = CleanupSection<OldFile>()

    var tab by mutableIntStateOf(0)
    var includeHidden by mutableStateOf(false)
    var dupMinSize by mutableLongStateOf(100L * 1024)
    var largeMinBytes by mutableLongStateOf(100L * 1024 * 1024)
    var largeAgeDays by mutableIntStateOf(90)

    private var emptyKey: Boolean? = null
    private var largeKey: Triple<Boolean, Long, Int>? = null

    private fun <T> run(section: CleanupSection<T>, block: (() -> Boolean) -> List<T>) {
        section.job?.cancel()
        section.items = null
        section.selected = emptySet()
        section.busy = true
        section.stage = 0
        section.done = 0
        section.total = 0
        section.job = scope.launch(Dispatchers.IO) {
            val me = coroutineContext[Job]
            val res = try {
                block { isActive }
            } catch (e: Exception) {
                emptyList()
            }
            if (section.job === me) {
                section.items = res
                section.busy = false
            }
        }
    }

    fun scanDupes() {
        val minSize = dupMinSize
        val hidden = includeHidden
        run(dupes) { cont ->
            CleanupScan.findDuplicates(root, minSize, hidden, cont) { st, d, t ->
                dupes.stage = st
                dupes.done = d
                dupes.total = t
            }
        }
    }

    fun scanEmpty() {
        emptyKey = includeHidden
        val hidden = includeHidden
        run(empty) { cont ->
            CleanupScan.findEmptyFolders(root, hidden, cont) { empty.done = it }
        }
    }

    fun scanLarge() {
        largeKey = Triple(includeHidden, largeMinBytes, largeAgeDays)
        val hidden = includeHidden
        val minBytes = largeMinBytes
        val ageMs = largeAgeDays * 86_400_000L
        run(large) { cont ->
            CleanupScan.findLargeOld(root, minBytes, ageMs, hidden, cont) { large.done = it }
        }
    }

    /** Быстрые разделы запускаются сами — при открытии вкладки и при смене настроек. */
    fun ensureEmpty() {
        if (emptyKey == includeHidden && (empty.items != null || empty.busy)) return
        scanEmpty()
    }

    fun ensureLarge() {
        val key = Triple(includeHidden, largeMinBytes, largeAgeDays)
        if (largeKey == key && (large.items != null || large.busy)) return
        scanLarge()
    }

    fun cancel(section: CleanupSection<*>) {
        section.job?.cancel()
        section.job = null
        section.busy = false
    }

    fun cancelAll() {
        cancel(dupes)
        cancel(empty)
        cancel(large)
    }

    /** Убирает из результатов то, чего уже нет на диске (после удаления). */
    fun prune() {
        scope.launch(Dispatchers.IO) {
            dupes.items?.let { list ->
                val fresh = list
                    .map { g -> DupGroup(g.size, g.files.filter { it.exists() }) }
                    .filter { it.files.size > 1 }
                dupes.items = fresh
                dupes.selected = dupes.selected.filter { File(it).exists() }.toSet()
            }
            empty.items?.let { list ->
                empty.items = list.filter { it.exists() }
                empty.selected = empty.selected.filter { File(it).exists() }.toSet()
            }
            large.items?.let { list ->
                large.items = list.filter { it.file.exists() }
                large.selected = large.selected.filter { File(it).exists() }.toSet()
            }
        }
    }

    // ------------------------------------------------------------------ отметки

    /** Отметить/снять копию. false — нельзя: в группе должна остаться хотя бы одна неотмеченная копия. */
    fun toggleDup(group: DupGroup, file: File): Boolean {
        val p = file.path
        val sel = dupes.selected
        if (p in sel) {
            dupes.selected = sel - p
            return true
        }
        val othersLeft = group.files.count { it.path != p && it.path !in sel }
        if (othersLeft == 0) return false
        dupes.selected = sel + p
        return true
    }

    /** Отмечает лишние копии во всех группах, оставляя самую старую или самую новую. */
    fun selectDupExtras(keepOldest: Boolean) {
        val list = dupes.items ?: return
        val out = HashSet<String>()
        for (g in list) {
            if (g.files.size < 2) continue
            val keep = if (keepOldest) g.files.first() else g.files.last()
            for (f in g.files) if (f.path != keep.path) out.add(f.path)
        }
        dupes.selected = out
    }

    fun toggle(section: CleanupSection<*>, path: String) {
        section.selected = if (path in section.selected) section.selected - path else section.selected + path
    }
}
