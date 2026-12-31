package com.negovia.app

import com.google.zxing.RGBLuminanceSource
import com.negovia.app.backup.BackupCrypto
import com.negovia.app.domain.AppException
import com.negovia.app.domain.ErrorCode
import com.negovia.app.pdf.Barcode
import com.negovia.app.print.EscPos
import com.negovia.app.print.Raster
import com.negovia.app.print.Tspl
import com.negovia.app.ui.payments.BarcodeReader
import com.negovia.app.ui.reports.ReportCsv
import com.negovia.app.ui.reports.ReportPeriod
import com.negovia.app.ui.reports.ReportQuery
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class OutputTest {
    private fun seal(data: ByteArray, password: String) =
        ByteArrayOutputStream().also { BackupCrypto.encrypt(ByteArrayInputStream(data), it, password.toCharArray(), 2_000) }.toByteArray()
    private fun open(data: ByteArray, password: String) =
        ByteArrayOutputStream().also { BackupCrypto.decrypt(ByteArrayInputStream(data), it, password.toCharArray()) }.toByteArray()
    private fun expect(code: ErrorCode, block: () -> Unit) {
        try { block() } catch (e: AppException) { assertEquals(code, e.code); return }
        fail("se esperaba $code")
    }

    @Test fun `la copia cifrada se recupera igual en cualquier tamano`() {
        for (size in listOf(0, 1, 256 * 1024 - 1, 256 * 1024, 256 * 1024 + 1, 700_000)) {
            val data = Random(size).nextBytes(size)
            assertArrayEquals(data, open(seal(data, "clave-segura"), "clave-segura"))
        }
    }

    @Test fun `contrasena equivocada, dano y recorte se detectan`() {
        val file = seal(Random(1).nextBytes(600_000), "clave-segura")
        expect(ErrorCode.BACKUP_PASSWORD) { open(file, "otra-clave") }
        expect(ErrorCode.BACKUP_INVALID) { open(file.copyOf().also { it[file.size - 10] = (it[file.size - 10] + 1).toByte() }, "clave-segura") }
        expect(ErrorCode.BACKUP_INVALID) { open(file.copyOf(35 + 4 + 256 * 1024 + 16), "clave-segura") }
        expect(ErrorCode.BACKUP_INVALID) { open("no es una copia".toByteArray(), "clave-segura") }
        expect(ErrorCode.BACKUP_INVALID) { open(file + 1, "clave-segura") }
    }

    @Test fun `el codigo de barras se lee en los tamanos del ticket`() {
        val bars = Barcode.modules("REC-0035")
        // El módulo más fino que usa la app: 48 mm a 8 puntos por mm.
        for (paper in listOf(384, 576)) {
            val module = (paper / (bars.size + 2 * Barcode.QUIET)).coerceIn(1, 3)
            assertTrue("no cabe en $paper", module >= 2)
            val height = 90
            val left = (paper - bars.size * module) / 2
            assertTrue(left >= Barcode.QUIET * module)
            val pixels = IntArray(paper * height) { i ->
                val x = i % paper - left
                if (x >= 0 && x / module < bars.size && bars[x / module]) 0xFF000000.toInt() else -1
            }
            assertEquals("REC-0035", BarcodeReader.read(RGBLuminanceSource(paper, height, pixels)))
        }
    }

    @Test fun `la imagen termica empaqueta un bit por punto`() {
        // 10 × 2: primera fila con un negro en x=0 y x=9; segunda en blanco.
        val r = Raster.of(10, 2) { i -> if (i == 0 || i == 9) 0xFF000000.toInt() else -1 }
        assertArrayEquals(byteArrayOf(0x80.toByte(), 0x40, 0, 0), r.bytes)
        val transparent = Raster.of(8, 1) { 0 }
        assertArrayEquals(byteArrayOf(0), transparent.bytes)
    }

    @Test fun `ESC POS manda toda la imagen en franjas`() {
        val r = Raster(384, 300, ByteArray(48 * 300) { it.toByte() })
        val out = EscPos.receipt(r)
        assertArrayEquals(byteArrayOf(0x1B, 0x40), out.copyOf(2))
        var at = 2
        var rows = 0
        val image = ByteArrayOutputStream()
        while (out[at] == 0x1D.toByte() && out[at + 1] == 0x76.toByte()) {
            val stride = out[at + 4].toInt() and 255
            val n = (out[at + 6].toInt() and 255) or ((out[at + 7].toInt() and 255) shl 8)
            assertEquals(48, stride)
            image.write(out, at + 8, stride * n)
            at += 8 + stride * n
            rows += n
        }
        assertEquals(300, rows)
        assertArrayEquals(r.bytes, image.toByteArray())
        assertArrayEquals(byteArrayOf(0x1B, 0x64, 4, 0x1D, 0x56, 0x42, 0), out.copyOfRange(at, out.size))
    }

    @Test fun `TSPL declara la etiqueta e invierte los bits`() {
        val out = Tspl.label(Raster(16, 1, byteArrayOf(0x0F, 0)), 50, 30)
        val text = String(out, Charsets.ISO_8859_1)
        assertTrue(text.startsWith("SIZE 50 mm,30 mm\r\nGAP 2 mm,0 mm\r\nDIRECTION 1\r\nCLS\r\nBITMAP 0,0,2,1,0,"))
        assertTrue(text.endsWith("\u00F0\u00FF\r\nPRINT 1,1\r\n"))
    }

    @Test fun `el CSV escapa y no deja pasar formulas`() {
        assertEquals("\"a, \"\"b\"\"\"", ReportCsv.cell("a, \"b\""))
        assertEquals("'=1+1", ReportCsv.cell("=1+1"))
        assertEquals("'@x", ReportCsv.cell("@x"))
        assertFalse(ReportCsv.cell("Ferretería").contains("'"))
    }

    @Test fun `el reporte abre en el mes en curso y navega por semana, mes y ano`() {
        val now = YearMonth.now()
        assertEquals(now.atDay(1) to now.atEndOfMonth(), ReportQuery().range)
        fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d)
        // Jueves 31 de diciembre de 2026: su semana cruza de año.
        val week = ReportQuery(ReportPeriod.WEEK, day(2026, 12, 31))
        assertEquals(day(2026, 12, 28) to day(2027, 1, 3), week.range)
        assertEquals(day(2026, 12, 21) to day(2026, 12, 27), week.move(-1).range)
        assertEquals(day(2026, 2, 1) to day(2026, 2, 28), ReportQuery(ReportPeriod.MONTH, day(2026, 1, 31)).move(1).range)
        assertEquals(day(2028, 1, 1) to day(2028, 12, 31), ReportQuery(ReportPeriod.YEAR, day(2027, 6, 5)).move(1).range)
        assertFalse(week.hasNext(day(2026, 12, 31)))
        assertTrue(week.move(-1).hasNext(day(2026, 12, 31)))
    }
}
