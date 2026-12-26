// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

// Motor de sincronización de Mis Notas (SyncRepository), adaptado: las mismas rondas, ETags,
// lápidas, reintentos y freno de borrados. Cambia lo que se sube (libros en JSON legible).

package com.ferlagod.mislibros.data.sync

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import androidx.room.withTransaction
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.cover.CoverStore
import com.ferlagod.mislibros.data.export.BackupManager
import com.ferlagod.mislibros.data.export.BookLists
import com.ferlagod.mislibros.data.export.LocalMirror
import com.ferlagod.mislibros.data.local.AppDatabase
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.entity.BookSyncBaseEntity
import com.ferlagod.mislibros.data.local.entity.CoverEntity
import com.ferlagod.mislibros.data.local.entity.GoalEntity
import com.ferlagod.mislibros.data.local.entity.RemoteTombstoneEntity
import com.ferlagod.mislibros.data.local.model.SyncStatus
import com.ferlagod.mislibros.data.local.pref.AppSettings
import com.ferlagod.mislibros.data.local.pref.AuthPreferences
import com.ferlagod.mislibros.data.local.pref.NextcloudCredentials
import com.ferlagod.mislibros.data.remote.http.HttpClientProvider
import com.ferlagod.mislibros.data.remote.webdav.ConnectionDiagnostics
import com.ferlagod.mislibros.data.remote.webdav.RemoteFileMeta
import com.ferlagod.mislibros.data.remote.webdav.WebDavAuthException
import com.ferlagod.mislibros.data.remote.webdav.WebDavClient
import com.ferlagod.mislibros.data.remote.webdav.WebDavException
import com.ferlagod.mislibros.data.remote.webdav.WebDavPreconditionFailedException
import com.ferlagod.mislibros.ui.widget.ReadingWidget
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException

enum class SyncStage(@StringRes val labelRes: Int) {
    CONNECTING(R.string.sync_stage_connecting),
    DOWNLOADING(R.string.sync_stage_downloading),
    UPLOADING(R.string.sync_stage_uploading)
}

sealed interface SyncState {
    data object Idle : SyncState
    data class Syncing(val stage: SyncStage = SyncStage.CONNECTING) : SyncState

    /**
     * @param warnings ficheros del servidor que no se pudieron leer.
     * @param protectedBooks libros que el servidor quería quitar en bloque y se han conservado.
     */
    data class Success(val timestamp: Long, val warnings: Int = 0, val protectedBooks: Int = 0) : SyncState
    data class Error(val message: String, val cause: Throwable? = null) : SyncState
}

/**
 * Sincroniza el móvil con la carpeta MisLibros de Nextcloud. El móvil siempre funciona solo; esto
 * se ejecuta aparte y nunca bloquea la pantalla.
 *
 * Cada ronda hace esto:
 * 1. Pide la lista de ficheros con sus ETags (una «huella» que cambia cuando cambia el fichero).
 * 2. Descarga solo los que han cambiado y los mezcla con lo local (ver [SyncMerger]).
 * 3. Sube lo pendiente, pero solo si nadie ha tocado el fichero mientras tanto (`If-Match`). Si
 *    alguien lo tocó, el servidor responde 412 y se hace otra ronda para mezclar primero.
 *
 * Hay una sola instancia para que la app y WorkManager no sincronicen a la vez.
 */
class SyncRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val database = AppDatabase.getInstance(appContext)
    private val bookDao = database.bookDao()
    private val genreDao = database.genreDao()
    private val coverDao = database.coverDao()
    private val goalDao = database.goalDao()
    private val tombstoneDao = database.remoteTombstoneDao()
    private val coverStore = CoverStore(appContext)

    val authPreferences = AuthPreferences.getInstance(appContext)

    private val _syncState = MutableStateFlow<SyncState>(SyncState.Idle)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private val syncMutex = Mutex()

    @Volatile
    private var rerunRequested = false
    private var warnings = 0
    private var protectedBooks = 0

    /** Traduce los errores técnicos a algo que se entienda. */
    fun friendlyMessage(e: Throwable): String {
        val res = appContext
        return when (e) {
            is WebDavAuthException -> res.getString(R.string.err_auth)
            is UnknownHostException -> res.getString(R.string.err_unknown_host)
            is SocketTimeoutException -> res.getString(R.string.err_timeout)
            is SSLException -> res.getString(
                when (ConnectionDiagnostics.networkIssue(e)) {
                    ConnectionDiagnostics.Issue.CERT_UNTRUSTED -> R.string.err_ssl_untrusted
                    ConnectionDiagnostics.Issue.CERT_HOSTNAME -> R.string.err_ssl_hostname
                    else -> R.string.err_ssl
                }
            )
            is IllegalArgumentException ->
                if (e.message?.contains("HTTP") == true) res.getString(R.string.err_https_required) else res.getString(R.string.err_unknown)
            is WebDavException ->
                if (e.reason == WebDavException.Reason.PATH_NOT_FOUND) res.getString(R.string.err_path_not_found)
                else res.getString(R.string.err_server, e.code)
            is java.io.IOException -> res.getString(R.string.err_network, e.localizedMessage ?: res.getString(R.string.err_no_connection))
            else -> e.localizedMessage ?: res.getString(R.string.err_unknown)
        }
    }

    private fun createClient(c: NextcloudCredentials) = WebDavClient(
        baseUrl = authPreferences.buildWebDavRootUrl(c),
        username = c.username,
        appPassword = c.appPassword,
        okHttpClient = HttpClientProvider.get(appContext)
    )

    /** Comprueba la cuenta, guarda una copia de seguridad y deja todo listo para la primera subida. */
    suspend fun connectAccount(credentials: NextcloudCredentials): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            createClient(credentials).ensureRootFolder()
            try {
                BackupManager(appContext).saveSafetyCopy()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "No se pudo guardar la copia previa", e)
            }
            syncMutex.withLock {
                // Puede ser otra cuenta: se olvida todo lo que se sabía del servidor anterior.
                database.withTransaction {
                    bookDao.resetSyncMetadata()
                    genreDao.resetSyncMetadata()
                    coverDao.markAllPendingUpload()
                    tombstoneDao.clear()
                    bookDao.clearBases()
                }
                authPreferences.clearAll()
                authPreferences.saveCredentials(credentials)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "connectAccount", e)
            Result.failure(Exception(friendlyMessage(e), e))
        }
    }

    /** Olvida la cuenta. Los libros se quedan en el móvil y en el servidor. */
    suspend fun disconnect() = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            authPreferences.clearAll()
            database.withTransaction {
                // Sin servidor no hay a quién avisar de los borrados: se completan ya.
                bookDao.deletePendingPurge()
                genreDao.deletePendingPurge()
                tombstoneDao.clear()
            }
        }
        _syncState.value = SyncState.Idle
    }

    suspend fun synchronize(): Result<Unit> = withContext(Dispatchers.IO) {
        if (!authPreferences.hasCredentials()) {
            _syncState.value = SyncState.Idle
            return@withContext Result.success(Unit)
        }
        // Si ya hay una en marcha no se espera: se le pide que dé otra vuelta al terminar.
        if (!syncMutex.tryLock()) {
            rerunRequested = true
            return@withContext Result.success(Unit)
        }
        try {
            // Se leen con el cerrojo tomado, por si la cuenta se acaba de cambiar.
            val credentials = authPreferences.getCredentials() ?: return@withContext Result.success(Unit)
            val client = createClient(credentials)
            warnings = 0
            protectedBooks = 0
            var rounds = 0
            do {
                rerunRequested = false
                runRound(client)
                rounds++
            } while (rerunRequested && rounds < MAX_ROUNDS)

            val now = System.currentTimeMillis()
            authPreferences.setLastSync(now)
            _syncState.value = SyncState.Success(now, warnings, protectedBooks)
            // Un avance apuntado en otro dispositivo también tiene que verse en el widget.
            ReadingWidget.refresh(appContext)
            Result.success(Unit)
        } catch (e: CancellationException) {
            _syncState.value = SyncState.Idle
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "synchronize", e)
            _syncState.value = SyncState.Error(friendlyMessage(e), e)
            Result.failure(e)
        } finally {
            syncMutex.unlock()
        }
    }

    private suspend fun runRound(client: WebDavClient) {
        _syncState.value = SyncState.Syncing(SyncStage.CONNECTING)
        client.ensureRootFolder()
        val remote = client.listRemoteFiles().associateBy { it.name }

        _syncState.value = SyncState.Syncing(SyncStage.DOWNLOADING)
        warnings = 0
        pullGenres(client, remote)
        pullBooks(client, remote)
        downloadMissingCovers(client, remote)

        _syncState.value = SyncState.Syncing(SyncStage.UPLOADING)
        pushGenres(client, remote)
        // Las portadas van antes que los libros: así ningún dispositivo ve un libro que apunta a
        // una imagen que todavía no está.
        pushCovers(client)
        pushBooks(client, remote)
        pushReadableLists(client, remote)
        syncGoals(client, remote[GOALS_FILE]?.etag)

        cleanupOrphanCovers(client, remote)
        bookDao.deleteOrphanBases()
        tombstoneDao.getAll().filter { it.fileName !in remote }.forEach { tombstoneDao.delete(it.fileName) }
        try {
            LocalMirror(appContext).refresh()
        } catch (e: java.io.IOException) {
            Log.w(TAG, "No se pudo actualizar la copia legible del móvil", e)
        }
    }

    // ------------------------------------------------------------------
    // Descarga
    // ------------------------------------------------------------------

    private fun idsWithPrefix(remote: Map<String, RemoteFileMeta>, prefix: String) =
        remote.values.filter { it.name.startsWith(prefix) && it.name.endsWith(JSON_EXT) }
            .associateBy { it.name.removePrefix(prefix).removeSuffix(JSON_EXT) }

    private suspend fun pullGenres(client: WebDavClient, remote: Map<String, RemoteFileMeta>) {
        val files = idsWithPrefix(remote, GENRE_PREFIX)
        val known = tombstoneDao.getAll().associate { it.fileName to it.etag }
        for ((id, meta) in files) {
            val local = genreDao.getById(id)
            if (local?.remoteEtag != null && local.remoteEtag == meta.etag) continue
            if (local == null && meta.etag != null && known[meta.name] == meta.etag) continue
            val record = downloadRecord(meta.name) { RemoteCodec.decodeGenre(client.downloadText(meta.name), id) } ?: continue
            if (record is RemoteRecord.Tombstone) tombstoneDao.upsert(RemoteTombstoneEntity(meta.name, meta.etag))
            database.withTransaction {
                when (val action = SyncMerger.resolveGenre(genreDao.getById(id), record, meta.etag)) {
                    is MergeAction.SaveRemote -> genreDao.upsert(action.entity)
                    is MergeAction.Merged -> genreDao.upsert(action.entity)
                    is MergeAction.KeepLocal -> genreDao.setRemoteEtag(id, action.etag)
                    is MergeAction.Reupload -> {
                        genreDao.setRemoteEtag(id, action.etag)
                        genreDao.updateSyncStatus(id, SyncStatus.PENDING_UPLOAD)
                    }
                    MergeAction.DeleteLocal -> genreDao.deletePermanently(id)
                    MergeAction.Skip -> Unit
                }
            }
        }
        for (local in genreDao.getAll()) {
            if (local.id in files) continue
            when (SyncMerger.resolveMissingGenre(local.syncStatus, local.remoteEtag)) {
                MissingRemoteAction.DELETE_LOCAL -> genreDao.deletePermanently(local.id)
                MissingRemoteAction.NOTHING -> Unit
                MissingRemoteAction.FORGET_ETAG -> genreDao.setRemoteEtag(local.id, null)
                else -> {
                    genreDao.setRemoteEtag(local.id, null)
                    genreDao.updateSyncStatus(local.id, SyncStatus.PENDING_UPLOAD)
                }
            }
        }
    }

    /** Libro visible que el servidor quiere quitar. Se decide al final, con todos a la vista. */
    private class PendingRemoval(val id: String, val record: RemoteRecord<BookEntity>?, val etag: String?)

    private suspend fun pullBooks(client: WebDavClient, remote: Map<String, RemoteFileMeta>) {
        val files = idsWithPrefix(remote, BOOK_PREFIX)
        val known = tombstoneDao.getAll().associate { it.fileName to it.etag }
        val removals = mutableListOf<PendingRemoval>()

        for ((id, meta) in files) {
            val local = bookDao.getById(id)
            if (local?.remoteEtag != null && local.remoteEtag == meta.etag) continue
            if (local == null && meta.etag != null && known[meta.name] == meta.etag) continue
            val text = downloadRecord(meta.name) { client.downloadText(meta.name) } ?: continue
            val record = downloadRecord(meta.name) { RemoteCodec.decodeBook(text, id) } ?: continue
            if (record is RemoteRecord.Tombstone) tombstoneDao.upsert(RemoteTombstoneEntity(meta.name, meta.etag))

            database.withTransaction {
                val current = bookDao.getById(id)
                val action = SyncMerger.resolveBook(current, record, meta.etag, baseOf(id))
                // Lo que hay ahora en el servidor es la nueva versión común para la próxima mezcla.
                if (record is RemoteRecord.Live) bookDao.upsertBase(BookSyncBaseEntity(id, text))
                if (current != null && !current.isDeleted && action is MergeAction.DeleteLocal) {
                    removals += PendingRemoval(id, record, meta.etag)
                } else {
                    applyBook(id, action)
                }
            }
        }

        for (local in bookDao.getAll()) {
            if (local.id in files) continue
            when (SyncMerger.resolveMissingBook(local.syncStatus, local.remoteEtag)) {
                MissingRemoteAction.TRASH_AND_REUPLOAD ->
                    if (local.isDeleted) bookDao.trashForReupload(local.id) else removals += PendingRemoval(local.id, null, null)
                MissingRemoteAction.DELETE_LOCAL -> bookDao.deletePermanently(local.id)
                MissingRemoteAction.MARK_FOR_UPLOAD -> bookDao.updateSyncStatus(local.id, SyncStatus.PENDING_UPLOAD)
                MissingRemoteAction.FORGET_ETAG -> bookDao.setRemoteEtag(local.id, null)
                MissingRemoteAction.NOTHING, MissingRemoteAction.REUPLOAD -> Unit
            }
        }

        if (removals.isEmpty()) return

        if (SyncMerger.isMassRemoval(removals.size, bookDao.countLive())) {
            Log.w(TAG, "El servidor quitaría ${removals.size} libros de golpe; se conservan y se vuelven a subir")
            database.withTransaction {
                for (r in removals) {
                    val current = bookDao.getById(r.id) ?: continue
                    if (current.syncStatus == SyncStatus.PENDING_DELETE) continue
                    // Con el ETag de la lápida se sobrescribe; sin fichero se crea de nuevo.
                    bookDao.setRemoteEtag(r.id, r.etag)
                    bookDao.updateSyncStatus(r.id, SyncStatus.PENDING_UPLOAD)
                }
            }
            protectedBooks += removals.size
            return
        }

        for (r in removals) database.withTransaction {
            // Se vuelve a mirar: el libro pudo editarse mientras se descargaba el resto.
            val current = bookDao.getById(r.id) ?: return@withTransaction
            if (r.record != null) {
                applyBook(r.id, SyncMerger.resolveBook(current, r.record, r.etag))
            } else if (SyncMerger.resolveMissingBook(current.syncStatus, current.remoteEtag) == MissingRemoteAction.TRASH_AND_REUPLOAD) {
                bookDao.trashForReupload(r.id)
            }
        }
    }

    private suspend fun baseOf(id: String): BookEntity? = bookDao.getBase(id)?.let { base ->
        runCatching { (RemoteCodec.decodeBook(base.json, id) as? RemoteRecord.Live)?.entity }.getOrNull()
    }

    private suspend fun applyBook(id: String, action: MergeAction<BookEntity>) {
        when (action) {
            is MergeAction.SaveRemote -> bookDao.upsert(action.entity)
            is MergeAction.Merged -> bookDao.upsert(action.entity)
            is MergeAction.KeepLocal -> bookDao.setRemoteEtag(id, action.etag)
            is MergeAction.Reupload -> {
                bookDao.setRemoteEtag(id, action.etag)
                bookDao.updateSyncStatus(id, SyncStatus.PENDING_UPLOAD)
            }
            MergeAction.DeleteLocal -> bookDao.deletePermanently(id)
            MergeAction.Skip -> Unit
        }
    }

    /** Un fichero estropeado se salta y se cuenta como aviso: no debe parar todo lo demás. */
    private suspend fun <T> downloadRecord(name: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: WebDavException) {
        if (e.code == 404) null else throw e
    } catch (e: JSONException) {
        Log.w(TAG, "JSON no válido en $name", e); warnings++; null
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "Fichero no válido $name", e); warnings++; null
    }

    private suspend fun referencedCovers(): Set<String> =
        bookDao.getAll().filter { it.syncStatus != SyncStatus.PENDING_DELETE }.mapNotNullTo(HashSet()) { it.coverId }

    private suspend fun downloadMissingCovers(client: WebDavClient, remote: Map<String, RemoteFileMeta>) {
        for (id in referencedCovers()) {
            val name = coverFile(id)
            if (coverStore.exists(id) || name !in remote) continue
            val bytes = client.downloadOrNull(name) ?: continue
            // Un fichero cortado o que no es una imagen se quedaría para siempre como portada rota.
            val jpeg = CoverStore.toJpeg(bytes, keepIfReady = true)
            if (jpeg == null) {
                Log.w(TAG, "Portada no válida $name")
                warnings++
                continue
            }
            coverStore.write(id, jpeg)
            coverDao.upsert(CoverEntity(id, isUploaded = true))
        }
    }

    // ------------------------------------------------------------------
    // Subida
    // ------------------------------------------------------------------

    private suspend fun pushGenres(client: WebDavClient, remote: Map<String, RemoteFileMeta>) {
        for (g in genreDao.getByStatus(SyncStatus.PENDING_UPLOAD)) {
            val etag = putGuarded(client, genreFile(g.id), RemoteCodec.encodeGenre(g), g.remoteEtag) ?: continue
            if (genreDao.markSynced(g.id, g.updatedAt, etag.value) == 0) genreDao.setRemoteEtag(g.id, etag.value)
        }
        for (g in genreDao.getByStatus(SyncStatus.PENDING_DELETE)) {
            if (pushTombstone(client, remote, genreFile(g.id), RemoteCodec.TYPE_GENRE, g.id, g.updatedAt, g.remoteEtag)) {
                genreDao.deletePermanently(g.id)
            }
        }
    }

    private suspend fun pushBooks(client: WebDavClient, remote: Map<String, RemoteFileMeta>) {
        for (book in bookDao.getByStatus(SyncStatus.PENDING_UPLOAD)) {
            val body = RemoteCodec.encodeBook(book)
            val etag = putGuarded(client, bookFile(book.id), body, book.remoteEtag) ?: continue
            bookDao.upsertBase(BookSyncBaseEntity(book.id, body))
            // 0 filas = se editó mientras subía: sigue pendiente, pero con el ETag nuevo.
            if (bookDao.markSynced(book.id, book.updatedAt, etag.value) == 0) bookDao.setRemoteEtag(book.id, etag.value)
        }
        for (book in bookDao.getByStatus(SyncStatus.PENDING_DELETE)) {
            if (pushTombstone(client, remote, bookFile(book.id), RemoteCodec.TYPE_BOOK, book.id, book.updatedAt, book.remoteEtag)) {
                bookDao.deletePermanently(book.id)
            }
        }
    }

    /**
     * En vez de borrar el fichero se deja una «lápida» que dice que se borró. Si solo
     * desapareciera, un móvil que estuviera apagado lo volvería a subir.
     */
    private suspend fun pushTombstone(
        client: WebDavClient, remote: Map<String, RemoteFileMeta>, name: String, type: String, id: String, deletedAt: Long, etag: String?
    ): Boolean {
        val known = etag ?: remote[name]?.etag ?: return true // nunca llegó al servidor
        val newEtag = putGuarded(client, name, RemoteCodec.encodeTombstone(type, id, deletedAt), known) ?: return false
        tombstoneDao.upsert(RemoteTombstoneEntity(name, newEtag.value))
        return true
    }

    private suspend fun pushCovers(client: WebDavClient) {
        for (cover in coverDao.getPendingUpload()) {
            if (!coverStore.exists(cover.id)) {
                coverDao.delete(cover.id)
                continue
            }
            try {
                client.upload(coverFile(cover.id), coverStore.file(cover.id).readBytes(), "image/jpeg", ifNoneMatch = true)
            } catch (_: WebDavPreconditionFailedException) {
                // Ya estaba en el servidor. Las portadas no cambian, así que está bien.
            }
            coverDao.markUploaded(cover.id)
        }
    }

    /** Listados en Markdown para leer desde la web de Nextcloud. La app nunca los lee de vuelta. */
    private suspend fun pushReadableLists(client: WebDavClient, remote: Map<String, RemoteFileMeta>) {
        val books = bookDao.getAll().filter { it.syncStatus != SyncStatus.PENDING_DELETE }
        val lists = mapOf(
            BookLists.READ_FILE to BookLists.readMarkdown(books),
            BookLists.WISHLIST_FILE to BookLists.wishlistMarkdown(books)
        )
        for ((name, text) in lists) {
            if (name in remote && authPreferences.getUploadedHash(name) == text.hashCode()) continue
            client.upload(name, text.toByteArray(), "text/markdown; charset=utf-8")
            authPreferences.setUploadedHash(name, text.hashCode())
        }
    }

    /**
     * Objetivos anuales. Es un solo fichero muy pequeño, así que se baja, se mezcla y se sube en un
     * paso. La huella guarda «lo que había en el servidor + lo que hay aquí» para no pedirlo si
     * nada ha cambiado.
     */
    private suspend fun syncGoals(client: WebDavClient, etag: String?) {
        if (!AppSettings.getInstance(appContext).state.value.syncGoals) return
        fun mark(tag: String?, goals: List<GoalEntity>) = "$tag|$goals".hashCode()
        val local = goalDao.getAll().sortedBy { it.year }
        if (etag == null && local.isEmpty()) return
        if (etag != null && authPreferences.getUploadedHash(GOALS_FILE) == mark(etag, local)) return
        val theirs = if (etag == null) emptyList()
            else downloadRecord(GOALS_FILE) { RemoteCodec.decodeGoals(client.downloadText(GOALS_FILE)) } ?: return
        val merged = database.withTransaction {
            // Se lee otra vez: un objetivo cambiado durante la descarga no se puede pisar.
            val current = goalDao.getAll()
            SyncMerger.mergeGoals(current, theirs).also { goalDao.upsertAll(it - current.toSet()) }
        }
        val finalTag = if (merged == theirs.sortedBy { it.year }) etag
            else (putGuarded(client, GOALS_FILE, RemoteCodec.encodeGoals(merged), etag) ?: return).value
        authPreferences.setUploadedHash(GOALS_FILE, mark(finalTag, merged))
    }

    private class Etag(val value: String?)

    /** Sube solo si el fichero sigue como lo vimos. Devuelve null si cambió (habrá otra ronda). */
    private suspend fun putGuarded(client: WebDavClient, name: String, body: String, knownEtag: String?): Etag? = try {
        val etag = client.uploadText(name, body, ifMatch = knownEtag, ifNoneMatch = knownEtag == null)
        Etag(etag ?: client.fetchEtag(name))
    } catch (_: WebDavPreconditionFailedException) {
        rerunRequested = true
        null
    }

    /**
     * Borra las portadas que ya no usa ningún libro. Espera un día por si otro móvil acaba de
     * subir la imagen y todavía no ha subido el libro, y no toca nada si hubo ficheros ilegibles.
     */
    private suspend fun cleanupOrphanCovers(client: WebDavClient, remote: Map<String, RemoteFileMeta>) {
        if (warnings > 0) return
        val used = referencedCovers()
        val threshold = System.currentTimeMillis() - ORPHAN_GRACE_MS
        val local = coverDao.getAll()
        for (cover in local) {
            if (cover.id in used || cover.createdAt >= threshold) continue
            if (coverFile(cover.id) in remote && !tryDelete(client, coverFile(cover.id))) continue
            coverStore.delete(cover.id)
            coverDao.delete(cover.id)
        }
        val localIds = local.mapTo(HashSet()) { it.id }
        for (meta in remote.values) {
            if (!meta.name.startsWith(COVER_PREFIX) || !meta.name.endsWith(COVER_EXT)) continue
            val id = meta.name.removePrefix(COVER_PREFIX).removeSuffix(COVER_EXT)
            if (id !in used && id !in localIds && meta.lastModified in 1 until threshold) tryDelete(client, meta.name)
        }
    }

    private suspend fun tryDelete(client: WebDavClient, name: String): Boolean = try {
        client.delete(name)
        true
    } catch (e: java.io.IOException) {
        Log.w(TAG, "No se pudo borrar $name", e)
        false
    }

    companion object {
        private const val TAG = "SyncRepository"
        const val BOOK_PREFIX = "libro_"
        const val GENRE_PREFIX = "genero_"
        const val COVER_PREFIX = "portada_"
        const val GOALS_FILE = "objetivos.json"
        const val JSON_EXT = ".json"
        const val COVER_EXT = ".jpg"
        private const val MAX_ROUNDS = 3
        private const val ORPHAN_GRACE_MS = 24L * 60 * 60 * 1000

        fun bookFile(id: String) = "$BOOK_PREFIX$id$JSON_EXT"
        fun genreFile(id: String) = "$GENRE_PREFIX$id$JSON_EXT"
        fun coverFile(id: String) = "$COVER_PREFIX$id$COVER_EXT"

        /** ¿Es un fichero de la app? Sirve para avisar si eliges una carpeta con otras cosas. */
        fun isAppFile(name: String) =
            ((name.startsWith(BOOK_PREFIX) || name.startsWith(GENRE_PREFIX)) && name.endsWith(JSON_EXT)) ||
                (name.startsWith(COVER_PREFIX) && name.endsWith(COVER_EXT)) ||
                name == GOALS_FILE || name == BookLists.READ_FILE || name == BookLists.WISHLIST_FILE || name.startsWith(".mislibros")

        @Volatile
        private var INSTANCE: SyncRepository? = null

        fun getInstance(context: Context): SyncRepository =
            INSTANCE ?: synchronized(this) { INSTANCE ?: SyncRepository(context).also { INSTANCE = it } }

        @androidx.annotation.VisibleForTesting
        fun resetForTesting() {
            synchronized(this) { INSTANCE = null }
            AppDatabase.resetForTesting()
        }
    }
}
