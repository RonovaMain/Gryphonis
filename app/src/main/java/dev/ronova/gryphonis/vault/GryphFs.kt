/*
 * Copyright (c) 2026 Ronova
 * GryphFs.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.vault

import dev.ronova.gryphonis.data.ProgressTracker
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.UUID

/**
 * Собственный формат Gryphonis: все файлы лежат как data/<случайный id>.bin, а имена, даты и размеры —
 * только в зашифрованном оглавлении. Снаружи не видно ни имён, ни структуры, ни сколько файлов
 * в какой папке. Папок внутри нет: один общий список.
 *
 * Файл: «GRYV», версия, затем куски по 256 КБ, у каждого свой IV + AES-256-GCM; в проверочные данные
 * входят id файла, номер куска и признак последнего, так что куски нельзя переставить или обрезать.
 */
class GryphFs private constructor(private val root: File, key: ByteArray) : VolumeFs {

    companion object {
        const val CONFIG = "vault.json"
        private const val INDEX = "index.bin"
        private val MAGIC = byteArrayOf('G'.code.toByte(), 'R'.code.toByte(), 'Y'.code.toByte(), 'V'.code.toByte())
        private const val FORMAT: Byte = 1
        private const val HEADER = 5
        private const val CHUNK = 256 * 1024
        private const val IV = 12
        private const val TAG = 16
        private const val SCRYPT_N = 65536

        fun isVolume(dir: File) = File(dir, CONFIG).isFile

        private fun readConfig(dir: File): JSONObject = JSONObject(File(dir, CONFIG).readText())

        private fun writeAtomic(target: File, bytes: ByteArray) {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, target.name + ".tmp")
            FileOutputStream(tmp).use {
                it.write(bytes)
                it.fd.sync()
            }
            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) throw IOException("Cannot write ${target.name}")
            }
        }

        private fun seal(key: ByteArray, plain: ByteArray, aad: ByteArray): ByteArray {
            val iv = VCrypto.randomBytes(IV)
            return iv + AesGcmAead(key, IV).use { it.seal(iv, aad, plain) }
        }

        private fun open(key: ByteArray, sealed: ByteArray, aad: ByteArray): ByteArray {
            if (sealed.size < IV + TAG) throw IOException("Corrupted data")
            return AesGcmAead(key, IV).use { it.open(sealed.copyOfRange(0, IV), aad, sealed, IV, sealed.size - IV) }
        }

        private fun utf8(p: CharArray) = String(p).toByteArray(Charsets.UTF_8)

        /** Ключ из пароля по параметрам из файла. Тома версии 1.24.2 использовали PBKDF2, новые — scrypt. */
        private fun deriveKek(block: JSONObject, password: CharArray): ByteArray {
            val salt = VCrypto.unb64Std(block.getString("salt"))
            return if (block.optString("kdf") == "scrypt") {
                val pw = utf8(password)
                try {
                    VCrypto.scrypt(pw, salt, block.getInt("n"), block.getInt("r"), block.getInt("p"), 32)
                } finally {
                    pw.fill(0)
                }
            } else {
                val iter = block.getInt("iter")
                if (iter !in 1..5_000_000) throw IOException("Unsupported key derivation parameters")
                VCrypto.pbkdf2(password, salt, iter)
            }
        }

        /** Новый блок пароля: scrypt (память кусается и для GPU-подбора, в отличие от PBKDF2). */
        private fun passwordBlock(dek: ByteArray, password: CharArray): JSONObject {
            val salt = VCrypto.randomBytes(16)
            val block = JSONObject()
                .put("kdf", "scrypt")
                .put("n", SCRYPT_N)
                .put("r", 8)
                .put("p", 1)
                .put("salt", VCrypto.b64Std(salt))
            val kek = deriveKek(block, password)
            try {
                block.put("key", VCrypto.b64Std(seal(kek, dek, "vault-key".toByteArray())))
            } finally {
                kek.fill(0)
            }
            return block
        }

        /** Ключ тома по паролю; null — неверный пароль. Старый блок PBKDF2 при удачном входе обновляется до scrypt. */
        private fun unwrapKey(dir: File, password: CharArray): ByteArray? {
            val cfg = readConfig(dir)
            val p = cfg.getJSONObject("password")
            val kek = deriveKek(p, password)
            val dek = try {
                open(kek, VCrypto.unb64Std(p.getString("key")), "vault-key".toByteArray())
            } catch (e: VaultAuthException) {
                return null
            } finally {
                kek.fill(0)
            }
            if (p.optString("kdf") != "scrypt") {
                try {
                    cfg.put("password", passwordBlock(dek, password))
                    writeAtomic(File(dir, CONFIG), cfg.toString().toByteArray(Charsets.UTF_8))
                } catch (_: Exception) {
                    // не вышло обновить — том остаётся рабочим со старым блоком
                }
            }
            return dek
        }

        fun create(dir: File, password: CharArray): GryphFs {
            dir.mkdirs()
            if (dir.list()?.isNotEmpty() == true) throw IOException("Folder is not empty")
            File(dir, "data").mkdirs()
            val dek = VCrypto.randomBytes(32)
            val cfg = JSONObject()
                .put("format", 1)
                .put("created", System.currentTimeMillis())
                .put("password", passwordBlock(dek, password))
            writeAtomic(File(dir, CONFIG), cfg.toString().toByteArray(Charsets.UTF_8))
            val fs = GryphFs(dir, dek)
            fs.saveIndex(emptyList())
            return fs
        }

        /** null — неверный пароль. */
        fun unlock(dir: File, password: CharArray): GryphFs? {
            val dek = unwrapKey(dir, password) ?: return null
            return GryphFs(dir, dek).also { dek.fill(0) }
        }

        fun withMaster(dir: File, master: ByteArray): GryphFs = GryphFs(dir, master.copyOf())

        /**
         * Ключ тома не меняется, перешифровывается только его обёртка, поэтому запомненный отпечаток
         * продолжает работать. Экземпляр тома не создаётся: чтобы чистка «сирот» не задела чужую запись.
         */
        fun changePassword(dir: File, old: CharArray, new: CharArray): Boolean {
            val dek = unwrapKey(dir, old) ?: return false
            try {
                val cfg = readConfig(dir)
                cfg.put("password", passwordBlock(dek, new))
                writeAtomic(File(dir, CONFIG), cfg.toString().toByteArray(Charsets.UTF_8))
            } finally {
                dek.fill(0)
            }
            return true
        }
    }

    private class Entry(val id: String, val name: String, val size: Long, val added: Long, val modified: Long)

    private val key = key.copyOf()
    private val lock = Any()
    private var entries: List<Entry> = loadIndex()

    init {
        cleanOrphans()
    }

    /**
     * Сборка мусора после аварийного закрытия: файлы которых нет в оглавлении (запись или
     * удаление оборвались), и недописанные *.tmp. Оглавление — единственный источник истины,
     * поэтому чистка идёт только после его успешной расшифровки.
     */
    private fun cleanOrphans() {
        try {
            val known = entries.map { it.id }.toSet()
            dataDir().listFiles()?.forEach { f ->
                val n = f.name
                when {
                    n.endsWith(".tmp") -> f.delete()
                    n.endsWith(".bin") && n.removeSuffix(".bin") !in known -> f.delete()
                }
            }
        } catch (_: Exception) {
        }
    }

    override val supportsFolders = false

    override fun masterCopy(): ByteArray = key.copyOf()

    private fun dataDir() = File(root, "data")
    private fun blob(id: String) = File(dataDir(), "$id.bin")

    private fun loadIndex(): List<Entry> {
        val f = File(root, INDEX)
        if (!f.isFile) return emptyList()
        val arr = JSONArray(String(open(key, f.readBytes(), "vault-index".toByteArray()), Charsets.UTF_8))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Entry(o.getString("id"), o.getString("name"), o.getLong("size"), o.optLong("added"), o.optLong("modified"))
        }
    }

    private fun saveIndex(list: List<Entry>) {
        val arr = JSONArray()
        for (e in list) {
            arr.put(JSONObject().put("id", e.id).put("name", e.name).put("size", e.size).put("added", e.added).put("modified", e.modified))
        }
        writeAtomic(File(root, INDEX), seal(key, arr.toString().toByteArray(Charsets.UTF_8), "vault-index".toByteArray()))
        entries = list
    }

    private fun find(path: String): Entry? {
        val segs = VPath.segments(path)
        if (segs.size != 1) return null
        return synchronized(lock) { entries.firstOrNull { it.name == segs[0] } }
    }

    override fun list(dir: String): List<VEntry> {
        if (VPath.segments(dir).isNotEmpty()) return emptyList()
        return synchronized(lock) { entries.map { VEntry(it.name, "/" + it.name, false, it.size, it.modified) } }
    }

    override fun exists(path: String) = VPath.segments(path).isEmpty() || find(path) != null
    override fun isDir(path: String) = VPath.segments(path).isEmpty()

    override fun mkdir(path: String) {
        throw IOException("Folders are not supported in this volume type")
    }

    override fun delete(path: String) {
        val e = find(path) ?: return
        // сначала оглавление, потом файл: при сбое останется безвредная «сирота» (её уберёт cleanOrphans),
        // а не запись в оглавлении без файла
        synchronized(lock) { saveIndex(entries.filter { it.id != e.id }) }
        blob(e.id).delete()
    }

    override fun rename(path: String, newName: String): String {
        if (!VPath.validName(newName)) throw IOException("Bad name")
        val e = find(path) ?: throw IOException("Not found")
        synchronized(lock) {
            if (entries.any { it.name == newName && it.id != e.id }) throw IOException("Already exists")
            saveIndex(entries.map { if (it.id == e.id) Entry(it.id, newName, it.size, it.added, it.modified) else it })
        }
        return "/$newName"
    }

    private fun chunkAad(id: String, index: Long, last: Boolean): ByteArray {
        val idb = id.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(idb.size + 9).put(idb).putLong(index).put((if (last) 1 else 0).toByte()).array()
    }

    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var n = 0
        while (n < buf.size) {
            val r = input.read(buf, n, buf.size - n)
            if (r < 0) break
            n += r
        }
        return n
    }

    override fun write(path: String, input: InputStream, modified: Long, t: ProgressTracker) {
        val segs = VPath.segments(path)
        if (segs.size != 1) throw IOException("Folders are not supported in this volume type")
        val name = segs[0]
        if (!VPath.validName(name)) throw IOException("Bad name")
        val id = UUID.randomUUID().toString().replace("-", "")
        dataDir().mkdirs()
        val target = blob(id)
        val tmp = File(dataDir(), "$id.tmp")
        val a = AesGcmAead(key, IV)
        var total = 0L
        try {
            BufferedOutputStream(FileOutputStream(tmp), CHUNK).use { out ->
                val src = BufferedInputStream(input, CHUNK)
                out.write(MAGIC)
                out.write(FORMAT.toInt())
                var cur = ByteArray(CHUNK)
                var next = ByteArray(CHUNK)
                var n = readFully(src, cur)
                var index = 0L
                while (true) {
                    t.check()
                    val m = if (n == CHUNK) readFully(src, next) else 0
                    val last = n < CHUNK || m == 0
                    val iv = VCrypto.randomBytes(IV)
                    out.write(iv)
                    out.write(a.seal(iv, chunkAad(id, index, last), cur, 0, n))
                    total += n
                    t.add(n.toLong())
                    if (last) break
                    val tmpBuf = cur
                    cur = next
                    next = tmpBuf
                    n = m
                    index++
                }
            }
            if (!tmp.renameTo(target)) throw IOException("Cannot write $name")
        } catch (e: Throwable) {
            tmp.delete()
            target.delete()
            throw e
        } finally {
            a.close()
        }
        synchronized(lock) {
            val old = entries.firstOrNull { it.name == name }
            val list = entries.filter { it.name != name } + Entry(id, name, total, System.currentTimeMillis(), modified)
            saveIndex(list)
            old?.let { blob(it.id).delete() }
        }
    }

    override fun read(path: String, out: OutputStream, t: ProgressTracker) {
        val e = find(path) ?: throw IOException("Not found")
        AesGcmAead(key, IV).use { a -> DataInputStream(BufferedInputStream(FileInputStream(blob(e.id)), CHUNK)).use { din ->
            val head = ByteArray(HEADER)
            din.readFully(head)
            if (!head.copyOfRange(0, 4).contentEquals(MAGIC) || head[4] != FORMAT) throw IOException("Not a vault file")
            val chunks = maxOf(1L, (e.size + CHUNK - 1) / CHUNK)
            val iv = ByteArray(IV)
            val buf = ByteArray(CHUNK + TAG)
            for (i in 0 until chunks) {
                t.check()
                val last = i == chunks - 1
                val plainLen = if (last) (e.size - i * CHUNK).toInt() else CHUNK
                din.readFully(iv)
                din.readFully(buf, 0, plainLen + TAG)
                val pt = a.open(iv, chunkAad(e.id, i, last), buf, 0, plainLen + TAG)
                out.write(pt)
                t.add(pt.size.toLong())
            }
        } }
    }

    override fun openReader(path: String): VReader {
        val e = find(path) ?: throw IOException("Not found")
        val a = AesGcmAead(key, IV)
        val last = maxOf(1L, (e.size + CHUNK - 1) / CHUNK) - 1
        return BlockReader(blob(e.id), e.size, CHUNK, IV + CHUNK + TAG, HEADER, { i, b ->
            a.open(b.copyOfRange(0, IV), chunkAad(e.id, i, i == last), b, IV, b.size - IV)
        }, { a.close() })
    }

    override fun close() {
        key.fill(0)
    }
}
