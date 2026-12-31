package com.negovia.app.pdf

import com.negovia.app.i18n.clientName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.google.zxing.BarcodeFormat
import com.google.zxing.oned.Code128Writer
import com.negovia.app.R
import com.negovia.app.data.FileStore
import com.negovia.app.data.PaymentRepository
import com.negovia.app.data.ReceiptFormat
import com.negovia.app.data.ReceiptSnapshot
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.ReceiptEntity
import com.negovia.app.data.snapshot
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.Money
import com.negovia.app.domain.Numbering
import com.negovia.app.domain.PdfColors
import com.negovia.app.domain.Validation
import com.negovia.app.domain.fail
import com.negovia.app.i18n.Dates
import com.negovia.app.i18n.localized
import com.negovia.app.i18n.methodName
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil

/** Un recibo dibujado una vez para cualquier destino: PDF, imagen, rollo térmico o etiqueta. */
class ReceiptArt(val widthPt: Float, val heightPt: Float, private val ops: (Canvas) -> Unit) {
    fun draw(canvas: Canvas) = ops(canvas)

    /** Imagen con [widthPx] píxeles de ancho. Para impresoras térmicas son 8 puntos por milímetro. */
    fun bitmap(widthPx: Int): Bitmap {
        val k = widthPx / widthPt
        val b = Bitmap.createBitmap(widthPx, ceil(heightPt * k - 0.01f).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.WHITE)
        draw(Canvas(b).apply { scale(k, k) })
        return b
    }

    fun writePdf(target: File) {
        val pdf = PdfDocument()
        try {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(ceil(widthPt).toInt(), ceil(heightPt).toInt(), 1).create())
            draw(page.canvas)
            pdf.finishPage(page)
            target.outputStream().use(pdf::writeTo)
        } finally { pdf.close() }
    }
}

object Barcode {
    /** Módulos del Code 128 (true = barra), sin la zona de silencio. */
    fun modules(text: String): BooleanArray {
        val matrix = Code128Writer().encode(text, BarcodeFormat.CODE_128, 1, 1, mapOf(com.google.zxing.EncodeHintType.MARGIN to 0))
        val all = BooleanArray(matrix.width) { matrix.get(it, 0) }
        return all.copyOfRange(all.indexOfFirst { it }, all.indexOfLast { it } + 1)
    }

    /** Zona de silencio reglamentaria: diez módulos a cada lado. */
    const val QUIET = 10

    /**
     * Dibuja el código centrado. El módulo se ajusta a puntos enteros de impresora (8 por mm) para que
     * las barras no queden borrosas.
     */
    fun draw(canvas: Canvas, text: String, centerX: Float, top: Float, maxWidth: Float, height: Float) {
        val bars = modules(text)
        val dot = 72f / 25.4f / 8f
        val module = dot * (maxWidth / dot / (bars.size + 2 * QUIET)).toInt().coerceIn(1, 3)
        // Alineado con la rejilla de puntos: así el módulo ocupa siempre los mismos puntos.
        val left = Math.round((centerX - bars.size * module / 2) / dot) * dot
        val paint = Paint().apply { color = Color.BLACK; isAntiAlias = false }
        var i = 0
        while (i < bars.size) {
            if (!bars[i]) { i++; continue }
            var end = i
            while (end < bars.size && bars[end]) end++
            canvas.drawRect(left + i * module, top, left + end * module, top + height, paint)
            i = end
        }
    }
}

private const val MM = 72f / 25.4f

