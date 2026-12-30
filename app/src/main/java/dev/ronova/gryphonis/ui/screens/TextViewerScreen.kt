/*
 * Copyright (c) 2026 Ronova
 * TextViewerScreen.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.ui.screens

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WrapText
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.FileOps
import dev.ronova.gryphonis.stream.MediaRef
import dev.ronova.gryphonis.stream.queueRefs
import dev.ronova.gryphonis.ui.editor.EditorPalette
import dev.ronova.gryphonis.ui.editor.Lang
import dev.ronova.gryphonis.ui.editor.Matches
import dev.ronova.gryphonis.ui.editor.Spans
import dev.ronova.gryphonis.ui.editor.SyntaxTransformation
import dev.ronova.gryphonis.ui.editor.UndoStack
import dev.ronova.gryphonis.ui.editor.autoIndent
import dev.ronova.gryphonis.ui.editor.detectIndent
import dev.ronova.gryphonis.ui.editor.detectLang
import dev.ronova.gryphonis.ui.editor.findMatches
import dev.ronova.gryphonis.ui.editor.lineAnnotated
import dev.ronova.gryphonis.ui.editor.lineIndexOf
import dev.ronova.gryphonis.ui.editor.lineStartsOf
import dev.ronova.gryphonis.ui.editor.maxLineLength
import dev.ronova.gryphonis.ui.editor.tokenize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

private const val MAX_BYTES = 5 * 1024 * 1024
private const val EDIT_LIMIT = 1024 * 1024
private const val MAX_HIGHLIGHT = 1_500_000
private const val SYNC_HIGHLIGHT = 60_000

private fun TextFieldValue.withSelection(sel: TextRange, comp: TextRange? = composition): TextFieldValue =
    TextFieldValue(annotatedString = annotatedString, selection = sel, composition = comp)

private val CP1251: Charset = Charset.forName("windows-1251")

private val ENCODINGS = listOf("UTF-8", "windows-1251", "IBM866", "KOI8-R", "windows-1252", "ISO-8859-1", "UTF-16LE", "UTF-16BE")

private val QUICK_KEYS = listOf(
    "{", "}", "(", ")", "[", "]", "<", ">", ";", ":", "\"", "'", "=", "/", "\\", "|",
    "&", "!", "?", "*", "+", "-", "_", "#", "$", "%", "@", "~", "^", "`",
)

// ------------------------------------------------------------------------------------------------
// Загрузка и сохранение
// ------------------------------------------------------------------------------------------------

private data class LoadedText(
    val raw: ByteArray,
    val truncated: Boolean,
    val binary: Boolean,
    val charset: Charset,
    val bom: ByteArray,
    val crlf: Boolean,
    /** Текст с переводами строк только «\n», без BOM. */
    val text: String,
)

private fun strictUtf8(bytes: ByteArray, off: Int, len: Int, truncated: Boolean): String? {
    val maxCut = if (truncated) 3 else 0
    var cut = 0
    while (cut <= maxCut && len - cut >= 0) {
        try {
            val dec = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return dec.decode(ByteBuffer.wrap(bytes, off, len - cut)).toString()
        } catch (e: CharacterCodingException) {
            cut++
        }
    }
    return null
}

/** Разбирает байты в текст. [forced] — кодировка, выбранная вручную (null — определить самим). */
private fun buildLoaded(raw: ByteArray, truncated: Boolean, forced: Charset?): LoadedText {
    val bomCharset: Charset?
    val bomLen: Int
    when {
        raw.size >= 3 && raw[0] == 0xEF.toByte() && raw[1] == 0xBB.toByte() && raw[2] == 0xBF.toByte() -> {
            bomCharset = Charsets.UTF_8
            bomLen = 3
        }
        raw.size >= 2 && raw[0] == 0xFF.toByte() && raw[1] == 0xFE.toByte() -> {
            bomCharset = Charsets.UTF_16LE
            bomLen = 2
        }
        raw.size >= 2 && raw[0] == 0xFE.toByte() && raw[1] == 0xFF.toByte() -> {
            bomCharset = Charsets.UTF_16BE
            bomLen = 2
        }
        else -> {
            bomCharset = null
            bomLen = 0
        }
    }
    val off = if (forced == null || forced == bomCharset) bomLen else 0
    val len = raw.size - off

    var binary = false
    val utf16 = (forced ?: bomCharset)?.name()?.startsWith("UTF-16") == true
    if (!utf16) {
        val head = minOf(raw.size, 8000)
        for (i in 0 until head) {
            if (raw[i].toInt() == 0) {
                binary = true
                break
            }
        }
    }

    val charset: Charset
    var text: String
    if (forced != null) {
        charset = forced
        text = String(raw, off, len, forced)
    } else if (bomCharset != null) {
        charset = bomCharset
        text = String(raw, off, len, bomCharset)
    } else {
        val s = strictUtf8(raw, 0, raw.size, truncated)
        if (s != null) {
            charset = Charsets.UTF_8
            text = s
        } else {
            charset = CP1251
            text = String(raw, 0, raw.size, CP1251)
        }
    }

    var crlf = false
    if (text.indexOf('\r') >= 0) {
        crlf = text.contains("\r\n")
        text = text.replace("\r\n", "\n").replace('\r', '\n')
    }
    val bom = if (off > 0) raw.copyOfRange(0, off) else ByteArray(0)
    return LoadedText(raw, truncated, binary, charset, bom, crlf, text)
}

