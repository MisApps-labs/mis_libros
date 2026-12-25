// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.sync

import com.ferlagod.mislibros.data.local.converter.Converters
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.entity.GenreEntity
import com.ferlagod.mislibros.data.local.entity.GoalEntity
import com.ferlagod.mislibros.data.local.model.SyncStatus
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Lo que hay en un fichero del servidor: algo vivo o la marca de que se borró. */
sealed interface RemoteRecord<out T> {
    data class Live<T>(val entity: T) : RemoteRecord<T>
    data class Tombstone(val deletedAt: Long) : RemoteRecord<Nothing>
}

/**
 * Convierte libros y géneros en JSON y al revés. El formato está explicado en docs/SYNC_FORMAT.md.
 *
 * A diferencia de Mis Notas, aquí NO se cifra: la idea es que cualquiera pueda abrir la carpeta
 * de Nextcloud y leer su historial sin la app.
 */
object RemoteCodec {

    const val FORMAT = "mislibros"
    const val VERSION = 1
    const val TYPE_BOOK = "book"
    const val TYPE_GENRE = "genre"
    const val TYPE_GOALS = "goals"
    private const val GOALS_ID = "objetivos"
    private val WITH_PROGRESS = setOf("reading", "abandoned")
    private val NOT_READ = WITH_PROGRESS + "wishlist"

    fun encodeBook(book: BookEntity): String = bookToJson(book).toString(2)

    fun bookToJson(b: BookEntity): JSONObject = header(TYPE_BOOK, b.id).apply {
        put("title", b.title)
        put("authors", Converters.authorsToJson(b.authors))
        put("genre", b.genre)
        put("status", if (b.isRead) "read" else if (b.isAbandoned) "abandoned" else if (b.isReading) "reading" else "wishlist")
        if (!b.isRead) putOpt("progress", b.progress)
        putOpt("startedAt", b.startedAt)
        putOpt("readYear", b.readYear)
        putOpt("readMonth", b.readMonth)
        putOpt("readDay", b.readDay)
        putOpt("rating", b.rating)
        put("notes", b.notes)
        put("isbn", b.isbn)
        put("synopsis", b.synopsis)
        put("publisher", b.publisher)
        putOpt("originalYear", b.originalYear)
        putOpt("pages", b.pages)
        put("language", b.language)
        put("series", b.series)
        put("seriesNumber", b.seriesNumber)
        putOpt("cover", b.coverId)
        // Lo que casi ningún libro tiene solo se escribe si está: el fichero se lee mejor.
        if (b.format.isNotEmpty()) put("edition", b.format)
        if (b.loanedTo.isNotEmpty()) put("loanedTo", b.loanedTo)
        if (b.tags.isNotEmpty()) put("tags", JSONArray(b.tags))
        if (b.quotes.isNotEmpty()) put("quotes", Converters.quotesToJson(b.quotes))
        put("priority", b.priority)
        put("sourceUrl", b.sourceUrl)
        put("importedFrom", b.importedFrom)
        if (b.conflictNote.isNotEmpty()) put("conflictNote", b.conflictNote)
        put("trashed", b.isDeleted)
        put("createdAt", b.createdAt)
        put("updatedAt", b.updatedAt)
    }

