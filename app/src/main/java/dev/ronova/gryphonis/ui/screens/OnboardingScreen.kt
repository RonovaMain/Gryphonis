/*
 * Copyright (c) 2026 Ronova
 * OnboardingScreen.kt is part of Gryphonis.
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

package dev.ronova.gryphonis.ui.screens

import androidx.compose.ui.focus.focusRequester
import dev.ronova.gryphonis.ui.tv.rememberRemoteFocus
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwipeDown
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.appearance.AppIcons
import dev.ronova.gryphonis.appearance.LookStore
import dev.ronova.gryphonis.appearance.rememberLook
import dev.ronova.gryphonis.data.AppPalette
import dev.ronova.gryphonis.data.Keys
import dev.ronova.gryphonis.data.OnboardingState
import dev.ronova.gryphonis.data.OnboardingStatus
import dev.ronova.gryphonis.data.OnboardingStore
import dev.ronova.gryphonis.data.ThemeMode
import dev.ronova.gryphonis.ui.MainViewModel
import dev.ronova.gryphonis.ui.components.FolderIcon
import dev.ronova.gryphonis.ui.theme.GryphLilac
import dev.ronova.gryphonis.ui.theme.GryphPink
import dev.ronova.gryphonis.ui.theme.GryphSky
import dev.ronova.gryphonis.ui.theme.previewColors
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Страницы обучения по порядку. */
private enum class Tip { WELCOME, EDIT, MOVE, RESIZE, THEME, ICON, MORE, FINISH }

/**
 * Показывает обучение поверх всего приложения:
 * само — только при самой первой установке (статус PENDING), вручную — из настроек.
 */
@Composable
fun OnboardingHost(vm: MainViewModel) {
    val ctx = LocalContext.current
    val flow = remember { OnboardingStore.flow(ctx) }
    val ob by flow.collectAsStateWithLifecycle(OnboardingState())
    val autoShow = ob.ready && ob.status == OnboardingStatus.PENDING && vm.hasAccess && !vm.tutorialClosed
    val visible = vm.tutorialReplay || autoShow

    LaunchedEffect(visible) { vm.tutorialVisible = visible }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(280)) + scaleIn(tween(280, easing = FastOutSlowInEasing), initialScale = 0.96f),
        exit = fadeOut(tween(220)) + scaleOut(tween(220), targetScale = 0.96f),
    ) {
        // при повторном прохождении из настроек начинаем с начала,
        // при первом — с той страницы, где остановились (если приложение закрыли посреди обучения)
        val replay = remember { vm.tutorialReplay }
        val start = remember { if (replay) 0 else ob.page }
        OnboardingScreen(vm, start, replay)
    }
}

@Composable
private fun OnboardingScreen(vm: MainViewModel, startPage: Int, replay: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val tips = Tip.values()
    val pager = rememberPagerState(initialPage = startPage.coerceIn(0, tips.lastIndex)) { tips.size }
    val page = pager.currentPage
    val last = page == tips.lastIndex
    val nextFocus = rememberRemoteFocus(Unit, delayMs = 350)

    // запоминаем страницу: если приложение закроют, обучение продолжится с неё
    LaunchedEffect(pager, replay) {
        if (!replay) snapshotFlow { pager.currentPage }.collect { OnboardingStore.savePage(ctx, it) }
    }

    BackHandler(enabled = page > 0 || replay) {
        if (page > 0) scope.launch { pager.animateScrollToPage(page - 1) } else vm.finishTutorial(false)
    }

    Surface(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {}, // не пропускаем нажатия к экрану под обучением
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 2.dp).height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.ob_step, page + 1, tips.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                AnimatedVisibility(!last, enter = fadeIn(), exit = fadeOut()) {
                    TextButton(onClick = { vm.finishTutorial(false) }) { Text(stringResource(R.string.ob_skip)) }
                }
            }

            HorizontalPager(
                state = pager,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { i ->
                TipPage(tips[i], vm, active = i == page)
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    androidx.compose.animation.AnimatedVisibility(page > 0, enter = fadeIn(), exit = fadeOut()) {
                        TextButton(onClick = { scope.launch { pager.animateScrollToPage(page - 1) } }) {
                            Text(stringResource(R.string.ob_back))
                        }
                    }
                }
                Dots(tips.size, page)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    Button(modifier = Modifier.focusRequester(nextFocus), onClick = {
                        if (last) vm.finishTutorial(true) else scope.launch { pager.animateScrollToPage(page + 1) }
                    }) {
                        Text(stringResource(if (last) R.string.ob_done else R.string.ob_next))
                    }
                }
            }
        }
    }
}

