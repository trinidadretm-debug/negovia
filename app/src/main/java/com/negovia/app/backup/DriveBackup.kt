package com.negovia.app.backup

import android.content.Context
import com.negovia.app.data.BackupEvery
import com.negovia.app.data.DriveSettings
import com.negovia.app.data.SettingsRepository
import com.negovia.app.domain.AppException
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.fail
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DriveBackup @Inject constructor(
    @ApplicationContext private val context: Context, private val auth: DriveAuth, private val client: DriveClient, private val secrets: SecretStore,
    private val backups: BackupService, private val settings: SettingsRepository, private val schedule: BackupSchedule,
) {
    private val lock = Mutex()

    suspend fun access() = auth.request()

    suspend fun connected(token: String) {
        val email = call(token) { client.email(it) }
        settings.update { it.copy(drive = it.drive.copy(connected = true, account = email, error = null)) }
    }
    suspend fun connected(data: android.content.Intent?) = connected(auth.fromResult(data))

    /** Quita el permiso en Google y olvida la cuenta. Las copias que ya están en Drive no se tocan. */
    suspend fun disconnect() {
        schedule.cancel()
        try { (auth.request() as? DriveAccess.Granted)?.let { auth.revoke(it.token) } } catch (e: CancellationException) { throw e } catch (e: Exception) { /* sin red: basta con olvidar la cuenta aquí */ }
        settings.update { it.copy(drive = DriveSettings()) }
    }

    suspend fun setPassword(password: String) {
        val sealed = withContext(Dispatchers.IO) { secrets.seal(password) }
        settings.update { it.copy(drive = it.drive.copy(secret = sealed)) }
    }

    suspend fun setAuto(on: Boolean, every: BackupEvery, wifiOnly: Boolean) {
        settings.update { it.copy(drive = it.drive.copy(auto = on, every = every, wifiOnly = wifiOnly)) }
        schedule.apply(settings.get().drive)
    }

    /** Crea la copia cifrada y la sube. Vale igual para el botón y para la tarea automática. */
    suspend fun backUp() = lock.withLock {
        try {
            val password = settings.get().drive.secret?.let(secrets::open) ?: fail(ErrorCode.DRIVE_PASSWORD)
            val file = File(context.noBackupFilesDir, "drive-upload.negovia")
            try {
                backups.create(file, password.toCharArray())
                call { token ->
                    val name = "Negovia-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.ROOT)) + ".negovia"
                    client.upload(token, file, name)
                }
            } finally { file.delete() }
            val now = System.currentTimeMillis()
            settings.update { it.copy(lastBackupAt = now, drive = it.drive.copy(lastAt = now, error = null)) }
            // Si falla la limpieza, la copia nueva ya está a salvo.
            try { call { token -> client.list(token).drop(KEEP).forEach { client.trash(token, it.id) } } } catch (e: CancellationException) { throw e } catch (e: Exception) { }
        } catch (e: AppException) {
            settings.update { it.copy(drive = it.drive.copy(error = e.code)) }
            throw e
        }
    }

    suspend fun list(): List<DriveFile> = call { client.list(it) }

    /** Descarga y comprueba una copia. Con [password] nula usa la contraseña guardada en este teléfono. */
    suspend fun open(id: String, password: String?): CheckedBackup {
        val key = password ?: settings.get().drive.secret?.let(secrets::open) ?: fail(ErrorCode.BACKUP_PASSWORD)
        val file = File(context.noBackupFilesDir, "drive-download.negovia")
        try {
            call { token -> file.outputStream().use { client.download(token, id, it) } }
            return backups.check({ file.inputStream() }, key.toCharArray())
        } finally { file.delete() }
    }

    /** Pide un token, y si Google lo rechaza pide otro una vez. */
    private suspend fun <T> call(first: String? = null, block: (String) -> T): T = withContext(Dispatchers.IO) {
        val token = first ?: token()
        try {
            try { block(token) } catch (e: DriveAuthException) { auth.forget(token); block(token()) }
        } catch (e: DriveAuthException) { throw AppException(ErrorCode.DRIVE_ACCESS, e) } catch (e: IOException) { throw AppException(ErrorCode.DRIVE_NETWORK, e) }
    }

    private suspend fun token() = (auth.request() as? DriveAccess.Granted)?.token ?: fail(ErrorCode.DRIVE_ACCESS)

    companion object { const val KEEP = 10 }
}
