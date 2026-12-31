package com.negovia.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.negovia.app.data.BusinessRepository
import com.negovia.app.data.CategoryRepository
import com.negovia.app.data.ClientRepository
import com.negovia.app.data.DocumentRepository
import com.negovia.app.data.FiscalRepository
import com.negovia.app.data.MovementRepository
import com.negovia.app.data.PaymentRepository
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.BusinessEntity
import com.negovia.app.data.db.ClientEntity
import com.negovia.app.data.db.FiscalSequenceEntity
import com.negovia.app.data.db.LineEntity
import com.negovia.app.data.db.MovementEntity
import com.negovia.app.data.db.MovementType
import com.negovia.app.data.db.NegoviaDatabase
import com.negovia.app.data.snapshot
import com.negovia.app.domain.AppException
import com.negovia.app.domain.DocKind
import com.negovia.app.domain.DocStatus
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.FiscalMode
import com.negovia.app.domain.StoredStatus
import com.negovia.app.domain.TaxRate
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Prueba los flujos de dinero contra una base Room real en memoria. */
@RunWith(RobolectricTestRunner::class)
class RepositoryTest {
    private lateinit var db: NegoviaDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var docs: DocumentRepository
    private lateinit var pays: PaymentRepository
    private lateinit var moves: MovementRepository
    private lateinit var cats: CategoryRepository
    private lateinit var business: BusinessRepository
    private lateinit var clients: ClientRepository
    private lateinit var fiscal: FiscalRepository
    private var client = 0L
    private val today = LocalDate.now()

