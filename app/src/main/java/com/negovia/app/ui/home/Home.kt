package com.negovia.app.ui.home

import com.negovia.app.ui.common.listState
import com.negovia.app.ui.common.listCells
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import com.negovia.app.ui.common.twoPanes
import com.negovia.app.ui.common.filtered
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.data.DocumentRepository
import com.negovia.app.data.MovementRepository
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.MovementRow
import com.negovia.app.data.db.MovementType
import com.negovia.app.domain.Currency
import com.negovia.app.domain.DocKind
import com.negovia.app.domain.DocStatus
import com.negovia.app.domain.Money
import com.negovia.app.domain.Numbering
import com.negovia.app.domain.StoredStatus
import com.negovia.app.domain.Validation
import com.negovia.app.i18n.categoryName
import com.negovia.app.i18n.methodName
import com.negovia.app.ui.Route
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.BigAmount
import com.negovia.app.ui.common.Chip
import com.negovia.app.ui.common.ConfirmDialog
import com.negovia.app.ui.common.Divider
import com.negovia.app.ui.common.EmptyState
import com.negovia.app.ui.common.IconBtn
import com.negovia.app.ui.common.LinkButton
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.MenuRow
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.PickSheet
import com.negovia.app.ui.common.PillButton
import com.negovia.app.ui.common.SearchField
import com.negovia.app.ui.common.SectionTitle
import com.negovia.app.ui.common.Sheet
import com.negovia.app.ui.common.dates
import com.negovia.app.ui.register.deletedMessage
import com.negovia.app.ui.settings.CategoryMark
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

data class WeekSum(val from: Int, val to: Int, val income: Long, val expense: Long)
data class HomeUi(
    val month: YearMonth, val currency: Currency, val hasUsd: Boolean, val income: Long, val expense: Long,
    val weeks: List<WeekSum>, val receivable: Long, val pendingCount: Int, val overdueCount: Int, val recent: List<MovementRow>,
)

