package com.negovia.app.ui.documents

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.data.ClientRepository
import com.negovia.app.data.DocumentRepository
import com.negovia.app.data.ProductRepository
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.ClientEntity
import com.negovia.app.data.db.DocumentEntity
import com.negovia.app.data.db.LineEntity
import com.negovia.app.data.db.ProductEntity
import com.negovia.app.domain.Currency
import com.negovia.app.domain.Discount
import com.negovia.app.domain.DiscountType
import com.negovia.app.domain.DocKind
import com.negovia.app.domain.DocumentCalculator
import com.negovia.app.domain.FiscalMode
import com.negovia.app.domain.Money
import com.negovia.app.domain.Ncf
import com.negovia.app.domain.NcfType
import com.negovia.app.domain.Numbering
import com.negovia.app.domain.Percent
import com.negovia.app.domain.Quantity
import com.negovia.app.domain.StoredStatus
import com.negovia.app.domain.TaxRate
import com.negovia.app.domain.Validation
import com.negovia.app.domain.daysBetween
import com.negovia.app.i18n.EN
import com.negovia.app.i18n.ES
import com.negovia.app.ui.clients.ClientForm
import com.negovia.app.ui.clients.ClientItem
import com.negovia.app.ui.clients.QuickClientSheet
import com.negovia.app.ui.clients.search
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.BigAmount
import com.negovia.app.ui.common.ConfirmDialog
import com.negovia.app.ui.common.DateField
import com.negovia.app.ui.common.Divider
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.IconBtn
import com.negovia.app.ui.common.Knob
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
import com.negovia.app.ui.common.SearchField
import com.negovia.app.ui.common.SecondaryButton
import com.negovia.app.ui.common.SectionTitle
import com.negovia.app.ui.common.Segmented
import com.negovia.app.ui.common.Sheet
import com.negovia.app.ui.common.SwitchRow
import com.negovia.app.ui.settings.ProductItem
import com.negovia.app.ui.settings.taxName
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class EditorViewModel @Inject constructor(
    private val state: SavedStateHandle, private val repo: DocumentRepository, private val clientsRepo: ClientRepository,
    private val products: ProductRepository, settingsRepo: SettingsRepository, messages: Messages,
) : BaseViewModel(messages) {
    var doc by mutableStateOf<DocumentEntity?>(null)
        private set
    var lines by mutableStateOf<List<LineEntity>>(emptyList())
        private set
    var client by mutableStateOf<ClientEntity?>(null)
        private set
    /** Número del documento que se está editando, si ya tenía uno. */
    var editingNumber by mutableStateOf<Int?>(null)
        private set
    var original by mutableStateOf<DocumentEntity?>(null)
        private set
    var issuing by mutableStateOf(false)
        private set
    val clients = clientsRepo.observeRows().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val catalog = products.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val settings = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val quickClient = ClientForm()
    private val lock = Mutex()
    private var version = 0
    private var savedVersion = 0

    val totals get() = DocumentCalculator.calculate(lines.map { it.toInput() }, doc?.discount ?: Discount.NONE, doc?.pricesIncludeTax ?: false)
    val fiscal get() = settings.value?.fiscalMode == FiscalMode.NCF
    val ncfType get() = NcfType.of(doc?.ncfType) ?: repo.defaultNcfType(client)
    /** NCF que se consumirá al emitir, o null si el documento sale sin comprobante. */
    val willUseNcf: NcfType? get() {
        val d = doc ?: return null
        return when {
            d.revisionOfId != null || d.kind == DocKind.QUOTE -> null
            d.kind == DocKind.CREDIT_NOTE -> if (original?.ncf != null) NcfType.B04 else null
            else -> if (fiscal) ncfType else null
        }
    }

    init {
        launch {
            val id = state.get<Long>("id") ?: 0L
            val existing = if (id == 0L) null else repo.get(id)
            if (existing != null) {
                lines = repo.lines(id)
                client = existing.clientId?.let { clientsRepo.get(it) }
                editingNumber = existing.revisionOfId?.let { repo.get(it)?.number }
                original = existing.relatedId?.let { repo.get(it) }
                doc = existing
            } else {
                client = state.get<Long>("clientId")?.takeIf { it != 0L }?.let { clientsRepo.get(it) } ?: clientsRepo.generic()
                doc = repo.newDraft(DocKind.valueOf(state.get<String>("kind") ?: "INVOICE"), client)
            }
        }
    }

    /**
     * Cada cambio se guarda enseguida en Room. Las escrituras van en fila y se saltan las versiones ya superadas,
     * así un cierre repentino de la app no pierde lo escrito.
     */
    private fun autosave() {
        version++
        launch { withContext(NonCancellable) { flush() } }
    }
    private suspend fun flush() = lock.withLock {
        val d = doc ?: return@withLock
        if (savedVersion == version) return@withLock
        val target = version
        val id = repo.saveDraft(d, lines)
        savedVersion = target
        if (d.id == 0L) {
            state["id"] = id
            doc = doc?.copy(id = id)
        }
    }

    fun edit(change: (DocumentEntity) -> DocumentEntity) { doc = doc?.let(change); autosave() }
    fun changeLines(new: List<LineEntity>) { lines = new; autosave() }

    fun setKind(kind: DocKind) {
        val s = settings.value ?: return
        edit { it.copy(kind = kind, dueDate = s.dueDate(kind, it.issueDate)) }
    }
    fun setIssueDate(date: LocalDate) = edit { it.copy(issueDate = date, dueDate = it.dueDate?.let { due -> date.plusDays(daysBetween(it.issueDate, due).coerceAtLeast(0)) }) }
    fun setHasDue(on: Boolean) {
        val days = settings.value?.dueDays ?: return
        edit { it.copy(dueDate = if (on) it.issueDate.plusDays(days.toLong()) else null) }
    }
    fun pickClient(c: ClientEntity) { client = c; edit { it.copy(clientId = c.id, clientName = c.name, language = c.language, ncfType = null) } }
    fun createClient(done: () -> Unit) {
        if (!quickClient.check()) return
        launch {
            val id = clientsRepo.save(quickClient.clean())
            clientsRepo.get(id)?.let(::pickClient)
            quickClient.value = ClientEntity(name = ""); quickClient.tried = false
            done()
        }
    }
    fun addProduct(p: ProductEntity) = changeLines(lines + LineEntity(documentId = 0, position = lines.size, description = p.name, qtyMilli = Quantity.ONE, priceCents = p.priceCents, taxRate = p.taxRate))
    fun saveLine(index: Int, line: LineEntity, toCatalog: Boolean) {
        changeLines(if (index < 0) lines + line else lines.mapIndexed { i, l -> if (i == index) line else l })
        if (toCatalog) launch { products.save(ProductEntity(name = line.description, priceCents = line.priceCents, currency = doc!!.currency, taxRate = line.taxRate)) }
    }
    fun removeLine(index: Int) = changeLines(lines.filterIndexed { i, _ -> i != index })
    fun step(index: Int, delta: Int) = changeLines(lines.mapIndexed { i, l -> if (i == index) l.copy(qtyMilli = (l.qtyMilli + delta * Quantity.ONE).coerceIn(if (l.qtyMilli < Quantity.ONE) l.qtyMilli else Quantity.ONE, Quantity.MAX)) else l })
    fun setTaxed(on: Boolean) {
        val rate = if (!on) TaxRate.EXEMPT else settings.value?.defaultTax?.takeIf { it != TaxRate.EXEMPT } ?: TaxRate.ITBIS18
        changeLines(lines.map { it.copy(taxRate = rate) })
    }

    fun discard(done: () -> Unit) = launch { lock.withLock { doc?.id?.takeIf { it != 0L }?.let { repo.deleteDraft(it) }; savedVersion = version }; done() }

    fun issue(done: (id: Long, wasRevision: Boolean) -> Unit) {
        if (issuing) return
        issuing = true
        launch {
            try {
                if (doc?.id == 0L) version++
                flush()
                val d = doc ?: return@launch
                val id = repo.issue(d.id)
                savedVersion = version
                if (d.revisionOfId != null) messages.show(R.string.changes_saved)
                done(id, d.revisionOfId != null)
            } finally { issuing = false }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(onBack: () -> Unit, onIssued: (Long, Boolean) -> Unit, vm: EditorViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val clients by vm.clients.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    var sheet by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) } // -1 = línea nueva
    val d = vm.doc
    if (d == null || settings == null) { NScreen("", onBack) { LoadingState() }; return }
    val totals = vm.totals
    val revision = d.revisionOfId != null
    val number = vm.editingNumber?.let(Numbering::format)
    val title = when {
        revision -> stringResource(R.string.editing_doc, kindName(d.kind), number.orEmpty())
        d.kind == DocKind.INVOICE -> stringResource(R.string.new_invoice)
        d.kind == DocKind.QUOTE -> stringResource(R.string.new_quote)
        else -> stringResource(R.string.new_credit_note)
    }
    fun issue() = vm.issue(onIssued)

    NScreen(title, onBack, footerBackground = N.colors.totals, actions = {
        if (d.id != 0L) IconBtn(NIcons.Delete, stringResource(R.string.discard_draft), { sheet = "discard" }, tint = N.colors.danger)
    }, footer = {
        val compact = WindowInsets.isImeVisible
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(N.colors.totals).padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 14.dp), Arrangement.spacedBy(4.dp)) {
            if (!compact) {
                TotalRow(stringResource(R.string.subtotal), Money.plain(totals.subtotal))
                if (totals.discount > 0) TotalRow(stringResource(R.string.discount), Money.plain(-totals.discount))
                val taxed = vm.lines.any { it.taxRate != TaxRate.EXEMPT }
                val rates = totals.taxByRate.keys
                Row(Modifier.fillMaxWidth().toggleable(taxed, enabled = vm.lines.isNotEmpty(), role = Role.Switch) { vm.setTaxed(it) }.heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Knob(taxed, on = N.colors.totalsButton, off = N.colors.trackOff, knob = if (taxed) N.colors.onTotalsButton else N.colors.onTotals)
                    Text(if (rates.size == 1) taxName(rates.first()) else stringResource(R.string.itbis), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = N.colors.onTotals)
                    Text(Money.plain(totals.tax), color = N.colors.onTotalsSoft)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.total), fontWeight = FontWeight.Bold, color = N.colors.onTotals)
                BigAmount(Money.format(totals.total, d.currency), Modifier.weight(1f).padding(start = 12.dp), size = if (compact) 22 else 28, color = N.colors.onTotals, align = TextAlign.End)
            }
            if (!compact) PrimaryButton(
                stringResource(if (revision) R.string.save_changes else if (d.kind == DocKind.CREDIT_NOTE) R.string.issue_credit_note else R.string.issue_send),
                { if (vm.willUseNcf != null) sheet = "ncf" else issue() }, Modifier.padding(top = 6.dp), loading = vm.issuing, container = N.colors.totalsButton, content = N.colors.onTotalsButton,
            )
        }
    }) {
        FormColumn {
            if (d.kind != DocKind.CREDIT_NOTE && !revision && d.relatedId == null) {
                Segmented(listOf(DocKind.INVOICE to stringResource(R.string.invoice), DocKind.QUOTE to stringResource(R.string.quote)), d.kind, vm::setKind)
            }
            vm.original?.let { o ->
                Notice(stringResource(if (d.kind == DocKind.CREDIT_NOTE) R.string.credit_of else R.string.invoice_of_quote, Numbering.format(o.number ?: 0)), icon = NIcons.Docs)
                if (d.kind == DocKind.CREDIT_NOTE && o.ncf != null && daysBetween(o.issueDate, d.issueDate) > Ncf.CREDIT_NOTE_TAX_DAYS) Notice(stringResource(R.string.credit_30_days), icon = NIcons.Warning, warning = true)
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, N.colors.fieldLine, RoundedCornerShape(12.dp))
                    .clickable(enabled = d.kind != DocKind.CREDIT_NOTE, role = Role.Button) { sheet = "client" }.heightIn(min = 58.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.client), style = MaterialTheme.typography.labelMedium, color = N.colors.textSoft)
                    Text(vm.client?.name ?: stringResource(R.string.pick_client), style = MaterialTheme.typography.titleMedium)
                }
                if (d.kind != DocKind.CREDIT_NOTE) Text(stringResource(if (vm.client == null) R.string.choose else R.string.change), fontWeight = FontWeight.Bold, color = N.colors.action)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DateField(stringResource(R.string.date), d.issueDate, vm::setIssueDate, Modifier.weight(1f))
                if (d.kind == DocKind.QUOTE || d.kind == DocKind.INVOICE && d.dueDate != null) DateField(
                    stringResource(if (d.kind == DocKind.QUOTE) R.string.valid_until_label else R.string.due_label), d.dueDate, { v -> vm.edit { it.copy(dueDate = v) } }, Modifier.weight(1f),
                    error = if (d.dueDate != null && d.dueDate < d.issueDate) stringResource(R.string.err_date_order) else null,
                )
            }
            if (d.kind == DocKind.INVOICE) SwitchRow(stringResource(R.string.has_due), d.dueDate != null, vm::setHasDue, divider = false)
            if (vm.fiscal && d.kind == DocKind.INVOICE && !revision) {
                PickField(stringResource(R.string.ncf_type), ncfName(vm.ncfType), { sheet = "ncfType" }, icon = NIcons.Down)
                if (vm.ncfType.requiresTaxId && vm.client != null && !Validation.isTaxId(vm.client!!.taxId)) Notice(stringResource(R.string.err_tax_id_required), icon = NIcons.Warning, warning = true)
            }
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle(stringResource(R.string.products), Modifier.weight(1f))
                    LinkButton(stringResource(R.string.add), { if (catalog.any { it.currency == d.currency }) sheet = "catalog" else editing = -1 }, icon = NIcons.Plus)
                }
                if (vm.lines.isEmpty()) Text(stringResource(R.string.no_lines), Modifier.padding(vertical = 10.dp), color = N.colors.textSoft)
                vm.lines.forEachIndexed { i, l -> LineItem(l, totals.lines[i].gross, d.currency, { editing = i }, { vm.step(i, -1) }, { vm.step(i, 1) }) }
            }
            DiscountField(stringResource(R.string.general_discount), d.discount, d.currency) { v -> vm.edit { it.copy(discountType = v.type, discountValue = v.value) } }
            SwitchRow(stringResource(R.string.prices_include), d.pricesIncludeTax, { v -> vm.edit { it.copy(pricesIncludeTax = v) } }, divider = false)
            Column {
                Text(stringResource(R.string.doc_language), Modifier.padding(bottom = 5.dp), style = MaterialTheme.typography.titleSmall)
                Segmented(listOf(ES to stringResource(R.string.lang_es), EN to stringResource(R.string.lang_en)), d.language, { v -> vm.edit { it.copy(language = v) } }, soft = true)
                if (vm.willUseNcf != null && d.language == EN) Text(stringResource(R.string.fiscal_language_note), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
            }
            if (d.kind != DocKind.CREDIT_NOTE) Column {
                Text(stringResource(R.string.currency), Modifier.padding(bottom = 5.dp), style = MaterialTheme.typography.titleSmall)
                Segmented(Currency.entries.map { it to it.symbol }, d.currency, { v -> if (v != d.currency) { if (vm.lines.any { it.priceCents > 0 }) sheet = "currency" else vm.edit { it.copy(currency = v) } } }, soft = true)
            }
            NField(stringResource(if (d.kind == DocKind.CREDIT_NOTE) R.string.credit_reason else R.string.notes), d.notes, { v -> vm.edit { it.copy(notes = v) } }, singleLine = false, minLines = 2, max = 1500, caps = KeyboardCapitalization.Sentences)
            if (d.kind != DocKind.CREDIT_NOTE) NField(stringResource(R.string.terms), d.terms, { v -> vm.edit { it.copy(terms = v) } }, singleLine = false, minLines = 2, max = 1500, caps = KeyboardCapitalization.Sentences)
            Text(stringResource(R.string.autosaved), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
        }
    }

    when (sheet) {
        "client" -> Sheet({ sheet = "" }, stringResource(R.string.pick_client)) {
            var query by rememberSaveable { mutableStateOf("") }
            if (clients.isNotEmpty()) SearchField(query, { query = it }, stringResource(R.string.search_clients))
            SecondaryButton(stringResource(R.string.client_new), { sheet = "newClient" }, icon = NIcons.Plus)
            Column { clients.search(query).take(60).forEach { c -> ClientItem(c) { vm.pickClient(c.client); sheet = "" } } }
        }
        "newClient" -> QuickClientSheet(vm.quickClient, { vm.createClient { sheet = "" } }) { sheet = "" }
        "catalog" -> Sheet({ sheet = "" }, stringResource(R.string.add_product)) {
            var query by rememberSaveable { mutableStateOf("") }
            SecondaryButton(stringResource(R.string.write_line), { sheet = ""; editing = -1 }, icon = NIcons.Edit)
            SearchField(query, { query = it }, stringResource(R.string.search_products))
            val key = Validation.nameKey(query)
            Column { catalog.filter { it.currency == d.currency && key in Validation.nameKey(it.name) }.take(80).forEach { p -> ProductItem(p) { vm.addProduct(p); sheet = "" } } }
        }
        "ncfType" -> PickSheet(stringResource(R.string.ncf_type), NcfType.forInvoices.map { it to ncfName(it) }, vm.ncfType, { t -> vm.edit { it.copy(ncfType = t.name) } }, { sheet = "" })
        "currency" -> ConfirmDialog(stringResource(R.string.currency_change), stringResource(R.string.currency_change_body), stringResource(R.string.change), {
            vm.edit { it.copy(currency = if (it.currency == Currency.DOP) Currency.USD else Currency.DOP) }; sheet = ""
        }, { sheet = "" })
        "discard" -> ConfirmDialog(stringResource(if (revision) R.string.discard_changes else R.string.discard_draft), stringResource(if (revision) R.string.discard_changes_body else R.string.discard_draft_body), stringResource(R.string.discard), { sheet = ""; vm.discard(onBack) }, { sheet = "" }, danger = true, dismiss = stringResource(R.string.keep_editing))
        "ncf" -> vm.willUseNcf?.let { type -> ConfirmDialog(stringResource(R.string.ncf_confirm_title), stringResource(R.string.ncf_confirm_body, ncfName(type)), stringResource(R.string.issue), { sheet = ""; issue() }, { sheet = "" }) }
    }
    editing?.let { i ->
        LineSheet(vm.lines.getOrNull(i), d.currency, settings!!.defaultTax, { editing = null }, { line, toCatalog -> vm.saveLine(i, line, toCatalog); editing = null }, if (i < 0) null else ({ vm.removeLine(i); editing = null }))
    }
}

