// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import com.ferlagod.mislibros.BuildConfig
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.cover.CoverStore
import com.ferlagod.mislibros.data.export.BookLists
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.stats.ReadingStats
import java.io.File
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * «Tu año en libros»: una imagen con el resumen del año para compartir.
 *
 * Se dibuja en el móvil con Canvas, sin enviar nada a ningún sitio. Solo lleva números, el género
 * favorito y portadas: ni notas ni citas, que pueden ser privadas.
 */
object YearCard {

    private const val WIDTH = 1080
    private const val HEIGHT = 1350 // 4:5, la proporción que mejor encaja en las redes
    private const val MARGIN = 72f

    // Los colores de la marca en modo oscuro (Color.kt), fijos: la imagen se verá fuera de la app.
    private const val BACKGROUND = 0xFF3A0B1E.toInt()
    private const val PANEL = 0xFF5A2039.toInt()
    private const val INK = 0xFFFFFFFF.toInt()
    private const val SOFT = 0xFFF0C9D6.toInt()

    /** Los mejor puntuados que tengan portada; a igualdad, los más recientes. */
    internal fun favourites(books: List<BookEntity>, year: Int, max: Int = 6): List<BookEntity> = books
        .filter { it.isRead && !it.isDeleted && it.readYear == year && it.coverId != null }
        .sortedWith(compareByDescending<BookEntity> { it.rating ?: 0.0 }.then(BookLists.BY_DATE))
        .distinctBy { it.coverId }.take(max)

    suspend fun share(context: Context, year: Int, books: List<BookEntity>, covers: CoverStore) {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "compartir").apply { mkdirs() }
            // La app que recibió la anterior ya la ha leído: no hace falta guardar una por año.
            dir.listFiles { f -> f.extension == "png" }?.forEach { it.delete() }
            val bitmap = draw(context, year, books, covers)
            File(dir, "mi-$year-en-libros.png").also { f ->
                f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
        }
        val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.compartir", file)
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri) // para que el menú de compartir enseñe la imagen
        context.startActivity(Intent.createChooser(send, null))
    }

    internal fun draw(context: Context, year: Int, books: List<BookEntity>, covers: CoverStore): Bitmap {
        val resources = context.resources
        val spanish = Locale.forLanguageTag("es")
        val stats = ReadingStats.compute(books, year)
        val bitmap = createBitmap(WIDTH, HEIGHT)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BACKGROUND)

        canvas.text(resources.getString(R.string.mi_ano_en_libros), MARGIN, 72f, 44f, SOFT)
        canvas.text(year.toString(), MARGIN, 122f, 132f, INK, bold = true)

        val number = NumberFormat.getIntegerInstance(spanish)
        val figures = listOfNotNull(
            number.format(stats.total) to if (stats.total == 1) resources.getString(R.string.libro) else resources.getString(R.string.libros_2),
            stats.pages.takeIf { it > 0 }?.let { number.format(it) to resources.getString(R.string.paginas_2) },
            stats.average?.let { String.format(spanish, "%.1f", it) to resources.getString(R.string.nota_media) }
        )
        val gap = 24f
        val width = (WIDTH - 2 * MARGIN - gap * (figures.size - 1)) / figures.size
        val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PANEL }
        figures.forEachIndexed { i, (value, label) ->
            val left = MARGIN + i * (width + gap)
            canvas.drawRoundRect(RectF(left, 310f, left + width, 490f), 32f, 32f, panel)
            canvas.text(value, left + 28f, 334f, 72f, INK, bold = true, maxWidth = width - 56f)
            canvas.text(label, left + 28f, 424f, 34f, SOFT, maxWidth = width - 56f)
        }

        var top = 530f
        stats.byGenre.firstOrNull()?.let { genre ->
            canvas.text(resources.getString(R.string.genero_favorito), MARGIN, top, 34f, SOFT)
            canvas.text(genre.label, MARGIN, top + 40f, 56f, INK, bold = true)
            top += 140f
        }

        // Primero se leen: si falta el fichero de todas, el título se quedaría sin nada debajo.
        val best = favourites(books, year).mapNotNull { BitmapFactory.decodeFile(covers.file(it.coverId!!).path) }
        if (best.isNotEmpty()) canvas.text(resources.getString(R.string.mis_favoritos), MARGIN, top, 34f, SOFT)
        collage(canvas, best, RectF(MARGIN, top + 56f, WIDTH - MARGIN, HEIGHT - 110f))
        canvas.text(resources.getString(R.string.hecho_con_mis_libros), MARGIN, HEIGHT - 80f, 30f, SOFT)
        return bitmap
    }

    /** Portadas en una fila (hasta 3) o en dos, tan grandes como quepan y centradas. */
    private fun collage(canvas: Canvas, covers: List<Bitmap>, area: RectF) {
        if (covers.isEmpty()) return
        val gap = 24f
        val perRow = if (covers.size <= 3) covers.size else (covers.size + 1) / 2
        val rows = covers.chunked(perRow)
        // Las portadas suelen medir 2 de ancho por 3 de alto.
        val h = minOf((area.height() - gap * (rows.size - 1)) / rows.size, (area.width() - gap * (perRow - 1)) / perRow * 1.5f)
        val w = h / 1.5f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        rows.forEachIndexed { r, row ->
            val start = area.centerX() - (row.size * w + (row.size - 1) * gap) / 2
            row.forEachIndexed { c, cover ->
                val target = RectF(start + c * (w + gap), area.top + r * (h + gap), start + c * (w + gap) + w, area.top + r * (h + gap) + h)
                canvas.withClip(Path().apply { addRoundRect(target, 16f, 16f, Path.Direction.CW) }) {
                    drawBitmap(cover, crop(cover, w / h), target, paint)
                }
                cover.recycle()
            }
        }
    }

    /** La parte central de la imagen con la proporción pedida: así ninguna portada sale estirada. */
    private fun crop(b: Bitmap, ratio: Float): Rect {
        val w = minOf(b.width.toFloat(), b.height * ratio)
        val h = minOf(b.height.toFloat(), b.width / ratio)
        return Rect(((b.width - w) / 2).toInt(), ((b.height - h) / 2).toInt(), ((b.width + w) / 2).toInt(), ((b.height + h) / 2).toInt())
    }

    /** Una línea de texto. Si no cabe se encoge, y si ni así, termina en puntos suspensivos. */
    private fun Canvas.text(text: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, maxWidth: Float = WIDTH - 2 * MARGIN) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        val real = paint.measureText(text)
        if (real > maxWidth) paint.textSize = (size * maxWidth / real).coerceAtLeast(size * 0.6f)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, maxWidth.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(1).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
        withTranslation(x, y) { layout.draw(this) }
    }
}
