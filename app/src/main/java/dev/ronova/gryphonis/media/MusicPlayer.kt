/*
 * Copyright (c) 2026 Ronova
 * MusicPlayer.kt is part of Gryphonis.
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

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dev.ronova.gryphonis.data.FileKind
import dev.ronova.gryphonis.data.kindOf
import dev.ronova.gryphonis.stream.MediaRef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Строка очереди. [index] — позиция в очереди плеера (она же порядок воспроизведения: при включённом
 * Shuffle очередь физически перетасована), [id] — путь к файлу или адрес gstream:, [key] — уникальный
 * ключ строки (id + номер повтора), чтобы список не падал, если один трек стоит в очереди дважды.
 */
data class QueueItem(val index: Int, val id: String, val title: String, val key: String)

private suspend fun <T> ListenableFuture<T>.awaitOn(executor: Executor): T =
    suspendCancellableCoroutine { cont ->
        addListener(
            {
                try {
                    cont.resume(get())
                } catch (e: Exception) {
                    cont.resumeWithException(e)
                }
            },
            executor,
        )
        cont.invokeOnCancellation { cancel(false) }
    }

/**
 * Единая точка управления музыкой. Плеер живёт в [PlaybackService], а здесь —
 * подключение к нему (MediaController) и состояние для Compose-интерфейса.
 */
