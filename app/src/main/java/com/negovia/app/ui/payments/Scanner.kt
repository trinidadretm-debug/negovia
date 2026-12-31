package com.negovia.app.ui.payments

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.LuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.negovia.app.R
import com.negovia.app.data.PaymentRepository
import com.negovia.app.data.snapshot
import com.negovia.app.domain.Numbering
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.EmptyState
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NField
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.PrimaryButton
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.Executors
import javax.inject.Inject

object BarcodeReader {
    /** Busca un Code 128 en la imagen, también girada 90°. */
    fun read(source: LuminanceSource): String? {
        val reader = MultiFormatReader().apply { setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.CODE_128), DecodeHintType.TRY_HARDER to true)) }
        return try { reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text } catch (e: NotFoundException) { null }
    }
}

@HiltViewModel
class ScannerViewModel @Inject constructor(private val payments: PaymentRepository, messages: Messages) : BaseViewModel(messages) {
    private var busy = false
    private var lastMiss = ""

    fun found(code: String, open: (receipt: Long, invoice: Long) -> Unit) {
        if (busy) return
        busy = true
        launch {
            val number = Numbering.parseReceipt(code) ?: code.trim().toIntOrNull()
            val receipt = number?.let { payments.receiptByNumber(it) }
            if (receipt != null) { open(receipt.id, receipt.snapshot().invoiceId); return@launch }
            if (code != lastMiss) messages.show(R.string.scan_unknown, code)
            lastMiss = code
            busy = false
        }
    }
}

@Composable
fun ScannerScreen(onBack: () -> Unit, onFound: (receipt: Long, invoice: Long) -> Unit, vm: ScannerViewModel = hiltViewModel()) {
    val context = LocalContext.current
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(granted()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it; asked = true }
    LaunchedEffect(Unit) { if (!allowed && !asked) launcher.launch(Manifest.permission.CAMERA) }
    NScreen(stringResource(R.string.scan_receipt), onBack) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp)) {
            if (allowed) {
                val label = stringResource(R.string.scan_area)
                Box(Modifier.fillMaxWidth().aspectRatio(1.1f).clip(RoundedCornerShape(14.dp)).semantics { contentDescription = label }) {
                    CameraView { code -> vm.found(code, onFound) }
                    Box(Modifier.align(Alignment.Center).fillMaxWidth(0.86f).aspectRatio(2.6f).border(3.dp, Color(0xFF8AD2FF), RoundedCornerShape(12.dp)))
                }
                Text(stringResource(R.string.scan_help))
            } else {
                EmptyState(stringResource(R.string.scan_permission), stringResource(R.string.scan_permission_body), NIcons.Camera, action = stringResource(R.string.open_settings), onAction = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                })
                androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { allowed = granted(); onPauseOrDispose { } }
            }
            NField(stringResource(R.string.scan_type), typed, { typed = it }, placeholder = "REC-0001", max = 16, caps = KeyboardCapitalization.Characters)
            PrimaryButton(stringResource(R.string.scan_find), { vm.found(typed, onFound) }, enabled = typed.isNotBlank())
        }
    }
}

@Composable
private fun CameraView(onCode: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val current by rememberUpdatedState(onCode)
    val view = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    DisposableEffect(owner) {
        val executor = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var disposed = false
        future.addListener({
            if (disposed) return@addListener
            runCatching {
                val p = future.get().also { provider = it }
                val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                analysis.setAnalyzer(executor) { image -> image.use { read(it) }?.let { code -> main.execute { current(code) } } }
                val camera = if (p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                p.unbindAll()
                p.bindToLifecycle(owner, camera, preview, analysis)
            }
        }, main)
        onDispose { disposed = true; provider?.unbindAll(); executor.shutdown() }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}

private fun read(image: ImageProxy): String? {
    val plane = image.planes[0]
    val data = ByteArray(plane.buffer.remaining()).also { plane.buffer.get(it) }
    val stride = plane.rowStride
    val upright = BarcodeReader.read(PlanarYUVLuminanceSource(data, stride, data.size / stride, 0, 0, image.width, minOf(image.height, data.size / stride), false))
    if (upright != null) return upright
    // Con el teléfono en vertical el sensor entrega la imagen acostada.
    val w = image.width
    val h = minOf(image.height, data.size / stride)
    val turned = ByteArray(w * h)
    for (y in 0 until h) for (x in 0 until w) turned[x * h + (h - 1 - y)] = data[y * stride + x]
    return BarcodeReader.read(PlanarYUVLuminanceSource(turned, h, w, 0, 0, h, w, false))
}
