// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.metadata

import com.ferlagod.mislibros.util.IsbnUtils
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

/**
 * Un servidor de BookWyrm (la red social libre de lectura). No hace falta cuenta para buscar.
 * Por defecto se usa lectura.social, que es en español y por eso suele tener las sinopsis traducidas.
 */
class BookWyrmSource(private val http: CatalogHttp, private val host: String = DEFAULT_HOST) : MetadataSource {

    override val id = SourceId.BOOKWYRM
    private val base = "https://$host"

    override suspend fun search(query: String): List<BookCandidate> =
        parseSearch(http.getText("$base/search.json".toHttpUrl().newBuilder().addQueryParameter("q", query).build().toString()))

    override suspend fun byIsbn(isbn: String): List<BookCandidate> =
        parseSearch(http.getText("$base/isbn/$isbn.json")).map { it.copy(isbn = isbn) }

    override suspend fun details(key: String): BookCandidate? {
        if (!isOwn(key)) return null
        return parseBook(http.getText("$key.json"), key)
    }

    internal fun parseSearch(json: String): List<BookCandidate> = org.json.JSONArray(json).objects().mapNotNull { r ->
        val key = r.text("key")
        val title = r.text("title")
        if (title.isEmpty() || !isOwn(key)) return@mapNotNull null
        BookCandidate(
            refs = listOf(SourceRef(id, key)),
            title = title,
            authors = r.text("author").split(',').map { it.trim() }.filter { it.isNotEmpty() },
            editionYear = r.number("year"),
            coverUrls = coverUrls(r.text("cover"))
        )
    }

    internal fun parseBook(json: String, key: String): BookCandidate {
        val o = JSONObject(json)
        val subtitle = o.text("subtitle")
        return BookCandidate(
            refs = listOf(SourceRef(id, key)),
            title = if (subtitle.isEmpty()) o.text("title") else "${o.text("title")}: $subtitle",
            // Los autores vienen como enlaces; el nombre ya lo dio la búsqueda.
            editionYear = MetadataText.year(o.text("publishedDate")),
            originalYear = MetadataText.year(o.text("firstPublishedDate")),
            isbn = listOf(o.text("isbn13"), o.text("isbn10")).map { IsbnUtils.normalize(it) }.firstOrNull { IsbnUtils.isIsbn(it) }.orEmpty(),
            publisher = o.optJSONArray("publishers").strings().firstOrNull().orEmpty(),
            pages = o.number("pages"),
            language = o.optJSONArray("languages").strings().firstOrNull()?.let { MetadataText.language(it) }.orEmpty(),
            series = o.text("series"),
            seriesNumber = o.text("seriesNumber"),
            synopsis = MetadataText.plain(o.text("description")),
            coverUrls = coverUrls(o.optJSONObject("cover")?.text("url").orEmpty())
        )
    }

    private fun coverUrls(raw: String): List<String> = if (raw.startsWith("https://")) listOf(raw) else emptyList()

    /** Solo se siguen enlaces a libros de este mismo servidor. */
    private fun isOwn(key: String): Boolean {
        val url = key.toHttpUrlOrNull() ?: return false
        return url.isHttps && url.host == base.toHttpUrl().host && url.pathSegments.firstOrNull() == "book"
    }

    companion object {
        const val DEFAULT_HOST = "lectura.social"

        /** «https://Lectura.social/» → «lectura.social». null si no parece un servidor. */
        fun cleanHost(raw: String): String? {
            val host = raw.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/')
            return host.takeIf { it.matches(Regex("[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+")) }
        }
    }
}
