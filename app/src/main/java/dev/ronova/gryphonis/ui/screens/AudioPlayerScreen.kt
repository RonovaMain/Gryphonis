/*
 * Copyright (c) 2026 Ronova
 * AudioPlayerScreen.kt is part of Gryphonis.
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

import androidx.compose.ui.focus.FocusRequester
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import dev.ronova.gryphonis.ui.tv.focusBlocked
import dev.ronova.gryphonis.ui.tv.usingRemote
import androidx.compose.ui.focus.focusRequester
import dev.ronova.gryphonis.ui.tv.rememberRemoteFocus
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import dev.ronova.gryphonis.ui.components.DragDismissBox
import dev.ronova.gryphonis.ui.components.WavySeekBar
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.media.AudioMeta
import dev.ronova.gryphonis.media.AudioMetaLoader
import dev.ronova.gryphonis.data.FileKind
import dev.ronova.gryphonis.data.toFileItem
import dev.ronova.gryphonis.media.Leveling
import dev.ronova.gryphonis.media.MusicPlayer
import dev.ronova.gryphonis.media.SleepTimer
import dev.ronova.gryphonis.media.QueueItem
import dev.ronova.gryphonis.ui.components.DeleteDialog
import dev.ronova.gryphonis.ui.components.FileThumb
import dev.ronova.gryphonis.ui.components.FileTypeBadge
import dev.ronova.gryphonis.ui.components.ReorderState
import dev.ronova.gryphonis.ui.components.rememberReorderState
import dev.ronova.gryphonis.stream.displayNameOf
import dev.ronova.gryphonis.ui.components.CoverArt
import dev.ronova.gryphonis.util.formatClock
import kotlinx.coroutines.delay
import java.io.File

/**
 * Полноэкранный плеер. Музыка играет в службе, поэтому «назад» просто сворачивает плеер
 * (останется мини-плеер и уведомление). Очередь спрятана в нижнюю шторку.
 *
 * Раскладка выбирается по размеру окна, а не по повороту: в портрете обложка сверху, а управление
 * внизу (всё помещается без прокрутки, обложка сжимается по высоте); в альбомной ориентации
 * обложка слева, а название, перемотка и кнопки — справа.
 */
