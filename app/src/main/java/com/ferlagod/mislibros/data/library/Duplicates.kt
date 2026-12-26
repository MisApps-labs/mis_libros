// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.library

import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Tags
import com.ferlagod.mislibros.data.sync.SyncMerger
import com.ferlagod.mislibros.util.BookMatcher
import com.ferlagod.mislibros.util.IsbnUtils

/** Busca fichas repetidas y las junta. Solo propone: decide la persona. */
object Duplicates {

    /** Clave de una pareja, sin importar el orden, para recordar «no son el mismo». */
    fun pairKey(a: BookEntity, b: BookEntity): String = listOf(a.id, b.id).sorted().joinToString("|")

    fun pairKeys(books: List<BookEntity>): Set<String> =
        books.indices.flatMap { i -> (i + 1 until books.size).map { pairKey(books[i], books[it]) } }.toSet()

    fun find(books: List<BookEntity>, ignored: Set<String> = emptySet()): List<List<BookEntity>> {
        val left = books.filter { !it.isDeleted }.toMutableList()
        val groups = mutableListOf<List<BookEntity>>()
        while (left.isNotEmpty()) {
            val group = mutableListOf(left.removeAt(0))
            // La lista crece mientras se recorre: si A se parece a B y B a C, van los tres juntos.
            var i = 0
            while (i < group.size) {
                val more = left.filter { isDuplicate(group[i], it) && pairKey(group[i], it) !in ignored }
                group += more
                left -= more.toSet()
                i++
            }
            if (group.size > 1) groups += group
        }
        return groups
    }

    fun isDuplicate(a: BookEntity, b: BookEntity): Boolean {
        // Leído en dos fechas distintas es una relectura, y esas se apuntan aparte a propósito.
        if (a.isRead && b.isRead && a.readYear != null && b.readYear != null && (a.readYear to a.readMonth) != (b.readYear to b.readMonth)) return false
        // «Astérix 1» y «Astérix 2» pueden llamarse igual si el título es solo el de la saga.
        if (a.seriesNumber.isNotBlank() && b.seriesNumber.isNotBlank() && SeriesGroups.number(a.seriesNumber) != SeriesGroups.number(b.seriesNumber)) return false
        val isbn = IsbnUtils.normalize(a.isbn)
        if (IsbnUtils.isIsbn(isbn) && isbn == IsbnUtils.normalize(b.isbn)) return true
        val sameTitle = BookMatcher.titleKey(a.title).let { it.isNotEmpty() && it == BookMatcher.titleKey(b.title) }
        return BookMatcher.isSameBook(a.title, a.authors, b.title, b.authors) || sameTitle && (a.authors.isEmpty() || b.authors.isEmpty())
    }

    /**
     * Junta varias fichas en una. Manda la más completa y se rellenan sus huecos con las demás. Las
     * notas se suman, y los datos que no coinciden quedan en «cambios por revisar», igual que en un
     * conflicto de sincronización: nada se pierde sin avisar.
     */
    fun merge(books: List<BookEntity>): BookEntity {
        val sorted = books.sortedWith(compareByDescending<BookEntity> { stage(it) }.thenByDescending { filled(it) }.thenBy { it.createdAt })
        return sorted.drop(1).fold(sorted.first()) { first, other ->
            // Si los dos están a medias, vale por donde vas de verdad: el avance más alto.
            val main = if (first.isReading && other.isReading) first.copy(progress = maxOf(first.progress ?: 0.0, other.progress ?: 0.0)) else first
            // El estado lo pone la ficha principal, que es la más avanzada. La fecha de la otra solo
            // vale si también está leída.
            val aligned = other.copy(
                isRead = main.isRead, isAbandoned = main.isAbandoned, progress = main.progress, isDeleted = main.isDeleted,
                priority = main.priority, importedFrom = main.importedFrom.ifEmpty { other.importedFrom }, updatedAt = main.updatedAt - 1
            )
            val notes = (listOf(main.notes) + other.notes).map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
            SyncMerger.mergeBooks(main.copy(notes = ""), aligned.copy(notes = ""), null)
                .copy(id = main.id, notes = notes, tags = Tags.clean(main.tags + other.tags), updatedAt = main.updatedAt, remoteEtag = main.remoteEtag)
        }
    }

    private fun stage(b: BookEntity) = if (b.isRead) 3 else if (b.isReading) 2 else if (b.isAbandoned) 1 else 0

    private fun filled(b: BookEntity) = listOf(
        b.authors.isNotEmpty(), b.genre.isNotEmpty(), b.rating != null, b.notes.isNotEmpty(), b.isbn.isNotEmpty(), b.synopsis.isNotEmpty(),
        b.publisher.isNotEmpty(), b.pages != null, b.series.isNotEmpty(), b.coverId != null, b.readYear != null
    ).count { it }
}
