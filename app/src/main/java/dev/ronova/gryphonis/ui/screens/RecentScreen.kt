/*
 * Copyright (c) 2026 Ronova
 * RecentScreen.kt is part of Gryphonis.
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

import android.text.format.DateUtils
import android.text.format.DateFormat as DateFormatPattern
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import java.text.SimpleDateFormat
import java.util.Locale
import dev.ronova.gryphonis.ui.tv.remoteCombinedClickable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import dev.ronova.gryphonis.ui.tv.TouchRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.FileItem
import dev.ronova.gryphonis.data.FileKind
import dev.ronova.gryphonis.data.RecentFile
import dev.ronova.gryphonis.ui.MainViewModel
import dev.ronova.gryphonis.ui.components.DeleteDialog
import dev.ronova.gryphonis.ui.components.FileThumb
import dev.ronova.gryphonis.ui.components.NowPlaying
import dev.ronova.gryphonis.ui.components.PropertiesDialog
import dev.ronova.gryphonis.ui.components.nowPlayingOf
import dev.ronova.gryphonis.util.StorageRoot
import dev.ronova.gryphonis.util.formatSize
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.TimeZone

private const val DAY_MS = 86_400_000L
private const val HOUR_MS = 3_600_000L

private val PERIOD_DAYS = intArrayOf(1, 3, 7, 30)

private enum class KindFilter(val label: Int, val kinds: Set<FileKind>?) {
    ALL(R.string.recent_kind_all, null),
    IMAGES(R.string.recent_kind_images, setOf(FileKind.IMAGE)),
    VIDEO(R.string.recent_kind_video, setOf(FileKind.VIDEO)),
    AUDIO(R.string.recent_kind_audio, setOf(FileKind.AUDIO)),
    DOCS(R.string.recent_kind_docs, setOf(FileKind.PDF, FileKind.DOC, FileKind.TEXT)),
    ARCHIVES(R.string.recent_kind_archives, setOf(FileKind.ARCHIVE)),
    APK(R.string.recent_kind_apk, setOf(FileKind.APK)),
}

private fun periodLabel(days: Int): Int = when (days) {
    1 -> R.string.recent_period_1
    3 -> R.string.recent_period_3
    7 -> R.string.recent_period_7
    else -> R.string.recent_period_30
}

/**
 * Только что появившиеся файлы: скачанные, снятые, скопированные. Файлы можно открыть, выделить (удалить,
 * поделиться, копировать/переместить) и перейти к ним в папке — там файл прокручивается в видимую область и подсвечивается.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecentScreen(vm: MainViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val all by vm.recentAll.collectAsStateWithLifecycle()
    val scanning by vm.recentScanning.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val roots by vm.roots.collectAsStateWithLifecycle()
    val fsVersion by vm.fsVersion.collectAsStateWithLifecycle()

    var periodIndex by rememberSaveable { mutableStateOf(1) }
    var filterIndex by rememberSaveable { mutableStateOf(0) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var moreOpen by remember { mutableStateOf(false) }
    var deleteTargets by remember { mutableStateOf<List<File>?>(null) }
    var propsTarget by remember { mutableStateOf<FileItem?>(null) }
    // раскрытые карточки: остаются раскрытыми после просмотра файла
    var expanded by rememberSaveable { mutableStateOf(arrayListOf<String>()) }

    LaunchedEffect(Unit) { vm.scanRecent() }
    // после удаления/переноса файлы пропадают из списка сразу, без нового долгого поиска
    LaunchedEffect(fsVersion) { if (fsVersion > 0) vm.pruneRecent() }

    val days = PERIOD_DAYS[periodIndex]
    val filter = KindFilter.entries[filterIndex]
    val now = remember(all) { System.currentTimeMillis() }
    val shown = remember(all, days, filter, now) {
        all.filter { r ->
            r.appeared >= now - days * DAY_MS && (filter.kinds == null || r.item.kind in filter.kinds)
        }
    }
    // выбранное, чего в списке уже нет, из выбора убираем
    LaunchedEffect(shown) { selected = selected.filter { p -> shown.any { it.item.path == p } }.toSet() }

    val selectionMode = selected.isNotEmpty()
    val chosen = shown.filter { it.item.path in selected }.map { it.item }
    val single = chosen.singleOrNull()

    BackHandler(enabled = selectionMode) { selected = emptySet() }

    fun requestDelete() {
        val files = chosen.map { it.file }
        if (files.isEmpty()) return
        if (settings.confirmDelete) {
            deleteTargets = files
        } else {
            selected = emptySet()
            vm.deleteFiles(files, false)
        }
    }

    Scaffold(
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = { Text(selected.size.toString()) },
                    navigationIcon = {
                        IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Rounded.Close, contentDescription = null) }
                    },
                    actions = {
                        IconButton(onClick = { selected = shown.map { it.item.path }.toSet() }) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = null)
                        }
                        IconButton(onClick = {
                            if (vm.copyFiles(chosen.map { it.file }, cut = false, hintOpenFolder = true)) {
                                selected = emptySet()
                                onBack()
                            }
                        }) { Icon(Icons.Rounded.ContentCopy, contentDescription = null) }
                        IconButton(onClick = {
                            if (vm.copyFiles(chosen.map { it.file }, cut = true, hintOpenFolder = true)) {
                                selected = emptySet()
                                onBack()
                            }
                        }) { Icon(Icons.Rounded.ContentCut, contentDescription = null) }
                        IconButton(onClick = { requestDelete() }) { Icon(Icons.Rounded.Delete, contentDescription = null) }
                        Box {
                            IconButton(onClick = { moreOpen = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = null) }
                            DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                                if (single != null) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.show_in_folder)) },
                                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                                        onClick = {
                                            moreOpen = false
                                            selected = emptySet()
                                            vm.revealInFolder(single.file)
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_share)) },
                                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                    onClick = {
                                        moreOpen = false
                                        vm.share(chosen.map { it.file })
                                    },
                                )
                                if (single != null) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_properties)) },
                                        leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                                        onClick = {
                                            moreOpen = false
                                            propsTarget = single
                                        },
                                    )
                                }
                            }
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text(stringResource(R.string.home_recent)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) }
                    },
                    actions = {
                        IconButton(onClick = { vm.scanRecent() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.menu_refresh))
                        }
                    },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            // период
            LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                items(PERIOD_DAYS.size) { i ->
                    FilterChip(
                        selected = periodIndex == i,
                        onClick = { periodIndex = i },
                        label = { Text(stringResource(periodLabel(PERIOD_DAYS[i]))) },
                    )
                }
            }
            // тип файлов
            LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                items(KindFilter.entries.size) { i ->
                    FilterChip(
                        selected = filterIndex == i,
                        onClick = { filterIndex = i },
                        label = { Text(stringResource(KindFilter.entries[i].label)) },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            if (shown.isNotEmpty()) {
                Text(
                    stringResource(R.string.recent_summary, shown.size, formatSize(ctx, shown.sumOf { it.item.size })),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            TouchRefreshBox(
                isRefreshing = scanning,
                onRefresh = { vm.scanRecent() },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                if (shown.isEmpty()) {
                    // LazyColumn, чтобы жест «потянуть вниз» работал и в пустом списке
                    LazyColumn(Modifier.fillMaxSize()) {
                        item {
                            Box(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                                    Icon(
                                        Icons.Rounded.History,
                                        contentDescription = null,
                                        modifier = Modifier.size(64.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        stringResource(if (scanning) R.string.recent_searching else R.string.recent_empty),
                                        textAlign = TextAlign.Center,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (!scanning) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            stringResource(R.string.recent_empty_hint),
                                            textAlign = TextAlign.Center,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val pool = remember(shown) { shown.map { it.item } }
                    // одна карточка — файлы из одной папки за один день; порядок по самому свежему файлу
                    val groups = remember(shown) {
                        shown.groupBy { "${dayIndex(it.appeared)}:${it.item.file.parent.orEmpty()}" }.toList()
                    }
                    fun toggle(path: String) {
                        selected = if (path in selected) selected - path else selected + path
                    }
                    fun tap(rf: RecentFile) {
                        if (selectionMode) toggle(rf.item.path) else vm.openFrom(rf.item, pool)
                    }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                        groups.forEach { (key, files) ->
                            val single = files.size == 1
                            val open = !single && key in expanded
                            item(key = "head:$key") {
                                GroupHeader(
                                    newest = files.first(),
                                    count = files.size,
                                    now = now,
                                    roots = roots,
                                    open = open,
                                    expandable = !single,
                                    onClick = {
                                        when {
                                            selectionMode && single -> toggle(files.first().item.path)
                                            single -> vm.revealInFolder(files.first().item.file)
                                            else -> expanded = ArrayList(if (open) expanded - key else expanded + key)
                                        }
                                    },
                                    // долгое нажатие на заголовок — выбрать или снять всю группу
                                    onLong = {
                                        val paths = files.map { it.item.path }.toSet()
                                        selected = if (selected.containsAll(paths)) selected - paths else selected + paths
                                    },
                                )
                            }
                            if (single || open) {
                                itemsIndexed(files, key = { _, rf -> rf.item.path }) { i, rf ->
                                    val isSel = rf.item.path in selected
                                    RecentRow(
                                        modifier = Modifier.animateItem().cardPart(last = i == files.lastIndex),
                                        recent = rf,
                                        selected = isSel,
                                        selectionMode = selectionMode,
                                        showThumb = settings.showThumbnails,
                                        onClick = { tap(rf) },
                                        onLong = { toggle(rf.item.path) },
                                        onReveal = { vm.revealInFolder(rf.item.file) },
                                    )
                                }
                            } else {
                                item(key = "preview:$key") {
                                    PreviewGrid(
                                        modifier = Modifier.animateItem().cardPart(last = true),
                                        files = files,
                                        selected = selected,
                                        showThumb = settings.showThumbnails,
                                        onClick = { tap(it) },
                                        onLong = { toggle(it.item.path) },
                                        onMore = { expanded = ArrayList(expanded + key) },
                                    )
                                }
                            }
                        }
                    }
                }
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
                selected = emptySet()
                vm.deleteFiles(targets, permanent)
            },
        )
    }
    propsTarget?.let { target -> PropertiesDialog(target) { propsTarget = null } }
}

// ---------------------------------------------------------------------- parts

/** Кусок общей карточки: карточка собирается из отдельных элементов списка, чтобы большие группы не тормозили. */
@Composable
private fun Modifier.cardPart(first: Boolean = false, last: Boolean = false): Modifier {
    val top = if (first) 22.dp else 0.dp
    val bottom = if (last) 22.dp else 0.dp
    return this
        .fillMaxWidth()
        .padding(start = 12.dp, end = 12.dp, top = if (first) 10.dp else 0.dp)
        .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
        .background(MaterialTheme.colorScheme.surfaceContainer)
}

