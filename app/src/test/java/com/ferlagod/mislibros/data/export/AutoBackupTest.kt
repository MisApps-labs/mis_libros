// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.export

import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import androidx.test.core.app.ApplicationProvider
import com.ferlagod.mislibros.data.local.AppDatabase
import com.ferlagod.mislibros.data.local.entity.BookEntity
import java.io.File
import java.io.FileNotFoundException
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutoBackupTest {

    private lateinit var context: Context
    private lateinit var dir: File
    private lateinit var provider: FakeFolder
    private val tree: Uri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, ROOT)
    private val start = LocalDateTime.of(2026, 1, 30, 9, 0)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AppDatabase.resetForTesting()
        context.deleteDatabase(AppDatabase.DATABASE_NAME)
        dir = File(context.filesDir, "elegida").apply { deleteRecursively(); mkdirs() }
        val info = ProviderInfo().apply {
            authority = AUTHORITY
            exported = true
            grantUriPermissions = true
            readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
            writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
        }
        provider = Robolectric.buildContentProvider(FakeFolder::class.java).create(info).get()
        provider.dir = dir
    }

    @After
    fun tearDown() = AppDatabase.resetForTesting()

    private fun addBook() = runBlocking { AppDatabase.getInstance(context).bookDao().upsert(BookEntity(id = "b1", title = "El faro", updatedAt = 100)) }
    private fun backup(day: Long) = runBlocking { AutoBackup(context).run(tree, start.plusDays(day)) }
    private fun files() = dir.list()!!.sorted()

    @Test
    fun onlyTheThreeNewestCopiesStay() {
        addBook()
        // Lo que no ha hecho la copia automática no se toca, aunque se parezca.
        File(dir, "mislibros-2020-01-01.zip").writeText("a mano")
        File(dir, "vacaciones.jpg").writeText("foto")
        repeat(3) { assertTrue(backup(it.toLong())) }
        assertEquals(5, files().size)
        backup(3)
        assertEquals(
            listOf(
                "mislibros-2020-01-01.zip", "mislibros-auto-2026-01-31_090000.zip", "mislibros-auto-2026-02-01_090000.zip",
                "mislibros-auto-2026-02-02_090000.zip", "vacaciones.jpg"
            ), files()
        )
    }

    @Test
    fun theCopyCanBeRestored() = runBlocking {
        addBook()
        backup(0)
        val dao = AppDatabase.getInstance(context).bookDao()
        dao.upsert(dao.getById("b1")!!.copy(title = "Cambiado", updatedAt = 1))
        assertEquals(1, BackupManager(context).importZip(Uri.fromFile(File(dir, files().single()))))
        assertEquals("El faro", dao.getById("b1")!!.title)
    }

    @Test
    fun anEmptyLibraryDoesNotPushOutGoodCopies() {
        assertFalse(backup(0))
        assertTrue(files().isEmpty())
    }

    @Test
    fun failingToCleanUpIsNotAFailedCopy() {
        addBook()
        repeat(3) { backup(it.toLong()) }
        provider.failDeletes = true
        assertTrue(backup(3))
        assertEquals(4, files().size)
        provider.failDeletes = false
        backup(4)
        assertEquals("la siguiente recoge las que sobran", 3, files().size)
    }

    @Test
    fun aFailedCopyLosesNothing() {
        addBook()
        repeat(3) { backup(it.toLong()) }
        val before = files()
        provider.failWrites = true
        assertThrows(Exception::class.java) { backup(3) }
        assertEquals(before, files())
        assertTrue("no quedan temporales", context.cacheDir.list()!!.none { it.startsWith("copia_") })
    }

    /** Una carpeta de verdad detrás de la misma interfaz que usa el selector de Android. */
    class FakeFolder : DocumentsProvider() {
        lateinit var dir: File
        var failWrites = false
        var failDeletes = false

        private fun file(id: String) = if (id == ROOT) dir else File(dir, id)
        private fun cursor(ids: List<String>) = MatrixCursor(arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME))
            .apply { ids.forEach { addRow(arrayOf(it, file(it).name)) } }

        override fun onCreate() = true
        override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(emptyArray())
        override fun queryDocument(id: String, projection: Array<out String>?): Cursor = cursor(listOf(id))
        override fun queryChildDocuments(parent: String, projection: Array<out String>?, sort: String?): Cursor = cursor(dir.list()!!.toList())
        override fun isChildDocument(parent: String, id: String) = true
        override fun createDocument(parent: String, mime: String, name: String): String = name.also { File(dir, it).createNewFile() }
        override fun deleteDocument(id: String) { if (failDeletes) throw IllegalStateException("no se deja"); file(id).delete() }
        override fun openDocument(id: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
            if (failWrites) throw FileNotFoundException("sin sitio")
            return ParcelFileDescriptor.open(file(id), ParcelFileDescriptor.parseMode(mode))
        }
    }

    private companion object {
        const val AUTHORITY = "com.ferlagod.mislibros.pruebas"
        const val ROOT = "raiz"
    }
}
