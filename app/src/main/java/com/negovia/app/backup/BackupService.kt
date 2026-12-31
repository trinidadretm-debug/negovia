package com.negovia.app.backup

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.negovia.app.data.AppJson
import com.negovia.app.data.AppSettings
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.NegoviaDatabase
import com.negovia.app.domain.AppException
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.fail
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.negovia.app.data.DriveSettings
import com.negovia.app.data.UpdateSettings
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class BackupManifest(val format: Int = 1, val database: Int, val createdAt: Long, val businessName: String)

/** Copia ya descifrada y comprobada, lista para reemplazar los datos. */
class CheckedBackup(val folder: File, val manifest: BackupManifest)

@Singleton
class BackupService @Inject constructor(@ApplicationContext private val context: Context, private val db: NegoviaDatabase, private val settings: SettingsRepository) {
    private val folders = listOf("logos", "photos", "signatures")
    private val database get() = context.getDatabasePath(NegoviaDatabase.NAME)

    private fun work(name: String) = File(context.noBackupFilesDir, "backup-$name").apply { deleteRecursively(); mkdirs() }

    private val lock = Mutex()

    suspend fun export(target: Uri, password: CharArray) {
        withContext(Dispatchers.IO) {
            write(password) { context.contentResolver.openOutputStream(target, "wt") ?: throw IOException("no stream") }
        }
        settings.update { it.copy(lastBackupAt = System.currentTimeMillis()) }
    }

    suspend fun create(target: File, password: CharArray) = withContext(Dispatchers.IO) { write(password) { target.outputStream() } }

    private suspend fun write(password: CharArray, open: () -> OutputStream) = lock.withLock {
        val folder = work("export")
        try {
            val copy = File(folder, "database.db").also(::copyDatabase)
            val now = System.currentTimeMillis()
            val manifest = BackupManifest(database = NegoviaDatabase.VERSION, createdAt = now, businessName = db.business().get()?.tradeName.orEmpty())
            val zip = File(folder, "data.zip")
            ZipOutputStream(zip.outputStream().buffered()).use { out ->
                fun add(name: String, bytes: (OutputStream) -> Unit) { out.putNextEntry(ZipEntry(name)); bytes(out); out.closeEntry() }
                add("manifest.json") { it.write(AppJson.encodeToString(BackupManifest.serializer(), manifest).encodeToByteArray()) }
                val s = AppJson.encodeToString(AppSettings.serializer(), settings.get().copy(drive = DriveSettings(), update = UpdateSettings())).encodeToByteArray()
                add("settings.json") { it.write(s) }
                add("database.db") { o -> copy.inputStream().use { it.copyTo(o) } }
                folders.forEach { f -> File(context.filesDir, f).listFiles().orEmpty().filter { it.isFile && !it.name.endsWith(".tmp") }.forEach { file -> add("files/$f/${file.name}") { o -> file.inputStream().use { it.copyTo(o) } } } }
            }
            open().buffered().use { out -> zip.inputStream().buffered().use { BackupCrypto.encrypt(it, out, password) } }
        } finally {
            folder.deleteRecursively()
        }
    }

    /** Vacía el WAL en el archivo principal y lo copia mientras una transacción impide que alguien escriba. */
    private fun copyDatabase(target: File) {
        val sql = db.openHelper.writableDatabase
        val wal = File(database.path + "-wal")
        repeat(20) {
            sql.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
            sql.beginTransaction()
            try {
                if (!wal.exists() || wal.length() == 0L) { database.copyTo(target, overwrite = true); return }
            } finally { sql.endTransaction() }
            Thread.sleep(50)
        }
        throw IOException("database busy")
    }

    /** Descifra y revisa la copia sin tocar los datos actuales. */
    suspend fun check(source: Uri, password: CharArray) = check({ context.contentResolver.openInputStream(source) ?: fail(ErrorCode.BACKUP_INVALID) }, password)

