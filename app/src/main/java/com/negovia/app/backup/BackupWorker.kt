package com.negovia.app.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.negovia.app.data.DriveSettings
import com.negovia.app.domain.AppException
import com.negovia.app.domain.ErrorCode
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Duration
import javax.inject.Inject

interface BackupSchedule {
    fun apply(drive: DriveSettings)
    fun cancel()
}

/** WorkManager conserva la tarea aunque el teléfono se reinicie o la app esté cerrada. */
class WorkBackupSchedule @Inject constructor(@ApplicationContext private val context: Context) : BackupSchedule {
    override fun apply(drive: DriveSettings) {
        if (!drive.connected || !drive.auto) return cancel()
        val request = PeriodicWorkRequestBuilder<BackupWorker>(Duration.ofHours(drive.every.hours))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (drive.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Duration.ofMinutes(10)).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
    override fun cancel() { WorkManager.getInstance(context).cancelUniqueWork(NAME) }
    private companion object { const val NAME = "drive-backup" }
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Parts { fun drive(): DriveBackup }

    override suspend fun doWork(): Result = try {
        EntryPointAccessors.fromApplication(applicationContext, Parts::class.java).drive().backUp()
        Result.success()
    } catch (e: AppException) {
        // Sin conexión se reintenta; lo demás necesita al usuario y queda anotado en la pantalla de copias.
        if (e.code == ErrorCode.DRIVE_NETWORK && runAttemptCount < 4) Result.retry() else Result.failure()
    }
}
