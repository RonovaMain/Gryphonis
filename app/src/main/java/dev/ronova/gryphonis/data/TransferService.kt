/*
 * Copyright (c) 2026 Ronova
 * TransferService.kt is part of Gryphonis.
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

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.ronova.gryphonis.GryphonisApp
import dev.ronova.gryphonis.MainActivity
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.util.formatEta
import dev.ronova.gryphonis.util.formatSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Держит процесс живым, пока идёт копирование, перемещение, архивация или обмен по сети (FTP, SFTP, SMB…).
 * Все долгие операции идут через [TransferManager], поэтому служба работает для всех сразу.
 * В уведомлении — прогресс и кнопка «Отмена»; если операция была долгой и приложение свёрнуто,
 * по её окончании приходит отдельное уведомление с итогом.
 */
class TransferService : Service() {

    companion object {
        private const val ACTION_CANCEL = "dev.ronova.gryphonis.TRANSFER_CANCEL"
        private const val CHANNEL_PROGRESS = "file_transfer"
        private const val CHANNEL_RESULT = "file_transfer_result"
        private const val NOTIF_ID = 2122
        private const val RESULT_ID = 2123

        /** Итоговое уведомление показываем только после операций дольше этого времени. */
        private const val RESULT_MIN_MS = 3_000L

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, TransferService::class.java))
            } catch (_: Exception) {
                // не удалось запустить службу — операция всё равно пойдёт, просто без защиты в фоне
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var watcher: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var lastNotifyMs = 0L
    @Volatile
    private var finished = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            TransferManager.cancel()
            return START_NOT_STICKY
        }
        ensureChannels()
        val first = TransferManager.state.value ?: TransferState(title = getString(R.string.app_name))
        val notification = buildProgress(first)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
        acquireLocks()
        finished = false
        watcher?.cancel()
        watcher = scope.launch {
            TransferManager.state.collect { s ->
                if (s == null || s.error != null) finish() else update(s)
            }
        }
        return START_NOT_STICKY
    }

    private fun update(s: TransferState) {
        if (finished) return
        val now = System.currentTimeMillis()
        if (now - lastNotifyMs < 800) return // уведомление обновляем примерно раз в секунду
        lastNotifyMs = now
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildProgress(s))
    }

    private fun finish() {
        if (finished) return
        finished = true
        val outcome = TransferManager.lastOutcome
        releaseLocks()
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (outcome != null && outcome.elapsedMs >= RESULT_MIN_MS && !GryphonisApp.inForeground) {
            when (val r = outcome.result) {
                TransferResult.Success -> postResult(outcome.title, getString(R.string.done))
                is TransferResult.Failed -> postResult(outcome.title, r.message)
                TransferResult.Cancelled -> {}
            }
        }
        stopSelf()
    }

    private fun postResult(title: String, text: String) {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        getSystemService(NotificationManager::class.java).notify(RESULT_ID, n)
    }

    private fun buildProgress(s: TransferState): Notification {
        val details = buildList {
            if (s.filesTotal > 1) add(getString(R.string.files_fmt, s.filesDone, s.filesTotal))
            if (s.bytesMode && s.speed > 0) add(getString(R.string.speed_fmt, formatSize(this@TransferService, s.speed)))
            if (s.etaSeconds >= 0) add(getString(R.string.eta_left, formatEta(this@TransferService, s.etaSeconds)))
        }.joinToString(" • ")
        val current = if (s.current.isEmpty()) "…" else s.current
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, TransferService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(s.title)
            .setContentText(current)
            .setStyle(NotificationCompat.BigTextStyle().bigText(if (details.isEmpty()) current else "$current\n$details"))
            .setProgress(1000, (s.fraction * 1000).toInt(), s.total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(R.drawable.ic_notification, getString(R.string.cancel), cancel)
            .build()
    }

    private fun ensureChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        val name = getString(R.string.transfer_channel)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_PROGRESS, name, NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_RESULT, name + " ✓", NotificationManager.IMPORTANCE_LOW))
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        if (wakeLock != null) return
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Gryphonis:transfer").apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L) // страховка: не держим процесс бодрствующим вечно
            }
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Gryphonis:transfer").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseLocks() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
            wifiLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        wakeLock = null
        wifiLock = null
    }

    override fun onDestroy() {
        releaseLocks()
        scope.cancel()
        super.onDestroy()
    }
}
