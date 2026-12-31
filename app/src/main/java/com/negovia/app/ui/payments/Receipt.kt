package com.negovia.app.ui.payments

import androidx.compose.ui.platform.LocalResources
import com.negovia.app.i18n.clientName
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.content.Context
import android.graphics.Bitmap
import android.print.PrintAttributes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import com.negovia.app.R
import com.negovia.app.data.FileStore
import com.negovia.app.data.PaymentRepository
import com.negovia.app.data.ReceiptFormat
import com.negovia.app.data.ReceiptSnapshot
import com.negovia.app.data.SavedPrinter
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.ReceiptEntity
import com.negovia.app.data.snapshot
import com.negovia.app.domain.Money
import com.negovia.app.domain.MessageTemplate
import com.negovia.app.domain.Numbering
import com.negovia.app.i18n.Dates
import com.negovia.app.i18n.EN
import com.negovia.app.i18n.ES
import com.negovia.app.pdf.ReceiptRenderer
import com.negovia.app.print.PrinterService
import com.negovia.app.ui.Route
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.ConfirmDialog
import com.negovia.app.ui.common.LinkButton
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.MenuRow
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.SecondaryButton
import com.negovia.app.ui.common.Segmented
import com.negovia.app.ui.common.Sheet
import com.negovia.app.ui.common.SwitchRow
import com.negovia.app.ui.send.Channel
import com.negovia.app.ui.send.MessageKind
import com.negovia.app.ui.send.Sharing
import com.negovia.app.ui.send.messageTemplate
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import java.io.File
import javax.inject.Inject
import kotlin.math.ceil

@HiltViewModel
class ReceiptViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context, private val state: SavedStateHandle, private val payments: PaymentRepository, private val settings: SettingsRepository,
    private val renderer: ReceiptRenderer, private val printers: PrinterService, private val files: FileStore, messages: Messages,
) : BaseViewModel(messages) {
    private val id = state.get<Long>("id") ?: 0L
    var receipt by mutableStateOf<ReceiptEntity?>(null)
        private set
    var data by mutableStateOf<ReceiptSnapshot?>(null)
        private set
    var format by mutableStateOf(ReceiptFormat.MM80)
        private set
    var language by mutableStateOf(ES)
        private set
    /** Reimpresión: se propone "Copia" si ya se imprimió antes. */
    var copy by mutableStateOf(state.get<Boolean>("copy") ?: false)
        private set
    var printer by mutableStateOf<SavedPrinter?>(null)
        private set
    var image by mutableStateOf<Bitmap?>(null)
        private set
    var printing by mutableStateOf(false)
        private set
    private var job: Job? = null

    init {
        launch {
            val s = settings.get()
            format = state.get<String>("format")?.let(ReceiptFormat::valueOf) ?: s.receiptFormat
            val r = renderer.load(id)
            language = state.get<String>("lang") ?: r.language
            if (state.get<Boolean>("copy") == null) copy = r.printedAt != null
            data = r.snapshot()
            receipt = r
            payments.observeReceipt(id).collect { it?.let { new -> receipt = new; draw() } }
        }
        launch { settings.settings.collect { printer = it.printer; if (receipt != null && format == ReceiptFormat.STICKER) draw() } }
    }

    private suspend fun options() = renderer.options(receipt!!, format, language, copy)
    private fun draw() { job?.cancel(); job = launch { val r = receipt ?: return@launch; val art = renderer.art(r, options()); val width = if (format == ReceiptFormat.LETTER) 1000 else 720; image = withContext(Dispatchers.Default) { art.bitmap(width) } } }

    fun pickFormat(f: ReceiptFormat) { format = f; state["format"] = f.name; draw(); launch { settings.update { it.copy(receiptFormat = f) } } }
    fun pickLanguage(l: String) { language = l; state["lang"] = l; draw() }
    fun setAsCopy(on: Boolean) { copy = on; state["copy"] = on; draw() }

    fun share(png: Boolean, done: (File, String) -> Unit) = launch {
        val r = receipt ?: return@launch
        val s = data ?: return@launch
        val text = MessageTemplate.fill(
            context.messageTemplate(settings.get(), MessageKind.RECEIPT, Channel.WHATSAPP, language),
            if (s.client.autoName) "" else s.client.name, Numbering.format(r.number), Money.format(s.paid, s.currency), Dates(language).long(java.time.LocalDate.ofEpochDay(s.dateEpochDay)),
        )
        done(renderer.file(r, options(), png), text)
    }
    fun uri(f: File) = files.uriFor(f)

    fun printDirect() = launch {
        if (printing) return@launch
        printing = true
        try {
            printers.print(receipt!!, options(), printer!!)
            messages.show(R.string.printed)
        } finally { printing = false }
    }
    fun printWithAndroid(done: (File, PrintAttributes.MediaSize) -> Unit) = launch {
        val r = receipt ?: return@launch
        val art = renderer.art(r, options())
        val file = renderer.file(r, options(), png = false)
        val size = if (format == ReceiptFormat.LETTER) PrintAttributes.MediaSize.NA_LETTER
            else PrintAttributes.MediaSize("negovia_${format.name}", "Negovia", ceil(art.widthPt / 72 * 1000).toInt(), ceil(art.heightPt / 72 * 1000).toInt())
        done(file, size)
        payments.markPrinted(r.id)
    }
    fun denied() = messages.show(R.string.err_printer_permission)
    fun void(done: () -> Unit) = launch { payments.void(receipt!!.paymentId); messages.show(R.string.payment_voided); done() }
}

