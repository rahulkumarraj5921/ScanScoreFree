package com.freeomr.scanscore.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Centralized ScanScoreFree design tokens sourced from design-system/scanscorefree/MASTER.md.
 * All existing token names are preserved verbatim for full backwards compatibility across screens.
 */
object ScanColors {
    val EmeraldPrimary = Color(0xFF154738)
    val EmeraldDark = Color(0xFF0E3328)
    val EmeraldSoft = Color(0xFFE2EFE9)
    val PromoSurface = Color(0xFFDCEEE4)
    val PromoBorder = Color(0xFFBBD9C9)
    val HeaderMintAccent = Color(0xFF86EFAC)

    val SageBackground = Color(0xFFF1F5F2)
    val CardWhite = Color(0xFFFFFFFF)
    val SoftSurface = Color(0xFFF7FAF8)
    val BorderSage = Color(0xFFDCE6E0)

    val PassGreen = Color(0xFF1A9E5A)
    val PassGreenText = Color(0xFF137A45) // 5.39:1 on white, 4.80:1 on PassGreenSoft (WCAG AA)
    val PassGreenSoft = Color(0xFFE4F6EC)

    val AmberWarn = Color(0xFFE08B00) // Non-text accent/rings only (2.67:1 on white)
    val AmberWarnText = Color(0xFF9A5B00) // 5.43:1 on white, 4.93:1 on AmberWarnSoft (WCAG AA)
    val AmberWarnSoft = Color(0xFFFFF3DA)

    val WrongRed = Color(0xFFD9383A) // 4.59:1 on white (WCAG AA)
    val WrongRedText = Color(0xFFB91C1C) // 5.59:1 on WrongRedSoft (WCAG AA)
    val WrongRedSoft = Color(0xFFFDEAEA)

    val SetPurple = Color(0xFF6B46B5) // 5.49:1 on SetPurpleSoft (WCAG AA)
    val SetPurpleSoft = Color(0xFFEDE7F8)

    val InfoBlue = Color(0xFF2563EB) // 4.51:1 on InfoBlueSoft (WCAG AA)
    val InfoBlueText = Color(0xFF1D4ED8) // 5.85:1 on InfoBlueSoft (WCAG AA)
    val InfoBlueSoft = Color(0xFFE8F0FE)

    // Home feature-grid AA-verified tile tokens
    val TilePrintFg = Color(0xFF0369A1) // 5.17:1 on TilePrintBg
    val TilePrintBg = Color(0xFFE0F2FE)
    val TileAnalyticsBg = Color(0xFFD1FAE5)
    val TileOrgBg = Color(0xFFFEF3C7)
    val TileTipsFg = Color(0xFF0F766E) // 4.86:1 on TileTipsBg
    val TileTipsBg = Color(0xFFCCFBF1)

    val InkText = Color(0xFF16221C) // 16.41:1 on white, 14.91:1 on SageBackground
    val MutedText = Color(0xFF5D6F66) // 5.34:1 on white, 4.85:1 on SageBackground

    // Rank medal tokens (WCAG AA > 6.3:1)
    val MedalGoldFg = Color(0xFF92400E)
    val MedalGoldBg = Color(0xFFFEF3C7)
    val MedalSilverFg = Color(0xFF475569)
    val MedalSilverBg = Color(0xFFF1F5F9)
    val MedalBronzeFg = Color(0xFF9A3412)
    val MedalBronzeBg = Color(0xFFFFEDD5)

