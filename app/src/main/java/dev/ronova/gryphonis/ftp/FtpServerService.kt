/*
 * Copyright (c) 2026 Ronova
 * FtpServerService.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.ftp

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
import dev.ronova.gryphonis.MainActivity
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.util.NetUtil
import dev.ronova.gryphonis.util.StorageUtil
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FtpUiState(
    val running: Boolean = false,
    val port: Int = 0,
    val addresses: List<String> = emptyList(),
    val clients: Int = 0,
    val sent: Long = 0,
    val received: Long = 0,
    val log: List<String> = emptyList(),
    val error: String? = null,
    /** Сервер работает по SFTP (шифрованное соединение), а не по FTP. */
    val sftp: Boolean = false,
    /** Отпечаток ключа SFTP-сервера: его сверяют при первом подключении. */
    val fingerprint: String = "",
)

object FtpServerManager {
    private val _state = MutableStateFlow(FtpUiState())
    val state: StateFlow<FtpUiState> = _state.asStateFlow()

    fun update(block: (FtpUiState) -> FtpUiState) {
        _state.update(block)
    }

    fun appendLog(line: String) {
        _state.update { it.copy(log = (it.log + line).takeLast(80)) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }
}

class FtpServerService : Service() {

    companion object {
        const val ACTION_START = "dev.ronova.gryphonis.FTP_START"
        const val ACTION_STOP = "dev.ronova.gryphonis.FTP_STOP"
        private const val EXTRA_PORT = "port"
        private const val EXTRA_USER = "user"
        private const val EXTRA_PASS = "pass"
        private const val EXTRA_RO = "ro"
        private const val EXTRA_SFTP = "sftp"
        private const val EXTRA_ROOT = "root"
        private const val CHANNEL_ID = "ftp_server"
        private const val NOTIF_ID = 2121

        fun start(context: Context, port: Int, user: String, pass: String, readOnly: Boolean, sftp: Boolean = false, root: String? = null) {
            val i = Intent(context, FtpServerService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_PORT, port)
                .putExtra(EXTRA_USER, user)
                .putExtra(EXTRA_PASS, pass)
                .putExtra(EXTRA_RO, readOnly)
                .putExtra(EXTRA_SFTP, sftp)
                .putExtra(EXTRA_ROOT, root)
            ContextCompat.startForegroundService(context, i)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FtpServerService::class.java))
        }
    }

    private var server: FtpServer? = null
    private var sftpServer: SftpServer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var statsJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            return START_NOT_STICKY
        }
        val port = intent?.getIntExtra(EXTRA_PORT, 2121) ?: 2121
        val user = intent?.getStringExtra(EXTRA_USER).orEmpty()
        val pass = intent?.getStringExtra(EXTRA_PASS).orEmpty()
        val readOnly = intent?.getBooleanExtra(EXTRA_RO, false) ?: false
        val sftp = intent?.getBooleanExtra(EXTRA_SFTP, false) ?: false

        // какой накопитель открыт клиентам; если его уже вынули — сервер не стартует с чужой папкой
        val root = intent?.getStringExtra(EXTRA_ROOT)?.let { File(it) } ?: StorageUtil.internalRoot()
        val ips = NetUtil.localIps()
        ensureChannel()
        val notification = buildNotification(port, ips, sftp)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
        if (!root.isDirectory) {
            FtpServerManager.update { s -> s.copy(error = getString(R.string.ftp_err_storage)) }
            stopEverything()
        } else if (sftp) {
            startSftp(root, port, user, pass, readOnly, ips)
        } else {
            startServer(root, port, user, pass, readOnly, ips)
        }
        return START_NOT_STICKY
    }

    private fun startSftp(root: File, port: Int, user: String, pass: String, readOnly: Boolean, ips: List<String>) {
        server?.stop()
        server = null
        sftpServer?.stop()
        sftpServer = null
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US)
        val srv = SftpServer(
            root,
            port,
            user,
            pass,
            readOnly,
            File(filesDir, "sftp_host_key.txt"),
            { line -> FtpServerManager.appendLog(stamp.format(Date()) + "  " + line) },
            { n -> FtpServerManager.update { s -> s.copy(clients = n) } },
        )
        try {
            srv.start()
            sftpServer = srv
            acquireLocks()
            FtpServerManager.update { s ->
                FtpUiState(
                    running = true,
                    port = port,
                    addresses = ips.map { "sftp://$it:$port" },
                    log = s.log,
                    sftp = true,
                    fingerprint = srv.fingerprint(),
                )
            }
            statsJob?.cancel()
            statsJob = scope.launch {
                while (isActive) {
                    delay(1000)
                    FtpServerManager.update { s -> s.copy(sent = srv.bytesSent.get(), received = srv.bytesReceived.get()) }
                }
            }
        } catch (e: Exception) {
            FtpServerManager.update { s -> s.copy(running = false, error = e.message ?: e.javaClass.simpleName) }
            stopEverything()
        }
    }

    private fun startServer(root: File, port: Int, user: String, pass: String, readOnly: Boolean, ips: List<String>) {
        server?.stop()
        server = null
        sftpServer?.stop()
        sftpServer = null
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US)
        val srv = FtpServer(
            root = root,
            port = port,
            username = user,
            password = pass,
            readOnly = readOnly,
            log = { FtpServerManager.appendLog(stamp.format(Date()) + "  " + it) },
            onClients = { n -> FtpServerManager.update { s -> s.copy(clients = n) } },
        )
        try {
            srv.start()
            server = srv
            acquireLocks()
            FtpServerManager.update { s ->
                FtpUiState(
                    running = true,
                    port = port,
                    addresses = ips.map { "ftp://$it:$port" },
                    log = s.log,
                )
            }
            statsJob?.cancel()
            statsJob = scope.launch {
                while (isActive) {
                    delay(1000)
                    FtpServerManager.update { s -> s.copy(sent = srv.bytesSent.get(), received = srv.bytesReceived.get()) }
                }
            }
        } catch (e: Exception) {
            FtpServerManager.update { s -> s.copy(running = false, error = e.message ?: e.javaClass.simpleName) }
            stopEverything()
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Gryphonis:ftp").apply {
                setReferenceCounted(false)
                acquire()
            }
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Gryphonis:ftp").apply {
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

    private fun stopEverything() {
        statsJob?.cancel()
        server?.stop()
        server = null
        sftpServer?.stop()
        sftpServer = null
        releaseLocks()
        FtpServerManager.update { s -> s.copy(running = false, clients = 0, addresses = emptyList(), fingerprint = "") }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        statsJob?.cancel()
        server?.stop()
        server = null
        sftpServer?.stop()
        sftpServer = null
        releaseLocks()
        FtpServerManager.update { s -> s.copy(running = false, clients = 0, addresses = emptyList(), fingerprint = "") }
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.ftp_channel), NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(port: Int, ips: List<String>, sftp: Boolean): Notification {
        val scheme = if (sftp) "sftp" else "ftp"
        val address = ips.firstOrNull()?.let { "$scheme://$it:$port" } ?: ":$port"
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, FtpServerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(if (sftp) R.string.sftp_notif_title else R.string.ftp_notif_title))
            .setContentText(address)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(R.drawable.ic_notification, getString(R.string.stop), stopIntent)
            .build()
    }
}
