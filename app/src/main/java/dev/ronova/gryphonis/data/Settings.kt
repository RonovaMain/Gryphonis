/*
 * Copyright (c) 2026 Ronova
 * Settings.kt is part of Gryphonis.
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
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "gryphonis_settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * Цветовая схема приложения. DEFAULT — по умолчанию (пепельно-угольная с коралловым / кремовая с коралловым),
 * GRYPHONIS — фирменная розово-небесная «радуга» с переливами, остальные — однотонные, без градиентов.
 */
enum class AppPalette { DEFAULT, GRYPHONIS, OCEAN, FOREST, VIOLET, ROSE, AMBER, GRAPHITE }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val palette: AppPalette = AppPalette.GRAPHITE,
    val dynamicColor: Boolean = false,
    val showHidden: Boolean = false,
    val sortBy: SortBy = SortBy.NAME,
    val sortAscending: Boolean = true,
    val foldersFirst: Boolean = true,
    val gridView: Boolean = false,
    val showThumbnails: Boolean = true,
    val confirmDelete: Boolean = true,
    val ftpPort: Int = 2121,
    val ftpUser: String = "gryphonis",
    val ftpPassword: String = "",
    val ftpReadOnly: Boolean = false,
    /** Раздавать файлы по SFTP (шифрование) вместо FTP. */
    val serverSftp: Boolean = false,
    /** Накопитель, открытый серверу FTP/SFTP; пусто — внутренняя память. */
    val serverRoot: String = "",
    val sftpPort: Int = 2222,
    val remoteHost: String = "",
    val remotePort: Int = 21,
    val remoteUser: String = "",
    val bookmarks: Set<String> = emptySet(),
    val trashDays: Int = 30,
    val ftpProfiles: List<FtpProfile> = emptyList(),
    /** Показывать ли «Быстрый доступ» на главном экране. */
    val quickAccess: Boolean = true,
    /** Папки быстрого доступа по порядку; null — пользователь ничего не менял, берутся стандартные. */
    val quickFolders: List<String>? = null,
    /** Расположение плиток главного экрана; null — стандартное. */
    val homeLayout: List<HomeTile>? = null,
    /** Папка, куда последний раз сохраняли присланное через «Поделиться». */
    val shareLastDir: String? = null,
)

object Keys {
    val THEME = stringPreferencesKey("theme")
    val PALETTE = stringPreferencesKey("palette")
    val DYNAMIC = booleanPreferencesKey("dynamic_color")
    val HIDDEN = booleanPreferencesKey("show_hidden")
    val SORT_BY = stringPreferencesKey("sort_by")
    val SORT_ASC = booleanPreferencesKey("sort_asc")
    val FOLDERS_FIRST = booleanPreferencesKey("folders_first")
    val GRID = booleanPreferencesKey("grid_view")
    val THUMBS = booleanPreferencesKey("thumbnails")
    val CONFIRM_DELETE = booleanPreferencesKey("confirm_delete")
    val FTP_PORT = intPreferencesKey("ftp_port")
    val FTP_USER = stringPreferencesKey("ftp_user")
    val FTP_PASS = stringPreferencesKey("ftp_pass")
    val FTP_RO = booleanPreferencesKey("ftp_readonly")
    val SERVER_ROOT = stringPreferencesKey("server_root")
    val SERVER_SFTP = booleanPreferencesKey("server_sftp")
    val SFTP_PORT = intPreferencesKey("sftp_port")
    val REMOTE_HOST = stringPreferencesKey("remote_host")
    val REMOTE_PORT = intPreferencesKey("remote_port")
    val REMOTE_USER = stringPreferencesKey("remote_user")
    val BOOKMARKS = stringSetPreferencesKey("bookmarks")
    val TRASH_DAYS = intPreferencesKey("trash_days")
    val FTP_PROFILES = stringPreferencesKey("ftp_profiles")
    val QUICK_ENABLED = booleanPreferencesKey("quick_enabled")
    val QUICK_FOLDERS = stringPreferencesKey("quick_folders")
    val HOME_LAYOUT = stringPreferencesKey("home_layout")
    val SHARE_LAST_DIR = stringPreferencesKey("share_last_dir")
}

class SettingsRepository(private val context: Context) {

