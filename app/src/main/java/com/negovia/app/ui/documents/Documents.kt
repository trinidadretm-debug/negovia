package com.negovia.app.ui.documents

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import com.negovia.app.data.FileStore
import com.negovia.app.ui.common.listState
import com.negovia.app.ui.common.listCells
import com.negovia.app.ui.common.filtered
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.data.DocumentRepository
import com.negovia.app.data.PaymentRepository
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.DocumentEntity
import com.negovia.app.data.db.DocumentRow
import com.negovia.app.data.db.PaymentRow
import com.negovia.app.domain.Currency
import com.negovia.app.domain.DocKind
import com.negovia.app.domain.DocStatus
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.FiscalMode
import com.negovia.app.domain.Money
import com.negovia.app.domain.NcfType
import com.negovia.app.domain.Numbering
import com.negovia.app.domain.Quantity
import com.negovia.app.domain.StoredStatus
import com.negovia.app.domain.TaxRate
import com.negovia.app.domain.Validation
import com.negovia.app.i18n.methodName
import com.negovia.app.ui.Route
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.BigAmount
import com.negovia.app.ui.common.Chip
import com.negovia.app.ui.common.ConfirmDialog
import com.negovia.app.ui.common.Divider
import com.negovia.app.ui.common.EmptyState
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.IconBtn
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.MenuRow
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.Notice
import com.negovia.app.ui.common.PickSheet
import com.negovia.app.ui.common.PillButton
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.SearchField
import com.negovia.app.ui.common.SecondaryButton
import com.negovia.app.ui.common.SectionTitle
import com.negovia.app.ui.common.Sheet
import com.negovia.app.ui.common.dates
import com.negovia.app.ui.common.textRes
import com.negovia.app.ui.settings.taxName
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@Composable
fun kindName(kind: DocKind) = stringResource(when (kind) { DocKind.INVOICE -> R.string.invoice; DocKind.QUOTE -> R.string.quote; DocKind.CREDIT_NOTE -> R.string.credit_note })

@Composable
fun statusName(status: DocStatus, kind: DocKind): String = stringResource(when (status) {
    DocStatus.DRAFT -> R.string.st_draft
    DocStatus.SENT -> R.string.st_sent
    DocStatus.ACCEPTED -> R.string.st_accepted
    DocStatus.REJECTED -> R.string.st_rejected
    DocStatus.EXPIRED -> R.string.st_expired
    DocStatus.PENDING -> R.string.st_pending
    DocStatus.PARTIAL -> R.string.st_partial
    DocStatus.PAID -> R.string.st_paid
    DocStatus.OVERDUE -> R.string.st_overdue
    DocStatus.VOID -> R.string.st_void
    DocStatus.ISSUED -> R.string.st_issued
})

@Composable
fun StatusTag(status: DocStatus, kind: DocKind) {
    val (bg, ink) = when (status) {
        DocStatus.PENDING, DocStatus.PARTIAL -> Color(0xFFFBDCC9) to Color(0xFF7A2B08)
        DocStatus.OVERDUE, DocStatus.EXPIRED -> Color(0xFFA33A0C) to Color.White
        DocStatus.PAID -> Color(0xFF8AD2FF) to Color(0xFF0E1E2E)
        DocStatus.ACCEPTED -> Color(0xFF0B69B7) to Color.White
        else -> Color(0xFFE3EBF2) to Color(0xFF0E1E2E)
    }
    Box(Modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(horizontal = 9.dp, vertical = 2.dp)) {
        Text(statusName(status, kind), style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1)
    }
}

