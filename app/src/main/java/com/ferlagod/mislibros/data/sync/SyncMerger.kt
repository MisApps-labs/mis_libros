// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

// Reglas adaptadas de SyncMerger de Mis Notas.

package com.ferlagod.mislibros.data.sync

import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.entity.GenreEntity
import com.ferlagod.mislibros.data.local.entity.GoalEntity
import com.ferlagod.mislibros.data.local.model.SyncStatus
import com.ferlagod.mislibros.data.local.model.Tags
import com.ferlagod.mislibros.data.local.model.names
import com.ferlagod.mislibros.util.TextMerge

/** Qué hacer en el móvil después de comparar un elemento con lo que hay en el servidor. */
sealed interface MergeAction<out T> {
    data object Skip : MergeAction<Nothing>
    data object DeleteLocal : MergeAction<Nothing>
    /** Aceptar la versión del servidor. */
    data class SaveRemote<T>(val entity: T) : MergeAction<T>
    /** Conservar lo del móvil y apuntar el ETag que hay ahora en el servidor. */
    data class KeepLocal(val etag: String?) : MergeAction<Nothing>
    /** Conservar lo del móvil y volver a subirlo encima. */
    data class Reupload(val etag: String?) : MergeAction<Nothing>
    /** Guardar la mezcla de las dos versiones y subirla. */
    data class Merged<T>(val entity: T) : MergeAction<T>
}

/** Qué hacer cuando el fichero de un elemento ya no está en el servidor. */
enum class MissingRemoteAction { NOTHING, DELETE_LOCAL, MARK_FOR_UPLOAD, FORGET_ETAG, TRASH_AND_REUPLOAD, REUPLOAD }

/**
 * Reglas de fusión. Son funciones puras (no tocan red ni base de datos) para poder probarlas.
 *
 * Regla de oro: no perder nunca un dato en silencio.
 *
 * Diferencia con Mis Notas: allí un choque crea una nota «(conflicto)». Aquí un libro duplicado
 * contaría dos veces en las estadísticas, así que se mezcla campo a campo y, si los dos lados
 * cambiaron el mismo campo, gana el más reciente y el otro valor queda en [BookEntity.conflictNote].
 */
object SyncMerger {

    fun resolveBook(
        local: BookEntity?,
        remote: RemoteRecord<BookEntity>,
        etag: String?,
        base: BookEntity? = null
    ): MergeAction<BookEntity> = when (remote) {
        is RemoteRecord.Tombstone -> when {
            local == null -> MergeAction.Skip
            // Hay cambios sin subir: valen más que el borrado, así que el libro resucita.
            local.syncStatus == SyncStatus.PENDING_UPLOAD -> MergeAction.KeepLocal(etag)
            else -> MergeAction.DeleteLocal
        }

        is RemoteRecord.Live -> {
            val theirs = remote.entity.copy(syncStatus = SyncStatus.SYNCED, remoteEtag = etag)
            when {
                local == null -> MergeAction.SaveRemote(theirs)

                local.syncStatus == SyncStatus.SYNCED -> when {
                    theirs.updatedAt >= local.updatedAt -> MergeAction.SaveRemote(theirs)
                    // El servidor tiene algo más viejo que lo ya sincronizado (p. ej. han
                    // restaurado una copia): no se acepta sin más.
                    sameContent(local, theirs) -> MergeAction.Reupload(etag)
                    else -> MergeAction.Merged(pending(mergeBooks(local, theirs, null), etag))
                }

                local.syncStatus == SyncStatus.PENDING_DELETE ->
                    if (theirs.updatedAt > local.updatedAt) MergeAction.SaveRemote(theirs) else MergeAction.KeepLocal(etag)

                sameContent(local, theirs) -> MergeAction.KeepLocal(etag)
                else -> MergeAction.Merged(pending(mergeBooks(local, theirs, base), etag))
            }
        }
    }

    private fun pending(book: BookEntity, etag: String?) = book.copy(syncStatus = SyncStatus.PENDING_UPLOAD, remoteEtag = etag)

