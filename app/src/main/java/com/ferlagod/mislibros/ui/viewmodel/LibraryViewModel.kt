// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.key
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.cover.CoverStore
import com.ferlagod.mislibros.data.export.AutoBackup
import com.ferlagod.mislibros.data.export.AutoBackupWorker
import com.ferlagod.mislibros.data.export.BackupManager
import com.ferlagod.mislibros.data.export.LocalMirror
import com.ferlagod.mislibros.data.library.BookFilter
import com.ferlagod.mislibros.data.library.Duplicates
import com.ferlagod.mislibros.data.library.LibraryRepository
import com.ferlagod.mislibros.data.library.SeriesGroup
import com.ferlagod.mislibros.data.library.SeriesGroups
import com.ferlagod.mislibros.data.library.WishlistFilter
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.entity.GenreEntity
import com.ferlagod.mislibros.data.local.model.Quote
import com.ferlagod.mislibros.data.local.model.Tags
import com.ferlagod.mislibros.data.local.model.with
import com.ferlagod.mislibros.data.local.pref.AppSettings
import com.ferlagod.mislibros.data.metadata.BulkEnricher
import com.ferlagod.mislibros.data.metadata.GoogleBooksSource
import com.ferlagod.mislibros.data.metadata.MetadataService
import com.ferlagod.mislibros.data.stats.ReadingStats
import com.ferlagod.mislibros.data.sync.SyncRepository
import com.ferlagod.mislibros.data.sync.SyncWorker
import com.ferlagod.mislibros.ui.widget.ReadingWidget
import com.ferlagod.mislibros.util.readLimited
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Avisos que salen abajo en la pantalla. */
sealed interface UiEvent {
    data class Message(val text: String) : UiEvent
    data class Trashed(val ids: List<String>, val text: String) : UiEvent
}

