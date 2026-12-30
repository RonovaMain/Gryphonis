/*
 * Copyright (c) 2026 Ronova
 * ZipCrypt.kt is part of Gryphonis.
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

import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.FileHeader
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** Неверный пароль к архиву (текст ошибки подставляет вызывающий код на нужном языке). */
class WrongZipPasswordException : IOException("Wrong password")

/** Архив зашифрован, а пароль ещё не вводили. */
class ArchivePasswordRequiredException : IOException("Password required")

/** Пароли открытых в этой сессии архивов: нужны, чтобы просмотр, открытие файлов и извлечение не спрашивали снова. Только в памяти. */
object ArchivePasswords {
    private val map = ConcurrentHashMap<String, CharArray>()

    fun get(f: File): CharArray? = map[f.absolutePath]

    fun put(f: File, password: CharArray) {
        map[f.absolutePath]?.fill('\u0000')
        map[f.absolutePath] = password
    }

    /** Забывает все пароли и стирает расшифрованные временные копии. */
    fun clear() {
        for (p in map.values) p.fill('\u0000')
        map.clear()
        ZipCrypt.clearTemp()
    }
}

/**
 * ZIP с паролем: шифрование AES-256 (открывается 7-Zip, WinRAR, проводником macOS и т.п.).
 *
 * «Скрыть названия файлов»: в ZIP имена хранятся в оглавлении открытым текстом, шифровать его стандарт
 * не позволяет. Поэтому файлы сначала собираются во внутренний ZIP, а он кладётся в внешний ZIP одним
 * зашифрованным файлом [HIDDEN_MARKER]. Без пароля виден только этот один файл. Gryphonis открывает такой
 * архив как обычный (спросив пароль), другие программы покажут внутренний архив, его нужно распаковать ещё раз.
 */
object ZipCrypt {
    private const val BUF = 256 * 1024
    const val HIDDEN_MARKER = "gryphonis-inner.zip"

    /** Куда складывать расшифрованные внутренние архивы. Обязательно в личной памяти приложения. */
    @Volatile
    var tempRoot: File = File(System.getProperty("java.io.tmpdir") ?: ".", "gryphonis_archive")

    fun clearTemp() {
        tempRoot.deleteRecursively()
    }

