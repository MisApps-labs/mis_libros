// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

// Mismo patrón que AppSettings de Mis Notas.

package com.ferlagod.mislibros.data.local.pref

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.ferlagod.mislibros.data.metadata.BookWyrmSource
import com.ferlagod.mislibros.data.metadata.GoogleBooksSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Ajustes que no son secretos. */
data class AppSettingsState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Negro puro en modo oscuro (pantallas OLED, como la del Pixel 8). */
    val amoled: Boolean = false,
    /** Los objetivos anuales también van a la carpeta de Nextcloud. */
    val syncGoals: Boolean = true,
    /** Parejas de libros parecidos que has dicho que no son el mismo (ver Duplicates.pairKey). */
    val notDuplicates: Set<String> = emptySet(),
    /** «Completar libros» busca también páginas, editorial e idioma, y no solo portada y sinopsis. */
    val completeDetails: Boolean = true,
    /** Carpeta de las copias automáticas (URI del selector de Android). Sin carpeta, no se hacen. */
    val backupFolder: String? = null,
    val backupFolderName: String = "",
    /** Cuándo se hizo la última copia automática en esa carpeta. */
    val lastBackup: Long? = null,
    val backupFailed: Boolean = false,
    // Catálogos en los que se busca. Se pueden apagar uno a uno: cada consulta sale a un tercero.
    val useOpenLibrary: Boolean = true,
    val useInventaire: Boolean = true,
    val useBookWyrm: Boolean = true,
    /** Solo cuenta si la app se ha compilado con clave (ver GoogleBooksSource). */
    val useGoogleBooks: Boolean = true,
    val useAppleBooks: Boolean = true,
    val bookWyrmHost: String = BookWyrmSource.DEFAULT_HOST
) {
    val anyCatalog: Boolean get() = useOpenLibrary || useInventaire || useBookWyrm || useAppleBooks || useGoogleBooks && GoogleBooksSource.available
}

class AppSettings private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("mislibros_settings", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<AppSettingsState> = _state.asStateFlow()

    private fun read() = AppSettingsState(
        themeMode = ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: ThemeMode.SYSTEM,
        amoled = prefs.getBoolean("amoled", false),
        syncGoals = prefs.getBoolean("sync_goals", true),
        notDuplicates = prefs.getStringSet("not_duplicates", null).orEmpty().toSet(),
        completeDetails = prefs.getBoolean("complete_details", true),
        backupFolder = prefs.getString("backup_folder", null),
        backupFolderName = prefs.getString("backup_folder_name", null).orEmpty(),
        lastBackup = prefs.getLong("backup_last", 0).takeIf { it > 0 },
        backupFailed = prefs.getBoolean("backup_failed", false),
        useOpenLibrary = prefs.getBoolean("src_openlibrary", true),
        useInventaire = prefs.getBoolean("src_inventaire", true),
        useBookWyrm = prefs.getBoolean("src_bookwyrm", true),
        useGoogleBooks = prefs.getBoolean("src_googlebooks", true),
        useAppleBooks = prefs.getBoolean("src_applebooks", true),
        bookWyrmHost = prefs.getString("bookwyrm_host", null) ?: BookWyrmSource.DEFAULT_HOST
    )

    private fun update(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit(action = block)
        _state.value = read()
    }

    fun setTheme(mode: ThemeMode) = update { putString("theme", mode.name) }
    fun setAmoled(on: Boolean) = update { putBoolean("amoled", on) }
    fun setSyncGoals(on: Boolean) = update { putBoolean("sync_goals", on) }
    fun addNotDuplicates(pairs: Set<String>) = update { putStringSet("not_duplicates", _state.value.notDuplicates + pairs) }

    /** La versión 1.0 guardaba aquí un solo objetivo. Lo devuelve una vez, para pasarlo a la base de datos. */
    fun takeOldGoal(): Int = prefs.getInt("yearly_goal", 0).also { if (it > 0) prefs.edit { remove("yearly_goal") } }
    fun setCompleteDetails(on: Boolean) = update { putBoolean("complete_details", on) }
    fun setOpenLibrary(on: Boolean) = update { putBoolean("src_openlibrary", on) }
    fun setInventaire(on: Boolean) = update { putBoolean("src_inventaire", on) }
    fun setGoogleBooks(on: Boolean) = update { putBoolean("src_googlebooks", on) }
    fun setAppleBooks(on: Boolean) = update { putBoolean("src_applebooks", on) }
    fun setBookWyrm(on: Boolean) = update { putBoolean("src_bookwyrm", on) }

    /** null las desactiva. Lo que se sabía de la carpeta anterior ya no vale. */
    fun setBackupFolder(uri: String?, name: String = "") = update {
        putString("backup_folder", uri)
        putString("backup_folder_name", name)
        remove("backup_last")
        remove("backup_failed")
    }

    // Si mientras se hacía la copia has cambiado de carpeta, el resultado es de la anterior.
    fun backupDone(folder: String, time: Long) {
        if (_state.value.backupFolder == folder) update { putLong("backup_last", time); putBoolean("backup_failed", false) }
    }

    fun backupFailed(folder: String) {
        if (_state.value.backupFolder == folder) update { putBoolean("backup_failed", true) }
    }

    /** Devuelve false si lo escrito no parece un servidor. */
    fun setBookWyrmHost(raw: String): Boolean {
        val host = BookWyrmSource.cleanHost(raw) ?: return false
        update { putString("bookwyrm_host", host) }
        return true
    }

    companion object {
        @Volatile
        private var INSTANCE: AppSettings? = null

        fun getInstance(context: Context): AppSettings =
            INSTANCE ?: synchronized(this) { INSTANCE ?: AppSettings(context).also { INSTANCE = it } }
    }
}
