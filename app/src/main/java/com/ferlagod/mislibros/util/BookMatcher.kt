// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.util

import com.ferlagod.mislibros.data.local.model.Author

/** Decide si dos fichas hablan del mismo libro. Lo usan la importación y el autocompletado. */
object BookMatcher {

    /** El título sin tildes, mayúsculas, espacios ni signos: «Astérix, el galo» = «asterix el galo». */
    fun titleKey(title: String): String = TextSearch.normalize(title).replace(Regex("[^\\p{L}\\p{N}]+"), "")

    fun shareAuthor(a: List<Author>, b: List<Author>): Boolean =
        a.any { x -> b.any { y -> AuthorNames.compatible(x.name, y.name) } }

    /**
     * Versión estricta, para rellenar datos sin preguntar. Es mejor dejar un libro sin portada que
     * ponerle la de otro, así que hacen falta el autor y el título completo, o la última parte del
     * título («Blacksad: Un lugar entre las sombras» = «Un lugar entre las sombras»).
     *
     * La última parte solo vale si no es un número de tomo: «Volumen 1» lo tienen miles de libros.
     */
    fun isSameBook(title: String, authors: List<Author>, otherTitle: String, otherAuthors: List<Author>): Boolean {
        if (!shareAuthor(authors, otherAuthors)) return false
        val a = keys(title)
        val b = keys(otherTitle)
        return a.any { it in b }
    }

    private fun keys(title: String): Set<String> {
        val last = title.split(Regex("[.:()]|\\s[-–—/]\\s")).map { it.trim() }.lastOrNull { it.isNotEmpty() }.orEmpty()
        val lastKey = titleKey(last)
        return setOfNotNull(titleKey(title).ifEmpty { null }, lastKey.takeIf { it.length >= 8 && last.none { c -> c.isDigit() } })
    }
}