@Composable
fun DocumentItem(row: DocumentRow, showClient: Boolean = true, onClick: () -> Unit) {
    val d = row.doc
    val status = row.status()
    val number = d.number?.let(Numbering::format)
    val title = kindName(d.kind) + (number?.let { " $it" } ?: "")
    val date = when {
        d.dueDate != null && d.kind == DocKind.INVOICE && status == DocStatus.OVERDUE -> stringResource(R.string.expired_on, dates().short(d.dueDate))
        d.dueDate != null && d.kind == DocKind.INVOICE && row.balance.pending > 0 && d.number != null -> stringResource(R.string.due_on, dates().short(d.dueDate))
        else -> dates().short(d.issueDate)
    }
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 68.dp).padding(vertical = 11.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (showClient) d.clientName.ifBlank { stringResource(R.string.no_client) } else title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (showClient) "$title · $date" else date, style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(if (d.currency == Currency.USD) Money.format(d.totalCents, d.currency) else Money.plain(d.totalCents), fontSize = MaterialTheme.typography.titleMedium.fontSize, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            StatusTag(status, d.kind)
        }
    }
    Divider()
}

@HiltViewModel
class DocumentsViewModel @Inject constructor(state: SavedStateHandle, repo: DocumentRepository, messages: Messages) : BaseViewModel(messages) {
    val receivables = state.get<Boolean>("receivables") ?: false
    val rows = repo.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

@Composable
fun DocumentsScreen(go: (Route) -> Unit, vm: DocumentsViewModel = hiltViewModel()) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(if (vm.receivables) DocKind.INVOICE else null) }
    var status by rememberSaveable { mutableStateOf<DocStatus?>(null) }
    var open by rememberSaveable { mutableStateOf(vm.receivables) }
    var picking by rememberSaveable { mutableStateOf(false) }
    NScreen(stringResource(R.string.documents), scroll = false, actions = {
        IconBtn(NIcons.Scan, stringResource(R.string.scan_receipt), { go(Route.Scanner) }, tint = N.colors.action)
        PillButton(stringResource(R.string.create), { go(Route.Editor()) }, Modifier.padding(end = 8.dp), icon = NIcons.Plus)
    }) {
        val all = rows
        if (all == null) { LoadingState(); return@NScreen }
        if (all.isEmpty()) {
            EmptyState(stringResource(R.string.no_documents), stringResource(R.string.no_documents_body), NIcons.Docs, action = stringResource(R.string.create_document), onAction = { go(Route.Editor()) })
            return@NScreen
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), Arrangement.spacedBy(10.dp)) {
            SearchField(query, { query = it }, stringResource(R.string.search_documents))
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Chip(stringResource(R.string.all), kind == null && !open, { kind = null; open = false })
                Chip(stringResource(R.string.invoices), kind == DocKind.INVOICE && !open, { kind = DocKind.INVOICE; open = false })
                Chip(stringResource(R.string.quotes), kind == DocKind.QUOTE, { kind = DocKind.QUOTE; open = false })
                Chip(stringResource(R.string.receivable), open, { open = true; kind = DocKind.INVOICE; status = null })
                Chip(status?.let { statusName(it, DocKind.INVOICE) } ?: stringResource(R.string.status), status != null, { picking = true }, icon = NIcons.Down)
                if (all.any { it.doc.kind == DocKind.CREDIT_NOTE }) Chip(stringResource(R.string.credit_notes), kind == DocKind.CREDIT_NOTE, { kind = DocKind.CREDIT_NOTE; open = false })
            }
        }
        val key = Validation.nameKey(query)
        val shown = filtered(all, key, kind, status, open) { r ->
            (kind == null || r.doc.kind == kind) && (status == null || r.status() == status) &&
                (!open || (r.doc.status == StoredStatus.ISSUED && r.balance.pending > 0)) &&
                (key.isEmpty() || key in Validation.nameKey(r.doc.clientName) || key in r.doc.number?.let(Numbering::format).orEmpty() || key in r.doc.ncf.orEmpty().lowercase())
        } ?: return@NScreen
        if (shown.isEmpty()) EmptyState(stringResource(R.string.no_results), stringResource(R.string.no_results_body), NIcons.Search)
        LazyVerticalGrid(listCells(), Modifier.fillMaxSize(), listState(shown, key, kind, status, open), horizontalArrangement = Arrangement.spacedBy(28.dp), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 16.dp)) {
            items(shown, { it.doc.id }) { r -> DocumentItem(r) { go(if (r.doc.number == null) Route.Editor(r.doc.id) else Route.Document(r.doc.id)) } }
        }
    }
    if (picking) PickSheet(
        stringResource(R.string.status),
        listOf<Pair<DocStatus?, String>>(null to stringResource(R.string.all)) + DocStatus.entries.map { it to statusName(it, DocKind.INVOICE) },
        status, { status = it }, { picking = false },
    )
}

