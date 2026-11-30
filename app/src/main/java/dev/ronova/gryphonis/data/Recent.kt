package dev.ronova.gryphonis.data

import android.system.Os
import android.system.OsConstants
import java.io.File
import java.util.PriorityQueue

/** Недавний файл. [appeared] — когда он появился на устройстве (см. [RecentScanner]). */
data class RecentFile(val item: FileItem, val appeared: Long)

/**
 * Ищет файлы, которые появились на накопителе недавно: скачанные, снятые, сохранённые, распакованные.
 *
 * Время берётся из настоящей даты изменения файла (mtime) — той же, что показывают свойства файла и сортировка
 * по дате. Время «обнаружения» файла системой (ctime, дата добавления в медиатеку) не годится: оно меняется при
 * восстановлении из резервной копии, переносе на другой накопитель, обновлении системы и пересканировании, и тогда
 * старые файлы (например, музыка прошлого года) выглядят «только что появившимися».
 *
 * Обход идёт одним проходом по всем накопителям с одним системным вызовом lstat на запись; корзина,
 * символьные ссылки, а также Android/data и Android/obb (туда всё равно нет доступа) пропускаются.
 * Папки с точкой (.thumbnails, .cache и подобные — туда галерея и другие приложения складывают миниатюры и
 * метаданные) пропускаются всегда, даже при включённом показе скрытых: это служебные файлы, а не «недавнее».
 * Скрытые файлы с точкой в имени показываются только если включён показ скрытых.
 */
object RecentScanner {

    const val MAX_RESULTS = 3000

    fun scan(
        roots: List<File>,
        sinceMs: Long,
        showHidden: Boolean,
        shouldContinue: () -> Boolean,
    ): List<RecentFile> {
        // «кучей» держим только самые новые MAX_RESULTS файлов: память не растёт, даже если файлов очень много
        val heap = PriorityQueue<RecentFile>(256, compareBy<RecentFile> { it.appeared })

        fun walk(dir: File) {
            if (!shouldContinue()) return
            val names = dir.list() ?: return
            for (name in names) {
                if (!shouldContinue()) return
                if (Trash.isTrashName(name)) continue
                val f = File(dir, name)
                val st = try {
                    Os.lstat(f.path)
                } catch (e: Exception) {
                    continue
                }
                val mode = st.st_mode
                when {
                    OsConstants.S_ISLNK(mode) -> {}
                    OsConstants.S_ISDIR(mode) ->
                        if (!name.startsWith(".") && !isUnreachableAndroidDir(dir, name)) walk(f)
                    OsConstants.S_ISREG(mode) -> {
                        if (name.startsWith(".") && !showHidden) continue
                        val mtime = st.st_mtime * 1000L
                        val appeared = mtime
                        if (appeared >= sinceMs) {
                            if (heap.size >= MAX_RESULTS && appeared <= heap.peek()!!.appeared) continue
                            val ext = f.extension.lowercase()
                            heap.add(
                                RecentFile(
                                    FileItem(
                                        file = f,
                                        name = name,
                                        isDirectory = false,
                                        size = st.st_size,
                                        modified = mtime,
                                        extension = ext,
                                        kind = kindOf(false, ext),
                                        isHidden = name.startsWith("."),
                                    ),
                                    appeared,
                                )
                            )
                            if (heap.size > MAX_RESULTS) heap.poll()
                        }
                    }
                }
            }
        }

        for (root in roots) walk(root)
        return heap.sortedByDescending { it.appeared }
    }

    private fun isUnreachableAndroidDir(parent: File, name: String): Boolean =
        parent.name == "Android" && (name == "data" || name == "obb")
}
