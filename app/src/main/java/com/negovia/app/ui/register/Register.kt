package com.negovia.app.ui.register

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.data.AppJson
import com.negovia.app.data.CategoryRepository
import com.negovia.app.data.FileStore
import com.negovia.app.data.MethodRepository
import com.negovia.app.data.MovementRepository
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.MovementEntity
import com.negovia.app.data.db.MovementRow
import com.negovia.app.data.db.MovementType
import com.negovia.app.domain.AppException
import com.negovia.app.domain.Currency
import com.negovia.app.domain.ErrorCode
import com.negovia.app.domain.Money
import com.negovia.app.i18n.categoryName
import com.negovia.app.i18n.methodName
import com.negovia.app.ui.common.AmountInput
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.Chip
import com.negovia.app.ui.common.ConfirmDialog
import com.negovia.app.ui.common.DateField
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.IconBtn
import com.negovia.app.ui.common.LinkButton
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.MenuRow
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NField
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.Notice
import com.negovia.app.ui.common.PickField
import com.negovia.app.ui.common.PickSheet
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.Segmented
import com.negovia.app.ui.common.Sheet
import com.negovia.app.ui.common.UiMessage
import com.negovia.app.ui.settings.CategorySheet
import com.negovia.app.ui.settings.rememberLogo
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File
import java.time.LocalDate
import javax.inject.Inject

@Serializable
data class RegisterForm(
    val id: Long = 0, val type: MovementType = MovementType.EXPENSE, val amount: String = "", val currency: Currency = Currency.DOP,
    val expenseCategory: Long = 0, val incomeCategory: Long = 0, val description: String = "", val epochDay: Long = LocalDate.now().toEpochDay(),
    val methodId: Long = 0, val photos: List<String> = emptyList(),
) {
    val categoryId get() = if (type == MovementType.EXPENSE) expenseCategory else incomeCategory
}

@HiltViewModel
class RegisterViewModel @Inject constructor(
    private val state: SavedStateHandle, private val repo: MovementRepository, private val categoriesRepo: CategoryRepository,
    methodsRepo: MethodRepository, private val settings: SettingsRepository, private val files: FileStore, messages: Messages,
) : BaseViewModel(messages) {
    val categories = categoriesRepo.observe().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val methods = methodsRepo.observe().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val id = state.get<Long>("id") ?: 0L
    /** El borrador viaja en SavedStateHandle: sobrevive a un cambio de idioma y a que Android cierre el proceso. */
    var form by mutableStateOf(state.get<String>(KEY)?.let { AppJson.decodeFromString<RegisterForm>(it) })
        private set
    var original by mutableStateOf<MovementRow?>(null)
        private set
    var linkedDocument by mutableStateOf<Long?>(null)
        private set
    var tried by mutableStateOf(false)
        private set
    var categoryError by mutableStateOf<ErrorCode?>(null)
    var saving by mutableStateOf(false)
        private set

    init {
        launch {
            original = if (id == 0L) null else repo.get(id)
            linkedDocument = original?.movement?.paymentId?.let { repo.documentOf(it) }
            if (form == null) form = original?.let { row ->
                val m = row.movement
                RegisterForm(m.id, m.type, Money.plain(m.amountCents), m.currency, m.categoryId, m.categoryId, m.description, m.date.toEpochDay(), m.methodId, row.attachments.map { it.path })
            } ?: blank()
        }
    }

    private suspend fun blank(): RegisterForm {
        val list = categoriesRepo.observe().first().map { it.category }.filter { !it.archived }
        val method = methods.first { it != null }!!.first().id
        return RegisterForm(
            currency = settings.get().currency, methodId = method,
            expenseCategory = list.first { it.type == MovementType.EXPENSE }.id, incomeCategory = list.first { it.type == MovementType.INCOME }.id,
        )
    }

    fun edit(change: (RegisterForm) -> RegisterForm) {
        form = form?.let(change)?.also { state[KEY] = AppJson.encodeToString(RegisterForm.serializer(), it) }
    }
    fun pickCategory(id: Long) = edit { if (it.type == MovementType.EXPENSE) it.copy(expenseCategory = id) else it.copy(incomeCategory = id) }

    fun createCategory(name: String, color: Int, icon: String?, done: () -> Unit) = launch {
        try {
            pickCategory(categoriesRepo.save(null, form!!.type, name, color, icon))
            done()
        } catch (e: AppException) { categoryError = e.code }
    }

    fun newCameraFile(): File = files.newCameraFile()
    fun uriFor(file: File): Uri = files.uriFor(file)
    fun addPhoto(uri: Uri?) { uri ?: return; launch { val path = files.savePhoto(uri); edit { it.copy(photos = it.photos + path) } } }
    fun removePhoto(path: String) = edit { it.copy(photos = it.photos - path) }

    fun save(done: () -> Unit) {
        val f = form ?: return
        val cents = Money.parse(f.amount)
        tried = true
        if (cents == null || cents <= 0 || saving) return
        saving = true
        launch {
            try {
                val old = original?.movement
                val entity = if (old?.paymentId != null) old.copy(categoryId = f.categoryId) else MovementEntity(
                    id = f.id, type = f.type, amountCents = cents, currency = f.currency, categoryId = f.categoryId, description = f.description.trim(),
                    date = LocalDate.ofEpochDay(f.epochDay), methodId = f.methodId, createdAt = old?.createdAt ?: System.currentTimeMillis(),
                )
                repo.save(entity, f.photos)
                messages.show(if (f.type == MovementType.EXPENSE) R.string.expense_saved else R.string.income_saved)
                if (id == 0L) { form = blank(); state.remove<String>(KEY); tried = false }
                done()
            } finally { saving = false }
        }
    }

    fun delete(done: () -> Unit) = launch {
        val row = original ?: return@launch
        repo.delete(row)
        messages.show(deletedMessage(row, repo))
        done()
    }

    companion object { private const val KEY = "form" }
}

