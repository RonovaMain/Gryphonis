/*
 * Copyright (c) 2026 Ronova
 * LookSettings.kt is part of Gryphonis.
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

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.AppPalette
import kotlinx.coroutines.launch

// Строки в блоке «Оформление»: AMOLED-тема и смена иконки

@Composable
fun LookSettings(palette: AppPalette) {
    val st by rememberLook()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf(AppIcons.current(ctx)) }
    var showIcons by remember { mutableStateOf(false) }
    val shown = if (st.iconFollows) AppIcons.forPalette(palette) else picked

    SwitchLine(
        Icons.Rounded.DarkMode,
        stringResource(R.string.look_amoled),
        stringResource(R.string.look_amoled_sub),
        st.amoled,
    ) { scope.launch { LookStore.setAmoled(ctx, it) } }
    ClickLine(Icons.Rounded.Apps, stringResource(R.string.look_icon), stringResource(shown.labelRes)) { showIcons = true }
    SwitchLine(
        Icons.Rounded.AutoAwesome,
        stringResource(R.string.look_icon_follow),
        stringResource(R.string.look_icon_follow_sub),
        st.iconFollows,
    ) { on ->
        scope.launch { LookStore.setIconFollows(ctx, on) }
        if (on) picked = AppIcons.forPalette(palette)
    }

    if (showIcons) {
        AlertDialog(
            onDismissRequest = { showIcons = false },
            title = { Text(stringResource(R.string.look_icon)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    for (icon in AppIcon.values()) {
                        val choose: () -> Unit = {
                            // ручной выбор отключает автоматическую смену по теме
                            scope.launch { LookStore.setIconFollows(ctx, false) }
                            AppIcons.apply(ctx, icon)
                            picked = icon
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { choose() }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Swatch(icon, Modifier.size(46.dp))
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(icon.labelRes), style = MaterialTheme.typography.bodyLarge)
                                if (icon == AppIcons.default) {
                                    Text(
                                        stringResource(R.string.look_icon_default),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            RadioButton(selected = shown == icon, onClick = { choose() })
                        }
                    }
                    Text(
                        stringResource(R.string.look_icon_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp, start = 4.dp),
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showIcons = false }) { Text(stringResource(R.string.ok)) } },
        )
    }
}

@Composable
private fun Swatch(icon: AppIcon, modifier: Modifier = Modifier) {
    val brush = Brush.linearGradient(icon.swatch)
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(brush), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Folder, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
    }
}

// ---- строки настроек в стиле SettingsScreen (там они private) ----

@Composable
private fun ClickLine(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SwitchLine(icon: ImageVector, title: String, subtitle: String?, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChecked(!checked) }.padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}