    val flow: Flow<AppSettings> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { p ->
            AppSettings(
                themeMode = runCatching { ThemeMode.valueOf(p[Keys.THEME] ?: "DARK") }.getOrDefault(ThemeMode.DARK),
                palette = runCatching { AppPalette.valueOf(p[Keys.PALETTE] ?: "GRAPHITE") }.getOrDefault(AppPalette.GRAPHITE),
                dynamicColor = p[Keys.DYNAMIC] ?: false,
                showHidden = p[Keys.HIDDEN] ?: false,
                sortBy = runCatching { SortBy.valueOf(p[Keys.SORT_BY] ?: "NAME") }.getOrDefault(SortBy.NAME),
                sortAscending = p[Keys.SORT_ASC] ?: true,
                foldersFirst = p[Keys.FOLDERS_FIRST] ?: true,
                gridView = p[Keys.GRID] ?: false,
                showThumbnails = p[Keys.THUMBS] ?: true,
                confirmDelete = p[Keys.CONFIRM_DELETE] ?: true,
                ftpPort = p[Keys.FTP_PORT] ?: 2121,
                ftpUser = p[Keys.FTP_USER] ?: "gryphonis",
                ftpPassword = p[Keys.FTP_PASS] ?: "",
                ftpReadOnly = p[Keys.FTP_RO] ?: false,
                serverSftp = p[Keys.SERVER_SFTP] ?: false,
                serverRoot = p[Keys.SERVER_ROOT] ?: "",
                sftpPort = p[Keys.SFTP_PORT] ?: 2222,
                remoteHost = p[Keys.REMOTE_HOST] ?: "",
                remotePort = p[Keys.REMOTE_PORT] ?: 21,
                remoteUser = p[Keys.REMOTE_USER] ?: "",
                bookmarks = p[Keys.BOOKMARKS] ?: emptySet(),
                trashDays = p[Keys.TRASH_DAYS] ?: 30,
                ftpProfiles = FtpProfiles.decode(p[Keys.FTP_PROFILES]),
                quickAccess = p[Keys.QUICK_ENABLED] ?: true,
                quickFolders = decodeQuick(p[Keys.QUICK_FOLDERS]),
                homeLayout = HomeLayout.decode(p[Keys.HOME_LAYOUT]),
                shareLastDir = p[Keys.SHARE_LAST_DIR],
            )
        }

    /** Все сохранённые настройки как есть (для резервной копии). */
    suspend fun snapshot(): Preferences = context.dataStore.data.first()

    /** Атомарная замена настроек (для восстановления из резервной копии). */
    suspend fun rewrite(block: (MutablePreferences) -> Unit) {
        context.dataStore.edit { block(it) }
    }

    suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }

    /** null — вернуть стандартные папки. */
    suspend fun setQuickFolders(paths: List<String>?) {
        context.dataStore.edit { p ->
            if (paths == null) {
                p.remove(Keys.QUICK_FOLDERS)
            } else {
                p[Keys.QUICK_FOLDERS] = JSONArray(paths.distinct()).toString()
            }
        }
    }

    /** null — вернуть стандартную раскладку главного экрана. */
    suspend fun setHomeLayout(layout: List<HomeTile>?) {
        context.dataStore.edit { p ->
            if (layout == null) p.remove(Keys.HOME_LAYOUT) else p[Keys.HOME_LAYOUT] = HomeLayout.encode(layout)
        }
    }

    private fun decodeQuick(raw: String?): List<String>? {
        if (raw == null) return null
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (e: Exception) {
            null
        }
    }

    suspend fun toggleBookmark(path: String) {
        context.dataStore.edit { p ->
            val cur = p[Keys.BOOKMARKS] ?: emptySet()
            p[Keys.BOOKMARKS] = if (path in cur) cur - path else cur + path
        }
    }

    suspend fun saveFtpProfile(profile: FtpProfile) {
        context.dataStore.edit { p ->
            val cur = FtpProfiles.decode(p[Keys.FTP_PROFILES])
            val idx = cur.indexOfFirst { it.id == profile.id }
            val next = if (idx >= 0) cur.toMutableList().also { it[idx] = profile } else cur + profile
            p[Keys.FTP_PROFILES] = FtpProfiles.encode(next)
        }
    }

    suspend fun deleteFtpProfile(id: String) {
        context.dataStore.edit { p ->
            val cur = FtpProfiles.decode(p[Keys.FTP_PROFILES])
            p[Keys.FTP_PROFILES] = FtpProfiles.encode(cur.filter { it.id != id })
        }
    }
}
