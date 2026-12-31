package com.negovia.app.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Convierte páginas del PDF real en imágenes para la vista previa: lo que se ve es lo que se envía. */
object PdfPages {
    private val lock = Mutex()

    suspend fun count(file: File): Int = open(file) { it.pageCount }

    suspend fun page(file: File, index: Int, width: Int): Bitmap = open(file) { pdf ->
        pdf.openPage(index).use { page ->
            val bitmap = Bitmap.createBitmap(width, width * page.height / page.width, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }
    }

    private suspend fun <T> open(file: File, block: (PdfRenderer) -> T): T = withContext(Dispatchers.IO) {
        lock.withLock { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use(block) } }
    }
}
