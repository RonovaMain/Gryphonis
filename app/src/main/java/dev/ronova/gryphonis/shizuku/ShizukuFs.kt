/*
 * Copyright (c) 2027 Ronova
 * ShizukuFs.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import dev.ronova.gryphonis.data.ConflictChoice
import dev.ronova.gryphonis.data.FileItem
import dev.ronova.gryphonis.data.FileKind
import dev.ronova.gryphonis.data.ProgressTracker
import dev.ronova.gryphonis.data.kindOf
import rikka.shizuku.Shizuku
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Access to Android/data and Android/obb through Shizuku. Calls other than [restricted] and [request] block. */
object ShizukuFs {
    private val RESTRICTED = Regex("^/storage/(emulated/\\d+|[^/]+)/Android/(data|obb)(/.*)?$")
    @Volatile private var fs: IElevatedFs? = null

    fun restricted(f: File) = Build.VERSION.SDK_INT >= 30 && RESTRICTED.matches(f.absolutePath)

    fun granted() = try {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Exception) { false }

    /** Shows the Shizuku permission dialog if Shizuku is running but access was not given yet. */
    fun request(onGranted: () -> Unit) {
        try {
            if (!Shizuku.pingBinder() || granted() || Shizuku.isPreV11()) return
            Shizuku.addRequestPermissionResultListener(object : Shizuku.OnRequestPermissionResultListener {
                override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                    Shizuku.removeRequestPermissionResultListener(this)
                    if (grantResult == PackageManager.PERMISSION_GRANTED) onGranted()
                }
            })
            Shizuku.requestPermission(41)
        } catch (_: Exception) {
        }
    }

    @Synchronized
    private fun service(): IElevatedFs {
        fs?.takeIf { it.asBinder().pingBinder() }?.let { return it }
        if (!granted()) throw IOException("Shizuku is not available")
        val latch = CountDownLatch(1)
        val args = Shizuku.UserServiceArgs(ComponentName("dev.ronova.gryphonis", ElevatedFsService::class.java.name))
            .daemon(false).processNameSuffix("fs").version(1)
        Shizuku.bindUserService(args, object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                fs = IElevatedFs.Stub.asInterface(binder)
                latch.countDown()
            }
            override fun onServiceDisconnected(name: ComponentName?) { fs = null }
        })
        latch.await(8, TimeUnit.SECONDS)
        return fs ?: throw IOException("Shizuku service did not start")
    }

    private class Node(val file: File, val dir: Boolean, val size: Long, val time: Long)

    private fun node(parent: File, row: String): Node {
        val p = row.split('|', limit = 4)
        return Node(File(parent, p[3]), p[0] == "1", p[1].toLong(), p[2].toLong())
    }
    private fun stat(f: File) = service().stat(f.path)?.let { node(f.parentFile!!, it) }
    private fun children(d: File) = service().list(d.path)?.map { node(d, it) }

    fun list(dir: File): List<FileItem>? = try {
        children(dir)?.map {
            val name = it.file.name
            val ext = if (it.dir) "" else it.file.extension.lowercase()
            FileItem(it.file, name, it.dir, it.size, it.time, ext, kindOf(it.dir, ext), name.startsWith("."))
        }
    } catch (e: Exception) { null }

    /** A read-only copy in the app cache, so that the built-in viewers can open the file. */
    fun cacheCopy(context: Context, src: File): File {
        val dir = File(context.cacheDir, "shizuku").apply { deleteRecursively(); mkdirs() }
        val out = File(dir, src.name)
        ParcelFileDescriptor.AutoCloseInputStream(service().open(src.path, false))
            .use { i -> out.outputStream().use { i.copyTo(it) } }
        return out
    }

    fun rename(src: File, dst: File): Boolean = try {
        (stat(dst) == null || src.name.equals(dst.name, true)) && service().rename(src.path, dst.path)
    } catch (e: Exception) { false }

    fun copy(sources: List<File>, dest: File, t: ProgressTracker, move: Boolean, choices: Map<String, ConflictChoice>) {
        val nodes = sources.map { stat(it) ?: throw IOException("Cannot read: ${it.name}") }
        nodes.forEach {
            if (it.dir && (dest.path + "/").startsWith(it.file.path + "/")) throw IOException("Cannot copy a folder into itself")
        }
        val all = ArrayList<Node>()
        fun scan(n: Node) { all.add(n); if (n.dir) children(n.file)?.forEach(::scan) }
        nodes.forEach(::scan)
        t.begin(all.sumOf { it.size }, all.count { !it.dir })
        for (n in nodes) {
            val choice = choices[n.file.absolutePath] ?: ConflictChoice.KEEP
            if (choice == ConflictChoice.SKIP || (move && n.file.parentFile == dest)) continue
            var target = File(dest, n.file.name)
            var i = 1
            while (choice == ConflictChoice.KEEP && stat(target) != null) {
                val ext = if (n.dir || n.file.extension.isEmpty()) "" else "." + n.file.extension
                target = File(dest, "${n.file.name.removeSuffix(ext)} (${i++})$ext")
            }
            copyNode(n, target, t)
            if (move) deleteNode(n, null)
        }
    }

    // writes into a temporary file first, so an old file is replaced only by a complete new one
    private fun copyNode(n: Node, dst: File, t: ProgressTracker) {
        t.check()
        if (n.dir) {
            if (!service().mkdirs(dst.path)) throw IOException("Cannot create folder: ${dst.name}")
            (children(n.file) ?: throw IOException("Cannot read folder: ${n.file.name}"))
                .forEach { copyNode(it, File(dst, it.file.name), t) }
            return
        }
        t.file(n.file.name)
        val tmp = File(dst.parentFile, ".gryph-tmp-${System.nanoTime()}")
        try {
            ParcelFileDescriptor.AutoCloseInputStream(service().open(n.file.path, false)).use { input ->
                ParcelFileDescriptor.AutoCloseOutputStream(service().open(tmp.path, true)).use { output ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        t.check()
                        val len = input.read(buf)
                        if (len < 0) break
                        output.write(buf, 0, len)
                        t.add(len.toLong())
                    }
                }
            }
            if (!service().rename(tmp.path, dst.path)) throw IOException("Cannot write: ${dst.name}")
        } finally {
            service().delete(tmp.path)
        }
        t.fileDone()
    }

    fun delete(files: List<File>, t: ProgressTracker) {
        t.begin(files.size.toLong(), files.size)
        for (f in files) {
            stat(f)?.let { deleteNode(it, t) }
            t.add(1)
            t.fileDone()
        }
    }

    private fun deleteNode(n: Node, t: ProgressTracker?) {
        t?.check()
        if (n.dir) children(n.file)?.forEach { deleteNode(it, t) }
        t?.file(n.file.name)
        if (!service().delete(n.file.path)) throw IOException("Cannot delete: ${n.file.name}")
    }
}
