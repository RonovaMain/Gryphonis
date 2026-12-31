/*
 * Copyright (c) 2026 Ronova
 * Vaults.kt is part of Gryphonis.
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

import java.io.InputStream
import dev.ronova.gryphonis.data.ConflictChoice
import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import dev.ronova.gryphonis.data.FileOps
import dev.ronova.gryphonis.data.ProgressTracker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class VolumeType { GOCRYPTFS, GRYPHONIS }

enum class VolumeCipher { AES_GCM, XCHACHA }

/** Том в списке сейфа. hidden — лежит во внутренней памяти Gryphonis; remembered = false — только до закрытия. */
data class VolumeInfo(
    val id: String,
    val name: String,
    val path: String,
    val hidden: Boolean,
    val type: VolumeType,
    val remembered: Boolean,
    val hasBio: Boolean,
)

/** Что лежит в выбранной папке. */
enum class FolderKind { MISSING, EMPTY, GOCRYPTFS, GRYPHONIS, NOT_EMPTY, NOT_A_FOLDER }

/** Настройки самого сейфа. autoLockSec: 0 — сразу, -1 — только вручную. */
data class VaultPrefs(
    val autoLockSec: Int = 20,
    val blockScreenshots: Boolean = true,
    val closeOnLeave: Boolean = true,
)

object Vaults {
    private const val LIST_FILE = "vault_volumes.json"
    private const val PREFS = "vault_prefs"
    private const val BIO_PREFIX = "gryphonis_vol_"

    private val lock = Any()
    private val open = ConcurrentHashMap<String, VolumeFs>()

    private val _volumes = MutableStateFlow<List<VolumeInfo>>(emptyList())
    val volumes: StateFlow<List<VolumeInfo>> = _volumes.asStateFlow()

    /** id открытых томов. */
    private val _opened = MutableStateFlow<Set<String>>(emptySet())
    val opened: StateFlow<Set<String>> = _opened.asStateFlow()

    /** Растёт при любом изменении содержимого: экраны перечитывают папку. */
    private val _changes = MutableStateFlow(0L)
    val changes: StateFlow<Long> = _changes.asStateFlow()

    private val _prefs = MutableStateFlow(VaultPrefs())
    val prefs: StateFlow<VaultPrefs> = _prefs.asStateFlow()

    /** Данные «отпечатка» по id тома: iv + зашифрованный ключ (хранятся в списке томов). */
    private val bio = ConcurrentHashMap<String, JSONObject>()

    @Volatile
    private var loaded = false

    fun fs(id: String): VolumeFs? = open[id]
    fun info(id: String): VolumeInfo? = _volumes.value.firstOrNull { it.id == id }
    fun isOpen(id: String) = open.containsKey(id)

    private fun touch() = _changes.update { it + 1 }

    fun internalRoot(ctx: Context) = File(ctx.applicationContext.filesDir, "volumes")

    /** Временные расшифрованные копии (во внутренней памяти). Стираются при закрытии тома. */
    fun tempDir(ctx: Context) = File(ctx.applicationContext.cacheDir, "vault_open")
    fun isTemp(ctx: Context, path: String) = path.startsWith(tempDir(ctx).absolutePath + File.separator)
    fun clearTemp(ctx: Context, id: String? = null) {
        (if (id == null) tempDir(ctx) else File(tempDir(ctx), id)).deleteRecursively()
    }

    // ------------------------------------------------------------------ список томов

