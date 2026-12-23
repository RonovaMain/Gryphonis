package dev.ronova.gryphonis.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import dev.ronova.gryphonis.ui.tv.focusBlocked
import dev.ronova.gryphonis.ui.tv.rememberRemoteFocus
import dev.ronova.gryphonis.ui.tv.isTelevision
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.TransferManager
import dev.ronova.gryphonis.media.MusicPlayer
import dev.ronova.gryphonis.ui.components.FolderIcon
import dev.ronova.gryphonis.ui.components.HashDialog
import dev.ronova.gryphonis.ui.components.MiniPlayer
import dev.ronova.gryphonis.ui.components.PermissionDialog
import dev.ronova.gryphonis.ui.components.TransferDialog
import dev.ronova.gryphonis.ui.components.TransferPill
import dev.ronova.gryphonis.ui.components.FolderPickBar
import dev.ronova.gryphonis.ui.components.ShareSaveBar
import dev.ronova.gryphonis.ui.components.VaultDeleteOfferDialog
import dev.ronova.gryphonis.ui.screens.VaultAddScreen
import dev.ronova.gryphonis.ui.screens.VaultBrowseScreen
import dev.ronova.gryphonis.ui.screens.VaultHomeScreen
import dev.ronova.gryphonis.ui.screens.VaultSettingsScreen
import dev.ronova.gryphonis.vault.Vaults
import android.view.WindowManager
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material.icons.rounded.Unarchive
import dev.ronova.gryphonis.ui.components.ZipChoiceDialog
import dev.ronova.gryphonis.ui.components.ZipPasswordDialog
import dev.ronova.gryphonis.ui.screens.AnalyzerScreen
import dev.ronova.gryphonis.ui.screens.ArchiveScreen
import dev.ronova.gryphonis.ui.screens.AudioPlayerScreen
import dev.ronova.gryphonis.ui.screens.BatchRenameScreen
import dev.ronova.gryphonis.ui.screens.BrowserScreen
import dev.ronova.gryphonis.ui.screens.CleanupScreen
import dev.ronova.gryphonis.ui.screens.FtpServerScreen
import dev.ronova.gryphonis.ui.screens.HistoryScreen
import dev.ronova.gryphonis.ui.screens.ImageViewerScreen
import dev.ronova.gryphonis.ui.screens.OnboardingHost
import dev.ronova.gryphonis.ui.screens.QuickAccessScreen
import dev.ronova.gryphonis.ui.screens.RecentScreen
import dev.ronova.gryphonis.ui.screens.RemoteScreen
import dev.ronova.gryphonis.ui.screens.SettingsScreen
import dev.ronova.gryphonis.ui.screens.TextViewerScreen
import dev.ronova.gryphonis.ui.screens.TrashScreen
import dev.ronova.gryphonis.ui.screens.VideoPlayerScreen
import dev.ronova.gryphonis.util.StorageUtil

private data class OverlayState(val screen: Screen?, val depth: Int)

/** Полноэкранные просмотрщики контента: мини-плеер поверх них не нужен. */
private fun Screen?.isViewer(): Boolean =
    this is Screen.Image || this is Screen.VaultMedia || this is Screen.Video || this is Screen.Text || this is Screen.Audio

/** Возвращает функцию, которая запрашивает доступ к файлам (экран настроек на Android 11+). */
@Composable
fun rememberStorageRequester(onResult: () -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onResult() }
    return remember(ctx, launcher) {
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                StorageUtil.openAllFilesSettings(ctx)
            } else {
                launcher.launch(
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    )
                )
            }
        }
    }
}

