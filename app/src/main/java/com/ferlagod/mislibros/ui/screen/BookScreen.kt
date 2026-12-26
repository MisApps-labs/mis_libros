// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.screen

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.export.BookLists
import com.ferlagod.mislibros.data.library.BookFilter
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.ReadingProgress
import com.ferlagod.mislibros.data.local.model.names
import com.ferlagod.mislibros.ui.components.AppTopBar
import com.ferlagod.mislibros.ui.components.BackButton
import com.ferlagod.mislibros.ui.components.BookCover
import com.ferlagod.mislibros.ui.components.HintCard
import com.ferlagod.mislibros.ui.components.LoanBadge
import com.ferlagod.mislibros.ui.components.LocalCovers
import com.ferlagod.mislibros.ui.components.RatingStars
import com.ferlagod.mislibros.ui.components.ReadingBar
import com.ferlagod.mislibros.ui.components.SectionCard
import com.ferlagod.mislibros.ui.components.SectionTitle
import com.ferlagod.mislibros.ui.components.ZoomableImageDialog
import com.ferlagod.mislibros.ui.viewmodel.LibraryViewModel
import com.ferlagod.mislibros.util.WebLinks
import kotlinx.coroutines.flow.first

/** Ficha de un libro. Tocar un autor, el género, la saga o una etiqueta lleva a sus libros leídos. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BookScreen(viewModel: LibraryViewModel, bookId: String, startUpdating: Boolean, onBack: () -> Unit, onEdit: (String) -> Unit, onComplete: (BookEntity) -> Unit, onReread: (BookEntity) -> Unit, onFilter: (BookFilter) -> Unit) {
    val books by viewModel.books.collectAsStateWithLifecycle()
    val all = books ?: return
    val book = all.firstOrNull { it.id == bookId }
    if (book == null) { // Borrado desde otro dispositivo mientras se miraba.
        LaunchedEffect(Unit) { onBack() }
        return
    }
    var menu by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }
    var updating by rememberSaveable { mutableStateOf(startUpdating) }
    var quoting by rememberSaveable { mutableStateOf(false) }
    var editingQuote by rememberSaveable { mutableStateOf<String?>(null) } // id de la cita
    var lending by rememberSaveable { mutableStateOf(false) }
    var finishing by rememberSaveable(stateSaver = OptionalBookSaver) { mutableStateOf<BookEntity?>(null) }
    val context = LocalContext.current
    val covers = LocalCovers.current
    val uri = LocalUriHandler.current
    val seeBooks = stringResource(R.string.ver_sus_libros)

    Scaffold(
        topBar = {
            AppTopBar(title = {}, navigationIcon = { BackButton(onBack) }, actions = {
                IconButton({ onEdit(book.id) }) { Icon(Icons.Rounded.Edit, stringResource(R.string.editar)) }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.mas_opciones)) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(stringResource(R.string.completar_datos_en_internet)) }, { menu = false; onComplete(book) }, leadingIcon = { Icon(Icons.Rounded.TravelExplore, null) })
                        val shared = shareText(book)
                        DropdownMenuItem({ Text(stringResource(R.string.compartir)) }, {
                            menu = false
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shared), null))
                        }, leadingIcon = { Icon(Icons.Rounded.Share, null) })
                        if (book.loanedTo.isEmpty()) DropdownMenuItem({ Text(stringResource(R.string.lo_he_prestado)) }, { menu = false; lending = true }, leadingIcon = { Icon(Icons.Rounded.Person, null) })
                        else DropdownMenuItem({ Text(stringResource(R.string.me_lo_han_devuelto)) }, { menu = false; viewModel.updateBooks(listOf(book.id)) { it.copy(loanedTo = "") } }, leadingIcon = { Icon(Icons.Rounded.PersonRemove, null) })
                        if (book.isReading) DropdownMenuItem({ Text(stringResource(R.string.dejarlo_a_medias)) }, { menu = false; viewModel.abandon(book) }, leadingIcon = { Icon(Icons.Rounded.PauseCircle, null) })
                        if (book.isReading || book.isAbandoned) DropdownMenuItem({ Text(stringResource(R.string.devolver_a_por_leer)) }, { menu = false; viewModel.save(book.copy(progress = null, isAbandoned = false)) }, leadingIcon = { Icon(Icons.Rounded.Bookmark, null) })
                        if (book.isRead) DropdownMenuItem({ Text(stringResource(R.string.apuntar_otra_lectura)) }, { menu = false; onReread(book) }, leadingIcon = { Icon(Icons.Rounded.Restore, null) })
                        DropdownMenuItem({ Text(stringResource(R.string.mover_a_la_papelera)) }, { menu = false; onBack(); viewModel.moveToTrash(listOf(book)) }, leadingIcon = { Icon(Icons.Rounded.Delete, null) })
                    }
                }
            })
        },
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (!book.isRead) Surface {
                Row(Modifier.fillMaxWidth().padding(16.dp).navigationBarsPadding(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton({ finishing = book }, Modifier.weight(1f).heightIn(min = 50.dp)) { Text(stringResource(R.string.ya_lo_he_leido)) }
                    Button({ if (book.isReading) updating = true else viewModel.startReading(book) }, Modifier.weight(1f).heightIn(min = 50.dp)) {
                        Text(if (book.isReading) stringResource(R.string.apuntar_avance) else if (book.isAbandoned) stringResource(R.string.retomarlo) else stringResource(R.string.empezar_a_leer))
                    }
                }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp).navigationBarsPadding()) {
            Row {
                BookCover(book, Modifier.size(124.dp, 186.dp).then(if (book.coverId != null) Modifier.clickable(onClickLabel = stringResource(R.string.ampliar_la_portada)) { zoom = true } else Modifier))
                Column(Modifier.padding(start = 16.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SelectionContainer { Text(book.title, style = MaterialTheme.typography.titleLarge) }
                    book.authors.forEach { a ->
                        Text(if (a.role.isBlank()) a.name else "${a.name} · ${a.role}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable(onClickLabel = seeBooks) { onFilter(BookFilter(author = a.name)) }.padding(vertical = 4.dp))
                    }
                    if (book.isRead) {
                        if (book.rating != null) RatingStars(book.rating, starSize = 24.dp) else Text(stringResource(R.string.sin_puntuar), style = MaterialTheme.typography.bodyMedium)
                        val date = listOf(BookLists.dateText(book), book.readYear?.toString().orEmpty()).filter { it.isNotEmpty() }.joinToString(" ")
                        Text(if (date.isEmpty()) stringResource(R.string.sin_fecha_de_lectura) else stringResource(R.string.leido_2, date), style = MaterialTheme.typography.bodyMedium)
                    } else if (book.isReading) {
                        Text(listOf(stringResource(R.string.leyendo_1_d, ReadingProgress.percent(book.progress)), pageLabel(book)).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        ReadingBar(book)
                    } else if (book.isAbandoned) {
                        Text(if (book.progress == null) stringResource(R.string.abandonado) else stringResource(R.string.abandonado_al_1_d, ReadingProgress.percent(book.progress)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else priorityLabel(book.priority).takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
                    paceLabel(book).takeIf { it.isNotEmpty() }?.let { Text(if (book.isReading) stringResource(R.string.llevas_1_s, it) else stringResource(R.string.en_1_s, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (book.loanedTo.isNotEmpty()) LoanBadge(book.loanedTo)
                    if (book.genre.isNotEmpty()) Surface({ onFilter(BookFilter(genre = book.genre)) }, shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(book.genre, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                    }
                }
            }
            if (book.tags.isNotEmpty()) FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                // Sin hueco entre filas: al poderse tocar, cada una ya mide lo que un dedo.
                book.tags.forEach { Surface({ onFilter(BookFilter(tag = it)) }, shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceVariant) { Text(it, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) } }
            }
            if (book.conflictNote.isNotEmpty()) HintCard(
                stringResource(R.string.este_libro_se_cambio_en, book.conflictNote),
                Modifier.padding(top = 16.dp), icon = Icons.Rounded.SyncProblem, color = MaterialTheme.colorScheme.error,
                actionLabel = stringResource(R.string.entendido_descartar), onAction = { viewModel.save(book.copy(conflictNote = "")) }
            )
            if (book.notes.isNotBlank()) {
                SectionTitle(stringResource(R.string.notas))
                SectionCard { LinkedText(book.notes, Modifier.padding(16.dp)) }
            }
            QuotesSection(book.quotes, { quoting = true }, { editingQuote = it.id }) { viewModel.removeQuote(book.id, it.id) }
            if (book.sourceUrl.isNotBlank()) {
                val link = WebLinks.first(book.sourceUrl)
                if (link != null) OutlinedButton({ runCatching { uri.openUri(link) } }, Modifier.padding(top = 12.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                    Text(link.substringAfter("://").removePrefix("www.").substringBefore('/'), Modifier.padding(start = 8.dp))
                } else Text(book.sourceUrl, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium)
            }
            if (book.synopsis.isNotBlank()) {
                var expanded by rememberSaveable { mutableStateOf(false) }
                var overflows by remember { mutableStateOf(false) }
                SectionTitle(stringResource(R.string.sinopsis))
                SectionCard {
                    Column(Modifier.clickable(enabled = overflows || expanded) { expanded = !expanded }.padding(16.dp)) {
                        Text(book.synopsis, style = MaterialTheme.typography.bodyMedium, maxLines = if (expanded) Int.MAX_VALUE else 6, overflow = TextOverflow.Ellipsis,
                            // Desplegada nunca se corta, así que solo se mira plegada.
                            onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow })
                        if (overflows || expanded) Text(if (expanded) stringResource(R.string.ver_menos) else stringResource(R.string.ver_mas), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            val seriesLabel = stringResource(R.string.saga)
            val facts = listOf(
                // Un número sin saga no dice nada, y no habría adónde ir al tocarlo.
                seriesLabel to if (book.series.isBlank()) "" else listOf(book.series, book.seriesNumber).filter { it.isNotBlank() }.joinToString(" #"),
                stringResource(R.string.editorial) to book.publisher,
                stringResource(R.string.formato) to if (book.format.isEmpty()) "" else formatLabel(book.format),
                stringResource(R.string.empezado) to book.startedAt?.let { dayLabel(it) }.orEmpty(),
                stringResource(R.string.publicado_por_primera_vez) to book.originalYear?.toString().orEmpty(),
                stringResource(R.string.paginas) to book.pages?.toString().orEmpty(),
                stringResource(R.string.idioma) to book.language,
                stringResource(R.string.isbn) to book.isbn,
                stringResource(R.string.importado_de) to book.importedFrom
            ).filter { it.second.isNotBlank() }
            if (facts.isNotEmpty()) {
                SectionTitle(stringResource(R.string.datos))
                SectionCard { SelectionContainer { Column(Modifier.padding(vertical = 6.dp)) {
                    facts.forEach { (label, value) ->
                        val isSeries = label == seriesLabel
                        Row((if (isSeries) Modifier.clickable(onClickLabel = seeBooks) { onFilter(BookFilter(series = book.series)) } else Modifier).padding(horizontal = 16.dp, vertical = 6.dp)) {
                            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.4f))
                            Text(value, style = MaterialTheme.typography.bodyMedium, color = if (isSeries) MaterialTheme.colorScheme.primary else Color.Unspecified, modifier = Modifier.weight(0.6f))
                        }
                    }
                } } }
            }
            if (book.coverId == null || book.synopsis.isBlank() || book.pages == null) FilledTonalButton({ onComplete(book) }, Modifier.fillMaxWidth().padding(top = 20.dp)) {
                Icon(Icons.Rounded.TravelExplore, null, Modifier.size(18.dp)); Text(stringResource(R.string.completar_datos_en_internet), Modifier.padding(start = 8.dp))
            }
        }
    }
    if (zoom && book.coverId != null) ZoomableImageDialog(covers.file(book.coverId)) { zoom = false }
    if (quoting) QuoteDialog(ReadingProgress.page(book.progress, book.pages), onDismiss = { quoting = false }) { quoting = false; viewModel.saveQuote(book.id, it) }
    book.quotes.firstOrNull { it.id == editingQuote }?.let { q -> QuoteDialog(null, q, { editingQuote = null }) { editingQuote = null; viewModel.saveQuote(book.id, it) } }
    if (lending) TextDialog(stringResource(R.string.a_quien_se_lo_has), "", { lending = false }) { name -> viewModel.updateBooks(listOf(book.id)) { it.copy(loanedTo = name) } }
    if (updating && book.isReading) ProgressSheet(book, { updating = false }, { viewModel.save(it); updating = false }, { viewModel.saveQuote(book.id, it) }) { updating = false; finishing = it }
    finishing?.let { b -> MarkReadSheet(b, { finishing = null }) { viewModel.save(it); finishing = null; viewModel.notify(it.title) } }
}

/** Lo justo para recomendar un libro. Tus notas no se incluyen: pueden ser privadas. */
private fun shareText(b: BookEntity): String = listOf(
    listOf(b.title, b.authors.names()).filter { it.isNotEmpty() }.joinToString(" — "),
    b.rating?.let { "★ ${BookLists.ratingText(it)}/5" }.orEmpty(), b.sourceUrl
).filter { it.isNotBlank() }.joinToString("\n")

/** Texto en el que las direcciones web se pueden tocar. */
@Composable
private fun LinkedText(text: String, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val annotated = remember(text, color) {
        androidx.compose.ui.text.buildAnnotatedString {
            append(text)
            WebLinks.find(text).forEach { link ->
                addLink(
                    androidx.compose.ui.text.LinkAnnotation.Url(link.url, androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(color = color, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))),
                    link.range.first, link.range.last + 1
                )
            }
        }
    }
    SelectionContainer(modifier) { Text(annotated, style = MaterialTheme.typography.bodyMedium) }
}
