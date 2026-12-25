// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.metadata

/**
 * Un catálogo de libros. Para añadir otro: implementa esta interfaz, añade su [SourceId] y créalo
 * en [MetadataService]. Si algo va mal, lanza la excepción: el servicio la recoge y sigue con los demás.
 */
interface MetadataSource {
    val id: SourceId

    suspend fun search(query: String): List<BookCandidate>

    suspend fun byIsbn(isbn: String): List<BookCandidate>

    /** Todo lo que se sabe del resultado con clave [key]. null si ya no existe. */
    suspend fun details(key: String): BookCandidate?
}