@Composable
fun GryphonisRoot(vm: MainViewModel) {
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val transfer by TransferManager.state.collectAsStateWithLifecycle()
    val transferHidden by TransferManager.hidden.collectAsStateWithLifecycle()
    val zipTarget by vm.zipTarget.collectAsStateWithLifecycle()
    val hash by vm.hashResult.collectAsStateWithLifecycle()
    val requestAccess = rememberStorageRequester { vm.refreshAccess() }

    // Чтобы уведомление-плеер показывалось на Android 13+, один раз просим разрешение на уведомления.
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(MusicPlayer.hasMedia) {
        if (MusicPlayer.hasMedia && !askedNotifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askedNotifications = true
            val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Операцию можно убрать в фон: прогресс тогда виден в уведомлении, поэтому просим разрешение на них.
    val hideTransfer = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        TransferManager.hide()
    }

    LaunchedEffect(Unit) { vm.events.collect { snackbar.showSnackbar(it) } }

    val settings by vm.settings.collectAsStateWithLifecycle()

    // Состояние экранов поверх проводника (папка в анализе и в архиве, прокрутка списков) сохраняется,
    // пока экран открыт: когда поверх него открывают файл и потом возвращаются, он выглядит как раньше.
    val stateHolder = rememberSaveableStateHolder()
    val overlayKeys = vm.overlays.mapIndexed { i, s -> "$i:${s.hashCode()}" }
    val knownKeys = remember { mutableSetOf<String>() }
    LaunchedEffect(overlayKeys) {
        val live = overlayKeys.toSet()
        for (k in knownKeys - live) stateHolder.removeState(k)
        knownKeys.clear()
        knownKeys.addAll(live)
    }

    // Мини-плеер живёт только в обычном интерфейсе (проводник и служебные экраны).
    // Поверх просмотрщиков (фото, видео, текст, сам плеер) он не показывается.
    val top = vm.overlays.lastOrNull()
    val showMini = vm.hasAccess && MusicPlayer.hasMedia && !top.isViewer()
    // «Поделиться → Gryphonis»: панель выбора папки видна в проводнике, пока присланное ждёт сохранения
    val share = vm.incomingShare
    val showShareBar = share != null && vm.hasAccess && vm.overlays.isEmpty()
    val shareDir by vm.currentDir.collectAsStateWithLifecycle()
    // извлечение из сейфа: та же панель выбора папки
    val vaultExport = vm.vaultExport
    val showVaultBar = vaultExport != null && vm.hasAccess && vm.overlays.isEmpty()
    // пока сейф открыт — запрет скриншотов и размытая миниатюра в списке недавних приложений
    val openedVolumes by Vaults.opened.collectAsStateWithLifecycle()
    val vaultPrefs by Vaults.prefs.collectAsStateWithLifecycle()
    val vaultOpen = openedVolumes.isNotEmpty() && vaultPrefs.blockScreenshots
    val rootCtx = LocalContext.current
    DisposableEffect(vaultOpen) {
        val window = rootCtx.findFragmentActivity()?.window
        if (vaultOpen) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (vaultOpen) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().focusBlocked(vm.tutorialVisible)) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(if (showMini || showShareBar || showVaultBar) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier)
            ) {
                if (!vm.hasAccess) {
                    PermissionScreen(onGrant = requestAccess)
                } else {
                    Box(Modifier.fillMaxSize().focusBlocked(vm.overlays.isNotEmpty())) { BrowserScreen(vm) }
                    BackHandler(enabled = vm.overlays.isNotEmpty()) { vm.pop() }
                    // Экраны поверх проводника выезжают справа и уходят обратно плавно
                    AnimatedContent(
                        targetState = OverlayState(vm.overlays.lastOrNull(), vm.overlays.size),
                        transitionSpec = {
                            if (targetState.depth >= initialState.depth) {
                                ContentTransform(
                                    targetContentEnter = slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 5 } +
                                        fadeIn(tween(240)),
                                    initialContentExit = ExitTransition.None,
                                    targetContentZIndex = 1f,
                                    sizeTransform = null,
                                )
                            } else {
                                ContentTransform(
                                    targetContentEnter = EnterTransition.None,
                                    initialContentExit = slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 5 } +
                                        fadeOut(tween(220)),
                                    targetContentZIndex = -1f,
                                    sizeTransform = null,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                        label = "overlay",
                    ) { state ->
                        val screen = state.screen
                        if (screen != null) stateHolder.SaveableStateProvider("${state.depth - 1}:${screen.hashCode()}") {
                          val screenFocus = rememberRemoteFocus(screen, delayMs = 100, enabled = !vm.tutorialVisible)
                          Box(Modifier.fillMaxSize().pointerInput(Unit) {}.focusRequester(screenFocus).focusGroup()) {
                            when (screen) {
                                is Screen.Settings -> SettingsScreen(vm, onBack = { vm.pop() })
                                is Screen.Vault -> VaultHomeScreen(vm)
                                is Screen.VaultAdd -> VaultAddScreen(vm)
                                is Screen.VaultSettings -> VaultSettingsScreen(vm)
                                is Screen.VaultBrowse -> VaultBrowseScreen(vm, screen.volumeId)
                                is Screen.VaultMedia -> dev.ronova.gryphonis.ui.screens.VaultMediaScreen(screen.volumeId, screen.items, screen.start, onBack = { vm.pop() })
                                is Screen.FtpServer -> FtpServerScreen(vm, onBack = { vm.pop() })
                                is Screen.Remote -> RemoteScreen(vm, onBack = { vm.pop() })
                                is Screen.Trash -> TrashScreen(vm, onBack = { vm.pop() })
                                is Screen.Recent -> RecentScreen(vm, onBack = { vm.pop() })
                                is Screen.History -> HistoryScreen(vm, onBack = { vm.pop() })
                                is Screen.QuickAccess -> QuickAccessScreen(vm, onBack = { vm.pop() })
                                is Screen.Archive -> ArchiveScreen(vm, screen.path, onBack = { vm.pop() })
                                is Screen.Analyzer -> AnalyzerScreen(
                                    vm = vm,
                                    path = screen.path,
                                    onBack = { vm.pop() },
                                )
                                is Screen.Cleanup -> CleanupScreen(vm, screen.path, onBack = { vm.pop() })
                                is Screen.BatchRename -> BatchRenameScreen(vm, screen.paths, onBack = { vm.pop() })
                                is Screen.Text -> TextViewerScreen(screen.path, screen.queue, onBack = { vm.pop() })
                                is Screen.Image -> ImageViewerScreen(screen.path, screen.queue, onBack = { vm.pop() })
                                is Screen.Audio -> AudioPlayerScreen(
                                    path = screen.path,
                                    onBack = { vm.pop() },
                                    onReveal = { vm.revealInFolder(it) },
                                    trashDays = settings.trashDays,
                                    onDelete = { file, permanent ->
                                        // сначала убираем трек из очереди (плеер отпускает файл), потом удаляем сам файл
                                        MusicPlayer.removeCurrent()
                                        vm.deleteFiles(listOf(file), permanent)
                                    },
                                )
                                is Screen.Video -> VideoPlayerScreen(
                                    startPath = screen.path,
                                    queue = screen.queue,
                                    onBack = { vm.pop() },
                                    onOpenWith = { vm.openExternalRef(it) },
                                )
                            }
                          }
                        }
                    }
                }

                SnackbarHost(
                    hostState = snackbar,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 80.dp),
                )
            }

            AnimatedVisibility(
                visible = showVaultBar && !showShareBar,
                enter = slideInVertically(tween(250)) { it } + fadeIn(tween(250)),
                exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200)),
            ) {
                val list = vaultExport?.items ?: emptyList()
                FolderPickBar(
                    icon = Icons.Rounded.Unarchive,
                    title = stringResource(R.string.vault_extract_title),
                    summary = if (list.size == 1) list.first().name else stringResource(R.string.share_bar_count, list.size) + " — " + list.joinToString(", ") { it.name },
                    currentDir = shareDir,
                    saveLabel = stringResource(R.string.vault_extract_here),
                    onCancel = { vm.cancelVaultExport() },
                    onSave = { vm.saveVaultExportHere() },
                    modifier = if (showMini) Modifier else Modifier.navigationBarsPadding(),
                )
            }

            AnimatedVisibility(
                visible = showShareBar,
                enter = slideInVertically(tween(250)) { it } + fadeIn(tween(250)),
                exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200)),
            ) {
                ShareSaveBar(
                    items = share ?: emptyList(),
                    currentDir = shareDir,
                    onCancel = { vm.cancelShare() },
                    onSave = { vm.saveShareHere() },
                    modifier = if (showMini) Modifier else Modifier.navigationBarsPadding(),
                )
            }

            AnimatedVisibility(
                visible = showMini,
                enter = slideInVertically(tween(250)) { it } + fadeIn(tween(250)),
                exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200)),
            ) {
                MiniPlayer(
                    onOpen = { vm.showPlayer() },
                    modifier = Modifier.navigationBarsPadding(),
                )
            }
        }

        // Операция в фоне: маленькая плашка с прогрессом, по нажатию возвращает окно
        transfer?.let { t ->
            if (transferHidden && t.error == null) {
                TransferPill(
                    state = t,
                    onClick = { TransferManager.show() },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = if (showMini) 156.dp else 100.dp),
                )
            }
        }

        // Обучение поверх всего интерфейса (само — только при первой установке, вручную — из настроек)
        OnboardingHost(vm)
    }

    transfer?.let { t -> if (!transferHidden || t.error != null) TransferDialog(t, onHide = hideTransfer) }

    if (vm.showPermissionDialog) {
        PermissionDialog(onDismiss = { vm.showPermissionDialog = false }, onGrant = requestAccess)
    }

    zipTarget?.let { item ->
        ZipChoiceDialog(
            item = item,
            onDismiss = { vm.zipTarget.value = null },
            onBrowse = {
                vm.zipTarget.value = null
                vm.push(Screen.Archive(item.path))
            },
            onExtractFolder = {
                vm.zipTarget.value = null
                vm.unzip(item, here = false)
            },
            onExtractHere = {
                vm.zipTarget.value = null
                vm.unzip(item, here = true)
            },
            onOpenWith = {
                vm.zipTarget.value = null
                vm.openExternal(item.file)
            },
        )
    }

    vm.vaultDeleteOffer?.let { o ->
        VaultDeleteOfferDialog(
            added = o.added,
            onDelete = { vm.confirmDeleteOriginals() },
            onKeep = { vm.dismissDeleteOffer() },
        )
    }

    vm.unzipPassword?.let { req ->
        ZipPasswordDialog(
            archiveName = req.item.name,
            wrong = req.wrong,
            onDismiss = { vm.unzipPassword = null },
            onConfirm = { pw ->
                vm.unzipPassword = null
                vm.unzip(req.item, req.here, pw)
            },
        )
    }

    hash?.let { (name, sums) ->
        HashDialog(name, sums) { vm.hashResult.value = null }
    }
}

@Composable
fun PermissionScreen(onGrant: () -> Unit) {
    val grantFocus = rememberRemoteFocus(Unit)
    val tv = LocalContext.current.isTelevision()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.statusBarsPadding().navigationBarsPadding().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            FolderIcon(Modifier.size(112.dp))
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.perm_screen_message),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(28.dp))
            Button(onClick = onGrant, modifier = Modifier.focusRequester(grantFocus)) { Text(stringResource(R.string.perm_grant)) }
            if (tv) {
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.tv_perm_hint),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
