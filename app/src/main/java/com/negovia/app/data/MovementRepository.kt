package com.negovia.app.data

import android.content.Context
import androidx.room.withTransaction
import com.negovia.app.data.db.AttachmentEntity
import com.negovia.app.data.db.CategoryEntity
import com.negovia.app.data.db.MovementEntity
import com.negovia.app.data.db.MovementRow
import com.negovia.app.data.db.MovementType
import com.negovia.app.data.db.NegoviaDatabase
import com.negovia.app.data.db.PaymentMethodEntity
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.Validation
import com.negovia.app.domain.fail
import com.negovia.app.i18n.EN
import com.negovia.app.i18n.ES
import com.negovia.app.i18n.categoryName
import com.negovia.app.i18n.localized
import com.negovia.app.i18n.methodName
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MovementRepository @Inject constructor(private val db: NegoviaDatabase) {
    private val dao = db.movements()
    fun observe(from: LocalDate, to: LocalDate) = dao.observe(from, to)
    fun observeAll() = dao.observeAll()
    fun observeHasUsd() = dao.observeHasUsd()
    suspend fun get(id: Long) = dao.get(id)

    suspend fun save(m: MovementEntity, photos: List<String>): Long = db.withTransaction {
        val id = if (m.id == 0L) dao.insert(m) else { dao.update(m); m.id }
        dao.deleteAttachments(id)
        dao.insertAttachments(photos.map { AttachmentEntity(movementId = id, path = it) })
        id
    }

    /** Los ingresos de un cobro solo se quitan anulando el cobro. */
    suspend fun delete(row: MovementRow) {
        if (row.movement.paymentId != null) fail(ErrorCode.NOT_EDITABLE)
        dao.delete(row.movement.id)
    }

    suspend fun restore(row: MovementRow) = db.withTransaction {
        dao.insert(row.movement)
        dao.insertAttachments(row.attachments)
    }

    suspend fun documentOf(paymentId: Long): Long? = db.payments().get(paymentId)?.documentId

    suspend fun photoPaths(): Set<String> = dao.allAttachmentPaths().toSet()
}

@Singleton
class CategoryRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: NegoviaDatabase,
) {
    private val dao = db.categories()
    fun observe() = dao.observe()

    private val spanish by lazy { context.localized(ES).resources }
    private val english by lazy { context.localized(EN).resources }

    /** Un nombre inicial cuenta como repetido en cualquiera de los dos idiomas. */
    private fun keysOf(c: CategoryEntity): Set<String> =
        if (c.builtin == null) setOf(c.nameKey)
        else setOf(Validation.nameKey(spanish.categoryName(c)), Validation.nameKey(english.categoryName(c)))

    suspend fun save(id: Long?, type: MovementType, name: String, color: Int, icon: String?): Long = db.withTransaction {
        val clean = name.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) fail(ErrorCode.CATEGORY_EMPTY)
        val key = Validation.nameKey(clean)
        val siblings = dao.byType(type)
        val same = siblings.firstOrNull { it.id != id && key in keysOf(it) }
        if (same != null) {
            // Crear otra vez una categoría archivada la recupera en lugar de dar error.
            if (id == null && same.archived) { dao.update(same.copy(archived = false, color = color, icon = icon)); return@withTransaction same.id }
            fail(ErrorCode.CATEGORY_DUPLICATE)
        }
        if (id == null) {
            return@withTransaction dao.insert(CategoryEntity(
                type = type, name = clean.take(MAX_NAME), nameKey = key, color = color, icon = icon,
                position = (siblings.maxOfOrNull { it.position } ?: -1) + 1,
            ))
        }
        val current = dao.get(id) ?: fail(ErrorCode.NOT_FOUND)
        val keepsBuiltin = current.builtin != null && key in keysOf(current)
        dao.update(
            if (keepsBuiltin) current.copy(color = color, icon = icon)
            else current.copy(name = clean.take(MAX_NAME), nameKey = key, builtin = null, color = color, icon = icon),
        )
        id
    }

    /** Elimina una categoría sin uso. Con movimientos exige moverlos a [moveTo] en la misma transacción. */
    suspend fun delete(id: Long, moveTo: Long? = null) = db.withTransaction {
        val category = dao.get(id) ?: fail(ErrorCode.NOT_FOUND)
        if (category.isDefault) fail(ErrorCode.CATEGORY_PROTECTED)
        if (dao.uses(id) > 0) {
            val target = moveTo?.let { dao.get(it) } ?: fail(ErrorCode.CATEGORY_IN_USE)
            if (target.type != category.type || target.id == id) fail(ErrorCode.CATEGORY_IN_USE)
            db.movements().moveCategory(id, target.id)
        }
        dao.delete(id)
    }

    suspend fun setArchived(id: Long, archived: Boolean) {
        val category = dao.get(id) ?: fail(ErrorCode.NOT_FOUND)
        if (archived && category.isDefault) fail(ErrorCode.CATEGORY_PROTECTED)
        dao.update(category.copy(archived = archived))
    }

    suspend fun move(id: Long, delta: Int) = db.withTransaction {
        val category = dao.get(id) ?: return@withTransaction
        val list = dao.byType(category.type).filter { !it.archived }.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in list.indices) return@withTransaction
        list.add(to, list.removeAt(from))
        dao.updateAll(list.mapIndexed { i, c -> c.copy(position = i) })
    }

    companion object { const val MAX_NAME = 24 }
}

@Singleton
class MethodRepository @Inject constructor(@ApplicationContext private val context: Context, private val db: NegoviaDatabase) {
    private val dao = db.methods()
    fun observe() = dao.observe()

    suspend fun save(id: Long?, name: String): Long = db.withTransaction {
        val clean = name.trim()
        if (clean.isEmpty()) fail(ErrorCode.NAME_EMPTY)
        val key = Validation.nameKey(clean)
        val all = dao.all()
        val same = all.firstOrNull { m ->
            m.id != id && listOf(ES, EN).any { Validation.nameKey(context.localized(it).resources.methodName(m)) == key }
        }
        if (same != null) {
            if (!same.archived) fail(ErrorCode.NAME_DUPLICATE)
            dao.update(same.copy(archived = false))
            return@withTransaction same.id
        }
        if (id == null) return@withTransaction dao.insert(PaymentMethodEntity(name = clean, position = all.size))
        dao.update(all.first { it.id == id }.copy(name = clean, builtin = null))
        id
    }

    /** Se archiva en vez de borrarse: los cobros antiguos lo siguen usando. Siempre queda al menos uno. */
    suspend fun archive(id: Long): Boolean = db.withTransaction {
        val active = dao.all().filter { !it.archived }
        if (active.size <= 1) return@withTransaction false
        active.firstOrNull { it.id == id }?.let { dao.update(it.copy(archived = true)) }
        true
    }
}
