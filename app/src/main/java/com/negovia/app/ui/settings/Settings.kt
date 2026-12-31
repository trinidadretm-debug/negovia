package com.negovia.app.ui.settings

import androidx.compose.ui.platform.LocalConfiguration
import com.negovia.app.data.TabletMode
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.BuildConfig
import com.negovia.app.NegoviaApp
import com.negovia.app.R
import com.negovia.app.data.AppSettings
import com.negovia.app.data.BusinessRepository
import com.negovia.app.data.CategoryRepository
import com.negovia.app.data.MethodRepository
import com.negovia.app.data.ProductRepository
import com.negovia.app.data.SettingsRepository
import com.negovia.app.data.ThemeMode
import com.negovia.app.data.db.BusinessEntity
import com.negovia.app.domain.Currency
import com.negovia.app.domain.FiscalMode
import com.negovia.app.ui.Route
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.PickSheet
import com.negovia.app.ui.common.SectionTitle
import com.negovia.app.ui.common.SettingRow
import com.negovia.app.ui.common.SwitchRow
import com.negovia.app.ui.common.dates
import com.negovia.app.ui.lock.AppLock
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

data class SettingsUi(val settings: AppSettings, val business: BusinessEntity, val accounts: Int, val products: Int, val categories: Int, val methods: Int)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repo: SettingsRepository, business: BusinessRepository, products: ProductRepository,
    categories: CategoryRepository, methods: MethodRepository, messages: Messages,
) : BaseViewModel(messages) {
    private val counts = combine(business.observeAccounts(), products.observe(), categories.observe(), methods.observe()) { a, p, c, m ->
        listOf(a.size, p.size, c.count { !it.category.archived }, m.size)
    }
    val ui = combine(repo.settings, business.observe(), counts) { s, b, n -> SettingsUi(s, b, n[0], n[1], n[2], n[3]) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun update(change: (AppSettings) -> AppSettings) = launch { repo.update(change) }
    fun setTheme(mode: ThemeMode) = launch { repo.update { it.copy(theme = mode) }; NegoviaApp.applyTheme(mode) }
    fun say(text: Int) = messages.show(text)
}

@Composable
fun BusinessMark(name: String, logoPath: String?, modifier: Modifier = Modifier) {
    val logo = rememberLogo(logoPath)
    Box(modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(if (logo == null) 0.dp else 5.dp), Alignment.Center) {
        if (logo != null) Image(logo.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else Text(initials(name), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0B69B7))
    }
}

fun initials(name: String): String {
    val words = name.split(' ').filter { w -> w.firstOrNull()?.isLetterOrDigit() == true }
    val main = words.filter { it.length > 2 }.ifEmpty { words }
    return main.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
}

@Composable
fun SettingsScreen(onBack: () -> Unit, go: (Route) -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var sheet by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    NScreen(stringResource(R.string.settings), onBack) {
        val u = ui
        if (u == null) { LoadingState(); return@NScreen }
        val s = u.settings
        FormColumn(18.dp) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(N.colors.band).clickable(role = Role.Button) { go(Route.Company) }.padding(16.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                BusinessMark(u.business.tradeName, u.business.logoPath)
                Column(Modifier.weight(1f)) {
                    Text(u.business.tradeName, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = N.colors.onBand, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.set_edit_company), style = MaterialTheme.typography.bodySmall, color = N.colors.onBand)
                }
                Icon(NIcons.Next, null, Modifier.size(18.dp), tint = N.colors.onBand)
            }
            Column {
                SectionTitle(stringResource(R.string.documents))
                val mode = stringResource(if (s.fiscalMode == FiscalMode.NCF) R.string.mode_ncf else R.string.mode_none)
                SettingRow(stringResource(R.string.set_billing), mode) { go(Route.Billing) }
                SettingRow(stringResource(R.string.set_accounts), pluralStringResource(R.plurals.n_accounts, u.accounts, u.accounts)) { go(Route.Accounts) }
                SettingRow(stringResource(R.string.set_messages)) { go(Route.MessagesSettings) }
                SettingRow(stringResource(R.string.set_printer), s.printer?.name ?: stringResource(R.string.not_configured)) { go(Route.Printer) }
            }
            Column {
                SectionTitle(stringResource(R.string.set_lists))
                SettingRow(stringResource(R.string.products), u.products.toString()) { go(Route.Products) }
                SettingRow(stringResource(R.string.set_categories), u.categories.toString()) { go(Route.Categories()) }
                SettingRow(stringResource(R.string.set_methods), u.methods.toString()) { go(Route.Methods) }
            }
            LanguagePicker()
            Column {
                SectionTitle(stringResource(R.string.set_app))
                SettingRow(stringResource(R.string.currency), currencyName(s.currency)) { sheet = "currency" }
                SettingRow(stringResource(R.string.theme), themeName(s.theme)) { sheet = "theme" }
                if (LocalConfiguration.current.smallestScreenWidthDp >= 600) SettingRow(stringResource(R.string.tablet_view), tabletName(s.tablet)) { sheet = "tablet" }
                SwitchRow(stringResource(R.string.set_lock), s.lock, { on ->
                    if (!AppLock.available(context)) vm.say(R.string.lock_unavailable)
                    else if (activity != null) AppLock.prompt(activity) { vm.update { it.copy(lock = on) } }
                }, detail = stringResource(R.string.set_lock_detail))
                val last = s.lastBackupAt?.let { dates().short(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()) }
                SettingRow(stringResource(R.string.backup), last?.let { stringResource(R.string.set_backup_last, it) } ?: stringResource(R.string.set_backup_never)) { go(Route.Backup) }
                SettingRow(stringResource(R.string.updates), BuildConfig.VERSION_NAME) { go(Route.Updates) }
            }
            Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
        }
    }
    val s = ui?.settings ?: return
    if (sheet == "currency") PickSheet(stringResource(R.string.currency), Currency.entries.map { it to currencyName(it) }, s.currency, { c -> vm.update { it.copy(currency = c) } }, { sheet = "" })
    if (sheet == "tablet") PickSheet(stringResource(R.string.tablet_view), TabletMode.entries.map { it to tabletName(it) }, s.tablet, { t -> vm.update { it.copy(tablet = t) } }, { sheet = "" })
    if (sheet == "theme") PickSheet(stringResource(R.string.theme), ThemeMode.entries.map { it to themeName(it) }, s.theme, { vm.setTheme(it) }, { sheet = "" })
}

@Composable fun currencyName(c: Currency) = stringResource(if (c == Currency.DOP) R.string.currency_dop else R.string.currency_usd)
@Composable private fun tabletName(t: TabletMode) = stringResource(when (t) { TabletMode.AUTO -> R.string.tablet_auto; TabletMode.COMPACT -> R.string.tablet_compact; TabletMode.WIDE -> R.string.tablet_wide })
@Composable private fun themeName(t: ThemeMode) = stringResource(when (t) { ThemeMode.SYSTEM -> R.string.theme_system; ThemeMode.LIGHT -> R.string.theme_light; ThemeMode.DARK -> R.string.theme_dark })