@Composable
fun ReceiptScreen(onBack: () -> Unit, go: (Route) -> Unit, vm: ReceiptViewModel = hiltViewModel()) {
    val context = LocalContext.current
    var sheet by rememberSaveable { mutableStateOf("") }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) vm.printDirect() else vm.denied() }
    val r = vm.receipt
    val s = vm.data
    fun direct() {
        val p = vm.printer ?: return
        if (PrinterService.allowed(context, p.link)) vm.printDirect() else permission.launch(PrinterService.permissionFor(p.link)!!)
    }
    fun android() = vm.printWithAndroid { file, size -> Sharing.print(context, file, size) }

    val title = if (s == null || r == null) "" else stringResource(when { r.voided -> R.string.title_voided; s.balance > 0 -> R.string.title_partial; else -> R.string.title_paid }, Numbering.format(s.invoiceNumber))
    NScreen(title, onBack, background = N.colors.band, onBackground = N.colors.onBand, scroll = false, footerBackground = N.colors.background, actions = {
        if (r != null) com.negovia.app.ui.common.IconBtn(NIcons.More, stringResource(R.string.options), { sheet = "menu" }, tint = N.colors.onBand)
    }, footer = {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(N.colors.background).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp), Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(stringResource(R.string.share), { sheet = "share" }, Modifier.weight(1f), enabled = r != null, icon = NIcons.Share)
                SecondaryButton(stringResource(R.string.print), { if (vm.printer != null && PrinterService.isDirect(vm.format)) direct() else sheet = "print" }, Modifier.weight(1f), enabled = r != null && !vm.printing, icon = NIcons.Print)
            }
            Segmented(listOf(ReceiptFormat.MM58 to stringResource(R.string.mm58), ReceiptFormat.MM80 to stringResource(R.string.mm80), ReceiptFormat.LETTER to stringResource(R.string.letter), ReceiptFormat.STICKER to stringResource(R.string.sticker)), vm.format, vm::pickFormat, soft = true)
        }
    }) {
        val image = vm.image
        if (r == null || s == null || image == null) { LoadingState(); return@NScreen }
        val description = stringResource(R.string.receipt_description, Numbering.format(r.number), Money.format(s.paid, s.currency), LocalResources.current.clientName(s.client))
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val width = when (vm.format) { ReceiptFormat.MM58 -> 236.dp; ReceiptFormat.MM80 -> 300.dp; else -> 340.dp }
            Box(Modifier.widthIn(max = width).clip(RoundedCornerShape(4.dp)).background(Color.White).padding(if (vm.format == ReceiptFormat.LETTER) 0.dp else 14.dp)) {
                Image(image.asImageBitmap(), null, Modifier.fillMaxWidth().aspectRatio(image.width.toFloat() / image.height).semantics { contentDescription = description })
            }
        }
    }
    if (r == null || s == null) return
    when (sheet) {
        "menu" -> Sheet({ sheet = "" }, stringResource(R.string.options)) {
            Column {
                SwitchRow(stringResource(R.string.mark_copy), vm.copy, vm::setAsCopy, detail = stringResource(R.string.mark_copy_detail))
                Text(stringResource(R.string.receipt_language), Modifier.padding(top = 12.dp, bottom = 5.dp), fontWeight = FontWeight.SemiBold)
                Segmented(listOf(ES to stringResource(R.string.lang_es), EN to stringResource(R.string.lang_en)), vm.language, vm::pickLanguage, soft = true)
                MenuRow(NIcons.Docs, stringResource(R.string.view_invoice), { sheet = ""; go(Route.Document(s.invoiceId)) })
                MenuRow(NIcons.Print, stringResource(R.string.set_printer), { sheet = ""; go(Route.Printer) })
                if (!r.voided) MenuRow(NIcons.Void, stringResource(R.string.void_payment_short), { sheet = "void" }, color = N.colors.danger)
            }
        }
        "share" -> Sheet({ sheet = "" }, stringResource(R.string.share)) {
            fun send(png: Boolean) { sheet = ""; vm.share(png) { file, text -> context.startActivity(Sharing.chooser(context, vm.uri(file), if (png) "image/png" else "application/pdf", text)) } }
            Column {
                MenuRow(NIcons.File, stringResource(R.string.share_pdf), { send(false) })
                MenuRow(NIcons.Image, stringResource(R.string.share_image), { send(true) })
            }
        }
        "print" -> Sheet({ sheet = "" }, stringResource(R.string.print)) {
            Column {
                if (PrinterService.isDirect(vm.format)) {
                    if (vm.printer == null) MenuRow(NIcons.Bluetooth, stringResource(R.string.setup_thermal), { sheet = ""; go(Route.Printer) })
                    else MenuRow(NIcons.Print, stringResource(R.string.print_on, vm.printer!!.name), { sheet = ""; direct() })
                }
                MenuRow(NIcons.Print, stringResource(R.string.print_android), { sheet = ""; android() })
                Text(stringResource(R.string.print_help), Modifier.padding(top = 8.dp), color = N.colors.textSoft)
            }
        }
        "void" -> ConfirmDialog(stringResource(R.string.void_payment), stringResource(R.string.void_payment_body), stringResource(R.string.void_payment_short), { sheet = ""; vm.void {} }, { sheet = "" }, danger = true)
    }
}
