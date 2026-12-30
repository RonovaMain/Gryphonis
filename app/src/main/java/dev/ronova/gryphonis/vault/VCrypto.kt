/*
 * Copyright (c) 2026 Ronova
 * VCrypto.kt is part of Gryphonis.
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

import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.generators.SCrypt
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.modes.GCMBlockCipher
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.KeyParameter
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Неверный пароль или повреждённые/подменённые данные. */
class VaultAuthException(message: String = "Authentication failed") : IOException(message)

/** Шифр с проверкой целостности. Экземпляр не потокобезопасен: один на операцию. */
interface Aead : AutoCloseable {
    val nonceSize: Int
    fun seal(nonce: ByteArray, aad: ByteArray?, data: ByteArray, off: Int = 0, len: Int = data.size): ByteArray
    fun open(nonce: ByteArray, aad: ByteArray?, data: ByteArray, off: Int = 0, len: Int = data.size): ByteArray
}

object VCrypto {
    val random = SecureRandom()

    fun randomBytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }

    private val b64url = Base64.getUrlEncoder().withoutPadding()
    private val b64urlDec = Base64.getUrlDecoder()

    fun b64UrlRaw(b: ByteArray): String = b64url.encodeToString(b)
    fun unb64Url(s: String): ByteArray = b64urlDec.decode(s)
    fun b64Std(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    fun unb64Std(s: String): ByteArray = Base64.getDecoder().decode(s)

    fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)

    /** HKDF-SHA256 с пустой солью — как в gocryptfs. */
    fun hkdf(ikm: ByteArray, info: String, len: Int = 32): ByteArray {
        val g = HKDFBytesGenerator(SHA256Digest())
        g.init(HKDFParameters(ikm, null, info.toByteArray(Charsets.UTF_8)))
        val out = ByteArray(len)
        g.generateBytes(out, 0, len)
        return out
    }

    /** Потолок памяти scrypt: 128·N·r байт. Типичные параметры gocryptfs (N=2^16, r=8) — 64 МБ. */
    private const val MAX_SCRYPT_MEMORY = 256L * 1024 * 1024

    /**
     * Параметры приходят из файла тома (gocryptfs.conf, vault.json), то есть из недоверенного источника:
     * без проверки огромный N съел бы всю память. Разрешено N = 2^10…2^20 (степень двойки; у gocryptfs
     * минимум 2^10), r = 1…32, p = 1…16, ключ 32 байта, память не больше 256 МБ.
     */
    fun checkScrypt(n: Int, r: Int, p: Int, keyLen: Int) {
        val powerOfTwo = n > 0 && (n and (n - 1)) == 0
        val ok = powerOfTwo && n in (1 shl 10)..(1 shl 20) && r in 1..32 && p in 1..16 && keyLen == 32 &&
            128L * r * n <= MAX_SCRYPT_MEMORY
        if (!ok) throw IOException("Unsupported or unsafe scrypt parameters")
    }

    fun scrypt(password: ByteArray, salt: ByteArray, n: Int, r: Int, p: Int, len: Int): ByteArray {
        checkScrypt(n, r, p, len)
        try {
            return SCrypt.generate(password, salt, n, r, p, len)
        } catch (e: OutOfMemoryError) {
            throw IOException("Not enough memory for key derivation")
        }
    }

    fun pbkdf2(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    // ---- поддерживает ли системный AES-GCM нестандартную длину nonce (у gocryptfs — 16 байт)
    private val jcaNonce = ConcurrentHashMap<Int, Boolean>()

    fun jcaGcmSupports(nonceSize: Int): Boolean = jcaNonce.getOrPut(nonceSize) {
        try {
            val key = SecretKeySpec(ByteArray(32), "AES")
            val nonce = ByteArray(nonceSize) { it.toByte() }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
            val ct = c.doFinal(byteArrayOf(1, 2, 3))
            // сверяемся с BouncyCastle: результат должен совпасть байт в байт
            val bc = GCMBlockCipher(AESEngine())
            bc.init(true, AEADParameters(KeyParameter(ByteArray(32)), 128, nonce, null))
            val out = ByteArray(bc.getOutputSize(3))
            val n = bc.processBytes(byteArrayOf(1, 2, 3), 0, 3, out, 0)
            bc.doFinal(out, n)
            ct.contentEquals(out)
        } catch (e: Exception) {
            false
        }
    }

    // ---- HChaCha20 (для XChaCha20-Poly1305)

    private fun le32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xff) or ((b[off + 1].toInt() and 0xff) shl 8) or
            ((b[off + 2].toInt() and 0xff) shl 16) or ((b[off + 3].toInt() and 0xff) shl 24)

    private fun putLe32(v: Int, b: ByteArray, off: Int) {
        b[off] = v.toByte()
        b[off + 1] = (v ushr 8).toByte()
        b[off + 2] = (v ushr 16).toByte()
        b[off + 3] = (v ushr 24).toByte()
    }

    fun hchacha20(key: ByteArray, nonce16: ByteArray): ByteArray {
        val s = IntArray(16)
        s[0] = 0x61707865
        s[1] = 0x3320646e
        s[2] = 0x79622d32
        s[3] = 0x6b206574
        for (i in 0 until 8) s[4 + i] = le32(key, i * 4)
        for (i in 0 until 4) s[12 + i] = le32(nonce16, i * 4)
        fun qr(a: Int, b: Int, c: Int, d: Int) {
            s[a] += s[b]; s[d] = Integer.rotateLeft(s[d] xor s[a], 16)
            s[c] += s[d]; s[b] = Integer.rotateLeft(s[b] xor s[c], 12)
            s[a] += s[b]; s[d] = Integer.rotateLeft(s[d] xor s[a], 8)
            s[c] += s[d]; s[b] = Integer.rotateLeft(s[b] xor s[c], 7)
        }
        repeat(10) {
            qr(0, 4, 8, 12); qr(1, 5, 9, 13); qr(2, 6, 10, 14); qr(3, 7, 11, 15)
            qr(0, 5, 10, 15); qr(1, 6, 11, 12); qr(2, 7, 8, 13); qr(3, 4, 9, 14)
        }
        val out = ByteArray(32)
        for (i in 0 until 4) putLe32(s[i], out, i * 4)
        for (i in 0 until 4) putLe32(s[12 + i], out, 16 + i * 4)
        return out
    }
}

