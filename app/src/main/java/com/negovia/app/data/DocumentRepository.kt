package com.negovia.app.data

import androidx.room.withTransaction
import com.negovia.app.data.db.ClientEntity
import com.negovia.app.data.db.CounterEntity
import com.negovia.app.data.db.DocumentEntity
import com.negovia.app.data.db.LineEntity
import com.negovia.app.data.db.NegoviaDatabase
import com.negovia.app.domain.AppException
import com.negovia.app.domain.Currency
import com.negovia.app.domain.DocKind
import com.negovia.app.domain.DocStatus
import com.negovia.app.domain.DocumentCalculator
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.FiscalMode
import com.negovia.app.domain.Ncf
import com.negovia.app.domain.NcfType
import com.negovia.app.domain.Numbering
import com.negovia.app.domain.StoredStatus
import com.negovia.app.domain.Validation
import com.negovia.app.domain.fail
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class ConvertResult(val invoiceId: Long, val problem: ErrorCode?)

@Singleton
class DocumentRepository @Inject constructor(
    private val db: NegoviaDatabase,
    private val settings: SettingsRepository,
) {
    private val dao = db.documents()

    fun observeAll() = dao.observeRows()
    fun observeOpen() = dao.observeOpen()
    fun observe(id: Long) = dao.observeRow(id)
    fun observeLines(id: Long) = dao.observeLines(id)
    fun observeRelated(id: Long) = dao.observeRelated(id)
    fun observeByClient(id: Long) = dao.observeByClient(id)
    suspend fun get(id: Long) = dao.get(id)
    suspend fun getRow(id: Long) = dao.getRow(id)
    suspend fun lines(id: Long) = dao.lines(id)

    suspend fun newDraft(kind: DocKind, client: ClientEntity?): DocumentEntity {
        val s = settings.get()
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        return DocumentEntity(
            kind = kind, clientId = client?.id, clientName = client?.name.orEmpty(), currency = s.currency,
            language = client?.language ?: "es", issueDate = today,
            dueDate = s.dueDate(kind, today),
            pricesIncludeTax = s.pricesIncludeTax, notes = s.notes, terms = s.terms, createdAt = now, updatedAt = now,
        )
    }

    /** Guarda el borrador con sus totales. Nunca toca un documento ya numerado. */
    suspend fun saveDraft(doc: DocumentEntity, lines: List<LineEntity>): Long = db.withTransaction {
        val current = if (doc.id == 0L) null else dao.get(doc.id) ?: fail(ErrorCode.NOT_FOUND)
        if (current != null && (current.status != StoredStatus.DRAFT || current.number != null)) fail(ErrorCode.NOT_EDITABLE)
        write(doc.copy(number = null, status = StoredStatus.DRAFT, updatedAt = System.currentTimeMillis()), lines)
    }

    private suspend fun write(doc: DocumentEntity, lines: List<LineEntity>): Long {
        val totals = DocumentCalculator.calculate(lines.map { it.toInput() }, doc.discount, doc.pricesIncludeTax)
        val full = doc.copy(
            subtotalCents = totals.subtotal, discountCents = totals.discount, taxCents = totals.tax, totalCents = totals.total,
        )
        val id = if (doc.id == 0L) dao.insert(full) else { dao.update(full); doc.id }
        dao.deleteLines(id)
        dao.insertLines(lines.mapIndexed { i, l ->
            val t = totals.lines[i]
            l.copy(id = 0, documentId = id, position = i, grossCents = t.gross, baseCents = t.base, taxCents = t.tax)
        })
        return id
    }

    suspend fun deleteDraft(id: Long) = dao.deleteDraft(id)

    fun defaultNcfType(client: ClientEntity?): NcfType =
        if (client != null && Validation.isTaxId(client.taxId)) NcfType.B01 else NcfType.B02

    /**
     * Emite un borrador: valida, asigna número y NCF y congela los datos, todo en una transacción.
     * Si el borrador es una edición de un documento ya numerado, aplica los cambios sobre el original.
     * Llamarlo dos veces devuelve el mismo documento sin gastar otro número.
     */
    suspend fun issue(id: Long): Long {
        val s = settings.get()
        return db.withTransaction {
            val doc = dao.get(id) ?: fail(ErrorCode.NOT_FOUND)
            if (doc.number != null) return@withTransaction doc.id
            val lines = dao.lines(id)
            val client = validate(doc, lines)
            if (doc.revisionOfId != null) return@withTransaction applyRevision(doc, lines, client)

            val business = db.business().get() ?: fail(ErrorCode.NOT_FOUND)
            val original = doc.relatedId?.let { dao.getRow(it) }
            var ncf: String? = null
            var ncfExpiry: LocalDate? = null
            var ncfType: NcfType? = null
            if (doc.kind == DocKind.CREDIT_NOTE) {
                original ?: fail(ErrorCode.NOT_FOUND)
                if (original.doc.status != StoredStatus.ISSUED) fail(ErrorCode.NOT_EDITABLE)
                if (doc.totalCents > original.balance.total - original.balance.credited) fail(ErrorCode.CREDIT_TOO_HIGH)
                if (original.doc.ncf != null) ncfType = NcfType.B04
            } else if (doc.kind == DocKind.INVOICE && s.fiscalMode == FiscalMode.NCF) {
                ncfType = NcfType.of(doc.ncfType) ?: defaultNcfType(client)
            }
            if (ncfType != null) {
                if (!Validation.isTaxId(business.taxId)) fail(ErrorCode.BUSINESS_TAX_ID_REQUIRED)
                if (ncfType.requiresTaxId && !Validation.isTaxId(client.taxId)) fail(ErrorCode.TAX_ID_REQUIRED)
                if (ncfType == NcfType.B02 && doc.currency == Currency.DOP &&
                    doc.totalCents >= Ncf.CONSUMER_ID_THRESHOLD_CENTS && !Validation.isTaxId(client.taxId)
                ) fail(ErrorCode.TAX_ID_REQUIRED_AMOUNT)
                val taken = takeNcf(ncfType)
                ncf = taken.first
                ncfExpiry = taken.second
            }

            val number = takeNumber(doc.kind.name) { dao.numberUsed(doc.kind, it) }
            val now = System.currentTimeMillis()
            val snapshot = IssueSnapshot(
                business = BusinessData(business), client = ClientData(client),
                accounts = db.business().visibleAccounts().map(::AccountData),
                color = if (doc.kind == DocKind.QUOTE) s.quoteColor else s.invoiceColor,
                modifiedNumber = original?.doc?.number.takeIf { doc.kind == DocKind.CREDIT_NOTE },
                modifiedNcf = original?.doc?.ncf.takeIf { doc.kind == DocKind.CREDIT_NOTE },
            )
            dao.update(doc.copy(
                number = number, clientName = client.name, ncfType = ncfType?.name, ncf = ncf, ncfExpiry = ncfExpiry,
                // Una cotización sigue en Borrador hasta que el usuario confirma que la envió.
                status = if (doc.kind == DocKind.QUOTE) StoredStatus.DRAFT else StoredStatus.ISSUED,
                snapshotJson = AppJson.encodeToString(IssueSnapshot.serializer(), snapshot), issuedAt = now, updatedAt = now,
            ))
            id
        }
    }

    private suspend fun validate(doc: DocumentEntity, lines: List<LineEntity>): ClientEntity {
        val client = doc.clientId?.let { db.clients().get(it) } ?: fail(ErrorCode.CLIENT_REQUIRED)
        if (lines.isEmpty()) fail(ErrorCode.LINES_REQUIRED)
        if (lines.any { it.description.isBlank() || it.qtyMilli <= 0 }) fail(ErrorCode.LINE_INCOMPLETE)
        if (doc.totalCents <= 0) fail(ErrorCode.TOTAL_ZERO)
        if (doc.kind == DocKind.QUOTE && doc.dueDate == null || doc.dueDate != null && doc.dueDate < doc.issueDate) fail(ErrorCode.DUE_BEFORE_ISSUE)
        return client
    }

    private suspend fun takeNumber(key: String, used: suspend (Int) -> Boolean): Int {
        var candidate = (db.fiscal().next(key) ?: 1).coerceAtLeast(1)
        while (used(candidate)) candidate++
        db.fiscal().setCounter(CounterEntity(key, candidate + 1))
        return candidate
    }

    /** Solo entrega NCF de rangos que el usuario registró; sin rango vigente la factura no se emite. */
    private suspend fun takeNcf(type: NcfType): Pair<String, LocalDate?> {
        val today = LocalDate.now()
        val all = db.fiscal().byType(type.name)
        if (all.isEmpty()) fail(ErrorCode.NCF_NO_SEQUENCE)
        for (sequence in all.filter { it.state.isUsable(today) }) {
            var next = sequence.nextNumber
            while (next <= sequence.toNumber && dao.ncfUsed(Ncf.format(type, next))) next++
            db.fiscal().save(sequence.copy(nextNumber = minOf(next, sequence.toNumber) + 1))
            if (next <= sequence.toNumber) return Ncf.format(type, next) to sequence.expiry
        }
        fail(if (all.any { it.state.remaining > 0 }) ErrorCode.NCF_EXPIRED else ErrorCode.NCF_EXHAUSTED)
    }

    // ---- Edición de documentos ya numerados ----

    /** Motivo por el que un documento no se puede editar, o null si se puede. */
    suspend fun editProblem(id: Long): ErrorCode? {
        val doc = dao.get(id) ?: return ErrorCode.NOT_FOUND
        return when {
            doc.number == null -> null
            doc.kind == DocKind.CREDIT_NOTE || doc.status == StoredStatus.VOID -> ErrorCode.NOT_EDITABLE
            // Un comprobante fiscal emitido no se altera: se corrige con una nota de crédito.
            doc.ncf != null -> ErrorCode.NOT_EDITABLE_FISCAL
            dao.creditNoteCount(id) > 0 -> ErrorCode.NOT_EDITABLE_CREDITED
            doc.kind == DocKind.QUOTE && dao.findRelated(id, DocKind.INVOICE)?.number != null -> ErrorCode.NOT_EDITABLE
            else -> null
        }
    }

    /** Devuelve el borrador donde se edita [id]: él mismo, o una revisión que no altera el original hasta guardar. */
    suspend fun startEdit(id: Long): Long = db.withTransaction {
        val doc = dao.get(id) ?: fail(ErrorCode.NOT_FOUND)
        editProblem(id)?.let { fail(it) }
        if (doc.number == null) return@withTransaction id
        dao.revisionOf(id)?.let { return@withTransaction it.id }
        write(doc.copy(
            id = 0, number = null, status = StoredStatus.DRAFT, revisionOfId = id, snapshotJson = null,
            signaturePath = null, signedAt = null, issuedAt = null, sentAt = null,
        ), dao.lines(id))
    }

    private suspend fun applyRevision(rev: DocumentEntity, lines: List<LineEntity>, client: ClientEntity): Long {
        val original = dao.getRow(rev.revisionOfId!!) ?: fail(ErrorCode.NOT_FOUND)
        editProblem(original.doc.id)?.let { fail(it) }
        if (rev.totalCents < original.paidCents) fail(ErrorCode.TOTAL_BELOW_PAID)
        if (original.paidCents > 0 && rev.currency != original.doc.currency) fail(ErrorCode.CURRENCY_LOCKED)
        // Se conservan número, negocio, logo y color originales; cambian el cliente y el contenido.
        val frozen = AppJson.decodeFromString(IssueSnapshot.serializer(), original.doc.snapshotJson!!)
        dao.deleteDraft(rev.id)
        write(rev.copy(
            id = original.doc.id, kind = original.doc.kind, number = original.doc.number, revisionOfId = null,
            status = if (original.doc.kind == DocKind.QUOTE) StoredStatus.DRAFT else StoredStatus.ISSUED,
            relatedId = original.doc.relatedId, clientName = client.name, ncfType = null,
            snapshotJson = AppJson.encodeToString(IssueSnapshot.serializer(), frozen.copy(client = ClientData(client))),
            issuedAt = original.doc.issuedAt, createdAt = original.doc.createdAt, updatedAt = System.currentTimeMillis(),
        ), lines)
        return original.doc.id
    }

    // ---- Acciones ----

    suspend fun duplicate(id: Long): Long = db.withTransaction {
        val doc = dao.get(id) ?: fail(ErrorCode.NOT_FOUND)
        write(copyAs(doc, if (doc.kind == DocKind.CREDIT_NOTE) DocKind.INVOICE else doc.kind, null), dao.lines(id))
    }

    private suspend fun copyAs(doc: DocumentEntity, kind: DocKind, relatedId: Long?): DocumentEntity {
        val base = newDraft(kind, doc.clientId?.let { db.clients().get(it) })
        return base.copy(
            dueDate = if (kind == DocKind.INVOICE && doc.kind == kind && doc.dueDate == null) null else base.dueDate,
            currency = doc.currency, language = doc.language, pricesIncludeTax = doc.pricesIncludeTax,
            discountType = doc.discountType, discountValue = doc.discountValue, notes = doc.notes, terms = doc.terms, relatedId = relatedId,
        )
    }

    /**
     * Convierte una cotización aceptada en una factura ya emitida y pendiente de cobro, conservando el vínculo.
     * Si falta algo para emitir (por ejemplo el RNC en un B01) deja el borrador vinculado e informa el problema.
     */
    suspend fun convertToInvoice(quoteId: Long): ConvertResult {
        val invoiceId = db.withTransaction {
            val quote = dao.get(quoteId) ?: fail(ErrorCode.NOT_FOUND)
            if (quote.kind != DocKind.QUOTE || quote.status != StoredStatus.ACCEPTED) fail(ErrorCode.QUOTE_NOT_ACCEPTED)
            dao.findRelated(quoteId, DocKind.INVOICE)?.id
                ?: write(copyAs(quote, DocKind.INVOICE, quoteId), dao.lines(quoteId))
        }
        return try {
            ConvertResult(issue(invoiceId), null)
        } catch (e: AppException) {
            ConvertResult(invoiceId, e.code)
        }
    }

    suspend fun startCreditNote(invoiceId: Long): Long = db.withTransaction {
        val row = dao.getRow(invoiceId) ?: fail(ErrorCode.NOT_FOUND)
        if (row.doc.kind != DocKind.INVOICE || row.doc.status != StoredStatus.ISSUED) fail(ErrorCode.NOT_EDITABLE)
        if (row.balance.credited >= row.balance.total) fail(ErrorCode.CREDIT_TOO_HIGH)
        dao.findRelated(invoiceId, DocKind.CREDIT_NOTE)?.takeIf { it.number == null }?.let { return@withTransaction it.id }
        val draft = copyAs(row.doc, DocKind.CREDIT_NOTE, invoiceId)
        write(draft.copy(dueDate = draft.issueDate, notes = "", terms = ""), dao.lines(invoiceId))
    }

    /** El usuario confirmó que lo envió: Android no lo puede saber por sí mismo. */
    suspend fun markSent(id: Long) = db.withTransaction {
        val doc = dao.get(id) ?: return@withTransaction
        if (doc.number == null) return@withTransaction
        dao.update(doc.copy(
            sentAt = System.currentTimeMillis(),
            status = if (doc.kind == DocKind.QUOTE && doc.status == StoredStatus.DRAFT) StoredStatus.SENT else doc.status,
        ))
    }

    suspend fun setQuoteStatus(id: Long, status: StoredStatus) = db.withTransaction {
        val doc = dao.get(id) ?: fail(ErrorCode.NOT_FOUND)
        if (doc.kind != DocKind.QUOTE || doc.number == null || doc.status == StoredStatus.VOID) fail(ErrorCode.NOT_EDITABLE)
        if (dao.findRelated(id, DocKind.INVOICE) != null) fail(ErrorCode.NOT_EDITABLE)
        dao.update(doc.copy(status = status, updatedAt = System.currentTimeMillis()))
    }

    suspend fun sign(id: Long, signaturePath: String) = db.withTransaction {
        val doc = dao.get(id) ?: fail(ErrorCode.NOT_FOUND)
        if (doc.kind != DocKind.QUOTE || doc.number == null || doc.status == StoredStatus.VOID) fail(ErrorCode.NOT_EDITABLE)
        val now = System.currentTimeMillis()
        dao.update(doc.copy(status = StoredStatus.ACCEPTED, signaturePath = signaturePath, signedAt = now, updatedAt = now))
    }

    suspend fun void(id: Long) = db.withTransaction {
        val doc = dao.get(id) ?: fail(ErrorCode.NOT_FOUND)
        if (doc.number == null || doc.status == StoredStatus.VOID) fail(ErrorCode.NOT_EDITABLE)
        if (db.payments().activeCount(id) > 0) fail(ErrorCode.HAS_PAYMENTS)
        if (dao.creditNoteCount(id) > 0) fail(ErrorCode.HAS_CREDIT_NOTES)
        dao.revisionOf(id)?.let { dao.deleteDraft(it.id) }
        dao.update(doc.copy(status = StoredStatus.VOID, updatedAt = System.currentTimeMillis()))
    }

    /** Qué impide eliminar el documento, o null si se puede. Primero se anula; con NCF, anulado se queda. */
    suspend fun deleteProblem(id: Long): ErrorCode? {
        val doc = dao.get(id) ?: return ErrorCode.NOT_FOUND
        return when {
            doc.status != StoredStatus.VOID || doc.ncf != null -> ErrorCode.NOT_EDITABLE
            dao.anyCreditNoteCount(id) > 0 -> ErrorCode.CREDIT_NOTE_FIRST
            else -> null
        }
    }

    /**
     * Elimina para siempre un documento anulado sin NCF, con sus cobros ya anulados y sus recibos.
     * El contador no retrocede: su número no se vuelve a dar. La factura hecha desde una cotización se conserva.
     */
    suspend fun delete(id: Long): String? = db.withTransaction {
        deleteProblem(id)?.let { fail(it) }
        val signature = dao.get(id)?.signaturePath
        db.payments().deleteVoidedReceipts(id)
        db.payments().deleteVoided(id)
        dao.unlink(id)
        if (dao.deleteVoided(id) != 1) fail(ErrorCode.NOT_EDITABLE)
        signature
    }

    suspend fun changeLanguage(id: Long, language: String) = db.withTransaction {
        dao.get(id)?.takeIf { it.number == null }?.let { dao.update(it.copy(language = language)) }
    }

    /** Datos congelados del documento o, si aún es borrador, los actuales. */
    suspend fun snapshot(doc: DocumentEntity): IssueSnapshot {
        doc.snapshotJson?.let { return AppJson.decodeFromString(IssueSnapshot.serializer(), it) }
        val s = settings.get()
        return IssueSnapshot(
            business = db.business().get()?.let(::BusinessData) ?: BusinessData(),
            client = doc.clientId?.let { db.clients().get(it) }?.let(::ClientData) ?: ClientData(),
            accounts = db.business().visibleAccounts().map(::AccountData),
            color = if (doc.kind == DocKind.QUOTE) s.quoteColor else s.invoiceColor,
        )
    }

    // ---- Numeración ----

    fun observeCounters() = db.fiscal().observeCounters()

    suspend fun setNextNumber(kind: DocKind, next: Int) = db.withTransaction {
        if (next !in 1..99_999_999) fail(ErrorCode.NUMBER_INVALID)
        if (dao.numberUsed(kind, next)) fail(ErrorCode.NUMBER_USED)
        db.fiscal().setCounter(CounterEntity(kind.name, next))
    }
}
