/*
 * Copyright (c) 2026 Ronova
 * AnalyzerScreen.kt is part of Gryphonis.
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

import dev.ronova.gryphonis.ui.tv.remoteCombinedClickable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.AnalysisResult
import dev.ronova.gryphonis.data.Analyzer
import dev.ronova.gryphonis.data.FileKind
import dev.ronova.gryphonis.ui.MainViewModel
import dev.ronova.gryphonis.ui.components.DeleteDialog
import dev.ronova.gryphonis.ui.components.FileThumb
import dev.ronova.gryphonis.ui.components.FolderIcon
import dev.ronova.gryphonis.ui.components.kindAccent
import dev.ronova.gryphonis.ui.theme.GryphTheme
import androidx.compose.ui.graphics.lerp
import dev.ronova.gryphonis.util.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Цвет типа в диаграмме. В фирменной теме — свой цвет у каждого типа, в однотонных — оттенки
 * одного акцентного цвета (светлее/темнее), чтобы полоса читалась, но «радуги» не было.
 */
@Composable
private fun kindColor(kind: FileKind): Color {
    if (GryphTheme.extras.rainbow) return kindAccent(kind)
    val base = MaterialTheme.colorScheme.primary
    val bg = MaterialTheme.colorScheme.surface
    val steps = when (kind) {
        FileKind.IMAGE -> 0.00f
        FileKind.VIDEO -> 0.22f
        FileKind.AUDIO -> 0.44f
        FileKind.TEXT -> 0.62f
        FileKind.ARCHIVE -> -0.20f
        FileKind.PDF -> -0.38f
        FileKind.APK -> 0.78f
        FileKind.DOC -> -0.55f
        else -> 0f
    }
    return when {
        kind == FileKind.OTHER || kind == FileKind.FOLDER -> MaterialTheme.colorScheme.outline
        steps >= 0f -> lerp(base, bg, steps * 0.75f)
        else -> lerp(base, Color.Black, -steps)
    }
}

@Composable
private fun kindLabel(kind: FileKind): String = stringResource(
    when (kind) {
        FileKind.IMAGE -> R.string.kind_images
        FileKind.VIDEO -> R.string.kind_video
        FileKind.AUDIO -> R.string.kind_audio
        FileKind.TEXT -> R.string.kind_text
        FileKind.ARCHIVE -> R.string.kind_archives
        FileKind.PDF -> R.string.kind_pdf
        FileKind.APK -> R.string.kind_apk
        FileKind.DOC -> R.string.kind_docs
        else -> R.string.kind_other
    }
)

/** Результат последнего анализа: чтобы при возврате из просмотра файла не сканировать папку заново. */
private object AnalysisCache {
    private var path: String? = null
    private var version: Int = -1
    private var value: AnalysisResult? = null

    @Synchronized
    fun get(path: String, version: Int): AnalysisResult? =
        if (this.path == path && this.version == version) value else null

    @Synchronized
    fun put(path: String, version: Int, result: AnalysisResult) {
        this.path = path
        this.version = version
        this.value = result
    }
}

