// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.importer

import com.ferlagod.mislibros.data.export.BookLists
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.BookFormat
import com.ferlagod.mislibros.data.local.model.Genres
import com.ferlagod.mislibros.data.local.model.Tags
import com.ferlagod.mislibros.data.metadata.MetadataText
import com.ferlagod.mislibros.util.AuthorNames
import com.ferlagod.mislibros.util.BookMatcher
import com.ferlagod.mislibros.util.IsbnUtils
import com.ferlagod.mislibros.util.TextSearch
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** A qué dato corresponde una columna. [headers] son los títulos que se reconocen solos. */
enum class ImportField(vararg val headers: String) {
    IGNORE,
    TITLE("titulo", "title", "libro", "nombre"),
    AUTHORS("autores", "autor", "author", "authors", "autor/es", "author_text"),
    GENRE("genero", "genre", "categoria"),
    YEAR("ano", "year", "ano de lectura", "ano lectura"),
    READ_IN("leido en", "mes", "fecha", "fecha de lectura", "date read", "last date read", "finish_date"),
    RATING("punt. (1-5)", "punt", "puntuacion", "puntuacion (1-5)", "nota", "rating", "my rating", "star rating", "valoracion"),
    STARS("estrellas"),
    NOTES("notas", "notes", "comentarios", "resena", "observaciones", "my review", "review_content", "review"),
    // El de 13 cifras va primero: Goodreads y BookWyrm traen los dos.
    ISBN("isbn13", "isbn-13", "isbn_13", "isbn", "isbn/uid"),
    PUBLISHER("editorial", "publisher"),
    PAGES("paginas", "pages", "number of pages"),
    SERIES("saga", "serie", "series"),
    SERIES_NUMBER("nº saga", "no saga", "numero", "orden", "series_index"),
    FORMAT("formato", "format", "binding", "formats"),
    TAGS("etiquetas", "tags"),
    LOANED("prestado a"),
    LANGUAGE("idioma", "language", "languages"),
    SYNOPSIS("sinopsis", "synopsis", "comments"),
    /** «Dates Read» de The StoryGraph es un intervalo: vale la primera fecha. */
    STARTED("empezado", "start_date", "dates read"),

    // --- Solo en los ficheros de Goodreads, BookWyrm, The StoryGraph y Calibre ---
    /** Dice si el libro está leído, a medias o por leer. */
    SHELF("exclusive shelf", "shelf", "read status"),
    MORE_AUTHORS("additional authors"),
    MORE_NOTES("private notes", "review_name"),
    ORIGINAL_YEAR("original publication year")
}

/** Cosas que conviene mirar antes de importar una fila. [blocking] = así no se puede importar. */
enum class ImportWarning(val blocking: Boolean = false) {
    NO_TITLE(blocking = true),
    DUPLICATE_EXISTING,
    DUPLICATE_IN_FILE,
    REREAD,
    IN_WISHLIST,
    NO_AUTHOR,
    AUTHORS_DOUBTFUL,
    NO_GENRE,
    NEW_GENRE,
    NO_YEAR,
    NO_MONTH,
    BAD_DATE,
    NO_RATING,
    OTHER_SHELF,
    BAD_RATING
}

data class ImportRow(val number: Int, val book: BookEntity, val warnings: List<ImportWarning>) {
    val canImport: Boolean get() = warnings.none { it.blocking }

    /** Los duplicados salen desmarcados: importar dos veces el mismo Excel no debe repetir libros. */
    val includeByDefault: Boolean
        get() = canImport && ImportWarning.DUPLICATE_EXISTING !in warnings && ImportWarning.DUPLICATE_IN_FILE !in warnings
}

/** La tabla encontrada en el fichero y a qué dato corresponde cada columna. */
data class DetectedTable(
    val sheet: SheetTable,
    /** Posición de la fila de títulos dentro de [SheetTable.rows], o -1 si no hay. */
    val headerIndex: Int,
    val columns: List<String>,
    val mapping: List<ImportField>
)

