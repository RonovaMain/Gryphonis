/*
 * Copyright (c) 2026 Ronova
 * Onboarding.kt is part of Gryphonis.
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
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.File
import kotlin.math.abs

private val Context.onboardingStore: DataStore<Preferences> by preferencesDataStore(name = "onboarding")

/**
 * Статус экрана обучения.
 * UNKNOWN — хранилище ещё не прочитано или решение ещё не записано (ничего не показываем);
 * PENDING — новая установка, обучение ещё не пройдено (показываем, продолжая с сохранённой страницы);
 * DONE — пройдено до конца; SKIPPED — пропущено; LEGACY — приложение уже стояло до появления обучения.
 * Сами по себе показываются только PENDING. Пройти обучение заново можно в настройках в любом статусе.
 */
enum class OnboardingStatus { UNKNOWN, PENDING, DONE, SKIPPED, LEGACY }

data class OnboardingState(
    val ready: Boolean = false,
    val status: OnboardingStatus = OnboardingStatus.UNKNOWN,
    /** Страница, на которой остановились (если приложение закрыли посреди обучения). */
    val page: Int = 0,
    /** Версия набора подсказок, которую видел пользователь (на будущее: новые подсказки для новых функций). */
    val seenRevision: Int = 0,
    /** Когда обучение было пройдено или пропущено (мс), 0 — ещё нет. */
    val finishedAt: Long = 0L,
)

object OnboardingStore {
    /** Текущая версия набора подсказок. */
    const val REVISION = 1

    private val STATUS = stringPreferencesKey("status")
    private val PAGE = intPreferencesKey("page")
    private val REV = intPreferencesKey("seen_revision")
    private val FINISHED_AT = longPreferencesKey("finished_at")

    fun flow(ctx: Context): Flow<OnboardingState> = ctx.applicationContext.onboardingStore.data
        .catch { emit(emptyPreferences()) }
        .map { p ->
            OnboardingState(
                ready = true,
                status = p[STATUS]?.let { runCatching { OnboardingStatus.valueOf(it) }.getOrNull() } ?: OnboardingStatus.UNKNOWN,
                page = p[PAGE] ?: 0,
                seenRevision = p[REV] ?: 0,
                finishedAt = p[FINISHED_AT] ?: 0L,
            )
        }

    /**
     * Решение принимается один раз за всю жизнь установки и сразу записывается:
     * дальше статус только читается, поэтому обновления приложения его не сбрасывают.
     */
    suspend fun decideOnce(ctx: Context, freshInstall: Boolean) {
        ctx.applicationContext.onboardingStore.edit { p ->
            if (p[STATUS] == null) {
                p[STATUS] = (if (freshInstall) OnboardingStatus.PENDING else OnboardingStatus.LEGACY).name
                p[PAGE] = 0
            }
        }
    }

    suspend fun savePage(ctx: Context, page: Int) {
        ctx.applicationContext.onboardingStore.edit { p ->
            if (p[STATUS] == OnboardingStatus.PENDING.name) p[PAGE] = page
        }
    }

    /** completed = true — дошли до конца, false — нажали «Пропустить». */
    suspend fun finish(ctx: Context, completed: Boolean) {
        ctx.applicationContext.onboardingStore.edit { p ->
            val cur = p[STATUS]
            // повторный проход из настроек не превращает «пройдено» в «пропущено»
            val next = when {
                completed -> OnboardingStatus.DONE
                cur == OnboardingStatus.DONE.name -> OnboardingStatus.DONE
                else -> OnboardingStatus.SKIPPED
            }
            p[STATUS] = next.name
            p[PAGE] = 0
            p[REV] = REVISION
            p[FINISHED_AT] = System.currentTimeMillis()
        }
    }

    /**
     * Похоже ли на самую первую установку. Вызывается в Application.onCreate до того, как приложение
     * успеет что-то записать. Две проверки:
     * 1) время установки совпадает со временем последнего обновления (после обновления оно отличается);
     * 2) нет данных, которые оставляют прошлые версии Gryphonis (настройки, оформление, история, корзина…).
     */
    fun looksLikeFreshInstall(ctx: Context): Boolean {
        val sameTimes = try {
            val pm = ctx.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(ctx.packageName, 0)
            }
            abs(info.lastUpdateTime - info.firstInstallTime) < 2_000L
        } catch (e: Exception) {
            true
        }
        return sameTimes && !hasOldData(ctx)
    }

    private fun hasOldData(ctx: Context): Boolean = try {
        val files = ctx.filesDir
        val dataStores = File(files, "datastore")
        val prefsDir = File(files.parentFile, "shared_prefs")
        val oldStores = listOf("gryphonis_settings.preferences_pb", "look.preferences_pb")
        val oldPrefs = listOf("view_history.xml", "video_resume.xml", "text_editor.xml", "sftp_host_keys.xml")
        oldStores.any { File(dataStores, it).exists() } ||
            oldPrefs.any { File(prefsDir, it).exists() } ||
            prefsDir.listFiles()?.any { it.name.startsWith("folder_view") } == true ||
            File(files, "trash").exists() ||
            File(files, "trash_index.json").exists() ||
            File(files, "sftp_host_key.txt").exists()
    } catch (e: Exception) {
        false
    }
}
