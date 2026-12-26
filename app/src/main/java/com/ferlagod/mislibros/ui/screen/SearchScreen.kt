// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.screen

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Author
import com.ferlagod.mislibros.data.metadata.BookCandidate
import com.ferlagod.mislibros.data.metadata.SourceStatus
import com.ferlagod.mislibros.ui.components.AppTopBar
import com.ferlagod.mislibros.ui.components.BackButton
import com.ferlagod.mislibros.ui.components.BarcodeScannerDialog
import com.ferlagod.mislibros.ui.components.BookCover
import com.ferlagod.mislibros.ui.components.EmptyState
import com.ferlagod.mislibros.ui.viewmodel.LibraryViewModel
import com.ferlagod.mislibros.ui.viewmodel.SearchViewModel
import com.ferlagod.mislibros.util.BookMatcher
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Buscar en los catálogos de internet.
 *
 * @param target si no es null, se está completando esa ficha en vez de añadir un libro nuevo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel, library: LibraryViewModel, target: BookEntity?, startScanning: Boolean,
    onBack: () -> Unit, onManual: () -> Unit, onBatch: () -> Unit, onChosen: (BookEntity) -> Unit
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val books by library.books.collectAsStateWithLifecycle()
    var scanning by rememberSaveable { mutableStateOf(startScanning) }
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (query.isEmpty() && !startScanning) requester.requestFocus() }

    Scaffold(
        topBar = { AppTopBar(title = { Text(if (target == null) stringResource(R.string.buscar_un_libro) else stringResource(R.string.completar_datos)) }, navigationIcon = { BackButton(onBack) }) },
        contentWindowInsets = WindowInsets(0)
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            OutlinedTextField(
                query, viewModel::setQuery, singleLine = true, shape = RoundedCornerShape(16.dp),
                placeholder = { Text(stringResource(R.string.titulo_autor_o_isbn)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { Row {
                    if (query.isNotEmpty()) IconButton({ viewModel.setQuery(""); requester.requestFocus() }) { Icon(Icons.Rounded.Close, stringResource(R.string.borrar_3)) }
                    IconButton({ scanning = true }) { Icon(Icons.Rounded.QrCodeScanner, stringResource(R.string.escanear_codigo_de_barras)) }
                } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { focus.clearFocus(); viewModel.search() },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(requester)
            )
            val p = progress
            if (p != null) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                p.status.forEach { (source, status) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        when (status) {
                            SourceStatus.Loading -> CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp)
                            is SourceStatus.Done -> Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), MaterialTheme.colorScheme.primary)
                            SourceStatus.Failed -> Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(14.dp), MaterialTheme.colorScheme.error)
                        }
                        Text(
                            when (status) { SourceStatus.Loading -> source.label; is SourceStatus.Done -> "${source.label} (${status.count})"; SourceStatus.Failed -> stringResource(R.string.no_responde, source.label) },
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 5.dp)
                        )
                    }
                }
            }
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.navigationBarsPadding()) {
                when {
                    p == null -> item { Column { if (target == null) TextButton(onBatch) { Icon(Icons.Rounded.QrCodeScanner, null, Modifier.size(18.dp)); Text(stringResource(R.string.escanear_varios_libros_seguidos), Modifier.padding(start = 8.dp)) }; Text(stringResource(R.string.se_busca_en_solo_se, library.sourceNames()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp, 12.dp)) } }
                    p.status.isEmpty() -> item { EmptyState(Icons.Rounded.CloudOff, stringResource(R.string.no_hay_catalogos_activados), message = stringResource(R.string.activalos_en_ajustes_o_escribe)) { FilledTonalButton(onManual) { Text(stringResource(R.string.escribirlo_a_mano)) } } }
                    p.allFailed -> item { EmptyState(Icons.Rounded.CloudOff, stringResource(R.string.ningun_catalogo_responde), message = stringResource(R.string.comprueba_la_conexion_mientras_tanto)) {
                        Button({ viewModel.search() }) { Text(stringResource(R.string.reintentar)) }
                        TextButton(onManual) { Text(stringResource(R.string.escribirlo_a_mano)) }
                    } }
                    p.results.isEmpty() && !p.loading -> item { EmptyState(Icons.Rounded.SearchOff, stringResource(R.string.no_aparece), message = stringResource(R.string.prueba_solo_con_el_titulo)) { FilledTonalButton(onManual) { Text(stringResource(R.string.escribirlo_a_mano)) } } }
                    else -> itemsIndexed(p.results, key = { i, c -> "${c.refs.firstOrNull()}-$i" }) { _, c -> CandidateRow(c, owned = target == null && books.orEmpty().any { b -> BookMatcher.isSameBook(b.title, b.authors, c.title, c.authors.map { Author(it) }) }) { focus.clearFocus(); viewModel.select(c) } }
                }
            }
        }
    }
    selected?.let { CandidateSheet(it, viewModel, target, onChosen) }
    if (scanning) BarcodeScannerDialog({ scanning = false }) { scanning = false; viewModel.search(it) }
}

