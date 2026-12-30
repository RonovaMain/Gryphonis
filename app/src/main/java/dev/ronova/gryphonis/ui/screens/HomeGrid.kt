/*
 * Copyright (c) 2026 Ronova
 * HomeGrid.kt is part of Gryphonis.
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

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.offset
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.HomeLayout
import dev.ronova.gryphonis.data.HomeTile
import dev.ronova.gryphonis.data.TrashItem
import dev.ronova.gryphonis.ui.MainViewModel
import dev.ronova.gryphonis.ui.Screen
import dev.ronova.gryphonis.ui.components.FolderIcon
import dev.ronova.gryphonis.util.StorageRoot
import dev.ronova.gryphonis.util.StorageUtil
import dev.ronova.gryphonis.util.formatSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.max

private val TileShape = RoundedCornerShape(16.dp)

private class HomeData(
    val roots: List<StorageRoot>,
    val quick: List<File>,
    val bookmarks: List<File>,
    val trash: List<TrashItem>,
)

/** Состояние перетаскивания плитки в режиме настройки. Все координаты — в системе окна. */
private class DragState {
    var id by mutableStateOf<String?>(null)
    var pos by mutableStateOf(Offset.Zero)
    var grab by mutableStateOf(Offset.Zero)
    val rects = mutableStateMapOf<String, Rect>()
    var lastSwap = 0L
}

/**
 * Главный экран. Плитки лежат в сетке из двух клеток: плитка занимает одну клетку (половина ширины)
 * или две (вся ширина). Пользователь собирает экран сам: меняет плитки местами, меняет размер, убирает
 * ненужные и возвращает их обратно — всё это в режиме настройки (меню ⋮ → «Настроить главный экран»).
 * Плитку внутренней памяти убрать нельзя.
 */