@Composable
fun AudioPlayerScreen(
    path: String?,
    onBack: () -> Unit,
    onReveal: (File) -> Unit = {},
    trashDays: Int = 30,
    onDelete: (File, Boolean) -> Unit = { _, _ -> },
    onSwipedAway: () -> Unit = onBack,
) {
    // насколько вытянута очередь: 0 — видна только полоса внизу, 1 — открыта целиком
    val queuePull = rememberSaveable { mutableFloatStateOf(0f) }
    val queueOpen by remember { derivedStateOf { queuePull.floatValue > 0f } }
    var confirmDelete by remember { mutableStateOf(false) }
    var seen by remember { mutableStateOf(false) }

    val hasMedia = MusicPlayer.hasMedia
    LaunchedEffect(hasMedia) {
        if (hasMedia) seen = true else if (seen) onBack()
    }

    val currentPath = MusicPlayer.currentPath
    // «Показать в папке» есть только у файлов с телефона (не у треков из архива и с FTP)
    val revealFile = remember(currentPath) {
        currentPath?.takeIf { it.startsWith("/") }?.let { File(it) }?.takeIf { it.exists() }
    }
    val reveal: (() -> Unit)? = revealFile?.let { f -> { onReveal(f) } }
    // удалить можно только файл с телефона (трек из архива или с FTP удалять отсюда нельзя)
    val delete: (() -> Unit)? = revealFile?.let { { confirmDelete = true } }
    val meta by produceState<AudioMeta?>(null, currentPath) {
        value = currentPath?.let { AudioMetaLoader.load(it) }
    }

    var position by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            if (!dragging) position = MusicPlayer.positionMs()
            delay(300)
        }
    }

    val fallbackName = currentPath?.let { displayNameOf(it) }
        ?: (path?.let { displayNameOf(it) } ?: "")
    val title = meta?.title?.takeIf { it.isNotBlank() } ?: MusicPlayer.title ?: fallbackName
    val sub = listOfNotNull(meta?.artist ?: MusicPlayer.artist, meta?.album)
        .filter { it.isNotBlank() }
        .joinToString(" — ")
    val duration = MusicPlayer.durationMs

    val seek = SeekState(
        value = if (dragging) dragValue else position.toFloat().coerceIn(0f, (if (duration > 0) duration.toFloat() else 1f)),
        max = if (duration > 0) duration.toFloat() else 1f,
        enabled = duration > 0,
        positionMs = if (dragging) dragValue.toLong() else position,
        durationMs = duration,
        onChange = {
            dragging = true
            dragValue = it
        },
        onFinished = {
            MusicPlayer.seekTo(dragValue.toLong())
            position = dragValue.toLong()
            dragging = false
        },
    )

    // Экран лежит поверх папки: сначала сплошной фон (иначе сквозь верх градиента просвечивает список файлов),
    // и цвет содержимого задаём сами — вне Surface иконки по умолчанию чёрные и на тёмном фоне не видны.
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
    // Смахивание плеера сверху вниз закрывает (сворачивает) его: экран едет за пальцем, а если отпустить
    // раньше времени, плавно возвращается — можно передумать.
    // пока очередь вытянута, свайп вниз относится к ней, а не к плееру
    DragDismissBox(onDismiss = onSwipedAway, enabled = !queueOpen) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        MaterialTheme.colorScheme.surface,
                    )
                )
            )
    ) {
        val screenHeight = maxHeight
        val landscape = maxWidth > screenHeight
        val peek = QUEUE_HEADER + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(Modifier.fillMaxSize().focusBlocked(queueOpen)) {
            // сверху и по бокам учитываем системные вырезы, а снизу полоса «Очередь» сама уходит под навигацию
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            ) {
                if (landscape) {
                    LandscapeLayout(
                        modifier = Modifier.fillMaxSize(),
                        cover = meta?.cover,
                        title = title,
                        sub = sub,
                        seek = seek,
                        onBack = onBack,
                        onReveal = reveal,
                        onDelete = delete,
                        compact = screenHeight < 380.dp,
                    )
                } else {
                    PortraitLayout(
                        modifier = Modifier.fillMaxSize(),
                        cover = meta?.cover,
                        title = title,
                        sub = sub,
                        seek = seek,
                        onBack = onBack,
                        onReveal = reveal,
                        onDelete = delete,
                    )
                }
            }
            Spacer(Modifier.height(peek))
        }
        QueuePanel(pull = queuePull, screenHeight = screenHeight, peek = peek)
    }
    }
    }

    val toDelete = revealFile
    if (confirmDelete && toDelete != null) {
        DeleteDialog(
            files = listOf(toDelete),
            retentionDays = trashDays,
            onDismiss = { confirmDelete = false },
            onConfirm = { permanent ->
                confirmDelete = false
                onDelete(toDelete, permanent)
            },
        )
    }
}

private class SeekState(
    val value: Float,
    val max: Float,
    val enabled: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val onChange: (Float) -> Unit,
    val onFinished: () -> Unit,
)

// ------------------------------------------------------------------ раскладки

