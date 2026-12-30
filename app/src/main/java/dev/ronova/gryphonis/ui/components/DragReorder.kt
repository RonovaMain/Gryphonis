/*
 * Copyright (c) 2026 Ronova
 * DragReorder.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Перетаскивание строк в LazyColumn за «ручку». Пока строку тянут, соседние расходятся в стороны
 * ([onSwap] меняет их местами в локальном списке), а когда отпустили — [onFinished] получает
 * позицию, откуда трек взяли, и позицию, куда положили.
 */
class ReorderState internal constructor(
    private val listState: LazyListState,
    private val scope: CoroutineScope,
    private val onSwap: (from: Int, to: Int) -> Unit,
    private val onFinished: (from: Int, to: Int) -> Unit,
) {
    /** Позиция строки, которую тянут сейчас (null — ничего не тянут). */
    var draggingIndex by mutableStateOf<Int?>(null)
        private set

    /** Строка, которая после отпускания плавно «садится» на своё место. */
    var settlingIndex by mutableStateOf<Int?>(null)
        private set
    val settlingOffset = Animatable(0f)

    internal val scrollChannel = Channel<Float>(Channel.CONFLATED)

    private var startIndex = -1
    private var dragDelta by mutableFloatStateOf(0f)
    private var initialOffset by mutableIntStateOf(0)

    private val draggingInfo: LazyListItemInfo?
        get() = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == draggingIndex }

    /** Смещение перетаскиваемой строки относительно её текущего места в списке. */
    val draggingOffset: Float
        get() = draggingInfo?.let { initialOffset + dragDelta - it.offset } ?: 0f

    fun onDragStart(index: Int) {
        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
        startIndex = index
        draggingIndex = index
        initialOffset = info.offset
        dragDelta = 0f
    }

    fun onDrag(dy: Float) {
        if (draggingIndex == null) return
        dragDelta += dy
        val dragged = draggingInfo ?: return
        val start = dragged.offset + draggingOffset
        val end = start + dragged.size
        val middle = start + (end - start) / 2f
        val target = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
            middle.toInt() in item.offset..(item.offset + item.size) && item.index != dragged.index
        }
        if (target != null) {
            val first = listState.firstVisibleItemIndex
            if (dragged.index == first || target.index == first) {
                // чтобы список не «прыгал», когда меняется самая верхняя строка
                listState.requestScrollToItem(first, listState.firstVisibleItemScrollOffset)
            }
            onSwap(dragged.index, target.index)
            draggingIndex = target.index
        } else {
            val over = when {
                dragDelta > 0 -> (end - listState.layoutInfo.viewportEndOffset).coerceAtLeast(0f)
                dragDelta < 0 -> (start - listState.layoutInfo.viewportStartOffset).coerceAtMost(0f)
                else -> 0f
            }
            if (over != 0f) scrollChannel.trySend(over)
        }
    }

    fun onDragEnd() {
        val index = draggingIndex
        if (index != null) {
            val from = startIndex
            val startOffset = draggingOffset
            settlingIndex = index
            scope.launch {
                settlingOffset.snapTo(startOffset)
                settlingOffset.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 1f))
                settlingIndex = null
            }
            if (from >= 0 && from != index) onFinished(from, index)
        }
        dragDelta = 0f
        draggingIndex = null
        initialOffset = 0
        startIndex = -1
    }
}

@Composable
fun rememberReorderState(
    listState: LazyListState,
    onSwap: (from: Int, to: Int) -> Unit,
    onFinished: (from: Int, to: Int) -> Unit,
): ReorderState {
    val scope = rememberCoroutineScope()
    val swap by rememberUpdatedState(onSwap)
    val finished by rememberUpdatedState(onFinished)
    val state = remember(listState) {
        ReorderState(listState, scope, { a, b -> swap(a, b) }, { a, b -> finished(a, b) })
    }
    LaunchedEffect(state) {
        while (true) {
            val diff = state.scrollChannel.receive()
            listState.scrollBy(diff)
        }
    }
    return state
}
