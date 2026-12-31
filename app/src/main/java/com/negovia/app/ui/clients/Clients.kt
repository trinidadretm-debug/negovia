package com.negovia.app.ui.clients

import com.negovia.app.ui.common.listState
import com.negovia.app.ui.common.listCells
import androidx.compose.runtime.remember
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.data.ClientRepository
import com.negovia.app.data.DocumentRepository
import com.negovia.app.data.db.ClientEntity
import com.negovia.app.data.db.ClientRow
import com.negovia.app.domain.Currency
import com.negovia.app.domain.Money
import com.negovia.app.domain.Validation
import com.negovia.app.i18n.EN
import com.negovia.app.i18n.ES
import com.negovia.app.ui.Route
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.ConfirmDialog
import com.negovia.app.ui.common.Divider
import com.negovia.app.ui.common.EmptyState
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.IconBtn
import com.negovia.app.ui.common.LinkButton
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NField
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.PillButton
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.SearchField
import com.negovia.app.ui.common.SectionTitle
import com.negovia.app.ui.common.Segmented
import com.negovia.app.ui.common.Sheet
import com.negovia.app.ui.documents.DocumentItem
import com.negovia.app.ui.settings.initials
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ClientsViewModel @Inject constructor(private val repo: ClientRepository, messages: Messages) : BaseViewModel(messages) {
    val rows = repo.observeRows().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

fun List<ClientRow>.search(query: String): List<ClientRow> {
    val key = Validation.nameKey(query)
    val digits = query.filter { it.isDigit() }
    return if (key.isEmpty()) this else filter { r ->
        val c = r.client
        key in Validation.nameKey(c.name) || key in c.email.lowercase() ||
            (digits.isNotEmpty() && (digits in c.taxId.filter { it.isDigit() } || digits in c.phone.filter { it.isDigit() }))
    }
}

@Composable
fun ClientsScreen(go: (Route) -> Unit, vm: ClientsViewModel = hiltViewModel()) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    NScreen(stringResource(R.string.clients), scroll = false, actions = { PillButton(stringResource(R.string.add), { go(Route.ClientEdit()) }, Modifier.padding(end = 8.dp), icon = NIcons.Plus) }) {
        val all = rows
        if (all == null) { LoadingState(); return@NScreen }
        if (all.all { it.client.generic }) {
            Column(Modifier.padding(horizontal = 20.dp)) { all.forEach { ClientItem(it) { go(Route.ClientDetail(it.client.id)) } } }
            EmptyState(stringResource(R.string.no_clients), stringResource(R.string.no_clients_body), NIcons.Person, action = stringResource(R.string.add_client), onAction = { go(Route.ClientEdit()) })
            return@NScreen
        }
        SearchField(query, { query = it }, stringResource(R.string.search_clients), Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        val shown = remember(all, query) { all.search(query) }
        if (shown.isEmpty()) EmptyState(stringResource(R.string.no_results), stringResource(R.string.no_results_body), NIcons.Search)
        LazyVerticalGrid(listCells(), Modifier.fillMaxSize(), listState(shown, query), horizontalArrangement = Arrangement.spacedBy(28.dp), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
            items(shown, { it.client.id }) { ClientItem(it) { go(Route.ClientDetail(it.client.id)) } }
        }
    }
}

@Composable
fun ClientItem(row: ClientRow, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 68.dp).padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        ClientMark(row.client.name)
        Column(Modifier.weight(1f)) {
            Text(row.client.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val detail = row.client.phone.ifBlank { row.client.taxId }.ifBlank { row.client.email }.ifBlank { if (row.client.generic) stringResource(R.string.walk_in_detail) else "" }
            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft, maxLines = 1)
        }
        Debt(row)
    }
    Divider()
}

@Composable
fun ClientMark(name: String) = Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF0B69B7)), Alignment.Center) {
    Text(initials(name), fontWeight = FontWeight.ExtraBold, color = Color.White)
}

@Composable
private fun Debt(row: ClientRow) = Column(horizontalAlignment = Alignment.End) {
    val owes = row.debtDop > 0 || row.debtUsd > 0
    Text(stringResource(if (owes) R.string.owes else R.string.up_to_date), style = MaterialTheme.typography.labelMedium, color = N.colors.textSoft)
    if (row.debtDop > 0) Text(Money.plain(row.debtDop), fontWeight = FontWeight.ExtraBold, color = N.colors.expenseText)
    if (row.debtUsd > 0) Text(Money.format(row.debtUsd, Currency.USD), fontWeight = FontWeight.ExtraBold, color = N.colors.expenseText)
}

