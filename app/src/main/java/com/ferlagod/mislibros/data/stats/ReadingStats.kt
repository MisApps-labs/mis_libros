// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.stats

import com.ferlagod.mislibros.data.library.BookFilter
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.util.AuthorNames
import kotlin.math.roundToInt

/** Un nombre y cuántos libros tiene. */
data class Count(val label: String, val count: Int)

/**
 * Lo mismo que la pestaña «Gráficas» del Excel y algo más, calculado en el móvil.
 *
 * @property average media de los libros puntuados; null si no hay ninguno.
 * @property byMonth 12 números, de enero a diciembre.
 * @property byRating libros con 1, 2, 3, 4 y 5 estrellas, en ese orden.
 */
data class ReadingStats(
    val total: Int,
    val fiveStars: Int,
    val average: Double?,
    val rated: Int,
    val pages: Int,
    /** Media de páginas de los libros que tienen ese dato; null si no lo tiene ninguno. */
    val averagePages: Int?,
    val withoutPages: Int,
    val longest: BookEntity?,
    val byMonth: List<Int>,
    val withoutMonth: Int,
    val byRating: List<Int>,
    val byGenre: List<Count>,
    val byYear: List<Count>,
    val topAuthors: List<Count>,
    val topSeries: List<Count>
) {
    companion object {
        private const val TOP = 8

        /** @param year null = todos los años. [byYear] siempre los trae todos, para comparar. */
        fun compute(books: List<BookEntity>, year: Int?): ReadingStats {
            val read = books.filter { it.isRead && !it.isDeleted }
            val chosen = if (year == null) read else read.filter { it.readYear == year }
            val ratings = chosen.mapNotNull { it.rating }
            val lengths = chosen.mapNotNull { b -> b.pages?.takeIf { it > 0 } }
            val months = chosen.mapNotNull { it.readMonth }.groupingBy { it }.eachCount()

            // Se agrupa sobre todos los libros, no solo los del año: así «Uderzo» se reconoce
            // aunque el nombre completo solo aparezca en otro año.
            val canonical = AuthorNames.canonicalNames(read.flatMap { b -> b.authors.map { it.name } })

            return ReadingStats(
                total = chosen.size,
                fiveStars = ratings.count { it == 5.0 },
                average = ratings.takeIf { it.isNotEmpty() }?.average(),
                rated = ratings.size,
                pages = lengths.sum(),
                averagePages = lengths.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                withoutPages = chosen.size - lengths.size,
                longest = chosen.filter { (it.pages ?: 0) > 0 }.maxByOrNull { it.pages ?: 0 },
                byMonth = (1..12).map { months[it] ?: 0 },
                withoutMonth = chosen.count { it.readMonth == null },
                // Un 4,5 cuenta en la barra del 4: la del 5 es solo para los cincos redondos.
                byRating = (1..5).map { star -> ratings.count { BookFilter.starsOf(it) == star } },
                byGenre = count(chosen.map { it.genre }.filter { it.isNotBlank() }),
                byYear = read.mapNotNull { it.readYear }.groupingBy { it }.eachCount().toSortedMap().map { Count(it.key.toString(), it.value) },
                topAuthors = count(chosen.flatMap { b -> b.authors.map { canonical.getValue(it.name) }.distinct() }).take(TOP),
                topSeries = count(chosen.map { it.series }.filter { it.isNotBlank() }).take(TOP)
            )
        }

        private fun count(items: List<String>): List<Count> =
            items.groupingBy { it }.eachCount().map { Count(it.key, it.value) }
                .sortedWith(compareByDescending<Count> { it.count }.thenBy { it.label })
    }
}
