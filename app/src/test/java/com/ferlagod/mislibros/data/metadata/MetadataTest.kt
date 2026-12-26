// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.metadata

import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Author
import com.ferlagod.mislibros.data.local.pref.AppSettingsState
import com.ferlagod.mislibros.util.BookMatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.IOException

class MetadataTest {

    private val http = CatalogHttp()

    @Test
    fun openLibrary() {
        val s = OpenLibrarySource(http)
        val c = s.parseSearch("""{"docs":[{"key":"/works/OL1W","title":"The Lighthouse","author_name":["Ana Ruiz"],"first_publish_year":1999,"cover_i":7,
            "editions":{"docs":[{"key":"/books/OL2M","title":"El faro","language":["spa"],"isbn":["bad","8484312453"],"publisher":["P"],"publish_date":["May 2003"],"cover_i":8}]}},{"key":"/works/OL9W"}]}""").single()
        assertEquals("El faro", c.title)
        assertEquals(listOf<Any?>(1999, 2003, "8484312453", "P", "Español"), listOf(c.originalYear, c.editionYear, c.isbn, c.publisher, c.language))
        assertEquals(2, c.coverUrls.size)
        assertEquals("texto", "Hola", s.parseWork("""{"title":"x","description":"Hola"}""", "k").synopsis)
        assertEquals("objeto", "Hola", s.parseWork("""{"title":"x","description":{"type":"t","value":"Hola"}}""", "k").synopsis)
    }

    @Test
    fun inventaire() {
        val s = InventaireSource(http)
        val r = s.parseSearch("""{"results":[{"uri":"wd:Q1","label":"El faro","description":"novela","image":"/img/entities/a","_score":1000},{"uri":"wd:Q2","label":"Ruido","_score":20}]}""")
        assertEquals("lo que puntúa muy bajo se descarta", listOf("El faro"), r.map { it.title })
        assertEquals("https://inventaire.io/img/entities/a", r[0].coverUrls.single())
        val e = s.parseEntities("""{"entities":{"wd:Q5":{"type":"edition"}},"redirects":{"isbn:978":"wd:Q5"}}""")
        assertEquals(setOf("wd:Q5", "isbn:978"), e.keys)
    }