/**
 * Convierte una hoja en libros. Aquí no se guarda nada: se prepara una propuesta para que la
 * persona la revise, y lo dudoso se marca en lugar de arreglarlo por su cuenta.
 */
object BookImporter {

    /** Busca la hoja y la fila de títulos. En los Excel es «Tabla de libros», pero no se exige el nombre. */
    fun detect(sheets: List<SheetTable>): DetectedTable? {
        for (sheet in sheets) {
            sheet.rows.take(15).forEachIndexed { index, row ->
                val mapping = row.cells.map { fieldFor(it) }
                if (ImportField.TITLE in mapping && mapping.count { it != ImportField.IGNORE } >= 2) {
                    return build(sheet, index, row.cells, unique(mapping, row.cells))
                }
            }
        }
        // Sin títulos reconocibles: se enseñan las columnas y que elija la persona.
        val sheet = sheets.firstOrNull { it.rows.isNotEmpty() } ?: return null
        val width = sheet.rows.maxOf { it.cells.size }
        return build(sheet, -1, List(width) { "Columna ${it + 1}" }, List(width) { ImportField.IGNORE })
    }

    private fun build(sheet: SheetTable, headerIndex: Int, columns: List<String>, mapping: List<ImportField>) =
        DetectedTable(sheet, headerIndex, columns, mapping)

    private fun key(header: String) = TextSearch.normalize(AuthorNames.clean(header)).trimEnd(':', '.')

    private fun fieldFor(header: String): ImportField {
        val key = key(header)
        return ImportField.entries.firstOrNull { f -> key.isNotEmpty() && f.headers.any { it.trimEnd('.') == key } } ?: ImportField.IGNORE
    }

    /** Si dos columnas parecen lo mismo, vale la que antes salga en la lista de títulos del campo. */
    private fun unique(mapping: List<ImportField>, headers: List<String>): List<ImportField> {
        val best = mapping.indices.groupBy { mapping[it] }.mapValues { (field, columns) ->
            columns.minBy { i -> field.headers.indexOfFirst { it.trimEnd('.') == key(headers[i]) } }
        }
        return mapping.mapIndexed { i, field -> if (best[field] == i) field else ImportField.IGNORE }
    }

    /** Goodreads mete la saga en el título: «Gideon the Ninth (The Locked Tomb #1)». */
    private val SERIES_IN_TITLE = Regex("(.+?)\\s*\\(([^()]+?),?\\s*#([\\d.,-]+)\\)")

    private enum class Shelf { READ, READING, WISHLIST, ABANDONED, OTHER }

    private fun shelf(raw: String): Shelf = when (raw.trim().lowercase()) {
        "read" -> Shelf.READ
        "currently-reading", "reading" -> Shelf.READING
        "to-read" -> Shelf.WISHLIST
        "did-not-finish", "dnf", "abandoned", "stopped-reading" -> Shelf.ABANDONED
        else -> Shelf.OTHER // las que crea cada persona
    }

    /** «Libros leidos 2025.xlsx» → 2025. En los Excel el año solo está en el nombre del fichero. */
    fun yearFromFileName(name: String): Int? = Regex("(?<!\\d)(19|20)\\d{2}(?!\\d)").find(name)?.value?.toInt()

