package com.negovia.app.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.negovia.app.domain.Balance
import com.negovia.app.domain.Currency
import com.negovia.app.domain.Discount
import com.negovia.app.domain.DiscountType
import com.negovia.app.domain.DocKind
import com.negovia.app.domain.LineInput
import com.negovia.app.domain.SequenceState
import com.negovia.app.domain.StatusRules
import com.negovia.app.domain.StoredStatus
import com.negovia.app.domain.TaxRate
import java.time.LocalDate

/** Las rutas de archivos se guardan relativas a filesDir para que una copia restaurada siga funcionando. */
@Entity(tableName = "business")
data class BusinessEntity(
    @PrimaryKey val id: Int = 1,
    val tradeName: String = "",
    val legalName: String = "",
    val taxId: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val web: String = "",
    val logoPath: String? = null,
)

@Entity(tableName = "clients", indices = [Index("name")])
data class ClientEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val taxId: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    /** Idioma preferido de sus documentos: "es" o "en". */
    val language: String = "es",
    val archived: Boolean = false,
    /** "Cliente ocasional": viene con la app, se propone en cada documento nuevo y no se elimina. */
    val generic: Boolean = false,
    /** Mientras el usuario no le cambie el nombre, sigue el idioma de la app y el de cada documento. */
    val autoName: Boolean = false,
)

@Entity(tableName = "products", indices = [Index("name")])
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val priceCents: Long,
    val currency: Currency = Currency.DOP,
    val taxRate: TaxRate = TaxRate.ITBIS18,
)

