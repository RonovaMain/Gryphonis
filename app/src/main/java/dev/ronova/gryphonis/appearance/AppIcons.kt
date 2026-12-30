/*
 * Copyright (c) 2026 Ronova
 * AppIcons.kt is part of Gryphonis.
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

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.AppPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Каждый вариант — <activity-alias> в манифесте. GRYPHONIS — обычная иконка приложения (включена по умолчанию). */
enum class AppIcon(val alias: String, val labelRes: Int, val swatch: List<Color>) {
    GRYPHONIS("IconBase", R.string.palette_gryphonis, listOf(Color(0xFFFF8FC7), Color(0xFFCFA9F5), Color(0xFF7FCBFF))),
    GRAPHITE("IconGraphite", R.string.palette_graphite, listOf(Color(0xFF7A7A7A), Color(0xFF363636))),
    CORAL("IconCoral", R.string.icon_coral, listOf(Color(0xFFF4A08A), Color(0xFFD2603F))),
    OCEAN("IconOcean", R.string.palette_ocean, listOf(Color(0xFF78BBF4), Color(0xFF1B6FB5))),
    FOREST("IconForest", R.string.palette_forest, listOf(Color(0xFF78D093), Color(0xFF2B7A4C))),
    VIOLET("IconViolet", R.string.palette_violet, listOf(Color(0xFFBBA3F5), Color(0xFF6A48C2))),
    ROSE("IconRose", R.string.palette_rose, listOf(Color(0xFFF797B9), Color(0xFFBE3F72))),
    AMBER("IconAmber", R.string.palette_amber, listOf(Color(0xFFF0B13A), Color(0xFFB36B00))),
}

object AppIcons {
    private const val NS = "dev.ronova.gryphonis"
    val default = AppIcon.GRYPHONIS

    private fun cn(ctx: Context, i: AppIcon) = ComponentName(ctx.packageName, "$NS.${i.alias}")

    private fun on(ctx: Context, i: AppIcon): Boolean =
        when (ctx.packageManager.getComponentEnabledSetting(cn(ctx, i))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> i == default // как в манифесте
        }

    fun current(ctx: Context): AppIcon = AppIcon.values().firstOrNull { on(ctx, it) } ?: default

    /** Сначала включаем новую, потом выключаем остальные: ярлык в лаунчере не пропадает. */
    fun apply(ctx: Context, target: AppIcon) {
        if (current(ctx) == target) return
        val pm = ctx.packageManager
        pm.setComponentEnabledSetting(cn(ctx, target), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        for (o in AppIcon.values()) {
            if (o == target) continue
            pm.setComponentEnabledSetting(cn(ctx, o), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }

    fun forPalette(p: AppPalette): AppIcon = when (p) {
        AppPalette.DEFAULT -> AppIcon.CORAL
        AppPalette.GRYPHONIS -> AppIcon.GRYPHONIS
        AppPalette.OCEAN -> AppIcon.OCEAN
        AppPalette.FOREST -> AppIcon.FOREST
        AppPalette.VIOLET -> AppIcon.VIOLET
        AppPalette.ROSE -> AppIcon.ROSE
        AppPalette.AMBER -> AppIcon.AMBER
        AppPalette.GRAPHITE -> AppIcon.GRAPHITE
    }
}

/** Если включено «Иконка по теме» — подгоняем иконку под выбранную цветовую схему. */
@Composable
fun AppIconSync(ctx: Context, palette: AppPalette, look: Look) {
    LaunchedEffect(palette, look.ready, look.iconFollows) {
        if (look.ready && look.iconFollows) {
            withContext(Dispatchers.IO) { AppIcons.apply(ctx, AppIcons.forPalette(palette)) }
        }
    }
}
