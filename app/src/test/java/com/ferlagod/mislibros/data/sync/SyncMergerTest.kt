// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.sync

import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.entity.GenreEntity
import com.ferlagod.mislibros.data.local.entity.GoalEntity
import com.ferlagod.mislibros.data.local.model.Author
import com.ferlagod.mislibros.data.local.model.Genres
import com.ferlagod.mislibros.data.local.model.Quote
import com.ferlagod.mislibros.data.local.model.SyncStatus
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncMergerTest {

    private val base = BookEntity(id = "1", title = "El faro", authors = listOf(Author("Ana Ruiz", "guion")), genre = "Terror", readYear = 2025, readMonth = 3, rating = 4.0, notes = "uno\ndos\ntres", createdAt = 1, updatedAt = 100, syncStatus = SyncStatus.SYNCED, remoteEtag = "a")
    private fun local(change: BookEntity.() -> BookEntity) = base.change().copy(syncStatus = SyncStatus.PENDING_UPLOAD, updatedAt = 200)
    private fun remote(change: BookEntity.() -> BookEntity) = RemoteRecord.Live(base.change().copy(updatedAt = 300))
    private fun merged(l: BookEntity, r: RemoteRecord<BookEntity>, b: BookEntity? = base) = (SyncMerger.resolveBook(l, r, "b", b) as MergeAction.Merged).entity

    @Test
    fun changesInDifferentFieldsAreBothKept() {
        val m = merged(local { copy(rating = 5.0, notes = "uno\ndos\ntres local") }, remote { copy(genre = "Thriller", notes = "uno remoto\ndos\ntres") })
        assertEquals(5.0, m.rating!!, 0.0)
        assertEquals("Thriller", m.genre)
        assertEquals("uno remoto\ndos\ntres local", m.notes)
        assertEquals("", m.conflictNote)
        assertEquals(SyncStatus.PENDING_UPLOAD, m.syncStatus)
        assertEquals("b", m.remoteEtag)
    }

    @Test
    fun sameFieldNewestWinsAndTheOtherIsWrittenDown() {
        val m = merged(local { copy(rating = 5.0) }, remote { copy(rating = 2.0) })
        assertEquals(2.0, m.rating!!, 0.0)
        assertEquals("Puntuación: 5.0", m.conflictNote)
    }

    @Test
    fun readingProgress() {
        val half = base.copy(isRead = false, progress = 50.0, rating = null, readYear = null, readMonth = null)
        fun mine(change: BookEntity.() -> BookEntity) = half.change().copy(syncStatus = SyncStatus.PENDING_UPLOAD, updatedAt = 200)
        fun theirs(change: BookEntity.() -> BookEntity) = RemoteRecord.Live(half.change().copy(updatedAt = 300))
        val advanced = merged(mine { copy(progress = 60.0) }, theirs { copy(progress = 69.0) }, half)
        assertEquals("vale el avance más nuevo", 69.0, advanced.progress!!, 0.0)
        assertEquals("y no hace falta avisar", "", advanced.conflictNote)
        val finished = merged(mine { copy(isRead = true, progress = null, rating = 5.0) }, theirs { copy(progress = 80.0) }, half)
        assertTrue("terminado gana aunque el avance sea posterior", finished.isRead && finished.progress == null && finished.rating == 5.0)
        assertEquals(half.copy(progress = 30.75, remoteEtag = null), (RemoteCodec.decodeBook(RemoteCodec.encodeBook(half.copy(progress = 30.75)), "1") as RemoteRecord.Live).entity)
    }

    @Test
    fun abandonedBooks() {
        val half = base.copy(isRead = false, progress = 40.0, rating = null, readYear = null, readMonth = null)
        val m = merged(half.copy(isAbandoned = true, syncStatus = SyncStatus.PENDING_UPLOAD, updatedAt = 200), RemoteRecord.Live(half.copy(notes = "aburrido", updatedAt = 300)), half)
        assertTrue(m.isAbandoned && !m.isReading && !m.isWishlist)
        assertEquals(40.0 to "aburrido", m.progress to m.notes)
        for (b in listOf(m, m.copy(progress = null))) {
            assertEquals(b.copy(syncStatus = SyncStatus.SYNCED, remoteEtag = null), (RemoteCodec.decodeBook(RemoteCodec.encodeBook(b), "1") as RemoteRecord.Live).entity)
        }
    }

    @Test
    fun tagsAndQuotesOfBothSidesAreKept() {
        val q = Quote("Era de noche", 12, 1, "q1")
        val shared = base.copy(tags = listOf("verano", "viejo"), quotes = listOf(q))
        val mine = shared.copy(tags = listOf("verano", "club"), quotes = listOf(q, Quote("Mía", null, 2, "q2")), syncStatus = SyncStatus.PENDING_UPLOAD, updatedAt = 200)
        val theirs = RemoteRecord.Live(shared.copy(tags = listOf("verano", "viejo", "playa"), quotes = listOf(q.copy(page = 13), Quote("Suya", null, 3, "q3")), updatedAt = 300))
        val m = merged(mine, theirs, shared)
        assertEquals("se quita lo quitado y se suma lo añadido", listOf("verano", "club", "playa"), m.tags)
        assertEquals(listOf("q1" to 13, "q2" to null, "q3" to null), m.quotes.map { it.id to it.page })
        assertEquals("", m.conflictNote)
        assertEquals("sin versión común no se quita nada", listOf("verano", "club", "viejo", "playa"), merged(mine, theirs, null).tags)
    }

    @Test
    fun newestGoalOfEachYearWins() {
        val mine = listOf(GoalEntity(2025, 20, 10), GoalEntity(2026, 30, 50))
        val theirs = listOf(GoalEntity(2025, 24, 20), GoalEntity(2026, 0, 40), GoalEntity(2024, 12, 5))
        assertEquals(listOf(2024 to 12, 2025 to 24, 2026 to 30), SyncMerger.mergeGoals(mine, theirs).map { it.year to it.books })
        assertEquals(theirs.sortedBy { it.year }, RemoteCodec.decodeGoals(RemoteCodec.encodeGoals(theirs)).sortedBy { it.year })
    }

    @Test
    fun handWrittenTagsAndQuotesAreUnderstood() {
        val json = RemoteCodec.bookToJson(base).put("tags", org.json.JSONArray(listOf(" verano ", "Verano", ""))).put("quotes", org.json.JSONArray(listOf("Solo texto")))
        val b = (RemoteCodec.decodeBook(json.toString(), "1") as RemoteRecord.Live).entity
        assertEquals(listOf("verano"), b.tags)
        assertEquals("Solo texto", b.quotes.single().text)
        assertEquals("el id no cambia de una lectura a otra", b, (RemoteCodec.decodeBook(json.toString(), "1") as RemoteRecord.Live).entity)
    }

    @Test
    fun aDateIsNeverMixed() {
        val m = merged(local { copy(readYear = 2024) }, remote { copy(readMonth = 7) })
        assertEquals(2025 to 7, m.readYear to m.readMonth)
        assertEquals("Fecha de lectura: 3/2024", m.conflictNote)
    }

    @Test
    fun erasingAFieldIsAChangeToo() {
        assertEquals("", merged(local { copy(genre = "") }, remote { copy(rating = 1.0) }).genre)
        assertEquals("sin base solo se rellenan huecos", "Terror", merged(local { copy(genre = "") }, remote { copy(rating = 1.0) }, null).genre)
    }

    @Test
    fun deletionsNeverLoseUnsavedChanges() {
        val dead = RemoteRecord.Tombstone(500)
        assertEquals(MergeAction.DeleteLocal, SyncMerger.resolveBook(base, dead, "b"))
        assertEquals(MergeAction.KeepLocal("b"), SyncMerger.resolveBook(local { copy(rating = 1.0) }, dead, "b"))
        assertEquals(MergeAction.Skip, SyncMerger.resolveBook(null, dead, "b"))
        val deletedHere = base.copy(syncStatus = SyncStatus.PENDING_DELETE, updatedAt = 200)
        assertTrue("editado después en otro sitio: vuelve", SyncMerger.resolveBook(deletedHere, remote { this }, "b") is MergeAction.SaveRemote)
    }

    @Test
    fun massRemovalBrake() {
        assertFalse(SyncMerger.isMassRemoval(4, 4))
        assertTrue(SyncMerger.isMassRemoval(5, 20))
        assertFalse(SyncMerger.isMassRemoval(5, 100))
        assertTrue(SyncMerger.isMassRemoval(50, 1000))
        assertEquals(MissingRemoteAction.TRASH_AND_REUPLOAD, SyncMerger.resolveMissingBook(SyncStatus.SYNCED, "a"))
    }

    @Test
    fun anInitialGenreDoesNotResurrectADeletedOne() {
        val initial = GenreEntity("terror", "Terror", updatedAt = 1)
        assertEquals(MergeAction.DeleteLocal, SyncMerger.resolveGenre(initial, RemoteRecord.Tombstone(50), "b"))
    }

    @Test
    fun jsonRoundTrip() {
        val full = base.copy(isbn = "9788400000000", synopsis = "Línea «1»\nLínea 2", publisher = "P", originalYear = 1999, pages = 120, language = "Español", series = "S", seriesNumber = "1.5", coverId = "abc-1", isRead = false, priority = 2, startedAt = 77, format = "papel", loanedTo = "Eva", tags = listOf("a", "b c"), quotes = listOf(Quote("Cita\n«dos»", 3, 5, "q")), sourceUrl = "https://a.example", importedFrom = "x.xlsx, fila 2", conflictNote = "n", isDeleted = true, remoteEtag = null)
        assertEquals(full, (RemoteCodec.decodeBook(RemoteCodec.encodeBook(full), "1") as RemoteRecord.Live).entity)
        assertEquals(RemoteRecord.Tombstone(9), RemoteCodec.decodeBook(RemoteCodec.encodeTombstone("book", "1", 9), "1"))
    }

    @Test
    fun idsThatCouldEscapeTheFolderAreRejected() {
        for (id in listOf("../foo", "a/b", "a\\b", "..", "", "a b", "a\n", "x".repeat(81))) {
            assertThrows(id, IllegalArgumentException::class.java) { RemoteCodec.decodeBook(RemoteCodec.encodeBook(base.copy(id = id)), id) }
            assertThrows(id, IllegalArgumentException::class.java) { RemoteCodec.decodeBook(RemoteCodec.encodeTombstone("book", id, 1), id) }
            assertThrows(id, IllegalArgumentException::class.java) { RemoteCodec.decodeGenre(RemoteCodec.encodeGenre(GenreEntity(id, "x")), id) }
        }
        // Todos los ids de género que crea la app tienen que valer, también con nombres raros.
        for (name in Genres.INITIAL + listOf("日本", "Ñ & ¿?", "muy largo ".repeat(20))) {
            val id = Genres.idFor(name)
            assertEquals(name, (RemoteCodec.decodeGenre(RemoteCodec.encodeGenre(GenreEntity(id, name)), id) as RemoteRecord.Live).entity.name)
        }
    }

    @Test
    fun hostileOrBrokenFilesAreRejected() {
        val json = RemoteCodec.bookToJson(base)
        fun decode(change: JSONObject.() -> Unit) = RemoteCodec.decodeBook(JSONObject(json.toString()).apply(change).toString(), "1")
        assertThrows(JSONException::class.java) { RemoteCodec.decodeBook("{roto", "1") }
        assertThrows("versión futura", IllegalArgumentException::class.java) { decode { put("version", 99) } }
        assertThrows("otro libro", IllegalArgumentException::class.java) { decode { put("id", "2") } }
        val b = (decode { put("cover", "../../etc/x"); put("readMonth", 77); put("rating", 900) } as RemoteRecord.Live).entity
        assertEquals(listOf(null, null, null), listOf(b.coverId, b.readMonth, b.rating))
    }
}