@Composable
private fun PortraitLayout(
    modifier: Modifier,
    cover: androidx.compose.ui.graphics.ImageBitmap?,
    title: String,
    sub: String,
    seek: SeekState,
    onBack: () -> Unit,
    onReveal: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    Column(modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(onBack = onBack, onReveal = onReveal, onDelete = onDelete, modifier = Modifier.padding(top = 4.dp))

        // Обложка занимает всё свободное место по высоте и никогда не выталкивает кнопки за экран
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth * 0.88f, 360.dp, maxHeight - 16.dp).coerceAtLeast(96.dp)
            CoverArt(
                cover = cover,
                iconSize = side * 0.32f,
                modifier = Modifier
                    .size(side)
                    .shadow(14.dp, RoundedCornerShape(28.dp))
                    .clip(RoundedCornerShape(28.dp)),
            )
        }

        Spacer(Modifier.height(16.dp))
        TrackInfo(title, sub, centered = true)
        Spacer(Modifier.height(10.dp))
        SeekSection(seek)
        Spacer(Modifier.height(6.dp))
        Controls(playSize = 76.dp, sideIcon = 44.dp, toggleIcon = 28.dp)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun LandscapeLayout(
    modifier: Modifier,
    cover: androidx.compose.ui.graphics.ImageBitmap?,
    title: String,
    sub: String,
    seek: SeekState,
    onBack: () -> Unit,
    onReveal: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    compact: Boolean,
) {
    Column(modifier.padding(horizontal = 16.dp)) {
        // панель сверху на всю ширину: «свернуть» — в левом углу, меню — в правом
        TopBar(onBack = onBack, onReveal = onReveal, onDelete = onDelete, modifier = Modifier.padding(top = 4.dp))
        Row(
            Modifier.weight(1f).fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // слева — обложка квадратом по доступной высоте
            BoxWithConstraints(Modifier.fillMaxHeight().weight(0.42f), contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth, maxHeight - 8.dp).coerceAtLeast(96.dp)
                CoverArt(
                    cover = cover,
                    iconSize = side * 0.32f,
                    modifier = Modifier
                        .size(side)
                        .shadow(12.dp, RoundedCornerShape(24.dp))
                        .clip(RoundedCornerShape(24.dp)),
                )
            }
            Spacer(Modifier.width(20.dp))
            // справа — название, перемотка и кнопки
            Column(
                Modifier.fillMaxHeight().weight(0.58f),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TrackInfo(title, sub, centered = false)
                Spacer(Modifier.height(if (compact) 2.dp else 12.dp))
                SeekSection(seek)
                Controls(
                    playSize = if (compact) 58.dp else 72.dp,
                    sideIcon = if (compact) 34.dp else 42.dp,
                    toggleIcon = 26.dp,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ части экрана

@Composable
private fun TopBar(
    onBack: () -> Unit,
    onReveal: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
    showTitle: Boolean = true,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var sleepDialog by remember { mutableStateOf(false) }
    var levelingDialog by remember { mutableStateOf(false) }
    if (sleepDialog) SleepTimerDialog(onDismiss = { sleepDialog = false })
    if (levelingDialog) LevelingDialog(onDismiss = { levelingDialog = false })
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = stringResource(R.string.minimize),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(32.dp),
            )
        }
        if (showTitle) {
            Text(
                stringResource(R.string.now_playing),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (onReveal != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.show_in_folder)) },
                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onReveal()
                        },
                    )
                }
                if (onDelete != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete_current_track)) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
                DropdownMenuItem(
                    text = {
                        val left = when {
                            SleepTimer.untilTrackEnd -> stringResource(R.string.sleep_timer_end_of_track)
                            SleepTimer.active -> formatClock(SleepTimer.remainingMs.toInt())
                            else -> null
                        }
                        Text(if (left != null) stringResource(R.string.sleep_timer_left, left) else stringResource(R.string.sleep_timer))
                    },
                    leadingIcon = { Icon(Icons.Rounded.Bedtime, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        sleepDialog = true
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.volume_leveling)) },
                    leadingIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null) },
                    trailingIcon = { Text(levelModeLabel(Leveling.mode), style = MaterialTheme.typography.labelSmall) },
                    onClick = {
                        menuOpen = false
                        levelingDialog = true
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.stop_and_close)) },
                    leadingIcon = { Icon(Icons.Rounded.Stop, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        MusicPlayer.stopAndClose()
                    },
                )
            }
        }
    }
}

