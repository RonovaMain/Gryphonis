/*
 * Copyright (c) 2026 Ronova
 * MainActivity.kt is part of Gryphonis.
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

import android.view.KeyEvent
import dev.ronova.gryphonis.ui.tv.RemoteHighlight
import dev.ronova.gryphonis.appearance.AppIconSync
import dev.ronova.gryphonis.appearance.rememberLook
import android.graphics.Color as AndroidColor
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ronova.gryphonis.data.ThemeMode
import dev.ronova.gryphonis.ui.GryphonisRoot
import dev.ronova.gryphonis.ui.MainViewModel
import dev.ronova.gryphonis.ui.theme.GryphonisTheme

class MainActivity : FragmentActivity() {

    private val vm: MainViewModel by viewModels()

    companion object {
        const val EXTRA_OPEN_PLAYER = "open_player"
        const val EXTRA_OPEN_DIR = "open_dir"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val look by rememberLook()
            AppIconSync(applicationContext, settings.palette, look)
            val dark = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            DisposableEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                this@MainActivity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            GryphonisTheme(darkTheme = dark, dynamicColor = settings.dynamicColor, palette = settings.palette, amoled = look.amoled) {
                RemoteHighlight { GryphonisRoot(vm) }
            }
        }
    }

    /** Кнопки геймпада → привычные кнопки пульта: A — «ОК», B — «назад», X/Y/Start — «меню». */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val mapped = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_DPAD_CENTER
            KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BACK
            KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_START -> KeyEvent.KEYCODE_MENU
            else -> return super.dispatchKeyEvent(event)
        }
        return super.dispatchKeyEvent(
            KeyEvent(
                event.downTime, event.eventTime, event.action, mapped, event.repeatCount,
                event.metaState, event.deviceId, event.scanCode, event.flags, event.source,
            )
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val i = intent ?: return
        if (i.action == Intent.ACTION_SEND || i.action == Intent.ACTION_SEND_MULTIPLE) {
            receiveShare(i)
            return
        }
        val data = i.data
        if (i.action == Intent.ACTION_VIEW && data != null) {
            i.data = null
            vm.openArchiveUri(data)
            return
        }
        val dir = i.getStringExtra(EXTRA_OPEN_DIR)
        if (dir != null) {
            i.removeExtra(EXTRA_OPEN_DIR)
            vm.openDirFromShortcut(dir)
            return
        }
        if (i.getBooleanExtra(EXTRA_OPEN_PLAYER, false)) {
            i.removeExtra(EXTRA_OPEN_PLAYER)
            vm.showPlayer()
        }
    }

    /** «Поделиться → Gryphonis»: файлы (EXTRA_STREAM / ClipData) или просто текст. */
    private fun receiveShare(i: Intent) {
        val uris = LinkedHashSet<Uri>()
        if (i.action == Intent.ACTION_SEND) {
            IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)?.let { uris.add(it) }
        } else {
            IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java)?.let { uris.addAll(it) }
        }
        // некоторые приложения кладут файлы только в ClipData
        i.clipData?.let { clip ->
            for (n in 0 until clip.itemCount) clip.getItemAt(n).uri?.let { uris.add(it) }
        }
        val text = i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        val subject = i.getStringExtra(Intent.EXTRA_SUBJECT)
        // чтобы при повороте экрана или возврате в приложение не принять то же самое ещё раз
        i.action = null
        i.removeExtra(Intent.EXTRA_STREAM)
        i.removeExtra(Intent.EXTRA_TEXT)
        vm.receiveShare(uris.toList(), text, subject)
    }

    override fun onResume() {
        super.onResume()
        vm.onForeground(true)
    }

    override fun onPause() {
        vm.onForeground(false)
        super.onPause()
    }
}
