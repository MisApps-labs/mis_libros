// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.metadata

import com.ferlagod.mislibros.util.TextSearch
import org.json.JSONArray
import org.json.JSONObject

/** Limpieza de lo que mandan los catálogos: cada uno escribe los idiomas y las fechas a su manera. */
object MetadataText {

    private val LANGUAGES = mapOf(
        "Español" to listOf("es", "spa", "spanish", "espanol", "castellano", "q1321"),
        "Inglés" to listOf("en", "eng", "english", "ingles", "q1860"),
        "Francés" to listOf("fr", "fre", "fra", "french", "francais", "frances", "q150"),
        "Italiano" to listOf("it", "ita", "italian", "italiano", "q652"),
        "Portugués" to listOf("pt", "por", "portuguese", "portugues", "q5146"),
        "Alemán" to listOf("de", "ger", "deu", "german", "deutsch", "aleman", "q188"),
        "Catalán" to listOf("ca", "cat", "catalan", "catala", "q7026"),
        "Gallego" to listOf("gl", "glg", "galician", "galego", "gallego", "q9307"),
        "Euskera" to listOf("eu", "eus", "baq", "basque", "euskara", "euskera", "q8752"),
        "Japonés" to listOf("ja", "jpn", "japanese", "japones", "q5287")
    )

    /** «spa», «Spanish» y «Español» → «Español». Lo que no se conoce se deja como viene. */
    fun language(raw: String): String {
        val key = TextSearch.normalize(raw.substringAfterLast('/').removePrefix("wd:")).trim()
        LANGUAGES.entries.firstOrNull { key in it.value }?.let { return it.key }
        // «Q12345» o «und» no le dicen nada a nadie.
        return if (key.matches(Regex("q\\d+")) || key.length <= 3) "" else raw.trim()
    }

    /** «May 2003», «2003-05-01» o «2003» → 2003. */
    fun year(raw: String): Int? = Regex("(?<!\\d)(1[4-9]\\d{2}|20\\d{2})(?!\\d)").find(raw)?.value?.toInt()

    /** Cuenta palabras muy corrientes de cada idioma. Para distinguir español de inglés sobra. */
    fun looksSpanish(text: String): Boolean {
        val words = TextSearch.normalize(text).split(Regex("[^a-z]+"))
        return words.count { it in SPANISH } > words.count { it in ENGLISH }
    }

    private val SPANISH = setOf("de", "la", "el", "que", "en", "los", "las", "una", "un", "su", "del", "con", "por", "se")
    private val ENGLISH = setOf("the", "of", "and", "to", "in", "is", "his", "her", "with", "for", "that", "an", "from")

    /** Quita las etiquetas HTML y el Markdown de los enlaces, y conserva los párrafos. */
    fun plain(raw: String): String = raw
        .replace(Regex("(?i)<br\\s*/?>|</p>|</li>"), "\n")
        .replace(Regex("<[^>]{1,500}>"), "")
        .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
        .replace(Regex("&#(\\d{1,6});")) { m ->
            m.groupValues[1].toInt().takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }.orEmpty()
        }
        .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#x27;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        .replace("\r", "")
        .replace(Regex("[ \\t]+\\n"), "\n").replace(Regex("\\n{3,}"), "\n\n").trim()
}

// Atajos para leer JSON ajeno sin que un campo raro tumbe toda la respuesta.

internal fun JSONObject.text(name: String): String = if (isNull(name)) "" else optString(name).trim()

internal fun JSONObject.number(name: String): Int? = if (isNull(name)) null else optInt(name).takeIf { it > 0 }

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

internal fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { i -> opt(i)?.takeIf { it !is JSONObject && it != JSONObject.NULL }?.toString()?.trim() }.filter { it.isNotEmpty() }