@Composable
fun HomeContent(
    vm: MainViewModel,
    roots: List<StorageRoot>,
    bookmarkPaths: Set<String>,
    trash: List<TrashItem>,
    quickEnabled: Boolean,
    quickPaths: List<String>?,
    saved: List<HomeTile>?,
    editing: Boolean,
) {
    val density = LocalDensity.current
    val quick = remember(quickEnabled, quickPaths) {
        if (quickEnabled) StorageUtil.resolveQuick(quickPaths) else emptyList()
    }
    val bookmarks = remember(bookmarkPaths) {
        bookmarkPaths.map { File(it) }.filter { it.isDirectory }.sortedBy { it.name.lowercase() }
    }
    val data = HomeData(roots, quick, bookmarks, trash)

    val primaryId = roots.firstOrNull()?.let { HomeLayout.storageId(it.dir.path) }
    val available = remember(roots, quickEnabled) {
        buildList {
            roots.forEach { add(HomeLayout.storageId(it.dir.path)) }
            add(HomeLayout.RECENT)
            add(HomeLayout.TRASH)
            if (quickEnabled) add(HomeLayout.QUICK)
            add(HomeLayout.BOOKMARKS)
            add(HomeLayout.FTP_SERVER)
            add(HomeLayout.FTP_CLIENT)
            add(HomeLayout.ANALYZER)
            add(HomeLayout.VAULT)
            add(HomeLayout.SETTINGS)
        }
    }
    val availableSet = remember(available) { available.toSet() }
    val resolved = remember(saved, available, primaryId) { HomeLayout.resolve(saved, available, primaryId) }

    // рабочая копия раскладки на время настройки: правки видны сразу, а на диск уходят по завершении жеста
    val work = remember(editing) { mutableStateListOf<HomeTile>().also { if (editing) it.addAll(resolved) } }
    fun commit() = vm.setHomeLayout(work.toList())

    fun hasContent(id: String) = when (id) {
        HomeLayout.QUICK -> quick.isNotEmpty()
        HomeLayout.BOOKMARKS -> bookmarks.isNotEmpty()
        else -> true
    }

    val shown: List<HomeTile> =
        if (editing) work.filter { it.visible && it.id in availableSet }
        else resolved.filter { it.visible && it.id in availableSet && hasContent(it.id) }
    val hidden: List<HomeTile> =
        if (editing) work.filter { !it.visible && it.id in availableSet } else emptyList()

    val scroll = rememberScrollState()
    val drag = remember { DragState() }
    var viewport by remember { mutableStateOf(Rect.Zero) }

    // Пока плитку тащат, она меняется местами с той, на которую её навели. Если увели ниже последней — в конец.
    fun checkSwap() {
        val id = drag.id ?: return
        val now = System.currentTimeMillis()
        if (now - drag.lastSwap < 140) return
        val p = drag.pos
        val vis = work.filter { it.visible && it.id in availableSet }
        val from = work.indexOfFirst { it.id == id }
        if (from < 0) return
        val target = vis.firstOrNull { it.id != id && drag.rects[it.id]?.contains(p) == true }
        if (target != null) {
            val to = work.indexOfFirst { it.id == target.id }
            if (to >= 0 && to != from) {
                work.add(to, work.removeAt(from))
                drag.lastSwap = now
            }
        } else {
            val last = vis.lastOrNull()
            val lastRect = last?.let { drag.rects[it.id] }
            if (last != null && last.id != id && lastRect != null && p.y > lastRect.bottom) {
                val to = work.indexOfFirst { it.id == last.id }
                if (to >= 0) {
                    work.add(to, work.removeAt(from))
                    drag.lastSwap = now
                }
            }
        }
    }
    val checkSwapState = rememberUpdatedState({ checkSwap() })

    // у края экрана тащимая плитка сама прокручивает список
    LaunchedEffect(drag.id) {
        if (drag.id == null) return@LaunchedEffect
        val zone = with(density) { 80.dp.toPx() }
        while (isActive) {
            val y = drag.pos.y
            val dy = when {
                y < viewport.top + zone -> -((viewport.top + zone - y) / zone).coerceIn(0f, 1f) * 22f
                y > viewport.bottom - zone -> ((y - (viewport.bottom - zone)) / zone).coerceIn(0f, 1f) * 22f
                else -> 0f
            }
            if (dy != 0f) {
                scroll.scrollBy(dy)
                checkSwapState.value()
            }
            delay(16)
        }
    }

    fun removeTile(id: String) {
        val i = work.indexOfFirst { it.id == id }
        if (i >= 0) {
            work[i] = work[i].copy(visible = false)
            commit()
        }
    }

    fun addTile(id: String) {
        val i = work.indexOfFirst { it.id == id }
        if (i >= 0) {
            val t = work.removeAt(i)
            work.add(t.copy(visible = true))
            commit()
        }
    }

    fun resizeTile(id: String) {
        val i = work.indexOfFirst { it.id == id }
        if (i >= 0) {
            work[i] = work[i].copy(span = if (work[i].span >= 2) 1 else 2)
            commit()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { viewport = it.boundsInRoot() }
            .verticalScroll(scroll)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)
    ) {
        if (editing) {
            Text(
                stringResource(R.string.home_edit_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }

        TileFlow(spans = shown.map { it.span }, modifier = Modifier.fillMaxWidth()) {
            for (t in shown) {
                key(t.id) {
                    if (editing) {
                        EditableTile(
                            id = t.id,
                            span = t.span,
                            removable = t.id != primaryId,
                            drag = drag,
                            onDragMove = { checkSwapState.value() },
                            onDragEnd = { commit() },
                            onRemove = { removeTile(t.id) },
                            onResize = { resizeTile(t.id) },
                        ) { TileBody(t.id, t.span, true, vm, data) }
                    } else {
                        Box(Modifier.fillMaxSize()) { TileBody(t.id, t.span, false, vm, data) }
                    }
                }
            }
        }

        if (editing) {
            Text(
                stringResource(R.string.home_edit_hidden),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 24.dp, bottom = 8.dp),
            )
            if (hidden.isEmpty()) {
                Text(
                    stringResource(R.string.home_edit_hidden_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            } else {
                TileFlow(spans = hidden.map { it.span }, modifier = Modifier.fillMaxWidth()) {
                    for (t in hidden) {
                        key(t.id) {
                            HiddenTile(onAdd = { addTile(t.id) }) { TileBody(t.id, t.span, true, vm, data) }
                        }
                    }
                }
            }
        }
    }
}

/** Сброс к стандартной раскладке (кнопка в меню режима настройки). */
fun resetHomeLayout(vm: MainViewModel) = vm.setHomeLayout(null)

// ---------------------------------------------------------------------- сетка

/**
 * Сетка в две клетки. Плитка шириной 2 занимает строку целиком, две плитки шириной 1 встают рядом.
 * Плитки одной строки всегда одной высоты, независимо от подписей и языка.
 */
@Composable
private fun TileFlow(spans: List<Int>, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val gap = 8.dp.roundToPx()
        val maxW = constraints.maxWidth
        val colW = ((maxW - gap) / 2).coerceAtLeast(0)

        val rows = ArrayList<List<Int>>()
        var cur = ArrayList<Int>()
        for (i in measurables.indices) {
            if (spans.getOrElse(i) { 1 } >= 2) {
                if (cur.isNotEmpty()) {
                    rows.add(cur)
                    cur = ArrayList()
                }
                rows.add(listOf(i))
            } else {
                cur.add(i)
                if (cur.size == 2) {
                    rows.add(cur)
                    cur = ArrayList()
                }
            }
        }
        if (cur.isNotEmpty()) rows.add(cur)

        val placeables = arrayOfNulls<Placeable>(measurables.size)
        val xs = IntArray(measurables.size)
        val ys = IntArray(measurables.size)
        var y = 0
        for ((r, row) in rows.withIndex()) {
            if (r > 0) y += gap
            var rowH = 0
            for (i in row) {
                val w = if (spans.getOrElse(i) { 1 } >= 2) maxW else colW
                rowH = max(rowH, measurables[i].minIntrinsicHeight(w))
            }
            for ((k, i) in row.withIndex()) {
                val w = if (spans.getOrElse(i) { 1 } >= 2) maxW else colW
                placeables[i] = measurables[i].measure(Constraints.fixed(w, rowH))
                xs[i] = if (k == 0) 0 else colW + gap
                ys[i] = y
            }
            y += rowH
        }
        layout(maxW, y) {
            for (i in placeables.indices) placeables[i]?.place(xs[i], ys[i])
        }
    }
}

/** Плавно двигает плитку на новое место, когда сетка перестраивается. */
private fun Modifier.animatePlacement(enabled: Boolean): Modifier = composed {
    val scope = rememberCoroutineScope()
    var targetOffset by remember { mutableStateOf<IntOffset?>(null) }
    val animatable = remember { mutableStateOf<Animatable<IntOffset, AnimationVector2D>?>(null) }
    this
        .onPlaced { targetOffset = it.positionInParent().round() }
        .offset {
            val t = targetOffset ?: return@offset IntOffset.Zero
            val a = animatable.value ?: Animatable(t, IntOffset.VectorConverter).also { animatable.value = it }
            if (!enabled) {
                // тащимую плитку ведёт палец, анимация ей не нужна
                if (a.targetValue != t || a.value != t) scope.launch { a.snapTo(t) }
                return@offset IntOffset.Zero
            }
            if (a.targetValue != t) {
                scope.launch { a.animateTo(t, spring(stiffness = Spring.StiffnessMediumLow)) }
            }
            a.value - t
        }
}

// ---------------------------------------------------------------------- режим настройки

@Composable
private fun EditableTile(
    id: String,
    span: Int,
    removable: Boolean,
    drag: DragState,
    onDragMove: () -> Unit,
    onDragEnd: () -> Unit,
    onRemove: () -> Unit,
    onResize: () -> Unit,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val moveState = rememberUpdatedState(onDragMove)
    val endState = rememberUpdatedState(onDragEnd)
    val dragging = drag.id == id

    Box(
        Modifier
            .zIndex(if (dragging) 1f else 0f)
            // порядок важен: жест стоит снаружи графического слоя, поэтому смещение плитки под пальцем
            // не сбивает расчёт движения пальца
            .pointerInput(id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        val r = drag.rects[id]
                        if (r != null) {
                            drag.id = id
                            drag.grab = offset
                            drag.pos = r.topLeft + offset
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        drag.pos += amount
                        moveState.value()
                    },
                    onDragEnd = {
                        drag.id = null
                        endState.value()
                    },
                    onDragCancel = {
                        drag.id = null
                        endState.value()
                    },
                )
            }
            .onGloballyPositioned { c ->
                val p = c.positionInRoot()
                val r = Rect(p.x, p.y, p.x + c.size.width, p.y + c.size.height)
                if (drag.rects[id] != r) drag.rects[id] = r
            }
            .animatePlacement(enabled = !dragging)
            .graphicsLayer {
                if (drag.id == id) {
                    val r = drag.rects[id]
                    if (r != null) {
                        translationX = drag.pos.x - drag.grab.x - r.left
                        translationY = drag.pos.y - drag.grab.y - r.top
                    }
                    scaleX = 1.04f
                    scaleY = 1.04f
                    shadowElevation = 24f
                    shape = TileShape
                    clip = false
                }
            }
    ) {
        // сверху оставляем полосу под кнопки, чтобы они не закрывали содержимое плитки
        Box(Modifier.fillMaxSize().padding(top = 38.dp)) { content() }
        Box(
            Modifier
                .matchParentSize()
                .border(2.dp, scheme.primary.copy(alpha = if (dragging) 1f else 0.6f), TileShape)
        )
        Row(
            Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            EditBadge(
                icon = if (span >= 2) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                description = stringResource(R.string.home_tile_resize),
                container = scheme.secondaryContainer,
                tint = scheme.onSecondaryContainer,
                onClick = onResize,
            )
            if (removable) {
                EditBadge(
                    icon = Icons.Rounded.Remove,
                    description = stringResource(R.string.home_tile_remove),
                    container = scheme.errorContainer,
                    tint = scheme.onErrorContainer,
                    onClick = onRemove,
                )
            }
        }
    }
}

/** Убранная плитка в нижнем меню: пунктирная рамка и «+», который возвращает её на экран. */
@Composable
private fun HiddenTile(onAdd: () -> Unit, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val line = scheme.outline
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                drawRoundRect(
                    color = line,
                    cornerRadius = CornerRadius(16.dp.toPx()),
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f)),
                    ),
                )
            }
    ) {
        Box(Modifier.fillMaxSize().padding(top = 38.dp).alpha(0.55f)) { content() }
        Row(Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 6.dp)) {
            EditBadge(
                icon = Icons.Rounded.Add,
                description = stringResource(R.string.home_tile_add),
                container = scheme.primaryContainer,
                tint = scheme.onPrimaryContainer,
                onClick = onAdd,
            )
        }
    }
}

