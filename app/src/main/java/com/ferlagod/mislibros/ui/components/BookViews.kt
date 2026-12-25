// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.cover.CoverStore
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.names
import kotlin.math.absoluteValue

/** Da acceso a las portadas del móvil desde cualquier pantalla, sin ir pasándolo de una en una. */
val LocalCovers = staticCompositionLocalOf<CoverStore> { error("Falta LocalCovers") }

@Composable
fun ProvideCovers(store: CoverStore, content: @Composable () -> Unit) = CompositionLocalProvider(LocalCovers provides store, content = content)

private val PLACEHOLDERS = listOf(
    Color(0xFF8C4460), Color(0xFF4A6278), Color(0xFF5E6B3A), Color(0xFF8A5A2B), Color(0xFF5B4A7A), Color(0xFF2F6B66)
)

/**
 * Portada de un libro. Si no hay imagen (o no se puede cargar) se dibuja una tapa lisa con el
 * título; el color sale del propio título para que cada libro tenga siempre el mismo.
 */
@Composable
fun BookCover(model: Any?, title: String, modifier: Modifier = Modifier) {
    var failed by remember(model) { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(PLACEHOLDERS[title.hashCode().absoluteValue % PLACEHOLDERS.size]), contentAlignment = Alignment.Center) {
        if (model == null || failed) {
            // Letra pequeña en las listas y algo mayor en la ficha.
            BoxWithConstraints(Modifier.padding(4.dp)) {
                // En dp y no en sp: es un dibujo de tamaño fijo y con la letra grande no cabría. Si hay una
                // palabra larga se encoge, para que no se parta (una letra ocupa unos 0,62 de su altura).
                val longest = title.split(' ').maxOf { it.length }.coerceAtLeast(1)
                val fitted = minOf(if (maxWidth > 80.dp) 15.dp else 8.dp, maxWidth / (longest * 0.62f))
                val size = with(LocalDensity.current) { fitted.toSp() }
                Text(title, style = MaterialTheme.typography.labelSmall.copy(fontSize = size, lineHeight = size * 1.2f, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold), color = Color.White, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
            }
        } else {
            AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop, onError = { failed = true }, modifier = Modifier.matchParentSize())
        }
    }
}

@Composable
fun BookCover(book: BookEntity, modifier: Modifier = Modifier) {
    val covers = LocalCovers.current
    BookCover(book.coverId?.let { covers.file(it) }, book.title, modifier)
}

@Composable
fun ReadingBar(book: BookEntity, modifier: Modifier = Modifier) =
    LinearProgressIndicator({ ((book.progress ?: 0.0) / 100).toFloat() }, modifier.fillMaxWidth(), gapSize = 0.dp, drawStopIndicator = {})

/**
 * Una fila de la lista: portada, título, autores y puntuación.
 *
 * Con [selection], una pulsación larga empieza a seleccionar y a partir de ahí tocar marca y
 * desmarca. Los botones de [trailing] se esconden mientras tanto, para no pulsarlos sin querer.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookRow(book: BookEntity, onClick: () -> Unit, modifier: Modifier = Modifier, detail: String = "", selection: Selection? = null, trailing: @Composable () -> Unit = {}) {
    val selecting = selection?.isActive == true
    val marked = selection != null && book.id in selection.ids
    val haptics = LocalHapticFeedback.current
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (marked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
            .combinedClickable(
                onLongClickLabel = if (selection == null) null else stringResource(R.string.seleccionar),
                onLongClick = selection?.let { { haptics.performHapticFeedback(HapticFeedbackType.LongPress); it.toggle(book.id) } },
                onClick = { if (selecting) selection.toggle(book.id) else onClick() }
            )
            .semantics { if (selecting) selected = marked }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.Center) {
            BookCover(book, Modifier.size(width = 52.dp, height = 78.dp))
            if (marked) Icon(Icons.Rounded.CheckCircle, null, Modifier.size(32.dp).background(MaterialTheme.colorScheme.surface, CircleShape), MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(book.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (book.authors.isNotEmpty()) {
                Text(book.authors.names(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (detail.isNotEmpty()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (book.loanedTo.isNotEmpty()) LoanBadge(book.loanedTo)
            if (book.isReading) {
                Spacer(Modifier.height(4.dp))
                ReadingBar(book)
            }
            if (book.isRead && book.rating != null) {
                Spacer(Modifier.height(1.dp))
                RatingStars(book.rating)
            }
        }
        if (book.conflictNote.isNotEmpty()) {
            Icon(Icons.Rounded.SyncProblem, contentDescription = stringResource(R.string.cambios_por_revisar), tint = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 8.dp).size(20.dp))
        }
        if (!selecting) trailing()
    }
}

/** «Prestado a Ana». Con icono y texto: que un libro no está en casa no puede depender de un color. */
@Composable
fun LoanBadge(to: String, modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Rounded.PersonOutline, null, Modifier.size(14.dp), MaterialTheme.colorScheme.tertiary)
    Text(stringResource(R.string.prestado_a_1_s, to), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp))
}