fun weeksOf(month: YearMonth, rows: List<MovementRow>): List<WeekSum> {
    val last = month.lengthOfMonth()
    return listOf(1 to 7, 8 to 14, 15 to 21, 22 to 28, 29 to last).filter { it.first <= last }.map { (a, b) ->
        val part = rows.filter { it.movement.date.dayOfMonth in a..b }
        WeekSum(a, b, part.sum(MovementType.INCOME), part.sum(MovementType.EXPENSE))
    }
}
fun List<MovementRow>.sum(type: MovementType) = filter { it.movement.type == type }.sumOf { it.movement.amountCents }

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val movements: MovementRepository, documents: DocumentRepository, settings: SettingsRepository, messages: Messages,
) : BaseViewModel(messages) {
    private val month = MutableStateFlow(YearMonth.now())
    private val currency = MutableStateFlow<Currency?>(null)

    val ui = combine(
        month.flatMapLatest { m -> movements.observe(m.atDay(1), m.atEndOfMonth()) }, documents.observeOpen(),
        combine(month, currency, settings.settings) { m, c, s -> m to (c ?: s.currency) }, movements.observeHasUsd(),
    ) { rows, docs, (m, c), usd ->
        val mine = rows.filter { it.movement.currency == c && YearMonth.from(it.movement.date) == m }
        val open = docs.filter { it.doc.currency == c && it.balance.pending > 0 }
        HomeUi(
            m, c, usd || c == Currency.USD, mine.sum(MovementType.INCOME), mine.sum(MovementType.EXPENSE), weeksOf(m, mine),
            open.sumOf { it.balance.pending }, open.size, open.count { it.status() == DocStatus.OVERDUE }, mine.take(6),
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setMonth(m: YearMonth) { month.value = m }
    fun setCurrency(c: Currency) { currency.value = c }
    fun delete(row: MovementRow) = launch { movements.delete(row); messages.show(deletedMessage(row, movements)) }
}

@Composable
fun HomeScreen(go: (Route) -> Unit, vm: HomeViewModel = hiltViewModel()) {
    val state by vm.ui.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    val u = state
    // La franja celeste cubre la barra de estado aunque se deslice el contenido.
    Column(Modifier.fillMaxSize().background(N.colors.band).statusBarsPadding().background(N.colors.background).verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().background(N.colors.band).padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 18.dp), Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Image(painterResource(R.drawable.ic_logo), null, Modifier.size(32.dp))
                Text(stringResource(R.string.app_name), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp, color = N.colors.onBand, maxLines = 1)
                Surface({ go(Route.Settings) }, Modifier.size(48.dp), shape = CircleShape, color = N.colors.card, contentColor = N.colors.action) {
                    Box(contentAlignment = Alignment.Center) { Icon(NIcons.Settings, stringResource(R.string.settings), Modifier.size(22.dp)) }
                }
            }
            if (u != null) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    IconBtn(NIcons.Back, stringResource(R.string.a11y_prev_month), { vm.setMonth(u.month.minusMonths(1)) }, tint = N.colors.onBand)
                    PillButton(dates().month(u.month.atDay(1)), { picking = true }, Modifier.weight(1f, fill = false), container = Color.Transparent, border = N.colors.action)
                    IconBtn(NIcons.Next, stringResource(R.string.a11y_next_month), { vm.setMonth(u.month.plusMonths(1)) }, tint = N.colors.onBand, enabled = u.month < YearMonth.now())
                    if (u.hasUsd) PillButton(u.currency.symbol, { vm.setCurrency(if (u.currency == Currency.DOP) Currency.USD else Currency.DOP) }, icon = NIcons.Swap, container = N.colors.card, content = N.colors.action)
                }
                Column {
                    Text(stringResource(R.string.month_balance), style = MaterialTheme.typography.titleSmall, color = N.colors.onBand)
                    BigAmount(Money.format(u.income - u.expense, u.currency), Modifier.fillMaxWidth().semantics { heading() }, color = N.colors.onBand)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile(stringResource(R.string.income_plural), Money.plain(u.income), Color(0xFF0B69B7), Color.White, Modifier.weight(1f))
                    Tile(stringResource(R.string.expenses), Money.plain(u.expense), N.colors.card, N.colors.text, Modifier.weight(1f))
                }
            }
        }
        if (u == null) { LoadingState(); return@Column }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp), Arrangement.spacedBy(14.dp)) {
            UpdateBanner({ go(Route.Updates) })
            // En tablet: resumen a la izquierda y movimientos a la derecha.
            Halves({
            Weeks(u) { go(Route.Reports) }
            if (u.pendingCount > 0) Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(N.colors.surface).clickable(role = Role.Button) { go(Route.Documents(receivables = true)) }.heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.to_collect, Money.format(u.receivable, u.currency)), fontWeight = FontWeight.Bold)
                    val text = if (u.overdueCount > 0) pluralStringResource(R.plurals.overdue_of, u.overdueCount, u.overdueCount, u.pendingCount)
                        else pluralStringResource(R.plurals.pending_invoices, u.pendingCount, u.pendingCount)
                    Text(text, style = MaterialTheme.typography.labelMedium, color = if (u.overdueCount > 0) N.colors.expenseText else N.colors.textSoft)
                }
                Icon(NIcons.Next, null, Modifier.size(18.dp), tint = N.colors.action)
            }
            }) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle(stringResource(R.string.recent), Modifier.weight(1f))
                    LinkButton(stringResource(R.string.see_all), { go(Route.Movements) })
                }
                if (u.recent.isEmpty()) EmptyState(stringResource(R.string.no_movements), stringResource(R.string.no_movements_month), NIcons.Money, action = stringResource(R.string.reg_title), onAction = { go(Route.Register()) })
                else u.recent.forEach { MovementItem(it, { go(Route.Register(it.movement.id)) }) { vm.delete(it) } }
            }
            }
        }
    }
    if (picking && u != null) {
        val now = YearMonth.now()
        val months = (0L..23L).map { now.minusMonths(it) }.let { if (u.month in it) it else it + u.month }
        val d = dates()
        PickSheet(stringResource(R.string.pick_month), months.map { it to d.month(it.atDay(1)) }, u.month, vm::setMonth, { picking = false })
    }
}

