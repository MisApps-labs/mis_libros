// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.export

import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.entity.GoalEntity
import com.ferlagod.mislibros.data.local.model.BookFormat
import com.ferlagod.mislibros.data.local.model.ReadingProgress
import com.ferlagod.mislibros.data.local.model.inOrder
import com.ferlagod.mislibros.data.local.model.names
import com.ferlagod.mislibros.data.sync.RemoteCodec
import com.ferlagod.mislibros.util.TextSearch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Listados para leer sin la app: Markdown para personas, CSV para hojas de cálculo y JSON con
 * todo. No llevan la fecha de creación a propósito: si no cambias nada, el texto sale idéntico y
 * no hace falta volver a subirlo.
 */
object BookLists {

    const val READ_FILE = "Libros leídos.md"
    const val WISHLIST_FILE = "Por leer.md"

    val MONTHS = listOf(
        "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
        "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"
    )

    fun monthName(month: Int?): String = month?.let { MONTHS.getOrNull(it - 1) }.orEmpty()

    /** "4,5" y "4", sin decimales que no aportan nada. */
    fun ratingText(rating: Double?): String = when {
        rating == null -> ""
        rating % 1.0 == 0.0 -> rating.toInt().toString()
        else -> rating.toString().replace('.', ',')
    }

    /** Los mismos nombres que en la app. Al importar, [BookFormat.keyFor] los reconoce. */
    fun formatName(key: String): String = when (BookFormat.fromKey(key)) {
        BookFormat.PAPER -> "Papel"
        BookFormat.EBOOK -> "Libro electrónico"
        BookFormat.AUDIO -> "Audiolibro"
        BookFormat.COMIC -> "Cómic o manga"
        BookFormat.LIBRARY -> "De la biblioteca"
        null -> key // escrito a mano en el JSON
    }

    /** Del más reciente al más antiguo; los que no tienen fecha, al final. */
    val BY_DATE: Comparator<BookEntity> = compareByDescending<BookEntity> { it.readYear ?: 0 }
        .thenByDescending { it.readMonth ?: 0 }
        .thenByDescending { it.readDay ?: 0 }
        .thenByDescending { it.createdAt }
        .thenBy { TextSearch.normalize(it.title) }

    fun readMarkdown(books: List<BookEntity>): String = buildString {
        appendLine("# Libros leídos").appendLine()
        val read = books.filter { it.isRead && !it.isDeleted }.sortedWith(BY_DATE)
        val extra = EXTRA.filter { (_, value) -> read.any { value(it).isNotEmpty() } }
        if (read.isEmpty()) appendLine("Todavía no hay ninguno.").appendLine()
        read.groupBy { it.readYear }.forEach { (year, list) ->
            appendLine("## ${year ?: "Sin fecha"} (${list.size})").appendLine()
            appendLine((listOf("Título", "Autores", "Género", "Leído en", "Punt.", "Notas") + extra.map { it.first }).joinToString(" | ", "| ", " |"))
            appendLine("|---".repeat(6 + extra.size) + "|")
            list.forEach { b ->
                val row = listOf(fullTitle(b), b.authors.names(), b.genre, dateText(b), ratingText(b.rating), b.notes) + extra.map { it.second(b) }
                appendLine(row.joinToString(" | ", "| ", " |") { cell(it) })
            }
            appendLine()
        }
        val abandoned = books.filter { it.isAbandoned && !it.isDeleted }.sortedBy { TextSearch.normalize(it.title) }
        if (abandoned.isNotEmpty()) {
            appendLine("# Abandonados").appendLine()
            abandoned.forEach { b ->
                append("- ").append(nameLine(b))
                if (b.progress != null) append(" · ").append(ReadingProgress.percent(b.progress)).append(" %")
                if (b.notes.isNotBlank()) append(" · ").append(oneLine(b.notes))
                appendLine()
            }
            appendLine()
        }
        val quoted = books.filter { it.quotes.isNotEmpty() && !it.isDeleted }.sortedBy { TextSearch.normalize(it.title) }
        if (quoted.isNotEmpty()) appendLine("# Citas").appendLine()
        quoted.forEach { b ->
            appendLine("## ${oneLine(fullTitle(b))}").appendLine()
            b.quotes.inOrder().forEach { q ->
                q.text.lines().forEach { appendLine("> $it") }
                if (q.page != null) appendLine(">").appendLine("> — pág. ${q.page}")
                appendLine()
            }
        }
    }

