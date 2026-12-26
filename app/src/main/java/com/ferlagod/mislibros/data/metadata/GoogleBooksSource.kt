// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.metadata

import com.ferlagod.mislibros.BuildConfig
import com.ferlagod.mislibros.util.IsbnUtils
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

/**
 * Google Books. Muchas ediciones y sinopsis en español, pero sin clave rechaza las consultas.
 *
 * La clave no está en el repositorio: se lee de `local.properties` al compilar. Si falta, la app
 * funciona igual y este catálogo no aparece.
 */
class GoogleBooksSource(private val http: CatalogHttp, private val key: String = BuildConfig.GOOGLE_BOOKS_KEY) : MetadataSource {

    override val id = SourceId.GOOGLE_BOOKS

    // En una cabecera y no en la dirección, que es lo que suele acabar en los registros.
    private val headers = mapOf("X-goog-api-key" to key)

    override suspend fun search(query: String) = parseSearch(http.getText(searchUrl(query), headers))

    override suspend fun byIsbn(isbn: String) = parseSearch(http.getText(searchUrl("isbn:$isbn"), headers)).map { it.copy(isbn = isbn) }

    override suspend fun details(key: String): BookCandidate? =
        if (VOLUME_ID.matches(key)) parseVolume(JSONObject(http.getText("$BASE/$key?country=ES", headers))) else null

    private fun searchUrl(query: String) = BASE.toHttpUrl().newBuilder()
        .addQueryParameter("q", query).addQueryParameter("maxResults", "15")
        .addQueryParameter("printType", "books").addQueryParameter("country", "ES").build().toString()

    internal fun parseSearch(json: String): List<BookCandidate> = JSONObject(json).optJSONArray("items").objects().mapNotNull { parseVolume(it) }

    private fun parseVolume(volume: JSONObject): BookCandidate? {
        val info = volume.optJSONObject("volumeInfo") ?: return null
        val key = volume.text("id").ifEmpty { return null }
        val title = info.text("title").ifEmpty { return null }
        val subtitle = info.text("subtitle")
        val isbns = info.optJSONArray("industryIdentifiers").objects().map { IsbnUtils.normalize(it.text("identifier")) }.filter { IsbnUtils.hasValidChecksum(it) }
        val images = info.optJSONObject("imageLinks")
        return BookCandidate(
            refs = listOf(SourceRef(id, key)),
            title = if (subtitle.isEmpty()) title else "$title: $subtitle",
            authors = info.optJSONArray("authors").strings().distinct().take(6),
            editionYear = MetadataText.year(info.text("publishedDate")),
            isbn = isbns.firstOrNull { it.length == 13 } ?: isbns.firstOrNull().orEmpty(),
            publisher = info.text("publisher"),
            pages = info.number("pageCount"),
            language = MetadataText.language(info.text("language").substringBefore('-')),
            synopsis = MetadataText.plain(info.text("description")),
            // La más grande que haya, sin la esquina doblada que Google dibuja encima.
            coverUrls = listOfNotNull(
                listOf("large", "medium", "small", "thumbnail").firstNotNullOfOrNull { size -> images?.text(size)?.ifEmpty { null } }
                    ?.replace("http://", "https://")?.replace("&edge=curl", "")
            )
        )
    }

    companion object {
        val available: Boolean get() = BuildConfig.GOOGLE_BOOKS_KEY.isNotEmpty()
        private const val BASE = "https://www.googleapis.com/books/v1/volumes"
        private val VOLUME_ID = Regex("[A-Za-z0-9_-]{6,20}")
    }
}
