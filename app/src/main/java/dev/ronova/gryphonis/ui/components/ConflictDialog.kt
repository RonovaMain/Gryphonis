/*
 * Copyright (c) 2026 Ronova
 * ConflictDialog.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.ConflictChoice
import dev.ronova.gryphonis.data.Conflicts
import dev.ronova.gryphonis.data.Side
import dev.ronova.gryphonis.util.formatDate
import dev.ronova.gryphonis.util.formatSize

@Composable
fun ConflictDialog() {
    val r = Conflicts.pending ?: return
    val ctx = LocalContext.current
    val item = r.items[r.choices.size]
    val left = r.items.size - r.choices.size
    var all by remember { mutableStateOf(false) }

    fun info(s: Side) = listOfNotNull(
        if (s.folder) null else formatSize(ctx, s.size),
        formatDate(s.date).ifEmpty { null },
    ).joinToString(" · ")

    AlertDialog(
        onDismissRequest = { Conflicts.cancel() },
        title = { Text(stringResource(R.string.conflict_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.name, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.conflict_existing, info(item.old)))
                Text(stringResource(R.string.conflict_new, info(item.new)))
                if (left > 1) {
                    Row(Modifier.fillMaxWidth().clickable { all = !all }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = all, onCheckedChange = null)
                        Text("  " + stringResource(R.string.conflict_all, left))
                    }
                }
                Button(onClick = { Conflicts.resolve(ConflictChoice.KEEP, all) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.conflict_keep))
                }
                if (item.canReplace) {
                    FilledTonalButton(onClick = { Conflicts.resolve(ConflictChoice.REPLACE, all) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (item.old.folder) R.string.conflict_merge else R.string.conflict_replace))
                    }
                }
                FilledTonalButton(onClick = { Conflicts.resolve(ConflictChoice.SKIP, all) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.conflict_skip))
                }
            }
        },
        confirmButton = { TextButton(onClick = { Conflicts.cancel() }) { Text(stringResource(R.string.cancel)) } },
    )
}
