package com.negovia.app.ui.settings

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.negovia.app.R
import com.negovia.app.backup.BackupService
import com.negovia.app.backup.CheckedBackup
import com.negovia.app.backup.DriveAccess
import com.negovia.app.backup.DriveBackup
import com.negovia.app.backup.DriveFile
import com.negovia.app.data.BackupEvery
import com.negovia.app.data.DriveSettings
import com.negovia.app.data.SettingsRepository
import com.negovia.app.domain.AppException
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.fail
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.ConfirmDialog
import com.negovia.app.ui.common.Divider
import com.negovia.app.ui.common.LinkButton
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.Notice
import com.negovia.app.ui.common.PickField
import com.negovia.app.ui.common.PickSheet
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.SecondaryButton
import com.negovia.app.ui.common.SectionTitle
import com.negovia.app.ui.common.Sheet
import com.negovia.app.ui.common.SwitchRow
import com.negovia.app.ui.common.dates
import com.negovia.app.ui.common.textRes
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import javax.inject.Inject

@HiltViewModel
class DriveViewModel @Inject constructor(private val drive: DriveBackup, private val service: BackupService, private val settings: SettingsRepository, messages: Messages) : BaseViewModel(messages) {
    var busy by mutableStateOf(false)
        private set
    var files by mutableStateOf<List<DriveFile>?>(null)
        private set
    var checked by mutableStateOf<CheckedBackup?>(null)
        private set
    /** Copia que espera su contraseña porque la de este teléfono no la abre. */
    var locked by mutableStateOf<DriveFile?>(null)
        private set
    var wrong by mutableStateOf(false)

    private fun work(block: suspend () -> Unit) = launch { if (busy) return@launch; busy = true; try { block() } finally { busy = false } }

    fun connect(ask: (PendingIntent) -> Unit) = work { when (val a = drive.access()) { is DriveAccess.Ask -> ask(a.screen); is DriveAccess.Granted -> { drive.connected(a.token); messages.show(R.string.drive_connected) } } }
    fun answered(ok: Boolean, data: Intent?) = work { if (!ok && data == null) fail(ErrorCode.DRIVE_CANCELED); drive.connected(data); messages.show(R.string.drive_connected) }
    fun disconnect() = work { drive.disconnect() }
    fun setAuto(on: Boolean, every: BackupEvery, wifi: Boolean) = launch { drive.setAuto(on, every, wifi) }
    fun setPassword(p: String, then: () -> Unit) = launch { drive.setPassword(p); messages.show(R.string.drive_password_saved); then() }
    fun backUp() = work { drive.backUp(); messages.show(R.string.drive_done) }
    fun load() = work { files = drive.list().also { if (it.isEmpty()) messages.show(R.string.drive_empty) } }
    fun closeList() { files = null }
    fun restoreLatest() = work { val f = drive.list().firstOrNull(); if (f == null) messages.show(R.string.drive_empty) else tryOpen(f, null) }
    fun open(f: DriveFile, password: String?) = work { files = null; tryOpen(f, password) }
    private suspend fun tryOpen(f: DriveFile, password: String?) {
        try { checked = drive.open(f.id, password); locked = null } catch (e: AppException) {
            if (e.code != ErrorCode.BACKUP_PASSWORD) throw e
            wrong = password != null; locked = f
        }
    }
    fun forgetLocked() { locked = null; wrong = false }
    fun cancel() { checked?.let(service::discard); checked = null }
    fun restore() = work { val b = checked ?: return@work; checked = null; service.restore(b); service.restart() }
}

@Composable
fun everyName(e: BackupEvery) = stringResource(when (e) {
    BackupEvery.HALF_DAY -> R.string.every_half_day; BackupEvery.DAY -> R.string.every_day; BackupEvery.THREE_DAYS -> R.string.every_three_days
    BackupEvery.WEEK -> R.string.every_week; BackupEvery.TWO_WEEKS -> R.string.every_two_weeks; BackupEvery.MONTH -> R.string.every_month
})

