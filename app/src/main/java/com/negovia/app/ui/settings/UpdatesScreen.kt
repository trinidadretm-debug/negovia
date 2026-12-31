package com.negovia.app.ui.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.BuildConfig
import com.negovia.app.R
import com.negovia.app.data.AppRelease
import com.negovia.app.data.SettingsRepository
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.Notice
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.SecondaryButton
import com.negovia.app.ui.common.SwitchRow
import com.negovia.app.ui.common.dates
import com.negovia.app.ui.theme.N
import com.negovia.app.update.UpdateService
import com.negovia.app.update.Versions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import java.io.File
import javax.inject.Inject

@HiltViewModel
class UpdatesViewModel @Inject constructor(private val service: UpdateService, private val repo: SettingsRepository, messages: Messages) : BaseViewModel(messages) {
    val settings = repo.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    var checking by mutableStateOf(false)
        private set
    var progress by mutableFloatStateOf(-1f)
        private set
    private var ready: File? = null

    fun check() = launch {
        if (checking) return@launch
        checking = true
        try { if (service.check() == null) messages.show(R.string.update_none) } finally { checking = false }
    }

    /** Descarga si hace falta y abre el instalador; si Android aún no lo permite, abre primero ese ajuste. */
    fun install(release: AppRelease, open: (Intent) -> Unit) = launch {
        if (progress >= 0) return@launch
        val apk = ready?.takeIf { it.exists() } ?: try { progress = 0f; service.download(release) { progress = it }.also { ready = it } } finally { progress = -1f }
        if (service.canInstall()) open(service.installer(apk)) else { messages.show(R.string.update_allow); open(service.permissionScreen()) }
    }

    fun markAsked() = launch { repo.update { it.copy(update = it.update.copy(asked = true)) } }
    fun setAuto(on: Boolean) = launch { repo.update { it.copy(update = it.update.copy(auto = on)) }; service.schedule(on) }
}

@Composable
fun UpdatesScreen(onBack: () -> Unit, vm: UpdatesViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val u = settings?.update
    val release = u?.found?.takeIf { Versions.isNewer(it.version, BuildConfig.VERSION_NAME) }
    NScreen(stringResource(R.string.updates), onBack) {
        FormColumn(18.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Image(painterResource(R.drawable.ic_logo), null, Modifier.size(64.dp))
                Column {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.version_installed, BuildConfig.VERSION_NAME), color = N.colors.textSoft)
                }
            }
            if (release != null) {
                Notice(stringResource(R.string.update_available, release.version), icon = NIcons.Save)
                if (release.notes.isNotBlank()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.update_news), style = MaterialTheme.typography.titleMedium)
                    Text(release.notes.take(3000))
                }
                if (vm.progress >= 0) {
                    LinearProgressIndicator({ vm.progress }, Modifier.fillMaxWidth())
                    Text(stringResource(R.string.update_downloading, (vm.progress * 100).toInt()))
                }
                PrimaryButton(stringResource(R.string.update_install), { vm.install(release) { context.startActivity(it) } }, enabled = vm.progress < 0)
                Text(stringResource(R.string.update_keep), color = N.colors.textSoft)
            } else Notice(if (u?.checkedAt == null) stringResource(R.string.update_never) else stringResource(R.string.update_checked, dates().dateTime(u.checkedAt)), icon = NIcons.Check)
            SecondaryButton(stringResource(R.string.update_check), vm::check, enabled = !vm.checking && vm.progress < 0, icon = NIcons.Search)
            SwitchRow(stringResource(R.string.update_auto), u?.auto == true, { on ->
                vm.setAuto(on)
                if (on && Build.VERSION.SDK_INT >= 33 && !NotificationManagerCompat.from(context).areNotificationsEnabled()) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }, detail = stringResource(R.string.update_auto_detail))
        }
    }
}
