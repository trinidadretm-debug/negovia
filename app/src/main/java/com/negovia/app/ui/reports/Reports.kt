package com.negovia.app.ui.reports

import kotlinx.coroutines.flow.flowOn
import android.content.Context
import android.content.res.Resources
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import android.print.PrintAttributes
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.data.BusinessRepository
import com.negovia.app.data.FileStore
import com.negovia.app.data.MovementRepository
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.BusinessEntity
import com.negovia.app.data.db.CategoryEntity
import com.negovia.app.data.db.MovementRow
import com.negovia.app.data.db.MovementType
import com.negovia.app.data.db.NegoviaDatabase
import com.negovia.app.data.db.TaxSum
import com.negovia.app.domain.Currency
import com.negovia.app.domain.Money
import com.negovia.app.domain.Numbering
import com.negovia.app.domain.PdfColors
import com.negovia.app.domain.TaxRate
import com.negovia.app.i18n.Dates
import com.negovia.app.i18n.categoryName
import com.negovia.app.i18n.language
import com.negovia.app.i18n.localized
import com.negovia.app.i18n.methodName
import com.negovia.app.pdf.PageFlow
import com.negovia.app.pdf.Pen
import com.negovia.app.pdf.Sheet
import com.negovia.app.pdf.contained
import com.negovia.app.pdf.drawContained
import com.negovia.app.pdf.fill
import com.negovia.app.pdf.hline
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.BigAmount
import com.negovia.app.ui.common.IconBtn
import com.negovia.app.ui.common.LinkButton
import com.negovia.app.ui.common.DateField
import com.negovia.app.ui.common.Divider
import com.negovia.app.ui.common.EmptyState
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.MenuRow
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.SecondaryButton
import com.negovia.app.ui.common.SectionTitle
import com.negovia.app.ui.common.Segmented
import com.negovia.app.ui.common.dates
import com.negovia.app.ui.documents.Amount
import com.negovia.app.ui.home.sum
import com.negovia.app.ui.send.Sharing
import com.negovia.app.ui.settings.CategoryMark
import com.negovia.app.ui.settings.taxName
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

enum class ReportPeriod { WEEK, MONTH, YEAR, CUSTOM }

/** Período del reporte. Sin tocar nada es el mes en curso; [day] es cualquier día dentro del período elegido. */
data class ReportQuery(
    val period: ReportPeriod = ReportPeriod.MONTH, val day: LocalDate = LocalDate.now(),
    val from: LocalDate = LocalDate.now().withDayOfMonth(1), val to: LocalDate = LocalDate.now(), val currency: Currency? = null,
) {
    val range: Pair<LocalDate, LocalDate> get() = when (period) {
        // Semana de lunes a domingo.
        ReportPeriod.WEEK -> day.minusDays(day.dayOfWeek.value - 1L).let { it to it.plusDays(6) }
        ReportPeriod.MONTH -> YearMonth.from(day).let { it.atDay(1) to it.atEndOfMonth() }
        ReportPeriod.YEAR -> LocalDate.of(day.year, 1, 1) to LocalDate.of(day.year, 12, 31)
        ReportPeriod.CUSTOM -> minOf(from, to) to maxOf(from, to)
    }

    fun move(steps: Long): ReportQuery = copy(day = when (period) {
        ReportPeriod.WEEK -> day.plusWeeks(steps)
        // Desde el día 1: así el 31 de enero no salta mal al pasar por febrero.
        ReportPeriod.MONTH -> day.withDayOfMonth(1).plusMonths(steps)
        ReportPeriod.YEAR -> LocalDate.of(day.year, 1, 1).plusYears(steps)
        ReportPeriod.CUSTOM -> day
    })

    fun hasNext(today: LocalDate = LocalDate.now()) = period != ReportPeriod.CUSTOM && range.second < today
}

data class CategorySum(val category: CategoryEntity, val total: Long, val count: Int)

data class ReportData(val period: ReportPeriod, val from: LocalDate, val to: LocalDate, val currency: Currency, val hasUsd: Boolean, val rows: List<MovementRow>, val taxes: List<TaxSum>) {
    val income = rows.sum(MovementType.INCOME)
    val expense = rows.sum(MovementType.EXPENSE)
    fun byCategory(type: MovementType): List<CategorySum> = rows.filter { it.movement.type == type }.groupBy { it.category }
        .map { (c, list) -> CategorySum(c, list.sumOf { it.movement.amountCents }, list.size) }.sortedByDescending { it.total }
    val taxed get() = taxes.filter { it.rate != TaxRate.EXEMPT }
}

