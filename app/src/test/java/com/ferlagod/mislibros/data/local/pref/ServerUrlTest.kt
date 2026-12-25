// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros
// Código reutilizado de Mis Notas (misma licencia y mismo autor), adaptado a libros.

package com.ferlagod.mislibros.data.local.pref

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerUrlTest {

    @Test
    fun plainServerIsKept() {
        assertEquals("https://nube.ejemplo.es", ServerUrl.normalize(" https://nube.ejemplo.es/ "))
    }

    @Test
    fun personalRootGetsAppFolder() {
        assertEquals(
            "https://nube.ejemplo.es/remote.php/dav/files/ana/MisLibros",
            ServerUrl.normalize("https://nube.ejemplo.es/remote.php/dav/files/ana/")
        )
    }

    @Test
    fun chosenSubfolderIsKept() {
        assertEquals(
            "https://nube.ejemplo.es/remote.php/dav/files/ana/Notas",
            ServerUrl.normalize("https://nube.ejemplo.es/remote.php/dav/files/ana/Notas/")
        )
    }

    @Test
    fun genericWebDavAddressesBecomeTheServer() {
        assertEquals("https://nube.ejemplo.es", ServerUrl.normalize("https://nube.ejemplo.es/remote.php/webdav/"))
        assertEquals("https://nube.ejemplo.es/nextcloud", ServerUrl.normalize("https://nube.ejemplo.es/nextcloud/remote.php/dav"))
    }

    @Test
    fun missingSchemeBecomesHttps() {
        assertEquals("https://nube.ejemplo.es", ServerUrl.normalize("nube.ejemplo.es"))
        assertEquals("http://192.168.1.10:8080/dav", ServerUrl.normalizeWebDav("http://192.168.1.10:8080/dav/"))
    }

    @Test
    fun localHostsAreRecognised() {
        listOf("localhost", "192.168.1.10", "10.0.0.2", "172.20.1.1", "100.101.102.103", "nas.local", "nas.lan", "nas", "fd12::1")
            .forEach { assertTrue(it, ServerUrl.isLocalHost(it)) }
        listOf("nube.ejemplo.es", "8.8.8.8", "172.32.0.1", "192.169.0.1", "100.128.0.1", "2001:db8::1")
            .forEach { assertFalse(it, ServerUrl.isLocalHost(it)) }
    }

    @Test
    fun disguisedPublicAddressesAreNotLocal() {
        // 8.8.8.8 escrito como número, en hexadecimal y con un cero delante; y IPv6 que solo se parecen.
        listOf("134744072", "0x8080808", "0X08080808", "010.0.0.1", "+10.0.0.1", "fc::1", "fd::1", "fe8::1", "fec0::1", "fcxx::1")
            .forEach { assertFalse(it, ServerUrl.isLocalHost(it)) }
        listOf("fc00::1", "fdff::1", "fe80::1", "febf::1", "[fd12:3456::1]", "::1", "nas2", "0xnas")
            .forEach { assertTrue(it, ServerUrl.isLocalHost(it)) }
        assertFalse(ServerUrl.isAllowed("http://134744072/dav"))
    }

    @Test
    fun httpOnlyAllowedOnLocalNetwork() {
        assertTrue(ServerUrl.isAllowed("https://nube.ejemplo.es"))
        assertTrue(ServerUrl.isAllowed("http://192.168.1.10/dav"))
        assertTrue(ServerUrl.isAllowed("http://[fd12::1]:8080/dav"))
        assertFalse(ServerUrl.isAllowed("http://nube.ejemplo.es"))
        assertFalse(ServerUrl.isAllowed("ftp://192.168.1.10"))
    }
}
