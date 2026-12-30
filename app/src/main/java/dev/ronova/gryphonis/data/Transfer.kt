/*
 * Copyright (c) 2026 Ronova
 * Transfer.kt is part of Gryphonis.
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
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class TransferState(
    val title: String,
    val current: String = "",
    val done: Long = 0,
    val total: Long = 0,
    val bytesMode: Boolean = true,
    val filesDone: Int = 0,
    val filesTotal: Int = 0,
    val speed: Long = 0,
    val etaSeconds: Long = -1,
    val error: String? = null,
) {
    val fraction: Float get() = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
}

sealed interface TransferResult {
    data object Success : TransferResult
    data object Cancelled : TransferResult
    data class Failed(val message: String) : TransferResult
}

/** Итог последней операции: по нему служба решает, показывать ли уведомление о завершении. */
class TransferOutcome(val title: String, val result: TransferResult, val elapsedMs: Long)

/** Передаётся в долгие операции: считает прогресс, скорость и оставшееся время. */
class ProgressTracker(
    private val job: Job,
    private val title: String,
    private val bytesMode: Boolean,
    private val publish: (TransferState) -> Unit,
) {
    private var total = 0L
    private var done = 0L
    private var filesTotal = 0
    private var filesDone = 0
    private var current = ""

    private val startNs = System.nanoTime()
    private var lastPublishNs = 0L
    private var lastSpeedNs = startNs
    private var lastSpeedDone = 0L
    private var speed = 0.0

    fun check() = job.ensureActive()

    fun begin(total: Long, files: Int) {
        this.total = total
        this.filesTotal = files
        push(true)
    }

    /** Начинает новый этап с нуля (например, «копирование», а затем «установка»). */
    fun restart(total: Long, files: Int) {
        done = 0
        filesDone = 0
        lastSpeedDone = 0
        lastSpeedNs = System.nanoTime()
        speed = 0.0
        begin(total, files)
    }

    fun file(name: String) {
        check()
        current = name
        push(true)
    }

    fun fileDone(n: Int = 1) {
        filesDone += n
        push(false)
    }

    fun add(n: Long) {
        done += n
        check()
        push(false)
    }

    private fun push(force: Boolean) {
        val now = System.nanoTime()
        if (!force && now - lastPublishNs < 120_000_000L) return
        val dt = (now - lastSpeedNs) / 1e9
        if (dt >= 0.4) {
            val inst = (done - lastSpeedDone) / dt
            speed = if (speed == 0.0) inst else speed * 0.7 + inst * 0.3
            lastSpeedDone = done
            lastSpeedNs = now
        }
        val remaining = total - done
        val eta = if (speed > 0.5 && total > 0 && remaining >= 0) (remaining / speed).toLong() else -1L
        lastPublishNs = now
        publish(
            TransferState(
                title = title,
                current = current,
                done = done,
                total = total,
                bytesMode = bytesMode,
                filesDone = filesDone,
                filesTotal = filesTotal,
                speed = speed.toLong(),
                etaSeconds = eta,
            )
        )
    }
}

object TransferManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<TransferState?>(null)
    val state: StateFlow<TransferState?> = _state.asStateFlow()
    private var job: Job? = null
    private var appContext: Context? = null

    /** Окно прогресса свёрнуто: операция идёт в фоне, прогресс виден в уведомлении и на плашке. */
    private val _hidden = MutableStateFlow(false)
    val hidden: StateFlow<Boolean> = _hidden.asStateFlow()

    @Volatile
    var lastOutcome: TransferOutcome? = null
        private set

    val busy: Boolean get() = job?.isActive == true

    fun init(app: Context) {
        appContext = app.applicationContext
    }

    fun hide() {
        if (busy && _state.value?.error == null) _hidden.value = true
    }

    fun show() {
        _hidden.value = false
    }

    /**
     * Запускает операцию. Возвращает false, если уже идёт другая. Пока операция идёт, работает служба
     * [TransferService] с уведомлением: система не убивает копирование, когда приложение свёрнуто.
     */
    fun run(
        title: String,
        bytesMode: Boolean = true,
        onResult: (TransferResult) -> Unit = {},
        block: (ProgressTracker) -> Unit,
    ): Boolean {
        if (busy) return false
        _hidden.value = false
        _state.value = TransferState(title = title, bytesMode = bytesMode)
        appContext?.let { TransferService.start(it) }
        val startedAt = SystemClock.elapsedRealtime()
        job = scope.launch {
            val tracker = ProgressTracker(this.coroutineContext[Job]!!, title, bytesMode) { _state.value = it }
            fun finish(result: TransferResult, next: TransferState?) {
                lastOutcome = TransferOutcome(title, result, SystemClock.elapsedRealtime() - startedAt)
                _hidden.value = false
                _state.value = next
                onResult(result)
            }
            try {
                block(tracker)
                finish(TransferResult.Success, null)
            } catch (e: CancellationException) {
                finish(TransferResult.Cancelled, null)
            } catch (e: Throwable) {
                val msg = e.message ?: e.javaClass.simpleName
                finish(TransferResult.Failed(msg), TransferState(title = title, bytesMode = bytesMode, error = msg))
            }
        }
        return true
    }

    fun cancel() {
        job?.cancel()
    }

    fun dismissError() {
        if (_state.value?.error != null) _state.value = null
    }
}
