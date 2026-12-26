// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.metadata

import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Author
import com.ferlagod.mislibros.util.BookMatcher

/** Catálogos en los que se busca. El orden es el de preferencia al mezclar datos. */
enum class SourceId(val label: String) { BOOKWYRM("BookWyrm"), OPEN_LIBRARY("Open Library"), INVENTAIRE("Inventaire"), GOOGLE_BOOKS("Google Books"), APPLE_BOOKS("Apple Books") }

/** Dónde está un resultado, para poder pedir después su ficha completa. */
data class SourceRef(val source: SourceId, val key: String)

/**
 * Un libro encontrado en internet. Puede juntar lo que dicen varios catálogos ([refs]).
 * Todos los campos menos el título pueden venir vacíos.
 */
data class BookCandidate(
    val refs: List<SourceRef>,
    val title: String,
    val authors: List<String> = emptyList(),
    /** Descripción corta cuando no se sabe el autor («novela de…»). */
    val hint: String = "",
    /** Año de esta edición. Solo para enseñarlo: no se guarda. */
    val editionYear: Int? = null,
    val originalYear: Int? = null,
    val isbn: String = "",
    val publisher: String = "",
    val pages: Int? = null,
    val language: String = "",
    val series: String = "",
    val seriesNumber: String = "",
    val synopsis: String = "",
    /** Puede haber varias: si la primera no se puede descargar, se prueba la siguiente. */
    val coverUrls: List<String> = emptyList()
) {
    /** Rellena los huecos de este resultado con lo que sabe [other]. */
    fun mergedWith(other: BookCandidate) = copy(
        refs = (refs + other.refs).distinct(),
        authors = authors.ifEmpty { other.authors },
        hint = hint.ifEmpty { other.hint },
        editionYear = editionYear ?: other.editionYear,
        originalYear = originalYear ?: other.originalYear,
        isbn = isbn.ifEmpty { other.isbn },
        publisher = publisher.ifEmpty { other.publisher },
        pages = pages ?: other.pages,
        language = language.ifEmpty { other.language },
        // La saga y su número van juntos: el número de un catálogo no vale para la saga de otro.
        series = series.ifEmpty { other.series },
        seriesNumber = if (series.isEmpty() || (seriesNumber.isEmpty() && BookMatcher.titleKey(series) == BookMatcher.titleKey(other.series))) other.seriesNumber else seriesNumber,
        synopsis = synopsis.ifEmpty { other.synopsis },
        coverUrls = (coverUrls + other.coverUrls).distinct()
    )

    /** ¿Es el mismo libro que [other]? Sirve para no enseñarlo una vez por catálogo. */
    fun sameAs(other: BookCandidate): Boolean {
        if (refs.any { it.key.isNotEmpty() && it in other.refs }) return true
        if (isbn.isNotEmpty() && isbn == other.isbn) return true
        return BookMatcher.titleKey(title) == BookMatcher.titleKey(other.title) &&
            BookMatcher.shareAuthor(authors.map { Author(it) }, other.authors.map { Author(it) })
    }

    /** Completa [book] sin pisar nada de lo que ya tenga escrito. La portada va aparte. */
    fun fillGaps(book: BookEntity): BookEntity = book.copy(
        title = book.title.ifBlank { title },
        authors = book.authors.ifEmpty { authors.map { Author(it) } },
        isbn = book.isbn.ifBlank { isbn },
        publisher = book.publisher.ifBlank { publisher },
        originalYear = book.originalYear ?: originalYear,
        pages = book.pages ?: pages,
        language = book.language.ifBlank { language },
        series = book.series.ifBlank { series },
        seriesNumber = if (book.series.isBlank()) seriesNumber.ifBlank { book.seriesNumber } else book.seriesNumber,
        synopsis = book.synopsis.ifBlank { synopsis }
    )

    /**
     * Lo mismo, pero para el rellenado automático. El ISBN identifica una edición concreta, y aquí
     * nadie ha dicho cuál se leyó: mejor vacío que inventado. La editorial y el idioma también
     * dependen de la edición, así que solo se rellenan si se piden con [details]. Tampoco se
     * guardan sinopsis que no estén en español.
     */
    fun fillSafeGaps(book: BookEntity, details: Boolean = false): BookEntity = fillGaps(book).copy(
        isbn = book.isbn,
        publisher = book.publisher.ifBlank { if (details) publisher else "" },
        language = book.language.ifBlank { if (details) language else "" },
        synopsis = book.synopsis.ifBlank { synopsis.takeIf { MetadataText.looksSpanish(it) }.orEmpty() }
    )
}
