// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.viewmodel

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.importer.BookImporter
import com.ferlagod.mislibros.data.importer.DetectedTable
import com.ferlagod.mislibros.data.importer.ImportField
import com.ferlagod.mislibros.data.importer.ImportRow
import com.ferlagod.mislibros.data.importer.SpreadsheetReader
import com.ferlagod.mislibros.data.library.LibraryRepository
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.util.TooLargeException
import com.ferlagod.mislibros.util.readLimited
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Un fichero abierto y lo que se ha entendido de él. */
data class ImportFile(
    val name: String,
    val table: DetectedTable,
    val year: Int?,
    val rows: List<ImportRow> = emptyList(),
    /** Filas que se van a importar, por su número. */
    val chosen: Set<Int> = emptySet(),
    /** Filas que en realidad son libros a medias. */
    val reading: Set<Int> = emptySet(),
    /** Lo que has marcado o desmarcado tú: no se pierde al cambiar el año o una columna. */
    val touched: Map<Int, Boolean> = emptyMap()
) {
    fun isChosen(row: ImportRow): Boolean = touched[row.number] ?: row.includeByDefault
    fun withRows(rows: List<ImportRow>) = copy(rows = rows, chosen = rows.filter { isChosen(it) }.map { it.number }.toSet())
    fun toggle(row: Int): ImportFile {
        val on = row !in chosen
        return copy(chosen = if (on) chosen + row else chosen - row, touched = touched + (row to on))
    }
}

data class ImportState(val loading: Boolean = false, val files: List<ImportFile> = emptyList(), val errors: List<String> = emptyList()) {
    val chosenBooks: List<BookEntity> get() = files.flatMap { f -> f.rows.filter { it.number in f.chosen }.map { r ->
            // Sin terminar no hay fecha de lectura ni nota que valgan.
            if (r.number in f.reading) r.book.copy(isRead = false, progress = 0.0, readYear = null, readMonth = null, readDay = null, rating = null) else r.book
        } }
}

/** Importación de Excel y CSV: abrir, revisar y, solo al final, guardar. */
class ImportViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LibraryRepository(application)
    private val _state = MutableStateFlow(ImportState())
    val state = _state.asStateFlow()

    private var analyseJob: Job? = null

    /** Hay ficheros que han llegado desde otra app: la navegación abre la pantalla de importar. */
    private val _fromOutside = MutableStateFlow(false)
    val fromOutside = _fromOutside.asStateFlow()

    fun openFromOutside(uris: List<Uri>) {
        if (uris.isEmpty()) return
        open(uris)
        _fromOutside.value = true
    }

    fun outsideHandled() { _fromOutside.value = false }

    fun open(uris: List<Uri>) {
        if (uris.isEmpty()) return
        analyseJob?.cancel()
        analyseJob = viewModelScope.launch {
            _state.value = ImportState(loading = true)
            val files = mutableListOf<ImportFile>()
            val errors = mutableListOf<String>()
            for (uri in uris) {
                val name = displayName(uri)
                try {
                    val table = withContext(Dispatchers.IO) {
                        val bytes = getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readLimited(50 * 1024 * 1024) } ?: throw java.io.IOException("vacío")
                        BookImporter.detect(SpreadsheetReader.read(bytes))
                    }
                    if (table == null) errors += string(R.string.n_1_s_esta_vacio, name)
                    // En Goodreads y BookWyrm cada libro trae su fecha: el año del nombre es el de la descarga.
                    else files += ImportFile(name, table, if (ImportField.SHELF in table.mapping) null else BookImporter.yearFromFileName(name))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: SpreadsheetReader.UnsupportedFileException) {
                    errors += string(R.string.n_1_s_no_es_un, name)
                } catch (_: TooLargeException) {
                    errors += string(R.string.n_1_s_es_demasiado_grande, name)
                } catch (e: Exception) {
                    Log.w("ImportViewModel", "No se pudo leer $name", e)
                    errors += string(R.string.n_1_s_el_fichero_esta, name)
                }
            }
            _state.value = ImportState(files = analyse(files.sortedBy { it.year ?: 0 }), errors = errors)
        }
    }

    private suspend fun analyse(files: List<ImportFile>): List<ImportFile> = withContext(Dispatchers.Default) {
        val existing = repository.books.first().toMutableList()
        val genres = repository.genres.first().map { it.name }
        files.map { f ->
            val rows = BookImporter.parse(f.table, f.year, f.name, existing, genres)
            // Lo del primer fichero cuenta como existente para el segundo: así se ven los repetidos.
            existing += rows.filter { f.isChosen(it) }.map { it.book }
            f.withRows(rows)
        }
    }

    fun setYear(index: Int, year: Int?) = change(index) { it.copy(year = year) }

    fun setColumn(index: Int, column: Int, field: ImportField) = change(index) { f ->
        // Un dato solo puede salir de una columna: si otra lo tenía, se le quita.
        val mapping = f.table.mapping.mapIndexed { i, old ->
            if (i == column) field else if (old == field) ImportField.IGNORE else old
        }
        f.copy(table = f.table.copy(mapping = mapping))
    }

    private fun change(index: Int, block: (ImportFile) -> ImportFile) {
        val files = _state.value.files.mapIndexed { i, f -> if (i == index) block(f) else f }
        _state.value = _state.value.copy(files = files)
        // Si el análisis anterior sigue en marcha se cancela: podría terminar después que este y
        // dejar en pantalla el resultado viejo.
        analyseJob?.cancel()
        analyseJob = viewModelScope.launch {
            val analysed = analyse(files)
            // Se aplica sobre lo que hay ahora: mientras tanto has podido marcar más filas.
            _state.update { s -> s.copy(files = s.files.mapIndexed { i, f -> f.withRows(analysed[i].rows) }) }
        }
    }

    fun toggleRow(index: Int, row: Int) {
        _state.value = _state.value.copy(files = _state.value.files.mapIndexed { i, f ->
            if (i != index) f else f.toggle(row)
        })
    }

    fun toggleReading(index: Int, row: Int) {
        _state.value = _state.value.copy(files = _state.value.files.mapIndexed { i, f ->
            if (i != index) f else f.copy(reading = if (row in f.reading) f.reading - row else f.reading + row)
        })
    }

    fun clear() { analyseJob?.cancel(); _state.value = ImportState() }

    private fun displayName(uri: Uri): String =
        getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment ?: "?"
}
