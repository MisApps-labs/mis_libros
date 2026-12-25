// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.library

import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.util.BookMatcher
import com.ferlagod.mislibros.util.TextSearch

/** Una saga con sus libros en orden. [total] y [read] cuentan entregas: una relectura no suma otra. */
data class SeriesGroup(val name: String, val books: List<BookEntity>, val read: Int, val total: Int) {
    val isFinished: Boolean get() = read == total
}

object SeriesGroups {

    /** Primero las que tienes a medias; dentro de cada parte, por nombre. */
    fun of(books: List<BookEntity>): List<SeriesGroup> = books
        .filter { it.series.isNotBlank() && !it.isDeleted }
        .groupBy { TextSearch.normalize(it.series).trim() }.values
        .map { group ->
            val works = group.groupBy { BookMatcher.titleKey(it.title) }.values
            SeriesGroup(group.first().series.trim(), group.sortedWith(ORDER), works.count { w -> w.any { it.isRead } }, works.size)
        }
        .sortedWith(compareBy({ it.isFinished }, { TextSearch.normalize(it.name) }))

    /** «2» va antes que «10», «1.5» entre el 1 y el 2, y «2-3» en el 2. Sin número, al final. */
    fun number(raw: String): Double? = Regex("\\d+(?:[.,]\\d+)?").find(raw)?.value?.replace(',', '.')?.toDoubleOrNull()

    val ORDER: Comparator<BookEntity> = compareBy<BookEntity> { number(it.seriesNumber) ?: Double.MAX_VALUE }
        .thenBy { TextSearch.normalize(it.title) }.thenBy { it.readYear ?: Int.MAX_VALUE }
}
