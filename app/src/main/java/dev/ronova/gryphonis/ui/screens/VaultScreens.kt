/*
 * Copyright (c) 2026 Ronova
 * VaultScreens.kt is part of Gryphonis.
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

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentCopy
import dev.ronova.gryphonis.ui.tv.remoteCombinedClickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import dev.ronova.gryphonis.data.FileKind
import dev.ronova.gryphonis.vault.VaultCache
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.kindOf
import dev.ronova.gryphonis.ui.MainViewModel
import dev.ronova.gryphonis.ui.canUseBiometric
import dev.ronova.gryphonis.ui.components.ConfirmDialog
import dev.ronova.gryphonis.ui.components.FileTypeBadge
import dev.ronova.gryphonis.ui.components.TextInputDialog
import dev.ronova.gryphonis.ui.findFragmentActivity
import dev.ronova.gryphonis.ui.showBiometricPrompt
import dev.ronova.gryphonis.util.formatDate
import dev.ronova.gryphonis.util.formatSize
import dev.ronova.gryphonis.vault.FolderKind
import dev.ronova.gryphonis.vault.GocryptFs
import dev.ronova.gryphonis.vault.VEntry
import dev.ronova.gryphonis.vault.VPath
import dev.ronova.gryphonis.vault.VaultPrefs
import dev.ronova.gryphonis.vault.Vaults
import dev.ronova.gryphonis.vault.VolumeCipher
import dev.ronova.gryphonis.vault.VolumeInfo
import dev.ronova.gryphonis.vault.VolumeType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val MIN_PASSWORD = 4

// ---------------------------------------------------------------- общие части

@Composable
private fun PasswordInput(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggle: (() -> Unit)?,
    isError: Boolean = false,
    supporting: String? = null,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        supportingText = if (supporting != null) ({ Text(supporting) }) else null,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        trailingIcon = if (onToggle != null) {
            {
                IconButton(onClick = onToggle) {
                    Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = null)
                }
            }
        } else {
            null
        },
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun volumeTypeLabel(v: VolumeInfo): String {
    val cipher = remember(v.path, v.type) {
        if (v.type == VolumeType.GOCRYPTFS) GocryptFs.describe(File(v.path)) ?: "gocryptfs" else "AES-256-GCM"
    }
    return (if (v.type == VolumeType.GOCRYPTFS) "Gocryptfs" else "Gryphonis") + " · " + cipher
}

private fun treeUriToPath(uri: Uri): String? = try {
    val docId = DocumentsContract.getTreeDocumentId(uri)
    val vol = docId.substringBefore(':')
    val rel = docId.substringAfter(':', "")
    val base = if (vol.equals("primary", true)) Environment.getExternalStorageDirectory().absolutePath else "/storage/$vol"
    if (rel.isEmpty()) base else "$base/$rel"
} catch (e: Exception) {
    null
}

// ---------------------------------------------------------------- список томов

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultHomeScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val volumes by Vaults.volumes.collectAsStateWithLifecycle()
    val opened by Vaults.opened.collectAsStateWithLifecycle()
    val bioAvailable = remember { canUseBiometric(ctx) }
    var passwordFor by remember { mutableStateOf<String?>(null) }
    var renameFor by remember { mutableStateOf<String?>(null) }
    var forgetFor by remember { mutableStateOf<String?>(null) }
    var destroyFor by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { Vaults.load(ctx) } }
    BackHandler { vm.leaveVault() }

    val bioTitle = stringResource(R.string.vault_bio_enable_title)
    val cancel = stringResource(R.string.cancel)
    fun enableBio(id: String) {
        val activity = ctx.findFragmentActivity() ?: return
        val cipher = try {
            Vaults.bioCipherForEnable(id)
        } catch (e: Exception) {
            vm.vaultError = ctx.getString(R.string.vault_bio_failed)
            return
        }
        vm.vaultHold = true
        showBiometricPrompt(
            activity, bioTitle, null, cancel, cipher,
            onSuccess = {
                vm.vaultHold = false
                vm.enableVolumeBio(id, it)
            },
            onFail = { vm.vaultHold = false },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.vault_title)) },
                navigationIcon = {
                    IconButton(onClick = { vm.leaveVault() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) }
                },
                actions = {
                    if (opened.isNotEmpty()) {
                        IconButton(onClick = { vm.lockAllVolumes() }) {
                            Icon(Icons.Rounded.Lock, contentDescription = stringResource(R.string.vault_lock_all))
                        }
                    }
                    IconButton(onClick = { vm.push(dev.ronova.gryphonis.ui.Screen.VaultSettings) }) {
                        Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.vault_settings))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { vm.push(dev.ronova.gryphonis.ui.Screen.VaultAdd) }) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.vault_add_volume))
            }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            if (volumes.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(stringResource(R.string.vault_volumes_empty_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.vault_volumes_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { vm.push(dev.ronova.gryphonis.ui.Screen.VaultAdd) }) {
                            Text(stringResource(R.string.vault_add_volume))
                        }
                    }
                }
            }
            items(volumes, key = { it.id }) { v ->
                val isOpen = v.id in opened
                var menu by remember { mutableStateOf(false) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { vm.openVolume(v.id) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(
                            if (isOpen) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (v.hidden) Icons.Rounded.VisibilityOff else if (isOpen) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = if (isOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(v.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (v.hidden) stringResource(R.string.vault_hidden_in_app) else v.path,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            volumeTypeLabel(v) + " · " + stringResource(if (isOpen) R.string.vault_state_open else R.string.vault_state_closed),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (v.hasBio) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = null) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (isOpen) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.vault_close_volume)) },
                                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                    onClick = {
                                        menu = false
                                        vm.lockVolume(v.id)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.vault_change_password)) },
                                onClick = {
                                    menu = false
                                    passwordFor = v.id
                                },
                            )
                            if (bioAvailable && v.remembered) {
                                if (v.hasBio) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.vault_bio_disable)) },
                                        leadingIcon = { Icon(Icons.Rounded.Fingerprint, contentDescription = null) },
                                        onClick = {
                                            menu = false
                                            vm.disableVolumeBio(v.id)
                                        },
                                    )
                                } else if (isOpen) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.vault_bio_enable)) },
                                        leadingIcon = { Icon(Icons.Rounded.Fingerprint, contentDescription = null) },
                                        onClick = {
                                            menu = false
                                            enableBio(v.id)
                                        },
                                    )
                                }
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_rename)) },
                                leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                                onClick = {
                                    menu = false
                                    renameFor = v.id
                                },
                            )
                            HorizontalDivider()
                            if (!v.hidden) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.vault_forget)) },
                                    leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null) },
                                    onClick = {
                                        menu = false
                                        forgetFor = v.id
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.vault_destroy), color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menu = false
                                    destroyFor = v.id
                                },
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(88.dp)) }
        }
    }

    vm.vaultUnlockFor?.let { id ->
        volumes.firstOrNull { it.id == id }?.let { UnlockDialog(vm, it, bioAvailable) }
    }
    passwordFor?.let { id ->
        ChangePasswordDialog(
            busy = vm.vaultBusy,
            onDismiss = { passwordFor = null },
            onConfirm = { old, new ->
                passwordFor = null
                vm.changeVolumePassword(id, old, new)
            },
        )
    }
    renameFor?.let { id ->
        TextInputDialog(
            title = stringResource(R.string.menu_rename),
            initial = volumes.firstOrNull { it.id == id }?.name ?: "",
            confirmLabel = stringResource(R.string.ok),
            onDismiss = { renameFor = null },
            onConfirm = {
                renameFor = null
                vm.renameVolume(id, it)
            },
        )
    }
    forgetFor?.let { id ->
        ConfirmDialog(
            title = stringResource(R.string.vault_forget_title),
            message = stringResource(R.string.vault_forget_text),
            confirmLabel = stringResource(R.string.vault_forget),
            onDismiss = { forgetFor = null },
            onConfirm = {
                forgetFor = null
                vm.forgetVolume(id)
            },
        )
    }
    destroyFor?.let { id ->
        ConfirmDialog(
            title = stringResource(R.string.vault_destroy_title),
            message = stringResource(R.string.vault_destroy_text),
            confirmLabel = stringResource(R.string.vault_destroy),
            onDismiss = { destroyFor = null },
            onConfirm = {
                destroyFor = null
                vm.destroyVolume(id)
            },
        )
    }
}

@Composable
private fun UnlockDialog(vm: MainViewModel, v: VolumeInfo, bioAvailable: Boolean) {
    val ctx = LocalContext.current
    var pass by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val bioTitle = stringResource(R.string.vault_bio_prompt)
    val cancel = stringResource(R.string.vault_use_password)

    fun askFingerprint() {
        val activity = ctx.findFragmentActivity() ?: return
        val cipher = Vaults.bioCipherForUnlock(ctx, v.id)
        if (cipher == null) {
            vm.vaultError = ctx.getString(R.string.vault_bio_reset)
            return
        }
        vm.vaultHold = true
        showBiometricPrompt(
            activity, bioTitle, v.name, cancel, cipher,
            onSuccess = {
                vm.vaultHold = false
                vm.unlockVolumeBio(v.id, it)
            },
            onFail = { msg ->
                vm.vaultHold = false
                if (msg != null) vm.vaultError = msg
            },
        )
    }

    // при открытии окна сразу предлагаем отпечаток (один раз)
    var asked by rememberSaveable(v.id) { mutableStateOf(false) }
    LaunchedEffect(v.id, v.hasBio) {
        if (v.hasBio && bioAvailable && !asked) {
            asked = true
            askFingerprint()
        }
    }

    AlertDialog(
        onDismissRequest = { vm.cancelUnlock() },
        icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        title = { Text(v.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                vm.vaultPendingAdd?.let {
                    Text(stringResource(R.string.vault_pending_add, it.files.size), style = MaterialTheme.typography.bodyMedium)
                }
                PasswordInput(
                    pass,
                    {
                        pass = it
                        vm.vaultError = null
                    },
                    stringResource(R.string.vault_password),
                    visible,
                    { visible = !visible },
                    isError = vm.vaultError != null,
                    supporting = vm.vaultError,
                    imeAction = ImeAction.Done,
                    onDone = { if (pass.isNotEmpty()) vm.unlockVolume(v.id, pass) },
                )
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (v.hasBio && bioAvailable) {
                    IconButton(onClick = { askFingerprint() }) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = stringResource(R.string.vault_fingerprint), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                TextButton(onClick = { vm.unlockVolume(v.id, pass) }, enabled = pass.isNotEmpty() && !vm.vaultBusy) {
                    if (vm.vaultBusy) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(stringResource(R.string.vault_unlock))
                }
            }
        },
        dismissButton = { TextButton(onClick = { vm.cancelUnlock() }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ChangePasswordDialog(busy: Boolean, onDismiss: () -> Unit, onConfirm: (String, String) -> Unit) {
    var old by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val tooShort = pass.isNotEmpty() && pass.length < MIN_PASSWORD
    val mismatch = !visible && repeat.isNotEmpty() && repeat != pass
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vault_change_password)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PasswordInput(old, { old = it }, stringResource(R.string.vault_old_password), visible, { visible = !visible })
                PasswordInput(
                    pass, { pass = it }, stringResource(R.string.vault_new_password), visible, null,
                    isError = tooShort,
                    supporting = if (tooShort) stringResource(R.string.vault_password_short, MIN_PASSWORD) else null,
                )
                if (!visible) {
                    PasswordInput(
                        repeat, { repeat = it }, stringResource(R.string.zip_password_repeat), false, null,
                        isError = mismatch,
                        supporting = if (mismatch) stringResource(R.string.zip_password_mismatch) else null,
                        imeAction = ImeAction.Done,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(old, pass) },
                enabled = !busy && old.isNotEmpty() && pass.length >= MIN_PASSWORD && (visible || pass == repeat),
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ---------------------------------------------------------------- добавить / создать том

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultAddScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    var hidden by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var path by rememberSaveable { mutableStateOf("") }
    var rememberVolume by rememberSaveable { mutableStateOf(true) }
    var step by rememberSaveable { mutableStateOf(0) }

    // создание
    var type by rememberSaveable { mutableStateOf(VolumeType.GOCRYPTFS) }
    var cipher by rememberSaveable { mutableStateOf(VolumeCipher.AES_GCM) }
    var pass by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var useBio by rememberSaveable { mutableStateOf(false) }
    val bioAvailable = remember { canUseBiometric(ctx) }
    var cipherMenu by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        vm.vaultHold = false
        if (uri != null) treeUriToPath(uri)?.let { path = it }
    }

    val kind by produceState<FolderKind?>(null, path, hidden) {
        value = if (hidden || path.isBlank()) null else withContext(Dispatchers.IO) { Vaults.detect(File(path.trim())) }
    }
    val alreadyAdded = !hidden && path.isNotBlank() && Vaults.isKnown(path.trim())

    BackHandler { if (step == 1) step = 0 else vm.pop() }

    val bioTitle = stringResource(R.string.vault_bio_enable_title)
    val cancelLabel = stringResource(R.string.cancel)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (step == 0) R.string.vault_add_volume else R.string.vault_create_volume)) },
                navigationIcon = {
                    IconButton(onClick = { if (step == 1) step = 0 else vm.pop() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
                if (step == 0) {
                    // скрытый том: внутри приложения
                    Row(
                        Modifier.fillMaxWidth().clickable { hidden = !hidden }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.VisibilityOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.vault_hidden_volume), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.vault_hidden_volume_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = hidden, onCheckedChange = { hidden = it })
                    }
                    Spacer(Modifier.height(12.dp))
                    if (hidden) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text(stringResource(R.string.vault_volume_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(stringResource(R.string.vault_choose_path), style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = path,
                            onValueChange = { path = it },
                            label = { Text(stringResource(R.string.vault_volume_path)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                vm.vaultHold = true
                                picker.launch(null)
                            },
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.vault_pick_folder))
                        }
                        // что нашли в папке
                        Spacer(Modifier.height(8.dp))
                        val info = when {
                            alreadyAdded -> stringResource(R.string.vault_already_added) to true
                            kind == FolderKind.GOCRYPTFS -> stringResource(R.string.vault_found_gocryptfs) to false
                            kind == FolderKind.GRYPHONIS -> stringResource(R.string.vault_found_gryphonis) to false
                            kind == FolderKind.NOT_EMPTY -> stringResource(R.string.vault_folder_not_empty) to true
                            kind == FolderKind.NOT_A_FOLDER -> stringResource(R.string.vault_not_a_folder) to true
                            kind == FolderKind.EMPTY -> stringResource(R.string.vault_folder_empty) to false
                            kind == FolderKind.MISSING -> stringResource(R.string.vault_folder_will_be_created) to false
                            else -> null
                        }
                        info?.let { (text, isError) ->
                            Text(
                                text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(
                        Modifier.align(Alignment.CenterHorizontally).clickable(enabled = !hidden) { rememberVolume = !rememberVolume },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.vault_remember), style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.width(12.dp))
                        Switch(checked = rememberVolume || hidden, onCheckedChange = { rememberVolume = it }, enabled = !hidden)
                    }
                    vm.vaultError?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.height(24.dp))
                    val existing = kind == FolderKind.GOCRYPTFS || kind == FolderKind.GRYPHONIS
                    val canContinue = if (hidden) name.isNotBlank() else when (kind) {
                        FolderKind.GOCRYPTFS, FolderKind.GRYPHONIS, FolderKind.EMPTY, FolderKind.MISSING -> !alreadyAdded
                        else -> false
                    }
                    Button(
                        onClick = {
                            vm.vaultError = null
                            if (!hidden && existing) vm.addExistingVolume(File(path.trim()), rememberVolume) else step = 1
                        },
                        enabled = canContinue,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text(stringResource(if (!hidden && existing) R.string.vault_add_existing else R.string.vault_create_volume))
                    }
                } else {
                    // шаг 2: параметры нового тома
                    Text(stringResource(R.string.vault_type), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    TypeOption(
                        selected = type == VolumeType.GOCRYPTFS,
                        title = stringResource(R.string.vault_type_gocryptfs),
                        sub = stringResource(R.string.vault_type_gocryptfs_sub),
                        onClick = { type = VolumeType.GOCRYPTFS },
                    )
                    TypeOption(
                        selected = type == VolumeType.GRYPHONIS,
                        title = stringResource(R.string.vault_type_gryphonis),
                        sub = stringResource(R.string.vault_type_gryphonis_sub),
                        onClick = { type = VolumeType.GRYPHONIS },
                    )
                    Spacer(Modifier.height(12.dp))
                    PasswordInput(
                        pass, { pass = it }, stringResource(R.string.vault_password), visible, { visible = !visible },
                        isError = pass.isNotEmpty() && pass.length < MIN_PASSWORD,
                        supporting = if (pass.isNotEmpty() && pass.length < MIN_PASSWORD) stringResource(R.string.vault_password_short, MIN_PASSWORD) else null,
                    )
                    if (!visible) {
                        Spacer(Modifier.height(8.dp))
                        PasswordInput(
                            repeat, { repeat = it }, stringResource(R.string.zip_password_repeat), false, null,
                            isError = repeat.isNotEmpty() && repeat != pass,
                            supporting = if (repeat.isNotEmpty() && repeat != pass) stringResource(R.string.zip_password_mismatch) else null,
                            imeAction = ImeAction.Done,
                        )
                    }
                    if (type == VolumeType.GOCRYPTFS) {
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.vault_cipher), Modifier.width(96.dp))
                            Box {
                                OutlinedButton(onClick = { cipherMenu = true }) {
                                    Text(stringResource(if (cipher == VolumeCipher.AES_GCM) R.string.vault_cipher_aes else R.string.vault_cipher_xchacha))
                                }
                                DropdownMenu(expanded = cipherMenu, onDismissRequest = { cipherMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.vault_cipher_aes)) },
                                        onClick = {
                                            cipher = VolumeCipher.AES_GCM
                                            cipherMenu = false
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.vault_cipher_xchacha)) },
                                        onClick = {
                                            cipher = VolumeCipher.XCHACHA
                                            cipherMenu = false
                                        },
                                    )
                                }
                            }
                        }
                        Text(
                            stringResource(R.string.vault_cipher_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (bioAvailable && (rememberVolume || hidden)) {
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth().clickable { useBio = !useBio }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = useBio, onCheckedChange = { useBio = it })
                            Text(stringResource(R.string.vault_save_bio))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.vault_forget_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    vm.vaultError?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.height(20.dp))
                    val ok = pass.length >= MIN_PASSWORD && (visible || pass == repeat)
                    Button(
                        onClick = {
                            val dir = if (hidden) null else File(path.trim())
                            val volName = if (hidden) name.trim() else (dir?.name?.ifEmpty { dir.absolutePath } ?: name)
                            val wantBio = useBio && bioAvailable && (rememberVolume || hidden)
                            val activity = ctx.findFragmentActivity()
                            vm.createVolume(volName, dir, type, if (type == VolumeType.GOCRYPTFS) cipher else VolumeCipher.AES_GCM, pass, rememberVolume || hidden) { id ->
                                if (wantBio && activity != null) {
                                    try {
                                        val c = Vaults.bioCipherForEnable(id)
                                        vm.vaultHold = true
                                        showBiometricPrompt(
                                            activity, bioTitle, volName, cancelLabel, c,
                                            onSuccess = {
                                                vm.vaultHold = false
                                                vm.enableVolumeBio(id, it)
                                            },
                                            onFail = { vm.vaultHold = false },
                                        )
                                    } catch (_: Exception) {
                                    }
                                }
                            }
                        },
                        enabled = ok && !vm.vaultBusy,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        if (vm.vaultBusy) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(stringResource(R.string.vault_create_button))
                    }
                }
            }
        }
    }
}

@Composable
private fun TypeOption(selected: Boolean, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------- настройки сейфа

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultSettingsScreen(vm: MainViewModel) {
    val prefs by Vaults.prefs.collectAsStateWithLifecycle()
    val options = listOf(0, 20, 60, 300, -1)
    BackHandler { vm.pop() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.vault_settings)) },
                navigationIcon = {
                    IconButton(onClick = { vm.pop() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            Text(
                stringResource(R.string.vault_autolock),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
            Text(
                stringResource(R.string.vault_autolock_sub),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            for (sec in options) {
                Row(
                    Modifier.fillMaxWidth().clickable { vm.setVaultPrefs(prefs.copy(autoLockSec = sec)) }.padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = prefs.autoLockSec == sec, onClick = { vm.setVaultPrefs(prefs.copy(autoLockSec = sec)) })
                    Text(
                        when (sec) {
                            0 -> stringResource(R.string.vault_autolock_now)
                            -1 -> stringResource(R.string.vault_autolock_never)
                            in 1..59 -> stringResource(R.string.vault_autolock_sec, sec)
                            else -> stringResource(R.string.vault_autolock_min, sec / 60)
                        },
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SwitchRow(
                stringResource(R.string.vault_block_screens),
                stringResource(R.string.vault_block_screens_sub),
                prefs.blockScreenshots,
            ) { vm.setVaultPrefs(prefs.copy(blockScreenshots = it)) }
            SwitchRow(
                stringResource(R.string.vault_close_on_leave),
                stringResource(R.string.vault_close_on_leave_sub),
                prefs.closeOnLeave,
            ) { vm.setVaultPrefs(prefs.copy(closeOnLeave = it)) }
        }
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ---------------------------------------------------------------- внутри тома

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun VaultBrowseScreen(vm: MainViewModel, id: String) {
    val ctx = LocalContext.current
    val opened by Vaults.opened.collectAsStateWithLifecycle()
    val changes by Vaults.changes.collectAsStateWithLifecycle()
    val volumes by Vaults.volumes.collectAsStateWithLifecycle()
    val volume = volumes.firstOrNull { it.id == id }
    var path by remember { mutableStateOf(VaultCache.paths[id] ?: "/") }
    LaunchedEffect(path) { VaultCache.paths[id] = path }
    val ui = remember { ctx.getSharedPreferences("vault_ui", android.content.Context.MODE_PRIVATE) }
    var sort by remember { mutableIntStateOf(ui.getInt("sort", 0)) }
    var grid by remember { mutableStateOf(ui.getBoolean("grid", false)) }
    var sortDialog by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var newFolder by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<VEntry?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }

    val isOpen = id in opened

    val loaded by produceState<Pair<String, List<VEntry>>?>(null, id, path, changes, isOpen) {
        val fs = Vaults.fs(id)
        value = if (fs == null) {
            null
        } else {
            path to try {
                loadError = null
                withContext(Dispatchers.IO) { fs.list(path) }.also { VaultCache.listings["$id|$path"] = it }
            } catch (e: Exception) {
                loadError = e.message ?: e.javaClass.simpleName
                emptyList()
            }
        }
    }
    // пока папка перечитывается, показываем сохранённый список, чтобы позиция не сбрасывалась
    val listing = if (!isOpen) null else loaded?.takeIf { it.first == path }?.second ?: VaultCache.listings["$id|$path"]
    val items = remember(listing, sort) {
        val cmp: Comparator<VEntry> = when (sort % 3) {
            1 -> compareBy { it.size }
            2 -> compareBy { it.modified }
            else -> compareBy { it.name.lowercase() }
        }
        val ordered = if (sort >= 3) cmp.reversed() else cmp
        listing.orEmpty().sortedWith(compareByDescending<VEntry> { it.isDir }.then(ordered))
    }
    LaunchedEffect(items) { selected = selected.filter { p -> items.any { it.path == p } }.toSet() }
    val chosen = items.filter { it.path in selected }
    val supportsFolders = Vaults.fs(id)?.supportsFolders == true

    // после блокировки тома имена из буфера не держим
    LaunchedEffect(isOpen) { if (!isOpen && vm.vaultClip?.volumeId == id) vm.vaultClip = null }

    BackHandler {
        when {
            selected.isNotEmpty() -> selected = emptySet()
            path != "/" -> path = VPath.parent(path)
            else -> vm.pop()
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.vaultHold = false
        vm.importUrisToVolume(id, path, uris)
    }

    Scaffold(
        topBar = {
            if (selected.isNotEmpty()) {
                TopAppBar(
                    title = { Text(selected.size.toString()) },
                    navigationIcon = { IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Rounded.Close, contentDescription = null) } },
                    actions = {
                        IconButton(onClick = { selected = items.map { it.path }.toSet() }) { Icon(Icons.Rounded.SelectAll, contentDescription = null) }
                        if (chosen.size == 1) {
                            IconButton(onClick = { renameTarget = chosen.first() }) {
                                Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = stringResource(R.string.menu_rename))
                            }
                        }
                        if (supportsFolders) {
                            IconButton(onClick = {
                                vm.vaultClip = MainViewModel.VaultClip(id, chosen, cut = false)
                                selected = emptySet()
                            }) { Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.copy)) }
                            IconButton(onClick = {
                                vm.vaultClip = MainViewModel.VaultClip(id, chosen, cut = true)
                                selected = emptySet()
                            }) { Icon(Icons.Rounded.ContentCut, contentDescription = stringResource(R.string.vault_move)) }
                        }
                        IconButton(onClick = {
                            vm.startVaultExport(id, chosen)
                            selected = emptySet()
                        }) { Icon(Icons.Rounded.Unarchive, contentDescription = stringResource(R.string.vault_extract)) }
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.delete)) }
                    },
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(volume?.name ?: stringResource(R.string.vault_title), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (path != "/") Text(path, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { if (path != "/") path = VPath.parent(path) else vm.pop() }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                        }
                    },
                    actions = {
                        IconButton(onClick = { sortDialog = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = stringResource(R.string.menu_sort)) }
                        IconButton(onClick = {
                            grid = !grid
                            ui.edit().putBoolean("grid", grid).apply()
                        }) { Icon(if (grid) Icons.Rounded.ViewList else Icons.Rounded.GridView, contentDescription = null) }
                        if (supportsFolders) {
                            IconButton(onClick = { newFolder = true }) {
                                Icon(Icons.Rounded.CreateNewFolder, contentDescription = stringResource(R.string.vault_new_folder))
                            }
                        }
                        IconButton(onClick = { vm.lockVolume(id) }) { Icon(Icons.Rounded.Lock, contentDescription = stringResource(R.string.vault_lock)) }
                    },
                )
            }
        },
        bottomBar = {
            val clip = vm.vaultClip
            if (clip != null && clip.volumeId == id && selected.isEmpty()) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = { vm.vaultClip = null }) { Text(stringResource(R.string.cancel)) }
                    Button(onClick = { vm.vaultPaste(id, path) }) {
                        Text(stringResource(if (clip.cut) R.string.paste_move_n else R.string.paste_copy_n, clip.items.size))
                    }
                }
            }
        },
        floatingActionButton = {
            if (selected.isEmpty()) {
                FloatingActionButton(onClick = {
                    vm.vaultHold = true
                    picker.launch(arrayOf("*/*"))
                }) { Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.vault_add)) }
            }
        },
    ) { padding ->
        if (listing != null || loadError != null) LazyVerticalGrid(
            columns = if (grid) GridCells.Adaptive(140.dp) else GridCells.Fixed(1),
            state = VaultCache.scroll.getOrPut("$id|$path") { LazyGridState() },
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            loadError?.let {
                item(span = { GridItemSpan(maxLineSpan) }) { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
            }
            if (listing != null && items.isEmpty() && loadError == null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            stringResource(R.string.vault_empty, stringResource(R.string.menu_to_vault)),
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else if (items.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    val files = items.count { !it.isDir }
                    Text(
                        stringResource(R.string.vault_summary, files, formatSize(ctx, items.sumOf { it.size })),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
            items(items, key = { it.path }) { e ->
                val isSel = e.path in selected
                val toggle = { selected = if (isSel) selected - e.path else selected + e.path }
                val open = {
                    when {
                        selected.isNotEmpty() -> toggle()
                        e.isDir -> path = e.path
                        else -> vm.openVaultEntry(id, e, items)
                    }
                    Unit
                }
                if (grid) Column(
                    Modifier
                        .background(if (isSel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .remoteCombinedClickable(onClick = open, onLongClick = toggle)
                        .padding(6.dp),
                ) {
                    VaultThumb(id, e, Modifier.fillMaxWidth().aspectRatio(1f))
                    Text(e.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                } else Row(
                    Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .background(if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent)
                        .remoteCombinedClickable(
                            onClick = open,
                            onLongClick = toggle,
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VaultThumb(id, e, Modifier.size(52.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (e.isDir) formatDate(e.modified) else formatSize(ctx, e.size) + " · " + formatDate(e.modified),
                            maxLines = 1,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (selected.isNotEmpty()) Checkbox(checked = isSel, onCheckedChange = null)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(88.dp)) }
        }
    }

    if (sortDialog) {
        val names = listOf(R.string.sort_name, R.string.sort_size, R.string.sort_date)
        AlertDialog(
            onDismissRequest = { sortDialog = false },
            title = { Text(stringResource(R.string.sort_title)) },
            text = {
                Column {
                    repeat(6) { i ->
                        val pick = {
                            sort = i
                            ui.edit().putInt("sort", i).apply()
                            VaultCache.scroll.keys.removeAll { it.startsWith("$id|") }
                            sortDialog = false
                        }
                        val name = stringResource(names[i % 3])
                        Row(Modifier.fillMaxWidth().clickable { pick() }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = sort == i, onClick = { pick() })
                            Text(if (i < 3) name else stringResource(R.string.vault_descending, name))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { sortDialog = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (newFolder) {
        TextInputDialog(
            title = stringResource(R.string.vault_new_folder),
            initial = "",
            confirmLabel = stringResource(R.string.create),
            onDismiss = { newFolder = false },
            onConfirm = {
                newFolder = false
                vm.vaultMkdir(id, path, it)
            },
        )
    }
    renameTarget?.let { target ->
        TextInputDialog(
            title = stringResource(R.string.menu_rename),
            initial = target.name,
            confirmLabel = stringResource(R.string.ok),
            onDismiss = { renameTarget = null },
            onConfirm = {
                renameTarget = null
                selected = emptySet()
                vm.vaultRename(id, target.path, it)
            },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.vault_delete_title),
            message = stringResource(R.string.vault_delete_text, chosen.size),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                vm.vaultDelete(id, chosen.map { it.path })
                selected = emptySet()
            },
        )
    }
}

@Composable
private fun VaultThumb(volumeId: String, e: VEntry, modifier: Modifier) {
    val kind = kindOf(false, e.name.substringAfterLast('.', "").lowercase())
    val key = VaultCache.key(volumeId, e)
    var bitmap by remember(key) { mutableStateOf(VaultCache.thumbs.get(key)) }
    LaunchedEffect(key) {
        if (bitmap == null && !e.isDir && (kind == FileKind.IMAGE || kind == FileKind.VIDEO)) {
            bitmap = VaultCache.thumb(volumeId, e, kind == FileKind.VIDEO)
        }
    }
    val ready = bitmap
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            e.isDir -> Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxSize(0.8f))
            ready != null -> {
                Image(ready.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)))
                if (kind == FileKind.VIDEO) Icon(Icons.Rounded.PlayCircle, contentDescription = null, tint = Color.White)
            }
            else -> FileTypeBadge(kind, Modifier.size(44.dp))
        }
    }
}
