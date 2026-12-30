/*
 * Copyright (c) 2026 Ronova
 * EditorSupport.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.ui.editor

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

// ------------------------------------------------------------------------------------------------
// Строки
// ------------------------------------------------------------------------------------------------

/** Смещения начала каждой строки (текст нормализован: переводы строки только «\n»). */
fun lineStartsOf(t: String): IntArray {
    var n = 1
    for (ch in t) if (ch == '\n') n++
    val a = IntArray(n)
    var k = 1
    for (i in t.indices) if (t[i] == '\n') a[k++] = i + 1
    return a
}

/** Номер строки (с нуля), в которой лежит смещение [offset]. */
fun lineIndexOf(starts: IntArray, offset: Int): Int {
    var lo = 0
    var hi = starts.size - 1
    while (lo < hi) {
        val mid = (lo + hi + 1) ushr 1
        if (starts[mid] <= offset) lo = mid else hi = mid - 1
    }
    return lo
}

fun maxLineLength(starts: IntArray, textLength: Int): Int {
    var best = 0
    for (i in starts.indices) {
        val end = if (i + 1 < starts.size) starts[i + 1] - 1 else textLength
        val len = end - starts[i]
        if (len > best) best = len
    }
    return best
}

// ------------------------------------------------------------------------------------------------
// Поиск
// ------------------------------------------------------------------------------------------------

const val MAX_MATCHES = 20000

class Matches(
    val text: String,
    val starts: IntArray,
    val ends: IntArray,
    val count: Int,
    val invalidRegex: Boolean,
) {
    /** Первое совпадение, которое начинается не раньше [offset]; -1, если таких нет. */
    fun firstAtOrAfter(offset: Int): Int {
        var lo = 0
        var hi = count
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (starts[mid] < offset) lo = mid + 1 else hi = mid
        }
        return if (lo < count) lo else -1
    }

    /** Первое совпадение, которое заканчивается правее [pos]. */
    fun firstEndingAfter(pos: Int): Int {
        var lo = 0
        var hi = count
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (ends[mid] <= pos) lo = mid + 1 else hi = mid
        }
        return lo
    }
}

fun findMatches(text: String, query: String, caseSensitive: Boolean, regex: Boolean): Matches {
    var starts = IntArray(64)
    var ends = IntArray(64)
    var n = 0
    fun push(a: Int, b: Int) {
        if (n == starts.size) {
            starts = starts.copyOf(n * 2)
            ends = ends.copyOf(n * 2)
        }
        starts[n] = a
        ends[n] = b
        n++
    }
    if (query.isEmpty()) return Matches(text, starts, ends, 0, false)
    if (regex) {
        val options = if (caseSensitive) setOf(RegexOption.MULTILINE) else setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)
        val re = try {
            Regex(query, options)
        } catch (e: Exception) {
            return Matches(text, IntArray(0), IntArray(0), 0, true)
        }
        for (m in re.findAll(text)) {
            if (m.range.isEmpty()) continue
            push(m.range.first, m.range.last + 1)
            if (n >= MAX_MATCHES) break
        }
    } else {
        var from = 0
        while (n < MAX_MATCHES) {
            val i = text.indexOf(query, from, ignoreCase = !caseSensitive)
            if (i < 0) break
            push(i, i + query.length)
            from = i + query.length
        }
    }
    return Matches(text, starts, ends, n, false)
}

// ------------------------------------------------------------------------------------------------
// Цвета и подсветка
// ------------------------------------------------------------------------------------------------

class EditorPalette(val dark: Boolean, val text: Color, val gutter: Color) {
    private val matchBg: Color = if (dark) Color(0x66FFC107) else Color(0x80FFD54F)
    private val currentBg: Color = if (dark) Color(0xAAFF9800) else Color(0xCCFF9800)
    val lineHighlight: Color = text.copy(alpha = 0.08f)
    val styles: Array<SpanStyle> = Array(Tok.values().size) { SpanStyle(color = tokColor(Tok.values()[it], dark)) }
    val matchStyle = SpanStyle(background = matchBg)
    val currentStyle = SpanStyle(background = currentBg)
}

/** Одна строка с цветами и подсвеченными совпадениями поиска (для режима просмотра). */
fun lineAnnotated(
    text: String,
    s: Int,
    e: Int,
    spans: Spans?,
    mm: Matches?,
    current: Int,
    pal: EditorPalette,
): AnnotatedString {
    if (e <= s) return AnnotatedString(" ")
    val b = AnnotatedString.Builder(text.substring(s, e))
    if (spans != null) {
        var i = spans.firstEndingAfter(s)
        while (i < spans.size && spans.start(i) < e) {
            val a = maxOf(spans.start(i), s) - s
            val z = minOf(spans.end(i), e) - s
            if (z > a) b.addStyle(pal.styles[spans.tok(i).ordinal], a, z)
            i++
        }
    }
    if (mm != null && mm.text === text && mm.count > 0) {
        var i = mm.firstEndingAfter(s)
        while (i < mm.count && mm.starts[i] < e) {
            val a = maxOf(mm.starts[i], s) - s
            val z = minOf(mm.ends[i], e) - s
            if (z > a) b.addStyle(if (i == current) pal.currentStyle else pal.matchStyle, a, z)
            i++
        }
    }
    return b.toAnnotatedString()
}