/**
 * Анализ места. Можно заходить в подпапки (анализ продолжается внутри), а долгим нажатием
 * выбирать папки и файлы и удалять их прямо отсюда.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AnalyzerScreen(vm: MainViewModel, path: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val version by vm.fsVersion.collectAsStateWithLifecycle()

    // Папка и стек возврата хранятся «сохраняемо»: когда поверх анализа открывают файл (музыку, текст, видео)
    // и потом возвращаются назад, экран остаётся в той же папке, а не прыгает в начало.
    var currentPath by rememberSaveable(path) { mutableStateOf(path) }
    var stackPaths by rememberSaveable(path) { mutableStateOf(listOf<String>()) }
    val current = remember(currentPath) { File(currentPath) }
    var scanned by remember(path) { mutableIntStateOf(0) }
    var result by remember(path) { mutableStateOf<AnalysisResult?>(AnalysisCache.get(currentPath, version)) }
    var selected by remember(path) { mutableStateOf(setOf<String>()) }
    var deleteTargets by remember { mutableStateOf<List<File>?>(null) }

    // перечитываем при заходе в папку и после любого удаления/копирования
    LaunchedEffect(currentPath, version) {
        // результат только что закрытой папки лежит в кэше — повторно не сканируем
        val cached = AnalysisCache.get(currentPath, version)
        if (cached != null) {
            result = cached
            return@LaunchedEffect
        }
        result = null
        scanned = 0
        val fresh = withContext(Dispatchers.IO) {
            Analyzer.analyze(current, { isActive }) { scanned = it }
        }
        AnalysisCache.put(currentPath, version, fresh)
        result = fresh
    }

    fun goInto(folder: File) {
        stackPaths = stackPaths + currentPath
        currentPath = folder.absolutePath
        selected = emptySet()
    }

    fun goBack() {
        when {
            selected.isNotEmpty() -> selected = emptySet()
            stackPaths.isNotEmpty() -> {
                currentPath = stackPaths.last()
                stackPaths = stackPaths.dropLast(1)
                selected = emptySet()
            }
            else -> onBack()
        }
    }

    fun toggle(p: String) {
        selected = if (p in selected) selected - p else selected + p
    }

    BackHandler { goBack() }

    Scaffold(
        topBar = {
            if (selected.isNotEmpty()) {
                TopAppBar(
                    title = { Text(selected.size.toString()) },
                    navigationIcon = {
                        IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Rounded.Close, contentDescription = null) }
                    },
                    actions = {
                        IconButton(onClick = { deleteTargets = selected.map { File(it) } }) {
                            Icon(Icons.Rounded.Delete, contentDescription = null)
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(stringResource(R.string.tool_analyzer))
                            Text(
                                current.absolutePath,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { goBack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) }
                    },
                    actions = {
                        IconButton(onClick = { vm.openCleanup(currentPath) }) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = stringResource(R.string.tool_cleanup))
                        }
                    },
                )
            }
        },
    ) { padding ->
        val res = result
        if (res == null) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.analyzer_scanning, scanned), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            val anySelected = selected.isNotEmpty()
            LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                item {
                    Text(formatSize(ctx, res.totalBytes), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        stringResource(R.string.analyzer_files, res.totalFiles),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    // сегментированная полоса по типам
                    val kinds = res.byKind.entries.filter { it.value.bytes > 0 }.sortedByDescending { it.value.bytes }
                    if (kinds.isNotEmpty() && res.totalBytes > 0) {
                        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
                            for (e in kinds) {
                                Box(
                                    Modifier
                                        .weight((e.value.bytes.toFloat() / res.totalBytes).coerceAtLeast(0.01f))
                                        .fillMaxHeight()
                                        .background(kindColor(e.key))
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        for (e in kinds) {
                            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(12.dp).clip(RoundedCornerShape(6.dp)).background(kindColor(e.key)))
                                Spacer(Modifier.width(10.dp))
                                Text(kindLabel(e.key), modifier = Modifier.weight(1f))
                                Text(
                                    formatSize(ctx, e.value.bytes) + "  (" + e.value.count + ")",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }

                if (res.folders.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(20.dp))
                        Text(stringResource(R.string.analyzer_folders), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Text(
                            stringResource(R.string.analyzer_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(res.folders, key = { "f:" + it.first.path }) { (folder, size) ->
                        val isSel = folder.absolutePath in selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent)
                                .remoteCombinedClickable(
                                    onClick = { if (anySelected) toggle(folder.absolutePath) else goInto(folder) },
                                    onLongClick = { toggle(folder.absolutePath) },
                                )
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FolderIcon(Modifier.size(36.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Box(
                                    Modifier
                                        .padding(top = 4.dp)
                                        .fillMaxWidth(if (res.totalBytes > 0) (size.toFloat() / res.totalBytes).coerceIn(0.02f, 1f) else 0.02f)
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(formatSize(ctx, size), style = MaterialTheme.typography.bodySmall)
                            if (anySelected) {
                                Checkbox(checked = isSel, onCheckedChange = null)
                            } else {
                                IconButton(onClick = {
                                    vm.openDir(folder)
                                    vm.pop()
                                }) {
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                if (res.largest.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(20.dp))
                        Text(stringResource(R.string.analyzer_largest), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    items(res.largest, key = { "l:" + it.path }) { item ->
                        val isSel = item.path in selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent)
                                .remoteCombinedClickable(
                                    onClick = { if (anySelected) toggle(item.path) else vm.openFile(item.file) },
                                    onLongClick = { toggle(item.path) },
                                )
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FileThumb(item, showThumbnail = false, modifier = Modifier.size(36.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    item.file.parent ?: "",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(formatSize(ctx, item.size), style = MaterialTheme.typography.bodySmall)
                            if (anySelected) {
                                Checkbox(checked = isSel, onCheckedChange = null)
                            } else {
                                IconButton(onClick = {
                                    item.file.parentFile?.let { vm.openDir(it) }
                                    vm.pop()
                                }) {
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
}
