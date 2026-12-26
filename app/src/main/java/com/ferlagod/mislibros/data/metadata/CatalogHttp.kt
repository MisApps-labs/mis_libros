// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.metadata

import com.ferlagod.mislibros.data.remote.http.HttpClientProvider
import com.ferlagod.mislibros.data.remote.http.HttpClientProvider.secured
import com.ferlagod.mislibros.util.readLimited
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Cliente para los catálogos públicos. Es distinto del de Nextcloud a propósito: así es imposible
 * que tu usuario o tu contraseña acaben en una web de terceros. No guarda cookies.
 */
class CatalogHttp(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(CookieJar.NO_COOKIES)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .secured()
        .build()
) {

    /**
     * Para peticiones con cabeceras propias, que pueden llevar una clave. OkHttp las repetiría al
     * seguir una redirección, aunque fuera a otra web: aquí no se sigue ninguna.
     */
    private val direct by lazy { client.newBuilder().followRedirects(false).build() }

    class HttpException(val code: Int) : IOException("HTTP $code")

    suspend fun getText(url: String, headers: Map<String, String> = emptyMap()): String = get(url, "application/json", MAX_JSON, headers).toString(Charsets.UTF_8)

    suspend fun getImage(url: String): ByteArray = get(url, "image/jpeg,image/png,image/webp,image/*;q=0.8", MAX_IMAGE)

    private suspend fun get(url: String, accept: String, max: Int, headers: Map<String, String> = emptyMap()): ByteArray {
        val request = Request.Builder().url(url)
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .header("Accept", accept)
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()
        val response = (if (headers.isEmpty()) client else direct).newCall(request).await()
        return withContext(Dispatchers.IO) {
            response.use { r ->
                if (!r.isSuccessful) throw HttpException(r.code)
                r.body?.byteStream()?.readLimited(max) ?: throw IOException("Respuesta vacía")
            }
        }
    }

    /** Si el usuario sale de la pantalla, la petición se corta en vez de seguir gastando datos. */
    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isCancelled) cont.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                cont.resume(response) { _, r, _ -> r.close() }
            }
        })
    }

    companion object {
        /**
         * El que usa toda la app. Cada OkHttpClient tiene sus propios hilos y conexiones: crear uno
         * por búsqueda los dejaba vivos varios minutos y obligaba a repetir el saludo TLS.
         */
        val shared: CatalogHttp by lazy { CatalogHttp() }

        private const val MAX_JSON = 6 * 1024 * 1024
        private const val MAX_IMAGE = 12 * 1024 * 1024
    }
}
