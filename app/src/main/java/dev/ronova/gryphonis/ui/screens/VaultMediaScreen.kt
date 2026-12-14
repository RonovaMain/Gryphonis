package dev.ronova.gryphonis.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.view.LayoutInflater
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.StopCircle
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.FileKind
import dev.ronova.gryphonis.data.kindOf
import dev.ronova.gryphonis.ui.components.DragDismissBox
import dev.ronova.gryphonis.vault.VEntry
import dev.ronova.gryphonis.vault.VaultDataSource
import dev.ronova.gryphonis.vault.Vaults
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Лента фото и видео из тома: всё расшифровывается на лету, на диск ничего не пишется. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultMediaScreen(volumeId: String, items: List<VEntry>, start: Int, onBack: () -> Unit) {
    val pager = rememberPagerState(initialPage = start) { items.size }
    var uiVisible by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    LaunchedEffect(pager.currentPage) { zoomed = false }

    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("vault_player", Context.MODE_PRIVATE) }
    var mode by remember { mutableIntStateOf(prefs.getInt("mode", MODE_FOLDER)) }
    var shuffle by remember { mutableStateOf(prefs.getBoolean("shuffle", false)) }
    // порядок перехода только по видео/музыке; при перемешивании каждый ролик выпадает один раз за круг
    val order = remember(items, shuffle) {
        val media = items.indices.filter { !isImage(items[it]) }
        if (shuffle) media.shuffled() else media
    }
    val scope = rememberCoroutineScope()
    fun step(dir: Int) {
        if (order.isEmpty()) return
        val current = pager.currentPage
        val at = order.indexOf(current)
        val target = order[(at + dir + order.size) % order.size]
        scope.launch {
            if (abs(target - current) == 1) pager.animateScrollToPage(target) else pager.scrollToPage(target)
        }
    }

    // статус-бар и панель навигации прячутся вместе с элементами управления
    val view = LocalView.current
    val window = remember(view) { view.context.activity()?.window }
    LaunchedEffect(uiVisible) {
        if (window != null) WindowCompat.getInsetsController(window, view).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (uiVisible) show(WindowInsetsCompat.Type.systemBars()) else hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(window) {
        onDispose {
            if (window != null) WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
        }
    }
    BackHandler { onBack() }

    DragDismissBox(onDismiss = onBack, enabled = !zoomed, scrim = Color.Black, minScale = 0.78f, maxCorner = 24.dp) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1, // соседние фото готовы заранее
            pageSpacing = 12.dp,
            key = { items[it].path },
        ) { page ->
            val e = items[page]
            if (isImage(e)) {
                VaultImagePage(
                    volumeId, e,
                    isCurrent = pager.currentPage == page,
                    onZoomedChange = { if (pager.currentPage == page) zoomed = it },
                    onTap = { uiVisible = !uiVisible },
                )
            } else if (pager.settledPage == page) {
                VaultVideoPage(
                    volumeId, e,
                    uiVisible = uiVisible,
                    mode = mode,
                    shuffle = shuffle,
                    single = order.size <= 1,
                    onToggleUi = { uiVisible = !uiVisible },
                    onHideUi = { uiVisible = false },
                    onMode = { mode = (mode + 1) % 3; prefs.edit().putInt("mode", mode).apply() },
                    onShuffle = { shuffle = !shuffle; prefs.edit().putBoolean("shuffle", shuffle).apply() },
                    onPrevious = { step(-1) },
                    onNext = { step(1) },
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.PlayCircle, contentDescription = null, tint = Color.White)
                }
            }
        }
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
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }
}

