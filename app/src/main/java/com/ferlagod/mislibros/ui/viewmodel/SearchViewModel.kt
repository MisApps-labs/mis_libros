// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ferlagod.mislibros.data.library.LibraryRepository
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.pref.AppSettings
import com.ferlagod.mislibros.data.metadata.BookCandidate
import com.ferlagod.mislibros.data.metadata.MetadataService
import com.ferlagod.mislibros.data.metadata.SearchProgress
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Búsqueda en los catálogos de internet. */
class SearchViewModel(application: Application) : AndroidViewModel(application) {

    /** El resultado que se está mirando. [loading] = todavía faltan datos por llegar. */
    data class Selected(val candidate: BookCandidate, val loading: Boolean)

    private val settings = AppSettings.getInstance(application)
    private val repository = LibraryRepository(application)

    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()

    /** null = todavía no se ha buscado nada. */
    private val _progress = MutableStateFlow<SearchProgress?>(null)
    val progress = _progress.asStateFlow()

    private val _selected = MutableStateFlow<Selected?>(null)
    val selected = _selected.asStateFlow()

    private val _preparing = MutableStateFlow(false)
    /** Se está descargando la portada del libro elegido. */
    val preparing = _preparing.asStateFlow()

    private var searchJob: Job? = null
    private var detailJob: Job? = null

    fun setQuery(text: String) { _query.value = text }

    fun search(text: String = _query.value) {
        _query.value = text
        searchJob?.cancel()
        if (text.isBlank()) {
            _progress.value = null
            return
        }
        searchJob = viewModelScope.launch {
            MetadataService.create(settings.state.value).search(text.trim()).collect { _progress.value = it }
        }
    }

    fun select(candidate: BookCandidate) {
        _selected.value = Selected(candidate, loading = true)
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            _selected.value = Selected(MetadataService.create(settings.state.value).details(candidate), loading = false)
        }
    }

    fun closeSelected() {
        detailJob?.cancel()
        _selected.value = null
    }

    /**
     * Pasa el resultado elegido a [book] rellenando solo los huecos, con la portada ya guardada
     * en el móvil. No espera a los detalles si aún no han llegado: usa lo que haya.
     */
    fun prepare(book: BookEntity, onReady: (BookEntity) -> Unit) {
        val candidate = _selected.value?.candidate ?: return
        // Se marca antes de lanzar la corrutina: dos toques seguidos crearían dos fichas.
        if (_preparing.value) return
        _preparing.value = true
        viewModelScope.launch {
            try {
                val filled = candidate.fillGaps(book)
                val cover = if (book.coverId != null) null else MetadataService.create(settings.state.value).downloadCover(candidate.coverUrls)
                val coverId = cover?.let { repository.addCover(it, alreadyJpeg = true) }
                closeSelected()
                onReady(if (coverId == null) filled else filled.copy(coverId = coverId))
            } finally {
                _preparing.value = false
            }
        }
    }

    fun clear() {
        searchJob?.cancel()
        closeSelected()
        _query.value = ""
        _progress.value = null
    }
}