private fun loadText(file: MediaRef, forced: Charset?): LoadedText {
    val out = ByteArrayOutputStream()
    var truncated = false
    file.open().use { input ->
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size() + n > MAX_BYTES) {
                out.write(buf, 0, MAX_BYTES - out.size())
                truncated = true
                break
            }
            out.write(buf, 0, n)
        }
    }
    return buildLoaded(out.toByteArray(), truncated, forced)
}

// ------------------------------------------------------------------------------------------------
// Экран
// ------------------------------------------------------------------------------------------------

@Composable
fun TextViewerScreen(startPath: String, queue: List<String>, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("text_editor", Context.MODE_PRIVATE) }
    val files = remember(startPath, queue) { queueRefs(startPath, queue) }
    var index by remember(startPath) { mutableIntStateOf(files.indexOfFirst { it.id == startPath }.coerceAtLeast(0)) }
    val file = files[index.coerceIn(0, files.lastIndex)]
    val path = file.id
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val savedMsg = stringResource(R.string.saved)
    val utf8Msg = stringResource(R.string.text_saved_utf8)
    val errorMsg = stringResource(R.string.save_failed)
    val density = LocalDensity.current

    // настройки редактора (общие для всех файлов)
    var fontSize by remember { mutableIntStateOf(prefs.getInt("font", 14).coerceIn(8, 30)) }
    var wrapPref by remember { mutableIntStateOf(prefs.getInt("wrap", -1)) }
    var showNumbers by remember { mutableStateOf(prefs.getBoolean("numbers", true)) }

    // состояние открытого файла
    var loaded by remember(path) { mutableStateOf<LoadedText?>(null) }
    var failed by remember(path) { mutableStateOf(false) }
    var forceOpen by remember(path) { mutableStateOf(false) }
    var editing by remember(path) { mutableStateOf(false) }
    var tfv by remember(path) { mutableStateOf(TextFieldValue("")) }
    var baseline by remember(path) { mutableStateOf("") }
    var langOverride by remember(path) { mutableStateOf<Lang?>(null) }
    var pendingScroll by remember(path) { mutableStateOf<Int?>(null) }
    val undoStack = remember(path) { UndoStack() }

    // поиск
    var searchOpen by remember(path) { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var caseSens by remember { mutableStateOf(false) }
    var useRegex by remember { mutableStateOf(false) }
    var matches by remember(path) { mutableStateOf<Matches?>(null) }
    var current by remember(path) { mutableIntStateOf(0) }
    var lastKey by remember(path) { mutableStateOf<Triple<String, Boolean, Boolean>?>(null) }
    val findFocus = remember { FocusRequester() }
    val editorFocus = remember { FocusRequester() }

    // окна
    var menuOpen by remember { mutableStateOf(false) }
    var showUnsaved by remember { mutableStateOf(false) }
    var showGoto by remember { mutableStateOf(false) }
    var showLangPicker by remember { mutableStateOf(false) }
    var showEncPicker by remember { mutableStateOf(false) }

    LaunchedEffect(path) {
        try {
            val l = withContext(Dispatchers.IO) { loadText(file, null) }
            loaded = l
            baseline = l.text
            tfv = TextFieldValue(l.text)
        } catch (e: Exception) {
            failed = true
        }
    }

    val l = loaded
    val text = tfv.text
    val dirty = l != null && baseline != text
    val canEdit = l != null && !l.truncated && !l.binary && file.isLocal && l.raw.size <= EDIT_LIMIT
    val starts = remember(text) { lineStartsOf(text) }

    // язык и подсветка
    val autoLang = remember(path, l) { if (l == null) Lang.PLAIN else detectLang(file.name, l.text) }
    val lang = langOverride ?: autoLang
    val wrap = if (wrapPref >= 0) wrapPref == 1 else (lang == Lang.PLAIN || lang == Lang.MARKDOWN || lang == Lang.LOG)
    val canHighlight = lang != Lang.PLAIN && text.length <= MAX_HIGHLIGHT
    val smallSpans = remember(text, lang) { if (canHighlight && text.length <= SYNC_HIGHLIGHT) tokenize(text, lang) else null }
    var bigSpans by remember(path) { mutableStateOf<Triple<String, Lang, Spans>?>(null) }
    LaunchedEffect(text, lang) {
        if (canHighlight && text.length > SYNC_HIGHLIGHT) {
            if (editing) delay(300)
            val r = withContext(Dispatchers.Default) { tokenize(text, lang) }
            bigSpans = Triple(text, lang, r)
        }
    }
    val spans: Spans? = smallSpans ?: bigSpans?.takeIf { it.second == lang && it.first.length == text.length }?.third

    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    val pal = remember(dark, cs.onSurface) { EditorPalette(dark, cs.onSurface, cs.onSurface.copy(alpha = 0.38f)) }
    val indentUnit = remember(l) { detectIndent(l?.text ?: "") }
    val smartIndent = lang != Lang.PLAIN && lang != Lang.MARKDOWN && lang != Lang.LOG

    var viewportH by remember { mutableIntStateOf(0) }
    val padTopPx = with(density) { 8.dp.toPx() }
    val layoutHolder = remember(path) { mutableStateOf<TextLayoutResult?>(null) }
    val vScroll = rememberScrollState()
    val listState = rememberLazyListState()

    val mm = matches?.takeIf { searchOpen && it.text === text }

    // ---- действия -------------------------------------------------------------------------------

    suspend fun reveal(offset: Int) {
        if (editing) {
            val lay = layoutHolder.value ?: return
            val o = offset.coerceIn(0, lay.layoutInput.text.length)
            val y = lay.getLineTop(lay.getLineForOffset(o)) + padTopPx
            vScroll.animateScrollTo((y - viewportH / 3f).toInt().coerceAtLeast(0))
        } else {
            listState.animateScrollToItem((lineIndexOf(starts, offset) - 2).coerceAtLeast(0))
        }
    }

    suspend fun goToMatch(m: Matches, idx: Int) {
        if (idx !in 0 until m.count) return
        if (editing) tfv = tfv.withSelection(TextRange(m.starts[idx], m.ends[idx]))
        reveal(m.starts[idx])
    }

    fun applyEdit(new: TextFieldValue, coalesce: Boolean = true) {
        val old = tfv
        if (new.text == old.text) {
            // только курсор / выделение: оставляем тот же объект текста
            tfv = old.withSelection(new.selection, new.composition)
            return
        }
        val fixed = autoIndent(old, new, indentUnit, smartIndent)
        undoStack.record(old, coalesce)
        tfv = fixed
    }

    fun insertText(s: String) {
        val sel = tfv.selection
        val t = tfv.text.replaceRange(sel.min, sel.max, s)
        applyEdit(TextFieldValue(t, TextRange(sel.min + s.length)), coalesce = false)
    }

    fun undo() {
        undoStack.undo(tfv)?.let { tfv = it }
    }

    fun redo() {
        undoStack.redo(tfv)?.let { tfv = it }
    }

    fun doSave(after: () -> Unit = {}) {
        val cur = loaded ?: return
        val target = file.file ?: return
        val content = tfv.text
        scope.launch {
            // в cp1251 и подобных нет многих символов, и они молча превратились бы в «?»
            var charset = cur.charset
            var bom = cur.bom
            val bytes = withContext(Dispatchers.IO) {
                try {
                    if (!charset.newEncoder().canEncode(content)) {
                        charset = Charsets.UTF_8
                        bom = ByteArray(0)
                    }
                    val body = (if (cur.crlf) content.replace("\n", "\r\n") else content).toByteArray(charset)
                    val out = bom + body
                    FileOps.writeSafely(target, out)
                    out
                } catch (e: Exception) {
                    null
                }
            }
            if (bytes != null) {
                baseline = content
                loaded = cur.copy(raw = bytes, text = content, charset = charset, bom = bom)
                after()
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(if (charset == cur.charset) savedMsg else utf8Msg)
            } else {
                snackbar.showSnackbar(errorMsg)
            }
        }
    }

    fun reloadWith(charset: Charset) {
        val cur = loaded ?: return
        if (dirty) return
        scope.launch {
            val nl = withContext(Dispatchers.Default) { buildLoaded(cur.raw, cur.truncated, charset) }
            loaded = nl
            baseline = nl.text
            tfv = TextFieldValue(nl.text)
            undoStack.clear()
        }
    }

    fun openSearch() {
        val sel = tfv.selection
        if (editing && !sel.collapsed && sel.length < 100) {
            val s = tfv.text.substring(sel.min, sel.max)
            if ('\n' !in s) query = s
        }
        searchOpen = true
    }

    fun closeSearch() {
        searchOpen = false
    }

    fun step(delta: Int) {
        val m = mm ?: return
        if (m.count == 0) return
        current = ((current + delta) % m.count + m.count) % m.count
        val idx = current
        scope.launch { goToMatch(m, idx) }
    }

    fun regexOptions(): Set<RegexOption> =
        if (caseSens) setOf(RegexOption.MULTILINE) else setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)

    fun replaceCurrent() {
        val m = mm ?: return
        if (current !in 0 until m.count) return
        val s = m.starts[current]
        val e = m.ends[current]
        val rep = if (useRegex) {
            try {
                Regex(query, regexOptions()).replace(tfv.text.substring(s, e), replaceText)
            } catch (ex: Exception) {
                replaceText
            }
        } else {
            replaceText
        }
        val t = tfv.text.replaceRange(s, e, rep)
        applyEdit(TextFieldValue(t, TextRange(s + rep.length)), coalesce = false)
    }

    fun replaceAll() {
        val m = mm ?: return
        if (m.count == 0 || query.isEmpty()) return
        val src = tfv.text
        val t = if (useRegex) {
            try {
                Regex(query, regexOptions()).replace(src, replaceText)
            } catch (ex: Exception) {
                return
            }
        } else {
            val sb = StringBuilder(src.length)
            var last = 0
            for (i in 0 until m.count) {
                sb.append(src, last, m.starts[i]).append(replaceText)
                last = m.ends[i]
            }
            sb.append(src, last, src.length)
            sb.toString()
        }
        applyEdit(TextFieldValue(t, TextRange(minOf(tfv.selection.start, t.length))), coalesce = false)
    }

    fun toggleEdit() {
        if (editing) {
            val li = lineIndexOf(starts, tfv.selection.min)
            editing = false
            layoutHolder.value = null
            scope.launch { listState.scrollToItem((li - 2).coerceAtLeast(0)) }
        } else {
            val first = listState.firstVisibleItemIndex.coerceIn(0, starts.lastIndex)
            val off = starts[first]
            tfv = tfv.withSelection(TextRange(off))
            pendingScroll = off
            editing = true
        }
    }

    fun requestBack() {
        if (dirty) showUnsaved = true else onBack()
    }

    fun gotoLine(n: Int) {
        val li = (n - 1).coerceIn(0, starts.lastIndex)
        val off = starts[li]
        if (editing) tfv = tfv.withSelection(TextRange(off))
        scope.launch { reveal(off) }
    }

    // ---- эффекты --------------------------------------------------------------------------------

    LaunchedEffect(searchOpen, query, caseSens, useRegex, text) {
        if (!searchOpen || query.isEmpty()) {
            matches = null
            lastKey = null
            return@LaunchedEffect
        }
        delay(120)
        val m = withContext(Dispatchers.Default) { findMatches(text, query, caseSens, useRegex) }
        matches = m
        val key = Triple(query, caseSens, useRegex)
        val fresh = lastKey != key
        lastKey = key
        if (m.count == 0) {
            current = 0
        } else if (fresh) {
            val from = if (editing) tfv.selection.min else 0
            var idx = m.firstAtOrAfter(from)
            if (idx < 0) idx = 0
            current = idx
            goToMatch(m, idx)
        } else {
            current = current.coerceIn(0, m.count - 1)
        }
    }

    LaunchedEffect(searchOpen) {
        if (searchOpen) {
            delay(60)
            try {
                findFocus.requestFocus()
            } catch (e: Exception) {
            }
        }
    }

    LaunchedEffect(editing, pendingScroll) {
        val p = pendingScroll
        if (editing && p != null) {
            snapshotFlow { layoutHolder.value }.first { it != null }
            delay(16)
            reveal(p)
            pendingScroll = null
            try {
                editorFocus.requestFocus()
            } catch (e: Exception) {
            }
        }
    }

    BackHandler(enabled = true) {
        when {
            searchOpen -> closeSearch()
            dirty -> showUnsaved = true
            else -> onBack()
        }
    }

    // ---- интерфейс ------------------------------------------------------------------------------

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        file.name + if (dirty) " •" else "",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { requestBack() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    if (files.size > 1) {
                        Text("${index + 1}/${files.size}", style = MaterialTheme.typography.labelMedium)
                        IconButton(onClick = { if (index > 0) index -= 1 }, enabled = !dirty && index > 0) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = null)
                        }
                        IconButton(onClick = { if (index < files.lastIndex) index += 1 }, enabled = !dirty && index < files.lastIndex) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                        }
                    }
                    if (l != null && (!l.binary || forceOpen)) {
                        IconButton(onClick = { if (searchOpen) closeSearch() else openSearch() }) {
                            Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.text_find_hint))
                        }
                    }
                    if (canEdit) {
                        IconButton(onClick = { toggleEdit() }) {
                            Icon(
                                if (editing) Icons.Rounded.Visibility else Icons.Rounded.Edit,
                                contentDescription = null,
                            )
                        }
                    }
                    if (l != null) {
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                BadgedBox(badge = { if (dirty) Badge() }) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = null)
                                }
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                if (canEdit) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.save)) },
                                        leadingIcon = { Icon(Icons.Rounded.Save, contentDescription = null) },
                                        enabled = dirty,
                                        onClick = {
                                            menuOpen = false
                                            doSave()
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.text_copy_all)) },
                                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        clipboard.setText(AnnotatedString(tfv.text))
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.text_goto_line)) },
                                    leadingIcon = { Icon(Icons.Rounded.ArrowDownward, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        showGoto = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.text_syntax) + ": " + lang.label) },
                                    leadingIcon = { Icon(Icons.Rounded.Code, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        showLangPicker = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.text_encoding) + ": " + l.charset.displayName()) },
                                    leadingIcon = { Icon(Icons.Rounded.Translate, contentDescription = null) },
                                    enabled = !dirty,
                                    onClick = {
                                        menuOpen = false
                                        showEncPicker = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.text_wrap)) },
                                    leadingIcon = { Icon(Icons.Rounded.WrapText, contentDescription = null) },
                                    trailingIcon = { if (wrap) Icon(Icons.Rounded.Check, contentDescription = null) },
                                    onClick = {
                                        wrapPref = if (wrap) 0 else 1
                                        prefs.edit().putInt("wrap", wrapPref).apply()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.text_line_numbers)) },
                                    leadingIcon = { Icon(Icons.Rounded.FormatListNumbered, contentDescription = null) },
                                    trailingIcon = { if (showNumbers) Icon(Icons.Rounded.Check, contentDescription = null) },
                                    onClick = {
                                        showNumbers = !showNumbers
                                        prefs.edit().putBoolean("numbers", showNumbers).apply()
                                    },
                                )
                                Row(
                                    Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(R.string.text_font_size), modifier = Modifier.weight(1f))
                                    IconButton(
                                        onClick = {
                                            fontSize = (fontSize - 1).coerceAtLeast(8)
                                            prefs.edit().putInt("font", fontSize).apply()
                                        },
                                        modifier = Modifier.size(36.dp),
                                    ) { Icon(Icons.Rounded.Remove, contentDescription = null) }
                                    Text("$fontSize", modifier = Modifier.width(28.dp), textAlign = TextAlign.Center)
                                    IconButton(
                                        onClick = {
                                            fontSize = (fontSize + 1).coerceAtMost(30)
                                            prefs.edit().putInt("font", fontSize).apply()
                                        },
                                        modifier = Modifier.size(36.dp),
                                    ) { Icon(Icons.Rounded.Add, contentDescription = null) }
                                }
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .fillMaxSize()
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) {
                        false
                    } else when {
                        e.isCtrlPressed && e.key == Key.S -> {
                            if (canEdit && dirty) doSave()
                            true
                        }
                        e.isCtrlPressed && e.key == Key.F -> {
                            openSearch()
                            true
                        }
                        editing && e.isCtrlPressed && e.key == Key.Z -> {
                            if (e.isShiftPressed) redo() else undo()
                            true
                        }
                        editing && e.isCtrlPressed && e.key == Key.Y -> {
                            redo()
                            true
                        }
                        editing && e.key == Key.Tab && !e.isCtrlPressed -> {
                            insertText(indentUnit)
                            true
                        }
                        else -> false
                    }
                },
        ) {
            if (searchOpen && l != null) {
                val total = mm?.count ?: 0
                val invalid = matches?.takeIf { it.text === text }?.invalidRegex == true
                FindBar(
                    query = query,
                    onQuery = { query = it },
                    replace = replaceText,
                    onReplace = { replaceText = it },
                    showReplace = editing,
                    caseSens = caseSens,
                    onCase = { caseSens = !caseSens },
                    regex = useRegex,
                    onRegex = { useRegex = !useRegex },
                    counter = when {
                        query.isEmpty() -> ""
                        invalid -> stringResource(R.string.text_bad_regex)
                        total == 0 && mm != null -> stringResource(R.string.text_no_matches)
                        total == 0 -> ""
                        else -> "${current + 1}/$total"
                    },
                    bad = invalid || (query.isNotEmpty() && total == 0 && mm != null),
                    onPrev = { step(-1) },
                    onNext = { step(1) },
                    onClose = { closeSearch() },
                    onReplaceOne = { replaceCurrent() },
                    onReplaceAll = { replaceAll() },
                    focusRequester = findFocus,
                )
            }

            if (l != null) {
                val notice = when {
                    l.truncated -> stringResource(R.string.text_truncated_n, MAX_BYTES / (1024 * 1024))
                    !canEdit && file.isLocal && !l.binary && l.raw.size > EDIT_LIMIT -> stringResource(R.string.text_readonly_large)
                    else -> null
                }
                if (notice != null) {
                    Text(
                        notice,
                        color = MaterialTheme.colorScheme.tertiary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    failed -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.cannot_read_file), color = MaterialTheme.colorScheme.error)
                    }
                    l == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    l.binary && !forceOpen -> Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(stringResource(R.string.text_binary_warning))
                        TextButton(onClick = { forceOpen = true }) { Text(stringResource(R.string.open_anyway)) }
                    }
                    editing -> {
                        val transformation = remember(spans, mm, current, pal) {
                            SyntaxTransformation(spans, mm, current, pal)
                        }
                        EditorPane(
                            value = tfv,
                            onValueChange = { applyEdit(it) },
                            starts = starts,
                            transformation = transformation,
                            fontSize = fontSize,
                            wrap = wrap,
                            showNumbers = showNumbers,
                            autoCorrect = !smartIndent,
                            pal = pal,
                            scroll = vScroll,
                            layoutHolder = layoutHolder,
                            onViewport = { viewportH = it },
                            focusRequester = editorFocus,
                        )
                    }
                    else -> ViewerPane(
                        text = text,
                        starts = starts,
                        spans = spans,
                        mm = mm,
                        current = current,
                        fontSize = fontSize,
                        wrap = wrap,
                        showNumbers = showNumbers,
                        pal = pal,
                        listState = listState,
                        onViewport = { viewportH = it },
                    )
                }
            }

            if (editing && l != null) {
                SymbolsBar(
                    canUndo = undoStack.canUndo,
                    canRedo = undoStack.canRedo,
                    onUndo = { undo() },
                    onRedo = { redo() },
                    onTab = { insertText(indentUnit) },
                    onInsert = { insertText(it) },
                )
            }

            if (l != null && (!l.binary || forceOpen)) {
                val sel = tfv.selection.min.coerceIn(0, text.length)
                val cursorLine = lineIndexOf(starts, sel)
                val info = lang.label + "  ·  " + l.charset.displayName() + "  ·  " + (if (l.crlf) "CRLF" else "LF") +
                    "  ·  " + stringResource(R.string.text_status_lines, starts.size)
                Surface(tonalElevation = 2.dp) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            info,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (editing) {
                            Text(
                                stringResource(R.string.text_status_pos, cursorLine + 1, sel - starts[cursorLine] + 1),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    // ---- окна -----------------------------------------------------------------------------------

    if (showUnsaved) {
        AlertDialog(
            onDismissRequest = { showUnsaved = false },
            title = { Text(stringResource(R.string.text_unsaved_title)) },
            text = { Text(stringResource(R.string.discard_message)) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { showUnsaved = false }) { Text(stringResource(R.string.cancel)) }
                    TextButton(onClick = {
                        showUnsaved = false
                        onBack()
                    }) { Text(stringResource(R.string.discard)) }
                    TextButton(onClick = {
                        showUnsaved = false
                        doSave { onBack() }
                    }) { Text(stringResource(R.string.save)) }
                }
            },
        )
    }

    if (showGoto) {
        GoToLineDialog(
            max = starts.size,
            onDismiss = { showGoto = false },
            onGo = {
                showGoto = false
                gotoLine(it)
            },
        )
    }

    if (showLangPicker) {
        val auto = stringResource(R.string.text_syntax_auto) + " (" + autoLang.label + ")"
        val options = listOf(auto) + Lang.values().map { it.label }
        val selected = langOverride?.let { it.ordinal + 1 } ?: 0
        PickerDialog(
            title = stringResource(R.string.text_syntax),
            options = options,
            selected = selected,
            onPick = { i ->
                showLangPicker = false
                langOverride = if (i == 0) null else Lang.values()[i - 1]
            },
            onDismiss = { showLangPicker = false },
        )
    }

    if (showEncPicker && l != null) {
        val selected = ENCODINGS.indexOfFirst {
            try {
                Charset.forName(it) == l.charset
            } catch (e: Exception) {
                false
            }
        }
        PickerDialog(
            title = stringResource(R.string.text_encoding),
            options = ENCODINGS,
            selected = selected,
            onPick = { i ->
                showEncPicker = false
                try {
                    reloadWith(Charset.forName(ENCODINGS[i]))
                } catch (e: Exception) {
                }
            },
            onDismiss = { showEncPicker = false },
        )
    }
}