/** Фото целиком расшифровывается в оперативную память. */
private fun readAll(volumeId: String, path: String): ByteBuffer =
    Vaults.openReader(volumeId, path).use { r ->
        if (r.size > 150L * 1024 * 1024) throw IOException("File is too large")
        val a = ByteArray(r.size.toInt())
        var p = 0
        while (p < a.size) {
            val n = r.readAt(p.toLong(), a, p, a.size - p)
            if (n <= 0) throw IOException("Corrupted file")
            p += n
        }
        ByteBuffer.wrap(a)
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
        value = withContext(Dispatchers.IO) { runCatching { readAll(volumeId, e.path) } }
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
private fun VaultVideoPage(
    volumeId: String,
    e: VEntry,
    uiVisible: Boolean,
    mode: Int,
    shuffle: Boolean,
    single: Boolean,
    onToggleUi: () -> Unit,
    onHideUi: () -> Unit,
    onMode: () -> Unit,
    onShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val ctx = LocalContext.current
    val errorFormat = stringResource(R.string.vault_error_detail, "%s")
    var view by remember { mutableStateOf<PlayerView?>(null) }
    val player = remember(volumeId, e.path) {
        ExoPlayer.Builder(ctx)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build().apply {
                val source = ProgressiveMediaSource.Factory { VaultDataSource(volumeId, e.path) }
                    .createMediaSource(MediaItem.fromUri("vault://media/" + Uri.encode(e.name)))
                setMediaSource(source)
                prepare()
                playWhenReady = true
            }
    }
    var playing by remember { mutableStateOf(true) }
    var ended by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val currentMode by rememberUpdatedState(mode)
    val next by rememberUpdatedState(onNext)
    LaunchedEffect(player, mode, single) {
        // единственный ролик в режиме «повтор папки» просто крутится по кругу
        player.repeatMode = if (mode == MODE_ONE || (mode == MODE_FOLDER && single)) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
            duration = player.duration.coerceAtLeast(0L)
            delay(250)
        }
    }
    LaunchedEffect(uiVisible, playing, drag != null) {
        if (uiVisible && playing && drag == null) {
            delay(3500)
            onHideUi()
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                playing = playWhenReady
            }

            override fun onPlaybackStateChanged(state: Int) {
                ended = state == Player.STATE_ENDED
                if (ended && currentMode == MODE_FOLDER) next()
            }

            override fun onPlayerError(error: PlaybackException) {
                view?.setCustomErrorMessage(errorFormat.replace("%s", error.errorCodeName))
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            view?.player = null
            player.release()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { c ->
                (LayoutInflater.from(c).inflate(R.layout.vault_player, null) as PlayerView).apply {
                    keepScreenOn = true
                    view = this
                }
            },
            update = { it.player = player },
            modifier = Modifier.fillMaxSize(),
        )
        // прозрачный слой: тап прячет панели, свайп уходит в ленту
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onToggleUi() } })
        if (uiVisible) Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.6f))
                .navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Slider(
                value = drag ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                onValueChange = { drag = it },
                onValueChangeFinished = {
                    drag?.let { player.seekTo((it * duration).toLong()) }
                    drag = null
                },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(time(position), color = Color.White)
                Text(
                    stringResource(
                        when (mode) {
                            MODE_ONE -> R.string.vault_repeat_one
                            MODE_STOP -> R.string.vault_play_once
                            else -> R.string.vault_repeat_folder
                        }
                    ),
                    color = Color.White,
                )
                Text(time(duration), color = Color.White)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Control(Icons.Rounded.Shuffle, if (shuffle) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.5f), onClick = onShuffle)
                Control(Icons.Rounded.SkipPrevious, onClick = onPrevious)
                Control(Icons.Rounded.Replay10) { player.seekTo(player.currentPosition - 10_000) }
                Control(if (playing && !ended) Icons.Rounded.PauseCircle else Icons.Rounded.PlayCircle, size = 48) {
                    if (ended) {
                        player.seekTo(0)
                        player.play()
                    } else if (playing) player.pause() else player.play()
                }
                Control(Icons.Rounded.Forward10) { player.seekTo(player.currentPosition + 10_000) }
                Control(Icons.Rounded.SkipNext, onClick = onNext)
                Control(
                    when (mode) {
                        MODE_ONE -> Icons.Rounded.RepeatOne
                        MODE_STOP -> Icons.Rounded.StopCircle
                        else -> Icons.Rounded.Repeat
                    },
                    onClick = onMode,
                )
            }
        }
    }
}

@Composable
private fun Control(icon: ImageVector, tint: Color = Color.White, size: Int = 28, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size((size + 16).dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size.dp))
    }
}

private fun time(ms: Long): String {
    val t = ms / 1000
    return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60) else "%02d:%02d".format(t / 60, t % 60)
}

private const val MODE_FOLDER = 0
private const val MODE_ONE = 1
private const val MODE_STOP = 2

private fun isImage(e: VEntry) = kindOf(false, e.name.substringAfterLast('.', "").lowercase()) == FileKind.IMAGE

private fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