/** Подсветка синтаксиса и совпадений поиска внутри поля редактирования (длина текста не меняется). */
class SyntaxTransformation(
    private val spans: Spans?,
    private val mm: Matches?,
    private val current: Int,
    private val pal: EditorPalette,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (spans == null && mm == null) return TransformedText(text, OffsetMapping.Identity)
        val len = text.length
        val b = AnnotatedString.Builder(text)
        if (spans != null) {
            for (i in 0 until spans.size) {
                val a = spans.start(i)
                if (a >= len) break
                b.addStyle(pal.styles[spans.tok(i).ordinal], a, minOf(spans.end(i), len))
            }
        }
        if (mm != null && mm.text.length == len) {
            for (i in 0 until mm.count) {
                b.addStyle(if (i == current) pal.currentStyle else pal.matchStyle, mm.starts[i], mm.ends[i])
            }
        }
        return TransformedText(b.toAnnotatedString(), OffsetMapping.Identity)
    }
}

// ------------------------------------------------------------------------------------------------
// Отмена / повтор
// ------------------------------------------------------------------------------------------------

class UndoStack {
    private val undoList = ArrayList<TextFieldValue>()
    private val redoList = ArrayList<TextFieldValue>()
    private var lastPush = 0L
    private var chars = 0L

    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    /** Запоминает состояние [old] перед правкой. Быстрые подряд идущие правки (набор слова) склеиваются в одну. */
    fun record(old: TextFieldValue, coalesce: Boolean) {
        val now = SystemClock.uptimeMillis()
        val merge = coalesce && undoList.isNotEmpty() && now - lastPush < 700
        if (!merge) {
            undoList.add(old)
            chars += old.text.length
            while (undoList.size > 300 || chars > 30_000_000L) {
                chars -= undoList.removeAt(0).text.length
            }
        }
        lastPush = now
        redoList.clear()
        sync()
    }

    fun undo(current: TextFieldValue): TextFieldValue? {
        if (undoList.isEmpty()) return null
        redoList.add(current)
        val v = undoList.removeAt(undoList.lastIndex)
        chars -= v.text.length
        lastPush = 0L
        sync()
        return v
    }

    fun redo(current: TextFieldValue): TextFieldValue? {
        if (redoList.isEmpty()) return null
        undoList.add(current)
        chars += current.text.length
        val v = redoList.removeAt(redoList.lastIndex)
        lastPush = 0L
        sync()
        return v
    }

    fun clear() {
        undoList.clear()
        redoList.clear()
        chars = 0L
        lastPush = 0L
        sync()
    }

    private fun sync() {
        canUndo = undoList.isNotEmpty()
        canRedo = redoList.isNotEmpty()
    }
}

// ------------------------------------------------------------------------------------------------
// Отступы
// ------------------------------------------------------------------------------------------------

/** Чем файл отбивает отступы: табом или пробелами (определяем по первым строкам). */
fun detectIndent(text: String): String {
    var checked = 0
    var minSpaces = Int.MAX_VALUE
    var p = 0
    while (p < text.length && checked < 300) {
        var e = text.indexOf('\n', p)
        if (e < 0) e = text.length
        if (e > p) {
            val c = text[p]
            if (c == '\t') return "\t"
            if (c == ' ') {
                var k = p
                while (k < e && text[k] == ' ') k++
                if (k < e && k - p >= 2) minSpaces = minOf(minSpaces, k - p)
            }
            checked++
        }
        p = e + 1
    }
    return if (minSpaces == Int.MAX_VALUE) "    " else " ".repeat(minSpaces.coerceAtMost(8))
}

/**
 * Автоотступ при Enter: новая строка начинается с отступа предыдущей;
 * после «{», «(», «[» (и «:» для Python/YAML) отступ увеличивается, а закрывающая скобка уходит на свою строку.
 */
fun autoIndent(old: TextFieldValue, new: TextFieldValue, indentUnit: String, smart: Boolean): TextFieldValue {
    val nt = new.text
    if (nt.length != old.text.length + 1) return new
    val sel = new.selection
    if (!sel.collapsed || !old.selection.collapsed) return new
    val p = sel.start
    if (p < 1 || p > nt.length || nt[p - 1] != '\n' || old.selection.start != p - 1) return new
    val lineStart = if (p >= 2) nt.lastIndexOf('\n', p - 2) + 1 else 0
    val prev = nt.substring(lineStart, p - 1)
    val indent = prev.takeWhile { it == ' ' || it == '\t' }
    val last = prev.trimEnd().lastOrNull()
    val opens = smart && (last == '{' || last == '(' || last == '[' || last == ':')
    val extra = if (opens) indentUnit else ""
    val after = if (p < nt.length) nt[p] else '\u0000'
    val closes = opens && (after == '}' || after == ')' || after == ']')
    val insert = indent + extra + (if (closes) "\n" + indent else "")
    if (insert.isEmpty()) return new
    val t = nt.substring(0, p) + insert + nt.substring(p)
    return TextFieldValue(t, TextRange(p + indent.length + extra.length))
}
