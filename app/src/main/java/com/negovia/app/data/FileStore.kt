package com.negovia.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.fail
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToInt

/** Archivos privados de la app. Todas las rutas que devuelve son relativas a filesDir. */
@Singleton
class FileStore @Inject constructor(@ApplicationContext private val context: Context) {
    val root: File get() = context.filesDir
    fun file(path: String) = File(root, path)
    fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)

    fun shareFile(name: String): File {
        val dir = File(context.cacheDir, "share/" + UUID.randomUUID().toString().take(8)).apply { mkdirs() }
        return File(dir, name)
    }

    fun newCameraFile(): File = File(context.cacheDir, "camera").apply { mkdirs() }.let { File(it, "${UUID.randomUUID()}.jpg") }

    fun loadBitmap(path: String): Bitmap? = BitmapFactory.decodeFile(file(path).path)

    /** Lee un logo desde el selector y comprueba tipo, tamaño y que la imagen se pueda abrir. */
    suspend fun readLogo(uri: Uri): Bitmap = withContext(Dispatchers.IO) {
        val bytes = readLimited(uri, MAX_LOGO_BYTES)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outMimeType == null) fail(if (looksLikeImage(bytes)) ErrorCode.IMAGE_DAMAGED else ErrorCode.IMAGE_TYPE)
        if (bounds.outMimeType !in LOGO_TYPES) fail(ErrorCode.IMAGE_TYPE)
        if (!isWhole(bytes)) fail(ErrorCode.IMAGE_DAMAGED)
        decode(bytes, 2000) ?: fail(ErrorCode.IMAGE_DAMAGED)
    }

    /** Recorta, reduce a 1,200 px de lado mayor y guarda como PNG para conservar la transparencia. */
    suspend fun saveLogo(source: Bitmap, crop: Rect): String = withContext(Dispatchers.IO) {
        val cut = Bitmap.createBitmap(source, crop.left, crop.top, crop.width(), crop.height())
        val scaled = scaleDown(cut, MAX_LOGO_SIDE)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
        // El nombre sale del contenido: un logo ya usado en documentos emitidos nunca se sobrescribe.
        val hash = MessageDigest.getInstance("SHA-256").digest(out.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)
        write("logos/$hash.png", out.toByteArray())
    }

    suspend fun savePhoto(uri: Uri): String = withContext(Dispatchers.IO) {
        val bitmap = decode(readLimited(uri, 40L * 1024 * 1024), 1800) ?: fail(ErrorCode.IMAGE_DAMAGED)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
        write("photos/${UUID.randomUUID()}.jpg", out.toByteArray())
    }

    suspend fun saveSignature(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        write("signatures/${UUID.randomUUID()}.png", out.toByteArray())
    }

    /** Borra fotos sin movimiento con más de una semana y los temporales de compartir. */
    suspend fun cleanUp(usedPhotos: Set<String>) = withContext(Dispatchers.IO) {
        val limit = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
        file("photos").listFiles()?.filter { "photos/${it.name}" !in usedPhotos && it.lastModified() < limit }?.forEach { it.delete() }
        listOf("share", "camera").forEach { dir ->
            File(context.cacheDir, dir).listFiles()?.filter { it.lastModified() < limit }?.forEach { it.deleteRecursively() }
        }
    }

    private fun write(path: String, bytes: ByteArray): String {
        val target = file(path)
        target.parentFile?.mkdirs()
        val temp = File(target.path + ".tmp")
        temp.writeBytes(bytes)
        if (!temp.renameTo(target)) { target.delete(); if (!temp.renameTo(target)) throw IOException("rename") }
        return path
    }

    private fun readLimited(uri: Uri, max: Long): ByteArray {
        val stream = try { context.contentResolver.openInputStream(uri) } catch (e: Exception) { null } ?: fail(ErrorCode.IMAGE_DAMAGED)
        return stream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > max) fail(ErrorCode.IMAGE_TOO_BIG)
            }
            out.toByteArray()
        }
    }

    /** BitmapFactory acepta archivos cortados y deja el resto en blanco; aquí se rechazan. */
    private fun isWhole(bytes: ByteArray): Boolean {
        val tail = String(bytes, maxOf(0, bytes.size - 4096), minOf(4096, bytes.size), Charsets.ISO_8859_1)
        val ended = when {
            bytes.size < 16 -> false
            bytes[0] == 0x89.toByte() -> "IEND" in tail
            bytes[0] == 0xFF.toByte() -> "\u00FF\u00D9" in tail
            else -> java.nio.ByteBuffer.wrap(bytes, 4, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int + 8 <= bytes.size
        }
        if (!ended || Build.VERSION.SDK_INT < 28) return ended
        return try {
            // Sin permiso para imágenes parciales, ImageDecoder falla si los datos están dañados.
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                d.setTargetSampleSize(maxOf(1, max(info.size.width, info.size.height) / 512))
            }.recycle()
            true
        } catch (e: IOException) { false }
    }

    private fun decode(bytes: ByteArray, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val raw = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (e: OutOfMemoryError) { null } ?: return null
        val degrees = try { ExifInterface(ByteArrayInputStream(bytes)).rotationDegrees } catch (e: IOException) { 0 }
        val upright = if (degrees == 0) raw else
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
        return scaleDown(upright, maxSide)
    }

    companion object {
        const val MAX_LOGO_BYTES = 5L * 1024 * 1024
        const val MAX_LOGO_SIDE = 1200
        val LOGO_TYPES = setOf("image/png", "image/jpeg", "image/webp")

        fun scaleDown(b: Bitmap, maxSide: Int): Bitmap {
            val side = max(b.width, b.height)
            if (side <= maxSide) return b
            val k = maxSide.toDouble() / side
            return Bitmap.createScaledBitmap(b, (b.width * k).roundToInt().coerceAtLeast(1), (b.height * k).roundToInt().coerceAtLeast(1), true)
        }

        private fun looksLikeImage(b: ByteArray): Boolean = b.size > 12 && (
            (b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte()) || (b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()) ||
                (b[0] == 'R'.code.toByte() && b[8] == 'W'.code.toByte()))
    }
}
