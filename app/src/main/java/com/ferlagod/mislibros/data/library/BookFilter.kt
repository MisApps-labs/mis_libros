// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.library

import com.ferlagod.mislibros.data.export.BookLists
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Tags
import com.ferlagod.mislibros.data.local.model.names
import com.ferlagod.mislibros.util.AuthorNames
import com.ferlagod.mislibros.util.TextSearch

enum class BookSort { DATE, RATING, TITLE, AUTHOR }

/** Filtros de la pantalla «Leídos». null = no se filtra por eso. */
data class BookFilter(
    val query: String = "",
    val year: Int? = null,
    val month: Int? = null,
    val genre: String? = null,
    val minRating: Double? = null,
    /** Estrellas exactas, contadas igual que en Estadísticas (un 4,5 está en el 4). */
    val stars: Int? = null,
    val author: String? = null,
    val series: String? = null,
    val tag: String? = null,
    val format: String? = null,
    val onlyLoaned: Boolean = false,
    /** Enseña los abandonados en vez de los leídos. */
    val abandoned: Boolean = false,
    val sort: BookSort = BookSort.DATE
) {
    /** Cuántos filtros hay puestos, sin contar el texto ni el año (que ya se ven en pantalla). */
    val extraCount: Int get() = listOfNotNull(month, genre, minRating, stars, author, series, tag, format, true.takeIf { onlyLoaned }, true.takeIf { abandoned }).size
    val isActive: Boolean get() = query.isNotBlank() || year != null || extraCount > 0

    // Un abandonado no tiene fecha ni nota. Las dos cosas a la vez darían siempre una lista vacía, así
    // que elegir una quita la otra.
    fun withAbandoned(on: Boolean) = if (on) copy(abandoned = true, year = null, month = null, minRating = null, stars = null) else copy(abandoned = false)
    fun withYear(value: Int?) = copy(year = value, abandoned = abandoned && value == null)
    fun withMonth(value: Int?) = copy(month = value, abandoned = abandoned && value == null)
    fun withMinRating(value: Double?) = copy(minRating = value, abandoned = abandoned && value == null)

    fun apply(books: List<BookEntity>): List<BookEntity> {
        val terms = TextSearch.terms(query)
        // «Uderzo» y «Albert Uderzo» se cuentan juntos en Estadísticas: aquí también.
        val names = if (author == null) emptyMap() else AuthorNames.canonicalNames(books.filter { it.isRead }.flatMap { b -> b.authors.map { it.name } } + author)
        // Desde la ficha llega el nombre tal como está escrito en ese libro, que puede ser el corto.
        val wantedAuthor = names[author] ?: author
        val kept = books.filter { b ->
            (if (abandoned) b.isAbandoned else b.isRead) &&
                (abandoned || matchesReading(b)) &&
                (genre == null || b.genre == genre) &&
                (author == null || b.authors.any { (names[it.name] ?: it.name) == wantedAuthor }) &&
                (series == null || b.series == series) &&
                (tag == null || b.tags.any { Tags.key(it) == Tags.key(tag) }) &&
                (format == null || b.format == format) &&
                (!onlyLoaned || b.loanedTo.isNotEmpty()) &&
                matches(b, terms)
        }
        return kept.sortedWith(
            when (sort) {
                BookSort.DATE -> BookLists.BY_DATE
                BookSort.RATING -> compareByDescending<BookEntity> { it.rating ?: 0.0 }.then(BookLists.BY_DATE)
                BookSort.TITLE -> compareBy { TextSearch.normalize(it.title) }
                BookSort.AUTHOR -> compareBy({ it.authors.isEmpty() }, { TextSearch.normalize(it.authors.names()) }, { TextSearch.normalize(it.title) })
            }
        )
    }

    /** Lo que solo tienen los leídos. */
    private fun matchesReading(b: BookEntity) =
        (year == null || b.readYear == year) &&
            (month == null || b.readMonth == month) &&
            (minRating == null || (b.rating ?: 0.0) >= minRating) &&
            (stars == null || b.rating != null && starsOf(b.rating) == stars)

    /**
     * Libros a medias que se enseñan encima de los leídos. Todavía no tienen fecha ni puntuación,
     * así que con esos filtros puestos no pinta nada enseñarlos.
     */
    fun applyReading(books: List<BookEntity>): List<BookEntity> {
        if (year != null || extraCount > 0) return emptyList()
        val terms = TextSearch.terms(query)
        return books.filter { it.isReading && matches(it, terms) }.sortedByDescending { it.updatedAt }
    }

    companion object {
        fun starsOf(rating: Double): Int = rating.toInt().coerceIn(1, 5)

        /** Todas las palabras tienen que estar, en el campo que sea y en cualquier orden. */
        fun matches(b: BookEntity, terms: List<String>): Boolean {
            if (terms.isEmpty()) return true
            val text = TextSearch.normalize(listOf(b.title, b.authors.names(), b.series, b.genre, b.publisher, b.isbn, b.notes, b.loanedTo, b.tags.joinToString(" "), b.quotes.joinToString(" ") { it.text }).joinToString(" "))
            return terms.all { it in text }
        }

        /** Orden de «Por leer»: primero lo más urgente y, a igualdad, lo último que se añadió. */
        val WISHLIST_ORDER: Comparator<BookEntity> = compareByDescending<BookEntity> { it.priority }.thenByDescending { it.createdAt }
    }
}
