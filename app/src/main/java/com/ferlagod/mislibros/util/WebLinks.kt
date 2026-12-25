// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.util

/** Encuentra direcciones web dentro de un texto. En los Excel están escritas sin «https://». */
object WebLinks {

    private val LINK = Regex("(?i)\\b(?:https?://|www\\.)?[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.[a-z]{2,24}(?::\\d+)?(?:/[^\\s<>\"]*)?")
    private val ONLY_HOST_TLD = setOf("com", "es", "org", "net", "eu", "info", "io", "social", "cat", "gal", "eus", "blog", "app")

    data class Link(val range: IntRange, val url: String)

    fun find(text: String): List<Link> = LINK.findAll(text).mapNotNull { m ->
        val raw = m.value.trimEnd('.', ',', ';', ':', ')', '!', '?')
        val explicit = raw.startsWith("http", ignoreCase = true) || raw.startsWith("www.", ignoreCase = true)
        val tld = raw.substringAfter("://").substringBefore('/').substringBefore(':').substringAfterLast('.').lowercase()
        // «fin.Después» también tiene un punto en medio: sin http ni www se exige un final conocido.
        if (!explicit && tld !in ONLY_HOST_TLD) return@mapNotNull null
        // Una dirección de correo no es una web.
        if (m.range.first > 0 && text[m.range.first - 1] == '@') return@mapNotNull null
        Link(m.range.first until m.range.first + raw.length, if (raw.startsWith("http", ignoreCase = true)) raw else "https://$raw")
    }.toList()

    fun first(text: String): String? = find(text).firstOrNull()?.url
}
