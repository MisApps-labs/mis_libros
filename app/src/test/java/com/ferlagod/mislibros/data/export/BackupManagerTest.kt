// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.export

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.ferlagod.mislibros.data.cover.CoverStore
import com.ferlagod.mislibros.data.local.AppDatabase
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.sync.RemoteCodec
import com.ferlagod.mislibros.util.TooLargeException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE) // con imágenes de verdad, no simuladas
class BackupManagerTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var backup: BackupManager
    private lateinit var covers: CoverStore

    private val book = BookEntity(id = "b1", title = "El faro", coverId = "c1", updatedAt = 100)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AppDatabase.resetForTesting()
        context.deleteDatabase(AppDatabase.DATABASE_NAME)
        db = AppDatabase.getInstance(context)
        backup = BackupManager(context)
        covers = CoverStore(context)
    }

    @After
    fun tearDown() = AppDatabase.resetForTesting()

    private fun jpeg(w: Int = 60, h: Int = 90) = ByteArrayOutputStream()
        .also { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()

    private fun json(vararg books: BookEntity) = JSONObject().put("books", JSONArray(books.map { RemoteCodec.bookToJson(it) })).toString().toByteArray()

    private fun restore(vararg entries: Pair<String, ByteArray>): Int {
        val file = File(context.cacheDir, "prueba.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, bytes) in entries) { zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
        }
        return runBlocking { backup.importZip(Uri.fromFile(file)) }
    }

    private fun get(id: String) = runBlocking { db.bookDao().getById(id) }

    @Test
    fun coversMayComeBeforeTheData() {
        val image = jpeg()
        assertEquals(1, restore("portadas/c1.jpg" to image, "libros.json" to json(book)))
        assertEquals("El faro", get("b1")!!.title)
        assertTrue("ya estaba lista: no se vuelve a comprimir", image.contentEquals(covers.file("c1").readBytes()))
        assertTrue("no quedan temporales", context.cacheDir.list()!!.none { it.startsWith("restaurar_") })
    }

    @Test
    fun nothingIsSavedIfTheDataIsMissingOrBroken() {
        assertThrows(Exception::class.java) { restore("portadas/c1.jpg" to jpeg()) }
        assertThrows(Exception::class.java) { restore("portadas/c1.jpg" to jpeg(), "libros.json" to "{roto".toByteArray()) }
        assertThrows(Exception::class.java) { restore("portadas/c1.jpg" to jpeg(), "libros.json" to json(book, book.copy(id = "../foo"))) }
        assertFalse(covers.exists("c1"))
        assertNull(get("b1"))
    }

    @Test
    fun aZipWithTooManyEntriesIsRejected() {
        val empty = Array(25_000) { "nada/$it" to ByteArray(0) }
        assertThrows(TooLargeException::class.java) { restore(*empty, "libros.json" to json(book)) }
        assertNull(get("b1"))
    }

    @Test
    fun fakeAndUnusedCoversAreIgnored() {
        restore("libros.json" to json(book), "portadas/c1.jpg" to "no soy una imagen".toByteArray(), "portadas/suelta.jpg" to jpeg(), "portadas/../../fuera.jpg" to jpeg())
        assertFalse(covers.exists("c1") || covers.exists("suelta"))
    }

    @Test
    fun theSafetyCopyReallyGoesBack() = runBlocking {
        db.bookDao().upsert(book)
        backup.saveSafetyCopy()
        db.bookDao().upsert(book.copy(title = "Pisado por otra carpeta", updatedAt = 999))
        assertEquals("sin pedirlo, gana lo más nuevo", 0, backup.restoreSafetyCopy())
        assertEquals(1, backup.restoreSafetyCopy(overwriteNewer = true))
        assertEquals("El faro", get("b1")!!.title)
        assertEquals("lo que ya está igual no cuenta", 0, backup.restoreSafetyCopy(overwriteNewer = true))
    }

    @Test
    fun extremeImagesDoNotCrash() {
        assertTrue(CoverStore.toJpeg(jpeg(4000, 40))!!.isNotEmpty())
        assertNull(CoverStore.toJpeg(byteArrayOf(1, 2, 3)))
    }
}
