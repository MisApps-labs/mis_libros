// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.remote

import com.ferlagod.mislibros.data.remote.http.HttpClientProvider.secured
import com.ferlagod.mislibros.data.remote.webdav.WebDavClient
import com.ferlagod.mislibros.util.TooLargeException
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.InetAddress

class RedirectTest {

    private lateinit var server: MockWebServer

    /** Cualquier nombre lleva al servidor de prueba: así se puede «salir a internet» sin red. */
    private val client = OkHttpClient.Builder()
        .dns(object : Dns { override fun lookup(hostname: String) = listOf(InetAddress.getLoopbackAddress()) })
        .secured().build()

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { server.shutdown() }

    private fun get(url: String) = client.newCall(Request.Builder().url(url).build()).execute().use { it.code }

    @Test
    fun aLocalServerCannotSendUsToUnencryptedInternet() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "http://ejemplo.org:${server.port}/robo"))
        assertThrows(IOException::class.java) { get("http://nas.local:${server.port}/") }
        assertEquals("la segunda petición no llega a salir", 1, server.requestCount)
    }

    @Test
    fun redirectsInsideTheLocalNetworkStillWork() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "http://otro.local:${server.port}/"))
        server.enqueue(MockResponse().setBody("ok"))
        assertEquals(200, get("http://nas.local:${server.port}/"))
        assertFalse("nunca se cambia entre HTTPS y HTTP", client.followSslRedirects)
    }

    @Test
    fun hugeDownloadsAreCut() {
        server.enqueue(MockResponse().setBody(Buffer().write(ByteArray(26 * 1024 * 1024))))
        val dav = WebDavClient(server.url("/dav").toString(), "ana", "x", client)
        assertThrows(TooLargeException::class.java) { runBlocking { dav.download("libro_x.json") } }
    }
}