    /** @throws JSONException o IllegalArgumentException si el fichero no se puede usar. */
    fun decodeBook(text: String, expectedId: String): RemoteRecord<BookEntity> {
        val json = open(text, TYPE_BOOK, expectedId)
        tombstone(json)?.let { return it }
        val status = json.optString("status", "read")
        return RemoteRecord.Live(
            BookEntity(
                id = expectedId,
                title = json.getString("title"),
                authors = Converters.authorsFromJson(json.optJSONArray("authors")),
                genre = json.optString("genre"),
                isRead = status !in NOT_READ,
                isAbandoned = status == "abandoned",
                // Leyendo sin porcentaje es un 0 %; abandonado sin porcentaje es que no se apuntó.
                progress = json.optDouble("progress").takeIf { status in WITH_PROGRESS && !it.isNaN() }?.coerceIn(0.0, 100.0)
                    ?: if (status == "reading") 0.0 else null,
                startedAt = json.optLong("startedAt").takeIf { it > 0 },
                format = json.optString("edition"),
                loanedTo = json.optString("loanedTo"),
                tags = Converters.tagsFromJson(json.optJSONArray("tags")),
                quotes = Converters.quotesFromJson(json.optJSONArray("quotes")),
                readYear = json.int("readYear"),
                readMonth = json.int("readMonth")?.takeIf { it in 1..12 },
                readDay = json.int("readDay")?.takeIf { it in 1..31 },
                rating = json.optDouble("rating").takeIf { !it.isNaN() && it in 0.0..5.0 },
                notes = json.optString("notes"),
                isbn = json.optString("isbn"),
                synopsis = json.optString("synopsis"),
                publisher = json.optString("publisher"),
                originalYear = json.int("originalYear"),
                pages = json.int("pages"),
                language = json.optString("language"),
                series = json.optString("series"),
                seriesNumber = json.optString("seriesNumber"),
                // El id acaba siendo el nombre de un fichero: solo se aceptan caracteres seguros.
                coverId = json.optString("cover").takeIf { it.matches(SAFE_ID) },
                priority = json.optInt("priority").coerceIn(0, 2),
                sourceUrl = json.optString("sourceUrl"),
                importedFrom = json.optString("importedFrom"),
                conflictNote = json.optString("conflictNote"),
                isDeleted = json.optBoolean("trashed"),
                createdAt = json.optLong("createdAt"),
                updatedAt = json.optLong("updatedAt"),
                syncStatus = SyncStatus.SYNCED
            )
        )
    }

    fun encodeGenre(g: GenreEntity): String = header(TYPE_GENRE, g.id)
        .put("name", g.name).put("position", g.position).put("updatedAt", g.updatedAt).toString(2)

    fun decodeGenre(text: String, expectedId: String): RemoteRecord<GenreEntity> {
        val json = open(text, TYPE_GENRE, expectedId)
        tombstone(json)?.let { return it }
        return RemoteRecord.Live(
            GenreEntity(expectedId, json.getString("name"), json.optInt("position"), json.optLong("updatedAt"), SyncStatus.SYNCED)
        )
    }

    /** Los objetivos van todos en un fichero: son unos pocos números. */
    fun encodeGoals(goals: List<GoalEntity>): String = header(TYPE_GOALS, GOALS_ID).put("goals", goalsToJson(goals)).toString(2)

    fun decodeGoals(text: String): List<GoalEntity> = goalsFromJson(open(text, TYPE_GOALS, GOALS_ID).getJSONObject("goals"))

    fun goalsToJson(goals: List<GoalEntity>): JSONObject = JSONObject().apply {
        goals.sortedBy { it.year }.forEach { put(it.year.toString(), JSONObject().put("books", it.books).put("updatedAt", it.updatedAt)) }
    }

    fun goalsFromJson(json: JSONObject?): List<GoalEntity> = json?.keys()?.asSequence()?.mapNotNull { year ->
        val g = json.optJSONObject(year) ?: return@mapNotNull null
        GoalEntity(year.toIntOrNull()?.takeIf { it in 1900..2100 } ?: return@mapNotNull null, g.optInt("books").coerceIn(0, 9999), g.optLong("updatedAt"))
    }?.toList().orEmpty()

    fun encodeTombstone(type: String, id: String, deletedAt: Long): String =
        header(type, id).put("deleted", true).put("deletedAt", deletedAt).toString(2)

    private fun header(type: String, id: String) =
        JSONObject().put("format", FORMAT).put("version", VERSION).put("type", type).put("id", id)

    private fun open(text: String, type: String, expectedId: String): JSONObject {
        // El id acaba en nombres de fichero y direcciones: «../foo» escribiría fuera de la carpeta.
        require(expectedId.matches(SAFE_ID)) { "Identificador no válido" }
        val json = JSONObject(text)
        require(json.optString("format") == FORMAT) { "No es un fichero de Mis Libros" }
        // Un fichero de una versión futura no se toca: podría tener datos que aquí se perderían.
        require(json.optInt("version") in 1..VERSION) { "Versión de formato no compatible" }
        require(json.optString("type") == type && json.optString("id") == expectedId) { "El contenido no corresponde al fichero" }
        return json
    }

    private fun tombstone(json: JSONObject): RemoteRecord.Tombstone? =
        if (json.optBoolean("deleted")) RemoteRecord.Tombstone(json.optLong("deletedAt")) else null

    private fun JSONObject.int(name: String): Int? = if (isNull(name)) null else optInt(name, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE }

    private val SAFE_ID = Regex("[A-Za-z0-9_-]{1,80}")
}