    fun load(ctx: Context) {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            val sp = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _prefs.value = VaultPrefs(
                autoLockSec = sp.getInt("auto_lock", 20),
                blockScreenshots = sp.getBoolean("block_screenshots", true),
                closeOnLeave = sp.getBoolean("close_on_leave", true),
            )
            val list = ArrayList<VolumeInfo>()
            val f = File(ctx.applicationContext.filesDir, LIST_FILE)
            if (f.isFile) {
                try {
                    val arr = JSONArray(f.readText())
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val id = o.getString("id")
                        o.optJSONObject("bio")?.let { bio[id] = it }
                        list.add(
                            VolumeInfo(
                                id = id,
                                name = o.getString("name"),
                                path = o.getString("path"),
                                hidden = o.optBoolean("hidden"),
                                type = runCatching { VolumeType.valueOf(o.getString("type")) }.getOrDefault(VolumeType.GOCRYPTFS),
                                remembered = true,
                                hasBio = bio.containsKey(id),
                            )
                        )
                    }
                } catch (_: Exception) {
                }
            }
            // сейф из версии 1.24.2 (один, во внутренней памяти) становится обычным скрытым томом
            val legacy = File(ctx.applicationContext.filesDir, "vault")
            if (GryphFs.isVolume(legacy) && list.none { it.path == legacy.absolutePath }) {
                list.add(VolumeInfo("legacy", "Gryphonis", legacy.absolutePath, true, VolumeType.GRYPHONIS, true, false))
            }
            _volumes.value = list
            saveListLocked(ctx)
        }
    }

    private fun saveListLocked(ctx: Context) {
        val arr = JSONArray()
        for (v in _volumes.value) {
            if (!v.remembered) continue
            val o = JSONObject().put("id", v.id).put("name", v.name).put("path", v.path)
                .put("hidden", v.hidden).put("type", v.type.name)
            bio[v.id]?.let { o.put("bio", it) }
            arr.put(o)
        }
        val f = File(ctx.applicationContext.filesDir, LIST_FILE)
        val tmp = File(f.parentFile, "$LIST_FILE.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(f)) {
            f.delete()
            tmp.renameTo(f)
        }
    }

    private fun updateList(ctx: Context, transform: (List<VolumeInfo>) -> List<VolumeInfo>) {
        synchronized(lock) {
            _volumes.value = transform(_volumes.value).map { it.copy(hasBio = bio.containsKey(it.id)) }
            saveListLocked(ctx)
        }
    }

    fun setPrefs(ctx: Context, p: VaultPrefs) {
        _prefs.value = p
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("auto_lock", p.autoLockSec)
            .putBoolean("block_screenshots", p.blockScreenshots)
            .putBoolean("close_on_leave", p.closeOnLeave)
            .apply()
    }

    // ------------------------------------------------------------------ папки

    fun detect(dir: File): FolderKind = when {
        !dir.exists() -> FolderKind.MISSING
        !dir.isDirectory -> FolderKind.NOT_A_FOLDER
        GocryptFs.isVolume(dir) -> FolderKind.GOCRYPTFS
        GryphFs.isVolume(dir) -> FolderKind.GRYPHONIS
        dir.list().isNullOrEmpty() -> FolderKind.EMPTY
        else -> FolderKind.NOT_EMPTY
    }

    fun isKnown(path: String) = _volumes.value.any { File(it.path).absolutePath == File(path).absolutePath }

    /** Добавляет уже существующий том из папки. */
    fun addExisting(ctx: Context, dir: File, remember: Boolean): VolumeInfo {
        val type = when (detect(dir)) {
            FolderKind.GOCRYPTFS -> VolumeType.GOCRYPTFS
            FolderKind.GRYPHONIS -> VolumeType.GRYPHONIS
            else -> throw IOException("Not a volume")
        }
        _volumes.value.firstOrNull { File(it.path).absolutePath == dir.absolutePath }?.let { return it }
        val v = VolumeInfo(UUID.randomUUID().toString(), dir.name.ifEmpty { dir.absolutePath }, dir.absolutePath, false, type, remember, false)
        updateList(ctx) { it + v }
        return v
    }

    /** Создаёт том и сразу открывает его. Для скрытого тома [dir] не нужен. Вызывать из IO. */
    fun create(
        ctx: Context,
        name: String,
        dir: File?,
        type: VolumeType,
        cipher: VolumeCipher,
        password: CharArray,
        remember: Boolean,
        creator: String,
    ): VolumeInfo {
        val id = UUID.randomUUID().toString()
        val hidden = dir == null
        val root = dir ?: File(internalRoot(ctx), id)
        val fs: VolumeFs = when (type) {
            VolumeType.GOCRYPTFS -> GocryptFs.create(root, password, cipher == VolumeCipher.XCHACHA, creator)
            VolumeType.GRYPHONIS -> GryphFs.create(root, password)
        }
        val v = VolumeInfo(id, name.ifBlank { root.name }, root.absolutePath, hidden, type, remember || hidden, false)
        updateList(ctx) { it + v }
        open[id] = fs
        _opened.update { it + id }
        touch()
        return v
    }

    /** false — неверный пароль. Вызывать из IO: подбор ключа намеренно медленный. */
    fun unlock(ctx: Context, id: String, password: CharArray): Boolean {
        val v = info(id) ?: throw IOException("Unknown volume")
        val root = File(v.path)
        if (!root.isDirectory) throw IOException("Folder not found: ${v.path}")
        val fs: VolumeFs = when (v.type) {
            VolumeType.GOCRYPTFS -> GocryptFs.unlock(root, password)
            VolumeType.GRYPHONIS -> GryphFs.unlock(root, password)
        } ?: return false
        open.put(id, fs)?.close()
        _opened.update { it + id }
        touch()
        return true
    }

    private fun openWithMaster(id: String, master: ByteArray) {
        val v = info(id) ?: throw IOException("Unknown volume")
        val root = File(v.path)
        val fs: VolumeFs = when (v.type) {
            VolumeType.GOCRYPTFS -> GocryptFs.withMaster(root, master)
            VolumeType.GRYPHONIS -> GryphFs.withMaster(root, master)
        }
        master.fill(0)
        open.put(id, fs)?.close()
        _opened.update { it + id }
        touch()
    }

    fun lock(ctx: Context, id: String) {
        open.remove(id)?.close()
        VaultCache.clear(id)
        _opened.update { it - id }
        clearTemp(ctx, id)
        // том «без запоминания» после закрытия исчезает из списка
        if (info(id)?.remembered == false) updateList(ctx) { list -> list.filter { it.id != id } }
        touch()
    }

    fun lockAll(ctx: Context) {
        for (id in open.keys.toList()) lock(ctx, id)
        clearTemp(ctx)
    }

    /**
     * Меняет только обёртку ключа тома: сам ключ не меняется, поэтому файлы не перешифровываются,
     * а запомненный отпечаток остаётся рабочим (он хранит именно ключ тома).
     */
    fun changePassword(ctx: Context, id: String, old: CharArray, new: CharArray): Boolean {
        val v = info(id) ?: throw IOException("Unknown volume")
        val root = File(v.path)
        return when (v.type) {
            VolumeType.GOCRYPTFS -> GocryptFs.changePassword(root, old, new)
            VolumeType.GRYPHONIS -> GryphFs.changePassword(root, old, new)
        }
    }

    fun rename(ctx: Context, id: String, name: String) {
        updateList(ctx) { list -> list.map { if (it.id == id) it.copy(name = name) else it } }
    }

    /** Убирает том из списка; файлы тома остаются на месте (скрытый том так убрать нельзя — только удалить). */
    fun forget(ctx: Context, id: String) {
        lock(ctx, id)
        bio.remove(id)
        deleteBioKey(id)
        updateList(ctx) { list -> list.filter { it.id != id } }
    }

    /** Удаляет том вместе со всеми зашифрованными файлами. */
    fun destroy(ctx: Context, id: String) {
        val v = info(id)
        lock(ctx, id)
        if (v != null) File(v.path).deleteRecursively()
        bio.remove(id)
        deleteBioKey(id)
        updateList(ctx) { list -> list.filter { it.id != id } }
    }

    // ------------------------------------------------------------------ отпечаток

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun deleteBioKey(id: String) {
        try {
            keyStore().deleteEntry(BIO_PREFIX + id)
        } catch (_: Exception) {
        }
    }

    /** Шифр для включения отпечатка: ключ Keystore выдаётся только после проверки отпечатка. */
    fun bioCipherForEnable(id: String): Cipher {
        deleteBioKey(id)
        val b = KeyGenParameterSpec.Builder(BIO_PREFIX + id, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(b.build())
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, gen.generateKey()) }
    }

    /** После проверки отпечатка: запоминает ключ открытого тома, зашифрованный ключом Keystore. */
    fun saveBio(ctx: Context, id: String, authenticated: Cipher) {
        val fs = open[id] ?: throw IOException("Volume is locked")
        val master = fs.masterCopy()
        try {
            val ct = authenticated.doFinal(master)
            bio[id] = JSONObject().put("iv", VCrypto.b64Std(authenticated.iv)).put("key", VCrypto.b64Std(ct))
        } finally {
            master.fill(0)
        }
        updateList(ctx) { it }
    }

    /** null — отпечаток не включён или ключ стал недействителен (добавили новый отпечаток): тогда он выключается. */
    fun bioCipherForUnlock(ctx: Context, id: String): Cipher? {
        val b = bio[id] ?: return null
        return try {
            val k = keyStore().getKey(BIO_PREFIX + id, null) as? SecretKey ?: throw KeyPermanentlyInvalidatedException()
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, VCrypto.unb64Std(b.getString("iv"))))
            }
        } catch (e: KeyPermanentlyInvalidatedException) {
            disableBio(ctx, id)
            null
        } catch (e: Exception) {
            null
        }
    }

    fun unlockWithBio(id: String, authenticated: Cipher) {
        val b = bio[id] ?: throw IOException("Fingerprint is off")
        openWithMaster(id, authenticated.doFinal(VCrypto.unb64Std(b.getString("key"))))
    }

    fun disableBio(ctx: Context, id: String) {
        bio.remove(id)
        deleteBioKey(id)
        updateList(ctx) { it }
    }

    // ------------------------------------------------------------------ содержимое

    private fun requireFs(id: String) = open[id] ?: throw IOException("Volume is locked")

    fun openReader(id: String, path: String): VReader = requireFs(id).openReader(path)

    private fun uniqueIn(fs: VolumeFs, dir: String, name: String): String {
        if (!fs.exists(VPath.join(dir, name))) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (true) {
            val n = "$base ($i)$ext"
            if (!fs.exists(VPath.join(dir, n))) return n
            i++
        }
    }

    fun entries(id: String, dir: String): List<VEntry> = requireFs(id).list(dir)

    private fun safeName(raw: String): String =
        raw.replace('/', '_').replace('\u0000', '_').trim().take(200).ifBlank { "file" }

    /**
     * Шифрует файлы и папки в [dir] тома. Возвращает исходные файлы, которые полностью сохранены
     * (их можно удалить при перемещении). У тома без папок содержимое папок кладётся в общий список.
     */
    fun importFiles(
        id: String,
        dir: String,
        sources: List<File>,
        t: ProgressTracker,
        replace: Set<String> = emptySet(),
    ): List<File> {
        val fs = requireFs(id)
        var bytes = 0L
        var count = 0
        for (s in sources) s.walkTopDown().filter { it.isFile }.forEach {
            bytes += it.length()
            count++
        }
        t.begin(bytes, count)
        val done = ArrayList<File>()
        try {
            val taken = HashSet<String>()
            for (s in sources) {
                importOne(fs, dir, s, t, done, s.absolutePath in replace && taken.add(s.name.lowercase()))
            }
        } finally {
            touch()
        }
        return done
    }

    private fun importOne(
        fs: VolumeFs,
        dir: String,
        src: File,
        t: ProgressTracker,
        done: MutableList<File>,
        replace: Boolean,
    ) {
        t.check()
        if (src.isDirectory) {
            if (fs.supportsFolders) {
                val same = VPath.join(dir, safeName(src.name))
                val merge = replace && fs.exists(same) && fs.isDir(same)
                val sub = if (merge) same else VPath.join(dir, uniqueIn(fs, dir, safeName(src.name)))
                if (!merge) fs.mkdir(sub)
                src.listFiles()?.forEach { importOne(fs, sub, it, t, done, merge) }
            } else {
                src.listFiles()?.forEach { importOne(fs, dir, it, t, done, false) }
            }
            return
        }
        if (!src.isFile) return
        val same = VPath.join(dir, safeName(src.name))
        val overwrite = replace && fs.exists(same) && !fs.isDir(same)
        val name = if (overwrite) safeName(src.name) else uniqueIn(fs, dir, safeName(src.name))
        t.file(src.name)
        FileInputStream(src).use { fs.write(VPath.join(dir, name), it, src.lastModified(), t) }
        t.fileDone()
        done.add(src)
    }

    /** Имя и размер файла по Uri. */
    fun describe(ctx: Context, u: Uri): Pair<String, Long> {
        val cr = ctx.contentResolver
        var name: String? = null
        var size = 0L
        try {
            cr.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
        } catch (_: Exception) {
        }
        return safeName(name ?: u.lastPathSegment?.substringAfterLast('/') ?: "file") to size
    }

    fun importUris(ctx: Context, id: String, dir: String, uris: List<Uri>, t: ProgressTracker, replace: Set<String> = emptySet()) {
        val fs = requireFs(id)
        val cr = ctx.contentResolver
        val info = uris.map { u ->
            val (name, size) = describe(ctx, u)
            Triple(u, name, size)
        }
        t.begin(info.sumOf { it.third }, info.size)
        try {
            val taken = HashSet<String>()
            for ((u, raw, _) in info) {
                t.check()
                val same = VPath.join(dir, raw)
                val overwrite = u.toString() in replace && taken.add(raw.lowercase()) && fs.exists(same) && !fs.isDir(same)
                val name = if (overwrite) raw else uniqueIn(fs, dir, raw)
                t.file(name)
                (cr.openInputStream(u) ?: throw IOException("Cannot read $raw")).use {
                    fs.write(VPath.join(dir, name), it, System.currentTimeMillis(), t)
                }
                t.fileDone()
            }
        } finally {
            touch()
        }
    }

    private fun sizeOf(fs: VolumeFs, e: VEntry): Pair<Long, Int> {
        if (!e.isDir) return e.size to 1
        var b = 0L
        var c = 0
        for (x in fs.list(e.path)) {
            val (sb, sc) = sizeOf(fs, x)
            b += sb
            c += sc
        }
        return b to c
    }

    /** Расшифровывает файлы и папки в обычную папку [dest]. Сами файлы в томе остаются. */
    fun export(id: String, items: List<VEntry>, dest: File, t: ProgressTracker): List<File> {
        val fs = requireFs(id)
        var bytes = 0L
        var count = 0
        for (e in items) {
            val (b, c) = sizeOf(fs, e)
            bytes += b
            count += c
        }
        t.begin(bytes, count)
        dest.mkdirs()
        return items.map { exportOne(fs, it, dest, t) }
    }

    private fun exportOne(fs: VolumeFs, e: VEntry, dest: File, t: ProgressTracker): File {
        t.check()
        val target = FileOps.uniqueTarget(dest, e.name)
        if (e.isDir) {
            target.mkdirs()
            for (x in fs.list(e.path)) exportOne(fs, x, target, t)
            return target
        }
        t.file(e.name)
        try {
            BufferedOutputStream(FileOutputStream(target), 256 * 1024).use { fs.read(e.path, it, t) }
            if (e.modified > 0) target.setLastModified(e.modified)
        } catch (ex: Throwable) {
            target.delete()
            throw ex
        }
        t.fileDone()
        return target
    }

    /** Временная расшифрованная копия для просмотра внутри приложения. */
    fun openTemp(ctx: Context, id: String, e: VEntry, t: ProgressTracker): File {
        val fs = requireFs(id)
        t.begin(e.size, 1)
        val dir = File(File(tempDir(ctx), id), VCrypto.b64UrlRaw(VCrypto.sha256(e.path.toByteArray())).take(16))
        dir.mkdirs()
        val target = File(dir, e.name)
        if (target.isFile && target.length() == e.size && target.lastModified() >= e.modified) return target
        t.file(e.name)
        try {
            BufferedOutputStream(FileOutputStream(target), 256 * 1024).use { fs.read(e.path, it, t) }
        } catch (ex: Throwable) {
            target.delete()
            throw ex
        }
        t.fileDone()
        return target
    }

    // ------------------------------------------------------------------ удаление исходников после добавления

    private fun queryData(ctx: Context, uri: Uri): File? = try {
        ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) File(c.getString(0)) else null
        }
    } catch (e: Exception) {
        null
    }

    /** Путь к файлу по адресу из системного выбора файлов (если провайдер хранит файл на обычном накопителе). */
    private fun resolveFile(ctx: Context, uri: Uri): File? {
        if (uri.scheme == "file") return uri.path?.let { File(it) }
        if (uri.scheme != "content") return null
        return try {
            if (DocumentsContract.isDocumentUri(ctx, uri)) {
                val docId = DocumentsContract.getDocumentId(uri)
                when (uri.authority) {
                    "com.android.externalstorage.documents" -> {
                        val vol = docId.substringBefore(':')
                        val rel = docId.substringAfter(':', "")
                        val base = if (vol.equals("primary", true)) Environment.getExternalStorageDirectory() else File("/storage/$vol")
                        File(base, rel)
                    }
                    "com.android.providers.downloads.documents" ->
                        if (docId.startsWith("raw:")) File(docId.removePrefix("raw:")) else null
                    "com.android.providers.media.documents" -> {
                        val id = docId.substringAfter(':').toLongOrNull()
                        if (id == null) null else queryData(ctx, ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id))
                    }
                    else -> null
                }
            } else {
                queryData(ctx, uri)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun deleteUri(ctx: Context, uri: Uri, gone: MutableList<String>): Boolean {
        val f = resolveFile(ctx, uri)
        if (f != null && f.isFile && f.delete()) {
            gone.add(f.absolutePath)
            return true
        }
        return try {
            DocumentsContract.deleteDocument(ctx.contentResolver, uri)
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Удаляет исходники насовсем (не в корзину). [files] — уже добавленные файлы, [roots] — выбранные папки
     * (после удаления файлов пустые папки убираются), [uris] — файлы из системного выбора.
     * Возвращает (удалено, не удалось).
     */
    fun deleteOriginals(ctx: Context, files: List<File>, roots: List<File>, uris: List<Uri>): Pair<Int, Int> {
        var ok = 0
        var fail = 0
        val gone = ArrayList<String>()
        for (f in files) {
            if (f.delete() || !f.exists()) {
                ok++
                gone.add(f.absolutePath)
            } else {
                fail++
            }
        }
        for (r in roots) if (r.isDirectory) {
            r.walkBottomUp().filter { it.isDirectory && it.list()?.isEmpty() == true }.forEach { it.delete() }
        }
        for (u in uris) if (deleteUri(ctx, u, gone)) ok++ else fail++
        if (gone.isNotEmpty()) MediaScannerConnection.scanFile(ctx, gone.toTypedArray(), null, null)
        return ok to fail
    }

    /** Копирует или переносит записи тома в папку [destDir] того же тома. */
    fun paste(
        ctx: Context,
        id: String,
        items: List<VEntry>,
        destDir: String,
        cut: Boolean,
        choices: Map<String, ConflictChoice>,
        t: ProgressTracker,
    ) {
        val fs = requireFs(id)
        for (e in items) {
            if (e.isDir && (destDir == e.path || destDir.startsWith(e.path + "/"))) {
                throw IOException("Cannot copy a folder into itself: ${e.name}")
            }
        }
        var bytes = 0L
        var count = 0
        for (e in items) {
            val (b, c) = sizeOf(fs, e)
            bytes += b
            count += c
        }
        t.begin(bytes, count)
        try {
            for (e in items) {
                val choice = choices[e.path]
                if (choice == ConflictChoice.SKIP || (cut && VPath.parent(e.path) == destDir)) continue
                val same = VPath.join(destDir, e.name)
                val replace = choice == ConflictChoice.REPLACE && same != e.path && !e.path.startsWith("$same/") &&
                    fs.exists(same) && fs.isDir(same) == e.isDir
                put(fs, e, if (replace) same else VPath.join(destDir, uniqueIn(fs, destDir, e.name)), cut, t)
            }
        } finally {
            clearTemp(ctx, id)
            touch()
        }
    }

    private fun put(fs: VolumeFs, src: VEntry, wanted: String, cut: Boolean, t: ProgressTracker) {
        t.check()
        var target = wanted
        if (fs.exists(target) && fs.isDir(target) != src.isDir) {
            val dir = VPath.parent(target)
            target = VPath.join(dir, uniqueIn(fs, dir, VPath.name(target)))
        }
        if (cut && (!src.isDir || !fs.exists(target))) {
            fs.move(src.path, target)
        } else if (src.isDir) {
            if (!fs.exists(target)) fs.mkdir(target)
            fs.list(src.path).forEach { put(fs, it, VPath.join(target, it.name), cut, t) }
            if (cut) fs.removeEmptyDir(src.path)
        } else {
            t.file(src.name)
            fs.openReader(src.path).use { reader -> fs.write(target, ReaderStream(reader), src.modified, t) }
        }
    }

    /** Чтение из сейфа потоком: копия не попадает на диск в открытом виде. */
    private class ReaderStream(private val reader: VReader) : InputStream() {
        private var pos = 0L

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            val n = reader.readAt(pos, b, off, len)
            if (n > 0) pos += n
            return n
        }
    }

    fun mkdir(id: String, dir: String, name: String) {
        requireFs(id).mkdir(VPath.join(dir, name))
        touch()
    }

    fun delete(ctx: Context, id: String, paths: List<String>) {
        val fs = requireFs(id)
        try {
            for (p in paths) fs.delete(p)
        } finally {
            clearTemp(ctx, id)
            touch()
        }
    }

    fun renameEntry(ctx: Context, id: String, path: String, newName: String) {
        requireFs(id).rename(path, newName)
        clearTemp(ctx, id)
        touch()
    }
}
