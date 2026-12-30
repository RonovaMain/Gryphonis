/*
 * Copyright (c) 2026 Ronova
 * BatchRenameScreen.kt is part of Gryphonis.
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

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ronova.gryphonis.R
import dev.ronova.gryphonis.data.BatchRename
import dev.ronova.gryphonis.data.CaseStyle
import dev.ronova.gryphonis.data.ExtCase
import dev.ronova.gryphonis.data.RenameMode
import dev.ronova.gryphonis.data.RenameOptions
import dev.ronova.gryphonis.data.RenamePlanItem
import dev.ronova.gryphonis.data.RenameStatus
import dev.ronova.gryphonis.ui.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Пакетное переименование: шаблон с номерами, найти и заменить, регистр, приставка/окончание.
 * Ниже — живой предпросмотр «было → стало»; применить можно только когда нет конфликтов имён.
 */
@Composable
fun BatchRenameScreen(vm: MainViewModel, paths: List<String>, onBack: () -> Unit) {
    val files = remember(paths) { paths.map { File(it) }.filter { it.exists() } }

    var mode by rememberSaveable { mutableStateOf(RenameMode.TEMPLATE) }
    var template by rememberSaveable { mutableStateOf("{name}") }
    var startText by rememberSaveable { mutableStateOf("1") }
    var stepText by rememberSaveable { mutableStateOf("1") }
    var digitsText by rememberSaveable { mutableStateOf("0") }
    var find by rememberSaveable { mutableStateOf("") }
    var replaceWith by rememberSaveable { mutableStateOf("") }
    var matchCase by rememberSaveable { mutableStateOf(false) }
    var regex by rememberSaveable { mutableStateOf(false) }
    var includeExt by rememberSaveable { mutableStateOf(false) }
    var caseStyle by rememberSaveable { mutableStateOf(CaseStyle.LOWER) }
    var extCase by rememberSaveable { mutableStateOf(ExtCase.KEEP) }
    var prefix by rememberSaveable { mutableStateOf("") }
    var suffix by rememberSaveable { mutableStateOf("") }

    val options = RenameOptions(
        mode = mode,
        template = template,
        start = startText.toIntOrNull() ?: 1,
        step = stepText.toIntOrNull() ?: 1,
        digits = digitsText.toIntOrNull() ?: 0,
        find = find,
        replaceWith = replaceWith,
        matchCase = matchCase,
        regex = regex,
        includeExt = includeExt,
        caseStyle = caseStyle,
        extCase = extCase,
        prefix = prefix,
        suffix = suffix,
    )

    var plan by remember { mutableStateOf<List<RenamePlanItem>>(emptyList()) }
    LaunchedEffect(files, options) {
        plan = withContext(Dispatchers.Default) { BatchRename.plan(files, options) }
    }

    val changes = plan.count { it.status == RenameStatus.OK }
    val conflicts = plan.count {
        it.status == RenameStatus.INVALID || it.status == RenameStatus.DUPLICATE || it.status == RenameStatus.EXISTS
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.batch_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .fillMaxSize(),
        ) {
            // режим
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ModeChip(mode == RenameMode.TEMPLATE, R.string.batch_mode_template) { mode = RenameMode.TEMPLATE }
                ModeChip(mode == RenameMode.REPLACE, R.string.batch_mode_replace) { mode = RenameMode.REPLACE }
                ModeChip(mode == RenameMode.CASE, R.string.batch_mode_case) { mode = RenameMode.CASE }
                ModeChip(mode == RenameMode.ADD, R.string.batch_mode_add) { mode = RenameMode.ADD }
            }

            // настройки выбранного режима
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (mode) {
                    RenameMode.TEMPLATE -> {
                        OutlinedTextField(
                            value = template,
                            onValueChange = { template = it },
                            label = { Text(stringResource(R.string.batch_template)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (token in listOf("{name}", "{n}", "{date}", "{time}", "{parent}")) {
                                AssistChip(onClick = { template += token }, label = { Text(token) })
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NumberField(startText, { startText = it }, R.string.batch_start, Modifier.weight(1f))
                            NumberField(stepText, { stepText = it }, R.string.batch_step, Modifier.weight(1f))
                            NumberField(digitsText, { digitsText = it }, R.string.batch_digits, Modifier.weight(1f))
                        }
                        Text(
                            stringResource(R.string.batch_template_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    RenameMode.REPLACE -> {
                        OutlinedTextField(
                            value = find,
                            onValueChange = { find = it },
                            label = { Text(stringResource(R.string.batch_find)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = replaceWith,
                            onValueChange = { replaceWith = it },
                            label = { Text(stringResource(R.string.batch_replace_with)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(selected = matchCase, onClick = { matchCase = !matchCase }, label = { Text(stringResource(R.string.batch_match_case)) })
                            FilterChip(selected = regex, onClick = { regex = !regex }, label = { Text(stringResource(R.string.batch_regex)) })
                            FilterChip(selected = includeExt, onClick = { includeExt = !includeExt }, label = { Text(stringResource(R.string.batch_include_ext)) })
                        }
                    }
                    RenameMode.CASE -> {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(selected = caseStyle == CaseStyle.LOWER, onClick = { caseStyle = CaseStyle.LOWER }, label = { Text(stringResource(R.string.batch_case_lower)) })
                            FilterChip(selected = caseStyle == CaseStyle.UPPER, onClick = { caseStyle = CaseStyle.UPPER }, label = { Text(stringResource(R.string.batch_case_upper)) })
                            FilterChip(selected = caseStyle == CaseStyle.TITLE, onClick = { caseStyle = CaseStyle.TITLE }, label = { Text(stringResource(R.string.batch_case_title)) })
                            FilterChip(selected = caseStyle == CaseStyle.SENTENCE, onClick = { caseStyle = CaseStyle.SENTENCE }, label = { Text(stringResource(R.string.batch_case_sentence)) })
                        }
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(selected = extCase == ExtCase.KEEP, onClick = { extCase = ExtCase.KEEP }, label = { Text(stringResource(R.string.batch_ext_keep)) })
                            FilterChip(selected = extCase == ExtCase.LOWER, onClick = { extCase = ExtCase.LOWER }, label = { Text(stringResource(R.string.batch_ext_lower)) })
                            FilterChip(selected = extCase == ExtCase.UPPER, onClick = { extCase = ExtCase.UPPER }, label = { Text(stringResource(R.string.batch_ext_upper)) })
                        }
                    }
                    RenameMode.ADD -> {
                        OutlinedTextField(
                            value = prefix,
                            onValueChange = { prefix = it },
                            label = { Text(stringResource(R.string.batch_prefix)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = suffix,
                            onValueChange = { suffix = it },
                            label = { Text(stringResource(R.string.batch_suffix)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            HorizontalDivider(Modifier.padding(top = 10.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text(
                    stringResource(R.string.batch_summary, changes, plan.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                if (conflicts > 0) {
                    Text(
                        stringResource(R.string.batch_conflicts, conflicts),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            // предпросмотр
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(plan, key = { p -> p.file.path }) { p ->
                    PreviewRow(p)
                }
            }

            Button(
                onClick = { vm.batchRename(plan) },
                enabled = changes > 0 && conflicts == 0,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.batch_apply, changes))
            }
        }
    }
}

@Composable
private fun ModeChip(selected: Boolean, label: Int, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(stringResource(label)) })
}

@Composable
private fun NumberField(value: String, onValueChange: (String) -> Unit, label: Int, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.filter { ch -> ch.isDigit() }.take(6)) },
        label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
private fun PreviewRow(item: RenamePlanItem) {
    val cs = MaterialTheme.colorScheme
    val bad = item.status == RenameStatus.INVALID || item.status == RenameStatus.DUPLICATE || item.status == RenameStatus.EXISTS
    val newColor = when {
        bad -> cs.error
        item.status == RenameStatus.UNCHANGED -> cs.onSurfaceVariant
        else -> cs.primary
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                item.file.name,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (item.status == RenameStatus.UNCHANGED) "=" else "→ " + item.newName,
                color = newColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val tag = when (item.status) {
            RenameStatus.DUPLICATE -> R.string.batch_status_dup
            RenameStatus.EXISTS -> R.string.batch_status_exists
            RenameStatus.INVALID -> R.string.batch_status_invalid
            else -> null
        }
        if (tag != null) {
            Text(stringResource(tag), style = MaterialTheme.typography.labelSmall, color = cs.error, modifier = Modifier.padding(start = 8.dp))
        }
    }
}
