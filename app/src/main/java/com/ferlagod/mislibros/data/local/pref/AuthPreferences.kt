// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

// Adaptado de AuthPreferences de Mis Notas, sin la parte del cifrado de extremo a extremo.
@file:Suppress("DEPRECATION") // security-crypto está deprecado, pero no hay un sustituto estable equivalente

package com.ferlagod.mislibros.data.local.pref

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Cuenta de Nextcloud (o de otro WebDAV). */
data class NextcloudCredentials(
    val serverUrl: String,
    val username: String,
    val appPassword: String,
    val kind: ServerKind = ServerKind.NEXTCLOUD
)

/** Guarda la cuenta cifrada. La clave vive en el Keystore de Android y no sale del móvil. */
class AuthPreferences private constructor(private val prefs: SharedPreferences) {

    fun saveCredentials(c: NextcloudCredentials) = prefs.edit {
        putString(KEY_SERVER_URL, c.serverUrl.trim().trimEnd('/'))
        putString(KEY_USERNAME, c.username.trim())
        putString(KEY_APP_PASSWORD, c.appPassword.trim())
        putString(KEY_SERVER_KIND, c.kind.key)
    }

    fun getCredentials(): NextcloudCredentials? {
        fun get(key: String) = prefs.getString(key, null)?.takeIf { it.isNotBlank() }
        return NextcloudCredentials(
            get(KEY_SERVER_URL) ?: return null,
            get(KEY_USERNAME) ?: return null,
            get(KEY_APP_PASSWORD) ?: return null,
            ServerKind.fromKey(prefs.getString(KEY_SERVER_KIND, null))
        )
    }

    fun hasCredentials(): Boolean = getCredentials() != null

    fun clearAll() = prefs.edit { clear() }

    fun getLastSync(): Long? = prefs.getLong(KEY_LAST_SYNC, 0L).takeIf { it > 0L }
    fun setLastSync(time: Long) = prefs.edit { putLong(KEY_LAST_SYNC, time) }

    /** Huella del último listado Markdown subido: evita subirlo si no ha cambiado nada. */
    fun getUploadedHash(name: String): Int = prefs.getInt("hash_$name", 0)
    fun setUploadedHash(name: String, hash: Int) = prefs.edit { putInt("hash_$name", hash) }

    /**
     * Dirección de la carpeta de la app:
     * - Nextcloud: https://servidor/remote.php/dav/files/usuario/MisLibros/
     * - Otro WebDAV: la dirección tal cual, porque ya es la carpeta.
     */
    fun buildWebDavRootUrl(c: NextcloudCredentials): String {
        val server = c.serverUrl.trim().trimEnd('/')
        if (c.kind == ServerKind.WEBDAV || server.contains("/remote.php/dav/files/")) return "$server/"
        val user = java.net.URLEncoder.encode(c.username, "UTF-8").replace("+", "%20")
        return "$server/remote.php/dav/files/$user/$DEFAULT_FOLDER_NAME/"
    }

    companion object {
        private const val TAG = "AuthPreferences"
        private const val PREFS_FILENAME = "mislibros_secure_auth_prefs"
        private const val KEY_SERVER_URL = "key_server_url"
        private const val KEY_USERNAME = "key_username"
        private const val KEY_APP_PASSWORD = "key_app_password"
        private const val KEY_SERVER_KIND = "key_server_kind"
        private const val KEY_LAST_SYNC = "key_last_sync"
        const val DEFAULT_FOLDER_NAME = "MisLibros"
        private const val OPEN_ATTEMPTS = 3

        @Volatile
        private var INSTANCE: AuthPreferences? = null

        fun getInstance(context: Context): AuthPreferences = INSTANCE ?: synchronized(this) {
            INSTANCE ?: AuthPreferences(createPrefs(context.applicationContext)).also { INSTANCE = it }
        }

        /** En los tests no hay Keystore: se usan preferencias normales. */
        @androidx.annotation.VisibleForTesting
        fun installForTesting(prefs: SharedPreferences): AuthPreferences = AuthPreferences(prefs).also { INSTANCE = it }

        /**
         * El Keystore a veces falla un momento (p. ej. nada más encender el móvil), por eso se
         * reintenta. Si sigue fallando, el fichero ya no se puede leer: se borra y habrá que
         * volver a conectar la cuenta. Los libros no se tocan.
         */
        private fun createPrefs(context: Context): SharedPreferences {
            fun build(): SharedPreferences = EncryptedSharedPreferences.create(
                context,
                PREFS_FILENAME,
                MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            for (attempt in 1..OPEN_ATTEMPTS) {
                try {
                    return build()
                } catch (e: Exception) {
                    Log.w(TAG, "No se pudieron abrir las preferencias seguras (intento $attempt)", e)
                    if (attempt < OPEN_ATTEMPTS) Thread.sleep(200L * attempt)
                }
            }
            context.deleteSharedPreferences(PREFS_FILENAME)
            return build()
        }
    }
}
