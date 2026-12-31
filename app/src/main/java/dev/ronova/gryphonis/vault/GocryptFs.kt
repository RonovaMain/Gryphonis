/*
 * Copyright (c) 2026 Ronova
 * GocryptFs.kt is part of Gryphonis.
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
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Том в формате gocryptfs v2 (тот же, что у gocryptfs на ПК).
 *
 * Каждый файл шифруется отдельно блоками по 4 КБ (AES-256-GCM с nonce 128 бит или XChaCha20-Poly1305),
 * имена — шифром EME с отдельным IV у каждой папки (gocryptfs.diriv), длинные имена — через
 * gocryptfs.longname.*. Структура папок и примерные размеры файлов видны, зато изменение одного
 * файла переписывает только его, а не весь том.
 *
 * Ключ тома (32 байта) хранится в gocryptfs.conf, зашифрованный ключом из пароля (scrypt → HKDF → AES-GCM).
 */
class GocryptFs private constructor(
    private val root: File,
    master: ByteArray,
    private val conf: Conf,
) : VolumeFs {

    companion object {
        const val CONF = "gocryptfs.conf"
        const val DIRIV = "gocryptfs.diriv"
        private const val LONG_PREFIX = "gocryptfs.longname."
        private const val LONG_SUFFIX = ".name"
        private const val TMP_PREFIX = ".gryphonis-tmp-"
        private const val BS = 4096
        private const val HEADER = 18
        private const val INFO_GCM = "AES-GCM file content encryption"
        // Строка-метка HKDF для XChaCha у gocryptfs пишется с дефисом, как «AES-GCM …» и «AES-SIV …».
        // Полной уверенности без самого gocryptfs нет, поэтому для существующего тома подходящий вариант
        // определяется по его файлам (см. ensureKey); для нового тома берётся первый.
        private const val INFO_XCHACHA = "XChaCha20-Poly1305 file content encryption"
        private const val INFO_XCHACHA_ALT = "XChaCha20Poly1305 file content encryption"
        // запасные варианты на случай иной записи метки в другой сборке gocryptfs
        private val XCHACHA_EXTRA = listOf("XChaCha20 file content encryption", "ChaCha20-Poly1305 file content encryption")
        private const val INFO_EME = "EME filename encryption"
        private const val SCRYPT_N = 65536
        private val KNOWN = setOf("HKDF", "GCMIV128", "DirIV", "EMENames", "LongNames", "Raw64", "XChaCha20Poly1305")

        fun isVolume(dir: File) = File(dir, CONF).isFile

        private fun utf8(p: CharArray) = String(p).toByteArray(Charsets.UTF_8)

        private fun readConf(dir: File): Conf {
            val f = File(dir, CONF)
            if (!f.isFile) throw IOException("No $CONF")
            return Conf(JSONObject(f.readText()))
        }

        /** Ключ, которым зашифрован ключ тома: scrypt(пароль) → HKDF. */
        private fun keyEncryptionKey(conf: Conf, password: CharArray): ByteArray {
            val so = conf.json.getJSONObject("ScryptObject")
            // параметры из файла недоверенные: scrypt() сам проверяет их границы (см. VCrypto.checkScrypt)
            val pw = utf8(password)
            val hash = try {
                VCrypto.scrypt(
                    pw,
                    VCrypto.unb64Std(so.getString("Salt")),
                    so.getInt("N"),
                    so.getInt("R"),
                    so.getInt("P"),
                    so.getInt("KeyLen"),
                )
            } finally {
                pw.fill(0)
            }
            try {
                return VCrypto.hkdf(hash, INFO_GCM)
            } finally {
                hash.fill(0)
            }
        }

        private fun decryptMaster(conf: Conf, password: CharArray): ByteArray? {
            val enc = VCrypto.unb64Std(conf.json.getString("EncryptedKey"))
            if (enc.size < 16 + 16) throw IOException("Corrupted $CONF")
            val kek = keyEncryptionKey(conf, password)
            try {
                return try {
                    AesGcmAead(kek, 16).use { it.open(enc.copyOfRange(0, 16), ByteArray(8), enc, 16, enc.size - 16) }
                } catch (e: VaultAuthException) {
                    null
                }
            } finally {
                kek.fill(0)
            }
        }

        private fun encryptMasterInto(json: JSONObject, master: ByteArray, password: CharArray) {
            val salt = VCrypto.randomBytes(32)
            val so = JSONObject()
                .put("Salt", VCrypto.b64Std(salt))
                .put("N", SCRYPT_N)
                .put("R", 8)
                .put("P", 1)
                .put("KeyLen", 32)
            json.put("ScryptObject", so)
            val kek = keyEncryptionKey(Conf(json), password)
            try {
                val nonce = VCrypto.randomBytes(16)
                val ct = AesGcmAead(kek, 16).use { it.seal(nonce, ByteArray(8), master) }
                json.put("EncryptedKey", VCrypto.b64Std(nonce + ct))
            } finally {
                kek.fill(0)
            }
        }

        private fun writeConf(dir: File, json: JSONObject) {
            val tmp = File(dir, "$CONF.tmp")
            tmp.writeText(json.toString(1))
            val target = File(dir, CONF)
            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) throw IOException("Cannot write $CONF")
            }
        }

        /** Новый том в пустой папке. */
        fun create(dir: File, password: CharArray, xchacha: Boolean, creator: String): GocryptFs {
            dir.mkdirs()
            if (!dir.isDirectory) throw IOException("Cannot create folder")
            if (dir.list()?.isNotEmpty() == true) throw IOException("Folder is not empty")
            val master = VCrypto.randomBytes(32)
            val flags = if (xchacha) {
                listOf("HKDF", "XChaCha20Poly1305", "DirIV", "EMENames", "LongNames", "Raw64")
            } else {
                listOf("HKDF", "GCMIV128", "DirIV", "EMENames", "LongNames", "Raw64")
            }
            // порядок полей как у gocryptfs
            val json = JSONObject()
            json.put("Creator", creator)
            json.put("EncryptedKey", "")
            json.put("ScryptObject", JSONObject())
            json.put("Version", 2)
            json.put("FeatureFlags", JSONArray(flags))
            encryptMasterInto(json, master, password)
            writeConf(dir, json)
            File(dir, DIRIV).writeBytes(VCrypto.randomBytes(16))
            return GocryptFs(dir, master, Conf(json).also { it.check() })
        }

        /** null — неверный пароль. IOException — том повреждён или использует неподдерживаемые функции. */
        fun unlock(dir: File, password: CharArray): GocryptFs? {
            val conf = readConf(dir)
            conf.check()
            val master = decryptMaster(conf, password) ?: return null
            return GocryptFs(dir, master, conf)
        }

        fun withMaster(dir: File, master: ByteArray): GocryptFs {
            val conf = readConf(dir)
            conf.check()
            return GocryptFs(dir, master.copyOf(), conf)
        }

        /** false — старый пароль неверный. Файлы не перешифровываются: меняется только обёртка ключа. */
        fun changePassword(dir: File, old: CharArray, new: CharArray): Boolean {
            val conf = readConf(dir)
            conf.check()
            val master = decryptMaster(conf, old) ?: return false
            val json = JSONObject(conf.json.toString())
            encryptMasterInto(json, master, new)
            writeConf(dir, json)
            master.fill(0)
            return true
        }

        fun describe(dir: File): String? = try {
            if (readConf(dir).xchacha) "XChaCha20-Poly1305" else "AES-256-GCM"
        } catch (e: Exception) {
            null
        }
    }

    class Conf(val json: JSONObject) {
        val flags: Set<String> = json.optJSONArray("FeatureFlags")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
        val xchacha = "XChaCha20Poly1305" in flags
        val raw64 = "Raw64" in flags
        val longNames = "LongNames" in flags
        val longNameMax = json.optInt("LongNameMax", 255).let { if (it in 63..255) it else 255 }

        fun check() {
            if (json.optInt("Version") != 2) throw IOException("Unsupported gocryptfs version")
            val unknown = flags - KNOWN
            if (unknown.isNotEmpty()) throw IOException("Unsupported gocryptfs features: " + unknown.joinToString())
            for (need in listOf("HKDF", "DirIV", "EMENames")) {
                if (need !in flags) throw IOException("Unsupported gocryptfs volume (no $need)")
            }
            if (!xchacha && "GCMIV128" !in flags) throw IOException("Unsupported gocryptfs volume (96-bit IV)")
        }
    }

    private val master = master.copyOf()
    /** Варианты ключа содержимого: у AES-GCM один, у XChaCha два (см. INFO_XCHACHA). */
    private val contentKeys: List<ByteArray> =
        if (conf.xchacha) (listOf(INFO_XCHACHA, INFO_XCHACHA_ALT) + XCHACHA_EXTRA).map { VCrypto.hkdf(master, it) } else listOf(VCrypto.hkdf(master, INFO_GCM))

    @Volatile
    private var keyIndex = 0

    /** true — подходящий ключ подтверждён расшифровкой настоящего блока (или вариант всего один). */
    @Volatile
    private var keyConfirmed = contentKeys.size == 1
    private val keyLock = Any()
    private val eme = Eme(VCrypto.hkdf(master, INFO_EME))
    private val nonceLen = if (conf.xchacha) 24 else 16
    private val overhead = nonceLen + 16
    private val ivCache = ConcurrentHashMap<String, ByteArray>()

    override val supportsFolders = true

    override fun masterCopy(): ByteArray = master.copyOf()

    private fun aead(): Aead =
        if (conf.xchacha) XChaChaAead(contentKeys[keyIndex]) else AesGcmAead(contentKeys[0], 16)

    private val cipherName get() = if (conf.xchacha) "XChaCha20-Poly1305" else "AES-256-GCM"

    /**
     * Для XChaCha-тома находит вариант ключа, которым расшифровывается первый блок любого существующего
     * файла. Вызывается перед чтением и записью, чтобы не записать файл не тем ключом.
     * Пустой том: остаётся вариант по умолчанию.
     */
    private fun ensureKey() {
        if (keyConfirmed) return
        synchronized(keyLock) {
            if (keyConfirmed) return
            val sample = findSample(root, IntArray(1)) ?: return
            try {
                BufferedInputStream(FileInputStream(sample), 64 * 1024).use { input ->
                    val head = ByteArray(HEADER)
                    if (readFully(input, head) != HEADER || head[0].toInt() != 0 || head[1].toInt() != 2) return
                    val fileId = head.copyOfRange(2, 18)
                    val buf = ByteArray(BS + overhead)
                    val n = readFully(input, buf)
                    if (n <= overhead || buf.allZero(n)) return
                    val nonce = buf.copyOfRange(0, nonceLen)
                    for (i in contentKeys.indices) {
                        val cand = XChaChaAead(contentKeys[i])
                        try {
                            cand.open(nonce, aad(0, fileId), buf, nonceLen, n - nonceLen)
                            keyIndex = i
                            keyConfirmed = true
                            return
                        } catch (_: VaultAuthException) {
                        } finally {
                            cand.close()
                        }
                    }
                }
            } catch (_: IOException) {
            }
        }
    }

    /** Любой непустой файл тома (в пределах первых 300 просмотренных записей). */
    private fun findSample(dir: File, seen: IntArray): File? {
        val list = dir.listFiles() ?: return null
        for (f in list) {
            if (seen[0]++ > 300) return null
            val n = f.name
            if (n == DIRIV || n == CONF || n.startsWith(TMP_PREFIX) || (n.startsWith(LONG_PREFIX) && n.endsWith(LONG_SUFFIX))) continue
            if (f.isFile && f.length() > HEADER + overhead) return f
            if (f.isDirectory) findSample(f, seen)?.let { return it }
        }
        return null
    }

    // ------------------------------------------------------------------ имена

    private fun b64(b: ByteArray): String =
        if (conf.raw64) VCrypto.b64UrlRaw(b) else java.util.Base64.getUrlEncoder().encodeToString(b)

    private fun unb64(s: String): ByteArray = VCrypto.unb64Url(s.trimEnd('='))

    private fun dirIv(cdir: File): ByteArray = ivCache.getOrPut(cdir.absolutePath) {
        val iv = File(cdir, DIRIV).readBytes()
        if (iv.size != 16) throw IOException("Corrupted $DIRIV")
        iv
    }

    private fun pad16(b: ByteArray): ByteArray {
        val pad = 16 - b.size % 16
        return ByteArray(b.size + pad) { if (it < b.size) b[it] else pad.toByte() }
    }

    private fun unpad16(b: ByteArray): ByteArray {
        if (b.isEmpty() || b.size % 16 != 0) throw IOException("Bad padding")
        val pad = b.last().toInt() and 0xff
        if (pad < 1 || pad > 16 || pad > b.size) throw IOException("Bad padding")
        for (i in b.size - pad until b.size) if ((b[i].toInt() and 0xff) != pad) throw IOException("Bad padding")
        return b.copyOf(b.size - pad)
    }

    private fun encName(cdir: File, name: String): String =
        b64(eme.encrypt(dirIv(cdir), pad16(name.toByteArray(Charsets.UTF_8))))

    private fun isLong(enc: String) = conf.longNames && enc.length > conf.longNameMax

    private fun diskName(enc: String): String =
        if (isLong(enc)) LONG_PREFIX + b64(VCrypto.sha256(enc.toByteArray(Charsets.UTF_8))) else enc

    /** Открытое имя по имени на диске; null — служебный или чужой файл. */
    private fun decName(cdir: File, disk: String): String? {
        if (disk == DIRIV || disk == CONF || disk.startsWith(TMP_PREFIX) || disk.startsWith("$CONF.")) return null
        if (disk.startsWith(LONG_PREFIX) && disk.endsWith(LONG_SUFFIX)) return null
        return try {
            val enc = if (disk.startsWith(LONG_PREFIX)) File(cdir, disk + LONG_SUFFIX).readText().trim() else disk
            val raw = unb64(enc)
            if (raw.isEmpty() || raw.size % 16 != 0) return null
            String(unpad16(eme.decrypt(dirIv(cdir), raw)), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    /** Шифрованный путь на диске для открытого пути. */
    private fun resolve(path: String): File {
        var c = root
        for (seg in VPath.segments(path)) c = File(c, diskName(encName(c, seg)))
        return c
    }

    private fun writeLongName(cdir: File, enc: String) {
        if (isLong(enc)) File(cdir, diskName(enc) + LONG_SUFFIX).writeText(enc)
    }

    private fun deleteLongName(cdir: File, enc: String) {
        if (isLong(enc)) File(cdir, diskName(enc) + LONG_SUFFIX).delete()
    }

    private fun forgetIvs(c: File) {
        val p = c.absolutePath
        ivCache.keys.removeAll { it == p || it.startsWith(p + File.separator) }
    }

    // ------------------------------------------------------------------ размеры

    private fun plainSize(cs: Long): Long {
        if (cs <= HEADER) return 0
        val body = cs - HEADER
        val cbs = (BS + overhead).toLong()
        val blocks = (body + cbs - 1) / cbs
        return maxOf(0L, body - blocks * overhead)
    }

    // ------------------------------------------------------------------ VolumeFs

    override fun list(dir: String): List<VEntry> {
        val cdir = resolve(dir)
        val files = cdir.listFiles() ?: throw IOException("Cannot read folder")
        val out = ArrayList<VEntry>(files.size)
        for (f in files) {
            val name = decName(cdir, f.name) ?: continue
            out.add(VEntry(name, VPath.join(dir, name), f.isDirectory, if (f.isDirectory) 0L else plainSize(f.length()), f.lastModified()))
        }
        return out
    }

    override fun exists(path: String) = VPath.segments(path).isEmpty() || resolve(path).exists()

    override fun isDir(path: String) = VPath.segments(path).isEmpty() || resolve(path).isDirectory

    override fun mkdir(path: String) {
        val name = VPath.name(path)
        if (!VPath.validName(name)) throw IOException("Bad name")
        val parent = resolve(VPath.parent(path))
        val enc = encName(parent, name)
        val c = File(parent, diskName(enc))
        if (c.exists()) throw IOException("Already exists")
        if (!c.mkdir()) throw IOException("Cannot create folder")
        writeLongName(parent, enc)
        File(c, DIRIV).writeBytes(VCrypto.randomBytes(16))
    }

    override fun delete(path: String) {
        if (VPath.segments(path).isEmpty()) throw IOException("Cannot delete the root")
        val parent = resolve(VPath.parent(path))
        val enc = encName(parent, VPath.name(path))
        val c = File(parent, diskName(enc))
        val ok = if (c.isDirectory) c.deleteRecursively() else c.delete()
        if (!ok && c.exists()) throw IOException("Cannot delete")
        deleteLongName(parent, enc)
        forgetIvs(c)
    }

    override fun rename(path: String, newName: String): String {
        if (!VPath.validName(newName)) throw IOException("Bad name")
        val parentPath = VPath.parent(path)
        val parent = resolve(parentPath)
        val oldEnc = encName(parent, VPath.name(path))
        val newEnc = encName(parent, newName)
        val from = File(parent, diskName(oldEnc))
        val to = File(parent, diskName(newEnc))
        if (to.exists()) throw IOException("Already exists")
        forgetIvs(from)
        if (!from.renameTo(to)) throw IOException("Cannot rename")
        deleteLongName(parent, oldEnc)
        writeLongName(parent, newEnc)
        return VPath.join(parentPath, newName)
    }

    // содержимое файла не зависит от имени и папки, поэтому перемещение — это переименование шифрофайла
    override fun move(path: String, dest: String) {
        if (!VPath.validName(VPath.name(dest))) throw IOException("Bad name")
        val oldParent = resolve(VPath.parent(path))
        val newParent = resolve(VPath.parent(dest))
        val oldEnc = encName(oldParent, VPath.name(path))
        val newEnc = encName(newParent, VPath.name(dest))
        val from = File(oldParent, diskName(oldEnc))
        val to = File(newParent, diskName(newEnc))
        if (!from.exists()) throw IOException("Not found")
        if (from == to) return
        val existed = to.exists()
        if (existed && (from.isDirectory || to.isDirectory)) throw IOException("Already exists")
        // сначала файл длинного имени: без него перемещённое не прочитать
        writeLongName(newParent, newEnc)
        forgetIvs(from)
        forgetIvs(to)
        if (!from.renameTo(to)) {
            if (!existed) deleteLongName(newParent, newEnc)
            throw IOException("Cannot move")
        }
        deleteLongName(oldParent, oldEnc)
    }

    override fun removeEmptyDir(path: String) {
        // нечитаемые записи не видны в списке — такую папку не трогаем
        if (resolve(path).listFiles()?.all { it.name == DIRIV } == true) delete(path)
    }

    override fun write(path: String, input: InputStream, modified: Long, t: ProgressTracker) {
        val name = VPath.name(path)
        if (!VPath.validName(name)) throw IOException("Bad name")
        val parent = resolve(VPath.parent(path))
        val enc = encName(parent, name)
        val target = File(parent, diskName(enc))
        val tmp = File(parent, TMP_PREFIX + VCrypto.b64UrlRaw(VCrypto.randomBytes(6)))
        ensureKey()
        val a = aead()
        val fileId = VCrypto.randomBytes(16)
        val plain = ByteArray(BS)
        try {
            BufferedOutputStream(FileOutputStream(tmp), 64 * 1024).use { out ->
                val src = BufferedInputStream(input, 64 * 1024)
                var block = 0L
                while (true) {
                    t.check()
                    var n = 0
                    while (n < BS) {
                        val r = src.read(plain, n, BS - n)
                        if (r < 0) break
                        n += r
                    }
                    if (n == 0) break
                    // заголовок пишется только у непустого файла (как в gocryptfs)
                    if (block == 0L) {
                        out.write(0)
                        out.write(2)
                        out.write(fileId)
                    }
                    val nonce = VCrypto.randomBytes(nonceLen)
                    out.write(nonce)
                    out.write(a.seal(nonce, aad(block, fileId), plain, 0, n))
                    t.add(n.toLong())
                    block++
                    if (n < BS) break
                }
            }
            // rename(2) атомарно подменяет существующий файл: в любой момент на диске цел либо старый, либо новый.
            // Заранее удалять старый нельзя: сбой между удалением и переименованием потерял бы оба.
            if (!tmp.renameTo(target)) {
                // запасной путь для файловых систем, где rename не заменяет файл (с коротким окном риска)
                val replaced = target.exists() && target.delete() && tmp.renameTo(target)
                if (!replaced) throw IOException("Cannot write")
            }
            writeLongName(parent, enc)
            if (modified > 0) target.setLastModified(modified)
        } catch (e: Throwable) {
            tmp.delete()
            throw e
        } finally {
            a.close()
        }
    }

    private fun aad(block: Long, fileId: ByteArray): ByteArray =
        ByteBuffer.allocate(24).putLong(block).put(fileId).array()

    override fun read(path: String, out: OutputStream, t: ProgressTracker) {
        val c = resolve(path)
        if (!c.isFile) throw IOException("Not found")
        if (c.length() == 0L) return
        ensureKey()
        aead().use { a -> BufferedInputStream(FileInputStream(c), 64 * 1024).use { input ->
            val head = ByteArray(HEADER)
            if (readFully(input, head) != HEADER) throw IOException("Corrupted file")
            if (head[0].toInt() != 0 || head[1].toInt() != 2) throw IOException("Unsupported file version")
            val fileId = head.copyOfRange(2, 18)
            val buf = ByteArray(BS + overhead)
            var block = 0L
            while (true) {
                t.check()
                val n = readFully(input, buf)
                if (n == 0) break
                if (n <= overhead) throw IOException("Corrupted file")
                if (buf.allZero(n)) {
                    // «дыра» в разреженном файле
                    val z = ByteArray(n - overhead)
                    out.write(z)
                    t.add(z.size.toLong())
                } else {
                    val pt = try {
                        a.open(buf.copyOfRange(0, nonceLen), aad(block, fileId), buf, nonceLen, n - nonceLen)
                    } catch (e: VaultAuthException) {
                        throw VaultAuthException(
                            "Authentication failed ($cipherName, block $block, key ${keyIndex + 1}/${contentKeys.size}, " +
                                "flags: ${conf.flags.sorted().joinToString(",")})"
                        )
                    }
                    out.write(pt)
                    t.add(pt.size.toLong())
                }
                block++
                if (n < buf.size) break
            }
        } }
    }

    override fun openReader(path: String): VReader {
        val c = resolve(path)
        if (!c.isFile) throw IOException("Not found")
        if (c.length() == 0L) return BlockReader(c, 0L, BS, BS + overhead, HEADER, { _, _ -> ByteArray(0) }, {})
        ensureKey()
        val head = ByteArray(HEADER)
        FileInputStream(c).use { if (readFully(it, head) != HEADER) throw IOException("Corrupted file") }
        if (head[0].toInt() != 0 || head[1].toInt() != 2) throw IOException("Unsupported file version")
        val fileId = head.copyOfRange(2, 18)
        val a = aead()
        return BlockReader(c, plainSize(c.length()), BS, BS + overhead, HEADER, { i, b ->
            if (b.size <= overhead) throw IOException("Corrupted file")
            if (b.allZero(b.size)) ByteArray(b.size - overhead)
            else a.open(b.copyOfRange(0, nonceLen), aad(i, fileId), b, nonceLen, b.size - nonceLen)
        }, { a.close() })
    }

    private fun ByteArray.allZero(n: Int): Boolean {
        for (i in 0 until n) if (this[i].toInt() != 0) return false
        return true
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

    override fun close() {
        master.fill(0)
        contentKeys.forEach { it.fill(0) }
        eme.close()
        ivCache.clear()
    }
}