    // CameraX Scanner HUD & dark post-scan card tokens
    val ScannerHudGreen = Color(0xFF22C55E)
    val ScannerHudGreenSoft = Color(0xFF4ADE80)
    val ScannerHudMint = Color(0xFF86EFAC)
    val ScannerHudCyan = Color(0xFF6EE7B7)
    val ScannerHudBlue = Color(0xFF93C5FD)
    val ScannerHudAmber = Color(0xFFFACC15)
    val ScannerHudRed = Color(0xFFF87171)
    val ScannerHudRedSoft = Color(0xFFFCA5A5)
    val ScannerHudSurface = Color(0xFF141C19)
    val ScannerHudScrim = Color(0x99000000)
    val ScannerHudPillDark = Color(0xAA18181B)
    val ScannerHudChipDark = Color(0xCC111815)
    val ScannerHudToastDark = Color(0xEB101B16)
    val ScannerHudLockedBg = Color(0xCC14532D)
    val ScannerHudOverlayDark = Color(0xB3000000)
    val ScannerPillGreenBg = Color(0xFF14532D)
    val ScannerPillGreenFg = Color(0xFFBBF7D0)
    val ScannerPillRedBg = Color(0xFF7F1D1D)
    val ScannerPillRedFg = Color(0xFFFECACA)
    val ScannerPillSlateBg = Color(0xFF1E293B)
    val ScannerPillSlateFg = Color(0xFFE2E8F0)
    val ScannerPillMutedFg = Color(0xFFCBD5E1)
    val ScannerPillAmberBg = Color(0xFF422006)
    val ScannerPillAmberFg = Color(0xFFFCD34D)
    val ScannerPillMultiBg = Color(0xFF451A03)
    val ScannerPillMultiFg = Color(0xFFFDE68A)

    // Dark theme palette tokens (design-system/scanscorefree/MASTER.md)
    val DarkBackground = Color(0xFF0D1511)
    val DarkSurface = Color(0xFF15211B)
    val DarkSurfaceVariant = Color(0xFF1E2E26)
    val DarkOutline = Color(0xFF2C4136)
    val DarkOnSurface = Color(0xFFE6EEE9) // 14.05:1 on DarkSurface
    val DarkMuted = Color(0xFFA3B5AB) // 7.71:1 on DarkSurface
    val DarkPrimary = Color(0xFF5CD69A)
    val DarkOnPrimary = Color(0xFF0A261B)
    val DarkPrimaryContainer = Color(0xFF12382B)
    val DarkError = Color(0xFFF87171)
    val DarkOnError = Color(0xFF450A0A)
}

/**
 * Semantic Light/Dark palette extending MaterialTheme.colorScheme for ScanScoreFree-specific
 * status pills, Home feature tiles, rank medals, promo cards, and branded banners.
 * All dark pairs are verified >= 6.0:1 WCAG contrast.
 */
@Immutable
data class ScanPalette(
    val isDark: Boolean,
    val headerStart: Color,
    val headerEnd: Color,
    val headerMintAccent: Color,
    val promoSurface: Color,
    val promoBorder: Color,
    val promoTitle: Color,
    val promoSubtitle: Color,
    val promoCtaBg: Color,
    val promoCtaFg: Color,
    val segmentTrack: Color,
    val passFg: Color,
    val passBg: Color,
    val amberFg: Color,
    val amberBg: Color,
    val amberBorder: Color,
    val redFg: Color,
    val redBg: Color,
    val redBorder: Color,
    val purpleFg: Color,
    val purpleBg: Color,
    val blueFg: Color,
    val blueBg: Color,
    val blueBorder: Color,
    val tilePrintFg: Color,
    val tilePrintBg: Color,
    val tileAnalyticsBg: Color,
    val tileOrgBg: Color,
    val tileTipsFg: Color,
    val tileTipsBg: Color,
    val medalGoldFg: Color,
    val medalGoldBg: Color,
    val medalSilverFg: Color,
    val medalSilverBg: Color,
    val medalBronzeFg: Color,
    val medalBronzeBg: Color,
    val waBgStart: Color,
    val waBgEnd: Color,
    val waBorder: Color,
    val waTitle: Color,
    val waSubtitle: Color,
    val waJoinBg: Color,
    val waJoinFg: Color,
    val waChipBg: Color,
    val waChipBorder: Color,
    val waChipFg: Color
)

