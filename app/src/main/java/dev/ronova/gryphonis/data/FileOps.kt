/*
 * Copyright (c) 2026 Ronova
 * FileOps.kt is part of Gryphonis.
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

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.Charset
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

object FileOps {

    data class Stats(val bytes: Long, val files: Int)

    private const val BUF = 128 * 1024

    fun isSymlink(f: File): Boolean = try {
        Files.isSymbolicLink(f.toPath())
    } catch (e: Exception) {
        false
    }

    /** Скрытые «.trashed-…» — это содержимое корзины, в списках папок их не показываем. */
    fun list(dir: File): List<FileItem>? =
        if (dev.ronova.gryphonis.shizuku.ShizukuFs.restricted(dir)) dev.ronova.gryphonis.shizuku.ShizukuFs.list(dir)?.filter { !Trash.isTrashName(it.name) }
        else dir.listFiles()?.filter { !Trash.isTrashName(it.name) }?.map { it.toFileItem() }

    fun scan(f: File, t: ProgressTracker? = null): Stats {
        t?.check()
        if (isSymlink(f) || !f.isDirectory) return Stats(if (f.isFile) f.length() else 0L, 1)
        var bytes = 0L
        var files = 0
        f.listFiles()?.forEach { c ->
            val s = scan(c, t)
            bytes += s.bytes
            files += s.files
        }
        return Stats(bytes, files)
    }

    data class DeepStats(val folders: Int, val files: Int, val bytes: Long)

    /** Сколько папок, файлов и байт внутри выбранного (сами выбранные папки тоже считаются). */
    fun deepStats(roots: List<File>): DeepStats {
        var folders = 0
        var files = 0
        var bytes = 0L
        fun walk(f: File) {
            if (isSymlink(f)) {
                files++
                return
            }
            if (f.isDirectory) {
                folders++
                f.listFiles()?.forEach { walk(it) }
            } else {
                files++
                bytes += f.length()
            }
        }
        roots.forEach { walk(it) }
        return DeepStats(folders, files, bytes)
    }

    /** Убирает дубликаты и элементы, чья родительская папка тоже выбрана. */
    fun dropNested(files: List<File>): List<File> {
        val unique = files.distinctBy { it.absolutePath }
        val paths = unique.map { it.absolutePath }
        return unique.filter { f ->
            val p = f.absolutePath
            paths.none { other -> other != p && p.startsWith(other + File.separator) }
        }
    }

    fun countAll(f: File): Int {
        var n = 1
        if (f.isDirectory && !isSymlink(f)) f.listFiles()?.forEach { n += countAll(it) }
        return n
    }

    /** name, name (1), name (2) ... */
    fun uniqueTarget(dir: File, name: String): File {
        var target = File(dir, name)
        if (!target.exists()) return target
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (target.exists()) {
            target = File(dir, "$base ($i)$ext")
            i++
        }
        return target
    }

    // ------------------------------------------------------------------ copy / move

    fun copy(
        sources: List<File>,
        destDir: File,
        t: ProgressTracker,
        move: Boolean,
        choices: Map<String, ConflictChoice> = emptyMap(),
    ) {
        if ((sources + destDir).any(dev.ronova.gryphonis.shizuku.ShizukuFs::restricted)) return dev.ronova.gryphonis.shizuku.ShizukuFs.copy(sources, destDir, t, move, choices)
        val destCanon = destDir.canonicalFile
        for (s in sources) {
            if (s.isDirectory) {
                val sc = s.canonicalFile
                if (destCanon == sc || destCanon.path.startsWith(sc.path + File.separator)) {
                    throw IOException("Cannot copy a folder into itself: ${s.name}")
                }
            }
        }
        val stats = sources.map { scan(it, t) }
        t.begin(stats.sumOf { it.bytes }, stats.sumOf { it.files })
        // то, что уже записано этой операцией, заменять нельзя: одноимённые источники затёрли бы друг друга
        val written = HashSet<String>()
        sources.forEachIndexed { i, src ->
            t.check()
            if (move && src.parentFile?.canonicalFile == destCanon) {
                t.add(stats[i].bytes)
                t.fileDone(stats[i].files)
                return@forEachIndexed
            }
            val choice = choices[src.absolutePath] ?: ConflictChoice.KEEP
            if (choice == ConflictChoice.SKIP) {
                t.add(stats[i].bytes)
                t.fileDone(stats[i].files)
                return@forEachIndexed
            }
            val same = File(destDir, src.name)
            if (choice == ConflictChoice.REPLACE && same.path !in written && canReplace(src, same)) {
                written.add(same.path)
                if (move && src.isFile && src.renameTo(same)) {
                    t.add(stats[i].bytes)
                    t.fileDone(stats[i].files)
                } else {
                    overwrite(src, same, t)
                    if (move) deleteQuiet(src)
                }
                return@forEachIndexed
            }
            val target = uniqueTarget(destDir, src.name)
            written.add(target.path)
            if (move) {
                t.file(src.name)
                if (src.renameTo(target)) {
                    t.add(stats[i].bytes)
                    t.fileDone(stats[i].files)
                } else {
                    copyRec(src, target, t)
                    deleteQuiet(src)
                }
            } else {
                copyRec(src, target, t)
            }
        }
    }

    /** Заменить можно файл файлом и папку папкой; цель не должна совпадать с источником или содержать его. */
    fun canReplace(src: File, dst: File): Boolean {
        if (!dst.exists() || src.isDirectory != dst.isDirectory || isSymlink(dst)) return false
        val s = src.canonicalPath
        val d = dst.canonicalPath
        return s != d && !s.startsWith(d + File.separator)
    }

    /** Папки объединяются, файлы заменяются. Старый файл исчезает только после того, как новый записан целиком. */
    private fun overwrite(src: File, dst: File, t: ProgressTracker) {
        t.check()
        if (isSymlink(src)) return
        if (dst.exists() && src.isDirectory != dst.isDirectory) {
            copyRec(src, uniqueTarget(dst.parentFile!!, dst.name), t)
        } else if (src.isDirectory) {
            if (!dst.exists() && !dst.mkdirs()) throw IOException("Cannot create folder: ${dst.name}")
            val children = src.listFiles() ?: throw IOException("Cannot read folder: ${src.name}")
            children.forEach { overwrite(it, File(dst, it.name), t) }
        } else if (!dst.exists()) {
            copyFile(src, dst, t)
        } else {
            val tmp = File(dst.parentFile, ".gryph-tmp-${System.nanoTime()}")
            copyFile(src, tmp, t)
            if (!tmp.renameTo(dst)) {
                tmp.delete()
                throw IOException("Cannot replace: ${dst.name}")
            }
        }
    }

    /**
     * Пишет во временную папку внутри [dest] и переносит готовое на место: старый файл заменяется только
     * целиком полученным новым. Без замен пишет сразу в [dest] и возвращает пустой список.
     */
    fun staged(dest: File, replace: Set<String>, write: (File) -> Unit): List<File> {
        if (replace.isEmpty()) {
            write(dest)
            return emptyList()
        }
        val tmp = File(dest, ".gryph-tmp-${System.nanoTime()}")
        if (!tmp.mkdirs()) throw IOException("Cannot create folder: ${tmp.name}")
        try {
            write(tmp)
            return tmp.listFiles().orEmpty().map { f ->
                val same = File(dest, f.name)
                val target = if (f.name in replace && canReplace(f, same)) same else uniqueTarget(dest, f.name)
                mergeInto(f, target)
                target
            }
        } finally {
            tmp.deleteRecursively()
        }
    }

    private fun mergeInto(src: File, dst: File) {
        if (src.isDirectory && dst.isDirectory) {
            src.listFiles()?.forEach { mergeInto(it, File(dst, it.name)) }
        } else {
            val target = if (dst.exists() && src.isDirectory != dst.isDirectory) uniqueTarget(dst.parentFile!!, dst.name) else dst
            if (!src.renameTo(target)) throw IOException("Cannot replace: ${dst.name}")
        }
    }

    /** Сохраняет через временный файл: при нехватке места или обрыве старое содержимое остаётся целым. */
    fun writeSafely(target: File, data: ByteArray) {
        val real = target.canonicalFile
        val tmp = File(real.parentFile, ".gryph-tmp-${System.nanoTime()}")
        try {
            FileOutputStream(tmp).use {
                it.write(data)
                it.fd.sync()
            }
            if (!tmp.renameTo(real)) throw IOException("Cannot replace: ${real.name}")
        } finally {
            tmp.delete()
        }
    }

    fun copyRec(src: File, dst: File, t: ProgressTracker) {
        t.check()
        if (isSymlink(src)) return
        if (src.isDirectory) {
            if (!dst.exists() && !dst.mkdirs()) throw IOException("Cannot create folder: ${dst.name}")
            src.listFiles()?.forEach { copyRec(it, File(dst, it.name), t) }
        } else {
            copyFile(src, dst, t)
        }
    }

    private fun copyFile(src: File, dst: File, t: ProgressTracker) {
        t.file(src.name)
        dst.parentFile?.mkdirs()
        try {
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { output ->
                    val buf = ByteArray(BUF)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        t.add(n.toLong())
                    }
                }
            }
        } catch (e: Throwable) {
            dst.delete()
            throw e
        }
        dst.setLastModified(src.lastModified())
        t.fileDone()
    }

    fun deleteQuiet(f: File) {
        try {
            f.deleteRecursively()
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------ delete

    fun delete(files: List<File>, t: ProgressTracker) {
        if (files.any(dev.ronova.gryphonis.shizuku.ShizukuFs::restricted)) return dev.ronova.gryphonis.shizuku.ShizukuFs.delete(files, t)
        val total = files.sumOf { countAll(it) }
        t.begin(total.toLong(), total)
        files.forEach { deleteRec(it, t) }
    }

    private fun deleteRec(f: File, t: ProgressTracker) {
        t.check()
        if (f.isDirectory && !isSymlink(f)) f.listFiles()?.forEach { deleteRec(it, t) }
        t.file(f.name)
        if (!f.delete() && f.exists()) throw IOException("Cannot delete: ${f.name}")
        t.add(1)
        t.fileDone()
    }

    // ------------------------------------------------------------------ zip

    fun zip(sources: List<File>, out: File, t: ProgressTracker) {
        val stats = sources.map { scan(it, t) }
        t.begin(stats.sumOf { it.bytes }, stats.sumOf { it.files })
        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(out))).use { zos ->
                zos.setLevel(6)
                for (s in sources) addToZip(zos, s, s.parentFile ?: s, out, t)
            }
        } catch (e: Throwable) {
            out.delete()
            throw e
        }
    }

    private fun addToZip(zos: ZipOutputStream, f: File, base: File, out: File, t: ProgressTracker) {
        t.check()
        if (f.absolutePath == out.absolutePath || isSymlink(f)) return
        val rel = f.relativeTo(base).path.replace(File.separatorChar, '/')
        if (f.isDirectory) {
            zos.putNextEntry(ZipEntry("$rel/"))
            zos.closeEntry()
            f.listFiles()?.forEach { addToZip(zos, it, base, out, t) }
        } else {
            t.file(f.name)
            val entry = ZipEntry(rel)
            entry.time = f.lastModified()
            zos.putNextEntry(entry)
            FileInputStream(f).use { input ->
                val buf = ByteArray(BUF)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    zos.write(buf, 0, n)
                    t.add(n.toLong())
                }
            }
            zos.closeEntry()
            t.fileDone()
        }
    }

    fun openZip(f: File): ZipFile = try {
        ZipFile(f)
    } catch (e: IllegalArgumentException) {
        ZipFile(f, Charset.forName("IBM866"))
    }

    /**
     * Куда класть записи архива, ничего не затирая: если в destDir уже есть файл или папка с именем
     * верхнего уровня из архива, всё это уходит в «имя (1)» — так же, как при распаковке RAR и 7z.
     */
    fun freshTargets(destDir: File): (String) -> File {
        val renamed = HashMap<String, String>()
        return { entry ->
            val parts = entry.split('/').filter { it.isNotEmpty() && it != "." }
            if (".." in parts) throw IOException("Unsafe zip entry: $entry")
            if (parts.isEmpty()) {
                destDir
            } else {
                val top = renamed.getOrPut(parts[0]) { uniqueTarget(destDir, parts[0]).name }
                File(destDir, (listOf(top) + parts.drop(1)).joinToString("/"))
            }
        }
    }

    fun unzip(zip: File, destDir: File, t: ProgressTracker) {
        openZip(zip).use { zf ->
            val entries = zf.entries().toList()
            t.begin(entries.sumOf { maxOf(it.size, 0L) }, entries.count { !it.isDirectory })
            destDir.mkdirs()
            val destCanon = destDir.canonicalPath
            val targetFor = freshTargets(destDir)
            for (e in entries) {
                t.check()
                val target = targetFor(e.name)
                val canon = target.canonicalPath
                if (canon != destCanon && !canon.startsWith(destCanon + File.separator)) {
                    throw IOException("Unsafe zip entry: ${e.name}")
                }
                if (e.isDirectory) {
                    target.mkdirs()
                    continue
                }
                target.parentFile?.mkdirs()
                t.file(target.name)
                try {
                    zf.getInputStream(e).use { input ->
                        FileOutputStream(target).use { output ->
                            val buf = ByteArray(BUF)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                                t.add(n.toLong())
                            }
                        }
                    }
                } catch (ex: Throwable) {
                    // отмена или ошибка: не оставляем обрезанный файл
                    target.delete()
                    throw ex
                }
                if (e.time > 0) target.setLastModified(e.time)
                t.fileDone()
            }
        }
    }

    // ------------------------------------------------------------------ search / hash

    fun search(
        root: File,
        query: String,
        showHidden: Boolean,
        shouldContinue: () -> Boolean,
        onFound: (FileItem) -> Unit,
        limit: Int = 1000,
    ) {
        var found = 0
        val walk = root.walkTopDown().onEnter { dir ->
            dir == root || (!isSymlink(dir) && !Trash.isTrashName(dir.name) && (showHidden || !dir.name.startsWith(".")))
        }
        for (f in walk) {
            if (!shouldContinue()) return
            if (f == root) continue
            if (Trash.isTrashName(f.name)) continue
            if (!showHidden && f.name.startsWith(".")) continue
            if (f.name.contains(query, ignoreCase = true)) {
                onFound(f.toFileItem())
                found++
                if (found >= limit) return
            }
        }
    }

    fun sha256(file: File, t: ProgressTracker): String {
        t.begin(file.length(), 1)
        t.file(file.name)
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(BUF)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
                t.add(n.toLong())
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** MD5, SHA-1 и SHA-256 за один проход по файлу. */
    fun checksums(file: File, t: ProgressTracker): Checksums {
        t.begin(file.length(), 1)
        t.file(file.name)
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val sha256 = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(BUF)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md5.update(buf, 0, n)
                sha1.update(buf, 0, n)
                sha256.update(buf, 0, n)
                t.add(n.toLong())
            }
        }
        fun hex(d: ByteArray) = d.joinToString("") { "%02x".format(it) }
        return Checksums(hex(md5.digest()), hex(sha1.digest()), hex(sha256.digest()))
    }
}

enum class ConflictChoice { REPLACE, SKIP, KEEP }

data class Checksums(val md5: String, val sha1: String, val sha256: String)
