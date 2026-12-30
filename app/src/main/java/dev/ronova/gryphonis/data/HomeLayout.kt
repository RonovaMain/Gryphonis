/*
 * Copyright (c) 2026 Ronova
 * HomeLayout.kt is part of Gryphonis.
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

import org.json.JSONArray
import org.json.JSONObject

/**
 * Плитка главного экрана. [span] — ширина в клетках сетки (сетка в две клетки: 1 — половина ширины, 2 — вся ширина),
 * [visible] — стоит ли плитка на экране (убранные плитки лежат в нижнем меню режима настройки и помнят свой размер).
 */
data class HomeTile(val id: String, val span: Int, val visible: Boolean = true)

/** Идентификаторы плиток и правила раскладки главного экрана. */
object HomeLayout {
    const val RECENT = "recent"
    const val TRASH = "trash"
    const val QUICK = "quick"
    const val BOOKMARKS = "bookmarks"
    const val FTP_SERVER = "ftp_server"
    const val FTP_CLIENT = "ftp_client"
    const val ANALYZER = "analyzer"
    const val SETTINGS = "settings"
    const val VAULT = "vault"

    private const val STORAGE_PREFIX = "storage:"

    private val TOOLS = setOf(FTP_SERVER, FTP_CLIENT, ANALYZER, SETTINGS, VAULT)

    fun storageId(path: String) = STORAGE_PREFIX + path
    fun isStorage(id: String) = id.startsWith(STORAGE_PREFIX)
    fun storagePath(id: String) = id.removePrefix(STORAGE_PREFIX)

    /** Плитки-инструменты по умолчанию маленькие (две в ряд), всё остальное — на всю ширину. */
    fun defaultSpan(id: String): Int = if (id in TOOLS) 1 else 2

    /** Расположение по умолчанию — такое же, как было до конструктора. */
    fun defaults(available: List<String>): List<HomeTile> =
        available.map { HomeTile(it, defaultSpan(it), true) }

    /**
     * Сохранённая раскладка + то, что реально доступно сейчас. Записи о недоступных плитках (скажем, вынутая SD-карта
     * или выключенный быстрый доступ) не теряются: они просто не показываются. Новая плитка хранилища (вставили карту)
     * появляется на экране, остальные новые — в списке убранных. Плитка внутренней памяти [primaryId] всегда на экране.
     */
    fun resolve(saved: List<HomeTile>?, available: List<String>, primaryId: String?): List<HomeTile> {
        if (saved == null) return defaults(available)
        val out = saved.distinctBy { it.id }.toMutableList()
        val have = out.map { it.id }.toSet()
        for (id in available) {
            if (id in have) continue
            if (id == primaryId) {
                out.add(0, HomeTile(id, defaultSpan(id), true))
            } else {
                out.add(HomeTile(id, defaultSpan(id), isStorage(id)))
            }
        }
        if (primaryId != null) {
            val i = out.indexOfFirst { it.id == primaryId }
            if (i >= 0 && !out[i].visible) out[i] = out[i].copy(visible = true)
        }
        return out
    }

    fun encode(list: List<HomeTile>): String {
        val arr = JSONArray()
        for (t in list) {
            arr.put(JSONObject().put("id", t.id).put("span", t.span).put("on", t.visible))
        }
        return arr.toString()
    }

    fun decode(raw: String?): List<HomeTile>? {
        if (raw.isNullOrBlank()) return null
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<HomeTile>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.getString("id")
                if (id.isBlank()) continue
                out.add(HomeTile(id, o.optInt("span", defaultSpan(id)).coerceIn(1, 2), o.optBoolean("on", true)))
            }
            out
        } catch (e: Exception) {
            null
        }
    }
}
