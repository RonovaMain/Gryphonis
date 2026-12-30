/*
 * Copyright (c) 2026 Ronova
 * ShareReceiver.kt is part of Gryphonis.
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

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import dev.ronova.gryphonis.R
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Что прислали через «Поделиться»: файл (uri) или просто текст (text). */
data class SharedItem(
    val uri: Uri?,
    val text: String?,
    val name: String,
    /** -1 — размер неизвестен. */
    val size: Long,
)

object ShareReceiver {
    private const val BUF = 256 * 1024

    private val badChars = Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]")

    private fun clean(raw: String): String {
        val n = raw.replace(badChars, "_").trim().trim('.').take(200)
        return n.ifBlank { "file" }
    }

    /** Читает имена и размеры (быстро, без копирования). Вызывать из IO. */
    fun describe(ctx: Context, uris: List<Uri>, text: String?, subject: String?): List<SharedItem> {
        val out = ArrayList<SharedItem>()
        val usedNames = HashSet<String>()
        for (u in uris.distinct()) {
            if (isOwnPrivate(ctx, u)) continue
            var name: String? = null
            var size = -1L
            try {
                ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use { c ->
                        if (c.moveToFirst()) {
                            val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                            val si = c.getColumnIndex(OpenableColumns.SIZE)
                            if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                        }
                    }
            } catch (_: Exception) {
            }
            if (u.scheme == "file") {
                val f = u.path?.let { File(it) }
                if (f != null) {
                    if (name == null) name = f.name
                    if (size < 0) size = f.length()
                }
            }
            if (name.isNullOrBlank()) name = u.lastPathSegment?.substringAfterLast('/')
            var n = clean(name ?: "file")
            if (!n.contains('.')) {
                val mime = try {
                    ctx.contentResolver.getType(u)
                } catch (_: Exception) {
                    null
                }
                val ext = mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
                if (ext != null) n = "$n.$ext"
            }
            // одинаковые имена внутри одной отправки разводим сразу, чтобы в списке было понятно
            var unique = n
            var i = 1
            while (!usedNames.add(unique.lowercase())) {
                unique = n.substringBeforeLast('.', n) + " ($i)" + (if (n.contains('.')) "." + n.substringAfterLast('.') else "")
                i++
            }
            out.add(SharedItem(u, null, unique, size))
        }
        if (out.isEmpty() && !text.isNullOrBlank()) {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date())
            val base = subject?.let { clean(it) }?.takeIf { it != "file" }?.take(60)
                ?: clean(ctx.getString(R.string.share_text_name, stamp))
            out.add(SharedItem(null, text, "$base.txt", text.toByteArray(Charsets.UTF_8).size.toLong()))
        }
        return out
    }

    /** Не даём «поделиться» внутренними файлами самого Gryphonis (file:// на его личную папку). */
    private fun isOwnPrivate(ctx: Context, u: Uri): Boolean {
        if (u.scheme != "file") return false
        val path = u.path ?: return true
        return try {
            val canon = File(path).canonicalPath
            val own = File(ctx.applicationInfo.dataDir).canonicalPath
            canon == own || canon.startsWith(own + File.separator)
        } catch (e: Exception) {
            true
        }
    }

    private fun open(ctx: Context, item: SharedItem): InputStream {
        item.text?.let { return it.byteInputStream(Charsets.UTF_8) }
        val uri = item.uri ?: throw IOException("Nothing to read")
        return ctx.contentResolver.openInputStream(uri) ?: throw IOException("Cannot read ${item.name}")
    }

    /** Копирует присланное в [dir]; при совпадении имён добавляет « (1)». Возвращает сохранённые файлы. */
    fun save(ctx: Context, items: List<SharedItem>, dir: File, t: ProgressTracker): List<File> {
        t.begin(items.sumOf { maxOf(it.size, 0L) }, items.size)
        dir.mkdirs()
        val saved = ArrayList<File>()
        for (item in items) {
            t.check()
            val target = FileOps.uniqueTarget(dir, item.name)
            t.file(target.name)
            try {
                open(ctx, item).use { input ->
                    FileOutputStream(target).use { output ->
                        val buf = ByteArray(BUF)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            t.add(n.toLong())
                        }
                    }
                }
            } catch (e: Throwable) {
                target.delete()
                throw e
            }
            saved.add(target)
            t.fileDone()
        }
        return saved
    }
}
