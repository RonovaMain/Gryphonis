/*
 * Copyright (c) 2026 Ronova
 * SettingsBackup.kt is part of Gryphonis.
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
import android.content.SharedPreferences
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.ronova.gryphonis.appearance.AppIcon
import dev.ronova.gryphonis.appearance.AppIcons
import dev.ronova.gryphonis.appearance.LookStore
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Резервная копия настроек в JSON: оформление, иконка, главный экран, быстрый доступ, закладки,
 * сортировка, вид папок, редактор, подключения. Пароли не попадают в файл никогда:
 * они зашифрованы ключом этого устройства и на другом всё равно не расшифруются.
 */
object SettingsBackup {
    private const val APP = "Gryphonis"
    private const val FORMAT = 1

    /** Файл не похож на резервную копию Gryphonis. */
    class NotABackupException : Exception()

    /** Обычные SharedPreferences, которые тоже переносим. */
    private val prefFiles = listOf("folder_views", "text_editor")

    /** Ключи настроек, которые не выгружаем и не перезаписываем при загрузке. */
    private val keepLocal = setOf(Keys.FTP_PASS.name)

    suspend fun export(ctx: Context, repo: SettingsRepository): String {
        val root = JSONObject()
        root.put("app", APP)
        root.put("format", FORMAT)
        root.put("appVersion", appVersion(ctx))
        root.put("created", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date()))

        val settings = encodePrefs(repo.snapshot(), keepLocal)
        // из профилей подключений убираем зашифрованные пароли
        settings.optJSONObject(Keys.FTP_PROFILES.name)?.let { e ->
            val list = FtpProfiles.decode(e.optString("v")).map { it.copy(secret = "") }
            e.put("v", FtpProfiles.encode(list))
        }
        root.put("settings", settings)
        root.put("look", encodePrefs(LookStore.snapshot(ctx), emptySet()))
        root.put("icon", AppIcons.current(ctx).name)

        val prefs = JSONObject()
        for (name in prefFiles) {
            val sp = ctx.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
            prefs.put(name, encodeShared(sp))
        }
        root.put("prefs", prefs)
        return root.toString(2)
    }

    suspend fun import(ctx: Context, repo: SettingsRepository, text: String) {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw NotABackupException()
        }
        if (root.optString("app") != APP || root.optInt("format", 0) < 1) throw NotABackupException()

        root.optJSONObject("settings")?.let { s ->
            repo.rewrite { m ->
                val kept = keepLocal.associateWith { name -> m.asMap().entries.firstOrNull { it.key.name == name }?.value }
                val oldProfiles = FtpProfiles.decode(m[Keys.FTP_PROFILES])
                m.clear()
                decodeInto(s, m, keepLocal)
                kept[Keys.FTP_PASS.name]?.let { if (it is String) m[Keys.FTP_PASS] = it }
                // пароли профилей остаются от текущих, если профиль с тем же id уже был на устройстве
                m[Keys.FTP_PROFILES]?.let { raw ->
                    val secrets = oldProfiles.associate { it.id to it.secret }
                    val merged = FtpProfiles.decode(raw).map { p -> p.copy(secret = secrets[p.id] ?: "") }
                    m[Keys.FTP_PROFILES] = FtpProfiles.encode(merged)
                }
            }
        }

        var follows = false
        root.optJSONObject("look")?.let { l ->
            LookStore.rewrite(ctx) { m ->
                m.clear()
                decodeInto(l, m, emptySet())
                follows = m.asMap().entries.any { it.key.name == "icon_follows_theme" && it.value == true }
            }
        }
        if (!follows) {
            val icon = AppIcon.values().firstOrNull { it.name == root.optString("icon") }
            if (icon != null) AppIcons.apply(ctx, icon)
        }

        root.optJSONObject("prefs")?.let { p ->
            for (name in prefFiles) {
                val o = p.optJSONObject(name) ?: continue
                restoreShared(ctx.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE), o)
            }
        }
    }

    private fun appVersion(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    // ---- DataStore <-> JSON: каждое значение хранится с типом, чтобы восстановить его точно

    private fun typed(v: Any?): JSONObject? {
        val e = JSONObject()
        when (v) {
            is Boolean -> e.put("t", "b").put("v", v)
            is Int -> e.put("t", "i").put("v", v)
            is Long -> e.put("t", "l").put("v", v)
            is Float -> e.put("t", "f").put("v", v.toDouble())
            is Double -> e.put("t", "d").put("v", v)
            is String -> e.put("t", "s").put("v", v)
            is Set<*> -> e.put("t", "ss").put("v", JSONArray(v.map { it.toString() }))
            else -> return null
        }
        return e
    }

    private fun encodePrefs(p: Preferences, skip: Set<String>): JSONObject {
        val o = JSONObject()
        for ((k, v) in p.asMap()) {
            if (k.name in skip) continue
            typed(v)?.let { o.put(k.name, it) }
        }
        return o
    }

    private fun decodeInto(o: JSONObject, m: MutablePreferences, skip: Set<String>) {
        val names = o.keys()
        while (names.hasNext()) {
            val name = names.next()
            if (name in skip) continue
            val e = o.optJSONObject(name) ?: continue
            try {
                when (e.optString("t")) {
                    "b" -> m[booleanPreferencesKey(name)] = e.getBoolean("v")
                    "i" -> m[intPreferencesKey(name)] = e.getInt("v")
                    "l" -> m[longPreferencesKey(name)] = e.getLong("v")
                    "f" -> m[floatPreferencesKey(name)] = e.getDouble("v").toFloat()
                    "d" -> m[doublePreferencesKey(name)] = e.getDouble("v")
                    "s" -> m[stringPreferencesKey(name)] = e.getString("v")
                    "ss" -> {
                        val arr = e.getJSONArray("v")
                        m[stringSetPreferencesKey(name)] = (0 until arr.length()).map { arr.getString(it) }.toSet()
                    }
                }
            } catch (_: Exception) {
                // одно испорченное значение не мешает остальным
            }
        }
    }

    // ---- SharedPreferences <-> JSON

    private fun encodeShared(sp: SharedPreferences): JSONObject {
        val o = JSONObject()
        for ((k, v) in sp.all) typed(v)?.let { o.put(k, it) }
        return o
    }

    private fun restoreShared(sp: SharedPreferences, o: JSONObject) {
        val ed = sp.edit().clear()
        val names = o.keys()
        while (names.hasNext()) {
            val name = names.next()
            val e = o.optJSONObject(name) ?: continue
            try {
                when (e.optString("t")) {
                    "b" -> ed.putBoolean(name, e.getBoolean("v"))
                    "i" -> ed.putInt(name, e.getInt("v"))
                    "l" -> ed.putLong(name, e.getLong("v"))
                    "f", "d" -> ed.putFloat(name, e.getDouble("v").toFloat())
                    "s" -> ed.putString(name, e.getString("v"))
                    "ss" -> {
                        val arr = e.getJSONArray("v")
                        ed.putStringSet(name, (0 until arr.length()).map { arr.getString(it) }.toSet())
                    }
                }
            } catch (_: Exception) {
            }
        }
        ed.commit()
    }
}
