// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.local.converter

import androidx.room.TypeConverter
import com.ferlagod.mislibros.data.local.model.Author
import com.ferlagod.mislibros.data.local.model.Quote
import com.ferlagod.mislibros.data.local.model.SyncStatus
import com.ferlagod.mislibros.data.local.model.Tags
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** SQLite solo guarda textos y números. Aquí se traducen los tipos propios de la app. */
class Converters {

    @TypeConverter
    fun fromSyncStatus(status: SyncStatus): String = status.name

    @TypeConverter
    fun toSyncStatus(value: String): SyncStatus = SyncStatus.valueOf(value)

    @TypeConverter
    fun fromAuthors(authors: List<Author>): String = authorsToJson(authors).toString()

    @TypeConverter
    fun toAuthors(value: String): List<Author> = authorsFromJson(JSONArray(value))

    // --- Etiquetas y citas ---

    @TypeConverter
    fun fromTags(tags: List<String>): String = JSONArray(tags).toString()

    @TypeConverter
    fun toTags(value: String): List<String> = tagsFromJson(JSONArray(value))

    @TypeConverter
    fun fromQuotes(quotes: List<Quote>): String = quotesToJson(quotes).toString()

    @TypeConverter
    fun toQuotes(value: String): List<Quote> = quotesFromJson(JSONArray(value))

    companion object {
        fun tagsFromJson(array: JSONArray?): List<String> =
            if (array == null) emptyList() else Tags.clean((0 until array.length()).map { array.optString(it) })

        fun quotesToJson(quotes: List<Quote>): JSONArray = JSONArray().apply {
            quotes.forEach { q -> put(JSONObject().put("id", q.id).put("text", q.text).putOpt("page", q.page).put("createdAt", q.createdAt)) }
        }

        /** Para escribir una cita a mano basta con el texto: si falta el id, sale de él. */
        fun quotesFromJson(array: JSONArray?): List<Quote> {
            if (array == null) return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                val item = array.opt(i) as? JSONObject ?: (array.opt(i) as? String)?.let { JSONObject().put("text", it) } ?: return@mapNotNull null
                val text = item.optString("text").trim().ifEmpty { return@mapNotNull null }
                Quote(
                    text, item.optInt("page").takeIf { it > 0 }, item.optLong("createdAt"),
                    item.optString("id").ifEmpty { UUID.nameUUIDFromBytes(text.toByteArray()).toString() }
                )
            }.distinctBy { it.id }
        }

        fun authorsToJson(authors: List<Author>): JSONArray = JSONArray().apply {
            authors.forEach { a ->
                put(JSONObject().put("name", a.name).apply { if (a.role.isNotBlank()) put("role", a.role) })
            }
        }

        /** Acepta también una lista simple de textos, por si alguien edita el JSON a mano. */
        fun authorsFromJson(array: JSONArray?): List<Author> {
            if (array == null) return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                when (val item = array.get(i)) {
                    is JSONObject -> Author(item.optString("name").trim(), item.optString("role").trim())
                    is String -> Author(item.trim())
                    else -> null
                }
            }.filter { it.name.isNotEmpty() }
        }
    }
}
