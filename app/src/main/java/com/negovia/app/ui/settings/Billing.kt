package com.negovia.app.ui.settings

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.graphics.Bitmap
import android.graphics.Color as AColor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.data.AppSettings
import com.negovia.app.data.BusinessRepository
import com.negovia.app.data.DocumentRepository
import com.negovia.app.data.FileStore
import com.negovia.app.data.FiscalRepository
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.FiscalSequenceEntity
import com.negovia.app.domain.AppException
import com.negovia.app.domain.DocKind
import com.negovia.app.domain.ElectronicInvoiceProvider
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.FiscalMode
import com.negovia.app.domain.NcfType
import com.negovia.app.domain.Numbering
import com.negovia.app.domain.PdfColors
import com.negovia.app.domain.TaxRate
import com.negovia.app.domain.Validation
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.ConfirmDialog
import com.negovia.app.ui.common.DateField
import com.negovia.app.ui.common.Divider
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.LinkButton
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NField
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.Notice
import com.negovia.app.ui.common.PickField
import com.negovia.app.ui.common.PickSheet
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.SectionTitle
import com.negovia.app.ui.common.Segmented
import com.negovia.app.ui.common.Sheet
import com.negovia.app.ui.common.SwitchRow
import com.negovia.app.ui.common.dates
import com.negovia.app.ui.common.textRes
import com.negovia.app.ui.documents.ncfName
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.abs

data class BillingForm(
    val settings: AppSettings, val nextInvoice: String, val nextQuote: String, val nextCredit: String, val dueDays: String, val quoteDays: String,
)

/** Hasta cuatro colores vivos y distintos del logo, por frecuencia. */
fun logoColors(logo: Bitmap): List<Int> {
    val small = Bitmap.createScaledBitmap(logo, 48, 48, true)
    val buckets = HashMap<Int, IntArray>()
    val hsv = FloatArray(3)
    for (x in 0 until 48) for (y in 0 until 48) {
        val c = small.getPixel(x, y)
        if (AColor.alpha(c) < 200) continue
        AColor.colorToHSV(c, hsv)
        if (hsv[1] < 0.18f && hsv[2] > 0.25f) continue
        val key = (AColor.red(c) shr 5 shl 10) or (AColor.green(c) shr 5 shl 5) or (AColor.blue(c) shr 5)
        buckets.getOrPut(key) { IntArray(4) }.let { it[0]++; it[1] += AColor.red(c); it[2] += AColor.green(c); it[3] += AColor.blue(c) }
    }
    val result = mutableListOf<Int>()
    buckets.values.filter { it[0] >= 12 }.sortedByDescending { it[0] }.map { AColor.rgb(it[1] / it[0], it[2] / it[0], it[3] / it[0]) }.forEach { c ->
        fun far(o: Int) = abs(AColor.red(c) - AColor.red(o)) + abs(AColor.green(c) - AColor.green(o)) + abs(AColor.blue(c) - AColor.blue(o)) > 70
        if (result.size < 4 && result.all(::far)) result += c
    }
    return result
}