// ---- Editar ----

@HiltViewModel
class ClientEditViewModel @Inject constructor(private val state: SavedStateHandle, private val repo: ClientRepository, messages: Messages) : BaseViewModel(messages) {
    private val id = state.get<Long>("id") ?: 0L
    val form = ClientForm()
    private var saved = ClientEntity(name = "")
    var ready by mutableStateOf(id == 0L)
        private set
    val dirty get() = ready && form.value.copy(id = saved.id) != saved
    init { if (id != 0L) launch { repo.get(id)?.let { saved = it; form.value = it }; ready = true } }

    fun save(done: (Long) -> Unit) {
        if (!form.check()) return
        launch {
            val saved = repo.save(form.clean())
            messages.show(R.string.client_saved)
            done(saved)
        }
    }
    fun remove(done: () -> Unit) = launch { repo.remove(id); messages.show(R.string.client_removed); done() }
}

/** Estado y validación del formulario, compartidos con el alta rápida desde el editor. */
class ClientForm {
    var value by mutableStateOf(ClientEntity(name = ""))
    var tried by mutableStateOf(false)
    val badTaxId get() = value.taxId.isNotBlank() && !Validation.isTaxId(value.taxId)
    val badPhone get() = value.phone.isNotBlank() && !Validation.isPhone(value.phone)
    val badEmail get() = value.email.isNotBlank() && !Validation.isEmail(value.email)
    fun check(): Boolean { tried = true; return value.name.isNotBlank() && !badTaxId && !badPhone && !badEmail }
    fun clean() = value.copy(
        name = value.name.trim(), taxId = Validation.formatTaxId(value.taxId), phone = Validation.formatPhone(value.phone),
        email = value.email.trim(), address = value.address.trim(),
    )
}

@Composable
fun ClientFields(form: ClientForm) {
    val c = form.value
    val badPhone = stringResource(R.string.err_phone)
    NField(stringResource(R.string.name), c.name, { form.value = c.copy(name = it) }, max = 80, caps = KeyboardCapitalization.Words, error = if (form.tried && c.name.isBlank()) stringResource(R.string.err_name_empty) else null)
    NField(stringResource(R.string.tax_id), c.taxId, { form.value = c.copy(taxId = it) }, max = 14, keyboard = KeyboardType.Phone, helper = stringResource(R.string.client_tax_hint), error = if (form.tried && form.badTaxId) stringResource(R.string.err_tax_id) else null)
    NField(stringResource(R.string.phone_whatsapp), c.phone, { form.value = c.copy(phone = it) }, max = 20, keyboard = KeyboardType.Phone, error = if (form.tried && form.badPhone) badPhone else null)
    NField(stringResource(R.string.email), c.email, { form.value = c.copy(email = it) }, max = 120, keyboard = KeyboardType.Email, error = if (form.tried && form.badEmail) stringResource(R.string.err_email) else null)
    NField(stringResource(R.string.address), c.address, { form.value = c.copy(address = it) }, max = 160, caps = KeyboardCapitalization.Sentences, singleLine = false)
    Column {
        SectionTitle(stringResource(R.string.client_language), Modifier.padding(bottom = 6.dp))
        Segmented(listOf(ES to stringResource(R.string.lang_es), EN to stringResource(R.string.lang_en)), c.language, { form.value = c.copy(language = it) })
    }
}

@Composable
fun ClientEditScreen(onBack: () -> Unit, onSaved: (id: Long, isNew: Boolean) -> Unit, onRemoved: () -> Unit, vm: ClientEditViewModel = hiltViewModel()) {
    var removing by rememberSaveable { mutableStateOf(false) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val isNew = vm.form.value.id == 0L
    BackHandler(vm.dirty) { leaving = true }
    NScreen(
        stringResource(if (isNew) R.string.client_new else R.string.client_edit), { if (vm.dirty) leaving = true else onBack() },
        actions = { if (!isNew && !vm.form.value.generic) IconBtn(NIcons.Delete, stringResource(R.string.delete), { removing = true }, tint = N.colors.danger) },
        footer = { Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp)) { PrimaryButton(stringResource(R.string.client_save), { vm.save { onSaved(it, isNew) } }) } },
    ) { if (vm.ready) FormColumn { ClientFields(vm.form) } else LoadingState() }
    if (removing) ConfirmDialog(stringResource(R.string.client_delete), stringResource(R.string.client_delete_body), stringResource(R.string.delete), { vm.remove(onRemoved) }, { removing = false }, danger = true)
    if (leaving) ConfirmDialog(stringResource(R.string.discard_title), stringResource(R.string.discard_body), stringResource(R.string.discard), onBack, { leaving = false }, danger = true, dismiss = stringResource(R.string.keep_editing))
}