/** Заголовок карточки: «Папка | когда» и число файлов. */
@Composable
private fun GroupHeader(
    newest: RecentFile,
    count: Int,
    now: Long,
    roots: List<StorageRoot>,
    open: Boolean,
    expandable: Boolean,
    onClick: () -> Unit,
    onLong: () -> Unit,
) {
    val dir = newest.item.file.parentFile
    val folder = roots.firstOrNull { it.dir == dir }?.name ?: dir?.name.orEmpty()
    val age = now - newest.appeared
    val whenText = when {
        // свежее — «10 минут назад»
        age in 0 until HOUR_MS -> DateUtils.getRelativeTimeSpanString(newest.appeared, now, DateUtils.MINUTE_IN_MILLIS).toString()
        dayIndex(now) == dayIndex(newest.appeared) -> stringResource(R.string.recent_today)
        dayIndex(now) - dayIndex(newest.appeared) == 1L -> stringResource(R.string.recent_yesterday)
        else -> remember(newest.appeared) {
            SimpleDateFormat(DateFormatPattern.getBestDateTimePattern(Locale.getDefault(), "dMMM"), Locale.getDefault())
                .format(Date(newest.appeared))
        }
    }
    val turn by animateFloatAsState(if (open) 90f else 0f, label = "chevron")
    Row(
        Modifier
            .cardPart(first = true)
            .remoteCombinedClickable(onClick = onClick, onLongClick = onLong)
            .padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$folder  |  $whenText",
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            pluralStringResource(R.plurals.recent_items, count, count),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.graphicsLayer { rotationZ = if (expandable) turn else 0f },
        )
    }
}

