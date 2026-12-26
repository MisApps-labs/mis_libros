// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.data.export

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ferlagod.mislibros.data.local.pref.AppSettings
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/** Hace la copia automática cada 24 horas, aunque la app esté cerrada. */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val settings = AppSettings.getInstance(applicationContext)
        val folder = settings.state.value.backupFolder ?: return Result.success()
        return try {
            if (AutoBackup(applicationContext).run(folder.toUri())) settings.backupDone(folder, System.currentTimeMillis())
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo hacer la copia automática", e)
            settings.backupFailed(folder)
            // Un fallo al escribir puede ser pasajero. Si no lo es, se espera a la del día siguiente.
            if (e is IOException && runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val TAG = "AutoBackupWorker"
        private const val UNIQUE_NAME = "mislibros-auto-backup"
        private const val MAX_RETRIES = 3

        /** Empieza de cero: la primera copia se hace ya, y así se ve enseguida si la carpeta sirve. */
        fun start(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_NAME, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
                PeriodicWorkRequestBuilder<AutoBackupWorker>(24, TimeUnit.HOURS).build()
            )
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
        }
    }
}
