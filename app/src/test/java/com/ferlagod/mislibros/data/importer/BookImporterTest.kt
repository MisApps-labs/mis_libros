// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.importer

import org.junit.Assert.assertThrows
import java.io.IOException
import com.ferlagod.mislibros.data.export.BookLists
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Author
import com.ferlagod.mislibros.data.local.model.Genres
import com.ferlagod.mislibros.util.AuthorNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Los datos son inventados, pero repiten las rarezas que tienen los Excel de verdad. */
class BookImporterTest {

    /** Monta un .xlsx mínimo. Cada celda es el XML de dentro de la fila. */
    private fun xlsx(rows: List<List<String?>>, extra: Map<String, String> = emptyMap()): ByteArray {
        val shared = mutableListOf<String>()
        val sheet = StringBuilder("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
        rows.forEachIndexed { r, cells ->
            sheet.append("<row r=\"${r + 1}\">")
            cells.forEachIndexed { c, v ->
                val ref = "${'A' + c}${r + 1}"
                when {
                    v == null -> Unit
                    v.startsWith("=") -> sheet.append("<c r=\"$ref\" t=\"str\"><f>REPT()</f><v>${v.drop(1)}</v></c>")
                    v.toDoubleOrNull() != null -> sheet.append("<c r=\"$ref\"><v>$v</v></c>")
                    v.startsWith("fecha:") -> sheet.append("<c r=\"$ref\" s=\"1\"><v>${v.drop(6)}</v></c>")
                    else -> { sheet.append("<c r=\"$ref\" t=\"s\"><v>${shared.size}</v></c>"); shared += v }
                }
            }
            sheet.append("</row>")
        }
        sheet.append("</sheetData></worksheet>")
        val files = mapOf(
            "xl/workbook.xml" to "<workbook xmlns=\"x\" xmlns:r=\"y\"><sheets><sheet name=\"Referencia\" sheetId=\"1\" r:id=\"rId9\"/><sheet name=\"Tabla de libros\" sheetId=\"2\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to "<Relationships><Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/><Relationship Id=\"rId9\" Target=\"/xl/worksheets/ref.xml\"/></Relationships>",
            "xl/worksheets/ref.xml" to "<worksheet><sheetData><row r=\"1\"><c r=\"A1\" t=\"inlineStr\"><is><t>Géneros</t></is></c></row></sheetData></worksheet>",
            "xl/worksheets/sheet1.xml" to sheet.toString(),
            "xl/sharedStrings.xml" to "<sst>" + shared.joinToString("") { "<si><r><t xml:space=\"preserve\">${it.take(3).xml()}</t></r><r><t xml:space=\"preserve\">${it.drop(3).xml()}</t></r></si>" } + "</sst>",
            "xl/styles.xml" to "<styleSheet><cellXfs><xf numFmtId=\"0\"/><xf numFmtId=\"14\"/></cellXfs></styleSheet>"
        ) + extra
        return ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip -> files.forEach { (n, t) -> zip.putNextEntry(ZipEntry(n)); zip.write(t.toByteArray()); zip.closeEntry() } }
        }.toByteArray()
    }

    private fun String.xml() = replace("&", "&amp;").replace("<", "&lt;")

    private val header = listOf("Título", "Autores", "Género", "Leído en", "Punt. (1-5)", "Estrellas", "Notas")

    private fun parse(rows: List<List<String?>>, existing: List<BookEntity> = emptyList(), year: Int? = 2025) =
        BookImporter.parse(BookImporter.detect(SpreadsheetReader.read(xlsx(rows)))!!, year, "prueba.xlsx", existing, Genres.INITIAL)

    @Test
    fun readsTheTableAndIgnoresFormulaOnlyRows() {
        val rows = parse(
            listOf(
                header,
                listOf("  El faro ", "Ana Ruiz & Luis\u00A0Gil", "Terror", "Marzo", "4.5", "=⭐⭐⭐⭐", "Muy bueno\nblog.example.com/faro"),
                listOf(null, null, null, null, null, "=", null),
                listOf("Sin nota", "Ana Ruiz", "Terror", "Diciembre", null, "=", null)
            )
        )
        assertEquals(2, rows.size)
        val b = rows[0].book
        assertEquals("El faro", b.title)
        assertEquals(listOf(Author("Ana Ruiz"), Author("Luis Gil")), b.authors)
        assertEquals(listOf<Any?>(2025, 3, 4.5, "Terror"), listOf(b.readYear, b.readMonth, b.rating, b.genre))
        assertEquals("Muy bueno\nblog.example.com/faro", b.notes)
        assertEquals("prueba.xlsx, fila 2", b.importedFrom)
        assertTrue(rows[0].warnings.isEmpty())
        assertEquals(listOf(ImportWarning.NO_RATING), rows[1].warnings)
        assertTrue("sin puntuar también se importa", rows[1].includeByDefault)
    }

    @Test
    fun splitsAuthorsLikeAPersonWould() {
        fun names(s: String) = AuthorNames.parse(s).authors.map { it.name }
        assertEquals(listOf("Ana Ruiz", "Luis Gil"), names("Ana Ruiz&Luis Gil"))
        assertEquals(listOf("Ana Ruiz", "Luis Gil", "Eva Paz"), names("Ana Ruiz,\u00A0Luis Gil y\u00A0Eva Paz"))
        assertEquals(listOf("Taduc", "Le Tendre"), names("Taduc / Le Tendre"))
        assertEquals(listOf("Vera", "Marzán, Jr."), names("Vera & Marzán, Jr."))
        assertEquals("un solo apellido compuesto", listOf("José Ortega y Gasset"), names("José Ortega y Gasset"))
        assertTrue("nombre al revés: se avisa", AuthorNames.parse("Follett, Ken").doubtful)
    }

    @Test
    fun groupsVariantsOfTheSameAuthorWithoutGuessing() {
        val c = AuthorNames.canonicalNames(listOf("Uderzo", "Albert Uderzo", "A. Uderzo", "Alberto Breccia", "Enrique Breccia", "Breccia"))
        assertEquals("Albert Uderzo", c["Uderzo"])
        assertEquals("Albert Uderzo", c["A. Uderzo"])
        assertEquals("ambiguo: se queda aparte", "Breccia", c["Breccia"])
        assertNotEquals(c["Alberto Breccia"], c["Enrique Breccia"])
    }

    @Test
    fun understandsDatesAndRatings() {
        fun d(s: String) = BookImporter.parseDate(s)?.let { listOf(it.year, it.month, it.day) }
        assertEquals(listOf(null, 9, null), d("Septiembre"))
        assertEquals(listOf(null, 9, null), d("sept."))
        assertEquals(listOf(2024, 3, null), d("Marzo de 2024"))
        assertEquals(listOf(2025, 3, 14), d("2025-03-14"))
        assertEquals(listOf(2025, 3, 14), d("14/3/2025"))
        assertEquals(listOf(2025, 3, null), d("03/2025"))
        assertNull(d("Marzo o abril"))
        assertNull(d("13"))
        assertEquals(4.5, BookImporter.parseRating("4,5")!!, 0.0)
        assertEquals(3.0, BookImporter.parseRating("⭐⭐⭐")!!, 0.0)
        assertNull(BookImporter.parseRating("7"))
        assertNull(BookImporter.parseRating("bien"))
        assertEquals(2024, BookImporter.yearFromFileName("Libros leidos 2024 .xlsx"))
        assertNull(BookImporter.yearFromFileName("Libros 12024.xlsx"))
    }

    @Test
    fun hostileSpreadsheetsAreRejected() {
        val rows = listOf(header, listOf("X", "Ana Ruiz", "Terror", null, null, null, null))
        val laughs = "<!DOCTYPE s [<!ENTITY a \"ja\"><!ENTITY b \"&a;&a;&a;&a;\">]><sst><si><t>&b;</t></si></sst>"
        assertThrows(IOException::class.java) { SpreadsheetReader.read(xlsx(rows, mapOf("xl/sharedStrings.xml" to laughs))) }
        // Muchas entradas que por separado no pasan el límite, pero juntas sí.
        val many = (1..10).associate { "xl/worksheets/extra$it.xml" to " ".repeat(20_000) }
        assertThrows(IOException::class.java) { SpreadsheetReader.readXlsx(xlsx(rows, many), maxTotal = 100_000) }
        assertEquals(2, SpreadsheetReader.readXlsx(xlsx(rows, many)).last().rows.size)
    }

    @Test
    fun oddWorkbooksDoNotCrash() {
        val rows = listOf(header, listOf("X", "Ana Ruiz", "Terror", null, null, null, null))
        val rels = "<Relationships><Relationship/><Relationship Id=\"r0\"/><Relationship Target=\"x.xml\"/>%s</Relationships>"
        fun read(relations: String) = SpreadsheetReader.read(xlsx(rows, mapOf("xl/_rels/workbook.xml.rels" to rels.format(relations))))
        assertTrue(read("").isEmpty())
        for (t in listOf("worksheets/sheet1.xml", "/xl/worksheets/sheet1.xml", "xl/worksheets/sheet1.xml", "../xl/worksheets/sheet1.xml", "./worksheets/sheet1.xml")) {
            assertEquals(t, "xl/worksheets/sheet1.xml", SpreadsheetReader.sheetPath(t))
        }
    }

    private fun csv(text: String) = BookImporter.parse(BookImporter.detect(SpreadsheetReader.read(text.toByteArray()))!!, null, "x.csv", emptyList(), Genres.INITIAL).map { it.book to it.warnings }

    @Test
    fun readsTheStoryGraph() {
        val rows = csv(
            "Title,Authors,Contributors,ISBN/UID,Format,Read Status,Date Added,Last Date Read,Dates Read,Read Count,Moods,Pace,Star Rating,Review,Content Warnings,Tags,Owned?\n" +
                "El faro,\"Ana Ruiz, Luis Gil\",,9788437604947,paperback,read,2025/01/01,2025/03/14,2025/03/01-2025/03/14,1,dark,slow,4.25,<div>Muy bueno</div>,,\"mar, club\",Yes\n" +
                "Plomo,Eva Paz,,uid-123,digital,did-not-finish,2025/01/01,,,0,,,,,,,No\n" +
                "A medias,Eva Paz,,,audio,currently-reading,2025/01/01,,,0,,,,,,,No\n" +
                "Otro,Eva Paz,,,hardcover,to-read,2025/01/01,,,0,,,,,,,No"
        )
        val b = rows[0].first
        assertEquals(listOf<Any?>("El faro", 2025, 3, 14, 4.25, "Muy bueno", "papel", "9788437604947"), listOf(b.title, b.readYear, b.readMonth, b.readDay, b.rating, b.notes, b.format, b.isbn))
        assertEquals(listOf("mar", "club"), b.tags)
        assertEquals(14, com.ferlagod.mislibros.data.local.model.ReadingPace.of(b)!!.days)
        assertTrue(rows[1].first.let { it.isAbandoned && !it.isRead && it.isbn == "" && it.format == "ebook" })
        assertTrue(rows[2].first.isReading && rows[2].first.format == "audiolibro")
        assertTrue(rows[3].first.isWishlist)
        assertTrue(rows.drop(1).all { it.second.isEmpty() })
    }

    @Test
    fun ratingsWithADecimalComma() {
        val goodreads = csv("Title;Author;My Rating;Exclusive Shelf\nEl faro;Ana Ruiz;0,0;read\nOtro;Eva Paz;4,5;read")
        assertEquals("0,0 es sin puntuar", listOf(null, 4.5), goodreads.map { it.first.rating })
        assertTrue(goodreads[0].let { ImportWarning.BAD_RATING !in it.second && it.first.notes.isEmpty() })
        val calibre = csv("title;authors;rating;series_index\nEl faro;Ana Ruiz;9,0;1\nOtro;Eva Paz;7,0;1\nNada;Eva Paz;0,0;1")
        assertEquals("de 0 a 10", listOf(4.5, 3.5, null), calibre.map { it.first.rating })
        assertTrue(calibre[2].first.isWishlist)
    }

    @Test
    fun readsCalibre() {
        val rows = csv(
            "author_sort,authors,comments,formats,id,isbn,languages,pubdate,publisher,rating,series,series_index,tags,title,title_sort\n" +
                "\"Ruiz, Ana\",Ana Ruiz & Luis Gil,<p>Una sinopsis</p>,\"epub, pdf\",1,9788437604947,spa,2020-01-01T00:00:00+00:00,Faro,9,Faros,2.0,\"Terror, mar\",El faro,faro\n" +
                "\"Paz, Eva\",Eva Paz,,epub,2,,eng,,,0,,1.0,,Suelto,Suelto"
        )
        val (a, b) = rows.map { it.first }
        assertEquals(listOf<Any?>("El faro", 4.5, "Una sinopsis", "", "ebook", "Español", "Faros", "2", true), listOf(a.title, a.rating, a.synopsis, a.notes, a.format, a.language, a.series, a.seriesNumber, a.isRead))
        assertEquals(listOf("Ana Ruiz", "Luis Gil"), a.authors.map { it.name })
        assertEquals(listOf("Terror", "mar"), a.tags)
        assertTrue("sin nota no se sabe si está leído", b.isWishlist)
        assertEquals("sin saga no hay número", "", b.seriesNumber)
        assertEquals(listOf(ImportWarning.OTHER_SHELF), rows[1].second)
    }

    @Test
    fun ourOwnCsvComesBackComplete() {
        val original = BookEntity(id = "1", title = "El faro", authors = listOf(com.ferlagod.mislibros.data.local.model.Author("Ana Ruiz")), genre = "Terror", readYear = 2025, readMonth = 3, rating = 4.5, format = "comic", tags = listOf("mar", "club"), loanedTo = "Eva", series = "Faros", seriesNumber = "2")
        val b = csv(com.ferlagod.mislibros.data.export.BookLists.csv(listOf(original)))[0].first
        assertEquals(original.copy(id = b.id, importedFrom = b.importedFrom, createdAt = b.createdAt, updatedAt = b.updatedAt), b)
    }

    @Test
    fun excelDatesAreRealDates() {
        val b = parse(listOf(header, listOf("X", "Ana Ruiz", "Terror", "fecha:45730", "3", null, null)))[0].book
        assertEquals(listOf<Any?>(2025, 3, 14), listOf(b.readYear, b.readMonth, b.readDay))
    }

    @Test
    fun whatIsNotUnderstoodGoesToTheNotes() {
        val r = parse(listOf(header, listOf("X", "Ana Ruiz", "Poesía", "en verano", "genial", null, "nota")))[0]
        assertEquals("nota\nLeído en: en verano\nPuntuación: genial", r.book.notes)
        assertEquals(setOf(ImportWarning.NEW_GENRE, ImportWarning.BAD_DATE, ImportWarning.BAD_RATING), r.warnings.toSet())
    }

    @Test
    fun importingTwiceDoesNotDuplicate() {
        val sheet = listOf(header, listOf("El faro", "Ana Ruiz", "terror", "Marzo", "4", null, null))
        val first = parse(sheet)
        assertEquals("usa el género del catálogo", "Terror", first[0].book.genre)
        val again = parse(sheet, existing = first.map { it.book })[0]
        assertEquals(listOf(ImportWarning.DUPLICATE_EXISTING), again.warnings)
        assertFalse(again.includeByDefault)
        assertEquals("mismo id en cualquier dispositivo", first[0].book.id, again.book.id)

        val otherYear = parse(sheet, existing = first.map { it.book }, year = 2026)[0]
        assertEquals(listOf(ImportWarning.REREAD), otherYear.warnings)
        assertTrue(otherYear.includeByDefault)

        val sameTitle = parse(listOf(header, listOf("El faro", "Otra Persona", "Terror", "Marzo", "4", null, null)), existing = first.map { it.book })[0]
        assertTrue("mismo título, otro autor: es otro libro", sameTitle.warnings.isEmpty())
    }

    @Test
    fun csvInBothEncodingsAndWithQuotes() {
        val csv = "Título;Autores;Género;Año;Leído en;Punt. (1-5);Notas\n\"Uno; dos\";Ana Ruiz;Terror;2023;Mayo;3,5;\"Dice \"\"hola\"\"\ny más\"\n"
        for (bytes in listOf(csv.toByteArray(), ("\uFEFF" + csv).toByteArray(), csv.toByteArray(charset("windows-1252")))) {
            val b = BookImporter.parse(BookImporter.detect(SpreadsheetReader.read(bytes))!!, null, "a.csv", emptyList(), Genres.INITIAL).single().book
            assertEquals("Uno; dos", b.title)
            assertEquals(2023, b.readYear)
            assertEquals(3.5, b.rating!!, 0.0)
            assertEquals("Dice \"hola\"\ny más", b.notes)
        }
    }

    @Test
    fun whatWeExportCanBeImportedBack() {
        val book = BookEntity(id = "1", title = "A; \"B\"", authors = listOf(Author("Ana Ruiz"), Author("Luis Gil")), genre = "Terror", readYear = 2024, readMonth = 2, rating = 4.5, notes = "línea 1\nlínea 2", series = "Faros", seriesNumber = "2", pages = 120)
        val b = BookImporter.parse(BookImporter.detect(SpreadsheetReader.read(BookLists.csv(listOf(book)).toByteArray()))!!, null, "a.csv", emptyList(), Genres.INITIAL).single().book
        fun BookEntity.data() = listOf(title, authors, genre, readYear, readMonth, rating, notes, series, seriesNumber, pages)
        assertEquals(book.data(), b.data())
    }

    @Test
    fun unknownHeadersAreLeftForThePersonToMap() {
        val table = BookImporter.detect(listOf(SheetTable("h", listOf(SheetRow(1, listOf("El faro", "Ana Ruiz"))))))!!
        assertEquals(-1, table.headerIndex)
        assertTrue(table.mapping.all { it == ImportField.IGNORE })
        val mapped = table.copy(mapping = listOf(ImportField.TITLE, ImportField.AUTHORS))
        assertEquals("El faro", BookImporter.parse(mapped, 2024, "x", emptyList(), emptyList()).single().book.title)
    }

    @Test(expected = SpreadsheetReader.UnsupportedFileException::class)
    fun oldXlsIsRejectedClearly() {
        SpreadsheetReader.read(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 1, 1))
    }

    private fun csvRows(csv: String, existing: List<BookEntity> = emptyList()) =
        BookImporter.parse(BookImporter.detect(SpreadsheetReader.read(csv.toByteArray()))!!, null, "x.csv", existing, listOf("Terror"), now = 1)

    @Test
    fun goodreads() {
        val head = "Book Id,Title,Author,Author l-f,Additional Authors,ISBN,ISBN13,My Rating,Average Rating,Publisher,Binding,Number of Pages,Year Published,Original Publication Year,Date Read,Date Added,Bookshelves,Bookshelves with positions,Exclusive Shelf,My Review,Spoiler,Private Notes"
        val rows = csvRows(head + "\n" + listOf(
            "1,\"El faro (Mar del Norte, #2)\",Ana  Ruiz,\"Ruiz, Ana\",Luis Gil,\"=\"\"8400000000\"\"\",\"=\"\"9788400000004\"\"\",4,3.9,Nube,Paperback,304,2020,1998,2025/03/14,2025/01/01,,,read,\"Muy <b>bueno</b><br/>de verdad\",,prestado",
            "2,La niebla,Ana Ruiz,,,\"=\"\"\"\"\",\"=\"\"\"\"\",0,3,,,,,,,2025/01/01,to-read,,to-read,,,",
            "3,El pozo,Ana Ruiz,,,,,0,3,,,,,,,2025/01/01,currently-reading,,currently-reading,,,",
            "4,El muro,Ana Ruiz,,,,,0,3,,,,,,,2025/01/01,abandonados,,abandonados,,,"
        ).joinToString("\n"))
        val b = rows[0].book
        assertEquals(listOf("El faro", "Mar del Norte", "2"), listOf(b.title, b.series, b.seriesNumber))
        assertEquals(listOf("Ana Ruiz", "Luis Gil"), b.authors.map { it.name })
        assertEquals("vale el ISBN de 13", "9788400000004", b.isbn)
        assertEquals(listOf(2025, 3, 14, 1998, 304), listOf(b.readYear, b.readMonth, b.readDay, b.originalYear, b.pages))
        assertEquals("prestado\nMuy bueno\nde verdad", b.notes.replace(Regex("\\n+"), "\n"))
        assertEquals(emptyList<ImportWarning>(), rows[0].warnings)
        assertTrue(rows[1].book.isWishlist && rows[1].book.rating == null && rows[1].warnings.isEmpty())
        assertTrue(rows[2].book.isReading && rows[2].warnings.isEmpty())
        assertTrue(rows[3].book.isWishlist)
        assertEquals("de una estantería propia se avisa", listOf(ImportWarning.OTHER_SHELF), rows[3].warnings)
        val again = csvRows(head + "\n2,La niebla,Ana Ruiz,,,,,0,3,,,,,,,,to-read,,to-read,,,", existing = listOf(b.copy(title = "La niebla")))
        assertEquals("si ya lo has leído no vuelve a Por leer", listOf(ImportWarning.DUPLICATE_EXISTING), again[0].warnings)
    }

    @Test
    fun bookWyrm() {
        val rows = csvRows(
            "title,author_text,remote_id,openlibrary_key,isbn_10,isbn_13,pages,start_date,finish_date,stopped_date,rating,review_name,review_cw,review_content,review_published,shelf,shelf_name,shelf_date\n" +
                "El faro,\"Ana Ruiz, Luis Gil\",https://a.example/1,OL1M,8400000000,9788400000004,304,2025-01-02,2025-03-14,,4.5,Una joya,,\"Me gustó, mucho\",2025-03-15,read,Leído,2025-03-14\n" +
                "El pozo,Ana Ruiz,https://a.example/2,,,,,2025-04-01,,,,,,,,reading,Leyendo,2025-04-01\n" +
                "La niebla,Ana Ruiz,https://a.example/3,,,,,,,,,,,,,to-read,Por leer,2025-04-01\n" +
                "El muro,Ana Ruiz,https://a.example/4,,,,,,2024-10-10,,3,,,,,cocina-9,Cocina,2025-04-01\n"
        )
        val b = rows[0].book
        assertEquals(listOf<Any?>(true, 2025, 3, 14, 4.5, "9788400000004", 304), listOf(b.isRead, b.readYear, b.readMonth, b.readDay, b.rating, b.isbn, b.pages))
        assertEquals("Una joya\nMe gustó, mucho", b.notes)
        assertEquals(listOf("Ana Ruiz", "Luis Gil"), b.authors.map { it.name })
        assertTrue(rows[1].book.isReading && rows[2].book.isWishlist)
        assertTrue("tiene fecha de fin: está leído", rows[3].book.isRead && rows[3].warnings.isEmpty())
    }

    @Test
    fun aSpreadsheetWithTooManyEntriesIsRejected() {
        val bytes = java.io.ByteArrayOutputStream().also { out ->
            java.util.zip.ZipOutputStream(out).use { zip -> repeat(5_001) { zip.putNextEntry(java.util.zip.ZipEntry("nada/$it")); zip.closeEntry() } }
        }.toByteArray()
        org.junit.Assert.assertThrows(com.ferlagod.mislibros.util.TooLargeException::class.java) { SpreadsheetReader.readXlsx(bytes) }
    }
}