@Composable
private fun Dots(count: Int, current: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val w by animateDpAsState(if (i == current) 20.dp else 7.dp, tween(250), label = "dot")
            val c by animateColorAsState(
                if (i == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                tween(250), label = "dotColor",
            )
            Box(Modifier.width(w).height(7.dp).clip(CircleShape).background(c))
        }
    }
}

// ---------------------------------------------------------------- страницы

@Composable
private fun TipPage(tip: Tip, vm: MainViewModel, active: Boolean) {
    val (title, body) = when (tip) {
        Tip.WELCOME -> R.string.ob_welcome_title to R.string.ob_welcome_text
        Tip.EDIT -> R.string.ob_edit_title to R.string.ob_edit_text
        Tip.MOVE -> R.string.ob_move_title to R.string.ob_move_text
        Tip.RESIZE -> R.string.ob_resize_title to R.string.ob_resize_text
        Tip.THEME -> R.string.ob_theme_title to R.string.ob_theme_text
        Tip.ICON -> R.string.ob_icon_title to R.string.ob_icon_text
        Tip.MORE -> R.string.ob_more_title to R.string.ob_more_text
        Tip.FINISH -> R.string.ob_finish_title to R.string.ob_finish_text
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        Box(Modifier.widthIn(max = 440.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (tip) {
                Tip.WELCOME -> WelcomeArt(active)
                Tip.EDIT -> Card { EditArt(active) }
                Tip.MOVE -> Card { MoveArt(active) }
                Tip.RESIZE -> Card { ResizeArt(active) }
                Tip.THEME -> Card(fixedHeight = false) { ThemePicker(vm) }
                Tip.ICON -> Card { IconArt(vm) }
                Tip.MORE -> Card(fixedHeight = false) { MoreList() }
                Tip.FINISH -> FinishArt(active)
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 520.dp),
        )
        Spacer(Modifier.height(10.dp))
        // названия пунктов берутся из самих экранов — так подсказка всегда совпадает с интерфейсом
        val bodyText = when (tip) {
            Tip.EDIT -> stringResource(body, stringResource(R.string.menu_edit_home))
            Tip.ICON -> stringResource(body, stringResource(R.string.look_icon))
            Tip.FINISH -> stringResource(body, stringResource(R.string.set_tutorial))
            else -> stringResource(body)
        }
        Text(
            bodyText,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 520.dp),
        )
        when (tip) {
            Tip.THEME -> ThemeModeChips(vm)
            Tip.ICON -> IconSwitch(vm)
            Tip.FINISH -> {
                Spacer(Modifier.height(20.dp))
                OutlinedButton(onClick = { vm.tryHomeEdit() }) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.ob_try_home))
                }
            }
            else -> Unit
        }
        Spacer(Modifier.height(20.dp))
    }
}

/** Карточка-иллюстрация. */
@Composable
private fun Card(fixedHeight: Boolean = true, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .then(if (fixedHeight) Modifier.height(210.dp) else Modifier)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(18.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** 0..1..0 с паузами — для повторяющихся анимаций-подсказок. */
@Composable
private fun loopProgress(active: Boolean, label: String): Float {
    if (!active) return 0f
    val tr = rememberInfiniteTransition(label = label)
    val t by tr.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 3200
                0f at 0
                0f at 600
                1f at 1400 using FastOutSlowInEasing
                1f at 2200
                0f at 3000 using FastOutSlowInEasing
            },
            repeatMode = RepeatMode.Restart,
        ),
        label = label,
    )
    return t
}