@Composable
private fun TrackInfo(title: String, sub: String, centered: Boolean) {
    val align = if (centered) TextAlign.Center else TextAlign.Start
    val horizontal = if (centered) Alignment.CenterHorizontally else Alignment.Start
    Column(Modifier.fillMaxWidth(), horizontalAlignment = horizontal) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.fillMaxWidth().basicMarquee(),
            textAlign = align,
        )
        if (sub.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                sub,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
                textAlign = align,
            )
        }
        if (MusicPlayer.error != null) {
            Spacer(Modifier.height(8.dp))
            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.errorContainer) {
                Text(
                    stringResource(R.string.audio_error),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun SeekSection(seek: SeekState) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        WavySeekBar(
            value = seek.value,
            max = seek.max,
            enabled = seek.enabled,
            playing = MusicPlayer.playWhenReady,
            onChange = seek.onChange,
            onFinished = seek.onFinished,
            activeColor = if (seek.enabled) scheme.primary else scheme.onSurface.copy(alpha = 0.38f),
            inactiveColor = scheme.onSurface.copy(alpha = if (seek.enabled) 0.22f else 0.16f),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Text(
                formatClock(seek.positionMs.toInt()),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Text(
                formatClock(seek.durationMs.toInt()),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

/** Перемешать · назад · play/pause · вперёд · повтор. Включённые режимы подсвечены «таблеткой». */
@Composable
private fun Controls(playSize: Dp, sideIcon: Dp, toggleIcon: Dp) {
    val scheme = MaterialTheme.colorScheme
    val playFocus = rememberRemoteFocus(Unit, delayMs = 300)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToggleButton(active = MusicPlayer.shuffle, onClick = { MusicPlayer.toggleShuffle() }) {
            Icon(
                Icons.Rounded.Shuffle,
                contentDescription = stringResource(R.string.shuffle),
                tint = if (MusicPlayer.shuffle) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                modifier = Modifier.size(toggleIcon),
            )
        }
        IconButton(onClick = { MusicPlayer.previous() }, modifier = Modifier.size(sideIcon + 16.dp)) {
            Icon(
                Icons.Rounded.SkipPrevious,
                contentDescription = null,
                tint = scheme.onSurface,
                modifier = Modifier.size(sideIcon),
            )
        }
        Box(
            Modifier
                .size(playSize)
                .focusRequester(playFocus)
                .clip(CircleShape)
                .background(scheme.primary)
                .clickable { MusicPlayer.togglePlay() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (MusicPlayer.playWhenReady) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = scheme.onPrimary,
                modifier = Modifier.size(playSize * 0.58f),
            )
        }
        IconButton(onClick = { MusicPlayer.next() }, modifier = Modifier.size(sideIcon + 16.dp)) {
            Icon(
                Icons.Rounded.SkipNext,
                contentDescription = null,
                tint = scheme.onSurface,
                modifier = Modifier.size(sideIcon),
            )
        }
        val repeatOn = MusicPlayer.repeatMode != Player.REPEAT_MODE_OFF
        ToggleButton(active = repeatOn, onClick = { MusicPlayer.cycleRepeat() }) {
            Icon(
                if (MusicPlayer.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                contentDescription = stringResource(R.string.repeat),
                tint = if (repeatOn) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                modifier = Modifier.size(toggleIcon),
            )
        }
    }
}

@Composable
private fun ToggleButton(active: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

// ------------------------------------------------------------------ очередь

/** Высота «шапки» очереди: ручка и строка заголовка. */
private val QUEUE_HEADER = 68.dp

/**
 * Очередь — одна панель: полоса внизу плеера и есть её верхний край. Панель идёт за пальцем на всю высоту,
 * а отпущенная доезжает вверх или вниз с той скоростью, с которой её бросили. Нажатие открывает и закрывает.
 */
@Composable
private fun BoxScope.QueuePanel(pull: MutableFloatState, screenHeight: Dp, peek: Dp) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val remote = usingRemote()
    val top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 8.dp
    val closedY = with(density) { (screenHeight - peek).toPx() }
    val openY = with(density) { top.toPx() }
    val range = (closedY - openY).coerceAtLeast(1f)
    val rangeState = rememberUpdatedState(range)
    var job by remember { mutableStateOf<Job?>(null) }
    val visible by remember { derivedStateOf { pull.floatValue > 0f } }
    val showControls by remember { derivedStateOf { pull.floatValue > 0.5f } }

    fun dragBy(dy: Float) {
        job?.cancel()
        pull.floatValue = (pull.floatValue - dy / rangeState.value).coerceIn(0f, 1f)
    }

    fun animateTo(target: Float, velocity: Float = 0f) {
        job?.cancel()
        job = scope.launch {
            animate(
                initialValue = pull.floatValue,
                targetValue = target,
                initialVelocity = velocity,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.001f),
            ) { v, _ -> pull.floatValue = v.coerceIn(0f, 1f) }
        }
    }

    /** [velocityY] — пикселей в секунду, вниз положительная. */
    fun settle(velocityY: Float) {
        val target = when {
            velocityY < -600f -> 1f
            velocityY > 600f -> 0f
            pull.floatValue > 0.5f -> 1f
            else -> 0f
        }
        animateTo(target, -velocityY / rangeState.value)
    }

    // после поворота экрана панель не должна застыть на полпути
    LaunchedEffect(Unit) {
        if (pull.floatValue > 0f && pull.floatValue < 1f) settle(0f)
    }
    BackHandler(enabled = visible) { animateTo(0f) }

    // список, прокрученный до начала, тянет панель вниз за собой
    val nested = remember(remote) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (remote || source != NestedScrollSource.UserInput) return Offset.Zero
                if (available.y < 0f && pull.floatValue < 1f) {
                    dragBy(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (remote || source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                dragBy(available.y)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pull.floatValue >= 1f) return Velocity.Zero
                settle(available.y)
                return available
            }
        }
    }

    // затемнение плеера под панелью
    if (visible) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { alpha = pull.floatValue }
                .background(Color.Black.copy(alpha = 0.45f))
                .pointerInput(Unit) { detectTapGestures { animateTo(0f) } }
        )
    }

    // пульт: фокус переезжает на заголовок очереди при открытии и после закрытия
    val headerFocus = remember { FocusRequester() }
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(visible, remote) {
        val move = remote && (visible || wasOpen)
        if (visible) wasOpen = true
        if (move) {
            delay(350)
            runCatching { headerFocus.requestFocus() }
        }
    }
    Surface(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .offset { IntOffset(0, (closedY - range * pull.floatValue).roundToInt()) }
            .widthIn(max = 640.dp)
            .fillMaxWidth()
            .height(screenHeight - top),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = scheme.surfaceContainerHigh,
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(QUEUE_HEADER)
                    .draggable(
                        state = rememberDraggableState { dragBy(it) },
                        orientation = Orientation.Vertical,
                        onDragStopped = { settle(it) },
                    )
                    .focusRequester(headerFocus)
                    .clickable { animateTo(if (pull.floatValue > 0.5f) 0f else 1f) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(scheme.onSurfaceVariant.copy(alpha = 0.5f))
                )
                // подпись «Очередь» по мере вытягивания перетекает в заголовок со счётчиком
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    if (!showControls) {
                        Text(
                            stringResource(R.string.queue),
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                            modifier = Modifier.graphicsLayer { alpha = (1f - pull.floatValue * 2f).coerceIn(0f, 1f) },
                        )
                    } else {
                        Box(Modifier.graphicsLayer { alpha = (pull.floatValue * 2f - 1f).coerceIn(0f, 1f) }) { QueueHeader() }
                    }
                }
            }
            if (visible) QueueList(Modifier.weight(1f).nestedScroll(nested))
        }
    }
}

