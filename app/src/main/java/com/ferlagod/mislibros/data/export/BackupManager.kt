// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.export

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.ferlagod.mislibros.data.cover.CoverStore
import com.ferlagod.mislibros.data.local.AppDatabase
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.entity.CoverEntity
import com.ferlagod.mislibros.data.local.entity.GenreEntity
import com.ferlagod.mislibros.data.local.model.Genres
import com.ferlagod.mislibros.data.local.model.SyncStatus
import com.ferlagod.mislibros.data.sync.RemoteCodec
import com.ferlagod.mislibros.data.sync.RemoteRecord
import com.ferlagod.mislibros.data.sync.SyncMerger
import com.ferlagod.mislibros.util.TooLargeException
import com.ferlagod.mislibros.util.readLimited
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Copias de seguridad en un ZIP: datos en JSON, listados legibles y portadas. */
class BackupManager(private val context: Context) {

    private val database = AppDatabase.getInstance(context)
    private val covers = CoverStore(context)

    suspend fun exportZip(uri: Uri) = withContext(Dispatchers.IO) {
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No se pudo abrir el fichero")
        out.use { writeZip(it) }
    }

    suspend fun writeCopy(file: File) = withContext(Dispatchers.IO) { file.outputStream().use { writeZip(it) } }

    suspend fun exportCsv(uri: Uri) = withContext(Dispatchers.IO) {
        val text = BookLists.csv(database.bookDao().getAll())
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No se pudo abrir el fichero")
        out.use { it.write(text.toByteArray()) }
    }

    /**
     * Copia automática dentro de la app justo antes de conectar una cuenta, igual que en Mis
     * Notas: es la red de seguridad por si te conectas a la carpeta equivocada.
     */
    suspend fun saveSafetyCopy() = withContext(Dispatchers.IO) {
        if (database.bookDao().countLive() == 0) return@withContext
        val tmp = File(context.filesDir, "$SAFETY_FILE.tmp")
        tmp.outputStream().use { writeZip(it) }
        tmp.renameTo(File(context.filesDir, SAFETY_FILE))
    }

    fun safetyCopy(): File? = File(context.filesDir, SAFETY_FILE).takeIf { it.length() > 0 }

    /**
     * Con [overwriteNewer] vuelve de verdad a lo que había: si la carpeta equivocada cambió tus
     * libros, su versión es más nueva que la de la copia y sin esto no se tocaría.
     */
    suspend fun restoreSafetyCopy(overwriteNewer: Boolean = false): Int = withContext(Dispatchers.IO) {
        (safetyCopy() ?: throw IOException("No hay copia")).inputStream().use { readZip(it, overwriteNewer) }
    }

