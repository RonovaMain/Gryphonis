/*
 * Copyright (c) 2026 Ronova
 * ExifInfo.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.data

import android.graphics.BitmapFactory
import android.media.ExifInterface
import dev.ronova.gryphonis.stream.MediaRef
import java.io.File
import java.util.Locale

/** Данные съёмки из EXIF (то, что удалось прочитать). */
data class ExifData(
    val camera: String? = null,
    val taken: String? = null,
    val resolution: String? = null,
    val exposure: String? = null,
    val aperture: String? = null,
    val iso: String? = null,
    val focal: String? = null,
    val lens: String? = null,
    val software: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
) {
    val isEmpty: Boolean
        get() = camera == null && taken == null && resolution == null && exposure == null && aperture == null &&
            iso == null && focal == null && lens == null && software == null && lat == null
}

object ExifInfo {

    private fun clean(s: String?): String? = s?.trim()?.trim('\u0000')?.takeIf { it.isNotEmpty() }

    fun read(file: File): ExifData? = try {
        parse(ExifInterface(file.absolutePath)) { o -> BitmapFactory.decodeFile(file.absolutePath, o) }
    } catch (ex: Exception) {
        null
    }

    /** Для фото с телефона, из архива или с FTP: читается потоком, ничего не копируется. */
    fun read(ref: MediaRef): ExifData? {
        ref.file?.let { return read(it) }
        return try {
            ref.open().use { input ->
                parse(ExifInterface(input)) { o -> ref.open().use { s -> BitmapFactory.decodeStream(s, null, o) } }
            }
        } catch (ex: Exception) {
            null
        }
    }

    private fun parse(e: ExifInterface, decodeBounds: (BitmapFactory.Options) -> Unit): ExifData? {
        return try {

            val make = clean(e.getAttribute(ExifInterface.TAG_MAKE))
            val model = clean(e.getAttribute(ExifInterface.TAG_MODEL))
            val camera = when {
                model == null -> make
                make != null && !model.startsWith(make, ignoreCase = true) -> "$make $model"
                else -> model
            }

            val taken = clean(e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: e.getAttribute(ExifInterface.TAG_DATETIME))
                ?.let { d -> if (d.length >= 10 && d[4] == ':' && d[7] == ':') d.substring(0, 4) + "-" + d.substring(5, 7) + "-" + d.substring(8) else d }

            var w = e.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
            var h = e.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
            if (w <= 0 || h <= 0) {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                decodeBounds(o)
                w = o.outWidth
                h = o.outHeight
            }
            val resolution = if (w > 0 && h > 0) "$w × $h" else null

            val exposure = e.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0).let { v ->
                when {
                    v <= 0.0 -> null
                    v < 1.0 -> "1/" + Math.round(1.0 / v) + " s"
                    else -> String.format(Locale.US, "%.1f s", v)
                }
            }
            val aperture = e.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0).let { v ->
                if (v > 0.0) "f/" + String.format(Locale.US, "%.1f", v) else null
            }
            val iso = clean(e.getAttribute("PhotographicSensitivity") ?: e.getAttribute("ISOSpeedRatings"))
            val focal = e.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0).let { v ->
                if (v > 0.0) String.format(Locale.US, "%.1f mm", v).replace(".0 mm", " mm") else null
            }
            val lens = clean(e.getAttribute("LensModel"))
            val software = clean(e.getAttribute(ExifInterface.TAG_SOFTWARE))

            val ll = FloatArray(2)
            val hasGps = e.getLatLong(ll)

            ExifData(
                camera = camera,
                taken = taken,
                resolution = resolution,
                exposure = exposure,
                aperture = aperture,
                iso = iso,
                focal = focal,
                lens = lens,
                software = software,
                lat = if (hasGps) ll[0].toDouble() else null,
                lon = if (hasGps) ll[1].toDouble() else null,
            )
        } catch (ex: Exception) {
            null
        }
    }
}