@Composable
private fun Halves(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    if (twoPanes()) Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(14.dp)) { first() }
        Column(Modifier.weight(1f), Arrangement.spacedBy(14.dp)) { second() }
    } else { first(); second() }
}

@Composable
private fun Tile(label: String, amount: String, background: Color, content: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(background).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = content)
        BigAmount(amount, size = 19, color = content)
    }
}

@Composable
private fun Weeks(u: HomeUi, onReports: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.by_week), Modifier.weight(1f))
            LinkButton(stringResource(R.string.reports), onReports, icon = NIcons.Chart)
        }
        val max = u.weeks.maxOf { maxOf(it.income, it.expense) }.coerceAtLeast(1)
        // Ingresos con el azul de marca también en oscuro, donde el azul claro no contrasta con el naranja.
        val incomeColor = N.colors.action
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            u.weeks.forEach { w ->
                val label = stringResource(R.string.a11y_week, w.from, w.to, Money.format(w.income, u.currency), Money.format(w.expense, u.currency))
                Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = label }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.height(76.dp), Arrangement.spacedBy(3.dp), Alignment.Bottom) {
                        Bar(w.income, max, incomeColor); Bar(w.expense, max, N.colors.expenseChart)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(N.colors.fieldLine))
                    Text(if (w.from == w.to) "${w.from}" else "${w.from}–${w.to}", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal), color = N.colors.textSoft, maxLines = 1)
                }
            }
        }
        Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(14.dp)) {
            Legend(stringResource(R.string.income_plural), incomeColor); Legend(stringResource(R.string.expenses), N.colors.expenseChart)
        }
    }
}

@Composable
private fun Bar(value: Long, max: Long, color: Color) {
    val h = if (value == 0L) 0f else (value.toFloat() / max).coerceAtLeast(0.03f)
    Box(Modifier.width(18.dp).fillMaxHeight(h).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(color))
}

@Composable
fun Legend(text: String, color: Color) = Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(color))
    Text(text, style = MaterialTheme.typography.labelMedium, color = N.colors.textSoft)
}

@Composable
fun movementTitle(row: MovementRow): String {
    val m = row.movement
    return when {
        m.documentNumber != null -> stringResource(R.string.payment_of_invoice, Numbering.format(m.documentNumber))
        m.description.isNotBlank() -> m.description
        else -> LocalResources.current.categoryName(row.category)
    }
}

