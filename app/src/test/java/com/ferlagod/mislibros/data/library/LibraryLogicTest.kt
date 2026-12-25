// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.library

import com.ferlagod.mislibros.data.export.BookLists
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Author
import com.ferlagod.mislibros.data.local.model.BookFormat
import com.ferlagod.mislibros.data.local.model.Quote
import com.ferlagod.mislibros.data.local.model.ReadingPace
import com.ferlagod.mislibros.data.stats.ReadingStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class LibraryLogicTest {

    private var n = 0
    private fun book(title: String, change: BookEntity.() -> BookEntity = { this }) =
        BookEntity(id = "b${n++}", title = title, authors = listOf(Author("Ana Ruiz")), readYear = 2025, readMonth = 3, createdAt = n.toLong(), updatedAt = 1).change()
    private fun wish(title: String, change: BookEntity.() -> BookEntity = { this }) = book(title) { copy(isRead = false, readYear = null, readMonth = null).change() }

    @Test
    fun filtersShowExactlyWhatStatisticsCount() {
        val books = listOf(
            book("A") { copy(rating = 4.5, genre = "Terror", series = "Faros", pages = 100) },
            book("B") { copy(rating = 4.0, authors = listOf(Author("Ruiz")), pages = 301) },
            book("C") { copy(rating = 5.0, authors = listOf(Author("Eva Paz")), readYear = 2024) },
            wish("D") { copy(progress = 30.0, isAbandoned = true, pages = 900) }
        )
        for (year in listOf(null, 2025)) {
            val s = ReadingStats.compute(books, year)
            val f = BookFilter(year = year)
            s.byRating.forEachIndexed { i, count -> assertEquals(count, f.copy(stars = i + 1).apply(books).size) }
            s.topAuthors.forEach { assertEquals(it.label, it.count, f.copy(author = it.label).apply(books).size) }
            s.byGenre.forEach { assertEquals(it.count, f.copy(genre = it.label).apply(books).size) }
            s.topSeries.forEach { assertEquals(it.count, f.copy(series = it.label).apply(books).size) }
        }
        val s = ReadingStats.compute(books, null)
        assertEquals("los abandonados no cuentan", 3, s.total)
        assertEquals(listOf<Any?>(401, 201, 1, "B"), listOf(s.pages, s.averagePages, s.withoutPages, s.longest?.title))
        assertEquals(listOf("D"), BookFilter(abandoned = true).apply(books).map { it.title })
        assertTrue(BookFilter().applyReading(books).isEmpty())
    }

    @Test
    fun tagsLoansAndFormatsCanBeFiltered() {
        val books = listOf(book("A") { copy(tags = listOf("Club de lectura"), format = "papel") }, book("B") { copy(loanedTo = "Eva") })
        assertEquals(listOf("A"), BookFilter(tag = "club de lectura").apply(books).map { it.title })
        assertEquals(listOf("A"), BookFilter(query = "club").apply(books).map { it.title })
        assertEquals(listOf("A"), BookFilter(format = "papel").apply(books).map { it.title })
        assertEquals(listOf("B"), BookFilter(onlyLoaned = true).apply(books).map { it.title })
        assertEquals(3, BookFilter(tag = "x", format = "y", onlyLoaned = true).extraCount)
    }

    @Test
    fun wishlistFiltersAndSuggestion() {
        val books = listOf(wish("Corto") { copy(pages = 249) }, wish("Justo") { copy(pages = 250, priority = 2) }, wish("Largo") { copy(pages = 800, genre = "Terror") }, wish("Sin páginas"), book("Leído"))
        fun titles(f: WishlistFilter) = f.apply(books).map { it.title }
        assertEquals("Justo", titles(WishlistFilter()).first())
        assertEquals(listOf("Corto"), titles(WishlistFilter(length = BookLength.SHORT)))
        assertEquals(listOf("Largo"), titles(WishlistFilter(genre = "Terror")))
        assertEquals(listOf("Corto", "Justo", "Largo", "Sin páginas"), titles(WishlistFilter(sort = WishlistSort.PAGES)))
        assertEquals(listOf("Sin páginas", "Largo", "Justo", "Corto"), titles(WishlistFilter(sort = WishlistSort.ADDED)))
        val shown = WishlistFilter().apply(books)
        repeat(50) { assertNotEquals(shown[0].id, WishlistFilter.pick(shown, shown[0].id)!!.id) }
        assertEquals("si solo hay uno, ese", shown[0], WishlistFilter.pick(shown.take(1), shown[0].id))
        assertNull(WishlistFilter.pick(emptyList()))
    }

    @Test
    fun seriesAreInNaturalOrder() {
        val books = listOf("10", "2", "1.5", "", "1", "2-3").map { num -> wish("T$num") { copy(series = "Faros", seriesNumber = num) } } +
            book("T1") { copy(series = "faros", seriesNumber = "1") } + book("Otro") { copy(series = "Acabada") }
        val (open, done) = SeriesGroups.of(books)
        assertEquals(listOf("1", "1", "1.5", "2", "2-3", "10", ""), open.books.map { it.seriesNumber })
        assertEquals("la relectura no suma otra entrega", 1 to 6, open.read to open.total)
        assertTrue(done.isFinished && !open.isFinished)
    }

    @Test
    fun duplicatesAreFoundButRereadsAreNot() {
        val a = book("El faro")
        assertTrue(Duplicates.isDuplicate(a, wish("EL FARO")))
        assertTrue(Duplicates.isDuplicate(a, wish("el faro") { copy(authors = emptyList()) }))
        assertFalse("relectura", Duplicates.isDuplicate(a, book("El faro") { copy(readYear = 2020) }))
        assertFalse(Duplicates.isDuplicate(a, wish("El faro") { copy(authors = listOf(Author("Eva Paz"))) }))
        assertTrue(Duplicates.isDuplicate(a.copy(isbn = "978-84-376-0494-7"), wish("Otro título") { copy(isbn = "9788437604947") }))
        assertFalse(Duplicates.isDuplicate(a.copy(series = "S", seriesNumber = "1"), wish("El faro") { copy(series = "S", seriesNumber = "2") }))
        val b = wish("El faro"); val c = wish("El faro"); val other = book("Otro")
        assertEquals(listOf(listOf(a, b, c)), Duplicates.find(listOf(a, other, b, c)))
        assertTrue(Duplicates.find(listOf(a, b), Duplicates.pairKeys(listOf(b, a))).isEmpty())
    }

    @Test
    fun mergingLosesNothing() {
        val a = book("El faro") { copy(rating = 4.0, notes = "Muy bueno", genre = "Terror", tags = listOf("Club")) }
        val b = wish("El Faro") { copy(notes = "Me lo recomendó Eva", pages = 200, genre = "Thriller", coverId = "c", tags = listOf("club", "mar"), quotes = listOf(Quote("Cita", 1, 1, "q"))) }
        val m = Duplicates.merge(listOf(b, a))
        assertEquals(listOf<Any?>(a.id, true, 4.0, 2025, 200, "c", "Terror"), listOf(m.id, m.isRead, m.rating, m.readYear, m.pages, m.coverId, m.genre))
        assertEquals("Muy bueno\nMe lo recomendó Eva", m.notes)
        assertEquals(listOf("Club", "mar"), m.tags)
        assertEquals(1, m.quotes.size)
        assertTrue(m.conflictNote, "Género: Thriller" in m.conflictNote)
    }

    @Test
    fun readingPace() {
        fun day(d: Int) = LocalDate.of(2025, 3, d).atTime(20, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        fun pace(b: BookEntity) = ReadingPace.of(b, LocalDate.of(2025, 3, 5), ZoneOffset.UTC)
        assertEquals(ReadingPace(10, 30), pace(book("A") { copy(startedAt = day(1), readDay = 10, pages = 300) }))
        assertEquals("el mismo día es uno", ReadingPace(1, null), pace(book("A") { copy(startedAt = day(10), readDay = 10) }))
        assertEquals("a medias cuenta lo leído hasta hoy", ReadingPace(5, 20), pace(wish("A") { copy(startedAt = day(1), progress = 50.0, pages = 200) }))
        assertNull("sin día no se inventa", pace(book("A") { copy(startedAt = day(1), pages = 300) }))
        assertNull("terminó antes de empezar", pace(book("A") { copy(startedAt = day(20), readDay = 10) }))
        assertNull(pace(book("A") { copy(startedAt = day(1), readMonth = 2, readDay = 31) }))
    }

    @Test
    fun formatsAreRecognised() {
        val cases = mapOf("Mass Market Paperback" to "papel", "Hardcover" to "papel", "Kindle Edition" to "ebook", "epub, pdf" to "ebook", "Digital Audiobook" to "audiolibro", "audio" to "audiolibro", "Manga" to "comic", "Biblioteca" to "biblioteca", "raro" to "", "" to "")
        for ((raw, key) in cases) assertEquals(raw, key, BookFormat.keyFor(raw))
    }

    @Test
    fun listsIncludeTheNewData() {
        val books = listOf(
            book("El faro") { copy(tags = listOf("mar", "club"), quotes = listOf(Quote("Era\nde noche", 12), Quote("Antes", 3))) },
            wish("Plomo") { copy(isAbandoned = true, progress = 30.0, notes = "Se me hizo largo") }
        )
        val md = BookLists.readMarkdown(books)
        assertTrue(md, "| Notas | Etiquetas |" in md && "| mar, club |" in md && "Formato" !in md)
        assertTrue(md, "- **Plomo** — Ana Ruiz · 30 % · Se me hizo largo" in md)
        assertTrue(md, "> Era\n> de noche\n>\n> — pág. 12" in md && md.indexOf("Antes") < md.indexOf("Era"))
        assertFalse("un abandonado no está por leer", "Plomo" in BookLists.wishlistMarkdown(books))
        assertEquals("sin datos nuevos la tabla es la de siempre", 6, BookLists.readMarkdown(listOf(book("X"))).lines().first { it.startsWith("| Título") }.count { it == '|' } - 1)
    }
}
