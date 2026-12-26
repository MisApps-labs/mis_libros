// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.screen

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Author
import com.ferlagod.mislibros.data.local.model.BookFormat
import com.ferlagod.mislibros.data.local.model.ReadingProgress
import com.ferlagod.mislibros.data.local.model.Tags
import com.ferlagod.mislibros.ui.components.AppTopBar
import com.ferlagod.mislibros.ui.components.BarcodeScannerDialog
import com.ferlagod.mislibros.ui.components.BookCover
import com.ferlagod.mislibros.ui.components.ConfirmDialog
import com.ferlagod.mislibros.ui.components.DropdownField
import com.ferlagod.mislibros.ui.components.RatingInput
import com.ferlagod.mislibros.ui.viewmodel.LibraryViewModel
import com.ferlagod.mislibros.util.AuthorNames
import com.ferlagod.mislibros.util.IsbnUtils
import java.time.LocalDate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Guarda la ficha a medias si Android cierra la app: se usa el mismo JSON que en Nextcloud. */
private val BookSaver = Saver<BookEntity, String>(
    save = { com.ferlagod.mislibros.data.sync.RemoteCodec.encodeBook(it) },
    restore = { json ->
        val id = org.json.JSONObject(json).getString("id")
        (com.ferlagod.mislibros.data.sync.RemoteCodec.decodeBook(json, id) as? com.ferlagod.mislibros.data.sync.RemoteRecord.Live)?.entity
    }
)

/** Lo mismo cuando puede no haber libro: el de una hoja abierta, que no debe cerrarse al girar o plegar el móvil. */
internal val OptionalBookSaver = Saver<BookEntity?, String>(
    save = { book -> book?.let { with(BookSaver) { save(it) } } },
    restore = { BookSaver.restore(it) }
)

