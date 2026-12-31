package com.negovia.app.ui

import com.negovia.app.ui.common.windowWidth
import com.negovia.app.ui.common.MEDIUM
import com.negovia.app.ui.common.WIDE
import com.negovia.app.ui.common.LocalCompact
import com.negovia.app.data.TabletMode
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Image
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.negovia.app.R
import com.negovia.app.data.AppSettings
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.home.HomeScreen
import com.negovia.app.ui.home.MovementsScreen
import com.negovia.app.ui.onboarding.OnboardingScreen
import com.negovia.app.ui.register.RegisterScreen
import com.negovia.app.ui.documents.SignScreen
import com.negovia.app.ui.payments.PaymentScreen
import com.negovia.app.ui.payments.ReceiptScreen
import com.negovia.app.ui.payments.ScannerScreen
import com.negovia.app.ui.reports.ReportsScreen
import com.negovia.app.ui.settings.BackupScreen
import com.negovia.app.ui.settings.PrinterScreen
import com.negovia.app.ui.settings.UpdatesScreen
import com.negovia.app.ui.send.SendScreen
import com.negovia.app.ui.settings.AccountsScreen
import com.negovia.app.ui.settings.BillingScreen
import com.negovia.app.ui.settings.MessagesScreen
import com.negovia.app.ui.settings.CategoriesScreen
import com.negovia.app.ui.settings.MethodsScreen
import com.negovia.app.ui.settings.ProductsScreen
import com.negovia.app.ui.clients.ClientDetailScreen
import com.negovia.app.ui.clients.ClientEditScreen
import com.negovia.app.ui.clients.ClientsScreen
import com.negovia.app.ui.documents.DocumentScreen
import com.negovia.app.ui.documents.DocumentsScreen
import com.negovia.app.ui.documents.EditorScreen
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import com.negovia.app.ui.settings.CompanyScreen
import com.negovia.app.ui.settings.SettingsScreen
import com.negovia.app.ui.theme.N

private data class Tab(val route: Route, val label: Int, val icon: ImageVector)
private val tabs = listOf(
    Tab(Route.Home, R.string.tab_home, NIcons.Home), Tab(Route.Register(), R.string.tab_register, NIcons.Add),
    Tab(Route.Documents(), R.string.documents, NIcons.Docs), Tab(Route.Clients, R.string.clients, NIcons.Person),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NegoviaRoot(settings: AppSettings, messages: Messages, openUpdates: Boolean = false, onOpened: () -> Unit = {}) {
    val nav = rememberNavController()
    val snack = remember { SnackbarHostState() }
    val resources by rememberUpdatedState(LocalResources.current)
    val start: Route = remember { if (settings.onboarded) Route.Home else Route.Onboarding }
    LaunchedEffect(Unit) {
        messages.flow.collect { m ->
            snack.currentSnackbarData?.dismiss()
            val result = snack.showSnackbar(
                resources.getString(m.text, *m.args.toTypedArray()), m.action?.let(resources::getString),
                duration = if (m.action != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) m.onAction?.invoke()
        }
    }
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val onTab = destination?.let { d -> d.hasRoute<Route.Home>() || d.hasRoute<Route.Documents>() || d.hasRoute<Route.Clients>() } == true && !WindowInsets.isImeVisible
    val wide = windowWidth() >= MEDIUM
    val compact = wide && when (settings.tablet) { TabletMode.AUTO -> windowWidth() < WIDE; TabletMode.COMPACT -> true; TabletMode.WIDE -> false }
    // En tablet el menú lateral acompaña también a las pantallas de consulta; nunca a un formulario a medio llenar.
    val rail = wide && destination?.let { d ->
        d.hasRoute<Route.Home>() || d.hasRoute<Route.Documents>() || d.hasRoute<Route.Clients>() || d.hasRoute<Route.Document>() ||
            d.hasRoute<Route.ClientDetail>() || d.hasRoute<Route.Movements>() || d.hasRoute<Route.Reports>() || d.hasRoute<Route.Settings>()
    } == true
    val isSelected: (Tab) -> Boolean = { t ->
        when (t.route) {
            is Route.Home -> destination?.hasRoute<Route.Home>() == true
            is Route.Documents -> destination?.let { it.hasRoute<Route.Documents>() || it.hasRoute<Route.Document>() } == true
            is Route.Clients -> destination?.let { it.hasRoute<Route.Clients>() || it.hasRoute<Route.ClientDetail>() } == true
            else -> false
        }
    }
    val select: (Tab) -> Unit = { t ->
        nav.navigate(t.route) {
            popUpTo<Route.Home> { inclusive = t.route is Route.Home }
            launchSingleTop = true
        }
    }
    val bar = onTab && !wide
    CompositionLocalProvider(LocalCompact provides compact) { Row(Modifier.fillMaxSize().background(N.colors.background)) {
    if (rail) SideBar(compact, isSelected, select)
    Column(Modifier.weight(1f).fillMaxHeight().then(if (rail) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier)) {
        Box(Modifier.weight(1f).then(if (bar) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier)) {
            NavHost(
                nav, startDestination = start, enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None }, popExitTransition = { ExitTransition.None },
            ) { screens(nav) }
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).then(if (bar) Modifier else Modifier.navigationBarsPadding().imePadding().padding(bottom = if (onTab) 0.dp else 72.dp)).widthIn(max = 600.dp))
        }
        if (bar) BottomBar(isSelected, select)
    }
    } }
    // Después del NavHost: necesita su grafo para navegar.
    LaunchedEffect(openUpdates) {
        if (openUpdates && settings.onboarded) { nav.navigate(Route.Updates) { launchSingleTop = true }; onOpened() }
    }
}