    private suspend fun writeZip(out: OutputStream) {
        val books = database.bookDao().getAll().filter { it.syncStatus != SyncStatus.PENDING_DELETE }
        val genres = database.genreDao().getAll().filter { it.syncStatus != SyncStatus.PENDING_DELETE }.map { it.name }
        ZipOutputStream(out).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
            put(DATA_FILE, BookLists.fullJson(books, genres, database.goalDao().getAll()).toByteArray())
            put(BookLists.READ_FILE, BookLists.readMarkdown(books).toByteArray())
            put(BookLists.WISHLIST_FILE, BookLists.wishlistMarkdown(books).toByteArray())
            put("Libros leídos.csv", BookLists.csv(books).toByteArray())
            books.mapNotNull { it.coverId }.distinct().filter { covers.exists(it) }
                .forEach { put("$COVERS_DIR$it.jpg", covers.file(it).readBytes()) }
        }
    }

    /**
     * Restaura una copia sin borrar nada: añade los libros que faltan y solo sustituye los que en
     * la copia son más nuevos. Devuelve cuántos libros han entrado.
     */
    suspend fun importZip(uri: Uri): Int = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("No se pudo abrir el fichero")
        input.use { readZip(it) }
    }

    /**
     * Primero se comprueba todo y solo después se guarda algo. Las portadas esperan en una carpeta
     * temporal: si `libros.json` falta o está roto, en el móvil no ha cambiado nada.
     *
     * @param overwriteNewer pone la versión de la copia aunque la del móvil sea más nueva.
     */
    private suspend fun readZip(input: InputStream, overwriteNewer: Boolean = false): Int {
        val tmp = File(context.cacheDir, "restaurar_${System.nanoTime()}").apply { mkdirs() }
        try {
            var data: String? = null
            var total = 0L
            var count = 0
            var entries = 0
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++entries > MAX_ENTRIES) throw TooLargeException()
                    when {
                        entry.name == DATA_FILE -> data = zip.readLimited(MAX_DATA).toString(Charsets.UTF_8)
                        // Solo nombres esperados: una ruta como «../../algo» no pasa este filtro.
                        COVER_NAME.matches(entry.name) -> {
                            val bytes = zip.readLimited(MAX_COVER)
                            total += bytes.size
                            if (++count > MAX_COVERS || total > MAX_COVERS_TOTAL) throw TooLargeException()
                            File(tmp, entry.name.removePrefix(COVERS_DIR)).writeBytes(bytes)
                        }
                    }
                }
            }
            val json = JSONObject(data ?: throw IOException("El ZIP no es una copia de Mis Libros"))
            val array = json.getJSONArray("books")
            val books = (0 until array.length()).mapNotNull { i ->
                val item = array.getJSONObject(i)
                (RemoteCodec.decodeBook(item.toString(), item.getString("id")) as? RemoteRecord.Live)?.entity
            }
            val genres = json.optJSONArray("genres")?.let { g ->
                (0 until g.length()).map { GenreEntity(Genres.idFor(g.getString(it)), g.getString(it), it) }
            }.orEmpty()
            restoreCovers(tmp, books)
            val goals = SyncMerger.mergeGoals(database.goalDao().getAll(), RemoteCodec.goalsFromJson(json.optJSONObject("goals")))
            return restoreBooks(books, genres, overwriteNewer).also { database.goalDao().upsertAll(goals) }
        } finally {
            tmp.deleteRecursively()
        }
    }

    /** Solo las portadas de algún libro de la copia, y solo si de verdad son imágenes. */
    private suspend fun restoreCovers(from: File, books: List<BookEntity>) {
        for (id in books.mapNotNull { it.coverId }.distinct()) {
            val file = File(from, "$id.jpg")
            if (covers.exists(id) || !file.exists()) continue
            covers.write(id, CoverStore.toJpeg(file.readBytes(), keepIfReady = true) ?: continue)
            database.coverDao().upsert(CoverEntity(id))
        }
    }

    private suspend fun restoreBooks(books: List<BookEntity>, genres: List<GenreEntity>, overwriteNewer: Boolean): Int {
        var count = 0
        database.withTransaction {
            val dao = database.bookDao()
            for (book in books) {
                val current = dao.getById(book.id)
                if (current != null && !current.isDeleted) {
                    if (!overwriteNewer && current.updatedAt >= book.updatedAt) continue
                    if (current.copy(updatedAt = book.updatedAt, syncStatus = book.syncStatus, remoteEtag = book.remoteEtag) == book) continue
                }
                dao.upsert(
                    book.copy(
                        updatedAt = System.currentTimeMillis(),
                        syncStatus = SyncStatus.PENDING_UPLOAD,
                        remoteEtag = current?.remoteEtag
                    )
                )
                count++
            }
            database.genreDao().insertIfMissing(genres)
        }
        return count
    }

    companion object {
        private const val DATA_FILE = "libros.json"
        private const val COVERS_DIR = "portadas/"
        private const val SAFETY_FILE = "copia_antes_de_conectar.zip"
        private const val MAX_DATA = 50 * 1024 * 1024
        private const val MAX_COVER = 10 * 1024 * 1024

        // De sobra para una biblioteca enorme (las portadas de la app rondan los 100 KB) y muy por
        // debajo de lo que llenaría el móvil.
        private const val MAX_COVERS = 10_000
        // También cuentan las que se saltan: millones de entradas vacías lo tendrían leyendo sin fin.
        private const val MAX_ENTRIES = 25_000
        private const val MAX_COVERS_TOTAL = 1024L * 1024 * 1024
        private val COVER_NAME = Regex("portadas/[A-Za-z0-9_-]{1,80}\\.jpg")
    }
}
