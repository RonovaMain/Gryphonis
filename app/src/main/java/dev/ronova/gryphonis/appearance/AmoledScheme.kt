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
