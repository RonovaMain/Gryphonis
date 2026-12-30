/*
 * Copyright (c) 2026 Ronova
 * Syntax.kt is part of Gryphonis.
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

import androidx.compose.ui.graphics.Color

/** Виды подсвечиваемых кусков текста. Цвета — как в VS Code (Dark+ / Light+). */
enum class Tok {
    COMMENT, STRING, NUMBER, KEYWORD, CONTROL, TYPE, FUNCTION, PROPERTY, ANNOTATION,
    TAG, ATTR, CONSTANT, HEADING, ERROR, WARN, OK, MUTED,
}

private val DARK_COLORS = mapOf(
    Tok.COMMENT to 0xFF6A9955, Tok.STRING to 0xFFCE9178, Tok.NUMBER to 0xFFB5CEA8, Tok.KEYWORD to 0xFF569CD6,
    Tok.CONTROL to 0xFFC586C0, Tok.TYPE to 0xFF4EC9B0, Tok.FUNCTION to 0xFFDCDCAA, Tok.PROPERTY to 0xFF9CDCFE,
    Tok.ANNOTATION to 0xFFDCDCAA, Tok.TAG to 0xFF569CD6, Tok.ATTR to 0xFF9CDCFE, Tok.CONSTANT to 0xFF4FC1FF,
    Tok.HEADING to 0xFF569CD6, Tok.ERROR to 0xFFF48771, Tok.WARN to 0xFFCCA700, Tok.OK to 0xFF89D185,
    Tok.MUTED to 0xFF858585,
)
private val LIGHT_COLORS = mapOf(
    Tok.COMMENT to 0xFF008000, Tok.STRING to 0xFFA31515, Tok.NUMBER to 0xFF098658, Tok.KEYWORD to 0xFF0000FF,
    Tok.CONTROL to 0xFFAF00DB, Tok.TYPE to 0xFF267F99, Tok.FUNCTION to 0xFF795E26, Tok.PROPERTY to 0xFF001080,
    Tok.ANNOTATION to 0xFF795E26, Tok.TAG to 0xFF800000, Tok.ATTR to 0xFFE50000, Tok.CONSTANT to 0xFF0070C1,
    Tok.HEADING to 0xFF800000, Tok.ERROR to 0xFFE51400, Tok.WARN to 0xFF946F00, Tok.OK to 0xFF388A34,
    Tok.MUTED to 0xFF767676,
)

/** Цвет вида [tok] для тёмной или светлой темы. */
fun tokColor(tok: Tok, dark: Boolean): Color = Color(((if (dark) DARK_COLORS else LIGHT_COLORS)[tok] ?: 0xFF888888))

/** Отсортированный список неперекрывающихся кусков: (начало, конец, вид). Компактно, в массиве. */
class Spans {
    private var data = IntArray(768)
    var size = 0
        private set

    fun add(start: Int, end: Int, tok: Tok) {
        if (end <= start) return
        if (size * 3 + 3 > data.size) data = data.copyOf(data.size * 2)
        data[size * 3] = start
        data[size * 3 + 1] = end
        data[size * 3 + 2] = tok.ordinal
        size++
    }

    fun start(i: Int): Int = data[i * 3]
    fun end(i: Int): Int = data[i * 3 + 1]
    fun tok(i: Int): Tok = TOKS[data[i * 3 + 2]]

