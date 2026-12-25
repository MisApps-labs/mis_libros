// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.screen

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.export.BookLists
import com.ferlagod.mislibros.data.library.BookFilter
import com.ferlagod.mislibros.data.library.BookSort
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.ReadingProgress
import com.ferlagod.mislibros.data.sync.SyncState
import com.ferlagod.mislibros.ui.components.AppTopBar
import com.ferlagod.mislibros.ui.components.BookRow
import com.ferlagod.mislibros.ui.components.EmptyState
import com.ferlagod.mislibros.ui.components.SectionTitle
import com.ferlagod.mislibros.ui.components.rememberSelection
import com.ferlagod.mislibros.ui.viewmodel.LibraryViewModel
import kotlinx.coroutines.flow.map

/** Libros leídos: buscar, filtrar y ordenar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadScreen(viewModel: LibraryViewModel, onOpen: (String) -> Unit, onImport: () -> Unit, onAdd: () -> Unit, onSeries: () -> Unit, onOpenAccount: () -> Unit) {
    val books by viewModel.readBooks.collectAsStateWithLifecycle()
    val all by viewModel.books.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val years by viewModel.years.collectAsStateWithLifecycle()
    val reading by viewModel.reading.collectAsStateWithLifecycle()
    var updating by rememberSaveable(stateSaver = OptionalBookSaver) { mutableStateOf<BookEntity?>(null) }
    var finishing by rememberSaveable(stateSaver = OptionalBookSaver) { mutableStateOf<BookEntity?>(null) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val selection = rememberSelection()

    // Al cambiar el filtro se vuelve arriba: si no, te quedas a mitad de una lista distinta.
    LaunchedEffect(filter) { listState.scrollToItem(0) }

    Scaffold(
        topBar = {
            if (selection.isActive) SelectionBar(viewModel, selection, books.orEmpty() + reading, withPriority = false)
            else AppTopBar(title = { Text(stringResource(R.string.leidos)) }, actions = {
                if (all.orEmpty().any { it.series.isNotBlank() }) IconButton(onSeries) { Icon(Icons.Rounded.CollectionsBookmark, stringResource(R.string.sagas)) }
                SyncButton(viewModel, onOpenAccount)
            })
        },
        contentWindowInsets = WindowInsets(0)
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            val list = books ?: return@Column
            if (all.orEmpty().none { it.isRead || it.isReading || it.isAbandoned }) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    EmptyState(Icons.AutoMirrored.Rounded.MenuBook, stringResource(R.string.aun_no_hay_lecturas), Modifier.padding(top = 48.dp), stringResource(R.string.trae_tu_historial_desde_los)) {
                        Button(onClick = onImport) { Text(stringResource(R.string.importar_excel_o_csv)) }
                        TextButton(onClick = onAdd) { Text(stringResource(R.string.anadir_un_libro)) }
                    }
                }
                return@Column
            }
            SearchField(filter.query, stringResource(R.string.titulo_autor_saga_notas), Modifier.padding(horizontal = 16.dp)) { q -> viewModel.updateFilter { it.copy(query = q) } }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = filter.extraCount > 0 || filter.sort != BookSort.DATE,
                    onClick = { showFilters = true },
                    label = { Text(if (filter.extraCount > 0) stringResource(R.string.filtros, filter.extraCount) else stringResource(R.string.filtros_2)) },
                    leadingIcon = { Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp)) }
                )
                ActiveFilters(filter, viewModel)
                YearChips(years, filter.year) { y -> viewModel.updateFilter { it.copy(year = y) } }
            }
            LazyColumn(state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (reading.isNotEmpty()) {
                    item(key = "reading") { Text(stringResource(R.string.leyendo), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp, start = 4.dp)) }
                    // Clave propia: al empezar o terminar un libro puede estar un instante en las dos secciones, y
                    // una clave repetida cierra la app.
                    items(reading, key = { "reading-" + it.id }) { b ->
                        BookRow(b, { onOpen(b.id) }, Modifier.animateItem(), detail = pageLabel(b), selection = selection) {
                            val label = stringResource(R.string.actualizar_progreso)
                            FilledTonalButton({ updating = b }, Modifier.padding(start = 10.dp).semantics { contentDescription = label }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("${ReadingProgress.percent(b.progress)} %") }
                        }
                    }
                }
                if (list.isEmpty() && reading.isEmpty()) item {
                    EmptyState(Icons.Rounded.SearchOff, stringResource(R.string.nada_coincide), message = stringResource(R.string.prueba_con_menos_palabras_o)) {
                        FilledTonalButton(onClick = { viewModel.updateFilter { BookFilter(sort = it.sort) } }) { Text(stringResource(R.string.quitar_filtros)) }
                    }
                } else if (filter.sort == BookSort.DATE && !filter.abandoned) {
                    // Separados por mes, que es como está organizado el Excel.
                    list.groupBy { it.readYear to it.readMonth }.forEach { (date, group) ->
                        item(key = "h$date") { GroupHeader(date.first, date.second, group.size) }
                        items(group, key = { it.id }) { b -> BookRow(b, { onOpen(b.id) }, Modifier.animateItem(), detail = genreAndSeries(b), selection = selection) }
                    }
                } else {
                    if (list.isNotEmpty()) item(key = "count") { Text(pluralStringResource(R.plurals.libros, list.size, list.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(list, key = { it.id }) { b ->
                        BookRow(b, { onOpen(b.id) }, Modifier.animateItem(), detail = listOf(if (b.isAbandoned && b.progress != null) stringResource(R.string.dejado_al_1_d, ReadingProgress.percent(b.progress)) else "", b.genre, monthYear(b.readMonth, b.readYear)).filter { it.isNotEmpty() }.joinToString(" · "), selection = selection)
                    }
                }
            }
        }
    }
    if (showFilters) FilterSheet(viewModel) { showFilters = false }
    updating?.let { b -> ProgressSheet(b, { updating = null }, { viewModel.save(it); updating = null }, { viewModel.addQuote(b.id, it) }) { updating = null; finishing = it } }
    finishing?.let { b -> MarkReadSheet(b, { finishing = null }) { viewModel.save(it); finishing = null; viewModel.notify(it.title) } }
}

/** Los filtros puestos, cada uno con su aspa. Al llegar desde Estadísticas dicen qué se está viendo. */
@Composable
private fun ActiveFilters(f: BookFilter, viewModel: LibraryViewModel) {
    val chips = listOfNotNull<Pair<String, (BookFilter) -> BookFilter>>(
        if (f.abandoned) stringResource(R.string.abandonados) to { it.copy(abandoned = false) } else null,
        f.genre?.let { g -> g to { it.copy(genre = null) } },
        f.author?.let { a -> a to { it.copy(author = null) } },
        f.series?.let { s -> s to { it.copy(series = null) } },
        f.stars?.let { s -> pluralStringResource(R.plurals.estrellas_2, s, s) to { it.copy(stars = null) } },
        f.month?.let { m -> BookLists.monthName(m) to { it.copy(month = null) } },
        f.minRating?.let { r -> stringResource(R.string.o_mas, r.toInt()) to { it.copy(minRating = null) } },
        f.tag?.let { t -> t to { it.copy(tag = null) } },
        f.format?.let { k -> formatLabel(k) to { it.copy(format = null) } },
        if (f.onlyLoaned) stringResource(R.string.prestados) to { it.copy(onlyLoaned = false) } else null
    )
    chips.forEach { (label, clear) ->
        InputChip(true, { viewModel.updateFilter(clear) }, { Text(label) }, trailingIcon = { Icon(Icons.Rounded.Close, stringResource(R.string.quitar_este_filtro), Modifier.size(16.dp)) })
    }
}

