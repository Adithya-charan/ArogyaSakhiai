package com.hc05.companion.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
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
 * One place to swap the typefaces. DESIGN.md asks for Baloo 2 (headings) and Noto Sans (body);
 * those font files are not in the project yet, so the phone's own sans-serif is used.
 */
object HcFonts {
    val Heading: FontFamily = FontFamily.SansSerif
    val Body: FontFamily = FontFamily.SansSerif
}

object HcSpacing {
    val xxs = 4.dp
    val xs = 6.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
}

object HcRadius {
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val pill = 999.dp
}

@Immutable
data class HcColorPalette(
    val isDark: Boolean,
    val Background: Color,
    val Surface: Color,
    val SurfaceSubtle: Color,
    val SurfaceMuted: Color,
    val Border: Color,
    val BorderStrong: Color,
    val ForestGreen: Color,
    val Primary: Color,
    val PrimaryDark: Color,
    val PrimaryContainer: Color,
    val PrimaryBorder: Color,
    val OnPrimary: Color,
    val TextPrimary: Color,
    val TextSecondary: Color,
    val TextTertiary: Color,
    val Urgent: Color,
    val UrgentContainer: Color,
    val UrgentBorder: Color,
    val Warning: Color,
    val WarningContainer: Color,
    val WarningBorder: Color,
    val Success: Color,
    val SuccessContainer: Color,
    val OfflinePillBg: Color,
    val OfflinePillText: Color,
    val Message: Color,
    val MessageContainer: Color,
    val EmergencyWash: Color,
    val DoctorWash: Color,
    val OutboxWash: Color
)

// Colour names and values follow DESIGN.md section 3: each colour has one meaning.
val LightHcPalette = HcColorPalette(
    isDark = false,
    Background = Color(0xFFF6F3EC),      // Cream
    Surface = Color(0xFFFFFFFF),
    SurfaceSubtle = Color(0xFFF1EDE3),
    SurfaceMuted = Color(0xFFE6E0D3),
    Border = Color(0xFFE6E0D3),          // Line
    BorderStrong = Color(0xFFCFC7B5),
    ForestGreen = Color(0xFF04342C),
    Primary = Color(0xFF0F6E56),         // Leaf green
    PrimaryDark = Color(0xFF04342C),
    PrimaryContainer = Color(0xFFE3F1EB),
    PrimaryBorder = Color(0xFFBFDCCF),
    OnPrimary = Color(0xFFFFFFFF),
    TextPrimary = Color(0xFF1E2925),     // Ink
    TextSecondary = Color(0xFF55625D),   // Grey text
    TextTertiary = Color(0xFF55625D),    // No lighter grey: it must read in sunlight
    Urgent = Color(0xFFB42318),          // Danger only
    UrgentContainer = Color(0xFFFDECEA),
    UrgentBorder = Color(0xFFF4C7C3),
    Warning = Color(0xFF8A5300),
    WarningContainer = Color(0xFFFDF3DC),
    WarningBorder = Color(0xFFEDD9A8),
    Success = Color(0xFF0F6E56),
    SuccessContainer = Color(0xFFE3F1EB),
    OfflinePillBg = Color(0xFFFFFFFF),
    OfflinePillText = Color(0xFF55625D),
    Message = Color(0xFF3C3489),         // Messages and SMS only
    MessageContainer = Color(0xFFE8E6F7),
    EmergencyWash = Color(0xFFFFF7F5),
    DoctorWash = Color(0xFFFDF6E7),
    OutboxWash = Color(0xFFF4F3FB)
)

