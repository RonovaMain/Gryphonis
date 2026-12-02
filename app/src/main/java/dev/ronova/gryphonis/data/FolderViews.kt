package dev.ronova.gryphonis.data

import android.content.Context
import org.json.JSONObject

/** Свой вид папки: список или сетка и сортировка. Если для папки не задан — действуют общие настройки. */
data class FolderView(
    val grid: Boolean,
    val sortBy: SortBy,
    val ascending: Boolean,
    val foldersFirst: Boolean,
)

/** Хранит вид для отдельных папок (путь → вид) в обычных настройках приложения. */
object FolderViews {
    private const val FILE = "folder_views"
    private const val KEY = "views"

    private fun encode(v: FolderView): String =
        (if (v.grid) "1" else "0") + "|" + v.sortBy.name + "|" + (if (v.ascending) "1" else "0") + "|" + (if (v.foldersFirst) "1" else "0")

    private fun decode(s: String): FolderView? {
        val p = s.split("|")
        if (p.size < 4) return null
        val by = runCatching { SortBy.valueOf(p[1]) }.getOrNull() ?: return null
        return FolderView(p[0] == "1", by, p[2] == "1", p[3] == "1")
    }

    fun load(ctx: Context): Map<String, FolderView> {
        val raw = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyMap()
        return try {
            val o = JSONObject(raw)
            val out = HashMap<String, FolderView>()
            for (k in o.keys()) decode(o.optString(k))?.let { out[k] = it }
            out
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun save(ctx: Context, map: Map<String, FolderView>) {
        val o = JSONObject()
        for ((k, v) in map) o.put(k, encode(v))
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, o.toString()).apply()
    }
}