/** Aviso de borrado con "Deshacer". No depende de la pantalla, que ya se cerró. */
fun deletedMessage(row: MovementRow, repo: MovementRepository) = UiMessage(R.string.movement_deleted, action = R.string.undo, onAction = {
    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class) GlobalScope.launch { repo.restore(row) }
})

@Composable
fun RegisterScreen(onBack: () -> Unit, onOpenDocument: (Long) -> Unit, vm: RegisterViewModel = hiltViewModel()) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val methods by vm.methods.collectAsStateWithLifecycle()
    val res = LocalResources.current
    var newCategory by rememberSaveable { mutableStateOf(false) }
    var pickMethod by rememberSaveable { mutableStateOf(false) }
    var photoSource by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var viewing by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraDenied by rememberSaveable { mutableStateOf(false) }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), vm::addPhoto)
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) cameraPath?.let { vm.addPhoto(vm.uriFor(File(it))) } }
    fun shoot() { val file = vm.newCameraFile(); cameraPath = file.path; camera.launch(vm.uriFor(file)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) shoot() else cameraDenied = true }

    val f = vm.form
    val linked = vm.original?.movement?.paymentId != null
    val expense = f?.type != MovementType.INCOME
    NScreen(
        stringResource(if ((f?.id ?: 0) == 0L) R.string.reg_title else R.string.reg_edit), onBack,
        actions = { if (f != null && f.id != 0L && !linked) IconBtn(NIcons.Delete, stringResource(R.string.delete), { deleting = true }, tint = N.colors.danger) },
        footer = {
            Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp)) {
                PrimaryButton(stringResource(if (expense) R.string.save_expense else R.string.save_income), { vm.save(onBack) }, enabled = f != null, loading = vm.saving)
            }
        },
    ) {
        val cats = categories; val ways = methods
        if (f == null || cats == null || ways == null) { LoadingState(); return@NScreen }
        FormColumn(16.dp) {
            if (linked) Notice(stringResource(R.string.reg_linked), icon = NIcons.Docs)
            else Segmented(listOf(MovementType.EXPENSE to stringResource(R.string.expense), MovementType.INCOME to stringResource(R.string.income)), f.type, { t -> vm.edit { it.copy(type = t) } })
            AmountInput(
                stringResource(R.string.amount_in, f.currency.symbol), f.amount, { v -> vm.edit { it.copy(amount = v) } },
                if (expense) N.colors.expenseBand else N.colors.band, enabled = !linked,
                error = if (vm.tried && (Money.parse(f.amount) ?: 0) <= 0) stringResource(R.string.err_payment_invalid) else null,
            ) {
                if (!linked) {
                    val other = if (f.currency == Currency.DOP) Currency.USD else Currency.DOP
                    LinkButton(stringResource(R.string.change_to, other.symbol), { vm.edit { it.copy(currency = other) } }, color = N.colors.onBand)
                }
            }
            Column {
                Text(stringResource(R.string.category), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    cats.filter { it.category.type == f.type && (!it.category.archived || it.category.id == f.categoryId) }.forEach { c ->
                        Chip(res.categoryName(c.category), c.category.id == f.categoryId, { vm.pickCategory(c.category.id) }, dot = Color(c.category.color))
                    }
                    DashedChip(stringResource(R.string.new_plus)) { vm.categoryError = null; newCategory = true }
                }
            }
            NField(stringResource(R.string.description), f.description, { v -> vm.edit { it.copy(description = v) } }, enabled = !linked, max = 120, caps = KeyboardCapitalization.Sentences)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DateField(stringResource(R.string.date), LocalDate.ofEpochDay(f.epochDay), { d -> vm.edit { it.copy(epochDay = d.toEpochDay()) } }, Modifier.weight(1f), enabled = !linked)
                PickField(stringResource(R.string.payment_method), ways.firstOrNull { it.id == f.methodId }?.let { res.methodName(it) } ?: vm.original?.method?.let { res.methodName(it) }.orEmpty(), { pickMethod = true }, Modifier.weight(1f), enabled = !linked, icon = NIcons.Down)
            }
            if (f.photos.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                f.photos.forEach { path -> Photo(path, { viewing = path }, { vm.removePhoto(path) }) }
            }
            DashedArea(stringResource(if (f.photos.isEmpty()) R.string.add_receipt_photo else R.string.add_another_photo)) { photoSource = true }
            if (cameraDenied) Notice(stringResource(R.string.camera_denied), icon = NIcons.Camera, warning = true)
            vm.linkedDocument?.let { doc -> LinkButton(stringResource(R.string.view_invoice), { onOpenDocument(doc) }) }
        }
    }
    if (newCategory && f != null) CategorySheet(f.type, null, vm.categoryError, { vm.categoryError = null }, { newCategory = false }, { n, c, i -> vm.createCategory(n, c, i) { newCategory = false } }, null)
    if (pickMethod && f != null) PickSheet(stringResource(R.string.payment_method), methods.orEmpty().map { it.id to res.methodName(it) }, f.methodId, { m -> vm.edit { it.copy(methodId = m) } }, { pickMethod = false })
    if (photoSource) Sheet({ photoSource = false }, stringResource(R.string.receipt_photo)) {
        Column {
            MenuRow(NIcons.Camera, stringResource(R.string.take_photo), { photoSource = false; cameraDenied = false; permission.launch(Manifest.permission.CAMERA) })
            MenuRow(NIcons.Image, stringResource(R.string.from_gallery), { photoSource = false; gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
        }
    }
    if (deleting) ConfirmDialog(stringResource(R.string.delete_movement), stringResource(R.string.delete_movement_body), stringResource(R.string.delete), { deleting = false; vm.delete(onBack) }, { deleting = false }, danger = true)
    viewing?.let { path ->
        Dialog({ viewing = null }) {
            rememberLogo(path)?.let { b -> Image(b.asImageBitmap(), stringResource(R.string.receipt_photo), Modifier.fillMaxWidth().aspectRatio(b.width.toFloat() / b.height).clip(RoundedCornerShape(12.dp)).clickable { viewing = null }) }
        }
    }
}

@Composable
private fun Photo(path: String, onOpen: () -> Unit, onRemove: () -> Unit) {
    val image = rememberLogo(path)
    Box(Modifier.size(104.dp)) {
        Box(Modifier.size(96.dp).align(Alignment.BottomStart).clip(RoundedCornerShape(12.dp)).background(N.colors.surface).clickable(onClickLabel = stringResource(R.string.view), onClick = onOpen)) {
            if (image != null) Image(image.asImageBitmap(), stringResource(R.string.receipt_photo), Modifier.size(96.dp), contentScale = ContentScale.Crop)
        }
        Surface(shape = CircleShape, color = N.colors.background, modifier = Modifier.align(Alignment.TopEnd).size(40.dp), shadowElevation = 1.dp) {
            IconBtn(NIcons.Close, stringResource(R.string.remove_photo), onRemove)
        }
    }
}

@Composable
private fun Modifier.dashed(radius: Int): Modifier {
    val color = N.colors.action
    return drawBehind {
        drawRoundRect(color, cornerRadius = CornerRadius(radius.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
    }
}

@Composable
private fun DashedChip(text: String, onClick: () -> Unit) {
    Box(Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).dashed(24).heightIn(min = 48.dp).padding(horizontal = 15.dp), Alignment.Center) {
        Text(text, fontWeight = FontWeight.Bold, color = N.colors.action)
    }
}

@Composable
private fun DashedArea(text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).dashed(12).heightIn(min = 64.dp).padding(12.dp),
        Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Icon(NIcons.Camera, null, Modifier.size(22.dp), tint = N.colors.action)
        Text(text, fontWeight = FontWeight.Bold, color = N.colors.action)
    }
}