    fun parse(
        table: DetectedTable,
        defaultYear: Int?,
        fileName: String,
        existing: List<BookEntity>,
        genres: List<String>,
        now: Long = System.currentTimeMillis()
    ): List<ImportRow> {
        val knownGenres = genres.associateBy { Genres.idFor(it) }
        val live = existing.filter { !it.isDeleted }
        val accepted = mutableListOf<BookEntity>()
        // Goodreads y BookWyrm dicen en qué estantería está cada libro. No tienen géneros y es
        // normal que falte la nota: avisar de eso en cada fila taparía los avisos que importan.
        val hasShelves = ImportField.SHELF in table.mapping
        // Calibre es un catálogo de ficheros y no dice qué has leído. Se trata como una estantería
        // propia: los puntuados pasan a «Leídos» y el resto a «Por leer», con un aviso.
        val isCalibre = !hasShelves && table.columns.map { key(it) }.let { "series_index" in it || "author_sort" in it || "title_sort" in it }
        val fromApp = hasShelves || isCalibre
        // Por dentro Calibre puntúa de 0 a 10 (media estrella es un 1). Se nota si algo pasa de 5.
        val ratingColumn = table.mapping.indexOf(ImportField.RATING)
        val outOfTen = isCalibre && ratingColumn >= 0 && table.sheet.rows.drop(table.headerIndex + 1).any { (decimal(it.cells.getOrNull(ratingColumn).orEmpty()) ?: 0.0) > 5 }

        return table.sheet.rows.drop(table.headerIndex + 1).mapNotNull { row ->
            fun cell(field: ImportField): String {
                val i = table.mapping.indexOf(field)
                return if (i < 0) "" else row.cells.getOrNull(i).orEmpty()
            }
            // Las hojas llevan la fórmula de las estrellas arrastrada hasta la fila 113: una fila
            // sin nada más está vacía de verdad.
            val hasData = table.mapping.indices.any {
                table.mapping[it] != ImportField.IGNORE && table.mapping[it] != ImportField.STARS && !row.cells.getOrNull(it).isNullOrBlank()
            }
            if (!hasData) return@mapNotNull null

            val warnings = mutableListOf<ImportWarning>()
            val rawTitle = AuthorNames.clean(cell(ImportField.TITLE))
            val inTitle = if (fromApp) SERIES_IN_TITLE.matchEntire(rawTitle)?.groupValues else null
            val title = inTitle?.get(1) ?: rawTitle
            if (title.isEmpty()) warnings += ImportWarning.NO_TITLE

            val authors = AuthorNames.parse(listOf(cell(ImportField.AUTHORS), cell(ImportField.MORE_AUTHORS)).filter { it.isNotBlank() }.joinToString(" & "))
            if (authors.authors.isEmpty()) warnings += ImportWarning.NO_AUTHOR
            if (authors.doubtful) warnings += ImportWarning.AUTHORS_DOUBTFUL

            val rawGenre = AuthorNames.clean(cell(ImportField.GENRE))
            val genre = if (rawGenre.isEmpty()) "" else knownGenres[Genres.idFor(rawGenre)] ?: rawGenre.also { warnings += ImportWarning.NEW_GENRE }
            if (genre.isEmpty() && !fromApp) warnings += ImportWarning.NO_GENRE

            val rawDate = AuthorNames.clean(cell(ImportField.READ_IN))
            val date = parseDate(rawDate)
            val year = date?.year ?: cell(ImportField.YEAR).trim().toIntOrNull()?.takeIf { it in 1900..2100 } ?: defaultYear
            val rawRating = cell(ImportField.RATING).trim().ifEmpty { cell(ImportField.STARS).trim() }
                .takeUnless { fromApp && decimal(it) == 0.0 }.orEmpty() // en Goodreads, 0 = sin puntuar

            val shelf = if (hasShelves) shelf(cell(ImportField.SHELF)) else if (isCalibre) Shelf.OTHER else Shelf.READ
            // De una estantería propia no se sabe si está leído: lo dicen la fecha o la nota.
            val isRead = shelf == Shelf.READ || shelf == Shelf.OTHER && (date != null || rawRating.isNotEmpty())
            if (shelf == Shelf.OTHER && !isRead) warnings += ImportWarning.OTHER_SHELF
            if (isRead) when {
                rawDate.isEmpty() -> warnings += ImportWarning.NO_MONTH
                date == null -> warnings += ImportWarning.BAD_DATE
            }
            if (isRead && year == null) warnings += ImportWarning.NO_YEAR

            val rating = if (outOfTen) decimal(rawRating)?.div(2)?.takeIf { it in 0.5..5.0 } else parseRating(rawRating)
            when {
                rawRating.isEmpty() -> if (!fromApp) warnings += ImportWarning.NO_RATING
                rating == null -> warnings += ImportWarning.BAD_RATING
            }

            // Lo que no se ha podido entender no se tira: se guarda en las notas tal cual venía.
            val notes = listOfNotNull(
                note(cell(ImportField.MORE_NOTES), fromApp),
                note(cell(ImportField.NOTES), fromApp),
                rawDate.takeIf { it.isNotEmpty() && date == null }?.let { "Leído en: $it" },
                rawRating.takeIf { it.isNotEmpty() && rating == null }?.let { "Puntuación: $it" }
            ).joinToString("\n")

            val book = BookEntity(
                id = stableId(title, authors.authors.firstOrNull()?.name.orEmpty(), year.takeIf { isRead }, date?.month.takeIf { isRead }),
                title = title,
                authors = authors.authors,
                genre = genre,
                isRead = isRead,
                progress = if (shelf == Shelf.READING) 0.0 else null,
                isAbandoned = shelf == Shelf.ABANDONED,
                startedAt = if (isRead || shelf == Shelf.READING || shelf == Shelf.ABANDONED) startDate(cell(ImportField.STARTED)) else null,
                format = BookFormat.keyFor(cell(ImportField.FORMAT)),
                tags = Tags.parse(cell(ImportField.TAGS)),
                loanedTo = AuthorNames.clean(cell(ImportField.LOANED)),
                language = MetadataText.language(cell(ImportField.LANGUAGE).substringBefore(',')),
                synopsis = note(cell(ImportField.SYNOPSIS), fromApp).orEmpty(),
                readYear = year.takeIf { isRead },
                readMonth = date?.month.takeIf { isRead },
                readDay = date?.day.takeIf { isRead },
                rating = rating.takeIf { isRead },
                notes = notes,
                isbn = IsbnUtils.normalize(cell(ImportField.ISBN)).takeIf { IsbnUtils.isIsbn(it) }.orEmpty(),
                publisher = AuthorNames.clean(cell(ImportField.PUBLISHER)),
                pages = cell(ImportField.PAGES).trim().toIntOrNull()?.takeIf { it > 0 },
                originalYear = cell(ImportField.ORIGINAL_YEAR).trim().toIntOrNull(),
                series = AuthorNames.clean(cell(ImportField.SERIES)).ifEmpty { inTitle?.get(2).orEmpty() },
                seriesNumber = AuthorNames.clean(cell(ImportField.SERIES_NUMBER)).takeUnless { cell(ImportField.SERIES).isBlank() && isCalibre }.orEmpty().removeSuffix(".0").ifEmpty { inTitle?.get(3).orEmpty() },
                importedFrom = "$fileName, fila ${row.number}",
                // Un milisegundo más por fila: a igual mes se conserva el orden del Excel.
                createdAt = now + row.number,
                updatedAt = now
            )

            if (title.isNotEmpty()) {
                val same = live.filter { sameWork(it, book) }
                when {
                    // Un libro por leer que ya está en la lista, como sea, no aporta nada.
                    !isRead && same.isNotEmpty() -> warnings += ImportWarning.DUPLICATE_EXISTING
                    // Si lo tienes a medias, la fila del Excel es ese mismo libro.
                    same.any { it.isReading || it.isRead && it.readYear == year } -> warnings += ImportWarning.DUPLICATE_EXISTING
                    accepted.any { sameWork(it, book) && it.readYear == book.readYear } -> warnings += ImportWarning.DUPLICATE_IN_FILE
                    same.any { it.isRead } -> warnings += ImportWarning.REREAD
                    same.any { it.isWishlist } -> warnings += ImportWarning.IN_WISHLIST
                }
                accepted += book
            }
            ImportRow(row.number, book, warnings)
        }
    }

