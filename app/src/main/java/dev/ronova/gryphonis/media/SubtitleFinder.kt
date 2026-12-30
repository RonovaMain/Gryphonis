/*
 * Copyright (c) 2026 Ronova
 * SubtitleFinder.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.media

import android.content.Context
import android.net.Uri
import androidx.media3.common.MimeTypes
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

data class SubFile(val uri: Uri, val mime: String, val language: String?, val label: String)

/**
 * Ищет рядом с видео файлы субтитров с тем же именем: «фильм.srt», «фильм.ru.srt», «фильм.en.forced.vtt».
 * Субтитры не в UTF-8 (например, Windows-1251) переводятся в UTF-8 во временную копию.
 */
object SubtitleFinder {
    private val MIME = mapOf(
        "srt" to MimeTypes.APPLICATION_SUBRIP,
        "vtt" to MimeTypes.TEXT_VTT,
        "ass" to MimeTypes.TEXT_SSA,
        "ssa" to MimeTypes.TEXT_SSA,
    )
    private const val MAX_BYTES = 5L * 1024 * 1024
    private const val MAX_FILES = 6

    fun find(ctx: Context, video: File): List<SubFile> {
        val dir = video.parentFile ?: return emptyList()
        val base = video.nameWithoutExtension
        val all = dir.listFiles() ?: return emptyList()
        val out = ArrayList<SubFile>()
        for (f in all.sortedBy { it.name.lowercase() }) {
            if (!f.isFile || f.length() > MAX_BYTES) continue
            val ext = f.extension.lowercase()
            val mime = MIME[ext] ?: continue
            val stem = f.nameWithoutExtension
            if (!stem.startsWith(base, ignoreCase = true)) continue
            val rest = stem.substring(base.length)
            if (rest.isNotEmpty() && !rest.startsWith(".")) continue
            val tag = rest.trimStart('.')
            val first = tag.substringBefore('.')
            val lang = first.takeIf { it.length in 2..3 && it.all { c -> c.isLetter() } }?.lowercase()
            out.add(SubFile(utf8Uri(ctx, f), mime, lang, tag.ifEmpty { ext.uppercase() }))
            if (out.size >= MAX_FILES) break
        }
        return out
    }

    private fun strictUtf8(b: ByteArray, off: Int): String? = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(b, off, b.size - off))
            .toString()
    } catch (e: CharacterCodingException) {
        null
    }

    private fun utf8Uri(ctx: Context, f: File): Uri {
        return try {
            val bytes = f.readBytes()
            val text: String? = when {
                bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
                bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
                strictUtf8(bytes, 0) != null -> null
                else -> String(bytes, Charset.forName("windows-1251"))
            }
            if (text == null) {
                Uri.fromFile(f)
            } else {
                val dir = File(ctx.cacheDir, "subs").apply { mkdirs() }
                val copy = File(dir, Integer.toHexString(f.absolutePath.hashCode()) + "." + f.extension.lowercase())
                copy.writeText(text, Charsets.UTF_8)
                Uri.fromFile(copy)
            }
        } catch (e: Exception) {
            Uri.fromFile(f)
        }
    }
}