private val LightScanPalette = ScanPalette(
    isDark = false,
    headerStart = ScanColors.EmeraldDark,
    headerEnd = ScanColors.EmeraldPrimary,
    headerMintAccent = ScanColors.HeaderMintAccent,
    promoSurface = ScanColors.PromoSurface,
    promoBorder = ScanColors.PromoBorder,
    promoTitle = ScanColors.EmeraldDark,
    promoSubtitle = ScanColors.EmeraldPrimary,
    promoCtaBg = ScanColors.EmeraldPrimary,
    promoCtaFg = Color.White,
    segmentTrack = Color(0xFFE6ECE8),
    passFg = ScanColors.PassGreenText,
    passBg = ScanColors.PassGreenSoft,
    amberFg = ScanColors.AmberWarnText,
    amberBg = ScanColors.AmberWarnSoft,
    amberBorder = Color(0xFFFDE68A),
    redFg = ScanColors.WrongRedText,
    redBg = ScanColors.WrongRedSoft,
    redBorder = Color(0xFFFCA5A5),
    purpleFg = ScanColors.SetPurple,
    purpleBg = ScanColors.SetPurpleSoft,
    blueFg = ScanColors.InfoBlueText,
    blueBg = ScanColors.InfoBlueSoft,
    blueBorder = Color(0xFFBAE6FD),
    tilePrintFg = ScanColors.TilePrintFg,
    tilePrintBg = ScanColors.TilePrintBg,
    tileAnalyticsBg = ScanColors.TileAnalyticsBg,
    tileOrgBg = ScanColors.TileOrgBg,
    tileTipsFg = ScanColors.TileTipsFg,
    tileTipsBg = ScanColors.TileTipsBg,
    medalGoldFg = ScanColors.MedalGoldFg,
    medalGoldBg = ScanColors.MedalGoldBg,
    medalSilverFg = ScanColors.MedalSilverFg,
    medalSilverBg = ScanColors.MedalSilverBg,
    medalBronzeFg = ScanColors.MedalBronzeFg,
    medalBronzeBg = ScanColors.MedalBronzeBg,
    waBgStart = Color(0xFFECFDF5),
    waBgEnd = Color(0xFFD1FAE5),
    waBorder = Color(0xFF86EFAC),
    waTitle = Color(0xFF064E3B),
    waSubtitle = Color(0xFF047857),
    waJoinBg = Color(0xFF16A34A),
    waJoinFg = Color.White,
    waChipBg = Color.White.copy(alpha = 0.78f),
    waChipBorder = Color(0xFFA7F3D0),
    waChipFg = Color(0xFF065F46)
)

private val DarkScanPalette = ScanPalette(
    isDark = true,
    headerStart = Color(0xFF061B15),
    headerEnd = Color(0xFF0E3328),
    headerMintAccent = ScanColors.HeaderMintAccent,
    promoSurface = Color(0xFF143025),
    promoBorder = Color(0xFF25503E),
    promoTitle = ScanColors.DarkOnSurface,
    promoSubtitle = Color(0xFF9ADBB8),
    promoCtaBg = ScanColors.DarkPrimary,
    promoCtaFg = ScanColors.DarkOnPrimary,
    segmentTrack = Color(0xFF1A2821),
    passFg = Color(0xFF6EE7B7),
    passBg = Color(0xFF113224),
    amberFg = Color(0xFFFCD34D),
    amberBg = Color(0xFF33250B),
    amberBorder = Color(0xFF6B4E16),
    redFg = Color(0xFFFCA5A5),
    redBg = Color(0xFF3B1517),
    redBorder = Color(0xFF7F1D1D),
    purpleFg = Color(0xFFDDD6FE),
    purpleBg = Color(0xFF2B1E4E),
    blueFg = Color(0xFF93C5FD),
    blueBg = Color(0xFF152946),
    blueBorder = Color(0xFF1E4976),
    tilePrintFg = Color(0xFF7DD3FC),
    tilePrintBg = Color(0xFF0F2B3D),
    tileAnalyticsBg = Color(0xFF113224),
    tileOrgBg = Color(0xFF33250B),
    tileTipsFg = Color(0xFF5EEAD4),
    tileTipsBg = Color(0xFF0E2F2C),
    medalGoldFg = Color(0xFFFCD34D),
    medalGoldBg = Color(0xFF382908),
    medalSilverFg = Color(0xFFCBD5E1),
    medalSilverBg = Color(0xFF24303B),
    medalBronzeFg = Color(0xFFFDBA74),
    medalBronzeBg = Color(0xFF3A2010),
    waBgStart = Color(0xFF0E2D22),
    waBgEnd = Color(0xFF133A2C),
    waBorder = Color(0xFF23664C),
    waTitle = Color(0xFFECFDF5),
    waSubtitle = Color(0xFF86EFAC),
    waJoinBg = Color(0xFF22C55E),
    waJoinFg = Color(0xFF052E16),
    waChipBg = Color(0xFF174233),
    waChipBorder = Color(0xFF2B6F56),
    waChipFg = Color(0xFFA7F3D0)
)