@Singleton
class ReceiptRenderer @Inject constructor(
    @ApplicationContext private val context: Context, private val files: FileStore, private val payments: PaymentRepository, private val settings: SettingsRepository,
) {
    class Options(val format: ReceiptFormat, val language: String, val copy: Boolean, val widthMm: Int = 50, val heightMm: Int = 30)

    suspend fun options(receipt: ReceiptEntity, format: ReceiptFormat, language: String, copy: Boolean): Options =
        settings.get().let { Options(format, language, copy, it.stickerWidthMm, it.stickerHeightMm) }

    suspend fun art(receipt: ReceiptEntity, options: Options): ReceiptArt = withContext(Dispatchers.Default) { build(receipt, receipt.snapshot(), options) }

    suspend fun file(receipt: ReceiptEntity, options: Options, png: Boolean): File = withContext(Dispatchers.IO) {
        val art = art(receipt, options)
        val res = context.localized(options.language).resources
        val prefix = res.getString(R.string.receipt)
        val name = Numbering.fileName(prefix, Numbering.format(receipt.number), res.clientName(receipt.snapshot().client))
        if (!png) files.shareFile(name).also(art::writePdf)
        else files.shareFile(name.removeSuffix(".pdf") + ".png").also { f ->
            f.outputStream().use { art.bitmap(if (options.format == ReceiptFormat.LETTER) 1224 else 864).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    suspend fun load(id: Long): ReceiptEntity = payments.receipt(id) ?: fail(ErrorCode.NOT_FOUND)

    fun build(receipt: ReceiptEntity, s: ReceiptSnapshot, o: Options): ReceiptArt = when (o.format) {
        ReceiptFormat.MM58 -> roll(receipt, s, o, 48f * MM, 7.6f)
        ReceiptFormat.MM80 -> roll(receipt, s, o, 72f * MM, 9.6f)
        ReceiptFormat.LETTER -> letter(receipt, s, o)
        ReceiptFormat.STICKER -> sticker(receipt, s, o)
    }

    private inner class Texts(receipt: ReceiptEntity, s: ReceiptSnapshot, o: Options) {
        val res = context.localized(o.language).resources
        private val dates = Dates(o.language)
        val code = Numbering.receipt(receipt.number)
        val title = res.getString(R.string.receipt_title, Numbering.format(receipt.number))
        val issuer = listOfNotNull(
            s.business.taxId.takeIf { it.isNotBlank() }?.let { res.getString(if (Validation.isCedula(it)) R.string.pdf_cedula else R.string.pdf_rnc, it) },
            s.business.address.takeIf { it.isNotBlank() }, s.business.phone.takeIf { it.isNotBlank() },
        )
        // La hora es la del registro; si el cobro se anotó con otra fecha, solo se muestra esa fecha.
        val moment = LocalDate.ofEpochDay(s.dateEpochDay).let { day ->
            val stamp = java.time.Instant.ofEpochMilli(s.timestamp).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            if (day == stamp) dates.dateTime(s.timestamp) else dates.numeric(day)
        }
        val facts = listOfNotNull(
            res.getString(R.string.date) to moment,
            res.getString(R.string.client) to res.clientName(s.client),
            s.client.taxId.takeIf { it.isNotBlank() }?.let { res.getString(R.string.tax_id_short) to it },
            res.getString(R.string.invoice) to Numbering.format(s.invoiceNumber),
            s.ncf?.let { "NCF" to it },
            res.getString(R.string.method) to res.methodName(s.methodBuiltin, s.methodName),
            s.reference.takeIf { it.isNotBlank() }?.let { res.getString(R.string.reference) to it },
        )
        val amounts = listOf(res.getString(R.string.invoice_total) to Money.plain(s.invoiceTotal), res.getString(R.string.balance_due) to Money.plain(s.balance))
        val paidLabel = res.getString(R.string.paid_amount)
        val paid = Money.format(s.paid, s.currency)
        val marks = listOfNotNull(if (receipt.voided) res.getString(R.string.receipt_void) else null, if (o.copy) res.getString(R.string.receipt_copy) else null)
        val thanks = res.getString(R.string.receipt_thanks)
        val note = res.getString(R.string.receipt_note)
    }

    /** Logo en grises para que la impresora térmica no convierta los colores claros en manchas. */
    private val gray = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) }

    /** Rollo térmico: ancho imprimible fijo, alto según el contenido, blanco y negro. */
    private fun roll(receipt: ReceiptEntity, s: ReceiptSnapshot, o: Options, w: Float, size: Float): ReceiptArt {
        val t = Texts(receipt, s, o)
        val pen = Pen(context)
        val black = PdfColors.BLACK
        val ops = mutableListOf<(Canvas) -> Unit>()
        var y = size * 0.6f
        val lh = 1.38f
        fun centered(text: String, sz: Float, weight: Int) {
            val p = pen.text(sz, weight, black, Paint.Align.CENTER)
            pen.wrap(text, p, w).forEach { part -> val b = y + sz; ops += { it.drawText(part, w / 2, b, p) }; y += sz * lh }
        }
        fun dashes() {
            y += size * 0.5f
            val at = y
            val p = Paint().apply { color = black; strokeWidth = 0.9f; style = Paint.Style.STROKE; pathEffect = DashPathEffect(floatArrayOf(3.2f, 2.4f), 0f) }
            ops += { it.drawLine(0f, at, w, at, p) }
            y += size * 0.7f
        }
        fun pair(label: String, value: String) {
            val lp = pen.text(size, 400, black)
            val vp = pen.text(size, 600, black, Paint.Align.RIGHT)
            val lw = lp.measureText(label)
            val parts = pen.wrap(value, vp, w - lw - size)
            val b = y + size
            ops += { it.drawText(label, 0f, b, lp) }
            parts.forEachIndexed { i, part -> ops += { it.drawText(part, w, b + i * size * lh, vp) } }
            y += maxOf(1, parts.size) * size * lh + size * 0.12f
        }

        s.business.logoPath?.let(files::loadBitmap)?.let { logo ->
            val box = contained(logo, RectF(w * 0.2f, y, w * 0.8f, y + size * 5f))
            ops += { it.drawBitmap(logo, null, box, gray) }
            y = box.bottom + size * 0.6f
        }
        centered(s.business.tradeName, size * 1.3f, 800)
        t.issuer.forEach { centered(it, size, 400) }
        dashes()
        centered(t.title, size * 1.35f, 800)
        t.marks.forEach { centered(it, size * 1.35f, 800) }
        y += size * 0.3f
        t.facts.forEach { (a, b) -> pair(a, b) }
        dashes()
        t.amounts.forEach { (a, b) -> pair(a, b) }
        y += size * 0.5f
        val boxTop = y
        val boxH = size * 2.9f
        val lp = pen.text(size * 1.1f, 800, black)
        val (amount, ap) = pen.fit(t.paid, pen.text(size * 1.75f, 800, black, Paint.Align.RIGHT), w - lp.measureText(t.paidLabel) - size * 2.4f)
        ops += { c ->
            c.drawRect(0.8f, boxTop, w - 0.8f, boxTop + boxH, Paint().apply { color = black; style = Paint.Style.STROKE; strokeWidth = 1.5f })
            c.drawText(t.paidLabel, size * 0.8f, boxTop + boxH / 2 + size * 0.4f, lp)
            c.drawText(amount, w - size * 0.8f, boxTop + boxH / 2 + ap.textSize * 0.36f, ap)
        }
        y += boxH + size * 1.1f
        val codeTop = y
        ops += { Barcode.draw(it, t.code, w / 2, codeTop, w, size * 4.2f) }
        y += size * 4.4f
        centered(t.code, size, 700)
        y += size * 0.4f
        centered(t.thanks, size, 600)
        centered(t.note, size * 0.86f, 400)
        y += size * 0.8f
        return ReceiptArt(w, y) { c -> ops.forEach { it(c) } }
    }

    /** Etiqueta adhesiva: medida fija y solo lo esencial. */
    private fun sticker(receipt: ReceiptEntity, s: ReceiptSnapshot, o: Options): ReceiptArt {
        val t = Texts(receipt, s, o)
        val pen = Pen(context)
        val black = PdfColors.BLACK
        val w = o.widthMm * MM
        val h = o.heightMm * MM
        val pad = 1.6f * MM
        val inner = w - 2 * pad
        val codeText = (h * 0.085f).coerceIn(5f, 9f)
        val codeHeight = (h * 0.2f).coerceAtMost(12f * MM)
        val lines = buildList {
            add(Triple(s.business.tradeName, 1.15f, 800))
            add(Triple((t.marks.firstOrNull()?.let { "$it · " } ?: "") + t.title, 1f, 700))
            add(Triple(t.res.clientName(s.client), 1f, 400))
            add(Triple(t.facts.first().second + " · " + t.res.getString(R.string.invoice) + " " + Numbering.format(s.invoiceNumber), 0.9f, 400))
            add(Triple(t.paidLabel + " " + t.paid, 1.4f, 800))
            if (s.balance > 0) add(Triple(t.res.getString(R.string.balance_due) + " " + Money.plain(s.balance), 1f, 600))
        }
        val free = h - 2 * pad - codeHeight - codeText * 1.25f
        val unit = (free / (lines.sumOf { it.second.toDouble() }.toFloat() * 1.24f)).coerceAtMost(16f)
        return ReceiptArt(w, h) { c ->
            var y = pad
            lines.forEach { (text, k, weight) ->
                val size = unit * k
                val (fit, p) = pen.fit(text, pen.text(size, weight, black), inner, size * 0.7f)
                c.drawText(fit, pad, y + size * 0.95f, p)
                y += size * 1.24f
            }
            val top = h - pad - codeText * 1.2f - codeHeight
            Barcode.draw(c, t.code, w / 2, top, w, codeHeight)
            c.drawText(t.code, w / 2, h - pad, pen.text(codeText, 700, black, Paint.Align.CENTER))
        }
    }

    private fun letter(receipt: ReceiptEntity, s: ReceiptSnapshot, o: Options): ReceiptArt {
        val t = Texts(receipt, s, o)
        val pen = Pen(context)
        val band = s.color
        val on = PdfColors.textOn(band)
        val logo = s.business.logoPath?.let(files::loadBitmap)
        return ReceiptArt(Sheet.W, Sheet.H) { c ->
            val rightPaint = pen.text(12f, 400, on, Paint.Align.RIGHT)
            c.drawRect(0f, 0f, Sheet.W, 176f, fill(band))
            if (logo != null) {
                val inner = contained(logo, RectF(Sheet.M + 7f, 39f, Sheet.M + 125f, 75f), 0f)
                c.drawRoundRect(RectF(inner.left - 7f, 34f, inner.right + 7f, 80f), 6f, 6f, fill(PdfColors.WHITE))
                c.drawContained(logo, inner)
            }
            val (name, np) = pen.fit(s.business.tradeName, pen.text(14f, 800, on, Paint.Align.RIGHT), 280f)
            c.drawText(name, Sheet.RIGHT, 52f, np)
            var y = 70f
            t.issuer.flatMap { pen.wrap(it, rightPaint, 260f) }.take(5).forEach { c.drawText(it, Sheet.RIGHT, y, rightPaint); y += 17f }
            val (title, tp) = pen.fit(t.title, pen.text(34f, 800, on), Sheet.WIDTH)
            c.drawText(title, Sheet.M, 156f, tp)

            y = 214f
            if (t.marks.isNotEmpty()) { c.drawText(t.marks.joinToString(" · ").uppercase(), Sheet.M, y, pen.text(18f, 800, 0xFFA33A0C.toInt())); y += 28f }
            fun row(label: String, value: String) {
                val vp = pen.text(12.5f, 700, align = Paint.Align.RIGHT)
                val parts = pen.wrap(value, vp, 330f)
                c.drawText(label, Sheet.M, y, pen.text(12.5f, 400, Sheet.SOFT))
                parts.forEachIndexed { i, part -> c.drawText(part, Sheet.RIGHT, y + i * 17f, vp) }
                y += (maxOf(1, parts.size) - 1) * 17f + 10f
                c.hline(Sheet.M, Sheet.RIGHT, y, 0.75f, Sheet.LINE)
                y += 20f
            }
            (t.facts + t.amounts).forEach { (a, b) -> row(a, b) }
            y += 4f
            val box = PdfColors.totalBox(band)
            val onBox = PdfColors.textOn(box)
            c.drawRoundRect(RectF(Sheet.M, y, Sheet.RIGHT, y + 58f), 10f, 10f, fill(box))
            c.drawText(t.paidLabel, Sheet.M + 18f, y + 35f, pen.text(15f, 700, onBox))
            val (paid, pp) = pen.fit(t.paid, pen.text(27f, 800, onBox, Paint.Align.RIGHT), 340f)
            c.drawText(paid, Sheet.RIGHT - 18f, y + 38f, pp)
            y += 96f
            Barcode.draw(c, t.code, Sheet.W / 2, y, 220f, 44f)
            c.drawText(t.code, Sheet.W / 2, y + 60f, pen.text(11f, 700, align = Paint.Align.CENTER))
            c.drawText(t.thanks, Sheet.W / 2, y + 92f, pen.text(13f, 700, align = Paint.Align.CENTER))
            c.drawText(t.note, Sheet.W / 2, y + 110f, pen.text(10.5f, 400, Sheet.SOFT, Paint.Align.CENTER))
        }
    }
}
