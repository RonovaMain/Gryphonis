/*
 * Copyright (c) 2026 Ronova
 * BrowserScreen.kt is part of Gryphonis.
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
import androidx.compose.runtime.saveable.rememberSaveable
import dev.ronova.gryphonis.ui.tv.usingRemote
import dev.ronova.gryphonis.ui.tv.remoteCombinedClickable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.font.FontWeight
import dev.ronova.gryphonis.ui.components.VaultAddDialog
import dev.ronova.gryphonis.vault.Vaults
import dev.ronova.gryphonis.ui.components.ZipCreateDialog
import dev.ronova.gryphonis.ui.components.NowPlaying
import dev.ronova.gryphonis.ui.components.nowPlayingOf
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import dev.ronova.gryphonis.ui.tv.TouchRefreshBox
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.FileItem
import dev.ronova.gryphonis.data.FileKind
import dev.ronova.gryphonis.data.ExtClip
import dev.ronova.gryphonis.data.Keys
import dev.ronova.gryphonis.data.TrashItem
import dev.ronova.gryphonis.ftp.RemoteSession
import dev.ronova.gryphonis.ui.MainViewModel
import dev.ronova.gryphonis.ui.Screen
import dev.ronova.gryphonis.ui.components.CreateDialog
import dev.ronova.gryphonis.ui.components.DeleteDialog
import dev.ronova.gryphonis.media.MusicPlayer
import dev.ronova.gryphonis.ui.components.FileThumb
import dev.ronova.gryphonis.ui.components.FolderIcon
import dev.ronova.gryphonis.ui.components.PropertiesDialog
import dev.ronova.gryphonis.ui.components.SortDialog
import dev.ronova.gryphonis.ui.components.TextInputDialog
import dev.ronova.gryphonis.util.StorageRoot
import dev.ronova.gryphonis.util.StorageUtil
import dev.ronova.gryphonis.util.formatDate
import dev.ronova.gryphonis.util.formatSize
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BrowserScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val dir by vm.currentDir.collectAsStateWithLifecycle()
    val items by vm.displayed.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val loadError by vm.loadError.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val clipboard by vm.clipboard.collectAsStateWithLifecycle()
    val searchOpen by vm.searchOpen.collectAsStateWithLifecycle()
    val query by vm.searchQuery.collectAsStateWithLifecycle()
    val recursive by vm.searchRecursive.collectAsStateWithLifecycle()
    val searching by vm.searching.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val view by vm.effectiveSettings.collectAsStateWithLifecycle()
    val folderViews by vm.folderViews.collectAsStateWithLifecycle()
    val roots by vm.roots.collectAsStateWithLifecycle()
    val remoteConnected by RemoteSession.connected.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val extClip by vm.extClip.collectAsStateWithLifecycle()
    val trash by vm.trashItems.collectAsStateWithLifecycle()
    val highlight by vm.highlightPath.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    // «Показать в папке»: после открытия папки прокручиваем список к нужному файлу (один раз на файл)
    val revealTick by vm.revealTick.collectAsStateWithLifecycle()
    var scrolledFor by remember { mutableStateOf<Pair<String, Int>?>(null) }
    LaunchedEffect(highlight, items, revealTick) {
        val h = highlight
        if (h == null) {
            scrolledFor = null
            return@LaunchedEffect
        }
        if (scrolledFor == (h to revealTick)) return@LaunchedEffect
        val index = items.indexOfFirst { it.path == h }
        if (index >= 0) {
            scrolledFor = h to revealTick
            delay(150)
            val target = (index - 2).coerceAtLeast(0)
            if (view.gridView) gridState.animateScrollToItem(target) else listState.animateScrollToItem(target)
        }
    }

    // Пульт: после перехода в папку и возврата назад фокус встаёт туда, где пользователь был
    val remote = usingRemote()
    val contentFocus = remember { FocusRequester() }
    val itemFocus = remember { FocusRequester() }
    var focusTarget by remember { mutableStateOf<String?>(null) }
    var lastClicked by rememberSaveable { mutableStateOf<String?>(null) }
    var previousDir by remember { mutableStateOf<String?>(null) }
    val covered = vm.overlays.isNotEmpty() || vm.tutorialVisible
    LaunchedEffect(remote, dir, loading, covered, view.gridView) {
        if (!remote || loading || covered) return@LaunchedEffect
        delay(250)
        val here = dir?.path
        val wanted = previousDir?.takeIf { File(it).parent == here }
            ?: lastClicked?.takeIf { File(it).parent == here }
        previousDir = here
        val index = vm.displayed.value.indexOfFirst { it.path == wanted }
        if (here != null && index >= 0) {
            if (view.gridView) gridState.scrollToItem(index) else listState.scrollToItem((index - 2).coerceAtLeast(0))
            focusTarget = wanted
            delay(80)
            if (runCatching { itemFocus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
        focusTarget = null
        runCatching { contentFocus.requestFocus() }
    }

    var menuOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var showCreate by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    var deleteTargets by remember { mutableStateOf<List<File>?>(null) }
    var showZipName by remember { mutableStateOf(false) }
    var vaultAsk by remember { mutableStateOf<List<File>?>(null) }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var propsTarget by remember { mutableStateOf<FileItem?>(null) }

    val selectionMode = selected.isNotEmpty()
    val selectedItems = items.filter { it.path in selected }
    val single = if (selectedItems.size == 1) selectedItems[0] else null
    val currentDirectory = dir

    BackHandler(enabled = selectionMode || searchOpen || dir != null) {
        when {
            selectionMode -> vm.clearSelection()
            searchOpen -> vm.closeSearch()
            else -> vm.goUp()
        }
    }

    // в режиме настройки главного экрана «назад» закрывает его (раскладка уже сохранена)
    BackHandler(enabled = vm.homeEditing && dir == null) { vm.stopHomeEdit() }

    fun requestDelete() {
        // без подтверждения всё равно уходит в корзину — безвозвратно удалить можно только через диалог
        if (settings.confirmDelete) deleteTargets = selectedItems.map { it.file } else vm.deleteSelected(false)
    }

    Scaffold(
        topBar = {
            val topMode = if (selectionMode) 1 else if (searchOpen) 2 else if (vm.homeEditing && currentDirectory == null) 3 else 0
            AnimatedContent(
                targetState = topMode,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "topbar",
            ) { mode ->
            when (mode) {
                1 -> TopAppBar(
                    title = { Text(selected.size.toString()) },
                    navigationIcon = {
                        IconButton(onClick = { vm.clearSelection() }) { Icon(Icons.Rounded.Close, contentDescription = null) }
                    },
                    actions = {
                        IconButton(onClick = { vm.selectAll() }) { Icon(Icons.Rounded.SelectAll, contentDescription = null) }
                        IconButton(onClick = { vm.copySelected(false) }) { Icon(Icons.Rounded.ContentCopy, contentDescription = null) }
                        IconButton(onClick = { vm.copySelected(true) }) { Icon(Icons.Rounded.ContentCut, contentDescription = null) }
                        IconButton(onClick = { requestDelete() }) { Icon(Icons.Rounded.Delete, contentDescription = null) }
                        Box {
                            IconButton(onClick = { moreOpen = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = null) }
                            DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                                if (single != null) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_rename)) },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                        onClick = {
                                            moreOpen = false
                                            renameTarget = single
                                        },
                                    )
                                }
                                if (single == null && selectedItems.size > 1) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_batch_rename)) },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                        onClick = {
                                            moreOpen = false
                                            vm.openBatchRename()
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_zip)) },
                                    leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null) },
                                    onClick = {
                                        moreOpen = false
                                        showZipName = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_share)) },
                                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                    onClick = {
                                        moreOpen = false
                                        vm.share(selectedItems.map { it.file })
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_to_vault)) },
                                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                    onClick = {
                                        moreOpen = false
                                        vaultAsk = selectedItems.map { it.file }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_invert)) },
                                    leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null) },
                                    onClick = {
                                        moreOpen = false
                                        vm.invertSelection()
                                    },
                                )
                                if (remoteConnected) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_upload_ftp)) },
                                        leadingIcon = { Icon(Icons.Rounded.CloudUpload, contentDescription = null) },
                                        onClick = {
                                            moreOpen = false
                                            vm.uploadSelectedToRemote()
                                        },
                                    )
                                }
                                if (single != null) {
                                    if (!single.isDirectory) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.open_with)) },
                                            leadingIcon = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                                            onClick = {
                                                moreOpen = false
                                                vm.openExternal(single.file)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.menu_open_text)) },
                                            leadingIcon = { Icon(Icons.Rounded.Code, contentDescription = null) },
                                            onClick = {
                                                moreOpen = false
                                                vm.openAsText(single.file)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.menu_checksums)) },
                                            leadingIcon = { Icon(Icons.Rounded.Check, contentDescription = null) },
                                            onClick = {
                                                moreOpen = false
                                                vm.hash(single.file)
                                            },
                                        )
                                    } else {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.menu_bookmark_toggle)) },
                                            leadingIcon = { Icon(Icons.Rounded.Bookmark, contentDescription = null) },
                                            onClick = {
                                                moreOpen = false
                                                vm.toggleBookmark(single.file)
                                                vm.clearSelection()
                                            },
                                        )
                                    }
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

                2 -> TopAppBar(
                    title = { SearchField(query) { vm.setQuery(it) } },
                    navigationIcon = {
                        IconButton(onClick = { vm.closeSearch() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) }
                    },
                )

                3 -> TopAppBar(
                    title = { Text(stringResource(R.string.app_name), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    actions = {
                        // ✓ — готово: раскладка уже сохранена, режим настройки закрывается
                        IconButton(onClick = { vm.stopHomeEdit() }) {
                            Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.home_edit_done))
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = null) }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.home_edit_reset)) },
                                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        resetHomeLayout(vm)
                                        vm.stopHomeEdit()
                                    },
                                )
                            }
                        }
                    },
                )

                else -> TopAppBar(
                    title = {
                        val name = when {
                            currentDirectory == null -> stringResource(R.string.app_name)
                            else -> roots.firstOrNull { it.dir == currentDirectory }?.name ?: currentDirectory.name
                        }
                        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    navigationIcon = {
                        if (currentDirectory != null) {
                            IconButton(onClick = { vm.goUp() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) }
                        }
                    },
                    actions = {
                        if (currentDirectory != null) {
                            IconButton(onClick = { vm.openSearch() }) { Icon(Icons.Rounded.Search, contentDescription = null) }
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = null) }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                if (currentDirectory != null) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_sort)) },
                                        leadingIcon = { Icon(Icons.Rounded.Sort, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            showSort = true
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_hidden)) },
                                    trailingIcon = { Checkbox(checked = settings.showHidden, onCheckedChange = null) },
                                    onClick = { vm.setPref(Keys.HIDDEN, !settings.showHidden) },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_grid)) },
                                    leadingIcon = { Icon(Icons.Rounded.ViewModule, contentDescription = null) },
                                    trailingIcon = { Checkbox(checked = view.gridView, onCheckedChange = null) },
                                    onClick = { vm.setGrid(!view.gridView) },
                                )
                                if (currentDirectory != null) {
                                    val marked = currentDirectory.absolutePath in settings.bookmarks
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(
                                                    if (marked) R.string.menu_bookmark_remove else R.string.menu_bookmark_add
                                                )
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                if (marked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                                contentDescription = null,
                                            )
                                        },
                                        onClick = {
                                            menuOpen = false
                                            vm.toggleBookmark(currentDirectory)
                                        },
                                    )
                                    val quickMarked = currentDirectory.absolutePath in vm.quickPaths()
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(
                                                    if (quickMarked) R.string.menu_quick_remove else R.string.menu_quick_add
                                                )
                                            )
                                        },
                                        leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            vm.toggleQuickFolder(currentDirectory)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_folder_view)) },
                                        leadingIcon = { Icon(Icons.Rounded.ViewModule, contentDescription = null) },
                                        trailingIcon = {
                                            Checkbox(checked = currentDirectory.absolutePath in folderViews, onCheckedChange = null)
                                        },
                                        onClick = {
                                            menuOpen = false
                                            vm.toggleFolderView()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_add_shortcut)) },
                                        leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            vm.pinShortcut(currentDirectory)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_refresh)) },
                                        leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            vm.reload()
                                        },
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.history_title)) },
                                    leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        vm.push(Screen.History)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.tool_ftp_server)) },
                                    leadingIcon = { Icon(Icons.Rounded.Dns, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        vm.push(Screen.FtpServer)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.tool_ftp_client)) },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        vm.push(Screen.Remote)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.tool_analyzer)) },
                                    leadingIcon = { Icon(Icons.Rounded.PieChart, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        vm.openAnalyzer()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.vault_title)) },
                                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        vm.openVault()
                                    },
                                )
                                if (currentDirectory == null) {
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_edit_home)) },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            vm.startHomeEdit()
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.tool_settings)) },
                                    leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        vm.push(Screen.Settings)
                                    },
                                )
                            }
                        }
                    },
                )
            }
            }
        },
        floatingActionButton = {
            val fabsVisible = currentDirectory != null && !selectionMode && !searchOpen
            // играет трек из этой папки — над «+» появляется кнопка «к играющему треку»
            val playingPath = MusicPlayer.currentPath
            val playingFile = remember(playingPath) { playingPath?.takeIf { it.startsWith("/") }?.let { File(it) } }
            // кнопка нужна только в той папке, где лежит играющий трек (он есть в списке)
            val playingHere = playingFile != null && items.any { it.path == playingFile.absolutePath }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AnimatedVisibility(
                    visible = fabsVisible && MusicPlayer.hasMedia && playingHere,
                    enter = scaleIn(tween(200)) + fadeIn(tween(200)),
                    exit = scaleOut(tween(150)) + fadeOut(tween(150)),
                ) {
                    SmallFloatingActionButton(
                        onClick = { playingFile?.let { vm.locateFile(it) } },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Icon(Icons.Rounded.MyLocation, contentDescription = stringResource(R.string.reveal_playing))
                    }
                }
                AnimatedVisibility(
                    visible = fabsVisible,
                    enter = scaleIn(tween(200)) + fadeIn(tween(200)),
                    exit = scaleOut(tween(150)) + fadeOut(tween(150)),
                ) {
                    FloatingActionButton(onClick = { showCreate = true }) { Icon(Icons.Rounded.Add, contentDescription = null) }
                }
            }
        },
        bottomBar = {
            val clip = clipboard
            val ext = extClip
            if (ext != null && currentDirectory != null && !selectionMode) {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (ext is ExtClip.Remote) Icons.Rounded.Cloud else Icons.Rounded.Archive,
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(12.dp))
                        val count = when (ext) {
                            is ExtClip.Remote -> ext.items.size
                            is ExtClip.Archive -> ext.paths.size
                        }
                        Text(
                            stringResource(
                                if (ext is ExtClip.Remote) R.string.paste_ftp_n else R.string.paste_archive_n,
                                count,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { vm.clearExtClip() }) { Text(stringResource(R.string.cancel)) }
                        Button(onClick = { vm.pasteExternal() }) { Text(stringResource(R.string.paste)) }
                    }
                }
            } else if (clip != null && currentDirectory != null && !selectionMode) {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(if (clip.cut) Icons.Rounded.ContentCut else Icons.Rounded.ContentCopy, contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(if (clip.cut) R.string.paste_move_n else R.string.paste_copy_n, clip.files.size),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { vm.clearClipboard() }) { Text(stringResource(R.string.cancel)) }
                        Button(onClick = { vm.paste() }) { Text(stringResource(R.string.paste)) }
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (currentDirectory != null && !searchOpen) {
                Breadcrumbs(currentDirectory, roots, onHome = { vm.goHome() }) { vm.openDir(it) }
            }
            if (searchOpen) {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = recursive,
                        onClick = { vm.toggleRecursive() },
                        label = { Text(stringResource(R.string.search_subfolders)) },
                    )
                }
            }
            if (searching || loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                Spacer(Modifier.height(4.dp))
            }
            TouchRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { vm.pullRefresh() },
                modifier = Modifier.weight(1f).fillMaxWidth().focusRequester(contentFocus).focusGroup(),
            ) {
                AnimatedContent(
                    targetState = currentDirectory == null,
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                    label = "home",
                ) { isHome ->
                if (isHome) {
                    HomeContent(
                        vm, roots, settings.bookmarks, trash, settings.quickAccess, settings.quickFolders,
                        settings.homeLayout, vm.homeEditing,
                    )
                } else if (loadError != null) {
                    CenterMessage(loadError ?: "")
                } else if (items.isEmpty() && !loading && !searching) {
                    CenterMessage(
                        stringResource(if (searchOpen && query.isNotBlank()) R.string.nothing_found else R.string.folder_empty)
                    )
                } else if (view.gridView) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(104.dp),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        gridItems(items, key = { it.path }) { item ->
                            FileCell(
                                modifier = Modifier.animateItem()
                                    .then(if (item.path == focusTarget) Modifier.focusRequester(itemFocus) else Modifier),
                                item = item,
                                selected = item.path in selected,
                                highlighted = item.path == highlight,
                                showThumb = settings.showThumbnails,
                                onClick = {
                                    lastClicked = item.path
                                    if (selectionMode) vm.toggleSelect(item) else vm.open(item)
                                },
                                onLong = { vm.toggleSelect(item) },
                            )
                        }
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize(), state = listState) {
                        items(items, key = { it.path }) { item ->
                            FileRow(
                                modifier = Modifier.animateItem()
                                    .then(if (item.path == focusTarget) Modifier.focusRequester(itemFocus) else Modifier),
                                item = item,
                                selected = item.path in selected,
                                highlighted = item.path == highlight,
                                selectionMode = selectionMode,
                                showThumb = settings.showThumbnails,
                                showPath = searchOpen && recursive && query.isNotBlank(),
                                baseDir = currentDirectory,
                                onClick = {
                                    lastClicked = item.path
                                    if (selectionMode) vm.toggleSelect(item) else vm.open(item)
                                },
                                onLong = { vm.toggleSelect(item) },
                            )
                        }
                    }
                }
                }
            }
        }
    }

    // ---------------------------------------------------------------- dialogs
    if (showCreate) {
        CreateDialog(onDismiss = { showCreate = false }) { name, isFolder ->
            showCreate = false
            vm.create(name, isFolder)
        }
    }
    if (showSort) {
        SortDialog(
            sortBy = view.sortBy,
            ascending = view.sortAscending,
            foldersFirst = view.foldersFirst,
            onSortBy = { vm.setSortBy(it) },
            onAscending = { vm.setSortAscending(it) },
            onFoldersFirst = { vm.setFoldersFirst(it) },
            onDismiss = { showSort = false },
        )
    }
    deleteTargets?.let { targets ->
        DeleteDialog(
            files = targets,
            retentionDays = settings.trashDays,
            onDismiss = { deleteTargets = null },
            onConfirm = { permanent ->
                deleteTargets = null
                vm.deleteSelected(permanent)
            },
        )
    }
    vaultAsk?.let { files ->
        val vols by Vaults.volumes.collectAsStateWithLifecycle()
        val openedVols by Vaults.opened.collectAsStateWithLifecycle()
        VaultAddDialog(
            count = files.size,
            volumes = vols,
            opened = openedVols,
            onDismiss = { vaultAsk = null },
            onOpenVault = {
                vaultAsk = null
                vm.openVault()
            },
            onConfirm = { id ->
                vaultAsk = null
                vm.addToVault(id, "/", files, false)
            },
        )
    }
    if (showZipName) {
        ZipCreateDialog(
            initialName = if (single != null) single.file.nameWithoutExtension.ifEmpty { single.name } else "Archive",
            onDismiss = { showZipName = false },
            onConfirm = { name, password, hideNames ->
                showZipName = false
                vm.zipSelected(name, password, hideNames)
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
                vm.rename(target, it)
            },
        )
    }
    propsTarget?.let { target ->
        PropertiesDialog(target) { propsTarget = null }
    }
}

// ---------------------------------------------------------------------- parts

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.search_hint)) },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

@Composable
private fun CenterMessage(text: String) {
    // LazyColumn, чтобы жест «потянуть вниз для обновления» работал и в пустой папке
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                    FolderIcon(Modifier.size(72.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Breadcrumbs(dir: File, roots: List<StorageRoot>, onHome: () -> Unit, onOpen: (File) -> Unit) {
    val segments = remember(dir, roots) {
        val list = ArrayList<Pair<String, File>>()
        val root = roots.firstOrNull { dir.path == it.dir.path || dir.path.startsWith(it.dir.path + "/") }
        if (root != null) {
            list.add(root.name to root.dir)
            var cur = root.dir
            dir.relativeTo(root.dir).path.split('/').filter { it.isNotEmpty() }.forEach {
                cur = File(cur, it)
                list.add(it to cur)
            }
        } else {
            list.add(dir.name to dir)
        }
        list
    }
    val scroll = rememberScrollState()
    LaunchedEffect(dir, segments.size) {
        delay(50)
        scroll.scrollTo(scroll.maxValue)
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // «Главная» всегда закреплена слева и видна, даже если путь длинный и крошки прокручены
        Icon(
            Icons.Rounded.Home,
            contentDescription = stringResource(R.string.nav_home),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onHome)
                .padding(horizontal = 6.dp, vertical = 6.dp)
                .size(22.dp),
        )
        Row(
            Modifier.weight(1f).horizontalScroll(scroll),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            segments.forEachIndexed { i, (label, file) ->
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val last = i == segments.lastIndex
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (last) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !last) { onOpen(file) }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    modifier: Modifier = Modifier,
    item: FileItem,
    selected: Boolean,
    highlighted: Boolean,
    selectionMode: Boolean,
    showThumb: Boolean,
    showPath: Boolean,
    baseDir: File?,
    onClick: () -> Unit,
    onLong: () -> Unit,
) {
    val ctx = LocalContext.current
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent,
        animationSpec = tween(150),
        label = "rowBg",
    )
    val np = if (item.kind == FileKind.AUDIO) nowPlayingOf(item.path) else NowPlaying.NONE
    Row(
        modifier
            .fillMaxWidth()
            .background(bg)
            .revealPulse(highlighted)
            .remoteCombinedClickable(onClick = onClick, onLongClick = onLong)
            .padding(horizontal = 16.dp, vertical = 8.dp),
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
                // трек, который сейчас играет, выделен цветом (плюс «эквалайзер» на обложке)
                color = if (np != NowPlaying.NONE) MaterialTheme.colorScheme.primary else Color.Unspecified,
                fontWeight = if (np != NowPlaying.NONE) FontWeight.SemiBold else null,
            )
            val sub = if (item.isDirectory) formatDate(item.modified) else formatSize(ctx, item.size) + "  •  " + formatDate(item.modified)
            Text(
                sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (showPath) {
                val parent = item.file.parentFile
                val rel = if (parent != null && baseDir != null) parent.relativeToOrSelf(baseDir).path else ""
                Text(
                    if (rel.isEmpty()) "." else rel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (selectionMode) Checkbox(checked = selected, onCheckedChange = null)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileCell(
    modifier: Modifier = Modifier,
    item: FileItem,
    selected: Boolean,
    highlighted: Boolean,
    showThumb: Boolean,
    onClick: () -> Unit,
    onLong: () -> Unit,
) {
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = tween(150),
        label = "cellBg",
    )
    val np = if (item.kind == FileKind.AUDIO) nowPlayingOf(item.path) else NowPlaying.NONE
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .revealPulse(highlighted)
            .remoteCombinedClickable(onClick = onClick, onLongClick = onLong)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FileThumb(item, showThumb, Modifier.size(64.dp))
        Spacer(Modifier.height(6.dp))
        Text(
            item.name,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium,
            color = if (np != NowPlaying.NONE) MaterialTheme.colorScheme.primary else Color.Unspecified,
            fontWeight = if (np != NowPlaying.NONE) FontWeight.SemiBold else null,
        )
    }
}

/** Подсветка файла после «Показать в папке»: несколько раз мигает, затем остаётся мягкая заливка. */
@Composable
private fun Modifier.revealPulse(active: Boolean): Modifier {
    val color = MaterialTheme.colorScheme.primary
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(active) {
        if (active) {
            repeat(3) {
                alpha.animateTo(0.42f, tween(380))
                alpha.animateTo(0.14f, tween(380))
            }
            alpha.animateTo(0.2f, tween(300))
        } else {
            alpha.animateTo(0f, tween(500))
        }
    }
    return drawBehind { if (alpha.value > 0f) drawRect(color.copy(alpha = alpha.value)) }
}
