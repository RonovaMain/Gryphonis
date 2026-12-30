/*
 * Copyright (c) 2026 Ronova
 * GryphonisApp.kt is part of Gryphonis.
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

package dev.ronova.gryphonis

import android.app.Activity
import android.app.Application
import android.os.Bundle
import dev.ronova.gryphonis.data.TransferManager
import dev.ronova.gryphonis.media.Leveling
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
    private var startedActivities = 0

    companion object {
        /** Открыт ли сейчас хотя бы один экран приложения (нужно, чтобы не слать лишние уведомления). */
        @Volatile
        var inForeground = false
            private set
    }

    override fun onCreate() {
        super.onCreate()
        TransferManager.init(this)
        Leveling.init(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                startedActivities++
                inForeground = true
            }

            override fun onActivityStopped(activity: Activity) {
                startedActivities = maxOf(0, startedActivities - 1)
                inForeground = startedActivities > 0
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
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
