package io.github.jiangwz.krossforge.presentation.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val LightColors = lightColorScheme(
    primary = Color(0xFF2459A6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD8E6FF),
    onPrimaryContainer = Color(0xFF001B3F),
    secondary = Color(0xFF535F75),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD7E3FB),
    onSecondaryContainer = Color(0xFF101C2D),
    tertiary = Color(0xFF006A60),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF9EF2E2),
    onTertiaryContainer = Color(0xFF00201B),
    background = Color(0xFFF9F9FF),
    onBackground = Color(0xFF191C22),
    surface = Color(0xFFF9F9FF),
    onSurface = Color(0xFF191C22),
    surfaceVariant = Color(0xFFE0E2EC),
    onSurfaceVariant = Color(0xFF43474F),
    outline = Color(0xFF737780),
    outlineVariant = Color(0xFFC3C6D0),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F3FA),
    surfaceContainer = Color(0xFFEDEDF4),
    surfaceContainerHigh = Color(0xFFE7E8EE),
    surfaceContainerHighest = Color(0xFFE1E2E9),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFAAC7FF),
    onPrimary = Color(0xFF002F64),
    primaryContainer = Color(0xFF064381),
    onPrimaryContainer = Color(0xFFD8E6FF),
    secondary = Color(0xFFBBC7DF),
    onSecondary = Color(0xFF253145),
    secondaryContainer = Color(0xFF3C485C),
    onSecondaryContainer = Color(0xFFD7E3FB),
    tertiary = Color(0xFF82D5C6),
    onTertiary = Color(0xFF003730),
    tertiaryContainer = Color(0xFF005047),
    onTertiaryContainer = Color(0xFF9EF2E2),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE1E2E9),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE1E2E9),
    surfaceVariant = Color(0xFF43474F),
    onSurfaceVariant = Color(0xFFC3C6D0),
    outline = Color(0xFF8D919A),
    outlineVariant = Color(0xFF43474F),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF191C22),
    surfaceContainer = Color(0xFF1D2026),
    surfaceContainerHigh = Color(0xFF272A30),
    surfaceContainerHighest = Color(0xFF32353B),
)

private fun typeStyle(size: Int, lineHeight: Int, weight: FontWeight = FontWeight.Normal): TextStyle =
    TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = lineHeight.sp,
    )

private val KrossForgeTypography = Typography(
    displayLarge = typeStyle(57, 64),
    displayMedium = typeStyle(45, 52),
    displaySmall = typeStyle(36, 44),
    headlineLarge = typeStyle(32, 40, FontWeight.SemiBold),
    headlineMedium = typeStyle(28, 36, FontWeight.SemiBold),
    headlineSmall = typeStyle(24, 32, FontWeight.SemiBold),
    titleLarge = typeStyle(22, 28, FontWeight.Medium),
    titleMedium = typeStyle(16, 24, FontWeight.SemiBold),
    titleSmall = typeStyle(14, 20, FontWeight.SemiBold),
    bodyLarge = typeStyle(16, 24),
    bodyMedium = typeStyle(14, 20),
    bodySmall = typeStyle(12, 16),
    labelLarge = typeStyle(14, 20, FontWeight.Medium),
    labelMedium = typeStyle(12, 16, FontWeight.Medium),
    labelSmall = typeStyle(11, 16, FontWeight.Medium),
)

@Composable
public fun KrossForgeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = KrossForgeTypography,
        shapes = KrossForgeShapes,
        content = content,
    )
}