    /**
     * Mezcla dos versiones de un libro campo a campo.
     *
     * [base] es la última versión que compartieron. Con ella se sabe quién cambió cada campo: si
     * solo lo tocó un lado, vale ese cambio. Sin ella solo se puede rellenar huecos y, si los dos
     * tienen valores distintos, se queda el de la versión más reciente.
     */
    fun mergeBooks(local: BookEntity, remote: BookEntity, base: BookEntity?): BookEntity {
        val localIsNewer = local.updatedAt >= remote.updatedAt
        val lost = mutableListOf<String>()

        fun <T> pick(label: String?, get: (BookEntity) -> T, isEmpty: (T) -> Boolean = { it == null || it == "" }, show: (T) -> String = { it.toString() }): T {
            val l = get(local)
            val r = get(remote)
            if (l == r) return l
            if (base != null) {
                if (l == get(base)) return r
                if (r == get(base)) return l
            } else {
                if (isEmpty(l)) return r
                if (isEmpty(r)) return l
            }
            val (winner, loser) = if (localIsNewer) l to r else r to l
            if (label != null) lost += "$label: ${if (isEmpty(loser)) "(vacío)" else show(loser)}"
            return winner
        }

        /** Los textos largos se intentan juntar línea a línea antes de dar el choque por perdido. */
        fun pickText(label: String, get: (BookEntity) -> String): String {
            if (base != null) TextMerge.merge3(get(base), get(local), get(remote))?.let { return it }
            return pick(label, get)
        }

        // La fecha se trata como un solo campo: mezclar el año de una con el mes de otra daría
        // una fecha que nadie escribió.
        val date = pick("Fecha de lectura", { Triple(it.readYear, it.readMonth, it.readDay) },
            isEmpty = { it.first == null && it.second == null && it.third == null },
            show = { listOfNotNull(it.third, it.second, it.first).joinToString("/") })

        // Estado y progreso van juntos. Dos cosas a tener en cuenta:
        // - si en un dispositivo lo terminaste y en otro solo avanzaste, está terminado, aunque
        //   el avance sea más reciente;
        // - si los dos lo tienen a medias vale el avance más nuevo, y no se avisa: no se pierde
        //   nada que quieras recuperar.
        val finishedOnce = base?.isRead != true && (local.isRead && remote.isReading || local.isReading && remote.isRead)
        val state = if (finishedOnce) Triple(true, false, null) else pick(
            if (stateName(local) == stateName(remote)) null else "Estado",
            { Triple(it.isRead, it.isAbandoned, it.progress) }, isEmpty = { false },
            show = { stateName(local.copy(isRead = it.first, isAbandoned = it.second, progress = it.third)) }
        )

        val merged = local.copy(
            title = pick("Título", { it.title }),
            authors = pick("Autores", { it.authors }, isEmpty = { it.isEmpty() }, show = { it.names() }),
            genre = pick("Género", { it.genre }),
            readYear = date.first,
            readMonth = date.second,
            readDay = date.third,
            rating = pick("Puntuación", { it.rating }),
            notes = pickText("Notas") { it.notes },
            isbn = pick("ISBN", { it.isbn }),
            synopsis = pickText("Sinopsis") { it.synopsis },
            publisher = pick("Editorial", { it.publisher }),
            originalYear = pick("Año de publicación", { it.originalYear }),
            pages = pick("Páginas", { it.pages }),
            language = pick("Idioma", { it.language }),
            series = pick("Saga", { it.series }),
            seriesNumber = pick("Número en la saga", { it.seriesNumber }),
            coverId = pick(null, { it.coverId }),
            isRead = state.first,
            isAbandoned = state.second,
            progress = state.third,
            // Sin aviso: pulsar «Empezar a leer» en dos dispositivos no es un conflicto de verdad.
            startedAt = pick(null, { it.startedAt }),
            format = pick("Formato", { it.format }),
            loanedTo = pick("Prestado a", { it.loanedTo }),
            tags = mergeList(base?.tags, local.tags, remote.tags, localIsNewer) { Tags.key(it) },
            quotes = mergeList(base?.quotes, local.quotes, remote.quotes, localIsNewer, onLost = { lost += "Cita: ${it.text}" }) { it.id },
            priority = pick(null, { it.priority }),
            sourceUrl = pick("Enlace", { it.sourceUrl }),
            importedFrom = pick(null, { it.importedFrom }),
            isDeleted = pick(null, { it.isDeleted }),
            createdAt = minOf(local.createdAt, remote.createdAt),
            updatedAt = maxOf(local.updatedAt, remote.updatedAt)
        )
        val note = (local.conflictNote.lines() + remote.conflictNote.lines() + lost)
            .filter { it.isNotBlank() }.distinct().joinToString("\n")
        return merged.copy(conflictNote = note)
    }