// ---- Detalle ----

@HiltViewModel
class DocumentViewModel @Inject constructor(
    state: SavedStateHandle, private val repo: DocumentRepository, private val payments: PaymentRepository, settings: SettingsRepository,
    private val files: FileStore, messages: Messages,
) : BaseViewModel(messages) {
    val id = state.get<Long>("id") ?: 0L
    val row = repo.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val lines = repo.observeLines(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val related = repo.observeRelated(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val paid = payments.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val fiscal = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    var origin by mutableStateOf<DocumentEntity?>(null)
        private set
    var editProblem by mutableStateOf<ErrorCode?>(null)
        private set
    var busy by mutableStateOf(false)
        private set

    /** El documento ya no existe: la pantalla se cierra sola, también si se llegó a ella por un enlace viejo. */
    var gone by mutableStateOf(false)
        private set

    init { launch { repo.observe(id).first { it == null }; gone = true } }
    fun refresh() = launch {
        val doc = repo.get(id) ?: return@launch
        origin = doc.relatedId?.let { repo.get(it) }
        editProblem = repo.editProblem(id)
    }

    private fun once(block: suspend () -> Unit) { if (busy) return; busy = true; launch { try { block() } finally { busy = false } } }
    fun edit(go: (Long) -> Unit) = once { go(repo.startEdit(id)) }
    fun duplicate(go: (Long) -> Unit) = once { go(repo.duplicate(id)) }
    fun creditNote(go: (Long) -> Unit) = once { go(repo.startCreditNote(id)) }
    fun setStatus(s: StoredStatus) = once { repo.setQuoteStatus(id, s); refresh() }
    fun void() = once { repo.void(id); messages.show(R.string.doc_voided); refresh() }
    fun askDelete(ask: () -> Unit) = once { repo.deleteProblem(id)?.let(messages::error) ?: ask() }
    fun delete() = once {
        val signature = repo.delete(id)
        messages.show(R.string.doc_deleted)
        signature?.let { withContext(Dispatchers.IO) { files.file(it).delete() } }
    }
    fun voidPayment(paymentId: Long) = once { payments.void(paymentId); messages.show(R.string.payment_voided) }

    /** Un toque: la cotización aceptada pasa a factura emitida y pendiente de cobro. */
    fun convert(toInvoice: (Long) -> Unit, toDraft: (Long) -> Unit) = once {
        val result = repo.convertToInvoice(id)
        if (result.problem == null) { messages.show(R.string.converted); toInvoice(result.invoiceId) }
        else { messages.error(result.problem); toDraft(result.invoiceId) }
    }
}

@Composable
fun DocumentScreen(onBack: () -> Unit, go: (Route) -> Unit, vm: DocumentViewModel = hiltViewModel()) {
    val row by vm.row.collectAsStateWithLifecycle()
    val lines by vm.lines.collectAsStateWithLifecycle()
    val related by vm.related.collectAsStateWithLifecycle()
    val payments by vm.paid.collectAsStateWithLifecycle()
    val settings by vm.fiscal.collectAsStateWithLifecycle()
    var menu by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf("") }
    var voiding by rememberSaveable { mutableStateOf<Long?>(null) }
    val r = row
    androidx.compose.runtime.LaunchedEffect(r, payments.size) { vm.refresh() }
    androidx.compose.runtime.LaunchedEffect(vm.gone) { if (vm.gone) onBack() }
    if (r == null) { NScreen("", onBack) { LoadingState() }; return }
    val d = r.doc
    val status = r.status()
    val balance = r.balance
    val number = d.number?.let(Numbering::format).orEmpty()
    val canPay = d.kind == DocKind.INVOICE && d.status == StoredStatus.ISSUED && balance.pending > 0
    val invoice = related.firstOrNull { it.doc.kind == DocKind.INVOICE && it.doc.status != StoredStatus.VOID }
    val canConvert = d.kind == DocKind.QUOTE && d.status == StoredStatus.ACCEPTED && invoice?.doc?.number == null
    val openQuote = d.kind == DocKind.QUOTE && status in listOf(DocStatus.DRAFT, DocStatus.SENT, DocStatus.EXPIRED)
    fun convert() = vm.convert({ go(Route.Document(it)) }, { go(Route.Editor(it)) })

    NScreen("${kindName(d.kind)} $number", onBack, actions = {
        IconBtn(NIcons.More, stringResource(R.string.options), { menu = true })
    }, footer = {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp), Arrangement.spacedBy(10.dp)) {
            when {
                canPay -> PrimaryButton(stringResource(R.string.register_payment), { go(Route.Payment(d.id)) }, icon = NIcons.Money)
                canConvert -> PrimaryButton(stringResource(R.string.convert), { if (settings?.fiscalMode == FiscalMode.NCF) confirm = "convert" else convert() }, icon = NIcons.Swap, loading = vm.busy)
                openQuote -> PrimaryButton(stringResource(R.string.accept_quote), { confirm = "accept" }, icon = NIcons.Check)
            }
            SecondaryButton(stringResource(R.string.view_send), { go(Route.Send(d.id)) }, icon = NIcons.Share)
        }
    }) {
        FormColumn {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(N.colors.band).padding(16.dp), Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(d.clientName, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = N.colors.onBand)
                    StatusTag(status, d.kind)
                }
                BigAmount(Money.format(d.totalCents, d.currency), size = 34, color = N.colors.onBand)
                val dates = dates()
                val second = when (d.kind) {
                    DocKind.INVOICE -> d.dueDate?.let { stringResource(R.string.due_long, dates.medium(it)) } ?: stringResource(R.string.no_due)
                    DocKind.QUOTE -> d.dueDate?.let { stringResource(R.string.valid_until, dates.medium(it)) }
                    DocKind.CREDIT_NOTE -> null
                }
                Text(listOfNotNull(dates.medium(d.issueDate), second).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = N.colors.onBand)
                if (d.ncf != null) Text(stringResource(R.string.ncf_value, d.ncf), style = MaterialTheme.typography.titleSmall, color = N.colors.onBand)
            }
            if (d.kind == DocKind.INVOICE && d.status == StoredStatus.ISSUED && (balance.paid > 0 || balance.credited > 0)) Column {
                Amount(stringResource(R.string.paid_amount), Money.format(balance.paid, d.currency))
                if (balance.credited > 0) Amount(stringResource(R.string.credited), Money.format(balance.credited, d.currency))
                if (balance.inFavor > 0) Amount(stringResource(R.string.in_favor), Money.format(balance.inFavor, d.currency), true)
                else Amount(stringResource(R.string.balance_due), Money.format(balance.pending, d.currency), true)
            }
            if (d.kind == DocKind.QUOTE && d.status == StoredStatus.DRAFT) Notice(stringResource(R.string.quote_not_sent), icon = NIcons.Share)
            if (d.signaturePath != null && d.signedAt != null) Notice(stringResource(R.string.signed_on, dates().dateTime(d.signedAt)), icon = NIcons.Pen)

            vm.origin?.let { o -> LinkedDoc(stringResource(if (d.kind == DocKind.CREDIT_NOTE) R.string.corrects else R.string.from_quote), o) { go(Route.Document(o.id)) } }
            related.filter { it.doc.status != StoredStatus.DRAFT || it.doc.number != null || it.doc.kind == DocKind.INVOICE }.forEach { x ->
                LinkedDoc(stringResource(R.string.linked_document), x.doc) { go(if (x.doc.number == null) Route.Editor(x.doc.id) else Route.Document(x.doc.id)) }
            }

            Column {
                SectionTitle(stringResource(R.string.products))
                lines.forEach { l ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(l.description, fontWeight = FontWeight.SemiBold)
                            Text("${Quantity.format(l.qtyMilli)} × ${Money.plain(l.priceCents)} · ${taxName(l.taxRate)}", style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
                        }
                        Text(Money.plain(l.grossCents), fontWeight = FontWeight.Bold)
                    }
                    Divider()
                }
                Amount(stringResource(R.string.subtotal), Money.plain(d.subtotalCents))
                if (d.discountCents > 0) Amount(stringResource(R.string.discount), Money.plain(-d.discountCents))
                TaxRate.entries.filter { rate -> rate != TaxRate.EXEMPT && lines.any { it.taxRate == rate } }.forEach { rate -> Amount(taxName(rate), Money.plain(lines.filter { it.taxRate == rate }.sumOf { it.taxCents })) }
                Amount(stringResource(R.string.total), Money.format(d.totalCents, d.currency), true)
            }
            if (d.notes.isNotBlank()) Column { SectionTitle(stringResource(R.string.notes)); Text(d.notes) }
            if (d.terms.isNotBlank()) Column { SectionTitle(stringResource(R.string.terms)); Text(d.terms) }
            if (payments.isNotEmpty()) Column {
                SectionTitle(stringResource(R.string.payments))
                payments.forEach { p -> PaymentItem(p, d.currency, { p.receipt?.let { go(Route.Receipt(it.id)) } }) { voiding = p.payment.id } }
            }
        }
    }

    if (menu) Sheet({ menu = false }, "${kindName(d.kind)} $number") {
        Column {
            fun act(block: () -> Unit) { menu = false; block() }
            val problem = vm.editProblem
            if (d.kind != DocKind.CREDIT_NOTE && problem == null) MenuRow(NIcons.Edit, stringResource(R.string.edit), { act { if (d.status == StoredStatus.ACCEPTED || d.status == StoredStatus.SENT) confirm = "edit" else vm.edit { go(Route.Editor(it)) } } })
            if (problem != null && d.kind == DocKind.INVOICE && d.status != StoredStatus.VOID) Text(stringResource(problem.textRes), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
            MenuRow(NIcons.Copy, stringResource(R.string.duplicate), { act { vm.duplicate { go(Route.Editor(it)) } } })
            if (d.kind == DocKind.QUOTE && d.status != StoredStatus.VOID && invoice == null) {
                MenuRow(NIcons.Pen, stringResource(R.string.sign_quote), { act { go(Route.Sign(d.id)) } })
                if (d.status != StoredStatus.REJECTED) MenuRow(NIcons.Close, stringResource(R.string.reject_quote), { act { vm.setStatus(StoredStatus.REJECTED) } })
                if (d.status == StoredStatus.REJECTED || d.status == StoredStatus.ACCEPTED) MenuRow(NIcons.Back, stringResource(R.string.reopen_quote), { act { vm.setStatus(StoredStatus.SENT) } })
            }
            if (d.kind == DocKind.INVOICE && d.status == StoredStatus.ISSUED && balance.credited < balance.total) MenuRow(NIcons.Minus, stringResource(R.string.make_credit_note), { act { vm.creditNote { go(Route.Editor(it)) } } })
            if (d.status != StoredStatus.VOID) MenuRow(NIcons.Void, stringResource(R.string.void_doc), { act { confirm = "void" } }, color = N.colors.danger)
            else if (d.ncf == null) MenuRow(NIcons.Delete, stringResource(R.string.delete), { act { vm.askDelete { confirm = "delete" } } }, color = N.colors.danger)
        }
    }
    when (confirm) {
        "void" -> ConfirmDialog(stringResource(R.string.void_title), stringResource(if (d.ncf != null) R.string.void_body_ncf else R.string.void_body), stringResource(R.string.void_doc), { confirm = ""; vm.void() }, { confirm = "" }, danger = true)
        "delete" -> ConfirmDialog(
            stringResource(R.string.delete_doc_title, "${kindName(d.kind)} $number"), stringResource(if (payments.isEmpty()) R.string.delete_doc_body else R.string.delete_doc_body_payments),
            stringResource(R.string.delete), { confirm = ""; vm.delete() }, { confirm = "" }, danger = true,
        )
        "convert" -> ConfirmDialog(stringResource(R.string.convert), stringResource(R.string.convert_ncf_body), stringResource(R.string.convert_short), { confirm = ""; convert() }, { confirm = "" })
        "accept" -> ConfirmDialog(stringResource(R.string.accept_quote), stringResource(R.string.accept_body), stringResource(R.string.accept_quote_short), { confirm = ""; vm.setStatus(StoredStatus.ACCEPTED) }, { confirm = "" })
        "edit" -> ConfirmDialog(stringResource(R.string.edit_quote_title), stringResource(R.string.edit_quote_body), stringResource(R.string.edit), { confirm = ""; vm.edit { go(Route.Editor(it)) } }, { confirm = "" })
    }
    voiding?.let { p -> ConfirmDialog(stringResource(R.string.void_payment), stringResource(R.string.void_payment_body), stringResource(R.string.void_payment_short), { voiding = null; vm.voidPayment(p) }, { voiding = null }, danger = true) }
}

