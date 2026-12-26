// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.test.core.app.ApplicationProvider
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.cover.CoverStore
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.ui.share.YearCard
import com.ferlagod.mislibros.ui.widget.ReadingWidget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class YearCardAndWidgetTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val covers = CoverStore(context)

    private fun cover(id: String, color: Int): String {
        val b = createBitmap(200, 300).apply { eraseColor(color) }
        covers.write(id, ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray())
        return id
    }

    @Test
    fun yearCardIsDrawnForAnyAmountOfBooks() {
        val colors = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.CYAN, Color.MAGENTA, Color.GRAY)
        val books = colors.mapIndexed { i, c -> BookEntity(id = "$i", title = "Libro $i", genre = "Una categoría con un nombre larguísimo que no cabe", readYear = 2025, rating = (i % 5) + 1.0, pages = 300, coverId = cover("y$i", c)) }
        assertEquals(listOf(5.0, 4.0, 3.0, 2.0), YearCard.favourites(books, 2025, 4).map { it.rating })
        for (n in 0..7) {
            val image = YearCard.draw(context, 2025, books.take(n), covers)
            assertEquals(1080 to 1350, image.width to image.height)
            System.getenv("MISLIBROS_IMAGES")?.let { dir -> File(dir, "tarjeta$n.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
        val one = YearCard.draw(context, 2025, books.take(1), covers)
        assertTrue("la portada está en la imagen", (700 until 1200 step 20).any { y -> one[540, y].let { Color.red(it) > 200 && Color.green(it) < 60 } })
        assertTrue("de otro año no sale nada", YearCard.favourites(books, 2024).isEmpty())
    }

    @Test
    fun widgetShowsTheBookOrAnInvitation() {
        fun show(book: BookEntity?) = ReadingWidget.views(context, book).apply(context, FrameLayout(context))
        val reading = show(BookEntity(id = "1", title = "El faro", isRead = false, progress = 69.4, coverId = cover("w", Color.RED)))
        assertEquals("El faro", reading.findViewById<TextView>(R.id.widget_title).text)
        assertEquals("69 %", reading.findViewById<TextView>(R.id.widget_percent).text)
        assertEquals(69, reading.findViewById<ProgressBar>(R.id.widget_bar).progress)
        assertEquals(View.VISIBLE, reading.findViewById<View>(R.id.widget_cover).visibility)
        val empty = show(null)
        assertEquals("No estás leyendo ningún libro", empty.findViewById<TextView>(R.id.widget_title).text)
        assertEquals(View.GONE, empty.findViewById<View>(R.id.widget_bar).visibility)
    }

    @Test
    fun theWidgetPreviewShowsAnExample() {
        val preview = android.view.LayoutInflater.from(context).inflate(R.layout.widget_reading_preview, FrameLayout(context), false)
        val texts = ArrayList<View>().also { preview.findViewsWithText(it, "65 %", View.FIND_VIEWS_WITH_TEXT) }
        assertEquals(1, texts.size)
    }

    @Test
    fun aMissingCoverFileDoesNotBreakTheYearCard() {
        val book = BookEntity(id = "1", title = "Sin fichero", readYear = 2025, rating = 5.0, coverId = "no-existe")
        val without = YearCard.draw(context, 2025, listOf(book.copy(coverId = null)), covers)
        assertTrue("sin portadas no sale el título de favoritos", without.sameAs(YearCard.draw(context, 2025, listOf(book), covers)))
    }
}