    suspend fun check(open: () -> InputStream, password: CharArray): CheckedBackup = withContext(Dispatchers.IO) {
        val folder = work("restore")
        try {
            val zip = File(folder, "data.zip")
            open().buffered().use { input -> zip.outputStream().buffered().use { BackupCrypto.decrypt(input, it, password) } }
            unzip(zip, folder)
            zip.delete()
            val manifest = runCatching { AppJson.decodeFromString<BackupManifest>(File(folder, "manifest.json").readText()) }.getOrElse { fail(ErrorCode.BACKUP_INVALID) }
            if (manifest.database > NegoviaDatabase.VERSION || manifest.format > 1) fail(ErrorCode.BACKUP_NEWER)
            runCatching { AppJson.decodeFromString<AppSettings>(File(folder, "settings.json").readText()) }.getOrElse { fail(ErrorCode.BACKUP_INVALID) }
            checkDatabase(File(folder, "database.db"), manifest.database)
            CheckedBackup(folder, manifest)
        } catch (e: AppException) {
            folder.deleteRecursively(); throw e
        } catch (e: IOException) {
            folder.deleteRecursively(); throw AppException(ErrorCode.BACKUP_INVALID, e)
        }
    }

    private fun unzip(zip: File, folder: File) = ZipInputStream(zip.inputStream().buffered()).use { input ->
        val allowed = Regex("""manifest\.json|settings\.json|database\.db|files/(logos|photos|signatures)/[A-Za-z0-9._-]+""")
        while (true) {
            val entry = input.nextEntry ?: break
            // Solo nombres conocidos: una copia manipulada no puede escribir fuera de su carpeta.
            if (!allowed.matches(entry.name) || ".." in entry.name) fail(ErrorCode.BACKUP_INVALID)
            val target = File(folder, entry.name).apply { parentFile?.mkdirs() }
            target.outputStream().use { input.copyTo(it) }
        }
    }

    private fun checkDatabase(file: File, version: Int) {
        if (!file.exists()) fail(ErrorCode.BACKUP_INVALID)
        val problem = runCatching {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { d ->
                fun text(q: String) = d.rawQuery(q, null).use { if (it.moveToFirst()) it.getString(0) else null }
                text("PRAGMA integrity_check") != "ok" || text("PRAGMA foreign_key_check") != null || d.version != version ||
                    listOf("business", "documents", "payments", "movements", "receipts").any { text("SELECT name FROM sqlite_master WHERE type='table' AND name='$it'") == null }
            }
        }.getOrDefault(true)
        listOf("-wal", "-shm", "-journal").forEach { File(file.path + it).delete() }
        if (problem) fail(ErrorCode.BACKUP_INVALID)
    }

    fun discard(b: CheckedBackup) { b.folder.deleteRecursively() }

    /** Reemplaza los datos. Los actuales se apartan primero y vuelven a su sitio si algo falla. */
    suspend fun restore(b: CheckedBackup) = withContext(Dispatchers.IO + NonCancellable) { lock.withLock {
        val restored = AppJson.decodeFromString<AppSettings>(File(b.folder, "settings.json").readText())
        val current = settings.get()
        db.close()
        val aside = work("previous")
        val moved = mutableListOf<Pair<File, File>>()
        fun setAside(f: File) { if (f.exists()) { val to = File(aside, f.name); if (!f.renameTo(to)) throw IOException("move ${f.name}"); moved += f to to } }
        try {
            listOf("", "-wal", "-shm").forEach { setAside(File(database.path + it)) }
            folders.forEach { setAside(File(context.filesDir, it)) }
            if (!File(b.folder, "database.db").renameTo(database)) throw IOException("database")
            folders.forEach { f -> File(b.folder, "files/$f").takeIf { it.exists() }?.let { if (!it.renameTo(File(context.filesDir, f))) throw IOException(f) } }
            // La impresora, el bloqueo y la conexión con Drive son de este teléfono, no del negocio.
            settings.update { restored.copy(onboarded = true, printer = current.printer, lock = current.lock, tablet = current.tablet, drive = current.drive, update = current.update) }
        } catch (e: Exception) {
            listOf("", "-wal", "-shm").forEach { File(database.path + it).delete() }
            moved.forEach { (original, saved) -> original.deleteRecursively(); saved.renameTo(original) }
            restart()
            throw e
        }
        aside.deleteRecursively()
        b.folder.deleteRecursively()
    } }

    /** La base se cerró: se abre la app de nuevo para que todo lea los datos restaurados. */
    fun restart() {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
        context.startActivity(Intent.makeRestartActivityTask(intent.component))
        Runtime.getRuntime().exit(0)
    }
}
