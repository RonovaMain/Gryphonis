/*
 * Copyright (c) 2026 Ronova
 * PlayerDialogs.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.media.LevelMode
import dev.ronova.gryphonis.media.Leveling
import dev.ronova.gryphonis.media.SleepTimer

private val SLEEP_MINUTES = listOf(5, 10, 15, 30, 45, 60, 90)

/** Таймер сна: выбор времени или «после этого трека»; при запущенном таймере есть пункт «Выключить». */
@Composable
fun SleepTimerDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sleep_timer)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (SleepTimer.active) {
                    TextRow(stringResource(R.string.sleep_timer_off), MaterialTheme.colorScheme.error) {
                        SleepTimer.cancel()
                        onDismiss()
                    }
                }
                for (m in SLEEP_MINUTES) {
                    TextRow(stringResource(R.string.sleep_timer_minutes, m)) {
                        SleepTimer.startMinutes(m)
                        onDismiss()
                    }
                }
                TextRow(stringResource(R.string.sleep_timer_end_of_track)) {
                    SleepTimer.startAfterTrack()
                    onDismiss()
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Выравнивание громкости: выключено, по каждому треку или по всему плейлисту. */
@Composable
fun LevelingDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.volume_leveling)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.leveling_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                for (mode in LevelMode.entries) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                Leveling.set(mode)
                                onDismiss()
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = Leveling.mode == mode, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(levelModeLabel(mode))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

@Composable
fun levelModeLabel(mode: LevelMode): String = stringResource(
    when (mode) {
        LevelMode.OFF -> R.string.leveling_off
        LevelMode.TRACK -> R.string.leveling_track
        LevelMode.PLAYLIST -> R.string.leveling_playlist
    }
)

@Composable
private fun TextRow(
    text: String,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Text(
        text,
        color = color,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
    )
}
