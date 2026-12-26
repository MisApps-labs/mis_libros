// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.integration

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.first
import com.ferlagod.mislibros.data.local.pref.AppSettings
import com.ferlagod.mislibros.data.local.entity.GoalEntity
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ferlagod.mislibros.data.cover.CoverStore
import com.ferlagod.mislibros.data.library.LibraryRepository
import com.ferlagod.mislibros.data.local.AppDatabase
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Author
import com.ferlagod.mislibros.data.local.model.SyncStatus
import com.ferlagod.mislibros.data.local.pref.AuthPreferences
import com.ferlagod.mislibros.data.local.pref.NextcloudCredentials
import com.ferlagod.mislibros.data.local.pref.ServerKind
import com.ferlagod.mislibros.data.sync.RemoteCodec
import com.ferlagod.mislibros.data.sync.SyncRepository
import com.ferlagod.mislibros.data.sync.SyncState
import com.ferlagod.mislibros.data.export.LocalMirror
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** El motor de sincronización completo contra un servidor WebDAV falso. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE) // las portadas se comprueban de verdad
class BookSyncTest {

    private val root = "/dav/MisLibros"
    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var dav: FakeWebDav
    private lateinit var sync: SyncRepository
    private lateinit var db: AppDatabase
    private lateinit var library: LibraryRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SyncRepository.resetForTesting()
        context.deleteDatabase(AppDatabase.DATABASE_NAME)
        AuthPreferences.installForTesting(context.getSharedPreferences("test_auth", Context.MODE_PRIVATE))
        dav = FakeWebDav(root)
        server = MockWebServer().apply { dispatcher = dav; start() }
        sync = SyncRepository.getInstance(context)
        db = AppDatabase.getInstance(context)
        library = LibraryRepository(context)
        runBlocking {
            library.seedGenres()
            assertTrue(sync.connectAccount(NextcloudCredentials(server.url(root).toString(), "ana", "x", ServerKind.WEBDAV)).isSuccess)
        }
    }

    @After
    fun tearDown() {
        server.shutdown()
        SyncRepository.resetForTesting()
    }

    private fun sync() = runBlocking { sync.synchronize().getOrThrow() }
    private fun get(id: String) = runBlocking { db.bookDao().getById(id) }
    private fun save(b: BookEntity) = runBlocking { library.save(b) }
    private fun file(id: String) = JSONObject(dav.text("libro_$id.json")!!)

    /** Cambia el fichero en el servidor, como haría otro dispositivo. */
    private fun editRemote(id: String, change: JSONObject.() -> Unit) =
        dav.put("libro_$id.json", file(id).apply(change).put("updatedAt", System.currentTimeMillis() + 5_000).toString().toByteArray())

    private val faro = BookEntity(id = "b1", title = "El faro", authors = listOf(Author("Ana Ruiz")), genre = "Terror", readYear = 2025, readMonth = 3, rating = 4.0)

    @Test
    fun uploadsReadableFilesAndCovers() = runBlocking {
        val cover = library.addCover(byteArrayOf(1, 2, 3), alreadyJpeg = true)!!
        save(faro.copy(coverId = cover))
        sync()
        assertEquals("El faro", file("b1").getString("title"))
        assertEquals(3, dav.files["portada_$cover.jpg"]!!.bytes.size)
        assertTrue(dav.text("Libros leídos.md")!!.contains("| El faro | Ana Ruiz | Terror | Marzo | 4 |"))
        assertNotNull(dav.text("genero_terror.json"))
        assertEquals(SyncStatus.SYNCED, get("b1")!!.syncStatus)
        val etags = dav.files.mapValues { it.value.etag }
        sync()
        assertEquals("sin cambios no se sube nada", etags, dav.files.mapValues { it.value.etag })
    }

    @Test
    fun editsOnBothSidesAreMerged() {
        save(faro); sync()
        editRemote("b1") { put("genre", "Thriller") }
        save(get("b1")!!.copy(rating = 5.0))
        sync()
        assertEquals("Thriller" to 5.0, get("b1")!!.let { it.genre to it.rating })
        assertEquals("Thriller" to 5.0, file("b1").let { it.getString("genre") to it.getDouble("rating") })

        editRemote("b1") { put("rating", 1.0) }
        save(get("b1")!!.copy(rating = 3.0))
        sync()
        assertEquals("Puntuación: 3.0", get("b1")!!.conflictNote)
    }

    @Test
    fun deletionsLeaveATombstoneAndUnsavedChangesWin() = runBlocking {
        save(faro); sync()
        library.setTrashed(listOf("b1"), true)
        library.emptyTrash(hasServer = true)
        sync()
        assertNull(get("b1"))
        assertTrue(file("b1").getBoolean("deleted"))
        sync()
        assertNull("no resucita", get("b1"))

        // Volver a importar el mismo libro (mismo id) después de borrarlo tiene que funcionar.
        library.importBooks(listOf(faro)); sync()
        assertEquals("El faro", file("b1").getString("title"))
        assertFalse(get("b1")!!.isDeleted)
    }

    @Test
    fun anEmptiedFolderDoesNotWipeThePhone() {
        repeat(8) { save(faro.copy(id = "m$it", title = "Libro $it")) }
        sync()
        dav.files.clear()
        sync()
        assertTrue((0 until 8).all { get("m$it")?.isDeleted == false })
        assertEquals(8, dav.files.keys.count { it.startsWith("libro_") })
        assertEquals(8, (sync.syncState.value as SyncState.Success).protectedBooks)
    }

    @Test
    fun aBrokenFileIsSkippedAndReported() {
        save(faro)
        dav.put("libro_malo.json", "{esto no es json".toByteArray())
        sync()
        assertNotNull(dav.text("libro_b1.json"))
        assertEquals(1, (sync.syncState.value as SyncState.Success).warnings)
    }

    @Test
    fun aRemoteFileWithADangerousNameIsNotWritten() {
        save(faro)
        dav.put("libro_..%2Ffoo.json", RemoteCodec.encodeBook(faro.copy(id = "../foo")).toByteArray())
        dav.put("libro_a b.json", RemoteCodec.encodeBook(faro.copy(id = "a b")).toByteArray())
        sync()
        assertEquals(listOf("b1"), runBlocking { db.bookDao().getAll() }.map { it.id })
    }

    @Test
    fun booksFromAnotherPhoneArrive() {
        val other = faro.copy(id = "otro", title = "Desde la tableta", coverId = "c9", updatedAt = 5)
        dav.put("libro_otro.json", RemoteCodec.encodeBook(other).toByteArray())
        dav.put("portada_c9.jpg", jpeg())
        sync()
        assertEquals("Desde la tableta", get("otro")!!.title)
        assertTrue(CoverStore(context).exists("c9"))
    }

    private fun jpeg() = ByteArrayOutputStream().also { Bitmap.createBitmap(60, 90, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()

    @Test
    fun aBrokenCoverIsSkippedAndReported() {
        dav.put("libro_otro.json", RemoteCodec.encodeBook(faro.copy(id = "otro", coverId = "rota", updatedAt = 5)).toByteArray())
        dav.put("portada_rota.jpg", "<html>Error 500</html>".toByteArray())
        sync()
        assertEquals("el libro llega igual", "El faro", get("otro")!!.title)
        assertFalse(CoverStore(context).exists("rota"))
        assertEquals(1, (sync.syncState.value as SyncState.Success).warnings)
        // Cuando el otro móvil la arregla, llega.
        dav.put("portada_rota.jpg", jpeg())
        sync()
        assertTrue(CoverStore(context).exists("rota"))
        assertEquals(0, (sync.syncState.value as SyncState.Success).warnings)
    }

    @Test
    fun offlineKeepsEverythingPending() = runBlocking {
        save(faro)
        server.shutdown()
        assertTrue(sync.synchronize().isFailure)
        assertTrue(sync.syncState.value is SyncState.Error)
        assertEquals(SyncStatus.PENDING_UPLOAD, get("b1")!!.syncStatus)
    }

    @Test
    fun renamingAGenreUpdatesItsBooks() = runBlocking {
        save(faro); sync()
        library.renameGenre(db.genreDao().getById("terror")!!, "Horror", hasServer = true); sync()
        assertEquals("Horror", file("b1").getString("genre"))
        assertTrue(JSONObject(dav.text("genero_terror.json")!!).getBoolean("deleted"))
    }

    @Test
    fun withoutAServerTheOldGenreDisappearsAtOnce() = runBlocking {
        save(faro)
        library.renameGenre(db.genreDao().getById("terror")!!, "Horror", hasServer = false)
        assertNull(db.genreDao().getById("terror"))
        assertEquals("Horror", get("b1")!!.genre)
    }

    @Test
    fun theReadableCopyLeavesOutDeletedGenres() = runBlocking {
        val mirror = LocalMirror(context)
        mirror.refresh()
        assertTrue(File(mirror.dir!!, "genero_terror.json").exists())
        library.deleteGenre(db.genreDao().getById("terror")!!, hasServer = true)
        mirror.refresh()
        assertFalse(File(mirror.dir!!, "genero_terror.json").exists())
    }

    @Test
    fun yearlyGoalsAreShared() = runBlocking {
        library.setGoal(2026, 30); sync()
        assertEquals(30, JSONObject(dav.text("objetivos.json")!!).getJSONObject("goals").getJSONObject("2026").getInt("books"))
        val etag = dav.files["objetivos.json"]!!.etag
        sync()
        assertEquals("sin cambios no se sube", etag, dav.files["objetivos.json"]!!.etag)

        // Otro móvil cambia 2025 mientras este cambia 2026.
        dav.put("objetivos.json", RemoteCodec.encodeGoals(listOf(GoalEntity(2025, 12, 5), GoalEntity(2026, 1, 1))).toByteArray())
        library.setGoal(2026, 40); sync()
        assertEquals(mapOf(2025 to 12, 2026 to 40), library.goals.first())
        assertEquals(40, JSONObject(dav.text("objetivos.json")!!).getJSONObject("goals").getJSONObject("2026").getInt("books"))
    }

    @Test
    fun aGoalChangedDuringTheDownloadWins() = runBlocking {
        library.setGoal(2026, 30); sync()
        dav.put("objetivos.json", RemoteCodec.encodeGoals(listOf(GoalEntity(2025, 12, 5), GoalEntity(2026, 20, System.currentTimeMillis()))).toByteArray())
        // Justo mientras baja el fichero, se cambia aquí.
        dav.onGet = { name -> if (name == "objetivos.json") runBlocking { db.goalDao().upsertAll(listOf(GoalEntity(2026, 50, System.currentTimeMillis() + 1_000))) } }
        sync()
        assertEquals(mapOf(2025 to 12, 2026 to 50), library.goals.first())
        assertEquals(50, JSONObject(dav.text("objetivos.json")!!).getJSONObject("goals").getJSONObject("2026").getInt("books"))
    }

    @Test
    fun aBrokenGoalsFileIsNotOverwritten() = runBlocking {
        dav.put("objetivos.json", "{roto".toByteArray())
        library.setGoal(2026, 30); sync()
        assertEquals("{roto", dav.text("objetivos.json"))
        assertEquals(mapOf(2026 to 30), library.goals.first())
    }

    @Test
    fun goalsStayHereIfYouTurnItOff() = runBlocking {
        val settings = AppSettings.getInstance(context)
        settings.setSyncGoals(false)
        try {
            library.setGoal(2026, 30); sync()
            assertNull(dav.text("objetivos.json"))
        } finally {
            settings.setSyncGoals(true)
        }
    }

    @Test
    fun savingFillsInTheStartDate() = runBlocking {
        val wish = BookEntity(id = "w", title = "Pendiente", isRead = false)
        save(wish)
        assertNull(get("w")!!.startedAt)
        save(get("w")!!.copy(progress = 0.0))
        val started = get("w")!!.startedAt
        assertNotNull(started)
        save(get("w")!!.copy(progress = 50.0, isAbandoned = true))
        assertEquals("abandonado conserva avance e inicio", 50.0 to started, get("w")!!.let { it.progress to it.startedAt })
        save(get("w")!!.copy(isRead = true, isAbandoned = true))
        assertTrue(get("w")!!.let { it.isRead && !it.isAbandoned && it.progress == null && it.startedAt == started })
        save(get("w")!!.copy(isRead = false))
        assertNull(get("w")!!.startedAt)
    }

    @Test
    fun severalBooksAreChangedAtOnce() = runBlocking {
        save(faro); save(faro.copy(id = "b2")); save(faro.copy(id = "b3"))
        library.updateAll(listOf("b1", "b2", "noexiste")) { it.copy(genre = "Ensayo", tags = it.tags + "Club" + "club") }
        assertEquals(listOf("Ensayo", "Ensayo", "Terror"), listOf("b1", "b2", "b3").map { get(it)!!.genre })
        assertEquals(listOf("Club"), get("b1")!!.tags)
        assertNotNull("el género nuevo entra en el catálogo", db.genreDao().getById("ensayo"))
        library.mergeDuplicates(get("b1")!!, listOf("b1", "b2"))
        assertEquals(listOf(false, true), listOf("b1", "b2").map { get(it)!!.isDeleted })
    }

    @Test
    fun importingOverALiveBookKeepsYourEdits() = runBlocking {
        library.importBooks(listOf(faro))
        save(get("b1")!!.copy(rating = 1.0))
        library.importBooks(listOf(faro))
        assertEquals(1.0, get("b1")!!.rating!!, 0.0)
        assertEquals(2, db.bookDao().getAll().size)
    }
}
