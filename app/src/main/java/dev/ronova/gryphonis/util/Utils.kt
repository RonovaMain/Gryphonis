/*
 * Copyright (c) 2026 Ronova
 * Utils.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.util

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.text.format.Formatter
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.stream.StreamProvider
import dev.ronova.gryphonis.stream.StreamSource
import dev.ronova.gryphonis.stream.MediaRef
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.text.DateFormat
import java.util.Date

// ------------------------------------------------------------------ formatting

fun formatSize(context: Context, bytes: Long): String = Formatter.formatFileSize(context, bytes)

fun formatDate(millis: Long): String =
    if (millis <= 0L) "" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

fun formatClock(ms: Int): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

fun formatEta(context: Context, seconds: Long): String = when {
    seconds < 0 -> "…"
    seconds < 60 -> context.getString(R.string.eta_s, seconds)
    seconds < 3600 -> context.getString(R.string.eta_m_s, seconds / 60, seconds % 60)
    else -> context.getString(R.string.eta_h_m, seconds / 3600, (seconds % 3600) / 60)
}

// ------------------------------------------------------------------ storage

data class StorageRoot(val name: String, val dir: File, val removable: Boolean, val total: Long, val free: Long)

object StorageUtil {

    fun hasAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    fun openAllFilesSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val i = Intent(
                android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        } catch (e: Exception) {
            try {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
                // на многих телевизорах такого экрана нет вовсе — подсказываем, что делать
                android.widget.Toast.makeText(context, R.string.tv_perm_hint, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    @Suppress("DEPRECATION")
    fun internalRoot(): File = Environment.getExternalStorageDirectory()

    private fun space(dir: File): Pair<Long, Long> = try {
        val s = StatFs(dir.path)
        s.totalBytes to s.availableBytes
    } catch (e: Exception) {
        0L to 0L
    }

    fun roots(context: Context): List<StorageRoot> {
        val result = ArrayList<StorageRoot>()
        val internal = internalRoot()
        val (t, f) = space(internal)
        result.add(StorageRoot(context.getString(R.string.internal_storage), internal, false, t, f))
        val extra = LinkedHashMap<String, Pair<File, String?>>() // путь -> (папка, название от системы)
        fun add(d: File?, name: String?) {
            if (d == null || d == internal || d.absolutePath.startsWith("/storage/emulated")) return
            if (!extra.containsKey(d.absolutePath)) extra[d.absolutePath] = d to name
        }
        // SD-карты, флешки и внешние диски, о которых знает система
        try {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
            for (v in sm.storageVolumes) {
                if (v.isPrimary) continue
                if (v.state != Environment.MEDIA_MOUNTED && v.state != Environment.MEDIA_MOUNTED_READ_ONLY) continue
                val dir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    v.directory
                } else {
                    v.uuid?.let { File("/storage/$it") }?.takeIf { it.canRead() }
                }
                add(dir, v.getDescription(context))
            }
        } catch (_: Exception) {
        }
        // запасные пути: некоторые прошивки (особенно ТВ-приставки) отдают не все тома
        try {
            for (d in ContextCompat.getExternalFilesDirs(context, null)) {
                val p = d?.absolutePath ?: continue
                val idx = p.indexOf("/Android/data")
                if (idx > 0) add(File(p.substring(0, idx)).takeIf { it.canRead() }, null)
            }
            File("/storage").listFiles()?.forEach {
                if (it.name != "emulated" && it.name != "self" && it.isDirectory && it.canRead()) add(it, null)
            }
        } catch (_: Exception) {
        }
        for ((d, name) in extra.values) {
            val (tt, ff) = space(d)
            result.add(StorageRoot(name ?: context.getString(R.string.sd_card), d, true, tt, ff))
        }
        return result
    }

    /** Стандартный набор быстрого доступа (только существующие папки). */
    fun defaultQuickFolders(): List<File> {
        val root = internalRoot()
        return listOf("Download", "DCIM", "Pictures", "Music", "Movies", "Documents")
            .map { File(root, it) }
            .filter { it.isDirectory }
    }

    /** Папки быстрого доступа в порядке пользователя; [custom] == null — стандартные. Несуществующие пропускаются. */
    fun resolveQuick(custom: List<String>?): List<File> =
        if (custom == null) defaultQuickFolders() else custom.map { File(it) }.filter { it.isDirectory }
}

