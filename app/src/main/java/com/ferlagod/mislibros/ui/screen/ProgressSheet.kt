// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.screen

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Quote
import com.ferlagod.mislibros.data.local.model.ReadingProgress
import com.ferlagod.mislibros.ui.components.BookCover
import kotlinx.coroutines.delay

/**
 * Apuntar por dónde vas. Vale el porcentaje (libro electrónico) o la página (papel): al cambiar
 * uno se calcula el otro.
 *
 * @param onFinish se ha llegado al final: toca preguntar cuándo se terminó y qué tal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressSheet(book: BookEntity, onDismiss: () -> Unit, onSave: (BookEntity) -> Unit, onQuote: (Quote) -> Unit, onFinish: (BookEntity) -> Unit) {
    var quoting by rememberSaveable { mutableStateOf(false) }
    var progress by rememberSaveable { mutableDoubleStateOf(book.progress ?: 0.0) }
    var pages by rememberSaveable { mutableStateOf(book.pages) }
    // Lo escrito se guarda aparte para poder dejar una casilla vacía mientras se teclea.
    var percentText by rememberSaveable { mutableStateOf(ReadingProgress.percent(progress).toString()) }
    var pageText by rememberSaveable { mutableStateOf(ReadingProgress.page(progress, pages)?.toString().orEmpty()) }
    fun showPage() { pageText = ReadingProgress.page(progress, pages)?.toString().orEmpty() }
    fun setPercent(p: Int) { progress = p.toDouble(); showPage() }
    val result = { book.copy(isRead = false, progress = progress, pages = pages) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BookCover(book, Modifier.size(44.dp, 66.dp))
                Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp).weight(1f))
                Text("${ReadingProgress.percent(progress)} %", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            }
            val sliderLabel = stringResource(R.string.progreso_de_lectura)
            Slider(progress.toFloat(), { v -> setPercent(Math.round(v)); percentText = Math.round(v).toString() }, valueRange = 0f..100f, modifier = Modifier.semantics { contentDescription = sliderLabel })
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Digits("%", percentText, Modifier.weight(1f)) { t -> percentText = t; t.toIntOrNull()?.let { setPercent(it.coerceIn(0, 100)) } }
                Digits(stringResource(R.string.pagina), pageText, Modifier.weight(1f), enabled = pages != null) { t ->
                    pageText = t
                    ReadingProgress.fromPage(t.toIntOrNull(), pages)?.let { progress = it; percentText = ReadingProgress.percent(it).toString() }
                }
                Digits(stringResource(R.string.de), pages?.toString().orEmpty(), Modifier.weight(1f)) { t ->
                    pages = t.toIntOrNull()?.takeIf { it > 0 }
                    showPage()
                }
            }
            Button({ if (progress >= 100.0) onFinish(result()) else onSave(result()) }, Modifier.fillMaxWidth().height(50.dp)) { Text(stringResource(R.string.guardar)) }
            OutlinedButton({ onFinish(result()) }, Modifier.fillMaxWidth().height(50.dp)) { Text(stringResource(R.string.lo_he_terminado)) }
            TextButton({ quoting = true }, Modifier.align(Alignment.CenterHorizontally)) { Icon(Icons.Rounded.FormatQuote, null, Modifier.size(18.dp)); Text(stringResource(R.string.guardar_una_cita_o_un), Modifier.padding(start = 6.dp)) }
        }
    }
    if (quoting) QuoteDialog(ReadingProgress.page(progress, pages), onDismiss = { quoting = false }) { quoting = false; onQuote(it) }
}

/** Casilla de números. Al tocarla se selecciona todo: lo normal es escribir uno nuevo encima. */
@Composable
private fun Digits(label: String, value: String, modifier: Modifier, enabled: Boolean = true, onChange: (String) -> Unit) {
    var field by remember { mutableStateOf(TextFieldValue(value)) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (!focused) return@LaunchedEffect
        delay(50) // el propio toque coloca el cursor justo después de enfocar
        field = field.copy(selection = TextRange(0, field.text.length))
    }
    OutlinedTextField(
        field, { new ->
            val digits = new.text.filter { it.isDigit() }.take(5)
            field = if (digits == new.text) new else TextFieldValue(digits, TextRange(digits.length))
            if (digits != value) onChange(digits)
        },
        modifier, enabled = enabled, singleLine = true, label = { Text(label, maxLines = 1) }, interactionSource = interaction,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
    )
}

/** «pág. 210 de 304», o vacío si no se sabe cuántas páginas tiene. */
@Composable
internal fun pageLabel(book: BookEntity): String =
    ReadingProgress.page(book.progress, book.pages)?.let { stringResource(R.string.pag_1_d_de_2, it, book.pages ?: 0) }.orEmpty()
