package com.negovia.app.print

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

/** Imagen de un bit por punto: 1 = negro. Cada fila ocupa bytes completos. */
class Raster(val width: Int, val height: Int, val bytes: ByteArray) {
    val stride get() = (width + 7) / 8

    companion object {
        /** Umbral para textos y barras nítidos, con difusión de error solo en los grises (logo). */
        fun of(bitmap: Bitmap): Raster {
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            return of(w, h) { i -> pixels[i] }
        }

        fun of(w: Int, h: Int, argb: (Int) -> Int): Raster {
            val stride = (w + 7) / 8
            val out = ByteArray(stride * h)
            fun light(x: Int, y: Int): Int {
                val c = argb(y * w + x)
                val a = c ushr 24
                val gray = (299 * (c shr 16 and 255) + 587 * (c shr 8 and 255) + 114 * (c and 255)) / 1000
                return (gray * a + 255 * (255 - a)) / 255
            }
            // Gris rodeado de grises: es una zona del logo. Un gris suelto es el borde suavizado de una letra.
            fun area(x: Int, y: Int) = x in 1 until w - 1 && y in 1 until h - 1 &&
                light(x - 1, y) in 40..230 && light(x + 1, y) in 40..230 && light(x, y - 1) in 40..230 && light(x, y + 1) in 40..230
            var row = FloatArray(w + 2)
            var next = FloatArray(w + 2)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val light = light(x, y)
                    val soft = light in 40..230 && area(x, y)
                    val value = if (soft) light + row[x + 1] else light.toFloat()
                    val black = value < 128
                    if (black) out[y * stride + x / 8] = (out[y * stride + x / 8].toInt() or (0x80 shr (x % 8))).toByte()
                    if (soft) {
                        val error = value - if (black) 0f else 255f
                        row[x + 2] += error * 7 / 16
                        next[x] += error * 3 / 16
                        next[x + 1] += error * 5 / 16
                        next[x + 2] += error / 16
                    }
                }
                val t = row; row = next; next = t.also { it.fill(0f) }
            }
            return Raster(w, h, out)
        }
    }
}

object EscPos {
    /** Inicializa, manda la imagen en franjas (GS v 0) y corta el papel si la impresora tiene cuchilla. */
    fun receipt(r: Raster, feedLines: Int = 4, cut: Boolean = true): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x1B, 0x40))
        var y = 0
        while (y < r.height) {
            // Franjas cortas: muchas impresoras económicas tienen poca memoria.
            val rows = minOf(BAND, r.height - y)
            out.write(byteArrayOf(0x1D, 0x76, 0x30, 0, (r.stride and 0xFF).toByte(), (r.stride shr 8).toByte(), (rows and 0xFF).toByte(), (rows shr 8).toByte()))
            out.write(r.bytes, y * r.stride, rows * r.stride)
            y += rows
        }
        out.write(byteArrayOf(0x1B, 0x64, feedLines.toByte()))
        if (cut) out.write(byteArrayOf(0x1D, 0x56, 0x42, 0))
        return out.toByteArray()
    }

    const val BAND = 128
}

object Tspl {
    /** Etiqueta adhesiva para impresoras TSPL. En BITMAP un bit en 0 es negro, al revés que en ESC/POS. */
    fun label(r: Raster, widthMm: Int, heightMm: Int, gapMm: Int = 2, copies: Int = 1): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("SIZE $widthMm mm,$heightMm mm\r\nGAP $gapMm mm,0 mm\r\nDIRECTION 1\r\nCLS\r\nBITMAP 0,0,${r.stride},${r.height},0,".toByteArray(Charsets.US_ASCII))
        val inverted = ByteArray(r.bytes.size) { r.bytes[it].toInt().inv().toByte() }
        // Los puntos de relleno al final de cada fila quedan en blanco.
        out.write(inverted)
        out.write("\r\nPRINT 1,$copies\r\n".toByteArray(Charsets.US_ASCII))
        return out.toByteArray()
    }
}
