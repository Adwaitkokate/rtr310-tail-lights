package com.rtr310.taillights.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.rtr310.taillights.R

enum class AppThemePreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val bgObsidian: Color,
    val cardDark: Color,
    val cardElevated: Color,
    val cardBorder: Color,
    val primaryAccent: Color,
    val onPrimaryAccent: Color,
    val secondaryAccent: Color,
    val tertiaryAccent: Color
) {
    ARSENAL_RED(
        id = "arsenal_red",
        title = "Apache Red",
        subtitle = "TVS Racing Carbon",
        bgObsidian = Color(0xFF090A0D),
        cardDark = Color(0xFF121318),
        cardElevated = Color(0xFF1A1C23),
        cardBorder = Color(0xFF282B36),
        primaryAccent = Color(0xFFFF2438),
        onPrimaryAccent = Color(0xFFFFFFFF),
        secondaryAccent = Color(0xFF29C7FF),
        tertiaryAccent = Color(0xFFFF9100)
    ),
    FURY_YELLOW(
        id = "fury_yellow",
        title = "Fury Gold",
        subtitle = "RTR 310 Freestyler",
        bgObsidian = Color(0xFF0A0A0D),
        cardDark = Color(0xFF131317),
        cardElevated = Color(0xFF1B1C22),
        cardBorder = Color(0xFF292A33),
        primaryAccent = Color(0xFFFFD000),
        onPrimaryAccent = Color(0xFF0A0A0D),
        secondaryAccent = Color(0xFFFF4D4D),
        tertiaryAccent = Color(0xFF29C7FF)
    ),
    TFT_CYAN(
        id = "tft_cyan",
        title = "TFT HUD Cyan",
        subtitle = "Cluster Ice Mode",
        bgObsidian = Color(0xFF070B12),
        cardDark = Color(0xFF0E1522),
        cardElevated = Color(0xFF152033),
        cardBorder = Color(0xFF22334D),
        primaryAccent = Color(0xFF29C7FF),
        onPrimaryAccent = Color(0xFF061018),
        secondaryAccent = Color(0xFF00E676),
        tertiaryAccent = Color(0xFFFF3B5C)
    ),
    SEPANG_BLUE(
        id = "sepang_blue",
        title = "Sepang Blue",
        subtitle = "BTO Track Edition",
        bgObsidian = Color(0xFF080B14),
        cardDark = Color(0xFF101524),
        cardElevated = Color(0xFF182035),
        cardBorder = Color(0xFF253252),
        primaryAccent = Color(0xFF3B82F6),
        onPrimaryAccent = Color(0xFFFFFFFF),
        secondaryAccent = Color(0xFF29C7FF),
        tertiaryAccent = Color(0xFFFF2438)
    ),
    TRACK_VOLT(
        id = "track_volt",
        title = "Track Acid",
        subtitle = "Pit-Lane Hi-Vis",
        bgObsidian = Color(0xFF0A0B0D),
        cardDark = Color(0xFF121419),
        cardElevated = Color(0xFF191C24),
        cardBorder = Color(0xFF252A34),
        primaryAccent = Color(0xFFC6FF00),
        onPrimaryAccent = Color(0xFF0A0B0D),
        secondaryAccent = Color(0xFF29C7FF),
        tertiaryAccent = Color(0xFFFF3B5C)
    ),
    PHANTOM_MONO(
        id = "phantom_mono",
        title = "Stealth Silver",
        subtitle = "Monochrome Titanium",
        bgObsidian = Color(0xFF090A0C),
        cardDark = Color(0xFF111216),
        cardElevated = Color(0xFF191B20),
        cardBorder = Color(0xFF282B33),
        primaryAccent = Color(0xFFE2E8F0),
        onPrimaryAccent = Color(0xFF090A0C),
        secondaryAccent = Color(0xFF38BDF8),
        tertiaryAccent = Color(0xFFFF3B5C)
    );

    companion object {
        fun fromId(id: String?): AppThemePreset =
            entries.firstOrNull { it.id == id } ?: ARSENAL_RED
    }
}

object AppColors {
    var activeTheme by mutableStateOf(AppThemePreset.ARSENAL_RED)
        private set

    fun applyTheme(preset: AppThemePreset) {
        activeTheme = preset
    }

    // Dynamic palette properties backed by Compose Snapshot state
    val BgObsidian: Color get() = activeTheme.bgObsidian
    val CardDark: Color get() = activeTheme.cardDark
    val CardElevated: Color get() = activeTheme.cardElevated
    val CardBorder: Color get() = activeTheme.cardBorder
    val PrimaryAccent: Color get() = activeTheme.primaryAccent
    val OnPrimaryAccent: Color get() = activeTheme.onPrimaryAccent
    val SecondaryAccent: Color get() = activeTheme.secondaryAccent

