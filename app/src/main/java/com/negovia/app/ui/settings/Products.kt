package com.negovia.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.data.BusinessRepository
import com.negovia.app.data.MethodRepository
import com.negovia.app.data.ProductRepository
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.PaymentAccountEntity
import com.negovia.app.data.db.ProductEntity
import com.negovia.app.domain.Currency
import com.negovia.app.domain.Money
import com.negovia.app.domain.TaxRate
import com.negovia.app.domain.Validation
import com.negovia.app.i18n.methodName
import com.negovia.app.ui.common.BaseViewModel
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
import com.negovia.app.ui.common.Segmented
import com.negovia.app.ui.common.Sheet
import com.negovia.app.ui.common.SwitchRow
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Listas sencillas de Configuración: catálogo, métodos de pago y cuentas. */
@HiltViewModel
class ListsViewModel @Inject constructor(
    private val products: ProductRepository, private val methods: MethodRepository, private val business: BusinessRepository,
    settings: SettingsRepository, messages: Messages,
) : BaseViewModel(messages) {
    val productList = products.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val methodList = methods.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val accountList = business.observeAccounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val settings = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun save(p: ProductEntity, done: () -> Unit) = launch { products.save(p); done() }
    fun delete(p: ProductEntity, done: () -> Unit) = launch { products.delete(p); messages.show(R.string.product_deleted); done() }
    fun saveMethod(id: Long?, name: String, done: () -> Unit) = launch { methods.save(id, name); done() }
    fun removeMethod(id: Long, done: () -> Unit) = launch { if (!methods.archive(id)) messages.show(R.string.method_last) else done() }
    fun saveAccount(a: PaymentAccountEntity, done: () -> Unit) = launch { business.saveAccount(a); done() }
    fun deleteAccount(a: PaymentAccountEntity, done: () -> Unit) = launch { business.deleteAccount(a); done() }
}

@Composable
fun taxName(rate: TaxRate): String = when (rate) {
    TaxRate.EXEMPT -> stringResource(R.string.exempt)
    else -> stringResource(R.string.itbis_rate, rate.percent)
}

@Composable
fun ProductItem(p: ProductEntity, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 60.dp).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(p.name, fontWeight = FontWeight.SemiBold)
            Text(taxName(p.taxRate), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
        }
        Text(Money.format(p.priceCents, p.currency), fontWeight = FontWeight.Bold)
    }
    Divider()
}

@Composable
fun ProductsScreen(onBack: () -> Unit, vm: ListsViewModel = hiltViewModel()) {
    val list by vm.productList.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    NScreen(stringResource(R.string.products), onBack, scroll = false, actions = { PillButton(stringResource(R.string.add), { editing = 0 }, icon = NIcons.Plus) }) {
        val all = list
        if (all == null) { LoadingState(); return@NScreen }
        if (all.isEmpty()) { EmptyState(stringResource(R.string.no_products), stringResource(R.string.no_products_body), NIcons.Box, action = stringResource(R.string.add_product), onAction = { editing = 0 }); return@NScreen }
        SearchField(query, { query = it }, stringResource(R.string.search_products), Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        val key = Validation.nameKey(query)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            items(all.filter { key in Validation.nameKey(it.name) }, { it.id }) { p -> ProductItem(p) { editing = p.id } }
        }
    }
    val s = settings
    if (editing != null && s != null) {
        val p = list?.firstOrNull { it.id == editing }
        ProductSheet(p ?: ProductEntity(name = "", priceCents = 0, currency = s.currency, taxRate = s.defaultTax), { editing = null }, { vm.save(it) { editing = null } }, if (p == null) null else ({ vm.delete(p) { editing = null } }))
    }
}

@Composable
private fun ProductSheet(p: ProductEntity, onDismiss: () -> Unit, onSave: (ProductEntity) -> Unit, onDelete: (() -> Unit)?) {
    var name by rememberSaveable { mutableStateOf(p.name) }
    var price by rememberSaveable { mutableStateOf(if (p.id == 0L) "" else Money.plain(p.priceCents)) }
    var currency by rememberSaveable { mutableStateOf(p.currency) }
    var tax by rememberSaveable { mutableStateOf(p.taxRate) }
    var tried by rememberSaveable { mutableStateOf(false) }
    val cents = Money.parse(price)
    Sheet(onDismiss, stringResource(if (p.id == 0L) R.string.add_product else R.string.edit_product)) {
        NField(stringResource(R.string.description), name, { name = it }, max = 200, caps = KeyboardCapitalization.Sentences, singleLine = false, error = if (tried && name.isBlank()) stringResource(R.string.err_name_empty) else null)
        NField(stringResource(R.string.price_in, currency.symbol), price, { price = it }, keyboard = KeyboardType.Decimal, max = 17, placeholder = "0.00", error = if (tried && cents == null) stringResource(R.string.err_price) else null)
        Segmented(Currency.entries.map { it to it.symbol }, currency, { currency = it })
        Text(stringResource(R.string.itbis), style = MaterialTheme.typography.titleSmall)
        Segmented(TaxRate.entries.map { it to taxName(it) }, tax, { tax = it })
        PrimaryButton(stringResource(R.string.save), { tried = true; if (name.isNotBlank() && cents != null) onSave(p.copy(name = name.trim(), priceCents = cents, currency = currency, taxRate = tax)) })
        if (onDelete != null) LinkButton(stringResource(R.string.delete), onDelete, color = N.colors.danger, icon = NIcons.Delete)
    }
}

