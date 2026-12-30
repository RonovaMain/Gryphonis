/*
 * Copyright (c) 2026 Ronova
 * DragDismiss.kt is part of Gryphonis.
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

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Закрытие экрана смахиванием сверху вниз, как в обычных плеерах и галереях.
 *
 * Пока палец ведёт экран вниз, он едет за пальцем, чуть уменьшается и скругляет углы, а фон под ним
 * (проводник) проступает всё сильнее: сразу видно, что экран «закрывается». Если отпустить, не дотянув
 * (меньше ~четверти высоты и без резкого броска), экран плавно возвращается назад и остаётся открытым —
 * можно передумать. Если дотянули или бросили — экран уезжает вниз и вызывается [onDismiss].
 * Экран, который уже уезжает или возвращается, можно подхватить пальцем.
 *
 * Горизонтальные жесты (перемотка, листание фото), щипок двумя пальцами и движение вверх не затрагиваются.
 *
 * @param scrim фон, который тает при смахивании (для фото: чёрный). null — фон является частью самого содержимого.
 */
@Composable
fun DragDismissBox(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    scrim: Color? = null,
    minScale: Float = 0.92f,
    maxCorner: Dp = 28.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    var height by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var job by remember { mutableStateOf<Job?>(null) }
    var finished by remember { mutableStateOf(false) }
    val enabledState = rememberUpdatedState(enabled)
    val onDismissState = rememberUpdatedState(onDismiss)

    fun springBack() {
        job?.cancel()
        job = scope.launch {
            animate(
                initialValue = offsetY,
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
            ) { v, _ -> offsetY = v }
        }
    }

    fun release(velocityY: Float) {
        val h = height
        val far = h > 0f && ((offsetY > h * 0.22f && velocityY > -500f) || (velocityY > 1400f && offsetY > h * 0.04f))
        if (!far) {
            springBack()
            return
        }
        finished = true
        job?.cancel()
        job = scope.launch {
            animate(
                initialValue = offsetY,
                targetValue = h,
                animationSpec = tween(durationMillis = 220, easing = FastOutLinearInEasing),
            ) { v, _ -> offsetY = v }
            onDismissState.value()
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { height = it.height.toFloat() }
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    // смотрим за жестом раньше содержимого (Initial), но забираем его только когда
                    // точно ясно, что это смахивание вниз
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (finished || !enabledState.value) return@awaitEachGesture
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var dx = 0f
                    var dy = 0f
                    var active = false
                    var ignore = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change != null && !ignore) {
                            if (event.changes.count { it.pressed } > 1) {
                                // второй палец — это щипок, а не смахивание
                                ignore = true
                                if (active) {
                                    active = false
                                    springBack()
                                }
                            } else {
                                val d = change.positionChange()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                if (!active) {
                                    dx += d.x
                                    dy += d.y
                                    if (abs(dx) > slop && abs(dx) >= abs(dy)) {
                                        ignore = true
                                    } else if (dy < -slop) {
                                        ignore = true
                                    } else if (dy > slop && dy > abs(dx)) {
                                        active = true
                                        job?.cancel()
                                    }
                                }
                                if (active && change.pressed) {
                                    offsetY = (offsetY + d.y).coerceAtLeast(0f)
                                    change.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    if (active) release(tracker.calculateVelocity().y)
                }
            }
    ) {
        if (scrim != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = if (height > 0f) offsetY / height else 0f
                        alpha = (1f - p * 2.4f).coerceIn(0f, 1f)
                    }
                    .background(scrim)
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = if (height > 0f) (offsetY / height).coerceIn(0f, 1f) else 0f
                    translationY = offsetY
                    val s = 1f - (1f - minScale) * p
                    scaleX = s
                    scaleY = s
                    if (p > 0f) {
                        shape = RoundedCornerShape(maxCorner.toPx() * (p * 6f).coerceAtMost(1f))
                        clip = true
                    }
                },
            content = content,
        )
    }
}
