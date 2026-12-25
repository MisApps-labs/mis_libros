// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.viewmodel

import android.app.Application
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel

/** Atajos para usar los textos de strings.xml dentro de un ViewModel. */
internal fun AndroidViewModel.string(@StringRes id: Int, vararg args: Any): String =
    getApplication<Application>().getString(id, *args)

internal fun AndroidViewModel.plural(@PluralsRes id: Int, count: Int): String =
    getApplication<Application>().resources.getQuantityString(id, count, count)
