package com.negovia.app

import com.negovia.app.domain.Balance
import com.negovia.app.domain.DocKind
import com.negovia.app.domain.DocStatus
import com.negovia.app.domain.MessageTemplate
import com.negovia.app.domain.Ncf
import com.negovia.app.domain.NcfType
import com.negovia.app.domain.Numbering
import com.negovia.app.domain.PdfColors
import com.negovia.app.domain.SequenceState
import com.negovia.app.domain.StatusRules
import com.negovia.app.domain.StoredStatus
import com.negovia.app.domain.Validation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RulesTest {
    private val today: LocalDate = LocalDate.of(2026, 12, 30)
    private fun invoice(paid: Long, credited: Long = 0, due: LocalDate = today) =
        StatusRules.statusOf(DocKind.INVOICE, StoredStatus.ISSUED, due, today, Balance(1000, paid, credited))

    @Test fun `estados de factura`() {
        assertEquals(DocStatus.PENDING, invoice(0))
        assertEquals(DocStatus.PARTIAL, invoice(400))
        assertEquals(DocStatus.PAID, invoice(1000))
        assertEquals(DocStatus.OVERDUE, invoice(400, due = today.minusDays(1)))
        assertEquals(DocStatus.PAID, invoice(1000, due = today.minusDays(9)))
        assertEquals(DocStatus.PAID, invoice(600, credited = 400))
        assertEquals(DocStatus.VOID, invoice(0, credited = 1000))
        assertEquals(500L, Balance(1000, 1000, 500).inFavor)
    }

    @Test fun `estados de cotizacion`() {
        fun quote(s: StoredStatus, due: LocalDate = today) = StatusRules.statusOf(DocKind.QUOTE, s, due, today, Balance(1000, 0, 0))
        assertEquals(DocStatus.DRAFT, quote(StoredStatus.DRAFT))
        assertEquals(DocStatus.SENT, quote(StoredStatus.SENT))
        assertEquals(DocStatus.EXPIRED, quote(StoredStatus.SENT, today.minusDays(1)))
        assertEquals("aceptada no vence", DocStatus.ACCEPTED, quote(StoredStatus.ACCEPTED, today.minusDays(1)))
    }

    @Test fun `numeracion`() {
        assertEquals("0048", Numbering.format(48))
        assertEquals("REC-0035", Numbering.receipt(35))
        assertEquals(35, Numbering.parseReceipt("rec-0035"))
        assertEquals(12345, Numbering.parseReceipt("REC-12345"))
        assertNull(Numbering.parseReceipt("7501234567890"))
        assertEquals(7, Numbering.nextFree(5) { it in listOf(5, 6) })
        assertEquals("Factura-0048-Ferretería-Los-Pinos.pdf", Numbering.fileName("Factura", "0048", "Ferretería \"Los/Pinos\""))
        assertEquals("Factura-0048.pdf", Numbering.fileName("Factura", "0048", "***"))
    }

    @Test fun `NCF`() {
        assertEquals("B0100000048", Ncf.format(NcfType.B01, 48))
        assertTrue(Ncf.isValid("B0100000048"))
        assertFalse(Ncf.isValid("E310000000048"))
        assertTrue(Ncf.isValidElectronic("E310000000048"))
        val s = SequenceState(1, 50, 45, LocalDate.of(2026, 12, 30))
        assertEquals(6, s.remaining)
        assertTrue(s.isLow)
        assertTrue("sirve hasta el último día", s.isUsable(today))
        assertFalse(s.isUsable(today.plusDays(1)))
        assertFalse(SequenceState(1, 50, 51, null).isUsable(today))
        assertFalse(NcfType.B02.requiresExpiry)
        assertTrue(NcfType.B01.requiresTaxId)
    }

    @Test fun `validaciones`() {
        assertTrue(Validation.isTaxId("131-23456-7"))
        assertTrue(Validation.isTaxId("00112345678"))
        assertFalse(Validation.isTaxId("1234567890"))
        assertEquals("001-1234567-8", Validation.formatTaxId("00112345678"))
        assertTrue(Validation.isPhone("(809) 555-0148"))
        assertFalse(Validation.isPhone("555-0148"))
        assertEquals("809-555-0148", Validation.formatPhone("8095550148"))
        assertTrue(Validation.isEmail("compras@lospinos.example"))
        listOf("a@b", "a b@c.com", "@c.com", "a@.com").forEach { assertFalse(it, Validation.isEmail(it)) }
        assertEquals(Validation.nameKey("  NÓMINA "), Validation.nameKey("nomina"))
    }

    @Test fun `mensajes con variables`() {
        val text = MessageTemplate.fill("Hola {cliente}: {numero}, {total}, {vencimiento} {otra}", "Ana {total}", "0048", "RD$ 9,440.00", "14 de enero")
        assertEquals("Hola Ana {total}: 0048, RD$ 9,440.00, 14 de enero {otra}", text)
        assertEquals("Hi Ana 0048", MessageTemplate.fill("Hi {client} {number}", "Ana", "0048", "", ""))
    }

    @Test fun `todo color del PDF tiene texto legible`() {
        val sweep = (0..255 step 15).flatMap { r -> (0..255 step 15).flatMap { g -> (0..255 step 15).map { b -> (0xFF shl 24) or (r shl 16) or (g shl 8) or b } } }
        (sweep + PdfColors.Named.entries.map { it.argb } + PdfColors.SKY_LIGHT).forEach { c ->
            assertTrue(PdfColors.toHex(c), PdfColors.contrast(c, PdfColors.textOn(c)) >= 4.5)
            assertTrue(PdfColors.toHex(c), PdfColors.contrast(PdfColors.totalBox(c), PdfColors.textOn(PdfColors.totalBox(c))) >= 4.5)
        }
        assertEquals(PdfColors.INK, PdfColors.textOn(PdfColors.SKY))
        assertEquals(PdfColors.WHITE, PdfColors.textOn(PdfColors.BLUE))
        assertEquals(PdfColors.SKY, PdfColors.parseHex("8ad2ff"))
        assertNull(PdfColors.parseHex("#12"))
    }

    @Test fun `factura sin vencimiento nunca vence y el mensaje no lo menciona`() {
        assertEquals(DocStatus.PENDING, StatusRules.statusOf(DocKind.INVOICE, StoredStatus.ISSUED, null, LocalDate.of(2099, 1, 1), Balance(1000, 0, 0)))
        fun fill(t: String) = MessageTemplate.fill(t, "Ana", "0048", "RD$ 9,440.00", "")
        assertEquals("Hola, Ana. Le comparto la factura 0048 por RD$ 9,440.00. Gracias.", fill("Hola, {cliente}. Le comparto la factura {numero} por {total}, con vencimiento el {vencimiento}. Gracias."))
        assertEquals("Hola. Factura 0048", MessageTemplate.fill("Hola, {cliente}. Factura {numero}", "", "0048", "1", "x"))
        assertEquals("Invoice 0048 for RD$ 9,440.00. Thanks.", fill("Invoice {number} for {total}, due {due}. Thanks."))
        assertEquals("Factura 0048. Total RD$ 9,440.00", fill("Factura {numero} (vence {vencimiento}). Total {total}"))
    }
}
