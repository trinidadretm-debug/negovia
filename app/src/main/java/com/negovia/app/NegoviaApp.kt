package com.negovia.app

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.negovia.app.backup.BackupSchedule
import com.negovia.app.data.FileStore
import com.negovia.app.update.UpdateService
import com.negovia.app.data.MovementRepository
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.ThemeMode
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@HiltAndroidApp
class NegoviaApp : Application() {
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var files: FileStore
    @Inject lateinit var movements: MovementRepository
    @Inject lateinit var updates: UpdateService
    @Inject lateinit var backups: BackupSchedule

    override fun onCreate() {
        super.onCreate()
        // Se lee antes de dibujar para no mostrar un destello con el tema equivocado.
        applyTheme(runBlocking { settings.get().theme })
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { val s = settings.get(); updates.schedule(s.update.auto); if (s.drive.auto) backups.apply(s.drive) }
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runCatching { files.cleanUp(movements.photoPaths()) } }
    }

    companion object {
        fun applyTheme(mode: ThemeMode) = AppCompatDelegate.setDefaultNightMode(
            when (mode) {
                ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
            },
        )
    }
}
