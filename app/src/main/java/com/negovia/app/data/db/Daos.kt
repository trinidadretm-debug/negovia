package com.negovia.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.negovia.app.domain.Currency
import com.negovia.app.domain.DocKind
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

private const val ROW = """SELECT d.*,
 (SELECT COALESCE(SUM(p.amountCents), 0) FROM payments p WHERE p.documentId = d.id AND p.voidedAt IS NULL) AS paidCents,
 (SELECT COALESCE(SUM(n.totalCents), 0) FROM documents n WHERE n.relatedId = d.id AND n.kind = 'CREDIT_NOTE'
   AND n.status = 'ISSUED') AS creditedCents
 FROM documents d"""

private const val DEBT = """(SELECT COALESCE(SUM(MAX(0, d.totalCents
   - (SELECT COALESCE(SUM(p.amountCents), 0) FROM payments p WHERE p.documentId = d.id AND p.voidedAt IS NULL)
   - (SELECT COALESCE(SUM(n.totalCents), 0) FROM documents n WHERE n.relatedId = d.id AND n.kind = 'CREDIT_NOTE' AND n.status = 'ISSUED')
 )), 0) FROM documents d WHERE d.clientId = c.id AND d.kind = 'INVOICE' AND d.status = 'ISSUED' AND d.currency = """

@Dao
interface BusinessDao {
    @Query("SELECT * FROM business WHERE id = 1") fun observe(): Flow<BusinessEntity?>
    @Query("SELECT * FROM business WHERE id = 1") suspend fun get(): BusinessEntity?
    @Upsert suspend fun save(b: BusinessEntity)
    @Query("SELECT * FROM payment_accounts ORDER BY id") fun observeAccounts(): Flow<List<PaymentAccountEntity>>
    @Query("SELECT * FROM payment_accounts WHERE showOnInvoice = 1 ORDER BY id") suspend fun visibleAccounts(): List<PaymentAccountEntity>
    @Upsert suspend fun saveAccount(a: PaymentAccountEntity)
    @Delete suspend fun deleteAccount(a: PaymentAccountEntity)
}

@Dao
interface ClientDao {
    @Query("SELECT c.*, $DEBT 'DOP') AS debtDop, $DEBT 'USD') AS debtUsd FROM clients c WHERE c.archived = 0 ORDER BY c.generic DESC, c.name COLLATE NOCASE")
    fun observeRows(): Flow<List<ClientRow>>
    @Query("SELECT * FROM clients WHERE id = :id") fun observe(id: Long): Flow<ClientEntity?>
    @Query("SELECT * FROM clients WHERE id = :id") suspend fun get(id: Long): ClientEntity?
    @Query("SELECT * FROM clients WHERE generic = 1 LIMIT 1") suspend fun generic(): ClientEntity?
    @Query("UPDATE documents SET clientName = :name WHERE clientId = :id") suspend fun renameInDocuments(id: Long, name: String)
    @Query("""UPDATE movements SET description = :name WHERE description = :old AND paymentId IN
        (SELECT p.id FROM payments p JOIN documents d ON d.id = p.documentId WHERE d.clientId = :id)""")
    suspend fun renameInIncome(id: Long, old: String, name: String)
    @Insert suspend fun insert(c: ClientEntity): Long
    @Update suspend fun update(c: ClientEntity)
    @Query("UPDATE documents SET clientName = :name WHERE clientId = :id AND status = 'DRAFT'") suspend fun renameInDrafts(id: Long, name: String)
    @Query("SELECT COUNT(*) FROM documents WHERE clientId = :id") suspend fun documentCount(id: Long): Int
    @Query("DELETE FROM clients WHERE id = :id") suspend fun delete(id: Long)
}

@Dao
interface ProductDao {
    @Query("SELECT * FROM products ORDER BY name COLLATE NOCASE") fun observe(): Flow<List<ProductEntity>>
    @Upsert suspend fun save(p: ProductEntity): Long
    @Delete suspend fun delete(p: ProductEntity)
}