@Composable
private fun GroupHeader(year: Int?, month: Int?, count: Int) = Row(Modifier.fillMaxWidth().padding(top = 10.dp, start = 4.dp, end = 4.dp)) {
    Text(monthYear(month, year).ifEmpty { stringResource(R.string.sin_fecha) }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
    Text(pluralStringResource(R.plurals.libros, count, count), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

internal fun monthYear(month: Int?, year: Int?): String = listOf(BookLists.monthName(month), year?.toString().orEmpty()).filter { it.isNotEmpty() }.joinToString(" ")

private fun genreAndSeries(b: BookEntity) = listOf(b.genre, listOf(b.series, b.seriesNumber).filter { it.isNotBlank() }.joinToString(" #")).filter { it.isNotEmpty() }.joinToString(" · ")

@Composable
internal fun YearChips(years: List<Int>, selected: Int?, onSelect: (Int?) -> Unit) {
    FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text(stringResource(R.string.todos)) })
    years.forEach { y -> FilterChip(selected = selected == y, onClick = { onSelect(if (selected == y) null else y) }, label = { Text(y.toString()) }) }
}

@Composable
internal fun SearchField(value: String, placeholder: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true, shape = RoundedCornerShape(16.dp),
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = if (value.isEmpty()) null else { { IconButton(onClick = { onChange("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.borrar_3)) } } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { focus.clearFocus() },
        modifier = modifier.fillMaxWidth()
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(viewModel: LibraryViewModel, onClose: () -> Unit) {
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val genres by viewModel.genres.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val all = viewModel.books.collectAsStateWithLifecycle().value.orEmpty()
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            SectionTitle(stringResource(R.string.ordenar_por))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(BookSort.DATE to stringResource(R.string.fecha), BookSort.RATING to stringResource(R.string.puntuacion), BookSort.TITLE to stringResource(R.string.titulo), BookSort.AUTHOR to stringResource(R.string.autor)).forEach { (sort, label) ->
                    FilterChip(filter.sort == sort, { viewModel.updateFilter { it.copy(sort = sort) } }, { Text(label) })
                }
            }
            SectionTitle(stringResource(R.string.puntuacion_minima))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5.0, 4.0, 3.0).forEach { r ->
                    FilterChip(filter.minRating == r, { viewModel.updateFilter { it.copy(minRating = if (it.minRating == r) null else r) } }, { Text(if (r == 5.0) "5" else stringResource(R.string.o_mas, r.toInt())) },
                        leadingIcon = { Icon(Icons.Rounded.Star, null, Modifier.size(16.dp)) })
                }
            }
            SectionTitle(stringResource(R.string.genero))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                genres.forEach { g -> FilterChip(filter.genre == g.name, { viewModel.updateFilter { it.copy(genre = if (it.genre == g.name) null else g.name) } }, { Text(g.name) }) }
            }
            FilterChip(filter.abandoned, { viewModel.updateFilter { it.copy(abandoned = !it.abandoned) } }, { Text(stringResource(R.string.ver_los_abandonados)) }, Modifier.padding(top = 12.dp))
            if (all.any { it.loanedTo.isNotEmpty() }) FilterChip(filter.onlyLoaned, { viewModel.updateFilter { it.copy(onlyLoaned = !it.onlyLoaned) } }, { Text(stringResource(R.string.solo_los_prestados)) })
            if (tags.isNotEmpty()) {
                SectionTitle(stringResource(R.string.etiquetas))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tags.forEach { t -> FilterChip(filter.tag == t, { viewModel.updateFilter { it.copy(tag = if (it.tag == t) null else t) } }, { Text(t) }) }
                }
            }
            val formats = all.map { it.format }.filter { it.isNotEmpty() }.distinct().sorted()
            if (formats.isNotEmpty()) {
                SectionTitle(stringResource(R.string.formato))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    formats.forEach { k -> FilterChip(filter.format == k, { viewModel.updateFilter { it.copy(format = if (it.format == k) null else k) } }, { Text(formatLabel(k)) }) }
                }
            }
            SectionTitle(stringResource(R.string.mes))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BookLists.MONTHS.forEachIndexed { i, m -> FilterChip(filter.month == i + 1, { viewModel.updateFilter { it.copy(month = if (it.month == i + 1) null else i + 1) } }, { Text(m) }) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton({ viewModel.updateFilter { BookFilter(query = it.query, year = it.year) } }, Modifier.weight(1f)) { Text(stringResource(R.string.restablecer)) }
                Button(onClose, Modifier.weight(1f)) { Text(stringResource(R.string.ver_libros)) }
            }
        }
    }
}

/** Nube de la barra superior: dice cómo va la sincronización y la lanza al tocarla. */
@Composable
internal fun SyncButton(viewModel: LibraryViewModel, onOpenAccount: () -> Unit) {
    val state by viewModel.syncState.collectAsStateWithLifecycle()
    if (!viewModel.hasAccount()) return
    IconButton(onClick = { if (state is SyncState.Error) onOpenAccount() else viewModel.syncNow() }) {
        when (state) {
            is SyncState.Syncing -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            is SyncState.Error -> Icon(Icons.Rounded.SyncProblem, stringResource(R.string.error_al_sincronizar_ver_detalles), tint = MaterialTheme.colorScheme.error)
            is SyncState.Success -> Icon(Icons.Rounded.CloudDone, stringResource(R.string.sincronizado_sincronizar_otra_vez))
            SyncState.Idle -> Icon(Icons.Rounded.CloudSync, stringResource(R.string.sincronizar))
        }
    }
}
