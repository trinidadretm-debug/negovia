package com.negovia.app.ui.common

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.LazyGridState
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.negovia.app.R
import com.negovia.app.i18n.Dates
import com.negovia.app.i18n.language
import com.negovia.app.ui.theme.N
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun dates(): Dates {
    val language = LocalResources.current.language
    return remember(language) { Dates(language) }
}

/** Desde aquí hay menú lateral; desde [WIDE], dos columnas en Inicio. */
val MEDIUM = 600.dp
val WIDE = 840.dp

@Composable
fun windowWidth(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }

/** Tablet compacta: menú de solo iconos, más columnas y dos paneles desde 720 dp. */
val LocalCompact = compositionLocalOf { false }

@Composable
fun twoPanes() = windowWidth() >= if (LocalCompact.current) 720.dp else WIDE

@Composable
fun listCells() = GridCells.Adaptive(if (LocalCompact.current) 290.dp else 360.dp)

/** Filtra fuera del hilo de la interfaz: escribir en el buscador no se traba con miles de filas. Null solo la primera vez. */
@Composable
fun <T> filtered(all: List<T>, vararg keys: Any?, match: (T) -> Boolean): List<T>? =
    produceState<List<T>?>(null, all, *keys) { value = withContext(Dispatchers.Default) { all.filter(match) } }.value

/** Al cambiar la búsqueda o un filtro, la lista nueva se ve desde arriba; si solo cambian los datos, no se mueve. */
@Composable
fun listState(shown: Any, vararg filters: Any?): LazyGridState {
    val state = rememberLazyGridState()
    val current = filters.joinToString("|")
    var seen by rememberSaveable { mutableStateOf(current) }
    LaunchedEffect(shown) { if (seen != current) { seen = current; state.scrollToItem(0) } }
    return state
}

/** Estructura común: título con botón atrás, contenido desplazable y pie fijo opcional. */
@Composable
fun NScreen(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    background: Color = N.colors.background,
    onBackground: Color = N.colors.text,
    scroll: Boolean = true,
    footerBackground: Color = background,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 56.dp).padding(start = if (onBack != null) 8.dp else 20.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) IconBtn(NIcons.Back, stringResource(R.string.a11y_back), onBack, tint = onBackground)
            Text(
                title, Modifier.weight(1f).padding(horizontal = 4.dp, vertical = 6.dp).semantics { heading() },
                style = if (onBack == null) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineSmall,
                color = onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            actions()
        }
        // En pantallas anchas el contenido no se estira: formularios de 720 dp y listas de 1,200 dp, centrados.
        val inner = Modifier.widthIn(max = if (scroll) 720.dp else 1200.dp).fillMaxWidth()
        Column(
            Modifier.weight(1f).fillMaxWidth().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .then(if (footer == null) Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { Column(if (scroll) inner else inner.weight(1f), content = content) }
        if (footer != null) {
            Column(inner.align(Alignment.CenterHorizontally), content = footer)
            // Prolonga el color del pie bajo la barra de navegación.
            Box(inner.align(Alignment.CenterHorizontally).background(footerBackground).windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)))
        }
    }
}

@Composable
fun FormColumn(gap: Dp = 14.dp, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 20.dp), Arrangement.spacedBy(gap), content = content)

@Composable
fun IconBtn(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = N.colors.text, enabled: Boolean = true) {
    IconButton(onClick, modifier.size(48.dp), enabled = enabled) {
        Icon(icon, label, Modifier.size(22.dp), tint = if (enabled) tint else tint.copy(alpha = 0.35f))
    }
}

