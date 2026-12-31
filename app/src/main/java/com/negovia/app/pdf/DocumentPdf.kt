package com.negovia.app.pdf

import com.negovia.app.i18n.clientName
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import com.negovia.app.R
import com.negovia.app.data.DocumentRepository
import com.negovia.app.data.FileStore
import com.negovia.app.data.IssueSnapshot
import com.negovia.app.data.db.DocumentEntity
import com.negovia.app.data.db.LineEntity
import com.negovia.app.domain.DiscountType
import com.negovia.app.domain.DocKind
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.Money
import com.negovia.app.domain.NcfType
import com.negovia.app.domain.Numbering
import com.negovia.app.domain.PdfColors
import com.negovia.app.domain.Percent
import com.negovia.app.domain.Quantity
import com.negovia.app.domain.StoredStatus
import com.negovia.app.domain.TaxRate
import com.negovia.app.domain.Validation
import com.negovia.app.domain.fail
import com.negovia.app.i18n.Dates
import com.negovia.app.i18n.ES
import com.negovia.app.i18n.localized
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Todo lo necesario para dibujar un documento, ya leído de la base. */
class DocumentData(val doc: DocumentEntity, val lines: List<LineEntity>, val snapshot: IssueSnapshot, val logo: Bitmap?, val signature: Bitmap?)

/** Nombre oficial del comprobante. Los términos fiscales van en español en cualquier idioma. */
fun Context.voucherName(type: NcfType): String = localized(ES).getString(when (type) {
    NcfType.B01 -> R.string.voucher_b01; NcfType.B02 -> R.string.voucher_b02; NcfType.B04 -> R.string.voucher_b04
    NcfType.B14 -> R.string.voucher_b14; NcfType.B15 -> R.string.voucher_b15; NcfType.B16 -> R.string.voucher_b16
})

fun Resources.kindTitle(kind: DocKind): String =
    getString(when (kind) { DocKind.INVOICE -> R.string.invoice; DocKind.QUOTE -> R.string.quote; DocKind.CREDIT_NOTE -> R.string.credit_note })

@Singleton
class DocumentPdf @Inject constructor(
    @ApplicationContext private val context: Context, private val documents: DocumentRepository, private val files: FileStore,
) {
    /** Genera el PDF en [language] o en el idioma original del documento. */
    suspend fun create(id: Long, language: String? = null): File = withContext(Dispatchers.IO) {
        val doc = documents.get(id) ?: fail(ErrorCode.NOT_FOUND)
        val snapshot = documents.snapshot(doc)
        val data = DocumentData(doc, documents.lines(id), snapshot, snapshot.business.logoPath?.let(files::loadBitmap), doc.signaturePath?.let(files::loadBitmap))
        val lang = language ?: doc.originalLanguage
        val res = context.localized(lang).resources
        val prefix = res.kindTitle(doc.kind).replace(' ', '-')
        files.shareFile(Numbering.fileName(prefix, doc.number?.let(Numbering::format).orEmpty(), res.clientName(snapshot.client))).also { DocumentRenderer(context, data, lang).render(it) }
    }
}

class DocumentRenderer(private val context: Context, private val data: DocumentData, private val language: String) {
    private val doc = data.doc
    private val lines = data.lines
    private val business = data.snapshot.business
    private val client = data.snapshot.client
    private val res = context.localized(language).resources
    private val dates = Dates(language)
    private val pen = Pen(context)
    private val band = data.snapshot.color
    private val onBand = PdfColors.textOn(band)
    private val right = Paint.Align.RIGHT
    private val number = doc.number?.let(Numbering::format) ?: res.getString(R.string.st_draft)
    private val isCopy = language != doc.originalLanguage
    private val body = pen.text(12f)
    private val strong = pen.text(12f, 800)
    private val label = pen.text(10.5f, 400, Sheet.SOFT)
    private val small = pen.text(10f, 400, Sheet.SOFT)
    private val line = 17.4f

    // Columnas: 52%, 10%, 18% y 20% del ancho, como en la maqueta.
    private val nameWidth = Sheet.WIDTH * 0.50f
    private val qtyRight = Sheet.M + Sheet.WIDTH * 0.62f
    private val priceRight = Sheet.M + Sheet.WIDTH * 0.80f

