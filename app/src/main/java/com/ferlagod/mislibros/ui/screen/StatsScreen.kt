// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.screen

import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.export.BookLists
import com.ferlagod.mislibros.data.library.BookFilter
import com.ferlagod.mislibros.ui.components.AppTopBar
import com.ferlagod.mislibros.ui.components.BarList
import com.ferlagod.mislibros.ui.components.ColumnChart
import com.ferlagod.mislibros.ui.components.EmptyState
import com.ferlagod.mislibros.ui.components.SectionCard
import com.ferlagod.mislibros.ui.share.YearCard
import com.ferlagod.mislibros.ui.viewmodel.LibraryViewModel
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Estadísticas de lectura. Todo se calcula en el móvil a partir de tus libros. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(viewModel: LibraryViewModel, onOpen: (String) -> Unit, onSeries: () -> Unit, onFilter: (BookFilter) -> Unit) {
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val years by viewModel.years.collectAsStateWithLifecycle()
    val year by viewModel.statsYear.collectAsStateWithLifecycle()
    Scaffold(topBar = { AppTopBar(title = { Text(stringResource(R.string.estadisticas)) }) }, contentWindowInsets = WindowInsets(0)) { padding ->
        val s = stats ?: return@Scaffold
        // Al tocar algo se ve justo lo que se ha contado: con el mismo año que está elegido aquí.
        val here = BookFilter(year = year)
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
            if (years.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { YearChips(years, year, viewModel::setStatsYear) }
            if (s.total == 0) {
                EmptyState(Icons.Rounded.BarChart, stringResource(R.string.todavia_no_hay_nada_que), Modifier.padding(top = 48.dp), stringResource(R.string.cuando_apuntes_lecturas_veras_aqui))
                return@Column
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(stringResource(R.string.libros), s.total.toString(), Modifier.weight(1f))
                Tile(stringResource(R.string.con_5_estrellas), s.fiveStars.toString(), Modifier.weight(1f))
                Tile(stringResource(R.string.media), s.average?.let { String.format(Locale.forLanguageTag("es"), "%.1f", it) } ?: "—", Modifier.weight(1f))
            }
            if (s.averagePages != null) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(stringResource(R.string.paginas_leidas), NumberFormat.getIntegerInstance(Locale.forLanguageTag("es")).format(s.pages), Modifier.weight(1f))
                Tile(stringResource(R.string.paginas_por_libro), s.averagePages.toString(), Modifier.weight(1f))
            }
            s.longest?.let { b ->
                SectionCard(Modifier.padding(top = 8.dp)) { SettingRow(b.title, stringResource(R.string.el_mas_largo_1_d, b.pages ?: 0)) { onOpen(b.id) } }
            }
            if (s.averagePages != null && s.withoutPages > 0) Text(pluralStringResource(R.plurals.libros_no_tienen_paginas_apuntadas, s.withoutPages, s.withoutPages), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
            val goalYear = year ?: remember { java.time.LocalDate.now().year }
            GoalCard(viewModel, goalYear, s.byYear.firstOrNull { it.label == goalYear.toString() }?.count ?: 0)
            val cardYear = year ?: years.firstOrNull()
            if (cardYear != null) ShareYearButton(viewModel, cardYear)
            if (year == null && s.byYear.size > 1) Chart(stringResource(R.string.libros_por_ano)) { ColumnChart(s.byYear) { i -> onFilter(BookFilter(year = s.byYear[i].label.toIntOrNull())) } }
            Chart(stringResource(R.string.libros_por_mes), if (s.withoutMonth > 0) pluralStringResource(R.plurals.libros_no_tienen_mes, s.withoutMonth, s.withoutMonth) else null) {
                ColumnChart(s.byMonth.mapIndexed { i, n -> com.ferlagod.mislibros.data.stats.Count(BookLists.MONTHS[i], n) }) { i -> onFilter(here.copy(month = i + 1)) }
            }
            if (s.byGenre.isNotEmpty()) Chart(stringResource(R.string.generos)) { BarList(s.byGenre) { i -> onFilter(here.copy(genre = s.byGenre[i].label)) } }
            if (s.rated > 0) Chart(stringResource(R.string.puntuaciones), if (s.rated < s.total) pluralStringResource(R.plurals.libros_sin_puntuar, s.total - s.rated, s.total - s.rated) else null) {
                BarList((5 downTo 1).map { com.ferlagod.mislibros.data.stats.Count(pluralStringResource(R.plurals.estrellas, it, it), s.byRating[it - 1]) }) { i -> onFilter(here.copy(stars = 5 - i)) }
            }
            // Con un solo libro por autor no hay ranking que enseñar.
            s.topAuthors.filter { it.count > 1 }.takeIf { it.isNotEmpty() }?.let { Chart(stringResource(R.string.autores_mas_leidos)) { BarList(it, labelWidth = 140.dp) { i -> onFilter(here.copy(author = it[i].label)) } } }
            s.topSeries.filter { it.count > 1 }.takeIf { it.isNotEmpty() }?.let { Chart(stringResource(R.string.sagas)) {
                BarList(it, labelWidth = 140.dp) { i -> onFilter(here.copy(series = it[i].label)) }
                TextButton(onSeries) { Text(stringResource(R.string.ver_todas_las_sagas)) }
            } }
        }
    }
}

