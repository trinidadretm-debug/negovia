package com.negovia.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.negovia.app.R

@Immutable
data class NegoviaColors(
    val band: Color, val onBand: Color, val action: Color, val onAction: Color,
    val text: Color, val textSoft: Color, val background: Color, val surface: Color,
    val expenseChart: Color, val expenseText: Color, val line: Color, val fieldLine: Color,
    val expenseBand: Color, val card: Color, val trackOff: Color, val danger: Color,
    val totals: Color, val onTotals: Color, val onTotalsSoft: Color, val totalsButton: Color, val onTotalsButton: Color,
)

private val Light = NegoviaColors(
    band = Color(0xFF8AD2FF), onBand = Color(0xFF0E1E2E), action = Color(0xFF0B69B7), onAction = Color.White,
    text = Color(0xFF0E1E2E), textSoft = Color(0xFF4F6070), background = Color.White, surface = Color(0xFFEFF6FB),
    expenseChart = Color(0xFFF08A4B), expenseText = Color(0xFFA33A0C), line = Color(0xFFE3EBF2), fieldLine = Color(0xFFB4C3D0),
    expenseBand = Color(0xFFFBDCC9), card = Color.White, trackOff = Color(0xFF74879A), danger = Color(0xFF8A1F14),
    totals = Color(0xFF0B69B7), onTotals = Color.White, onTotalsSoft = Color(0xFFE3F2FF),
    totalsButton = Color(0xFF8AD2FF), onTotalsButton = Color(0xFF0E1E2E),
)

private val Dark = NegoviaColors(
    band = Color(0xFF123F61), onBand = Color(0xFFEAF4FB), action = Color(0xFF8AD2FF), onAction = Color(0xFF0E1E2E),
    text = Color(0xFFEAF2F8), textSoft = Color(0xFFA9BBC9), background = Color(0xFF0E161E), surface = Color(0xFF18242F),
    expenseChart = Color(0xFFF08A4B), expenseText = Color(0xFFFFB088), line = Color(0xFF26343F), fieldLine = Color(0xFF516678),
    expenseBand = Color(0xFF55301C), card = Color(0xFF0E161E), trackOff = Color(0xFF5F7384), danger = Color(0xFFFFB4AB),
    totals = Color(0xFF123F61), onTotals = Color(0xFFEAF4FB), onTotalsSoft = Color(0xFFC4DDEE),
    totalsButton = Color(0xFF8AD2FF), onTotalsButton = Color(0xFF0E1E2E),
)

private val LocalColors = staticCompositionLocalOf { Light }

object N {
    val colors: NegoviaColors @Composable @ReadOnlyComposable get() = LocalColors.current
}

val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal), Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold), Font(R.font.figtree_bold, FontWeight.Bold),
    Font(R.font.figtree_extrabold, FontWeight.ExtraBold),
)

private fun style(size: Int, weight: FontWeight, line: Double = 1.35, spacing: Double = 0.0) = TextStyle(
    fontFamily = Figtree, fontSize = size.sp, fontWeight = weight, lineHeight = (size * line).sp,
    letterSpacing = spacing.sp, fontFeatureSettings = "tnum",
)

private val Type = Typography(
    displayLarge = style(40, FontWeight.ExtraBold, 1.1, -1.0), displayMedium = style(28, FontWeight.ExtraBold, 1.15, -0.5),
    displaySmall = style(26, FontWeight.ExtraBold, 1.2, -0.4),
    headlineLarge = style(26, FontWeight.ExtraBold, 1.2, -0.4), headlineMedium = style(22, FontWeight.ExtraBold), headlineSmall = style(19, FontWeight.ExtraBold),
    titleLarge = style(19, FontWeight.ExtraBold), titleMedium = style(15, FontWeight.Bold), titleSmall = style(13, FontWeight.Bold),
    bodyLarge = style(16, FontWeight.Normal), bodyMedium = style(14, FontWeight.Normal), bodySmall = style(13, FontWeight.Normal),
    labelLarge = style(14, FontWeight.Bold), labelMedium = style(12, FontWeight.SemiBold), labelSmall = style(12, FontWeight.Bold),
)

@Composable
fun NegoviaTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val c = if (dark) Dark else Light
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = c.action, onPrimary = c.onAction, primaryContainer = c.band, onPrimaryContainer = c.onBand,
        secondary = c.action, onSecondary = c.onAction, secondaryContainer = c.band, onSecondaryContainer = c.onBand,
        tertiary = c.expenseText, background = c.background, onBackground = c.text, surface = c.background, onSurface = c.text,
        surfaceVariant = c.surface, onSurfaceVariant = c.textSoft, outline = c.fieldLine, outlineVariant = c.line,
        surfaceContainerLowest = c.background, surfaceContainerLow = c.background, surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surface, surfaceTint = c.action, error = c.danger,
    )
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(12.dp),
        large = RoundedCornerShape(14.dp), extraLarge = RoundedCornerShape(20.dp),
    )
    CompositionLocalProvider(LocalColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = Type, shapes = shapes) {
            CompositionLocalProvider(LocalContentColor provides c.text, content = content)
        }
    }
}
