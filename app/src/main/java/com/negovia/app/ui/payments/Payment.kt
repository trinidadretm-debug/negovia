package com.negovia.app.ui.payments

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.data.CategoryRepository
import com.negovia.app.data.DocumentRepository
import com.negovia.app.data.MethodRepository
import com.negovia.app.data.PaymentRepository
import com.negovia.app.data.db.DocumentRow
import com.negovia.app.data.db.MovementType
import com.negovia.app.domain.Money
import com.negovia.app.domain.Numbering
import com.negovia.app.i18n.categoryName
import com.negovia.app.i18n.methodName
import com.negovia.app.ui.common.AmountInput
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.Chip
import com.negovia.app.ui.common.DateField
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NField
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.PickField
import com.negovia.app.ui.common.PickSheet
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.dates
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class PaymentViewModel @Inject constructor(
    private val state: SavedStateHandle, private val documents: DocumentRepository, private val payments: PaymentRepository,
    categories: CategoryRepository, methods: MethodRepository, messages: Messages,
) : BaseViewModel(messages) {
    private val id = state.get<Long>("documentId") ?: 0L
    /** Uno por pantalla y guardado: repetir el toque o recrear la pantalla no duplica el cobro. */
    private val token = state.get<String>("token") ?: UUID.randomUUID().toString().also { state["token"] = it }
    val methods = methods.observe().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val categories = categories.observe().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    var row by mutableStateOf<DocumentRow?>(null)
        private set
    var amount by mutableStateOf(state.get<String>("amount") ?: "")
        private set
    var method by mutableStateOf(state.get<Long>("method") ?: 0L)
        private set
    var category by mutableStateOf(state.get<Long>("category") ?: 0L)
        private set
    var reference by mutableStateOf(state.get<String>("reference") ?: "")
        private set
    var day by mutableStateOf(LocalDate.ofEpochDay(state.get<Long>("day") ?: LocalDate.now().toEpochDay()))
        private set
    var saving by mutableStateOf(false)
        private set

    init {
        launch {
            val ways = this@PaymentViewModel.methods.first { it.isNotEmpty() }
            if (method == 0L) method = ways.first().id
            val income = this@PaymentViewModel.categories.first { it.isNotEmpty() }.map { it.category }.filter { it.type == MovementType.INCOME && !it.archived }
            if (category == 0L) category = (income.firstOrNull { it.builtin == "sales" } ?: income.first()).id
            val r = documents.getRow(id)
            if (state.get<String>("amount") == null) r?.let { amount = Money.plain(it.balance.pending) }
            row = r
        }
    }

    fun changeAmount(v: String) { amount = v; state["amount"] = v }
    fun pickMethod(v: Long) { method = v; state["method"] = v }
    fun pickCategory(v: Long) { category = v; state["category"] = v }
    fun changeReference(v: String) { reference = v; state["reference"] = v }
    fun pickDay(v: LocalDate) { day = v; state["day"] = v.toEpochDay() }

    fun save(done: (Long) -> Unit) {
        if (saving) return
        saving = true
        launch { try { done(payments.register(id, Money.parse(amount) ?: 0, method, day, reference, token, category)) } finally { saving = false } }
    }
}

@Composable
fun PaymentScreen(onBack: () -> Unit, onSaved: (Long) -> Unit, vm: PaymentViewModel = hiltViewModel()) {
    val methods by vm.methods.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val res = LocalResources.current
    var picking by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val r = vm.row
    val cents = Money.parse(vm.amount) ?: 0
    val pending = r?.balance?.pending ?: 0
    val partial = cents in 1 until pending
    NScreen(stringResource(R.string.register_payment), onBack, footer = {
        Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp)) {
            PrimaryButton(stringResource(if (partial) R.string.save_partial else R.string.mark_paid), { vm.save(onSaved) }, enabled = r != null, loading = vm.saving)
        }
    }) {
        if (r == null) { LoadingState(); return@NScreen }
        FormColumn(18.dp) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(N.colors.surface).padding(horizontal = 16.dp, vertical = 13.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.doc.clientName, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.invoice) + " " + Numbering.format(r.doc.number ?: 0) + (r.doc.dueDate?.let { " · " + stringResource(R.string.due_on, dates().short(it)) } ?: ""), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(stringResource(R.string.balance_due), style = MaterialTheme.typography.labelMedium, color = N.colors.textSoft)
                    Text(Money.plain(pending), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                }
            }
            AmountInput(
                stringResource(R.string.received_in, r.doc.currency.symbol), vm.amount, vm::changeAmount, N.colors.band,
                error = when { cents > pending -> stringResource(R.string.err_payment_too_high); partial -> stringResource(R.string.will_remain, Money.format(pending - cents, r.doc.currency)); else -> null },
            )
            Column {
                Text(stringResource(R.string.payment_method), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    methods.forEach { m -> Chip(res.methodName(m), m.id == vm.method, { vm.pickMethod(m.id) }) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DateField(stringResource(R.string.date), vm.day, vm::pickDay, Modifier.weight(1f), error = if (vm.day > LocalDate.now() || vm.day < r.doc.issueDate) stringResource(R.string.err_payment_date) else null)
                NField(stringResource(R.string.reference_optional), vm.reference, vm::changeReference, Modifier.weight(1f), max = 40)
            }
            PickField(stringResource(R.string.income_category), categories.firstOrNull { it.category.id == vm.category }?.let { res.categoryName(it.category) }.orEmpty(), { picking = true }, icon = NIcons.Down)
            Text(stringResource(R.string.payment_note), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
        }
    }
    if (picking) PickSheet(stringResource(R.string.income_category), categories.filter { it.category.type == MovementType.INCOME && !it.category.archived }.map { it.category.id to res.categoryName(it.category) }, vm.category, vm::pickCategory, { picking = false })
}
