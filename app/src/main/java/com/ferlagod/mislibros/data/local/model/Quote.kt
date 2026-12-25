// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.local.model

import java.util.UUID

/**
 * Una cita o un apunte tomado mientras se lee. Lleva la fecha, así que la lista de un libro hace
 * también de diario de lectura.
 *
 * El [id] sirve para juntar las citas de dos dispositivos sin repetirlas ni perder ninguna.
 */
data class Quote(
    val text: String,
    val page: Int? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val id: String = UUID.randomUUID().toString()
)

/** Por orden de página; las que no la tienen, al final y según se apuntaron. */
fun List<Quote>.inOrder(): List<Quote> = sortedWith(compareBy({ it.page ?: Int.MAX_VALUE }, { it.createdAt }))