    fun render(target: File) {
        val flow = PageFlow { if (index == 0) firstHeader() else nextHeader() }
        flow.newPage()
        flow.columns()
        flow.table()
        flow.closing()
        flow.write(target) { canvas, page, total ->
            canvas.drawText(res.getString(R.string.pdf_page, page, total), Sheet.RIGHT, 768f, pen.text(9.5f, 400, Sheet.SOFT, right))
            val foot = if (business.web.isNotBlank()) business.web else business.email
            if (foot.isNotBlank()) canvas.drawText(pen.fit(foot, small, 300f).first, Sheet.M, 768f, pen.text(9.5f, 400, Sheet.SOFT))
            val mark = when (doc.status) { StoredStatus.VOID -> R.string.pdf_void; StoredStatus.DRAFT -> if (doc.number == null) R.string.pdf_draft else 0; else -> 0 }
            if (mark != 0) {
                val p = pen.text(96f, 800, 0x38A33A0C, Paint.Align.CENTER)
                canvas.save(); canvas.rotate(-32f, Sheet.W / 2, Sheet.H / 2)
                canvas.drawText(res.getString(mark), Sheet.W / 2, Sheet.H / 2 + 30f, p)
                canvas.restore()
            }
        }
    }

    private fun PageFlow.stack(items: List<Pair<String, android.text.TextPaint>>, x: Float, top: Float, width: Float): Float {
        var at = top
        items.forEach { (value, paint) ->
            pen.wrap(value, paint, width).forEach { part ->
                text(part, x, at + paint.textSize, paint)
                at += paint.textSize * 1.42f
            }
        }
        return at
    }

    private fun taxIdLine(taxId: String) = res.getString(if (Validation.isCedula(taxId)) R.string.pdf_cedula else R.string.pdf_rnc, taxId)