object MusicPlayer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var connecting: Deferred<MediaController>? = null

    // ---- состояние для UI
    var hasMedia by mutableStateOf(false)
        private set
    var playWhenReady by mutableStateOf(false)
        private set
    var buffering by mutableStateOf(false)
        private set
    var currentPath by mutableStateOf<String?>(null)
        private set
    var title by mutableStateOf<String?>(null)
        private set
    var artist by mutableStateOf<String?>(null)
        private set
    var index by mutableStateOf(0)
        private set
    var count by mutableStateOf(0)
        private set
    var queue by mutableStateOf<List<QueueItem>>(emptyList())
        private set
    /** Ключ строки очереди, которая играет сейчас (см. [QueueItem.key]). */
    var currentKey by mutableStateOf<String?>(null)
        private set
    /**
     * Включён ли Shuffle. Это наш собственный режим: встроенный shuffle ExoPlayer не используется
     * (он помнит один и тот же случайный порядок и не показывается в очереди), вместо него очередь
     * плеера перетасовывается по-настоящему при каждом включении.
     */
    var shuffle by mutableStateOf(false)
        private set

    /** Исходный порядок очереди до перемешивания — чтобы выключение Shuffle вернуло его обратно. */
    private var originalIds: List<String>? = null
    private var lastShuffleTap = 0L
    var repeatMode by mutableStateOf(Player.REPEAT_MODE_OFF)
        private set
    var durationMs by mutableStateOf(0L)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            sync(player, events.containsAny(Player.EVENT_TIMELINE_CHANGED))
            if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && player.playbackState == Player.STATE_READY) {
                error = null
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            this@MusicPlayer.error = error.errorCodeName
        }
    }

    private fun sync(p: Player, rebuildQueue: Boolean) {
        hasMedia = p.mediaItemCount > 0
        playWhenReady = p.playWhenReady && p.playbackState != Player.STATE_ENDED
        buffering = p.playbackState == Player.STATE_BUFFERING
        index = p.currentMediaItemIndex
        count = p.mediaItemCount
        currentPath = p.currentMediaItem?.mediaId?.takeIf { it.isNotEmpty() }
        repeatMode = p.repeatMode
        val d = p.duration
        durationMs = if (d == C.TIME_UNSET || d < 0) 0L else d
        title = p.mediaMetadata.title?.toString()
        artist = p.mediaMetadata.artist?.toString()
        if (rebuildQueue || queue.size != p.mediaItemCount) {
            val seen = HashMap<String, Int>()
            queue = (0 until p.mediaItemCount).map { i ->
                val item = p.getMediaItemAt(i)
                val id = item.mediaId
                val n = (seen[id] ?: 0) + 1
                seen[id] = n
                QueueItem(i, id, item.mediaMetadata.title?.toString() ?: "…", "$id#$n")
            }
        }
        currentKey = queue.getOrNull(index)?.key
    }

    private suspend fun awaitController(context: Context): MediaController {
        val existing = controller
        if (existing != null && existing.isConnected) return existing
        val app = context.applicationContext
        val job = connecting ?: scope.async {
            val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
            val c = MediaController.Builder(app, token).buildAsync().awaitOn(ContextCompat.getMainExecutor(app))
            // встроенный shuffle ExoPlayer больше не используется (мог остаться включённым с прошлой версии)
            if (c.shuffleModeEnabled) c.shuffleModeEnabled = false
            c.addListener(listener)
            controller = c
            sync(c, true)
            c
        }.also { connecting = it }
        try {
            return job.await()
        } finally {
            if (job.isCompleted) connecting = null
        }
    }

    // ---------------------------------------------------------------- запуск

    private fun buildQueue(startId: String, queue: List<String>): Pair<List<MediaItem>, Int> {
        var list = if (queue.isEmpty()) listOf(startId) else queue
        var startIndex = list.indexOf(startId)
        if (startIndex < 0) {
            list = listOf(startId) + list
            startIndex = 0
        }
        // очень большие папки режем окном вокруг выбранного трека (иначе очередь не пролезет через Binder)
        if (list.size > 800) {
            val from = (startIndex - 100).coerceAtLeast(0)
            val to = (from + 800).coerceAtMost(list.size)
            list = list.subList(from, to)
            startIndex -= from
        }
        return list.map { itemFor(it) } to startIndex
    }

    /**
     * MediaItem по id трека. Контроллер возвращает элементы очереди без адреса (uri), поэтому при любой
     * перестановке очереди элементы собираются заново по id.
     */
    private fun itemFor(id: String): MediaItem {
        val ref = MediaRef.of(id)
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(ref.uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(ref.nameWithoutExtension).build())
            .build()
    }

    /** Играет выбранный файл; [queue] — треки в том порядке, в каком они показаны в списке. */
    fun play(context: Context, file: File, queue: List<File> = emptyList()) {
        playIds(context, file.absolutePath, queue.map { it.absolutePath })
    }

    /**
     * То же для id треков: путь к файлу на телефоне или адрес gstream: (файл из архива или с FTP,
     * который играет потоком, без копирования).
     */
    fun playIds(context: Context, startId: String, queue: List<String> = emptyList()) {
        scope.launch {
            try {
                val (items, start) = withContext(Dispatchers.IO) { buildQueue(startId, queue) }
                val c = awaitController(context)
                val sameFile = c.mediaItemCount > 0 && c.currentMediaItem?.mediaId == startId
                if (sameFile) {
                    // тот же набор треков (порядок мог поменяться перемешиванием или ручной перестановкой) —
                    // ничего не трогаем, просто продолжаем играть
                    val have = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }.sorted()
                    val want = items.map { it.mediaId }.sorted()
                    if (have == want) {
                        if (!c.isPlaying) c.play()
                        return@launch
                    }
                }
                // тот же трек, но другая очередь (например, сменили сортировку) — продолжаем с того же места
                val resume = if (sameFile) c.currentPosition else 0L
                if (shuffle && items.size > 1) {
                    // Shuffle включён: выбранный трек играет первым, остальные — в новом случайном порядке
                    originalIds = items.map { it.mediaId }
                    val rest = items.filterIndexed { i, _ -> i != start }.shuffled()
                    c.setMediaItems(listOf(items[start]) + rest, 0, resume)
                } else {
                    originalIds = null
                    c.setMediaItems(items, start, resume)
                }
                c.prepare()
                c.play()
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            }
        }
    }

    // ---------------------------------------------------------------- управление

    fun positionMs(): Long = controller?.currentPosition ?: 0L

    fun togglePlay() {
        val c = controller ?: return
        if (c.playbackState == Player.STATE_ENDED) {
            c.seekToDefaultPosition(0)
            c.play()
        } else if (c.playWhenReady) {
            c.pause()
        } else {
            c.play()
        }
    }

    fun pause() {
        controller?.pause()
    }

    fun next() {
        controller?.seekToNext()
    }

    fun previous() {
        controller?.seekToPrevious()
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
    }

    fun skipTo(i: Int) {
        val c = controller ?: return
        c.seekToDefaultPosition(i)
        c.play()
    }

    /**
     * Shuffle: при включении очередь по-настоящему перетасовывается заново (текущий трек остаётся
     * играть первым, остальные — в новом случайном порядке), так что очередь на экране — это и есть
     * порядок воспроизведения. При выключении возвращается исходный порядок.
     */
    fun toggleShuffle() {
        val c = controller ?: return
        val now = System.currentTimeMillis()
        if (now - lastShuffleTap < 350) return // команды уходят в службу асинхронно — не даём «задвоить»
        lastShuffleTap = now
        if (!shuffle) {
            shuffle = true
            shuffleAround(c, remember = true)
        } else {
            shuffle = false
            restoreOrder(c)
        }
    }

    /** Текущий трек остаётся на месте и играет без пауз, всё остальное убирается и добавляется заново вперемешку. */
    private fun shuffleAround(c: MediaController, remember: Boolean) {
        val n = c.mediaItemCount
        if (n == 0) return
        val ids = (0 until n).map { c.getMediaItemAt(it).mediaId }
        if (remember) originalIds = ids
        if (n < 2) return
        val cur = c.currentMediaItemIndex.coerceIn(0, n - 1)
        val others = ids.filterIndexed { i, _ -> i != cur }.shuffled()
        if (cur < n - 1) c.removeMediaItems(cur + 1, n)
        if (cur > 0) c.removeMediaItems(0, cur)
        c.addMediaItems(others.map { itemFor(it) })
    }

    private fun restoreOrder(c: MediaController) {
        val orig = originalIds
        originalIds = null
        val n = c.mediaItemCount
        if (orig == null || n < 2) return
        val cur = c.currentMediaItemIndex.coerceIn(0, n - 1)
        val nowIds = (0 until n).map { c.getMediaItemAt(it).mediaId }
        val curId = nowIds[cur]
        // исходный порядок без треков, которых уже нет в очереди (удалили), плюс добавленные позже — в конец
        val pool = nowIds.toMutableList()
        val desired = ArrayList<String>(n)
        for (id in orig) if (pool.remove(id)) desired.add(id)
        desired.addAll(pool)
        val p = desired.indexOf(curId)
        if (p < 0) return
        if (cur < n - 1) c.removeMediaItems(cur + 1, n)
        if (cur > 0) c.removeMediaItems(0, cur)
        if (p > 0) c.addMediaItems(0, desired.subList(0, p).map { itemFor(it) })
        if (p < desired.size - 1) c.addMediaItems(desired.subList(p + 1, desired.size).map { itemFor(it) })
    }

    /** Перетаскивание в очереди: трек с позиции [from] на позицию [to]. */
    fun move(from: Int, to: Int) {
        val c = controller ?: return
        val n = c.mediaItemCount
        if (from == to || from !in 0 until n || to !in 0 until n) return
        c.moveMediaItem(from, to)
    }

    /**
     * Убирает из очереди текущий трек (нужно перед удалением файла). Если после него есть трек —
     * плеер сам продолжит со следующего, если очередь опустела — плеер закроется.
     */
    fun removeCurrent() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        val id = c.currentMediaItem?.mediaId
        originalIds = originalIds?.toMutableList()?.also { l -> if (id != null) l.remove(id) }
        c.removeMediaItem(c.currentMediaItemIndex)
    }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /** Останавливает музыку и убирает уведомление. */
    fun stopAndClose() {
        val c = controller ?: return
        c.stop()
        c.clearMediaItems()
        originalIds = null
    }
}
