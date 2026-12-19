package com.agydots.dot.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

// Ruzu Design System — "Paper by day, Matsu by night, one vermilion seal on what waits for the owner."

// Static brand constant (identical across Paper Light and Matsu Dark, safe in non-composable draw scopes)
val RuzuSeal = Color(0xFFB83A24)          // --seal (Hanko Vermilion)

@Immutable
data class RuzuPalette(
    val isDark: Boolean,
    val shell: Color,
    val bg: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val line: Color,
    val lineStrong: Color,
    val accent: Color,
    val accentSoft: Color,
    val positive: Color,
    val positiveTint: Color,
    val positiveBorder: Color,
    val textHi: Color,
    val text: Color,
    val textMuted: Color,
    val textFaint: Color,
    val onInk: Color,
    val error: Color
)

// Matsu Dark (Pine Night)
val MatsuDarkPalette = RuzuPalette(
    isDark = true,
    shell = Color(0xFF0C140E),
    bg = Color(0xFF101A12),
    surface = Color(0xFF18241B),
    surfaceVariant = Color(0xFF202E23),
    line = Color(0x17ECF0E4),
    lineStrong = Color(0x29ECF0E4),
    accent = Color(0xFFF26E52),
    accentSoft = Color(0x24F26E52),
    positive = Color(0xFFA8C69C),
    positiveTint = Color(0x1FA8C69C),
    positiveBorder = Color(0x52A8C69C),
    textHi = Color(0xFFEEF0E6),
    text = Color(0xFFEEF0E6),
    textMuted = Color(0xFFACB5A6),
    textFaint = Color(0xFF8F9A89),
    onInk = Color(0xFF101A12),
    error = Color(0xFFEF4444)
)

// Paper Light (Warm Washi Day) — WCAG AA verified ink & semantic contrasts
val PaperLightPalette = RuzuPalette(
    isDark = false,
    shell = Color(0xFFF4F3EF),
    bg = Color(0xFFFBFBFA),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF0EFEA),
    line = Color(0x161B1A18),
    lineStrong = Color(0x261B1A18),
    accent = Color(0xFFC2452B),
    accentSoft = Color(0x1BC2452B),
    positive = Color(0xFF1F7446),
    positiveTint = Color(0x181F7446),
    positiveBorder = Color(0x4D1F7446),
    textHi = Color(0xFF181816),
    text = Color(0xFF22211E),
    textMuted = Color(0xFF5D5B54),
    textFaint = Color(0xFF817E76),
    onInk = Color(0xFFFBFBFA),
    error = Color(0xFFDC2626)
)

val LocalRuzuColors = staticCompositionLocalOf { MatsuDarkPalette }

// Reactive theme tokens — automatically adapt across every screen, dialog, and bottom sheet
val RuzuShell: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.shell
val RuzuBg: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.bg
val RuzuCard: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.surface
val RuzuElevated: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.surfaceVariant
val RuzuLine: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.line
val RuzuLineStrong: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.lineStrong

val RuzuAccent: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.accent
val RuzuAccentSoft: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.accentSoft
val RuzuPositive: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.positive
val RuzuPositiveTint: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.positiveTint
val RuzuPositiveBorder: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.positiveBorder

val RuzuTextHi: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.textHi
val RuzuText: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.text
val RuzuTextMuted: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.textMuted
val RuzuTextFaint: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.textFaint
val RuzuOnInk: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.onInk
val RuzuError: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.error

// Semantic aliases preserving call-site compatibility across all screens
val RuzuJade: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.positive
val RuzuCeladon: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.positive
val RuzuMint: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.textHi
val RuzuJadeTint: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.surfaceVariant
val RuzuJadeBorder: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.lineStrong
val RuzuJadeOnBadge: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.onInk
val RuzuAmber: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.accent

val DotBg: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.bg
val DotSurface: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.surface
val DotSurfaceVariant: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.surfaceVariant
val DotBorder: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.lineStrong
val DotPrimary: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.textHi
val DotPrimaryContainer: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.surfaceVariant
val DotAmber: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.accent
val DotEmerald: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.positive
val DotError: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.error
val DotText: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.text
val DotTextMuted: Color @Composable @ReadOnlyComposable get() = LocalRuzuColors.current.textMuted

private val RuzuMatsuDarkScheme = darkColorScheme(
    primary = MatsuDarkPalette.textHi,
    onPrimary = MatsuDarkPalette.onInk,
    primaryContainer = MatsuDarkPalette.surfaceVariant,
    onPrimaryContainer = MatsuDarkPalette.textHi,
    secondary = MatsuDarkPalette.positive,
    onSecondary = MatsuDarkPalette.onInk,
    tertiary = RuzuSeal,
    onTertiary = Color.White,
    background = MatsuDarkPalette.bg,
    onBackground = MatsuDarkPalette.text,
    surface = MatsuDarkPalette.surface,
    onSurface = MatsuDarkPalette.text,
    surfaceVariant = MatsuDarkPalette.surfaceVariant,
    onSurfaceVariant = MatsuDarkPalette.textMuted,
    outline = MatsuDarkPalette.lineStrong,
    error = MatsuDarkPalette.error,
    onError = Color.White
)

private val RuzuPaperLightScheme = lightColorScheme(
    primary = PaperLightPalette.textHi,
    onPrimary = PaperLightPalette.onInk,
    primaryContainer = PaperLightPalette.surfaceVariant,
    onPrimaryContainer = PaperLightPalette.textHi,
    secondary = PaperLightPalette.positive,
    onSecondary = Color.White,
    tertiary = RuzuSeal,
    onTertiary = Color.White,
    background = PaperLightPalette.bg,
    onBackground = PaperLightPalette.text,
    surface = PaperLightPalette.surface,
    onSurface = PaperLightPalette.text,
    surfaceVariant = PaperLightPalette.surfaceVariant,
    onSurfaceVariant = PaperLightPalette.textMuted,
    outline = PaperLightPalette.lineStrong,
    error = PaperLightPalette.error,
    onError = Color.White
)

@Composable
fun RuzuTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) MatsuDarkPalette else PaperLightPalette
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }
    CompositionLocalProvider(LocalRuzuColors provides palette) {
        MaterialTheme(
            colorScheme = if (darkTheme) RuzuMatsuDarkScheme else RuzuPaperLightScheme,
            typography = Typography(),
            content = content
        )
    }
}

@Composable
fun DotTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    RuzuTheme(darkTheme = darkTheme, content = content)
}

/**
 * Syncs modal dialog / bottom-sheet system bar icon contrast with the active Ruzu theme
 * (light icons on Matsu Dark, dark icons on Paper Light).
 */
@Composable
fun KeepDarkSystemBars() {
    val view = LocalView.current
    val isDark = LocalRuzuColors.current.isDark
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !isDark
        controller.isAppearanceLightNavigationBars = !isDark
    }
}
