package com.negovia.app.ui.settings

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.data.AppSettings
import com.negovia.app.data.BusinessRepository
import com.negovia.app.data.BusinessData
import com.negovia.app.data.ClientData
import com.negovia.app.data.PrinterLanguage
import com.negovia.app.data.PrinterLink
import com.negovia.app.data.ReceiptFormat
import com.negovia.app.data.ReceiptSnapshot
import com.negovia.app.data.SavedPrinter
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.ReceiptEntity
import com.negovia.app.i18n.language
import com.negovia.app.pdf.ReceiptRenderer
import com.negovia.app.print.FoundPrinter
import com.negovia.app.print.PrinterService
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.Divider
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.LinkButton
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NField
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.Notice
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.SecondaryButton
import com.negovia.app.ui.common.SectionTitle
import com.negovia.app.ui.common.Segmented
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class PrinterViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context, private val repo: SettingsRepository, private val printers: PrinterService,
    private val renderer: ReceiptRenderer, private val business: BusinessRepository, messages: Messages,
) : BaseViewModel(messages) {
    val settings = repo.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    var paired by mutableStateOf<List<FoundPrinter>>(emptyList())
        private set
    var network by mutableStateOf<List<FoundPrinter>>(emptyList())
        private set
    var bluetoothOn by mutableStateOf(true)
        private set
    var testing by mutableStateOf(false)
        private set
    val hasBluetooth get() = printers.hasBluetooth
    private var search: Job? = null

    fun refreshPaired() { bluetoothOn = printers.bluetoothOn(); paired = printers.paired() }
    fun startSearch() { if (search?.isActive != true) search = launch { printers.discover().collect { network = it } } }
    fun stopSearch() { search?.cancel(); search = null }

    fun update(change: (AppSettings) -> AppSettings) = launch { repo.update(change) }
    fun use(p: SavedPrinter?) = update { it.copy(printer = p?.copy(language = it.printer?.language ?: p.language)) }
    fun denied() = messages.show(R.string.err_printer_permission)

    /** Imprime un recibo de muestra marcado como prueba. No crea ningún cobro. */
    fun test() = launch {
        val s = repo.get()
        val p = s.printer ?: return@launch
        testing = true
        try {
            val format = if (s.receiptFormat == ReceiptFormat.LETTER) ReceiptFormat.MM80 else s.receiptFormat
            val sample = ReceiptSnapshot(
                business = BusinessData(business.get()), client = ClientData(context.getString(R.string.test_client)), invoiceId = 0, invoiceNumber = 0, currency = s.currency,
                methodName = "", methodBuiltin = "cash", reference = "", dateEpochDay = LocalDate.now().toEpochDay(), timestamp = System.currentTimeMillis(),
                invoiceTotal = 944_000, paid = 944_000, balance = 0, color = s.invoiceColor,
            )
            val receipt = ReceiptEntity(paymentId = 0, number = 0, language = context.resources.language, snapshotJson = "", createdAt = 0, voided = false)
            val data = withContext(Dispatchers.Default) { PrinterService.encode(renderer.build(receipt, sample, ReceiptRenderer.Options(format, context.resources.language, copy = false, s.stickerWidthMm, s.stickerHeightMm)), format, p, s.stickerWidthMm, s.stickerHeightMm) }
            printers.send(p, data)
            messages.show(R.string.printed)
        } finally { testing = false }
    }
}