@Composable
private fun TotalRow(label: String, value: String) = Row(Modifier.fillMaxWidth()) {
    Text(label, Modifier.weight(1f), color = N.colors.onTotalsSoft)
    Text(value, color = N.colors.onTotalsSoft)
}

@Composable
private fun LineItem(l: LineEntity, gross: Long, currency: Currency, onEdit: () -> Unit, onLess: () -> Unit, onMore: () -> Unit) {
    Divider()
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = stringResource(R.string.edit), onClick = onEdit).heightIn(min = 48.dp), Arrangement.Center) {
            Text(l.description, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.line_detail, Money.format(l.priceCents, currency), Money.plain(gross)), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal), color = N.colors.textSoft)
            val extra = listOfNotNull(
                if (l.discountValue > 0) stringResource(R.string.discount) + " " + if (l.discountType == DiscountType.PERCENT) Percent.format(l.discountValue) + "%" else Money.plain(l.discountValue) else null,
                if (l.taxRate != TaxRate.ITBIS18) taxName(l.taxRate) else null,
            )
            if (extra.isNotEmpty()) Text(extra.joinToString(" · "), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal), color = N.colors.textSoft)
        }
        Row(Modifier.border(1.dp, N.colors.fieldLine, RoundedCornerShape(10.dp)), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(NIcons.Minus, stringResource(R.string.a11y_less, l.description), onLess, tint = N.colors.action, enabled = l.qtyMilli > Quantity.ONE)
            Text(Quantity.format(l.qtyMilli), Modifier.widthIn(min = 18.dp), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            IconBtn(NIcons.Plus, stringResource(R.string.a11y_more, l.description), onMore, tint = N.colors.action)
        }
    }
}