@Composable
private fun EditBadge(icon: ImageVector, description: String, container: Color, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(container)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(18.dp))
    }
}

// ---------------------------------------------------------------------- содержимое плиток

@Composable
private fun TileBody(id: String, span: Int, editing: Boolean, vm: MainViewModel, data: HomeData) {
    val ctx = LocalContext.current
    when {
        HomeLayout.isStorage(id) -> {
            val root = data.roots.firstOrNull { HomeLayout.storageId(it.dir.path) == id }
            if (root != null) {
                val free = if (root.total > 0) stringResource(R.string.free_of, formatSize(ctx, root.free), formatSize(ctx, root.total)) else null
                StorageTile(root, free, span, editing) { vm.openDir(root.dir) }
            }
        }
        id == HomeLayout.RECENT -> InfoTile(
            Icons.Rounded.History,
            stringResource(R.string.home_recent),
            stringResource(R.string.home_recent_sub),
            span,
            editing,
        ) { vm.openRecent() }
        id == HomeLayout.TRASH -> InfoTile(
            Icons.Rounded.Delete,
            stringResource(R.string.home_trash),
            if (data.trash.isEmpty()) {
                stringResource(R.string.trash_empty_short)
            } else {
                stringResource(R.string.trash_summary, data.trash.size, formatSize(ctx, data.trash.sumOf { it.size }))
            },
            span,
            editing,
        ) { vm.push(Screen.Trash) }
        id == HomeLayout.QUICK -> QuickTile(data.quick, span, editing) { vm.openDir(it) }
        id == HomeLayout.BOOKMARKS -> BookmarksTile(data.bookmarks, span, editing, onOpen = { vm.openDir(it) }, onToggle = { vm.toggleBookmark(it) })
        id == HomeLayout.FTP_SERVER -> ToolTile(Icons.Rounded.Dns, stringResource(R.string.tool_ftp_server), span, editing) { vm.push(Screen.FtpServer) }
        id == HomeLayout.FTP_CLIENT -> ToolTile(Icons.Rounded.Cloud, stringResource(R.string.tool_ftp_client), span, editing) { vm.push(Screen.Remote) }
        id == HomeLayout.ANALYZER -> ToolTile(Icons.Rounded.PieChart, stringResource(R.string.tool_analyzer), span, editing) { vm.openAnalyzer() }
        id == HomeLayout.VAULT -> ToolTile(Icons.Rounded.Lock, stringResource(R.string.vault_title), span, editing) { vm.openVault() }
        id == HomeLayout.SETTINGS -> ToolTile(Icons.Rounded.Settings, stringResource(R.string.tool_settings), span, editing) { vm.push(Screen.Settings) }
    }
}

