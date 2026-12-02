package dev.ronova.gryphonis.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import dev.ronova.gryphonis.MainActivity
import java.io.File

/** Ярлык папки на рабочем столе: по нажатию Gryphonis открывается сразу в этой папке. */
object FolderShortcut {

    /** false — лаунчер не умеет закреплять ярлыки. Подтверждение показывает сама система. */
    fun pin(ctx: Context, dir: File): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(ctx)) return false
        val intent = Intent(ctx, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .putExtra(MainActivity.EXTRA_OPEN_DIR, dir.absolutePath)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val label = dir.name.ifEmpty { "/" }
        val info = ShortcutInfoCompat.Builder(ctx, "dir:" + dir.absolutePath)
            .setShortLabel(label.take(24))
            .setLongLabel(dir.absolutePath)
            .setIcon(IconCompat.createWithBitmap(folderBitmap()))
            .setIntent(intent)
            .build()
        return ShortcutManagerCompat.requestPinShortcut(ctx, info, null)
    }

    private fun folderBitmap(): Bitmap {
        val size = 192
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF5C6BC0.toInt() }
        c.drawCircle(size / 2f, size / 2f, size / 2f, bg)
        val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
        c.drawRoundRect(RectF(50f, 58f, 104f, 86f), 8f, 8f, fg)
        c.drawRoundRect(RectF(42f, 74f, 150f, 136f), 12f, 12f, fg)
        return bmp
    }
}
