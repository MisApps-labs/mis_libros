// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.export

import android.content.Context
import com.ferlagod.mislibros.data.cover.CoverStore
import com.ferlagod.mislibros.data.local.AppDatabase
import com.ferlagod.mislibros.data.local.model.SyncStatus
import com.ferlagod.mislibros.data.sync.RemoteCodec
import com.ferlagod.mislibros.data.sync.SyncRepository
import java.io.File

/**
 * Copia legible en el propio móvil, con los mismos ficheros y nombres que la carpeta de Nextcloud.
 *
 * Está en `Android/data/com.ferlagod.mislibros/files/MisLibros`: no necesita permisos, se puede
 * copiar por USB y otras apps no la ven (en Android 11 o superior).
 *
 * Es solo de salida. Si editas estos ficheros en el móvil, la app no se entera; para cambiar
 * datos fuera de la app hay que hacerlo en Nextcloud.
 */
class LocalMirror(context: Context) {

    private val database = AppDatabase.getInstance(context)
    private val covers = CoverStore(context)
    val dir: File? = context.getExternalFilesDir(null)?.let { File(it, "MisLibros") }

    suspend fun refresh() {
        val dir = dir ?: return
        if (!dir.isDirectory && !dir.mkdirs()) return
        val books = database.bookDao().getAll().filter { it.syncStatus != SyncStatus.PENDING_DELETE }
        val wanted = HashSet<String>()

        fun save(name: String, bytes: ByteArray) {
            wanted += name
            val file = File(dir, name)
            // Solo se escribe lo que cambia: la memoria flash se gasta con las escrituras.
            if (file.length() != bytes.size.toLong() || !file.readBytes().contentEquals(bytes)) file.writeBytes(bytes)
        }

        books.forEach { save(SyncRepository.bookFile(it.id), RemoteCodec.encodeBook(it).toByteArray()) }
        database.genreDao().getAll().filter { it.syncStatus != SyncStatus.PENDING_DELETE }.forEach { save(SyncRepository.genreFile(it.id), RemoteCodec.encodeGenre(it).toByteArray()) }
        database.goalDao().getAll().takeIf { it.isNotEmpty() }?.let { save(SyncRepository.GOALS_FILE, RemoteCodec.encodeGoals(it).toByteArray()) }
        books.mapNotNull { it.coverId }.distinct().filter { covers.exists(it) }.forEach { id ->
            val name = SyncRepository.coverFile(id)
            wanted += name
            val target = File(dir, name)
            if (target.length() != covers.file(id).length()) covers.file(id).copyTo(target, overwrite = true)
        }
        save(BookLists.READ_FILE, BookLists.readMarkdown(books).toByteArray())
        save(BookLists.WISHLIST_FILE, BookLists.wishlistMarkdown(books).toByteArray())

        dir.listFiles()?.filter { it.isFile && it.name !in wanted }?.forEach { it.delete() }
    }
}
