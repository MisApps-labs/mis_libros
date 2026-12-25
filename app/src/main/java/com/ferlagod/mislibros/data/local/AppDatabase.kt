// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.local

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.ferlagod.mislibros.data.local.converter.Converters
import com.ferlagod.mislibros.data.local.dao.BookDao
import com.ferlagod.mislibros.data.local.dao.CoverDao
import com.ferlagod.mislibros.data.local.dao.GenreDao
import com.ferlagod.mislibros.data.local.dao.GoalDao
import com.ferlagod.mislibros.data.local.dao.RemoteTombstoneDao
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.entity.BookSyncBaseEntity
import com.ferlagod.mislibros.data.local.entity.CoverEntity
import com.ferlagod.mislibros.data.local.entity.GenreEntity
import com.ferlagod.mislibros.data.local.entity.GoalEntity
import com.ferlagod.mislibros.data.local.entity.RemoteTombstoneEntity

/**
 * Base de datos local. Es la que manda: la app siempre lee y escribe aquí, y Nextcloud es una
 * copia que se pone al día cuando hay conexión.
 *
 * Si cambias una tabla: sube `version` y añade una AutoMigration. Si además de añadir
 * hay que transformar datos, escribe una Migration a mano y pásala en [getInstance]. Nunca
 * uses fallbackToDestructiveMigration, porque borraría los libros de quien actualice.
 */
@Database(
    entities = [BookEntity::class, GenreEntity::class, BookSyncBaseEntity::class, CoverEntity::class, RemoteTombstoneEntity::class, GoalEntity::class],
    version = 3,
    // Estos cambios solo añaden cosas, así que Room escribe la migración:
    // 1 → 2: columna «progress» para los libros a medias.
    // 2 → 3: abandonados, inicio de lectura, formato, préstamos, etiquetas, citas y la tabla de objetivos.
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun bookDao(): BookDao
    abstract fun genreDao(): GenreDao
    abstract fun coverDao(): CoverDao
    abstract fun goalDao(): GoalDao
    abstract fun remoteTombstoneDao(): RemoteTombstoneDao

    companion object {
        const val DATABASE_NAME = "mislibros.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        /** Una sola conexión para toda la app: dos a la vez se pisarían. */
        fun getInstance(context: Context): AppDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, DATABASE_NAME)
                .build()
                .also { INSTANCE = it }
        }

        @androidx.annotation.VisibleForTesting
        fun resetForTesting() {
            synchronized(this) {
                INSTANCE?.close()
                INSTANCE = null
            }
        }
    }
}
