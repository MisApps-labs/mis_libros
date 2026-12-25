// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.local.model

import com.ferlagod.mislibros.data.local.entity.GenreEntity
import com.ferlagod.mislibros.util.TextSearch

/** Catálogo inicial: los géneros de la hoja «Referencia» de los Excel, en el mismo orden. */
object Genres {

    val INITIAL = listOf(
        "Fantasía", "Ciencia ficción", "Terror", "Romántica", "Thriller", "C. Sociales",
        "Aventuras", "Cómics Americano", "Cómic Europeo", "Manga", "No ficción", "Divulgación"
    )

    /** RemoteCodec solo acepta ids de hasta 80 caracteres. */
    private const val MAX_ID = 80

    fun idFor(name: String): String =
        TextSearch.normalize(name).replace(Regex("[^a-z0-9]+"), "-").take(MAX_ID).trim('-').ifEmpty { "genero" }

    /**
     * La fecha es 1 (casi 1970) a propósito: si en el servidor ya hay un género cambiado o
     * borrado por el usuario, siempre será más nuevo que este y ganará.
     */
    fun initialEntities(): List<GenreEntity> =
        INITIAL.mapIndexed { i, name -> GenreEntity(id = idFor(name), name = name, position = i, updatedAt = 1L) }
}
