// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Tags
import com.ferlagod.mislibros.ui.components.AppTopBar
import com.ferlagod.mislibros.ui.components.Selection
import com.ferlagod.mislibros.ui.viewmodel.LibraryViewModel
import kotlinx.coroutines.flow.map

/** Barra que sustituye al título mientras hay libros marcados. Solo cuenta los que se ven. */
@Composable
internal fun SelectionBar(viewModel: LibraryViewModel, selection: Selection, visible: List<BookEntity>, withPriority: Boolean) {
    val books = visible.filter { it.id in selection.ids }
    val ids = books.map { it.id }
    var choosing by rememberSaveable { mutableStateOf("") }
    val genres by viewModel.genres.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    BackHandler { selection.clear() }
    // Al cambiar el filtro puede que no quede ninguno a la vista: no hay nada que hacer con ellos.
    LaunchedEffect(books.isEmpty()) { if (books.isEmpty()) selection.clear() }

    fun apply(change: (BookEntity) -> BookEntity) { viewModel.updateBooks(ids, change); choosing = ""; selection.clear() }

    AppTopBar(
        title = { Text(books.size.toString()) },
        navigationIcon = { IconButton(selection::clear) { Icon(Icons.Rounded.Close, stringResource(R.string.quitar_la_seleccion)) } },
        actions = {
            IconButton({ selection.select(visible.map { it.id }) }) { Icon(Icons.Rounded.SelectAll, stringResource(R.string.seleccionar_todos)) }
            IconButton({ choosing = "genre" }) { Icon(Icons.Rounded.Category, stringResource(R.string.cambiar_el_genero)) }
            if (withPriority) IconButton({ choosing = "priority" }) { Icon(Icons.Rounded.Flag, stringResource(R.string.cambiar_la_prioridad)) }
            IconButton({ choosing = "tag" }) { Icon(Icons.AutoMirrored.Rounded.Label, stringResource(R.string.anadir_una_etiqueta)) }
            IconButton({ viewModel.moveToTrash(books); selection.clear() }) { Icon(Icons.Rounded.Delete, stringResource(R.string.mover_a_la_papelera)) }
        }
    )
    when (choosing) {
        "genre" -> ChoiceDialog(stringResource(R.string.cambiar_el_genero), listOf("" to "—") + genres.map { it.name to it.name }, { choosing = "" }) { g -> apply { it.copy(genre = g) } }
        "priority" -> ChoiceDialog(stringResource(R.string.cambiar_la_prioridad), listOf(0 to stringResource(R.string.normal), 1 to stringResource(R.string.alta), 2 to stringResource(R.string.el_siguiente)), { choosing = "" }) { p -> apply { it.copy(priority = p) } }
        "tag" -> TextDialog(stringResource(R.string.anadir_una_etiqueta), "", { choosing = "" }, suggestions = tags) { t -> apply { it.copy(tags = it.tags + Tags.parse(t)) } }
    }
}

/** Lista corta en la que tocar una opción ya la elige. */
@Composable
internal fun <T> ChoiceDialog(title: String, options: List<Pair<T, String>>, onDismiss: () -> Unit, onChoose: (T) -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, title = { Text(title) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            options.forEach { (value, label) -> Text(label, Modifier.fillMaxWidth().clickable { onChoose(value) }.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge) }
        }
    },
    confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } }
)
