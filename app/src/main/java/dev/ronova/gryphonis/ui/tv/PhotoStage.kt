package dev.ronova.gryphonis.ui.tv

import android.view.KeyEvent as AKey
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Листание фото кнопками: ←/→ — соседнее фото, «ОК» — скрыть/показать панель, ↑ — на панель. */
@Composable
fun PhotoStage(
    pager: PagerState,
    uiVisible: Boolean,
    onUiVisible: (Boolean) -> Unit,
    stage: FocusRequester,
    bar: FocusRequester,
) {
    val scope = rememberCoroutineScope()
    val remote = usingRemote()
    LaunchedEffect(uiVisible, remote) {
        if (remote && !uiVisible) runCatching { stage.requestFocus() }
    }
    fun go(step: Int) {
        val page = (pager.currentPage + step).coerceIn(0, pager.pageCount - 1)
        scope.launch { pager.animateScrollToPage(page) }
    }
    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(stage)
            .onKeyEvent { e ->
                val code = e.nativeKeyEvent.keyCode
                val down = e.type == KeyEventType.KeyDown
                when {
                    code == AKey.KEYCODE_DPAD_LEFT || code == AKey.KEYCODE_BUTTON_L1 -> { if (down) go(-1); true }
                    code == AKey.KEYCODE_DPAD_RIGHT || code == AKey.KEYCODE_BUTTON_R1 -> { if (down) go(1); true }
                    isOkKey(code) -> { if (e.type == KeyEventType.KeyUp) onUiVisible(!uiVisible); true }
                    code == AKey.KEYCODE_DPAD_UP -> {
                        if (down) {
                            onUiVisible(true)
                            scope.launch {
                                delay(120)
                                runCatching { bar.requestFocus() }
                            }
                        }
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
    )
}