object ReportCsv {
    /** Escapa comas y comillas, y neutraliza textos que una hoja de cálculo tomaría por fórmula. */
    fun cell(text: String): String {
        val safe = if (text.firstOrNull() in listOf('=', '+', '-', '@', '\t', '\r')) "'$text" else text
        return if (safe.any { it in ",\"\n\r" }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    fun build(data: ReportData, res: Resources): String {
        val out = StringBuilder("\uFEFF")
        fun row(vararg v: String) { out.append(v.joinToString(",")).append("\r\n") }
        row(*listOf(R.string.date, R.string.type, R.string.category, R.string.description, R.string.invoice, R.string.payment_method, R.string.currency, R.string.amount).map { cell(res.getString(it)) }.toTypedArray())
        data.rows.sortedBy { it.movement.date }.forEach { r ->
            val m = r.movement
            val sign = if (m.type == MovementType.EXPENSE) -1 else 1
            row(
                m.date.toString(), cell(res.getString(if (sign > 0) R.string.income else R.string.expense)), cell(res.categoryName(r.category)), cell(m.description),
                m.documentNumber?.let(Numbering::format).orEmpty(), cell(res.methodName(r.method)), m.currency.name, Money.plain(sign * m.amountCents).replace(",", ""),
            )
        }
        if (data.taxes.isNotEmpty()) {
            out.append("\r\n")
            row(cell(res.getString(R.string.tax_billed)), cell(res.getString(R.string.tax_base)), cell(res.getString(R.string.itbis)))
            data.taxes.forEach { t ->
                row(cell(if (t.rate == TaxRate.EXEMPT) res.getString(R.string.exempt) else res.getString(R.string.itbis_rate, t.rate.percent)), Money.plain(t.base).replace(",", ""), Money.plain(t.tax).replace(",", ""))
            }
        }
        return out.toString()
    }
}

class ReportPdf(context: Context, private val data: ReportData, private val business: BusinessEntity, private val logo: android.graphics.Bitmap?, private val color: Int, language: String) {
    private val res = context.localized(language).resources
    private val dates = Dates(language)
    private val pen = Pen(context)
    private val on = PdfColors.textOn(color)
    private val right = Paint.Align.RIGHT
    private val span = dates.medium(data.from) + " – " + dates.medium(data.to)

    fun write(target: File) {
        val flow = PageFlow { if (index == 0) header() else { draw { it.drawRect(0f, 0f, Sheet.W, 12f, fill(color)) }; y = 40f } }
        flow.newPage()
        flow.summary()
        flow.categories(R.string.income_plural, MovementType.INCOME)
        flow.categories(R.string.expenses, MovementType.EXPENSE)
        flow.taxes()
        flow.write(target) { c, page, total -> c.drawText(res.getString(R.string.pdf_page, page, total), Sheet.RIGHT, 768f, pen.text(9.5f, 400, Sheet.SOFT, right)) }
    }

    private fun PageFlow.header() {
        draw { c ->
            c.drawRect(0f, 0f, Sheet.W, 150f, fill(color))
            if (logo != null) {
                val inner = contained(logo, RectF(Sheet.M + 7f, 35f, Sheet.M + 125f, 71f), 0f)
                c.drawRoundRect(RectF(inner.left - 7f, 30f, inner.right + 7f, 76f), 6f, 6f, fill(PdfColors.WHITE))
                c.drawContained(logo, inner)
            }
        }
        val (name, p) = pen.fit(business.tradeName, pen.text(14f, 800, on, right), 280f)
        text(name, Sheet.RIGHT, 50f, p)
        if (business.taxId.isNotBlank()) text(res.getString(R.string.pdf_rnc, business.taxId), Sheet.RIGHT, 68f, pen.text(12f, 400, on, right))
        text(
            res.getString(when (data.period) { ReportPeriod.WEEK -> R.string.report_week; ReportPeriod.MONTH -> R.string.report_month; ReportPeriod.YEAR -> R.string.report_year; ReportPeriod.CUSTOM -> R.string.report_title }),
            Sheet.M, 128f, pen.text(32f, 800, on),
        )
        text(span, Sheet.RIGHT, 128f, pen.text(11f, 700, on, right))
        y = 178f
    }

    private fun PageFlow.row(label: String, value: String, strong: Boolean = false, dot: Int? = null) {
        need(26f)
        val at = y
        if (dot != null) draw { it.drawRoundRect(RectF(Sheet.M, at + 5f, Sheet.M + 10f, at + 15f), 3f, 3f, fill(dot)) }
        text(pen.fit(label, pen.text(12f, if (strong) 800 else 400), 340f).first, Sheet.M + if (dot != null) 18f else 0f, at + 14.5f, pen.text(12f, if (strong) 800 else 400))
        text(value, Sheet.RIGHT, at + 14.5f, pen.text(12f, if (strong) 800 else 600, align = right))
        draw { it.hline(Sheet.M, Sheet.RIGHT, at + 23f, 0.75f, Sheet.LINE) }
        y += 26f
    }

    private fun PageFlow.title(text: String) { need(70f); y += 16f; text(text, Sheet.M, y + 14f, pen.text(15f, 800)); y += 26f }

    private fun PageFlow.summary() {
        row(res.getString(R.string.income_plural), Money.format(data.income, data.currency))
        row(res.getString(R.string.expenses), Money.format(data.expense, data.currency))
        row(res.getString(R.string.balance), Money.format(data.income - data.expense, data.currency), strong = true)
    }

    private fun PageFlow.categories(title: Int, type: MovementType) {
        val list = data.byCategory(type)
        if (list.isEmpty()) return
        title(res.getString(title))
        list.forEach { row(res.categoryName(it.category), Money.plain(it.total), dot = it.category.color) }
    }

    private fun PageFlow.taxes() {
        if (data.taxes.isEmpty()) return
        title(res.getString(R.string.tax_billed))
        data.taxes.forEach { t ->
            if (t.rate == TaxRate.EXEMPT) row(res.getString(R.string.exempt), Money.plain(t.base))
            else row(res.getString(R.string.itbis_rate, t.rate.percent) + " · " + res.getString(R.string.tax_base) + " " + Money.plain(t.base), Money.plain(t.tax))
        }
        row(res.getString(R.string.tax_total), Money.format(data.taxes.sumOf { it.tax }, data.currency), strong = true)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReportsViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context, movements: MovementRepository, db: NegoviaDatabase, private val settings: SettingsRepository,
    private val business: BusinessRepository, private val files: FileStore, messages: Messages,
) : BaseViewModel(messages) {
    val query = MutableStateFlow(ReportQuery())
    val data = combine(query, settings.settings) { q, s -> q to (q.currency ?: s.currency) }.flatMapLatest { (q, currency) ->
        val (from, to) = q.range
        combine(movements.observe(from, to), db.documents().observeTax(from, to, currency), movements.observeHasUsd()) { rows, taxes, usd ->
            ReportData(q.period, from, to, currency, usd || currency == Currency.USD, rows.filter { it.movement.currency == currency }, taxes.sortedBy { it.rate })
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun update(change: (ReportQuery) -> ReportQuery) { query.value = change(query.value) }

    private suspend fun file(csv: Boolean, res: Resources): File = withContext(Dispatchers.IO) {
        val d = data.first { it != null }!!
        val target = files.shareFile("${res.getString(R.string.report_file)}-${d.from}-${d.to}.${if (csv) "csv" else "pdf"}")
        if (csv) target.writeText(ReportCsv.build(d, res)) else {
            val b = business.get()
            ReportPdf(context, d, b, b.logoPath?.let(files::loadBitmap), settings.get().invoiceColor, res.language).write(target)
        }
        target
    }

    fun share(csv: Boolean, res: Resources, done: (Uri) -> Unit) = launch { done(files.uriFor(file(csv, res))) }
    fun print(res: Resources, done: (File) -> Unit) = launch { done(file(false, res)) }
    fun save(csv: Boolean, res: Resources, target: Uri?) {
        target ?: return
        launch {
            val source = file(csv, res)
            withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(target, "wt")!!.use { out -> source.inputStream().use { it.copyTo(out) } } }
            messages.show(R.string.file_saved)
        }
    }
}

@Composable
fun ReportsScreen(onBack: () -> Unit, vm: ReportsViewModel = hiltViewModel()) {
    val data by vm.data.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val res = LocalResources.current
    var export by rememberSaveable { mutableStateOf<String?>(null) }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { vm.save(false, res, it) }
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { vm.save(true, res, it) }
    val d = data
    NScreen(stringResource(R.string.reports), onBack, footer = {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp), Arrangement.spacedBy(10.dp)) {
            PrimaryButton(stringResource(R.string.issue_pdf), { export = "pdf" }, Modifier.weight(1f), enabled = d != null, icon = NIcons.File)
            SecondaryButton(stringResource(R.string.print), { vm.print(res) { Sharing.print(context, it, PrintAttributes.MediaSize.NA_LETTER) } }, Modifier.weight(1f), enabled = d != null, icon = NIcons.Print)
        }
    }) {
        FormColumn(16.dp) {
            Segmented(listOf(
                ReportPeriod.WEEK to stringResource(R.string.period_week), ReportPeriod.MONTH to stringResource(R.string.period_monthly),
                ReportPeriod.YEAR to stringResource(R.string.period_yearly), ReportPeriod.CUSTOM to stringResource(R.string.period_dates),
            ), query.period, { p -> vm.update { ReportQuery(p, from = it.from, to = it.to, currency = it.currency) } })
            if (query.period != ReportPeriod.CUSTOM) {
                val (from, to) = query.range
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    IconBtn(NIcons.Back, stringResource(R.string.period_previous), { vm.update { it.move(-1) } })
                    Text(
                        when (query.period) { ReportPeriod.MONTH -> dates().month(from); ReportPeriod.YEAR -> from.year.toString(); else -> dates().short(from) + " – " + dates().medium(to) },
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                    )
                    IconBtn(NIcons.Next, stringResource(R.string.period_next), { vm.update { it.move(1) } }, enabled = query.hasNext())
                }
            }
            if (query.period == ReportPeriod.CUSTOM) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DateField(stringResource(R.string.from_date), query.from, { v -> vm.update { it.copy(from = v) } }, Modifier.weight(1f))
                DateField(stringResource(R.string.to_date), query.to, { v -> vm.update { it.copy(to = v) } }, Modifier.weight(1f))
            }
            if (d == null) { LoadingState(); return@FormColumn }
            if (d.hasUsd) Segmented(Currency.entries.map { it to it.symbol }, d.currency, { c -> vm.update { it.copy(currency = c) } }, soft = true)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(N.colors.band).padding(16.dp)) {
                Text(stringResource(R.string.balance), style = MaterialTheme.typography.titleSmall, color = N.colors.onBand)
                BigAmount(Money.format(d.income - d.expense, d.currency), size = 34, color = N.colors.onBand)
                Text(dates().medium(d.from) + " – " + dates().medium(d.to), style = MaterialTheme.typography.bodySmall, color = N.colors.onBand)
            }
            Column { Amount(stringResource(R.string.income_plural), Money.format(d.income, d.currency), true); Amount(stringResource(R.string.expenses), Money.format(d.expense, d.currency), true) }
            if (d.rows.isEmpty() && d.taxes.isEmpty()) EmptyState(stringResource(R.string.report_empty), stringResource(R.string.report_empty_body), NIcons.Chart)
            Categories(stringResource(R.string.income_by_category), d.byCategory(MovementType.INCOME))
            Categories(stringResource(R.string.expense_by_category), d.byCategory(MovementType.EXPENSE))
            if (d.taxes.isNotEmpty()) Column {
                SectionTitle(stringResource(R.string.tax_billed))
                Text(stringResource(R.string.tax_billed_help), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
                d.taxed.forEach { Amount(taxName(it.rate) + " · " + stringResource(R.string.tax_base) + " " + Money.plain(it.base), Money.plain(it.tax)) }
                d.taxes.firstOrNull { it.rate == TaxRate.EXEMPT }?.let { Amount(stringResource(R.string.exempt), Money.plain(it.base)) }
                Amount(stringResource(R.string.tax_total), Money.format(d.taxes.sumOf { it.tax }, d.currency), true)
            }
            LinkButton(stringResource(R.string.export_csv), { export = "csv" })
        }
    }
    export?.let { kind ->
        val csv = kind == "csv"
        com.negovia.app.ui.common.Sheet({ export = null }, stringResource(if (csv) R.string.export_csv else R.string.issue_pdf)) {
            Column {
                MenuRow(NIcons.Share, stringResource(R.string.share), { export = null; vm.share(csv, res) { uri -> context.startActivity(Sharing.chooser(context, uri, if (csv) "text/csv" else "application/pdf", "")) } })
                MenuRow(NIcons.Save, stringResource(R.string.save_phone), {
                    export = null
                    val name = "${res.getString(R.string.report_file)}-${d?.from}-${d?.to}"
                    if (csv) saveCsv.launch("$name.csv") else savePdf.launch("$name.pdf")
                })
            }
        }
    }
}

@Composable
private fun Categories(title: String, list: List<CategorySum>) {
    if (list.isEmpty()) return
    val max = list.maxOf { it.total }.coerceAtLeast(1)
    Column {
        SectionTitle(title)
        list.forEach { c ->
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CategoryMark(c.category.color, c.category.icon, 26)
                    Text(LocalResources.current.categoryName(c.category), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Text(Money.plain(c.total), fontWeight = FontWeight.Bold)
                }
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(N.colors.surface)) {
                    Box(Modifier.fillMaxWidth((c.total.toFloat() / max).coerceAtLeast(0.02f)).height(6.dp).clip(CircleShape).background(Color(c.category.color)))
                }
            }
            Divider()
        }
    }
}
