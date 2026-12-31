package com.negovia.app.domain

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

enum class Currency(val symbol: String) { DOP("RD$"), USD("US$") }

/** Todo el dinero son centavos en Long. Aquí no se usa Float ni Double en ningún paso. */
object Money {
    /** Tope por importe: 9,999,999,999.99. Mantiene cualquier suma real lejos del límite de Long. */
    const val MAX_CENTS = 999_999_999_999L

    fun plain(cents: Long): String {
        val digits = BigInteger.valueOf(cents).abs().toString().padStart(3, '0')
        val whole = digits.dropLast(2).reversed().chunked(3).joinToString(",").reversed()
        return (if (cents < 0) "-" else "") + whole + "." + digits.takeLast(2)
    }

    fun format(cents: Long, currency: Currency): String =
        (if (cents < 0) "-" else "") + currency.symbol + " " + plain(cents).removePrefix("-")

    /** Convierte lo que escribe el usuario. Acepta "9,440.00", "9440", "9440,5" (coma decimal). */
    fun parse(text: String): Long? = parseScaled(text, 2)?.takeIf { it <= MAX_CENTS }

    internal fun parseScaled(text: String, scale: Int): Long? {
        var clean = text.trim().replace(" ", "")
        if (clean.isEmpty()) return null
        if ('.' !in clean) {
            val comma = clean.lastIndexOf(',')
            val decimals = clean.length - comma - 1
            val isDecimalComma = comma >= 0 && clean.count { it == ',' } == 1 && decimals in 1..2
            if (isDecimalComma) clean = clean.replace(',', '.')
        }
        clean = clean.replace(",", "")
        if (!Regex("""\d{0,12}(\.\d*)?""").matches(clean) || clean.none { it.isDigit() }) return null
        val value = BigDecimal(if (clean.startsWith(".")) "0$clean" else clean.trimEnd('.'))
        return value.setScale(scale, RoundingMode.HALF_UP).movePointRight(scale).longValueExact()
    }

    /** (a × b) / divisor con redondeo HALF_UP y sin desbordar. */
    fun mulDiv(a: Long, b: Long, divisor: Long): Long =
        BigDecimal(BigInteger.valueOf(a).multiply(BigInteger.valueOf(b)))
            .divide(BigDecimal.valueOf(divisor), 0, RoundingMode.HALF_UP).longValueExact()
}

/** Cantidades en milésimas: 1.5 unidades = 1500. */
object Quantity {
    const val ONE = 1000L
    const val MAX = 999_999_999L
    fun parse(text: String): Long? = Money.parseScaled(text, 3)?.takeIf { it in 1..MAX }
    fun format(milli: Long): String {
        val value = BigDecimal.valueOf(milli, 3).stripTrailingZeros()
        val parts = value.toPlainString().split('.')
        val whole = parts[0].reversed().chunked(3).joinToString(",").reversed()
        return if (parts.size == 1) whole else whole + "." + parts[1]
    }
}

/** Porcentajes en centésimas de punto: 12.5% = 1250. */
object Percent {
    fun parse(text: String): Long? = Money.parseScaled(text.removeSuffix("%"), 2)?.takeIf { it in 0..10_000 }
    fun format(basis: Long): String = BigDecimal.valueOf(basis, 2).stripTrailingZeros().toPlainString()
}
