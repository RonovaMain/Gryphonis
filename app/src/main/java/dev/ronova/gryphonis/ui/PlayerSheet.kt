/*
 * Copyright (c) 2026 Ronova
 * PlayerSheet.kt is part of Gryphonis.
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

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import dev.ronova.gryphonis.media.MusicPlayer
import dev.ronova.gryphonis.ui.screens.AudioPlayerScreen
import dev.ronova.gryphonis.ui.tv.focusBlocked
import dev.ronova.gryphonis.ui.tv.rememberRemoteFocus

/**
 * Большой плеер — лист поверх всего интерфейса. Его положение задаёт одно число [MainViewModel.playerPull]:
 * пока палец тянет мини-плеер вверх, лист идёт за пальцем, а отпущенный доезжает вверх или обратно.
 * Это один и тот же экран от первого движения до конца, поэтому анимация не обрывается.
 */
@Composable
fun BoxScope.PlayerSheet(vm: MainViewModel, trashDays: Int) {
    val screen = vm.overlays.lastOrNull() as? Screen.Audio
    val open = screen != null
    val pull = vm.playerPull
    val present by remember { derivedStateOf { pull.floatValue > 0f } }
    if (!open && !present && !vm.playerDragging) return

    LaunchedEffect(open, vm.playerDragging) {
        if (vm.playerDragging) return@LaunchedEffect // сейчас ведёт палец
        val velocity = vm.playerVelocity
        vm.playerVelocity = 0f
        animate(
            initialValue = pull.floatValue,
            targetValue = if (open) 1f else 0f,
            initialVelocity = velocity,
            animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.001f),
        ) { value, _ -> pull.floatValue = value.coerceIn(0f, 1f) }
    }

    val focus = rememberRemoteFocus(open, delayMs = 100, enabled = open && !vm.tutorialVisible)
    Box(
        Modifier
            .matchParentSize()
            .graphicsLayer {
                val p = pull.floatValue
                translationY = (1f - p) * size.height
                // у самого мини-плеера большой плеер проступает постепенно, а не накрывает его разом
                alpha = ((p - vm.playerStart) / 0.12f).coerceIn(0f, 1f)
            }
            .pointerInput(Unit) {}
            .focusBlocked(!open || vm.tutorialVisible)
            .focusRequester(focus)
            .focusGroup()
    ) {
        BackHandler(enabled = open) { vm.pop() }
        AudioPlayerScreen(
            path = screen?.path,
            onBack = { vm.pop() },
            // смахнули вниз: плеер уже уехал за экран, повторно анимировать нечего
            onSwipedAway = {
                pull.floatValue = 0f
                vm.pop()
            },
            onReveal = { vm.revealInFolder(it) },
            trashDays = trashDays,
            onDelete = { file, permanent ->
                // сначала убираем трек из очереди (плеер отпускает файл), потом удаляем сам файл
                MusicPlayer.removeCurrent()
                vm.deleteFiles(listOf(file), permanent)
            },
        )
    }
}