/** Карточка плитки на всю клетку. В режиме настройки нажатия отключены (плитку можно только двигать). */
@Composable
private fun TileCard(
    editing: Boolean,
    onClick: (() -> Unit)?,
    container: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = container)
    if (onClick != null && !editing) {
        Card(onClick = onClick, modifier = Modifier.fillMaxSize(), shape = TileShape, colors = colors, content = content)
    } else {
        Card(modifier = Modifier.fillMaxSize(), shape = TileShape, colors = colors, content = content)
    }
}

@Composable
private fun StorageTile(root: StorageRoot, free: String?, span: Int, editing: Boolean, onClick: () -> Unit) {
    val icon = if (root.removable) Icons.Rounded.SdCard else Icons.Rounded.Storage
    val scheme = MaterialTheme.colorScheme
    TileCard(editing, onClick, scheme.surfaceContainer) {
        @Composable
        fun info(modifier: Modifier) {
            Column(modifier) {
                Text(root.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (root.total > 0) {
                    val used = (root.total - root.free).coerceAtLeast(0)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { (used.toFloat() / root.total.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        free ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (span >= 2) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(16.dp))
                info(Modifier.weight(1f))
            }
        } else {
            Column(Modifier.padding(16.dp)) {
                Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(32.dp))
                Spacer(Modifier.height(10.dp))
                info(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun InfoTile(icon: ImageVector, title: String, sub: String, span: Int, editing: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    TileCard(editing, onClick, scheme.surfaceContainer) {
        if (span >= 2) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = scheme.onSurfaceVariant)
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(32.dp))
                Spacer(Modifier.height(10.dp))
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ToolTile(icon: ImageVector, title: String, span: Int, editing: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    TileCard(editing, onClick, scheme.secondaryContainer) {
        if (span >= 2) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = scheme.onSecondaryContainer)
                Spacer(Modifier.width(16.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSecondaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Icon(icon, contentDescription = null, tint = scheme.onSecondaryContainer)
                Spacer(Modifier.height(10.dp))
                // две строки резервируются всегда: «Подключиться к FTP» переносится, «FTP-сервер» нет,
                // но плитки при этом остаются одинаковыми по высоте
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSecondaryContainer,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun QuickTile(folders: List<File>, span: Int, editing: Boolean, onOpen: (File) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    TileCard(editing, null, scheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Text(
                stringResource(R.string.home_quick),
                style = MaterialTheme.typography.titleSmall,
                color = scheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
            if (folders.isEmpty()) {
                Text(
                    stringResource(R.string.home_tile_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState(), enabled = !editing)
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    for (f in folders) {
                        Column(
                            Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = !editing) { onOpen(f) }
                                .padding(10.dp)
                                .width(72.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            FolderIcon(Modifier.size(48.dp))
                            Spacer(Modifier.height(4.dp))
                            Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarksTile(
    folders: List<File>,
    span: Int,
    editing: Boolean,
    onOpen: (File) -> Unit,
    onToggle: (File) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    TileCard(editing, null, scheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Text(
                stringResource(R.string.home_bookmarks),
                style = MaterialTheme.typography.titleSmall,
                color = scheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
            if (folders.isEmpty()) {
                Text(
                    stringResource(R.string.home_tile_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            for (f in folders) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !editing) { onOpen(f) }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FolderIcon(Modifier.size(if (span >= 2) 40.dp else 32.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (span >= 2) {
                            Text(
                                f.absolutePath,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (span >= 2) {
                        IconButton(onClick = { onToggle(f) }, enabled = !editing) {
                            Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = scheme.primary)
                        }
                    }
                }
            }
        }
    }
}
