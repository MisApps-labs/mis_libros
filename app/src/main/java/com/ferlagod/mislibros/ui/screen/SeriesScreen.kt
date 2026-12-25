// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.library.SeriesGroup
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.ReadingProgress
import com.ferlagod.mislibros.ui.components.AppTopBar
import com.ferlagod.mislibros.ui.components.BackButton
import com.ferlagod.mislibros.ui.components.BookRow
import com.ferlagod.mislibros.ui.components.EmptyState
import com.ferlagod.mislibros.ui.viewmodel.LibraryViewModel

/** Las sagas, cada una con sus entregas en orden y lo que llevas leído. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeriesScreen(viewModel: LibraryViewModel, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val groups by viewModel.series.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(topBar = { AppTopBar(title = { Text(stringResource(R.string.sagas)) }, navigationIcon = { BackButton(onBack) }) }, contentWindowInsets = WindowInsets(0)) { padding ->
        val list = groups ?: return@Scaffold
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list.isEmpty()) item { EmptyState(Icons.Rounded.CollectionsBookmark, stringResource(R.string.todavia_no_hay_sagas), Modifier.padding(top = 48.dp), stringResource(R.string.rellena_la_casilla_saga_de)) }
            list.forEach { g ->
                item(key = "s" + g.name) { SeriesHeader(g, open == g.name, Modifier.animateItem()) { open = if (open == g.name) null else g.name } }
                if (open == g.name) items(g.books, key = { it.id }) { b ->
                    BookRow(b, { onOpen(b.id) }, Modifier.animateItem().padding(start = 16.dp), detail = listOf(if (b.seriesNumber.isBlank()) "" else "#${b.seriesNumber}", stateLabel(b)).filter { it.isNotEmpty() }.joinToString(" · "))
                }
            }
        }
    }
}

@Composable
private fun SeriesHeader(group: SeriesGroup, open: Boolean, modifier: Modifier, onClick: () -> Unit) = Surface(onClick, modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(group.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.n_1_d_de_2_d, group.read, group.total), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.padding(start = 8.dp))
        }
        LinearProgressIndicator({ group.read.toFloat() / group.total }, Modifier.fillMaxWidth(), gapSize = 0.dp, drawStopIndicator = {})
    }
}

@Composable
internal fun stateLabel(b: BookEntity): String = when {
    b.isRead -> listOf(stringResource(R.string.leido), b.readYear?.toString().orEmpty()).filter { it.isNotEmpty() }.joinToString(" · ")
    b.isAbandoned -> stringResource(R.string.abandonado)
    b.isReading -> stringResource(R.string.leyendo_1_d, ReadingProgress.percent(b.progress))
    else -> stringResource(R.string.por_leer)
}