@Composable
private fun DiscountField(label: String, value: Discount, currency: Currency, onChange: (Discount) -> Unit) {
    fun show(d: Discount) = if (d.value == 0L) "" else if (d.type == DiscountType.PERCENT) Percent.format(d.value) else Money.plain(d.value)
    var text by rememberSaveable { mutableStateOf(show(value)) }
    fun parse(t: String, type: DiscountType) = if (t.isBlank()) 0L else if (type == DiscountType.PERCENT) Percent.parse(t) else Money.parse(t)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
        NField(label, text, { text = it; onChange(value.copy(value = parse(it, value.type) ?: 0)) }, Modifier.weight(1f), placeholder = "0", keyboard = KeyboardType.Decimal, max = 15,
            error = if (parse(text, value.type) == null) stringResource(R.string.err_discount) else null)
        Segmented(listOf(DiscountType.PERCENT to "%", DiscountType.AMOUNT to currency.symbol), value.type, { t -> onChange(Discount(t, parse(text, t) ?: 0)) }, Modifier.weight(0.8f), soft = true)
    }
}

@Composable
private fun LineSheet(line: LineEntity?, currency: Currency, defaultTax: TaxRate, onDismiss: () -> Unit, onSave: (LineEntity, Boolean) -> Unit, onDelete: (() -> Unit)?) {
    var text by rememberSaveable { mutableStateOf(line?.description.orEmpty()) }
    var qty by rememberSaveable { mutableStateOf(Quantity.format(line?.qtyMilli ?: Quantity.ONE)) }
    var price by rememberSaveable { mutableStateOf(line?.let { Money.plain(it.priceCents) }.orEmpty()) }
    var tax by rememberSaveable { mutableStateOf(line?.taxRate ?: defaultTax) }
    var discountType by rememberSaveable { mutableStateOf(line?.discountType ?: DiscountType.PERCENT) }
    var discountValue by rememberSaveable { mutableStateOf(line?.discountValue ?: 0L) }
    var toCatalog by rememberSaveable { mutableStateOf(false) }
    var tried by rememberSaveable { mutableStateOf(false) }
    val q = Quantity.parse(qty)
    val p = Money.parse(price)
    Sheet(onDismiss, stringResource(if (line == null) R.string.add_product else R.string.edit_line)) {
        NField(stringResource(R.string.description), text, { text = it }, max = 600, singleLine = false, caps = KeyboardCapitalization.Sentences, error = if (tried && text.isBlank()) stringResource(R.string.err_required) else null)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NField(stringResource(R.string.quantity), qty, { qty = it }, Modifier.weight(0.7f), keyboard = KeyboardType.Decimal, max = 12, error = if (tried && q == null) stringResource(R.string.err_quantity) else null)
            NField(stringResource(R.string.price_in, currency.symbol), price, { price = it }, Modifier.weight(1.3f), keyboard = KeyboardType.Decimal, max = 17, placeholder = "0.00", error = if (tried && p == null) stringResource(R.string.err_price) else null)
        }
        Column {
            Text(stringResource(R.string.itbis), Modifier.padding(bottom = 5.dp), style = MaterialTheme.typography.titleSmall)
            Segmented(TaxRate.entries.map { it to taxName(it) }, tax, { tax = it })
        }
        DiscountField(stringResource(R.string.discount), Discount(discountType, discountValue), currency) { discountType = it.type; discountValue = it.value }
        if (line == null) SwitchRow(stringResource(R.string.save_to_catalog), toCatalog, { toCatalog = it }, divider = false)
        if (q != null && p != null) {
            val gross = Money.mulDiv(q, p, Quantity.ONE)
            Amount(stringResource(R.string.amount), Money.format(gross - Discount(discountType, discountValue).of(gross), currency), true)
        }
        PrimaryButton(stringResource(if (line == null) R.string.add else R.string.save), {
            tried = true
            if (text.isNotBlank() && q != null && p != null) onSave(
                (line ?: LineEntity(documentId = 0, position = 0, description = "", qtyMilli = 0, priceCents = 0, taxRate = tax)).copy(
                    description = text.trim(), qtyMilli = q, priceCents = p, taxRate = tax, discountType = discountType, discountValue = discountValue,
                ), toCatalog,
            )
        })
        if (onDelete != null) LinkButton(stringResource(R.string.delete_line), onDelete, color = N.colors.danger, icon = NIcons.Delete)
    }
}