    /**
     * Junta dos listas elemento a elemento: lo que añade cada lado se queda y lo que uno quitó se
     * quita, salvo que el otro lo haya cambiado mientras tanto. Sin [base] no se sabe si algo que
     * falta se quitó o nunca estuvo, así que no se quita nada.
     */
    internal fun <T : Any> mergeList(base: List<T>?, local: List<T>, remote: List<T>, localIsNewer: Boolean, onLost: (T) -> Unit = {}, key: (T) -> Any): List<T> {
        val b = base.orEmpty().associateBy(key)
        val l = local.associateBy(key)
        val r = remote.associateBy(key)
        return (l.keys + r.keys).mapNotNull { k ->
            val mine = l[k]
            val theirs = r[k]
            val old = b[k]
            when {
                mine == theirs -> mine
                old != null && mine == old -> theirs
                old != null && theirs == old -> mine
                mine == null || theirs == null -> mine ?: theirs
                else -> (if (localIsNewer) mine else theirs).also { onLost(if (localIsNewer) theirs else mine) }
            }
        }
    }

    /** Objetivos anuales: por cada año vale el que se cambió más tarde. */
    fun mergeGoals(local: List<GoalEntity>, remote: List<GoalEntity>): List<GoalEntity> =
        (local + remote).groupBy { it.year }.values
            .map { same -> same.maxWith(compareBy({ it.updatedAt }, { it.books })) }.sortedBy { it.year }

    private fun stateName(b: BookEntity) = if (b.isRead) "leído" else if (b.isAbandoned) "abandonado" else if (b.isReading) "leyendo" else "por leer"

    /** ¿Dicen lo mismo? No se miran las fechas ni el estado de sincronización. */
    fun sameContent(a: BookEntity, b: BookEntity): Boolean = comparable(a) == comparable(b)

    private fun comparable(b: BookEntity) =
        b.copy(id = "", createdAt = 0, updatedAt = 0, syncStatus = SyncStatus.SYNCED, remoteEtag = null)

    fun resolveGenre(local: GenreEntity?, remote: RemoteRecord<GenreEntity>, etag: String?): MergeAction<GenreEntity> = when (remote) {
        is RemoteRecord.Tombstone -> when {
            local == null -> MergeAction.Skip
            // Un género inicial (fecha 1) no debe resucitar uno que el usuario borró.
            local.syncStatus == SyncStatus.PENDING_UPLOAD && local.updatedAt > remote.deletedAt -> MergeAction.KeepLocal(etag)
            else -> MergeAction.DeleteLocal
        }
        is RemoteRecord.Live -> {
            val theirs = remote.entity.copy(syncStatus = SyncStatus.SYNCED, remoteEtag = etag)
            when {
                local == null -> MergeAction.SaveRemote(theirs)
                theirs.updatedAt >= local.updatedAt -> MergeAction.SaveRemote(theirs)
                local.syncStatus == SyncStatus.SYNCED -> MergeAction.Reupload(etag)
                else -> MergeAction.KeepLocal(etag)
            }
        }
    }

    fun resolveMissingBook(status: SyncStatus, etag: String?): MissingRemoteAction = when (status) {
        // La app nunca borra el fichero de un libro (deja una lápida). Si falta, lo quitó alguien
        // a mano o el servidor perdió datos: a la papelera, que se puede recuperar.
        SyncStatus.SYNCED -> if (etag != null) MissingRemoteAction.TRASH_AND_REUPLOAD else MissingRemoteAction.MARK_FOR_UPLOAD
        SyncStatus.PENDING_UPLOAD -> if (etag != null) MissingRemoteAction.FORGET_ETAG else MissingRemoteAction.NOTHING
        SyncStatus.PENDING_DELETE -> MissingRemoteAction.DELETE_LOCAL
    }

    fun resolveMissingGenre(status: SyncStatus, etag: String?): MissingRemoteAction = when (status) {
        SyncStatus.SYNCED -> MissingRemoteAction.REUPLOAD
        else -> resolveMissingBook(status, etag)
    }

    const val MASS_REMOVAL_MIN = 5
    const val MASS_REMOVAL_ABSOLUTE = 50

    /**
     * Freno de seguridad: si de golpe el servidor quiere quitar muchos libros, casi seguro que la
     * carpeta está vacía o equivocada. En ese caso no se borra nada y se vuelve a subir todo.
     */
    fun isMassRemoval(removed: Int, live: Int): Boolean =
        removed >= MASS_REMOVAL_MIN && (removed >= MASS_REMOVAL_ABSOLUTE || removed * 4 >= live)
}
