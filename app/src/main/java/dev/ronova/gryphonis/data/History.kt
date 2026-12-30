/*
 * Copyright (c) 2026 Ronova
 * History.kt is part of Gryphonis.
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
import org.json.JSONArray
import org.json.JSONObject

data class HistoryEntry(val path: String, val time: Long)

/** История открытых файлов: только пути и время, новые сверху. */
object History {
    private const val LIMIT = 200
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("view_history", Context.MODE_PRIVATE)

    fun load(ctx: Context): List<HistoryEntry> = runCatching {
        val a = JSONArray(prefs(ctx).getString("items", "[]"))
        List(a.length()) { a.getJSONObject(it).let { o -> HistoryEntry(o.getString("p"), o.getLong("t")) } }
    }.getOrDefault(emptyList())

    fun add(ctx: Context, path: String) {
        val list = listOf(HistoryEntry(path, System.currentTimeMillis())) + load(ctx).filter { it.path != path }
        val a = JSONArray()
        list.take(LIMIT).forEach { a.put(JSONObject().put("p", it.path).put("t", it.time)) }
        prefs(ctx).edit().putString("items", a.toString()).apply()
    }

    fun clear(ctx: Context) = prefs(ctx).edit().clear().apply()
}
