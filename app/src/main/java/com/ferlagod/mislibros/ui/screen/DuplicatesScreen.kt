// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.ui.components.AppTopBar
import com.ferlagod.mislibros.ui.components.BackButton
import com.ferlagod.mislibros.ui.components.BookRow
import com.ferlagod.mislibros.ui.components.ConfirmDialog
import com.ferlagod.mislibros.ui.components.EmptyState
import com.ferlagod.mislibros.ui.components.SectionCard
import com.ferlagod.mislibros.ui.viewmodel.LibraryViewModel

/** Libros que parecen repetidos, para juntarlos en una sola ficha. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicatesScreen(viewModel: LibraryViewModel, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val groups by viewModel.duplicates.collectAsStateWithLifecycle()
    var merging by remember { mutableStateOf<List<BookEntity>?>(null) }
    Scaffold(topBar = { AppTopBar(title = { Text(stringResource(R.string.buscar_duplicados)) }, navigationIcon = { BackButton(onBack) }) }, contentWindowInsets = WindowInsets(0)) { padding ->
        val list = groups ?: return@Scaffold
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (list.isEmpty()) item { EmptyState(Icons.Rounded.ContentCopy, stringResource(R.string.no_hay_libros_repetidos), Modifier.padding(top = 48.dp)) }
            else item { Text(stringResource(R.string.las_lecturas_del_mismo_libro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(list, key = { g -> g.joinToString("|") { it.id } }) { group ->
                SectionCard {
                    group.forEach { b -> BookRow(b, { onOpen(b.id) }, detail = listOf(stateLabel(b), b.genre).filter { it.isNotEmpty() }.joinToString(" · ")) }
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        TextButton({ viewModel.notDuplicates(group) }) { Text(stringResource(R.string.no_son_el_mismo)) }
                        Button({ merging = group }) { Text(stringResource(R.string.juntar)) }
                    }
                }
            }
        }
    }
    merging?.let { g ->
        ConfirmDialog(stringResource(R.string.juntar_en_una_sola_ficha), stringResource(R.string.se_queda_la_mas_completa), stringResource(R.string.juntar), { viewModel.mergeDuplicates(g) }) { merging = null }
    }
}