    private fun PageFlow.firstHeader() {
        val ops = mutableListOf<() -> Unit>()
        val title = res.kindTitle(doc.kind)
        val type = NcfType.of(doc.ncfType)
        val fiscal = doc.ncf != null && type != null
        val infoPaint = pen.text(12f, 400, onBand)
        val top = 34f
        var left = top
        val logo = data.logo
        if (logo != null) {
            val box = RectF(Sheet.M, top, Sheet.M + 132f, top + 46f)
            val inner = contained(logo, RectF(box.left + 7f, box.top + 5f, box.right - 7f, box.bottom - 5f), 0f, 0.5f)
            val plate = RectF(inner.left - 7f, box.top, inner.right + 7f, box.bottom)
            ops += { draw { it.drawRoundRect(plate, 6f, 6f, fill(PdfColors.WHITE)); it.drawContained(logo, inner) } }
            left = box.bottom + 10f
        }
        val info = buildList {
            if (business.taxId.isNotBlank()) add(taxIdLine(business.taxId) to infoPaint)
            if (business.address.isNotBlank()) add(business.address to infoPaint)
            if (business.phone.isNotBlank()) add(business.phone to infoPaint)
            if (business.email.isNotBlank()) add(business.email to infoPaint)
        }
        val bottom: Float
        if (fiscal) {
            // Formato de la Norma General 06-2018: emisor y fecha a la izquierda; tipo, NCF y vencimiento a la derecha.
            val names = listOf(business.tradeName to pen.text(14f, 800, onBand)) +
                (if (business.legalName.isNotBlank() && business.legalName != business.tradeName) listOf(business.legalName to infoPaint) else emptyList())
            val issuer = names + info + (res.getString(R.string.pdf_issue_date, dates.numeric(doc.issueDate)) to pen.text(12f, 700, onBand))
            ops += { stack(issuer, Sheet.M, left, 262f) }
            val leftEnd = left + issuer.sumOf { (v, p) -> pen.wrap(v, p, 262f).size * p.textSize * 1.42 }.toFloat()
            val (t, p) = pen.fit(title, pen.text(46f, 800, onBand, right), 250f)
            ops += { text(t, Sheet.RIGHT, top + 40f, p) }
            val voucher = buildList {
                add(context.voucherName(type) to pen.text(12.5f, 800, onBand, right))
                add("NCF: ${doc.ncf}" to pen.text(14f, 800, onBand, right))
                if (type.requiresExpiry && doc.ncfExpiry != null) add(res.getString(R.string.pdf_ncf_expiry, dates.numeric(doc.ncfExpiry)) to pen.text(12f, 400, onBand, right))
                data.snapshot.modifiedNcf?.let { add(res.getString(R.string.pdf_modified_ncf, it) to pen.text(12f, 700, onBand, right)) }
            }
            ops += { stack(voucher, Sheet.RIGHT, top + 54f, 250f) }
            bottom = maxOf(leftEnd, top + 54f + voucher.sumOf { it.second.textSize * 1.42 }.toFloat()) + 18f
        } else {
            val head = pen.text(13.5f, 800, onBand, right)
            // Sin logo, el nombre comercial ocupa su lugar y a la derecha queda la razón social.
            val names = if (logo != null) listOf(business.tradeName) + business.legalName.takeIf { it.isNotBlank() && it != business.tradeName }.let(::listOfNotNull)
                else listOfNotNull(business.legalName.takeIf { it.isNotBlank() && it != business.tradeName })
            if (logo == null) {
                val name = pen.wrap(business.tradeName, pen.text(19f, 800, onBand), 270f).take(2)
                ops += { name.forEachIndexed { i, v -> text(v, Sheet.M, top + 18f + i * 23f, pen.text(19f, 800, onBand)) } }
                left = top + name.size * 23f + 8f
            }
            val rightPaint = pen.text(12f, 400, onBand, right)
            val block = names.mapIndexed { i, v -> v to if (i == 0) head else rightPaint } + info.map { it.first to rightPaint }
            val blockHeight = block.sumOf { (v, p) -> pen.wrap(v, p, 230f).size * p.textSize * 1.42 }.toFloat()
            val (t, p) = pen.fit(title, pen.text(54f, 800, onBand), 300f)
            val base = maxOf(left + 14f + p.textSize * 0.78f, top + blockHeight - 4f)
            ops += { text(t, Sheet.M - 2f, base, p) }
            ops += { stack(block, Sheet.RIGHT, base + 4f - blockHeight, 230f) }
            bottom = base + 26f
        }
        draw { it.drawRect(0f, 0f, Sheet.W, bottom, fill(band)) }
        ops.forEach { it() }
        y = bottom + 24f
    }

    private fun PageFlow.nextHeader() {
        draw { it.drawRect(0f, 0f, Sheet.W, 12f, fill(band)) }
        text(pen.fit("${res.kindTitle(doc.kind)} $number · ${res.clientName(client)}", pen.text(10.5f, 700), Sheet.WIDTH).first, Sheet.M, 38f, pen.text(10.5f, 700))
        y = 56f
    }

    private fun PageFlow.columns() {
        val gap = 18f
        val w = (Sheet.WIDTH - 2 * gap) / 3
        val quote = doc.kind == DocKind.QUOTE
        val first = buildList {
            add(res.getString(if (quote) R.string.pdf_prepared_for else R.string.client) to label)
            add(res.clientName(client).ifBlank { "—" } to strong)
            if (client.taxId.isNotBlank()) add(taxIdLine(client.taxId) to body)
            if (client.address.isNotBlank()) add(client.address to body)
            if (client.phone.isNotBlank()) add(client.phone to body)
        }
        val second = buildList {
            add(res.kindTitle(doc.kind) to label)
            add((if (doc.number != null) res.getString(R.string.pdf_number, number) else number) to strong)
            if (quote) add(dates.long(doc.issueDate) to body)
            data.snapshot.modifiedNumber?.let { add(res.getString(R.string.pdf_modifies, Numbering.format(it)) to body) }
            if (doc.kind == DocKind.INVOICE && doc.ncf == null) add(res.getString(R.string.pdf_no_fiscal) to pen.text(12f, 700))
        }
        val third = buildList {
            if (quote) {
                doc.dueDate?.let {
                    add(res.getString(R.string.valid_until_label) to label)
                    add(dates.long(it) to strong)
                }
            } else {
                add(res.getString(R.string.date) to label)
                add(dates.long(doc.issueDate) to strong)
                if (doc.kind == DocKind.INVOICE && doc.dueDate != null) add(res.getString(R.string.due_long, dates.long(doc.dueDate)) to body)
            }
        }
        val top = y
        y = listOf(first, second, third).mapIndexed { i, c -> stack(c, Sheet.M + i * (w + gap), top, w) }.max() + 20f
    }