@Composable
fun MethodsScreen(onBack: () -> Unit, vm: ListsViewModel = hiltViewModel()) {
    val list by vm.methodList.collectAsStateWithLifecycle()
    val res = LocalResources.current
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    NScreen(stringResource(R.string.set_methods), onBack, actions = { PillButton(stringResource(R.string.add), { editing = 0 }, icon = NIcons.Plus) }) {
        val all = list
        if (all == null) LoadingState() else FormColumn(0.dp) {
            all.forEach { m ->
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { editing = m.id }.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(res.methodName(m), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    androidx.compose.material3.Icon(NIcons.Edit, stringResource(R.string.edit), tint = N.colors.action, modifier = Modifier.padding(4.dp))
                }
                Divider()
            }
        }
    }
    if (editing != null) {
        val m = list?.firstOrNull { it.id == editing }
        var name by rememberSaveable(editing) { mutableStateOf(m?.let { res.methodName(it) }.orEmpty()) }
        Sheet({ editing = null }, stringResource(if (m == null) R.string.method_new else R.string.method_edit)) {
            NField(stringResource(R.string.name), name, { name = it }, max = 24, caps = KeyboardCapitalization.Sentences)
            PrimaryButton(stringResource(R.string.save), { if (m != null && name.trim() == res.methodName(m)) editing = null else vm.saveMethod(m?.id, name) { editing = null } })
            if (m != null) LinkButton(stringResource(R.string.delete), { vm.removeMethod(m.id) { editing = null } }, color = N.colors.danger, icon = NIcons.Delete)
        }
    }
}

@Composable
fun AccountsScreen(onBack: () -> Unit, vm: ListsViewModel = hiltViewModel()) {
    val list by vm.accountList.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    NScreen(stringResource(R.string.set_accounts), onBack, actions = { PillButton(stringResource(R.string.add), { editing = 0 }, icon = NIcons.Plus) }) {
        val all = list
        if (all == null) { LoadingState(); return@NScreen }
        if (all.isEmpty()) { EmptyState(stringResource(R.string.no_accounts), stringResource(R.string.no_accounts_body), NIcons.Money, action = stringResource(R.string.account_new), onAction = { editing = 0 }); return@NScreen }
        FormColumn(0.dp) {
            all.forEach { a ->
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { editing = a.id }.heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.bank, fontWeight = FontWeight.SemiBold)
                        Text(a.number, style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
                    }
                    Text(stringResource(if (a.showOnInvoice) R.string.visible_f else R.string.hidden_f), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
                }
                Divider()
            }
        }
    }
    if (editing != null) {
        val a = list?.firstOrNull { it.id == editing } ?: PaymentAccountEntity(bank = "", number = "")
        var bank by rememberSaveable(editing) { mutableStateOf(a.bank) }
        var number by rememberSaveable(editing) { mutableStateOf(a.number) }
        var holder by rememberSaveable(editing) { mutableStateOf(a.holder) }
        var show by rememberSaveable(editing) { mutableStateOf(a.showOnInvoice) }
        var tried by rememberSaveable(editing) { mutableStateOf(false) }
        Sheet({ editing = null }, stringResource(if (a.id == 0L) R.string.account_new else R.string.account_edit)) {
            NField(stringResource(R.string.bank), bank, { bank = it }, max = 60, caps = KeyboardCapitalization.Words, error = if (tried && bank.isBlank()) stringResource(R.string.err_name_empty) else null)
            NField(stringResource(R.string.account_number), number, { number = it }, max = 40, error = if (tried && number.isBlank()) stringResource(R.string.err_required) else null)
            NField(stringResource(R.string.account_holder), holder, { holder = it }, max = 80, caps = KeyboardCapitalization.Words)
            SwitchRow(stringResource(R.string.account_show), show, { show = it })
            PrimaryButton(stringResource(R.string.save), { tried = true; if (bank.isNotBlank() && number.isNotBlank()) vm.saveAccount(a.copy(bank = bank.trim(), number = number.trim(), holder = holder.trim(), showOnInvoice = show)) { editing = null } })
            if (a.id != 0L) LinkButton(stringResource(R.string.delete), { vm.deleteAccount(a) { editing = null } }, color = N.colors.danger, icon = NIcons.Delete)
        }
    }
}
