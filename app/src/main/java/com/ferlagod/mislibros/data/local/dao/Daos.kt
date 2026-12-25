// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

// Las consultas siguen el patrón de NoteDao y FolderDao de Mis Notas.

package com.ferlagod.mislibros.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.entity.BookSyncBaseEntity
import com.ferlagod.mislibros.data.local.entity.CoverEntity
import com.ferlagod.mislibros.data.local.entity.GenreEntity
import com.ferlagod.mislibros.data.local.model.SyncStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {

    /** Libros visibles: ni en la papelera ni pendientes de borrarse. */
    @Query("SELECT * FROM books WHERE isDeleted = 0 AND syncStatus != 'PENDING_DELETE'")
    fun observeLive(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE isDeleted = 1 AND syncStatus != 'PENDING_DELETE' ORDER BY updatedAt DESC")
    fun observeTrash(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun getById(id: String): BookEntity?

    /** Todas las filas, incluidas la papelera y los borrados pendientes. */
    @Query("SELECT * FROM books")
    suspend fun getAll(): List<BookEntity>

    @Query("SELECT * FROM books WHERE syncStatus = :status")
    suspend fun getByStatus(status: SyncStatus): List<BookEntity>

    @Query("SELECT COUNT(*) FROM books WHERE isDeleted = 0 AND syncStatus != 'PENDING_DELETE'")
    suspend fun countLive(): Int

    @Upsert
    suspend fun upsert(book: BookEntity)

    @Upsert
    suspend fun upsertAll(books: List<BookEntity>)

    @Query("UPDATE books SET isDeleted = :deleted, syncStatus = 'PENDING_UPLOAD', updatedAt = :now WHERE id = :id AND syncStatus != 'PENDING_DELETE'")
    suspend fun setTrashed(id: String, deleted: Boolean, now: Long = System.currentTimeMillis())

    /** Borrado definitivo: la próxima sincronización sube una lápida y quita la fila. */
    @Query("UPDATE books SET syncStatus = 'PENDING_DELETE', updatedAt = :now WHERE isDeleted = 1")
    suspend fun markTrashForPurge(now: Long = System.currentTimeMillis())

    @Query("DELETE FROM books WHERE syncStatus = 'PENDING_DELETE'")
    suspend fun deletePendingPurge()

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deletePermanently(id: String)

    /**
     * Marca como sincronizado solo si el libro no ha cambiado mientras se subía.
     * Devuelve 0 si el usuario lo editó entretanto.
     */
    @Query("UPDATE books SET syncStatus = 'SYNCED', remoteEtag = :etag WHERE id = :id AND updatedAt = :updatedAt AND syncStatus = 'PENDING_UPLOAD'")
    suspend fun markSynced(id: String, updatedAt: Long, etag: String?): Int

    @Query("UPDATE books SET remoteEtag = :etag WHERE id = :id")
    suspend fun setRemoteEtag(id: String, etag: String?)

    @Query("UPDATE books SET syncStatus = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: String, status: SyncStatus)

    /** El fichero desapareció del servidor: a la papelera (recuperable) y pendiente de subir. */
    @Query("UPDATE books SET isDeleted = 1, syncStatus = 'PENDING_UPLOAD', remoteEtag = NULL, updatedAt = CASE WHEN isDeleted = 1 THEN updatedAt ELSE :now END WHERE id = :id")
    suspend fun trashForReupload(id: String, now: Long = System.currentTimeMillis())

    /**
     * Al conectar una cuenta se olvida lo que se sabía del servidor. Todo queda pendiente de
     * subir, así nunca se acepta a ciegas la versión de un servidor que aún no conocemos.
     */
    @Query("UPDATE books SET remoteEtag = NULL, syncStatus = CASE WHEN syncStatus = 'SYNCED' THEN 'PENDING_UPLOAD' ELSE syncStatus END")
    suspend fun resetSyncMetadata()

    // --- Versión común con el servidor ---

    @Query("SELECT * FROM book_sync_base WHERE bookId = :id")
    suspend fun getBase(id: String): BookSyncBaseEntity?

    @Upsert
    suspend fun upsertBase(base: BookSyncBaseEntity)

    @Query("DELETE FROM book_sync_base")
    suspend fun clearBases()

    @Query("DELETE FROM book_sync_base WHERE bookId NOT IN (SELECT id FROM books)")
    suspend fun deleteOrphanBases()
}

@Dao
interface GenreDao {

    @Query("SELECT * FROM genres WHERE syncStatus != 'PENDING_DELETE' ORDER BY position, name")
    fun observe(): Flow<List<GenreEntity>>

    @Query("SELECT * FROM genres")
    suspend fun getAll(): List<GenreEntity>

    @Query("SELECT * FROM genres WHERE id = :id")
    suspend fun getById(id: String): GenreEntity?

    @Query("SELECT * FROM genres WHERE syncStatus = :status")
    suspend fun getByStatus(status: SyncStatus): List<GenreEntity>

    @Upsert
    suspend fun upsert(genre: GenreEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(genres: List<GenreEntity>)

    @Query("UPDATE genres SET syncStatus = 'PENDING_DELETE', updatedAt = :now WHERE id = :id")
    suspend fun markForDelete(id: String, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM genres WHERE id = :id")
    suspend fun deletePermanently(id: String)

    @Query("DELETE FROM genres WHERE syncStatus = 'PENDING_DELETE'")
    suspend fun deletePendingPurge()

    @Query("UPDATE genres SET syncStatus = 'SYNCED', remoteEtag = :etag WHERE id = :id AND updatedAt = :updatedAt AND syncStatus = 'PENDING_UPLOAD'")
    suspend fun markSynced(id: String, updatedAt: Long, etag: String?): Int

    @Query("UPDATE genres SET remoteEtag = :etag WHERE id = :id")
    suspend fun setRemoteEtag(id: String, etag: String?)

    @Query("UPDATE genres SET syncStatus = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: String, status: SyncStatus)

    @Query("UPDATE genres SET remoteEtag = NULL, syncStatus = CASE WHEN syncStatus = 'SYNCED' THEN 'PENDING_UPLOAD' ELSE syncStatus END")
    suspend fun resetSyncMetadata()
}

@Dao
interface CoverDao {

    @Upsert
    suspend fun upsert(cover: CoverEntity)

    @Query("SELECT * FROM covers")
    suspend fun getAll(): List<CoverEntity>

    @Query("SELECT * FROM covers WHERE isUploaded = 0")
    suspend fun getPendingUpload(): List<CoverEntity>

    @Query("UPDATE covers SET isUploaded = 1 WHERE id = :id")
    suspend fun markUploaded(id: String)

    @Query("UPDATE covers SET isUploaded = 0")
    suspend fun markAllPendingUpload()

    @Query("DELETE FROM covers WHERE id = :id")
    suspend fun delete(id: String)
}
