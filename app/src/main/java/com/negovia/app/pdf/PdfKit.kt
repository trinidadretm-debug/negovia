package com.negovia.app.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import com.negovia.app.R
import com.negovia.app.domain.PdfColors
import java.io.File

/** Hoja carta en puntos (72 por pulgada). Las medidas de la maqueta en píxeles se multiplican por 0.75. */
object Sheet {
    const val W = 612f
    const val H = 792f
    const val M = 42f
    const val RIGHT = W - M
    const val WIDTH = W - 2 * M
    /** Hasta dónde llega el contenido; debajo va el número de página. */
    const val BOTTOM = 742f
    const val SOFT = 0xFF4F6070.toInt()
    const val LINE = 0xFFC5D3DF.toInt()
}

/** Tipografía y utilidades de texto. Todo se dibuja como texto vectorial, nunca como imagen. */
class Pen(context: Context) {
    private val faces = mapOf(
        400 to R.font.figtree_regular, 600 to R.font.figtree_semibold, 700 to R.font.figtree_bold, 800 to R.font.figtree_extrabold,
    ).mapValues { ResourcesCompat.getFont(context, it.value)!! }

    fun text(size: Float, weight: Int = 400, color: Int = PdfColors.INK, align: Paint.Align = Paint.Align.LEFT) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
        typeface = faces.getValue(weight); textSize = size; this.color = color; textAlign = align
        fontFeatureSettings = "tnum"
        if (size >= 20f) letterSpacing = -0.03f
    }

    fun wrap(text: String, paint: TextPaint, width: Float): List<String> {
        if (text.isBlank()) return emptyList()
        val measure = TextPaint(paint).apply { textAlign = Paint.Align.LEFT }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, measure, width.toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
        return (0 until layout.lineCount).map { text.substring(layout.getLineStart(it), layout.getLineEnd(it)).trimEnd() }
    }

    /** Reduce el tamaño hasta que quepa; si ni así cabe, recorta con puntos suspensivos. */
    fun fit(text: String, paint: TextPaint, width: Float, min: Float = paint.textSize * 0.55f): Pair<String, TextPaint> {
        val p = TextPaint(paint)
        while (p.measureText(text) > width && p.textSize > min) p.textSize = (p.textSize - 0.5f).coerceAtLeast(min)
        return (if (p.measureText(text) <= width) text else TextUtils.ellipsize(text, p, width, TextUtils.TruncateAt.END).toString()) to p
    }
}

fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
fun Canvas.hline(x1: Float, x2: Float, y: Float, width: Float, color: Int) = drawRect(x1, y, x2, y + width, fill(color))

/** Dibuja una imagen completa dentro de la caja, sin deformarla. Devuelve el rectángulo usado. */
fun Canvas.drawContained(bitmap: Bitmap, box: RectF, alignX: Float = 0.5f, alignY: Float = 0.5f): RectF {
    val r = contained(bitmap, box, alignX, alignY)
    drawBitmap(bitmap, null, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    return r
}

fun contained(bitmap: Bitmap, box: RectF, alignX: Float = 0.5f, alignY: Float = 0.5f): RectF {
    val k = minOf(box.width() / bitmap.width, box.height() / bitmap.height)
    val w = bitmap.width * k
    val h = bitmap.height * k
    val x = box.left + (box.width() - w) * alignX
    val y = box.top + (box.height() - h) * alignY
    return RectF(x, y, x + w, y + h)
}

/** Va llenando páginas. El dibujo se guarda y se ejecuta al final, cuando ya se sabe cuántas páginas hay. */
class PageFlow(private val startPage: PageFlow.() -> Unit) {
    private val pages = mutableListOf<MutableList<(Canvas) -> Unit>>()
    var y = 0f
    val index get() = pages.lastIndex
    val count get() = pages.size

    fun draw(op: (Canvas) -> Unit) { pages.last() += op }
    fun newPage() { pages += mutableListOf<(Canvas) -> Unit>(); y = Sheet.M; startPage() }
    fun need(height: Float) { if (y + height > Sheet.BOTTOM) newPage() }

    fun text(value: String, x: Float, baseline: Float, paint: TextPaint) = draw { it.drawText(value, x, baseline, paint) }

    fun write(target: File, footer: (Canvas, page: Int, total: Int) -> Unit) {
        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { i, ops ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(Sheet.W.toInt(), Sheet.H.toInt(), i + 1).create())
                ops.forEach { it(page.canvas) }
                footer(page.canvas, i + 1, pages.size)
                pdf.finishPage(page)
            }
            target.outputStream().use(pdf::writeTo)
        } finally {
            pdf.close()
        }
    }
}
