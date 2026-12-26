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
import com.ferlagod.mislibros.data.local.model.Tags
import com.ferlagod.mislibros.data.local.model.with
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
    fun abandonedBooksIgnoreDatesAndRatings() {
        val books = listOf(book("Leído") { copy(rating = 5.0) }, wish("Dejado") { copy(progress = 30.0, isAbandoned = true, genre = "Terror") })
        fun titles(f: BookFilter) = f.apply(books).map { it.title }
        assertEquals(listOf("Dejado"), titles(BookFilter(abandoned = true, year = 2025, month = 3, minRating = 4.0, stars = 5)))
        assertEquals("los demás filtros sí valen", emptyList<String>(), titles(BookFilter(abandoned = true, genre = "Otro")))
        val on = BookFilter(year = 2025, month = 3, minRating = 4.0, stars = 5, genre = "Terror").withAbandoned(true)
        assertEquals(BookFilter(genre = "Terror", abandoned = true), on)
        assertEquals("elegir un año vuelve a los leídos", listOf("Leído"), titles(on.copy(genre = null).withYear(2025)))
        assertTrue("«Todos» no es un año", on.withYear(null).abandoned)
        assertFalse(on.withMonth(3).abandoned || on.withMinRating(4.0).abandoned)
    }

    @Test
    fun finishingFillsInTheDate() {
        val today = LocalDate.of(2026, 5, 9)
        fun date(b: BookEntity) = listOf(b.readYear, b.readMonth, b.readDay)
        assertEquals(listOf(2026, 5, 9), date(wish("A") { copy(progress = 80.0) }.asRead(today)))
        assertEquals("de uno por leer no se sabe el día", listOf(2026, 5, null), date(wish("A").asRead(today)))
        val old = book("A") { copy(readDay = 4) }
        assertEquals("la fecha que había no se toca", old, old.asRead(today))
        assertEquals(4, old.withReadMonth(3).withReadYear(2025).readDay)
        assertNull(old.withReadMonth(4).readDay)
        assertNull(old.withReadYear(2024).readDay)
        assertTrue(wish("A") { copy(progress = 80.0) }.asRead(today).let { it.isRead && it.progress == null })
    }

    @Test
    fun mergingTwoBooksInProgressKeepsTheFurthest() {
        val a = wish("El faro") { copy(progress = 20.0, genre = "Terror", pages = 200) }
        val b = wish("El faro") { copy(progress = 65.0) }
        for (order in listOf(listOf(a, b), listOf(b, a))) assertEquals(65.0, Duplicates.merge(order).progress!!, 0.0)
        assertEquals("uno por leer no cuenta", 20.0, Duplicates.merge(listOf(a, wish("El faro"))).progress!!, 0.0)
        assertNull("si uno está leído, está leído", Duplicates.merge(listOf(b, book("El faro"))).progress)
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
        val cases = mapOf("Mass Market Paperback" to "papel", "Hardcover" to "papel", "Kindle Edition" to "ebook", "epub, pdf" to "ebook", "Libro electrónico" to "ebook", "Digital Audiobook" to "audiolibro", "audio" to "audiolibro", "Manga" to "comic", "Biblioteca" to "biblioteca", "raro" to "", "" to "")
        for ((raw, key) in cases) assertEquals(raw, key, BookFormat.keyFor(raw))
    }

    @Test
    fun formatNamesCanBeImportedBack() {
        for (f in BookFormat.entries) assertEquals(f.key, BookFormat.keyFor(BookLists.formatName(f.key)))
        assertEquals("lo escrito a mano se deja igual", "pergamino", BookLists.formatName("pergamino"))
        val books = listOf(book("El faro") { copy(format = "ebook") })
        assertTrue("| Libro electrónico |" in BookLists.readMarkdown(books) && ";Libro electrónico;" in BookLists.csv(books))
    }

    @Test
    fun searchLooksInQuotes() {
        val books = listOf(book("El faro") { copy(quotes = listOf(Quote("Era de noche"), Quote("El océano callaba"))) }, book("Plomo"))
        assertEquals(listOf("El faro"), BookFilter(query = "oceano").apply(books).map { it.title })
        assertEquals("también con palabras del título", listOf("El faro"), BookFilter(query = "faro noche").apply(books).map { it.title })
        assertTrue(BookFilter(query = "ballena").apply(books).isEmpty())
    }

    @Test
    fun editingAQuoteKeepsItsPlace() {
        val a = Quote("Uno", 1)
        val b = Quote("Dos", 2)
        val fixed = a.copy(text = "Uno, corregida", page = null)
        assertEquals(listOf(fixed, b), listOf(a, b).with(fixed))
        assertEquals("si no estaba, se añade", listOf(b, a), listOf(b).with(a))
    }

    @Test
    fun authorFilterAcceptsTheNameAsWrittenInTheBook() {
        val books = listOf(book("A") { copy(authors = listOf(Author("Albert Uderzo"))) }, book("B") { copy(authors = listOf(Author("Uderzo"))) }, book("C"))
        for (name in listOf("Uderzo", "Albert Uderzo", "A. Uderzo")) assertEquals(name, setOf("A", "B"), BookFilter(author = name).apply(books).map { it.title }.toSet())
    }

    @Test
    fun tagSuggestions() {
        val used = listOf("Club", "fantasía", "mar", "marítimo")
        assertEquals(listOf("fantasía", "marítimo"), Tags.missing(used, "club, MAR"))
        assertEquals("mar", Tags.add("", "mar", used))
        assertEquals("Club, mar", Tags.add("Club, ", "mar", used))
        assertEquals("completa lo que está a medias", "Club, fantasía", Tags.add("Club, fan", "fantasía", used))
        assertEquals("«mar» ya es una etiqueta", "mar, marítimo", Tags.add("mar", "marítimo", used))
        assertEquals("nueva, mar", Tags.add("nueva", "mar", used))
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
