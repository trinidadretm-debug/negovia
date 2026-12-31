package com.negovia.app.ui.lock

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.negovia.app.R
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.plainClick
import com.negovia.app.ui.theme.N

private const val AUTH = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

object AppLock {
    fun available(context: Context) = BiometricManager.from(context).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS

    fun prompt(activity: FragmentActivity, onSuccess: () -> Unit) {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.lock_title)).setSubtitle(activity.getString(R.string.lock_subtitle))
            .setAllowedAuthenticators(AUTH).build()
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(info)
    }
}

@Composable
fun LockScreen(onUnlock: () -> Unit) {
    val activity = LocalActivity.current as? FragmentActivity
    fun ask() {
        if (activity == null) return
        // Si el usuario quitó el bloqueo del teléfono ya no hay con qué autenticar: no se le deja fuera de sus datos.
        if (AppLock.available(activity)) AppLock.prompt(activity, onUnlock) else onUnlock()
    }
    BackHandler { activity?.moveTaskToBack(true) }
    LaunchedEffect(Unit) { ask() }
    Column(
        Modifier.fillMaxSize().background(N.colors.band).plainClick {}.padding(40.dp),
        Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.ic_logo), null, Modifier.size(72.dp))
        Text(stringResource(R.string.lock_title), style = MaterialTheme.typography.headlineMedium, color = N.colors.onBand, textAlign = TextAlign.Center)
        PrimaryButton(stringResource(R.string.lock_unlock), { ask() }, icon = NIcons.Lock)
    }
}
