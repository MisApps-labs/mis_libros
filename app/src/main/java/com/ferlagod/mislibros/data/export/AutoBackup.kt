// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.export

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import com.ferlagod.mislibros.data.local.AppDatabase
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Copias automáticas en la carpeta que elige el usuario. Son los mismos ZIP que «Guardar copia
 * completa», así que se recuperan con «Restaurar una copia».
 *
 * Se usa el selector de carpetas de Android: la app solo ve esa carpeta y no pide permisos.
 */
class AutoBackup(private val context: Context) {

    private val resolver = context.contentResolver

    /**
     * Guarda una copia y deja como mucho [MAX_COPIES]. Devuelve false si no había nada que guardar.
     *
     * Las antiguas se borran al final: si algo falla a medias, no se ha perdido ninguna.
     */
    suspend fun run(tree: Uri, now: LocalDateTime = LocalDateTime.now()): Boolean = withContext(Dispatchers.IO) {
        // Con la app recién instalada, una copia vacía acabaría echando a las buenas.
        if (AppDatabase.getInstance(context).bookDao().countLive() == 0) return@withContext false
        // Primero en el móvil: la carpeta puede ser lenta o quedarse sin sitio.
        val tmp = File.createTempFile("copia_", ".zip", context.cacheDir)
        try {
            BackupManager(context).writeCopy(tmp)
            // «Hacer copia ahora» puede coincidir con la de cada día: cada una borraría contando mal.
            LOCK.withLock {
                val created = save(tmp, tree, "$PREFIX${now.format(STAMP)}.zip")
                deleteOld(tree, DocumentsContract.getDocumentId(created))
            }
        } finally {
            tmp.delete()
        }
        true
    }

    /** Nombre de la carpeta, para enseñarlo en Ajustes. */
    suspend fun folderName(tree: Uri): String = withContext(Dispatchers.IO) {
        val name = try {
            resolver.query(folder(tree), arrayOf(Document.COLUMN_DISPLAY_NAME), null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Carpeta sin nombre", e)
            null
        }
        name ?: DocumentsContract.getTreeDocumentId(tree).substringAfter(':')
    }

    private fun folder(tree: Uri) = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private fun save(from: File, tree: Uri, name: String): Uri {
        val target = DocumentsContract.createDocument(resolver, folder(tree), "application/zip", name)
            ?: throw IOException("No se pudo crear la copia")
        try {
            val out = resolver.openOutputStream(target, "w") ?: throw IOException("No se pudo abrir la copia")
            out.use { o -> from.inputStream().use { it.copyTo(o) } }
        } catch (e: Exception) {
            // Una copia a medias no sirve y contaría como una de las tres.
            runCatching { DocumentsContract.deleteDocument(resolver, target) }
            throw e
        }
        return target
    }

    private fun deleteOld(tree: Uri, newId: String) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val others = ArrayList<Pair<String, String>>() // nombre, id
        resolver.query(children, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME), null, null)?.use {
            while (it.moveToNext()) {
                val id = it.getString(0)
                val name = it.getString(1) ?: continue
                // Solo las que hace la app: en esa carpeta puede haber cualquier otra cosa.
                if (id != newId && COPY_NAME.matches(name)) others += name to id
            }
        }
        // El nombre lleva la fecha, así que ordenar por nombre es ordenar por antigüedad.
        others.sortedByDescending { it.first }.drop(MAX_COPIES - 1).forEach { (_, id) ->
            // La copia nueva ya está guardada: que sobre una antigua no la convierte en un fallo.
            runCatching { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, id)) }
                .onFailure { Log.w(TAG, "No se pudo borrar una copia antigua", it) }
        }
    }

    companion object {
        const val MAX_COPIES = 3
        private const val TAG = "AutoBackup"
        private val LOCK = Mutex()
        private const val PREFIX = "mislibros-auto-"
        private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss", Locale.ROOT)

        // El « (1)» lo añade Android cuando ya hay un fichero con ese nombre.
        private val COPY_NAME = Regex("mislibros-auto-\\d{4}-\\d{2}-\\d{2}_\\d{6}( \\(\\d+\\))?\\.zip")
    }
}
