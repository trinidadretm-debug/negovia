package com.negovia.app.data

import androidx.room.withTransaction
import com.negovia.app.data.db.CounterEntity
import com.negovia.app.data.db.MovementEntity
import com.negovia.app.data.db.MovementType
import com.negovia.app.data.db.NegoviaDatabase
import com.negovia.app.data.db.PaymentEntity
import com.negovia.app.data.db.ReceiptEntity
import com.negovia.app.domain.DocKind
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.Money
import com.negovia.app.domain.StoredStatus
import com.negovia.app.domain.fail
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PaymentRepository @Inject constructor(private val db: NegoviaDatabase, private val settings: SettingsRepository) {
    private val dao = db.payments()

    fun observe(documentId: Long) = dao.observe(documentId)
    fun observeReceipt(id: Long) = dao.observeReceipt(id)
    suspend fun receipt(id: Long) = dao.receipt(id)
    suspend fun receiptByNumber(number: Int) = dao.receiptByNumber(number)

    /**
     * Cobro, ingreso, recibo y número en una sola transacción. El estado de la factura se deduce del saldo.
     * Con el mismo [token] devuelve el recibo ya creado, así dos toques no duplican nada.
     */
    suspend fun register(
        documentId: Long, amountCents: Long, methodId: Long, date: LocalDate, reference: String, token: String, categoryId: Long,
    ): Long {
        val s = settings.get()
        return db.withTransaction {
            dao.byToken(token)?.let { return@withTransaction dao.receiptOf(it.id)!!.id }
            val row = db.documents().getRow(documentId) ?: fail(ErrorCode.NOT_FOUND)
            val doc = row.doc
            if (doc.kind != DocKind.INVOICE || doc.status != StoredStatus.ISSUED || doc.number == null) fail(ErrorCode.NOT_EDITABLE)
            if (amountCents !in 1..Money.MAX_CENTS) fail(ErrorCode.PAYMENT_INVALID)
            if (amountCents > row.balance.pending) fail(ErrorCode.PAYMENT_TOO_HIGH)
            if (date > LocalDate.now() || date < doc.issueDate) fail(ErrorCode.PAYMENT_DATE)
            val method = db.methods().all().first { it.id == methodId }
            val business = db.business().get() ?: fail(ErrorCode.NOT_FOUND)
            val frozen = AppJson.decodeFromString(IssueSnapshot.serializer(), doc.snapshotJson!!)
            val now = System.currentTimeMillis()

            val paymentId = dao.insert(PaymentEntity(
                documentId = documentId, amountCents = amountCents, methodId = methodId, date = date,
                reference = reference.trim(), token = token, createdAt = now,
            ))
            db.movements().insert(MovementEntity(
                type = MovementType.INCOME, amountCents = amountCents, currency = doc.currency, categoryId = categoryId,
                description = doc.clientName, date = date, methodId = methodId, paymentId = paymentId,
                documentNumber = doc.number, createdAt = now,
            ))
            var number = (db.fiscal().next(RECEIPT) ?: 1).coerceAtLeast(1)
            while (dao.receiptNumberUsed(number)) number++
            db.fiscal().setCounter(CounterEntity(RECEIPT, number + 1))
            val snapshot = ReceiptSnapshot(
                business = BusinessData(business), client = frozen.client, invoiceId = doc.id, invoiceNumber = doc.number,
                ncf = doc.ncf, currency = doc.currency, methodName = method.name, methodBuiltin = method.builtin,
                reference = reference.trim(), dateEpochDay = date.toEpochDay(), timestamp = now, invoiceTotal = doc.totalCents,
                paid = amountCents, balance = row.balance.pending - amountCents, color = s.invoiceColor,
            )
            dao.insertReceipt(ReceiptEntity(
                paymentId = paymentId, number = number, language = doc.language,
                snapshotJson = AppJson.encodeToString(ReceiptSnapshot.serializer(), snapshot), createdAt = now,
            ))
        }
    }

    /** Anula el cobro: borra su ingreso y marca el recibo, que conserva el número. */
    suspend fun void(paymentId: Long) = db.withTransaction {
        val payment = dao.get(paymentId) ?: fail(ErrorCode.NOT_FOUND)
        if (payment.voidedAt != null) return@withTransaction
        dao.update(payment.copy(voidedAt = System.currentTimeMillis()))
        db.movements().deleteByPayment(paymentId)
        dao.receiptOf(paymentId)?.let { dao.updateReceipt(it.copy(voided = true)) }
    }

    suspend fun markPrinted(receiptId: Long) {
        dao.receipt(receiptId)?.takeIf { it.printedAt == null }?.let { dao.updateReceipt(it.copy(printedAt = System.currentTimeMillis())) }
    }

    companion object { const val RECEIPT = "RECEIPT" }
}

fun ReceiptEntity.snapshot(): ReceiptSnapshot = AppJson.decodeFromString(ReceiptSnapshot.serializer(), snapshotJson)
