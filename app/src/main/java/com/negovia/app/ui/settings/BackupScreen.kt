package com.negovia.app.ui.settings

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.backup.BackupService
import com.negovia.app.backup.CheckedBackup
import com.negovia.app.data.SettingsRepository
import com.negovia.app.domain.AppException
import com.negovia.app.domain.ErrorCode
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.ConfirmDialog
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NField
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.Notice
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.SecondaryButton
import com.negovia.app.ui.common.SectionTitle
import com.negovia.app.ui.common.Sheet
import com.negovia.app.ui.common.dates
import com.negovia.app.ui.common.textRes
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class BackupViewModel @Inject constructor(private val service: BackupService, settings: SettingsRepository, messages: Messages) : BaseViewModel(messages) {
    val settings = settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    var busy by mutableStateOf(false)
        private set
    var checked by mutableStateOf<CheckedBackup?>(null)
        private set
    var error by mutableStateOf<ErrorCode?>(null)

    fun export(target: Uri, password: String, done: () -> Unit) = launch {
        busy = true
        try { service.export(target, password.toCharArray()); messages.show(R.string.backup_done); done() } finally { busy = false }
    }
    fun check(source: Uri, password: String) = launch {
        busy = true
        try { checked = service.check(source, password.toCharArray()) } catch (e: AppException) { error = e.code } finally { busy = false }
    }
    fun cancel() { checked?.let(service::discard); checked = null }
    fun restore() = launch {
        val b = checked ?: return@launch
        busy = true
        checked = null
        service.restore(b)
        service.restart()
    }
}

@Composable
fun BackupScreen(onBack: () -> Unit, vm: BackupViewModel = hiltViewModel(), drive: DriveViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    // Las contraseñas solo viven en memoria: nunca se guardan ni se restauran con la pantalla.
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var opening by remember { mutableStateOf<Uri?>(null) }
    var openPassword by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.export(uri, password) { password = ""; repeat = ""; tried = false }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> opening = uri; openPassword = ""; vm.error = null }
    val name = "Negovia-${LocalDate.now()}.negovia"
    BackHandler(vm.busy || drive.busy) {}
    NScreen(stringResource(R.string.backup), { if (!vm.busy && !drive.busy) onBack() }) {
        FormColumn(18.dp) {
            val last = settings?.lastBackupAt
            Notice(if (last == null) stringResource(R.string.backup_never) else stringResource(R.string.backup_last, dates().dateTime(last)), icon = NIcons.Save, warning = last == null)
            settings?.let { DriveSection(it.drive, drive) }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle(stringResource(R.string.backup_create))
                Text(stringResource(R.string.backup_help), color = N.colors.textSoft)
                Secret(stringResource(R.string.password), password, { password = it }, if (tried && password.length < 8) stringResource(R.string.err_password_short) else null)
                Secret(stringResource(R.string.password_repeat), repeat, { repeat = it }, if (tried && repeat != password) stringResource(R.string.err_password_repeat) else null)
                PrimaryButton(stringResource(R.string.backup_save), { tried = true; if (password.length >= 8 && password == repeat) saver.launch(name) }, loading = vm.busy, icon = NIcons.Save)
                Text(stringResource(R.string.backup_warning), color = N.colors.textSoft)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle(stringResource(R.string.backup_restore))
                Text(stringResource(R.string.backup_restore_help), color = N.colors.textSoft)
                SecondaryButton(stringResource(R.string.backup_choose), { opener.launch(arrayOf("*/*")) }, enabled = !vm.busy, icon = NIcons.File)
            }
        }
    }
    val source = opening
    if (source != null && vm.checked == null) Sheet({ if (!vm.busy) opening = null }, stringResource(R.string.backup_restore)) {
        Secret(stringResource(R.string.backup_password), openPassword, { openPassword = it; vm.error = null }, vm.error?.let { stringResource(it.textRes) })
        PrimaryButton(stringResource(R.string.backup_open), { vm.check(source, openPassword) }, enabled = openPassword.isNotEmpty(), loading = vm.busy)
    }
    vm.checked?.let { b ->
        ConfirmDialog(
            stringResource(R.string.backup_replace), stringResource(R.string.backup_replace_body, b.manifest.businessName, dates().dateTime(b.manifest.createdAt)),
            stringResource(R.string.restore), { opening = null; vm.restore() }, { vm.cancel(); opening = null }, danger = true,
        )
    }
}

@Composable
fun Secret(label: String, value: String, onChange: (String) -> Unit, error: String?) =
    NField(label, value, onChange, keyboard = KeyboardType.Password, transformation = PasswordVisualTransformation(), max = 128, error = error)
