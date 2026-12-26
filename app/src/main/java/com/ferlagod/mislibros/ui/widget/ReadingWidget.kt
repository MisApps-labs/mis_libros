// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.ferlagod.mislibros.MainActivity
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.cover.CoverStore
import com.ferlagod.mislibros.data.library.LibraryRepository
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.ReadingProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Widget con el libro que estás leyendo. Si hay varios, el último en el que avanzaste.
 *
 * No se despierta cada cierto tiempo (gastaría batería para nada): se redibuja cuando la app
 * guarda un cambio o termina de sincronizar.
 */
class ReadingWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Leer la base de datos tarda: goAsync() le pide a Android que espere a que termine.
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                draw(context, manager, ids)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "ReadingWidget"
        const val EXTRA_BOOK = "com.ferlagod.mislibros.BOOK"
        const val EXTRA_PROGRESS = "com.ferlagod.mislibros.PROGRESS"

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, ReadingWidget::class.java))
            if (ids.isNotEmpty()) CoroutineScope(Dispatchers.IO).launch { draw(context, manager, ids) }
        }

        /** Se llama desde corrutinas sueltas: un fallo aquí cerraría la app entera por un adorno. */
        private suspend fun draw(context: Context, manager: AppWidgetManager, ids: IntArray) {
            try {
                val book = LibraryRepository(context).books.first().filter { it.isReading }.maxByOrNull { it.updatedAt }
                manager.updateAppWidget(ids, views(context, book))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo dibujar el widget", e)
            }
        }

        internal fun views(context: Context, book: BookEntity?): RemoteViews {
            val resources = context.resources
            val views = RemoteViews(context.packageName, R.layout.widget_reading)
            val only = if (book == null) View.GONE else View.VISIBLE
            listOf(R.id.widget_cover, R.id.widget_bar, R.id.widget_percent).forEach { views.setViewVisibility(it, only) }
            views.setOnClickPendingIntent(R.id.widget_root, open(context, book, progress = false))
            if (book == null) {
                views.setTextViewText(R.id.widget_title, resources.getString(R.string.no_estas_leyendo_ningun_libro))
                return views
            }
            val percent = ReadingProgress.percent(book.progress)
            val cover = book.coverId?.let { thumbnail(CoverStore(context).file(it).path) }
            views.setTextViewText(R.id.widget_title, book.title)
            views.setTextViewText(R.id.widget_percent, resources.getString(R.string.n_1_d, percent))
            views.setProgressBar(R.id.widget_bar, 100, percent, false)
            if (cover != null) views.setImageViewBitmap(R.id.widget_cover, cover) else views.setViewVisibility(R.id.widget_cover, View.GONE)
            views.setContentDescription(R.id.widget_percent, resources.getString(R.string.n_1_d_apuntar_por_donde, percent))
            views.setOnClickPendingIntent(R.id.widget_percent, open(context, book, progress = true))
            return views
        }

        /** Un widget no puede recibir imágenes grandes: con una miniatura sobra. */
        private fun thumbnail(path: String): Bitmap? = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = 4 })

        private fun open(context: Context, book: BookEntity?, progress: Boolean): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (book != null) {
                // Android da por iguales dos PendingIntent que solo cambian en los extras; con la dirección no.
                intent.setData(Uri.fromParts("mislibros", book.id, if (progress) "avance" else null))
                    .putExtra(EXTRA_BOOK, book.id).putExtra(EXTRA_PROGRESS, progress)
            }
            return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