/** Lo que necesitan las pantallas de libros, estadísticas y ajustes. */
class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LibraryRepository(application)
    private val syncRepository = SyncRepository.getInstance(application)
    private val backup = BackupManager(application)
    private val mirror = LocalMirror(application)
    val settingsStore = AppSettings.getInstance(application)
    val settings = settingsStore.state
    val covers = CoverStore(application)
    val syncState = syncRepository.syncState
    val mirrorPath: String? get() = mirror.dir?.path

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** null mientras se carga: así no se ve «no hay libros» durante un instante al abrir. */
    val books: StateFlow<List<BookEntity>?> = repository.books.map { it as List<BookEntity>? }.state(null)
    val genres: StateFlow<List<GenreEntity>> = repository.genres.state(emptyList())
    val trash: StateFlow<List<BookEntity>> = repository.trash.state(emptyList())

    private val _filter = MutableStateFlow(BookFilter())
    val filter = _filter.asStateFlow()

    val readBooks: StateFlow<List<BookEntity>?> = combine(books, _filter) { all, f -> all?.let { f.apply(it) } }
        .flowOn(Dispatchers.Default).state(null)

    val reading: StateFlow<List<BookEntity>> = combine(books, _filter) { all, f -> f.applyReading(all.orEmpty()) }.state(emptyList())

    private val _wishFilter = MutableStateFlow(WishlistFilter())
    val wishFilter = _wishFilter.asStateFlow()
    fun updateWishFilter(change: (WishlistFilter) -> WishlistFilter) = _wishFilter.update(change)

    val wishlist: StateFlow<List<BookEntity>?> = combine(books, _wishFilter) { all, f -> all?.let { f.apply(it) } }
        .flowOn(Dispatchers.Default).state(null)

    /** Etiquetas en uso, para poder elegirlas en vez de escribirlas otra vez. */
    val tags: StateFlow<List<String>> = books
        .map { all -> Tags.clean(all.orEmpty().flatMap { it.tags }).sortedBy { Tags.key(it) } }.state(emptyList())

    val series: StateFlow<List<SeriesGroup>?> = books.map { all -> all?.let { SeriesGroups.of(it) } }.flowOn(Dispatchers.Default).state(null)

    /** Buscar repetidos compara todos con todos: solo se calcula mientras su pantalla está abierta. */
    val duplicates: StateFlow<List<List<BookEntity>>?> = combine(books, settings) { all, s -> all?.let { Duplicates.find(it, s.notDuplicates) } }
        .flowOn(Dispatchers.Default).state(null)

    val goals: StateFlow<Map<Int, Int>> = repository.goals.state(emptyMap())

    /** Años con alguna lectura, del más nuevo al más antiguo. */
    val years: StateFlow<List<Int>> = books
        .map { all -> all.orEmpty().filter { it.isRead }.mapNotNull { it.readYear }.distinct().sortedDescending() }.state(emptyList())

    private val _statsYear = MutableStateFlow<Int?>(null)
    val statsYear = _statsYear.asStateFlow()
    val stats: StateFlow<ReadingStats?> = combine(books, _statsYear) { all, year -> all?.let { ReadingStats.compute(it, year) } }
        .flowOn(Dispatchers.Default).state(null)

    private fun <T> kotlinx.coroutines.flow.Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    init {
        viewModelScope.launch {
            repository.seedGenres()
            repository.importOldGoal(java.time.LocalDate.now().year, settingsStore.takeOldGoal())
            if (!syncRepository.authPreferences.hasCredentials()) repository.cleanLocalCovers()
        }
    }

    fun updateFilter(change: (BookFilter) -> BookFilter) = _filter.update(change)
    fun setStatsYear(year: Int?) { _statsYear.value = year }

    suspend fun getBook(id: String): BookEntity? = repository.get(id)

    // --- Cambios. Todos acaban en changed(), que pone al día Nextcloud y la copia legible ---

    fun save(book: BookEntity, message: String? = null) = edit {
        repository.save(book)
        message?.let { _events.send(UiEvent.Message(it)) }
    }

    /** Varios libros nuevos de una vez: una sola escritura, un refresco del widget y una sincronización. */
    fun saveAll(books: List<BookEntity>): Job = edit { repository.saveAll(books) }

    /** También retoma uno abandonado, por donde se quedó. */
    fun startReading(book: BookEntity) = save(book.copy(isRead = false, isAbandoned = false, progress = book.progress ?: 0.0), string(R.string.n_1_s_esta_en_leyendo, book.title))

    fun abandon(book: BookEntity) = save(book.copy(isAbandoned = true), string(R.string.n_1_s_esta_en_abandonados, book.title))

    /** Cambia algo de varios libros a la vez, sobre lo que hay guardado y no sobre lo que se ve. */
    fun updateBooks(ids: Collection<String>, change: (BookEntity) -> BookEntity) = edit { repository.updateAll(ids, change) }

    fun moveToTrash(books: List<BookEntity>) = edit {
        repository.setTrashed(books.map { it.id }, true)
        val message = if (books.size == 1) string(R.string.esta_en_la_papelera, books[0].title) else plural(R.plurals.libros_en_la_papelera, books.size)
        _events.send(UiEvent.Trashed(books.map { it.id }, message))
    }

    fun restore(ids: List<String>) = edit { repository.setTrashed(ids, false) }

    /** Añade una cita o, si ya estaba, guarda sus cambios. */
    fun saveQuote(bookId: String, quote: Quote) = updateBooks(listOf(bookId)) { it.copy(quotes = it.quotes.with(quote)) }
    fun removeQuote(bookId: String, quoteId: String) = updateBooks(listOf(bookId)) { b -> b.copy(quotes = b.quotes.filter { it.id != quoteId }) }

    fun mergeDuplicates(group: List<BookEntity>) = edit {
        repository.mergeDuplicates(Duplicates.merge(group), group.map { it.id })
        _events.send(UiEvent.Message(string(R.string.fichas_juntadas_las_otras_estan)))
    }

    fun notDuplicates(group: List<BookEntity>) = settingsStore.addNotDuplicates(Duplicates.pairKeys(group))

    fun setGoal(year: Int, books: Int) = edit { repository.setGoal(year, books) }

    /** Lo que pide el widget: abrir una ficha y, si se tocó el porcentaje, apuntar por dónde vas. */
    data class OpenRequest(val bookId: String, val progress: Boolean)
    private val _openRequest = MutableStateFlow<OpenRequest?>(null)
    val openRequest = _openRequest.asStateFlow()
    fun requestOpen(request: OpenRequest?) { _openRequest.value = request }

    fun emptyTrash() = edit { repository.emptyTrash(hasServer()) }
    fun addGenre(name: String) = edit { repository.addGenre(name) }
    fun renameGenre(genre: GenreEntity, name: String) = edit { repository.renameGenre(genre, name, hasServer()) }
    fun deleteGenre(genre: GenreEntity) = edit { repository.deleteGenre(genre, hasServer()) }

    fun importBooks(books: List<BookEntity>, onDone: () -> Unit) = edit {
        repository.importBooks(books)
        _events.send(UiEvent.Message(plural(R.plurals.libros_importados, books.size)))
        onDone()
    }

    /** Lee la foto elegida, la guarda y devuelve su id. null si no era una imagen. */
    suspend fun addCover(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readLimited(25 * 1024 * 1024) }?.let { repository.addCover(it) }
        } catch (e: java.io.IOException) {
            Log.w(TAG, "No se pudo leer la imagen", e)
            null
        }
    }

    suspend fun addCover(jpeg: ByteArray): String? = repository.addCover(jpeg, alreadyJpeg = true)

    /** Ficha preparada que todavía no se ha guardado: viene de la búsqueda, de «Compartir»… */
    private val _draft = MutableStateFlow<BookEntity?>(null)
    val draft = _draft.asStateFlow()
    fun setDraft(book: BookEntity?) { _draft.value = book }

    fun notify(title: String) = say(string(R.string.n_1_s_esta_en_leidos, title))
    fun notifyInvalidHost() = say(string(R.string.eso_no_parece_un_servidor))
    fun say(message: String) { viewModelScope.launch { _events.send(UiEvent.Message(message)) } }

    fun hasAccount() = hasServer()

    fun sourceNames(): String = settings.value.let { s ->
        listOfNotNull("BookWyrm (${s.bookWyrmHost})".takeIf { s.useBookWyrm }, "Open Library".takeIf { s.useOpenLibrary }, "Inventaire".takeIf { s.useInventaire }, "Google Books".takeIf { s.useGoogleBooks && GoogleBooksSource.available }, "Apple Books".takeIf { s.useAppleBooks }).joinToString(", ")
    }

    private fun hasServer() = syncRepository.authPreferences.hasCredentials()

    private fun edit(block: suspend () -> Unit): Job = viewModelScope.launch {
        block()
        ReadingWidget.refresh(getApplication())
        changed()
    }

    private var pendingSync: Job? = null

    /** Espera un momento antes de sincronizar: si haces varios cambios seguidos, van juntos. */
    private fun changed() {
        pendingSync?.cancel()
        pendingSync = viewModelScope.launch {
            delay(2_000)
            if (hasServer()) syncRepository.synchronize() else refreshMirror()
        }
    }

    private suspend fun refreshMirror() = withContext(Dispatchers.IO) {
        try {
            mirror.refresh()
        } catch (e: java.io.IOException) {
            Log.w(TAG, "No se pudo actualizar la copia legible", e)
        }
    }

    fun syncNow() {
        viewModelScope.launch { syncRepository.synchronize() }
    }

    /** Al salir de la app, WorkManager se encarga de lo que quede por subir. */
    fun onAppHidden() {
        if (pendingSync?.isActive == true && hasServer()) SyncWorker.syncNow(getApplication())
    }

    // --- Copias ---

    fun exportZip(uri: Uri) = file(string(R.string.copia_guardada)) { backup.exportZip(uri) }
    fun exportCsv(uri: Uri) = file(string(R.string.lista_exportada)) { backup.exportCsv(uri) }
    fun restoreZip(uri: Uri) = restoring { backup.importZip(uri) }
    fun restoreSafetyCopy() = restoring { backup.restoreSafetyCopy(overwriteNewer = true) }
    fun hasSafetyCopy() = backup.safetyCopy() != null

    /** Activa las copias automáticas en esa carpeta, o las cambia de sitio. */
    fun setBackupFolder(uri: Uri) = file(null) {
        val old = settings.value.backupFolder
        // Sin esto, el permiso para la carpeta se pierde al reiniciar el móvil.
        getApplication<Application>().contentResolver.takePersistableUriPermission(uri, FOLDER_ACCESS)
        settingsStore.setBackupFolder(uri.toString(), AutoBackup(getApplication()).folderName(uri))
        if (old != null && old != uri.toString()) releaseFolder(old)
        AutoBackupWorker.start(getApplication())
    }

    private val _backingUp = MutableStateFlow(false)
    val backingUp = _backingUp.asStateFlow()

    /** Hace ya la copia automática, sin esperar a que toque. La siguiente sigue a su hora. */
    fun backupNow() {
        val folder = settings.value.backupFolder ?: return
        if (_backingUp.value) return
        _backingUp.value = true
        file(null) {
            try {
                val saved = AutoBackup(getApplication()).run(folder.toUri())
                if (saved) settingsStore.backupDone(folder, System.currentTimeMillis())
                say(string(if (saved) R.string.copia_guardada else R.string.no_hay_libros_que_copiar))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                settingsStore.backupFailed(folder)
                throw e
            } finally {
                _backingUp.value = false
            }
        }
    }

    /** Las copias que ya están hechas se quedan en su carpeta. */
    fun stopAutoBackup() {
        AutoBackupWorker.stop(getApplication())
        val old = settings.value.backupFolder ?: return
        settingsStore.setBackupFolder(null)
        releaseFolder(old)
    }

    private fun releaseFolder(folder: String) {
        try {
            getApplication<Application>().contentResolver.releasePersistableUriPermission(folder.toUri(), FOLDER_ACCESS)
        } catch (e: SecurityException) {
            Log.w(TAG, "El permiso de la carpeta ya no existía", e)
        }
    }

    private fun restoring(block: suspend () -> Int) = file(null) {
        val n = block()
        _events.send(UiEvent.Message(plural(R.plurals.libros_recuperados, n)))
        changed()
    }

    private fun file(done: String?, block: suspend () -> Unit) {
        viewModelScope.launch {
            val message = try {
                block()
                done
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Copia", e)
                string(R.string.no_se_pudo_1_s, e.localizedMessage ?: e.javaClass.simpleName)
            }
            message?.let { _events.send(UiEvent.Message(it)) }
        }
    }

    // --- Buscar portadas y datos de muchos libros ---

    private val _bulk = MutableStateFlow<BulkEnricher.Progress?>(null)
    val bulk = _bulk.asStateFlow()
    private var bulkJob: Job? = null

    fun startBulk() {
        // Sin catálogos no hay a quién preguntar: sería esperar un segundo por libro para nada.
        if (bulkJob?.isActive == true || !settings.value.anyCatalog) return
        bulkJob = viewModelScope.launch {
            val details = settings.value.completeDetails
            val pending = repository.books.first().filter { BulkEnricher.needsData(it, details) }
            try {
                val stopped = BulkEnricher(MetadataService.create(settings.value, timeoutMs = MetadataService.BULK_TIMEOUT_MS), details).run(
                    pending,
                    onProgress = { _bulk.value = it },
                    onFound = { found ->
                        // Se vuelve a leer: puede que lo hayas editado mientras se buscaba.
                        val current = repository.get(found.book.id) ?: return@run
                        val coverId = current.coverId ?: found.cover?.let { repository.addCover(it, alreadyJpeg = true) }
                        repository.save(
                            current.copy(
                                coverId = coverId,
                                originalYear = current.originalYear ?: found.book.originalYear,
                                pages = current.pages ?: found.book.pages,
                                publisher = current.publisher.ifBlank { found.book.publisher },
                                language = current.language.ifBlank { found.book.language },
                                series = current.series.ifBlank { found.book.series },
                                seriesNumber = if (current.series.isBlank()) found.book.seriesNumber else current.seriesNumber,
                                synopsis = current.synopsis.ifBlank { found.book.synopsis }
                            )
                        )
                    }
                )
                val updated = _bulk.value?.updated ?: 0
                _events.send(
                    UiEvent.Message(
                        if (stopped) string(R.string.no_hay_respuesta_de_los)
                        else plural(R.plurals.libros_completados, updated)
                    )
                )
            } finally {
                _bulk.value = null
                changed()
            }
        }
    }

    fun cancelBulk() { bulkJob?.cancel() }

    private companion object {
        const val TAG = "LibraryViewModel"
        const val FOLDER_ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