val DarkHcPalette = HcColorPalette(
    isDark = true,
    Background = Color(0xFF0C120F),
    Surface = Color(0xFF141D19),
    SurfaceSubtle = Color(0xFF1B2721),
    SurfaceMuted = Color(0xFF24332C),
    Border = Color(0xFF24312A),
    BorderStrong = Color(0xFF36483E),
    ForestGreen = Color(0xFF184A3C),
    Primary = Color(0xFF53B891),
    PrimaryDark = Color(0xFFCBEADF),
    PrimaryContainer = Color(0xFF17362A),
    PrimaryBorder = Color(0xFF285845),
    OnPrimary = Color(0xFF071A13),
    TextPrimary = Color(0xFFEDF2EE),
    TextSecondary = Color(0xFFACC0B5),
    TextTertiary = Color(0xFF9DB1A6),
    Urgent = Color(0xFFEF6C64),
    UrgentContainer = Color(0xFF341816),
    UrgentBorder = Color(0xFF612B27),
    Warning = Color(0xFFE5AA5C),
    WarningContainer = Color(0xFF2D2212),
    WarningBorder = Color(0xFF543E1F),
    Success = Color(0xFF53B891),
    SuccessContainer = Color(0xFF17362A),
    OfflinePillBg = Color(0xFF1B2721),
    OfflinePillText = Color(0xFFD0DCD6),
    Message = Color(0xFFB3ACF0),
    MessageContainer = Color(0xFF25214A),
    EmergencyWash = Color(0xFF1A0F0E),
    DoctorWash = Color(0xFF1B160C),
    OutboxWash = Color(0xFF100F1C)
)

val LocalHcColors = staticCompositionLocalOf { LightHcPalette }

object HcColors {
    val current: HcColorPalette
        @Composable @ReadOnlyComposable get() = LocalHcColors.current

    val Background: Color @Composable @ReadOnlyComposable get() = current.Background
    val Surface: Color @Composable @ReadOnlyComposable get() = current.Surface
    val SurfaceSubtle: Color @Composable @ReadOnlyComposable get() = current.SurfaceSubtle
    val SurfaceMuted: Color @Composable @ReadOnlyComposable get() = current.SurfaceMuted
    val Border: Color @Composable @ReadOnlyComposable get() = current.Border
    val BorderStrong: Color @Composable @ReadOnlyComposable get() = current.BorderStrong
    val ForestGreen: Color @Composable @ReadOnlyComposable get() = current.ForestGreen
    val Primary: Color @Composable @ReadOnlyComposable get() = current.Primary
    val PrimaryDark: Color @Composable @ReadOnlyComposable get() = current.PrimaryDark
    val PrimaryContainer: Color @Composable @ReadOnlyComposable get() = current.PrimaryContainer
    val PrimaryBorder: Color @Composable @ReadOnlyComposable get() = current.PrimaryBorder
    val OnPrimary: Color @Composable @ReadOnlyComposable get() = current.OnPrimary
    val TextPrimary: Color @Composable @ReadOnlyComposable get() = current.TextPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = current.TextSecondary
    val TextTertiary: Color @Composable @ReadOnlyComposable get() = current.TextTertiary
    val Urgent: Color @Composable @ReadOnlyComposable get() = current.Urgent
    val UrgentContainer: Color @Composable @ReadOnlyComposable get() = current.UrgentContainer
    val UrgentBorder: Color @Composable @ReadOnlyComposable get() = current.UrgentBorder
    val Warning: Color @Composable @ReadOnlyComposable get() = current.Warning
    val WarningContainer: Color @Composable @ReadOnlyComposable get() = current.WarningContainer
    val WarningBorder: Color @Composable @ReadOnlyComposable get() = current.WarningBorder
    val Success: Color @Composable @ReadOnlyComposable get() = current.Success
    val SuccessContainer: Color @Composable @ReadOnlyComposable get() = current.SuccessContainer
    val OfflinePillBg: Color @Composable @ReadOnlyComposable get() = current.OfflinePillBg
    val OfflinePillText: Color @Composable @ReadOnlyComposable get() = current.OfflinePillText
    val Message: Color @Composable @ReadOnlyComposable get() = current.Message
    val MessageContainer: Color @Composable @ReadOnlyComposable get() = current.MessageContainer
    val EmergencyWash: Color @Composable @ReadOnlyComposable get() = current.EmergencyWash
    val DoctorWash: Color @Composable @ReadOnlyComposable get() = current.DoctorWash
    val OutboxWash: Color @Composable @ReadOnlyComposable get() = current.OutboxWash
}

