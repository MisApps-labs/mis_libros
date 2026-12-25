// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

// Mismo patrón que AppSettings de Mis Notas.

package com.ferlagod.mislibros.data.local.pref

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.ferlagod.mislibros.data.metadata.BookWyrmSource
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
    // Catálogos en los que se busca. Se pueden apagar uno a uno: cada consulta sale a un tercero.
    val useOpenLibrary: Boolean = true,
    val useInventaire: Boolean = true,
    val useBookWyrm: Boolean = true,
    val bookWyrmHost: String = BookWyrmSource.DEFAULT_HOST
) {
    val anyCatalog: Boolean get() = useOpenLibrary || useInventaire || useBookWyrm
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
        useOpenLibrary = prefs.getBoolean("src_openlibrary", true),
        useInventaire = prefs.getBoolean("src_inventaire", true),
        useBookWyrm = prefs.getBoolean("src_bookwyrm", true),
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
    fun setBookWyrm(on: Boolean) = update { putBoolean("src_bookwyrm", on) }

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
