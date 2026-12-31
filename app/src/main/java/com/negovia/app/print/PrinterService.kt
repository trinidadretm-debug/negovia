package com.negovia.app.print

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.core.content.ContextCompat
import com.negovia.app.data.PaymentRepository
import com.negovia.app.data.PrinterLanguage
import com.negovia.app.data.PrinterLink
import com.negovia.app.data.ReceiptFormat
import com.negovia.app.data.SavedPrinter
import com.negovia.app.data.db.ReceiptEntity
import com.negovia.app.domain.AppException
import com.negovia.app.domain.ErrorCode
import com.negovia.app.pdf.ReceiptArt
import com.negovia.app.pdf.ReceiptRenderer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class FoundPrinter(val name: String, val address: String, val port: Int = 9100)

/** Impresoras térmicas directas: Bluetooth ya vinculadas y red local por el puerto RAW 9100. */
@Singleton
class PrinterService @Inject constructor(
    @ApplicationContext private val context: Context, private val renderer: ReceiptRenderer, private val payments: PaymentRepository,
) {
    private val lock = Mutex()

    companion object {
        private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        const val DOTS_PER_MM = 8

        /** Permiso que hay que pedir justo antes de usar cada tipo de conexión, o null si no hace falta. */
        fun permissionFor(link: PrinterLink): String? = when {
            link == PrinterLink.BLUETOOTH && Build.VERSION.SDK_INT >= 31 -> Manifest.permission.BLUETOOTH_CONNECT
            link == PrinterLink.NETWORK && Build.VERSION.SDK_INT >= 37 -> Manifest.permission.ACCESS_LOCAL_NETWORK
            else -> null
        }

        fun allowed(context: Context, link: PrinterLink): Boolean =
            permissionFor(link)?.let { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED } ?: true

        /** Formato que se puede mandar directo: una hoja carta va por el servicio de impresión de Android. */
        fun isDirect(format: ReceiptFormat) = format != ReceiptFormat.LETTER

        fun encode(art: ReceiptArt, format: ReceiptFormat, printer: SavedPrinter, widthMm: Int, heightMm: Int): ByteArray {
            val mm = when (format) { ReceiptFormat.MM58 -> 48; ReceiptFormat.MM80 -> 72; else -> widthMm }
            val raster = Raster.of(art.bitmap(mm * DOTS_PER_MM))
            if (printer.language == PrinterLanguage.ESCPOS) return EscPos.receipt(raster, if (format == ReceiptFormat.STICKER) 1 else 4, cut = format != ReceiptFormat.STICKER)
            val height = if (format == ReceiptFormat.STICKER) heightMm else (raster.height + DOTS_PER_MM - 1) / DOTS_PER_MM
            return Tspl.label(raster, mm, height, if (format == ReceiptFormat.STICKER) 2 else 0)
        }
    }

    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    val hasBluetooth get() = adapter != null
    @SuppressLint("MissingPermission")
    fun bluetoothOn(): Boolean = adapter?.isEnabled == true

    /** Solo dispositivos ya vinculados: la app no necesita buscar ni pedir la ubicación. */
    @SuppressLint("MissingPermission")
    fun paired(): List<FoundPrinter> = if (!allowed(context, PrinterLink.BLUETOOTH)) emptyList()
        else runCatching { adapter?.bondedDevices.orEmpty().map { FoundPrinter(it.name ?: it.address, it.address) }.sortedBy { it.name } }.getOrDefault(emptyList())

    /** Impresoras que se anuncian en la red local por el protocolo RAW (_pdl-datastream). */
    fun discover(): Flow<List<FoundPrinter>> = callbackFlow {
        val nsd = context.getSystemService(NsdManager::class.java)
        val found = linkedMapOf<String, FoundPrinter>()
        val pending = ArrayDeque<NsdServiceInfo>()
        var resolving = false
        fun resolveNext() {
            val info = synchronized(found) { if (resolving) return; pending.removeFirstOrNull()?.also { resolving = true } } ?: return
            @Suppress("DEPRECATION")
            runCatching {
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(i: NsdServiceInfo, code: Int) { synchronized(found) { resolving = false }; resolveNext() }
                    override fun onServiceResolved(i: NsdServiceInfo) {
                        val host = i.host?.hostAddress
                        synchronized(found) { if (host != null) found[i.serviceName] = FoundPrinter(i.serviceName, host, i.port); resolving = false; trySend(found.values.toList()) }
                        resolveNext()
                    }
                })
            }.onFailure { synchronized(found) { resolving = false } }
        }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, code: Int) { trySend(emptyList()) }
            override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) { synchronized(found) { pending += info }; resolveNext() }
            override fun onServiceLost(info: NsdServiceInfo) = Unit
        }
        trySend(emptyList())
        val started = runCatching { nsd.discoverServices("_pdl-datastream._tcp", NsdManager.PROTOCOL_DNS_SD, listener) }.isSuccess
        awaitClose { if (started) runCatching { nsd.stopServiceDiscovery(listener) } }
    }

    suspend fun print(receipt: ReceiptEntity, options: ReceiptRenderer.Options, printer: SavedPrinter) {
        val art = renderer.art(receipt, options)
        send(printer, withContext(Dispatchers.Default) { encode(art, options.format, printer, options.widthMm, options.heightMm) })
        payments.markPrinted(receipt.id)
    }

    suspend fun send(printer: SavedPrinter, data: ByteArray) = lock.withLock {
        try {
            if (printer.link == PrinterLink.NETWORK) network(printer, data) else bluetooth(printer, data)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            throw AppException(ErrorCode.PRINTER_PERMISSION, e)
        } catch (e: IllegalArgumentException) {
            throw AppException(ErrorCode.PRINTER_CONNECTION, e)
        } catch (e: IOException) {
            throw AppException(if (printer.link == PrinterLink.NETWORK) ErrorCode.PRINTER_NETWORK else ErrorCode.PRINTER_CONNECTION, e)
        }
    }

    private suspend fun network(printer: SavedPrinter, data: ByteArray) = runInterruptible(Dispatchers.IO) {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(printer.address, printer.port), 6000)
            socket.soTimeout = 6000
            socket.getOutputStream().let { it.write(data); it.flush() }
            // Avisa que no hay más datos y deja que la impresora termine de leer antes de cerrar.
            socket.shutdownOutput()
            runCatching { val buffer = ByteArray(64); socket.soTimeout = 1500; while (socket.getInputStream().read(buffer) > 0) Unit }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun bluetooth(printer: SavedPrinter, data: ByteArray) = withContext(Dispatchers.IO) {
        val bt = adapter ?: throw AppException(ErrorCode.PRINTER_CONNECTION)
        if (!bt.isEnabled) throw AppException(ErrorCode.PRINTER_BLUETOOTH_OFF)
        val device = bt.getRemoteDevice(printer.address)
        val socket = try {
            device.createRfcommSocketToServiceRecord(SPP).also { it.connect() }
        } catch (first: IOException) {
            // Algunas impresoras económicas solo aceptan la conexión sin autenticar.
            device.createInsecureRfcommSocketToServiceRecord(SPP).also { s -> try { s.connect() } catch (e: IOException) { s.close(); throw e } }
        }
        socket.use {
            write(it.outputStream, data)
            // Cerrar enseguida corta el final del recibo: se espera según lo enviado.
            delay(600L + data.size / 12)
        }
    }

    private fun write(out: OutputStream, data: ByteArray) {
        data.asList().chunked(1024).forEach { out.write(it.toByteArray()); out.flush() }
    }
}
