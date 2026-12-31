package com.akane.kala.ui.theme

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

// Palette inspired by Serpantinum Time Capsule + Apple tactile restraint
object KalaColors {
    val NavyDeep = Color(0xFF0E1A30)
    val NavySurface = Color(0xFF162642)
    val NavyEnvelope = Color(0xFF1C3258)
    val NavyEnvelopeFlap = Color(0xFF233D6B)
    val NavyBorder = Color(0xFF2F4A78)

    val PaperWarm = Color(0xFFF6F2EA)
    val PaperCard = Color(0xFFFFFFFF)
    val PaperEnvelope = Color(0xFFECE5D8)
    val PaperBorder = Color(0xFFD8CEBC)

    val WaxTerracotta = Color(0xFFD98B72)
    val WaxTerracottaDeep = Color(0xFFB55D44)
    val AirmailSky = Color(0xFF7CA7E8)
    val AirmailCoral = Color(0xFFE39B83)

    val InkLight = Color(0xFFF2F5FA)
    val InkLightMuted = Color(0xFFA7B7D4)
    val InkDark = Color(0xFF182235)
    val InkDarkMuted = Color(0xFF5D6A80)
    val BurnRed = Color(0xFFD45A5A)
}

private val DarkPalette = darkColorScheme(
    primary = KalaColors.WaxTerracotta,
    onPrimary = KalaColors.NavyDeep,
    primaryContainer = KalaColors.NavyEnvelope,
    onPrimaryContainer = KalaColors.InkLight,
    secondary = KalaColors.AirmailSky,
    onSecondary = KalaColors.NavyDeep,
    background = KalaColors.NavyDeep,
    onBackground = KalaColors.InkLight,
    surface = KalaColors.NavySurface,
    onSurface = KalaColors.InkLight,
    surfaceVariant = KalaColors.NavyEnvelope,
    onSurfaceVariant = KalaColors.InkLightMuted,
    outline = KalaColors.NavyBorder,
    error = KalaColors.BurnRed,
    onError = Color.White
)

private val LightPalette = lightColorScheme(
    primary = KalaColors.WaxTerracottaDeep,
    onPrimary = Color.White,
    primaryContainer = KalaColors.PaperEnvelope,
    onPrimaryContainer = KalaColors.InkDark,
    secondary = KalaColors.NavyEnvelope,
    onSecondary = Color.White,
    background = KalaColors.PaperWarm,
    onBackground = KalaColors.InkDark,
    surface = KalaColors.PaperCard,
    onSurface = KalaColors.InkDark,
    surfaceVariant = KalaColors.PaperEnvelope,
    onSurfaceVariant = KalaColors.InkDarkMuted,
    outline = KalaColors.PaperBorder,
    error = KalaColors.BurnRed,
    onError = Color.White
)

// Optical sizing & size-specific tracking per Apple Typography guidance
private val KalaTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 33.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp
    )
)

@Composable
fun KalaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkPalette else LightPalette,
        typography = KalaTypography,
        content = content
    )
}
