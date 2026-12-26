// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ferlagod.mislibros.data.local.model.Author
import com.ferlagod.mislibros.data.local.model.Quote
import com.ferlagod.mislibros.data.local.model.SyncStatus
import java.time.LocalDate

/**
 * Un libro: leído, a medias, por leer o abandonado.
 *
 * Todo va en una sola tabla: así pasar un libro de «Por leer» a «Leídos» es cambiar [isRead] y no
 * hay que copiar datos de un sitio a otro.
 */
@Entity(tableName = "books", indices = [Index("isRead"), Index("syncStatus")])
data class BookEntity(
    @PrimaryKey val id: String,

    // --- Lo mismo que hay en la hoja «Tabla de libros» ---
    val title: String,
    val authors: List<Author> = emptyList(),
    /** Nombre del género. Se guarda el texto (y no un id) para que el JSON se entienda solo. */
    val genre: String = "",
    /** Año, mes (1-12) y día de lectura. Cualquiera puede faltar: en el Excel solo hay mes. */
    val readYear: Int? = null,
    val readMonth: Int? = null,
    val readDay: Int? = null,
    /** De 0,5 a 5. null = sin puntuar (que no es lo mismo que un cero). */
    val rating: Double? = null,
    val notes: String = "",

    // --- Datos que se pueden descargar ---
    val isbn: String = "",
    val synopsis: String = "",
    val publisher: String = "",
    /** Año en que se publicó la obra por primera vez. */
    val originalYear: Int? = null,
    val pages: Int? = null,
    val language: String = "",
    val series: String = "",
    /** Orden en la saga. Es texto porque existen el «1.5» y el «2-3». */
    val seriesNumber: String = "",
    /** Portada guardada en el móvil (ver CoverStore). null = sin portada. */
    val coverId: String? = null,

    // --- Por leer y leyendo ---
    val isRead: Boolean = true,
    /**
     * Cuánto llevas leído, de 0 a 100. null = sin empezar. Un libro no leído que tiene progreso es
     * uno que estás leyendo; así no hace falta otra casilla que pueda contradecir a [isRead].
     */
    val progress: Double? = null,
    /** 0 = normal, 1 = alta, 2 = la siguiente que quiero leer. */
    val priority: Int = 0,
    /** Dónde se vio el libro: enlace a una reseña, tienda, biblioteca… */
    val sourceUrl: String = "",

    /** Dejado a medias. Conserva [progress] y las notas, y no cuenta como leído. */
    @ColumnInfo(defaultValue = "0") val isAbandoned: Boolean = false,
    /** Cuándo se empezó, en milisegundos. null = no se sabe. */
    val startedAt: Long? = null,

    // --- El ejemplar ---
    /** Clave de BookFormat: «papel», «ebook»… Vacío = sin indicar. */
    @ColumnInfo(defaultValue = "") val format: String = "",
    /** A quién se lo has dejado. Vacío = lo tienes tú. */
    @ColumnInfo(defaultValue = "") val loanedTo: String = "",
    @ColumnInfo(defaultValue = "[]") val tags: List<String> = emptyList(),
    @ColumnInfo(defaultValue = "[]") val quotes: List<Quote> = emptyList(),

    // --- Control ---
    /** De qué fichero y fila salió, para poder revisar una importación meses después. */
    val importedFrom: String = "",
    /** Datos que perdieron en un conflicto de sincronización (ver SyncMerger). Vacío = ninguno. */
    val conflictNote: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** En la papelera. */
    val isDeleted: Boolean = false,
    val syncStatus: SyncStatus = SyncStatus.PENDING_UPLOAD,
    val remoteEtag: String? = null
) {
    val isReading: Boolean get() = !isRead && !isAbandoned && progress != null
    val isWishlist: Boolean get() = !isRead && !isAbandoned && progress == null

    /**
     * Pasa a leído. Si no tenía fecha se pone la de hoy, que es lo normal. El día solo si se estaba
     * leyendo: de uno por leer no se sabe cuándo se terminó.
     */
    fun asRead(today: LocalDate): BookEntity {
        val read = copy(isRead = true, isAbandoned = false, progress = null)
        if (isRead || readYear != null || readMonth != null) return read
        return read.copy(readYear = today.year, readMonth = today.monthValue, readDay = today.dayOfMonth.takeIf { isReading })
    }

    // El día es de una fecha concreta: con otro mes u otro año ya no vale.
    fun withReadMonth(month: Int?) = if (month == readMonth) this else copy(readMonth = month, readDay = null)
    fun withReadYear(year: Int?) = if (year == readYear) this else copy(readYear = year, readDay = null)
}
