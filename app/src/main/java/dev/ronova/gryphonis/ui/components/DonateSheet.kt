/*
 * Copyright (c) 2026 Ronova
 * DonateSheet.kt is part of Gryphonis.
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

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CurrencyBitcoin
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.util.OpenUtil

private const val BOOSTY_URL = "https://boosty.to/ronovamain/donate"
private const val USDT_TRC20 = "TXGfjW6bZvr1nv4j9Fsz6e6zCyTujV9Ggk"
private const val BTC_ADDRESS = "bc1qhyw7psz68hs0w0p87lz46cy7hnr83ww2nlcvp8"

/** Шторка «Поддержать проект»: Boosty открывается ссылкой, крипто-адреса копируются. */
@Composable
fun DonateSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val copied = stringResource(R.string.donate_copied)

    fun copy(label: String, address: String) {
        ctx.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText(label, address))
        // на Android 13+ система сама показывает, что текст скопирован
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(ctx, copied, Toast.LENGTH_SHORT).show()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val on = MaterialTheme.colorScheme.onSecondaryContainer
                Icon(Icons.Rounded.Favorite, contentDescription = null, tint = on)
                Text(stringResource(R.string.about_support), style = MaterialTheme.typography.titleLarge, color = on)
                Text(
                    stringResource(R.string.donate_note),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = on,
                )
            }

            DonateCard(
                title = "Boosty",
                value = BOOSTY_URL.removePrefix("https://"),
                color = Color(0xFFF15F2C),
                content = Color.White,
                icon = Icons.Rounded.Bolt,
                action = Icons.Rounded.OpenInNew,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
            ) { OpenUtil.openUrl(ctx, BOOSTY_URL) }
            DonateCard(
                title = "USDT (TRC-20)",
                value = USDT_TRC20,
                color = Color(0xFF26A17B),
                content = Color.White,
                icon = null,
                action = Icons.Rounded.ContentCopy,
                shape = RoundedCornerShape(6.dp),
            ) { copy("USDT TRC-20", USDT_TRC20) }
            DonateCard(
                title = "Bitcoin",
                value = BTC_ADDRESS,
                color = Color(0xFFF7931A),
                content = Color.Black,
                icon = Icons.Rounded.CurrencyBitcoin,
                action = Icons.Rounded.ContentCopy,
                shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 24.dp, bottomEnd = 24.dp),
            ) { copy("Bitcoin", BTC_ADDRESS) }

            Text(
                stringResource(R.string.donate_network_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

/** icon == null — вместо значка рисуется символ Tether. */
@Composable
private fun DonateCard(
    title: String,
    value: String,
    color: Color,
    content: Color,
    icon: ImageVector?,
    action: ImageVector,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(color)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(content.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = content)
            } else {
                Text("₮", color = content, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = content)
            Text(value, style = MaterialTheme.typography.bodySmall, color = content.copy(alpha = 0.85f))
        }
        Spacer(Modifier.width(10.dp))
        Icon(action, contentDescription = null, tint = content)
    }
}
