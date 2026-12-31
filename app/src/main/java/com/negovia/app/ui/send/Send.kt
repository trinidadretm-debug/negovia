package com.negovia.app.ui.send

import androidx.compose.ui.platform.LocalResources
import com.negovia.app.i18n.clientName
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.data.ClientData
import com.negovia.app.data.DocumentRepository
import com.negovia.app.data.FileStore
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.db.DocumentEntity
import com.negovia.app.domain.DocKind
import com.negovia.app.domain.MessageTemplate
import com.negovia.app.domain.Money
import com.negovia.app.domain.Numbering
import com.negovia.app.i18n.Dates
import com.negovia.app.i18n.EN
import com.negovia.app.i18n.ES
import com.negovia.app.i18n.localized
import com.negovia.app.pdf.DocumentPdf
import com.negovia.app.pdf.PdfPages
import com.negovia.app.pdf.kindTitle
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.ConfirmDialog
import com.negovia.app.ui.common.IconBtn
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.MenuRow
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NField
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.PickSheet
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.Segmented
import com.negovia.app.ui.common.Sheet
import com.negovia.app.ui.documents.kindName
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class SendViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context, private val state: SavedStateHandle, private val repo: DocumentRepository, private val pdf: DocumentPdf,
    private val settings: SettingsRepository, private val files: FileStore, messages: Messages,
) : BaseViewModel(messages) {
    private val id = state.get<Long>("id") ?: 0L
    val row = repo.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    var doc by mutableStateOf<DocumentEntity?>(null)
        private set
    var client by mutableStateOf(ClientData())
        private set
    var business = ""
        private set
    var file by mutableStateOf<File?>(null)
        private set
    var language by mutableStateOf(state.get<String>("lang") ?: ES)
        private set
    var channel by mutableStateOf(Channel.valueOf(state.get<String>("channel") ?: Channel.WHATSAPP.name))
        private set
    var message by mutableStateOf(state.get<String>("message") ?: "")
        private set
    var email by mutableStateOf(state.get<String>("email") ?: "")
        private set
    private var edited = state.get<Boolean>("edited") ?: false
    private var job: Job? = null

    init {
        launch {
            val d = repo.get(id) ?: return@launch
            val snapshot = repo.snapshot(d)
            doc = d; client = snapshot.client; business = snapshot.business.tradeName
            if (state.get<String>("lang") == null) language = d.originalLanguage
            if (state.get<String>("email") == null) email = client.email
            if (!edited) fillMessage()
            build()
        }
    }

    private fun build() { job?.cancel(); file = null; job = launch { file = pdf.create(id, language) } }

    private suspend fun fillMessage() {
        val d = doc ?: return
        val dates = Dates(language)
        message = MessageTemplate.fill(
            context.messageTemplate(settings.get(), MessageKind.of(d.kind), channel, language),
            if (client.autoName) "" else client.name, d.number?.let(Numbering::format).orEmpty(), Money.format(d.totalCents, d.currency), d.dueDate?.let(dates::long).orEmpty(),
        )
    }

    fun selectLanguage(l: String) { if (l == language) return; language = l; state["lang"] = l; launch { if (!edited) fillMessage() }; build() }
    fun selectChannel(c: Channel) { channel = c; state["channel"] = c.name; launch { if (!edited) fillMessage() } }
    fun write(text: String) { message = text; edited = true; state["message"] = text; state["edited"] = true }
    fun changeEmail(text: String) { email = text; state["email"] = text }

    fun subject(): String = context.localized(language).resources.let { it.getString(R.string.mail_subject, it.kindTitle(doc!!.kind), doc!!.number?.let(Numbering::format).orEmpty(), business) }
    fun uri(): Uri? = file?.let(files::uriFor)
    fun markSent() = launch { repo.markSent(id); messages.show(R.string.marked_sent) }
    fun noWhatsApp() = messages.show(R.string.no_whatsapp)
    fun noMail() = messages.show(R.string.no_mail)
    fun copied() = messages.show(R.string.message_copied)

    fun saveTo(target: Uri?) {
        val source = file ?: return
        target ?: return
        launch {
            withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(target, "wt")!!.use { out -> source.inputStream().use { it.copyTo(out) } } }
            messages.show(R.string.pdf_saved)
        }
    }
}

