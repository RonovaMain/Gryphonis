/*
 * Copyright (c) 2027 Ronova
 * ElevatedFsService.kt is part of Gryphonis.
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

import android.os.ParcelFileDescriptor
import java.io.File
import java.nio.file.Files
import kotlin.system.exitProcess

/** Runs in a Shizuku process with shell (or root) rights. */
class ElevatedFsService : IElevatedFs.Stub() {
    // "d|size|mtime|name"; a symlink is never reported as a folder
    private fun row(f: File): String {
        val dir = f.isDirectory && !Files.isSymbolicLink(f.toPath())
        return "${if (dir) 1 else 0}|${if (dir) 0L else f.length()}|${f.lastModified()}|${f.name}"
    }
    override fun list(path: String): Array<String>? = File(path).listFiles()?.map(::row)?.toTypedArray()
    override fun stat(path: String): String? = File(path).takeIf { it.exists() }?.let(::row)
    override fun open(path: String, write: Boolean): ParcelFileDescriptor = ParcelFileDescriptor.open(
        File(path),
        if (write) ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
        else ParcelFileDescriptor.MODE_READ_ONLY,
    )
    override fun mkdirs(path: String) = File(path).let { it.isDirectory || it.mkdirs() }
    override fun delete(path: String) = File(path).delete()
    override fun rename(from: String, to: String) = File(from).renameTo(File(to))
    override fun destroy() { exitProcess(0) }
}
