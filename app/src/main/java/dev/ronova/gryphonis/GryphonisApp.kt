package dev.ronova.gryphonis

import android.app.Application
import dev.ronova.gryphonis.data.OnboardingStore
import dev.ronova.gryphonis.data.SettingsRepository
import dev.ronova.gryphonis.data.ZipCrypt
import dev.ronova.gryphonis.vault.Vaults
import java.io.File
import dev.ronova.gryphonis.install.PackageInstall
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class GryphonisApp : Application() {
    val settingsRepo: SettingsRepository by lazy { SettingsRepository(this) }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Обучение: смотрим, новая ли это установка, раньше, чем приложение что-либо запишет.
        // Решение сохраняется один раз; у тех, у кого приложение уже было, обучение само не появится.
        val fresh = OnboardingStore.looksLikeFreshInstall(this)
        appScope.launch { OnboardingStore.decideOnce(this@GryphonisApp, fresh) }
        // временные копии пакетов могли остаться, если приложение закрыли посреди установки
        Thread {
            PackageInstall.cleanCache(this)
            // расшифрованные копии из сейфа не переживают перезапуск приложения
            Vaults.clearTemp(this)
            Vaults.load(this)
            // расшифрованные внутренние архивы (скрытые имена) тоже не переживают перезапуск
            ZipCrypt.tempRoot = File(cacheDir, "archive_open")
            ZipCrypt.clearTemp()
        }.start()
    }
}