@HiltViewModel
class BillingViewModel @Inject constructor(
    private val settings: SettingsRepository, private val documents: DocumentRepository, private val fiscal: FiscalRepository,
    business: BusinessRepository, files: FileStore, val electronic: ElectronicInvoiceProvider, messages: Messages,
) : BaseViewModel(messages) {
    var form by mutableStateOf<BillingForm?>(null)
        private set
    private var saved: BillingForm? = null
    var fromLogo by mutableStateOf<List<Int>>(emptyList())
        private set
    var hasTaxId by mutableStateOf(true)
        private set
    var sequenceError by mutableStateOf<ErrorCode?>(null)
    var numberError by mutableStateOf<Pair<DocKind, ErrorCode>?>(null)
        private set
    val sequences = fiscal.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val dirty get() = form != saved

    init {
        launch {
            val s = settings.get()
            val next = documents.observeCounters().first().associate { it.key to it.next }
            fun n(k: DocKind) = Numbering.format(next[k.name] ?: 1)
            form = BillingForm(s, n(DocKind.INVOICE), n(DocKind.QUOTE), n(DocKind.CREDIT_NOTE), s.dueDays.toString(), s.quoteDays.toString())
            saved = form
            val b = business.get()
            hasTaxId = Validation.isTaxId(b.taxId)
            fromLogo = withContext(Dispatchers.IO) { b.logoPath?.let(files::loadBitmap)?.let(::logoColors).orEmpty() }
        }
    }

    fun edit(change: (BillingForm) -> BillingForm) { form = form?.let(change); numberError = null }
    fun set(change: (AppSettings) -> AppSettings) = edit { it.copy(settings = change(it.settings)) }

    fun save(done: () -> Unit) = launch {
        val f = form ?: return@launch
        val old = saved ?: return@launch
        for ((kind, now, before) in listOf(Triple(DocKind.INVOICE, f.nextInvoice, old.nextInvoice), Triple(DocKind.QUOTE, f.nextQuote, old.nextQuote), Triple(DocKind.CREDIT_NOTE, f.nextCredit, old.nextCredit))) {
            if (now == before) continue
            try { documents.setNextNumber(kind, now.toIntOrNull() ?: 0) } catch (e: AppException) { numberError = kind to e.code; messages.error(e.code); return@launch }
        }
        settings.update { it.copy(
            fiscalMode = f.settings.fiscalMode, defaultTax = f.settings.defaultTax, pricesIncludeTax = f.settings.pricesIncludeTax,
            useDueDate = f.settings.useDueDate, dueDays = f.dueDays.toIntOrNull() ?: it.dueDays, quoteDays = f.quoteDays.toIntOrNull() ?: it.quoteDays,
            notes = f.settings.notes, terms = f.settings.terms, invoiceColor = f.settings.invoiceColor, quoteColor = f.settings.quoteColor,
        ) }
        messages.show(R.string.changes_saved)
        done()
    }

    fun saveSequence(s: FiscalSequenceEntity, done: () -> Unit) = launch { try { fiscal.save(s); done() } catch (e: AppException) { sequenceError = e.code } }
    fun deleteSequence(s: FiscalSequenceEntity, done: () -> Unit) = launch { fiscal.delete(s); done() }
}

@Composable
fun colorName(argb: Int): String = PdfColors.Named.entries.firstOrNull { it.argb == argb }?.let {
    stringResource(when (it) {
        PdfColors.Named.SKY -> R.string.color_sky; PdfColors.Named.BLUE -> R.string.color_blue; PdfColors.Named.NAVY -> R.string.color_navy
        PdfColors.Named.TURQUOISE -> R.string.color_turquoise; PdfColors.Named.MINT -> R.string.color_mint; PdfColors.Named.GREEN -> R.string.color_green
        PdfColors.Named.YELLOW -> R.string.color_yellow; PdfColors.Named.PEACH -> R.string.color_peach; PdfColors.Named.ORANGE -> R.string.color_orange
        PdfColors.Named.RED -> R.string.color_red; PdfColors.Named.PINK -> R.string.color_pink; PdfColors.Named.PURPLE -> R.string.color_purple
        PdfColors.Named.GRAY -> R.string.color_gray; PdfColors.Named.BLACK -> R.string.color_black
    })
} ?: PdfColors.toHex(argb)