@Composable
private fun CandidateRow(c: BookCandidate, owned: Boolean, onClick: () -> Unit) = Surface(onClick, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        BookCover(c.coverUrls.firstOrNull(), c.title, Modifier.size(48.dp, 72.dp))
        Column(Modifier.padding(start = 12.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(c.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val by = c.authors.joinToString(", ").ifEmpty { c.hint }
            if (by.isNotEmpty()) Text(by, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                (listOf((c.editionYear ?: c.originalYear)?.toString().orEmpty(), c.publisher, c.language).filter { it.isNotEmpty() } + c.refs.map { it.source.label }.distinct()).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (owned) Text(stringResource(R.string.ya_lo_tienes), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CandidateSheet(selected: SearchViewModel.Selected, viewModel: SearchViewModel, target: BookEntity?, onChosen: (BookEntity) -> Unit) {
    val preparing by viewModel.preparing.collectAsStateWithLifecycle()
    val c = selected.candidate
    ModalBottomSheet(onDismissRequest = viewModel::closeSelected, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row {
                    BookCover(c.coverUrls.firstOrNull(), c.title, Modifier.size(92.dp, 138.dp))
                    Column(Modifier.padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(c.title, style = MaterialTheme.typography.titleMedium)
                        Text(c.authors.joinToString(", ").ifEmpty { c.hint }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val pages = c.pages?.let { pluralStringResource(R.plurals.paginas, it, it) }.orEmpty()
                        listOf(
                            listOf(c.series, c.seriesNumber).filter { it.isNotEmpty() }.joinToString(" #"),
                            listOf(c.publisher, c.editionYear?.toString().orEmpty()).filter { it.isNotEmpty() }.joinToString(", "),
                            listOf(pages, c.language).filter { it.isNotEmpty() }.joinToString(" · "), c.isbn
                        ).filter { it.isNotEmpty() }.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                if (selected.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (c.synopsis.isNotEmpty()) Text(c.synopsis, style = MaterialTheme.typography.bodyMedium)
                else if (!selected.loading) Text(stringResource(R.string.sin_sinopsis_en_los_catalogos), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (target != null) Text(stringResource(R.string.solo_se_rellenan_los_huecos), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(16.dp))
            val today = remember { LocalDate.now() }
            when {
                preparing -> Row(Modifier.fillMaxWidth().height(50.dp), Arrangement.Center, Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
                target != null -> Button({ viewModel.prepare(target, onChosen) }, Modifier.fillMaxWidth().height(50.dp), enabled = !selected.loading) { Text(stringResource(R.string.rellenar_mi_ficha)) }
                else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fun empty(read: Boolean) = BookEntity(id = UUID.randomUUID().toString(), title = "", isRead = read, readYear = today.year.takeIf { read }, readMonth = today.monthValue.takeIf { read })
                    OutlinedButton({ viewModel.prepare(empty(false), onChosen) }, Modifier.weight(1f).height(50.dp), enabled = !selected.loading, contentPadding = PaddingValues(8.dp)) { Text(stringResource(R.string.por_leer)) }
                    OutlinedButton({ viewModel.prepare(empty(false).copy(progress = 0.0), onChosen) }, Modifier.weight(1f).height(50.dp), enabled = !selected.loading, contentPadding = PaddingValues(8.dp)) { Text(stringResource(R.string.leyendo), maxLines = 1) }
                    Button({ viewModel.prepare(empty(true), onChosen) }, Modifier.weight(1f).height(50.dp), enabled = !selected.loading, contentPadding = PaddingValues(8.dp)) { Text(stringResource(R.string.leido)) }
                }
            }
        }
    }
}
