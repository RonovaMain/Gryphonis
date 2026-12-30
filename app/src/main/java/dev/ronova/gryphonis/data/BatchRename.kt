/*
 * Copyright (c) 2026 Ronova
 * BatchRename.kt is part of Gryphonis.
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class RenameMode { TEMPLATE, REPLACE, CASE, ADD }
enum class CaseStyle { LOWER, UPPER, TITLE, SENTENCE }
enum class ExtCase { KEEP, LOWER, UPPER }

data class RenameOptions(
    val mode: RenameMode = RenameMode.TEMPLATE,
    // шаблон
    val template: String = "{name}",
    val start: Int = 1,
    val step: Int = 1,
    /** Сколько знаков в номере; 0 — по количеству файлов. */
    val digits: Int = 0,
    // найти и заменить
    val find: String = "",
    val replaceWith: String = "",
    val matchCase: Boolean = false,
    val regex: Boolean = false,
    val includeExt: Boolean = false,
    // регистр
    val caseStyle: CaseStyle = CaseStyle.LOWER,
    val extCase: ExtCase = ExtCase.KEEP,
    // приставка и окончание
    val prefix: String = "",
    val suffix: String = "",
)

enum class RenameStatus { UNCHANGED, OK, INVALID, DUPLICATE, EXISTS }

data class RenamePlanItem(val file: File, val newName: String, val status: RenameStatus)

/** Пакетное переименование: сначала строим план (с проверкой конфликтов), потом выполняем. */
object BatchRename {

    /** Имя без расширения и расширение (с точкой). У папок и скрытых «.name» расширения нет. */
    fun splitName(f: File): Pair<String, String> {
        val n = f.name
        if (f.isDirectory) return n to ""
        val i = n.lastIndexOf('.')
        return if (i <= 0) n to "" else n.substring(0, i) to n.substring(i)
    }