@Composable
fun BillingScreen(onBack: () -> Unit, vm: BillingViewModel = hiltViewModel()) {
    val sequences by vm.sequences.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf<FiscalMode?>(null) }
    var quoteColor by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var custom by rememberSaveable { mutableStateOf(false) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val f = vm.form
    BackHandler(vm.dirty) { leaving = true }
    NScreen(stringResource(R.string.billing_title), { if (vm.dirty) leaving = true else onBack() }, footer = {
        Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp)) { PrimaryButton(stringResource(R.string.save_changes), { vm.save(onBack) }, enabled = f != null) }
    }) {
        if (f == null) { LoadingState(); return@NScreen }
        val s = f.settings
        FormColumn(16.dp) {
            @Composable fun numberError(kind: DocKind) = vm.numberError?.takeIf { it.first == kind }?.let { stringResource(it.second.textRes) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NField(stringResource(R.string.next_invoice), f.nextInvoice, { v -> vm.edit { it.copy(nextInvoice = v.filter(Char::isDigit)) } }, Modifier.weight(1f), keyboard = KeyboardType.Number, max = 8, error = numberError(DocKind.INVOICE))
                NField(stringResource(R.string.next_quote), f.nextQuote, { v -> vm.edit { it.copy(nextQuote = v.filter(Char::isDigit)) } }, Modifier.weight(1f), keyboard = KeyboardType.Number, max = 8, error = numberError(DocKind.QUOTE))
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.ncf_type))
                val shown = tab ?: s.fiscalMode
                Segmented(listOf(FiscalMode.NONE to stringResource(R.string.mode_none_short), FiscalMode.NCF to stringResource(R.string.mode_ncf_short), FiscalMode.ECF to stringResource(R.string.mode_ecf_short)), shown, { m ->
                    tab = m
                    if (m != FiscalMode.ECF || vm.electronic.isConfigured) vm.set { it.copy(fiscalMode = m) }
                })
                when (shown) {
                    FiscalMode.NONE -> Notice(stringResource(R.string.mode_none_body))
                    FiscalMode.ECF -> Notice(stringResource(R.string.mode_ecf_body), icon = NIcons.Warning)
                    FiscalMode.NCF -> Column {
                        if (!vm.hasTaxId) Notice(stringResource(R.string.err_business_tax_id_required), icon = NIcons.Warning, warning = true)
                        sequences.forEach { q -> SequenceRow(q) { vm.sequenceError = null; editing = q.id } }
                        if (sequences.isEmpty()) Text(stringResource(R.string.no_sequences), Modifier.padding(vertical = 8.dp), color = N.colors.textSoft)
                        LinkButton(stringResource(R.string.add_sequence), { vm.sequenceError = null; editing = 0 }, icon = NIcons.Plus)
                        Text(stringResource(R.string.ncf_help), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
                    }
                }
            }
            Column {
                Text(stringResource(R.string.default_tax), Modifier.padding(bottom = 5.dp), style = MaterialTheme.typography.titleSmall)
                Segmented(TaxRate.entries.map { it to taxName(it) }, s.defaultTax, { v -> vm.set { it.copy(defaultTax = v) } })
                SwitchRow(stringResource(R.string.prices_include), s.pricesIncludeTax, { v -> vm.set { it.copy(pricesIncludeTax = v) } })
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle(stringResource(R.string.pdf_design))
                Segmented(listOf(false to stringResource(R.string.invoices), true to stringResource(R.string.quotes)), quoteColor, { quoteColor = it }, soft = true)
                val color = if (quoteColor) s.quoteColor else s.invoiceColor
                fun pick(c: Int) = vm.set { if (quoteColor) it.copy(quoteColor = c) else it.copy(invoiceColor = c) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.pdf_color, colorName(color)), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    LinkButton(stringResource(R.string.other_color), { custom = true })
                }
                Swatches(PdfColors.Named.entries.map { it.argb } + listOf(PdfColors.SKY_LIGHT), color, ::pick)
                if (vm.fromLogo.isNotEmpty()) Column {
                    Text(stringResource(R.string.from_logo), style = MaterialTheme.typography.titleSmall)
                    Swatches(vm.fromLogo, color, ::pick)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MiniPage(stringResource(R.string.invoice), s.invoiceColor, Modifier.weight(1f)); MiniPage(stringResource(R.string.quote), s.quoteColor, Modifier.weight(1f))
                }
                Text(stringResource(R.string.color_note), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
                if (custom) ColorSheet(color, { pick(it); custom = false }) { custom = false }
            }
            SwitchRow(stringResource(R.string.has_due), s.useDueDate, { v -> vm.set { it.copy(useDueDate = v) } }, detail = stringResource(R.string.has_due_detail), divider = false)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (s.useDueDate) NField(stringResource(R.string.due_days), f.dueDays, { v -> vm.edit { it.copy(dueDays = v.filter(Char::isDigit)) } }, Modifier.weight(1f), keyboard = KeyboardType.Number, max = 3)
                NField(stringResource(R.string.quote_days), f.quoteDays, { v -> vm.edit { it.copy(quoteDays = v.filter(Char::isDigit)) } }, Modifier.weight(1f), keyboard = KeyboardType.Number, max = 3)
            }
            NField(stringResource(R.string.default_notes), s.notes, { v -> vm.set { it.copy(notes = v) } }, singleLine = false, minLines = 2, max = 1500, caps = KeyboardCapitalization.Sentences)
            NField(stringResource(R.string.default_terms), s.terms, { v -> vm.set { it.copy(terms = v) } }, singleLine = false, minLines = 2, max = 1500, caps = KeyboardCapitalization.Sentences)
            NField(stringResource(R.string.next_credit), f.nextCredit, { v -> vm.edit { it.copy(nextCredit = v.filter(Char::isDigit)) } }, keyboard = KeyboardType.Number, max = 8, error = numberError(DocKind.CREDIT_NOTE))
        }
    }
    if (editing != null) {
        val q = sequences.firstOrNull { it.id == editing }
        SequenceSheet(q, vm.sequenceError, { vm.sequenceError = null }, { editing = null }, { vm.saveSequence(it) { editing = null } }, if (q == null) null else ({ vm.deleteSequence(q) { editing = null } }))
    }
    if (leaving) ConfirmDialog(stringResource(R.string.discard_title), stringResource(R.string.discard_body), stringResource(R.string.discard), onBack, { leaving = false }, danger = true, dismiss = stringResource(R.string.keep_editing))
}

