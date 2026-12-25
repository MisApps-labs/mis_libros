// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/** Libros marcados en una lista. Se guarda al girar el móvil. */
class Selection(initial: Set<String> = emptySet()) {
    var ids by mutableStateOf(initial)
        private set
    val isActive: Boolean get() = ids.isNotEmpty()

    fun toggle(id: String) { ids = if (id in ids) ids - id else ids + id }
    fun select(all: Collection<String>) { ids = all.toSet() }
    fun clear() { ids = emptySet() }
}

@Composable
fun rememberSelection(): Selection = rememberSaveable(saver = Saver({ ArrayList(it.ids) }, { Selection(it.toSet()) })) { Selection() }
