/*
 * Copyright (c) 2026 Ronova
 * Dialogs.kt is part of Gryphonis.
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

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.FileItem
import dev.ronova.gryphonis.data.Checksums
import dev.ronova.gryphonis.data.ExifData
import dev.ronova.gryphonis.data.ExifInfo
import dev.ronova.gryphonis.data.FileKind
import dev.ronova.gryphonis.data.FileOps
import dev.ronova.gryphonis.data.SortBy
import dev.ronova.gryphonis.data.TransferManager
import dev.ronova.gryphonis.data.TransferState
import dev.ronova.gryphonis.data.toFileItem
import dev.ronova.gryphonis.util.StorageUtil
import dev.ronova.gryphonis.stream.MediaRef
import dev.ronova.gryphonis.util.formatDate
import dev.ronova.gryphonis.util.formatEta
import dev.ronova.gryphonis.util.formatSize
import dev.ronova.gryphonis.util.OpenUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// ---------------------------------------------------------------------- progress

@Composable
fun TransferDialog(state: TransferState, onHide: () -> Unit = {}) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = {},
        title = { Text(state.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.error != null) {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                } else {
                    Text(
                        if (state.current.isEmpty()) "…" else state.current,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.total > 0) {
                        LinearProgressIndicator(progress = { state.fraction }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    val amount = if (state.bytesMode) {
                        formatSize(ctx, state.done) + " / " + formatSize(ctx, state.total)
                    } else {
                        "${state.done} / ${state.total}"
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Text(amount, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.weight(1f))
                        if (state.total > 0) {
                            Text("${(state.fraction * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Text(
                        stringResource(R.string.eta_left, formatEta(ctx, state.etaSeconds)),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (state.bytesMode && state.speed > 0) {
                        Text(
                            stringResource(R.string.speed_fmt, formatSize(ctx, state.speed)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.filesTotal > 1) {
                        Text(
                            stringResource(R.string.files_fmt, state.filesDone, state.filesTotal),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (state.error != null) {
                TextButton(onClick = { TransferManager.dismissError() }) { Text(stringResource(R.string.ok)) }
            } else {
                TextButton(onClick = onHide) { Text(stringResource(R.string.transfer_hide)) }
            }
        },
        dismissButton = {
            if (state.error == null) {
                TextButton(onClick = { TransferManager.cancel() }) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

// ---------------------------------------------------------------------- simple dialogs

@Composable
fun CreateDialog(onDismiss: () -> Unit, onCreate: (name: String, isFolder: Boolean) -> Unit) {
    var name by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.create_new)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = folder, onClick = { folder = true }, label = { Text(stringResource(R.string.folder)) })
                    FilterChip(selected = !folder, onClick = { folder = false }, label = { Text(stringResource(R.string.file)) })
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name.trim(), folder) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.create))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun TextInputDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                label = { Text(stringResource(R.string.name)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value.trim()) }, enabled = value.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Удаление: по умолчанию — в корзину. Галочка «Удалить насовсем?» действует только на это одно
 * удаление: при следующем вызове диалог создаётся заново и галочка снова снята.
 */
