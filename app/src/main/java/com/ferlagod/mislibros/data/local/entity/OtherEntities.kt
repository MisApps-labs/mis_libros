// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.ferlagod.mislibros.data.local.model.SyncStatus

/** Un género del catálogo editable. */
@Entity(tableName = "genres")
data class GenreEntity(
    /** Sale del nombre («Cómic Europeo» → «comic-europeo»): dos móviles crean el mismo id. */
    @PrimaryKey val id: String,
    val name: String,
    val position: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
    val syncStatus: SyncStatus = SyncStatus.PENDING_UPLOAD,
    val remoteEtag: String? = null
)

/**
 * Última versión de cada libro que compartieron el móvil y el servidor, en JSON.
 * Hace falta para saber qué cambió cada lado cuando los dos editan a la vez.
 */
@Entity(tableName = "book_sync_base")
data class BookSyncBaseEntity(@PrimaryKey val bookId: String, val json: String)

/** Cuántos libros quieres leer en un año. 0 = quitaste el objetivo (hay que recordarlo para sincronizarlo). */
@Entity(tableName = "goals")
data class GoalEntity(@PrimaryKey val year: Int, val books: Int, val updatedAt: Long = System.currentTimeMillis())

/** Una portada guardada en el móvil. No cambian nunca: una portada nueva es un id nuevo. */
@Entity(tableName = "covers")
data class CoverEntity(
    @PrimaryKey val id: String,
    val isUploaded: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)