/** AES-256-GCM с любой длиной nonce: системный шифр, а где он не умеет — BouncyCastle. */
class AesGcmAead(key: ByteArray, override val nonceSize: Int) : Aead {
    private val keyBytes = key.copyOf()
    private val useJca = VCrypto.jcaGcmSupports(nonceSize)
    private val keySpec = SecretKeySpec(keyBytes, "AES")
    private val jca: Cipher? = if (useJca) Cipher.getInstance("AES/GCM/NoPadding") else null
    private val bc: GCMBlockCipher? = if (useJca) null else GCMBlockCipher(AESEngine())

    private fun run(encrypt: Boolean, nonce: ByteArray, aad: ByteArray?, data: ByteArray, off: Int, len: Int): ByteArray {
        if (jca != null) {
            jca.init(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(128, nonce))
            if (aad != null) jca.updateAAD(aad)
            return try {
                jca.doFinal(data, off, len)
            } catch (e: AEADBadTagException) {
                throw VaultAuthException()
            }
        }
        val c = bc!!
        c.init(encrypt, AEADParameters(KeyParameter(keyBytes), 128, nonce, aad))
        val out = ByteArray(c.getOutputSize(len))
        val n = c.processBytes(data, off, len, out, 0)
        try {
            c.doFinal(out, n)
        } catch (e: InvalidCipherTextException) {
            throw VaultAuthException()
        }
        return out
    }

    override fun seal(nonce: ByteArray, aad: ByteArray?, data: ByteArray, off: Int, len: Int) = run(true, nonce, aad, data, off, len)
    override fun open(nonce: ByteArray, aad: ByteArray?, data: ByteArray, off: Int, len: Int) = run(false, nonce, aad, data, off, len)

    /** Обнуляет свою копию ключа. Копии внутри системного шифра (SecretKeySpec) стереть нельзя. */
    override fun close() {
        keyBytes.fill(0)
    }
}

/** XChaCha20-Poly1305 (nonce 24 байта): HChaCha20 + ChaCha20-Poly1305 из BouncyCastle. Быстр без аппаратного AES. */
class XChaChaAead(key: ByteArray) : Aead {
    private val keyBytes = key.copyOf()
    override val nonceSize = 24
    private val c = ChaCha20Poly1305()