@Composable
fun PrinterScreen(onBack: () -> Unit, vm: PrinterViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var link by rememberSaveable { mutableStateOf<PrinterLink?>(null) }
    var address by rememberSaveable { mutableStateOf("") }
    var port by rememberSaveable { mutableStateOf("9100") }
    var tried by rememberSaveable { mutableStateOf(false) }
    var after by rememberSaveable { mutableStateOf("") }
    val wifiName = stringResource(R.string.wifi_printer)
    val s = settings
    val shown = link ?: s?.printer?.link ?: PrinterLink.BLUETOOTH
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) vm.denied() else when (after) { "paired" -> vm.refreshPaired(); "search" -> vm.startSearch(); "test" -> vm.test() }
    }
    fun need(link: PrinterLink, action: String, run: () -> Unit) {
        if (PrinterService.allowed(context, link)) run() else { after = action; permission.launch(PrinterService.permissionFor(link)!!) }
    }
    LifecycleResumeEffect(Unit) {
        if (PrinterService.allowed(context, PrinterLink.BLUETOOTH)) vm.refreshPaired()
        onPauseOrDispose { vm.stopSearch() }
    }
    NScreen(stringResource(R.string.set_printer), onBack) {
        if (s == null) { LoadingState(); return@NScreen }
        FormColumn(16.dp) {
            val p = s.printer
            if (p != null) Column {
                SectionTitle(stringResource(R.string.current_printer))
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Icon(if (p.link == PrinterLink.BLUETOOTH) NIcons.Bluetooth else NIcons.Wifi, null, Modifier.size(24.dp), tint = N.colors.action)
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontWeight = FontWeight.Bold)
                        Text(if (p.link == PrinterLink.NETWORK) "${p.address}:${p.port}" else p.address, style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
                    }
                    LinkButton(stringResource(R.string.forget), { vm.use(null) }, color = N.colors.danger)
                }
                Text(stringResource(R.string.printer_type), Modifier.padding(top = 6.dp, bottom = 5.dp), style = MaterialTheme.typography.titleSmall)
                Segmented(listOf(PrinterLanguage.ESCPOS to stringResource(R.string.printer_ticket), PrinterLanguage.TSPL to stringResource(R.string.printer_label)), p.language, { l -> vm.update { it.copy(printer = it.printer?.copy(language = l)) } })
                Text(stringResource(if (p.language == PrinterLanguage.ESCPOS) R.string.printer_ticket_help else R.string.printer_label_help), Modifier.padding(top = 6.dp, bottom = 10.dp), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
                PrimaryButton(stringResource(R.string.test_print), { need(p.link, "test") { vm.test() } }, loading = vm.testing, icon = NIcons.Print)
            }
            Column {
                SectionTitle(stringResource(R.string.paper_size), Modifier.padding(bottom = 6.dp))
                Segmented(listOf(ReceiptFormat.MM58 to stringResource(R.string.mm58), ReceiptFormat.MM80 to stringResource(R.string.mm80), ReceiptFormat.STICKER to stringResource(R.string.sticker)), s.receiptFormat, { f -> vm.update { it.copy(receiptFormat = f) } })
                if (s.receiptFormat == ReceiptFormat.STICKER) StickerSize(s, vm)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle(stringResource(if (p == null) R.string.add_printer else R.string.other_printer))
                Segmented(listOf(PrinterLink.BLUETOOTH to stringResource(R.string.bluetooth), PrinterLink.NETWORK to stringResource(R.string.wifi)), shown, { link = it }, soft = true)
                if (shown == PrinterLink.BLUETOOTH) {
                    when {
                        !vm.hasBluetooth -> Notice(stringResource(R.string.no_bluetooth), icon = NIcons.Bluetooth)
                        !PrinterService.allowed(context, PrinterLink.BLUETOOTH) -> {
                            Notice(stringResource(R.string.bluetooth_permission), icon = NIcons.Bluetooth)
                            SecondaryButton(stringResource(R.string.show_paired), { need(PrinterLink.BLUETOOTH, "paired") { vm.refreshPaired() } })
                        }
                        !vm.bluetoothOn -> Notice(stringResource(R.string.err_printer_bluetooth_off), icon = NIcons.Bluetooth)
                        vm.paired.isEmpty() -> Text(stringResource(R.string.no_paired), color = N.colors.textSoft)
                        else -> Column { vm.paired.forEach { f -> FoundRow(f, NIcons.Bluetooth, p?.address == f.address) { vm.use(SavedPrinter(PrinterLink.BLUETOOTH, f.address, f.name)) } } }
                    }
                    LinkButton(stringResource(R.string.pair_new), { runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } })
                } else {
                    Text(stringResource(R.string.wifi_help), color = N.colors.textSoft)
                    SecondaryButton(stringResource(R.string.search_network), { need(PrinterLink.NETWORK, "search") { vm.startSearch() } }, icon = NIcons.Search)
                    vm.network.forEach { f -> FoundRow(f, NIcons.Wifi, p?.address == f.address) { vm.use(SavedPrinter(PrinterLink.NETWORK, f.address, f.name, f.port)) } }
                    val good = Regex("""[A-Za-z0-9.\-]{3,}""").matches(address.trim())
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NField(stringResource(R.string.ip_address), address, { address = it }, Modifier.weight(1.6f), placeholder = "192.168.1.50", keyboard = KeyboardType.Uri, max = 60, error = if (tried && !good) stringResource(R.string.err_ip) else null)
                        NField(stringResource(R.string.port), port, { port = it.filter(Char::isDigit) }, Modifier.weight(0.8f), keyboard = KeyboardType.Number, max = 5)
                    }
                    SecondaryButton(stringResource(R.string.use_address), {
                        tried = true
                        val n = port.toIntOrNull()?.takeIf { it in 1..65535 } ?: 9100
                        if (good) vm.use(SavedPrinter(PrinterLink.NETWORK, address.trim(), wifiName, n))
                    })
                }
            }
            Notice(stringResource(R.string.other_printers), icon = NIcons.Print)
        }
    }
}

@Composable
private fun StickerSize(s: AppSettings, vm: PrinterViewModel) {
    var w by rememberSaveable { mutableStateOf(s.stickerWidthMm.toString()) }
    var h by rememberSaveable { mutableStateOf(s.stickerHeightMm.toString()) }
    val width = w.toIntOrNull()?.takeIf { it in 35..104 }
    val height = h.toIntOrNull()?.takeIf { it in 20..150 }
    Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(10.dp)) {
        NField(stringResource(R.string.width_mm), w, { v -> w = v.filter(Char::isDigit); w.toIntOrNull()?.takeIf { it in 35..104 }?.let { n -> vm.update { it.copy(stickerWidthMm = n) } } }, Modifier.weight(1f), keyboard = KeyboardType.Number, max = 3, error = if (width == null) stringResource(R.string.err_range, 35, 104) else null)
        NField(stringResource(R.string.height_mm), h, { v -> h = v.filter(Char::isDigit); h.toIntOrNull()?.takeIf { it in 20..150 }?.let { n -> vm.update { it.copy(stickerHeightMm = n) } } }, Modifier.weight(1f), keyboard = KeyboardType.Number, max = 3, error = if (height == null) stringResource(R.string.err_range, 20, 150) else null)
    }
}

@Composable
private fun FoundRow(f: FoundPrinter, icon: androidx.compose.ui.graphics.vector.ImageVector, on: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = N.colors.action)
        Column(Modifier.weight(1f)) { Text(f.name, fontWeight = FontWeight.SemiBold); Text(f.address, style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft) }
        if (on) Icon(NIcons.Check, stringResource(R.string.in_use), Modifier.size(20.dp), tint = N.colors.action)
    }
    Divider()
}
