// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

// Lógica de cuenta de MainViewModel (Mis Notas), sin la parte del cifrado.

package com.ferlagod.mislibros.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.local.pref.NextcloudCredentials
import com.ferlagod.mislibros.data.local.pref.ServerKind
import com.ferlagod.mislibros.data.local.pref.ServerUrl
import com.ferlagod.mislibros.data.remote.http.HttpClientProvider
import com.ferlagod.mislibros.data.remote.http.TrustedCertificates
import com.ferlagod.mislibros.data.remote.nextcloud.LoginFlow
import com.ferlagod.mislibros.data.remote.webdav.ConnectionDiagnostics
import com.ferlagod.mislibros.data.sync.SyncRepository
import com.ferlagod.mislibros.data.sync.SyncWorker
import com.ferlagod.mislibros.util.readLimited
import java.security.cert.X509Certificate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Estado del inicio de sesión de Nextcloud en el navegador. */
sealed interface LoginFlowState {
    data object Idle : LoginFlowState
    data object Starting : LoginFlowState
    data class Waiting(val loginUrl: String) : LoginFlowState
    data class Done(val serverUrl: String, val username: String, val appPassword: String) : LoginFlowState
    data class Error(val message: String) : LoginFlowState
}

sealed interface DiagnosticsState {
    data object Idle : DiagnosticsState
    data object Running : DiagnosticsState
    data class Done(val rootUrl: String, val report: ConnectionDiagnostics.Report) : DiagnosticsState
}

class AccountViewModel(application: Application) : AndroidViewModel(application) {

    private val syncRepository = SyncRepository.getInstance(application)
    private val authPreferences = syncRepository.authPreferences

    private val _credentials = MutableStateFlow(authPreferences.getCredentials())
    /** La cuenta conectada, o null si la app funciona solo en el móvil. */
    val credentials = _credentials.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun lastSync(): Long? = authPreferences.getLastSync()

    fun connect(
        kind: ServerKind, serverUrl: String, username: String, appPassword: String,
        onSuccess: () -> Unit, onError: (String) -> Unit
    ) {
        val url = resolveServerUrl(kind, serverUrl)
        if (!ServerUrl.isAllowed(url)) {
            onError(string(R.string.err_https_required))
            return
        }
        viewModelScope.launch {
            syncRepository.connectAccount(NextcloudCredentials(url, username.trim(), appPassword.trim(), kind))
                .onSuccess {
                    _credentials.value = authPreferences.getCredentials()
                    SyncWorker.schedule(getApplication())
                    cancelLogin()
                    dismissDiagnostics()
                    onSuccess()
                    syncRepository.synchronize()
                }
                .onFailure { onError(it.message ?: string(R.string.err_unknown)) }
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            SyncWorker.cancel(getApplication())
            syncRepository.disconnect()
            _credentials.value = null
        }
    }

    private fun resolveServerUrl(kind: ServerKind, serverUrl: String): String {
        val saved = authPreferences.getCredentials()
        if (saved != null && saved.kind == kind && serverUrl.trim().trimEnd('/') == saved.serverUrl) return saved.serverUrl
        return if (kind == ServerKind.WEBDAV) ServerUrl.normalizeWebDav(serverUrl) else ServerUrl.normalize(serverUrl)
    }

    // --- Inicio de sesión en el navegador (Login Flow v2) ---

    private val _loginFlow = MutableStateFlow<LoginFlowState>(LoginFlowState.Idle)
    val loginFlow: StateFlow<LoginFlowState> = _loginFlow.asStateFlow()
    private var loginJob: Job? = null

