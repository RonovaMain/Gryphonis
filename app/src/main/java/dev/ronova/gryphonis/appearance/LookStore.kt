/*
 * Copyright (c) 2026 Ronova
 * LookStore.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.appearance

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.lookStore: DataStore<Preferences> by preferencesDataStore(name = "look")

/** [ready] — хранилище уже прочитано (до этого момента иконку не трогаем). */
data class Look(
    val ready: Boolean = false,
    /** Чисто чёрный фон в тёмной теме. */
    val amoled: Boolean = false,
    /** Иконка приложения сама меняется вместе с цветовой схемой. */
    val iconFollows: Boolean = false,
)

object LookStore {
    private val AMOLED = booleanPreferencesKey("amoled")
    private val FOLLOW = booleanPreferencesKey("icon_follows_theme")

    fun flow(ctx: Context): Flow<Look> = ctx.applicationContext.lookStore.data
        .catch { emit(emptyPreferences()) }
        .map { Look(ready = true, amoled = it[AMOLED] ?: false, iconFollows = it[FOLLOW] ?: false) }

    suspend fun snapshot(ctx: Context): Preferences = ctx.applicationContext.lookStore.data.first()

    suspend fun rewrite(ctx: Context, block: (MutablePreferences) -> Unit) {
        ctx.applicationContext.lookStore.edit { block(it) }
    }

    suspend fun setAmoled(ctx: Context, v: Boolean) {
        ctx.applicationContext.lookStore.edit { it[AMOLED] = v }
    }

    suspend fun setIconFollows(ctx: Context, v: Boolean) {
        ctx.applicationContext.lookStore.edit { it[FOLLOW] = v }
    }
}

@Composable
fun rememberLook(): State<Look> {
    val ctx = LocalContext.current.applicationContext
    val flow = remember { LookStore.flow(ctx) }
    return flow.collectAsStateWithLifecycle(Look())
}
