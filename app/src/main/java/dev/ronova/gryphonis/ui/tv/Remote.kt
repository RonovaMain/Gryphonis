/*
 * Copyright (c) 2026 Ronova
 * Remote.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.ui.tv

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.KeyEvent as AKey
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Всё для управления с пульта и геймпада (Android TV и не только). */

fun Context.isTelevision(): Boolean =
    packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        (resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION

/** true — пользуются кнопками (пульт, геймпад, клавиатура), а не пальцем. */
@Composable
fun usingRemote(): Boolean {
    val ctx = LocalContext.current
    val tv = remember(ctx) { ctx.isTelevision() }
    return tv || LocalInputModeManager.current.inputMode == InputMode.Keyboard
}

fun isOkKey(code: Int): Boolean =
    code == AKey.KEYCODE_DPAD_CENTER || code == AKey.KEYCODE_ENTER ||
        code == AKey.KEYCODE_NUMPAD_ENTER || code == AKey.KEYCODE_BUTTON_A

/** Заметная подсветка выбранного элемента: стандартную с дивана не видно. */
@Composable
fun RemoteHighlight(content: @Composable () -> Unit) {
    val config = if (usingRemote()) {
        RippleConfiguration(rippleAlpha = RippleAlpha(0.16f, 0.38f, 0.08f, 0.2f))
    } else {
        LocalRippleConfiguration.current
    }
    CompositionLocalProvider(LocalRippleConfiguration provides config, content = content)
}

/** Пока [blocked], фокус не может зайти в эту часть интерфейса (она закрыта другим экраном). */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.focusBlocked(blocked: Boolean): Modifier =
    focusProperties { enter = { if (blocked) FocusRequester.Cancel else FocusRequester.Default } }.focusGroup()

/** FocusRequester, который сам забирает фокус, когда управляют кнопками. */
@Composable
fun rememberRemoteFocus(key: Any?, delayMs: Long = 150, enabled: Boolean = true): FocusRequester {
    val requester = remember { FocusRequester() }
    val remote = usingRemote()
    LaunchedEffect(key, remote, enabled) {
        if (remote && enabled) {
            delay(delayMs)
            runCatching { requester.requestFocus() }
        }
    }
    return requester
}

/**
 * combinedClickable, в котором долгое нажатие работает и с пульта: удержание «ОК» или кнопка «Меню».
 * Кнопки «ОК» обрабатываются здесь целиком, чтобы клик и удержание не срабатывали дважды.
 */
fun Modifier.remoteCombinedClickable(onClick: () -> Unit, onLongClick: () -> Unit): Modifier = composed {
    val click by rememberUpdatedState(onClick)
    val long by rememberUpdatedState(onLongClick)
    var downAt by remember { mutableLongStateOf(0L) }
    var longDone by remember { mutableStateOf(false) }
    Modifier
        .onPreviewKeyEvent { event ->
            val key = event.nativeKeyEvent
            when {
                key.keyCode == AKey.KEYCODE_MENU -> {
                    if (event.type == KeyEventType.KeyUp) long()
                    true
                }
                isOkKey(key.keyCode) -> {
                    if (event.type == KeyEventType.KeyDown) {
                        if (key.repeatCount == 0) {
                            downAt = key.eventTime
                            longDone = false
                        } else if (downAt != 0L && !longDone && key.eventTime - downAt >= 500) {
                            longDone = true
                            long()
                        }
                    } else if (event.type == KeyEventType.KeyUp) {
                        // «отпускание» без нажатия (фокус только что переехал сюда) не считается
                        if (downAt != 0L && !longDone) click()
                        downAt = 0L
                    }
                    true
                }
                else -> false
            }
        }
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
}

/** Для элементов со своими жестами касания: делает их доступными с пульта. */
fun Modifier.remoteClickable(onClick: () -> Unit): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val color = MaterialTheme.colorScheme.primary
    Modifier
        .onFocusChanged { focused = it.isFocused }
        .onKeyEvent {
            if (isOkKey(it.nativeKeyEvent.keyCode)) {
                if (it.type == KeyEventType.KeyUp) onClick()
                true
            } else {
                false
            }
        }
        .focusable()
        .then(if (focused) Modifier.border(3.dp, color, RoundedCornerShape(20.dp)) else Modifier)
}