    private fun PageFlow.tableHeader() {
        val p = pen.text(10.5f, 700)
        val r = pen.text(10.5f, 700, align = right)
        text(res.getString(R.string.description), Sheet.M, y + 10f, p)
        text(res.getString(R.string.pdf_qty), qtyRight, y + 10f, r)
        text(res.getString(R.string.pdf_price), priceRight, y + 10f, r)
        text(res.getString(R.string.amount), Sheet.RIGHT, y + 10f, r)
        val at = y + 19f
        draw { it.hline(Sheet.M, Sheet.RIGHT, at, 1.5f, PdfColors.INK) }
        y = at + 1.5f
    }

    private fun PageFlow.table() {
        need(70f)
        tableHeader()
        val name = pen.text(12f, 700)
        val value = pen.text(12f, 400, align = right)
        val amount = pen.text(12f, 700, align = right)
        val severalRates = lines.map { it.taxRate }.filter { it != TaxRate.EXEMPT }.distinct().size > 1
        lines.forEach { l ->
            val parts = pen.wrap(l.description, name, nameWidth)
            val detail = listOfNotNull(
                if (l.taxRate == TaxRate.EXEMPT) res.getString(R.string.pdf_exempt) else if (severalRates) res.getString(R.string.itbis_rate, l.taxRate.percent) else null,
                if (l.discountValue > 0) res.getString(R.string.discount) + " " + (if (l.discountType == DiscountType.PERCENT) Percent.format(l.discountValue) + "%" else Money.plain(l.discountValue)) else null,
            ).joinToString(" · ")
            val height = 9.5f * 2 + parts.size * line + if (detail.isEmpty()) 0f else 13f
            if (y + height > Sheet.BOTTOM) { newPage(); tableHeader() }
            val base = y + 9.5f + 12f
            parts.forEachIndexed { i, part -> text(part, Sheet.M, base + i * line, name) }
            if (detail.isNotEmpty()) text(detail, Sheet.M, base + parts.size * line - 2f, small)
            fun cell(v: String, x: Float, width: Float, p: android.text.TextPaint) { val (t, fitted) = pen.fit(v, p, width); text(t, x, base, fitted) }
            cell(Quantity.format(l.qtyMilli), qtyRight, 56f, value)
            cell(Money.plain(l.priceCents), priceRight, 88f, value)
            cell(Money.plain(l.grossCents), Sheet.RIGHT, 98f, amount)
            y += height
            val at = y
            draw { it.hline(Sheet.M, Sheet.RIGHT, at - 0.75f, 0.75f, Sheet.LINE) }
        }
        if (doc.pricesIncludeTax) { need(18f); text(res.getString(R.string.pdf_prices_include), Sheet.M, y + 14f, small); y += 16f }
        y += 20f
    }