@Composable
private fun SideBar(compact: Boolean, isSelected: (Tab) -> Boolean, onSelect: (Tab) -> Unit) {
    Row(Modifier.fillMaxHeight()) {
        Column(
            Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)).width(if (compact) 68.dp else 96.dp).padding(vertical = 16.dp).selectableGroup(),
            Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
        ) {
            Image(painterResource(R.drawable.ic_logo), null, Modifier.padding(bottom = 12.dp).size(44.dp))
            tabs.forEach { t ->
                val on = isSelected(t)
                val color = if (on) N.colors.onBand else N.colors.textSoft
                Column(
                    Modifier.width(if (compact) 56.dp else 88.dp).clip(RoundedCornerShape(14.dp)).background(if (on) N.colors.band else Color.Transparent).selectable(on, role = Role.Tab) { onSelect(t) }.heightIn(min = if (compact) 52.dp else 64.dp).padding(4.dp),
                    Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    Icon(t.icon, if (compact) stringResource(t.label) else null, Modifier.size(24.dp), tint = color)
                    if (!compact) Text(stringResource(t.label), style = MaterialTheme.typography.labelMedium, fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold, color = color, maxLines = 1, softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize, stepSize = 0.5.sp))
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(N.colors.line))
    }
}

@Composable
private fun BottomBar(isSelected: (Tab) -> Boolean, onSelect: (Tab) -> Unit) {
    Column(Modifier.background(N.colors.background).navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().heightIn(min = 1.dp, max = 1.dp).background(N.colors.line))
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            tabs.forEach { t ->
                val on = isSelected(t)
                val color = if (on) N.colors.action else N.colors.textSoft
                Column(
                    Modifier.weight(1f).selectable(on, role = Role.Tab) { onSelect(t) }.heightIn(min = 60.dp).padding(vertical = 6.dp),
                    Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    Icon(t.icon, null, Modifier.size(22.dp), tint = color)
                    Text(stringResource(t.label), style = MaterialTheme.typography.labelMedium, fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold, color = color, maxLines = 1, softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize, stepSize = 0.5.sp))
                }
            }
        }
    }
}

private fun androidx.navigation.NavGraphBuilder.screens(nav: NavHostController) {
    val back: () -> Unit = { if (nav.previousBackStackEntry != null) nav.popBackStack() }
    // Un segundo toque durante la transición se ignora. Sin launchSingleTop: de una cotización se pasa a su factura, que es el mismo destino.
    val go: (Route) -> Unit = { if (nav.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) nav.navigate(it) }
    composable<Route.Onboarding> {
        OnboardingScreen({ complete ->
            nav.navigate(Route.Home) { popUpTo<Route.Onboarding> { inclusive = true } }
            if (complete) nav.navigate(Route.Company)
        })
    }
    composable<Route.Home> { HomeScreen(go) }
    composable<Route.Register> { RegisterScreen(back, { go(Route.Document(it)) }) }
    composable<Route.Movements> { MovementsScreen(back, go) }
    composable<Route.Settings> { SettingsScreen(back, go) }
    composable<Route.Company> { CompanyScreen(back) }
    composable<Route.Categories> { CategoriesScreen(it.toRoute<Route.Categories>().income, back) }
    composable<Route.Clients> { ClientsScreen(go) }
    composable<Route.ClientEdit> {
        ClientEditScreen(back, { id, isNew -> nav.popBackStack(); if (isNew) go(Route.ClientDetail(id)) }, { nav.popBackStack(Route.Clients, false) })
    }
    composable<Route.ClientDetail> { ClientDetailScreen(back, go) }
    composable<Route.Products> { ProductsScreen(back) }
    composable<Route.Methods> { MethodsScreen(back) }
    composable<Route.Accounts> { AccountsScreen(back) }
    composable<Route.Documents> { DocumentsScreen(go) }
    composable<Route.Document> { DocumentScreen(back, go) }
    composable<Route.Editor> {
        EditorScreen(back, { id, wasRevision ->
            nav.popBackStack()
            if (!wasRevision || nav.currentDestination?.hasRoute<Route.Document>() != true) nav.navigate(Route.Document(id))
            if (!wasRevision) nav.navigate(Route.Send(id))
        })
    }
    composable<Route.Send> { SendScreen(back) }
    composable<Route.Sign> { SignScreen(back) }
    composable<Route.Billing> { BillingScreen(back) }
    composable<Route.MessagesSettings> { MessagesScreen(back) }
    composable<Route.Payment> {
        PaymentScreen(back, { id -> nav.popBackStack(); nav.navigate(Route.Receipt(id)) })
    }
    composable<Route.Receipt> { ReceiptScreen(back, go) }
    composable<Route.Scanner> {
        ScannerScreen(back, { receipt, invoice -> nav.popBackStack(); nav.navigate(Route.Document(invoice)); nav.navigate(Route.Receipt(receipt)) })
    }
    composable<Route.Printer> { PrinterScreen(back) }
    composable<Route.Reports> { ReportsScreen(back) }
    composable<Route.Backup> { BackupScreen(back) }
    composable<Route.Updates> { UpdatesScreen(back) }
}