@Composable
fun PrimaryButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false,
    icon: ImageVector? = null, container: Color = N.colors.action, content: Color = N.colors.onAction,
) {
    val active = enabled && !loading
    Surface(
        onClick, modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = active, shape = RoundedCornerShape(14.dp),
        color = if (active) container else container.copy(alpha = 0.45f), contentColor = content,
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.Center, Alignment.CenterVertically) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = content, strokeWidth = 2.dp)
            else {
                if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(9.dp)) }
                Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun SecondaryButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, color: Color = N.colors.action,
) {
    Surface(
        onClick, modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled, shape = RoundedCornerShape(14.dp),
        color = N.colors.card, contentColor = color, border = BorderStroke(2.dp, if (enabled) color else color.copy(alpha = 0.4f)),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.Center, Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(9.dp)) }
            Text(text, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = N.colors.action, icon: ImageVector? = null, enabled: Boolean = true) {
    Row(
        modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled, role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 4.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        val c = if (enabled) color else color.copy(alpha = 0.45f)
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = c)
        Text(text, style = MaterialTheme.typography.labelLarge, color = c)
    }
}

/** Botón redondeado de los encabezados: Crear, Agregar, mes. */
@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, container: Color = N.colors.band, content: Color = N.colors.onBand, border: Color? = null) {
    Surface(onClick, modifier.heightIn(min = 48.dp), shape = CircleShape, color = container, contentColor = content, border = border?.let { BorderStroke(1.dp, it) }) {
        Row(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, enabled: (T) -> Boolean = { true }, soft: Boolean = false) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(N.colors.surface).padding(4.dp).selectableGroup()) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                    .background(if (!on) Color.Transparent else if (soft) N.colors.band else N.colors.action)
                    .selectable(on, enabled = enabled(value), role = Role.RadioButton) { onSelect(value) }
                    .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 6.dp),
                Alignment.Center,
            ) {
                // Con letra grande el texto se reduce lo justo para no partir una palabra.
                Text(
                    label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                    maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize, stepSize = 0.5.sp),
                    color = (if (!on) N.colors.textSoft else if (soft) N.colors.onBand else N.colors.onAction).copy(alpha = if (enabled(value)) 1f else 0.6f),
                )
            }
        }
    }
}