    /** Pasaba de verdad: la búsqueda llegaba, los autores no, y se perdía todo. */
    @Test
    fun inventaireKeepsTheResultsIfTheAuthorsAreSlowOrFail() {
        for (slow in listOf(true, false)) MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = when {
                    request.path!!.startsWith("/api/search") -> MockResponse().setBody("""{"results":[{"uri":"wd:Q1","label":"El faro","_score":10}]}""")
                    slow -> MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
                    else -> MockResponse().setResponseCode(500)
                }
            }
            server.start()
            val source = InventaireSource(CatalogHttp(OkHttpClient()), server.url("/").toString().trimEnd('/'), extraMs = 300)
            assertEquals("El faro", runBlocking { source.search("faro") }.single().title)
        }
    }

    @Test
    fun googleBooksSaysWhichAppIsAsking() {
        val headers = GoogleBooksSource.identityHeaders("com.ferlagod.mislibros", "abc".toByteArray())
        assertEquals("com.ferlagod.mislibros", headers["X-Android-Package"])
        assertEquals("sin dos puntos, como la pide Google", "A9993E364706816ABA3E25717850C26C9CD0D89D", headers["X-Android-Cert"])
    }

    @Test
    fun googleBooks() {
        val c = GoogleBooksSource(http, "clave").parseSearch("""{"items":[{"id":"abcdefgh","volumeInfo":{"title":"El faro","subtitle":"Una historia","authors":["Ana Ruiz"],"publisher":"P","publishedDate":"2003-05","pageCount":48,"language":"es",
            "description":"Uno<br>dos","industryIdentifiers":[{"type":"OTHER","identifier":"UOM:1"},{"type":"ISBN_13","identifier":"9788484312451"}],"imageLinks":{"thumbnail":"http://books.google.com/x?id=1&edge=curl&zoom=1"}}},{"id":"sin datos"}]}""").single()
        assertEquals("El faro: Una historia", c.title)
        assertEquals(listOf<Any?>(2003, "9788484312451", "P", 48, "Español", "Uno\ndos"), listOf(c.editionYear, c.isbn, c.publisher, c.pages, c.language, c.synopsis))
        assertEquals("https://books.google.com/x?id=1&zoom=1", c.coverUrls.single())
        assertTrue(GoogleBooksSource(http, "clave").parseSearch("""{"totalItems":0}""").isEmpty())
    }

    @Test
    fun theKeyIsNeverSentToAnotherSite() {
        MockWebServer().use { other ->
            other.start()
            MockWebServer().use { server ->
                server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.url("/")))
                server.start()
                val catalog = CatalogHttp(OkHttpClient())
                assertThrows(CatalogHttp.HttpException::class.java) { runBlocking { catalog.getText(server.url("/").toString(), mapOf("X-goog-api-key" to "secreta")) } }
                assertEquals("secreta", server.takeRequest().getHeader("X-goog-api-key"))
                assertEquals(0, other.requestCount)
            }
        }
    }

    @Test
    fun appleBooks() {
        val c = AppleBooksSource(http).parse("""{"results":[{"kind":"ebook","trackId":12,"trackName":"El faro","artistName":"Ana Ruiz & Luis Gil","description":"<b>Uno</b>","artworkUrl100":"https://a.example/x/100x100bb.jpg"},{"kind":"song","trackId":1,"trackName":"Otra cosa"}]}""").single()
        assertEquals(listOf("Ana Ruiz", "Luis Gil"), c.authors)
        assertEquals(listOf("Uno", "https://a.example/x/800x800bb.jpg", "12"), listOf(c.synopsis, c.coverUrls.single(), c.refs.single().key))
    }

    @Test
    fun coversAreTriedOnePerSite() = assertEquals(
        listOf("https://a/1", "https://b/1", "https://a/2"),
        MetadataService.coverOrder(listOf("https://a/1", "https://a/2", "http://c/1", "https://b/1"))
    )

    @Test
    fun bookWyrm() {
        val s = BookWyrmSource(http, "b.example")
        val r = s.parseSearch("""[{"title":"El faro","key":"https://b.example/book/1","author":"Ana Ruiz, Luis Gil","year":2015,"cover":null},{"title":"Trampa","key":"https://otro.example/book/1"}]""")
        assertEquals("no se siguen enlaces a otros servidores", 1, r.size)
        assertEquals(listOf("Ana Ruiz", "Luis Gil"), r[0].authors)
        val b = s.parseBook("""{"title":"El faro","subtitle":null,"languages":["Spanish"],"series":"Mar","seriesNumber":"1","publishedDate":"2020-09-07","cover":{"url":"https://b.example/a.jpg"},"isbn13":"9788484312451","pages":48,"publishers":["P"],"description":"<p>Uno &amp; dos</p><p>Tres<br/>cuatro</p>"}""", "k")
        assertEquals("Uno & dos\nTres\ncuatro", b.synopsis)
        assertEquals(listOf<Any?>("Español", "Mar", "1", 2020, 48, "9788484312451"), listOf(b.language, b.series, b.seriesNumber, b.editionYear, b.pages, b.isbn))
        assertEquals("lectura.social", BookWyrmSource.cleanHost(" https://Lectura.social/user/x "))
        assertNull(BookWyrmSource.cleanHost("no vale"))
    }

    private class Fake(override val id: SourceId, val answer: suspend () -> List<BookCandidate>) : MetadataSource {
        override suspend fun search(query: String) = answer()
        override suspend fun byIsbn(isbn: String) = answer()
        override suspend fun details(key: String): BookCandidate? = throw IOException("caído")
    }

    private fun candidate(source: SourceId, title: String, author: String, pages: Int? = null) = BookCandidate(listOf(SourceRef(source, title)), title, listOf(author), pages = pages)

    @Test
    fun oneBrokenAndOneFrozenSourceDoNotStopTheRest() = runTest {
        val service = MetadataService(http, listOf(
            Fake(SourceId.BOOKWYRM) { throw IOException("sin red") },
            Fake(SourceId.INVENTAIRE) { awaitCancellation() },
            Fake(SourceId.OPEN_LIBRARY) { listOf(candidate(SourceId.OPEN_LIBRARY, "El faro", "Ana Ruiz")) }
        ))
        val steps = service.search("faro").toList()
        assertTrue("los resultados llegan antes de que acaben todos", steps.any { it.results.isNotEmpty() && it.loading })
        val last = steps.last()
        assertEquals(SourceStatus.Failed, last.status[SourceId.BOOKWYRM])
        assertEquals("se corta por tiempo", SourceStatus.Failed, last.status[SourceId.INVENTAIRE])
        assertFalse(last.allFailed)
        assertEquals("si fallan los detalles vale lo que había", "El faro", service.details(last.results.single()).title)
    }

    @Test
    fun repeatedResultsAreMerged() {
        val out = MetadataService.combine(mapOf(
            SourceId.BOOKWYRM to listOf(candidate(SourceId.BOOKWYRM, "El Faro", "A. Ruiz")),
            SourceId.OPEN_LIBRARY to listOf(candidate(SourceId.OPEN_LIBRARY, "El faro", "Ana Ruiz", 120), candidate(SourceId.OPEN_LIBRARY, "Faro", "Luis Gil"))
        ), "el faro ruiz")
        assertEquals(2, out.size)
        assertEquals(120, out[0].pages)
        assertEquals(2, out[0].refs.size)
    }

    @Test
    fun theSameRecordIsNeverShownTwice() {
        val ref = SourceRef(SourceId.GOOGLE_BOOKS, "abc")
        val a = BookCandidate(listOf(SourceRef(SourceId.OPEN_LIBRARY, "x"), ref), "El faro", listOf("Ana Ruiz"))
        val b = BookCandidate(listOf(ref), "The Lighthouse", listOf("A. R. Smith"))
        assertTrue(a.sameAs(b) && b.sameAs(a))
        assertFalse(a.sameAs(b.copy(refs = listOf(SourceRef(SourceId.APPLE_BOOKS, "abc")))))
        assertFalse("sin clave no se sabe", a.copy(refs = listOf(ref.copy(key = ""))).sameAs(b.copy(refs = listOf(ref.copy(key = "")))))
        assertEquals(1, MetadataService.combine(mapOf(SourceId.GOOGLE_BOOKS to listOf(b, b.copy(title = "Otra vez"))), "faro").size)
        assertTrue(GoogleBooksSource(http, "k").parseSearch("""{"items":[{"volumeInfo":{"title":"Sin id"}}]}""").isEmpty())
        assertTrue(AppleBooksSource(http).parse("""{"results":[{"kind":"ebook","trackName":"Sin id"}]}""").isEmpty())
    }

    @Test
    fun fillingNeverOverwrites() {
        val c = BookCandidate(emptyList(), "Otro", listOf("X Y"), isbn = "123", pages = 9, series = "S", seriesNumber = "2", synopsis = "s")
        val book = BookEntity(id = "1", title = "Mío", pages = 5)
        val filled = c.fillGaps(book)
        assertEquals(listOf<Any?>("Mío", 5, "123", "S", "2"), listOf(filled.title, filled.pages, filled.isbn, filled.series, filled.seriesNumber))
        assertEquals("en automático no se inventa la edición", "", c.fillSafeGaps(book).isbn)
    }

    @Test
    fun detailsAreFilledOnlyWhenAsked() {
        val c = BookCandidate(emptyList(), "Mío", isbn = "123", publisher = "P", pages = 300, language = "Español")
        val book = BookEntity(id = "1", title = "Mío", authors = listOf(Author("Ana Ruiz")), coverId = "c", synopsis = "s")
        fun data(b: BookEntity) = listOf<Any?>(b.pages, b.publisher, b.language, b.isbn)
        assertEquals(listOf<Any?>(300, "", "", ""), data(c.fillSafeGaps(book)))
        assertEquals("el ISBN nunca se inventa", listOf<Any?>(300, "P", "Español", ""), data(c.fillSafeGaps(book, details = true)))
        assertEquals("lo escrito no se toca", "Mía", c.fillSafeGaps(book.copy(publisher = "Mía"), details = true).publisher)
        assertFalse(BulkEnricher.needsData(book, details = false))
        assertTrue("con portada y sinopsis, pero sin páginas", BulkEnricher.needsData(book, details = true))
        assertFalse(BulkEnricher.needsData(c.fillSafeGaps(book, details = true), details = true))
    }

    @Test
    fun automaticSynopsisOnlyInSpanish() {
        val book = BookEntity(id = "1", title = "Mío")
        fun fill(s: String) = BookCandidate(emptyList(), "Mío", synopsis = s).fillSafeGaps(book).synopsis
        assertEquals("", fill("The story of a cat in the city, and his friends."))
        assertEquals("La historia de un gato en la ciudad.", fill("La historia de un gato en la ciudad."))
        val a = BookCandidate(emptyList(), "x", series = "Mar")
        assertEquals("1", a.mergedWith(BookCandidate(emptyList(), "x", series = "mar", seriesNumber = "1")).seriesNumber)
        assertEquals("no se mezcla con otra saga", "", a.mergedWith(BookCandidate(emptyList(), "x", series = "Tierra", seriesNumber = "1")).seriesNumber)
    }

    @Test
    fun automaticMatchIsStrict() {
        fun same(t: String, a: String, t2: String, a2: String) = BookMatcher.isSameBook(t, listOf(Author(a)), t2, listOf(Author(a2)))
        assertTrue(same("Un lugar entre las sombras", "Canales", "Blacksad: Un lugar entre las sombras", "Juan Díaz Canales"))
        assertFalse("otro autor", same("El faro", "Ana Ruiz", "El faro", "Luis Gil"))
        assertFalse("tomos distintos de series distintas", same("Saga: Volumen 1", "Ana Ruiz", "Otra: Volumen 1", "Ana Ruiz"))
        assertFalse(same("El faro", "Ana Ruiz", "El faro 2", "Ana Ruiz"))
    }

    /** Contra los servidores de verdad: `MISLIBROS_LIVE=1 ./gradlew testDebugUnitTest --tests "*MetadataTest.live*"`. */
    @Test
    fun live(): Unit = runBlocking {
        assumeTrue(System.getenv("MISLIBROS_LIVE") != null)
        val service = MetadataService.create(AppSettingsState(), http)
        for (query in listOf("El imperio final Sanderson", "9788484312451")) {
            val p = service.search(query).toList().last()
            println("$query -> ${p.status}")
            p.results.take(4).forEach { println("   ${it.title} | ${it.authors} | ${it.refs.map { r -> r.source }}") }
            assertTrue(p.results.isNotEmpty())
            val d = service.details(p.results.first())
            println("   FICHA: ${d.copy(synopsis = d.synopsis.take(120))}")
            assertTrue(d.authors.isNotEmpty())
        }
    }
}