    @Before fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = NegoviaDatabase.inMemory(context)
        if (shared == null) shared = SettingsRepository(context)
        settings = shared!!
        settings.update { com.negovia.app.data.AppSettings() }
        docs = DocumentRepository(db, settings); pays = PaymentRepository(db, settings); moves = MovementRepository(db)
        cats = CategoryRepository(context, db); business = BusinessRepository(db); clients = ClientRepository(db); fiscal = FiscalRepository(db)
        business.save(BusinessEntity(tradeName = "Servicios Rivera", taxId = "131-23456-7"))
        client = clients.save(ClientEntity(name = "Ferretería Los Pinos"))
    }

    @After fun tearDown() = db.close()

    private fun line(price: Long, qty: Long = 1000, text: String = "Trabajo") =
        LineEntity(documentId = 0, position = 0, description = text, qtyMilli = qty, priceCents = price, taxRate = TaxRate.ITBIS18)
    private val sample get() = listOf(line(450_000, text = "Reparación"), line(65_000, 2000, "Capacitor"), line(220_000, text = "Mantenimiento"))

    private suspend fun draft(kind: DocKind = DocKind.INVOICE, clientId: Long = client, lines: List<LineEntity> = sample) =
        docs.saveDraft(docs.newDraft(kind, clients.get(clientId)), lines)
    private suspend fun issued(kind: DocKind = DocKind.INVOICE) = docs.issue(draft(kind))
    private suspend fun income() = db.categories().byType(MovementType.INCOME).first().id
    private suspend fun cash() = db.methods().all().first().id
    private suspend fun pay(doc: Long, cents: Long, token: String = java.util.UUID.randomUUID().toString()) =
        pays.register(doc, cents, cash(), today, "884210", token, income())
    private suspend fun status(id: Long) = docs.getRow(id)!!.status(today)
    private suspend fun expect(code: ErrorCode, block: suspend () -> Unit) {
        try { block() } catch (e: AppException) { assertEquals(code, e.code); return }
        fail("Se esperaba $code")
    }

    @Test fun `numeros independientes y sin duplicados aunque se emita a la vez`() = runBlocking<Unit> {
        val ids = List(8) { draft() }
        ids.flatMap { id -> listOf(async { docs.issue(id) }, async { docs.issue(id) }) }.awaitAll()
        assertEquals((1..8).toList(), ids.map { docs.get(it)!!.number!! }.sorted())
        assertEquals(1, docs.get(issued(DocKind.QUOTE))!!.number)
    }

    @Test fun `no permite repetir numeros`() = runBlocking<Unit> {
        issued()
        expect(ErrorCode.NUMBER_USED) { docs.setNextNumber(DocKind.INVOICE, 1) }
        docs.setNextNumber(DocKind.INVOICE, 48)
        assertEquals(48, docs.get(issued())!!.number)
        docs.setNextNumber(DocKind.INVOICE, 47)
        assertEquals(listOf(47, 49), List(2) { docs.get(issued())!!.number })
    }

    @Test fun `la factura emitida no es ingreso hasta cobrarla`() = runBlocking<Unit> {
        val id = issued()
        assertTrue(moves.observeAll().first().isEmpty())
        assertEquals(DocStatus.PENDING, status(id))
        val receipt = pay(id, 944_000)
        val all = moves.observeAll().first()
        assertEquals(1, all.size)
        assertEquals(944_000L, all[0].movement.amountCents)
        assertEquals(DocStatus.PAID, status(id))
        assertEquals(0L, pays.receipt(receipt)!!.snapshot().balance)
    }

    @Test fun `tocar dos veces crea un solo cobro`() = runBlocking<Unit> {
        val id = issued()
        val receipts = List(5) { async { pay(id, 500_000, "mismo-token") } }.awaitAll()
        assertEquals(1, receipts.toSet().size)
        assertEquals(1, moves.observeAll().first().size)
        assertEquals(500_000L, docs.getRow(id)!!.paidCents)
    }

    @Test fun `cobros parciales`() = runBlocking<Unit> {
        val id = issued()
        val first = pay(id, 400_000)
        assertEquals(DocStatus.PARTIAL, status(id))
        assertEquals(544_000L, pays.receipt(first)!!.snapshot().balance)
        expect(ErrorCode.PAYMENT_TOO_HIGH) { pay(id, 544_001) }
        val second = pay(id, 544_000)
        assertEquals(DocStatus.PAID, status(id))
        assertEquals(listOf(1, 2), listOf(first, second).map { pays.receipt(it)!!.number })
        expect(ErrorCode.PAYMENT_TOO_HIGH) { pay(id, 1) }
    }

    @Test fun `anular el cobro quita el ingreso y conserva el recibo`() = runBlocking<Unit> {
        val id = issued()
        val receipt = pays.receipt(pay(id, 944_000))!!
        pays.void(receipt.paymentId)
        assertTrue(moves.observeAll().first().isEmpty())
        assertEquals(DocStatus.PENDING, status(id))
        assertTrue(pays.receipt(receipt.id)!!.voided)
        assertEquals(receipt.number, pays.receipt(receipt.id)!!.number)
        assertNotEquals(receipt.number, pays.receipt(pay(id, 944_000))!!.number)
    }

    @Test fun `cotizacion aceptada pasa a factura pendiente de cobro`() = runBlocking<Unit> {
        val quote = issued(DocKind.QUOTE)
        expect(ErrorCode.QUOTE_NOT_ACCEPTED) { docs.convertToInvoice(quote) }
        docs.markSent(quote)
        assertEquals(DocStatus.SENT, status(quote))
        docs.setQuoteStatus(quote, StoredStatus.ACCEPTED)
        val result = docs.convertToInvoice(quote)
        assertNull(result.problem)
        val invoice = docs.get(result.invoiceId)!!
        assertEquals(DocStatus.PENDING, status(invoice.id))
        assertEquals(944_000L, invoice.totalCents)
        assertEquals(quote, invoice.relatedId)
        assertEquals(sample.map { it.description }, docs.lines(invoice.id).map { it.description })
        assertEquals("un segundo toque no crea otra", invoice.id, docs.convertToInvoice(quote).invoiceId)
        assertTrue(moves.observeAll().first().isEmpty())
    }

    @Test fun `editar una factura emitida conserva numero y datos del negocio`() = runBlocking<Unit> {
        val id = issued()
        business.save(BusinessEntity(tradeName = "Otro nombre", taxId = "131-23456-7", logoPath = "logos/nuevo.png"))
        val edit = docs.startEdit(id)
        assertEquals("reabrir sigue la misma edición", edit, docs.startEdit(id))
        docs.saveDraft(docs.get(edit)!!, listOf(line(100_000)))
        assertEquals("el original no cambia hasta guardar", 944_000L, docs.get(id)!!.totalCents)
        assertEquals(id, docs.issue(edit))
        val doc = docs.get(id)!!
        assertEquals(1, doc.number)
        assertEquals(118_000L, doc.totalCents)
        assertEquals("Servicios Rivera", docs.snapshot(doc).business.tradeName)
        assertNull(docs.get(edit))
    }

    @Test fun `editar no puede bajar el total de lo cobrado`() = runBlocking<Unit> {
        val id = issued()
        pay(id, 500_000)
        val edit = docs.startEdit(id)
        docs.saveDraft(docs.get(edit)!!, listOf(line(100_000)))
        expect(ErrorCode.TOTAL_BELOW_PAID) { docs.issue(edit) }
        assertEquals(944_000L, docs.get(id)!!.totalCents)
        docs.saveDraft(docs.get(edit)!!, listOf(line(600_000)))
        docs.issue(edit)
        assertEquals(708_000L - 500_000L, docs.getRow(id)!!.balance.pending)
    }

    @Test fun `editar una cotizacion aceptada la devuelve a borrador`() = runBlocking<Unit> {
        val id = issued(DocKind.QUOTE)
        docs.sign(id, "signatures/x.png")
        assertEquals(DocStatus.ACCEPTED, status(id))
        docs.issue(docs.startEdit(id))
        assertEquals(DocStatus.DRAFT, status(id))
        assertNull(docs.get(id)!!.signaturePath)
        assertEquals(1, docs.get(id)!!.number)
    }

    @Test fun `cambiar empresa o cliente no altera documentos emitidos`() = runBlocking<Unit> {
        val id = issued()
        business.save(BusinessEntity(tradeName = "Nuevo", logoPath = "logos/b.png"))
        clients.save(clients.get(client)!!.copy(name = "Cliente nuevo"))
        val s = docs.snapshot(docs.get(id)!!)
        assertEquals("Servicios Rivera", s.business.tradeName)
        assertNull(s.business.logoPath)
        assertEquals("Ferretería Los Pinos", s.client.name)
    }

    @Test fun `NCF solo sale de secuencias vigentes`() = runBlocking<Unit> {
        settings.update { it.copy(fiscalMode = FiscalMode.NCF) }
        val id = draft()
        expect(ErrorCode.NCF_NO_SEQUENCE) { docs.issue(id) }
        assertNull("un fallo no gasta número", docs.get(id)!!.number)
        fiscal.save(FiscalSequenceEntity(type = "B02", fromNumber = 1, toNumber = 1, nextNumber = 1))
        docs.issue(id)
        assertEquals("B0200000001", docs.get(id)!!.ncf)
        expect(ErrorCode.NCF_EXHAUSTED) { docs.issue(draft()) }
        expect(ErrorCode.NOT_EDITABLE_FISCAL) { docs.startEdit(id) }
        expect(ErrorCode.SEQUENCE_OVERLAP) { fiscal.save(FiscalSequenceEntity(type = "B02", fromNumber = 1, toNumber = 9, nextNumber = 2)) }
    }

    @Test fun `credito fiscal exige RNC y secuencia sin vencer`() = runBlocking<Unit> {
        settings.update { it.copy(fiscalMode = FiscalMode.NCF) }
        expect(ErrorCode.SEQUENCE_EXPIRY_REQUIRED) { fiscal.save(FiscalSequenceEntity(type = "B01", fromNumber = 1, toNumber = 50, nextNumber = 1)) }
        fiscal.save(FiscalSequenceEntity(type = "B01", fromNumber = 1, toNumber = 50, nextNumber = 1, expiry = today.minusDays(1)))
        val id = docs.saveDraft(docs.newDraft(DocKind.INVOICE, clients.get(client)).copy(ncfType = "B01"), sample)
        expect(ErrorCode.TAX_ID_REQUIRED) { docs.issue(id) }
        clients.save(clients.get(client)!!.copy(taxId = "101-00000-1"))
        expect(ErrorCode.NCF_EXPIRED) { docs.issue(id) }
        fiscal.save(FiscalSequenceEntity(type = "B01", fromNumber = 51, toNumber = 60, nextNumber = 51, expiry = today))
        docs.issue(id)
        assertEquals("B0100000051", docs.get(id)!!.ncf)
    }

    @Test fun `nota de credito reduce el saldo y usa B04`() = runBlocking<Unit> {
        settings.update { it.copy(fiscalMode = FiscalMode.NCF) }
        fiscal.save(FiscalSequenceEntity(type = "B02", fromNumber = 1, toNumber = 9, nextNumber = 1))
        fiscal.save(FiscalSequenceEntity(type = "B04", fromNumber = 1, toNumber = 9, nextNumber = 1))
        val id = issued()
        val note = docs.startCreditNote(id)
        docs.saveDraft(docs.get(note)!!, listOf(line(100_000)))
        docs.issue(note)
        assertEquals("B0400000001", docs.get(note)!!.ncf)
        assertEquals("B0200000001", docs.snapshot(docs.get(note)!!).modifiedNcf)
        assertEquals(944_000L - 118_000L, docs.getRow(id)!!.balance.pending)
        val second = docs.startCreditNote(id)
        expect(ErrorCode.CREDIT_TOO_HIGH) { docs.issue(second) }
        expect(ErrorCode.HAS_CREDIT_NOTES) { docs.void(id) }
    }

    @Test fun `anular exige no tener cobros`() = runBlocking<Unit> {
        val id = issued()
        val receipt = pays.receipt(pay(id, 100_000))!!
        expect(ErrorCode.HAS_PAYMENTS) { docs.void(id) }
        pays.void(receipt.paymentId)
        docs.void(id)
        assertEquals(DocStatus.VOID, status(id))
        assertEquals(1, docs.get(id)!!.number)
    }

    @Test fun `categorias sin repetidos y sin huerfanos`() = runBlocking<Unit> {
        expect(ErrorCode.CATEGORY_DUPLICATE) { cats.save(null, MovementType.EXPENSE, "NOMINA", 0, null) }
        expect(ErrorCode.CATEGORY_DUPLICATE) { cats.save(null, MovementType.EXPENSE, "payroll", 0, null) }
        expect(ErrorCode.CATEGORY_EMPTY) { cats.save(null, MovementType.EXPENSE, "  ", 0, null) }
        val tools = cats.save(null, MovementType.EXPENSE, "Herramientas", 0, null)
        cats.save(null, MovementType.INCOME, "Herramientas", 0, null)
        val id = moves.save(MovementEntity(type = MovementType.EXPENSE, amountCents = 100, categoryId = tools, date = today, methodId = cash(), createdAt = 0), emptyList())
        expect(ErrorCode.CATEGORY_IN_USE) { cats.delete(tools) }
        val other = db.categories().byType(MovementType.EXPENSE).first { it.isDefault }.id
        cats.delete(tools, moveTo = other)
        assertEquals(other, moves.get(id)!!.movement.categoryId)
        expect(ErrorCode.CATEGORY_PROTECTED) { cats.delete(other) }
        val row = moves.get(id)!!
        moves.delete(row)
        assertNull(moves.get(id))
        moves.restore(row)
        assertEquals(row, moves.get(id))
    }

    @Test fun `el ingreso de un cobro no se borra a mano`() = runBlocking<Unit> {
        pay(issued(), 944_000)
        val row = moves.observeAll().first().single()
        expect(ErrorCode.NOT_EDITABLE) { moves.delete(row) }
    }

    companion object { private var shared: SettingsRepository? = null }

    @Test fun `factura sin vencimiento se emite, se duplica y se cobra`() = runBlocking<Unit> {
        settings.update { it.copy(useDueDate = false) }
        val id = issued()
        assertEquals(null, docs.get(id)!!.dueDate)
        assertEquals(1, docs.observeOpen().first().size)
        settings.update { it.copy(useDueDate = true) }
        assertEquals(null, docs.get(docs.duplicate(id))!!.dueDate)
        pay(id, 944_000)
        assertEquals(DocStatus.PAID, status(id))
        assertTrue(docs.observeOpen().first().isEmpty())
        assertTrue("la cotización siempre lleva validez", docs.get(draft(DocKind.QUOTE))!!.dueDate != null)
        expect(ErrorCode.DUE_BEFORE_ISSUE) { docs.issue(docs.saveDraft(docs.newDraft(DocKind.QUOTE, clients.get(client)).copy(dueDate = null), sample)) }
    }

    @Test fun `el cliente ocasional viene listo, sigue el idioma y no se elimina`() = runBlocking<Unit> {
        clients.nameGeneric("Cliente ocasional", "es")
        val generic = clients.generic()!!
        val id = docs.issue(draft(clientId = generic.id)); pay(id, 944_000)
        clients.remove(generic.id)
        assertTrue(clients.get(generic.id)!!.let { !it.archived && it.generic })
        clients.nameGeneric("Walk-in customer", "en")
        assertEquals("Walk-in customer", docs.get(id)!!.clientName)
        assertEquals("Walk-in customer", moves.observeAll().first().single().movement.description)
        // Un nombre escrito por el usuario ya no se traduce.
        clients.save(clients.get(generic.id)!!.copy(name = "Mostrador"))
        clients.nameGeneric("Cliente ocasional", "es")
        assertEquals("Mostrador", clients.get(generic.id)!!.name)
        // Con NCF: consumo sí; crédito fiscal exige un cliente con RNC.
        settings.update { it.copy(fiscalMode = com.negovia.app.domain.FiscalMode.NCF) }
        assertEquals(com.negovia.app.domain.NcfType.B02, docs.defaultNcfType(clients.get(generic.id)))
        expect(ErrorCode.TAX_ID_REQUIRED) { docs.issue(docs.saveDraft(docs.newDraft(DocKind.INVOICE, clients.get(generic.id)).copy(ncfType = "B01"), sample)) }
    }

    @Test fun `eliminar una factura sin NCF no deja restos ni repite su numero`() = runBlocking<Unit> {
        val id = issued()
        val receipt = pays.receipt(pay(id, 100_000))!!
        pays.void(receipt.paymentId)
        expect(ErrorCode.NOT_EDITABLE) { docs.delete(id) }
        docs.void(id)
        docs.delete(id)
        assertNull(docs.get(id))
        assertNull(db.payments().get(receipt.paymentId))
        assertNull(db.payments().receipt(receipt.id))
        assertTrue(db.documents().lines(id).isEmpty())
        assertTrue(moves.observeAll().first().isEmpty())
        assertEquals(2, docs.get(issued())!!.number)
    }

    @Test fun `eliminar respeta las notas de credito, las cotizaciones convertidas y el NCF`() = runBlocking<Unit> {
        val invoice = issued()
        val note = docs.startCreditNote(invoice)
        docs.issue(note)
        docs.void(note)
        docs.void(invoice)
        expect(ErrorCode.CREDIT_NOTE_FIRST) { docs.delete(invoice) }
        docs.delete(note)
        docs.delete(invoice)
        // Borrar la cotización conserva su factura; borrar la factura permite convertir de nuevo.
        val quote = docs.issue(draft(DocKind.QUOTE))
        docs.setQuoteStatus(quote, StoredStatus.ACCEPTED)
        val first = docs.convertToInvoice(quote).invoiceId
        docs.void(first)
        docs.delete(first)
        val made = docs.convertToInvoice(quote).invoiceId
        docs.void(quote)
        docs.delete(quote)
        assertNull(docs.get(made)!!.relatedId)
        // Un comprobante fiscal no se elimina, ni siquiera anulado.
        settings.update { it.copy(fiscalMode = FiscalMode.NCF) }
        fiscal.save(FiscalSequenceEntity(type = "B02", fromNumber = 1, toNumber = 9, nextNumber = 1))
        val fiscalInvoice = issued()
        expect(ErrorCode.NOT_EDITABLE) { docs.delete(fiscalInvoice) }
        docs.void(fiscalInvoice)
        expect(ErrorCode.NOT_EDITABLE) { docs.delete(fiscalInvoice) }
    }
}
