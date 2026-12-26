// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.metadata

import com.ferlagod.mislibros.data.cover.CoverStore
import com.ferlagod.mislibros.data.local.pref.AppSettingsState
import com.ferlagod.mislibros.util.IsbnUtils
import com.ferlagod.mislibros.util.TextSearch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

sealed interface SourceStatus {
    data object Loading : SourceStatus
    data class Done(val count: Int) : SourceStatus
    data object Failed : SourceStatus
}

data class SearchProgress(val results: List<BookCandidate>, val status: Map<SourceId, SourceStatus>) {
    val loading: Boolean get() = status.values.any { it is SourceStatus.Loading }
    val allFailed: Boolean get() = status.isNotEmpty() && status.values.all { it is SourceStatus.Failed }
}

/**
 * Pregunta a todos los catálogos a la vez y va enseñando lo que llega. Si uno está caído o tarda
 * demasiado, se marca como fallido y se sigue con los demás: nunca hay que esperar al más lento.
 */
class MetadataService(private val http: CatalogHttp, private val sources: List<MetadataSource>, private val timeoutMs: Long = TIMEOUT_MS) {

    fun search(query: String): Flow<SearchProgress> = channelFlow {
        val status = sources.associateTo(LinkedHashMap()) { it.id to (SourceStatus.Loading as SourceStatus) }
        val found = HashMap<SourceId, List<BookCandidate>>()
        val lock = Mutex()
        send(SearchProgress(emptyList(), status.toMap()))
        for (source in sources) launch {
            val results = guarded { ask(source, query) }
            lock.withLock {
                status[source.id] = if (results == null) SourceStatus.Failed else SourceStatus.Done(results.size)
                found[source.id] = results.orEmpty()
                send(SearchProgress(combine(found, query), status.toMap()))
            }
        }
    }

    private suspend fun ask(source: MetadataSource, query: String): List<BookCandidate> {
        if (!IsbnUtils.isIsbn(query)) return source.search(query.trim())
        return source.byIsbn(IsbnUtils.normalize(query))
    }

    /** Pide la ficha completa a cada catálogo que tenga este libro y las junta en una. */
    suspend fun details(candidate: BookCandidate): BookCandidate = coroutineScope {
        // Varias ediciones por catálogo, porque a menudo solo una de ellas tiene la sinopsis.
        val refs = candidate.refs.groupBy { it.source }.flatMap { it.value.take(3) }
        val full = refs
            .map { ref -> async { guarded { sources.firstOrNull { it.id == ref.source }?.details(ref.key) } } }
            .awaitAll().filterNotNull()
        // Manda el título elegido por el usuario; el resto sale de las fichas completas, que son
        // más fiables que la lista de resultados.
        val merged = full.reduceOrNull { a, b -> a.mergedWith(b) } ?: return@coroutineScope candidate
        val synopses = full.map { it.synopsis }.filter { it.isNotEmpty() }
        merged.mergedWith(candidate).copy(
            title = candidate.title,
            refs = candidate.refs,
            // Si se escaneó un código, ese es el bueno y no el de otra edición.
            isbn = candidate.isbn.ifEmpty { merged.isbn },
            synopsis = synopses.firstOrNull { MetadataText.looksSpanish(it) } ?: synopses.firstOrNull().orEmpty()
        )
    }

    /** Prueba las portadas por orden y devuelve la primera que se pueda usar, ya en JPEG. */
    suspend fun downloadCover(urls: List<String>): ByteArray? {
        for (url in coverOrder(urls).take(5)) {
            guarded { CoverStore.toJpeg(http.getImage(url)) }?.let { return it }
        }
        return null
    }

    /** null si falla o tarda demasiado. Si se cancela la búsqueda, sí se deja pasar. */
    private suspend fun <T> guarded(block: suspend () -> T): T? = try {
        withTimeout(timeoutMs) { block() }
    } catch (_: TimeoutCancellationException) {
        null
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null // sin red, 404, 429, JSON roto…
    }

    companion object {
        private const val TIMEOUT_MS = 20_000L
        /** Con muchos libros seguidos se espera menos: un catálogo lento no debe parar a los demás. */
        const val BULK_TIMEOUT_MS = 10_000L

        fun create(settings: AppSettingsState, http: CatalogHttp = CatalogHttp.shared, timeoutMs: Long = TIMEOUT_MS): MetadataService = MetadataService(
            http,
            listOfNotNull(
                BookWyrmSource(http, settings.bookWyrmHost).takeIf { settings.useBookWyrm },
                OpenLibrarySource(http).takeIf { settings.useOpenLibrary },
                InventaireSource(http).takeIf { settings.useInventaire },
                GoogleBooksSource(http).takeIf { settings.useGoogleBooks && GoogleBooksSource.available },
                AppleBooksSource(http).takeIf { settings.useAppleBooks }
            ),
            timeoutMs
        )

        /** Primero una de cada web: si una está caída, no se gastan en ella todos los intentos. */
        internal fun coverOrder(urls: List<String>): List<String> = urls.filter { it.startsWith("https://") }
            .groupBy { it.removePrefix("https://").substringBefore('/') }.values
            .flatMap { it.withIndex() }.sortedBy { it.index }.map { it.value }

        /** Junta los repetidos y pone primero lo que mejor encaja con lo que se ha escrito. */
        internal fun combine(found: Map<SourceId, List<BookCandidate>>, query: String): List<BookCandidate> {
            val out = mutableListOf<BookCandidate>()
            for (source in SourceId.entries) for (c in found[source].orEmpty()) {
                val i = out.indexOfFirst { it.sameAs(c) }
                if (i < 0) out += c else out[i] = out[i].mergedWith(c)
            }
            if (IsbnUtils.isIsbn(query)) return out
            val terms = TextSearch.terms(query)
            return out.sortedByDescending { c ->
                val text = TextSearch.normalize(c.title + " " + c.authors.joinToString(" ") + " " + c.hint)
                val hits = terms.count { it in text }.toDouble() / terms.size.coerceAtLeast(1)
                hits * 10 + (if (c.language == "Español") 1 else 0) + (if (c.coverUrls.isNotEmpty()) 0.5 else 0.0) + c.refs.distinctBy { it.source }.size * 0.3
            }
        }
    }
}
