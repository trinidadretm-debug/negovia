package com.negovia.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate

class Converters {
    @TypeConverter fun dateToLong(d: LocalDate?): Long? = d?.toEpochDay()
    @TypeConverter fun longToDate(l: Long?): LocalDate? = l?.let(LocalDate::ofEpochDay)
}

@Database(
    version = NegoviaDatabase.VERSION,
    exportSchema = true,
    entities = [
        BusinessEntity::class, ClientEntity::class, ProductEntity::class, DocumentEntity::class, LineEntity::class,
        PaymentMethodEntity::class, PaymentEntity::class, ReceiptEntity::class, CategoryEntity::class,
        MovementEntity::class, AttachmentEntity::class, FiscalSequenceEntity::class, PaymentAccountEntity::class,
        CounterEntity::class,
    ],
)
@TypeConverters(Converters::class)
abstract class NegoviaDatabase : RoomDatabase() {
    abstract fun business(): BusinessDao
    abstract fun clients(): ClientDao
    abstract fun products(): ProductDao
    abstract fun documents(): DocumentDao
    abstract fun payments(): PaymentDao
    abstract fun movements(): MovementDao
    abstract fun categories(): CategoryDao
    abstract fun methods(): MethodDao
    abstract fun fiscal(): FiscalDao

    companion object {
        const val NAME = "negovia.db"
        const val VERSION = 1

        /**
         * Cada cambio de esquema añade aquí su Migration. No se usa fallbackToDestructiveMigration: si falta
         * una migración la app falla en desarrollo en vez de borrar los datos del negocio.
         */
        val MIGRATIONS: Array<Migration> = arrayOf()

        fun build(context: Context): NegoviaDatabase =
            Room.databaseBuilder(context, NegoviaDatabase::class.java, NAME)
                .addMigrations(*MIGRATIONS).addCallback(Seed).build()

        fun inMemory(context: Context): NegoviaDatabase =
            Room.inMemoryDatabaseBuilder(context, NegoviaDatabase::class.java).allowMainThreadQueries().addCallback(Seed).build()
    }

    /** Categorías y métodos iniciales. El nombre visible sale de los recursos según el idioma. */
    object Seed : Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            val expense = listOf(
                "materials" to 0xFFC2500F, "transport" to 0xFF0B69B7, "utilities" to 0xFF6B3FA0,
                "payroll" to 0xFF1F7A4D, "rent" to 0xFFB3261E, "other" to 0xFF5B6B7A,
            )
            val income = listOf("services" to 0xFF0B69B7, "sales" to 0xFF1F7A4D, "advance" to 0xFFE0A100, "other" to 0xFF5B6B7A)
            listOf("EXPENSE" to expense, "INCOME" to income).forEach { (type, list) ->
                list.forEachIndexed { i, (key, color) ->
                    db.execSQL(
                        "INSERT INTO categories(type, name, nameKey, builtin, color, icon, position, archived, isDefault) VALUES(?, '', ?, ?, ?, ?, ?, 0, ?)",
                        arrayOf<Any?>(type, "#$key", key, color.toInt(), key, i, if (key == "other") 1 else 0),
                    )
                }
            }
            listOf("cash", "transfer", "card", "check").forEachIndexed { i, key ->
                db.execSQL("INSERT INTO payment_methods(name, builtin, position, archived) VALUES('', ?, ?, 0)", arrayOf<Any?>(key, i))
            }
            // El nombre lo pone ClientRepository.nameGeneric al abrir la app, en su idioma.
            db.execSQL("INSERT INTO clients(name, taxId, phone, email, address, language, archived, generic, autoName) VALUES('', '', '', '', '', 'es', 0, 1, 1)")
            listOf("INVOICE", "QUOTE", "CREDIT_NOTE", "RECEIPT").forEach {
                db.execSQL("INSERT INTO counters(`key`, next) VALUES(?, 1)", arrayOf<Any?>(it))
            }
        }
    }
}
