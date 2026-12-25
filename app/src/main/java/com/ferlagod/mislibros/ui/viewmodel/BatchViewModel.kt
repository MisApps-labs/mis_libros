// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ferlagod.mislibros.data.library.LibraryRepository
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.Author
import com.ferlagod.mislibros.data.local.pref.AppSettings
import com.ferlagod.mislibros.data.metadata.BookCandidate
import com.ferlagod.mislibros.data.metadata.MetadataService
import com.ferlagod.mislibros.util.BookMatcher
import com.ferlagod.mislibros.util.IsbnUtils
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Un código leído en modo estantería. */
data class BatchItem(val isbn: String, val status: Status = Status.SEARCHING, val candidate: BookCandidate? = null, val chosen: Boolean = true) {
    enum class Status { SEARCHING, FOUND, OWNED, NOT_FOUND, OFFLINE }
}

/** Escanear una estantería entera: se van leyendo códigos y los datos se buscan mientras tanto. */
class BatchViewModel(application: Application) : AndroidViewModel(application) {

    private val settings = AppSettings.getInstance(application)
    private val repository = LibraryRepository(application)

    private val _items = MutableStateFlow<List<BatchItem>>(emptyList())
    val items = _items.asStateFlow()

    /** Libros guardados hasta ahora mientras se añade la cola; null si no se está añadiendo. */
    private val _saving = MutableStateFlow<Int?>(null)
    val saving = _saving.asStateFlow()

    /** De dos en dos: escanear es rápido y los catálogos son servicios gratuitos. */
    private val turns = Semaphore(2)

    fun add(isbn: String) {
        if (_items.value.any { it.isbn == isbn }) return
        _items.update { it + BatchItem(isbn) }
        search(isbn)
    }

    fun retry(isbn: String) {
        change(isbn) { it.copy(status = BatchItem.Status.SEARCHING) }
        search(isbn)
    }

    private fun search(isbn: String) = viewModelScope.launch {
        turns.withPermit {
            val service = MetadataService.create(settings.state.value)
            val books = repository.books.first()
            if (books.any { IsbnUtils.normalize(it.isbn) == isbn }) return@withPermit change(isbn) { it.copy(status = BatchItem.Status.OWNED, chosen = false) }
            val result = service.search(isbn).last()
            val candidate = result.results.firstOrNull()?.let { service.details(it) }
            change(isbn) { item ->
                when {
                    // Sin datos se puede añadir igual, con el ISBN como título, para completarlo luego.
                    candidate == null -> item.copy(status = if (result.allFailed) BatchItem.Status.OFFLINE else BatchItem.Status.NOT_FOUND, chosen = false)
                    books.any { b -> BookMatcher.isSameBook(b.title, b.authors, candidate.title, candidate.authors.map { Author(it) }) } -> item.copy(status = BatchItem.Status.OWNED, candidate = candidate, chosen = false)
                    else -> item.copy(status = BatchItem.Status.FOUND, candidate = candidate)
                }
            }
        }
    }

    private fun change(isbn: String, block: (BatchItem) -> BatchItem) = _items.update { list -> list.map { if (it.isbn == isbn) block(it) else it } }

    fun toggle(isbn: String) = change(isbn) { it.copy(chosen = !it.chosen) }
    fun remove(isbn: String) = _items.update { list -> list.filter { it.isbn != isbn } }
    fun clear() { _items.value = emptyList() }

    /** Guarda los marcados. Los que se van guardando salen de la cola: si se corta, no se repiten. */
    fun saveAll(read: Boolean, save: (BookEntity) -> Unit, onDone: (Int) -> Unit) {
        if (_saving.value != null) return
        val chosen = _items.value.filter { it.chosen && it.status != BatchItem.Status.SEARCHING }
        _saving.value = 0
        viewModelScope.launch {
            try {
                val service = MetadataService.create(settings.state.value)
                val today = LocalDate.now()
                for (item in chosen) {
                    val empty = BookEntity(
                        id = UUID.randomUUID().toString(), title = "", isbn = item.isbn, isRead = read,
                        readYear = today.year.takeIf { read }, readMonth = today.monthValue.takeIf { read }
                    )
                    val book = item.candidate?.fillGaps(empty) ?: empty.copy(title = "ISBN ${item.isbn}")
                    val cover = item.candidate?.let { service.downloadCover(it.coverUrls) }?.let { repository.addCover(it, alreadyJpeg = true) }
                    save(if (cover == null) book else book.copy(coverId = cover))
                    remove(item.isbn)
                    _saving.update { (it ?: 0) + 1 }
                }
                onDone(chosen.size)
            } finally {
                _saving.value = null
            }
        }
    }
}
