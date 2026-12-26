// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.metadata

import com.ferlagod.mislibros.util.IsbnUtils
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

/** Open Library (Internet Archive). Muy grande, aunque con pocas sinopsis en español. */
class OpenLibrarySource(private val http: CatalogHttp) : MetadataSource {

    override val id = SourceId.OPEN_LIBRARY

    override suspend fun search(query: String) = parseSearch(http.getText(searchUrl(query)))

    override suspend fun byIsbn(isbn: String) = parseSearch(http.getText(searchUrl("isbn:$isbn"))).map { it.copy(isbn = isbn) }

    private fun searchUrl(query: String) = "$BASE/search.json".toHttpUrl().newBuilder()
        .addQueryParameter("q", query)
        // Con lang=es, si hay edición en español es la que devuelve en «editions».
        .addQueryParameter("lang", "es")
        .addQueryParameter("limit", "15")
        .addQueryParameter(
            "fields",
            "key,title,author_name,first_publish_year,cover_i,editions,editions.key,editions.title,editions.language," +
                "editions.isbn,editions.publisher,editions.publish_date,editions.cover_i"
        ).build().toString()

    /** La clave es «/works/OL1W|/books/OL2M»: la obra tiene la sinopsis y la edición, las páginas. */
    override suspend fun details(key: String): BookCandidate? {
        val (work, edition) = key.split('|').let { it[0] to it.getOrNull(1).orEmpty() }
        val fromEdition = if (EDITION_KEY.matches(edition)) optional { parseEdition(http.getText("$BASE$edition.json"), key) } else null
        val fromWork = if (WORK_KEY.matches(work)) optional { parseWork(http.getText("$BASE$work.json"), key) } else null
        return if (fromEdition != null && fromWork != null) fromEdition.mergedWith(fromWork) else fromEdition ?: fromWork
    }

    /** Si falla una de las dos peticiones, la otra sigue valiendo. */
    private suspend fun <T> optional(block: suspend () -> T): T? = try {
        block()
    } catch (_: java.io.IOException) {
        null
    }

    internal fun parseSearch(json: String): List<BookCandidate> = JSONObject(json).optJSONArray("docs").objects().mapNotNull { doc ->
        val edition = doc.optJSONObject("editions")?.optJSONArray("docs").objects().firstOrNull()
        val title = edition?.text("title").orEmpty().ifEmpty { doc.text("title") }
        if (title.isEmpty() || doc.text("key").isEmpty()) return@mapNotNull null
        val covers = listOfNotNull(edition?.number("cover_i"), doc.number("cover_i")).distinct()
        BookCandidate(
            refs = listOf(SourceRef(id, doc.text("key") + "|" + edition?.text("key").orEmpty())),
            title = title,
            authors = doc.optJSONArray("author_name").strings().distinct().take(6),
            editionYear = edition?.optJSONArray("publish_date").strings().firstNotNullOfOrNull { MetadataText.year(it) },
            originalYear = doc.number("first_publish_year"),
            isbn = bestIsbn(edition?.optJSONArray("isbn").strings()),
            publisher = edition?.optJSONArray("publisher").strings().firstOrNull().orEmpty(),
            language = edition?.optJSONArray("language").strings().firstOrNull()?.let { MetadataText.language(it) }.orEmpty(),
            coverUrls = covers.map { coverUrl(it) }
        )
    }

    internal fun parseEdition(json: String, key: String): BookCandidate {
        val o = JSONObject(json)
        return BookCandidate(
            refs = listOf(SourceRef(id, key)),
            title = o.text("title"),
            editionYear = MetadataText.year(o.text("publish_date")),
            isbn = bestIsbn(o.optJSONArray("isbn_13").strings() + o.optJSONArray("isbn_10").strings()),
            publisher = o.optJSONArray("publishers").strings().firstOrNull().orEmpty(),
            pages = o.number("number_of_pages"),
            language = o.optJSONArray("languages").objects().firstOrNull()?.let { MetadataText.language(it.text("key")) }.orEmpty(),
            synopsis = description(o),
            coverUrls = covers(o)
        )
    }

    internal fun parseWork(json: String, key: String): BookCandidate {
        val o = JSONObject(json)
        return BookCandidate(
            refs = listOf(SourceRef(id, key)),
            title = o.text("title"),
            originalYear = MetadataText.year(o.text("first_publish_date")),
            synopsis = description(o),
            coverUrls = covers(o)
        )
    }

    /** Unas veces es un texto y otras un objeto {type, value}. */
    private fun description(o: JSONObject): String =
        MetadataText.plain(o.optJSONObject("description")?.text("value") ?: o.text("description"))

    private fun covers(o: JSONObject) = o.optJSONArray("covers").strings().mapNotNull { it.toIntOrNull() }.filter { it > 0 }.take(2).map { coverUrl(it) }

    // default=false: si no hay imagen responde 404 en vez de mandar un píxel en blanco.
    private fun coverUrl(id: Int) = "https://covers.openlibrary.org/b/id/$id-L.jpg?default=false"

    private companion object {
        const val BASE = "https://openlibrary.org"
        val WORK_KEY = Regex("/works/OL\\d+W")
        val EDITION_KEY = Regex("/books/OL\\d+M")

        fun bestIsbn(all: List<String>): String {
            val valid = all.map { IsbnUtils.normalize(it) }.filter { IsbnUtils.hasValidChecksum(it) }
            return valid.firstOrNull { it.length == 13 } ?: valid.firstOrNull().orEmpty()
        }
    }
}