@Entity(
    tableName = "documents",
    foreignKeys = [
        ForeignKey(ClientEntity::class, ["id"], ["clientId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(DocumentEntity::class, ["id"], ["relatedId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(DocumentEntity::class, ["id"], ["revisionOfId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [
        Index("kind", "number", unique = true), Index("ncf", unique = true),
        Index("clientId"), Index("relatedId"), Index("revisionOfId", unique = true), Index("issueDate"),
    ],
)
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: DocKind,
    /** Se asigna al emitir, dentro de la transacción. */
    val number: Int? = null,
    val status: StoredStatus = StoredStatus.DRAFT,
    val clientId: Long? = null,
    val clientName: String = "",
    val currency: Currency = Currency.DOP,
    val language: String = "es",
    val issueDate: LocalDate,
    /** Validez de una cotización o vencimiento de una factura. Null: factura sin fecha de vencimiento. */
    val dueDate: LocalDate?,
    val pricesIncludeTax: Boolean = false,
    val discountType: DiscountType = DiscountType.PERCENT,
    val discountValue: Long = 0,
    val notes: String = "",
    val terms: String = "",
    val subtotalCents: Long = 0,
    val discountCents: Long = 0,
    val taxCents: Long = 0,
    val totalCents: Long = 0,
    val ncfType: String? = null,
    val ncf: String? = null,
    val ncfExpiry: LocalDate? = null,
    /** Cotización de origen de una factura, o factura que corrige una nota de crédito. */
    val relatedId: Long? = null,
    /** Borrador con los cambios de un documento ya numerado; se funde con él al guardar. */
    val revisionOfId: Long? = null,
    /** Copia congelada de negocio y cliente ([IssueSnapshot]) tomada al emitir. */
    val snapshotJson: String? = null,
    val signaturePath: String? = null,
    val signedAt: Long? = null,
    val issuedAt: Long? = null,
    val sentAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
) {
    val discount get() = Discount(discountType, discountValue)
    /** Con NCF el original es siempre en español; la versión en inglés es copia de cortesía. */
    val originalLanguage get() = if (ncf != null) "es" else language
}

@Entity(
    tableName = "document_lines",
    foreignKeys = [ForeignKey(DocumentEntity::class, ["id"], ["documentId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("documentId")],
)
data class LineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val position: Int,
    val description: String,
    val qtyMilli: Long,
    val priceCents: Long,
    val taxRate: TaxRate,
    val discountType: DiscountType = DiscountType.PERCENT,
    val discountValue: Long = 0,
    val grossCents: Long = 0,
    val baseCents: Long = 0,
    val taxCents: Long = 0,
) {
    val discount get() = Discount(discountType, discountValue)
    fun toInput() = LineInput(qtyMilli, priceCents, taxRate, discount)
}

@Entity(tableName = "payment_methods")
data class PaymentMethodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Clave de traducción de los métodos iniciales; null si lo escribió el usuario. */
    val builtin: String? = null,
    val position: Int,
    val archived: Boolean = false,
)

@Entity(
    tableName = "payments",
    foreignKeys = [
        ForeignKey(DocumentEntity::class, ["id"], ["documentId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(PaymentMethodEntity::class, ["id"], ["methodId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("documentId"), Index("methodId"), Index("token", unique = true)],
)
data class PaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val amountCents: Long,
    val methodId: Long,
    val date: LocalDate,
    val reference: String = "",
    /** Identifica la pantalla de cobro: dos toques sobre el mismo botón no crean dos cobros. */
    val token: String,
    val createdAt: Long,
    val voidedAt: Long? = null,
)

@Entity(
    tableName = "receipts",
    foreignKeys = [ForeignKey(PaymentEntity::class, ["id"], ["paymentId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("paymentId", unique = true), Index("number", unique = true)],
)
data class ReceiptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val paymentId: Long,
    val number: Int,
    val language: String,
    /** [ReceiptSnapshot]: todo lo que se imprime, congelado. */
    val snapshotJson: String,
    val createdAt: Long,
    val voided: Boolean = false,
    val printedAt: Long? = null,
)

enum class MovementType { EXPENSE, INCOME }

@Entity(tableName = "categories", indices = [Index("type", "nameKey", unique = true)])
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: MovementType,
    val name: String,
    val nameKey: String,
    val builtin: String? = null,
    val color: Int,
    val icon: String? = null,
    val position: Int,
    val archived: Boolean = false,
    /** "Otros": siempre existe y no se puede eliminar. */
    val isDefault: Boolean = false,
)

@Entity(
    tableName = "movements",
    foreignKeys = [
        ForeignKey(CategoryEntity::class, ["id"], ["categoryId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(PaymentMethodEntity::class, ["id"], ["methodId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(PaymentEntity::class, ["id"], ["paymentId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("categoryId"), Index("methodId"), Index("paymentId", unique = true), Index("date")],
)
data class MovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: MovementType,
    val amountCents: Long,
    val currency: Currency = Currency.DOP,
    val categoryId: Long,
    val description: String = "",
    val date: LocalDate,
    val methodId: Long,
    val paymentId: Long? = null,
    /** Factura cobrada, para titular el movimiento en el idioma de la app. */
    val documentNumber: Int? = null,
    val createdAt: Long,
)

@Entity(
    tableName = "attachments",
    foreignKeys = [ForeignKey(MovementEntity::class, ["id"], ["movementId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("movementId")],
)
data class AttachmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val movementId: Long,
    val path: String,
)

@Entity(tableName = "fiscal_sequences", indices = [Index("type")])
data class FiscalSequenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val fromNumber: Int,
    val toNumber: Int,
    val nextNumber: Int,
    val expiry: LocalDate? = null,
) {
    val state get() = SequenceState(fromNumber, toNumber, nextNumber, expiry)
}

@Entity(tableName = "payment_accounts")
data class PaymentAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bank: String,
    val number: String,
    val holder: String = "",
    val showOnInvoice: Boolean = true,
)

/** Contadores independientes: INVOICE, QUOTE, CREDIT_NOTE y RECEIPT. */
@Entity(tableName = "counters")
data class CounterEntity(@PrimaryKey val key: String, val next: Int)

// ---- Vistas combinadas ----

data class DocumentRow(
    @Embedded val doc: DocumentEntity,
    val paidCents: Long,
    val creditedCents: Long,
) {
    val balance get() = Balance(doc.totalCents, paidCents, creditedCents)
    fun status(today: LocalDate = LocalDate.now()) =
        StatusRules.statusOf(doc.kind, doc.status, doc.dueDate, today, balance)
}

data class MovementRow(
    @Embedded val movement: MovementEntity,
    @Relation(parentColumn = "categoryId", entityColumn = "id") val category: CategoryEntity,
    @Relation(parentColumn = "methodId", entityColumn = "id") val method: PaymentMethodEntity,
    @Relation(parentColumn = "id", entityColumn = "movementId") val attachments: List<AttachmentEntity>,
)

data class PaymentRow(
    @Embedded val payment: PaymentEntity,
    @Relation(parentColumn = "methodId", entityColumn = "id") val method: PaymentMethodEntity,
    @Relation(parentColumn = "id", entityColumn = "paymentId") val receipt: ReceiptEntity?,
)

data class CategoryUse(@Embedded val category: CategoryEntity, val uses: Int)

data class ClientRow(@Embedded val client: ClientEntity, val debtDop: Long, val debtUsd: Long)
