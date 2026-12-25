// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.viewmodel

import com.ferlagod.mislibros.data.importer.BookImporter
import com.ferlagod.mislibros.data.importer.SpreadsheetReader
import com.ferlagod.mislibros.data.local.model.Genres
import org.junit.Assert.assertEquals
import org.junit.Test

class ImportFileTest {

    private val table = BookImporter.detect(SpreadsheetReader.read("Título;Autor;Leído en\nUno;Ana Ruiz;Marzo\nDos;Ana Ruiz;Abril\nTres;Ana Ruiz;Mayo".toByteArray()))!!
    private fun rows(year: Int?) = BookImporter.parse(table, year, "x.csv", emptyList(), Genres.INITIAL)

    @Test
    fun changingTheYearKeepsWhatYouUnchecked() {
        val first = ImportFile("x.csv", table, 2024).withRows(rows(2024))
        assertEquals(3, first.chosen.size)
        val second = first.rows[1].number
        val changed = first.toggle(second).withRows(rows(2025))
        assertEquals(first.chosen - second, changed.chosen)
        assertEquals(2025, changed.rows[0].book.readYear)
        assertEquals("y se puede volver a marcar", first.chosen, changed.toggle(second).withRows(rows(2025)).chosen)
    }
}
