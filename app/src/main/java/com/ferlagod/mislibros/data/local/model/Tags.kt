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

    /** Las de [used] que todavía no están escritas en [text]. */
    fun missing(used: List<String>, text: String): List<String> {
        val written = parse(text).map { key(it) }.toSet()
        return used.filter { key(it) !in written }
    }

    /**
     * Añade [tag] a lo escrito en [text]. Si lo último es solo el principio de esa etiqueta, la
     * completa: con «mar, fan», tocar «fantasía» no deja un «fan» suelto. Si ya es una de las
     * [used], se respeta.
     */
    fun add(text: String, tag: String, used: List<String>): String {
        val tags = parse(text)
        val last = tags.lastOrNull()?.takeIf { text.trimEnd().last() !in ",;" }
        val halfWritten = last != null && key(tag).startsWith(key(last)) && used.none { key(it) == key(last) }
        return clean((if (halfWritten) tags.dropLast(1) else tags) + tag).joinToString(", ")
    }
}
