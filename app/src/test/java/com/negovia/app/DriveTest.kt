package com.negovia.app

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.negovia.app.backup.BackupSchedule
import com.negovia.app.backup.BackupService
import com.negovia.app.backup.DriveAccess
import com.negovia.app.backup.DriveAuth
import com.negovia.app.backup.DriveBackup
import com.negovia.app.backup.DriveClient
import com.negovia.app.backup.SecretStore
import com.negovia.app.data.BackupEvery
import com.negovia.app.data.DriveSettings
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.BusinessEntity
import com.negovia.app.data.db.NegoviaDatabase
import com.negovia.app.domain.AppException
import com.negovia.app.domain.ErrorCode
import com.negovia.app.update.Versions
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.URLDecoder

/** Google Drive simulado: guarda archivos en memoria y rechaza el primer token de cada prueba. */
private class FakeDrive : Dispatcher() {
    val files = linkedMapOf<String, ByteArray>()
    val trashed = mutableListOf<String>()
    var folder = false
    var valid = "token-2"
    var fail: MockResponse? = null
    var url = ""

    override fun dispatch(request: RecordedRequest): MockResponse {
        fun ok(body: String) = MockResponse(body = body)
        val path = URLDecoder.decode(request.target, "UTF-8")
        if (request.headers["Authorization"] != "Bearer $valid") return MockResponse(code = 401)
        fail?.let { return it }
        return when {
            path.startsWith("/drive/v3/about") -> ok("""{"user":{"emailAddress":"prueba@example.com"}}""")
            path.startsWith("/upload/") && request.method == "POST" -> MockResponse.Builder().addHeader("Location", "$url/session").build()
            path == "/session" -> {
                val id = "f${files.size + 1}"
                files[id] = request.body!!.toByteArray()
                ok("""{"id":"$id","name":"x","createdTime":"2026-12-31T10:00:00Z","size":"${files[id]!!.size}"}""")
            }
            path.contains("alt=media") -> MockResponse.Builder().body(Buffer().write(files.getValue(path.substringAfter("files/").substringBefore("?")))).build()
            request.headers["X-HTTP-Method-Override"] == "PATCH" -> { trashed += path.substringAfter("files/").substringBefore("?"); ok("""{"id":"x"}""") }
            request.method == "POST" -> { folder = true; ok("""{"id":"carpeta"}""") }
            path.contains("value='folder'") -> ok(if (folder) """{"files":[{"id":"carpeta"}]}""" else """{"files":[]}""")
            else -> ok("""{"files":[${(files.keys - trashed.toSet()).reversed().joinToString(",") { """{"id":"$it","name":"$it","createdTime":"2026-12-31T10:00:00Z","size":"${files[it]!!.size}"}""" }}]}""")
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DriveTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val server = MockWebServer()
    private val fake = FakeDrive()
    private lateinit var db: NegoviaDatabase
    private lateinit var drive: DriveBackup
    private lateinit var service: BackupService
    private var token = 1
    private var scheduled: DriveSettings? = null

    private val auth = object : DriveAuth {
        override suspend fun request() = DriveAccess.Granted("token-$token")
        override fun fromResult(data: Intent?) = "token-$token"
        override suspend fun forget(token: String) { this@DriveTest.token++ }
        override suspend fun revoke(token: String) {}
    }
    private val secrets = object : SecretStore { override fun seal(text: String) = text.reversed(); override fun open(sealed: String) = sealed.reversed() }
    private val schedule = object : BackupSchedule { override fun apply(drive: DriveSettings) { scheduled = drive }; override fun cancel() { scheduled = null } }

    @Before fun setUp() {
        server.dispatcher = fake; server.start(); fake.url = server.url("/").toString().removeSuffix("/")
        db = NegoviaDatabase.build(context)
        if (settings == null) settings = SettingsRepository(context)
        runBlocking { settings!!.update { com.negovia.app.data.AppSettings() }; db.business().save(BusinessEntity(tradeName = "Servicios Rivera")) }
        service = BackupService(context, db, settings!!)
        drive = DriveBackup(context, auth, DriveClient(fake.url), secrets, service, settings!!, schedule)
    }
    @After fun tearDown() { db.close(); server.close() }

    private fun expect(code: ErrorCode, block: suspend () -> Unit) = runBlocking {
        try { block(); fail("se esperaba $code") } catch (e: AppException) { assertEquals(code, e.code) }
    }

    @Test fun `conecta, sube cifrado, lista y abre la mas reciente`() = runBlocking {
        drive.connected("token-1")
        assertEquals("prueba@example.com", settings!!.get().drive.account)
        drive.setPassword("clave-segura")
        drive.backUp()
        assertFalse("la copia no va en claro", String(fake.files.getValue("f1"), Charsets.ISO_8859_1).contains("Servicios Rivera"))
        val s = settings!!.get()
        assertTrue(s.drive.lastAt != null && s.lastBackupAt == s.drive.lastAt)
        val checked = drive.open(drive.list().first().id, null)
        assertEquals("Servicios Rivera", checked.manifest.businessName)
        // La cuenta y la contraseña de este teléfono no viajan en la copia.
        val inside = File(checked.folder, "settings.json").readText()
        assertFalse(inside.contains("example.com") || inside.contains("arugas"))
        service.discard(checked)
        expect(ErrorCode.BACKUP_PASSWORD) { drive.open("f1", "otra-clave") }
        assertNull(context.noBackupFilesDir.listFiles()?.firstOrNull { it.name.startsWith("drive-") })
    }

    @Test fun `conserva diez copias y manda el resto a la papelera`() = runBlocking {
        drive.setPassword("clave-segura")
        repeat(11) { fake.files["viejo$it"] = byteArrayOf(1) }
        drive.backUp()
        assertEquals(listOf("viejo1", "viejo0"), fake.trashed)
        assertTrue(fake.files.keys.last() !in fake.trashed)
    }

    @Test fun `los fallos quedan anotados con su causa`() {
        expect(ErrorCode.DRIVE_PASSWORD) { drive.backUp() }
        runBlocking { drive.setPassword("clave-segura") }
        fake.fail = MockResponse(code = 403, body = """{"error":{"errors":[{"reason":"storageQuotaExceeded"}]}}""")
        expect(ErrorCode.DRIVE_FULL) { drive.backUp() }
        assertEquals(ErrorCode.DRIVE_FULL, runBlocking { settings!!.get().drive.error })
        fake.fail = MockResponse(code = 503)
        expect(ErrorCode.DRIVE_NETWORK) { drive.backUp() }
        fake.fail = null; fake.valid = "nunca"
        expect(ErrorCode.DRIVE_ACCESS) { drive.backUp() }
        fake.valid = "token-$token"
        runBlocking { drive.backUp(); assertNull(settings!!.get().drive.error) }
    }

    @Test fun `la frecuencia elegida llega a la tarea`() = runBlocking {
        drive.connected("token-1")
        drive.setAuto(true, BackupEvery.WEEK, wifiOnly = false)
        assertEquals(168L, scheduled!!.every.hours)
        assertFalse(scheduled!!.wifiOnly)
        drive.disconnect()
        assertNull(scheduled)
        assertFalse(settings!!.get().drive.connected)
    }

    @Test fun `compara versiones y lee la publicacion de GitHub`() {
        assertTrue(Versions.isNewer("v1.0.1", "1.0.0")); assertTrue(Versions.isNewer("1.10", "1.9.9"))
        assertFalse(Versions.isNewer("1.0.0", "1.0")); assertFalse(Versions.isNewer("0.9.9", "1.0.0"))
        val r = Versions.parse("""{"tag_name":"v1.1.0","body":"Mejoras","assets":[{"name":"notas.txt","browser_download_url":"x"},{"name":"Negovia-1.1.0.apk","size":10,"digest":"sha256:ab","browser_download_url":"https://github.com/o/r/releases/download/v1.1.0/Negovia-1.1.0.apk"}]}""")!!
        assertEquals("1.1.0", r.version); assertEquals("ab", r.sha256); assertEquals(10L, r.size)
        assertNull(Versions.parse("""{"tag_name":"v1.1.0","body":null,"assets":[]}"""))
    }

    private companion object { var settings: SettingsRepository? = null }
}