@Composable
fun MovementItem(row: MovementRow, onEdit: () -> Unit, onDelete: () -> Unit) {
    val m = row.movement
    val res = LocalResources.current
    var menu by rememberSaveable(m.id) { mutableStateOf(false) }
    var confirm by rememberSaveable(m.id) { mutableStateOf(false) }
    val income = m.type == MovementType.INCOME
    val detail = buildList {
        add(dates().short(m.date))
        if (m.documentNumber != null && m.description.isNotBlank()) add(m.description)
        if (m.documentNumber != null || m.description.isNotBlank()) add(res.categoryName(row.category))
        if (row.attachments.isNotEmpty()) add(stringResource(R.string.with_photo))
    }.joinToString(" · ")
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = stringResource(R.string.options)) { menu = true }.heightIn(min = 56.dp).padding(vertical = 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        CategoryMark(row.category.color, row.category.icon)
        Column(Modifier.weight(1f)) {
            Text(movementTitle(row), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal), color = N.colors.textSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val prefix = if (m.currency == Currency.USD) Currency.USD.symbol + " " else ""
        Text((if (income) "+" else "−") + prefix + Money.plain(m.amountCents), fontWeight = FontWeight.Bold, color = if (income) N.colors.action else N.colors.expenseText, textAlign = TextAlign.End, maxLines = 1)
    }
    Divider()
    if (menu) Sheet({ menu = false }, movementTitle(row)) {
        BigAmount(Money.format(m.amountCents, m.currency), size = 30)
        Text(listOf(dates().long(m.date), res.categoryName(row.category), res.methodName(row.method)).joinToString(" · "), color = N.colors.textSoft)
        Column {
            MenuRow(NIcons.Edit, stringResource(R.string.edit), { menu = false; onEdit() })
            if (m.paymentId == null) MenuRow(NIcons.Delete, stringResource(R.string.delete), { menu = false; confirm = true }, color = N.colors.danger)
            else Text(stringResource(R.string.linked_delete_hint), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
        }
    }
    if (confirm) ConfirmDialog(stringResource(R.string.delete_movement), stringResource(R.string.delete_movement_body), stringResource(R.string.delete), { confirm = false; onDelete() }, { confirm = false }, danger = true)
}

// ---- Lista completa ----

@HiltViewModel
class MovementsViewModel @Inject constructor(private val repo: MovementRepository, messages: Messages) : BaseViewModel(messages) {
    val rows = repo.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun delete(row: MovementRow) = launch { repo.delete(row); messages.show(deletedMessage(row, repo)) }
}

@Composable
fun MovementsScreen(onBack: () -> Unit, go: (Route) -> Unit, vm: MovementsViewModel = hiltViewModel()) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf<MovementType?>(null) }
    var period by rememberSaveable { mutableIntStateOf(0) } // 0 todo, 1 este mes, 2 mes pasado, 3 este año
    var category by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickPeriod by rememberSaveable { mutableStateOf(false) }
    var pickCategory by rememberSaveable { mutableStateOf(false) }
    val res = LocalResources.current
    val today = LocalDate.now()
    val periods = listOf(R.string.period_all, R.string.period_month, R.string.period_last_month, R.string.period_year)
    NScreen(stringResource(R.string.movements), onBack, scroll = false) {
        val all = rows
        if (all == null) { LoadingState(); return@NScreen }
        val key = Validation.nameKey(query)
        val shown = filtered(all, key, type, category, period, res) { r ->
            val m = r.movement
            (type == null || m.type == type) && (category == null || m.categoryId == category) &&
                when (period) {
                    1 -> YearMonth.from(m.date) == YearMonth.from(today)
                    2 -> YearMonth.from(m.date) == YearMonth.from(today).minusMonths(1)
                    3 -> m.date.year == today.year
                    else -> true
                } && (key.isEmpty() || listOf(m.description, res.categoryName(r.category), Money.plain(m.amountCents), m.documentNumber?.let(Numbering::format).orEmpty()).any { key in Validation.nameKey(it) })
        } ?: return@NScreen
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), Arrangement.spacedBy(10.dp)) {
            SearchField(query, { query = it }, stringResource(R.string.search_movements))
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Chip(stringResource(R.string.all), type == null, { type = null })
                Chip(stringResource(R.string.income_plural), type == MovementType.INCOME, { type = MovementType.INCOME })
                Chip(stringResource(R.string.expenses), type == MovementType.EXPENSE, { type = MovementType.EXPENSE })
                Chip(stringResource(periods[period]), period != 0, { pickPeriod = true }, icon = NIcons.Calendar)
                val name = all.firstOrNull { it.category.id == category }?.let { res.categoryName(it.category) }
                Chip(name ?: stringResource(R.string.category), category != null, { pickCategory = true }, icon = NIcons.Down)
            }
        }
        if (shown.isEmpty()) {
            EmptyState(stringResource(if (all.isEmpty()) R.string.no_movements else R.string.no_results), stringResource(if (all.isEmpty()) R.string.no_movements_body else R.string.no_results_body), NIcons.Search)
        } else {
            LazyVerticalGrid(listCells(), Modifier.fillMaxSize(), listState(shown, key, type, category, period), horizontalArrangement = Arrangement.spacedBy(28.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp)) {
                items(shown, { it.movement.id }) { row -> MovementItem(row, { go(Route.Register(row.movement.id)) }) { vm.delete(row) } }
            }
        }
        if (pickCategory) {
            val used = all.map { it.category }.distinctBy { it.id }
            PickSheet(stringResource(R.string.category), listOf<Pair<Long?, String>>(null to stringResource(R.string.all_f)) + used.map { c ->
                c.id to res.categoryName(c) + " · " + stringResource(if (c.type == MovementType.INCOME) R.string.income else R.string.expense)
            }, category, { category = it }, { pickCategory = false })
        }
    }
    if (pickPeriod) PickSheet(stringResource(R.string.period), periods.mapIndexed { i, r -> i to stringResource(r) }, period, { period = it }, { pickPeriod = false })
}
