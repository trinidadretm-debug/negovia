package com.negovia.app.ui.send

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.negovia.app.R
import com.negovia.app.data.AppSettings
import com.negovia.app.domain.DocKind
import com.negovia.app.i18n.localized
import java.io.File

enum class Channel { WHATSAPP, EMAIL }
enum class MessageKind(val whatsapp: Int, val email: Int) {
    INVOICE(R.string.msg_invoice_whatsapp, R.string.msg_invoice_email), QUOTE(R.string.msg_quote_whatsapp, R.string.msg_quote_email),
    CREDIT_NOTE(R.string.msg_credit_whatsapp, R.string.msg_credit_email), RECEIPT(R.string.msg_receipt_whatsapp, R.string.msg_receipt_email);

    companion object { fun of(kind: DocKind) = valueOf(kind.name) }
}

fun messageKey(kind: MessageKind, channel: Channel, language: String) = "${kind.name}.${channel.name}.$language".lowercase()

/** Plantilla editada por el usuario o, si no la cambió, el texto de la app en el idioma del documento. */
fun Context.messageTemplate(settings: AppSettings, kind: MessageKind, channel: Channel, language: String): String =
    settings.messages[messageKey(kind, channel, language)] ?: localized(language).getString(if (channel == Channel.WHATSAPP) kind.whatsapp else kind.email)

object Sharing {
    private val whatsAppPackages = listOf("com.whatsapp" to "WhatsApp", "com.whatsapp.w4b" to "WhatsApp Business")

    fun whatsApps(context: Context): List<Pair<String, String>> = whatsAppPackages.filter { (name, _) ->
        runCatching { context.packageManager.getApplicationInfo(name, 0).enabled }.getOrDefault(false)
    }

    private fun send(context: Context, uri: Uri, mime: String, text: String) = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        if (text.isNotBlank()) putExtra(Intent.EXTRA_TEXT, text)
        // clipData hace que el permiso temporal de lectura llegue también a través del selector.
        clipData = ClipData.newUri(context.contentResolver, "PDF", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun whatsApp(context: Context, uri: Uri, text: String, packageName: String) = send(context, uri, "application/pdf", text).setPackage(packageName)

    fun email(context: Context, uri: Uri, to: String, subject: String, text: String) = send(context, uri, "application/pdf", text).apply {
        if (to.isNotBlank()) putExtra(Intent.EXTRA_EMAIL, arrayOf(to))
        putExtra(Intent.EXTRA_SUBJECT, subject)
        // Limita la lista a aplicaciones de correo.
        selector = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
    }

    fun chooser(context: Context, uri: Uri, mime: String, text: String): Intent = Intent.createChooser(send(context, uri, mime, text), null)

    fun copy(context: Context, text: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.message), text))
    }

    /** Intenta la aplicación pedida y, si no está, abre el menú Compartir de Android. */
    fun open(primary: Intent, fallback: () -> Intent, launch: (Intent) -> Unit): Boolean = try {
        launch(primary); true
    } catch (e: ActivityNotFoundException) {
        launch(fallback()); false
    } catch (e: SecurityException) {
        launch(fallback()); false
    }

    /** Imprime un PDF ya creado con cualquier impresora que Android conozca (WiFi, USB o servicio del fabricante). */
    fun print(context: Context, file: File, size: PrintAttributes.MediaSize = PrintAttributes.MediaSize.NA_LETTER) {
        val manager = context.getSystemService(PrintManager::class.java) ?: return
        val attributes = PrintAttributes.Builder().setMediaSize(size).setMinMargins(PrintAttributes.Margins.NO_MARGINS).build()
        manager.print(file.name, PdfAdapter(file), attributes)
    }

    private class PdfAdapter(private val file: File) : PrintDocumentAdapter() {
        override fun onLayout(old: PrintAttributes?, new: PrintAttributes, signal: CancellationSignal, callback: LayoutResultCallback, extras: Bundle?) {
            if (signal.isCanceled) callback.onLayoutCancelled()
            else callback.onLayoutFinished(PrintDocumentInfo.Builder(file.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), old != new)
        }

        override fun onWrite(pages: Array<out PageRange>, target: ParcelFileDescriptor, signal: CancellationSignal, callback: WriteResultCallback) {
            try {
                file.inputStream().use { input -> ParcelFileDescriptor.AutoCloseOutputStream(target).use { input.copyTo(it) } }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(null)
            }
        }
    }
}