    // Semantic aliases preserved for existing components so every screen updates live
    val VoltLime: Color get() = activeTheme.primaryAccent
    val OnVolt: Color get() = activeTheme.onPrimaryAccent
    val NeonCyan: Color get() = activeTheme.secondaryAccent
    val RaceAccent: Color get() = activeTheme.tertiaryAccent
    val ElectricPurple: Color get() = activeTheme.primaryAccent
    val NeonMagenta: Color get() = activeTheme.tertiaryAccent

    // Fixed safety & telemetry status colors (unchanged across themes for signal clarity)
    val RacingRed     = Color(0xFFFF2438) // Brake / Alert red
    val MotoAmber     = Color(0xFFFF9100) // OEM indicator / hazard amber
    val Emerald       = Color(0xFF00E676) // Connected / Safe green
    val TextPrimary   = Color(0xFFF3F6FA)
    val TextSecondary = Color(0xFF8C96A8)
}

object AppFonts {
    val DisplayItalic = FontFamily(
        Font(R.font.chakra_petch_bold_italic, FontWeight.Bold, FontStyle.Italic)
    )
    val DisplayBold = FontFamily(
        Font(R.font.oxanium_semibold, FontWeight.SemiBold),
        Font(R.font.oxanium_bold, FontWeight.Bold),
        Font(R.font.oxanium_extrabold, FontWeight.ExtraBold)
    )
    val UiSans = FontFamily(
        Font(R.font.plus_jakarta_regular, FontWeight.Normal),
        Font(R.font.plus_jakarta_medium, FontWeight.Medium),
        Font(R.font.plus_jakarta_semibold, FontWeight.SemiBold),
        Font(R.font.plus_jakarta_bold, FontWeight.Bold)
    )
    val TelemetryMono = FontFamily(
        Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
        Font(R.font.jetbrains_mono_bold, FontWeight.Bold)
    )

    // Semantic aliases preserved cleanly
    val TechHeading = DisplayBold
    val TechBody = UiSans
}

private val AppTypography = Typography(
    displayLarge   = TextStyle(fontFamily = AppFonts.DisplayBold, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, letterSpacing = (-0.4).sp),
    displayMedium  = TextStyle(fontFamily = AppFonts.DisplayBold, fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = (-0.2).sp),
    displaySmall   = TextStyle(fontFamily = AppFonts.DisplayBold, fontWeight = FontWeight.Bold, fontSize = 22.sp),
    headlineLarge  = TextStyle(fontFamily = AppFonts.DisplayBold, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = 0.2.sp),
    headlineMedium = TextStyle(fontFamily = AppFonts.DisplayBold, fontWeight = FontWeight.Bold, fontSize = 18.sp, letterSpacing = 0.2.sp),
    headlineSmall  = TextStyle(fontFamily = AppFonts.DisplayBold, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = 0.2.sp),
    titleLarge     = TextStyle(fontFamily = AppFonts.DisplayBold, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = 0.2.sp),
    titleMedium    = TextStyle(fontFamily = AppFonts.DisplayBold, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.2.sp),
    titleSmall     = TextStyle(fontFamily = AppFonts.UiSans, fontWeight = FontWeight.Bold, fontSize = 13.sp),
    bodyLarge      = TextStyle(fontFamily = AppFonts.UiSans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 19.sp),
    bodyMedium     = TextStyle(fontFamily = AppFonts.UiSans, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
    bodySmall      = TextStyle(fontFamily = AppFonts.UiSans, fontWeight = FontWeight.Normal, fontSize = 11.sp, lineHeight = 15.sp),
    labelLarge     = TextStyle(fontFamily = AppFonts.DisplayBold, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 0.4.sp),
    labelMedium    = TextStyle(fontFamily = AppFonts.DisplayBold, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.4.sp),
    labelSmall     = TextStyle(fontFamily = AppFonts.UiSans, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, letterSpacing = 0.3.sp)
)

@Composable
fun RTR310Theme(
    theme: AppThemePreset = AppColors.activeTheme,
    content: @Composable () -> Unit
) {
    val colorScheme = darkColorScheme(
        primary = theme.primaryAccent,
        onPrimary = theme.onPrimaryAccent,
        secondary = theme.secondaryAccent,
        onSecondary = theme.onPrimaryAccent,
        tertiary = theme.tertiaryAccent,
        background = theme.bgObsidian,
        onBackground = AppColors.TextPrimary,
        surface = theme.cardDark,
        onSurface = AppColors.TextPrimary,
        surfaceVariant = theme.cardElevated,
        onSurfaceVariant = AppColors.TextSecondary,
        error = AppColors.RacingRed
    )
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        content = content
    )
}