@Composable
private fun WelcomeArt(active: Boolean) {
    val t = loopProgress(active, "welcome")
    Box(Modifier.height(210.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
        FolderIcon(
            Modifier
                .size(132.dp)
                .graphicsLayer { translationY = -10.dp.toPx() * t },
        )
    }
}

@Composable
private fun EditArt(active: Boolean) {
    val t = loopProgress(active, "edit")
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        // «верхняя панель» главного экрана
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surface).padding(start = 14.dp, end = 4.dp).height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(40.dp)
                        .scale(0.7f + 0.3f * pulse(t))
                        .clip(CircleShape)
                        .background(cs.primary.copy(alpha = 0.22f * pulse(t))),
                )
                Icon(Icons.Rounded.MoreVert, contentDescription = null)
            }
        }
        Spacer(Modifier.height(10.dp))
        // выпадающее меню с пунктом «Настроить главный экран»
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surface,
                tonalElevation = 3.dp,
                shadowElevation = 2.dp,
                modifier = Modifier.graphicsLayer {
                    alpha = (t * 1.6f).coerceIn(0f, 1f)
                    translationY = -8.dp.toPx() * (1f - t)
                },
            ) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    MenuLine(Icons.Rounded.Edit, stringResource(R.string.menu_edit_home), highlight = true)
                    MenuLine(Icons.Rounded.Check, stringResource(R.string.home_edit_done), highlight = false)
                }
            }
        }
    }
}

private fun pulse(t: Float): Float = 1f - abs(2f * t - 1f)

@Composable
private fun MenuLine(icon: ImageVector, text: String, highlight: Boolean) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (highlight) cs.primary.copy(alpha = 0.14f) else Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = if (highlight) cs.primary else cs.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
    }
}

/** Плитка-макет главного экрана. */
@Composable
private fun MockTile(icon: ImageVector, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(18.dp)).background(color),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f), modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.width(44.dp).height(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)))
        }
    }
}

@Composable
private fun MoveArt(active: Boolean) {
    val t = loopProgress(active, "move")
    val cs = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gap = 10.dp
        val cellW = (maxWidth - gap) / 2
        val tileH = 48.dp
        val lifted = if (t > 0.02f && t < 0.98f) 1f else (if (active) 0.5f else 0f)
        // вторая плитка уступает место
        MockTile(
            Icons.Rounded.Delete, cs.secondaryContainer,
            Modifier
                .width(cellW).height(tileH)
                .offset { IntOffset(lerpPx((cellW + gap).toPx(), 0f, t), 0) },
        )
        // перетаскиваемая плитка с «пальцем»
        Box(
            Modifier
                .zIndex(1f)
                .width(cellW).height(tileH)
                .offset { IntOffset(lerpPx(0f, (cellW + gap).toPx(), t), lerpPx(0f, -6.dp.toPx(), lifted)) }
                .graphicsLayer {
                    scaleX = 1f + 0.05f * lifted
                    scaleY = 1f + 0.05f * lifted
                },
        ) {
            MockTile(Icons.Rounded.Folder, cs.primaryContainer, Modifier.fillMaxSize())
            Finger(Modifier.align(Alignment.Center))
        }
        MockTile(
            Icons.Rounded.Storage, cs.tertiaryContainer,
            Modifier.width(maxWidth).height(tileH).offset(y = tileH + gap),
        )
        MockTile(
            Icons.Rounded.MusicNote, cs.surfaceVariant,
            Modifier.width(cellW).height(tileH).offset(y = (tileH + gap) * 2),
        )
    }
}

private fun lerpPx(a: Float, b: Float, t: Float): Int = (a + (b - a) * t).roundToInt()

@Composable
private fun Finger(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f))
            .border(2.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f), CircleShape),
    )
}

