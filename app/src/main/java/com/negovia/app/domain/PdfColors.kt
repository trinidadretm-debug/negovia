package com.negovia.app.domain

import kotlin.math.pow

/** Colores ARGB como Int, sin depender de Android para poder probarlos. */
object PdfColors {
    const val SKY = 0xFF8AD2FF.toInt()
    const val SKY_LIGHT = 0xFFC9EAFF.toInt()
    const val BLUE = 0xFF0B69B7.toInt()
    const val INK = 0xFF0E1E2E.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()
    const val BLACK = 0xFF000000.toInt()

    enum class Named(val argb: Int) {
        SKY(0xFF8AD2FF.toInt()), BLUE(0xFF0B69B7.toInt()), NAVY(0xFF17325C.toInt()), TURQUOISE(0xFF7FDCE0.toInt()),
        MINT(0xFFA5E8CF.toInt()), GREEN(0xFF1F7A4D.toInt()), YELLOW(0xFFFFD95A.toInt()), PEACH(0xFFFFC9A8.toInt()),
        ORANGE(0xFFC2500F.toInt()), RED(0xFFB3261E.toInt()), PINK(0xFFFFC2D6.toInt()), PURPLE(0xFF6B3FA0.toInt()),
        GRAY(0xFFD3DBE3.toInt()), BLACK(0xFF1C1F24.toInt()),
    }

    fun luminance(argb: Int): Double {
        fun channel(shift: Int): Double {
            val v = ((argb shr shift) and 0xFF) / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    fun contrast(a: Int, b: Int): Double {
        val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    /** Texto oscuro o blanco, el que llegue a 4.5:1. El negro puro cubre los tonos medios donde ninguno llega. */
    fun textOn(background: Int): Int = listOf(INK, WHITE, BLACK).firstOrNull { contrast(background, it) >= 4.5 } ?: BLACK

    /** Fondo del recuadro del total según el color de la banda. */
    fun totalBox(band: Int): Int = when {
        band == SKY -> BLUE
        band == SKY_LIGHT -> SKY
        textOn(band) == WHITE -> band
        else -> INK
    }

    fun parseHex(text: String): Int? {
        val hex = text.trim().removePrefix("#")
        if (!hex.matches(Regex("[0-9a-fA-F]{6}"))) return null
        return (0xFF000000 or hex.toLong(16)).toInt()
    }

    fun toHex(argb: Int): String = "#%06X".format(argb and 0xFFFFFF)
}