/**
 * Очередь — это и есть порядок воспроизведения: при включённом Shuffle здесь видно перетасованный порядок.
 * Строки можно перетаскивать за «ручку» справа: так выбирается, какой трек будет следующим.
 */
@Composable
private fun QueueList(modifier: Modifier) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (MusicPlayer.index - 1).coerceAtLeast(0))

    // локальная копия очереди: во время перетаскивания строки меняются местами сразу, а в плеер
    // уходит одна команда «переместить», когда трек отпустили
    val items = remember { mutableStateListOf<QueueItem>().apply { addAll(MusicPlayer.queue) } }
    val reorder = rememberReorderState(
        listState = listState,
        onSwap = { from, to -> items.add(to, items.removeAt(from)) },
        onFinished = { from, to -> MusicPlayer.move(from, to) },
    )
    val queue = MusicPlayer.queue
    LaunchedEffect(queue) {
        if (reorder.draggingIndex == null) {
            items.clear()
            items.addAll(queue)
        }
    }

    LazyColumn(
        modifier.fillMaxWidth(),
        state = listState,
        contentPadding = PaddingValues(bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
    ) {
        itemsIndexed(items, key = { _, q -> q.key }) { position, q ->
            val dragMod = when (position) {
                reorder.draggingIndex -> Modifier
                    .zIndex(1f)
                    .graphicsLayer { translationY = reorder.draggingOffset }
                reorder.settlingIndex -> Modifier
                    .zIndex(1f)
                    .graphicsLayer { translationY = reorder.settlingOffset.value }
                else -> Modifier.animateItem()
            }
            QueueRow(
                q = q,
                position = position,
                current = q.key == MusicPlayer.currentKey,
                dragging = position == reorder.draggingIndex,
                reorder = reorder,
                modifier = dragMod,
            )
        }
    }
}