    private fun expand(template: String, token: (String) -> String?): String {
        val sb = StringBuilder()
        var i = 0
        while (i < template.length) {
            val c = template[i]
            if (c == '{') {
                val j = template.indexOf('}', i + 1)
                if (j > 0) {
                    val v = token(template.substring(i + 1, j))
                    if (v != null) {
                        sb.append(v)
                        i = j + 1
                        continue
                    }
                }
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    private fun fmtDate(pattern: String, ms: Long): String =
        SimpleDateFormat(pattern, Locale.US).format(Date(ms))

    private fun applyCase(s: String, style: CaseStyle): String = when (style) {
        CaseStyle.LOWER -> s.lowercase()
        CaseStyle.UPPER -> s.uppercase()
        CaseStyle.SENTENCE -> {
            val low = s.lowercase()
            val idx = low.indexOfFirst { it.isLetter() }
            if (idx < 0) low else low.substring(0, idx) + low[idx].uppercaseChar() + low.substring(idx + 1)
        }
        CaseStyle.TITLE -> {
            val sb = StringBuilder(s.length)
            var startOfWord = true
            for (ch in s) {
                if (ch.isLetter()) {
                    sb.append(if (startOfWord) ch.uppercaseChar() else ch.lowercaseChar())
                    startOfWord = false
                } else {
                    sb.append(ch)
                    startOfWord = ch == ' ' || ch == '_' || ch == '-' || ch == '.' || ch == '(' || ch == '['
                }
            }
            sb.toString()
        }
    }

    private fun newNameFor(f: File, index: Int, count: Int, o: RenameOptions): String {
        val (base, ext) = splitName(f)
        return when (o.mode) {
            RenameMode.TEMPLATE -> {
                val value = o.start.coerceAtLeast(0).toLong() + index.toLong() * o.step.coerceAtLeast(0)
                val width = if (o.digits > 0) o.digits else (o.start.coerceAtLeast(0).toLong() + (count - 1).toLong() * o.step.coerceAtLeast(0)).toString().length
                val counter = value.toString().padStart(width, '0')
                val modified = f.lastModified()
                val name = expand(o.template) { t ->
                    when (t.lowercase()) {
                        "name" -> base
                        "n" -> counter
                        "date" -> fmtDate("yyyy-MM-dd", modified)
                        "time" -> fmtDate("HH-mm-ss", modified)
                        "parent" -> f.parentFile?.name ?: ""
                        else -> null
                    }
                }
                name + ext
            }
            RenameMode.REPLACE -> {
                val target = if (o.includeExt) base + ext else base
                val replaced = if (o.find.isEmpty()) {
                    target
                } else if (o.regex) {
                    try {
                        Regex(o.find, if (o.matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)).replace(target, o.replaceWith)
                    } catch (e: Exception) {
                        target
                    }
                } else {
                    target.replace(o.find, o.replaceWith, ignoreCase = !o.matchCase)
                }
                if (o.includeExt) replaced else replaced + ext
            }
            RenameMode.CASE -> {
                val e = when (o.extCase) {
                    ExtCase.KEEP -> ext
                    ExtCase.LOWER -> ext.lowercase()
                    ExtCase.UPPER -> ext.uppercase()
                }
                applyCase(base, o.caseStyle) + e
            }
            RenameMode.ADD -> o.prefix + base + o.suffix + ext
        }
    }

    private fun invalid(name: String): Boolean =
        name.isBlank() || name == "." || name == ".." || name.contains('/') || name.contains('\u0000') ||
            name.toByteArray(Charsets.UTF_8).size > 255

    /** Строит план переименования: новое имя и состояние (можно / без изменений / конфликт) для каждого файла. */
    fun plan(files: List<File>, o: RenameOptions): List<RenamePlanItem> {
        val names = files.mapIndexed { i, f -> newNameFor(f, i, files.size, o) }
        val sources = files.map { it.path.lowercase() }.toHashSet()

        // сколько раз каждое итоговое имя встречается в своей папке (неизменённые файлы тоже занимают своё имя)
        val taken = HashMap<String, Int>()
        for (i in files.indices) {
            val key = (files[i].parent ?: "") + "/" + names[i].lowercase()
            taken[key] = (taken[key] ?: 0) + 1
        }

        return files.mapIndexed { i, f ->
            val n = names[i]
            val status = when {
                invalid(n) -> RenameStatus.INVALID
                n == f.name -> RenameStatus.UNCHANGED
                (taken[(f.parent ?: "") + "/" + n.lowercase()] ?: 0) > 1 -> RenameStatus.DUPLICATE
                else -> {
                    val target = File(f.parentFile, n)
                    val sameFileDifferentCase = n.equals(f.name, ignoreCase = true)
                    if (!sameFileDifferentCase && target.exists() && target.path.lowercase() !in sources) {
                        RenameStatus.EXISTS
                    } else {
                        RenameStatus.OK
                    }
                }
            }
            RenamePlanItem(f, n, status)
        }
    }

    /**
     * Выполняет переименование. Если чьё-то новое имя совпадает со старым именем другого файла набора
     * (сдвиг, обмен, смена регистра), сначала все файлы получают временные имена. Возвращает (переименовано, ошибок).
     */
    fun execute(items: List<RenamePlanItem>): Pair<Int, Int> {
        val todo = items.filter { it.status == RenameStatus.OK }
        if (todo.isEmpty()) return 0 to 0
        val oldPaths = todo.map { it.file.path.lowercase() }.toHashSet()
        val needTemp = todo.any { File(it.file.parentFile, it.newName).path.lowercase() in oldPaths }

        var renamed = 0
        var failed = 0
        if (needTemp) {
            val temps = ArrayList<Pair<RenamePlanItem, File>>()
            for ((i, it) in todo.withIndex()) {
                val tmp = File(it.file.parentFile, ".gryph-rn-$i-${System.nanoTime()}")
                if (it.file.renameTo(tmp)) temps.add(it to tmp) else failed++
            }
            for ((item, tmp) in temps) {
                val target = File(item.file.parentFile, item.newName)
                if (tmp.renameTo(target)) {
                    renamed++
                } else {
                    failed++
                    tmp.renameTo(item.file)
                }
            }
        } else {
            for (it in todo) {
                if (it.file.renameTo(File(it.file.parentFile, it.newName))) renamed++ else failed++
            }
        }
        return renamed to failed
    }
}
