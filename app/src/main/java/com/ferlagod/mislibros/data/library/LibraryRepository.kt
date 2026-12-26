// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.library

import android.content.Context
import androidx.room.withTransaction
import com.ferlagod.mislibros.data.cover.CoverStore
import com.ferlagod.mislibros.data.local.AppDatabase
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.entity.CoverEntity
import com.ferlagod.mislibros.data.local.entity.GenreEntity
import com.ferlagod.mislibros.data.local.entity.GoalEntity
import com.ferlagod.mislibros.data.local.model.Genres
import com.ferlagod.mislibros.data.local.model.SyncStatus
import com.ferlagod.mislibros.data.local.model.Tags
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * La puerta de entrada a los datos: las pantallas nunca tocan la base de datos directamente.
 * Así hay un solo sitio donde se marca cada cambio como «pendiente de subir».
 */
class LibraryRepository(context: Context) {

    private val database = AppDatabase.getInstance(context)
    private val bookDao = database.bookDao()
    private val genreDao = database.genreDao()
    private val coverDao = database.coverDao()
    private val goalDao = database.goalDao()
    private val covers = CoverStore(context)

    val books: Flow<List<BookEntity>> = bookDao.observeLive()
    val trash: Flow<List<BookEntity>> = bookDao.observeTrash()
    val genres: Flow<List<GenreEntity>> = genreDao.observe()

    suspend fun seedGenres() {
        // Solo la primera vez: si has borrado géneros, no deben volver a aparecer.
        if (genreDao.getAll().isEmpty()) genreDao.insertIfMissing(Genres.initialEntities())
    }

    suspend fun get(id: String): BookEntity? = bookDao.getById(id)

    suspend fun save(book: BookEntity) = database.withTransaction {
        val current = bookDao.getById(book.id)
        bookDao.upsert(ready(book, current))
        addGenre(book.genre)
    }

    /** Todo o nada, como [updateAll]. */
    suspend fun saveAll(books: List<BookEntity>) = database.withTransaction { books.forEach { save(it) } }

    /** Deja el libro coherente (un leído no tiene progreso ni está abandonado) y pendiente de subir. */
    private fun ready(book: BookEntity, current: BookEntity?): BookEntity = book.copy(
        title = book.title.trim(),
        progress = if (book.isRead) null else book.progress?.coerceIn(0.0, 100.0),
        isAbandoned = book.isAbandoned && !book.isRead,
        startedAt = when {
            book.isWishlist -> null
            // Se empieza ahora: da igual desde qué pantalla se haya pasado a «Leyendo».
            book.isReading && book.startedAt == null && current?.isReading != true -> System.currentTimeMillis()
            else -> book.startedAt
        },
        tags = Tags.clean(book.tags),
        loanedTo = book.loanedTo.trim(),
        updatedAt = nextTimestamp(current),
        syncStatus = SyncStatus.PENDING_UPLOAD,
        // La sincronización pudo cambiar el ETag mientras se editaba: vale el de la base.
        remoteEtag = current?.remoteEtag
    )

    /** Aplica el mismo cambio a varios libros. Todo o nada: si algo falla, no queda a medias. */
    suspend fun updateAll(ids: Collection<String>, change: (BookEntity) -> BookEntity) = database.withTransaction {
        for (id in ids) {
            val current = bookDao.getById(id) ?: continue
            if (current.syncStatus == SyncStatus.PENDING_DELETE) continue
            val changed = change(current)
            if (changed == current) continue
            bookDao.upsert(ready(changed, current))
            addGenre(changed.genre)
        }
    }

    /** Guarda [merged] y manda las otras fichas a la papelera, de donde se pueden recuperar. */
    suspend fun mergeDuplicates(merged: BookEntity, others: List<String>) = database.withTransaction {
        save(merged)
        others.filter { it != merged.id }.forEach { bookDao.setTrashed(it, true) }
    }

    // --- Objetivos anuales ---

    val goals: Flow<Map<Int, Int>> = goalDao.observe().map { list -> list.filter { it.books > 0 }.associate { it.year to it.books } }

    suspend fun setGoal(year: Int, books: Int) = goalDao.upsertAll(listOf(GoalEntity(year, books)))

    /** Objetivo que venía de la versión 1.0. Fecha 1: si en el servidor ya hay otro, gana ese. */
    suspend fun importOldGoal(year: Int, books: Int) {
        if (books > 0 && goalDao.getAll().none { it.year == year }) goalDao.upsertAll(listOf(GoalEntity(year, books, updatedAt = 1)))
    }

    /** Siempre avanza, aunque el reloj del móvil se haya atrasado. */
    private fun nextTimestamp(current: BookEntity?): Long = maxOf(System.currentTimeMillis(), (current?.updatedAt ?: 0) + 1)