@Composable
fun SendScreen(onBack: () -> Unit, vm: SendViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val row by vm.row.collectAsStateWithLifecycle()
    var full by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    var menu by rememberSaveable { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    // Android no informa si el mensaje salió; al volver se pregunta.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { asking = true }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf"), vm::saveTo)
    val d = vm.doc
    val file = vm.file
    if (full && file != null) { PdfViewer(file, d?.let { kindName(it.kind) + " " + it.number?.let(Numbering::format).orEmpty() }.orEmpty()) { full = false }; return }

    fun sheet() = Sharing.chooser(context, vm.uri()!!, "application/pdf", vm.message)
    fun whatsApp(name: String) {
        Sharing.copy(context, vm.message)
        vm.copied()
        Sharing.open(Sharing.whatsApp(context, vm.uri()!!, vm.message, name), ::sheet) { launcher.launch(it) }
    }
    fun send() {
        if (vm.channel == Channel.EMAIL) {
            if (!Sharing.open(Sharing.email(context, vm.uri()!!, vm.email.trim(), vm.subject(), vm.message), ::sheet) { launcher.launch(it) }) vm.noMail()
            return
        }
        val apps = Sharing.whatsApps(context)
        when (apps.size) {
            0 -> { Sharing.copy(context, vm.message); vm.noWhatsApp(); launcher.launch(sheet()) }
            1 -> whatsApp(apps.first().first)
            else -> choosing = true
        }
    }

    val number = d?.number?.let(Numbering::format).orEmpty()
    NScreen(
        if (d == null) "" else "${kindName(d.kind)} $number", onBack, background = N.colors.band, onBackground = N.colors.onBand, footerBackground = N.colors.background,
        actions = { if (d != null) IconBtn(NIcons.More, stringResource(R.string.options), { menu = true }, tint = N.colors.onBand) },
        footer = {
            Box(Modifier.background(N.colors.background).padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 16.dp)) {
                PrimaryButton(stringResource(if (vm.channel == Channel.WHATSAPP) R.string.open_whatsapp else R.string.open_mail), ::send, enabled = file != null)
            }
        },
    ) {
        if (d == null) { LoadingState(); return@NScreen }
        Box(Modifier.fillMaxWidth().padding(bottom = 20.dp), Alignment.Center) {
            Surface({ if (file != null) full = true }, Modifier.width(232.dp).aspectRatio(612f / 792f), shape = RoundedCornerShape(6.dp), color = Color.White, border = androidx.compose.foundation.BorderStroke(2.dp, Color.White)) {
                val image = file?.let { rememberPage(it, 0, 900) }
                if (image != null) Image(image, stringResource(R.string.preview_open), Modifier.fillMaxSize())
                else Box(contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), color = Color(0xFF0B69B7)) }
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(N.colors.background).padding(20.dp), Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.send_to, LocalResources.current.clientName(vm.client)), style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChannelButton(stringResource(R.string.whatsapp), NIcons.Chat, vm.channel == Channel.WHATSAPP, Modifier.weight(1f)) { vm.selectChannel(Channel.WHATSAPP) }
                ChannelButton(stringResource(R.string.mail), NIcons.Mail, vm.channel == Channel.EMAIL, Modifier.weight(1f)) { vm.selectChannel(Channel.EMAIL) }
            }
            if (vm.channel == Channel.EMAIL) NField(stringResource(R.string.to), vm.email, vm::changeEmail, keyboard = KeyboardType.Email, placeholder = stringResource(R.string.mail_hint))
            else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.to), Modifier.weight(1f), color = N.colors.textSoft)
                Text(vm.client.phone.ifBlank { stringResource(R.string.pick_in_whatsapp) }, fontWeight = FontWeight.Bold)
            }
            NField(stringResource(R.string.message), vm.message, vm::write, singleLine = false, minLines = 3, max = 2000, caps = KeyboardCapitalization.Sentences)
            Column {
                Text(stringResource(R.string.pdf_language), Modifier.padding(bottom = 5.dp), style = MaterialTheme.typography.titleSmall)
                Segmented(listOf(ES to stringResource(R.string.lang_es), EN to stringResource(R.string.lang_en)), vm.language, vm::selectLanguage, soft = true)
                if (vm.language != d.originalLanguage) Text(stringResource(R.string.copy_note), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
            }
            if (file != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(N.colors.surface).clickable(role = Role.Button) { full = true }.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(NIcons.File, null, Modifier.size(18.dp), tint = N.colors.action)
                Text(file.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (menu) Sheet({ menu = false }, stringResource(R.string.options)) {
        Column {
            MenuRow(NIcons.Share, stringResource(R.string.other_apps), { menu = false; if (file != null) launcher.launch(sheet()) })
            MenuRow(NIcons.Save, stringResource(R.string.save_phone), { menu = false; if (file != null) saver.launch(file.name) })
            MenuRow(NIcons.Print, stringResource(R.string.print), { menu = false; if (file != null) Sharing.print(context, file) })
            if (row?.doc?.sentAt == null) MenuRow(NIcons.Check, stringResource(R.string.mark_sent), { menu = false; vm.markSent() })
        }
    }
    if (choosing) PickSheet(stringResource(R.string.which_whatsapp), Sharing.whatsApps(context), null, ::whatsApp, { choosing = false })
    if (asking) ConfirmDialog(stringResource(R.string.sent_title), stringResource(R.string.sent_body), stringResource(R.string.sent_yes), { asking = false; vm.markSent() }, { asking = false }, dismiss = stringResource(R.string.sent_no))
}

@Composable
private fun ChannelButton(text: String, icon: ImageVector, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.clip(shape).background(if (on) N.colors.band else N.colors.card).selectable(on, role = Role.RadioButton, onClick = onClick)
            .border(2.dp, if (on) N.colors.action else N.colors.fieldLine, shape).heightIn(min = 60.dp).padding(horizontal = 8.dp),
        Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (on) N.colors.onBand else N.colors.text)
        Text(text, fontWeight = FontWeight.Bold, color = if (on) N.colors.onBand else N.colors.text)
    }
}

