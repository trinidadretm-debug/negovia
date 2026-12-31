package com.negovia.app.ui.settings

import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.negovia.app.R
import com.negovia.app.data.BusinessRepository
import com.negovia.app.data.FileStore
import com.negovia.app.data.db.BusinessEntity
import com.negovia.app.domain.AppException
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.Validation
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.ConfirmDialog
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.LinkButton
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.MenuRow
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NField
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.Notice
import com.negovia.app.ui.common.PillButton
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.Sheet
import com.negovia.app.ui.common.textRes
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

@HiltViewModel
class CompanyViewModel @Inject constructor(
    private val repo: BusinessRepository, private val files: FileStore, messages: Messages,
) : BaseViewModel(messages) {
    var form by mutableStateOf<BusinessEntity?>(null)
        private set
    private var saved: BusinessEntity? = null
    var tried by mutableStateOf(false)
        private set
    var logoError by mutableStateOf<ErrorCode?>(null)
        private set
    var loadingLogo by mutableStateOf(false)
        private set
    /** Imagen elegida que todavía se está recortando. */
    var cropping by mutableStateOf<Bitmap?>(null)
        private set

    init { launch { repo.get().let { saved = it; form = it } } }

    val dirty get() = form != saved
    fun edit(change: (BusinessEntity) -> BusinessEntity) { form = form?.let(change) }

    fun openLogo(uri: Uri?) {
        uri ?: return
        loadingLogo = true
        logoError = null
        launch {
            // Si falla se conserva el logo anterior: solo se sustituye al confirmar el recorte.
            try { cropping = files.readLogo(uri) } catch (e: AppException) { logoError = e.code } finally { loadingLogo = false }
        }
    }

    fun cancelCrop() { cropping = null }
    fun applyCrop(rect: Rect) = launch {
        val source = cropping ?: return@launch
        val path = files.saveLogo(source, rect)
        edit { it.copy(logoPath = path) }
        // El logo se guarda al momento; el resto del formulario espera al botón.
        repo.save(repo.get().copy(logoPath = path))
        saved = saved?.copy(logoPath = path)
        cropping = null
        messages.show(R.string.logo_saved)
    }

    fun removeLogo() = launch {
        edit { it.copy(logoPath = null) }
        repo.save(repo.get().copy(logoPath = null))
        saved = saved?.copy(logoPath = null)
    }

    fun save(onDone: () -> Unit) {
        val f = form ?: return
        tried = true
        if (f.tradeName.isBlank() || badTaxId(f) || badPhone(f) || badEmail(f)) return
        launch {
            repo.save(f.copy(
                tradeName = f.tradeName.trim(), legalName = f.legalName.trim(), taxId = Validation.formatTaxId(f.taxId),
                phone = Validation.formatPhone(f.phone), email = f.email.trim(), address = f.address.trim(), web = f.web.trim(),
            ))
            messages.show(R.string.saved)
            onDone()
        }
    }

    fun badTaxId(f: BusinessEntity) = f.taxId.isNotBlank() && !Validation.isTaxId(f.taxId)
    fun badPhone(f: BusinessEntity) = f.phone.isNotBlank() && !Validation.isPhone(f.phone)
    fun badEmail(f: BusinessEntity) = f.email.isNotBlank() && !Validation.isEmail(f.email)
}

@Composable
fun rememberLogo(path: String?): Bitmap? {
    val context = LocalContext.current
    return produceState<Bitmap?>(null, path) {
        value = if (path == null) null else withContext(Dispatchers.IO) { android.graphics.BitmapFactory.decodeFile(java.io.File(context.filesDir, path).path) }
    }.value
}

