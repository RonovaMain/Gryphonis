package dev.ronova.gryphonis.vault

import dev.ronova.gryphonis.data.ProgressTracker
import java.io.InputStream
import java.io.OutputStream

/** Элемент тома. [path] — открытый путь внутри тома: «/», «/Фото/1.jpg». */
data class VEntry(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
    val modified: Long,
)

/** Открытый (расшифрованный) том. Все пути — внутри тома, от «/». */
interface VolumeFs {
    /** Можно ли создавать вложенные папки. */
    val supportsFolders: Boolean

    /** Копия главного ключа тома (для входа по отпечатку). */
    fun masterCopy(): ByteArray

    fun list(dir: String): List<VEntry>
    fun exists(path: String): Boolean
    fun isDir(path: String): Boolean
    fun mkdir(path: String)
    fun delete(path: String)

    /** Переименование внутри той же папки; возвращает новый путь. */
    fun rename(path: String, newName: String): String

    /** Создаёт или перезаписывает файл. */
    fun write(path: String, input: InputStream, modified: Long, t: ProgressTracker)
    fun read(path: String, out: OutputStream, t: ProgressTracker)

    /** Потоковое чтение с любого места (просмотр без расшифровки на диск). */
    fun openReader(path: String): VReader

    fun close()
}

object VPath {
    fun normalize(p: String): String {
        val parts = p.split('/').filter { it.isNotEmpty() && it != "." }
        return "/" + parts.joinToString("/")
    }

    fun join(dir: String, name: String): String = normalize("$dir/$name")
    fun parent(p: String): String = normalize(p).substringBeforeLast('/', "").ifEmpty { "/" }
    fun name(p: String): String = normalize(p).substringAfterLast('/')
    fun segments(p: String): List<String> = normalize(p).split('/').filter { it.isNotEmpty() }

    /** Имя без запрещённых символов и «..». */
    fun validName(n: String): Boolean =
        n.isNotBlank() && n != "." && n != ".." && !n.contains('/') && !n.contains('\u0000') && n.length <= 255
}