    /** Las reseñas de internet vienen con etiquetas HTML; lo del Excel se deja tal cual. */
    private fun note(raw: String, fromWeb: Boolean): String? =
        (if (fromWeb) MetadataText.plain(raw) else raw).replace('\u00A0', ' ').trim().ifEmpty { null }

    private fun sameWork(a: BookEntity, b: BookEntity): Boolean =
        BookMatcher.titleKey(a.title) == BookMatcher.titleKey(b.title) &&
            (a.authors.isEmpty() || b.authors.isEmpty() || BookMatcher.shareAuthor(a.authors, b.authors))

    /**
     * El id sale de los propios datos. Así, si importas el mismo Excel en el móvil y en la tableta
     * antes de sincronizar, los dos crean el mismo libro y no dos copias.
     */
    fun stableId(title: String, author: String, year: Int?, month: Int?): String =
        UUID.nameUUIDFromBytes("mislibros|${BookMatcher.titleKey(title)}|${BookMatcher.titleKey(author)}|$year|$month".toByteArray()).toString()

    /** Primera fecha completa de «2025/01/02-2025/02/01», en milisegundos. */
    internal fun startDate(raw: String): Long? {
        val (y, m, d) = Regex("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})").find(raw)?.destructured ?: return null
        return try {
            LocalDate.of(y.toInt(), m.toInt(), d.toInt()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        } catch (_: DateTimeException) {
            null
        }
    }

    data class ReadDate(val year: Int?, val month: Int?, val day: Int?)

    /** Entiende «Marzo», «mar.», «3», «Marzo 2025», «2025-03-14», «14/03/2025» y «03/2025». */
    fun parseDate(raw: String): ReadDate? {
        val text = TextSearch.normalize(raw).trim()
        if (text.isEmpty()) return null
        Regex("(\\d{4})[-/.](\\d{1,2})(?:[-/.](\\d{1,2}))?.*").matchEntire(text)?.destructured?.let { (y, m, d) ->
            return valid(y.toInt(), m.toInt(), d.toIntOrNull())
        }
        Regex("(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{4})").matchEntire(text)?.destructured?.let { (d, m, y) ->
            return valid(y.toInt(), m.toInt(), d.toInt())
        }
        Regex("(\\d{1,2})[-/.](\\d{4})").matchEntire(text)?.destructured?.let { (m, y) -> return valid(y.toInt(), m.toInt(), null) }
        text.toIntOrNull()?.let { return if (it in 1..12) ReadDate(null, it, null) else null }

        val words = text.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() && it != "de" }
        val month = words.firstNotNullOfOrNull { w ->
            BookLists.MONTHS.indexOfFirst { w.length >= 3 && w.all(Char::isLetter) && TextSearch.normalize(it).startsWith(w) }.takeIf { it >= 0 }
        } ?: return null
        val numbers = words.mapNotNull { it.toIntOrNull() }
        // Si sobra alguna palabra («Marzo o abril») no se elige por las buenas.
        if (words.size != numbers.size + 1) return null
        return valid(numbers.firstOrNull { it in 1900..2100 }, month + 1, numbers.firstOrNull { it in 1..31 })
    }

    private fun valid(year: Int?, month: Int, day: Int?): ReadDate? =
        if (month in 1..12 && (day == null || day in 1..31) && (year == null || year in 1900..2100)) ReadDate(year, month, day) else null

    /** Una hoja guardada con Excel en español trae «4,5» aunque el fichero venga de Calibre o Goodreads. */
    private fun decimal(raw: String): Double? = raw.trim().replace(',', '.').toDoubleOrNull()

    /** Entiende «4», «4.5», «4,5», «4/5» y «⭐⭐⭐⭐». Fuera de 0,5-5 devuelve null. */
    fun parseRating(raw: String): Double? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val stars = text.count { it == '⭐' || it == '★' }
        if (stars > 0) return stars.toDouble().takeIf { it <= 5 }
        return decimal(text.removeSuffix("/5"))?.takeIf { it in 0.5..5.0 }
    }
}