@Composable
private fun SequenceRow(q: FiscalSequenceEntity, onClick: () -> Unit) {
    val state = q.state
    val today = LocalDate.now()
    val problem = when {
        state.isExpired(today) -> stringResource(R.string.seq_expired)
        state.remaining == 0 -> stringResource(R.string.seq_exhausted)
        state.isLow -> stringResource(R.string.seq_low)
        else -> null
    }
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(NcfType.of(q.type)?.let { ncfName(it) } ?: q.type, fontWeight = FontWeight.Bold)
            Text(q.expiry?.let { stringResource(R.string.expires_on, dates().numeric(it)) } ?: stringResource(R.string.no_expiry), style = MaterialTheme.typography.labelMedium, color = N.colors.textSoft)
            if (problem != null) Text(problem, style = MaterialTheme.typography.titleSmall, color = N.colors.expenseText)
        }
        Text(pluralStringResource(R.plurals.seq_left, state.remaining, state.remaining), fontWeight = FontWeight.SemiBold)
    }
    Divider()
}

@Composable
private fun SequenceSheet(q: FiscalSequenceEntity?, error: ErrorCode?, onEdit: () -> Unit, onDismiss: () -> Unit, onSave: (FiscalSequenceEntity) -> Unit, onDelete: (() -> Unit)?) {
    var type by rememberSaveable { mutableStateOf(q?.type ?: NcfType.B01.name) }
    var from by rememberSaveable { mutableStateOf(q?.fromNumber?.toString().orEmpty()) }
    var to by rememberSaveable { mutableStateOf(q?.toNumber?.toString().orEmpty()) }
    var next by rememberSaveable { mutableStateOf(q?.nextNumber?.toString().orEmpty()) }
    var expiry by rememberSaveable { mutableStateOf(q?.expiry?.toEpochDay()) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val t = NcfType.valueOf(type)
    Sheet(onDismiss, stringResource(if (q == null) R.string.add_sequence else R.string.edit_sequence)) {
        PickField(stringResource(R.string.ncf_type), ncfName(t), { picking = true }, enabled = q == null, icon = NIcons.Down)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NField(stringResource(R.string.seq_from), from, { from = it.filter(Char::isDigit); onEdit() }, Modifier.weight(1f), keyboard = KeyboardType.Number, max = 8)
            NField(stringResource(R.string.seq_to), to, { to = it.filter(Char::isDigit); onEdit() }, Modifier.weight(1f), keyboard = KeyboardType.Number, max = 8)
        }
        NField(stringResource(R.string.seq_next), next, { next = it.filter(Char::isDigit); onEdit() }, keyboard = KeyboardType.Number, max = 8, helper = stringResource(R.string.seq_next_hint))
        if (t.requiresExpiry) DateField(stringResource(R.string.seq_expiry), expiry?.let(LocalDate::ofEpochDay), { expiry = it.toEpochDay(); onEdit() })
        else Text(stringResource(R.string.no_expiry_needed), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
        if (error != null) Text(stringResource(error.textRes), color = N.colors.expenseText, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.seq_source), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
        PrimaryButton(stringResource(R.string.save), {
            val first = from.toIntOrNull() ?: 0
            onSave(FiscalSequenceEntity(q?.id ?: 0, type, first, to.toIntOrNull() ?: 0, next.toIntOrNull() ?: first, expiry?.takeIf { t.requiresExpiry }?.let(LocalDate::ofEpochDay)))
        })
        if (onDelete != null) LinkButton(stringResource(R.string.delete), onDelete, color = N.colors.danger, icon = NIcons.Delete)
    }
    if (picking) PickSheet(stringResource(R.string.ncf_type), NcfType.entries.map { it to ncfName(it) }, t, { type = it.name; onEdit() }, { picking = false })
}

@Composable
private fun Swatches(colors: List<Int>, selected: Int, onPick: (Int) -> Unit) = FlowRow {
    colors.forEach { c ->
        val name = if (c == PdfColors.SKY_LIGHT) stringResource(R.string.color_sky_light) else colorName(c)
        Box(Modifier.size(48.dp).clip(CircleShape).selectable(c == selected, role = Role.RadioButton) { onPick(c) }.semantics { contentDescription = name }, Alignment.Center) {
            Box(Modifier.size(42.dp).border(if (c == selected) 2.5.dp else 0.dp, if (c == selected) N.colors.text else Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape).background(Color(c)).border(1.dp, Color(0x22000000), CircleShape))
        }
    }
}

@Composable
private fun MiniPage(title: String, color: Int, modifier: Modifier) = Column(modifier.height(104.dp).clip(RoundedCornerShape(6.dp)).background(Color.White).border(1.dp, N.colors.fieldLine, RoundedCornerShape(6.dp))) {
    Text(title, Modifier.fillMaxWidth().background(Color(color)).padding(horizontal = 10.dp, vertical = 9.dp), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Color(PdfColors.textOn(color)), maxLines = 1)
    Column(Modifier.fillMaxWidth().padding(10.dp), Arrangement.spacedBy(6.dp), Alignment.End) {
        repeat(2) { Box(Modifier.fillMaxWidth().height(4.dp).background(Color(0xFFE3EBF2))) }
        Box(Modifier.width(56.dp).height(15.dp).clip(RoundedCornerShape(4.dp)).background(Color(PdfColors.totalBox(color))))
    }
}

/** Selector libre: tono, intensidad y brillo, o código hexadecimal. */
@Composable
private fun ColorSheet(initial: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val start = remember { FloatArray(3).also { AColor.colorToHSV(initial, it) } }
    var hue by rememberSaveable { mutableFloatStateOf(start[0]) }
    var sat by rememberSaveable { mutableFloatStateOf(start[1]) }
    var value by rememberSaveable { mutableFloatStateOf(start[2]) }
    var hex by rememberSaveable { mutableStateOf(PdfColors.toHex(initial)) }
    val parsed = PdfColors.parseHex(hex)
    fun sync() { hex = PdfColors.toHex(AColor.HSVToColor(floatArrayOf(hue, sat, value))) }
    Sheet(onDismiss, stringResource(R.string.other_color)) {
        val c = parsed ?: initial
        Text(stringResource(R.string.invoice), Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(c)).padding(16.dp), style = MaterialTheme.typography.headlineMedium, color = Color(PdfColors.textOn(c)))
        @Composable fun line(label: String, v: Float, range: ClosedFloatingPointRange<Float>, set: (Float) -> Unit) = Column {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Slider(v, { set(it); sync() }, Modifier.semantics { contentDescription = label }, valueRange = range)
        }
        line(stringResource(R.string.hue), hue, 0f..360f) { hue = it }
        line(stringResource(R.string.saturation), sat, 0f..1f) { sat = it }
        line(stringResource(R.string.brightness), value, 0f..1f) { value = it }
        NField(stringResource(R.string.hex_code), hex, { t ->
            hex = t.uppercase()
            PdfColors.parseHex(t)?.let { FloatArray(3).also { o -> AColor.colorToHSV(it, o); hue = o[0]; sat = o[1]; value = o[2] } }
        }, max = 7, error = if (parsed == null) stringResource(R.string.err_hex) else null)
        PrimaryButton(stringResource(R.string.use_color), { parsed?.let(onPick) }, enabled = parsed != null)
    }
}