private fun hcMaterialLightScheme(p: HcColorPalette) = lightColorScheme(
    primary = p.Primary,
    onPrimary = p.OnPrimary,
    primaryContainer = p.PrimaryContainer,
    onPrimaryContainer = p.PrimaryDark,
    secondary = p.ForestGreen,
    onSecondary = Color.White,
    secondaryContainer = p.SurfaceSubtle,
    onSecondaryContainer = p.TextPrimary,
    background = p.Background,
    onBackground = p.TextPrimary,
    surface = p.Surface,
    onSurface = p.TextPrimary,
    surfaceVariant = p.SurfaceSubtle,
    onSurfaceVariant = p.TextSecondary,
    outline = p.TextTertiary,
    outlineVariant = p.Border,
    // Left unset these are Material's lavender greys, seen on switches, pickers and sheets.
    surfaceContainerLowest = p.Surface,
    surfaceContainerLow = p.Surface,
    surfaceContainer = p.Surface,
    surfaceContainerHigh = p.Surface,
    surfaceContainerHighest = p.SurfaceMuted,
    error = p.Urgent,
    onError = Color.White,
    errorContainer = p.UrgentContainer,
    onErrorContainer = p.Urgent
)

private fun hcMaterialDarkScheme(p: HcColorPalette) = darkColorScheme(
    primary = p.Primary,
    onPrimary = p.OnPrimary,
    primaryContainer = p.PrimaryContainer,
    onPrimaryContainer = p.PrimaryDark,
    secondary = p.ForestGreen,
    onSecondary = Color.White,
    secondaryContainer = p.SurfaceSubtle,
    onSecondaryContainer = p.TextPrimary,
    background = p.Background,
    onBackground = p.TextPrimary,
    surface = p.Surface,
    onSurface = p.TextPrimary,
    surfaceVariant = p.SurfaceSubtle,
    onSurfaceVariant = p.TextSecondary,
    outline = p.TextTertiary,
    outlineVariant = p.Border,
    // Left unset these are Material's lavender greys, seen on switches, pickers and sheets.
    surfaceContainerLowest = p.Surface,
    surfaceContainerLow = p.Surface,
    surfaceContainer = p.Surface,
    surfaceContainerHigh = p.Surface,
    surfaceContainerHighest = p.SurfaceMuted,
    error = p.Urgent,
    onError = p.OnPrimary,
    errorContainer = p.UrgentContainer,
    onErrorContainer = p.Urgent
)

private fun hcTypography(p: HcColorPalette) = Typography(
    displayLarge = TextStyle(
        fontFamily = HcFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 42.sp,
        lineHeight = 50.sp,
        color = p.TextPrimary
    ),
    headlineLarge = TextStyle(
        fontFamily = HcFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 38.sp,
        color = p.TextPrimary
    ),
    headlineMedium = TextStyle(
        fontFamily = HcFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        color = p.TextPrimary
    ),
    headlineSmall = TextStyle(
        fontFamily = HcFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 30.sp,
        color = p.TextPrimary
    ),
    titleLarge = TextStyle(
        fontFamily = HcFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 26.sp,
        color = p.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = HcFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 24.sp,
        color = p.TextPrimary
    ),
    titleSmall = TextStyle(
        fontFamily = HcFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = p.TextPrimary
    ),
    bodyLarge = TextStyle(
        fontFamily = HcFonts.Body,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 26.sp,
        color = p.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = HcFonts.Body,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 24.sp,
        color = p.TextSecondary
    ),
    bodySmall = TextStyle(
        fontFamily = HcFonts.Body,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 20.sp,
        color = p.TextSecondary
    ),
    labelLarge = TextStyle(
        fontFamily = HcFonts.Body,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        color = p.TextPrimary
    ),
    labelMedium = TextStyle(
        fontFamily = HcFonts.Body,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = p.TextSecondary
    ),
    labelSmall = TextStyle(
        fontFamily = HcFonts.Body,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = p.TextSecondary
    )
)

val HcShapes = Shapes(
    small = RoundedCornerShape(HcRadius.xs),
    medium = RoundedCornerShape(HcRadius.md),
    large = RoundedCornerShape(HcRadius.lg)
)

@Composable
fun HcTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkHcPalette else LightHcPalette
    val colorScheme = if (darkTheme) hcMaterialDarkScheme(palette) else hcMaterialLightScheme(palette)

    CompositionLocalProvider(
        LocalHcColors provides palette,
        LocalHcReducedMotion provides reduceMotion
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = hcTypography(palette),
            shapes = HcShapes,
            content = content
        )
    }
}