/** Alta rápida sin salir del documento que se está escribiendo. */
@Composable
fun QuickClientSheet(form: ClientForm, onSave: () -> Unit, onDismiss: () -> Unit) = Sheet(onDismiss, stringResource(R.string.client_new)) {
    ClientFields(form)
    PrimaryButton(stringResource(R.string.client_save), onSave)
}

// ---- Detalle ----

@HiltViewModel
class ClientDetailViewModel @Inject constructor(state: SavedStateHandle, repo: ClientRepository, docs: DocumentRepository, messages: Messages) : BaseViewModel(messages) {
    private val id = state.get<Long>("id") ?: 0L
    val client = repo.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val documents = docs.observeByClient(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

@Composable
fun ClientDetailScreen(onBack: () -> Unit, go: (Route) -> Unit, vm: ClientDetailViewModel = hiltViewModel()) {
    val client by vm.client.collectAsStateWithLifecycle()
    val documents by vm.documents.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val c = client
    fun open(intent: Intent) { runCatching { context.startActivity(intent) } }
    NScreen(c?.name.orEmpty(), onBack, actions = { if (c != null) IconBtn(NIcons.Edit, stringResource(R.string.edit), { go(Route.ClientEdit(c.id)) }) }, footer = if (c == null) null else ({
        Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp)) { PrimaryButton(stringResource(R.string.create_document), { go(Route.Editor(clientId = c.id)) }, icon = NIcons.Plus) }
    })) {
        val docs = documents
        if (c == null || docs == null) { LoadingState(); return@NScreen }
        FormColumn {
            val debts = Currency.entries.map { cur -> cur to docs.filter { it.doc.kind == com.negovia.app.domain.DocKind.INVOICE && it.doc.status == com.negovia.app.domain.StoredStatus.ISSUED && it.doc.currency == cur }.sumOf { it.balance.pending } }.filter { it.second > 0 }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(N.colors.band).padding(16.dp)) {
                Text(stringResource(R.string.balance_due), style = MaterialTheme.typography.titleSmall, color = N.colors.onBand)
                if (debts.isEmpty()) Text(stringResource(R.string.up_to_date), style = MaterialTheme.typography.displaySmall, color = N.colors.onBand)
                debts.forEach { (cur, v) -> com.negovia.app.ui.common.BigAmount(Money.format(v, cur), size = 28, color = N.colors.onBand) }
            }
            Column {
                Info(stringResource(R.string.tax_id), c.taxId)
                Info(stringResource(R.string.phone_whatsapp), c.phone) { open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", c.phone, null))) }
                Info(stringResource(R.string.email), c.email) { open(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", c.email, null))) }
                Info(stringResource(R.string.address), c.address)
                Info(stringResource(R.string.client_language), stringResource(if (c.language == EN) R.string.lang_en else R.string.lang_es))
            }
            Column {
                SectionTitle(stringResource(R.string.history))
                if (docs.isEmpty()) Text(stringResource(R.string.no_client_docs), Modifier.padding(vertical = 10.dp), color = N.colors.textSoft)
                docs.forEach { d -> DocumentItem(d, showClient = false) { go(if (d.doc.number == null) Route.Editor(d.doc.id) else Route.Document(d.doc.id)) } }
            }
        }
    }
}

@Composable
private fun Info(label: String, value: String, onClick: (() -> Unit)? = null) {
    if (value.isBlank()) return
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).heightIn(min = 48.dp).padding(vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Text(label, Modifier.weight(0.8f), color = N.colors.textSoft)
        Text(value, Modifier.weight(1.2f), fontWeight = FontWeight.SemiBold, color = if (onClick != null) N.colors.action else N.colors.text, textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
    Divider()
}
