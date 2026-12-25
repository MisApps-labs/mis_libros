// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros
// Código reutilizado de Mis Notas (misma licencia y mismo autor), adaptado a libros.

package com.ferlagod.mislibros.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Lápida remota ya procesada (fichero de un libro o género borrado definitivamente).
 * Sirve para no volver a descargarla en cada sincronización.
 */
@Entity(tableName = "remote_tombstones")
data class RemoteTombstoneEntity(
    @PrimaryKey
    @ColumnInfo(name = "fileName")
    val fileName: String,

    @ColumnInfo(name = "etag")
    val etag: String?
)
