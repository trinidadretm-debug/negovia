package com.negovia.app.ui.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.negovia.app.R
import com.negovia.app.data.BusinessRepository
import com.negovia.app.data.SettingsRepository
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.LinkButton
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NField
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.settings.LanguagePicker
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val business: BusinessRepository, private val settings: SettingsRepository, messages: Messages,
) : BaseViewModel(messages) {
    fun finish(name: String, then: () -> Unit) = launch {
        business.save(business.get().copy(tradeName = name.trim()))
        settings.update { it.copy(onboarded = true) }
        then()
    }
}

@Composable
fun OnboardingScreen(onDone: (completeProfile: Boolean) -> Unit, vm: OnboardingViewModel = hiltViewModel()) {
    var name by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }
    fun go(complete: Boolean) { tried = true; if (name.isNotBlank()) vm.finish(name) { onDone(complete) } }
    NScreen(title = "", footer = {
        FormColumn(4.dp) {
            PrimaryButton(stringResource(R.string.onb_complete), { go(true) })
            LinkButton(stringResource(R.string.onb_later), { go(false) }, Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally))
        }
    }) {
        FormColumn(16.dp) {
            Image(painterResource(R.drawable.ic_logo), null, Modifier.size(64.dp))
            Text(stringResource(R.string.onb_title), style = MaterialTheme.typography.headlineLarge)
            Text(stringResource(R.string.onb_body), color = N.colors.textSoft)
            NField(
                stringResource(R.string.co_trade_name), name, { name = it }, placeholder = stringResource(R.string.onb_example), max = 80,
                caps = KeyboardCapitalization.Words, error = if (tried && name.isBlank()) stringResource(R.string.err_name_empty) else null,
            )
            Spacer(Modifier.height(4.dp))
            LanguagePicker(Modifier.padding(top = 4.dp))
        }
    }
}
