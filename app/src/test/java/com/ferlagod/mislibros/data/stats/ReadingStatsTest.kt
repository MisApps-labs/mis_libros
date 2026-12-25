// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.stats

import com.ferlagod.mislibros.data.export.BookLists
import com.ferlagod.mislibros.data.library.BookFilter
import com.ferlagod.mislibros.data.library.BookSort
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Author
import com.ferlagod.mislibros.data.local.model.ReadingProgress
import com.ferlagod.mislibros.util.WebLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingStatsTest {

    private fun book(title: String, year: Int?, month: Int?, rating: Double?, genre: String = "Terror", author: String = "Ana Ruiz", series: String = "", read: Boolean = true, deleted: Boolean = false) =
        BookEntity(id = title, title = title, authors = listOf(Author(author)), readYear = year, readMonth = month, rating = rating, genre = genre, series = series, isRead = read, isDeleted = deleted, createdAt = 0)

    private val books = listOf(
        book("Árbol", 2025, 1, 5.0, author = "A. Ruiz"),
        book("Barco", 2025, 1, 4.5, series = "Mar"),
        book("Casa", 2025, null, null, genre = "Manga", author = "Luis Gil"),
        book("Dado", 2024, 12, 5.0, series = "Mar"),
        book("Pendiente", null, null, null, read = false),
        book("Borrado", 2025, 1, 5.0, deleted = true)
    )

    @Test
    fun oneYear() {
        val s = ReadingStats.compute(books, 2025)
        assertEquals(3, s.total)
        assertEquals("un 4,5 no es un 5", 1, s.fiveStars)
        assertEquals("los libros sin puntuar no bajan la media", 4.75, s.average!!, 0.001)
        assertEquals(listOf(2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0), s.byMonth)
        assertEquals(1, s.withoutMonth)
        assertEquals(listOf(0, 0, 0, 1, 1), s.byRating)
        assertEquals(listOf(Count("Terror", 2), Count("Manga", 1)), s.byGenre)
        assertEquals("«A. Ruiz» y «Ana Ruiz» son la misma persona", Count("Ana Ruiz", 2), s.topAuthors.first())
    }

    @Test
    fun allYearsAndEmpty() {
        val s = ReadingStats.compute(books, null)
        assertEquals(listOf(Count("2024", 1), Count("2025", 3)), s.byYear)
        assertEquals(listOf(Count("Mar", 2)), s.topSeries)
        assertNull(ReadingStats.compute(emptyList(), null).average)
        assertEquals(0, ReadingStats.compute(books, 1999).total)
    }

    @Test
    fun filters() {
        fun titles(f: BookFilter) = f.apply(books.filter { !it.isDeleted }).map { it.title }
        assertEquals("del más nuevo al más antiguo; sin mes, al final de su año", listOf("Árbol", "Barco", "Casa", "Dado"), titles(BookFilter()))
        assertEquals("sin tildes y en cualquier orden", listOf("Árbol"), titles(BookFilter(query = "ruiz arbol")))
        assertEquals(listOf("Dado"), titles(BookFilter(year = 2024, minRating = 4.0)))
        assertEquals(listOf("Casa"), titles(BookFilter(genre = "Manga")))
        assertEquals(listOf("Árbol", "Dado", "Barco", "Casa"), titles(BookFilter(sort = BookSort.RATING)))
        assertEquals(listOf("Árbol", "Barco", "Casa", "Dado"), titles(BookFilter(sort = BookSort.TITLE)))
    }

    @Test
    fun readingProgressAndList() {
        assertEquals("se guarda la página exacta", 123, ReadingProgress.page(ReadingProgress.fromPage(123, 400), 400))
        assertEquals("a falta de una página no está terminado", 99, ReadingProgress.percent(ReadingProgress.fromPage(303, 304)))
        assertEquals(69, ReadingProgress.percent(69.0))
        assertNull("sin saber cuántas páginas tiene no hay página", ReadingProgress.page(50.0, null))

        val half = book("Faro", null, null, null, read = false).copy(progress = 69.0)
        val all = books + half
        assertEquals(listOf(half), BookFilter(query = "faro").applyReading(all))
        assertEquals("sin fecha no puede salir al filtrar por año", emptyList<BookEntity>(), BookFilter(year = 2025).applyReading(all))
        assertTrue("a medias no cuenta como leído", ReadingStats.compute(all, null).total == ReadingStats.compute(books, null).total)
        val text = BookLists.wishlistMarkdown(all)
        assertTrue(text, "- **Faro** — Ana Ruiz · 69 %" in text && "- [ ] **Faro" !in text)
    }

    @Test
    fun webLinks() {
        fun urls(s: String) = WebLinks.find(s).map { it.url }
        assertEquals(listOf("https://blog.example.com/2025/faro"), urls("Reseña: blog.example.com/2025/faro."))
        assertEquals(listOf("http://a.example/x"), urls("(http://a.example/x)"))
        assertTrue("un punto sin espacio no es una web", urls("Me gustó.Después no").isEmpty())
        assertTrue(urls("escribe a ana@example.com").none { "ana" in it })
        val text = "ver blog.example.com hoy"
        assertEquals("blog.example.com", text.substring(WebLinks.find(text).single().range))
    }
}