    /**
     * Pide al servidor una sesión, abre el navegador con [openBrowser] y espera a que autorices la
     * app. Nextcloud devuelve una contraseña de aplicación: la app nunca ve la tuya de verdad.
     */
    fun startLogin(serverUrl: String, openBrowser: (String) -> Unit) {
        loginJob?.cancel()
        val typed = ServerUrl.normalize(serverUrl)
        if (ServerUrl.host(typed) == null) {
            _loginFlow.value = LoginFlowState.Error(string(R.string.diag_invalid_url))
            return
        }
        if (!ServerUrl.isAllowed(typed)) {
            _loginFlow.value = LoginFlowState.Error(string(R.string.err_https_required))
            return
        }
        loginJob = viewModelScope.launch {
            _loginFlow.value = LoginFlowState.Starting
            try {
                val flow = LoginFlow(HttpClientProvider.get(getApplication()))
                val session = flow.start(typed)
                _loginFlow.value = LoginFlowState.Waiting(session.loginUrl)
                openBrowser(session.loginUrl)
                val result = flow.poll(session)
                // Si se escribió una carpeta concreta se respeta; si no, manda la dirección que
                // devuelve el servidor, que puede ser distinta de la escrita.
                val server = if (typed.contains("/remote.php/dav/files/", ignoreCase = true)) typed else ServerUrl.normalize(result.server)
                _loginFlow.value = LoginFlowState.Done(server, result.loginName, result.appPassword)
            } catch (e: CancellationException) {
                throw e
            } catch (_: LoginFlow.NotSupportedException) {
                _loginFlow.value = LoginFlowState.Error(string(R.string.este_servidor_no_permite_iniciar))
            } catch (e: LoginFlow.OtherHostException) {
                _loginFlow.value = LoginFlowState.Error(string(R.string.el_servidor_dice_que_su, e.host))
            } catch (_: LoginFlow.InsecureException) {
                _loginFlow.value = LoginFlowState.Error(string(R.string.el_servidor_respondio_con_una))
            } catch (_: java.util.concurrent.TimeoutException) {
                _loginFlow.value = LoginFlowState.Error(string(R.string.se_acabo_el_tiempo_para))
            } catch (e: Exception) {
                _loginFlow.value = LoginFlowState.Error(syncRepository.friendlyMessage(e))
            }
        }
    }

    fun cancelLogin() {
        loginJob?.cancel()
        loginJob = null
        _loginFlow.value = LoginFlowState.Idle
    }

    // --- Prueba de conexión y certificados ---

    private val _diagnostics = MutableStateFlow<DiagnosticsState>(DiagnosticsState.Idle)
    val diagnostics: StateFlow<DiagnosticsState> = _diagnostics.asStateFlow()
    private var diagnosticsJob: Job? = null

    fun testConnection(kind: ServerKind, serverUrl: String, username: String, appPassword: String) {
        diagnosticsJob?.cancel()
        val url = resolveServerUrl(kind, serverUrl)
        val root = authPreferences.buildWebDavRootUrl(NextcloudCredentials(url, username.trim(), appPassword.trim(), kind))
        diagnosticsJob = viewModelScope.launch {
            _diagnostics.value = DiagnosticsState.Running
            val report = ConnectionDiagnostics(getApplication()).run(root, username.trim(), appPassword.trim())
            _diagnostics.value = DiagnosticsState.Done(root, report)
        }
    }

    fun dismissDiagnostics() {
        diagnosticsJob?.cancel()
        _diagnostics.value = DiagnosticsState.Idle
    }

    private val certificates = TrustedCertificates(application)
    private val _trustedCerts = MutableStateFlow(certificates.infos())
    val trustedCerts: StateFlow<List<TrustedCertificates.Info>> = _trustedCerts.asStateFlow()

    fun trustCertificate(cert: X509Certificate) {
        certificates.add(cert)
        _trustedCerts.value = certificates.infos()
    }

    fun importCertificate(uri: Uri) {
        viewModelScope.launch {
            val message = try {
                val bytes = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readLimited(1024 * 1024) }
                } ?: throw java.io.IOException("vacío")
                TrustedCertificates.parse(bytes).forEach { certificates.add(it) }
                _trustedCerts.value = certificates.infos()
                string(R.string.certificado_anadido)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                string(R.string.ese_fichero_no_es_un)
            }
            _messages.send(message)
        }
    }

    fun removeCertificate(sha256: String) {
        certificates.remove(sha256)
        _trustedCerts.value = certificates.infos()
    }
}
