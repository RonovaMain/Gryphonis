/*
 * Copyright (c) 2026 Ronova
 * Leveling.kt is part of Gryphonis.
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

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** По чему выравнивать громкость треков. */
enum class LevelMode { OFF, TRACK, PLAYLIST }

/** Настройка выравнивания громкости музыки (пункт меню «⋮» в плеере). Выбор запоминается. */
object Leveling {
    private const val PREFS = "audio_leveling"
    private const val KEY = "mode"

    private var prefs: android.content.SharedPreferences? = null

    var mode by mutableStateOf(LevelMode.OFF)
        private set

    /** Служба воспроизведения подписывается, чтобы сразу применить новый режим. */
    @Volatile
    var onChanged: (() -> Unit)? = null

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        mode = runCatching { LevelMode.valueOf(p.getString(KEY, null) ?: "OFF") }.getOrDefault(LevelMode.OFF)
    }

    fun set(value: LevelMode) {
        if (value == mode) return
        mode = value
        prefs?.edit()?.putString(KEY, value.name)?.apply()
        onChanged?.invoke()
    }
}