val LocalScanPalette = staticCompositionLocalOf { LightScanPalette }

object ScanTheme {
    val colors: ScanPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalScanPalette.current
}

object ScanSpacing {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 24.dp
    val Xxl = 32.dp
}

object ScanTouchTargets {
    val MinSize = 48.dp
    val Gap = 8.dp
}

val ScanShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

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
    tertiaryContainer = ScanColors.SetPurpleSoft,
    onTertiaryContainer = ScanColors.SetPurple,
    background = ScanColors.SageBackground,
    onBackground = ScanColors.InkText,
    surface = ScanColors.CardWhite,
    onSurface = ScanColors.InkText,
    surfaceVariant = ScanColors.SoftSurface,
    onSurfaceVariant = ScanColors.MutedText,
    outline = ScanColors.BorderSage,
    error = ScanColors.WrongRed,
    onError = Color.White,
    errorContainer = ScanColors.WrongRedSoft,
    onErrorContainer = ScanColors.WrongRedText
)

private val DarkColors = darkColorScheme(
    primary = ScanColors.DarkPrimary,
    onPrimary = ScanColors.DarkOnPrimary,
    primaryContainer = ScanColors.DarkPrimaryContainer,
    onPrimaryContainer = ScanColors.DarkOnSurface,
    secondary = ScanColors.DarkPrimary,
    onSecondary = ScanColors.DarkOnPrimary,
    secondaryContainer = ScanColors.DarkPrimaryContainer,
    onSecondaryContainer = ScanColors.DarkOnSurface,
    tertiary = Color(0xFFBBA3F2),
    onTertiary = Color(0xFF231147),
    tertiaryContainer = Color(0xFF2B1E4E),
    onTertiaryContainer = Color(0xFFDDD6FE),
    background = ScanColors.DarkBackground,
    onBackground = ScanColors.DarkOnSurface,
    surface = ScanColors.DarkSurface,
    onSurface = ScanColors.DarkOnSurface,
    surfaceVariant = ScanColors.DarkSurfaceVariant,
    onSurfaceVariant = ScanColors.DarkMuted,
    surfaceContainerLowest = Color(0xFF0A110E),
    surfaceContainerLow = Color(0xFF111B16),
    surfaceContainer = ScanColors.DarkSurface,
    surfaceContainerHigh = ScanColors.DarkSurfaceVariant,
    surfaceContainerHighest = Color(0xFF24372E),
    outline = ScanColors.DarkOutline,
    outlineVariant = Color(0xFF23352C),
    error = ScanColors.DarkError,
    onError = ScanColors.DarkOnError,
    errorContainer = Color(0xFF3B1517),
    onErrorContainer = Color(0xFFFCA5A5)
)

private fun buildScanTypography(ink: Color, muted: Color): Typography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        color = ink
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = ink
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = ink
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = ink
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        color = muted
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun ScanScoreTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val scheme = if (darkTheme) DarkColors else LightColors
    val palette = if (darkTheme) DarkScanPalette else LightScanPalette
    val typography = buildScanTypography(
        ink = scheme.onSurface,
        muted = scheme.onSurfaceVariant
    )
    CompositionLocalProvider(LocalScanPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            typography = typography,
            shapes = ScanShapes,
            content = content
        )
    }
}
