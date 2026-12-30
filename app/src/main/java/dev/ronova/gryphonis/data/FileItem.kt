/*
 * Copyright (c) 2026 Ronova
 * FileItem.kt is part of Gryphonis.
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

enum class FileKind { FOLDER, IMAGE, VIDEO, AUDIO, TEXT, ARCHIVE, PDF, APK, DOC, OTHER }

private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif")
private val VIDEO_EXT = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "flv", "wmv")
private val AUDIO_EXT = setOf("mp3", "wav", "flac", "ogg", "oga", "opus", "m4a", "aac", "amr", "wma", "mid", "midi")
private val TEXT_EXT = setOf(
    "txt", "md", "markdown", "log", "json", "json5", "jsonl", "xml", "csv", "tsv", "ini", "conf", "cfg", "yml", "yaml",
    "toml", "properties", "kt", "kts", "java", "js", "mjs", "cjs", "jsx", "ts", "tsx", "vue", "svelte", "py", "pyw",
    "sh", "bash", "zsh", "fish", "bat", "cmd", "ps1", "html", "htm", "xhtml", "css", "scss", "sass", "less", "c", "h",
    "cc", "cxx", "cpp", "hh", "hpp", "hxx", "cs", "go", "rs", "php", "rb", "swift", "dart", "scala", "lua", "pl", "pm",
    "r", "m", "mm", "sql", "gradle", "smali", "aidl", "pro", "cmake", "mk", "make", "srt", "vtt", "ass", "ssa", "sub",
    "lrc", "gitignore", "gitattributes", "editorconfig", "env", "svg", "xsl", "xslt", "xaml", "plist", "rc", "reg",
    "desktop", "service", "tex", "bib", "rst", "nfo", "diff", "patch", "lock", "m3u", "m3u8", "pls", "cue", "asm",
    "s", "vb", "vbs", "ahk", "tpl", "ejs", "hbs", "dockerfile", "list", "csproj", "sln", "iml", "htaccess",
)
/** Файлы без расширения, которые точно текстовые. */
private val TEXT_NAMES = setOf(
    "readme", "license", "licence", "changelog", "authors", "makefile", "dockerfile", "gemfile", "procfile",
    "cmakelists.txt", "build", "notice", "todo", "copying",
)
private val ARCHIVE_EXT = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "tbz", "tbz2", "txz")
/** Составные пакеты приложений: ZIP с несколькими APK (+ данные игры у XAPK). Ставятся через PackageInstaller. */
val PACKAGE_BUNDLE_EXT = setOf("apks", "xapk", "apkm")

private val DOC_EXT = setOf("doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "epub", "fb2")

fun kindOf(isDir: Boolean, ext: String): FileKind = when {
    isDir -> FileKind.FOLDER
    ext in IMAGE_EXT -> FileKind.IMAGE
    ext in VIDEO_EXT -> FileKind.VIDEO
    ext in AUDIO_EXT -> FileKind.AUDIO
    ext in TEXT_EXT -> FileKind.TEXT
    ext in ARCHIVE_EXT -> FileKind.ARCHIVE
    ext == "pdf" -> FileKind.PDF
    ext == "apk" || ext in PACKAGE_BUNDLE_EXT -> FileKind.APK
    ext in DOC_EXT -> FileKind.DOC
    else -> FileKind.OTHER
}

data class FileItem(
    val file: File,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val modified: Long,
    val extension: String,
    val kind: FileKind,
    val isHidden: Boolean,
) {
    val path: String get() = file.absolutePath
}

fun File.toFileItem(): FileItem {
    val dir = isDirectory
    val ext = if (dir) "" else extension.lowercase()
    var kind = kindOf(dir, ext)
    if (kind == FileKind.OTHER && ext.isEmpty() && name.lowercase() in TEXT_NAMES) kind = FileKind.TEXT
    return FileItem(
        file = this,
        name = name,
        isDirectory = dir,
        size = if (dir) 0L else length(),
        modified = lastModified(),
        extension = ext,
        kind = kind,
        isHidden = name.startsWith("."),
    )
}

enum class SortBy { NAME, DATE, TYPE, SIZE }

fun List<FileItem>.sortedFor(by: SortBy, ascending: Boolean, foldersFirst: Boolean): List<FileItem> {
    val ci = String.CASE_INSENSITIVE_ORDER
    val base: Comparator<FileItem> = when (by) {
        SortBy.NAME -> compareBy<FileItem, String>(ci) { it.name }
        SortBy.DATE -> compareBy<FileItem> { it.modified }.thenBy(ci) { it.name }
        SortBy.TYPE -> compareBy<FileItem, String>(ci) { it.extension }.thenBy(ci) { it.name }
        SortBy.SIZE -> compareBy<FileItem> { it.size }.thenBy(ci) { it.name }
    }
    val cmp = if (ascending) base else base.reversed()
    return sortedWith(Comparator { a, b ->
        if (foldersFirst && a.isDirectory != b.isDirectory) {
            if (a.isDirectory) -1 else 1
        } else {
            cmp.compare(a, b)
        }
    })
}

/**
 * Похож ли файл с неизвестным расширением на текст: смотрим первые 4 КБ — нет нулевых байтов
 * и мало управляющих символов. Нужен, чтобы «любой текст» открывался во встроенном редакторе.
 */
fun looksLikeText(file: File): Boolean {
    return try {
        if (!file.isFile || file.length() == 0L) return file.isFile
        val buf = ByteArray(4096)
        val n = file.inputStream().use { it.read(buf) }
        if (n <= 0) return false
        var control = 0
        for (i in 0 until n) {
            val b = buf[i].toInt() and 0xFF
            if (b == 0) return false
            if (b < 9 || (b in 14..31 && b != 27)) control++
        }
        control * 100 < n * 2
    } catch (e: Exception) {
        false
    }
}
