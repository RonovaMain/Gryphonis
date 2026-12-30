/*
 * Copyright (c) 2026 Ronova
 * TouchRefreshBox.kt is part of Gryphonis.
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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * «Потянуть, чтобы обновить» только для пальца. С пульта прокрутка вслед за фокусом выглядит для Compose
 * как такое же потягивание, и значок обновления выезжал при переходе к верхним кнопкам — поэтому здесь выключено.
 */
@Composable
fun TouchRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberPullToRefreshState()
    val remote = usingRemote()
    Box(modifier.pullToRefresh(isRefreshing, state, enabled = !remote, onRefresh = onRefresh)) {
        content()
        if (!remote) {
            PullToRefreshDefaults.Indicator(state, isRefreshing, Modifier.align(Alignment.TopCenter))
        }
    }
}