/**
 * Crear o editar un libro.
 *
 * @param initial el libro de partida: uno ya guardado, uno vacío o el que viene de la búsqueda.
 * @param isNew todavía no está guardado, aunque no se cambie nada.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(viewModel: LibraryViewModel, initial: BookEntity, isNew: Boolean, onClose: () -> Unit, onSaved: (BookEntity) -> Unit) {
    var book by rememberSaveable(stateSaver = BookSaver) { mutableStateOf(initial) }
    // Los autores se escriben en filas; la última vacía sirve para añadir otro.
    var authors by rememberSaveable(stateSaver = Saver<List<Author>, ArrayList<String>>({ l -> ArrayList(l.flatMap { listOf(it.name, it.role) }) }, { l -> l.chunked(2).map { Author(it[0], it[1]) } })) {
        mutableStateOf(initial.authors.ifEmpty { listOf(Author("")) })
    }
    var more by rememberSaveable { mutableStateOf(initial.isbn.isNotEmpty() || initial.synopsis.isNotEmpty()) }
    var askDiscard by remember { mutableStateOf(false) }
    var titleError by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var newGenre by rememberSaveable { mutableStateOf(false) }
    val genres by viewModel.genres.collectAsStateWithLifecycle()
    val usedTags by viewModel.tags.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var tagsText by rememberSaveable { mutableStateOf(initial.tags.joinToString(", ")) }
    // Lo escrito va aparte para poder dejar la casilla vacía mientras se teclea.
    fun percentOf(b: BookEntity) = b.progress?.let { ReadingProgress.percent(it).toString() }.orEmpty()
    var progressText by rememberSaveable { mutableStateOf(percentOf(initial)) }
    fun current() = book.copy(tags = Tags.parse(tagsText), authors = authors.map { Author(AuthorNames.clean(it.name), it.role.trim()) }.filter { it.name.isNotEmpty() })
    fun close() { if (current().copy(syncStatus = initial.syncStatus, remoteEtag = initial.remoteEtag) != initial || isNew && book.title.isNotBlank()) askDiscard = true else onClose() }
    fun save() {
        if (book.title.isBlank()) { titleError = true; return }
        val result = current()
        viewModel.save(if (result.isRead) result.copy(priority = 0) else result.copy(rating = null, readYear = null, readMonth = null, readDay = null))
        onSaved(result)
    }
    BackHandler { close() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { viewModel.addCover(uri)?.let { book = book.copy(coverId = it) } }
    }

    Scaffold(
        topBar = {
            AppTopBar(
                title = { Text(if (isNew) stringResource(R.string.nuevo_libro) else stringResource(R.string.editar_libro)) },
                navigationIcon = { IconButton({ close() }) { Icon(Icons.Rounded.Close, stringResource(R.string.cerrar)) } }
            )
        },
        // El botón va abajo, al alcance del pulgar, y sube con el teclado.
        bottomBar = { Surface { Button({ save() }, Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp).height(50.dp)) { Text(stringResource(R.string.guardar)) } } },
        contentWindowInsets = WindowInsets(0)
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                // Al volver a «Leyendo» se recupera el progreso que tenía: tocar sin querer no lo borra.
                SegmentedButton(book.isRead, { book = book.asRead(LocalDate.now()) }, SegmentedButtonDefaults.itemShape(0, 3)) { Text(stringResource(R.string.leido), maxLines = 1) }
                SegmentedButton(book.isReading || book.isAbandoned, { if (book.isRead || book.isWishlist) { book = book.copy(isRead = false, progress = initial.progress ?: 0.0); progressText = percentOf(book) } }, SegmentedButtonDefaults.itemShape(1, 3)) { Text(stringResource(R.string.leyendo), maxLines = 1) }
                SegmentedButton(book.isWishlist, { book = book.copy(isRead = false, isAbandoned = false, progress = null) }, SegmentedButtonDefaults.itemShape(2, 3)) { Text(stringResource(R.string.por_leer), maxLines = 1) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                BookCover(book, Modifier.size(72.dp, 108.dp))
                Column(Modifier.padding(start = 12.dp)) {
                    TextButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Icon(Icons.Rounded.Image, null, Modifier.size(18.dp)); Text(if (book.coverId == null) stringResource(R.string.elegir_portada) else stringResource(R.string.cambiar_portada), Modifier.padding(start = 8.dp))
                    }
                    if (book.coverId != null) TextButton({ book = book.copy(coverId = null) }) {
                        Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp)); Text(stringResource(R.string.quitar_portada), Modifier.padding(start = 8.dp))
                    }
                }
            }
            OutlinedTextField(
                book.title, { book = book.copy(title = it); titleError = false }, label = { Text(stringResource(R.string.titulo)) }, isError = titleError,
                supportingText = if (titleError) { { Text(stringResource(R.string.hace_falta_un_titulo)) } } else null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth()
            )
            authors.forEachIndexed { i, author ->
                fun set(a: Author) { authors = authors.mapIndexed { j, old -> if (i == j) a else old } }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(author.name, { set(author.copy(name = it)) }, label = { Text(stringResource(R.string.autor)) }, singleLine = true, modifier = Modifier.weight(1.6f),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next))
                    OutlinedTextField(author.role, { set(author.copy(role = it)) }, label = { Text(stringResource(R.string.papel)) }, placeholder = { Text(stringResource(R.string.guion)) }, singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next))
                    if (authors.size > 1) IconButton({ authors = authors.filterIndexed { j, _ -> j != i } }) { Icon(Icons.Rounded.Close, stringResource(R.string.quitar_autor)) }
                }
            }
            TextButton({ authors = authors + Author("") }) { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Text(stringResource(R.string.anadir_otro_autor), Modifier.padding(start = 8.dp)) }

            val create = stringResource(R.string.nuevo_genero)
            DropdownField(
                stringResource(R.string.genero), book.genre, listOf("" to "—") + (genres.map { it.name } + book.genre).filter { it.isNotEmpty() }.distinct().map { it to it } + (NEW_GENRE to create),
                { if (it == NEW_GENRE) newGenre = true else book = book.copy(genre = it) }
            )
            if (book.isRead) {
                MonthYearFields(book.readMonth, book.readYear, { book = book.withReadMonth(it) }, { book = book.withReadYear(it) })
                RatingInput(book.rating, { book = book.copy(rating = it) })
            } else {
                // Con 100 seguiría en «Leyendo» sin pedir fecha ni puntuación: para eso está «Leído».
                if (book.isReading || book.isAbandoned) Row(Modifier.fillMaxWidth().toggleable(book.isAbandoned, role = Role.Switch) { book = book.copy(isAbandoned = it) }, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.lo_he_dejado_a_medias), Modifier.weight(1f))
                    Switch(book.isAbandoned, null)
                }
                if (book.isReading || book.isAbandoned) OutlinedTextField(
                    progressText, { t -> progressText = t.filter { it.isDigit() }.take(2); book = book.copy(progress = progressText.toDoubleOrNull() ?: 0.0) }, label = { Text(stringResource(R.string.progreso)) },
                    supportingText = { Text(stringResource(R.string.de_0_a_99_si)) }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next)
                )
                else SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(stringResource(R.string.normal), stringResource(R.string.alta), stringResource(R.string.el_siguiente)).forEachIndexed { i, label ->
                        SegmentedButton(book.priority == i, { book = book.copy(priority = i) }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(label, maxLines = 1) }
                    }
                }
                OutlinedTextField(book.sourceUrl, { book = book.copy(sourceUrl = it) }, label = { Text(stringResource(R.string.enlace_resena_tienda_biblioteca)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next))
            }
            if (!book.isWishlist) StartedField(book.startedAt) { book = book.copy(startedAt = it) }
            OutlinedTextField(book.notes, { book = book.copy(notes = it) }, label = { Text(stringResource(R.string.notas)) }, minLines = 3, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))

            OutlinedTextField(tagsText, { tagsText = it }, label = { Text(stringResource(R.string.etiquetas)) }, placeholder = { Text(stringResource(R.string.separadas_por_comas)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next))
            val tagIdeas = Tags.missing(usedTags, tagsText)
            if (tagIdeas.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tagIdeas.forEach { t -> SuggestionChip({ tagsText = Tags.add(tagsText, t, usedTags) }, { Text(t) }) }
            }
            DropdownField(stringResource(R.string.formato), book.format, listOf("" to "—") + (BookFormat.entries.map { it.key } + book.format).filter { it.isNotEmpty() }.distinct().map { it to formatLabel(it) }, { book = book.copy(format = it) })
            SimpleField(stringResource(R.string.prestado_a), book.loanedTo) { book = book.copy(loanedTo = it) }

            TextButton({ more = !more }) {
                Icon(if (more) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null); Text(stringResource(R.string.mas_datos), Modifier.padding(start = 8.dp))
            }
            AnimatedVisibility(more) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val isbnWrong = book.isbn.isNotBlank() && !IsbnUtils.hasValidChecksum(book.isbn)
                    OutlinedTextField(book.isbn, { book = book.copy(isbn = it) }, label = { Text(stringResource(R.string.isbn)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        supportingText = if (isbnWrong) { { Text(stringResource(R.string.revisa_los_numeros_no_cuadra)) } } else null,
                        trailingIcon = { IconButton({ scanning = true }) { Icon(Icons.Rounded.QrCodeScanner, stringResource(R.string.escanear)) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SimpleField(stringResource(R.string.saga), book.series, Modifier.weight(2f)) { book = book.copy(series = it) }
                        SimpleField(stringResource(R.string.n), book.seriesNumber, Modifier.weight(1f)) { book = book.copy(seriesNumber = it) }
                    }
                    SimpleField(stringResource(R.string.editorial), book.publisher) { book = book.copy(publisher = it) }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NumberField(stringResource(R.string.ano_original), book.originalYear, Modifier.weight(1f)) { book = book.copy(originalYear = it) }
                        NumberField(stringResource(R.string.paginas), book.pages, Modifier.weight(1f)) { book = book.copy(pages = it) }
                    }
                    SimpleField(stringResource(R.string.idioma), book.language) { book = book.copy(language = it) }
                    OutlinedTextField(book.synopsis, { book = book.copy(synopsis = it) }, label = { Text(stringResource(R.string.sinopsis)) }, minLines = 3, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
    if (askDiscard) ConfirmDialog(stringResource(R.string.salir_sin_guardar), stringResource(R.string.se_perderan_los_cambios_de), stringResource(R.string.salir), onClose) { askDiscard = false }
    if (scanning) BarcodeScannerDialog({ scanning = false }) { scanning = false; book = book.copy(isbn = it) }
    if (newGenre) TextDialog(stringResource(R.string.nuevo_genero_2), "", { newGenre = false }) { name ->
        // Si ya existe con otra forma de escribirlo («terror»), se usa el que hay.
        val id = com.ferlagod.mislibros.data.local.model.Genres.idFor(name)
        book = book.copy(genre = genres.firstOrNull { it.id == id }?.name ?: name)
    }
}

private const val NEW_GENRE = "\u0000nuevo"

@Composable
private fun SimpleField(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, modifier = modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next))

@Composable
private fun NumberField(label: String, value: Int?, modifier: Modifier = Modifier, onChange: (Int?) -> Unit) =
    OutlinedTextField(value?.toString().orEmpty(), { t -> onChange(t.filter { it.isDigit() }.take(5).toIntOrNull()) }, label = { Text(label) }, singleLine = true, modifier = modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next))

/** Pide un texto corto. Con [onRemove] sale también un botón para quitar lo que haya. */
@Composable
internal fun TextDialog(title: String, initial: String, onDismiss: () -> Unit, number: Boolean = false, suggestions: List<String> = emptyList(), removeLabel: String = "", onRemove: (() -> Unit)? = null, onAccept: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = { Column { OutlinedTextField(text, { t -> text = if (number) t.filter { it.isDigit() }.take(4) else t }, singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(focus),
            keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            if (suggestions.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestions.forEach { s -> SuggestionChip({ text = s }, { Text(s) }) }
            }
        } },
        confirmButton = { TextButton({ onDismiss(); onAccept(text.trim()) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.aceptar)) } },
        dismissButton = {
            if (onRemove != null) TextButton({ onDismiss(); onRemove() }) { Text(removeLabel, color = MaterialTheme.colorScheme.error) }
            TextButton(onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