// ------------------------------------------------------------------ network

object NetUtil {
    fun localIps(): List<String> = try {
        val ifaces = NetworkInterface.getNetworkInterfaces()?.toList() ?: emptyList()
        val addrs = ifaces
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filter { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
        addrs.sortedByDescending { it.isSiteLocalAddress }.mapNotNull { it.hostAddress }
    } catch (e: Exception) {
        emptyList()
    }
}

// ------------------------------------------------------------------ open / share

object OpenUtil {
    private fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun mimeOf(file: File): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"

    /** Возвращает false, если подходящего приложения нет. */
    fun open(context: Context, file: File, mime: String? = null): Boolean {
        return try {
            val view = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uriFor(context, file), mime ?: mimeOf(file))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val chooser = Intent.createChooser(view, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Открывает файл из архива или с FTP в другом приложении без копирования на диск:
     * приложение получает content://-адрес, а данные идут потоком из источника.
     * APK отправляется прямо в установщик.
     */
    fun openStream(context: Context, src: StreamSource): Boolean {
        return try {
            val uri = src.toContentUri(StreamProvider.authority(context))
            val mime = StreamProvider.mimeOfName(src.name)
            val view = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val intent = if (src.extension == "apk") {
                view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            } else {
                Intent.createChooser(view, src.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun openRef(context: Context, ref: MediaRef): Boolean =
        if (ref.file != null) open(context, ref.file) else openStream(context, ref.stream!!)

    fun shareStream(context: Context, src: StreamSource): Boolean {
        return try {
            val uri = src.toContentUri(StreamProvider.authority(context))
            val intent = Intent(Intent.ACTION_SEND)
                .setType(StreamProvider.mimeOfName(src.name))
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: Exception) {
            false
        }
    }

    fun shareRef(context: Context, ref: MediaRef): Boolean =
        if (ref.file != null) share(context, listOf(ref.file)) else shareStream(context, ref.stream!!)

    fun share(context: Context, files: List<File>): Boolean {
        if (files.isEmpty()) return false
        return try {
            val uris = ArrayList<Uri>(files.map { uriFor(context, it) })
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND)
                    .setType(mimeOf(files[0]))
                    .putExtra(Intent.EXTRA_STREAM, uris[0])
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE)
                    .setType("*/*")
                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: Exception) {
            false
        }
    }

    fun openUrl(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }
}

/** Очередь файлов для плеера/просмотрщика: порядок как в списке проводника; выбранный файл всегда внутри. */
fun queueFiles(start: String, queue: List<String>): List<File> {
    val list = queue.map { File(it) }
    return when {
        list.isEmpty() -> listOf(File(start))
        list.any { it.path == start } -> list
        else -> listOf(File(start)) + list
    }
}

/** Находит настоящий файл по адресу из другого приложения (file:, документы памяти и «Загрузок», MediaStore). */
object UriPaths {
    fun resolve(context: Context, uri: Uri): File? {
        try {
            if (uri.scheme == "file") return uri.path?.let { File(it) }
            if (uri.scheme != "content") return null
            if (android.provider.DocumentsContract.isDocumentUri(context, uri)) {
                val id = android.provider.DocumentsContract.getDocumentId(uri)
                when (uri.authority) {
                    "com.android.externalstorage.documents" -> {
                        val volume = id.substringBefore(':')
                        val rel = id.substringAfter(':', "")
                        val root = if (volume.equals("primary", ignoreCase = true)) StorageUtil.internalRoot() else File("/storage/$volume")
                        return File(root, rel).takeIf { it.exists() }
                    }
                    "com.android.providers.downloads.documents" -> {
                        if (id.startsWith("raw:")) return File(id.removePrefix("raw:")).takeIf { it.exists() }
                    }
                }
            }
            context.contentResolver.query(uri, arrayOf("_data"), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val p = c.getString(0)
                    if (!p.isNullOrBlank()) return File(p).takeIf { it.exists() }
                }
            }
        } catch (_: Exception) {
        }
        return null
    }
}
