/*
 * Copyright (c) 2026 Ronova
 * AudioLeveler.kt is part of Gryphonis.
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
import android.media.audiofx.LoudnessEnhancer
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.pow

/**
 * Выравнивание громкости между треками. Живёт в службе воспроизведения рядом с плеером.
 *
 * Для каждого трека известен средний уровень ([LoudnessAnalyzer]); поправка применяется при старте трека:
 * отрицательная — через громкость плеера, положительная — через [LoudnessEnhancer] (у него есть лимитер,
 * поэтому подъём не даёт клиппинга). Режимы:
 *  — «по каждому треку»: все треки подтягиваются к одному стандартному уровню;
 *  — «по плейлисту»: треки подтягиваются к среднему (медианному) уровню текущей очереди,
 *    общая громкость очереди остаётся примерно прежней.
 * Измеряются только локальные файлы; треки, которые играют потоком (архив, FTP), остаются как есть.
 */
class AudioLeveler(context: Context, private val player: ExoPlayer) : Player.Listener {

    private companion object {
        const val TARGET_DB = -16f
        const val MIN_GAIN = -12f
        const val MAX_GAIN = 9f
    }

    private val handler = Handler(Looper.getMainLooper())
    private val dispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "gryphonis-loudness").apply { priority = Thread.MIN_PRIORITY } }
        .asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val store = LoudnessStore(File(context.applicationContext.filesDir, "loudness.tsv"))

    private var enhancer: LoudnessEnhancer? = null
    private var sessionId = C.AUDIO_SESSION_ID_UNSET
    private var boostMb = 0
    private var levelVolume = 1f
    private var fade = 1f
    private var analysis: Job? = null
    private var appliedId: String? = null
    private var appliedKnown = false
    private val restartAnalysis = Runnable { startAnalysis() }

    init {
        player.addListener(this)
        Leveling.onChanged = {
            handler.post {
                applyForCurrent(force = true)
                startAnalysis()
            }
        }
        onAudioSessionIdChanged(player.audioSessionId)
        applyForCurrent(force = false)
        startAnalysis()
    }

    /** Множитель громкости от таймера сна (плавное затухание). */
    fun setFade(value: Float) {
        fade = value
        pushVolume()
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        player.removeListener(this)
        Leveling.onChanged = null
        analysis?.cancel()
        scope.cancel()
        dispatcher.close()
        try {
            enhancer?.release()
        } catch (_: Exception) {
        }
        enhancer = null
    }

    // ---------------------------------------------------------------- события плеера

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        applyForCurrent(force = false)
        scheduleAnalysis()
    }

    override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
        applyForCurrent(force = false)
        scheduleAnalysis()
    }

    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        try {
            enhancer?.release()
        } catch (_: Exception) {
        }
        enhancer = null
        sessionId = audioSessionId
        pushBoost()
    }

    // ---------------------------------------------------------------- расчёт

    private fun scheduleAnalysis() {
        handler.removeCallbacks(restartAnalysis)
        handler.postDelayed(restartAnalysis, 300)
    }

    private fun startAnalysis() {
        analysis?.cancel()
        val mode = Leveling.mode
        val n = player.mediaItemCount
        if (mode == LevelMode.OFF || n == 0) return
        val cur = player.currentMediaItemIndex.coerceIn(0, n - 1)
        // «по треку»: текущий и два следующих; «по плейлисту»: вся очередь, начиная с текущего
        val limit = if (mode == LevelMode.TRACK) minOf(n, 3) else n
        val ids = (0 until limit).map { player.getMediaItemAt((cur + it) % n).mediaId }
        analysis = scope.launch {
            for (id in ids) {
                if (!isActive) return@launch
                if (store.isKnown(id)) continue
                store.measure(id)
                handler.post { applyForCurrent(force = false) }
            }
        }
    }

    private fun gainFor(id: String): Float? {
        val level = store.get(id) ?: return null
        val gain = when (Leveling.mode) {
            LevelMode.OFF -> 0f
            LevelMode.TRACK -> TARGET_DB - level
            LevelMode.PLAYLIST -> {
                val known = ArrayList<Float>()
                for (i in 0 until player.mediaItemCount) store.get(player.getMediaItemAt(i).mediaId)?.let { known.add(it) }
                if (known.size < 2) 0f else median(known) - level
            }
        }
        return gain.coerceIn(MIN_GAIN, MAX_GAIN)
    }

    private fun median(values: List<Float>): Float {
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2f
    }

    /**
     * Поправка выбирается один раз при старте трека и не «плывёт» посреди него; единственное исключение —
     * когда трек только что измерили (через долю секунды после старта) или пользователь сменил режим.
     */
    private fun applyForCurrent(force: Boolean) {
        val id = player.currentMediaItem?.mediaId ?: return
        if (Leveling.mode == LevelMode.OFF) {
            setGain(0f)
            appliedId = id
            appliedKnown = true
            return
        }
        val isNew = id != appliedId
        if (!isNew && !force && appliedKnown) return
        val g = gainFor(id)
        if (isNew || force) {
            setGain(g ?: 0f)
            appliedKnown = g != null
        } else if (g != null) {
            setGain(g)
            appliedKnown = true
        }
        appliedId = id
    }

    private fun setGain(gainDb: Float) {
        levelVolume = if (gainDb < 0f) 10.0.pow(gainDb / 20.0).toFloat() else 1f
        boostMb = if (gainDb > 0f) (gainDb * 100).toInt() else 0
        pushVolume()
        pushBoost()
    }

    private fun pushVolume() {
        player.volume = (levelVolume * fade).coerceIn(0f, 1f)
    }

    private fun pushBoost() {
        try {
            if (boostMb > 0) {
                if (enhancer == null && sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId != 0) {
                    enhancer = LoudnessEnhancer(sessionId)
                }
                enhancer?.let {
                    it.setTargetGain(boostMb)
                    it.enabled = true
                }
            } else {
                enhancer?.enabled = false
            }
        } catch (_: Exception) {
            // эффект недоступен на этом устройстве — остаётся только понижение громкости
        }
    }
}
