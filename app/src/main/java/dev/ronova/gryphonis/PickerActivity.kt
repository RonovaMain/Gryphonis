/*
 * Copyright (c) 2026 Ronova
 * PickerActivity.kt is part of Gryphonis.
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

package dev.ronova.gryphonis

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.ronova.gryphonis.data.AppSettings
import dev.ronova.gryphonis.data.ThemeMode
import dev.ronova.gryphonis.data.Trash
import dev.ronova.gryphonis.ui.theme.GryphonisTheme
import dev.ronova.gryphonis.ui.tv.RemoteHighlight
import dev.ronova.gryphonis.util.StorageUtil
import dev.ronova.gryphonis.util.formatSize
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Выбор файла для других приложений (GET_CONTENT / OPEN_DOCUMENT / PICK), удобный и с пульта. */
class PickerActivity : ComponentActivity() {

    private var access by mutableStateOf(false)

    override fun onResume() {
        super.onResume()
        access = StorageUtil.hasAccess(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val multiple = intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
        // фильтруем только картинки/видео/звук: у ключей и конфигов MIME-тип часто неизвестен системе
        val asked = intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.toList()
            ?: listOfNotNull(intent.type)
        val media = asked.takeIf { list ->
            list.isNotEmpty() && list.all { it.startsWith("image/") || it.startsWith("video/") || it.startsWith("audio/") }
        }
        setContent {
            val flow = remember { (application as GryphonisApp).settingsRepo.flow }
            val s by flow.collectAsState(initial = AppSettings())
            val dark = when (s.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            GryphonisTheme(darkTheme = dark, dynamicColor = s.dynamicColor, palette = s.palette) {
                RemoteHighlight { Picker(multiple, media, s.showHidden) }
            }
        }
    }

    private fun matches(f: File, types: List<String>?): Boolean {
        if (types == null) return true
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: return false
        return types.any { it == mime || (it.endsWith("/*") && mime.startsWith(it.dropLast(1))) }
    }

    private fun finishWith(files: Collection<File>) {
        val uris: List<Uri> = files.map { FileProvider.getUriForFile(this, "$packageName.fileprovider", it) }
        val result = Intent().addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (intent.action == Intent.ACTION_OPEN_DOCUMENT) {
            result.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        result.data = uris.first()
        result.clipData = ClipData.newRawUri("", uris.first()).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        setResult(RESULT_OK, result)
        finish()
    }

    @androidx.compose.runtime.Composable
    private fun Picker(multiple: Boolean, types: List<String>?, showHidden: Boolean) {
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            access = StorageUtil.hasAccess(this)
        }
        val roots = remember(access) { StorageUtil.roots(this) }
        var path by rememberSaveable { mutableStateOf<String?>(null) }
        var selected by remember { mutableStateOf(emptySet<File>()) }
        // одна память — список накопителей не нужен
        val dir = path?.let { File(it) } ?: roots.singleOrNull()?.dir
        val atRoot = roots.any { it.dir == dir }
        fun up() {
            path = if (atRoot) null else dir?.parent
        }
        BackHandler(enabled = path != null && !(atRoot && roots.size == 1)) { up() }

        val files by produceState(emptyList<File>(), dir, access, showHidden) {
            value = withContext(Dispatchers.IO) {
                dir?.listFiles()?.filter {
                    !Trash.isTrashName(it.name) && (showHidden || !it.name.startsWith(".")) &&
                        (it.isDirectory || matches(it, types))
                }?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() }).orEmpty()
            }
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            if (atRoot || dir == null) stringResource(R.string.picker_title) else dir.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = {
                            if (path == null || (atRoot && roots.size == 1)) finish() else up()
                        }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) }
                    },
                )
            },
            bottomBar = {
                if (selected.isNotEmpty()) {
                    Button(
                        onClick = { finishWith(selected) },
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
                    ) { Text(stringResource(R.string.picker_select, selected.size)) }
                }
            },
        ) { padding ->
            if (!access) {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Button(onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            StorageUtil.openAllFilesSettings(this@PickerActivity)
                        } else {
                            permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        }
                    }) { Text(stringResource(R.string.set_all_files)) }
                }
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                    if (dir == null) {
                        items(roots) { root ->
                            ListItem(
                                headlineContent = { Text(root.name) },
                                leadingContent = { Icon(Icons.Rounded.Storage, null) },
                                modifier = Modifier.clickable { path = root.dir.path },
                            )
                        }
                    } else {
                        items(files, key = { it.path }) { f ->
                            val folder = f.isDirectory
                            ListItem(
                                headlineContent = { Text(f.name) },
                                supportingContent = if (folder) null else {
                                    { Text(formatSize(this@PickerActivity, f.length())) }
                                },
                                leadingContent = {
                                    Icon(if (folder) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile, null)
                                },
                                trailingContent = if (folder || !multiple) null else {
                                    { Checkbox(checked = f in selected, onCheckedChange = null) }
                                },
                                modifier = Modifier.clickable {
                                    when {
                                        folder -> path = f.path
                                        multiple -> selected = if (f in selected) selected - f else selected + f
                                        else -> finishWith(listOf(f))
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
