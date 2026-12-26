package com.elvora.farmmanager.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Elvora Farm Manager — Dark Charcoal & Deep Forest Green Palette
object ElvoraColors {
    val CharcoalBg = Color(0xFF101312)
    val SurfaceCard = Color(0xFF181D1B)
    val SurfaceElevated = Color(0xFF202623)
    val SurfaceHigh = Color(0xFF28302C)
    val BorderSubtle = Color(0xFF2B3430)

    val ForestPrimary = Color(0xFF1F6E43)
    val ForestBright = Color(0xFF35B870)
    val ForestSoft = Color(0xFF144229)
    val ForestGlow = Color(0xFF9EE8BF)

    val TextPrimary = Color(0xFFEDF3EF)
    val TextSecondary = Color(0xFF9AA8A1)
    val TextMuted = Color(0xFF6B7871)

    val AmberWarning = Color(0xFFE3A63B)
    val AmberContainer = Color(0xFF382A12)
    val RedAlert = Color(0xFFE05D5A)
    val RedContainer = Color(0xFF3A1A1A)
    val BlueInfo = Color(0xFF59A8EB)
    val BlueContainer = Color(0xFF13293A)
}

private val ElvoraDarkColorScheme = darkColorScheme(
    primary = ElvoraColors.ForestBright,
    onPrimary = Color(0xFF042111),
    primaryContainer = ElvoraColors.ForestSoft,
    onPrimaryContainer = ElvoraColors.ForestGlow,
    secondary = ElvoraColors.ForestPrimary,
    onSecondary = Color.White,
    secondaryContainer = ElvoraColors.SurfaceHigh,
    onSecondaryContainer = ElvoraColors.TextPrimary,
    tertiary = ElvoraColors.AmberWarning,
    onTertiary = Color(0xFF261900),
    tertiaryContainer = ElvoraColors.AmberContainer,
    onTertiaryContainer = Color(0xFFFBE0A8),
    background = ElvoraColors.CharcoalBg,
    onBackground = ElvoraColors.TextPrimary,
    surface = ElvoraColors.SurfaceCard,
    onSurface = ElvoraColors.TextPrimary,
    surfaceVariant = ElvoraColors.SurfaceElevated,
    onSurfaceVariant = ElvoraColors.TextSecondary,
    surfaceContainerLowest = ElvoraColors.CharcoalBg,
    surfaceContainerLow = ElvoraColors.SurfaceCard,
    surfaceContainer = ElvoraColors.SurfaceElevated,
    surfaceContainerHigh = ElvoraColors.SurfaceHigh,
    surfaceContainerHighest = Color(0xFF313B36),
    outline = ElvoraColors.BorderSubtle,
    outlineVariant = Color(0xFF222A26),
    error = ElvoraColors.RedAlert,
    onError = Color.White,
    errorContainer = ElvoraColors.RedContainer,
    onErrorContainer = Color(0xFFF8B8B6),
)

private val ElvoraTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontFeatureSettings = "tnum",
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.3.sp,
    ),
)

@Composable
fun ElvoraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ElvoraDarkColorScheme,
        typography = ElvoraTypography,
        content = content,
    )
}
