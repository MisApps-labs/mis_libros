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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.export.BookLists
import com.ferlagod.mislibros.data.library.BookFilter
import com.ferlagod.mislibros.data.library.BookLength
import com.ferlagod.mislibros.data.library.WishlistFilter
import com.ferlagod.mislibros.data.library.WishlistSort
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Tags
import com.ferlagod.mislibros.data.local.model.names
import com.ferlagod.mislibros.ui.components.AppTopBar
import com.ferlagod.mislibros.ui.components.BookCover
import com.ferlagod.mislibros.ui.components.BookRow
import com.ferlagod.mislibros.ui.components.DropdownField
import com.ferlagod.mislibros.ui.components.EmptyState
import com.ferlagod.mislibros.ui.components.RatingInput
import com.ferlagod.mislibros.ui.components.SectionTitle
import com.ferlagod.mislibros.ui.components.rememberSelection
import com.ferlagod.mislibros.ui.viewmodel.LibraryViewModel
import java.time.LocalDate
import kotlinx.coroutines.flow.map

/** Libros por leer, con lo más urgente arriba. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WishlistScreen(viewModel: LibraryViewModel, onOpen: (String) -> Unit, onSearch: () -> Unit, onOpenAccount: () -> Unit) {
    val books by viewModel.wishlist.collectAsStateWithLifecycle()
    val everything by viewModel.books.collectAsStateWithLifecycle()
    val filter by viewModel.wishFilter.collectAsStateWithLifecycle()
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var suggested by rememberSaveable { mutableStateOf<String?>(null) }
    val selection = rememberSelection()
    var finishing by rememberSaveable(stateSaver = OptionalBookSaver) { mutableStateOf<BookEntity?>(null) }

    Scaffold(
        topBar = {
            if (selection.isActive) SelectionBar(viewModel, selection, books.orEmpty(), withPriority = true)
            else AppTopBar(title = { Text(stringResource(R.string.por_leer)) }, actions = { SyncButton(viewModel, onOpenAccount) })
        },
        contentWindowInsets = WindowInsets(0)
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            val shown = books ?: return@Column
            val all = everything.orEmpty().filter { it.isWishlist }
            if (all.isEmpty()) {
                EmptyState(Icons.Rounded.BookmarkAdd, stringResource(R.string.la_lista_esta_vacia), Modifier.padding(top = 48.dp), stringResource(R.string.guarda_aqui_lo_que_te)) {
                    Button(onClick = onSearch) { Text(stringResource(R.string.buscar_un_libro)) }
                }
                return@Column
            }
            if (all.size > 6 || filter.query.isNotEmpty()) SearchField(filter.query, stringResource(R.string.buscar_en_la_lista), Modifier.padding(horizontal = 16.dp)) { q -> viewModel.updateWishFilter { it.copy(query = q) } }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(filter.count > 0 || filter.sort != WishlistSort.PRIORITY, { showFilters = true }, { Text(if (filter.count > 0) stringResource(R.string.filtros, filter.count) else stringResource(R.string.filtros_2)) }, leadingIcon = { Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp)) })
                if (shown.isNotEmpty()) AssistChip({ suggested = WishlistFilter.pick(shown)?.id }, { Text(stringResource(R.string.que_leo_ahora)) }, leadingIcon = { Icon(Icons.Rounded.Casino, null, Modifier.size(18.dp)) })
            }
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shown.isEmpty()) item { EmptyState(Icons.Rounded.SearchOff, stringResource(R.string.nada_coincide)) { FilledTonalButton({ viewModel.updateWishFilter { WishlistFilter(sort = it.sort) } }) { Text(stringResource(R.string.quitar_filtros)) } } }
                items(shown, key = { it.id }) { b ->
                    BookRow(b, { onOpen(b.id) }, Modifier.animateItem(), detail = listOf(priorityLabel(b.priority), b.genre, if (filter.sort == WishlistSort.PAGES || filter.length != null) b.pages?.let { pluralStringResource(R.plurals.paginas_2, it, it) }.orEmpty() else "", b.notes.lineSequence().firstOrNull().orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "), selection = selection) {
                        IconButton(onClick = { viewModel.startReading(b) }) { Icon(Icons.Rounded.PlayCircle, stringResource(R.string.empezar_a_leer), tint = MaterialTheme.colorScheme.primary) }
                        IconButton(onClick = { finishing = b }) { Icon(Icons.Rounded.CheckCircle, stringResource(R.string.ya_lo_he_leido), tint = MaterialTheme.colorScheme.primary) }
                    }
                }
            }
        }
    }
    if (showFilters) WishlistFilterSheet(viewModel, everything.orEmpty().filter { it.isWishlist }) { showFilters = false }
    books.orEmpty().firstOrNull { it.id == suggested }?.let { b ->
        SuggestionSheet(b, onlyOne = books.orEmpty().size == 1, { suggested = null }, { suggested = WishlistFilter.pick(books.orEmpty(), b.id)?.id }, { suggested = null; onOpen(b.id) }) { suggested = null; viewModel.startReading(b) }
    }
    finishing?.let { book -> MarkReadSheet(book, onDismiss = { finishing = null }) { viewModel.save(it, null); finishing = null; viewModel.notify(it.title) } }
}

/** Un libro al azar de los que se están viendo, para cuando no te decides. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SuggestionSheet(book: BookEntity, onlyOne: Boolean, onDismiss: () -> Unit, onAnother: () -> Unit, onOpen: () -> Unit, onStart: () -> Unit) =
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BookCover(book, Modifier.size(120.dp, 180.dp))
            Text(book.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(listOf(book.authors.names(), book.genre, book.pages?.let { pluralStringResource(R.plurals.paginas_2, it, it) }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (book.synopsis.isNotBlank()) Text(book.synopsis, style = MaterialTheme.typography.bodyMedium, maxLines = 5, overflow = TextOverflow.Ellipsis)
            Button(onStart, Modifier.fillMaxWidth().height(50.dp)) { Text(stringResource(R.string.empezar_a_leer)) }
            OutlinedButton(onOpen, Modifier.fillMaxWidth().height(50.dp)) { Text(stringResource(R.string.ver_la_ficha)) }
            if (!onlyOne) TextButton(onAnother) { Icon(Icons.Rounded.Casino, null, Modifier.size(18.dp)); Text(stringResource(R.string.dime_otro), Modifier.padding(start = 8.dp)) }
        }
    }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun WishlistFilterSheet(viewModel: LibraryViewModel, books: List<BookEntity>, onClose: () -> Unit) {
    val filter by viewModel.wishFilter.collectAsStateWithLifecycle()

    @Composable
    fun <T> Options(title: String, options: List<Pair<T, String>>, selected: T?, set: (WishlistFilter, T?) -> WishlistFilter) {
        if (options.isEmpty()) return
        SectionTitle(title)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, label) -> FilterChip(selected == value, { viewModel.updateWishFilter { set(it, value.takeIf { selected != value }) } }, { Text(label) }) }
        }
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Options(stringResource(R.string.ordenar_por), listOf(WishlistSort.PRIORITY to stringResource(R.string.prioridad), WishlistSort.ADDED to stringResource(R.string.fecha_en_que_lo_anadi), WishlistSort.TITLE to stringResource(R.string.titulo), WishlistSort.PAGES to stringResource(R.string.paginas)), filter.sort) { f, v -> f.copy(sort = v ?: f.sort) }
            Options(stringResource(R.string.prioridad), listOf(2 to stringResource(R.string.el_siguiente), 1 to stringResource(R.string.alta), 0 to stringResource(R.string.normal)), filter.priority) { f, v -> f.copy(priority = v) }
            Options(stringResource(R.string.extension), listOf(BookLength.SHORT to stringResource(R.string.menos_de_250_paginas), BookLength.MEDIUM to stringResource(R.string.de_250_a_500), BookLength.LONG to stringResource(R.string.mas_de_500)), filter.length) { f, v -> f.copy(length = v) }
            Options(stringResource(R.string.genero), books.map { it.genre }.filter { it.isNotEmpty() }.distinct().sorted().map { it to it }, filter.genre) { f, v -> f.copy(genre = v) }
            Options(stringResource(R.string.etiquetas), Tags.clean(books.flatMap { it.tags }).sorted().map { it to it }, filter.tag) { f, v -> f.copy(tag = v) }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton({ viewModel.updateWishFilter { WishlistFilter(query = it.query) } }, Modifier.weight(1f)) { Text(stringResource(R.string.restablecer)) }
                Button(onClose, Modifier.weight(1f)) { Text(stringResource(R.string.ver_libros)) }
            }
        }
    }
}

@Composable
internal fun priorityLabel(priority: Int): String = when (priority) { 2 -> stringResource(R.string.el_siguiente); 1 -> stringResource(R.string.prioridad_alta); else -> "" }

/** Pasa un libro a «Leídos» pidiendo solo lo justo: cuándo, qué tal y algún comentario. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarkReadSheet(book: BookEntity, onDismiss: () -> Unit, onSave: (BookEntity) -> Unit) {
    val today = remember { LocalDate.now() }
    var month by rememberSaveable { mutableStateOf<Int?>(today.monthValue) }
    var year by rememberSaveable { mutableStateOf<Int?>(today.year) }
    var rating by rememberSaveable { mutableStateOf<Double?>(null) }
    var notes by rememberSaveable { mutableStateOf(book.notes) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BookCover(book, Modifier.size(44.dp, 66.dp))
                Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp))
            }
            MonthYearFields(month, year, { month = it }, { year = it })
            RatingInput(rating, { rating = it })
            OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.notas)) }, minLines = 2, maxLines = 6, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            // Quien pulsa «Lo he terminado» acaba hoy; de «Ya lo he leído» no se sabe el día.
            val day = today.dayOfMonth.takeIf { book.isReading && month == today.monthValue && year == today.year }
            Button(
                { onSave(book.copy(isRead = true, readMonth = month, readYear = year, readDay = day, rating = rating, notes = notes.trim(), priority = 0)) },
                Modifier.fillMaxWidth().height(50.dp)
            ) { Text(stringResource(R.string.guardar_en_leidos)) }
        }
    }
}

@Composable
internal fun MonthYearFields(month: Int?, year: Int?, onMonth: (Int?) -> Unit, onYear: (Int?) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    val thisYear = remember { LocalDate.now().year }
    DropdownField(stringResource(R.string.mes), month, listOf<Pair<Int?, String>>(null to "—") + BookLists.MONTHS.mapIndexed { i, m -> i + 1 to m }, onMonth, Modifier.weight(1f))
    // El año que ya tuviera el libro siempre sale, aunque sea de hace mucho.
    val years = ((thisYear downTo thisYear - 60).toList() + listOfNotNull(year)).distinct().sortedDescending()
    DropdownField(stringResource(R.string.ano), year, listOf<Pair<Int?, String>>(null to "—") + years.map { it to it.toString() }, onYear, Modifier.weight(1f))
}