    /** Индекс первого куска, который заканчивается правее [pos] (бинарный поиск). */
    fun firstEndingAfter(pos: Int): Int {
        var lo = 0
        var hi = size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (data[mid * 3 + 1] <= pos) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private companion object {
        val TOKS = Tok.values()
    }
}

enum class Lang(val label: String) {
    PLAIN("Plain text"), KOTLIN("Kotlin"), JAVA("Java"), JAVASCRIPT("JavaScript"), TYPESCRIPT("TypeScript"),
    C("C"), CPP("C++"), CSHARP("C#"), GO("Go"), RUST("Rust"), PHP("PHP"), SWIFT("Swift"), DART("Dart"),
    PYTHON("Python"), RUBY("Ruby"), LUA("Lua"), SHELL("Shell"), BATCH("Batch"), SQL("SQL"), JSON("JSON"),
    XML("XML / HTML"), CSS("CSS"), YAML("YAML"), CONFIG("INI / Properties / TOML"), MARKDOWN("Markdown"), LOG("Log"),
}

// ------------------------------------------------------------------------------------------------
// Определение языка
// ------------------------------------------------------------------------------------------------

private val EXT_LANG: Map<String, Lang> = HashMap<String, Lang>().also { m ->
    fun reg(lang: Lang, exts: String) {
        for (e in exts.split(' ')) if (e.isNotEmpty()) m[e] = lang
    }
    reg(Lang.KOTLIN, "kt kts gradle")
    reg(Lang.JAVA, "java scala aidl groovy")
    reg(Lang.JAVASCRIPT, "js mjs cjs jsx")
    reg(Lang.TYPESCRIPT, "ts tsx")
    reg(Lang.C, "c h m mm")
    reg(Lang.CPP, "cc cxx cpp hh hpp hxx ino")
    reg(Lang.CSHARP, "cs")
    reg(Lang.GO, "go")
    reg(Lang.RUST, "rs")
    reg(Lang.PHP, "php")
    reg(Lang.SWIFT, "swift")
    reg(Lang.DART, "dart")
    reg(Lang.PYTHON, "py pyw")
    reg(Lang.RUBY, "rb")
    reg(Lang.LUA, "lua")
    reg(Lang.SHELL, "sh bash zsh fish ps1 pl pm mk make cmake dockerfile")
    reg(Lang.BATCH, "bat cmd")
    reg(Lang.SQL, "sql")
    reg(Lang.JSON, "json json5 jsonl")
    reg(Lang.XML, "xml html htm xhtml svg xaml xsl xslt plist vue svelte csproj iml tpl ejs hbs")
    reg(Lang.CSS, "css scss sass less")
    reg(Lang.YAML, "yml yaml")
    reg(Lang.CONFIG, "ini conf cfg toml properties env gitignore gitattributes editorconfig desktop service pro list reg rc")
    reg(Lang.MARKDOWN, "md markdown")
    reg(Lang.LOG, "log")
}

/** Расширения, которые заведомо «просто текст»: подсветку по содержимому для них не включаем. */
private val PLAIN_EXT = setOf("txt", "csv", "tsv", "srt", "vtt", "ass", "ssa", "sub", "lrc", "nfo", "rst", "tex", "bib", "diff", "patch", "m3u", "m3u8", "pls", "cue")

private val NAME_LANG = mapOf(
    "makefile" to Lang.SHELL, "dockerfile" to Lang.SHELL, "cmakelists.txt" to Lang.SHELL,
    "gemfile" to Lang.RUBY, "procfile" to Lang.CONFIG, ".bashrc" to Lang.SHELL, ".zshrc" to Lang.SHELL,
    ".profile" to Lang.SHELL, "license" to Lang.PLAIN, "readme" to Lang.PLAIN,
)

/** Язык по имени файла, а для неизвестных расширений — по содержимому (шебанг, JSON, XML, похожесть на код). */
fun detectLang(fileName: String, text: String): Lang {
    val name = fileName.lowercase()
    NAME_LANG[name]?.let { return it }
    val ext = name.substringAfterLast('.', "")
    if (ext.isNotEmpty()) {
        EXT_LANG[ext]?.let { return it }
        if (ext in PLAIN_EXT) return Lang.PLAIN
    }
    return sniffLang(text.take(6000))
}

private val CONFIG_LINE = Regex("""^\s*[\w.\-]+\s*=""")
private val YAML_LINE = Regex("""^\s*(- )?[\w.\-]+:(\s|$)""")
private val PY_DEF = Regex("""(?m)^\s*(def|class)\s+\w+.*:\s*$""")
private val KT_DEF = Regex("""(?m)^\s*(fun|val|var|object|data class)\s""")
private val XML_START = Regex("""^<[A-Za-z][\w:\-]*[\s>/]""")

private fun sniffLang(head: String): Lang {
    val s = head.trimStart()
    if (s.isEmpty()) return Lang.PLAIN
    if (s.startsWith("#!")) {
        val first = s.lineSequence().first()
        return when {
            "python" in first -> Lang.PYTHON
            "node" in first || "deno" in first -> Lang.JAVASCRIPT
            "php" in first -> Lang.PHP
            "ruby" in first -> Lang.RUBY
            "lua" in first -> Lang.LUA
            else -> Lang.SHELL
        }
    }
    if (s.startsWith("<?php")) return Lang.PHP
    if (s.startsWith("<?xml") || s.startsWith("<!DOCTYPE", ignoreCase = true) || s.startsWith("<html", ignoreCase = true)) return Lang.XML
    if ((s.startsWith("{") || s.startsWith("[")) && (s.contains("\":") || s.contains("\","))) return Lang.JSON
    if (XML_START.containsMatchIn(s) && (s.contains("</") || s.contains("/>"))) return Lang.XML
    if (head.contains("#include <") || head.contains("#include \"")) return Lang.C
    if (PY_DEF.containsMatchIn(head)) return Lang.PYTHON
    if (KT_DEF.containsMatchIn(head) && head.contains('{')) return Lang.KOTLIN
    if (head.contains("public class ") || head.contains("import java.")) return Lang.JAVA
    if ((head.contains("function ") || head.contains("=> ") || head.contains("const ")) && head.contains(';')) return Lang.JAVASCRIPT

    val lines = head.lineSequence().map { it.trimEnd() }.filter { it.isNotBlank() }.take(80).toList()
    if (lines.size >= 3) {
        val semi = lines.count { it.endsWith(";") }
        val braces = head.count { it == '{' || it == '}' }
        if (semi >= 3 && braces >= 2) return Lang.JAVA
        val cfg = lines.count { CONFIG_LINE.containsMatchIn(it) || it.trimStart().startsWith("#") || it.trimStart().startsWith("[") }
        if (cfg * 10 >= lines.size * 7 && lines.count { CONFIG_LINE.containsMatchIn(it) } >= 2) return Lang.CONFIG
        if (lines.count { YAML_LINE.containsMatchIn(it) } * 10 >= lines.size * 7) return Lang.YAML
    }
    return Lang.PLAIN
}

// ------------------------------------------------------------------------------------------------
// Универсальный разбор «кода»
// ------------------------------------------------------------------------------------------------

private fun kw(text: String): Set<String> = text.split(' ').filter { it.isNotEmpty() }.toHashSet()

private class CodeDef(
    val line: List<String> = emptyList(),
    val blockStart: String? = null,
    val blockEnd: String? = null,
    val quotes: String = "\"'",
    val multiQuotes: String = "",
    val triple: Boolean = false,
    val keywords: Set<String> = emptySet(),
    val control: Set<String> = emptySet(),
    val constants: Set<String> = emptySet(),
    val types: Set<String> = emptySet(),
    val ignoreCase: Boolean = false,
    val capTypes: Boolean = true,
    val annotations: Boolean = false,
    val directives: Boolean = false,
    val dollarVars: Boolean = false,
    val percentVars: Boolean = false,
    val jsonKeys: Boolean = false,
)

private val KOTLIN = CodeDef(
    line = listOf("//"), blockStart = "/*", blockEnd = "*/", triple = true, annotations = true,
    keywords = kw("as class companion const constructor crossinline data enum external fun get in infix init inline inner interface internal is lateinit noinline object open operator out override package private protected public reified sealed set suspend tailrec typealias val var vararg where abstract final annotation actual expect by dynamic value import def"),
    control = kw("if else when for while do return break continue throw try catch finally"),
    constants = kw("true false null this super it"),
)
private val JAVA = CodeDef(
    line = listOf("//"), blockStart = "/*", blockEnd = "*/", annotations = true,
    keywords = kw("abstract assert boolean byte char class double enum extends final float implements import instanceof int interface long native new package private protected public short static strictfp synchronized transient void volatile var record sealed permits def val lazy object trait"),
    control = kw("if else switch case default for while do return break continue throw throws try catch finally"),
    constants = kw("true false null this super"),
)
private val JS_KW = "var let const function class extends new typeof instanceof void delete in of async await yield static get set import export from as default constructor with debugger"
private val JAVASCRIPT = CodeDef(
    line = listOf("//"), blockStart = "/*", blockEnd = "*/", multiQuotes = "`",
    keywords = kw(JS_KW),
    control = kw("if else switch case for while do return break continue throw try catch finally"),
    constants = kw("true false null undefined this super NaN Infinity"),
)
private val TYPESCRIPT = CodeDef(
    line = listOf("//"), blockStart = "/*", blockEnd = "*/", multiQuotes = "`", annotations = true,
    keywords = kw("$JS_KW interface type enum implements namespace declare abstract readonly private protected public keyof infer is any unknown never module satisfies override"),
    control = kw("if else switch case for while do return break continue throw try catch finally"),
    constants = kw("true false null undefined this super NaN Infinity"),
    types = kw("string number boolean object symbol bigint void"),
)
private val C_KW = "auto char const double enum extern float inline int long register restrict short signed sizeof static struct typedef union unsigned void volatile bool _Bool size_t"
private val C_LANG = CodeDef(
    line = listOf("//"), blockStart = "/*", blockEnd = "*/", directives = true,
    keywords = kw(C_KW),
    control = kw("if else switch case default for while do return break continue goto"),
    constants = kw("true false NULL"),
)
private val CPP = CodeDef(
    line = listOf("//"), blockStart = "/*", blockEnd = "*/", directives = true,
    keywords = kw("$C_KW class namespace template typename public private protected virtual override final new delete using this operator explicit friend mutable constexpr noexcept decltype thread_local concept requires static_cast dynamic_cast reinterpret_cast const_cast"),
    control = kw("if else switch case default for while do return break continue goto try catch throw co_await co_return co_yield"),
    constants = kw("true false NULL nullptr this"),
)
private val CSHARP = CodeDef(
    line = listOf("//"), blockStart = "/*", blockEnd = "*/", directives = true,
    keywords = kw("abstract as base bool byte char checked class const decimal delegate double enum event explicit extern fixed float implicit in int interface internal is lock long namespace new object operator out override params private protected public readonly ref sbyte sealed short sizeof stackalloc static string struct uint ulong unchecked unsafe ushort using var virtual void volatile async await partial record init get set value yield where"),
    control = kw("if else switch case default for foreach while do return break continue goto throw try catch finally"),
    constants = kw("true false null this"),
)
private val GO = CodeDef(
    line = listOf("//"), blockStart = "/*", blockEnd = "*/", multiQuotes = "`",
    keywords = kw("func interface map struct chan package const type import var"),
    control = kw("if else for switch case default return break continue goto go defer select range fallthrough"),
    constants = kw("true false nil iota"),
    types = kw("string int int8 int16 int32 int64 uint uint8 uint16 uint32 uint64 uintptr float32 float64 complex64 complex128 bool byte rune error any"),
)
private val RUST = CodeDef(
    line = listOf("//"), blockStart = "/*", blockEnd = "*/", quotes = "\"", directives = true,
    keywords = kw("as async await const crate dyn enum extern fn impl in let mod move mut pub ref self Self static struct super trait type unsafe use where"),
    control = kw("if else match loop while for return break continue"),
    constants = kw("true false"),
    types = kw("i8 i16 i32 i64 i128 isize u8 u16 u32 u64 u128 usize f32 f64 bool char str"),
)
private val PHP = CodeDef(
    line = listOf("//", "#"), blockStart = "/*", blockEnd = "*/", dollarVars = true,
    keywords = kw("abstract and array as callable class clone const declare echo empty eval exit extends final fn function global implements include include_once instanceof insteadof interface isset list namespace new or print private protected public readonly require require_once static trait unset use var xor"),
    control = kw("if else elseif switch case default for foreach while do return break continue throw try catch finally goto match yield"),
    constants = kw("true false null TRUE FALSE NULL self parent this"),
)
private val SWIFT = CodeDef(
    line = listOf("//"), blockStart = "/*", blockEnd = "*/", annotations = true, triple = true,
    keywords = kw("associatedtype class deinit enum extension fileprivate func import init inout internal let open operator private protocol public rethrows static struct subscript typealias var async await actor some any final lazy mutating nonmutating override required weak unowned convenience indirect get set willSet didSet in is as throws"),
    control = kw("break case catch continue default defer do else fallthrough for guard if repeat return switch throw try where while"),
    constants = kw("true false nil self super Self"),
)
private val DART = CodeDef(
    line = listOf("//"), blockStart = "/*", blockEnd = "*/", annotations = true, triple = true,
    keywords = kw("abstract as async await class const covariant deferred dynamic enum export extends extension external factory final function get hide implements import in interface is late library mixin on operator part required rethrow set show static sync typedef var void with yield"),
    control = kw("if else for while do switch case default return break continue throw try catch finally assert"),
    constants = kw("true false null this super"),
    types = kw("int double num bool String List Map Set Object Future Stream"),
)
private val PYTHON = CodeDef(
    line = listOf("#"), triple = true, annotations = true,
    keywords = kw("and as assert async await class def del from global import in is lambda nonlocal not or pass with yield"),
    control = kw("if elif else for while return break continue try except finally raise match case"),
    constants = kw("True False None self cls"),
    types = kw("int str float bool list dict set tuple bytes object type range complex frozenset bytearray"),
)
private val RUBY = CodeDef(
    line = listOf("#"),
    keywords = kw("alias and begin class def defined do end ensure module next not or redo rescue retry then undef until when yield"),
    control = kw("if elsif else unless case while for return break"),
    constants = kw("true false nil self super"),
)
private val LUA = CodeDef(
    line = listOf("--"), blockStart = "--[[", blockEnd = "]]", capTypes = false,
    keywords = kw("and function in local not or"),
    control = kw("if then else elseif end for while do repeat until return break goto"),
    constants = kw("true false nil"),
)
private val SHELL = CodeDef(
    line = listOf("#"), quotes = "\"'`", dollarVars = true, capTypes = false,
    keywords = kw("function in select time coproc declare local export readonly unset alias source set shift trap exit eval exec cd echo printf read test"),
    control = kw("if then elif else fi for while until do done case esac return break continue"),
)
private val BATCH = CodeDef(
    line = listOf("::", "REM ", "rem ", "@REM ", "@rem "), quotes = "\"", percentVars = true, ignoreCase = true, capTypes = false,
    keywords = kw("echo set setlocal endlocal enabledelayedexpansion start pushd popd cd copy move del mkdir rmdir type pause title cls exit not exist defined errorlevel"),
    control = kw("if else goto call for in do"),
)
private val SQL = CodeDef(
    line = listOf("--"), blockStart = "/*", blockEnd = "*/", quotes = "\"'`", ignoreCase = true, capTypes = false,
    keywords = kw("select from where insert into values update set delete create alter drop table index view database schema primary key foreign references unique default not null auto_increment join inner left right outer full cross on as group by order having limit offset union all distinct and or in is like between exists case when then else end asc desc with begin commit rollback transaction truncate grant revoke constraint check column add if replace trigger procedure function returns return declare cursor"),
    constants = kw("true false null"),
    types = kw("int integer bigint smallint tinyint varchar char text date datetime timestamp boolean float double decimal numeric blob real"),
)
private val JSON = CodeDef(
    quotes = "\"", jsonKeys = true, capTypes = false,
    constants = kw("true false null"),
)

private fun defFor(lang: Lang): CodeDef? = when (lang) {
    Lang.KOTLIN -> KOTLIN
    Lang.JAVA -> JAVA
    Lang.JAVASCRIPT -> JAVASCRIPT
    Lang.TYPESCRIPT -> TYPESCRIPT
    Lang.C -> C_LANG
    Lang.CPP -> CPP
    Lang.CSHARP -> CSHARP
    Lang.GO -> GO
    Lang.RUST -> RUST
    Lang.PHP -> PHP
    Lang.SWIFT -> SWIFT
    Lang.DART -> DART
    Lang.PYTHON -> PYTHON
    Lang.RUBY -> RUBY
    Lang.LUA -> LUA
    Lang.SHELL -> SHELL
    Lang.BATCH -> BATCH
    Lang.SQL -> SQL
    Lang.JSON -> JSON
    else -> null
}

private fun isIdentChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'

/** Следующий непробельный символ в той же строке (пробелы и табы пропускаем). */
private fun nextSignificant(t: String, from: Int, to: Int): Char {
    var k = from
    while (k < to && (t[k] == ' ' || t[k] == '\t')) k++
    return if (k < to) t[k] else '\u0000'
}

private fun tokenizeCode(t: String, from: Int, to: Int, d: CodeDef, out: Spans) {
    val blockStart = d.blockStart
    val blockEnd = d.blockEnd
    var i = from
    while (i < to) {
        val c = t[i]
        if (c == ' ' || c == '\n' || c == '\t' || c == '\r') {
            i++
            continue
        }
        // блочный комментарий
        if (blockStart != null && blockEnd != null && t.startsWith(blockStart, i)) {
            val close = t.indexOf(blockEnd, i + blockStart.length)
            val end = if (close < 0 || close + blockEnd.length > to) to else close + blockEnd.length
            out.add(i, end, Tok.COMMENT)
            i = end
            continue
        }
        // строчный комментарий
        var isLine = false
        for (m in d.line) {
            if (t.startsWith(m, i)) {
                isLine = true
                break
            }
        }
        if (isLine) {
            var end = t.indexOf('\n', i)
            if (end < 0 || end > to) end = to
            out.add(i, end, Tok.COMMENT)
            i = end
            continue
        }
        // строки
        val multi = d.multiQuotes.indexOf(c) >= 0
        if (multi || d.quotes.indexOf(c) >= 0) {
            var e: Int
            if (d.triple && i + 2 < to && t[i + 1] == c && t[i + 2] == c) {
                val close = t.indexOf("$c$c$c", i + 3)
                e = if (close < 0 || close + 3 > to) to else close + 3
            } else {
                e = i + 1
                while (e < to) {
                    val ch = t[e]
                    if (ch == '\\' && e + 1 < to) {
                        e += 2
                        continue
                    }
                    if (ch == c) {
                        e++
                        break
                    }
                    if (ch == '\n' && !multi) break
                    e++
                }
                if (e > to) e = to
            }
            var tok = Tok.STRING
            if (d.jsonKeys && nextSignificant(t, e, to) == ':') tok = Tok.PROPERTY
            out.add(i, e, tok)
            i = e
            continue
        }
        // числа
        if (c.isDigit() || (c == '.' && i + 1 < to && t[i + 1].isDigit())) {
            var e = i + 1
            while (e < to) {
                val ch = t[e]
                if (ch == '.') {
                    if (e + 1 < to && t[e + 1].isDigit()) {
                        e++
                        continue
                    }
                    break
                }
                if (ch.isLetterOrDigit() || ch == '_') e++ else break
            }
            out.add(i, e, Tok.NUMBER)
            i = e
            continue
        }
        // @Аннотация / декоратор
        if (c == '@' && d.annotations && i + 1 < to && t[i + 1].isLetter()) {
            var e = i + 1
            while (e < to && (isIdentChar(t[e]) || t[e] == '.')) e++
            out.add(i, e, Tok.ANNOTATION)
            i = e
            continue
        }
        // #include, #define, #[derive(...)]
        if (c == '#' && d.directives) {
            if (i + 1 < to && t[i + 1] == '[') {
                var e = t.indexOf(']', i)
                e = if (e < 0 || e > to) to else e + 1
                out.add(i, e, Tok.ANNOTATION)
                i = e
                continue
            }
            var e = i + 1
            while (e < to && (t[e] == ' ' || t[e] == '\t')) e++
            val ws = e
            while (e < to && t[e].isLetter()) e++
            if (e > ws) {
                out.add(i, e, Tok.CONTROL)
                val name = t.substring(ws, e)
                if (name == "include" || name == "import") {
                    var k = e
                    while (k < to && (t[k] == ' ' || t[k] == '\t')) k++
                    if (k < to && t[k] == '<') {
                        var close = t.indexOf('>', k)
                        if (close < 0 || close > to || t.indexOf('\n', k).let { it in 0 until close }) close = -1
                        if (close > 0) {
                            out.add(k, close + 1, Tok.STRING)
                            e = close + 1
                        }
                    }
                }
                i = e
                continue
            }
        }
        // $переменная (shell, php)
        if (c == '$' && d.dollarVars) {
            var e = i + 1
            if (e < to && t[e] == '{') {
                val close = t.indexOf('}', e)
                e = if (close < 0 || close > to) to else close + 1
            } else if (e < to && "@?#!*$0123456789".indexOf(t[e]) >= 0) {
                e++
            } else {
                while (e < to && isIdentChar(t[e])) e++
            }
            if (e > i + 1) {
                out.add(i, e, Tok.PROPERTY)
                i = e
                continue
            }
        }
        // %переменная% (batch)
        if (c == '%' && d.percentVars) {
            val close = t.indexOf('%', i + 1)
            val nl = t.indexOf('\n', i)
            if (close > 0 && close < to && (nl < 0 || close < nl)) {
                out.add(i, close + 1, Tok.PROPERTY)
                i = close + 1
                continue
            }
        }
        // идентификаторы и слова
        if (c.isLetter() || c == '_' || c == '$') {
            var e = i + 1
            while (e < to && (isIdentChar(t[e]) || t[e] == '$')) e++
            val w = t.substring(i, e)
            val key = if (d.ignoreCase) w.lowercase() else w
            val afterDot = i > from && t[i - 1] == '.'
            var tok: Tok? = null
            if (!afterDot) {
                tok = when {
                    key in d.control -> Tok.CONTROL
                    key in d.keywords -> Tok.KEYWORD
                    key in d.constants -> Tok.CONSTANT
                    key in d.types -> Tok.TYPE
                    else -> null
                }
            }
            if (tok == null) {
                val next = nextSignificant(t, e, to)
                val isMacro = next == '!' && e + 1 < to && t[e + 1] == '('
                val upper = d.capTypes && w.length > 1 && w[0].isUpperCase()
                val allCaps = w.length > 1 && w.all { it.isUpperCase() || it.isDigit() || it == '_' }
                tok = when {
                    upper && !allCaps -> Tok.TYPE
                    next == '(' || isMacro -> Tok.FUNCTION
                    d.capTypes && allCaps -> Tok.CONSTANT
                    else -> null
                }
            }
            if (tok != null) out.add(i, e, tok)
            i = e
            continue
        }
        i++
    }
}

// ------------------------------------------------------------------------------------------------
// XML / HTML
// ------------------------------------------------------------------------------------------------

private fun isXmlNameChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_' || c == ':' || c == '-' || c == '.'

private fun tokenizeXml(t: String, out: Spans) {
    val n = t.length
    var i = 0
    while (i < n) {
        val lt = t.indexOf('<', i)
        if (lt < 0) break
        i = lt
        if (t.startsWith("<!--", i)) {
            val close = t.indexOf("-->", i + 4)
            val end = if (close < 0) n else close + 3
            out.add(i, end, Tok.COMMENT)
            i = end
            continue
        }
        if (t.startsWith("<![CDATA[", i)) {
            val close = t.indexOf("]]>", i)
            val end = if (close < 0) n else close + 3
            out.add(i, end, Tok.STRING)
            i = end
            continue
        }
        if (t.startsWith("<!", i) || t.startsWith("<?", i)) {
            val close = t.indexOf('>', i)
            val end = if (close < 0) n else close + 1
            out.add(i, end, Tok.KEYWORD)
            i = end
            continue
        }
        var j = i + 1
        var isClosing = false
        if (j < n && t[j] == '/') {
            isClosing = true
            j++
        }
        val nameStart = j
        while (j < n && isXmlNameChar(t[j])) j++
        if (j == nameStart) {
            i++
            continue
        }
        val name = t.substring(nameStart, j)
        out.add(i, j, Tok.TAG)
        var selfClosing = false
        while (j < n) {
            val ch = t[j]
            if (ch == '>') {
                out.add(j, j + 1, Tok.TAG)
                j++
                break
            }
            if (ch == '/' && j + 1 < n && t[j + 1] == '>') {
                out.add(j, j + 2, Tok.TAG)
                selfClosing = true
                j += 2
                break
            }
            if (ch == '<') break
            if (ch.isWhitespace()) {
                j++
                continue
            }
            if (isXmlNameChar(ch)) {
                val s = j
                while (j < n && isXmlNameChar(t[j])) j++
                out.add(s, j, Tok.ATTR)
                while (j < n && t[j].isWhitespace()) j++
                if (j < n && t[j] == '=') {
                    j++
                    while (j < n && t[j].isWhitespace()) j++
                    if (j < n && (t[j] == '"' || t[j] == '\'')) {
                        val q = t[j]
                        val close = t.indexOf(q, j + 1)
                        val end = if (close < 0) n else close + 1
                        out.add(j, end, Tok.STRING)
                        j = end
                    } else {
                        val s2 = j
                        while (j < n && !t[j].isWhitespace() && t[j] != '>' && !(t[j] == '/' && j + 1 < n && t[j + 1] == '>')) j++
                        out.add(s2, j, Tok.STRING)
                    }
                }
                continue
            }
            j++
        }
        if (!isClosing && !selfClosing) {
            val lower = name.lowercase()
            if (lower == "script" || lower == "style") {
                val close = t.indexOf("</$lower", j, ignoreCase = true)
                val end = if (close < 0) n else close
                if (lower == "script") tokenizeCode(t, j, end, JAVASCRIPT, out) else tokenizeCss(t, j, end, out)
                j = end
            }
        }
        i = j
    }
}

// ------------------------------------------------------------------------------------------------
// CSS
// ------------------------------------------------------------------------------------------------

private fun tokenizeCss(t: String, from: Int, to: Int, out: Spans) {
    var i = from
    var depth = 0
    while (i < to) {
        val c = t[i]
        when {
            c.isWhitespace() -> i++
            t.startsWith("/*", i) -> {
                val close = t.indexOf("*/", i + 2)
                val end = if (close < 0 || close + 2 > to) to else close + 2
                out.add(i, end, Tok.COMMENT)
                i = end
            }
            c == '"' || c == '\'' -> {
                var e = i + 1
                while (e < to) {
                    val ch = t[e]
                    if (ch == '\\' && e + 1 < to) {
                        e += 2
                        continue
                    }
                    if (ch == c) {
                        e++
                        break
                    }
                    if (ch == '\n') break
                    e++
                }
                if (e > to) e = to
                out.add(i, e, Tok.STRING)
                i = e
            }
            c == '{' -> {
                depth++
                i++
            }
            c == '}' -> {
                if (depth > 0) depth--
                i++
            }
            c == '@' -> {
                var e = i + 1
                while (e < to && (t[e].isLetter() || t[e] == '-')) e++
                out.add(i, e, Tok.CONTROL)
                i = e
            }
            c == '#' -> {
                var e = i + 1
                while (e < to && (t[e].isLetterOrDigit() || t[e] == '-' || t[e] == '_')) e++
                out.add(i, e, if (depth > 0) Tok.NUMBER else Tok.FUNCTION)
                i = e
            }
            c == '.' && depth == 0 && i + 1 < to && (t[i + 1].isLetter() || t[i + 1] == '_' || t[i + 1] == '-') -> {
                var e = i + 1
                while (e < to && (t[e].isLetterOrDigit() || t[e] == '-' || t[e] == '_')) e++
                out.add(i, e, Tok.FUNCTION)
                i = e
            }
            c.isDigit() || ((c == '.' || c == '-' || c == '+') && i + 1 < to && (t[i + 1].isDigit() || (t[i + 1] == '.' && c != '.'))) -> {
                var e = i + 1
                while (e < to && (t[e].isDigit() || t[e] == '.')) e++
                while (e < to && (t[e].isLetter() || t[e] == '%')) e++
                out.add(i, e, Tok.NUMBER)
                i = e
            }
            c.isLetter() || c == '-' || c == '_' -> {
                var e = i + 1
                while (e < to && (t[e].isLetterOrDigit() || t[e] == '-' || t[e] == '_')) e++
                val next = nextSignificant(t, e, to)
                val tok = when {
                    depth > 0 && next == ':' -> Tok.PROPERTY
                    next == '(' -> Tok.FUNCTION
                    depth == 0 -> Tok.TAG
                    else -> null
                }
                if (tok != null) out.add(i, e, tok)
                i = e
            }
            else -> i++
        }
    }
}

// ------------------------------------------------------------------------------------------------
// INI / properties / TOML / YAML
// ------------------------------------------------------------------------------------------------

private val CONFIG_CONSTANTS = setOf("true", "false", "null", "yes", "no", "on", "off", "none", "nil", "~")

private fun tokenizeConfigValue(t: String, from: Int, to: Int, out: Spans) {
    var i = from
    while (i < to) {
        val c = t[i]
        val boundary = i == from || t[i - 1] == ' ' || t[i - 1] == '\t' || t[i - 1] == ',' || t[i - 1] == '[' || t[i - 1] == '{'
        when {
            c == ' ' || c == '\t' -> i++
            c == '"' || c == '\'' -> {
                var e = i + 1
                while (e < to) {
                    val ch = t[e]
                    if (ch == '\\' && c == '"' && e + 1 < to) {
                        e += 2
                        continue
                    }
                    if (ch == c) {
                        e++
                        break
                    }
                    e++
                }
                if (e > to) e = to
                out.add(i, e, Tok.STRING)
                i = e
            }
            c == '#' && boundary -> {
                out.add(i, to, Tok.COMMENT)
                i = to
            }
            boundary && (c.isDigit() || (c == '-' && i + 1 < to && t[i + 1].isDigit())) -> {
                var e = i + 1
                while (e < to && (t[e].isLetterOrDigit() || t[e] == '.' || t[e] == '_' || t[e] == ':')) e++
                // «1.2.3.4», «10:30», «5s» — число; «2024-01-01»/«abc» дальше не трогаем
                out.add(i, e, Tok.NUMBER)
                i = e
            }
            c.isLetter() || c == '_' || c == '~' -> {
                var e = i + 1
                while (e < to && t[e] != ' ' && t[e] != '\t' && t[e] != ',' && t[e] != ']' && t[e] != '}') e++
                if (boundary && t.substring(i, e).lowercase() in CONFIG_CONSTANTS) out.add(i, e, Tok.CONSTANT)
                i = e
            }
            else -> i++
        }
    }
}

private fun tokenizeConfig(t: String, yaml: Boolean, out: Spans) {
    val n = t.length
    var ls = 0
    while (ls < n) {
        var le = t.indexOf('\n', ls)
        if (le < 0) le = n
        var i = ls
        while (i < le && (t[i] == ' ' || t[i] == '\t')) i++
        if (i < le) {
            val c = t[i]
            if (c == '#' || (!yaml && c == ';')) {
                out.add(i, le, Tok.COMMENT)
            } else if (!yaml && c == '[') {
                val close = t.indexOf(']', i)
                if (close in i until le) {
                    out.add(i, close + 1, Tok.TYPE)
                    if (close + 1 < le) tokenizeConfigValue(t, close + 1, le, out)
                }
            } else if (yaml && (t.startsWith("---", i) || t.startsWith("...", i)) && le - i <= 3) {
                out.add(i, le, Tok.KEYWORD)
            } else {
                if (yaml) {
                    while (i + 1 < le && t[i] == '-' && t[i + 1] == ' ') {
                        i += 2
                        while (i < le && t[i] == ' ') i++
                    }
                }
                // ключ до «=» или до «: » (двоеточие с пробелом или в конце строки)
                var j = i
                var keyEnd = -1
                var valueStart = -1
                if (j < le && (t[j] == '"' || t[j] == '\'')) {
                    val q = t[j]
                    val close = t.indexOf(q, j + 1)
                    if (close in j until le) j = close + 1
                }
                while (j < le) {
                    val ch = t[j]
                    if (ch == '=' && !yaml) {
                        keyEnd = j
                        valueStart = j + 1
                        break
                    }
                    if (ch == ':' && (j + 1 >= le || t[j + 1] == ' ' || t[j + 1] == '\t')) {
                        keyEnd = j
                        valueStart = j + 1
                        break
                    }
                    if (ch == '#' && j > i && (t[j - 1] == ' ')) break
                    j++
                }
                if (keyEnd > i) {
                    var ke = keyEnd
                    while (ke > i && (t[ke - 1] == ' ' || t[ke - 1] == '\t')) ke--
                    out.add(i, ke, Tok.PROPERTY)
                    if (valueStart < le) tokenizeConfigValue(t, valueStart, le, out)
                } else {
                    tokenizeConfigValue(t, i, le, out)
                }
            }
        }
        ls = le + 1
    }
}

// ------------------------------------------------------------------------------------------------
// Markdown
// ------------------------------------------------------------------------------------------------

private fun markdownInline(t: String, from: Int, to: Int, out: Spans) {
    var i = from
    while (i < to) {
        val c = t[i]
        if (c == '`') {
            val close = t.indexOf('`', i + 1)
            if (close in (i + 1) until to) {
                out.add(i, close + 1, Tok.STRING)
                i = close + 1
                continue
            }
        } else if (c == '[') {
            val mid = t.indexOf("](", i + 1)
            if (mid in (i + 1) until to) {
                val close = t.indexOf(')', mid + 2)
                if (close in (mid + 2) until to) {
                    out.add(i, mid + 1, Tok.FUNCTION)
                    out.add(mid + 1, close + 1, Tok.ATTR)
                    i = close + 1
                    continue
                }
            }
        }
        i++
    }
}

private fun tokenizeMarkdown(t: String, out: Spans) {
    val n = t.length
    var inFence = false
    var ls = 0
    while (ls < n) {
        var le = t.indexOf('\n', ls)
        if (le < 0) le = n
        var p = ls
        while (p < le && (t[p] == ' ' || t[p] == '\t')) p++
        if (p < le || inFence) {
            val fence = p < le && (t.startsWith("```", p) || t.startsWith("~~~", p))
            when {
                fence -> {
                    out.add(ls, le, Tok.STRING)
                    inFence = !inFence
                }
                inFence -> out.add(ls, le, Tok.STRING)
                t[p] == '#' -> {
                    var h = p
                    while (h < le && t[h] == '#') h++
                    if (h - p <= 6 && h < le && t[h] == ' ') out.add(p, le, Tok.HEADING) else markdownInline(t, p, le, out)
                }
                t[p] == '>' -> out.add(p, le, Tok.COMMENT)
                (t[p] == '-' || t[p] == '*' || t[p] == '+') && p + 1 < le && t[p + 1] == ' ' -> {
                    out.add(p, p + 1, Tok.KEYWORD)
                    markdownInline(t, p + 1, le, out)
                }
                t[p].isDigit() -> {
                    var d = p
                    while (d < le && t[d].isDigit()) d++
                    if (d + 1 < le && t[d] == '.' && t[d + 1] == ' ') {
                        out.add(p, d + 1, Tok.KEYWORD)
                        markdownInline(t, d + 1, le, out)
                    } else {
                        markdownInline(t, p, le, out)
                    }
                }
                else -> markdownInline(t, p, le, out)
            }
        }
        ls = le + 1
    }
}

// ------------------------------------------------------------------------------------------------
// Логи
// ------------------------------------------------------------------------------------------------

private val LOGCAT_LINE = Regex("""^\d\d-\d\d\s+\d\d:\d\d:\d\d\.\d+\s+\d+\s+\d+\s+([VDIWEFA])\s""")
private val LOG_TIME = Regex("""^\[?\d{4}-\d\d-\d\d[ T]\d\d:\d\d:\d\d([.,]\d+)?(Z|[+-]\d\d:?\d\d)?]?""")
private val LOG_WORD = Regex("""\b(ERROR|FATAL|SEVERE|CRITICAL|WARN|WARNING|INFO|DEBUG|TRACE|VERBOSE)\b|\b[\w.$]+(?:Exception|Error)\b""")

private fun tokenizeLog(t: String, out: Spans) {
    val n = t.length
    var ls = 0
    while (ls < n) {
        var le = t.indexOf('\n', ls)
        if (le < 0) le = n
        if (le > ls) {
            val line = t.substring(ls, le)
            val cat = LOGCAT_LINE.find(line)
            if (cat != null) {
                when (cat.groupValues[1]) {
                    "E", "F", "A" -> out.add(ls, le, Tok.ERROR)
                    "W" -> out.add(ls, le, Tok.WARN)
                    "D", "V" -> out.add(ls, le, Tok.MUTED)
                    else -> out.add(ls, ls + cat.value.length, Tok.MUTED)
                }
            } else {
                var from = 0
                val time = LOG_TIME.find(line)
                if (time != null) {
                    out.add(ls, ls + time.value.length, Tok.MUTED)
                    from = time.value.length
                }
                var count = 0
                for (m in LOG_WORD.findAll(line, from)) {
                    val tok = when (m.value.uppercase()) {
                        "ERROR", "FATAL", "SEVERE", "CRITICAL" -> Tok.ERROR
                        "WARN", "WARNING" -> Tok.WARN
                        "INFO" -> Tok.OK
                        "DEBUG", "TRACE", "VERBOSE" -> Tok.MUTED
                        else -> Tok.ERROR
                    }
                    out.add(ls + m.range.first, ls + m.range.last + 1, tok)
                    if (++count >= 8) break
                }
            }
        }
        ls = le + 1
    }
}

// ------------------------------------------------------------------------------------------------

/** Разбирает весь текст на цветные куски. Для обычного текста возвращает пустой список. */
fun tokenize(text: String, lang: Lang): Spans {
    val out = Spans()
    when (lang) {
        Lang.PLAIN -> Unit
        Lang.XML -> tokenizeXml(text, out)
        Lang.CSS -> tokenizeCss(text, 0, text.length, out)
        Lang.YAML -> tokenizeConfig(text, true, out)
        Lang.CONFIG -> tokenizeConfig(text, false, out)
        Lang.MARKDOWN -> tokenizeMarkdown(text, out)
        Lang.LOG -> tokenizeLog(text, out)
        else -> defFor(lang)?.let { tokenizeCode(text, 0, text.length, it, out) }
    }
    return out
}
