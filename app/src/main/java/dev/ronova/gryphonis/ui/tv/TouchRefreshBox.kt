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