@Dao
interface DocumentDao {
    @Query("$ROW WHERE NOT (d.status = 'DRAFT' AND d.revisionOfId IS NOT NULL) ORDER BY d.issueDate DESC, d.id DESC")
    fun observeRows(): Flow<List<DocumentRow>>
    /** Solo lo que falta por cobrar: Inicio no tiene que recorrer todo el historial. */
    @Query("SELECT * FROM ($ROW WHERE d.kind = 'INVOICE' AND d.status = 'ISSUED') WHERE totalCents - paidCents - creditedCents > 0")
    fun observeOpen(): Flow<List<DocumentRow>>
    @Query("$ROW WHERE d.clientId = :clientId AND d.revisionOfId IS NULL ORDER BY d.issueDate DESC, d.id DESC")
    fun observeByClient(clientId: Long): Flow<List<DocumentRow>>
    @Query("$ROW WHERE d.id = :id") fun observeRow(id: Long): Flow<DocumentRow?>
    @Query("$ROW WHERE d.id = :id") suspend fun getRow(id: Long): DocumentRow?
    @Query("$ROW WHERE d.relatedId = :id AND d.revisionOfId IS NULL ORDER BY d.id") fun observeRelated(id: Long): Flow<List<DocumentRow>>
    @Query("SELECT * FROM documents WHERE id = :id") suspend fun get(id: Long): DocumentEntity?
    @Query("SELECT * FROM documents WHERE revisionOfId = :id") suspend fun revisionOf(id: Long): DocumentEntity?
    @Query("SELECT * FROM documents WHERE relatedId = :id AND kind = :kind AND status != 'VOID' AND revisionOfId IS NULL ORDER BY id DESC LIMIT 1")
    suspend fun findRelated(id: Long, kind: DocKind): DocumentEntity?
    @Query("SELECT COUNT(*) FROM documents WHERE relatedId = :id AND kind = 'CREDIT_NOTE' AND status = 'ISSUED'") suspend fun creditNoteCount(id: Long): Int
    @Query("SELECT EXISTS(SELECT 1 FROM documents WHERE kind = :kind AND number = :number)") suspend fun numberUsed(kind: DocKind, number: Int): Boolean
    @Query("SELECT EXISTS(SELECT 1 FROM documents WHERE ncf = :ncf)") suspend fun ncfUsed(ncf: String): Boolean
    @Insert suspend fun insert(d: DocumentEntity): Long
    @Update suspend fun update(d: DocumentEntity)
    @Query("DELETE FROM documents WHERE id = :id AND number IS NULL") suspend fun deleteDraft(id: Long)
    @Query("SELECT COUNT(*) FROM documents WHERE relatedId = :id AND kind = 'CREDIT_NOTE'") suspend fun anyCreditNoteCount(id: Long): Int
    @Query("UPDATE documents SET relatedId = NULL WHERE relatedId = :id") suspend fun unlink(id: Long)
    /** Sin NCF: un comprobante fiscal emitido nunca se borra. */
    @Query("DELETE FROM documents WHERE id = :id AND status = 'VOID' AND ncf IS NULL") suspend fun deleteVoided(id: Long): Int

    @Query("SELECT * FROM document_lines WHERE documentId = :id ORDER BY position") fun observeLines(id: Long): Flow<List<LineEntity>>
    @Query("SELECT * FROM document_lines WHERE documentId = :id ORDER BY position") suspend fun lines(id: Long): List<LineEntity>
    @Insert suspend fun insertLines(l: List<LineEntity>)
    @Query("DELETE FROM document_lines WHERE documentId = :id") suspend fun deleteLines(id: Long)

    @Query("""SELECT l.taxRate AS rate, SUM(CASE WHEN d.kind = 'CREDIT_NOTE' THEN -l.baseCents ELSE l.baseCents END) AS base,
        SUM(CASE WHEN d.kind = 'CREDIT_NOTE' THEN -l.taxCents ELSE l.taxCents END) AS tax
        FROM document_lines l JOIN documents d ON d.id = l.documentId
        WHERE d.kind IN ('INVOICE', 'CREDIT_NOTE') AND d.status = 'ISSUED' AND d.currency = :currency
          AND d.issueDate BETWEEN :from AND :to GROUP BY l.taxRate""")
    fun observeTax(from: LocalDate, to: LocalDate, currency: Currency): Flow<List<TaxSum>>
}

data class TaxSum(val rate: com.negovia.app.domain.TaxRate, val base: Long, val tax: Long)

@Dao
interface PaymentDao {
    @Transaction @Query("SELECT * FROM payments WHERE documentId = :id ORDER BY createdAt DESC") fun observe(id: Long): Flow<List<PaymentRow>>
    @Query("SELECT * FROM payments WHERE id = :id") suspend fun get(id: Long): PaymentEntity?
    @Query("SELECT * FROM payments WHERE token = :token") suspend fun byToken(token: String): PaymentEntity?
    @Query("SELECT COUNT(*) FROM payments WHERE documentId = :id AND voidedAt IS NULL") suspend fun activeCount(id: Long): Int
    @Insert suspend fun insert(p: PaymentEntity): Long
    @Update suspend fun update(p: PaymentEntity)

