// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.screen

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.export.BookLists
import com.ferlagod.mislibros.data.importer.ImportField
import com.ferlagod.mislibros.data.importer.ImportRow
import com.ferlagod.mislibros.data.importer.ImportWarning
import com.ferlagod.mislibros.ui.components.AppTopBar
import com.ferlagod.mislibros.ui.components.BackButton
import com.ferlagod.mislibros.ui.components.DropdownField
import com.ferlagod.mislibros.ui.components.EmptyState
import com.ferlagod.mislibros.ui.components.HintCard
import com.ferlagod.mislibros.ui.components.SectionCard
import com.ferlagod.mislibros.ui.viewmodel.ImportFile
import com.ferlagod.mislibros.ui.viewmodel.ImportViewModel
import com.ferlagod.mislibros.ui.viewmodel.LibraryViewModel
import java.time.LocalDate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Importar los Excel: elegir ficheros, revisar qué se ha entendido y confirmar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(viewModel: ImportViewModel, library: LibraryViewModel, onBack: () -> Unit, onDone: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var onlyDoubtful by rememberSaveable { mutableStateOf(false) }
    var showColumns by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> tab = 0; viewModel.open(uris) }
    val bookWyrmHost = library.settings.collectAsStateWithLifecycle().value.bookWyrmHost
    // Algunos gestores de ficheros no saben que un .csv es texto: por eso se admite también «lo que sea».
    val pick = { picker.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream")) }

    Scaffold(
        topBar = { AppTopBar(title = { Text(stringResource(R.string.importar)) }, navigationIcon = { BackButton(onBack) }) },
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            val n = state.chosenBooks.size
            if (state.files.isNotEmpty()) Surface {
                Button({ library.importBooks(state.chosenBooks) { viewModel.clear(); onDone() } }, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(50.dp), enabled = n > 0) {
                    Text(if (n == 0) stringResource(R.string.no_hay_nada_marcado) else pluralStringResource(R.plurals.importar_libros, n, n))
                }
            }
        }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.errors) { HintCard(it, icon = Icons.Rounded.ErrorOutline, color = MaterialTheme.colorScheme.error) }
            if (state.loading) item { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() } }
            else if (state.files.isEmpty()) item {
                EmptyState(Icons.Rounded.TableChart, stringResource(R.string.elige_tus_hojas_de_calculo), Modifier.padding(top = 32.dp), stringResource(R.string.puedes_marcar_varias_a_la)) {
                    Button(pick) { Text(stringResource(R.string.elegir_ficheros)) }
                }
            }
            if (!state.loading && state.files.isEmpty()) item {
                HelpCard("Goodreads", stringResource(R.string.en_su_web_abre_mis), "https://www.goodreads.com/review/import")
            }
            if (!state.loading && state.files.isEmpty()) item {
                HelpCard("BookWyrm", stringResource(R.string.en_la_web_de_tu), "https://$bookWyrmHost/preferences/export")
            }
            if (!state.loading && state.files.isEmpty()) item {
                HelpCard("The StoryGraph", stringResource(R.string.en_manage_account_baja_hasta), "https://app.thestorygraph.com/user-export")
            }
            if (!state.loading && state.files.isEmpty()) item {
                HelpCard("Calibre", stringResource(R.string.en_el_ordenador_elige_convertir), "https://manual.calibre-ebook.com/es/gui.html")
            }
            val file = state.files.getOrNull(tab) ?: return@LazyColumn
            val index = state.files.indexOf(file)
            if (state.files.size > 1) item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.files.forEachIndexed { i, f -> FilterChip(i == index, { tab = i }, { Text((f.year?.toString() ?: f.name.take(20)) + " (${f.chosen.size})") }) }
                }
            }
            item { FileSummary(file, showColumns, { showColumns = !showColumns }, { viewModel.setYear(index, it) }, { col, field -> viewModel.setColumn(index, col, field) }) }
            val doubtful = file.rows.filter { it.warnings.isNotEmpty() }
            if (doubtful.isNotEmpty()) item {
                FilterChip(onlyDoubtful, { onlyDoubtful = !onlyDoubtful }, { Text(stringResource(R.string.solo_las_filas_con_avisos, doubtful.size)) }, leadingIcon = { Icon(Icons.Rounded.Warning, null, Modifier.size(16.dp)) })
            }
            items(if (onlyDoubtful) doubtful else file.rows, key = { "${file.name}-${it.number}" }) { row ->
                RowPreview(row, row.number in file.chosen, row.number in file.reading, { viewModel.toggleReading(index, row.number) }) { viewModel.toggleRow(index, row.number) }
            }
        }
    }
}

/** Cómo conseguir el fichero de cada web, con un botón que lleva a la página exacta. */
@Composable
private fun HelpCard(name: String, steps: String, url: String) {
    val uri = LocalUriHandler.current
    SectionCard {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
            Text(stringResource(R.string.desde_1_s, name), style = MaterialTheme.typography.titleSmall)
            Text(steps, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            TextButton({ runCatching { uri.openUri(url) } }) { Text(stringResource(R.string.abrir_la_pagina)) }
        }
    }
}