@Composable
fun Chip(text: String, isSelected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, dot: Color? = null) {
    Surface(
        onClick, modifier.heightIn(min = 48.dp).semantics { this.selected = isSelected }, shape = CircleShape,
        color = if (isSelected) N.colors.action else N.colors.card, contentColor = if (isSelected) N.colors.onAction else N.colors.text,
        border = BorderStroke(1.dp, if (isSelected) N.colors.action else N.colors.fieldLine),
    ) {
        Row(Modifier.padding(horizontal = 15.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (dot != null) Box(Modifier.size(10.dp).clip(CircleShape).background(dot).border(1.dp, if (isSelected) N.colors.onAction else Color.Transparent, CircleShape))
            if (icon != null) Icon(icon, null, Modifier.size(18.dp))
            Text(text, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun NField(
    label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
    placeholder: String = "", error: String? = null, enabled: Boolean = true, singleLine: Boolean = true, minLines: Int = 1,
    keyboard: KeyboardType = KeyboardType.Text, caps: KeyboardCapitalization = KeyboardCapitalization.None,
    transformation: VisualTransformation = VisualTransformation.None, max: Int = 500, showLabel: Boolean = true,
    leading: ImageVector? = null, trailing: (@Composable () -> Unit)? = null, helper: String? = null,
) {
    Column(modifier) {
        if (showLabel) Text(label, Modifier.padding(bottom = 5.dp), style = MaterialTheme.typography.titleSmall)
        BasicTextField(
            value, { if (it.length <= max) onChange(it) },
            Modifier.fillMaxWidth().semantics {
                contentDescription = label
                if (error != null) error(error)
            },
            enabled = enabled, singleLine = singleLine, minLines = minLines,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = N.colors.text.copy(alpha = if (enabled) 1f else 0.6f)),
            cursorBrush = SolidColor(N.colors.action), visualTransformation = transformation,
            // El teclado sugiere en todos; solo corrige por su cuenta en frases, para no cambiar nombres propios ni códigos.
            keyboardOptions = KeyboardOptions(keyboardType = keyboard, capitalization = caps, autoCorrectEnabled = caps == KeyboardCapitalization.Sentences),
            decorationBox = { inner ->
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp)).background(if (enabled) N.colors.card else N.colors.surface)
                        .border(if (error != null) 1.5.dp else 1.dp, if (error != null) N.colors.expenseText else N.colors.fieldLine, RoundedCornerShape(10.dp))
                        .heightIn(min = 48.dp).padding(start = 12.dp, end = if (trailing == null) 12.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (leading != null) { Icon(leading, null, Modifier.size(20.dp), tint = N.colors.textSoft); Spacer(Modifier.width(8.dp)) }
                    Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = N.colors.textSoft, maxLines = if (singleLine) 1 else 3, overflow = TextOverflow.Ellipsis)
                        inner()
                    }
                    trailing?.invoke()
                }
            },
        )
        val note = error ?: helper
        if (note != null) Text(note, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = if (error != null) N.colors.expenseText else N.colors.textSoft)
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) =
    NField(hint, value, onChange, modifier, placeholder = hint, showLabel = false, leading = NIcons.Search, max = 80,
        trailing = if (value.isEmpty()) null else ({ IconBtn(NIcons.Close, stringResource(R.string.a11y_clear), { onChange("") }) }))

/** Campo que abre un selector en lugar del teclado. */
@Composable
fun PickField(label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, error: String? = null, icon: ImageVector? = null) {
    Column(modifier) {
        Text(label, Modifier.padding(bottom = 5.dp), style = MaterialTheme.typography.titleSmall)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (enabled) N.colors.card else N.colors.surface)
                .border(1.dp, if (error != null) N.colors.expenseText else N.colors.fieldLine, RoundedCornerShape(10.dp))
                .clickable(enabled, role = Role.Button, onClickLabel = label, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = N.colors.textSoft)
        }
        if (error != null) Text(error, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = N.colors.expenseText)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, date: LocalDate?, onChange: (LocalDate) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, error: String? = null) {
    var open by rememberSaveable { mutableStateOf(false) }
    PickField(label, date?.let { dates().numeric(it) } ?: stringResource(R.string.pick_date), { open = true }, modifier, enabled, error, NIcons.Calendar)
    if (open) {
        val state = rememberDatePickerState((date ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            { open = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    open = false
                }) { Text(stringResource(R.string.accept)) }
            },
            dismissButton = { TextButton({ open = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state, Modifier.verticalScroll(rememberScrollState())) }
    }
}

/** Importe grande que se reduce solo para caber en una línea. */
@Composable
fun BigAmount(text: String, modifier: Modifier = Modifier, size: Int = 40, color: Color = N.colors.text, align: TextAlign = TextAlign.Start) {
    BasicText(
        text, modifier, maxLines = 1, softWrap = false,
        style = MaterialTheme.typography.displayLarge.copy(color = color, textAlign = align, lineHeight = (size * 1.15).sp),
        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = size.sp, stepSize = 1.sp),
    )
}

@Composable
fun AmountInput(label: String, value: String, onChange: (String) -> Unit, band: Color, modifier: Modifier = Modifier, enabled: Boolean = true, error: String? = null, extra: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(band).padding(horizontal = 18.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = N.colors.onBand)
        val size = when { value.length > 13 -> 26; value.length > 10 -> 32; else -> 42 }
        BasicTextField(
            value, { new -> if (new.length <= 17 && new.all { it.isDigit() || it == '.' || it == ',' }) onChange(new) },
            Modifier.fillMaxWidth().padding(top = 2.dp).semantics { contentDescription = label }, enabled = enabled, singleLine = true,
            textStyle = MaterialTheme.typography.displayLarge.copy(fontSize = size.sp, lineHeight = 50.sp, color = N.colors.onBand, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(N.colors.onBand), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth(), Alignment.Center) {
                    if (value.isEmpty()) Text("0.00", style = MaterialTheme.typography.displayLarge.copy(fontSize = 42.sp, lineHeight = 50.sp), color = N.colors.onBand.copy(alpha = 0.55f))
                    inner()
                }
            },
        )
        if (error != null) Text(error, style = MaterialTheme.typography.titleSmall, color = N.colors.onBand, textAlign = TextAlign.Center)
        extra?.invoke()
    }
}