    @Query("SELECT * FROM receipts WHERE id = :id") fun observeReceipt(id: Long): Flow<ReceiptEntity?>
    @Query("SELECT * FROM receipts WHERE id = :id") suspend fun receipt(id: Long): ReceiptEntity?
    @Query("SELECT * FROM receipts WHERE paymentId = :id") suspend fun receiptOf(id: Long): ReceiptEntity?
    @Query("SELECT * FROM receipts WHERE number = :number") suspend fun receiptByNumber(number: Int): ReceiptEntity?
    @Query("SELECT EXISTS(SELECT 1 FROM receipts WHERE number = :number)") suspend fun receiptNumberUsed(number: Int): Boolean
    @Insert suspend fun insertReceipt(r: ReceiptEntity): Long
    @Update suspend fun updateReceipt(r: ReceiptEntity)
    @Query("DELETE FROM receipts WHERE paymentId IN (SELECT id FROM payments WHERE documentId = :id AND voidedAt IS NOT NULL)") suspend fun deleteVoidedReceipts(id: Long)
    @Query("DELETE FROM payments WHERE documentId = :id AND voidedAt IS NOT NULL") suspend fun deleteVoided(id: Long)
}

@Dao
interface MovementDao {
    @Transaction @Query("SELECT * FROM movements WHERE date BETWEEN :from AND :to ORDER BY date DESC, id DESC")
    fun observe(from: LocalDate, to: LocalDate): Flow<List<MovementRow>>
    @Transaction @Query("SELECT * FROM movements ORDER BY date DESC, id DESC") fun observeAll(): Flow<List<MovementRow>>
    @Transaction @Query("SELECT * FROM movements WHERE id = :id") suspend fun get(id: Long): MovementRow?
    @Query("SELECT * FROM movements WHERE paymentId = :id") suspend fun byPayment(id: Long): MovementEntity?
    @Insert suspend fun insert(m: MovementEntity): Long
    @Update suspend fun update(m: MovementEntity)
    @Query("DELETE FROM movements WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM movements WHERE paymentId = :id") suspend fun deleteByPayment(id: Long)
    @Insert suspend fun insertAttachments(a: List<AttachmentEntity>)
    @Query("DELETE FROM attachments WHERE movementId = :id") suspend fun deleteAttachments(id: Long)
    @Query("SELECT path FROM attachments") suspend fun allAttachmentPaths(): List<String>
    @Query("UPDATE movements SET categoryId = :to WHERE categoryId = :from") suspend fun moveCategory(from: Long, to: Long)
    @Query("SELECT EXISTS(SELECT 1 FROM movements WHERE currency = 'USD') OR EXISTS(SELECT 1 FROM documents WHERE currency = 'USD')")
    fun observeHasUsd(): Flow<Boolean>
}

@Dao
interface CategoryDao {
    @Query("SELECT c.*, (SELECT COUNT(*) FROM movements m WHERE m.categoryId = c.id) AS uses FROM categories c ORDER BY c.position, c.id")
    fun observe(): Flow<List<CategoryUse>>
    @Query("SELECT * FROM categories WHERE type = :type ORDER BY position, id") suspend fun byType(type: MovementType): List<CategoryEntity>
    @Query("SELECT * FROM categories WHERE id = :id") suspend fun get(id: Long): CategoryEntity?
    @Query("SELECT COUNT(*) FROM movements WHERE categoryId = :id") suspend fun uses(id: Long): Int
    @Insert suspend fun insert(c: CategoryEntity): Long
    @Update suspend fun update(c: CategoryEntity)
    @Update suspend fun updateAll(c: List<CategoryEntity>)
    @Query("DELETE FROM categories WHERE id = :id") suspend fun delete(id: Long)
}

@Dao
interface MethodDao {
    @Query("SELECT * FROM payment_methods WHERE archived = 0 ORDER BY position, id") fun observe(): Flow<List<PaymentMethodEntity>>
    @Query("SELECT * FROM payment_methods ORDER BY position, id") suspend fun all(): List<PaymentMethodEntity>
    @Insert suspend fun insert(m: PaymentMethodEntity): Long
    @Update suspend fun update(m: PaymentMethodEntity)
}

@Dao
interface FiscalDao {
    @Query("SELECT * FROM fiscal_sequences ORDER BY type, expiry, id") fun observe(): Flow<List<FiscalSequenceEntity>>
    @Query("SELECT * FROM fiscal_sequences WHERE type = :type ORDER BY CASE WHEN expiry IS NULL THEN 1 ELSE 0 END, expiry, id")
    suspend fun byType(type: String): List<FiscalSequenceEntity>
    @Upsert suspend fun save(s: FiscalSequenceEntity)
    @Delete suspend fun delete(s: FiscalSequenceEntity)
    @Query("SELECT * FROM counters") fun observeCounters(): Flow<List<CounterEntity>>
    @Query("SELECT next FROM counters WHERE `key` = :key") suspend fun next(key: String): Int?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun setCounter(c: CounterEntity)
}
