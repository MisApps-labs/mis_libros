// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.metadata

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

/**
 * La tienda de libros de Apple en España. No pide clave, y tiene portadas grandes y sinopsis en
 * español. Son ebooks: no dice páginas, ni editorial, ni idioma.
 */
class AppleBooksSource(private val http: CatalogHttp) : MetadataSource {

    override val id = SourceId.APPLE_BOOKS

    override suspend fun search(query: String) = parse(http.getText(url("search", "term" to query, "entity" to "ebook", "limit" to "10")))

    override suspend fun byIsbn(isbn: String) = parse(http.getText(url("lookup", "isbn" to isbn))).map { it.copy(isbn = isbn) }

    override suspend fun details(key: String): BookCandidate? =
        if (TRACK_ID.matches(key)) parse(http.getText(url("lookup", "id" to key))).firstOrNull() else null

    private fun url(path: String, vararg params: Pair<String, String>) = "$BASE/$path".toHttpUrl().newBuilder()
        .apply { params.forEach { (name, value) -> addQueryParameter(name, value) } }
        .addQueryParameter("country", "es").build().toString()

    internal fun parse(json: String): List<BookCandidate> = JSONObject(json).optJSONArray("results").objects().mapNotNull { r ->
        if (r.text("kind") != "ebook") return@mapNotNull null
        BookCandidate(
            refs = listOf(SourceRef(id, r.text("trackId").ifEmpty { return@mapNotNull null })),
            title = r.text("trackName").ifEmpty { return@mapNotNull null },
            authors = r.text("artistName").split(Regex(",| & ")).map { it.trim() }.filter { it.isNotEmpty() }.take(6),
            synopsis = MetadataText.plain(r.text("description")),
            // El tamaño va en el nombre del fichero: se pide uno mayor que la miniatura.
            coverUrls = listOf(r.text("artworkUrl100").replace("/100x100bb", "/800x800bb")).filter { it.startsWith("https://") }
        )
    }

    private companion object {
        const val BASE = "https://itunes.apple.com"
        val TRACK_ID = Regex("\\d{1,20}")
    }
}
