package com.negovia.app.backup

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.negovia.app.domain.AppException
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.fail
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject

sealed interface DriveAccess {
    class Granted(val token: String) : DriveAccess
    /** Google tiene que preguntar al usuario: se abre su propia pantalla. */
    class Ask(val screen: PendingIntent) : DriveAccess
}

interface DriveAuth {
    suspend fun request(): DriveAccess
    fun fromResult(data: Intent?): String
    suspend fun forget(token: String)
    suspend fun revoke(token: String)
}

/** Autorización con los servicios de Google Play. La app nunca ve la contraseña de Google ni guarda el token. */
class GoogleDriveAuth @Inject constructor(@ApplicationContext private val context: Context) : DriveAuth {
    private val client get() = Identity.getAuthorizationClient(context)

    override suspend fun request(): DriveAccess = guard {
        val result = client.authorize(AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()).await()
        val screen = result.pendingIntent
        if (result.hasResolution() && screen != null) DriveAccess.Ask(screen) else DriveAccess.Granted(result.accessToken ?: fail(ErrorCode.DRIVE_ACCESS))
    }

    override fun fromResult(data: Intent?): String = try {
        client.getAuthorizationResultFromIntent(data).accessToken ?: fail(ErrorCode.DRIVE_ACCESS)
    } catch (e: ApiException) { throw translate(e) }

    override suspend fun forget(token: String) { guard { client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await() } }

    override suspend fun revoke(token: String) = withContext(Dispatchers.IO) {
        val c = URL("https://oauth2.googleapis.com/revoke").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000; c.readTimeout = 15_000; c.requestMethod = "POST"; c.doOutput = true
            c.outputStream.use { it.write(("token=" + URLEncoder.encode(token, "UTF-8")).encodeToByteArray()) }
            c.responseCode
        } finally { c.disconnect() }
        forget(token)
    }

    private suspend fun <T> guard(block: suspend () -> T): T = try { block() } catch (e: ApiException) { throw translate(e) }

    private fun translate(e: ApiException): AppException {
        val text = e.message.orEmpty().lowercase()
        return AppException(when {
            // El paquete y el certificado de esta app no están registrados en Google Cloud.
            e.statusCode == CommonStatusCodes.DEVELOPER_ERROR || "28444" in text || "developer console" in text || "unregistered" in text -> ErrorCode.DRIVE_SETUP
            e.statusCode == CommonStatusCodes.NETWORK_ERROR || e.statusCode == CommonStatusCodes.TIMEOUT -> ErrorCode.DRIVE_NETWORK
            e.statusCode == CommonStatusCodes.API_NOT_CONNECTED || e.statusCode == CommonStatusCodes.SERVICE_VERSION_UPDATE_REQUIRED -> ErrorCode.DRIVE_SERVICES
            e.statusCode == CommonStatusCodes.CANCELED -> ErrorCode.DRIVE_CANCELED
            else -> ErrorCode.DRIVE_ACCESS
        }, e)
    }

    private companion object { const val SCOPE = "https://www.googleapis.com/auth/drive.file" }
}
