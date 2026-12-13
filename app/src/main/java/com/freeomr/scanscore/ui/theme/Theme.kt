package com.freeomr.scanscore.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ScanColors {
    val EmeraldPrimary = Color(0xFF154738)
    val EmeraldDark = Color(0xFF0E3328)
    val EmeraldSoft = Color(0xFFE2EFE9)
    val SageBackground = Color(0xFFF1F5F2)
    val CardWhite = Color(0xFFFFFFFF)
    val SoftSurface = Color(0xFFF7FAF8)
    val BorderSage = Color(0xFFDCE6E0)

    val PassGreen = Color(0xFF1A9E5A)
    val PassGreenSoft = Color(0xFFE4F6EC)

    val AmberWarn = Color(0xFFE08B00)
    val AmberWarnSoft = Color(0xFFFFF3DA)

    val WrongRed = Color(0xFFD9383A)
    val WrongRedSoft = Color(0xFFFDEAEA)

    val SetPurple = Color(0xFF6B46B5)
    val SetPurpleSoft = Color(0xFFEDE7F8)

    val InfoBlue = Color(0xFF2563EB)
    val InfoBlueSoft = Color(0xFFE8F0FE)

    val InkText = Color(0xFF16221C)
    val MutedText = Color(0xFF5D6F66)
}

private val LightColors = lightColorScheme(
    primary = ScanColors.EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = ScanColors.EmeraldSoft,
    onPrimaryContainer = ScanColors.EmeraldDark,
    secondary = ScanColors.PassGreen,
    onSecondary = Color.White,
    secondaryContainer = ScanColors.PassGreenSoft,
    onSecondaryContainer = ScanColors.EmeraldDark,
    tertiary = ScanColors.SetPurple,
    onTertiary = Color.White,
    background = ScanColors.SageBackground,
    onBackground = ScanColors.InkText,
    surface = ScanColors.CardWhite,
    onSurface = ScanColors.InkText,
    surfaceVariant = ScanColors.SoftSurface,
    onSurfaceVariant = ScanColors.MutedText,
    outline = ScanColors.BorderSage,
    error = ScanColors.WrongRed,
    onError = Color.White
)

private val ScanTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        color = ScanColors.InkText
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = ScanColors.InkText
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = ScanColors.InkText
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = ScanColors.InkText
    ),
    bodyMedium = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        color = ScanColors.MutedText
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun ScanScoreTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = ScanTypography,
        content = content
    )
}
