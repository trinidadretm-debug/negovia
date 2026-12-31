package com.negovia.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.RGBLuminanceSource
import com.negovia.app.data.AccountData
import com.negovia.app.data.AppJson
import com.negovia.app.data.BusinessData
import com.negovia.app.data.ClientData
import com.negovia.app.data.FileStore
import com.negovia.app.data.IssueSnapshot
import com.negovia.app.data.PaymentRepository
import com.negovia.app.data.ReceiptFormat
import com.negovia.app.data.ReceiptSnapshot
import com.negovia.app.data.SavedPrinter
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.NegoviaDatabase
import com.negovia.app.data.PrinterLanguage
import com.negovia.app.data.PrinterLink
import com.negovia.app.data.db.DocumentEntity
import com.negovia.app.data.db.LineEntity
import com.negovia.app.data.db.ReceiptEntity
import com.negovia.app.domain.Currency
import com.negovia.app.domain.DocKind
import com.negovia.app.domain.DocumentCalculator
import com.negovia.app.domain.PdfColors
import com.negovia.app.domain.StoredStatus
import com.negovia.app.domain.TaxRate
import com.negovia.app.pdf.DocumentData
import com.negovia.app.pdf.DocumentRenderer
import com.negovia.app.pdf.PdfPages
import com.negovia.app.pdf.ReceiptRenderer
import com.negovia.app.print.PrinterService
import com.negovia.app.print.Raster
import com.negovia.app.ui.payments.BarcodeReader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/** Dibuja documentos y recibos reales en Android y deja las páginas en filesDir/render para revisarlas a ojo. */
@RunWith(AndroidJUnit4::class)
class RenderTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = FileStore(context)
    // Se arma a mano: build() no lee la base ni los ajustes reales del teléfono.
    private val renderer = SettingsRepository(context).let { ReceiptRenderer(context, files, PaymentRepository(NegoviaDatabase.inMemory(context), it), it) }
    private val out = File(context.filesDir, "render").apply { mkdirs() }

    private val business = BusinessData("Servicios Técnicos Rivera", "Rivera Servicios Técnicos, SRL", "101-00000-1", "809-555-0100", "ventas@rivera.example", "Av. Ejemplo 25, Santo Domingo", "rivera.example")
    private val client = ClientData("Ferretería Los Pinos", "131-00000-2", "809-555-0148", "compras@lospinos.example", "Calle Duarte 10, Santiago")

    private fun logo(): Bitmap = Bitmap.createBitmap(600, 200, Bitmap.Config.ARGB_8888).also { b ->
        Canvas(b).apply {
            drawOval(RectF(10f, 10f, 190f, 190f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B69B7.toInt() })
            drawText("RIVERA", 210f, 135f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFC2500F.toInt(); textSize = 100f; isFakeBoldText = true })
        }
    }

    private fun data(
        kind: DocKind, lines: List<LineEntity>, ncf: Boolean = false, color: Int = PdfColors.SKY, notes: String = "Garantía de 90 días en la reparación.", terms: String = "",
        withLogo: Boolean = true, status: StoredStatus = StoredStatus.ISSUED, signature: Bitmap? = null, discount: Long = 0,
    ): DocumentData {
        val base = DocumentEntity(kind = kind, number = 48, status = status, issueDate = LocalDate.of(2026, 12, 30), dueDate = LocalDate.of(2027, 1, 14), notes = notes, terms = terms, discountValue = discount, createdAt = 0, updatedAt = 0)
        val t = DocumentCalculator.calculate(lines.map { it.toInput() }, base.discount, false)
        val doc = base.copy(
            subtotalCents = t.subtotal, discountCents = t.discount, taxCents = t.tax, totalCents = t.total, ncfType = if (ncf) "B01" else null, ncf = if (ncf) "B0100000048" else null,
            ncfExpiry = if (ncf) LocalDate.of(2027, 12, 31) else null, signedAt = if (signature != null) 1798661700000 else null,
        )
        val full = lines.mapIndexed { i, l -> l.copy(grossCents = t.lines[i].gross, baseCents = t.lines[i].base, taxCents = t.lines[i].tax) }
        return DocumentData(doc, full, IssueSnapshot(business, client, listOf(AccountData("Banco Ejemplo", "000-000000-0", "Rivera SRL")), color), if (withLogo) logo() else null, signature)
    }

    private fun line(text: String, qty: Long, price: Long, tax: TaxRate = TaxRate.ITBIS18) = LineEntity(documentId = 1, position = 0, description = text, qtyMilli = qty, priceCents = price, taxRate = tax)
    private val mandatory get() = listOf(line("Reparación de tarjeta inverter", 1000, 450_000), line("Capacitor 450 V", 2000, 65_000), line("Mantenimiento preventivo", 1000, 220_000))

    private fun render(name: String, data: DocumentData, language: String): Int = runBlocking {
        val file = File(out, "$name.pdf")
        DocumentRenderer(context, data, language).render(file)
        val n = PdfPages.count(file)
        for (i in 0 until n) File(out, "$name-${i + 1}.png").outputStream().use { PdfPages.page(file, i, 918).compress(Bitmap.CompressFormat.PNG, 100, it) }
        n
    }

    @Test fun invoices() {
        assertEquals(944_000L, data(DocKind.INVOICE, mandatory).doc.totalCents)
        assertEquals(1, render("factura-es", data(DocKind.INVOICE, mandatory), "es"))
        assertEquals(2, render("factura-ncf", data(DocKind.INVOICE, mandatory + line("Libro técnico exento", 1000, 100_000, TaxRate.EXEMPT) + line("Producto al 16", 1500, 33_333, TaxRate.ITBIS16), ncf = true, color = PdfColors.Named.NAVY.argb, discount = 1000), "es"))
        assertEquals(1, render("factura-ncf-en", data(DocKind.INVOICE, mandatory, ncf = true), "en"))
        assertEquals(1, render("factura-una-linea", data(DocKind.INVOICE, mandatory.take(1), withLogo = false), "en"))
    }

    @Test fun longInvoice() {
        val many = (1..60).map { i -> line(if (i % 9 == 0) "Línea $i con una descripción larga que debe ocupar varias líneas sin cortarse ni montarse sobre la cantidad, el precio o el importe de la derecha" else "Servicio número $i", 1000L * i, 123_456L + i) }
        val pages = render("factura-60", data(DocKind.INVOICE, many, terms = "Condición larga. ".repeat(80)), "es")
        assertTrue("páginas: $pages", pages in 4..8)
    }

    @Test fun quotes() {
        val signature = Bitmap.createBitmap(500, 160, Bitmap.Config.ARGB_8888).also { Canvas(it).drawText("Ana Pérez", 20f, 110f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 90f; color = PdfColors.INK; textSkewX = -0.3f }) }
        assertEquals(1, render("cotizacion", data(DocKind.QUOTE, mandatory, color = PdfColors.SKY_LIGHT, notes = "", terms = "50% para iniciar y 50% al entregar.", status = StoredStatus.ACCEPTED, signature = signature), "es"))
        assertEquals(1, render("cotizacion-en", data(DocKind.QUOTE, mandatory, color = PdfColors.SKY_LIGHT, status = StoredStatus.VOID), "en"))
    }

    @Test fun receipts() {
        val path = "logos/render-test.png"
        files.file(path).apply { parentFile!!.mkdirs(); outputStream().use { logo().compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val snapshot = ReceiptSnapshot(business.copy(logoPath = path), client, 1, 48, "B0100000048", Currency.DOP, "", "transfer", "884210", LocalDate.of(2026, 12, 30).toEpochDay(), 1798661700000, 944_000, 500_000, 444_000, PdfColors.SKY)
        val receipt = ReceiptEntity(id = 1, paymentId = 1, number = 35, language = "es", snapshotJson = AppJson.encodeToString(ReceiptSnapshot.serializer(), snapshot), createdAt = 0)
        for (format in ReceiptFormat.entries) for (lang in listOf("es", "en")) {
            val art = renderer.build(if (lang == "en") receipt.copy(voided = true) else receipt, snapshot, ReceiptRenderer.Options(format, lang, copy = lang == "en"))
            val mm = when (format) { ReceiptFormat.MM58 -> 48; ReceiptFormat.MM80 -> 72; ReceiptFormat.STICKER -> 50; ReceiptFormat.LETTER -> 216 }
            val bitmap = art.bitmap(mm * 8)
            File(out, "recibo-${format.name}-$lang.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            art.writePdf(File(out, "recibo-${format.name}-$lang.pdf"))
            // Lo que imprime la térmica, ya en blanco y negro puro, tiene que poder escanearse.
            val r = Raster.of(bitmap)
            val pixels = IntArray(r.width * r.height) { i -> val x = i % r.width; val y = i / r.width; if (r.bytes[y * r.stride + x / 8].toInt() and (0x80 shr (x % 8)) != 0) Color.BLACK else Color.WHITE }
            assertEquals("$format $lang", "REC-0035", BarcodeReader.read(RGBLuminanceSource(r.width, r.height, pixels)))
            if (format != ReceiptFormat.LETTER) for (l in PrinterLanguage.entries) assertTrue(PrinterService.encode(art, format, SavedPrinter(PrinterLink.NETWORK, "x", "x", language = l), 50, 30).size > 1000)
        }
    }
}
