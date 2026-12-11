package dev.ronova.gryphonis.data

import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files

/** Неверный пароль к архиву (текст ошибки подставляет вызывающий код на нужном языке). */
class WrongZipPasswordException : IOException("Wrong password")

/** ZIP с паролем: шифрование AES-256 (открывается 7-Zip, WinRAR, проводником macOS и т.п.). */
object ZipCrypt {
    private const val BUF = 256 * 1024

    /** Зашифрован ли ZIP (хотя бы один файл внутри). Ошибки чтения — «нет», дальше разберётся обычная распаковка. */
    fun isEncrypted(file: File): Boolean = try {
        ZipFile(file).use { it.isEncrypted }
    } catch (e: Exception) {
        false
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

    /** Распаковка зашифрованного ZIP. Неверный пароль — [WrongZipPasswordException]. */
    fun unzip(zip: File, destDir: File, password: CharArray, t: ProgressTracker) {
        val zf = ZipFile(zip, password)
        zf.use {
            val headers = zf.fileHeaders
            t.begin(headers.sumOf { maxOf(it.uncompressedSize, 0L) }, headers.count { !it.isDirectory })
            destDir.mkdirs()
            val destCanon = destDir.canonicalPath
            for (h in headers) {
                t.check()
                val target = File(destDir, h.fileName)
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
                try {
                    zf.getInputStream(h).use { input ->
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
                } catch (e: ZipException) {
                    target.delete()
                    if (e.type == ZipException.Type.WRONG_PASSWORD || e.message?.contains("password", true) == true) {
                        throw WrongZipPasswordException()
                    }
                    throw e
                } catch (e: IOException) {
                    target.delete()
                    // zip4j иногда заворачивает «неверный пароль» в обычный IOException
                    val cause = e.cause
                    if (cause is ZipException && cause.type == ZipException.Type.WRONG_PASSWORD) throw WrongZipPasswordException()
                    throw e
                }
                val time = h.lastModifiedTimeEpoch
                if (time > 0) target.setLastModified(time)
                t.fileDone()
            }
        }
    }
}
