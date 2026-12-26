// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.local.model

import com.ferlagod.mislibros.util.TextSearch

/**
 * En qué se lee el libro. En la base de datos y en el JSON va [key], no el nombre del enum: así el
 * fichero se entiende solo y se le puede cambiar el texto a la app sin tocar los datos.
 */
enum class BookFormat(val key: String, private vararg val aliases: String) {
    PAPER("papel", "tapa", "bolsillo", "paperback", "hardcover", "mass market", "print", "rustica"),
    // Va antes que EBOOK porque «digital audio» y «audiobook» también contienen sus palabras.
    AUDIO("audiolibro", "audio"),
    EBOOK("ebook", "e-book", "electronico", "digital", "kindle", "epub", "mobi", "azw", "pdf"),
    COMIC("comic", "manga", "graphic novel", "novela grafica"),
    LIBRARY("biblioteca", "library");

    companion object {
        fun fromKey(key: String): BookFormat? = entries.firstOrNull { it.key == key }

        /** «Mass Market Paperback», «Kindle Edition» o «epub, pdf» → el que corresponda, o vacío. */
        fun keyFor(raw: String): String {
            val text = TextSearch.normalize(raw)
            if (text.isBlank()) return ""
            val found = entries.sortedBy { it != AUDIO }.firstOrNull { f -> f.key in text || f.aliases.any { it in text } }
            return found?.key.orEmpty()
        }
    }
}
