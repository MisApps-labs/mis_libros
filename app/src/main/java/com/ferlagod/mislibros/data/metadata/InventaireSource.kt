// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

// Basado en InventaireClient de Rocinante (mismo autor y misma licencia).

package com.ferlagod.mislibros.data.metadata

import com.ferlagod.mislibros.util.IsbnUtils
import java.io.IOException
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONException
import org.json.JSONObject

/**
 * Inventaire: datos libres enlazados con Wikidata. No tiene sinopsis, pero sí buenas sagas.
 *
 * Allí cada cosa es una ficha con un código («wd:Q457608») y sus propiedades también lo son
 * («wdt:P50» = autor). Por eso hacen falta varias peticiones para saber cómo se llama el autor.
 */
class InventaireSource(
    private val http: CatalogHttp,
    private val base: String = BASE,
    private val extraMs: Long = EXTRA_MS
) : MetadataSource {

    override val id = SourceId.INVENTAIRE

    override suspend fun search(query: String): List<BookCandidate> {
        val url = "$base/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("types", "work").addQueryParameter("search", query)
            .addQueryParameter("lang", "es").addQueryParameter("limit", "10").build()
        val found = parseSearch(http.getText(url.toString()))
        if (found.isEmpty()) return found
        // La búsqueda no dice el autor. Se pide el de todos los resultados de una vez.
        var works = emptyMap<String, JSONObject>()
        var names = emptyMap<String, String>()
        extra {
            works = entities(found.map { it.refs[0].key })
            names = labels(works.values.flatMap { it.claims(AUTHOR) })
        }
        return found.map { c -> works[c.refs[0].key]?.let { work -> c.copy(authors = work.authors(names), originalYear = work.year()) } ?: c }
    }

    /**
     * Datos que completan lo que ya se tiene. La primera vez que alguien pide una ficha, Inventaire
     * la trae de Wikidata y puede tardar más de 20 segundos: sin este límite se perdía todo.
     */
    private suspend fun <T> extra(block: suspend () -> T): T? = try {
        withTimeoutOrNull(extraMs) { block() }
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    override suspend fun byIsbn(isbn: String): List<BookCandidate> = listOfNotNull(details("isbn:$isbn"))

    override suspend fun details(key: String): BookCandidate? {
        if (!SAFE_URI.matches(key)) return null
        val entity = entities(listOf(key)).values.firstOrNull() ?: return null
        val isEdition = entity.text("type") == "edition"
        val work = if (isEdition) entity.claims(WORK).firstOrNull()?.let { extra { entities(listOf(it)).values.firstOrNull() } } else entity
        val authors = work?.claims(AUTHOR).orEmpty()
        val series = work?.claims(SERIES)?.firstOrNull()
        val publisher = if (isEdition) entity.claims(PUBLISHER).firstOrNull() else null
        val names = extra { labels(authors + listOfNotNull(series, publisher)) }.orEmpty()
        return BookCandidate(
            refs = listOf(SourceRef(id, key)),
            title = entity.claims(TITLE).firstOrNull()?.takeIf { isEdition } ?: entity.label() ?: return null,
            authors = work?.authors(names).orEmpty().ifEmpty { entity.authors(names) },
            editionYear = if (isEdition) entity.year() else null,
            originalYear = work?.year(),
            isbn = if (isEdition) IsbnUtils.normalize(entity.claims(ISBN13).firstOrNull().orEmpty()) else "",
            publisher = names[publisher].orEmpty(),
            pages = if (isEdition) entity.claims(PAGES).firstOrNull()?.toIntOrNull() else null,
            language = if (isEdition) MetadataText.language(entity.claims(LANGUAGE).firstOrNull().orEmpty()) else "",
            series = names[series].orEmpty(),
            seriesNumber = if (names[series] != null) work?.claims(ORDINAL)?.firstOrNull().orEmpty() else "",
            coverUrls = listOfNotNull(entity.image(), work?.image()).distinct()
        )
    }

    /** Fichas por código. Si una se ha fusionado con otra, se guarda también con el código que se pidió. */
    private suspend fun entities(uris: List<String>): Map<String, JSONObject> {
        val safe = uris.filter { SAFE_URI.matches(it) }.distinct()
        if (safe.isEmpty()) return emptyMap()
        val url = "$base/api/entities/by-uris".toHttpUrl().newBuilder()
            .addQueryParameter("uris", safe.joinToString("|"))
            .addQueryParameter("attributes", "info|labels|claims|image").build()
        return parseEntities(http.getText(url.toString()))
    }

    private suspend fun labels(uris: List<String>): Map<String, String> =
        entities(uris).mapNotNull { (uri, e) -> e.label()?.let { uri to it } }.toMap()

    internal fun parseSearch(json: String): List<BookCandidate> {
        val results = JSONObject(json).optJSONArray("results").objects()
        val best = results.firstOrNull()?.optDouble("_score", 0.0) ?: 0.0
        return results.mapNotNull { r ->
            // Lo que puntúa menos de la décima parte que el primero solo comparte alguna palabra.
            if (best > 0 && r.optDouble("_score", best) / best < MIN_CONFIDENCE) return@mapNotNull null
            val uri = r.text("uri").ifEmpty { return@mapNotNull null }
            BookCandidate(
                refs = listOf(SourceRef(id, uri)),
                title = r.text("label").ifEmpty { return@mapNotNull null },
                hint = r.text("description"),
                coverUrls = listOfNotNull(absolute(r.text("image")))
            )
        }
    }

    internal fun parseEntities(json: String): Map<String, JSONObject> {
        val root = JSONObject(json)
        val entities = root.optJSONObject("entities") ?: return emptyMap()
        val result = LinkedHashMap<String, JSONObject>()
        entities.keys().forEach { key -> entities.optJSONObject(key)?.let { result[key] = it } }
        root.optJSONObject("redirects")?.let { redirects ->
            redirects.keys().forEach { from -> result[redirects.optString(from)]?.let { result[from] = it } }
        }
        return result
    }

    private fun JSONObject.claims(property: String): List<String> = optJSONObject("claims")?.optJSONArray(property).strings()

    /** Algunas fichas llevan el nombre del autor escrito, en vez de un código. */
    private fun JSONObject.authors(names: Map<String, String>): List<String> = claims(AUTHOR).mapNotNull { names[it] }.ifEmpty { claims(AUTHOR_NAME) }

    private fun JSONObject.year(): Int? = claims(DATE).firstNotNullOfOrNull { MetadataText.year(it) }

    private fun JSONObject.label(): String? {
        val labels = optJSONObject("labels") ?: return null
        return (listOf("es", "en", "mul", "fromclaims").asSequence() + labels.keys().asSequence()).map { labels.text(it) }.firstOrNull { it.isNotEmpty() }
    }

    private fun JSONObject.image(): String? = absolute(optJSONObject("image")?.text("url") ?: text("image"))

    private fun absolute(path: String): String? = when {
        path.isEmpty() -> null
        path.startsWith("https://") -> path
        path.startsWith("/") -> BASE + path
        else -> null
    }

    private companion object {
        const val BASE = "https://inventaire.io"
        const val EXTRA_MS = 3_500L
        const val MIN_CONFIDENCE = 0.1
        const val AUTHOR = "wdt:P50"
        const val AUTHOR_NAME = "wdt:P2093"
        const val SERIES = "wdt:P179"
        const val ORDINAL = "wdt:P1545"
        const val DATE = "wdt:P577"
        const val LANGUAGE = "wdt:P407"
        const val TITLE = "wdt:P1476"
        const val PAGES = "wdt:P1104"
        const val PUBLISHER = "wdt:P123"
        const val WORK = "wdt:P629"
        const val ISBN13 = "wdt:P212"
        val SAFE_URI = Regex("(wd:Q\\d+|inv:[0-9a-f]{32}|isbn:[0-9X]{10,13})")
    }
}
