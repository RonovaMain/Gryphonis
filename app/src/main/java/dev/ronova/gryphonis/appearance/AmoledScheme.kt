/*
 * Copyright (c) 2026 Ronova
 * AmoledScheme.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.appearance

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Чёрный фон с сохранением оттенка схемы: панели остаются чуть светлее фона. */
fun ColorScheme.toAmoled(): ColorScheme {
    fun dim(c: Color, k: Float) = lerp(Color.Black, c, k)
    return copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceBright = dim(surfaceBright, 0.55f),
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = dim(surfaceContainerLow, 0.45f),
        surfaceContainer = dim(surfaceContainer, 0.55f),
        surfaceContainerHigh = dim(surfaceContainerHigh, 0.65f),
        surfaceContainerHighest = dim(surfaceContainerHighest, 0.75f),
        surfaceVariant = dim(surfaceVariant, 0.70f),
    )
}
