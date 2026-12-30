/*
 * Copyright (c) 2026 Ronova
 * VaultMediaScreen.kt is part of Gryphonis.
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

import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onKeyEvent
import dev.ronova.gryphonis.ui.tv.PhotoStage
import dev.ronova.gryphonis.ui.tv.rememberRemoteFocus
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.ui.PlayerView
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.FileKind
import dev.ronova.gryphonis.data.kindOf
import dev.ronova.gryphonis.ui.components.DragDismissBox
import dev.ronova.gryphonis.vault.VEntry
import dev.ronova.gryphonis.vault.VaultDataSource
import dev.ronova.gryphonis.vault.Vaults
import dev.ronova.gryphonis.vault.readWhole
import java.nio.ByteBuffer
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Фото листаются свайпом; видео и музыка идут в плеере, где переход только кнопками. */
@Composable
fun VaultMediaScreen(volumeId: String, items: List<VEntry>, start: Int, onBack: () -> Unit) {
    BackHandler { onBack() }
    val first = items[start]
    if (kindOf(false, first.name.substringAfterLast('.', "").lowercase()) == FileKind.IMAGE) {
        VaultPhotos(volumeId, items, start, onBack)
    } else {
        VaultPlayer(volumeId, items, start)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultPhotos(volumeId: String, items: List<VEntry>, start: Int, onBack: () -> Unit) {
    val pager = rememberPagerState(initialPage = start) { items.size }
    var uiVisible by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    LaunchedEffect(pager.currentPage) { zoomed = false }
    val stageFocus = rememberRemoteFocus(Unit, delayMs = 250)
    val barFocus = remember { FocusRequester() }
    SystemBars(uiVisible)
    DragDismissBox(onDismiss = onBack, enabled = !zoomed, scrim = Color.Black, minScale = 0.78f, maxCorner = 24.dp) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
            pageSpacing = 12.dp,
            key = { items[it].path },
        ) { page ->
            VaultImagePage(
                volumeId, items[page],
                isCurrent = pager.currentPage == page,
                onZoomedChange = { if (pager.currentPage == page) zoomed = it },
                onTap = { uiVisible = !uiVisible },
            )
        }
        PhotoStage(pager, uiVisible, { uiVisible = it }, stageFocus, barFocus)
        if (uiVisible) {
            TopAppBar(
                title = { Text(items[pager.currentPage].name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) } },
                actions = { Text("${pager.currentPage + 1} / ${items.size}", modifier = Modifier.padding(end = 16.dp)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.6f),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
                modifier = Modifier.align(Alignment.TopCenter).focusRequester(barFocus).focusGroup().onKeyEvent {
                    val down = it.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
                    if (down) runCatching { stageFocus.requestFocus() }
                    down
                },
            )
        }
    }
}

