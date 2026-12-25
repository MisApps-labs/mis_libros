// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

// Misma organización que Color.kt de Mis Notas; cambia el color de marca.

package com.ferlagod.mislibros.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

// Cada app de la familia usa el color de su logo: Mis Notas el verde, Mis Podcast el azul… y Mis
// Libros el ciruela, como la tela de los libros antiguos. El tono exacto del logo es #A0526D; aquí
// va algo más oscuro en modo claro y más claro en modo oscuro para que se lea bien.
val BrandPlum = Color(0xFF8C4460)            // contraste 6,7:1 sobre blanco
val BrandPlumLight = Color(0xFFE2A3B7)       // contraste 8,2:1 sobre las tarjetas oscuras
val BrandPlumContainer = Color(0xFFF8DCE5)
val BrandPlumOnContainer = Color(0xFF3A0B1E)
val BrandPlumDarkContainer = Color(0xFF6E3249)
val Secondary = Color(0xFF7A5563)
val SecondaryDark = Color(0xFFD9BAC5)

// Fondos de la familia Mis Apps. El gris del texto secundario es algo más oscuro que en Mis Notas
// para llegar a 4,5:1, el mínimo recomendado para textos pequeños.
val BackgroundLight = Color(0xFFF2F2F7)
val SurfaceLight = Color(0xFFFFFFFF)
val SurfaceVariantLight = Color(0xFFE5E5EA)
val TextPrimaryLight = Color(0xFF000000)
val TextSecondaryLight = Color(0xFF6B6B70)
val TextTertiaryLight = Color(0xFFC7C7CC)
val OutlineLight = Color(0xFFD1D1D6)

val BackgroundDark = Color(0xFF121214)
val SurfaceDark = Color(0xFF1C1C1E)
val SurfaceVariantDark = Color(0xFF2C2C2E)
val BackgroundAmoled = Color(0xFF000000)
val SurfaceAmoled = Color(0xFF000000)
val SurfaceVariantAmoled = Color(0xFF121214)
val TextPrimaryDark = Color(0xFFFFFFFF)
val TextSecondaryDark = Color(0xFFA5A5AA)
val TextTertiaryDark = Color(0xFF48484A)
val OutlineDark = Color(0xFF38383A)

val ErrorLight = Color(0xFFC62828)
val ErrorDark = Color(0xFFFF8A80)

/** Color de las estrellas. */
val starColor: Color
    @Composable @ReadOnlyComposable get() = if (isAppInDarkTheme()) Color(0xFFFFC24B) else Color(0xFFB26A00)

/** Color de las barras de las gráficas: el de la marca, con más saturación en modo oscuro. */
val chartColor: Color
    @Composable @ReadOnlyComposable get() = if (isAppInDarkTheme()) Color(0xFFD77F9E) else BrandPlum
