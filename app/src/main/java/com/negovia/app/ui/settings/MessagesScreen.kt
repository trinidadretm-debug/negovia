package com.negovia.app.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.data.SettingsRepository
import com.negovia.app.i18n.EN
import com.negovia.app.i18n.ES
import com.negovia.app.i18n.localized
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.LinkButton
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NField
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.Notice
import com.negovia.app.ui.common.Segmented
import com.negovia.app.ui.common.PickField
import com.negovia.app.ui.common.PickSheet
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.send.Channel
import com.negovia.app.ui.send.MessageKind
import com.negovia.app.ui.send.messageKey
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class MessagesViewModel @Inject constructor(private val repo: SettingsRepository, messages: Messages) : BaseViewModel(messages) {
    val settings = repo.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    /** Lo que se está escribiendo; el guardado va detrás sin mover el cursor. */
    var draft by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    fun write(key: String, text: String) { draft = draft + (key to text); launch { repo.update { it.copy(messages = it.messages + (key to text)) } } }
    fun reset(key: String) { draft = draft - key; launch { repo.update { it.copy(messages = it.messages - key) } } }
}

@Composable
private fun kindLabel(k: MessageKind) = stringResource(when (k) {
    MessageKind.INVOICE -> R.string.invoice; MessageKind.QUOTE -> R.string.quote; MessageKind.CREDIT_NOTE -> R.string.credit_note; MessageKind.RECEIPT -> R.string.receipt
})

@Composable
fun MessagesScreen(onBack: () -> Unit, vm: MessagesViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var kind by rememberSaveable { mutableStateOf(MessageKind.INVOICE) }
    var language by rememberSaveable { mutableStateOf(ES) }
    var picking by rememberSaveable { mutableStateOf(false) }
    NScreen(stringResource(R.string.set_messages), onBack) {
        val s = settings
        if (s == null) { LoadingState(); return@NScreen }
        FormColumn {
            PickField(stringResource(R.string.document), kindLabel(kind), { picking = true }, icon = NIcons.Down)
            Column {
                Text(stringResource(R.string.message_language), Modifier.padding(bottom = 5.dp), style = MaterialTheme.typography.titleSmall)
                Segmented(listOf(ES to stringResource(R.string.lang_es), EN to stringResource(R.string.lang_en)), language, { language = it })
            }
            Notice(stringResource(R.string.message_help))
            Channel.entries.forEach { c ->
                val key = messageKey(kind, c, language)
                val default = context.localized(language).getString(if (c == Channel.WHATSAPP) kind.whatsapp else kind.email)
                Column {
                    NField(stringResource(if (c == Channel.WHATSAPP) R.string.whatsapp else R.string.mail), vm.draft[key] ?: s.messages[key] ?: default, { vm.write(key, it) }, singleLine = false, minLines = 4, max = 1500, caps = KeyboardCapitalization.Sentences)
                    if (key in s.messages) LinkButton(stringResource(R.string.message_reset), { vm.reset(key) })
                }
            }
            Text(stringResource(R.string.autosaved), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
        }
    }
    if (picking) PickSheet(stringResource(R.string.document), MessageKind.entries.map { it to kindLabel(it) }, kind, { kind = it }, { picking = false })
}