    /** Columnas que solo salen si algún libro las usa: la mayoría de la gente no las necesita. */
    private val EXTRA: List<Pair<String, (BookEntity) -> String>> = listOf(
        "Formato" to { formatName(it.format) },
        "Etiquetas" to { it.tags.joinToString(", ") },
        "Prestado a" to { it.loanedTo }
    )

    private fun nameLine(b: BookEntity) = "**${oneLine(fullTitle(b))}**" + if (b.authors.isEmpty()) "" else " — ${oneLine(b.authors.names())}"

    fun wishlistMarkdown(books: List<BookEntity>): String = buildString {
        val reading = books.filter { it.isReading && !it.isDeleted }.sortedBy { TextSearch.normalize(it.title) }
        if (reading.isNotEmpty()) {
            appendLine("# Leyendo").appendLine()
            reading.forEach { b ->
                append("- ").append(nameLine(b)).append(" · ").append(ReadingProgress.percent(b.progress)).appendLine(" %")
            }
            appendLine()
        }
        appendLine("# Por leer").appendLine()
        val pending = books.filter { it.isWishlist && !it.isDeleted }.sortedWith(compareByDescending<BookEntity> { it.priority }.thenBy { it.title })
        if (pending.isEmpty()) appendLine("Todavía no hay ninguno.")
        pending.forEach { b ->
            append("- [ ] ").append(nameLine(b))
            when (b.priority) { 1 -> append(" · prioridad alta"); 2 -> append(" · el siguiente") }
            if (b.tags.isNotEmpty()) append(" · ").append(b.tags.joinToString(" ") { "#" + it.replace(' ', '-') })
            if (b.sourceUrl.isNotBlank()) append(" · ").append(oneLine(b.sourceUrl))
            if (b.notes.isNotBlank()) append(" · ").append(oneLine(b.notes))
            appendLine()
        }
    }

    /** Las mismas columnas que el Excel, más el año. Este CSV se puede volver a importar. */
    fun csv(books: List<BookEntity>): String = buildString {
        append('\uFEFF') // marca UTF-8: sin ella Excel muestra mal las tildes
        appendLine("Título;Autores;Género;Año;Leído en;Punt. (1-5);Notas;ISBN;Editorial;Páginas;Saga;Nº saga;Formato;Etiquetas;Prestado a")
        books.filter { it.isRead && !it.isDeleted }.sortedWith(BY_DATE.reversed()).forEach { b ->
            appendLine(
                listOf(
                    b.title, b.authors.joinToString(" & ") { it.name }, b.genre, b.readYear?.toString().orEmpty(),
                    monthName(b.readMonth), ratingText(b.rating), b.notes, b.isbn, b.publisher,
                    b.pages?.toString().orEmpty(), b.series, b.seriesNumber,
                    formatName(b.format), b.tags.joinToString(", "), b.loanedTo
                ).joinToString(";") { csvCell(it) }
            )
        }
    }

    fun fullJson(books: List<BookEntity>, genres: List<String>, goals: List<GoalEntity> = emptyList()): String = JSONObject()
        .put("format", "mislibros-export").put("version", 1)
        .put("genres", JSONArray(genres))
        .put("goals", RemoteCodec.goalsToJson(goals))
        .put("books", JSONArray().apply { books.forEach { put(RemoteCodec.bookToJson(it)) } })
        .toString(2)

    private fun fullTitle(b: BookEntity) = if (b.series.isBlank()) b.title else
        "${b.title} (${b.series}${if (b.seriesNumber.isBlank()) "" else " #${b.seriesNumber}"})"

    fun dateText(b: BookEntity): String = listOfNotNull(b.readDay?.toString(), monthName(b.readMonth).ifEmpty { null }).joinToString(" ")

    private fun oneLine(s: String) = s.replace(Regex("\\s*\\n\\s*"), " ").trim()

    /** Una barra vertical rompería la tabla, y un salto de línea también. */
    private fun cell(s: String) = s.trim().replace("|", "\\|").replace(Regex("\\r?\\n"), "<br>")

    private fun csvCell(s: String): String {
        // Excel ejecuta como fórmula lo que empieza por = + - @. Un espacio delante lo evita.
        val safe = if (s.firstOrNull() in listOf('=', '+', '-', '@')) " $s" else s
        return if (safe.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}
