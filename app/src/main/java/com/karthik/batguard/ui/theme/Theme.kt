package com.karthik.batguard.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.karthik.batguard.data.settings.ThemeMode

object BatColors {
    val DarkBackground = Color(0xFF07090C)
    val DarkSurface = Color(0xFF0E1319)
    val DarkSurfaceVariant = Color(0xFF151C24)
    val DarkBorder = Color(0xFF232D3B)

    val LightBackground = Color(0xFFF8FAFC)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceVariant = Color(0xFFF1F5F9)
    val LightBorder = Color(0xFFE2E8F0)

    val AccentBlue = Color(0xFF38BDF8)
    val AccentTeal = Color(0xFF2DD4BF)
    val AlertRed = Color(0xFFF87171)
    val WarningAmber = Color(0xFFFBBF24)
    val SuccessGreen = Color(0xFF34D399)
}

private val DarkColors = darkColorScheme(
    primary = BatColors.AccentBlue,
    onPrimary = Color(0xFF04131C),
    secondary = BatColors.AccentTeal,
    onSecondary = Color(0xFF031A17),
    background = BatColors.DarkBackground,
    onBackground = Color(0xFFF1F5F9),
    surface = BatColors.DarkSurface,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = BatColors.DarkSurfaceVariant,
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = BatColors.DarkBorder,
    error = BatColors.AlertRed,
    onError = Color(0xFF1F0707)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    secondary = Color(0xFF0D9488),
    onSecondary = Color.White,
    background = BatColors.LightBackground,
    onBackground = Color(0xFF0F172A),
    surface = BatColors.LightSurface,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = BatColors.LightSurfaceVariant,
    onSurfaceVariant = Color(0xFF475569),
    outline = BatColors.LightBorder,
    error = Color(0xFFDC2626),
    onError = Color.White
)

private val BatTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.Medium
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp
    )
)

@Composable
fun BatGuardTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    MaterialTheme(
        colorScheme = if (isDark) DarkColors else LightColors,
        typography = BatTypography,
        content = content
    )
}
