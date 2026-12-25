// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros
// Código reutilizado de Mis Notas (misma licencia y mismo autor), adaptado a libros.

package com.ferlagod.mislibros.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ferlagod.mislibros.data.remote.webdav.WebDavAuthException
import com.ferlagod.mislibros.ui.widget.ReadingWidget
import java.util.concurrent.TimeUnit

/**
 * Sincronización periódica en segundo plano (cada ~30 min con red disponible).
 * Solo actúa si hay una cuenta conectada. Si falla la red, WorkManager lo reintenta cada vez más tarde.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val result = SyncRepository.getInstance(applicationContext).synchronize()
        val error = result.exceptionOrNull() ?: return Result.success().also { ReadingWidget.refresh(applicationContext) }
        // Errores que no se arreglan reintentando: usuario o contraseña. La próxima
        // ejecución periódica (o abrir la app) lo vuelve a intentar.
        return if (error is WebDavAuthException) {
            Result.failure()
        } else {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_NAME = "mislibros-periodic-sync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(30, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** Sincroniza en cuanto haya conexión (p. ej. al salir de la app con cambios sin subir). */
        fun syncNow(context: Context) {
            val request = androidx.work.OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork("mislibros-sync-now", androidx.work.ExistingWorkPolicy.REPLACE, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
        }
    }
}