/** «Tu año en libros»: una imagen para compartir, hecha en el móvil. */
@Composable
private fun ShareYearButton(viewModel: LibraryViewModel, year: Int) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    FilledTonalButton({
        working = true
        scope.launch {
            try {
                YearCard.share(context, year, viewModel.books.value.orEmpty(), viewModel.covers)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { // sin espacio, o ninguna app que acepte imágenes
                Log.w("StatsScreen", "No se pudo compartir la imagen", e)
                viewModel.say(resources.getString(R.string.no_se_pudo_1_s, e.localizedMessage ?: e.javaClass.simpleName))
            } finally {
                working = false
            }
        }
    }, Modifier.fillMaxWidth().padding(top = 12.dp), enabled = !working) {
        Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); Text(stringResource(R.string.compartir_mi_1_d_en, year), Modifier.padding(start = 8.dp))
    }
}

/** Objetivo de lecturas del año elegido. */
@Composable
private fun GoalCard(viewModel: LibraryViewModel, year: Int, read: Int) {
    val goal = viewModel.goals.collectAsStateWithLifecycle().value[year] ?: 0
    var editing by rememberSaveable { mutableStateOf(false) }
    SectionCard(Modifier.padding(top = 12.dp)) {
        Column(Modifier.fillMaxWidth().clickable { editing = true }.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row {
                Text(stringResource(R.string.objetivo_de_1_d, year), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(if (goal == 0) stringResource(R.string.elegir) else stringResource(R.string.n_1_d_de_2_d, read, goal), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            if (goal > 0) LinearProgressIndicator({ (read.toFloat() / goal).coerceAtMost(1f) }, Modifier.fillMaxWidth(), gapSize = 0.dp, drawStopIndicator = {})
        }
    }
    if (editing) TextDialog(stringResource(R.string.libros_que_quieres_leer_este), if (goal == 0) "" else goal.toString(), { editing = false }, number = true, removeLabel = stringResource(R.string.quitar_objetivo), onRemove = if (goal > 0) { { viewModel.setGoal(year, 0) } } else null) { viewModel.setGoal(year, it.toIntOrNull() ?: 0) }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier) = Surface(modifier, RoundedCornerShape(16.dp), MaterialTheme.colorScheme.surface) {
    Column(Modifier.padding(14.dp)) {
        Text(value, style = MaterialTheme.typography.headlineMedium)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun Chart(title: String, note: String? = null, content: @Composable () -> Unit) = SectionCard(Modifier.padding(top = 12.dp)) {
    Column(Modifier.padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 12.dp))
        content()
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
    }
}
