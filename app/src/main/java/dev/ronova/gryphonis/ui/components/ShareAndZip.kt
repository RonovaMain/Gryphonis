/*
 * Copyright (c) 2026 Ronova
 * ShareAndZip.kt is part of Gryphonis.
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.SharedItem
import dev.ronova.gryphonis.vault.VolumeInfo
import dev.ronova.gryphonis.util.formatSize
import java.io.File

/**
 * Панель внизу экрана, пока присланные через «Поделиться» файлы ждут папку:
 * пользователь ходит по проводнику как обычно и нажимает «Сохранить сюда».
 */
@Composable
fun ShareSaveBar(
    items: List<SharedItem>,
    currentDir: File?,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val known = items.sumOf { maxOf(it.size, 0L) }
    val names = items.joinToString(", ") { it.name }
    val summary = if (items.size == 1) {
        names + if (known > 0) " · " + formatSize(ctx, known) else ""
    } else {
        stringResource(R.string.share_bar_count, items.size) +
            (if (known > 0) " · " + formatSize(ctx, known) else "") + " — " + names
    }
    FolderPickBar(
        icon = Icons.Rounded.SaveAlt,
        title = stringResource(R.string.share_bar_title),
        summary = summary,
        currentDir = currentDir,
        saveLabel = stringResource(R.string.share_save_here),
        onCancel = onCancel,
        onSave = onSave,
        modifier = modifier,
    )
}

/**
 * Панель внизу экрана «куда положить»: пользователь ходит по проводнику как обычно
 * и подтверждает открытую папку. Используется для «Поделиться» и для извлечения из сейфа.
 */
@Composable
fun FolderPickBar(
    icon: ImageVector,
    title: String,
    summary: String,
    currentDir: File?,
    saveLabel: String,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.padding(top = 6.dp))
            Text(
                if (currentDir == null) {
                    stringResource(R.string.share_bar_hint_home, saveLabel)
                } else {
                    stringResource(R.string.share_bar_target, currentDir.name.ifEmpty { currentDir.absolutePath })
                },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 36.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onSave, enabled = currentDir != null) { Text(saveLabel) }
            }
        }
    }
}

@Composable
private fun PasswordField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggle: (() -> Unit)?,
    isError: Boolean = false,
    supporting: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        supportingText = if (supporting != null) ({ Text(supporting) }) else null,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = if (onToggle != null) {
            {
                IconButton(onClick = onToggle) {
                    Icon(
                        if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = stringResource(R.string.zip_password_show),
                    )
                }
            }
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Создание ZIP: имя и, по желанию, пароль (AES-256). onConfirm(имя, пароль или null). */
@Composable
fun ZipCreateDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String?, Boolean) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var protect by remember { mutableStateOf(false) }
    var hideNames by remember { mutableStateOf(false) }
    var pass by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val mismatch = protect && repeat.isNotEmpty() && pass != repeat

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.zip_name_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth().clickable { protect = !protect },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.zip_password_protect), Modifier.weight(1f))
                    Switch(checked = protect, onCheckedChange = { protect = it })
                }
                if (protect) {
                    PasswordField(pass, { pass = it }, stringResource(R.string.zip_password), visible, { visible = !visible })
                    if (!visible) {
                        PasswordField(
                            repeat,
                            { repeat = it },
                            stringResource(R.string.zip_password_repeat),
                            visible = false,
                            onToggle = null,
                            isError = mismatch,
                            supporting = if (mismatch) stringResource(R.string.zip_password_mismatch) else null,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { hideNames = !hideNames },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.VisibilityOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.zip_hide_names), Modifier.weight(1f))
                        Switch(checked = hideNames, onCheckedChange = { hideNames = it })
                    }
                    if (hideNames) {
                        Text(
                            stringResource(R.string.zip_hide_names_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        stringResource(R.string.zip_password_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                // при показанном пароле повтор не нужен: пользователь и так видит, что набрал
                onClick = { onConfirm(name.trim(), if (protect) pass else null, protect && hideNames) },
                enabled = name.isNotBlank() && (!protect || (pass.isNotEmpty() && (visible || pass == repeat))),
            ) { Text(stringResource(R.string.create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Пароль для распаковки зашифрованного ZIP. */
@Composable
fun ZipPasswordDialog(
    archiveName: String,
    wrong: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    /** Меняется при каждой неудачной попытке: ошибка показывается заново, пока пароль не начнут править. */
    errorKey: Int = 0,
) {
    var pass by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var edited by remember(errorKey) { mutableStateOf(false) }
    val showError = wrong && !edited
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        title = { Text(stringResource(R.string.zip_enter_password_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.zip_enter_password_text, archiveName))
                PasswordField(
                    pass,
                    {
                        pass = it
                        edited = true
                    },
                    stringResource(R.string.zip_password),
                    visible,
                    { visible = !visible },
                    isError = showError,
                    supporting = if (showError) stringResource(R.string.zip_wrong_password) else null,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(pass) }, enabled = pass.isNotEmpty()) { Text(stringResource(R.string.zip_extract)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** «В сейф»: выбор тома. Что делать с исходными файлами, спросим после добавления. */
@Composable
fun VaultAddDialog(
    count: Int,
    volumes: List<VolumeInfo>,
    opened: Set<String>,
    onDismiss: () -> Unit,
    onOpenVault: () -> Unit,
    onConfirm: (volumeId: String) -> Unit,
) {
    var chosen by remember { mutableStateOf(volumes.firstOrNull { it.id in opened }?.id ?: volumes.firstOrNull()?.id) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        title = { Text(stringResource(R.string.vault_add_title)) },
        text = {
            if (volumes.isEmpty()) {
                Text(stringResource(R.string.vault_no_volumes_for_add))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.vault_add_text, count))
                    if (volumes.size > 1) {
                        Spacer(Modifier.padding(top = 4.dp))
                        Text(stringResource(R.string.vault_choose_volume), style = MaterialTheme.typography.labelLarge)
                        for (v in volumes) {
                            Row(
                                Modifier.fillMaxWidth().clickable { chosen = v.id }.padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = chosen == v.id, onClick = { chosen = v.id })
                                Text(v.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                if (v.id in opened) {
                                    Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (volumes.isEmpty()) {
                TextButton(onClick = onOpenVault) { Text(stringResource(R.string.vault_open_vault)) }
            } else {
                val id = chosen
                TextButton(onClick = { if (id != null) onConfirm(id) }, enabled = id != null) { Text(stringResource(R.string.vault_add_confirm)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** После добавления в том: удалить исходные файлы или оставить. */
@Composable
fun VaultDeleteOfferDialog(added: Int, onDelete: () -> Unit, onKeep: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeep,
        icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        title = { Text(stringResource(R.string.vault_delete_originals_title)) },
        text = { Text(stringResource(R.string.vault_delete_originals_text, added)) },
        confirmButton = {
            TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onKeep) { Text(stringResource(R.string.vault_keep)) } },
    )
}
