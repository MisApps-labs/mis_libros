// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.local.model

import com.ferlagod.mislibros.util.TextSearch

/** Etiquetas libres: «verano», «club de lectura», «para regalar»… */
object Tags {
    /** «Club de lectura» y «club de  LECTURA» son la misma. */
    fun key(tag: String): String = TextSearch.normalize(tag).replace(Regex("\\s+"), " ").trim()

    /** Quita espacios de sobra, vacías y repetidas. Las comas separan etiquetas al escribirlas. */
    fun clean(tags: Iterable<String>): List<String> = tags
        .map { it.replace(',', ' ').replace(Regex("\\s+"), " ").trim().removePrefix("#") }
        .filter { it.isNotEmpty() }.distinctBy { key(it) }

    fun parse(text: String): List<String> = clean(text.split(',', ';', '\n'))
}
