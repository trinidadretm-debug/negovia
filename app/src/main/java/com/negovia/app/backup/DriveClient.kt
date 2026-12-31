package com.negovia.app.backup

import com.negovia.app.data.AppJson
import com.negovia.app.domain.AppException
import com.negovia.app.domain.ErrorCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

@Serializable
data class DriveFile(val id: String, val name: String = "", val createdTime: String = "", val size: Long = 0)

/** El permiso caducó o se retiró: hay que pedir otro token. */
class DriveAuthException : IOException("401")

/**
 * API REST de Google Drive v3, solo con lo que usan las copias. El permiso es drive.file: la app ve únicamente
 * los archivos que ella misma creó, nunca el resto del Drive.
 */
class DriveClient(private val base: String = "https://www.googleapis.com") {
    private val folderQuery = "appProperties has { key='negovia' and value='folder' } and trashed=false"
    private val backupQuery = "appProperties has { key='negovia' and value='backup' } and trashed=false"

    fun email(token: String): String =
        json(open("/drive/v3/about?fields=user(emailAddress)", token)).getValue("user").jsonObject["emailAddress"]?.jsonPrimitive?.content.orEmpty()

    /** Copias, de la más reciente a la más antigua. */
    fun list(token: String): List<DriveFile> = find(token, backupQuery)

    private fun find(token: String, query: String): List<DriveFile> {
        val q = URLEncoder.encode(query, "UTF-8")
        val fields = URLEncoder.encode("files(id,name,createdTime,size)", "UTF-8")
        val answer = json(open("/drive/v3/files?q=$q&orderBy=${URLEncoder.encode("createdTime desc", "UTF-8")}&pageSize=100&spaces=drive&fields=$fields", token))
        return answer["files"]?.jsonArray.orEmpty().map { AppJson.decodeFromJsonElement(DriveFile.serializer(), it) }
    }

    private fun folder(token: String): String = find(token, folderQuery).firstOrNull()?.id ?: run {
        val body = buildJsonObject {
            put("name", FOLDER); put("mimeType", "application/vnd.google-apps.folder"); putJsonObject("appProperties") { put("negovia", "folder") }
        }
        json(open("/drive/v3/files?fields=id", token, "POST", body.toString())).getValue("id").jsonPrimitive.content
    }

    /** Subida reanudable: primero se anuncia el archivo y luego se manda en flujo, sin cargarlo en memoria. */
    fun upload(token: String, file: File, name: String): DriveFile {
        val meta = buildJsonObject {
            put("name", name); putJsonArray("parents") { add(kotlinx.serialization.json.JsonPrimitive(folder(token))) }
            putJsonObject("appProperties") { put("negovia", "backup") }
        }
        val start = open("/upload/drive/v3/files?uploadType=resumable&fields=id,name,createdTime,size", token, "POST", meta.toString()) {
            setRequestProperty("X-Upload-Content-Type", "application/octet-stream"); setRequestProperty("X-Upload-Content-Length", file.length().toString())
        }
        check(start)
        val target = start.getHeaderField("Location") ?: throw IOException("no upload session")
        start.disconnect()
        val put = connection(target, token).apply { requestMethod = "PUT"; doOutput = true; setFixedLengthStreamingMode(file.length()); setRequestProperty("Content-Type", "application/octet-stream") }
        put.outputStream.use { out -> file.inputStream().use { it.copyTo(out) } }
        return AppJson.decodeFromJsonElement(DriveFile.serializer(), json(put))
    }

    fun download(token: String, id: String, target: OutputStream) {
        val c = open("/drive/v3/files/${URLEncoder.encode(id, "UTF-8")}?alt=media", token)
        check(c)
        try { c.inputStream.use { it.copyTo(target) } } finally { c.disconnect() }
    }

    /** A la papelera de Drive, donde se puede recuperar durante 30 días. */
    fun trash(token: String, id: String) {
        json(open("/drive/v3/files/${URLEncoder.encode(id, "UTF-8")}?fields=id", token, "POST", """{"trashed":true}""") { setRequestProperty("X-HTTP-Method-Override", "PATCH") })
    }

    private fun connection(url: String, token: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20_000; readTimeout = 60_000; setRequestProperty("Authorization", "Bearer $token"); setRequestProperty("Accept", "application/json")
    }

    private fun open(path: String, token: String, method: String = "GET", body: String? = null, extra: HttpURLConnection.() -> Unit = {}): HttpURLConnection =
        connection(base + path, token).apply {
            requestMethod = method
            extra()
            if (body != null) { doOutput = true; setRequestProperty("Content-Type", "application/json; charset=UTF-8"); outputStream.use { it.write(body.encodeToByteArray()) } }
        }

    private fun json(c: HttpURLConnection) = try {
        check(c)
        AppJson.parseToJsonElement(c.inputStream.use { it.readBytes().decodeToString() }).jsonObject
    } finally { c.disconnect() }

    private fun check(c: HttpURLConnection) {
        val code = c.responseCode
        if (code in 200..299) return
        val text = c.errorStream?.use { it.readBytes().decodeToString() }.orEmpty()
        c.disconnect()
        throw when {
            code == 401 -> DriveAuthException()
            "storageQuotaExceeded" in text -> AppException(ErrorCode.DRIVE_FULL)
            "accessNotConfigured" in text || "SERVICE_DISABLED" in text -> AppException(ErrorCode.DRIVE_SETUP)
            code == 403 && "insufficient" in text.lowercase() -> DriveAuthException()
            code == 429 || code >= 500 || "ateLimitExceeded" in text -> IOException("drive $code")
            else -> AppException(ErrorCode.DRIVE_FAILED)
        }
    }

    companion object { const val FOLDER = "Negovia - Copias de seguridad" }
}
