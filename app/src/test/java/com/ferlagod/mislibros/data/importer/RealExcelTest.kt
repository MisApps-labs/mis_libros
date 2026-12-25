// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.importer

import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Genres
import com.ferlagod.mislibros.data.stats.ReadingStats
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Comprueba la importación con los Excel de verdad. Como son datos personales no están en el
 * repositorio: hay que decir en qué carpeta están. Sin la variable, el test se salta.
 *
 *     MISLIBROS_EXCEL_DIR="/ruta/a/la/carpeta" ./gradlew testDebugUnitTest --tests "*RealExcelTest"
 */
class RealExcelTest {

    @Test
    fun totalsMatchTheSheets() {
        val dir = System.getenv("MISLIBROS_EXCEL_DIR")?.let { File(it) }
        assumeTrue("Falta MISLIBROS_EXCEL_DIR", dir?.isDirectory == true)
        val books = mutableListOf<BookEntity>()
        for (file in dir!!.listFiles()!!.filter { it.extension == "xlsx" && !it.name.startsWith("~") }.sorted()) {
            val rows = BookImporter.parse(BookImporter.detect(SpreadsheetReader.read(file.readBytes()))!!, BookImporter.yearFromFileName(file.name), file.name, books, Genres.INITIAL)
            println("${file.name}: ${rows.size}")
            rows.filter { it.warnings.isNotEmpty() }.forEach { println("  fila ${it.number} «${it.book.title}»: ${it.warnings}") }
            books += rows.filter { it.includeByDefault }.map { it.book }
        }
        val stats = listOf(2024, 2025, 2026).map { ReadingStats.compute(books, it) }
        stats.forEach { println("${it.total} libros, 5★=${it.fiveStars}, media=${it.average}, ★=${it.byRating}, ${it.byGenre}, meses=${it.byMonth}") }
        println(ReadingStats.compute(books, null).topAuthors)
        println(books.flatMap { b -> b.authors.map { it.name } }.distinct().sorted())
        assertEquals(listOf(18, 24, 24), stats.map { it.total })
        assertEquals(listOf(8, 13, 10), stats.map { it.fiveStars })
        assertEquals(listOf(3, 1, 2, 7, 10), stats[2].byRating)
    }
}
