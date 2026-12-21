package dev.ronova.gryphonis.media

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * Таймер сна для музыки: через заданное время музыка плавно затихает и ставится на паузу, либо
 * останавливается в конце текущего трека. Работает в службе воспроизведения (пока приложение
 * свёрнуто, таймер идёт), состояние для экрана плеера — в полях ниже.
 */
object SleepTimer {
    private const val FADE_MS = 8_000L

    /** Таймер запущен (на время или «до конца трека»). */
    var active by mutableStateOf(false)
        private set

    /** Режим «после этого трека». */
    var untilTrackEnd by mutableStateOf(false)
        private set

    /** Сколько осталось (для таймера на время). */
    var remainingMs by mutableStateOf(0L)
        private set

    private val handler = Handler(Looper.getMainLooper())
    private var endAt = 0L
    private var player: ExoPlayer? = null
    private var fadeSink: ((Float) -> Unit)? = null

    private val tickRunnable = object : Runnable {
        override fun run() {
            val left = endAt - SystemClock.elapsedRealtime()
            if (left <= 0L) {
                player?.pause()
                reset()
                return
            }
            remainingMs = left
            if (left <= FADE_MS) fadeSink?.invoke((left.toFloat() / FADE_MS).coerceIn(0f, 1f))
            handler.postDelayed(this, if (left <= FADE_MS) 100L else minOf(1000L, left - FADE_MS))
        }
    }

    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (untilTrackEnd && !playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) reset()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            // плеер закрыли («Остановить и закрыть») — таймер больше не нужен
            if (active && player?.mediaItemCount == 0) cancel()
        }
    }

    fun attach(p: ExoPlayer, fade: (Float) -> Unit) {
        player = p
        fadeSink = fade
        p.addListener(listener)
    }

    fun detach() {
        cancel()
        player?.removeListener(listener)
        player = null
        fadeSink = null
    }

    fun startMinutes(minutes: Int) {
        cancel()
        endAt = SystemClock.elapsedRealtime() + minutes * 60_000L
        active = true
        remainingMs = minutes * 60_000L
        handler.post(tickRunnable)
    }

    fun startAfterTrack() {
        cancel()
        untilTrackEnd = true
        active = true
        player?.pauseAtEndOfMediaItems = true
    }

    fun cancel() {
        handler.removeCallbacks(tickRunnable)
        if (untilTrackEnd) player?.pauseAtEndOfMediaItems = false
        reset()
    }

    private fun reset() {
        handler.removeCallbacks(tickRunnable)
        if (untilTrackEnd) player?.pauseAtEndOfMediaItems = false
        active = false
        untilTrackEnd = false
        remainingMs = 0L
        fadeSink?.invoke(1f)
    }
}