@Composable
private fun VaultImagePage(
    volumeId: String,
    e: VEntry,
    isCurrent: Boolean,
    onZoomedChange: (Boolean) -> Unit,
    onTap: () -> Unit,
) {
    val data by produceState<Result<ByteBuffer>?>(null, volumeId, e.path) {
        value = withContext(Dispatchers.IO) { runCatching { Vaults.openReader(volumeId, e.path).use { ByteBuffer.wrap(it.readWhole()) } } }
    }
    val buffer = data?.getOrNull()
    if (buffer != null) {
        ZoomableImagePage(buffer, e.name, isCurrent, onZoomedChange, onTap)
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val error = data?.exceptionOrNull()
            if (error == null) CircularProgressIndicator(color = Color.White)
            else Text(stringResource(R.string.vault_error_detail, error.message ?: error.javaClass.simpleName), color = Color.White)
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VaultPlayer(volumeId: String, items: List<VEntry>, start: Int) {
    val ctx = LocalContext.current
    val activity = ctx.activity()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val prefs = remember { ctx.getSharedPreferences("vault_player", Context.MODE_PRIVATE) }
    val errorFormat = stringResource(R.string.vault_error_detail, "%s")
    var controls by remember { mutableStateOf(true) }
    var title by remember { mutableStateOf(items[start].name) }
    var error by remember { mutableStateOf<String?>(null) }
    val player = remember {
        ExoPlayer.Builder(ctx)
            .setSeekBackIncrementMs(5_000)
            .setSeekForwardIncrementMs(5_000)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build().apply {
                val factory = ProgressiveMediaSource.Factory { VaultDataSource(volumeId) }
                val sources = items.map {
                    val uri = Uri.Builder().scheme("vault").authority("media").appendPath(it.name)
                        .appendQueryParameter("p", it.path).build()
                    factory.createMediaSource(MediaItem.Builder().setMediaId(it.name).setUri(uri).build())
                }
                setMediaSources(sources, start, C.TIME_UNSET)
                repeatMode = prefs.getInt("repeat", Player.REPEAT_MODE_ALL)
                shuffleModeEnabled = prefs.getBoolean("shuffle", false)
                pauseAtEndOfMediaItems = repeatMode == Player.REPEAT_MODE_OFF
                if (shuffleModeEnabled) reshuffle()
                prepare()
                play()
            }
    }
    DisposableEffect(player) {
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                title = mediaItem?.mediaId.orEmpty()
                error = null
                if (player.playbackState == Player.STATE_IDLE) player.prepare() // после ошибки
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                player.pauseAtEndOfMediaItems = repeatMode == Player.REPEAT_MODE_OFF
                prefs.edit().putInt("repeat", repeatMode).apply()
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                prefs.edit().putBoolean("shuffle", shuffleModeEnabled).apply()
                if (shuffleModeEnabled) player.reshuffle() // каждое включение — новый порядок
            }

            override fun onPlayerError(e: PlaybackException) {
                error = errorFormat.replace("%s", e.errorCodeName)
            }
        })
        onDispose {
            player.release()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }
    SystemBars(controls)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { c ->
                (LayoutInflater.from(c).inflate(R.layout.vault_player, null) as PlayerView).apply {
                    keepScreenOn = true
                    setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { controls = it == View.VISIBLE })
                    // «назад» всегда переключает ролик, а не перематывает в начало
                    this.player = object : ForwardingPlayer(player) {
                        override fun seekToPrevious() = seekToPreviousMediaItem()
                    }
                    showController()
                    isFocusable = true
                    postDelayed({ requestFocus() }, 300)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        error?.let { Text(it, color = Color.White, modifier = Modifier.align(Alignment.TopCenter).padding(top = 120.dp)) }
        if (controls) Row(
            Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.5f)).statusBarsPadding().padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = {
                activity?.requestedOrientation =
                    if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }) { Icon(Icons.Rounded.ScreenRotation, contentDescription = stringResource(R.string.rotate), tint = Color.White) }
        }
    }
}

/**
 * Новый случайный порядок: текущий ролик остаётся первым, все остальные перемешиваются за ним.
 * Без этого ExoPlayer при повторном включении shuffle возвращает прежний порядок.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private fun ExoPlayer.reshuffle() {
    val count = mediaItemCount
    if (count < 2) return
    val current = currentMediaItemIndex
    val oldNext = currentTimeline.getNextWindowIndex(current, Player.REPEAT_MODE_OFF, true)
    val rest = (0 until count).filter { it != current }.shuffled().toMutableList()
    // следующий ролик не должен совпасть с прежним, иначе кажется, что порядок не изменился
    if (rest.size > 1 && rest[0] == oldNext) rest[0] = rest[1].also { rest[1] = rest[0] }
    setShuffleOrder(DefaultShuffleOrder((listOf(current) + rest).toIntArray(), Random.nextLong()))
}

/** Статус-бар и панель навигации прячутся вместе с элементами управления. */
@Composable
private fun SystemBars(visible: Boolean) {
    val view = LocalView.current
    val window = remember(view) { view.context.activity()?.window }
    LaunchedEffect(visible) {
        if (window != null) WindowCompat.getInsetsController(window, view).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (visible) show(WindowInsetsCompat.Type.systemBars()) else hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(window) {
        onDispose {
            if (window != null) WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

private fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