@Composable
private fun ResizeArt(active: Boolean) {
    val t = loopProgress(active, "resize")
    val cs = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gap = 10.dp
        val cellW = (maxWidth - gap) / 2
        val tileH = 64.dp
        val w: Dp = cellW + (maxWidth - cellW) * t
        // пустая ячейка, которую занимает растянутая плитка
        Box(
            Modifier
                .width(cellW).height(tileH)
                .offset(x = cellW + gap)
                .clip(RoundedCornerShape(18.dp))
                .border(BorderStroke(1.5.dp, cs.outlineVariant), RoundedCornerShape(18.dp)),
        )
        Box(Modifier.width(w).height(tileH)) {
            MockTile(Icons.Rounded.Folder, cs.primaryContainer, Modifier.fillMaxSize())
            Row(
                Modifier.align(Alignment.TopEnd).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Badge(Icons.Rounded.OpenInFull, cs.primary, cs.onPrimary, grow = 1f + 0.18f * pulse(t))
                Badge(Icons.Rounded.Remove, cs.error, cs.onError)
            }
        }
        // список убранных плиток: «+» возвращает плитку на экран
        Column(Modifier.offset(y = tileH + 18.dp)) {
            Text(
                stringResource(R.string.home_edit_hidden),
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(cs.surface)
                    .padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Badge(Icons.Rounded.Add, cs.primary, cs.onPrimary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.home_tile_add), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Badge(icon: ImageVector, bg: Color, fg: Color, grow: Float = 1f) {
    Box(
        Modifier.size(26.dp).scale(grow).clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
    }
}

// ---- тема: выбор прямо в обучении

@Composable
private fun ThemePicker(vm: MainViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val dynamicOn = s.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        for (p in AppPalette.values()) {
            val selected = !dynamicOn && s.palette == p
            val (bg, accent) = previewColors(p, dark)
            val ring by animateFloatAsState(if (selected) 1f else 0f, tween(200), label = "ring")
            Box(
                Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(bg)
                    .border(
                        (1 + 2 * ring).dp,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(16.dp),
                    )
                    .clickable {
                        vm.setPref(Keys.PALETTE, p.name)
                        if (s.dynamicColor) vm.setPref(Keys.DYNAMIC, false)
                    },
                contentAlignment = Alignment.Center,
            ) {
                val dot = Modifier.size(26.dp).clip(CircleShape)
                if (p == AppPalette.GRYPHONIS) {
                    Box(dot.background(Brush.linearGradient(listOf(GryphPink, GryphLilac, GryphSky))))
                } else {
                    Box(dot.background(accent))
                }
                if (selected) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun ThemeModeChips(vm: MainViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    Spacer(Modifier.height(16.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
        for ((mode, label) in listOf(
            ThemeMode.SYSTEM to R.string.theme_system,
            ThemeMode.LIGHT to R.string.theme_light,
            ThemeMode.DARK to R.string.theme_dark,
        )) {
            FilterChip(
                selected = s.themeMode == mode,
                onClick = { vm.setPref(Keys.THEME, mode.name) },
                label = { Text(stringResource(label)) },
            )
        }
    }
    Spacer(Modifier.height(6.dp))
    Text(
        stringResource(R.string.ob_theme_more, stringResource(R.string.set_appearance)),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(max = 520.dp),
    )
}

// ---- адаптивная иконка (иконка по теме)

@Composable
private fun IconArt(vm: MainViewModel) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val look by rememberLook()
    val shown = remember(look.iconFollows, s.palette) {
        if (look.iconFollows) AppIcons.forPalette(s.palette) else AppIcons.current(ctx)
    }
    Crossfade(shown, animationSpec = tween(350), label = "icon") { icon ->
        Box(
            Modifier.size(112.dp).clip(RoundedCornerShape(30.dp)).background(Brush.linearGradient(icon.swatch)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Folder, contentDescription = null, tint = Color.White, modifier = Modifier.size(56.dp))
        }
    }
}

@Composable
private fun IconSwitch(vm: MainViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val look by rememberLook()
    Spacer(Modifier.height(16.dp))
    Row(
        Modifier
            .widthIn(max = 440.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable { scope.launch { LookStore.setIconFollows(ctx, !look.iconFollows) } }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.look_icon_follow), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.look_icon_follow_sub),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = look.iconFollows,
            onCheckedChange = { on -> scope.launch { LookStore.setIconFollows(ctx, on) } },
        )
    }
    Spacer(Modifier.height(6.dp))
    Text(
        stringResource(R.string.look_icon_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

// ---- ещё полезное

@Composable
private fun MoreList() {
    val history = stringResource(R.string.ob_more_history, stringResource(R.string.history_title))
    val items = listOf(
        Icons.Rounded.History to R.string.ob_more_history,
        Icons.Rounded.SwipeDown to R.string.ob_more_swipe,
        Icons.AutoMirrored.Rounded.QueueMusic to R.string.ob_more_queue,
        Icons.Rounded.RestoreFromTrash to R.string.ob_more_trash,
        Icons.Rounded.CleaningServices to R.string.ob_more_cleanup,
        Icons.Rounded.Wifi to R.string.ob_more_network,
        Icons.Rounded.SaveAlt to R.string.ob_more_share,
        Icons.Rounded.Lock to R.string.ob_more_vault,
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        for ((icon, text) in items) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    if (text == R.string.ob_more_history) history else stringResource(text),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FinishArt(active: Boolean) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(active) { shown = active }
    val sc by animateFloatAsState(if (shown) 1f else 0.6f, tween(450, easing = FastOutSlowInEasing), label = "done")
    Box(Modifier.height(210.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(128.dp).scale(sc).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(72.dp))
        }
    }
}