    private fun run(encrypt: Boolean, nonce: ByteArray, aad: ByteArray?, data: ByteArray, off: Int, len: Int): ByteArray {
        val sub = VCrypto.hchacha20(keyBytes, nonce.copyOfRange(0, 16))
        try {
            val n12 = ByteArray(12)
            System.arraycopy(nonce, 16, n12, 4, 8)
            c.init(encrypt, AEADParameters(KeyParameter(sub), 128, n12, aad))
            val out = ByteArray(c.getOutputSize(len))
            val n = c.processBytes(data, off, len, out, 0)
            try {
                c.doFinal(out, n)
            } catch (e: InvalidCipherTextException) {
                throw VaultAuthException()
            }
            return out
        } finally {
            sub.fill(0)
        }
    }

    override fun seal(nonce: ByteArray, aad: ByteArray?, data: ByteArray, off: Int, len: Int) = run(true, nonce, aad, data, off, len)
    override fun open(nonce: ByteArray, aad: ByteArray?, data: ByteArray, off: Int, len: Int) = run(false, nonce, aad, data, off, len)

    override fun close() {
        keyBytes.fill(0)
    }
}

/**
 * EME (ECB-Mix-ECB) — широкоблочное шифрование имён файлов, как в gocryptfs (rfjakob/eme).
 *
 * Потокобезопасен: общего изменяемого состояния нет, на каждый вызов создаются свои лёгкие движки AES
 * (расписание ключа дёшево). Общий javax.crypto.Cipher здесь был бы гонкой: список папки и экспорт идут
 * из разных потоков. Копию ключа можно обнулить через [close].
 */
class Eme(key: ByteArray) {
    private val keyBytes = key.copyOf()

    private fun engine(encrypt: Boolean): AESEngine = AESEngine().also { it.init(encrypt, KeyParameter(keyBytes)) }

    fun encrypt(tweak: ByteArray, data: ByteArray) = transform(tweak, data, true)
    fun decrypt(tweak: ByteArray, data: ByteArray) = transform(tweak, data, false)

    fun close() {
        keyBytes.fill(0)
    }

    private fun aes(e: AESEngine, block: ByteArray): ByteArray {
        val out = ByteArray(16)
        e.processBlock(block, 0, out, 0)
        return out
    }

    private fun xor(a: ByteArray, b: ByteArray): ByteArray = ByteArray(16) { (a[it].toInt() xor b[it].toInt()).toByte() }

    private fun multByTwo(b: ByteArray): ByteArray {
        val out = ByteArray(16)
        var v = (b[0].toInt() and 0xff) * 2
        if ((b[15].toInt() and 0xff) >= 128) v = v xor 135
        out[0] = v.toByte()
        for (j in 1 until 16) {
            var x = (b[j].toInt() and 0xff) * 2
            if ((b[j - 1].toInt() and 0xff) >= 128) x += 1
            out[j] = x.toByte()
        }
        return out
    }

    private fun transform(tweak: ByteArray, p: ByteArray, encrypt: Boolean): ByteArray {
        require(tweak.size == 16 && p.isNotEmpty() && p.size % 16 == 0)
        val m = p.size / 16
        require(m <= 16 * 8)
        val encEngine = engine(true)
        val dir = if (encrypt) encEngine else engine(false)
        // таблица L: L_i = 2^(i+1) * AES(K, 0); для L всегда нужно шифрование, даже при расшифровке
        val lTable = ArrayList<ByteArray>(m)
        var li = aes(encEngine, ByteArray(16))
        repeat(m) {
            li = multByTwo(li)
            lTable.add(li)
        }
        val c = Array(m) { j ->
            val pj = p.copyOfRange(j * 16, j * 16 + 16)
            aes(dir, xor(pj, lTable[j]))
        }
        var mp = xor(c[0], tweak)
        for (j in 1 until m) mp = xor(mp, c[j])
        val mc = aes(dir, mp)
        var mm = xor(mp, mc)
        for (j in 1 until m) {
            mm = multByTwo(mm)
            c[j] = xor(c[j], mm)
        }
        var ccc1 = xor(mc, tweak)
        for (j in 1 until m) ccc1 = xor(ccc1, c[j])
        c[0] = ccc1
        val out = ByteArray(p.size)
        for (j in 0 until m) {
            val cj = xor(aes(dir, c[j]), lTable[j])
            System.arraycopy(cj, 0, out, j * 16, 16)
        }
        return out
    }
}
