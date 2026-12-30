/*
 * Copyright (c) 2026 Ronova
 * VideoResume.kt is part of Gryphonis.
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

/** Запоминает, где остановились на видео, чтобы при следующем открытии продолжить с этого места. */
object VideoResume {
    private const val MAX = 300
    private const val MIN_POSITION_MS = 5_000L
    private const val END_MARGIN_MS = 10_000L

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("video_resume", Context.MODE_PRIVATE)

    /** Позиция в миллисекундах или 0, если ничего не запомнено. */
    fun get(ctx: Context, id: String): Long =
        prefs(ctx).getString(id, null)?.substringBefore('|')?.toLongOrNull() ?: 0L

    /** Начало (первые секунды) и конец ролика не запоминаем — такой файл начнётся с нуля. */
    fun put(ctx: Context, id: String, position: Long, duration: Long) {
        val p = prefs(ctx)
        val e = p.edit()
        if (duration <= 0L || position < MIN_POSITION_MS || position > duration - END_MARGIN_MS) {
            e.remove(id)
        } else {
            e.putString(id, "$position|${System.currentTimeMillis()}")
        }
        e.apply()
        trim(p)
    }

    private fun trim(p: android.content.SharedPreferences) {
        val all = p.all
        if (all.size <= MAX) return
        val oldest = all.entries.sortedBy { (it.value as? String)?.substringAfter('|')?.toLongOrNull() ?: 0L }
        val e = p.edit()
        for (x in oldest.take(all.size - MAX + 50)) e.remove(x.key)
        e.apply()
    }
}
