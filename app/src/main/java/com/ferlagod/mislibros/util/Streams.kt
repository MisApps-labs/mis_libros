// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.util

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

class TooLargeException : IOException("Fichero demasiado grande")

/**
 * Como `readBytes()`, pero se planta al pasar de [maxBytes]. Todo lo que viene de fuera (un fichero
 * elegido, un servidor, un ZIP que al descomprimirse ocupa gigas) se lee con tope: si no, un
 * fichero enorme dejaría la app sin memoria y se cerraría.
 */
fun InputStream.readLimited(maxBytes: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val n = read(buffer)
        if (n < 0) return out.toByteArray()
        if (out.size() + n > maxBytes) throw TooLargeException()
        out.write(buffer, 0, n)
    }
}