// ------------------------------------------------------------------------------------------------
// Просмотр (только чтение): ленивый список строк с цветами и номерами
// ------------------------------------------------------------------------------------------------

@Composable
private fun ViewerPane(
    text: String,
    starts: IntArray,
    spans: Spans?,
    mm: Matches?,
    current: Int,
    fontSize: Int,
    wrap: Boolean,
    showNumbers: Boolean,
    pal: EditorPalette,
    listState: LazyListState,
    onViewport: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val tm = rememberTextMeasurer()
    val style = remember(fontSize, pal) {
        TextStyle(fontFamily = FontFamily.Monospace, fontSize = fontSize.sp, lineHeight = (fontSize * 1.45f).sp, color = pal.text)
    }
    val charW = remember(style) { tm.measure("0", style).size.width.toFloat() }
    val digits = maxOf(2, starts.size.toString().length)
    val gutterW = if (showNumbers) with(density) { (charW * digits).toDp() } + 18.dp else 0.dp
    val maxLen = remember(starts, text.length) { maxLineLength(starts, text.length) }
    val hScroll = rememberScrollState()
    val contentW = gutterW + with(density) { (charW * minOf(maxLen, 4000)).toDp() } + 32.dp
    val curLine = remember(mm, current, starts) {
        if (mm != null && current in 0 until mm.count) lineIndexOf(starts, mm.starts[current]) else -1
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { onViewport(it.height) }
            .then(if (wrap) Modifier else Modifier.horizontalScroll(hScroll)),
    ) {
        LazyColumn(
            state = listState,
            modifier = if (wrap) Modifier.fillMaxSize() else Modifier.width(contentW).fillMaxHeight(),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            items(count = starts.size) { li ->
                val s = starts[li]
                val e = if (li + 1 < starts.size) starts[li + 1] - 1 else text.length
                val ann = remember(li, spans, mm, current, pal, text) { lineAnnotated(text, s, e, spans, mm, current, pal) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (li == curLine) pal.lineHighlight else Color.Transparent),
                ) {
                    if (showNumbers) {
                        Text(
                            (li + 1).toString(),
                            style = style.copy(color = pal.gutter),
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.width(gutterW).padding(end = 10.dp),
                        )
                    }
                    Text(ann, style = style, softWrap = wrap, modifier = Modifier.weight(1f).padding(end = 8.dp))
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Редактирование: поле ввода с подсветкой и колонкой номеров строк
// ------------------------------------------------------------------------------------------------

@Composable
private fun EditorPane(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    starts: IntArray,
    transformation: VisualTransformation,
    fontSize: Int,
    wrap: Boolean,
    showNumbers: Boolean,
    autoCorrect: Boolean,
    pal: EditorPalette,
    scroll: ScrollState,
    layoutHolder: MutableState<TextLayoutResult?>,
    onViewport: (Int) -> Unit,
    focusRequester: FocusRequester,
) {
    val density = LocalDensity.current
    val tm = rememberTextMeasurer()
    val style = remember(fontSize, pal) {
        TextStyle(fontFamily = FontFamily.Monospace, fontSize = fontSize.sp, lineHeight = (fontSize * 1.45f).sp, color = pal.text)
    }
    val numStyle = remember(style, pal) { style.copy(color = pal.gutter) }
    val curNumStyle = remember(style, pal) { style.copy(color = pal.text) }
    val charW = remember(style) { tm.measure("0", style).size.width.toFloat() }
    val digits = maxOf(2, starts.size.toString().length)
    val gutterW = if (showNumbers) with(density) { (charW * digits).toDp() } + 18.dp else 0.dp
    val padTop = 8.dp
    val padTopPx = with(density) { padTop.toPx() }
    val rightPadPx = with(density) { 10.dp.toPx() }
    var vw by remember { mutableIntStateOf(0) }
    var vh by remember { mutableIntStateOf(0) }
    val hScroll = rememberScrollState()
    val cursorLine = lineIndexOf(starts, value.selection.min.coerceIn(0, value.text.length))

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged {
                vw = it.width
                vh = it.height
                onViewport(it.height)
            },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(vertical = padTop),
        ) {
            if (showNumbers) {
                val lay = layoutHolder.value
                val hDp = with(density) { (lay?.size?.height ?: 0).toDp() }
                Canvas(Modifier.width(gutterW).height(hDp)) {
                    val l = layoutHolder.value ?: return@Canvas
                    if (l.lineCount == 0) return@Canvas
                    val textLen = l.layoutInput.text.length
                    val top = (scroll.value - padTopPx).coerceAtLeast(0f)
                    val bottom = (top + vh).coerceAtMost((l.size.height - 1).toFloat().coerceAtLeast(0f))
                    val firstLine = l.getLineForVerticalPosition(top)
                    val lastLine = l.getLineForVerticalPosition(bottom)
                    val a = lineIndexOf(starts, l.getLineStart(firstLine))
                    val b = lineIndexOf(starts, l.getLineStart(lastLine))
                    for (li in a..minOf(b, starts.lastIndex)) {
                        val off = starts[li].coerceAtMost(textLen)
                        val y = l.getLineTop(l.getLineForOffset(off))
                        val r = tm.measure((li + 1).toString(), if (li == cursorLine) curNumStyle else numStyle)
                        drawText(r, topLeft = Offset(size.width - r.size.width - rightPadPx, y))
                    }
                }
            }
            val fieldModifier = if (wrap) {
                Modifier.fillMaxWidth()
            } else {
                Modifier.widthIn(min = (with(density) { vw.toDp() } - gutterW).coerceAtLeast(0.dp))
            }
            Box(
                Modifier
                    .weight(1f)
                    .then(if (wrap) Modifier else Modifier.horizontalScroll(hScroll)),
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = fieldModifier
                        .heightIn(min = (with(density) { vh.toDp() } - padTop * 2).coerceAtLeast(0.dp))
                        .focusRequester(focusRequester),
                    textStyle = style,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    visualTransformation = transformation,
                    keyboardOptions = KeyboardOptions(
                        capitalization = if (autoCorrect) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                        autoCorrectEnabled = autoCorrect,
                        keyboardType = KeyboardType.Text,
                    ),
                    onTextLayout = { layoutHolder.value = it },
                )
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Панели и окна
// ------------------------------------------------------------------------------------------------

@Composable
private fun CompactField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Search,
    onAction: () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = cs.onSurface),
        cursorBrush = SolidColor(cs.primary),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(onSearch = { onAction() }, onDone = { onAction() }),
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(cs.surfaceVariant.copy(alpha = 0.6f))
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(hint, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                }
                inner()
            }
        },
    )
}

