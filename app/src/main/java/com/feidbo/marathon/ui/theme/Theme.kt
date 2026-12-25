package com.feidbo.marathon.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Track Town green and gold.
val Green = Color(0xFF0E6B4D)
val GreenDark = Color(0xFF0A4A36)
val GreenLight = Color(0xFF8FD3B6)
val Gold = Color(0xFFFFC72C)
val GoldDeep = Color(0xFFE0A000)
val Coral = Color(0xFFE5674F)
val Sky = Color(0xFF3B82C4)

object StatusColors {
    val done = Color(0xFF1FA463)
    val partial = Color(0xFFF2A93B)
    val missed = Color(0xFFB0B7BF)
    val warn = Color(0xFFD9534F)
}

/** Small text in the status colours, readable (4.5:1 or better) on cards in light and dark. */
object StatusText {
    private val dark @Composable get() = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val good @Composable get() = if (dark) Color(0xFF5FD39A) else Color(0xFF0B7A45)
    val xp @Composable get() = if (dark) Gold else Color(0xFF7A5600)
}

// Every surface role is set: any left out falls back to Material's lavender, which clashes with the greens.
private val Light = lightColorScheme(
    primary = Green,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5F0E3),
    onPrimaryContainer = GreenDark,
    secondary = GoldDeep,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFFFFF1C7),
    onSecondaryContainer = Color(0xFF4A3800),
    tertiary = Sky,
    background = Color(0xFFF7F3EE),
    onBackground = Color(0xFF1C1F1E),
    surface = Color.White,
    onSurface = Color(0xFF1C1F1E),
    surfaceVariant = Color(0xFFEFEAE3),
    onSurfaceVariant = Color(0xFF5A605D),
    tertiaryContainer = Color(0xFFFFE8DC),
    onTertiaryContainer = Color(0xFF3B1D10),
    surfaceTint = Green,
    surfaceDim = Color(0xFFE2DDD6),
    surfaceBright = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFBF8F4),
    surfaceContainer = Color(0xFFF0EBE4),
    surfaceContainerHigh = Color(0xFFFBF8F4),
    surfaceContainerHighest = Color(0xFFE7E1D9),
    outline = Color(0xFF717873),
    outlineVariant = Color(0xFFCFC9C0),
    inverseSurface = Color(0xFF26302B),
    inverseOnSurface = Color(0xFFEFF4F1),
    error = StatusColors.warn,
)

private val Dark = darkColorScheme(
    primary = GreenLight,
    onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF0F4E3A),
    onPrimaryContainer = Color(0xFFD5F0E3),
    secondary = Gold,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF4A3800),
    onSecondaryContainer = Color(0xFFFFF1C7),
    tertiary = Color(0xFF8CC3F2),
    background = Color(0xFF111413),
    onBackground = Color(0xFFE3E7E4),
    surface = Color(0xFF1B1F1D),
    onSurface = Color(0xFFE3E7E4),
    surfaceVariant = Color(0xFF26302B),
    onSurfaceVariant = Color(0xFFB8C2BD),
    tertiaryContainer = Color(0xFF33251F),
    onTertiaryContainer = Color(0xFFFFE3D6),
    surfaceTint = GreenLight,
    surfaceDim = Color(0xFF111413),
    surfaceBright = Color(0xFF353C38),
    surfaceContainerLowest = Color(0xFF0C0F0E),
    surfaceContainerLow = Color(0xFF181C1A),
    surfaceContainer = Color(0xFF181C1A),
    surfaceContainerHigh = Color(0xFF242A27),
    surfaceContainerHighest = Color(0xFF2E3632),
    outline = Color(0xFF8B958F),
    outlineVariant = Color(0xFF3D4742),
    // Bars that float over the page (the rest timer) stay dark in the dark theme, a step lighter than the cards.
    inverseSurface = Color(0xFF35423B),
    inverseOnSurface = Color(0xFFEFF4F1),
    error = Color(0xFFFF8A80),
)

private val AppTypography = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.Black),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
}

val BigNumber = TextStyle(fontSize = 56.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp)

@Composable
fun MarathonTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = AppTypography,
        content = content,
    )
}
