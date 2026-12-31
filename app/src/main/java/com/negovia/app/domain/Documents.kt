package com.negovia.app.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class DocKind { INVOICE, QUOTE, CREDIT_NOTE }

/** Estado guardado. Lo que depende de fechas o cobros se calcula con [StatusRules]. */
enum class StoredStatus { DRAFT, ISSUED, SENT, ACCEPTED, REJECTED, VOID }

enum class DocStatus { DRAFT, SENT, ACCEPTED, REJECTED, EXPIRED, PENDING, PARTIAL, PAID, OVERDUE, VOID, ISSUED }

data class Balance(val total: Long, val paid: Long, val credited: Long) {
    val pending get() = (total - paid - credited).coerceAtLeast(0)
    /** Dinero cobrado de más, por ejemplo tras una nota de crédito sobre una factura pagada. */
    val inFavor get() = (paid + credited - total).coerceAtLeast(0)
}

object StatusRules {
    fun statusOf(kind: DocKind, stored: StoredStatus, due: LocalDate?, today: LocalDate, balance: Balance): DocStatus {
        if (stored == StoredStatus.DRAFT) return DocStatus.DRAFT
        if (stored == StoredStatus.VOID) return DocStatus.VOID
        return when (kind) {
            DocKind.CREDIT_NOTE -> DocStatus.ISSUED
            DocKind.QUOTE -> when (stored) {
                StoredStatus.ACCEPTED -> DocStatus.ACCEPTED
                StoredStatus.REJECTED -> DocStatus.REJECTED
                else -> if (due != null && today > due) DocStatus.EXPIRED else DocStatus.SENT
            }
            DocKind.INVOICE -> when {
                balance.credited >= balance.total && balance.paid == 0L && balance.total > 0 -> DocStatus.VOID
                balance.pending == 0L -> DocStatus.PAID
                due != null && today > due -> DocStatus.OVERDUE
                balance.paid > 0 -> DocStatus.PARTIAL
                else -> DocStatus.PENDING
            }
        }
    }
}

object Numbering {
    fun format(number: Int): String = number.toString().padStart(4, '0')
    fun receipt(number: Int): String = "REC-" + format(number)
    fun parseReceipt(code: String): Int? =
        Regex("""REC-(\d{4,9})""").matchEntire(code.trim().uppercase())?.groupValues?.get(1)?.toIntOrNull()

    /** Primer número libre a partir de [next]. */
    fun nextFree(next: Int, isUsed: (Int) -> Boolean): Int {
        var candidate = next.coerceAtLeast(1)
        while (isUsed(candidate)) candidate++
        return candidate
    }

    /** Factura-0048-Cliente.pdf, sin caracteres que rompan un nombre de archivo. */
    fun fileName(prefix: String, number: String, client: String): String {
        val safe = client.replace(Regex("""[^\p{L}\p{N}]+"""), "-").trim('-').take(40).trim('-')
        return listOf(prefix, number, safe).filter { it.isNotEmpty() }.joinToString("-") + ".pdf"
    }
}

fun daysBetween(a: LocalDate, b: LocalDate): Long = ChronoUnit.DAYS.between(a, b)
