package com.negovia.app.ui.home

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.negovia.app.BuildConfig
import com.negovia.app.R
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.Notice
import com.negovia.app.ui.settings.UpdatesViewModel
import com.negovia.app.update.Versions

/** Aviso dentro de la app: se ve aunque las notificaciones estén apagadas. */
@Composable
fun UpdateBanner(onOpen: () -> Unit, vm: UpdatesViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val u = settings?.update ?: return
    LaunchedEffect(u.asked) {
        // Android pide permiso para los avisos: se pregunta una sola vez.
        if (!u.asked && u.auto && Build.VERSION.SDK_INT >= 33) {
            vm.markAsked()
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val found = u.found?.takeIf { Versions.isNewer(it.version, BuildConfig.VERSION_NAME) } ?: return
    Notice(stringResource(R.string.update_available, found.version), icon = NIcons.Save, action = stringResource(R.string.update_see), onAction = onOpen)
}
