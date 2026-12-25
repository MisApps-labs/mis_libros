// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.local.model

/**
 * Una persona que ha hecho el libro.
 *
 * [role] es opcional ("guion", "dibujo", "traducción"…): en los cómics suele firmar un equipo y
 * viene bien saber quién hizo cada cosa.
 */
data class Author(val name: String, val role: String = "")

/** Autores en una sola línea, para listas y búsquedas: "R. Goscinny, A. Uderzo". */
fun List<Author>.names(): String = joinToString(", ") { it.name }
