package com.negovia.app.di

import android.content.Context
import com.negovia.app.backup.BackupSchedule
import com.negovia.app.backup.DriveAuth
import com.negovia.app.backup.DriveClient
import com.negovia.app.backup.GoogleDriveAuth
import com.negovia.app.backup.KeystoreSecretStore
import com.negovia.app.backup.SecretStore
import com.negovia.app.backup.WorkBackupSchedule
import com.negovia.app.data.db.NegoviaDatabase
import com.negovia.app.domain.ElectronicInvoiceProvider
import com.negovia.app.domain.NoElectronicInvoiceProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): NegoviaDatabase = NegoviaDatabase.build(context)

    @Provides @Singleton fun driveClient() = DriveClient()
    @Provides fun driveAuth(auth: GoogleDriveAuth): DriveAuth = auth
    @Provides fun secrets(store: KeystoreSecretStore): SecretStore = store
    @Provides fun backupSchedule(schedule: WorkBackupSchedule): BackupSchedule = schedule

    /** Para activar la factura electrónica se sustituye aquí por el proveedor autorizado. */
    @Provides @Singleton
    fun electronicInvoiceProvider(): ElectronicInvoiceProvider = NoElectronicInvoiceProvider()
}
