package com.negovia.app.domain

import java.time.LocalDate

/**
 * Tipos de NCF serie B. Fuentes: Norma General 06-2018 y Guía Informativa NCF (dgii.gov.do):
 * B + 2 dígitos de tipo + 8 de secuencia, y el vencimiento no aplica a consumo (02) ni a notas de crédito (04).
 */
enum class NcfType(val code: String, val requiresTaxId: Boolean, val requiresExpiry: Boolean) {
    B01("01", true, true),
    B02("02", false, false),
    B04("04", false, false),
    B14("14", true, true),
    B15("15", true, true),
    B16("16", false, true);

    companion object {
        val forInvoices = listOf(B01, B02, B14, B15, B16)
        fun of(name: String?): NcfType? = entries.firstOrNull { it.name == name }
    }
}

enum class FiscalMode { NONE, NCF, ECF }

object Ncf {
    const val MAX_SEQUENCE = 99_999_999
    /** Desde este importe una factura de consumo debe identificar al cliente (Norma General 07-2018). */
    const val CONSUMER_ID_THRESHOLD_CENTS = 25_000_000L
    const val CREDIT_NOTE_TAX_DAYS = 30L

    fun format(type: NcfType, sequence: Int): String {
        require(sequence in 1..MAX_SEQUENCE)
        return "B" + type.code + sequence.toString().padStart(8, '0')
    }

    fun isValid(ncf: String) = Regex("""B\d{10}""").matches(ncf)
    fun isValidElectronic(encf: String) = Regex("""E\d{12}""").matches(encf)
}

data class SequenceState(val from: Int, val to: Int, val next: Int, val expiry: LocalDate?) {
    val size get() = to - from + 1
    val remaining get() = (to - next + 1).coerceAtLeast(0)
    fun isExpired(today: LocalDate) = expiry != null && today > expiry
    fun isUsable(today: LocalDate) = remaining > 0 && !isExpired(today)
    /** Aviso cuando queda el 20% o menos, con un mínimo de 5. */
    val isLow get() = remaining in 1..maxOf(5, size / 5)
}

/**
 * Punto de conexión para un proveedor autorizado de facturación electrónica (e-CF).
 * El e-NCF, el QR, el código de seguridad y la firma solo pueden venir de aquí: la app nunca los inventa.
 */
interface ElectronicInvoiceProvider {
    val isConfigured: Boolean
    suspend fun issue(documentId: Long): ElectronicInvoiceResult
}

/** Formato del e-NCF: E + 2 dígitos de tipo + 10 de secuencia (E31, E32, E34). */
data class ElectronicInvoiceResult(
    val eNcf: String,
    val securityCode: String,
    val signatureDate: String,
    val qrContent: String,
)

class ElectronicInvoiceNotConfigured : IllegalStateException()

/** Implementación por defecto mientras no haya proveedor: el modo e-CF queda desactivado. */
class NoElectronicInvoiceProvider : ElectronicInvoiceProvider {
    override val isConfigured = false
    override suspend fun issue(documentId: Long): ElectronicInvoiceResult = throw ElectronicInvoiceNotConfigured()
}
