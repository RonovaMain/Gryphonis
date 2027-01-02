/*
 * Copyright (c) 2026 Ronova
 * MainViewModel.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.ui

import android.app.Application
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.FileObserver
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.ronova.gryphonis.GryphonisApp
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.Conflict
import dev.ronova.gryphonis.data.ConflictChoice
import dev.ronova.gryphonis.data.Conflicts
import dev.ronova.gryphonis.data.Side
import dev.ronova.gryphonis.data.side
import dev.ronova.gryphonis.data.OnboardingStore
import dev.ronova.gryphonis.vault.VEntry
import dev.ronova.gryphonis.vault.VPath
import dev.ronova.gryphonis.vault.VaultPrefs
import dev.ronova.gryphonis.vault.Vaults
import dev.ronova.gryphonis.vault.VolumeCipher
import dev.ronova.gryphonis.vault.VolumeType
import dev.ronova.gryphonis.data.SettingsBackup
import dev.ronova.gryphonis.data.ShareReceiver
import dev.ronova.gryphonis.data.SharedItem
import dev.ronova.gryphonis.data.ArchivePasswords
import dev.ronova.gryphonis.data.WrongZipPasswordException
import dev.ronova.gryphonis.data.ZipCrypt
import dev.ronova.gryphonis.data.HomeTile
import dev.ronova.gryphonis.data.AppSettings
import dev.ronova.gryphonis.data.SortBy
import dev.ronova.gryphonis.data.Keys
import dev.ronova.gryphonis.data.ArchiveOps
import dev.ronova.gryphonis.data.BatchRename
import dev.ronova.gryphonis.data.RenamePlanItem
import dev.ronova.gryphonis.data.Checksums
import dev.ronova.gryphonis.data.ClipHub
import dev.ronova.gryphonis.data.FolderView
import dev.ronova.gryphonis.data.FolderViews
import dev.ronova.gryphonis.data.ExtClip
import dev.ronova.gryphonis.data.FileItem
import dev.ronova.gryphonis.data.FileKind
import dev.ronova.gryphonis.data.FileOps
import dev.ronova.gryphonis.data.ProgressTracker
import dev.ronova.gryphonis.data.RecentFile
import dev.ronova.gryphonis.data.RecentScanner
import dev.ronova.gryphonis.data.TransferManager
import dev.ronova.gryphonis.data.TransferResult
import dev.ronova.gryphonis.data.Trash
import dev.ronova.gryphonis.data.TrashItem
import dev.ronova.gryphonis.data.PACKAGE_BUNDLE_EXT
import dev.ronova.gryphonis.data.kindOf
import dev.ronova.gryphonis.data.looksLikeText
import dev.ronova.gryphonis.install.InstallBus
import dev.ronova.gryphonis.install.PackageInstall
import dev.ronova.gryphonis.data.toFileItem
import dev.ronova.gryphonis.data.sortedFor
import dev.ronova.gryphonis.ftp.RemoteSession
import dev.ronova.gryphonis.util.FolderShortcut
import dev.ronova.gryphonis.media.MusicPlayer
import dev.ronova.gryphonis.data.ArchiveEntry
import dev.ronova.gryphonis.data.ArchiveFormat
import dev.ronova.gryphonis.ftp.RemoteItem
import dev.ronova.gryphonis.stream.MediaRef
import dev.ronova.gryphonis.stream.StreamSource
import dev.ronova.gryphonis.util.OpenUtil
import dev.ronova.gryphonis.util.UriPaths
import dev.ronova.gryphonis.util.StorageRoot
import dev.ronova.gryphonis.util.StorageUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import dev.ronova.gryphonis.data.History as FileHistory

sealed interface Screen {
    data object Settings : Screen
    data object FtpServer : Screen
    data object Remote : Screen
    data object Trash : Screen
    data object Recent : Screen
    data object History : Screen
    data object QuickAccess : Screen
    data class Archive(val path: String) : Screen
    data class Analyzer(val path: String) : Screen
    data class Cleanup(val path: String) : Screen
    data class BatchRename(val paths: List<String>) : Screen
    data class Text(val path: String, val queue: List<String> = emptyList()) : Screen
    data class Image(val path: String, val queue: List<String> = emptyList()) : Screen
    data class Audio(val path: String?) : Screen
    data class Video(val path: String, val queue: List<String> = emptyList()) : Screen
    data object Vault : Screen
    data object VaultAdd : Screen
    data object VaultSettings : Screen
    data class VaultBrowse(val volumeId: String) : Screen
    data class VaultMedia(val volumeId: String, val items: List<VEntry>, val start: Int) : Screen
}

data class Clip(val files: List<File>, val cut: Boolean)

private const val RECENT_WINDOW_MS = 30L * 24 * 60 * 60 * 1000
private const val VAULT_AUTOLOCK_MS = 20_000L

private data class SearchReq(val query: String, val recursive: Boolean, val dir: File?, val hidden: Boolean)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as GryphonisApp).settingsRepo

    val settings: StateFlow<AppSettings> = repo.flow.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    // ---------------------------------------------------------------- permissions
    var hasAccess by mutableStateOf(StorageUtil.hasAccess(app))
        private set
    var showPermissionDialog by mutableStateOf(false)

    fun refreshAccess() {
        val now = StorageUtil.hasAccess(getApplication())
        val changed = now != hasAccess
        hasAccess = now
        if (changed) {
            refreshRoots()
            reload()
        }
    }

    /** Вызывается перед любой файловой операцией. */
    fun ensureAccess(): Boolean {
        refreshAccess()
        if (!hasAccess) {
            showPermissionDialog = true
            return false
        }
        return true
    }

    // ---------------------------------------------------------------- overlay navigation
    var overlays by mutableStateOf<List<Screen>>(emptyList())
        private set

    fun push(s: Screen) {
        overlays = overlays + s
    }

    fun pop() {
        if (overlays.isNotEmpty()) overlays = overlays.dropLast(1)
    }

    // ---------------------------------------------------------------- browser state
    val currentDir = MutableStateFlow<File?>(null)
    private val rawItems = MutableStateFlow<List<FileItem>>(emptyList())
    val loading = MutableStateFlow(false)
    val loadError = MutableStateFlow<String?>(null)
    val selected = MutableStateFlow<Set<String>>(emptySet())
    val clipboard = MutableStateFlow<Clip?>(null)
    val searchOpen = MutableStateFlow(false)
    val searchQuery = MutableStateFlow("")
    val searchRecursive = MutableStateFlow(false)
    val searching = MutableStateFlow(false)
    private val searchResults = MutableStateFlow<List<FileItem>?>(null)
    val roots = MutableStateFlow<List<StorageRoot>>(emptyList())
    val zipTarget = MutableStateFlow<FileItem?>(null)
    val hashResult = MutableStateFlow<Pair<String, Checksums>?>(null)
    val events = MutableSharedFlow<String>(extraBufferCapacity = 16)

    init {
        // итоги установки приходят из BroadcastReceiver
        viewModelScope.launch { InstallBus.events.collect { events.tryEmit(it) } }
    }
    val refreshing = MutableStateFlow(false)
    val trashItems = MutableStateFlow<List<TrashItem>>(emptyList())

    // ---------------------------------------------------------------- недавние файлы
    /** Новые файлы за последние 30 дней; период и тип экран «Недавние» отбирает сам. */
    val recentAll = MutableStateFlow<List<RecentFile>>(emptyList())
    val recentScanning = MutableStateFlow(false)
    private var recentJob: Job? = null

    /** Файл, который нужно показать в папке (прокрутка + подсветка после «Показать в папке»). */
    val highlightPath = MutableStateFlow<String?>(null)
    /** Растёт при каждом «показать файл в списке» — чтобы проводник прокрутил список и для уже подсвеченного файла. */
    val revealTick = MutableStateFlow(0)
    private var highlightJob: Job? = null

    /** Растёт после каждой завершённой файловой операции — экраны могут перечитать данные. */
    val fsVersion = MutableStateFlow(0)
    val extClip: StateFlow<ExtClip?> = ClipHub.state

    // ---------------------------------------------------------------- свой вид для отдельных папок
    val folderViews = MutableStateFlow(FolderViews.load(app))

    /** Общие настройки, а в папке со своим видом — с её списком/сеткой и сортировкой. */
    val effectiveSettings: StateFlow<AppSettings> = combine(settings, currentDir, folderViews) { s, dir, views ->
        val v = dir?.let { views[it.absolutePath] }
        if (v == null) s else s.copy(gridView = v.grid, sortBy = v.sortBy, sortAscending = v.ascending, foldersFirst = v.foldersFirst)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, settings.value)

    private fun hasOwnView(): Boolean {
        val dir = currentDir.value ?: return false
        return folderViews.value.containsKey(dir.absolutePath)
    }

    private fun updateOwnView(change: (FolderView) -> FolderView) {
        val dir = currentDir.value ?: return
        val cur = effectiveSettings.value
        val old = folderViews.value[dir.absolutePath]
            ?: FolderView(cur.gridView, cur.sortBy, cur.sortAscending, cur.foldersFirst)
        val next = folderViews.value + (dir.absolutePath to change(old))
        folderViews.value = next
        FolderViews.save(getApplication<Application>(), next)
    }

    fun setGrid(v: Boolean) {
        if (hasOwnView()) updateOwnView { it.copy(grid = v) } else setPref(Keys.GRID, v)
    }

    fun setSortBy(v: SortBy) {
        if (hasOwnView()) updateOwnView { it.copy(sortBy = v) } else setPref(Keys.SORT_BY, v.name)
    }

    fun setSortAscending(v: Boolean) {
        if (hasOwnView()) updateOwnView { it.copy(ascending = v) } else setPref(Keys.SORT_ASC, v)
    }

    fun setFoldersFirst(v: Boolean) {
        if (hasOwnView()) updateOwnView { it.copy(foldersFirst = v) } else setPref(Keys.FOLDERS_FIRST, v)
    }

    /** Включает/выключает свой вид для текущей папки. */
    fun toggleFolderView() {
        val dir = currentDir.value ?: return
        val key = dir.absolutePath
        if (folderViews.value.containsKey(key)) {
            val next = folderViews.value - key
            folderViews.value = next
            FolderViews.save(getApplication<Application>(), next)
            say(R.string.folder_view_reset)
        } else {
            updateOwnView { it }
            say(R.string.folder_view_saved)
        }
    }

    /** Ярлык текущей папки на рабочий стол. */
    fun pinShortcut(dir: File) {
        if (!FolderShortcut.pin(getApplication<Application>(), dir)) say(R.string.shortcut_unsupported)
    }

    /** Открытие по ярлыку: закрываем всё поверх проводника и заходим в папку. */
    fun openDirFromShortcut(path: String) {
        val dir = File(path)
        if (!dir.isDirectory) {
            say(R.string.reveal_missing)
            return
        }
        overlays = emptyList()
        openDir(dir)
    }

    val displayed: StateFlow<List<FileItem>> = combine(
        rawItems, searchResults, effectiveSettings, searchQuery, searchRecursive,
    ) { raw, found, s, q, rec ->
        val query = q.trim()
        var list = when {
            rec && query.isNotEmpty() -> found ?: emptyList()
            query.isNotEmpty() -> raw.filter { it.name.contains(query, ignoreCase = true) }
            else -> raw
        }
        if (!s.showHidden) list = list.filter { !it.isHidden }
        list.sortedFor(s.sortBy, s.sortAscending, s.foldersFirst)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var loadJob: Job? = null

    // ---------------------------------------------------------------- автообновление
    private var foreground = false
    private var observer: FileObserver? = null
    private var lastSignature: Long? = null
    private val changeTicks = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    init {
        refreshRoots()
        startSearchRunner()
        startAutoRefresh()
        purgeTrash()
        // новый буфер из FTP/архива заменяет обычный буфер обмена
        viewModelScope.launch {
            ClipHub.state.collect { if (it != null) clipboard.value = null }
        }
        // кэш файлов, открытых прямо из архивов, чистим при старте
        viewModelScope.launch(Dispatchers.IO) {
            try {
                File(getApplication<Application>().cacheDir, "archive_open").deleteRecursively()
            } catch (_: Exception) {
            }
        }
    }

    private fun startAutoRefresh() {
        // 1) слушаем папку: файл скачали, создали, удалили — список обновляется сразу
        viewModelScope.launch {
            currentDir.collect {
                lastSignature = null
                restartObserver()
            }
        }
        viewModelScope.launch {
            changeTicks.debounce(400).collect { if (foreground && hasAccess) reload(silent = true) }
        }
        // 2) запасной вариант: некоторые системы не присылают события — раз в пару секунд сверяем состояние папки
        viewModelScope.launch {
            while (true) {
                delay(2500)
                if (foreground && hasAccess) pollOnce()
            }
        }
    }

    private suspend fun pollOnce() {
        val dir = currentDir.value ?: return
        if (loading.value || TransferManager.busy) return
        val sig = withContext(Dispatchers.IO) {
            val names = dir.list()
            if (names == null) -1L else dir.lastModified() * 31L + names.size
        }
        val prev = lastSignature
        lastSignature = sig
        if (prev != null && prev != sig) reload(silent = true)
    }

    private fun restartObserver() {
        observer?.stopWatching()
        observer = null
        val dir = currentDir.value
        if (!foreground || !hasAccess || dir == null) return
        val mask = FileObserver.CREATE or FileObserver.DELETE or FileObserver.MOVED_FROM or
            FileObserver.MOVED_TO or FileObserver.CLOSE_WRITE or FileObserver.DELETE_SELF
        @Suppress("DEPRECATION")
        val obs = object : FileObserver(dir.absolutePath, mask) {
            override fun onEvent(event: Int, path: String?) {
                changeTicks.tryEmit(Unit)
            }
        }
        obs.startWatching()
        observer = obs
    }

    /** Приложение вышло на передний план / свернулось. */
    private var archivePwJob: Job? = null

    fun onForeground(value: Boolean) {
        foreground = value
        scheduleVaultLock(value)
        // пароли архивов живут только в памяти и забываются через минуту после ухода из приложения
        archivePwJob?.cancel()
        if (!value) {
            archivePwJob = viewModelScope.launch {
                delay(60_000)
                if (!foreground) withContext(Dispatchers.IO) { ArchivePasswords.clear() }
            }
        }
        if (value) {
            refreshAccess()
            if (hasAccess) {
                reload(silent = true)
                refreshRoots()
                refreshTrash()
                purgeTrash()
                // вернулись в приложение с открытым списком «Недавние» (например, после скачивания) — ищем заново
                if (overlays.any { it is Screen.Recent }) scanRecent()
            }
        }
        restartObserver()
    }

    override fun onCleared() {
        getApplication<android.app.Application>().unregisterReceiver(mediaReceiver)
        observer?.stopWatching()
        observer = null
        super.onCleared()
    }

    private fun startSearchRunner() {
        viewModelScope.launch {
            combine(
                searchQuery, searchRecursive, currentDir,
                settings.map { it.showHidden }.distinctUntilChanged(),
            ) { q, rec, dir, hid -> SearchReq(q.trim(), rec, dir, hid) }
                .debounce(250)
                .collectLatest { req ->
                    val dir = req.dir
                    if (req.query.isEmpty() || !req.recursive || dir == null) {
                        searchResults.value = null
                        searching.value = false
                    } else {
                        searching.value = true
                        searchResults.value = emptyList()
                        val found = ArrayList<FileItem>()
                        withContext(Dispatchers.IO) {
                            FileOps.search(dir, req.query, req.hidden, { isActive }, { item ->
                                found.add(item)
                                if (found.size % 25 == 0) searchResults.value = ArrayList(found)
                            })
                        }
                        searchResults.value = ArrayList(found)
                        searching.value = false
                    }
                }
        }
    }

    /** Вставили или вынули SD-карту / флешку / диск — список накопителей обновляется сразу. */
    private val mediaReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
            refreshRoots()
        }
    }.also { receiver ->
        val filter = android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_MEDIA_MOUNTED)
            addAction(android.content.Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(android.content.Intent.ACTION_MEDIA_REMOVED)
            addAction(android.content.Intent.ACTION_MEDIA_BAD_REMOVAL)
            addDataScheme("file")
        }
        androidx.core.content.ContextCompat.registerReceiver(
            app, receiver, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /** Показано ли сейчас обучение: тогда фокус пульта не должен уходить на экран под ним. */
    var tutorialVisible by mutableStateOf(false)

    fun refreshRoots() {
        viewModelScope.launch {
            roots.value = withContext(Dispatchers.IO) { StorageUtil.roots(getApplication()) }
        }
    }

    // ---------------------------------------------------------------- helpers
    private fun say(@StringRes id: Int, vararg args: Any) {
        events.tryEmit(getApplication<Application>().getString(id, *args))
    }

    fun <T> setPref(key: Preferences.Key<T>, value: T) {
        viewModelScope.launch { repo.set(key, value) }
    }

    /** Текущий список быстрого доступа (пути); если пользователь его не менял — стандартный. */
    fun quickPaths(): List<String> =
        settings.value.quickFolders ?: StorageUtil.defaultQuickFolders().map { it.absolutePath }

    fun setQuickFolders(paths: List<String>?) {
        viewModelScope.launch { repo.setQuickFolders(paths) }
    }

    // ---------------------------------------------------------------- конструктор главного экрана
    /** true, пока главный экран в режиме настройки плиток. */
    var homeEditing by mutableStateOf(false)
        private set

    fun startHomeEdit() {
        if (currentDir.value == null) homeEditing = true
    }

    fun stopHomeEdit() {
        homeEditing = false
    }

    // ---------------------------------------------------------------- обучение
    /** Обучение открыто вручную из настроек. */
    var tutorialReplay by mutableStateOf(false)
        private set

    /** Обучение закрыто в этой сессии (скрываем сразу, не дожидаясь записи статуса на диск). */
    var tutorialClosed by mutableStateOf(false)
        private set

    fun startTutorial() {
        tutorialReplay = true
    }

    /** completed = true — дошли до конца, false — пропустили. Статус сразу сохраняется на диск. */
    fun finishTutorial(completed: Boolean) {
        tutorialReplay = false
        tutorialClosed = true
        viewModelScope.launch { OnboardingStore.finish(getApplication(), completed) }
    }

    /** Кнопка «Попробовать» в конце обучения: закрыть всё и включить настройку главного экрана. */
    fun tryHomeEdit() {
        finishTutorial(true)
        overlays = emptyList()
        if (currentDir.value != null) goHome()
        startHomeEdit()
    }

    /** null — вернуть стандартную раскладку. */
    fun setHomeLayout(layout: List<HomeTile>?) {
        viewModelScope.launch { repo.setHomeLayout(layout) }
    }

    fun toggleQuickFolder(dir: File) {
        val cur = quickPaths()
        val p = dir.absolutePath
        setQuickFolders(if (p in cur) cur - p else cur + p)
    }

    fun toggleBookmark(dir: File) {
        viewModelScope.launch { repo.toggleBookmark(dir.absolutePath) }
    }

    // ---------------------------------------------------------------- navigation
    /** silent = true — тихое обновление без полосы загрузки (автообновление, возврат в приложение). */
    fun reload(silent: Boolean = false): Job? {
        val dir = currentDir.value
        loadJob?.cancel()
        if (dir == null) {
            rawItems.value = emptyList()
            loading.value = false
            return null
        }
        val job = viewModelScope.launch {
            if (!silent) {
                loading.value = true
                loadError.value = null
            }
            val res = withContext(Dispatchers.IO) { FileOps.list(dir) }
            if (currentDir.value == dir) {
                if (res == null) {
                    val elevated = dev.ronova.gryphonis.shizuku.ShizukuFs.restricted(dir)
                    if (elevated) dev.ronova.gryphonis.shizuku.ShizukuFs.request { reload() }
                    loadError.value = getApplication<Application>().getString(if (elevated) R.string.shizuku_need else R.string.cannot_read_folder)
                    rawItems.value = emptyList()
                } else {
                    loadError.value = null
                    rawItems.value = res
                }
                // убираем из выделения то, чего уже нет
                selected.update { sel -> sel.filter { File(it).exists() || dev.ronova.gryphonis.shizuku.ShizukuFs.restricted(File(it)) }.toSet() }
                loading.value = false
            }
        }
        loadJob = job
        return job
    }

    /** Жест «потянуть вниз» на главной и в папках. */
    fun pullRefresh() {
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            refreshRoots()
            refreshTrash()
            reload()?.join()
            delay(350)
            refreshing.value = false
        }
    }

    fun openDir(dir: File) {
        if (!ensureAccess()) return
        homeEditing = false
        currentDir.value = dir
        selected.value = emptySet()
        closeSearch()
        rawItems.value = emptyList() // старые элементы плавно исчезают, новые плавно появляются
        reload()
    }

    fun goHome() {
        currentDir.value = null
        selected.value = emptySet()
        closeSearch()
        rawItems.value = emptyList()
        reload()
    }

    /** true, если переход выполнен. */
    fun goUp(): Boolean {
        val dir = currentDir.value ?: return false
        val isRoot = roots.value.any { it.dir == dir } || dir == StorageUtil.internalRoot()
        val parent = dir.parentFile
        selected.value = emptySet()
        closeSearch()
        rawItems.value = emptyList()
        if (isRoot || parent == null) {
            currentDir.value = null
            reload()
        } else {
            currentDir.value = parent
            reload()
        }
        return true
    }

    fun open(item: FileItem) = openFrom(item, displayed.value)

    /**
     * Открывает файл; очередь для листания/плейлиста — файлы того же типа из [pool] в том порядке,
     * в котором они показаны (сортировка, скрытые, поиск; для «Недавних» — по времени появления).
     */
    fun openFrom(item: FileItem, pool: List<FileItem>) {
        if (!ensureAccess()) return
        if (!item.isDirectory && dev.ronova.gryphonis.shizuku.ShizukuFs.restricted(item.file)) {
            viewModelScope.launch {
                val copy = withContext(Dispatchers.IO) { runCatching { dev.ronova.gryphonis.shizuku.ShizukuFs.cacheCopy(getApplication(), item.file) }.getOrNull() }
                if (copy == null) say(R.string.shizuku_need) else {
                    say(R.string.shizuku_copy)
                    openFile(copy)
                }
            }
            return
        }
        if (!item.isDirectory) FileHistory.add(getApplication(), item.path)
        val queue = pool.filter { !it.isDirectory && it.kind == item.kind }.map { it.path }
        when (item.kind) {
            FileKind.FOLDER -> openDir(item.file)
            FileKind.AUDIO -> {
                MusicPlayer.play(getApplication(), item.file, queue.map { File(it) })
                push(Screen.Audio(item.path))
            }
            FileKind.VIDEO -> push(Screen.Video(item.path, queue))
            FileKind.IMAGE -> push(Screen.Image(item.path, queue))
            FileKind.TEXT -> push(Screen.Text(item.path, queue))
            FileKind.APK -> openPackage(item.file)
            else -> when {
                ArchiveOps.isBrowsable(item.name) -> zipTarget.value = item
                item.kind == FileKind.OTHER && looksLikeText(item.file) -> push(Screen.Text(item.path, listOf(item.path)))
                else -> openExternal(item.file)
            }
        }
    }

    /** Обычный .apk открывается системным установщиком, составные пакеты (.apks, .xapk, .apkm) ставим сами. */
    fun openPackage(file: File) {
        if (file.extension.lowercase() in PACKAGE_BUNDLE_EXT) installBundle(file) else openExternal(file)
    }

    private fun installBundle(file: File) {
        val app = getApplication<Application>()
        if (!ensurePackageInstallAllowed()) return
        val started = TransferManager.run(
            str(R.string.install_preparing),
            onResult = { r -> if (r is TransferResult.Cancelled) say(R.string.install_cancelled) },
        ) { t -> PackageInstall.installBundle(app, file, t) }
        if (!started) say(R.string.busy)
    }

    private fun installBundleStream(src: StreamSource) {
        val app = getApplication<Application>()
        if (!ensurePackageInstallAllowed()) return
        val started = TransferManager.run(
            str(R.string.install_preparing),
            onResult = { r -> if (r is TransferResult.Cancelled) say(R.string.install_cancelled) },
        ) { t -> PackageInstall.installBundleStream(app, src, t) }
        if (!started) say(R.string.busy)
    }

    /** false — разрешения «Установка неизвестных приложений» ещё нет: открываем его настройку. */
    private fun ensurePackageInstallAllowed(): Boolean {
        val app = getApplication<Application>()
        if (PackageInstall.canInstall(app)) return true
        say(R.string.install_need_permission)
        PackageInstall.openInstallPermissionSettings(app)
        return false
    }

    fun openExternal(file: File) {
        if (!OpenUtil.open(getApplication(), file)) say(R.string.no_app_to_open)
    }

    /** Открывает полноэкранный плеер для уже играющей музыки (из мини-плеера или уведомления). */
    // ------------------------------------------------------------------ большой плеер как лист
    /** 0 — плеер спрятан, 1 — открыт целиком. */
    val playerPull = androidx.compose.runtime.mutableFloatStateOf(0f)
    var playerDragging by mutableStateOf(false)
        private set
    var playerVelocity = 0f
    /** Значение [playerPull], при котором верх плеера совпадает с верхом мини-плеера. */
    var playerStart = 0f
        private set
    private var playerHeight = 1f

    fun miniPlayerPlaced(top: Float, height: Float) {
        if (height <= 0f || playerDragging) return
        playerHeight = height
        playerStart = (1f - top / height).coerceIn(0f, 0.5f)
    }

    fun dragPlayer(dy: Float) {
        if (!playerDragging) {
            if (dy >= 0f || !MusicPlayer.hasMedia) return
            playerDragging = true
            playerPull.floatValue = playerStart
        }
        playerPull.floatValue = (playerPull.floatValue - dy / playerHeight).coerceIn(playerStart, 1f)
    }

    /** [velocityY] — пикселей в секунду, вниз положительная. */
    fun releasePlayer(velocityY: Float) {
        if (!playerDragging) return
        val open = velocityY < -600f || (velocityY < 600f && playerPull.floatValue - playerStart > 0.2f)
        playerVelocity = -velocityY / playerHeight
        if (open) showPlayer()
        playerDragging = false
    }

    fun openPlayerFromMini() {
        if (playerPull.floatValue == 0f) playerPull.floatValue = playerStart
        showPlayer()
    }

    fun showPlayer() {
        if (!MusicPlayer.hasMedia) return
        if (overlays.lastOrNull() !is Screen.Audio) push(Screen.Audio(null))
    }

    fun openFromHistory(path: String) {
        val file = File(path)
        if (file.isFile && file.canRead()) openFile(file) else say(R.string.history_unavailable)
    }

    fun openAsText(file: File) {
        FileHistory.add(getApplication(), file.absolutePath)
        push(Screen.Text(file.absolutePath))
    }

    fun share(files: List<File>) {
        val only = files.filter { it.isFile }
        if (only.isEmpty() || !OpenUtil.share(getApplication(), only)) say(R.string.cannot_share)
    }

    fun openRecent() {
        if (!ensureAccess()) return
        if (overlays.lastOrNull() !is Screen.Recent) push(Screen.Recent)
    }

    fun openAnalyzer() {
        if (!ensureAccess()) return
        val p = currentDir.value ?: StorageUtil.internalRoot()
        push(Screen.Analyzer(p.absolutePath))
    }

    // ---------------------------------------------------------------- чистка места
    private var cleanup: CleanupSession? = null

    /** Открывает чистку для папки [path] (поиск начинается заново). */
    fun openCleanup(path: String) {
        if (!ensureAccess()) return
        cleanup?.cancelAll()
        cleanup = CleanupSession(File(path), viewModelScope)
        push(Screen.Cleanup(path))
    }

    /** Текущий сеанс чистки; пока на экране что-то поверх (просмотр файла), результаты сохраняются. */
    fun cleanupFor(path: String): CleanupSession {
        val c = cleanup
        if (c != null && c.root.absolutePath == path) return c
        val n = CleanupSession(File(path), viewModelScope)
        cleanup = n
        return n
    }

    // ---------------------------------------------------------------- пакетное переименование
    fun openBatchRename() {
        val files = selectedFiles()
        if (files.size < 2) return
        push(Screen.BatchRename(files.map { it.absolutePath }))
    }

    fun batchRename(plan: List<RenamePlanItem>) {
        if (!ensureAccess()) return
        viewModelScope.launch {
            val (ok, failed) = withContext(Dispatchers.IO) { BatchRename.execute(plan) }
            clearSelection()
            reload(silent = true)
            fsVersion.update { it + 1 }
            if (overlays.lastOrNull() is Screen.BatchRename) pop()
            say(if (failed == 0) R.string.batch_renamed else R.string.batch_renamed_partial, ok, failed)
        }
    }

    // ---------------------------------------------------------------- недавние / переход к файлу
    /** Ищет новые файлы на всех накопителях. Прежний список остаётся на экране, пока идёт поиск. */
    fun scanRecent() {
        if (!ensureAccess()) return
        recentJob?.cancel()
        recentJob = viewModelScope.launch {
            recentScanning.value = true
            try {
                val hidden = settings.value.showHidden
                val dirs = roots.value.map { it.dir }.ifEmpty { listOf(StorageUtil.internalRoot()) }
                val since = System.currentTimeMillis() - RECENT_WINDOW_MS
                val found = withContext(Dispatchers.IO) {
                    RecentScanner.scan(dirs, since, hidden) { isActive }
                }
                recentAll.value = found
            } finally {
                recentScanning.value = false
            }
        }
    }

    /** Убирает из списка «Недавние» то, чего уже нет на диске (удалили, перенесли). */
    fun pruneRecent() {
        viewModelScope.launch {
            val list = recentAll.value
            val alive = withContext(Dispatchers.IO) { list.filter { it.item.file.exists() } }
            if (alive.size != list.size) recentAll.value = alive
        }
    }

    /**
     * «Показать в папке»: закрывает открытые экраны, открывает папку файла, прокручивает список к нему
     * и подсвечивает его. Музыка при этом продолжает играть.
     */
    fun revealInFolder(file: File) {
        if (!ensureAccess()) return
        val parent = file.parentFile
        if (parent == null || !parent.isDirectory || !file.exists()) {
            say(R.string.reveal_missing)
            return
        }
        overlays = emptyList()
        openDir(parent)
        highlightJob?.cancel()
        revealTick.update { it + 1 }
        highlightPath.value = file.absolutePath
        highlightJob = viewModelScope.launch {
            delay(7000)
            highlightPath.value = null
        }
    }

    /**
     * Кнопка «к играющему треку» в проводнике. Трек в открытой папке — просто прокручиваем список к нему
     * и подсвечиваем (папку не перечитываем); трек в другой папке — открываем её, как «Показать в папке».
     */
    fun locateFile(file: File) {
        if (!ensureAccess()) return
        val parent = file.parentFile
        if (parent == null || !file.exists()) {
            say(R.string.reveal_missing)
            return
        }
        if (overlays.isEmpty() && currentDir.value == parent) {
            highlightJob?.cancel()
            revealTick.update { it + 1 }
            highlightPath.value = file.absolutePath
            highlightJob = viewModelScope.launch {
                delay(7000)
                highlightPath.value = null
            }
        } else {
            revealInFolder(file)
        }
    }

    fun clearHighlight() {
        highlightJob?.cancel()
        highlightPath.value = null
    }

    // ---------------------------------------------------------------- search
    fun openSearch() {
        searchOpen.value = true
    }

    fun closeSearch() {
        searchOpen.value = false
        searchQuery.value = ""
        searchResults.value = null
    }

    fun setQuery(q: String) {
        searchQuery.value = q
    }

    fun toggleRecursive() {
        searchRecursive.value = !searchRecursive.value
    }

    // ---------------------------------------------------------------- selection / clipboard
    fun toggleSelect(item: FileItem) {
        selected.update { if (item.path in it) it - item.path else it + item.path }
    }

    fun selectAll() {
        selected.value = displayed.value.map { it.path }.toSet()
    }

    /** Отмеченное снимается, неотмеченное отмечается. */
    fun invertSelection() {
        val sel = selected.value
        selected.value = displayed.value.map { it.path }.filter { it !in sel }.toSet()
    }

    /** Имя нельзя: пустое, «.» и «..», с «/» или нулевым символом. */
    private fun badName(n: String): Boolean =
        n.isEmpty() || n == "." || n == ".." || n.contains('/') || n.contains('\u0000')

    fun clearSelection() {
        selected.value = emptySet()
    }

    private fun selectedFiles(): List<File> {
        val sel = selected.value
        return displayed.value.filter { it.path in sel }.map { it.file }
    }

    fun copySelected(cut: Boolean) {
        val files = selectedFiles()
        if (files.isEmpty()) return
        if (copyFiles(files, cut)) clearSelection()
    }

    /** Кладёт файлы в буфер обмена; вставить их можно в любой папке. true — если получилось. */
    fun copyFiles(files: List<File>, cut: Boolean, hintOpenFolder: Boolean = false): Boolean {
        if (!ensureAccess() || files.isEmpty()) return false
        ClipHub.state.value = null
        clipboard.value = Clip(files, cut)
        if (hintOpenFolder) {
            say(if (cut) R.string.cut_open_folder else R.string.copied_open_folder, files.size)
        } else {
            say(if (cut) R.string.cut_n else R.string.copied_n, files.size)
        }
        return true
    }

    fun clearClipboard() {
        clipboard.value = null
    }

    // ---------------------------------------------------------------- operations
    private fun transfer(title: String, bytesMode: Boolean = true, block: (ProgressTracker) -> Unit): Boolean {
        val started = TransferManager.run(title, bytesMode, onResult = { r -> onTransferResult(r) }, block = block)
        if (!started) say(R.string.busy)
        return started
    }

    private fun onTransferResult(r: TransferResult) {
        reload(silent = true)
        refreshRoots()
        refreshTrash()
        fsVersion.update { it + 1 }
        when (r) {
            TransferResult.Success -> say(R.string.done)
            TransferResult.Cancelled -> say(R.string.cancelled)
            is TransferResult.Failed -> {}
        }
    }

    private fun str(@StringRes id: Int): String = getApplication<Application>().getString(id)

    fun paste() {
        if (!ensureAccess()) return
        val clip = clipboard.value ?: return
        val dest = currentDir.value ?: return
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                val destCanon = dest.canonicalFile
                clip.files.filter { File(dest, it.name).exists() && it.parentFile?.canonicalFile != destCanon }
                    .map { Conflict(it.absolutePath, it.name, File(dest, it.name).side(), it.side(), FileOps.canReplace(it, File(dest, it.name))) }
            }
            Conflicts.ask(found) { choices ->
                val started = transfer(str(if (clip.cut) R.string.moving else R.string.copying)) { t ->
                    FileOps.copy(clip.files, dest, t, clip.cut, choices)
                }
                // панель «Вставить» пропадает после вставки и для копирования, и для перемещения
                if (started) clipboard.value = null
            }
        }
    }

    /** permanent = false — в корзину приложения, true — безвозвратно. */
    fun deleteFiles(files: List<File>, permanent: Boolean) {
        if (!ensureAccess()) return
        val targets = FileOps.dropNested(files)
        if (targets.isEmpty()) return
        if (!permanent && targets.any(dev.ronova.gryphonis.shizuku.ShizukuFs::restricted)) {
            say(R.string.shizuku_permanent)
            return
        }
        if (permanent) {
            transfer(str(R.string.deleting), bytesMode = false) { t -> FileOps.delete(targets, t) }
        } else {
            val app = getApplication<Application>()
            transfer(str(R.string.moving_to_trash), bytesMode = false) { t -> Trash.moveToTrash(app, targets, t) }
        }
    }

    fun deleteSelected(permanent: Boolean) {
        val files = selectedFiles()
        if (files.isEmpty()) return
        clearSelection()
        deleteFiles(files, permanent)
    }

    // ---------------------------------------------------------------- корзина
    fun refreshTrash() {
        viewModelScope.launch {
            trashItems.value = withContext(Dispatchers.IO) { Trash.list(getApplication()) }
        }
    }

    private fun purgeTrash() {
        viewModelScope.launch(Dispatchers.IO) {
            if (TransferManager.busy) return@launch
            val days = repo.flow.first().trashDays
            Trash.purgeExpired(getApplication(), days)
            trashItems.value = Trash.list(getApplication())
        }
    }

    fun restoreTrash(items: List<TrashItem>) {
        if (!ensureAccess() || items.isEmpty()) return
        val app = getApplication<Application>()
        transfer(str(R.string.restoring), bytesMode = false) { t -> Trash.restore(app, items, t) }
    }

    fun deleteTrashForever(items: List<TrashItem>) {
        if (items.isEmpty()) return
        val app = getApplication<Application>()
        transfer(str(R.string.deleting), bytesMode = false) { t -> Trash.deleteForever(app, items, t) }
    }

    // ---------------------------------------------------------------- вставка из FTP и архивов
    fun pasteExternal() {
        if (!ensureAccess()) return
        val dest = currentDir.value ?: return
        when (val c = ClipHub.state.value) {
            is ExtClip.Remote -> {
                if (!RemoteSession.connected.value) {
                    say(R.string.ftp_not_connected)
                    ClipHub.state.value = null
                    return
                }
                Conflicts.download(c.items, dest) { items, replace ->
                    val started = transfer(str(R.string.downloading)) { t ->
                        FileOps.staged(dest, replace) { RemoteSession.download(items, it, t) }
                    }
                    if (started) ClipHub.state.value = null
                }
            }
            is ExtClip.Archive -> {
                if (transfer(str(R.string.unzipping)) { t -> ArchiveOps.extractSelected(c.zip, c.paths, dest, t) }) {
                    ClipHub.state.value = null
                }
            }
            null -> {}
        }
    }

    fun clearExtClip() {
        ClipHub.state.value = null
    }

    fun extractFromArchive(zip: File, paths: List<String>, dest: File) {
        if (!ensureAccess() || paths.isEmpty()) return
        transfer(str(R.string.unzipping)) { t -> ArchiveOps.extractSelected(zip, paths, dest, t) }
    }

    fun copyFromArchive(zip: File, paths: List<String>) {
        if (paths.isEmpty()) return
        ClipHub.state.value = ExtClip.Archive(zip, paths)
        say(R.string.archive_copied_n, paths.size)
    }

    /**
     * Открывает файл из архива без распаковки: картинки, видео, музыка и текст читаются потоком прямо
     * из архива, остальное (APK, PDF и т.д.) отдаётся другому приложению через StreamProvider.
     * [siblings] — файлы той же папки архива: из них собирается очередь для листания.
     */
    fun openArchiveEntry(zip: File, entry: ArchiveEntry, siblings: List<ArchiveEntry>) {
        if (!ensureAccess()) return
        openStream(
            StreamSource.archive(zip, entry.path, entry.size),
            siblings.filter { !it.isDir }.map { StreamSource.archive(zip, it.path, it.size) },
        )
    }

    /** Открывает файл с FTP потоком, без скачивания; очередь — файлы той же папки сервера. */
    fun openRemoteFile(item: RemoteItem, siblings: List<RemoteItem>) {
        openStream(
            StreamSource.ftp(item.path, item.size),
            siblings.filter { !it.isDir }.map { StreamSource.ftp(it.path, it.size) },
        )
    }

    private fun openStream(src: StreamSource, siblings: List<StreamSource>) {
        val kind = kindOf(false, src.extension)
        val id = src.toString()
        val queue = siblings.filter { kindOf(false, it.extension) == kind }.map { it.toString() }
        when (kind) {
            FileKind.AUDIO -> {
                MusicPlayer.playIds(getApplication(), id, queue)
                push(Screen.Audio(id))
            }
            FileKind.VIDEO -> push(Screen.Video(id, queue))
            FileKind.IMAGE -> push(Screen.Image(id, queue))
            FileKind.TEXT -> push(Screen.Text(id, queue))
            FileKind.APK ->
                if (src.extension in PACKAGE_BUNDLE_EXT) installBundleStream(src)
                else if (!OpenUtil.openStream(getApplication(), src)) say(R.string.no_app_to_open)
            else -> if (!OpenUtil.openStream(getApplication(), src)) say(R.string.no_app_to_open)
        }
    }

    fun openExternalRef(ref: MediaRef) {
        if (!OpenUtil.openRef(getApplication(), ref)) say(R.string.no_app_to_open)
    }

    /** Архив, открытый из другого приложения («Открыть с помощью Gryphonis»). */
    fun openArchiveUri(uri: android.net.Uri) {
        val f = UriPaths.resolve(getApplication(), uri)
        if (f != null && f.isFile && ArchiveOps.isBrowsable(f.name)) {
            if (!ensureAccess()) return
            push(Screen.Archive(f.absolutePath))
        } else {
            say(R.string.archive_uri_unsupported)
        }
    }

    /** Открывает один файл по пути (не из текущей папки): для анализатора и архивов. */
    fun openFile(file: File) {
        if (!ensureAccess()) return
        val item = file.toFileItem()
        if (file.isFile) FileHistory.add(getApplication(), item.path)
        val queue = listOf(item.path)
        when (item.kind) {
            FileKind.AUDIO -> {
                MusicPlayer.play(getApplication(), file, listOf(file))
                push(Screen.Audio(item.path))
            }
            FileKind.VIDEO -> push(Screen.Video(item.path, queue))
            FileKind.IMAGE -> push(Screen.Image(item.path, queue))
            FileKind.TEXT -> push(Screen.Text(item.path, queue))
            FileKind.APK -> openPackage(file)
            else -> when {
                ArchiveOps.isBrowsable(item.name) -> push(Screen.Archive(item.path))
                item.kind == FileKind.OTHER && looksLikeText(file) -> push(Screen.Text(item.path, queue))
                else -> openExternal(file)
            }
        }
    }

    fun rename(item: FileItem, newName: String) {
        if (!ensureAccess()) return
        val name = newName.trim()
        if (name == item.name) return
        if (badName(name)) {
            say(R.string.name_invalid)
            return
        }
        val target = File(item.file.parentFile, name)
        if (dev.ronova.gryphonis.shizuku.ShizukuFs.restricted(item.file)) {
            viewModelScope.launch {
                if (withContext(Dispatchers.IO) { dev.ronova.gryphonis.shizuku.ShizukuFs.rename(item.file, target) }) {
                    clearSelection()
                    reload()
                } else say(R.string.rename_failed)
            }
            return
        }
        // «photo.jpg» → «Photo.jpg»: на некоторых картах/разделах это тот же самый файл, а не конфликт
        if (target.exists() && !name.equals(item.name, ignoreCase = true)) {
            say(R.string.already_exists)
            return
        }
        if (item.file.renameTo(target)) {
            clearSelection()
            reload()
        } else {
            say(R.string.rename_failed)
        }
    }

    fun create(name: String, isFolder: Boolean) {
        if (!ensureAccess()) return
        val dir = currentDir.value ?: return
        val n = name.trim()
        if (badName(n)) {
            say(R.string.name_invalid)
            return
        }
        val target = File(dir, n)
        if (target.exists()) {
            say(R.string.already_exists)
            return
        }
        val ok = try {
            if (isFolder) target.mkdirs() else target.createNewFile()
        } catch (e: Exception) {
            false
        }
        if (ok) reload() else say(R.string.create_failed)
    }

    /** [password] не пустой — ZIP шифруется AES-256. */
    fun zipSelected(name: String, password: String? = null, hideNames: Boolean = false) {
        if (!ensureAccess()) return
        val dir = currentDir.value ?: return
        val files = selectedFiles()
        if (files.isEmpty()) return
        val fileName = if (name.trim().endsWith(".zip", ignoreCase = true)) name.trim() else name.trim() + ".zip"
        val out = FileOps.uniqueTarget(dir, fileName)
        clearSelection()
        transfer(str(R.string.zipping)) { t ->
            when {
                password.isNullOrEmpty() -> FileOps.zip(files, out, t)
                hideNames -> ZipCrypt.zipHidden(files, out, password.toCharArray(), t)
                else -> ZipCrypt.zip(files, out, password.toCharArray(), t)
            }
        }
    }

    /** Запрос пароля перед распаковкой зашифрованного ZIP; wrong = прошлый пароль не подошёл. */
    data class UnzipRequest(val item: FileItem, val here: Boolean, val wrong: Boolean = false)

    var unzipPassword by mutableStateOf<UnzipRequest?>(null)

    fun unzip(item: FileItem, here: Boolean, password: String? = null) {
        if (!ensureAccess()) return
        val fmt = ArchiveFormat.of(item.name)
        val isZip = fmt == null || fmt == ArchiveFormat.ZIP
        if (isZip && password == null) {
            // зашифрованный архив — сначала спрашиваем пароль
            viewModelScope.launch {
                val encrypted = withContext(Dispatchers.IO) { ZipCrypt.isEncrypted(item.file) }
                if (encrypted) unzipPassword = UnzipRequest(item, here) else startUnzip(item, here, null)
            }
            return
        }
        startUnzip(item, here, password)
    }

    private fun startUnzip(item: FileItem, here: Boolean, password: String?) {
        val parent = item.file.parentFile ?: return
        val dest = if (here) parent else FileOps.uniqueTarget(parent, ArchiveOps.baseName(item.name))
        val fmt = ArchiveFormat.of(item.name)
        var wrong = false
        val started = TransferManager.run(
            str(R.string.unzipping),
            true,
            onResult = { r ->
                if (wrong) {
                    TransferManager.dismissError()
                    viewModelScope.launch(Dispatchers.Main) { unzipPassword = UnzipRequest(item, here, wrong = true) }
                } else {
                    onTransferResult(r)
                }
            },
        ) { t ->
            when {
                password != null -> try {
                    ZipCrypt.unzip(item.file, dest, password.toCharArray(), t)
                } catch (e: WrongZipPasswordException) {
                    wrong = true
                    if (!here) dest.deleteRecursively()
                    throw java.io.IOException(str(R.string.zip_wrong_password))
                }
                fmt == null || fmt == ArchiveFormat.ZIP -> FileOps.unzip(item.file, dest, t)
                else -> ArchiveOps.extractAll(item.file, dest, t)
            }
        }
        if (!started) say(R.string.busy)
    }

    // ---------------------------------------------------------------- «Поделиться → Gryphonis»
    /** Присланные файлы, которые ждут выбора папки; null — ничего не ждёт. */
    var incomingShare by mutableStateOf<List<SharedItem>?>(null)
        private set

    fun receiveShare(uris: List<Uri>, text: String?, subject: String?) {
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) { ShareReceiver.describe(getApplication(), uris, text, subject) }
            if (items.isEmpty()) {
                say(R.string.share_nothing)
                return@launch
            }
            overlays = emptyList()
            homeEditing = false
            clearSelection()
            closeSearch()
            incomingShare = items
            // сразу открываем папку, куда сохраняли в прошлый раз (если она ещё есть)
            val last = settings.value.shareLastDir?.let { File(it) }
            if (hasAccess && last != null && last.isDirectory && currentDir.value == null) openDir(last)
        }
    }

    fun cancelShare() {
        incomingShare = null
    }

    fun saveShareHere() {
        val items = incomingShare ?: return
        if (!ensureAccess()) return
        val dir = currentDir.value ?: return
        val app = getApplication<Application>()
        var saved: List<File> = emptyList()
        val started = TransferManager.run(
            str(R.string.share_saving),
            true,
            onResult = { r ->
                viewModelScope.launch(Dispatchers.Main) {
                    reload(silent = true)
                    refreshRoots()
                    fsVersion.update { it + 1 }
                    when (r) {
                        TransferResult.Success -> {
                            incomingShare = null
                            say(R.string.share_saved, dir.name.ifEmpty { dir.absolutePath })
                            saved.firstOrNull()?.let { f ->
                                highlightJob?.cancel()
                                highlightPath.value = f.absolutePath
                                highlightJob = viewModelScope.launch {
                                    delay(7000)
                                    highlightPath.value = null
                                }
                            }
                        }
                        TransferResult.Cancelled -> say(R.string.cancelled)
                        is TransferResult.Failed -> {}
                    }
                }
            },
        ) { t -> saved = ShareReceiver.save(app, items, dir, t) }
        if (!started) say(R.string.busy) else setPref(Keys.SHARE_LAST_DIR, dir.absolutePath)
    }

    // ---------------------------------------------------------------- сейф (тома)
    /** Пока открыто наше же системное окно (выбор файлов, папки, отпечаток) — тома не закрываются сами. */
    var vaultHold = false

    private var vaultLockJob: Job? = null

    /** Файлы из проводника ждут открытия тома. */
    data class VaultPending(val volumeId: String, val dir: String, val files: List<File>, val move: Boolean)

    var vaultPendingAdd by mutableStateOf<VaultPending?>(null)
        private set

    /** Файлы тома ждут выбора папки для извлечения. */
    data class VaultExportReq(val volumeId: String, val items: List<VEntry>)

    var vaultExport by mutableStateOf<VaultExportReq?>(null)
        private set

    var vaultBusy by mutableStateOf(false)
        private set

    var vaultError by mutableStateOf<String?>(null)

    /** После добавления в том: что можно сразу удалить (исходные файлы, папки, адреса из системного выбора). */
    data class VaultDeleteOffer(val added: Int, val files: List<File>, val roots: List<File>, val uris: List<Uri>)

    var vaultDeleteOffer by mutableStateOf<VaultDeleteOffer?>(null)
        private set

    fun dismissDeleteOffer() {
        vaultDeleteOffer = null
    }

    fun confirmDeleteOriginals() {
        val o = vaultDeleteOffer ?: return
        vaultDeleteOffer = null
        val app = getApplication<Application>()
        viewModelScope.launch {
            val (ok, fail) = withContext(Dispatchers.IO) { Vaults.deleteOriginals(app, o.files, o.roots, o.uris) }
            reload(silent = true)
            refreshRoots()
            fsVersion.update { it + 1 }
            if (fail == 0) say(R.string.vault_originals_deleted, ok) else say(R.string.vault_originals_partial, ok, fail)
        }
    }

    /** Для какого тома сейчас показан запрос пароля (null — ни для какого). */
    var vaultUnlockFor by mutableStateOf<String?>(null)

    private fun vaultScreensOpen() = overlays.any { it is Screen.Vault || it is Screen.VaultBrowse || it is Screen.VaultAdd || it is Screen.VaultSettings || it is Screen.VaultMedia }

    /** Автоблокировка после ухода из приложения (задержка — в настройках сейфа). */
    private fun scheduleVaultLock(foregroundNow: Boolean) {
        vaultLockJob?.cancel()
        if (foregroundNow || Vaults.opened.value.isEmpty()) return
        val delaySec = Vaults.prefs.value.autoLockSec
        if (delaySec < 0) return
        vaultLockJob = viewModelScope.launch {
            delay(delaySec * 1000L)
            while (vaultHold || TransferManager.busy) {
                if (foreground) return@launch
                delay(1000)
            }
            if (!foreground) {
                vaultExport = null
                lockAllVolumes()
            }
        }
    }

    fun openVault() {
        Vaults.load(getApplication())
        if (overlays.lastOrNull() !is Screen.Vault) push(Screen.Vault)
    }

    /** Выход из сейфа (с главного экрана томов). */
    fun leaveVault() {
        pop()
        vaultPendingAdd = null
        vaultUnlockFor = null
        if (Vaults.prefs.value.closeOnLeave && vaultExport == null && !vaultScreensOpen()) lockAllVolumes()
    }

    private fun dropTempScreens(id: String?) {
        val app = getApplication<Application>()
        MusicPlayer.currentPath?.let { if (Vaults.isTemp(app, it)) MusicPlayer.stopAndClose() }
        overlays = overlays.filterNot { s ->
            val p = when (s) {
                is Screen.Image -> s.path
                is Screen.Video -> s.path
                is Screen.Text -> s.path
                is Screen.Audio -> s.path
                is Screen.Archive -> s.path
                else -> null
            }
            (p != null && Vaults.isTemp(app, p)) || (s is Screen.VaultBrowse && (id == null || s.volumeId == id)) ||
                (s is Screen.VaultMedia && (id == null || s.volumeId == id))
        }
    }

    fun lockVolume(id: String) {
        dropTempScreens(id)
        Vaults.lock(getApplication(), id)
        if (vaultExport?.volumeId == id) vaultExport = null
    }

    fun lockAllVolumes() {
        dropTempScreens(null)
        Vaults.lockAll(getApplication())
    }

    fun cancelUnlock() {
        vaultUnlockFor = null
        vaultPendingAdd = null
        vaultError = null
    }

    /** Нажали на том: открытый — внутрь, закрытый — запрос пароля. */
    fun openVolume(id: String) {
        if (Vaults.isOpen(id)) {
            push(Screen.VaultBrowse(id))
        } else {
            vaultError = null
            vaultUnlockFor = id
        }
    }

    private fun afterUnlock(id: String) {
        vaultError = null
        vaultUnlockFor = null
        val pending = vaultPendingAdd
        if (pending != null && pending.volumeId == id) {
            vaultPendingAdd = null
            addToVault(pending.volumeId, pending.dir, pending.files, pending.move)
        }
        if (overlays.lastOrNull() !is Screen.VaultBrowse) push(Screen.VaultBrowse(id))
    }

    fun unlockVolume(id: String, password: String) {
        if (vaultBusy) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            vaultBusy = true
            try {
                val ok = withContext(Dispatchers.IO) { Vaults.unlock(app, id, password.toCharArray()) }
                if (ok) afterUnlock(id) else vaultError = str(R.string.vault_wrong_password)
            } catch (e: Exception) {
                vaultError = e.message ?: e.javaClass.simpleName
            } finally {
                vaultBusy = false
            }
        }
    }

    fun unlockVolumeBio(id: String, cipher: javax.crypto.Cipher) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { Vaults.unlockWithBio(id, cipher) }
                afterUnlock(id)
            } catch (e: Exception) {
                vaultError = str(R.string.vault_bio_failed)
            }
        }
    }

    /** Создание тома. [dir] = null — скрытый том во внутренней памяти. [onCreated] получает id (для включения отпечатка). */
    fun createVolume(
        name: String,
        dir: File?,
        type: VolumeType,
        cipher: VolumeCipher,
        password: String,
        remember: Boolean,
        onCreated: (String) -> Unit,
    ) {
        if (vaultBusy) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            vaultBusy = true
            try {
                val v = withContext(Dispatchers.IO) {
                    Vaults.create(app, name, dir, type, cipher, password.toCharArray(), remember, "Gryphonis ${appVersion()}")
                }
                vaultError = null
                // экран добавления закрываем, открываем новый том
                overlays = overlays.filterNot { it is Screen.VaultAdd }
                push(Screen.VaultBrowse(v.id))
                onCreated(v.id)
            } catch (e: Exception) {
                vaultError = e.message ?: e.javaClass.simpleName
            } finally {
                vaultBusy = false
            }
        }
    }

    private fun appVersion(): String = try {
        val app = getApplication<Application>()
        app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    /** Существующий том из папки: добавляем в список и сразу просим пароль. */
    fun addExistingVolume(dir: File, remember: Boolean) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            try {
                val v = withContext(Dispatchers.IO) { Vaults.addExisting(app, dir, remember) }
                overlays = overlays.filterNot { it is Screen.VaultAdd }
                vaultError = null
                vaultUnlockFor = v.id
            } catch (e: Exception) {
                vaultError = e.message ?: e.javaClass.simpleName
            }
        }
    }

    fun changeVolumePassword(id: String, old: String, new: String) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            vaultBusy = true
            val ok = withContext(Dispatchers.IO) {
                try {
                    Vaults.changePassword(app, id, old.toCharArray(), new.toCharArray())
                } catch (e: Exception) {
                    false
                }
            }
            vaultBusy = false
            say(if (ok) R.string.vault_password_changed else R.string.vault_wrong_password)
        }
    }

    fun enableVolumeBio(id: String, cipher: javax.crypto.Cipher) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    Vaults.saveBio(app, id, cipher)
                    true
                } catch (e: Exception) {
                    false
                }
            }
            say(if (ok) R.string.vault_bio_on else R.string.vault_bio_failed)
        }
    }

    fun disableVolumeBio(id: String) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { Vaults.disableBio(app, id) }
            say(R.string.vault_bio_off)
        }
    }

    fun renameVolume(id: String, name: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        val app = getApplication<Application>()
        viewModelScope.launch { withContext(Dispatchers.IO) { Vaults.rename(app, id, n) } }
    }

    fun forgetVolume(id: String) {
        dropTempScreens(id)
        val app = getApplication<Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { Vaults.forget(app, id) }
            say(R.string.vault_forgotten)
        }
    }

    fun destroyVolume(id: String) {
        dropTempScreens(id)
        val app = getApplication<Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { Vaults.destroy(app, id) }
            say(R.string.vault_deleted)
        }
    }

    fun setVaultPrefs(p: VaultPrefs) {
        Vaults.setPrefs(getApplication(), p)
    }

    /** Из проводника «В сейф»: закрытый том сначала попросит пароль или отпечаток. */
    fun addToVault(volumeId: String, dir: String, files: List<File>, move: Boolean) {
        if (files.isEmpty()) return
        clearSelection()
        if (!Vaults.isOpen(volumeId)) {
            vaultPendingAdd = VaultPending(volumeId, dir, files, move)
            openVault()
            vaultError = null
            vaultUnlockFor = volumeId
            return
        }
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                val there = runCatching { Vaults.entries(volumeId, dir) }.getOrDefault(emptyList())
                files.mapNotNull { f ->
                    there.firstOrNull { it.name.equals(f.name, ignoreCase = true) }
                        ?.let { Conflict(f.absolutePath, f.name, Side(it.isDir, it.size, it.modified), f.side()) }
                }
            }
            Conflicts.ask(found) { choices ->
                val list = files.filter { choices[it.absolutePath] != ConflictChoice.SKIP }
                val replace = choices.filterValues { it == ConflictChoice.REPLACE }.keys
                if (list.isNotEmpty()) startVaultAdd(volumeId, dir, list, move, replace)
            }
        }
    }

    private fun startVaultAdd(volumeId: String, dir: String, list: List<File>, move: Boolean, replace: Set<String>) {
        val app = getApplication<Application>()
        var done: List<File> = emptyList()
        val started = TransferManager.run(
            str(if (move) R.string.vault_moving else R.string.vault_adding),
            true,
            onResult = { r ->
                viewModelScope.launch(Dispatchers.Main) {
                    reload(silent = true)
                    refreshRoots()
                    fsVersion.update { it + 1 }
                    if (r is TransferResult.Success) {
                        // «Переместить» удаляет сразу, «Добавить» спрашивает, что делать с исходными файлами
                        if (!move && done.isNotEmpty()) vaultDeleteOffer = VaultDeleteOffer(done.size, done, list, emptyList())
                        else say(R.string.vault_added, done.size)
                    }
                    if (r is TransferResult.Cancelled) say(R.string.cancelled)
                }
            },
        ) { t ->
            done = Vaults.importFiles(volumeId, dir, list, t, replace)
            if (replace.isNotEmpty()) Vaults.clearTemp(app, volumeId)
            if (move) {
                // оригиналы удаляются насовсем, не в корзину: иначе там осталась бы открытая копия
                val gone = ArrayList<String>()
                for (f in done) if (f.delete()) gone.add(f.absolutePath)
                for (src in list) if (src.isDirectory) {
                    src.walkBottomUp().filter { it.isDirectory && (it.list()?.isEmpty() == true) }.forEach { it.delete() }
                }
                if (gone.isNotEmpty()) MediaScannerConnection.scanFile(app, gone.toTypedArray(), null, null)
            }
        }
        if (!started) say(R.string.busy)
    }

    fun importUrisToVolume(id: String, dir: String, uris: List<Uri>) {
        if (uris.isEmpty() || !Vaults.isOpen(id)) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                val there = runCatching { Vaults.entries(id, dir) }.getOrDefault(emptyList())
                uris.mapNotNull { u ->
                    val (name, size) = Vaults.describe(app, u)
                    there.firstOrNull { it.name.equals(name, ignoreCase = true) }
                        ?.let { Conflict(u.toString(), name, Side(it.isDir, it.size, it.modified), Side(false, size, 0L)) }
                }
            }
            Conflicts.ask(found) { choices ->
                val list = uris.filter { choices[it.toString()] != ConflictChoice.SKIP }
                if (list.isNotEmpty()) startUriImport(id, dir, list, choices.filterValues { it == ConflictChoice.REPLACE }.keys)
            }
        }
    }

    private fun startUriImport(id: String, dir: String, uris: List<Uri>, replace: Set<String>) {
        val app = getApplication<Application>()
        val started = TransferManager.run(
            str(R.string.vault_adding),
            true,
            onResult = { r ->
                viewModelScope.launch(Dispatchers.Main) {
                    if (r is TransferResult.Success) vaultDeleteOffer = VaultDeleteOffer(uris.size, emptyList(), emptyList(), uris)
                    if (r is TransferResult.Cancelled) say(R.string.cancelled)
                }
            },
        ) { t ->
            Vaults.importUris(app, id, dir, uris, t, replace)
            if (replace.isNotEmpty()) Vaults.clearTemp(app, id)
        }
        if (!started) say(R.string.busy)
    }

    fun openVaultEntry(id: String, e: VEntry, siblings: List<VEntry>) {
        // фото, видео и музыка открываются сразу, потоком; остальным типам нужна временная копия
        fun kind(v: VEntry) = dev.ronova.gryphonis.data.kindOf(false, v.name.substringAfterLast('.', "").lowercase())
        val k = kind(e)
        if (k == FileKind.IMAGE || k == FileKind.VIDEO || k == FileKind.AUDIO) {
            val queue = siblings.filter { !it.isDir && kind(it) == k }
            push(Screen.VaultMedia(id, queue, queue.indexOfFirst { it.path == e.path }.coerceAtLeast(0)))
            return
        }
        val app = getApplication<Application>()
        var file: File? = null
        val started = TransferManager.run(
            str(R.string.vault_opening),
            true,
            onResult = { r ->
                val f = file
                if (r is TransferResult.Success && f != null) {
                    viewModelScope.launch(Dispatchers.Main) { if (Vaults.isOpen(id)) openVaultTemp(f) }
                }
            },
        ) { t -> file = Vaults.openTemp(app, id, e, t) }
        if (!started) say(R.string.busy)
    }

    /** Как openFile, но без истории и «Недавних»: расшифрованная копия не должна нигде оставлять след. */
    private fun openVaultTemp(file: File) {
        val item = file.toFileItem()
        val queue = listOf(item.path)
        when (item.kind) {
            FileKind.AUDIO -> {
                MusicPlayer.play(getApplication(), file, listOf(file))
                push(Screen.Audio(item.path))
            }
            FileKind.VIDEO -> push(Screen.Video(item.path, queue))
            FileKind.IMAGE -> push(Screen.Image(item.path, queue))
            FileKind.TEXT -> push(Screen.Text(item.path, queue))
            else -> when {
                ArchiveOps.isBrowsable(item.name) -> push(Screen.Archive(item.path))
                item.kind == FileKind.OTHER && looksLikeText(file) -> push(Screen.Text(item.path, queue))
                else -> openExternal(file)
            }
        }
    }

    private fun vaultIo(block: () -> Unit) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: Exception) {
                say(R.string.vault_error_detail, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun vaultMkdir(id: String, dir: String, name: String) {
        val n = name.trim()
        if (!VPath.validName(n)) {
            say(R.string.name_invalid)
            return
        }
        vaultIo { Vaults.mkdir(id, dir, n) }
    }

    /** Скопированное или вырезанное внутри тома. */
    data class VaultClip(val volumeId: String, val items: List<VEntry>, val cut: Boolean)

    var vaultClip by mutableStateOf<VaultClip?>(null)

    fun vaultPaste(id: String, dir: String) {
        val clip = vaultClip?.takeIf { it.volumeId == id } ?: return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                val there = runCatching { Vaults.entries(id, dir) }.getOrDefault(emptyList())
                clip.items.filter { VPath.parent(it.path) != dir }.mapNotNull { e ->
                    there.firstOrNull { it.name == e.name }
                        ?.let { Conflict(e.path, e.name, Side(it.isDir, it.size, it.modified), Side(e.isDir, e.size, e.modified)) }
                }
            }
            Conflicts.ask(found) { choices ->
                val started = transfer(str(if (clip.cut) R.string.moving else R.string.copying)) { t ->
                    Vaults.paste(app, id, clip.items, dir, clip.cut, choices, t)
                }
                if (started) {
                    vaultClip = null
                }
            }
        }
    }

    fun vaultDelete(id: String, paths: List<String>) {
        val app = getApplication<Application>()
        vaultIo { Vaults.delete(app, id, paths) }
    }

    fun vaultRename(id: String, path: String, name: String) {
        val n = name.trim()
        if (!VPath.validName(n)) {
            say(R.string.name_invalid)
            return
        }
        val app = getApplication<Application>()
        vaultIo { Vaults.renameEntry(app, id, path, n) }
    }

    /** «Извлечь»: сейф уступает место проводнику, где выбирается папка. */
    fun startVaultExport(id: String, items: List<VEntry>) {
        if (items.isEmpty()) return
        vaultExport = VaultExportReq(id, items)
        overlays = emptyList()
    }

    fun cancelVaultExport() {
        vaultExport = null
        if (Vaults.prefs.value.closeOnLeave && !vaultScreensOpen()) lockAllVolumes()
    }

    fun saveVaultExportHere() {
        val req = vaultExport ?: return
        if (!ensureAccess()) return
        val dir = currentDir.value ?: return
        val found = req.items.filter { File(dir, it.name).exists() }
            .map { Conflict(it.path, it.name, File(dir, it.name).side(), Side(it.isDir, it.size, it.modified)) }
        Conflicts.ask(found) { choices ->
            val items = req.items.filter { choices[it.path] != ConflictChoice.SKIP }
            val replace = items.filter { choices[it.path] == ConflictChoice.REPLACE }.map { it.name }.toSet()
            if (items.isEmpty()) {
                vaultExport = null
            } else {
                startVaultExport(req.volumeId, items, dir, replace)
            }
        }
    }

    private fun startVaultExport(volumeId: String, items: List<VEntry>, dir: File, replace: Set<String>) {
        val app = getApplication<Application>()
        var out: List<File> = emptyList()
        val started = TransferManager.run(
            str(R.string.vault_extracting),
            true,
            onResult = { r ->
                viewModelScope.launch(Dispatchers.Main) {
                    reload(silent = true)
                    fsVersion.update { it + 1 }
                    if (r is TransferResult.Success) {
                        vaultExport = null
                        if (Vaults.prefs.value.closeOnLeave && !vaultScreensOpen()) lockAllVolumes()
                        say(R.string.vault_extracted, dir.name.ifEmpty { dir.absolutePath })
                        out.firstOrNull()?.let { f ->
                            highlightJob?.cancel()
                            highlightPath.value = f.absolutePath
                            highlightJob = viewModelScope.launch {
                                delay(7000)
                                highlightPath.value = null
                            }
                        }
                    }
                    if (r is TransferResult.Cancelled) say(R.string.cancelled)
                }
            },
        ) { t ->
            val moved = FileOps.staged(dir, replace) { out = Vaults.export(volumeId, items, it, t) }
            if (moved.isNotEmpty()) out = moved
            MediaScannerConnection.scanFile(app, out.map { it.absolutePath }.toTypedArray(), null, null)
        }
        if (!started) say(R.string.busy)
    }

    // ---------------------------------------------------------------- резервная копия настроек
    fun exportSettings(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val json = SettingsBackup.export(app, repo).toByteArray(Charsets.UTF_8)
                    val out = try {
                        app.contentResolver.openOutputStream(uri, "wt")
                    } catch (e: Exception) {
                        app.contentResolver.openOutputStream(uri, "w")
                    } ?: return@withContext false
                    out.use { it.write(json) }
                    true
                } catch (e: Exception) {
                    false
                }
            }
            say(if (ok) R.string.export_done else R.string.backup_failed)
        }
    }

    fun importSettings(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                try {
                    val bytes = app.contentResolver.openInputStream(uri)?.use { input ->
                        val buf = java.io.ByteArrayOutputStream()
                        val chunk = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(chunk)
                            if (n < 0) break
                            buf.write(chunk, 0, n)
                            if (buf.size() > 8 * 1024 * 1024) throw SettingsBackup.NotABackupException()
                        }
                        buf.toByteArray()
                    } ?: return@withContext R.string.backup_failed
                    SettingsBackup.import(app, repo, String(bytes, Charsets.UTF_8))
                    R.string.import_done
                } catch (e: SettingsBackup.NotABackupException) {
                    R.string.import_bad_file
                } catch (e: Exception) {
                    R.string.backup_failed
                }
            }
            say(msg)
        }
    }

    fun hash(file: File) {
        if (!ensureAccess()) return
        var result: Checksums? = null
        TransferManager.run(
            str(R.string.calculating_checksums),
            true,
            onResult = { r ->
                val sums = result
                if (r is TransferResult.Success && sums != null) hashResult.value = file.name to sums
                if (r is TransferResult.Cancelled) say(R.string.cancelled)
            },
        ) { t -> result = FileOps.checksums(file, t) }
    }

    fun uploadSelectedToRemote() {
        if (!RemoteSession.connected.value) {
            say(R.string.ftp_not_connected)
            return
        }
        val files = selectedFiles()
        if (files.isEmpty()) return
        clearSelection()
        val target = RemoteSession.cwd
        Conflicts.upload(viewModelScope, files, target) { list, replace ->
            transfer(str(R.string.uploading)) { t -> RemoteSession.upload(list, target, t, replace) }
        }
    }
}