/** Свёрнутая карточка: миниатюры (не больше двух рядов), на последней — «+N» для остальных. */
@Composable
private fun PreviewGrid(
    modifier: Modifier,
    files: List<RecentFile>,
    selected: Set<String>,
    showThumb: Boolean,
    onClick: (RecentFile) -> Unit,
    onLong: (RecentFile) -> Unit,
    onMore: () -> Unit,
) {
    BoxWithConstraints(modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
        val columns = (maxWidth / 80.dp).toInt().coerceIn(3, 10)
        val limit = columns * 2
        val visible = files.take(limit)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            visible.chunked(columns).forEachIndexed { row, chunk ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    chunk.forEachIndexed { col, rf ->
                        val hidden = if (row * columns + col == limit - 1) files.size - limit else 0
                        PreviewCell(
                            modifier = Modifier.weight(1f),
                            item = rf.item,
                            selected = rf.item.path in selected,
                            more = hidden,
                            showThumb = showThumb,
                            onClick = { if (hidden > 0) onMore() else onClick(rf) },
                            onLong = { onLong(rf) },
                        )
                    }
                    repeat(columns - chunk.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun PreviewCell(
    modifier: Modifier,
    item: FileItem,
    selected: Boolean,
    more: Int,
    showThumb: Boolean,
    onClick: () -> Unit,
    onLong: () -> Unit,
) {
    // у фото миниатюра говорит сама за себя, остальным файлам нужна подпись с именем
    val named = item.kind != FileKind.IMAGE || !showThumb
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .remoteCombinedClickable(onClick = onClick, onLongClick = onLong),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            FileThumb(item, showThumb, Modifier.fillMaxSize())
            if (more > 0) {
                Box(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center,
                ) { Text("+${more + 1}", color = Color.White, style = MaterialTheme.typography.titleMedium) }
            }
            if (selected) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)))
                Checkbox(checked = true, onCheckedChange = null, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp))
            }
        }
        if (named) {
            Text(
                item.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentRow(
    modifier: Modifier,
    recent: RecentFile,
    selected: Boolean,
    selectionMode: Boolean,
    showThumb: Boolean,
    onClick: () -> Unit,
    onLong: () -> Unit,
    onReveal: () -> Unit,
) {
    val ctx = LocalContext.current
    val item = recent.item
    val np = if (item.kind == FileKind.AUDIO) nowPlayingOf(item.path) else NowPlaying.NONE
    val time = remember(recent.appeared) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(recent.appeared)) }
    Row(
        modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent)
            .remoteCombinedClickable(onClick = onClick, onLongClick = onLong)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileThumb(item, showThumb, Modifier.size(44.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
                color = if (np != NowPlaying.NONE) MaterialTheme.colorScheme.primary else Color.Unspecified,
                fontWeight = if (np != NowPlaying.NONE) FontWeight.SemiBold else null,
            )
            Text(
                formatSize(ctx, item.size) + "  •  " + time,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selectionMode) {
            Checkbox(checked = selected, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
        } else {
            IconButton(onClick = onReveal) {
                Icon(
                    Icons.Rounded.FolderOpen,
                    contentDescription = stringResource(R.string.show_in_folder),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Номер календарного дня (в часовом поясе устройства): по нему файлы группируются под заголовки «Сегодня», «Вчера»... */
private fun dayIndex(ms: Long): Long = (ms + TimeZone.getDefault().getOffset(ms)) / DAY_MS
