/*
 * Copyright (c) 2026 Ronova
 * CleanupScreen.kt is part of Gryphonis.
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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.toFileItem
import dev.ronova.gryphonis.ui.CleanupSection
import dev.ronova.gryphonis.ui.CleanupSession
import dev.ronova.gryphonis.ui.MainViewModel
import dev.ronova.gryphonis.ui.components.DeleteDialog
import dev.ronova.gryphonis.ui.components.FileThumb
import dev.ronova.gryphonis.util.formatDate
import dev.ronova.gryphonis.util.formatSize
import kotlinx.coroutines.launch
import java.io.File

private val DUP_SIZES = listOf(10L * 1024, 100L * 1024, 1024L * 1024, 10L * 1024 * 1024)
private val LARGE_SIZES = listOf(50L * 1024 * 1024, 100L * 1024 * 1024, 500L * 1024 * 1024, 1024L * 1024 * 1024)
private val LARGE_AGES = listOf(0, 30, 90, 180, 365)

/**
 * Чистка места: дубликаты (по содержимому), пустые папки, крупные и давно не менявшиеся файлы.
 * Ничего не удаляется само: сначала отмечаете, потом подтверждаете; удаление — в корзину приложения.
 */
@Composable
fun CleanupScreen(vm: MainViewModel, path: String, onBack: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val version by vm.fsVersion.collectAsStateWithLifecycle()
    val session = remember(path) { vm.cleanupFor(path) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val keepOneMsg = stringResource(R.string.cleanup_keep_one)
    var deleteTargets by remember { mutableStateOf<List<File>?>(null) }

    LaunchedEffect(version) { session.prune() }
    LaunchedEffect(session.tab, session.includeHidden, session.largeMinBytes, session.largeAgeDays) {
        when (session.tab) {
            1 -> session.ensureEmpty()
            2 -> session.ensureLarge()
        }
    }

    fun back() {
        session.cancelAll()
        onBack()
    }
    BackHandler { back() }

    val section: CleanupSection<*> = when (session.tab) {
        0 -> session.dupes
        1 -> session.empty
        else -> session.large
    }
    val selectedCount = section.selected.size
    val selectedBytes: Long? = when (session.tab) {
        0 -> {
            val sizes = HashMap<String, Long>()
            session.dupes.items?.forEach { g -> g.files.forEach { sizes[it.path] = g.size } }
            session.dupes.selected.sumOf { sizes[it] ?: 0L }
        }
        2 -> {
            val sizes = HashMap<String, Long>()
            session.large.items?.forEach { sizes[it.file.path] = it.size }
            session.large.selected.sumOf { sizes[it] ?: 0L }
        }
        else -> null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.tool_cleanup))
                        Text(
                            path,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (selectedCount > 0) {
                SelectionBar(
                    count = selectedCount,
                    bytes = selectedBytes,
                    onClear = { section.selected = emptySet() },
                    onDelete = { deleteTargets = section.selected.map { File(it) } },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = session.tab) {
                val labels = listOf(R.string.cleanup_tab_dupes, R.string.cleanup_tab_empty, R.string.cleanup_tab_large)
                labels.forEachIndexed { i, res ->
                    Tab(
                        selected = session.tab == i,
                        onClick = { session.tab = i },
                        text = { Text(stringResource(res), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            when (session.tab) {
                0 -> DupesTab(vm, session, onKeepOne = {
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        snackbar.showSnackbar(keepOneMsg)
                    }
                })
                1 -> EmptyTab(session)
                else -> LargeTab(vm, session)
            }
        }
    }

    deleteTargets?.let { targets ->
        DeleteDialog(
            files = targets,
            retentionDays = settings.trashDays,
            onDismiss = { deleteTargets = null },
            onConfirm = { permanent ->
                deleteTargets = null
                section.selected = emptySet()
                vm.deleteFiles(targets, permanent)
            },
        )
    }
}

// ------------------------------------------------------------------------------------------------

@Composable
private fun ChipsRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun HiddenChip(session: CleanupSession) {
    FilterChip(
        selected = session.includeHidden,
        onClick = { session.includeHidden = !session.includeHidden },
        label = { Text(stringResource(R.string.cleanup_hidden)) },
    )
}

@Composable
private fun Hint(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Progress(text: String, fraction: Float?) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (fraction != null) {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        } else {
            CircularProgressIndicator()
        }
        Spacer(Modifier.height(12.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SelectionBar(count: Int, bytes: Long?, onClear: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (bytes != null) stringResource(R.string.cleanup_selected, count, formatSize(ctx, bytes))
                else stringResource(R.string.cleanup_selected_n, count),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClear) { Text(stringResource(R.string.cleanup_clear)) }
            Button(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.delete))
            }
        }
    }
}

@Composable
private fun CleanupFileRow(
    file: File,
    checked: Boolean,
    subtitle: String,
    trailing: String?,
    onToggle: () -> Unit,
    onOpen: (() -> Unit)?,
) {
    val item = remember(file.path) { file.toFileItem() }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(10.dp))
        FileThumb(item, showThumbnail = true, modifier = Modifier.size(40.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(trailing, style = MaterialTheme.typography.bodySmall)
        }
        if (onOpen != null) {
            IconButton(onClick = onOpen) {
                Icon(Icons.Rounded.Visibility, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Дубликаты
// ------------------------------------------------------------------------------------------------

@Composable
private fun DupesTab(vm: MainViewModel, session: CleanupSession, onKeepOne: () -> Unit) {
    val ctx = LocalContext.current
    val sec = session.dupes
    Column(Modifier.fillMaxSize()) {
        ChipsRow {
            Text(stringResource(R.string.cleanup_min_size), style = MaterialTheme.typography.labelLarge)
            for (v in DUP_SIZES) {
                FilterChip(
                    selected = session.dupMinSize == v,
                    onClick = { session.dupMinSize = v },
                    label = { Text(formatSize(ctx, v)) },
                )
            }
            HiddenChip(session)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { session.scanDupes() }, enabled = !sec.busy) {
                Text(stringResource(if (sec.items == null) R.string.cleanup_scan else R.string.cleanup_rescan))
            }
            if (sec.busy) {
                OutlinedButton(onClick = { session.cancel(sec) }) { Text(stringResource(R.string.cancel)) }
            }
        }
        val groups = sec.items
        when {
            sec.busy -> {
                if (sec.stage == 0 || sec.total == 0) {
                    Progress(stringResource(R.string.cleanup_listing, sec.done), null)
                } else {
                    Progress(
                        stringResource(R.string.cleanup_comparing, sec.done, sec.total),
                        (sec.done.toFloat() / sec.total).coerceIn(0f, 1f),
                    )
                }
            }
            groups == null -> Hint(stringResource(R.string.cleanup_dupes_hint))
            groups.isEmpty() -> Hint(stringResource(R.string.cleanup_nothing))
            else -> {
                var wasted = 0L
                for (g in groups) wasted += g.wasted
                Text(
                    stringResource(R.string.cleanup_dupes_summary, groups.size, formatSize(ctx, wasted)),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { session.selectDupExtras(true) }) { Text(stringResource(R.string.cleanup_keep_oldest)) }
                    TextButton(onClick = { session.selectDupExtras(false) }) { Text(stringResource(R.string.cleanup_keep_newest)) }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    for (g in groups) {
                        item(key = "h:" + g.files.first().path) {
                            Text(
                                stringResource(R.string.cleanup_copies, g.files.size, formatSize(ctx, g.size)),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp),
                            )
                        }
                        items(g.files, key = { "f:" + it.path }) { f ->
                            CleanupFileRow(
                                file = f,
                                checked = f.path in sec.selected,
                                subtitle = (f.parent ?: "") + "\n" + formatDate(f.lastModified()),
                                trailing = null,
                                onToggle = { if (!session.toggleDup(g, f)) onKeepOne() },
                                onOpen = { vm.openFile(f) },
                            )
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Пустые папки
// ------------------------------------------------------------------------------------------------

@Composable
private fun EmptyTab(session: CleanupSession) {
    val sec = session.empty
    Column(Modifier.fillMaxSize()) {
        ChipsRow { HiddenChip(session) }
        val folders = sec.items
        when {
            sec.busy || folders == null -> Progress(stringResource(R.string.cleanup_listing, sec.done), null)
            folders.isEmpty() -> Hint(stringResource(R.string.cleanup_nothing))
            else -> {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.cleanup_empty_summary, folders.size),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { sec.selected = folders.map { it.path }.toSet() }) {
                        Text(stringResource(R.string.cleanup_select_all))
                    }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(folders, key = { it.path }) { f ->
                        CleanupFileRow(
                            file = f,
                            checked = f.path in sec.selected,
                            subtitle = f.parent ?: "",
                            trailing = null,
                            onToggle = { session.toggle(sec, f.path) },
                            onOpen = null,
                        )
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Крупные и старые
// ------------------------------------------------------------------------------------------------

@Composable
private fun LargeTab(vm: MainViewModel, session: CleanupSession) {
    val ctx = LocalContext.current
    val sec = session.large
    Column(Modifier.fillMaxSize()) {
        ChipsRow {
            Text(stringResource(R.string.cleanup_larger_than), style = MaterialTheme.typography.labelLarge)
            for (v in LARGE_SIZES) {
                FilterChip(
                    selected = session.largeMinBytes == v,
                    onClick = { session.largeMinBytes = v },
                    label = { Text(formatSize(ctx, v)) },
                )
            }
        }
        ChipsRow {
            Text(stringResource(R.string.cleanup_not_modified), style = MaterialTheme.typography.labelLarge)
            for (d in LARGE_AGES) {
                FilterChip(
                    selected = session.largeAgeDays == d,
                    onClick = { session.largeAgeDays = d },
                    label = {
                        Text(
                            when (d) {
                                0 -> stringResource(R.string.cleanup_any_age)
                                365 -> stringResource(R.string.cleanup_year)
                                else -> stringResource(R.string.cleanup_days, d)
                            }
                        )
                    },
                )
            }
            HiddenChip(session)
        }
        val files = sec.items
        when {
            sec.busy || files == null -> Progress(stringResource(R.string.cleanup_listing, sec.done), null)
            files.isEmpty() -> Hint(stringResource(R.string.cleanup_nothing))
            else -> {
                var total = 0L
                for (f in files) total += f.size
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.cleanup_large_summary, files.size, formatSize(ctx, total)),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { sec.selected = files.map { it.file.path }.toSet() }) {
                        Text(stringResource(R.string.cleanup_select_all))
                    }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(files, key = { it.file.path }) { old ->
                        CleanupFileRow(
                            file = old.file,
                            checked = old.file.path in sec.selected,
                            subtitle = (old.file.parent ?: "") + "\n" + stringResource(R.string.cleanup_modified, formatDate(old.modified)),
                            trailing = formatSize(ctx, old.size),
                            onToggle = { session.toggle(sec, old.file.path) },
                            onOpen = { vm.openFile(old.file) },
                        )
                    }
                }
            }
        }
    }
}
