// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.ui.components.AppTopBar
import com.ferlagod.mislibros.ui.components.BackButton
import com.ferlagod.mislibros.ui.components.BarcodeScannerDialog
import com.ferlagod.mislibros.ui.components.BookCover
import com.ferlagod.mislibros.ui.components.ConfirmDialog
import com.ferlagod.mislibros.ui.components.EmptyState
import com.ferlagod.mislibros.ui.viewmodel.BatchItem
import com.ferlagod.mislibros.ui.viewmodel.BatchViewModel
import com.ferlagod.mislibros.ui.viewmodel.LibraryViewModel

/** Modo estantería: escanear varios libros seguidos y añadirlos de golpe. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchScreen(viewModel: BatchViewModel, library: LibraryViewModel, onBack: () -> Unit, onDone: () -> Unit) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    var scanning by rememberSaveable { mutableStateOf(items.isEmpty()) }
    var askLeave by remember { mutableStateOf(false) }
    val leave = { if (items.isEmpty()) onBack() else askLeave = true }
    val ready = items.count { it.chosen && it.status != BatchItem.Status.SEARCHING }
    val searching = items.any { it.status == BatchItem.Status.SEARCHING }
    val resources = LocalResources.current
    BackHandler { leave() }

    fun save(read: Boolean) = viewModel.saveAll(read, library::saveAll) { n ->
        library.say(resources.getQuantityString(R.plurals.libros_anadidos, n, n))
        // Los que no estaban marcados siguen en la cola, por si querías hacer otra cosa con ellos.
        if (viewModel.items.value.isEmpty()) onDone()
    }

    Scaffold(
        topBar = { AppTopBar(title = { Text(stringResource(R.string.escanear_una_estanteria)) }, navigationIcon = { BackButton(leave) }) },
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (items.isNotEmpty()) Surface {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val done = saving
                    if (done != null) { Text(pluralStringResource(R.plurals.libros_guardados, done, done), style = MaterialTheme.typography.bodyMedium); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    else {
                        if (searching) Text(stringResource(R.string.buscando_datos), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else if (ready > 0) Text(pluralStringResource(R.plurals.anadir_libros_a, ready, ready), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton({ save(false) }, Modifier.weight(1f).heightIn(min = 50.dp), enabled = ready > 0 && !searching) { Text(stringResource(R.string.por_leer)) }
                            Button({ save(true) }, Modifier.weight(1f).heightIn(min = 50.dp), enabled = ready > 0 && !searching) { Text(stringResource(R.string.leidos)) }
                        }
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (items.isEmpty()) item { EmptyState(Icons.Rounded.QrCodeScanner, stringResource(R.string.aun_no_has_escaneado_nada), Modifier.padding(top = 48.dp), stringResource(R.string.pasa_la_camara_por_los)) { Button({ scanning = true }) { Text(stringResource(R.string.escanear)) } } }
            items(items, key = { it.isbn }) { BatchRow(it, saving == null, viewModel, Modifier.animateItem()) }
            if (items.isNotEmpty() && saving == null) item { TextButton({ scanning = true }) { Icon(Icons.Rounded.QrCodeScanner, null, Modifier.size(18.dp)); Text(stringResource(R.string.escanear_mas), Modifier.padding(start = 8.dp)) } }
        }
    }
    if (scanning) BarcodeScannerDialog({ scanning = false }, continuous = true, count = items.size, alreadyScanned = items.map { it.isbn }.toSet(), onBarcodeDetected = viewModel::add)
    if (askLeave) ConfirmDialog(stringResource(R.string.salir_sin_anadirlos), stringResource(R.string.se_perderan_los_codigos_que), stringResource(R.string.salir), { viewModel.clear(); onBack() }) { askLeave = false }
}

@Composable
private fun BatchRow(item: BatchItem, enabled: Boolean, viewModel: BatchViewModel, modifier: Modifier) = Surface(modifier, RoundedCornerShape(16.dp), MaterialTheme.colorScheme.surface) {
    val searching = item.status == BatchItem.Status.SEARCHING
    Row(Modifier.fillMaxWidth().toggleable(item.chosen, enabled = enabled && !searching, role = Role.Checkbox) { viewModel.toggle(item.isbn) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (searching) CircularProgressIndicator(Modifier.padding(14.dp).size(24.dp), strokeWidth = 2.dp) else Checkbox(item.chosen, null, Modifier.padding(14.dp))
        val c = item.candidate
        val owned = item.owned
        val authors = c?.authors ?: owned?.authors.orEmpty().map { it.name }
        if (c != null) BookCover(c.coverUrls.firstOrNull(), c.title, Modifier.padding(end = 12.dp).size(40.dp, 60.dp))
        else if (owned != null) BookCover(owned, Modifier.padding(end = 12.dp).size(40.dp, 60.dp))
        Column(Modifier.weight(1f)) {
            Text(c?.title ?: owned?.title ?: item.isbn, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (authors.isNotEmpty()) Text(authors.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val note = when (item.status) {
                BatchItem.Status.OWNED -> stringResource(R.string.ya_lo_tienes)
                BatchItem.Status.NOT_FOUND -> stringResource(R.string.no_esta_en_los_catalogos)
                BatchItem.Status.OFFLINE -> stringResource(R.string.los_catalogos_no_responden)
                BatchItem.Status.NO_CATALOGS -> stringResource(R.string.no_hay_catalogos_activados)
                else -> ""
            }
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        if (item.status == BatchItem.Status.OFFLINE || item.status == BatchItem.Status.NO_CATALOGS) IconButton({ viewModel.retry(item.isbn) }, enabled = enabled) { Icon(Icons.Rounded.Restore, stringResource(R.string.reintentar)) }
        IconButton({ viewModel.remove(item.isbn) }, enabled = enabled) { Icon(Icons.Rounded.Close, stringResource(R.string.quitar_de_la_cola), Modifier.size(18.dp)) }
    }
}