@Composable
fun DriveSection(d: DriveSettings, vm: DriveViewModel) {
    val context = LocalContext.current
    var sheet by remember { mutableStateOf("") }
    var after by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { vm.answered(it.resultCode == Activity.RESULT_OK, it.data) }
    fun connect() { vm.connect { consent.launch(IntentSenderRequest.Builder(it.intentSender).build()) } }
    fun askPassword(next: String) { after = next; password = ""; repeat = ""; tried = false; sheet = "password" }
    fun date(f: DriveFile) = runCatching { Instant.parse(f.createdTime).toEpochMilli() }.getOrNull()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(stringResource(R.string.drive))
        if (!d.connected) {
            Text(stringResource(R.string.drive_help), color = N.colors.textSoft)
            PrimaryButton(stringResource(R.string.drive_connect), ::connect, loading = vm.busy)
            return@Column
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(d.account.ifBlank { stringResource(R.string.drive_connected) }, fontWeight = FontWeight.Bold)
                Text(if (d.lastAt == null) stringResource(R.string.drive_never) else stringResource(R.string.drive_last, dates().dateTime(d.lastAt)), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
            }
            LinkButton(stringResource(R.string.drive_disconnect), { sheet = "disconnect" }, color = N.colors.danger)
        }
        if (d.error != null) Notice(
            stringResource(d.error.textRes), icon = NIcons.Warning, warning = true,
            action = if (d.error == ErrorCode.DRIVE_ACCESS) stringResource(R.string.drive_reconnect) else null, onAction = ::connect,
        )
        PrimaryButton(stringResource(R.string.drive_now), { if (d.secret == null) askPassword("now") else vm.backUp() }, loading = vm.busy, icon = NIcons.Save)
        SwitchRow(stringResource(R.string.drive_auto), d.auto, { on -> if (on && d.secret == null) askPassword("auto") else vm.setAuto(on, d.every, d.wifiOnly) }, detail = stringResource(R.string.drive_auto_detail))
        if (d.auto) {
            PickField(stringResource(R.string.drive_every), everyName(d.every), { sheet = "every" }, icon = NIcons.Down)
            SwitchRow(stringResource(R.string.drive_wifi), d.wifiOnly, { vm.setAuto(true, d.every, it) })
            Text(stringResource(R.string.drive_when), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
        }
        LinkButton(stringResource(if (d.secret == null) R.string.drive_password_create else R.string.drive_password_change), { askPassword("") })
        SecondaryButton(stringResource(R.string.drive_restore_latest), vm::restoreLatest, enabled = !vm.busy)
        LinkButton(stringResource(R.string.drive_all), vm::load)
    }

    when (sheet) {
        "disconnect" -> ConfirmDialog(stringResource(R.string.drive_disconnect_q), stringResource(R.string.drive_disconnect_body), stringResource(R.string.drive_disconnect), { sheet = ""; vm.disconnect() }, { sheet = "" }, danger = true)
        "every" -> PickSheet(stringResource(R.string.drive_every), BackupEvery.entries.map { it to everyName(it) }, d.every, { vm.setAuto(true, it, d.wifiOnly) }, { sheet = "" })
        "password" -> Sheet({ sheet = "" }, stringResource(R.string.drive_password)) {
            Text(stringResource(R.string.drive_password_help), color = N.colors.textSoft)
            Secret(stringResource(R.string.password), password, { password = it }, if (tried && password.length < 8) stringResource(R.string.err_password_short) else null)
            Secret(stringResource(R.string.password_repeat), repeat, { repeat = it }, if (tried && repeat != password) stringResource(R.string.err_password_repeat) else null)
            PrimaryButton(stringResource(R.string.save), {
                tried = true
                if (password.length >= 8 && password == repeat) vm.setPassword(password) {
                    sheet = ""; password = ""; repeat = ""
                    when (after) { "now" -> vm.backUp(); "auto" -> vm.setAuto(true, d.every, d.wifiOnly) }
                }
            })
        }
    }
    vm.files?.takeIf { it.isNotEmpty() }?.let { list ->
        Sheet(vm::closeList, stringResource(R.string.drive_all)) {
            Column {
                list.forEachIndexed { i, f ->
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { vm.open(f, null) }.heightIn(min = 60.dp).padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(date(f)?.let { dates().dateTime(it) } ?: f.name, fontWeight = FontWeight.SemiBold)
                            if (i == 0) Text(stringResource(R.string.drive_most_recent), style = MaterialTheme.typography.bodySmall, color = N.colors.action)
                        }
                        Text(Formatter.formatShortFileSize(context, f.size), color = N.colors.textSoft)
                    }
                    Divider()
                }
            }
        }
    }
    vm.locked?.let { f ->
        var typed by remember(f.id) { mutableStateOf("") }
        Sheet(vm::forgetLocked, stringResource(R.string.backup_restore)) {
            date(f)?.let { Text(dates().dateTime(it), color = N.colors.textSoft) }
            Secret(stringResource(R.string.backup_password), typed, { typed = it; vm.wrong = false }, if (vm.wrong) stringResource(R.string.err_backup_password) else null)
            PrimaryButton(stringResource(R.string.backup_open), { vm.open(f, typed) }, enabled = typed.isNotEmpty(), loading = vm.busy)
        }
    }
    vm.checked?.let { b ->
        ConfirmDialog(
            stringResource(R.string.backup_replace), stringResource(R.string.backup_replace_body, b.manifest.businessName, dates().dateTime(b.manifest.createdAt)),
            stringResource(R.string.restore), vm::restore, vm::cancel, danger = true,
        )
    }
}