    private fun PageFlow.closing() {
        val boxWidth = 240f
        val x = Sheet.RIGHT - boxWidth
        val rows = buildList {
            add(res.getString(R.string.subtotal) to Money.plain(doc.subtotalCents))
            if (doc.discountCents > 0) add(res.getString(R.string.discount) to Money.plain(-doc.discountCents))
            TaxRate.entries.filter { r -> r != TaxRate.EXEMPT && lines.any { it.taxRate == r } }.forEach { r ->
                add(res.getString(R.string.itbis_rate, r.percent) to Money.plain(lines.filter { it.taxRate == r }.sumOf { it.taxCents }))
            }
        }
        val totalsHeight = rows.size * 21f + 6f + 52f
        // El bloque de totales nunca se parte entre dos páginas.
        need(totalsHeight)
        val top = y
        val page = index
        val value = pen.text(12f, 400, align = right)
        rows.forEachIndexed { i, (name, v) -> text(name, x, top + 12f + i * 21f, body); text(v, Sheet.RIGHT, top + 12f + i * 21f, value) }
        val boxTop = top + rows.size * 21f + 4f
        val boxColor = PdfColors.totalBox(band)
        val onBox = PdfColors.textOn(boxColor)
        draw { it.drawRoundRect(RectF(x, boxTop, Sheet.RIGHT, boxTop + 46f), 9f, 9f, fill(boxColor)) }
        text(res.getString(R.string.total), x + 14f, boxTop + 27.5f, pen.text(12f, 700, onBox))
        val (total, totalPaint) = pen.fit(Money.format(doc.totalCents, doc.currency), pen.text(21f, 800, onBox, right), boxWidth - 72f)
        text(total, Sheet.RIGHT - 14f, boxTop + 30f, totalPaint)

        // Texto de la izquierda: corre junto a los totales y sigue en otra página si es largo.
        val width = Sheet.WIDTH - boxWidth - 30f
        val notes = mutableListOf<Pair<String, android.text.TextPaint>>()
        fun section(title: Int, text: List<String>) {
            if (text.all { it.isBlank() }) return
            if (notes.isNotEmpty()) notes += "" to body
            notes += res.getString(title) to strong
            text.filter { it.isNotBlank() }.forEach { t -> pen.wrap(t, body, width).forEach { notes += it to body } }
        }
        if (doc.kind == DocKind.INVOICE) section(R.string.pdf_payment, data.snapshot.accounts.map { a -> listOf(a.bank, a.number, a.holder).filter { it.isNotBlank() }.joinToString(" · ") })
        section(if (doc.kind == DocKind.CREDIT_NOTE) R.string.credit_reason else R.string.notes, listOf(doc.notes))
        section(R.string.terms, listOf(doc.terms))
        var at = top
        notes.forEach { (t, p) ->
            if (at + line > Sheet.BOTTOM) { newPage(); at = y }
            if (t.isNotEmpty()) text(t, Sheet.M, at + 12f, p)
            at += if (t.isEmpty()) 9f else line
        }
        y = maxOf(at, if (index == page) top + totalsHeight else at) + 14f
        ending()
    }

    private fun PageFlow.ending() {
        val copy = when {
            isCopy && doc.ncf != null -> R.string.pdf_copy_fiscal
            isCopy -> R.string.pdf_copy
            doc.ncf != null -> R.string.pdf_original
            doc.kind == DocKind.QUOTE -> R.string.pdf_quote_note
            else -> R.string.pdf_no_fiscal_note
        }
        val notePaint = pen.text(10.5f, 400, Sheet.SOFT, right)
        val noteLines = pen.wrap(res.getString(copy), notePaint, 240f)
        val quote = doc.kind == DocKind.QUOTE
        val height = if (quote) 92f else noteLines.size * 15f + 6f
        need(height)
        // Queda al pie de la última página, como en la maqueta.
        val bottom = Sheet.BOTTOM
        noteLines.forEachIndexed { i, t -> text(t, Sheet.RIGHT, bottom - (noteLines.size - 1 - i) * 15f - 2f, notePaint) }
        if (quote) {
            val lineY = bottom - 34f
            data.signature?.let { s -> draw { it.drawContained(s, RectF(Sheet.M, lineY - 56f, Sheet.M + 230f, lineY - 2f), 0f, 1f) } }
            draw { it.hline(Sheet.M, Sheet.M + 240f, lineY, 1.1f, PdfColors.INK) }
            text(res.getString(R.string.pdf_accepted), Sheet.M, lineY + 15f, pen.text(10.5f, 700))
            val signed = doc.signedAt?.takeIf { data.signature != null }?.let { res.getString(R.string.pdf_signed, dates.dateTime(it)) } ?: res.getString(R.string.pdf_sign_here)
            text(signed, Sheet.M, lineY + 30f, pen.text(10.5f))
        }
    }
}
