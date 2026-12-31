package com.negovia.app

import com.negovia.app.i18n.language
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import com.negovia.app.data.ClientRepository
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.data.AppSettings
import com.negovia.app.data.SettingsRepository
import com.negovia.app.ui.NegoviaRoot
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.lock.LockScreen
import com.negovia.app.ui.theme.NegoviaTheme
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(settings: SettingsRepository) : ViewModel() {
    val settings = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null as AppSettings?)
    /** Vive en el ViewModel: un cambio de idioma o de giro no vuelve a pedir la huella, un reinicio sí. */
    var unlocked by mutableStateOf(false)
    var openUpdates by mutableStateOf(false)
    var leftAt = 0L
}

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject lateinit var messages: Messages
    @Inject lateinit var clients: ClientRepository
    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) readIntent(intent)
        // La actividad se recrea al cambiar de idioma: aquí el nombre siempre sale en el idioma actual.
        lifecycleScope.launch { clients.nameGeneric(getString(R.string.walk_in), resources.language) }
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val bars = if (night) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.argb(90, 0, 0, 0))
        enableEdgeToEdge(bars, bars)
        setContent {
            NegoviaTheme {
                val settings by model.settings.collectAsStateWithLifecycle()
                val current = settings ?: return@NegoviaTheme
                if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!current.lock)
                NegoviaRoot(current, messages, model.openUpdates) { model.openUpdates = false }
                if (current.lock && !model.unlocked) LockScreen { model.unlocked = true }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); readIntent(intent) }

    private fun readIntent(intent: Intent) { if (intent.getBooleanExtra(OPEN_UPDATES, false)) model.openUpdates = true }

    companion object { const val OPEN_UPDATES = "open_updates" }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) model.leftAt = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        // Un minuto de margen para volver de la cámara o de WhatsApp sin repetir la huella.
        if (model.leftAt > 0 && SystemClock.elapsedRealtime() - model.leftAt > 60_000) model.unlocked = false
    }
}
