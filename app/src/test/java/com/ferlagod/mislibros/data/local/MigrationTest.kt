// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Actualizar la app no puede perder libros. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @After
    fun tearDown() = AppDatabase.resetForTesting()

    /** Crea la base de datos tal como la dejaba la versión [version], con su esquema exportado. */
    private fun createOld(version: Int, insert: String) {
        AppDatabase.resetForTesting()
        context.deleteDatabase(AppDatabase.DATABASE_NAME)
        val schema = JSONObject(File("schemas/${AppDatabase::class.java.name}/$version.json").readText()).getJSONObject("database")
        val file = context.getDatabasePath(AppDatabase.DATABASE_NAME).apply { parentFile!!.mkdirs() }
        fun JSONArray.each(block: (JSONObject) -> Unit) = (0 until length()).forEach { block(getJSONObject(it)) }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            schema.getJSONArray("entities").each { e ->
                val table = e.getString("tableName")
                db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
                e.optJSONArray("indices")?.each { db.execSQL(it.getString("createSql").replace("\${TABLE_NAME}", table)) }
            }
            val setup = schema.getJSONArray("setupQueries")
            (0 until setup.length()).forEach { db.execSQL(setup.getString(it)) }
            db.execSQL(insert)
            db.version = version
        }
    }

    @Test
    fun version2KeepsItsBooks() = runBlocking {
        createOld(
            2, "INSERT INTO books (id, title, authors, genre, rating, notes, isbn, synopsis, publisher, language, series, seriesNumber, isRead, progress, priority, sourceUrl, importedFrom, conflictNote, createdAt, updatedAt, isDeleted, syncStatus) " +
                "VALUES ('b1', 'El faro', '[{\"name\":\"Ana Ruiz\"}]', 'Terror', NULL, 'una nota', '', '', '', '', '', '', 0, 69.0, 0, '', '', '', 1, 2, 0, 'SYNCED')"
        )
        val db = AppDatabase.getInstance(context)
        val b = db.bookDao().getById("b1")!!
        assertEquals(listOf("El faro", "una nota", 69.0, "Ana Ruiz"), listOf(b.title, b.notes, b.progress, b.authors.single().name))
        assertTrue(b.isReading && !b.isAbandoned && b.tags.isEmpty() && b.quotes.isEmpty() && b.format == "" && b.loanedTo == "")
        assertNull(b.startedAt)
        assertTrue(db.goalDao().getAll().isEmpty())
    }

    @Test
    fun version1AlsoGetsToTheEnd() = runBlocking {
        createOld(1, "INSERT INTO genres (id, name, position, updatedAt, syncStatus) VALUES ('terror', 'Terror', 0, 1, 'SYNCED')")
        assertEquals("Terror", AppDatabase.getInstance(context).genreDao().getById("terror")!!.name)
    }
}
