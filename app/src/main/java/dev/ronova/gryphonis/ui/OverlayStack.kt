/*
 * Copyright (c) 2026 Ronova
 * OverlayStack.kt is part of Gryphonis.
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

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LocalLifecycleOwner

private class Layer(val key: String, val screen: Screen, val depth: Int, shownAtOnce: Boolean) {
    // новый экран сразу помечается «в движении», иначе прежний под ним пропал бы на первый кадр
    val state = MutableTransitionState(shownAtOnce).apply { targetState = true }
    var alive = true
    var composed = false
}

/**
 * Экраны поверх проводника — стопкой. Предыдущий экран остаётся под новым, поэтому при открытии фото
 * или видео из «Недавних», сейфа или архива не проскакивает главное меню, а смахивая просмотрщик вниз,
 * видно именно то место, откуда его открыли.
 *
 * Скрытые экраны получают «пустой» обработчик «Назад», чтобы не перехватывать кнопку у верхнего.
 */
@Composable
fun OverlayStack(
    stack: List<Screen>,
    stateHolder: SaveableStateHolder,
    covered: Boolean = false, // сверху лежит большой плеер
    content: @Composable (screen: Screen, isTop: Boolean) -> Unit,
) {
    val layers = remember { ArrayList<Layer>() }
    var removed by remember { mutableIntStateOf(0) }
    removed // перерисоваться, когда ушедший экран убран

    val keys = stack.mapIndexed { i, s -> "$i:${s.hashCode()}" }
    keys.forEachIndexed { i, k ->
        if (layers.none { it.key == k }) layers.add(Layer(k, stack[i], i, shownAtOnce = i != stack.lastIndex))
    }
    // ушедшие экраны, которых и так не было видно, убираем сразу
    layers.removeAll { it.key !in keys && !it.composed }
    val topMoving = layers.firstOrNull { it.key == keys.lastOrNull() }?.state?.isIdle == false

    val realBack = LocalOnBackPressedDispatcherOwner.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mutedBack = remember(lifecycleOwner) {
        object : OnBackPressedDispatcherOwner {
            override val lifecycle get() = lifecycleOwner.lifecycle
            override val onBackPressedDispatcher = OnBackPressedDispatcher()
        }
    }

    // общий контейнер, чтобы zIndex экранов не перекрывал всплывающие сообщения
    Box(Modifier.fillMaxSize()) {
    for (layer in layers.toList()) {
        key(layer.key) {
            layer.alive = layer.key in keys
            val isTop = layer.key == keys.lastOrNull()
            val active = isTop && !covered
            // под верхним экраном держим только соседний; просмотрщики (музыка, видео) под другими
            // живут лишь пока идёт анимация, чтобы не играли в фоне
            val below = layer.alive && layer.depth == stack.lastIndex - 1 && (!layer.screen.isViewer() || topMoving)
            val show = if (layer.alive) isTop || below else layer.composed
            layer.composed = show
            if (show) {
                layer.state.targetState = layer.alive
                AnimatedVisibility(
                    visibleState = layer.state,
                    enter = enterFor(layer.screen),
                    exit = exitFor(layer.screen),
                    // уходящий экран рисуется поверх того, что под ним открывается
                    modifier = Modifier.fillMaxSize().zIndex(layer.depth - if (layer.alive) 0f else -0.5f),
                    label = "overlay",
                ) {
                    stateHolder.SaveableStateProvider(layer.key) {
                        val back = if (active || realBack == null) realBack else mutedBack
                        CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides (back ?: mutedBack)) {
                            content(layer.screen, active)
                        }
                    }
                }
                val gone = !layer.alive && layer.state.isIdle && !layer.state.currentState
                LaunchedEffect(gone) {
                    if (gone) {
                        layers.remove(layer)
                        removed++
                    }
                }
            }
        }
    }
    }
}

/** Фото и видео «раскрываются», плеер выезжает снизу (из мини-плеера), остальные экраны — сбоку. */
private fun enterFor(screen: Screen): EnterTransition = when (screen) {
    is Screen.Audio -> slideInVertically(tween(340, easing = FastOutSlowInEasing)) { it }
    is Screen.Image, is Screen.Video, is Screen.VaultMedia ->
        scaleIn(tween(260, easing = FastOutSlowInEasing), initialScale = 0.9f) + fadeIn(tween(200))
    else -> slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 5 } + fadeIn(tween(240))
}

private fun exitFor(screen: Screen): ExitTransition = when (screen) {
    is Screen.Audio -> slideOutVertically(tween(280, easing = FastOutSlowInEasing)) { it }
    is Screen.Image, is Screen.Video, is Screen.VaultMedia ->
        scaleOut(tween(220, easing = FastOutSlowInEasing), targetScale = 0.9f) + fadeOut(tween(200))
    else -> slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 5 } + fadeOut(tween(220))
}