@Composable
private fun QueueHeader() {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.queue_count, MusicPlayer.count),
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
            )
            if (MusicPlayer.shuffle) {
                Text(
                    stringResource(R.string.queue_shuffle_on),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.primary,
                )
            }
        }
        FilterChip(
            selected = MusicPlayer.shuffle,
            onClick = { MusicPlayer.toggleShuffle() },
            label = { Text(stringResource(R.string.shuffle)) },
            leadingIcon = {
                Icon(
                    Icons.Rounded.Shuffle,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            },
        )
    }
}

@Composable
private fun QueueRow(
    q: QueueItem,
    position: Int,
    current: Boolean,
    dragging: Boolean,
    reorder: ReorderState,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val fg = if (current) scheme.onPrimaryContainer else scheme.onSurface
    val bg = when {
        dragging -> scheme.surfaceContainerHighest
        current -> scheme.primaryContainer
        else -> Color.Transparent
    }
    val currentPosition by rememberUpdatedState(position)
    Row(
        modifier
            .fillMaxWidth()
            .background(bg)
            .clickable { MusicPlayer.skipTo(position) }
            .padding(start = 24.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // обложка трека (для файлов с телефона; у треков из архива и с FTP — значок ноты)
        val local = q.id.startsWith("/")
        if (local) {
            val item = remember(q.id) { File(q.id).toFileItem() }
            FileThumb(item, showThumbnail = true, modifier = Modifier.size(46.dp))
        } else {
            FileTypeBadge(FileKind.AUDIO, Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)))
        }
        Spacer(Modifier.width(14.dp))
        Text(
            q.title,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyLarge,
            color = fg,
            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
        )
        Box(
            Modifier
                .size(52.dp)
                .pointerInput(reorder) {
                    detectDragGestures(
                        onDragStart = { reorder.onDragStart(currentPosition) },
                        onDrag = { change, amount ->
                            change.consume()
                            reorder.onDrag(amount.y)
                        },
                        onDragEnd = { reorder.onDragEnd() },
                        onDragCancel = { reorder.onDragEnd() },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.DragHandle,
                contentDescription = null,
                tint = if (current) fg else scheme.onSurfaceVariant,
            )
        }
    }
}