    private val encCache = object : LinkedHashMap<String, Boolean>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>) = size > 32
    }

    private fun keyOf(f: File) = "${f.absolutePath}|${f.lastModified()}|${f.length()}"

    /** Зашифрован ли ZIP (хотя бы один файл внутри). Ошибки чтения — «нет», дальше разберётся обычная распаковка. */
    fun isEncrypted(file: File): Boolean {
        val key = keyOf(file)
        synchronized(encCache) { encCache[key]?.let { return it } }
        val r = try {
            ZipFile(file).use { it.isEncrypted }
        } catch (e: Exception) {
            false
        }
        synchronized(encCache) { encCache[key] = r }
        return r
    }

    /** Внешний архив с единственным зашифрованным внутренним: имена файлов скрыты. */
    fun isHidden(file: File): Boolean = try {
        ZipFile(file).use { zf ->
            val h = zf.fileHeaders
            h.size == 1 && h[0].fileName == HIDDEN_MARKER
        }
    } catch (e: Exception) {
        false
    }

    private fun wrongOrSelf(e: Exception): Exception {
        val z = (e as? ZipException) ?: (e.cause as? ZipException)
        return if (z != null && (z.type == ZipException.Type.WRONG_PASSWORD || z.message?.contains("password", true) == true)) {
            WrongZipPasswordException()
        } else {
            e
        }
    }

    /** Подходит ли пароль: пробуем открыть первый файл (у AES проверка пароля происходит при открытии). */
    fun verify(zip: File, password: CharArray): Boolean {
        return try {
            ZipFile(zip, password).use { zf ->
                val h = zf.fileHeaders.firstOrNull { !it.isDirectory }
                if (h != null) zf.getInputStream(h).use { it.read() }
                true
            }
        } catch (e: IOException) {
            if (wrongOrSelf(e) is WrongZipPasswordException) false else throw e
        }
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    private fun copyEntryTo(zf: ZipFile, h: FileHeader, target: File, t: ProgressTracker?) {
        try {
            zf.getInputStream(h).use { input ->
                BufferedOutputStream(FileOutputStream(target), BUF).use { out ->
                    val buf = ByteArray(BUF)
                    while (true) {
                        t?.check()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        t?.add(n.toLong())
                    }
                }
            }
        } catch (e: IOException) {
            target.delete()
            throw wrongOrSelf(e)
        }
    }

    /** Расшифрованный внутренний архив (для режима «скрытые имена»). Лежит в личной временной папке и переиспользуется. */
    fun innerFor(zip: File, password: CharArray): File {
        val dir = File(tempRoot, hex(MessageDigest.getInstance("SHA-256").digest(keyOf(zip).toByteArray())).take(24))
        val inner = File(dir, "inner.zip")
        if (inner.isFile && inner.length() > 0) return inner
        dir.mkdirs()
        ZipFile(zip, password).use { zf ->
            val h = zf.fileHeaders.firstOrNull { it.fileName == HIDDEN_MARKER } ?: throw IOException("Not a hidden-names archive")
            val part = File(dir, "inner.part")
            copyEntryTo(zf, h, part, null)
            if (!part.renameTo(inner)) {
                part.delete()
                throw IOException("Cannot write temporary archive")
            }
        }
        return inner
    }

    // ------------------------------------------------------------------ создание

    private fun isLink(f: File): Boolean = try {
        Files.isSymbolicLink(f.toPath())
    } catch (e: Exception) {
        false
    }

    private fun fileParams(name: String, modified: Long): ZipParameters = ZipParameters().apply {
        compressionMethod = CompressionMethod.DEFLATE
        compressionLevel = CompressionLevel.NORMAL
        isEncryptFiles = true
        encryptionMethod = EncryptionMethod.AES
        aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
        fileNameInZip = name
        lastModifiedFileTime = modified
    }

    private fun dirParams(name: String, modified: Long): ZipParameters = ZipParameters().apply {
        compressionMethod = CompressionMethod.STORE
        isEncryptFiles = false
        encryptionMethod = EncryptionMethod.NONE
        fileNameInZip = name
        entrySize = 0
        lastModifiedFileTime = modified
    }

    fun zip(sources: List<File>, out: File, password: CharArray, t: ProgressTracker) {
        var bytes = 0L
        var files = 0
        for (s in sources) s.walkTopDown().onEnter { !isLink(it) }.forEach {
            if (it.isFile) {
                bytes += it.length()
                files++
            }
        }
        t.begin(bytes, files)
        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(out), BUF), password).use { zos ->
                for (s in sources) add(zos, s, s.parentFile ?: s, out, t)
            }
        } catch (e: Throwable) {
            out.delete()
            throw e
        }
    }

    /** ZIP с паролем и скрытыми именами: см. описание объекта. */
    fun zipHidden(sources: List<File>, out: File, password: CharArray, t: ProgressTracker) {
        tempRoot.mkdirs()
        val inner = File(tempRoot, "build-" + System.nanoTime() + ".zip")
        try {
            // 1) файлы -> внутренний ZIP (во временной личной папке, не рядом с результатом)
            FileOps.zip(sources, inner, t)
            // 2) внутренний ZIP -> один зашифрованный файл внешнего ZIP
            val size = inner.length()
            t.restart(size, 1)
            t.file(out.name)
            val params = ZipParameters().apply {
                compressionMethod = CompressionMethod.STORE
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                fileNameInZip = HIDDEN_MARKER
                entrySize = size
                lastModifiedFileTime = System.currentTimeMillis()
            }
            try {
                ZipOutputStream(BufferedOutputStream(FileOutputStream(out), BUF), password).use { zos ->
                    zos.putNextEntry(params)
                    FileInputStream(inner).use { input ->
                        val buf = ByteArray(BUF)
                        while (true) {
                            t.check()
                            val n = input.read(buf)
                            if (n < 0) break
                            zos.write(buf, 0, n)
                            t.add(n.toLong())
                        }
                    }
                    zos.closeEntry()
                }
            } catch (e: Throwable) {
                out.delete()
                throw e
            }
            t.fileDone()
        } finally {
            inner.delete()
        }
    }

    private fun add(zos: ZipOutputStream, f: File, base: File, out: File, t: ProgressTracker) {
        t.check()
        if (f.absolutePath == out.absolutePath || isLink(f)) return
        val rel = f.relativeTo(base).path.replace(File.separatorChar, '/')
        if (f.isDirectory) {
            zos.putNextEntry(dirParams("$rel/", f.lastModified()))
            zos.closeEntry()
            f.listFiles()?.forEach { add(zos, it, base, out, t) }
        } else {
            t.file(f.name)
            zos.putNextEntry(fileParams(rel, f.lastModified()))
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

    // ------------------------------------------------------------------ распаковка

    /** Распаковка зашифрованного ZIP. Неверный пароль — [WrongZipPasswordException]. */
    fun unzip(zip: File, destDir: File, password: CharArray, t: ProgressTracker) {
        ZipFile(zip, password).use { zf ->
            val headers = zf.fileHeaders
            if (headers.size == 1 && headers[0].fileName == HIDDEN_MARKER) {
                // скрытые имена: расшифровываем внутренний архив и распаковываем его
                tempRoot.mkdirs()
                val inner = File(tempRoot, "x-" + System.nanoTime() + ".zip")
                try {
                    t.begin(maxOf(headers[0].uncompressedSize, 0L), 1)
                    t.file(zip.name)
                    copyEntryTo(zf, headers[0], inner, t)
                    FileOps.unzip(inner, destDir, t)
                } finally {
                    inner.delete()
                }
                return
            }
            t.begin(headers.sumOf { maxOf(it.uncompressedSize, 0L) }, headers.count { !it.isDirectory })
            destDir.mkdirs()
            val destCanon = destDir.canonicalPath
            val targetFor = FileOps.freshTargets(destDir)
            for (h in headers) {
                t.check()
                val target = targetFor(h.fileName)
                val canon = target.canonicalPath
                if (canon != destCanon && !canon.startsWith(destCanon + File.separator)) {
                    throw IOException("Unsafe zip entry: ${h.fileName}")
                }
                if (h.isDirectory) {
                    target.mkdirs()
                    continue
                }
                target.parentFile?.mkdirs()
                t.file(target.name)
                copyEntryTo(zf, h, target, t)
                val time = h.lastModifiedTimeEpoch
                if (time > 0) target.setLastModified(time)
                t.fileDone()
            }
        }
    }

    // ------------------------------------------------------------------ просмотр внутри приложения (ArchiveOps)

    fun readIndex(zip: File, password: CharArray): ArchiveIndex {
        ZipFile(zip, password).use { zf ->
            val list = ArrayList<ArchiveEntry>()
            for (h in zf.fileHeaders) {
                val c = ArchiveOps.clean(h.fileName)
                if (ArchiveOps.unsafe(c)) continue
                list.add(
                    ArchiveEntry(
                        path = c,
                        name = c.substringAfterLast('/'),
                        isDir = h.isDirectory,
                        size = if (h.isDirectory) 0L else maxOf(h.uncompressedSize, 0L),
                        modified = maxOf(h.lastModifiedTimeEpoch, 0L),
                    )
                )
            }
            return ArchiveOps.buildIndex(list)
        }
    }

    fun openEntry(zip: File, path: String, password: CharArray): InputStream {
        val want = ArchiveOps.clean(path)
        val zf = ZipFile(zip, password)
        try {
            val h = zf.fileHeaders.firstOrNull { !it.isDirectory && ArchiveOps.clean(it.fileName) == want }
                ?: throw FileNotFoundException(path)
            val input = zf.getInputStream(h)
            return object : FilterInputStream(input) {
                override fun close() {
                    try {
                        super.close()
                    } finally {
                        zf.close()
                    }
                }
            }
        } catch (ex: Throwable) {
            zf.close()
            throw ex
        }
    }

    /** Извлекает выбранные записи (как ArchiveOps.extractSelected, но для ZIP с паролем). */
    fun extractSelected(zip: File, selected: List<String>, destDir: File, password: CharArray, t: ProgressTracker) {
        ZipFile(zip, password).use { zf ->
            val named = zf.fileHeaders.map { it to ArchiveOps.clean(it.fileName) }
            destDir.mkdirs()
            val destCanon = destDir.canonicalPath
            val plan = ArrayList<Triple<FileHeader, Boolean, File>>()
            val used = HashSet<String>()
            var bytes = 0L
            var files = 0
            for (sel in selected) {
                val top = ArchiveOps.clean(sel)
                if (top.isEmpty()) continue
                val topName = top.substringAfterLast('/')
                var topTarget = FileOps.uniqueTarget(destDir, topName)
                var n = 1
                while (!used.add(topTarget.absolutePath)) {
                    topTarget = FileOps.uniqueTarget(destDir, "$topName ($n)")
                    n++
                }
                for ((h, c) in named) {
                    if (c == top || c.startsWith("$top/")) {
                        val rest = c.removePrefix(top).trimStart('/')
                        val target = if (rest.isEmpty()) topTarget else File(topTarget, rest)
                        val canon = target.canonicalPath
                        if (canon != destCanon && !canon.startsWith(destCanon + File.separator)) {
                            throw IOException("Unsafe zip entry: ${h.fileName}")
                        }
                        plan.add(Triple(h, h.isDirectory, target))
                        if (!h.isDirectory) {
                            bytes += maxOf(h.uncompressedSize, 0L)
                            files++
                        }
                    }
                }
            }
            t.begin(bytes, files)
            for ((h, isDir, target) in plan) {
                t.check()
                if (isDir) {
                    target.mkdirs()
                    continue
                }
                target.parentFile?.mkdirs()
                t.file(target.name)
                copyEntryTo(zf, h, target, t)
                if (h.lastModifiedTimeEpoch > 0) target.setLastModified(h.lastModifiedTimeEpoch)
                t.fileDone()
            }
        }
    }
}
