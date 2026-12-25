// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.util

import com.ferlagod.mislibros.data.local.model.Author

/** Separa los autores de una celda del Excel y reconoce al mismo autor escrito de varias formas. */
object AuthorNames {

    /** @property doubtful true si se ha tenido que adivinar y conviene que lo mire una persona. */
    data class Parsed(val authors: List<Author>, val doubtful: Boolean)

    private val SUFFIX = Regex("^(jr|sr|ii|iii|iv)\\.?$", RegexOption.IGNORE_CASE)

    /**
     * Separadores vistos en los Excel: « & » (casi siempre), «/», comas y una «y» final.
     *
     * Las trampas:
     * - «Marzán, Jr.» es una persona, no dos.
     * - «José Ortega y Gasset» también es una sola, así que la «y» solo separa si a cada lado hay
     *   al menos nombre y apellido.
     * - «Follett, Ken» es un nombre al revés: se deja como está y se marca como dudoso.
     */
    fun parse(raw: String): Parsed {
        val text = clean(raw)
        if (text.isEmpty()) return Parsed(emptyList(), false)
        var doubtful = false
        val out = mutableListOf<String>()
        for (block in text.split('&', '/', ';', '\n')) {
            val parts = mutableListOf<String>()
            for (piece in block.split(',').map { clean(it) }.filter { it.isNotEmpty() }) {
                if (parts.isNotEmpty() && SUFFIX.matches(piece)) parts[parts.lastIndex] += ", $piece" else parts += piece
            }
            if (parts.size == 2 && parts.none { ' ' in it }) {
                out += parts.joinToString(", ")
                doubtful = true
                continue
            }
            for (part in parts) out += splitByAnd(part)
        }
        return Parsed(out.map { clean(it) }.filter { it.isNotEmpty() }.distinct().map { Author(it) }, doubtful)
    }

    private fun splitByAnd(text: String): List<String> {
        val sides = text.split(Regex("\\s+(?:y|e|and)\\s+")).map { clean(it) }
        return if (sides.size > 1 && sides.all { it.contains(' ') }) sides else listOf(text)
    }

    /** Quita espacios sobrantes, también los «duros» que se cuelan al copiar de una web. */
    fun clean(text: String): String = text.replace('\u00A0', ' ').replace(Regex("[ \\t]+"), " ").trim()

    private fun words(name: String): List<String> =
        TextSearch.normalize(name.replace(",", " ")).split(Regex("[\\s.]+")).filter { it.isNotEmpty() && !SUFFIX.matches(it) }

    fun surname(name: String): String = words(name).lastOrNull().orEmpty()

    /** «R. Goscinny» y «René Goscinny» pueden ser la misma persona; «A. Breccia» y «E. Breccia», no. */
    fun compatible(a: String, b: String): Boolean {
        val wa = words(a)
        val wb = words(b)
        if (wa.isEmpty() || wb.isEmpty() || wa.last() != wb.last()) return false
        if (wa.size == 1 || wb.size == 1) return true
        val (x, y) = wa.first() to wb.first()
        return x == y || ((x.length == 1 || y.length == 1) && x[0] == y[0])
    }

    /**
     * Agrupa las variantes de cada autor. Devuelve, para cada nombre, el que lo representa (el más
     * completo). Si un nombre encaja con dos personas distintas no se adivina: se queda aparte.
     */
    fun canonicalNames(names: Collection<String>): Map<String, String> {
        val groups = mutableListOf<String>()
        val result = HashMap<String, String>()
        for (name in names.distinct().sortedWith(compareByDescending<String> { words(it).size }.thenByDescending { it.length }.thenBy { it })) {
            val matches = groups.filter { compatible(it, name) }
            result[name] = if (matches.size == 1) matches[0] else name.also { groups += it }
        }
        return result
    }
}
