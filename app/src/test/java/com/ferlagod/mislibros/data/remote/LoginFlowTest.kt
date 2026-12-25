// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros
// Código reutilizado de Mis Notas (misma licencia y mismo autor), adaptado a libros.

package com.ferlagod.mislibros.data.remote

import com.ferlagod.mislibros.data.remote.nextcloud.LoginFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LoginFlowTest {

    @Test
    fun httpsAddressesAreKept() {
        val url = "https://login.example.org/index.php/login/v2/flow/abc"
        assertEquals(url, LoginFlow.secureUrl(url, "https://cloud.example.org"))
    }

    @Test
    fun thePasswordIsOnlyCollectedFromTheChosenServer() {
        val base = "https://cloud.example.org/nextcloud"
        val poll = "https://cloud.example.org/login/v2/poll"
        assertEquals(poll, LoginFlow.secureUrl(poll, base, sameHost = true))
        assertEquals(poll, LoginFlow.secureUrl(poll.replace("https", "http"), base, sameHost = true))
        for (other in listOf("https://otro.example.org/poll", "http://otro.example.org/poll")) {
            assertThrows(LoginFlow.OtherHostException::class.java) { LoginFlow.secureUrl(other, base, sameHost = true) }
        }
    }

    @Test
    fun startRejectsAPollEndpointOnAnotherServer() {
        val server = MockWebServer().apply { start() }
        fun answer(poll: String) = server.enqueue(MockResponse().setBody("""{"login":"${server.url("/flow")}","poll":{"endpoint":"$poll","token":"t"}}"""))
        val flow = LoginFlow(OkHttpClient())
        try {
            answer("https://otro.example.org/poll")
            assertThrows(LoginFlow.OtherHostException::class.java) { runBlocking { flow.start(server.url("/").toString()) } }
            answer(server.url("/poll").toString())
            assertEquals("t", runBlocking { flow.start(server.url("/").toString()) }.token)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun httpFromAMisconfiguredProxyIsUpgraded() {
        assertEquals(
            "https://cloud.example.org:8443/login/v2/poll",
            LoginFlow.secureUrl("http://cloud.example.org/login/v2/poll", "https://cloud.example.org:8443/nextcloud")
        )
        // También en la red local: si se conectó por HTTPS, no se baja a HTTP.
        assertEquals("https://nas.local/poll", LoginFlow.secureUrl("http://nas.local/poll", "https://nas.local"))
    }

    @Test
    fun httpToAnotherServerIsRejected() {
        for (base in listOf("https://cloud.example.org", "http://192.168.1.10")) {
            assertThrows(LoginFlow.InsecureException::class.java) {
                LoginFlow.secureUrl("http://otro.example.org/login/v2/poll", base)
            }
        }
    }

    @Test
    fun httpIsKeptOnlyIfTheUserChoseItOnTheLocalNetwork() {
        val url = "http://192.168.1.10/login/v2/poll"
        assertEquals(url, LoginFlow.secureUrl(url, "http://192.168.1.10"))
    }
}