@Composable
fun SwitchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, detail: String? = null, divider: Boolean = true) {
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).heightIn(min = 52.dp).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(text, fontWeight = FontWeight.SemiBold)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
            }
            Knob(checked)
        }
        if (divider) Divider()
    }
}

@Composable
fun Knob(checked: Boolean, on: Color = N.colors.action, off: Color = N.colors.trackOff, knob: Color = N.colors.background) {
    Box(Modifier.size(40.dp, 24.dp).clip(CircleShape).background(if (checked) on else off).padding(3.dp), if (checked) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.size(18.dp).clip(CircleShape).background(knob))
    }
}

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(N.colors.line))

@Composable
fun SettingRow(title: String, detail: String? = null, onClick: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            if (detail != null) Text(detail, Modifier.widthIn(max = 130.dp), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft, textAlign = TextAlign.End)
            Icon(NIcons.Next, null, Modifier.size(16.dp), tint = N.colors.textSoft)
        }
        Divider()
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)

@Composable
fun EmptyState(title: String, body: String, icon: ImageVector, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 36.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(N.colors.surface), Alignment.Center) { Icon(icon, null, Modifier.size(26.dp), tint = N.colors.action) }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(body, color = N.colors.textSoft, textAlign = TextAlign.Center)
        if (action != null) LinkButton(action, onAction)
    }
}

@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.loading)
    Box(modifier.fillMaxWidth().padding(48.dp).semantics { contentDescription = label }, Alignment.Center) { CircularProgressIndicator(color = N.colors.action) }
}

@Composable
fun Notice(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, warning: Boolean = false, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (warning) N.colors.expenseBand else N.colors.surface).padding(14.dp), Arrangement.spacedBy(10.dp)) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = if (warning) N.colors.onBand else N.colors.action)
        Column(Modifier.weight(1f)) {
            Text(text, color = if (warning) N.colors.onBand else N.colors.text)
            if (action != null) LinkButton(action, onAction)
        }
    }
}

@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, danger: Boolean = false, dismiss: String = stringResource(R.string.cancel)) {
    AlertDialog(
        onDismiss, title = { Text(title, style = MaterialTheme.typography.titleLarge) }, text = { Text(body) },
        confirmButton = { TextButton(onConfirm) { Text(confirm, color = if (danger) N.colors.danger else N.colors.action, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onDismiss) { Text(dismiss) } }, containerColor = N.colors.background,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onDismiss: () -> Unit, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = N.colors.background) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp), Arrangement.spacedBy(12.dp)) {
            if (title != null) Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
fun <T> PickSheet(title: String, options: List<Pair<T, String>>, selected: T?, onPick: (T) -> Unit, onDismiss: () -> Unit, footer: (@Composable () -> Unit)? = null) {
    Sheet(onDismiss, title) {
        Column(Modifier.selectableGroup()) {
            options.forEach { (value, label) ->
                Row(
                    Modifier.fillMaxWidth().selectable(value == selected, role = Role.RadioButton) { onPick(value); onDismiss() }.heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label, Modifier.weight(1f), fontWeight = if (value == selected) FontWeight.Bold else FontWeight.Medium)
                    if (value == selected) Icon(NIcons.Check, null, Modifier.size(20.dp), tint = N.colors.action)
                }
                Divider()
            }
            footer?.invoke()
        }
    }
}

@Composable
fun MenuRow(icon: ImageVector, text: String, onClick: () -> Unit, color: Color = N.colors.text) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = color)
        Text(text, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/** Pulsación sin onda para áreas que ya cambian de color. */
@Composable
fun Modifier.plainClick(onClick: () -> Unit): Modifier = clickable(remember { MutableInteractionSource() }, null, onClick = onClick)

val TextStyle.bold get() = copy(fontWeight = FontWeight.Bold)
