// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

// La escritura atómica y la limpieza del id vienen de AttachmentStore (Mis Notas).

package com.ferlagod.mislibros.data.cover

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Portadas guardadas en el móvil. Así las listas se ven igual con o sin conexión y no se le pide
 * a nadie la imagen cada vez que abres la app.
 */
class CoverStore(context: Context) {

    private val dir = File(context.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }

    fun file(id: String): File = File(dir, id.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".jpg")

    fun exists(id: String): Boolean = file(id).length() > 0

    /** Primero a un temporal y luego se renombra: si la app muere a medias, no queda media imagen. */
    fun write(id: String, bytes: ByteArray) {
        val target = file(id)
        val tmp = File(dir, target.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.delete()
            check(tmp.renameTo(target)) { "No se pudo guardar la portada" }
        }
    }

    fun delete(id: String) {
        file(id).delete()
    }

    companion object {
        const val DIR_NAME = "covers"
        private const val MAX_SIDE = 900
        private const val QUALITY = 82

        /**
         * Pasa cualquier imagen a JPEG de tamaño razonable. Devuelve null si no es una imagen que
         * este Android sepa leer (o si es el píxel transparente que mandan algunos catálogos).
         *
         * Con [keepIfReady], un JPEG que ya tiene el tamaño bueno se devuelve tal cual: cada vez que
         * se vuelve a comprimir pierde calidad. Solo para imágenes guardadas antes por la app; una
         * foto tuya se convierte siempre, y así pierde también los datos de dónde se hizo.
         */
        fun toJpeg(bytes: ByteArray, keepIfReady: Boolean = false): ByteArray? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth < 40 || bounds.outHeight < 40) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            val decoded = BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return null
            val scale = MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height)
            if (keepIfReady && scale >= 1f && bounds.outMimeType == "image/jpeg") {
                decoded.recycle()
                return bytes
            }
            // Una tira de 5000 × 3 daría 0 píxeles de alto y Android se cerraría: mínimo, 1.
            val bitmap = if (scale < 1f) {
                decoded.scale((decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1))
            } else decoded
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)
            // Las fotos ocupan muchos megas: se devuelve la memoria ya, sin esperar al recolector.
            if (bitmap !== decoded) decoded.recycle()
            bitmap.recycle()
            return out.toByteArray()
        }
    }
}
