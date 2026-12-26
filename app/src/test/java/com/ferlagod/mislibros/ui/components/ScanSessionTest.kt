// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScanSessionTest {

    @Test
    fun eachBookIsReportedOnce() {
        val scans = ScanSession()
        assertEquals(ScanNotice("a", true), scans.onCode("a", emptySet(), 0))
        // La cámara lo sigue viendo, y al añadirlo ya está en la lista: no es una repetición.
        for (t in 100L..5_000L step 100) assertNull(scans.onCode("a", setOf("a"), t))
        assertEquals("otro libro", ScanNotice("b", true), scans.onCode("b", setOf("a"), 5_100))
        assertEquals("se vuelve a enseñar", ScanNotice("a", false), scans.onCode("a", setOf("a", "b"), 5_200))
        assertNull(scans.onCode("a", setOf("a", "b"), 5_300))
        assertEquals("después de apartarlo", ScanNotice("a", false), scans.onCode("a", setOf("a", "b"), 9_000))
        assertEquals("de una sesión anterior", ScanNotice("c", false), scans.onCode("c", setOf("c"), 9_100))
    }
}
