// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.local.model

import com.ferlagod.mislibros.data.local.entity.BookEntity
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Cuánto se tarda en leer un libro.
 *
 * @property days contando el primero y el último: empezarlo y acabarlo el mismo día es 1.
 * @property pagesPerDay null si no se sabe cuántas páginas tiene.
 */
data class ReadingPace(val days: Int, val pagesPerDay: Int?) {
    companion object {
        /** null si falta la fecha de inicio o, en un libro leído, el día exacto en que se terminó. */
        fun of(book: BookEntity, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): ReadingPace? {
            val start = book.startedAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: return null
            val end = when {
                book.isReading -> today
                book.isRead -> finished(book) ?: return null
                else -> return null
            }
            if (end < start) return null
            val days = ChronoUnit.DAYS.between(start, end).toInt() + 1
            val pages = if (book.isRead) book.pages else ReadingProgress.page(book.progress, book.pages)
            return ReadingPace(days, pages?.takeIf { it > 0 }?.let { Math.round(it.toDouble() / days).toInt().coerceAtLeast(1) })
        }

        private fun finished(b: BookEntity): LocalDate? {
            if (b.readYear == null || b.readMonth == null || b.readDay == null) return null
            return try {
                LocalDate.of(b.readYear, b.readMonth, b.readDay)
            } catch (_: DateTimeException) {
                null // 31 de febrero, editado a mano en el JSON
            }
        }
    }
}
