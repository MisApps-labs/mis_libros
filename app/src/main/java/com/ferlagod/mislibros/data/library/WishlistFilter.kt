// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.library

import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Tags
import com.ferlagod.mislibros.util.TextSearch
import kotlin.random.Random

enum class WishlistSort { PRIORITY, ADDED, TITLE, PAGES }

/** [pages] = qué cuenta como corto, normal o largo. */
enum class BookLength(val pages: IntRange) { SHORT(1..249), MEDIUM(250..500), LONG(501..Int.MAX_VALUE) }

/** Filtros de «Por leer». null = no se filtra por eso. */
data class WishlistFilter(
    val query: String = "",
    val priority: Int? = null,
    val genre: String? = null,
    val length: BookLength? = null,
    val tag: String? = null,
    val sort: WishlistSort = WishlistSort.PRIORITY
) {
    val count: Int get() = listOfNotNull(priority, genre, length, tag).size

    fun apply(books: List<BookEntity>): List<BookEntity> {
        val terms = TextSearch.terms(query)
        return books.filter { b ->
            b.isWishlist &&
                (priority == null || b.priority == priority) &&
                (genre == null || b.genre == genre) &&
                // Si no se sabe cuántas páginas tiene, no se puede decir que sea corto.
                (length == null || b.pages != null && b.pages in length.pages) &&
                (tag == null || b.tags.any { Tags.key(it) == Tags.key(tag) }) &&
                BookFilter.matches(b, terms)
        }.sortedWith(
            when (sort) {
                WishlistSort.PRIORITY -> BookFilter.WISHLIST_ORDER
                WishlistSort.ADDED -> compareByDescending { it.createdAt }
                WishlistSort.TITLE -> compareBy { TextSearch.normalize(it.title) }
                WishlistSort.PAGES -> compareBy({ it.pages ?: Int.MAX_VALUE }, { TextSearch.normalize(it.title) })
            }
        )
    }

    companion object {
        /** Uno al azar. «Otro» no puede devolver el mismo que ya se estaba viendo. */
        fun pick(books: List<BookEntity>, previousId: String? = null, random: Random = Random): BookEntity? =
            (books.filter { it.id != previousId }.ifEmpty { books }).randomOrNull(random)
    }
}
