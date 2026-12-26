// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.BookFormat
import com.ferlagod.mislibros.data.local.model.Quote
import com.ferlagod.mislibros.data.local.model.ReadingPace
import com.ferlagod.mislibros.data.local.model.inOrder
import com.ferlagod.mislibros.ui.components.ConfirmDialog
import com.ferlagod.mislibros.ui.components.SectionCard
import com.ferlagod.mislibros.ui.components.SectionTitle
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date

/**
 * Escribir una cita o un apunte, o corregir [quote]. [page] es la página por la que se va: suele
 * ser la de una cita nueva.
 */
@Composable
internal fun QuoteDialog(page: Int?, quote: Quote? = null, onDismiss: () -> Unit, onSave: (Quote) -> Unit) {
    var text by rememberSaveable { mutableStateOf(quote?.text.orEmpty()) }
    var pageText by rememberSaveable { mutableStateOf((if (quote != null) quote.page else page)?.takeIf { it > 0 }?.toString().orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(stringResource(if (quote == null) R.string.nueva_cita_o_apunte else R.string.editar_cita_o_apunte)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.texto)) }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                OutlinedTextField(pageText, { t -> pageText = t.filter { it.isDigit() }.take(5) }, label = { Text(stringResource(R.string.pagina_opcional)) }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
        },
        confirmButton = { TextButton({
            val typed = Quote(text.trim(), pageText.toIntOrNull()?.takeIf { it > 0 })
            // El id y la fecha son los de siempre: con otro id, al sincronizar saldrían las dos.
            onSave(if (quote == null) typed else quote.copy(text = typed.text, page = typed.page))
        }, enabled = text.isNotBlank()) { Text(stringResource(R.string.guardar)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/** Citas de un libro, en la ficha. Tocar una la abre para corregirla. */
@Composable
internal fun QuotesSection(quotes: List<Quote>, onAdd: () -> Unit, onEdit: (Quote) -> Unit, onDelete: (Quote) -> Unit) {
    var deleting by remember { mutableStateOf<Quote?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(stringResource(R.string.citas_y_apuntes), Modifier.weight(1f))
        TextButton(onAdd, Modifier.padding(top = 12.dp)) { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Text(stringResource(R.string.anadir), Modifier.padding(start = 6.dp)) }
    }
    if (quotes.isNotEmpty()) SectionCard {
        quotes.inOrder().forEachIndexed { i, q ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            Row(Modifier.clickable(onClickLabel = stringResource(R.string.editar)) { onEdit(q) }.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
                Column(Modifier.weight(1f)) {
                    SelectionContainer { Text(q.text, style = MaterialTheme.typography.bodyMedium) }
                    val day = if (q.createdAt > 0) DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(q.createdAt)) else ""
                    val where = q.page?.let { stringResource(R.string.pag_1_d, it) }.orEmpty()
                    Text(listOf(where, day).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                }
                IconButton({ deleting = q }) { Icon(Icons.Rounded.Close, stringResource(R.string.borrar_la_cita), Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
    deleting?.let { q -> ConfirmDialog(stringResource(R.string.borrar_la_cita_2), q.text.take(200), stringResource(R.string.borrar_3), { onDelete(q) }) { deleting = null } }
}

@Composable
internal fun formatLabel(key: String): String = when (BookFormat.fromKey(key)) {
    BookFormat.PAPER -> stringResource(R.string.papel)
    BookFormat.EBOOK -> stringResource(R.string.libro_electronico)
    BookFormat.AUDIO -> stringResource(R.string.audiolibro)
    BookFormat.COMIC -> stringResource(R.string.comic_o_manga)
    BookFormat.LIBRARY -> stringResource(R.string.de_la_biblioteca)
    null -> key // escrito a mano en el JSON: se enseña tal cual
}

/** «12 días · unas 25 páginas al día», o vacío si no hay datos para saberlo. */
@Composable
internal fun paceLabel(book: BookEntity): String {
    val pace = ReadingPace.of(book) ?: return ""
    return listOfNotNull(pluralStringResource(R.plurals.dias, pace.days, pace.days), pace.pagesPerDay?.let { pluralStringResource(R.plurals.unas_paginas_al_dia, it, it) }).joinToString(" · ")
}

@Composable
internal fun dayLabel(millis: Long): String = DateFormat.getDateInstance(DateFormat.LONG).format(Date(millis))

/** Fecha en que se empezó. El calendario de Material trabaja en UTC; aquí se guarda la del móvil. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StartedField(value: Long?, onChange: (Long?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton({ open = true }) { Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp)); Text(if (value == null) stringResource(R.string.indicar_cuando_lo_empece) else stringResource(R.string.empezado_el_1_s, dayLabel(value)), Modifier.padding(start = 8.dp)) }
        if (value != null) IconButton({ onChange(null) }) { Icon(Icons.Rounded.Close, stringResource(R.string.quitar_la_fecha), Modifier.size(18.dp)) }
    }
    if (!open) return
    val zone = ZoneId.systemDefault()
    val state = rememberDatePickerState(initialSelectedDateMillis = (value?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        { open = false },
        confirmButton = { TextButton({ open = false; onChange(state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli() }) }) { Text(stringResource(R.string.aceptar)) } },
        dismissButton = { TextButton({ open = false }) { Text(stringResource(R.string.cancel)) } }
    ) { DatePicker(state) }
}
