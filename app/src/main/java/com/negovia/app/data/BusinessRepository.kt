package com.negovia.app.data

import androidx.room.withTransaction
import com.negovia.app.data.db.BusinessEntity
import com.negovia.app.data.db.ClientEntity
import com.negovia.app.data.db.FiscalSequenceEntity
import com.negovia.app.data.db.NegoviaDatabase
import com.negovia.app.data.db.PaymentAccountEntity
import com.negovia.app.data.db.ProductEntity
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.Ncf
import com.negovia.app.domain.NcfType
import com.negovia.app.domain.fail
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BusinessRepository @Inject constructor(private val db: NegoviaDatabase) {
    fun observe() = db.business().observe().map { it ?: BusinessEntity() }
    suspend fun get() = db.business().get() ?: BusinessEntity()
    suspend fun save(b: BusinessEntity) = db.business().save(b.copy(id = 1))
    fun observeAccounts() = db.business().observeAccounts()
    suspend fun saveAccount(a: PaymentAccountEntity) = db.business().saveAccount(a)
    suspend fun deleteAccount(a: PaymentAccountEntity) = db.business().deleteAccount(a)
}

@Singleton
class ClientRepository @Inject constructor(private val db: NegoviaDatabase) {
    private val dao = db.clients()
    fun observeRows() = dao.observeRows()
    fun observe(id: Long) = dao.observe(id)
    suspend fun get(id: Long) = dao.get(id)

    suspend fun save(c: ClientEntity): Long = db.withTransaction {
        if (c.name.isBlank()) fail(ErrorCode.NAME_EMPTY)
        if (c.id == 0L) dao.insert(c) else {
            dao.update(c.copy(autoName = c.autoName && dao.get(c.id)?.name == c.name))
            dao.renameInDrafts(c.id, c.name)
            c.id
        }
    }

    suspend fun generic() = dao.generic()

    /** Pone el nombre del cliente ocasional en el idioma de la app, salvo que el usuario haya escrito otro. */
    suspend fun nameGeneric(name: String, language: String) = db.withTransaction {
        val c = dao.generic() ?: return@withTransaction
        if (!c.autoName || c.name == name) return@withTransaction
        dao.update(c.copy(name = name, language = language))
        dao.renameInDocuments(c.id, name)
        if (c.name.isNotEmpty()) dao.renameInIncome(c.id, c.name, name)
    }

    /** Con documentos se archiva para no romper el historial; sin documentos se borra. */
    suspend fun remove(id: Long) = db.withTransaction {
        val c = dao.get(id)
        if (c == null || c.generic) return@withTransaction
        if (dao.documentCount(id) == 0) dao.delete(id) else dao.update(c.copy(archived = true))
    }
}

@Singleton
class ProductRepository @Inject constructor(private val db: NegoviaDatabase) {
    fun observe() = db.products().observe()
    suspend fun save(p: ProductEntity) = db.products().save(p)
    suspend fun delete(p: ProductEntity) = db.products().delete(p)
}

@Singleton
class FiscalRepository @Inject constructor(private val db: NegoviaDatabase) {
    fun observe() = db.fiscal().observe()

    suspend fun save(s: FiscalSequenceEntity) = db.withTransaction {
        val type = NcfType.of(s.type) ?: fail(ErrorCode.SEQUENCE_RANGE)
        if (s.fromNumber !in 1..Ncf.MAX_SEQUENCE || s.toNumber !in s.fromNumber..Ncf.MAX_SEQUENCE ||
            s.nextNumber !in s.fromNumber..s.toNumber + 1
        ) fail(ErrorCode.SEQUENCE_RANGE)
        if (type.requiresExpiry && s.expiry == null) fail(ErrorCode.SEQUENCE_EXPIRY_REQUIRED)
        val overlaps = db.fiscal().byType(s.type).any { it.id != s.id && s.fromNumber <= it.toNumber && s.toNumber >= it.fromNumber }
        if (overlaps) fail(ErrorCode.SEQUENCE_OVERLAP)
        if (s.nextNumber <= s.toNumber && db.documents().ncfUsed(Ncf.format(type, s.nextNumber))) fail(ErrorCode.SEQUENCE_IN_USE)
        db.fiscal().save(s)
    }

    suspend fun delete(s: FiscalSequenceEntity) = db.fiscal().delete(s)
}