@Composable
private fun FindBar(
    query: String,
    onQuery: (String) -> Unit,
    replace: String,
    onReplace: (String) -> Unit,
    showReplace: Boolean,
    caseSens: Boolean,
    onCase: () -> Unit,
    regex: Boolean,
    onRegex: () -> Unit,
    counter: String,
    bad: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    onReplaceOne: () -> Unit,
    onReplaceAll: () -> Unit,
    focusRequester: FocusRequester,
) {
    Surface(tonalElevation = 3.dp) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CompactField(
                    value = query,
                    onValueChange = onQuery,
                    hint = stringResource(R.string.text_find_hint),
                    modifier = Modifier.weight(1f).focusRequester(focusRequester),
                    onAction = onNext,
                )
                Text(
                    counter,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp).widthIn(max = 110.dp),
                )
                IconButton(onClick = onPrev, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = null)
                }
                IconButton(onClick = onNext, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = null)
                }
                IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = null)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = caseSens, onClick = onCase, label = { Text("Aa") })
                FilterChip(selected = regex, onClick = onRegex, label = { Text(".*") })
                if (showReplace) {
                    CompactField(
                        value = replace,
                        onValueChange = onReplace,
                        hint = stringResource(R.string.text_replace_hint),
                        modifier = Modifier.weight(1f),
                        imeAction = ImeAction.Done,
                    )
                    IconButton(onClick = onReplaceOne, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.FindReplace, contentDescription = stringResource(R.string.text_replace_one))
                    }
                    IconButton(onClick = onReplaceAll, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.DoneAll, contentDescription = stringResource(R.string.text_replace_all))
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun KeyChip(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .defaultMinSize(minWidth = 36.dp)
            .height(40.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun SymbolsBar(
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onTab: () -> Unit,
    onInsert: (String) -> Unit,
) {
    Surface(tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.Undo, contentDescription = null)
            }
            IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.Redo, contentDescription = null)
            }
            KeyChip("Tab", onTab)
            for (k in QUICK_KEYS) KeyChip(k) { onInsert(k) }
        }
    }
}

@Composable
private fun GoToLineDialog(max: Int, onDismiss: () -> Unit, onGo: (Int) -> Unit) {
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.text_goto_line)) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it.filter { ch -> ch.isDigit() }.take(9) },
                singleLine = true,
                label = { Text(stringResource(R.string.text_line_hint, max)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { value.toIntOrNull()?.let(onGo) }),
            )
        },
        confirmButton = { TextButton(onClick = { value.toIntOrNull()?.let(onGo) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PickerDialog(
    title: String,
    options: List<String>,
    selected: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn {
                itemsIndexed(options) { i, label ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(i) }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = i == selected, onClick = { onPick(i) })
                        Text(label, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
