// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.components

/** Lo último que ha leído el escáner, para enseñarlo encima de la cámara. */
internal data class ScanNotice(val isbn: String, val isNew: Boolean)

/**
 * Decide qué hacer con cada código que ve la cámara. La cámara ve el mismo libro muchas veces por
 * segundo: solo cuenta la primera, hasta que se aparta y se vuelve a enseñar.
 */
internal class ScanSession {

    private val seen = HashSet<String>()
    private var last = ""
    private var lastAt = 0L

    /** null si es el mismo código que ya se estaba viendo. [queued] son los que ya están en la lista. */
    fun onCode(isbn: String, queued: Set<String>, now: Long): ScanNotice? {
        val stillThere = isbn == last && now - lastAt < GAP_MS
        last = isbn
        lastAt = now
        if (stillThere) return null
        return ScanNotice(isbn, isNew = seen.add(isbn) && isbn !in queued)
    }

    private companion object {
        const val GAP_MS = 2_000L
    }
}
