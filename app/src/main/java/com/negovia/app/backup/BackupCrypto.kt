package com.negovia.app.backup

import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.fail
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Archivo: "NEGOVIA1" | sal (16) | iteraciones (4) | prefijo de nonce (7) | bloques.
 * Cada bloque lleva su longitud y va cifrado con AES-256-GCM. El nonce incluye el número de bloque y si es el último,
 * así no se pueden cortar, reordenar ni mezclar bloques sin que se note. La clave sale de la contraseña con PBKDF2.
 */
object BackupCrypto {
    private val MAGIC = "NEGOVIA1".toByteArray()
    const val ITERATIONS = 210_000
    private const val BLOCK = 256 * 1024

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try { return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES") } finally { spec.clearPassword() }
    }

    private fun cipher(mode: Int, key: SecretKeySpec, prefix: ByteArray, index: Int, last: Boolean, header: ByteArray): Cipher {
        val nonce = ByteBuffer.allocate(12).put(prefix).putInt(index).put(if (last) 1 else 0).array()
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, key, GCMParameterSpec(128, nonce)); updateAAD(header) }
    }

    fun encrypt(input: InputStream, output: OutputStream, password: CharArray, iterations: Int = ITERATIONS) {
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val prefix = ByteArray(7).also(random::nextBytes)
        val header = ByteBuffer.allocate(35).put(MAGIC).put(salt).putInt(iterations).put(prefix).array()
        val key = key(password, salt, iterations)
        val out = DataOutputStream(output)
        out.write(header)
        var current = input.readBlock()
        var index = 0
        while (true) {
            val next = if (current.size == BLOCK) input.readBlock() else ByteArray(0)
            val last = next.isEmpty()
            val sealed = cipher(Cipher.ENCRYPT_MODE, key, prefix, index++, last, header).doFinal(current)
            out.writeInt(if (last) -sealed.size else sealed.size)
            out.write(sealed)
            if (last) break
            current = next
        }
        out.flush()
    }

    fun decrypt(input: InputStream, output: OutputStream, password: CharArray) {
        val data = DataInputStream(input)
        val header = ByteArray(35)
        try { data.readFully(header) } catch (e: EOFException) { fail(ErrorCode.BACKUP_INVALID) }
        val buffer = ByteBuffer.wrap(header)
        if (!ByteArray(8).also { buffer.get(it) }.contentEquals(MAGIC)) fail(ErrorCode.BACKUP_INVALID)
        val salt = ByteArray(16).also { buffer.get(it) }
        val iterations = buffer.getInt()
        // Un archivo manipulado no puede obligar a calcular durante horas.
        if (iterations !in 1_000..2_000_000) fail(ErrorCode.BACKUP_INVALID)
        val prefix = ByteArray(7).also { buffer.get(it) }
        val key = key(password, salt, iterations)
        var index = 0
        while (true) {
            val plain = try {
                val length = data.readInt()
                val last = length < 0
                val size = if (last) -length else length
                if (size !in 16..BLOCK + 16) fail(ErrorCode.BACKUP_INVALID)
                val sealed = ByteArray(size).also(data::readFully)
                output.write(cipher(Cipher.DECRYPT_MODE, key, prefix, index, last, header).doFinal(sealed))
                last
            } catch (e: GeneralSecurityException) {
                // Si falla el primer bloque, lo normal es que la contraseña no sea esa.
                fail(if (index == 0) ErrorCode.BACKUP_PASSWORD else ErrorCode.BACKUP_INVALID)
            } catch (e: EOFException) {
                fail(ErrorCode.BACKUP_INVALID)
            }
            index++
            if (plain) break
        }
        if (data.read() != -1) fail(ErrorCode.BACKUP_INVALID)
    }

    private fun InputStream.readBlock(): ByteArray {
        val buffer = ByteArray(BLOCK)
        var n = 0
        while (n < BLOCK) { val r = read(buffer, n, BLOCK - n); if (r < 0) break; n += r }
        return if (n == BLOCK) buffer else buffer.copyOf(n)
    }
}
