/*
 * Copyright (c) 2026 Ronova
 * WavySeekBar.kt is part of Gryphonis.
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

import androidx.compose.foundation.focusable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * Полоса перемотки «волной» в духе Material You: пока трек играет, пройденная часть бежит волной,
 * на паузе волна плавно выравнивается в прямую линию. Оставшаяся часть — всегда прямая.
 * Касание и перетаскивание работают как у обычного слайдера.
 */
@Composable
fun WavySeekBar(
    value: Float,
    max: Float,
    enabled: Boolean,
    playing: Boolean,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier,
) {
    val amplitude = animateFloatAsState(
        targetValue = if (playing && enabled) 1f else 0f,
        animationSpec = tween(350),
        label = "waveAmp",
    )
    val phase = remember { mutableFloatStateOf(0f) }
    // фазу гоним только пока волна видна: на паузе (после выравнивания) кадры не тратятся
    val running = (playing && enabled) || amplitude.value > 0.01f
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var last = 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                if (last != 0L) {
                    val dt = (now - last) / 1_000_000_000f
                    phase.floatValue = (phase.floatValue + dt * (2f * PI.toFloat() / 1.7f)) % (2f * PI.toFloat())
                }
                last = now
            }
        }
    }

    val maxState = rememberUpdatedState(max)
    val onChangeState = rememberUpdatedState(onChange)
    val onFinishedState = rememberUpdatedState(onFinished)
    val path = remember { Path() }
    val valueState = rememberUpdatedState(value)
    var focused by remember { mutableStateOf(false) }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            // пульт: ←/→ перематывают на 3% дорожки
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                val dir = when (e.nativeKeyEvent.keyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> -1f
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> 1f
                    else -> 0f
                }
                if (dir != 0f && enabled && e.type == KeyEventType.KeyDown) {
                    onChangeState.value((valueState.value + dir * maxState.value * 0.03f).coerceIn(0f, maxState.value))
                    onFinishedState.value()
                }
                dir != 0f && enabled
            }
            .focusable(enabled)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val pad = 6.dp.toPx()
                fun toValue(x: Float): Float {
                    val w = (size.width - 2 * pad).coerceAtLeast(1f)
                    return ((x - pad) / w).coerceIn(0f, 1f) * maxState.value
                }
                detectTapGestures { o ->
                    onChangeState.value(toValue(o.x))
                    onFinishedState.value()
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val pad = 6.dp.toPx()
                fun toValue(x: Float): Float {
                    val w = (size.width - 2 * pad).coerceAtLeast(1f)
                    return ((x - pad) / w).coerceIn(0f, 1f) * maxState.value
                }
                detectHorizontalDragGestures(
                    onDragStart = { o -> onChangeState.value(toValue(o.x)) },
                    onDragEnd = { onFinishedState.value() },
                    onDragCancel = { onFinishedState.value() },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        onChangeState.value(toValue(change.position.x))
                    },
                )
            }
    ) {
        val pad = 6.dp.toPx()
        val stroke = 4.dp.toPx()
        val cy = size.height / 2f
        val left = pad
        val right = size.width - pad
        val trackW = (right - left).coerceAtLeast(1f)
        val frac = if (max > 0f) (value / max).coerceIn(0f, 1f) else 0f
        val x = left + trackW * frac
        val thumbW = 4.dp.toPx()
        val thumbH = 24.dp.toPx()
        val gap = 6.dp.toPx()

        // пройденная часть: волна (на паузе — прямая линия)
        val activeEnd = x - gap
        if (activeEnd > left) {
            val amp = 3.dp.toPx() * amplitude.value
            if (amp < 0.2f) {
                drawLine(activeColor, Offset(left, cy), Offset(activeEnd, cy), stroke, StrokeCap.Round)
            } else {
                val waveLen = 36.dp.toPx()
                val taper = 18.dp.toPx()
                val twoPi = 2f * PI.toFloat()
                path.rewind()
                var px = left
                var first = true
                while (true) {
                    // у ползунка волна затухает, чтобы линия приходила точно к его центру
                    val k = ((activeEnd - px) / taper).coerceIn(0f, 1f)
                    val py = cy + amp * k * sin(twoPi * (px - left) / waveLen - phase.floatValue)
                    if (first) {
                        path.moveTo(px, py)
                        first = false
                    } else {
                        path.lineTo(px, py)
                    }
                    if (px >= activeEnd) break
                    px = (px + 3f).coerceAtMost(activeEnd)
                }
                drawPath(path, activeColor, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }

        // оставшаяся часть: всегда прямая
        val inactiveStart = x + gap
        if (inactiveStart < right) {
            drawLine(inactiveColor, Offset(inactiveStart, cy), Offset(right, cy), stroke, StrokeCap.Round)
        }

        if (focused) drawCircle(activeColor.copy(alpha = 0.35f), 16.dp.toPx(), Offset(x, cy))

        // ползунок-«таблетка»
        drawRoundRect(
            color = activeColor,
            topLeft = Offset(x - thumbW / 2f, cy - thumbH / 2f),
            size = Size(thumbW, thumbH),
            cornerRadius = CornerRadius(thumbW / 2f),
        )
    }
}
