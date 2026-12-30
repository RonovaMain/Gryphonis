/*
 * Copyright (c) 2026 Ronova
 * LoudnessAnalyzer.kt is part of Gryphonis.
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

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import dev.ronova.gryphonis.stream.MediaRef
import java.io.File
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.log10

/**
 * Оценка громкости трека для выравнивания: из файла декодируются три коротких кусочка
 * (на 20 %, 50 % и 80 % длины), считается их средний уровень в dBFS (RMS). Это не точный стандарт
 * EBU R128, но для «чтобы соседние треки не прыгали по громкости» этого достаточно, а разбор
 * одного трека занимает доли секунды. Результаты кэшируются на диске.
 */
object LoudnessAnalyzer {
    private const val WINDOW_US = 2_500_000L
    private const val SILENCE_DB = -60.0

    /** Средний уровень трека в dBFS (обычно от −30 до −8) или null, если измерить не удалось. */
    fun measure(path: String): Float? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(path)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) return null
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(format, null, null, 0)
            c.start()
            val starts = if (durationUs < 3 * WINDOW_US) {
                listOf(0L)
            } else {
                listOf(0.2, 0.5, 0.8).map { (durationUs * it).toLong() }
            }
            var power = 0.0
            var used = 0
            for (start in starts) {
                val ms = decodeWindow(extractor, c, start) ?: continue
                if (10 * log10(ms) > SILENCE_DB) {
                    power += ms
                    used++
                }
            }
            if (used == 0) return null
            return (10 * log10(power / used)).toFloat()
        } catch (e: Throwable) {
            return null
        } finally {
            try {
                codec?.stop()
            } catch (_: Throwable) {
            }
            try {
                codec?.release()
            } catch (_: Throwable) {
            }
            try {
                extractor.release()
            } catch (_: Throwable) {
            }
        }
    }

    /** Средний квадрат отсчётов (в долях полной шкалы) на отрезке от [startUs] длиной [WINDOW_US]. */
    private fun decodeWindow(extractor: MediaExtractor, codec: MediaCodec, startUs: Long): Double? {
        extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        codec.flush()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var floatPcm = false
        var sum = 0.0
        var count = 0L
        var guard = 0
        val deadline = System.nanoTime() + 6_000_000_000L
        while (System.nanoTime() < deadline && guard++ < 4000) {
            if (!inputDone) {
                val inIndex = codec.dequeueInputBuffer(5_000)
                if (inIndex >= 0) {
                    val buf = codec.getInputBuffer(inIndex) ?: return null
                    val n = extractor.readSampleData(buf, 0)
                    if (n < 0) {
                        codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inIndex, 0, n, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val outIndex = codec.dequeueOutputBuffer(info, 5_000)
            if (outIndex >= 0) {
                val out = codec.getOutputBuffer(outIndex)
                if (out != null && info.size > 0 && info.presentationTimeUs >= startUs) {
                    out.position(info.offset)
                    out.limit(info.offset + info.size)
                    val ordered = out.order(ByteOrder.nativeOrder())
                    if (floatPcm) {
                        val fb = ordered.asFloatBuffer()
                        while (fb.hasRemaining()) {
                            val v = fb.get().toDouble()
                            sum += v * v
                            count++
                        }
                    } else {
                        val sb = ordered.asShortBuffer()
                        while (sb.hasRemaining()) {
                            val v = sb.get() / 32768.0
                            sum += v * v
                            count++
                        }
                    }
                }
                val ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                val pts = info.presentationTimeUs
                codec.releaseOutputBuffer(outIndex, false)
                if (ended || pts >= startUs + WINDOW_US) break
            } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val f = codec.outputFormat
                floatPcm = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                    f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            }
        }
        return if (count > 0) sum / count else null
    }
}

/**
 * Кэш измеренной громкости: в памяти и в файле (одна строка на трек). Ключ включает размер и дату
 * файла, поэтому изменённый файл будет измерен заново. Треки из архивов и с FTP (потоком) не измеряются.
 */
class LoudnessStore(private val file: File) {
    private val map = ConcurrentHashMap<String, Float>()

    init {
        try {
            if (file.exists()) {
                file.forEachLine { line ->
                    val t = line.lastIndexOf('\t')
                    if (t > 0) line.substring(t + 1).toFloatOrNull()?.let { map[line.substring(0, t)] = it }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun keyOf(id: String): String? {
        val f = MediaRef.of(id).file ?: return null
        if (!f.isFile) return null
        return "${f.absolutePath}|${f.length()}|${f.lastModified()}"
    }

    /** Уровень в dBFS, если трек уже измерен. */
    fun get(id: String): Float? {
        val v = map[keyOf(id) ?: return null] ?: return null
        return if (v.isNaN()) null else v
    }

    /** Измерен ли трек (или измерить его нельзя) — тогда повторять не нужно. */
    fun isKnown(id: String): Boolean {
        val k = keyOf(id) ?: return true
        return map.containsKey(k)
    }

    /** Измеряет трек (долго — вызывать не из главного потока) и запоминает результат. */
    fun measure(id: String) {
        val k = keyOf(id) ?: return
        if (map.containsKey(k)) return
        val db = LoudnessAnalyzer.measure(MediaRef.of(id).file!!.absolutePath)
        if (db == null) {
            map[k] = Float.NaN // в этом запуске не пробуем снова, на диск не пишем
            return
        }
        map[k] = db
        try {
            file.appendText("$k\t$db\n")
        } catch (_: Exception) {
        }
    }
}
