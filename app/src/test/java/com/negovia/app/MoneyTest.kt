package com.negovia.app

import com.negovia.app.domain.Currency
import com.negovia.app.domain.Discount
import com.negovia.app.domain.DiscountType
import com.negovia.app.domain.DocumentCalculator
import com.negovia.app.domain.LineInput
import com.negovia.app.domain.Money
import com.negovia.app.domain.Percent
import com.negovia.app.domain.Quantity
import com.negovia.app.domain.TaxRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class MoneyTest {
    private fun line(qty: Long, price: Long, rate: TaxRate = TaxRate.ITBIS18, discount: Discount = Discount.NONE) = LineInput(qty, price, rate, discount)
    private fun calc(vararg lines: LineInput, general: Discount = Discount.NONE, included: Boolean = false) =
        DocumentCalculator.calculate(lines.toList(), general, included)

    @Test fun `caso obligatorio`() {
        val t = calc(line(1000, 450_000), line(2000, 65_000), line(1000, 220_000))
        assertEquals(listOf(450_000L, 130_000L, 220_000L), t.lines.map { it.gross })
        assertEquals(800_000L, t.subtotal)
        assertEquals(144_000L, t.taxByRate[TaxRate.ITBIS18])
        assertEquals(944_000L, t.total)
        assertEquals("RD$ 9,440.00", Money.format(t.total, Currency.DOP))
    }

    @Test fun `formato de dinero`() {
        assertEquals("0.05", Money.plain(5))
        assertEquals("-1,234,567.80", Money.plain(-123_456_780))
        assertEquals("US$ 1,000.00", Money.format(100_000, Currency.USD))
        assertEquals("-RD$ 1.00", Money.format(-100, Currency.DOP))
    }

    @Test fun `lectura de montos`() {
        assertEquals(944_000L, Money.parse("9,440.00"))
        assertEquals(944_000L, Money.parse("9440"))
        assertEquals(944_050L, Money.parse("9440,50"))
        assertEquals(944_000L, Money.parse("9,440"))
        assertEquals(50L, Money.parse(".5"))
        assertEquals(500L, Money.parse("5."))
        assertEquals(1001L, Money.parse("10.005"))
        listOf("", ".", "abc", "1.2.3", "-5", "99999999999999999").forEach { assertNull(it, Money.parse(it)) }
    }

    @Test fun `cantidades con tres decimales y HALF_UP`() {
        assertEquals(1_125L, Quantity.parse("1.125"))
        assertEquals("1.125", Quantity.format(1_125))
        assertEquals("1,200.5", Quantity.format(1_200_500))
        assertNull(Quantity.parse("0"))
        // 0.333 × 0.50 = 0.1665 -> 0.17 ; 0.001 × 5.00 = 0.005 -> 0.01
        assertEquals(17L, calc(line(333, 50)).lines[0].gross)
        assertEquals(1L, calc(line(1, 500)).lines[0].gross)
        // ITBIS de 0.25 al 18% = 0.045 -> 0.05
        assertEquals(5L, calc(line(1000, 25)).tax)
    }

    @Test fun `tasas mezcladas y exento`() {
        val t = calc(line(1000, 10_000), line(1000, 10_000, TaxRate.ITBIS16), line(1000, 10_000, TaxRate.EXEMPT))
        assertEquals(1_800L, t.taxByRate[TaxRate.ITBIS18])
        assertEquals(1_600L, t.taxByRate[TaxRate.ITBIS16])
        assertNull(t.taxByRate[TaxRate.EXEMPT])
        assertEquals(33_400L, t.total)
    }

    @Test fun `precios con ITBIS incluido`() {
        val t = calc(line(1000, 11_800), included = true)
        assertEquals(10_000L, t.subtotal)
        assertEquals(1_800L, t.tax)
        assertEquals(11_800L, t.total)
        val odd = calc(line(1000, 9_999), general = Discount(DiscountType.PERCENT, 1_000), included = true)
        assertEquals("el total es exactamente lo pagado", 9_999L - 1_000L, odd.total)
        assertEquals(odd.total, odd.subtotal - odd.discount + odd.tax)
    }

    @Test fun `descuento por linea y general antes del ITBIS`() {
        val t = calc(
            line(1000, 100_000, discount = Discount(DiscountType.PERCENT, 1_000)), line(1000, 30_000, TaxRate.EXEMPT),
            general = Discount(DiscountType.AMOUNT, 12_000),
        )
        // 90,000 y 30,000 → el descuento de 12,000 se reparte 9,000 y 3,000
        assertEquals(listOf(81_000L, 27_000L), t.lines.map { it.base })
        assertEquals(14_580L, t.tax)
        assertEquals(130_000L, t.subtotal)
        assertEquals(22_000L, t.discount)
        assertEquals(122_580L, t.total)
    }

    @Test fun `el descuento nunca supera el importe`() {
        val t = calc(line(1000, 5_000), general = Discount(DiscountType.AMOUNT, 999_999))
        assertEquals(0L, t.total)
        assertEquals(0L, t.tax)
        assertEquals(1_250L, Percent.parse("12.5"))
        assertNull(Percent.parse("101"))
    }

    @Test fun `el reparto no pierde centavos`() {
        assertEquals(listOf(34L, 33L, 33L), DocumentCalculator.distribute(100, listOf(1, 1, 1)))
        val random = Random(7)
        repeat(500) {
            val weights = List(random.nextInt(1, 60)) { random.nextLong(0, 5_000_000) }
            val amount = random.nextLong(0, weights.sum() + 1)
            val shares = DocumentCalculator.distribute(amount, weights)
            assertEquals(amount, shares.sum())
            weights.zip(shares).forEach { (w, s) -> assert(s in 0..w) }
        }
    }

    @Test fun `subtotal menos descuento mas ITBIS da el total`() {
        val random = Random(11)
        repeat(500) {
            val lines = List(random.nextInt(1, 40)) {
                line(random.nextLong(1, 20_000), random.nextLong(0, 900_000), TaxRate.entries.random(random), Discount(DiscountType.PERCENT, random.nextLong(0, 10_001)))
            }
            val t = DocumentCalculator.calculate(lines, Discount(DiscountType.PERCENT, random.nextLong(0, 10_001)), random.nextBoolean())
            assertEquals(t.total, t.subtotal - t.discount + t.tax)
        }
    }
}