    /**
     * Guarda los libros de una importación. El id se calcula con los datos del Excel, así que
     * puede existir ya:
     * - si el que hay está en la papelera, se recupera;
     * - si está vivo, el importado recibe otro id, porque si no se perdería lo que hayas editado.
     */
    suspend fun importBooks(books: List<BookEntity>) = database.withTransaction {
        for (book in books) {
            val current = bookDao.getById(book.id)
            val inTrash = current != null && (current.isDeleted || current.syncStatus == SyncStatus.PENDING_DELETE)
            val id = if (current == null || inTrash) book.id else UUID.randomUUID().toString()
            bookDao.upsert(book.copy(id = id, remoteEtag = current?.remoteEtag?.takeIf { inTrash }, syncStatus = SyncStatus.PENDING_UPLOAD, updatedAt = nextTimestamp(current)))
            addGenre(book.genre)
        }
    }

    suspend fun setTrashed(ids: Collection<String>, trashed: Boolean) = database.withTransaction { ids.forEach { bookDao.setTrashed(it, trashed) } }

    /** @param hasServer sin servidor no hay a quién avisar del borrado, así que se quita ya. */
    suspend fun emptyTrash(hasServer: Boolean) {
        bookDao.markTrashForPurge()
        if (!hasServer) bookDao.deletePendingPurge()
    }

    // --- Portadas ---

    /** Guarda una imagen y devuelve su id, o null si no se puede leer como imagen. */
    suspend fun addCover(bytes: ByteArray, alreadyJpeg: Boolean = false): String? = withContext(Dispatchers.IO) {
        val jpeg = if (alreadyJpeg) bytes else CoverStore.toJpeg(bytes) ?: return@withContext null
        val id = UUID.randomUUID().toString()
        covers.write(id, jpeg)
        coverDao.upsert(CoverEntity(id))
        id
    }

    /**
     * Borra las portadas que ya no usa nadie (por ejemplo, de una ficha que no se llegó a guardar).
     * Con Nextcloud conectado lo hace la sincronización, que además limpia el servidor.
     */
    suspend fun cleanLocalCovers() = withContext(Dispatchers.IO) {
        val used = bookDao.getAll().mapNotNullTo(HashSet()) { it.coverId }
        val limit = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        coverDao.getAll().filter { it.id !in used && it.createdAt < limit }.forEach {
            covers.delete(it.id)
            coverDao.delete(it.id)
        }
    }

    // --- Géneros ---

    suspend fun addGenre(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val id = Genres.idFor(clean)
        val current = genreDao.getById(id)
        if (current != null && current.syncStatus != SyncStatus.PENDING_DELETE) return
        val position = (genreDao.getAll().maxOfOrNull { it.position } ?: -1) + 1
        genreDao.upsert(GenreEntity(id, clean, position, remoteEtag = current?.remoteEtag))
    }

    /**
     * Cambia el nombre en el catálogo y en todos los libros que lo usan.
     * [hasServer] como en [deleteGenre]: sin servidor, el nombre antiguo se borra ya.
     */
    suspend fun renameGenre(genre: GenreEntity, newName: String, hasServer: Boolean) = database.withTransaction {
        val clean = newName.trim()
        if (clean.isEmpty() || clean == genre.name) return@withTransaction
        val newId = Genres.idFor(clean)
        if (newId == genre.id) {
            genreDao.upsert(genre.copy(name = clean, updatedAt = System.currentTimeMillis(), syncStatus = SyncStatus.PENDING_UPLOAD))
        } else {
            val target = genreDao.getById(newId)
            // Si ya existía uno con ese nombre, los dos se quedan en uno.
            if (target == null || target.syncStatus == SyncStatus.PENDING_DELETE) {
                genreDao.upsert(GenreEntity(newId, clean, genre.position, remoteEtag = target?.remoteEtag))
            }
            genreDao.markForDelete(genre.id)
            if (!hasServer) genreDao.deletePendingPurge()
        }
        val finalName = genreDao.getById(newId)?.name ?: clean
        val changed = bookDao.getAll().filter { it.genre == genre.name && it.syncStatus != SyncStatus.PENDING_DELETE }
        bookDao.upsertAll(changed.map { it.copy(genre = finalName, updatedAt = nextTimestamp(it), syncStatus = SyncStatus.PENDING_UPLOAD) })
    }

    /** Quita el género del catálogo. Los libros que lo tenían lo conservan: no se pierde el dato. */
    suspend fun deleteGenre(genre: GenreEntity, hasServer: Boolean) {
        genreDao.markForDelete(genre.id)
        if (!hasServer) genreDao.deletePendingPurge()
    }
}
