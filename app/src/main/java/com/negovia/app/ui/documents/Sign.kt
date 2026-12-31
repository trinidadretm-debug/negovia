package com.negovia.app.ui.documents

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import com.negovia.app.R
import com.negovia.app.data.DocumentRepository
import com.negovia.app.data.FileStore
import com.negovia.app.data.db.DocumentEntity
import com.negovia.app.domain.Money
import com.negovia.app.domain.Numbering
import com.negovia.app.domain.PdfColors
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.LinkButton
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min

@HiltViewModel
class SignViewModel @Inject constructor(state: SavedStateHandle, private val repo: DocumentRepository, private val files: FileStore, messages: Messages) : BaseViewModel(messages) {
    private val id = state.get<Long>("id") ?: 0L
    var doc by mutableStateOf<DocumentEntity?>(null)
        private set
    /** Trazos en el ViewModel: girar el teléfono no borra la firma a medias. */
    val strokes = mutableStateListOf<List<Offset>>()
    var saving by mutableStateOf(false)
        private set
    init { launch { doc = repo.get(id) } }

    fun save(done: () -> Unit) {
        if (saving || strokes.isEmpty()) return
        saving = true
        launch {
            try {
                repo.sign(id, files.saveSignature(draw()))
                messages.show(R.string.quote_signed)
                done()
            } finally { saving = false }
        }
    }

    /** Solo la firma, recortada y con fondo transparente. */
    private fun draw(): Bitmap {
        val points = strokes.flatten()
        val margin = 12f
        val left = points.minOf { it.x } - margin
        val top = points.minOf { it.y } - margin
        val w = max(points.maxOf { it.x } + margin - left, 40f)
        val h = max(points.maxOf { it.y } + margin - top, 40f)
        val k = min(1f, 1000f / max(w, h))
        val bitmap = Bitmap.createBitmap((w * k).toInt(), (h * k).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { scale(k, k); translate(-left, -top) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PdfColors.INK; style = Paint.Style.STROKE; strokeWidth = 7f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        strokes.forEach { s ->
            val path = android.graphics.Path().apply { moveTo(s[0].x, s[0].y); s.drop(1).forEach { lineTo(it.x, it.y) }; if (s.size == 1) lineTo(s[0].x + 0.1f, s[0].y) }
            canvas.drawPath(path, paint)
        }
        return bitmap
    }
}

@Composable
fun SignScreen(onBack: () -> Unit, vm: SignViewModel = hiltViewModel()) {
    var current by androidx.compose.runtime.remember { mutableStateOf<List<Offset>>(emptyList()) }
    val d = vm.doc
    NScreen(stringResource(R.string.sign_title), onBack, scroll = false, footer = {
        Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp)) { PrimaryButton(stringResource(R.string.sign_accept), { vm.save(onBack) }, enabled = vm.strokes.isNotEmpty(), loading = vm.saving) }
    }) {
        if (d == null) { LoadingState(); return@NScreen }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(N.colors.surface).padding(14.dp)) {
                Text(d.clientName, style = MaterialTheme.typography.titleMedium)
                Text("${kindName(d.kind)} ${d.number?.let(Numbering::format).orEmpty()} · ${Money.format(d.totalCents, d.currency)}", color = N.colors.textSoft)
            }
            val label = stringResource(R.string.sign_area)
            // La hoja es blanca también en tema oscuro: así se verá la firma en el PDF.
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).border(1.dp, N.colors.fieldLine, RoundedCornerShape(14.dp)).semantics { contentDescription = label }) {
                if (vm.strokes.isEmpty() && current.isEmpty()) Text(stringResource(R.string.sign_hint), Modifier.align(Alignment.Center), color = Color(0xFF4F6070))
                Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        var points = listOf(down.position)
                        current = points
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            points = points + change.historical.map { it.position } + change.position
                            current = points
                            change.consume()
                        }
                        vm.strokes += points
                        current = emptyList()
                    }
                }) {
                    (vm.strokes + listOf(current)).filter { it.isNotEmpty() }.forEach { s ->
                        val path = Path().apply { moveTo(s[0].x, s[0].y); s.drop(1).forEach { lineTo(it.x, it.y) }; if (s.size == 1) lineTo(s[0].x + 0.1f, s[0].y) }
                        drawPath(path, Color(PdfColors.INK), style = Stroke(7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
            LinkButton(stringResource(R.string.sign_clear), { vm.strokes.clear() }, enabled = vm.strokes.isNotEmpty())
        }
    }
}
