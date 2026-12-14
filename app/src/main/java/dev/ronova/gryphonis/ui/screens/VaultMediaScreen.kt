package dev.ronova.gryphonis.ui.screens

import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import androidx.activity.compose.BackHandler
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Лента фото и видео из тома: всё расшифровывается на лету, на диск ничего не пишется. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultMediaScreen(volumeId: String, items: List<VEntry>, start: Int, onBack: () -> Unit) {
    val pager = rememberPagerState(initialPage = start) { items.size }
    var uiVisible by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    LaunchedEffect(pager.currentPage) {
        zoomed = false
        uiVisible = true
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
            if (kindOf(false, e.name.substringAfterLast('.', "").lowercase()) == FileKind.IMAGE) {
                VaultImagePage(
                    volumeId, e,
                    isCurrent = pager.currentPage == page,
                    onZoomedChange = { if (pager.currentPage == page) zoomed = it },
                    onTap = { uiVisible = !uiVisible },
                )
            } else if (pager.settledPage == page) {
                VaultVideoPage(volumeId, e) { uiVisible = it }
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
private fun VaultVideoPage(volumeId: String, e: VEntry, onControls: (Boolean) -> Unit) {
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
    DisposableEffect(player) {
        val listener = object : Player.Listener {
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
    AndroidView(
        factory = { c ->
            (LayoutInflater.from(c).inflate(R.layout.vault_player, null) as PlayerView).apply {
                keepScreenOn = true
                setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { onControls(it == View.VISIBLE) })
                view = this
            }
        },
        update = { it.player = player },
        modifier = Modifier.fillMaxSize(),
    )
}