@Composable
fun CompanyScreen(onBack: () -> Unit, vm: CompanyViewModel = hiltViewModel()) {
    val cropping = vm.cropping
    if (cropping != null) {
        CropScreen(cropping, vm::cancelCrop, vm::applyCrop)
        return
    }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), vm::openLogo)
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), vm::openLogo)
    var source by rememberSaveable { mutableStateOf(false) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val leave = { if (vm.dirty) leaving = true else onBack() }
    BackHandler(vm.dirty) { leaving = true }

    NScreen(stringResource(R.string.co_title), leave, footer = {
        Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp)) { PrimaryButton(stringResource(R.string.co_save), { vm.save(onBack) }) }
    }) {
        val f = vm.form
        if (f == null) { LoadingState(); return@NScreen }
        val phoneError = stringResource(R.string.err_phone)
        FormColumn {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(N.colors.band).padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                val logo = rememberLogo(f.logoPath)
                Box(Modifier.size(96.dp, 72.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).padding(6.dp), Alignment.Center) {
                    if (logo != null) Image(logo.asImageBitmap(), stringResource(R.string.a11y_logo), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    else Text(stringResource(R.string.co_no_logo), style = MaterialTheme.typography.titleSmall, color = Color(0xFF4F6070), textAlign = TextAlign.Center)
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.co_logo_title), fontWeight = FontWeight.ExtraBold, color = N.colors.onBand)
                    Text(stringResource(vm.logoError?.textRes ?: R.string.co_logo_hint), style = MaterialTheme.typography.labelMedium, color = N.colors.onBand)
                    FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        PillButton(
                            stringResource(if (vm.loadingLogo) R.string.loading else if (f.logoPath == null) R.string.co_logo_load else R.string.change),
                            { source = true }, container = N.colors.action, content = N.colors.onAction,
                        )
                        if (f.logoPath != null) LinkButton(stringResource(R.string.remove), { vm.removeLogo() }, color = N.colors.onBand)
                    }
                }
            }
            NField(stringResource(R.string.co_trade_name), f.tradeName, { v -> vm.edit { it.copy(tradeName = v) } }, max = 80, caps = KeyboardCapitalization.Words,
                error = if (vm.tried && f.tradeName.isBlank()) stringResource(R.string.err_name_empty) else null)
            NField(stringResource(R.string.co_legal_name), f.legalName, { v -> vm.edit { it.copy(legalName = v) } }, max = 100, caps = KeyboardCapitalization.Words)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NField(stringResource(R.string.tax_id), f.taxId, { v -> vm.edit { it.copy(taxId = v) } }, Modifier.weight(1f), keyboard = KeyboardType.Phone, max = 14,
                    error = if (vm.tried && vm.badTaxId(f)) stringResource(R.string.err_tax_id) else null)
                NField(stringResource(R.string.whatsapp), f.phone, { v -> vm.edit { it.copy(phone = v) } }, Modifier.weight(1f), keyboard = KeyboardType.Phone, max = 20,
                    error = if (vm.tried && vm.badPhone(f)) phoneError else null)
            }
            NField(stringResource(R.string.email), f.email, { v -> vm.edit { it.copy(email = v) } }, keyboard = KeyboardType.Email, max = 120,
                error = if (vm.tried && vm.badEmail(f)) stringResource(R.string.err_email) else null)
            NField(stringResource(R.string.address), f.address, { v -> vm.edit { it.copy(address = v) } }, max = 160, caps = KeyboardCapitalization.Sentences, singleLine = false)
            NField(stringResource(R.string.co_web), f.web, { v -> vm.edit { it.copy(web = v) } }, placeholder = stringResource(R.string.co_web_hint), max = 120)
            Notice(stringResource(R.string.co_note), icon = NIcons.Docs)
        }
    }
    if (source) Sheet({ source = false }, stringResource(R.string.co_logo_title)) {
        Column {
            MenuRow(NIcons.Image, stringResource(R.string.from_gallery), { source = false; photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
            MenuRow(NIcons.File, stringResource(R.string.from_files), { source = false; file.launch(FileStore.LOGO_TYPES.toTypedArray()) })
        }
    }
    if (leaving) ConfirmDialog(stringResource(R.string.discard_title), stringResource(R.string.discard_body), stringResource(R.string.discard), onBack, { leaving = false }, danger = true, dismiss = stringResource(R.string.keep_editing))
}

/** Recorte con esquinas arrastrables y vista previa del resultado antes de guardar. */
@Composable
private fun CropScreen(source: Bitmap, onCancel: () -> Unit, onApply: (Rect) -> Unit) {
    BackHandler(onBack = onCancel)
    // Fracciones de la imagen: izquierda, arriba, derecha y abajo.
    var l by remember { mutableStateOf(0f) }
    var t by remember { mutableStateOf(0f) }
    var r by remember { mutableStateOf(1f) }
    var b by remember { mutableStateOf(1f) }
    val rect by remember {
        derivedStateOf {
            val x = (l * source.width).roundToInt().coerceIn(0, source.width - 1)
            val y = (t * source.height).roundToInt().coerceIn(0, source.height - 1)
            Rect(x, y, (r * source.width).roundToInt().coerceIn(x + 1, source.width), (b * source.height).roundToInt().coerceIn(y + 1, source.height))
        }
    }
    val image = remember(source) { source.asImageBitmap() }
    NScreen(stringResource(R.string.crop_title), onCancel, scroll = false, footer = {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(N.colors.band).padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                val preview = remember(rect) { Bitmap.createBitmap(source, rect.left, rect.top, rect.width(), rect.height()).asImageBitmap() }
                Box(Modifier.size(110.dp, 56.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).padding(5.dp), Alignment.Center) {
                    Image(preview, stringResource(R.string.crop_preview), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                }
                Text(stringResource(R.string.crop_preview), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = N.colors.onBand)
                LinkButton(stringResource(R.string.crop_reset), { l = 0f; t = 0f; r = 1f; b = 1f }, color = N.colors.onBand)
            }
            PrimaryButton(stringResource(R.string.crop_save), { onApply(rect) })
        }
    }) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
            val ratio = source.width.toFloat() / source.height
            val w = min(maxWidth.value, maxHeight.value * ratio).dp
            val label = stringResource(R.string.crop_a11y)
            Canvas(Modifier.size(w, w / ratio).semantics { contentDescription = label }.pointerInput(source) {
                var mode = 0 // 0 mover, 1-4 esquinas
                detectDragGestures(onDragStart = { p ->
                    val x = p.x / size.width; val y = p.y / size.height
                    val reach = 36.dp.toPx()
                    fun near(cx: Float, cy: Float) = abs(x - cx) * size.width < reach && abs(y - cy) * size.height < reach
                    mode = when { near(r, b) -> 4; near(l, t) -> 1; near(r, t) -> 2; near(l, b) -> 3; else -> 0 }
                }) { change, drag ->
                    change.consume()
                    val dx = drag.x / size.width; val dy = drag.y / size.height; val m = 0.08f
                    when (mode) {
                        0 -> {
                            val mx = dx.coerceIn(-l, 1 - r); val my = dy.coerceIn(-t, 1 - b)
                            l += mx; r += mx; t += my; b += my
                        }
                        1 -> { l = (l + dx).coerceIn(0f, r - m); t = (t + dy).coerceIn(0f, b - m) }
                        2 -> { r = (r + dx).coerceIn(l + m, 1f); t = (t + dy).coerceIn(0f, b - m) }
                        3 -> { l = (l + dx).coerceIn(0f, r - m); b = (b + dy).coerceIn(t + m, 1f) }
                        4 -> { r = (r + dx).coerceIn(l + m, 1f); b = (b + dy).coerceIn(t + m, 1f) }
                    }
                }
            }) {
                drawRect(Color(0xFFD9DEE3))
                drawImage(image, dstSize = androidx.compose.ui.unit.IntSize(size.width.roundToInt(), size.height.roundToInt()))
                val x0 = l * size.width; val y0 = t * size.height; val x1 = r * size.width; val y1 = b * size.height
                val shade = Color.Black.copy(alpha = 0.55f)
                drawRect(shade, Offset.Zero, Size(size.width, y0))
                drawRect(shade, Offset(0f, y1), Size(size.width, size.height - y1))
                drawRect(shade, Offset(0f, y0), Size(x0, y1 - y0))
                drawRect(shade, Offset(x1, y0), Size(size.width - x1, y1 - y0))
                drawRect(Color.White, Offset(x0, y0), Size(x1 - x0, y1 - y0), style = Stroke(2.dp.toPx()))
                listOf(Offset(x0, y0), Offset(x1, y0), Offset(x0, y1), Offset(x1, y1)).forEach {
                    drawCircle(Color.White, 11.dp.toPx(), it); drawCircle(Color(0xFF0B69B7), 8.dp.toPx(), it)
                }
            }
        }
    }
}
