package com.negovia.app.domain

enum class TaxRate(val percent: Int) { ITBIS18(18), ITBIS16(16), EXEMPT(0) }

enum class DiscountType { PERCENT, AMOUNT }

data class Discount(val type: DiscountType = DiscountType.PERCENT, val value: Long = 0) {
    /** Descuento en centavos, nunca mayor que la base. */
    fun of(cents: Long): Long = when (type) {
        DiscountType.PERCENT -> Money.mulDiv(cents, value, 10_000)
        DiscountType.AMOUNT -> value
    }.coerceIn(0, cents)

    companion object { val NONE = Discount() }
}

data class LineInput(
    val qtyMilli: Long,
    val priceCents: Long,
    val taxRate: TaxRate,
    val discount: Discount = Discount.NONE,
)

/**
 * @param gross cantidad × precio tal como se escribió (con o sin ITBIS según el documento).
 * @param base importe gravable, sin ITBIS y después de todos los descuentos.
 */
data class LineTotals(val gross: Long, val baseBeforeDiscount: Long, val base: Long, val tax: Long) {
    val total get() = base + tax
}

data class DocumentTotals(
    val lines: List<LineTotals>,
    val subtotal: Long,
    val discount: Long,
    val taxByRate: Map<TaxRate, Long>,
    val total: Long,
) {
    val tax get() = taxByRate.values.sum()
}

object DocumentCalculator {
    fun calculate(lines: List<LineInput>, general: Discount, pricesIncludeTax: Boolean): DocumentTotals {
        val gross = lines.map { Money.mulDiv(it.qtyMilli, it.priceCents, Quantity.ONE) }
        val afterLine = lines.mapIndexed { i, line -> gross[i] - line.discount.of(gross[i]) }
        val shares = distribute(general.of(afterLine.sum()), afterLine)

        val totals = lines.mapIndexed { i, line ->
            val net = afterLine[i] - shares[i]
            val rate = line.taxRate.percent.toLong()
            if (pricesIncludeTax) {
                val base = Money.mulDiv(net, 100, 100 + rate)
                LineTotals(gross[i], Money.mulDiv(gross[i], 100, 100 + rate), base, net - base)
            } else {
                LineTotals(gross[i], gross[i], net, Money.mulDiv(net, rate, 100))
            }
        }
        val subtotal = totals.sumOf { it.baseBeforeDiscount }
        val taxes = lines.indices.groupBy { lines[it].taxRate }.filterKeys { it != TaxRate.EXEMPT }
            .mapValues { (_, idx) -> idx.sumOf { totals[it].tax } }.toSortedMap()
        return DocumentTotals(totals, subtotal, subtotal - totals.sumOf { it.base }, taxes, totals.sumOf { it.total })
    }

    /** Reparte [amount] en proporción a [weights]; los centavos sobrantes van a los restos mayores. */
    fun distribute(amount: Long, weights: List<Long>): List<Long> {
        val sum = weights.sum()
        if (amount <= 0 || sum <= 0) return weights.map { 0L }
        val big = weights.map { it.toBigInteger() * amount.toBigInteger() }
        val total = sum.toBigInteger()
        val shares = big.map { (it / total).toLong() }.toMutableList()
        val left = (amount - shares.sum()).toInt()
        big.indices.sortedByDescending { big[it].mod(total) }.take(left).forEach { shares[it]++ }
        return shares
    }
}
