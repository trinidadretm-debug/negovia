package com.negovia.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.negovia.app.data.DocumentRepository
import com.negovia.app.data.FileStore
import com.negovia.app.data.MovementRepository
import com.negovia.app.data.PaymentRepository
import com.negovia.app.data.db.BusinessEntity
import com.negovia.app.data.db.ClientEntity
import com.negovia.app.data.db.LineEntity
import com.negovia.app.data.db.MovementEntity
import com.negovia.app.data.db.MovementType
import com.negovia.app.data.db.NegoviaDatabase
import com.negovia.app.data.db.PaymentAccountEntity
import com.negovia.app.data.db.ProductEntity
import com.negovia.app.domain.DocKind
import com.negovia.app.domain.StoredStatus
import com.negovia.app.domain.TaxRate
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID
import kotlin.random.Random

/**
 * No es una prueba: llena un emulador con datos ficticios para las capturas de la guía (`-e seed demo`)
 * o para medir la fluidez (`-e seed big`). Sin ese argumento no hace nada, y nunca escribe sobre datos existentes.
 */
@RunWith(AndroidJUnit4::class)
class SeedTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.now()

    @Test fun seed() = runBlocking {
        val mode = InstrumentationRegistry.getArguments().getString("seed")
        assumeTrue(mode == "demo" || mode == "big")
        val db = NegoviaDatabase.build(context)
        val settings = (context.applicationContext as NegoviaApp).settings
        check(db.business().get() == null) { "ya hay datos" }
        val docs = DocumentRepository(db, settings); val pays = PaymentRepository(db, settings); val moves = MovementRepository(db)
        val files = FileStore(context)
        settings.update { it.copy(onboarded = true) }
        val logo = files.saveLogo(logo(), Rect(0, 0, 600, 200))
        db.business().save(BusinessEntity(tradeName = "Servicios Técnicos Rivera", legalName = "Rivera Servicios Técnicos, SRL", taxId = "101-00000-1", phone = "809-555-0100", email = "ventas@rivera.example", address = "Av. Ejemplo 25, Santo Domingo", web = "rivera.example", logoPath = logo))
        db.business().saveAccount(PaymentAccountEntity(bank = "Banco Ejemplo", number = "000-000000-0", holder = "Rivera Servicios Técnicos, SRL"))
        val names = listOf("Ferretería Los Pinos", "Colmado La Esquina", "Hotel Brisas del Mar", "Farmacia San Rafael", "Panadería Doña Mercedes", "Taller Hermanos Peña")
        val clients = names.mapIndexed { i, n -> db.clients().insert(ClientEntity(name = n, taxId = "131-0000$i-$i", phone = "809-555-01${40 + i}", email = "compras$i@cliente.example", address = "Calle Duarte ${10 + i}, Santiago", language = if (i == 2) "en" else "es")) }
        val work = listOf(
            "Mantenimiento preventivo de aire" to 220_000L, "Reparación de tarjeta inverter" to 450_000L, "Capacitor 450 V" to 65_000L,
            "Instalación de aire 12,000 BTU" to 650_000L, "Recarga de gas R410A" to 380_000L, "Visita de diagnóstico" to 120_000L,
        )
        work.forEach { (n, p) -> db.products().save(ProductEntity(name = n, priceCents = p)) }
        val expense = db.categories().byType(MovementType.EXPENSE); val income = db.categories().byType(MovementType.INCOME); val methods = db.methods().all()
        suspend fun document(kind: DocKind, client: Long, day: LocalDate, vararg items: Pair<Int, Long>): Long {
            val base = docs.newDraft(kind, db.clients().get(client))
            val lines = items.map { (i, q) -> LineEntity(documentId = 0, position = 0, description = work[i].first, qtyMilli = q * 1000, priceCents = work[i].second, taxRate = TaxRate.ITBIS18) }
            return docs.issue(docs.saveDraft(base.copy(issueDate = day, dueDate = day.plusDays(15)), lines))
        }
        suspend fun pay(id: Long, part: Int, day: LocalDate) = pays.register(id, docs.getRow(id)!!.balance.pending * part / 100, methods[1].id, day, "TR-${1000 + id}", UUID.randomUUID().toString(), income[0].id)
        fun spend(category: Int, text: String, cents: Long, day: LocalDate) = MovementEntity(type = MovementType.EXPENSE, amountCents = cents, categoryId = expense[category].id, description = text, date = day, methodId = methods[0].id, createdAt = System.currentTimeMillis())
        fun earn(category: Int, text: String, cents: Long, day: LocalDate) = MovementEntity(type = MovementType.INCOME, amountCents = cents, categoryId = income[category].id, description = text, date = day, methodId = methods[0].id, createdAt = System.currentTimeMillis())
        if (mode == "demo") {
            val m = today.withDayOfMonth(1)
            (0L..3L).forEach { back ->
                val s = m.minusMonths(back)
                moves.save(spend(4, "Alquiler del local", 1_800_000, s), emptyList())
                moves.save(spend(0, "Tubería y soportes", 645_000 + back * 32_000, s.plusDays(5)), emptyList())
                moves.save(spend(1, "Combustible", 280_000 + back * 11_000, s.plusDays(9)), emptyList())
                moves.save(spend(2, "Energía eléctrica", 412_500 - back * 9_000, s.plusDays(16)), emptyList())
                moves.save(earn(1, "Venta de filtros", 385_000 + back * 21_000, s.plusDays(11)), emptyList())
                pay(document(DocKind.INVOICE, clients[(back % 6).toInt()], s.plusDays(2), 3 to 2, 0 to 1), 100, s.plusDays(7))
                pay(document(DocKind.INVOICE, clients[((back + 1) % 6).toInt()], s.plusDays(12), 4 to 2, 5 to 1), 100, s.plusDays(18))
            }
            document(DocKind.INVOICE, clients[3], today.minusDays(24), 1 to 1, 2 to 2)
            pay(document(DocKind.INVOICE, clients[4], today.minusDays(6), 0 to 3, 4 to 1), 50, today.minusDays(3))
            document(DocKind.INVOICE, clients[0], today.minusDays(1), 1 to 1, 2 to 2, 0 to 1)
            docs.markSent(document(DocKind.QUOTE, clients[2], today.minusDays(4), 3 to 4, 0 to 4))
            docs.setQuoteStatus(document(DocKind.QUOTE, clients[5], today.minusDays(8), 0 to 2), StoredStatus.REJECTED)
            document(DocKind.QUOTE, clients[1], today, 4 to 1, 5 to 1)
        } else db.withTransaction {
            val r = Random(7)
            val many = clients + (1..400).map { db.clients().insert(ClientEntity(name = "Cliente de prueba $it", phone = "809-555-0100")) }
            repeat(1500) { i ->
                val day = today.minusDays(r.nextLong(0, 730))
                val id = document(if (i % 4 == 0) DocKind.QUOTE else DocKind.INVOICE, many.random(r), day, r.nextInt(6) to 1L, r.nextInt(6) to 2L)
                if (i % 4 != 0 && r.nextInt(10) < 8) pay(id, 100, day)
            }
            repeat(4000) { moves.save(spend(r.nextInt(6), "Gasto $it", r.nextLong(10_000, 900_000), today.minusDays(r.nextLong(0, 730))), emptyList()) }
        }
        db.close()
    }

    private fun logo(): Bitmap = Bitmap.createBitmap(600, 200, Bitmap.Config.ARGB_8888).also { b ->
        Canvas(b).apply {
            drawOval(RectF(10f, 10f, 190f, 190f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B69B7.toInt() })
            drawText("RIVERA", 210f, 135f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFC2500F.toInt(); textSize = 100f; isFakeBoldText = true })
        }
    }
}
