package com.negovia.app.update

import android.app.PendingIntent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.negovia.app.BuildConfig
import com.negovia.app.MainActivity
import com.negovia.app.R
import com.negovia.app.data.AppJson
import com.negovia.app.data.AppRelease
import com.negovia.app.data.FileStore
import com.negovia.app.data.SettingsRepository
import com.negovia.app.domain.AppException
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.fail
import com.negovia.app.i18n.language
import com.negovia.app.i18n.localized
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton

object Versions {
    /** Compara "1.10.0" con "v1.9". Lo que no sea número cuenta como cero. */
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = (a.getOrNull(i) ?: 0) - (b.getOrNull(i) ?: 0)
            if (d != 0) return d > 0
        }
        return false
    }

    /** Lee la respuesta de GitHub. Null si la publicación no trae un APK. */
    fun parse(json: String): AppRelease? {
        val o = AppJson.parseToJsonElement(json).jsonObject
        val apk = o["assets"]?.jsonArray.orEmpty().map { it.jsonObject }.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true } ?: return null
        val digest = apk["digest"]?.jsonPrimitive?.content?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
        return AppRelease(
            o.getValue("tag_name").jsonPrimitive.content.removePrefix("v"), o["body"]?.jsonPrimitive?.content.orEmpty().takeIf { it != "null" }.orEmpty().trim(),
            apk.getValue("browser_download_url").jsonPrimitive.content, apk["size"]?.jsonPrimitive?.longOrNull ?: 0, digest,
        )
    }
}

/** Busca versiones nuevas en las publicaciones de GitHub, las descarga, comprueba su certificado y abre el instalador de Android. */
@Singleton
class UpdateService @Inject constructor(@ApplicationContext private val context: Context, private val settings: SettingsRepository, private val files: FileStore) {
    /** Devuelve la versión nueva o null si la app está al día. */
    suspend fun check(): AppRelease? {
        val release = withContext(Dispatchers.IO) {
            try {
                val c = connect("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
                try {
                    when (c.responseCode) {
                        200 -> Versions.parse(c.inputStream.use { it.readBytes().decodeToString() })
                        404 -> null
                        else -> throw IOException("github ${c.responseCode}")
                    }
                } finally { c.disconnect() }
            } catch (e: IOException) { throw AppException(ErrorCode.UPDATE_NETWORK, e) } catch (e: IllegalArgumentException) { throw AppException(ErrorCode.UPDATE_NETWORK, e) }
        }?.takeIf { Versions.isNewer(it.version, BuildConfig.VERSION_NAME) && it.apkUrl.startsWith("https://github.com/${BuildConfig.UPDATE_REPO}/") }
        settings.update { it.copy(update = it.update.copy(checkedAt = System.currentTimeMillis(), found = release)) }
        return release
    }

    suspend fun download(release: AppRelease, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "share/update").apply { deleteRecursively(); mkdirs() }
        val target = File(folder, "Negovia-${release.version.filter { it.isLetterOrDigit() || it == '.' }}.apk")
        val hash = MessageDigest.getInstance("SHA-256")
        try {
            val c = connect(release.apkUrl)
            try {
                if (c.responseCode != 200) throw IOException("download ${c.responseCode}")
                val total = c.contentLengthLong.takeIf { it > 0 } ?: release.size
                c.inputStream.use { input ->
                    target.outputStream().use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n); hash.update(buffer, 0, n); done += n
                            if (total > 0) progress((done.toFloat() / total).coerceAtMost(1f))
                        }
                    }
                }
            } finally { c.disconnect() }
        } catch (e: IOException) { target.delete(); throw AppException(ErrorCode.UPDATE_NETWORK, e) }
        val sum = hash.digest().joinToString("") { "%02x".format(it) }
        if (release.sha256 != null && !release.sha256.equals(sum, ignoreCase = true) || !isOurs(target)) { target.delete(); fail(ErrorCode.UPDATE_UNSAFE) }
        target
    }

    /** Mismo paquete, versión superior y el mismo certificado que la app instalada. */
    private fun isOurs(apk: File): Boolean {
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val new = context.packageManager.getPackageArchiveInfo(apk.path, flags) ?: return false
        val mine = context.packageManager.getPackageInfo(context.packageName, flags)
        return new.packageName == mine.packageName && code(new) > code(mine) && signers(new).isNotEmpty() && signers(new) == signers(mine)
    }

    @Suppress("DEPRECATION")
    private fun code(p: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun signers(p: PackageInfo): Set<String> =
        (if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners else p.signatures).orEmpty().map { it.toCharsString() }.toSet()

    fun canInstall() = context.packageManager.canRequestPackageInstalls()
    fun permissionScreen() = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
    fun installer(apk: File) = Intent(Intent.ACTION_VIEW).setDataAndType(files.uriFor(apk), "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun connect(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20_000; readTimeout = 30_000; setRequestProperty("User-Agent", "Negovia-Android"); setRequestProperty("Accept", if ("api.github.com" in url) "application/vnd.github+json" else "*/*")
    }

    fun schedule(on: Boolean) {
        val work = WorkManager.getInstance(context)
        if (!on) { work.cancelUniqueWork(WORK); return }
        val request = PeriodicWorkRequestBuilder<UpdateWorker>(Duration.ofDays(1)).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Un solo aviso por versión. */
    suspend fun notifyIfNew(release: AppRelease) {
        val current = settings.get().update
        if (current.notified == release.version) return
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val local = context.localized(context.resources.language)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, local.getString(R.string.updates), NotificationManager.IMPORTANCE_DEFAULT))
        val open = Intent(context, MainActivity::class.java).putExtra(MainActivity.OPEN_UPDATES, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val note = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification).setColor(0xFF0B69B7.toInt())
            .setContentTitle(local.getString(R.string.update_available, release.version)).setContentText(local.getString(R.string.update_tap)).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, 1, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build()
        try { manager.notify(1, note) } catch (e: SecurityException) { return }
        settings.update { it.copy(update = it.update.copy(notified = release.version)) }
    }

    private companion object { const val WORK = "update-check"; const val CHANNEL = "updates" }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Parts { fun updates(): UpdateService }

    override suspend fun doWork(): Result = try {
        val service = EntryPointAccessors.fromApplication(applicationContext, Parts::class.java).updates()
        service.check()?.let { service.notifyIfNew(it) }
        Result.success()
    } catch (e: AppException) { if (runAttemptCount < 3) Result.retry() else Result.failure() }
}
