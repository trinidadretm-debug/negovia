package com.negovia.app.data

import com.negovia.app.domain.DocKind
import java.time.LocalDate
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import com.negovia.app.domain.Currency
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.FiscalMode
import com.negovia.app.domain.PdfColors
import com.negovia.app.domain.TaxRate
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Solo cuenta en pantallas de 600 dp o más. AUTO: compacta en tablets pequeñas y amplia en las grandes. */
enum class TabletMode { AUTO, COMPACT, WIDE }
enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class ReceiptFormat { MM58, MM80, LETTER, STICKER }
enum class PrinterLink { BLUETOOTH, NETWORK }
/** ESCPOS: tickets. TSPL: impresoras de etiquetas adhesivas. */
enum class PrinterLanguage { ESCPOS, TSPL }

@Serializable
data class SavedPrinter(
    val link: PrinterLink,
    val address: String,
    val name: String,
    val port: Int = 9100,
    val language: PrinterLanguage = PrinterLanguage.ESCPOS,
)

enum class BackupEvery(val hours: Long) { HALF_DAY(12), DAY(24), THREE_DAYS(72), WEEK(168), TWO_WEEKS(336), MONTH(720) }

/** Pertenece a este teléfono: no viaja dentro de las copias. */
@Serializable
data class DriveSettings(
    val connected: Boolean = false,
    val account: String = "",
    val auto: Boolean = false,
    val every: BackupEvery = BackupEvery.DAY,
    val wifiOnly: Boolean = true,
    /** Contraseña de las copias, cifrada con el almacén de claves de Android. */
    val secret: String? = null,
    val lastAt: Long? = null,
    val error: ErrorCode? = null,
)

/** Última versión publicada que se encontró en GitHub. */
@Serializable
data class AppRelease(val version: String, val notes: String, val apkUrl: String, val size: Long, val sha256: String?)

@Serializable
data class UpdateSettings(val auto: Boolean = true, val checkedAt: Long? = null, val found: AppRelease? = null, val notified: String = "", val asked: Boolean = false)

@Serializable
data class AppSettings(
    val onboarded: Boolean = false,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val tablet: TabletMode = TabletMode.AUTO,
    val currency: Currency = Currency.DOP,
    val lock: Boolean = false,
    val fiscalMode: FiscalMode = FiscalMode.NONE,
    val defaultTax: TaxRate = TaxRate.ITBIS18,
    val pricesIncludeTax: Boolean = false,
    /** Si las facturas nuevas llevan vencimiento; en cada una se puede cambiar. */
    val useDueDate: Boolean = true,
    val dueDays: Int = 15,
    val quoteDays: Int = 15,
    val notes: String = "",
    val terms: String = "",
    val invoiceColor: Int = PdfColors.SKY,
    val quoteColor: Int = PdfColors.SKY_LIGHT,
    /** Mensajes editados, con clave "invoice.whatsapp.es". Si falta la clave se usa el texto de la app. */
    val messages: Map<String, String> = emptyMap(),
    val receiptFormat: ReceiptFormat = ReceiptFormat.MM80,
    val stickerWidthMm: Int = 50,
    val stickerHeightMm: Int = 30,
    val printer: SavedPrinter? = null,
    val lastBackupAt: Long? = null,
    val drive: DriveSettings = DriveSettings(),
    val update: UpdateSettings = UpdateSettings(),
) {
    fun dueDate(kind: DocKind, issued: LocalDate): LocalDate? = when {
        kind == DocKind.QUOTE -> issued.plusDays(quoteDays.toLong())
        useDueDate -> issued.plusDays(dueDays.toLong())
        else -> null
    }
}

val AppJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

private object SettingsSerializer : Serializer<AppSettings> {
    override val defaultValue = AppSettings()
    override suspend fun readFrom(input: InputStream): AppSettings = try {
        AppJson.decodeFromString(input.readBytes().decodeToString())
    } catch (e: IllegalArgumentException) {
        throw androidx.datastore.core.CorruptionException("settings", e)
    }
    override suspend fun writeTo(t: AppSettings, output: OutputStream) =
        output.write(AppJson.encodeToString(AppSettings.serializer(), t).encodeToByteArray())
}

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext context: Context) {
    private val store: DataStore<AppSettings> = DataStoreFactory.create(
        serializer = SettingsSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler { AppSettings() },
        produceFile = { context.dataStoreFile("settings.json") },
    )
    val settings: Flow<AppSettings> = store.data
    suspend fun get() = store.data.first()
    suspend fun update(change: (AppSettings) -> AppSettings) { store.updateData(change) }
}
