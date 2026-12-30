/*
 * Copyright (c) 2026 Ronova
 * Cleanup.kt is part of Gryphonis.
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

import java.io.File
import java.security.MessageDigest

/** Группа одинаковых по содержимому файлов. Файлы отсортированы: самый старый (по дате изменения) первый. */
data class DupGroup(val size: Long, val files: List<File>) {
    /** Сколько места можно освободить, оставив одну копию. */
    val wasted: Long get() = size * (files.size - 1)
}

data class OldFile(val file: File, val size: Long, val modified: Long)

/** Поиск «лишнего»: дубликаты, пустые папки, крупные и давно не менявшиеся файлы. */
object CleanupScan {

    private const val HEAD_BYTES = 16L * 1024
    private const val MAX_LARGE_RESULTS = 2000

    private fun skipped(f: File, includeHidden: Boolean): Boolean =
        Trash.isTrashName(f.name) || (!includeHidden && f.name.startsWith("."))

    /** Обходит все файлы под [root]: без ссылок, корзины приложения и (по желанию) скрытого; системную «Android» в корне пропускает. */
    private fun walk(root: File, includeHidden: Boolean, shouldContinue: () -> Boolean, onFile: (File) -> Unit) {
        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            if (!shouldContinue()) return
            val dir = stack.removeLast()
            val kids = dir.listFiles() ?: continue
            for (k in kids) {
                if (skipped(k, includeHidden)) continue
                if (dir == root && k.name == "Android" && k.isDirectory) continue
                if (FileOps.isSymlink(k)) continue
                if (k.isDirectory) stack.add(k) else onFile(k)
            }
        }
    }

    private fun hashOf(f: File, limit: Long, shouldContinue: () -> Boolean): String? {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            f.inputStream().use { input ->
                val buf = ByteArray(256 * 1024)
                var left = limit
                while (left > 0) {
                    if (!shouldContinue()) return null
                    val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n < 0) break
                    md.update(buf, 0, n)
                    left -= n
                }
            }
            val sb = StringBuilder()
            for (b in md.digest()) sb.append(String.format("%02x", b))
            sb.toString()
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Дубликаты: сначала группируем по размеру, потом по отпечатку первых 16 КБ, и только оставшиеся
     * сравниваем целиком (SHA-256) — так большая часть файлов целиком не читается.
     * [onProgress]: этап (0 — перечисление, 1 — сравнение), сделано, всего.
     */
    fun findDuplicates(
        root: File,
        minSize: Long,
        includeHidden: Boolean,
        shouldContinue: () -> Boolean,
        onProgress: (stage: Int, done: Int, total: Int) -> Unit,
    ): List<DupGroup> {
        val bySize = HashMap<Long, MutableList<File>>()
        var seen = 0
        walk(root, includeHidden, shouldContinue) { f ->
            val len = f.length()
            if (len > 0 && len >= minSize) bySize.getOrPut(len) { ArrayList() }.add(f)
            seen++
            if (seen % 300 == 0) onProgress(0, seen, 0)
        }
        onProgress(0, seen, 0)
        if (!shouldContinue()) return emptyList()

        val candidates = bySize.filter { it.value.size > 1 }
        var total = 0
        for (v in candidates.values) total += v.size
        var done = 0
        val result = ArrayList<DupGroup>()

        for ((size, files) in candidates) {
            if (!shouldContinue()) return emptyList()
            val byHead = HashMap<String, MutableList<File>>()
            for (f in files) {
                val h = hashOf(f, HEAD_BYTES, shouldContinue) ?: continue
                byHead.getOrPut(h) { ArrayList() }.add(f)
            }
            for (group in byHead.values) {
                if (group.size < 2) {
                    done += group.size
                    continue
                }
                if (size <= HEAD_BYTES) {
                    // файл меньше отпечатка — он уже сравнён целиком
                    done += group.size
                    result.add(DupGroup(size, sortedGroup(group)))
                    continue
                }
                val byFull = HashMap<String, MutableList<File>>()
                for (f in group) {
                    val h = hashOf(f, Long.MAX_VALUE, shouldContinue)
                    done++
                    onProgress(1, done, total)
                    if (h == null) continue
                    byFull.getOrPut(h) { ArrayList() }.add(f)
                }
                for (g in byFull.values) if (g.size > 1) result.add(DupGroup(size, sortedGroup(g)))
            }
            onProgress(1, done, total)
        }
        if (!shouldContinue()) return emptyList()
        return result.sortedByDescending { it.wasted }
    }

    private fun sortedGroup(files: List<File>): List<File> =
        files.sortedWith(compareBy<File>({ it.lastModified() }, { it.path }))

    /**
     * Пустые папки: в которых нет ни одного файла (вложенные пустые папки тоже считаются пустыми).
     * Возвращаются только самые верхние, вложенные удалятся вместе с ними. Саму [root] не трогаем.
     */
    fun findEmptyFolders(
        root: File,
        includeHidden: Boolean,
        shouldContinue: () -> Boolean,
        onProgress: (Int) -> Unit,
    ): List<File> {
        val out = ArrayList<File>()
        var seen = 0

        fun walkDir(dir: File, isRoot: Boolean): Boolean {
            val kids = dir.listFiles() ?: return false
            var hasContent = false
            val emptyKids = ArrayList<File>()
            for (k in kids) {
                if (!shouldContinue()) return false
                if (skipped(k, includeHidden) || FileOps.isSymlink(k) || (isRoot && k.name == "Android")) {
                    hasContent = true
                    continue
                }
                if (k.isDirectory) {
                    seen++
                    if (seen % 200 == 0) onProgress(seen)
                    if (walkDir(k, false)) emptyKids.add(k) else hasContent = true
                } else {
                    hasContent = true
                }
            }
            if (!hasContent) return true
            out.addAll(emptyKids)
            return false
        }

        val rootEmpty = walkDir(root, true)
        if (rootEmpty) root.listFiles()?.filter { it.isDirectory }?.let { out.addAll(it) }
        onProgress(seen)
        if (!shouldContinue()) return emptyList()
        return out.sortedBy { it.path.lowercase() }
    }

    /** Крупные файлы, которые давно не менялись. [olderThanMs] = 0 — возраст не важен. */
    fun findLargeOld(
        root: File,
        minBytes: Long,
        olderThanMs: Long,
        includeHidden: Boolean,
        shouldContinue: () -> Boolean,
        onProgress: (Int) -> Unit,
    ): List<OldFile> {
        val cutoff = System.currentTimeMillis() - olderThanMs
        val out = ArrayList<OldFile>()
        var seen = 0
        walk(root, includeHidden, shouldContinue) { f ->
            val len = f.length()
            if (len >= minBytes) {
                val modified = f.lastModified()
                if (olderThanMs <= 0L || modified <= cutoff) out.add(OldFile(f, len, modified))
            }
            seen++
            if (seen % 300 == 0) onProgress(seen)
        }
        onProgress(seen)
        if (!shouldContinue()) return emptyList()
        out.sortByDescending { it.size }
        return if (out.size > MAX_LARGE_RESULTS) out.subList(0, MAX_LARGE_RESULTS).toList() else out
    }
}