@Composable
fun DeleteDialog(
    files: List<File>,
    retentionDays: Int,
    onDismiss: () -> Unit,
    onConfirm: (permanent: Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    var permanent by remember { mutableStateOf(false) }
    val targets = remember(files) { FileOps.dropNested(files) }
    val stats by produceState<FileOps.DeepStats?>(null, targets) {
        value = withContext(Dispatchers.IO) { FileOps.deepStats(targets) }
    }
    val single = targets.singleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (permanent) R.string.delete_perm_title else R.string.delete_trash_title))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val message = if (single != null) {
                    stringResource(
                        if (permanent) R.string.delete_perm_message_one else R.string.delete_trash_message_one,
                        single.name,
                    )
                } else {
                    stringResource(
                        if (permanent) R.string.delete_perm_message_many else R.string.delete_trash_message_many,
                        targets.size,
                    )
                }
                Text(message)
                val s = stats
                Text(
                    if (s == null) "…" else stringResource(R.string.delete_stats, s.folders, s.files, formatSize(ctx, s.bytes)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!permanent) {
                    Text(
                        stringResource(R.string.trash_kept_days, retentionDays),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { permanent = !permanent },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = permanent, onCheckedChange = { permanent = it })
                    Text(stringResource(R.string.delete_permanently_check))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(permanent) }) {
                Text(
                    stringResource(R.string.ok),
                    color = if (permanent) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun PermissionDialog(onDismiss: () -> Unit, onGrant: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perm_title)) },
        text = { Text(stringResource(R.string.perm_message)) },
        confirmButton = {
            TextButton(onClick = {
                onGrant()
                onDismiss()
            }) { Text(stringResource(R.string.perm_grant)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun SortDialog(
    sortBy: SortBy,
    ascending: Boolean,
    foldersFirst: Boolean,
    onSortBy: (SortBy) -> Unit,
    onAscending: (Boolean) -> Unit,
    onFoldersFirst: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = listOf(
        SortBy.NAME to R.string.sort_name,
        SortBy.DATE to R.string.sort_date,
        SortBy.TYPE to R.string.sort_type,
        SortBy.SIZE to R.string.sort_size,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sort_title)) },
        text = {
            Column {
                for ((opt, label) in options) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSortBy(opt) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = sortBy == opt, onClick = { onSortBy(opt) })
                        Text(stringResource(label))
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SwitchLine(stringResource(R.string.sort_ascending), ascending, onAscending)
                SwitchLine(stringResource(R.string.sort_folders_first), foldersFirst, onFoldersFirst)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

@Composable
private fun SwitchLine(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

@Composable
fun ZipChoiceDialog(
    item: FileItem,
    onDismiss: () -> Unit,
    onBrowse: () -> Unit,
    onExtractFolder: () -> Unit,
    onExtractHere: () -> Unit,
    onOpenWith: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                TextButton(onClick = onBrowse) { Text(stringResource(R.string.archive_browse)) }
                TextButton(onClick = onExtractFolder) { Text(stringResource(R.string.extract_folder)) }
                TextButton(onClick = onExtractHere) { Text(stringResource(R.string.extract_here)) }
                TextButton(onClick = onOpenWith) { Text(stringResource(R.string.open_with)) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun HashDialog(name: String, sums: Checksums, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var other by remember { mutableStateOf("") }
    val cleaned = other.filter { it.isLetterOrDigit() }.lowercase()
    val matched: Boolean? = when {
        cleaned.isEmpty() -> null
        cleaned == sums.md5 || cleaned == sums.sha1 || cleaned == sums.sha256 -> true
        else -> false
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.menu_checksums)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                for ((label, value) in listOf("MD5" to sums.md5, "SHA-1" to sums.sha1, "SHA-256" to sums.sha256)) {
                    Column(Modifier.clickable { clipboard.setText(AnnotatedString(value)) }) {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(value, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(
                    stringResource(R.string.hash_tap_copy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = other,
                    onValueChange = { other = it },
                    label = { Text(stringResource(R.string.hash_compare)) },
                    singleLine = true,
                    isError = matched == false,
                    supportingText = {
                        if (matched != null) {
                            Text(stringResource(if (matched) R.string.hash_match else R.string.hash_no_match))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

@Composable
fun PropertiesDialog(item: FileItem, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val stats by produceState<FileOps.Stats?>(null, item.path) {
        value = withContext(Dispatchers.IO) { FileOps.scan(item.file) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PropLine(stringResource(R.string.prop_path), item.file.parent ?: "/")
                PropLine(
                    stringResource(R.string.prop_type),
                    if (item.isDirectory) stringResource(R.string.folder) else OpenUtil.mimeOf(item.file),
                )
                val s = stats
                PropLine(
                    stringResource(R.string.prop_size),
                    if (s == null) "…" else formatSize(ctx, s.bytes),
                )
                if (item.isDirectory) {
                    PropLine(stringResource(R.string.prop_files), if (s == null) "…" else s.files.toString())
                }
                PropLine(stringResource(R.string.prop_modified), formatDate(item.modified))
                PropLine(
                    stringResource(R.string.prop_access),
                    (if (item.file.canRead()) "R" else "-") + (if (item.file.canWrite()) "W" else "-"),
                )
                if (item.kind == FileKind.IMAGE) {
                    val exif by produceState<ExifData?>(null, item.path) {
                        value = withContext(Dispatchers.IO) { ExifInfo.read(item.file) }
                    }
                    val x = exif
                    if (x != null && !x.isEmpty) {
                        HorizontalDivider(Modifier.padding(vertical = 2.dp))
                        ExifLines(x)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
        dismissButton = {
            TextButton(onClick = { clipboard.setText(AnnotatedString(item.file.absolutePath)) }) {
                Text(stringResource(R.string.prop_copy_path))
            }
        },
    )
}

/** Строки с данными съёмки; общие для свойств файла и для окна «i» в просмотрщике фото. */
@Composable
private fun ExifLines(x: ExifData) {
    val ctx = LocalContext.current
    x.camera?.let { PropLine(stringResource(R.string.exif_camera), it) }
    x.lens?.let { PropLine(stringResource(R.string.exif_lens), it) }
    x.taken?.let { PropLine(stringResource(R.string.exif_taken), it) }
    x.resolution?.let { PropLine(stringResource(R.string.exif_resolution), it) }
    val shot = listOfNotNull(x.exposure, x.aperture, x.iso?.let { "ISO $it" }, x.focal).joinToString("  ·  ")
    if (shot.isNotEmpty()) PropLine(stringResource(R.string.exif_exposure), shot)
    x.software?.let { PropLine(stringResource(R.string.exif_software), it) }
    val lat = x.lat
    val lon = x.lon
    if (lat != null && lon != null) {
        PropLine(stringResource(R.string.exif_gps), String.format(java.util.Locale.US, "%.5f, %.5f", lat, lon))
        TextButton(onClick = {
            try {
                val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon")
                ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
            }
        }) { Text(stringResource(R.string.exif_open_map)) }
    }
}

/** Окно «i» в просмотрщике: имя, размер и всё, что удалось прочитать из EXIF. */
@Composable
fun PhotoInfoDialog(ref: MediaRef, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var loaded by remember(ref.id) { mutableStateOf(false) }
    val exif by produceState<ExifData?>(null, ref.id) {
        value = withContext(Dispatchers.IO) { ExifInfo.read(ref) }
        loaded = true
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.photo_info)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PropLine(stringResource(R.string.name), ref.name)
                ref.file?.let { f ->
                    PropLine(stringResource(R.string.prop_size), formatSize(ctx, f.length()))
                    PropLine(stringResource(R.string.prop_modified), formatDate(f.lastModified()))
                    PropLine(stringResource(R.string.prop_path), f.parent ?: "/")
                }
                val x = exif
                if (x != null && !x.isEmpty) {
                    HorizontalDivider(Modifier.padding(vertical = 2.dp))
                    ExifLines(x)
                } else if (loaded) {
                    HorizontalDivider(Modifier.padding(vertical = 2.dp))
                    Text(
                        stringResource(R.string.exif_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

@Composable
private fun PropLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

// ---------------------------------------------------------------------- local picker

/**
 * Полноэкранный выбор на телефоне.
 * folderMode = true  → выбирается текущая папка;
 * folderMode = false → отмечаются файлы и папки (для отправки на FTP).
 */
@Composable
fun LocalPickerDialog(
    startDir: File,
    folderMode: Boolean,
    title: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onPicked: (List<File>) -> Unit,
) {
    val ctx = LocalContext.current
    val roots = remember { StorageUtil.roots(ctx) }
    var dir by remember { mutableStateOf(if (startDir.isDirectory) startDir else StorageUtil.internalRoot()) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    val entries = remember(dir) {
        val all = dir.listFiles()?.map { it.toFileItem() } ?: emptyList()
        all.filter { !it.isHidden && (!folderMode || it.isDirectory) }
            .sortedWith(compareBy<FileItem> { !it.isDirectory }.thenBy { it.name.lowercase() })
    }
    val atRoot = roots.any { it.dir == dir }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { dir.parentFile?.let { dir = it } },
                        enabled = !atRoot && dir.parentFile != null,
                    ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) }
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            dir.absolutePath,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalDivider()
                LazyColumn(Modifier.weight(1f)) {
                    items(entries, key = { it.path }) { item ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (item.isDirectory) {
                                        dir = item.file
                                    } else if (!folderMode) {
                                        picked = if (item.path in picked) picked - item.path else picked + item.path
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FileThumb(item, showThumbnail = false, modifier = Modifier.size(38.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!item.isDirectory) {
                                    Text(
                                        formatSize(ctx, item.size),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (!folderMode) {
                                Checkbox(
                                    checked = item.path in picked,
                                    onCheckedChange = {
                                        picked = if (item.path in picked) picked - item.path else picked + item.path
                                    },
                                )
                            }
                        }
                    }
                }
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                    Spacer(Modifier.width(8.dp))
                    if (folderMode) {
                        Button(onClick = { onPicked(listOf(dir)) }) { Text(confirmLabel) }
                    } else {
                        Button(
                            onClick = { onPicked(picked.map { File(it) }) },
                            enabled = picked.isNotEmpty(),
                        ) { Text("$confirmLabel (${picked.size})") }
                    }
                }
                Spacer(Modifier.height(0.dp))
            }
        }
    }
}
