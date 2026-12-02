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
