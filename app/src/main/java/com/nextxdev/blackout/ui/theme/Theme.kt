package com.nextxdev.blackout.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object BlackoutColors {
    val PureBlack = Color(0xFF000000)
    val CardSurface = Color(0xFF121212)
    val CardSurfaceElevated = Color(0xFF181C22)
    val CardBorder = Color(0xFF212832)
    val Divider = Color(0xFF1D232C)

    val AccentCyan = Color(0xFF6CE5FF)
    val AccentCyanDim = Color(0xFF142A33)
    val AccentCyanGlow = Color(0x286CE5FF)

    val TextPrimary = Color(0xFFF2F6FA)
    val TextSecondary = Color(0xFF93A0B0)
    val TextTertiary = Color(0xFF606D7C)

    val Success = Color(0xFF4DE6A8)
    val SuccessBg = Color(0xFF0E2920)
    val Warning = Color(0xFFFFBE6B)
    val WarningBg = Color(0xFF2D2112)
    val Danger = Color(0xFFFF7A7A)
}

private val BlackoutColorScheme = darkColorScheme(
    primary = BlackoutColors.AccentCyan,
    onPrimary = Color(0xFF03141A),
    primaryContainer = BlackoutColors.AccentCyanDim,
    onPrimaryContainer = BlackoutColors.AccentCyan,
    secondary = Color(0xFF7EC8DB),
    onSecondary = Color(0xFF041419),
    background = BlackoutColors.PureBlack,
    onBackground = BlackoutColors.TextPrimary,
    surface = BlackoutColors.CardSurface,
    onSurface = BlackoutColors.TextPrimary,
    surfaceVariant = BlackoutColors.CardSurfaceElevated,
    onSurfaceVariant = BlackoutColors.TextSecondary,
    outline = BlackoutColors.CardBorder
)

private val BlackoutTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp,
        color = BlackoutColors.TextPrimary
    ),
    titleSmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        color = BlackoutColors.AccentCyan
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        color = BlackoutColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
        color = BlackoutColors.TextSecondary
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        color = BlackoutColors.TextPrimary
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.3.sp,
        color = BlackoutColors.TextSecondary
    )
)

@Composable
fun BlackoutTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BlackoutColorScheme,
        typography = BlackoutTypography,
        content = content
    )
}
