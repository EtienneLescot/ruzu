package com.agydots.dot.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

// Ruzu Design System — Aligned 1:1 with https://rusuban.dev/site.css
// "Paper by day, Matsu by night, one vermilion seal on what waits for the owner."

// Matsu Dark (Pine Night)
val RuzuShell = Color(0xFF0C140E)         // --shell
val RuzuBg = Color(0xFF101A12)            // --page
val RuzuCard = Color(0xFF18241B)          // --surface
val RuzuElevated = Color(0xFF202E23)      // --surface-raised
val RuzuLine = Color(0x17ECF0E4)          // rgba(236, 240, 228, 0.09)
val RuzuLineStrong = Color(0x29ECF0E4)    // rgba(236, 240, 228, 0.16)

val RuzuSeal = Color(0xFFB83A24)          // --seal (Hanko Vermilion)
val RuzuAccent = Color(0xFFF26E52)        // --accent (Waiting for owner)
val RuzuAccentSoft = Color(0x24F26E52)    // rgba(242, 110, 82, 0.14)
val RuzuPositive = Color(0xFFA8C69C)      // --positive (Calm Sage)
val RuzuPositiveTint = Color(0x1FA8C69C)
val RuzuPositiveBorder = Color(0x52A8C69C)

val RuzuTextHi = Color(0xFFEEF0E6)        // --ink (Warm Paper Cream)
val RuzuText = Color(0xFFEEF0E6)
val RuzuTextMuted = Color(0xFFACB5A6)     // --ink-muted
val RuzuTextFaint = Color(0xFF8F9A89)     // --ink-faint
val RuzuOnInk = Color(0xFF101A12)         // --on-ink

// Paper Light (Warm Paper Day)
val RuzuWashiBg = Color(0xFFFBFBFA)       // --page
val RuzuWashiShell = Color(0xFFF4F4F2)    // --shell
val RuzuWashiCard = Color(0xFFFFFFFF)     // --surface
val RuzuWashiElevated = Color(0xFFF1F1EF) // --surface-raised
val RuzuWashiText = Color(0xFF1B1A18)     // --ink
val RuzuWashiTextMuted = Color(0xFF57554F)
val RuzuWashiPositive = Color(0xFF237A4B)

val RuzuError = Color(0xFFEF4444)

// Semantic aliases preserving call-site compatibility across all screens
val RuzuJade = RuzuPositive
val RuzuCeladon = RuzuPositive
val RuzuMint = RuzuTextHi
val RuzuJadeTint = RuzuElevated
val RuzuJadeBorder = RuzuLineStrong
val RuzuJadeOnBadge = RuzuOnInk
val RuzuAmber = RuzuAccent

val DotBg = RuzuBg
val DotSurface = RuzuCard
val DotSurfaceVariant = RuzuElevated
val DotBorder = RuzuLineStrong
val DotPrimary = RuzuTextHi
val DotPrimaryContainer = RuzuElevated
val DotAmber = RuzuAccent
val DotEmerald = RuzuPositive
val DotError = RuzuError
val DotText = RuzuText
val DotTextMuted = RuzuTextMuted

private val RuzuMatsuDarkScheme = darkColorScheme(
    primary = RuzuTextHi,
    onPrimary = RuzuOnInk,
    primaryContainer = RuzuElevated,
    onPrimaryContainer = RuzuTextHi,
    secondary = RuzuPositive,
    onSecondary = RuzuOnInk,
    tertiary = RuzuSeal,
    onTertiary = Color.White,
    background = RuzuBg,
    onBackground = RuzuText,
    surface = RuzuCard,
    onSurface = RuzuText,
    surfaceVariant = RuzuElevated,
    onSurfaceVariant = RuzuTextMuted,
    outline = RuzuLineStrong,
    error = RuzuError,
    onError = Color.White
)

private val RuzuPaperLightScheme = lightColorScheme(
    primary = RuzuWashiText,
    onPrimary = Color.White,
    primaryContainer = RuzuWashiElevated,
    onPrimaryContainer = RuzuWashiText,
    secondary = RuzuWashiPositive,
    onSecondary = Color.White,
    tertiary = RuzuSeal,
    onTertiary = Color.White,
    background = RuzuWashiBg,
    onBackground = RuzuWashiText,
    surface = RuzuWashiCard,
    onSurface = RuzuWashiText,
    surfaceVariant = RuzuWashiElevated,
    onSurfaceVariant = RuzuWashiTextMuted,
    outline = Color(0x291B1A18),
    error = Color(0xFFDC2626),
    onError = Color.White
)

@Composable
fun RuzuTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) RuzuMatsuDarkScheme else RuzuPaperLightScheme,
        typography = Typography(),
        content = content
    )
}

@Composable
fun DotTheme(content: @Composable () -> Unit) {
    RuzuTheme(darkTheme = true, content = content)
}

@Composable
fun KeepDarkSystemBars() {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
    }
}