@Composable
fun Amount(label: String, value: String, strong: Boolean = false) = Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
    Text(label, Modifier.weight(1f), fontWeight = if (strong) FontWeight.ExtraBold else FontWeight.Normal)
    Text(value, fontWeight = if (strong) FontWeight.ExtraBold else FontWeight.SemiBold)
}

@Composable
private fun LinkedDoc(label: String, d: DocumentEntity, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(N.colors.surface).clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
        Text(kindName(d.kind) + " " + (d.number?.let(Numbering::format) ?: stringResource(R.string.st_draft)), fontWeight = FontWeight.Bold)
    }
    Text(Money.format(d.totalCents, d.currency), fontWeight = FontWeight.SemiBold)
    androidx.compose.material3.Icon(NIcons.Next, null, Modifier.padding(2.dp), tint = N.colors.action)
}

@Composable
private fun PaymentItem(p: PaymentRow, currency: Currency, onReceipt: () -> Unit, onVoid: () -> Unit) {
    val voided = p.payment.voidedAt != null
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onReceipt).heightIn(min = 60.dp).padding(vertical = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(Money.format(p.payment.amountCents, currency), fontWeight = FontWeight.Bold, color = if (voided) N.colors.textSoft else N.colors.text)
            val method = androidx.compose.ui.platform.LocalResources.current.methodName(p.method)
            Text(listOfNotNull(p.receipt?.let { Numbering.receipt(it.number) }, dates().short(p.payment.date), method, if (voided) stringResource(R.string.voided_m) else null).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
        }
        if (!voided) IconBtn(NIcons.Void, stringResource(R.string.void_payment_short), onVoid, tint = N.colors.danger)
        IconBtn(NIcons.Print, stringResource(R.string.view_receipt), onReceipt, tint = N.colors.action)
    }
    Divider()
}

@Composable
fun ncfName(type: NcfType): String = stringResource(when (type) {
    NcfType.B01 -> R.string.ncf_b01; NcfType.B02 -> R.string.ncf_b02; NcfType.B04 -> R.string.ncf_b04
    NcfType.B14 -> R.string.ncf_b14; NcfType.B15 -> R.string.ncf_b15; NcfType.B16 -> R.string.ncf_b16
})