@Composable
private fun FileSummary(file: ImportFile, showColumns: Boolean, onToggleColumns: () -> Unit, onYear: (Int?) -> Unit, onColumn: (Int, ImportField) -> Unit) = SectionCard {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(file.name, style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.hoja, file.table.sheet.name, pluralStringResource(R.plurals.filas_con_datos, file.rows.size, file.rows.size)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val noTitle = ImportField.TITLE !in file.table.mapping
        if (noTitle) HintCard(stringResource(R.string.no_se_reconoce_la_columna), icon = Icons.Rounded.Warning, color = MaterialTheme.colorScheme.error)
        val thisYear = remember { LocalDate.now().year }
        DropdownField(stringResource(R.string.ano_de_lectura), file.year, listOf<Pair<Int?, String>>(null to "—") + ((thisYear downTo thisYear - 60).toList() + listOfNotNull(file.year)).distinct().sortedDescending().map { it to it.toString() }, onYear)
        TextButton(onToggleColumns) { Icon(if (showColumns || noTitle) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null); Text(stringResource(R.string.columnas), Modifier.padding(start = 6.dp)) }
        if (showColumns || noTitle) file.table.columns.forEachIndexed { i, name ->
            DropdownField(name.ifBlank { stringResource(R.string.columna, i + 1) }, file.table.mapping[i], ImportField.entries.map { it to fieldLabel(it) }, { onColumn(i, it) })
        }
    }
}

@Composable
private fun RowPreview(row: ImportRow, checked: Boolean, reading: Boolean, onReading: () -> Unit, onToggle: () -> Unit) = Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
    Row(Modifier.fillMaxWidth().toggleable(checked, enabled = row.canImport, role = Role.Checkbox) { onToggle() }.padding(end = 14.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, null, Modifier.padding(14.dp), enabled = row.canImport)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val b = row.book
            Text(b.title.ifEmpty { stringResource(R.string.fila, row.number) }, style = MaterialTheme.typography.titleSmall)
            // Un autor por hueco separado con «·», para ver de un vistazo si se han partido bien.
            if (b.authors.isNotEmpty()) Text(b.authors.joinToString(" · ") { it.name }, style = MaterialTheme.typography.bodySmall)
            Text(listOf(if (b.isReading) stringResource(R.string.leyendo) else if (b.isWishlist) stringResource(R.string.por_leer) else if (b.isAbandoned) stringResource(R.string.abandonado) else "", b.genre, monthYear(b.readMonth, b.readYear), b.rating?.let { "★ " + BookLists.ratingText(it) }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            row.warnings.forEach { w ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Warning, null, Modifier.size(14.dp), MaterialTheme.colorScheme.error)
                    Text(warningLabel(w), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 5.dp))
                }
            }
            // Sin puntuar suele querer decir que aún no lo has terminado.
            if (checked && ImportWarning.NO_RATING in row.warnings) FilterChip(reading, onReading, { Text(stringResource(R.string.lo_estoy_leyendo)) })
        }
    }
}

@Composable
private fun warningLabel(w: ImportWarning): String = when (w) {
    ImportWarning.NO_TITLE -> stringResource(R.string.sin_titulo_no_se_puede)
    ImportWarning.DUPLICATE_EXISTING -> stringResource(R.string.ya_esta_en_tu_lista)
    ImportWarning.DUPLICATE_IN_FILE -> stringResource(R.string.repetido_en_este_fichero)
    ImportWarning.REREAD -> stringResource(R.string.lo_leiste_tambien_otro_ano)
    ImportWarning.IN_WISHLIST -> stringResource(R.string.tambien_esta_en_por_leer)
    ImportWarning.NO_AUTHOR -> stringResource(R.string.sin_autor)
    ImportWarning.AUTHORS_DOUBTFUL -> stringResource(R.string.revisa_los_autores)
    ImportWarning.NO_GENRE -> stringResource(R.string.sin_genero)
    ImportWarning.NEW_GENRE -> stringResource(R.string.genero_nuevo_se_anadira_al)
    ImportWarning.NO_YEAR -> stringResource(R.string.sin_ano_eligelo_arriba)
    ImportWarning.NO_MONTH -> stringResource(R.string.sin_mes)
    ImportWarning.BAD_DATE -> stringResource(R.string.fecha_que_no_se_entiende)
    ImportWarning.NO_RATING -> stringResource(R.string.sin_puntuacion)
    ImportWarning.OTHER_SHELF -> stringResource(R.string.de_otra_estanteria_ira_a)
    ImportWarning.BAD_RATING -> stringResource(R.string.puntuacion_que_no_se_entiende)
}

@Composable
private fun fieldLabel(f: ImportField): String = when (f) {
    ImportField.IGNORE -> stringResource(R.string.no_importar)
    ImportField.TITLE -> stringResource(R.string.titulo)
    ImportField.AUTHORS -> stringResource(R.string.autores)
    ImportField.GENRE -> stringResource(R.string.genero)
    ImportField.YEAR -> stringResource(R.string.ano)
    ImportField.READ_IN -> stringResource(R.string.leido_en_mes_o_fecha)
    ImportField.RATING -> stringResource(R.string.puntuacion)
    ImportField.STARS -> stringResource(R.string.estrellas)
    ImportField.NOTES -> stringResource(R.string.notas)
    ImportField.ISBN -> stringResource(R.string.isbn)
    ImportField.PUBLISHER -> stringResource(R.string.editorial)
    ImportField.PAGES -> stringResource(R.string.paginas)
    ImportField.SERIES -> stringResource(R.string.saga)
    ImportField.SERIES_NUMBER -> stringResource(R.string.n_en_la_saga)
    ImportField.FORMAT -> stringResource(R.string.formato)
    ImportField.TAGS -> stringResource(R.string.etiquetas)
    ImportField.LOANED -> stringResource(R.string.prestado_a)
    ImportField.LANGUAGE -> stringResource(R.string.idioma)
    ImportField.SYNOPSIS -> stringResource(R.string.sinopsis)
    ImportField.STARTED -> stringResource(R.string.empezado)
    ImportField.SHELF -> stringResource(R.string.estanteria)
    ImportField.MORE_AUTHORS -> stringResource(R.string.otros_autores)
    ImportField.MORE_NOTES -> stringResource(R.string.mas_notas)
    ImportField.ORIGINAL_YEAR -> stringResource(R.string.ano_original)
}
