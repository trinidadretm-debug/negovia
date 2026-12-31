package com.negovia.app.data

import com.negovia.app.data.db.BusinessEntity
import com.negovia.app.data.db.ClientEntity
import com.negovia.app.data.db.PaymentAccountEntity
import com.negovia.app.domain.Currency
import kotlinx.serialization.Serializable

@Serializable
data class BusinessData(
    val tradeName: String = "", val legalName: String = "", val taxId: String = "", val phone: String = "",
    val email: String = "", val address: String = "", val web: String = "", val logoPath: String? = null,
) {
    constructor(b: BusinessEntity) : this(b.tradeName, b.legalName, b.taxId, b.phone, b.email, b.address, b.web, b.logoPath)
}

@Serializable
data class ClientData(
    val name: String = "", val taxId: String = "", val phone: String = "", val email: String = "", val address: String = "",
    /** Nombre propio de la app ("Cliente ocasional"): se escribe en el idioma del documento. */
    val autoName: Boolean = false,
) {
    constructor(c: ClientEntity) : this(c.name, c.taxId, c.phone, c.email, c.address, c.autoName)
}

@Serializable
data class AccountData(val bank: String, val number: String, val holder: String) {
    constructor(a: PaymentAccountEntity) : this(a.bank, a.number, a.holder)
}

/** Lo que un documento emitido conserva aunque después cambien el negocio, el logo o el cliente. */
@Serializable
data class IssueSnapshot(
    val business: BusinessData,
    val client: ClientData,
    val accounts: List<AccountData> = emptyList(),
    val color: Int,
    val modifiedNumber: Int? = null,
    val modifiedNcf: String? = null,
)

@Serializable
data class ReceiptSnapshot(
    val business: BusinessData,
    val client: ClientData,
    val invoiceId: Long,
    val invoiceNumber: Int,
    val ncf: String? = null,
    val currency: Currency,
    val methodName: String,
    val methodBuiltin: String? = null,
    val reference: String,
    val dateEpochDay: Long,
    val timestamp: Long,
    val invoiceTotal: Long,
    val paid: Long,
    val balance: Long,
    val color: Int,
)
