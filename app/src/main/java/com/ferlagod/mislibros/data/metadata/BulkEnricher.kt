// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.metadata

import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Author
import com.ferlagod.mislibros.util.BookMatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.last

/**
 * Busca portada y datos para muchos libros seguidos, por ejemplo después de importar los Excel.
 *
 * Va de uno en uno y con pausas: los catálogos son gratuitos y se mantienen con donaciones, y una
 * ráfaga de cientos de peticiones acabaría en un bloqueo.
 *
 * Con [details] se rellenan también la editorial y el idioma.
 */
class BulkEnricher(private val service: MetadataService, private val details: Boolean = false, private val pauseMs: Long = 1200) {

    data class Progress(val done: Int, val total: Int, val updated: Int, val title: String)

    /** Datos nuevos de un libro. [cover] es la imagen ya convertida a JPEG, si hacía falta. */
    data class Found(val book: BookEntity, val cover: ByteArray?)

    /** true si hay demasiados fallos seguidos: seguramente no hay conexión. */
    suspend fun run(books: List<BookEntity>, onProgress: (Progress) -> Unit, onFound: suspend (Found) -> Unit): Boolean {
        var updated = 0
        var failures = 0
        books.forEachIndexed { i, book ->
            onProgress(Progress(i, books.size, updated, book.title))
            val query = (book.title + " " + book.authors.firstOrNull()?.name.orEmpty()).trim()
            val search = service.search(query).last()
            failures = if (search.allFailed) failures + 1 else 0
            if (failures >= 3) return true
            val match = search.results.firstOrNull { c -> BookMatcher.isSameBook(book.title, book.authors, c.title, c.authors.map { Author(it) }) }
            if (match != null) {
                val full = service.details(match)
                val filled = full.fillSafeGaps(book, details)
                val cover = if (book.coverId == null) withTimeoutOrNull(COVER_BUDGET_MS) { service.downloadCover(full.coverUrls) } else null
                if (filled != book || cover != null) {
                    onFound(Found(filled, cover))
                    updated++
                }
            }
            onProgress(Progress(i + 1, books.size, updated, book.title))
            delay(pauseMs)
        }
        return false
    }

    companion object {
        /** Tiempo para todas las portadas de un libro. El servidor de Open Library a veces va muy lento. */
        private const val COVER_BUDGET_MS = 15_000L

        /** Con [details] cuentan también los libros a los que les faltan páginas, editorial o idioma. */
        fun needsData(b: BookEntity, details: Boolean) = !b.isDeleted && b.authors.isNotEmpty() &&
            (b.coverId == null || b.synopsis.isBlank() || details && (b.pages == null || b.publisher.isBlank() || b.language.isBlank()))
    }
}