@Composable
fun rememberPage(file: File, index: Int, width: Int): ImageBitmap? = produceState<ImageBitmap?>(null, file, index, width) {
    value = runCatching { PdfPages.page(file, index, width).asImageBitmap() }.getOrNull()
}.value

/** Visor a pantalla completa con todas las páginas y ampliación. */
@Composable
fun PdfViewer(file: File, title: String, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var zoom by rememberSaveable { mutableStateOf(false) }
    val pages by produceState(0, file) { value = PdfPages.count(file) }
    NScreen(title, onClose, scroll = false, background = N.colors.surface, actions = {
        IconBtn(if (zoom) NIcons.Minus else NIcons.Plus, stringResource(if (zoom) R.string.zoom_out else R.string.zoom_in), { zoom = !zoom }, tint = N.colors.action)
    }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width: Dp = (maxWidth - 24.dp) * (if (zoom) 2.2f else 1f)
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                LazyColumn(Modifier.width(width + 24.dp), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items((0 until pages).toList()) { i ->
                        Box(Modifier.width(width).aspectRatio(612f / 792f).background(Color.White), Alignment.Center) {
                            val image = rememberPage(file, i, if (zoom) 2200 else 1240)
                            if (image != null) Image(image, stringResource(R.string.pdf_page, i + 1, pages), Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}
