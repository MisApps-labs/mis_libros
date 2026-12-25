// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.local.model

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Cuentas del progreso de lectura. Se guarda un porcentaje con decimales y no solo «69», porque
 * así la página que apuntas se puede recuperar exacta.
 */
object ReadingProgress {

    /** Para enseñarlo. Se redondea hacia abajo: un 99,7 % todavía no es un libro terminado. */
    fun percent(progress: Double?): Int = floor((progress ?: 0.0) + 1e-6).toInt().coerceIn(0, 100)

    fun page(progress: Double?, pages: Int?): Int? =
        if (progress == null || pages == null || pages <= 0) null else (progress * pages / 100).roundToInt()

    fun fromPage(page: Int?, pages: Int?): Double? =
        if (page == null || pages == null || pages <= 0) null else page.coerceIn(0, pages) * 100.0 / pages
}
