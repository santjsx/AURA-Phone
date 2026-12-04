package com.aura.phone.core.designsystem.theme

import android.content.Context
import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.aura.phone.R

/**
 * Bundled Manrope typeface aligned with `santhoshh.xyz` (SIL OFL 1.1) and paired
 * with platform sans fallback for full Unicode script coverage.
 *
 * Calibrated around four restraint-driven primary hierarchy levels:
 * - Screen titles: 28–30sp Medium (-0.6sp tracking)
 * - Contact names: 16sp Normal/Medium
 * - Controls & section labels: 13–14sp Medium
 * - Metadata: 12–13sp Normal
 */
val ManropeDisplayFamily: FontFamily = FontFamily(
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_bold, FontWeight.Bold),
    Font(DeviceFontFamilyName("sans-serif"), FontWeight.Normal)
)

val ManropeSansFamily: FontFamily = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
    Font(DeviceFontFamilyName("sans-serif"), FontWeight.Normal)
)

val EditorialSerifFamily: FontFamily = ManropeDisplayFamily
val NeutralSansFamily: FontFamily = ManropeSansFamily

fun preloadAuraFonts(@Suppress("UNUSED_PARAMETER") context: Context) {
    // Local Manrope TTF assets load synchronously without network roundtrips.
}

@Suppress("DEPRECATION")
val AuraPlatformTextStyle = PlatformTextStyle(
    includeFontPadding = false
)

val AuraTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = ManropeDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 36.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.8).sp,
        platformStyle = AuraPlatformTextStyle
    ),
    displayMedium = TextStyle(
        fontFamily = ManropeDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.6).sp,
        platformStyle = AuraPlatformTextStyle
    ),
    headlineLarge = TextStyle(
        fontFamily = ManropeDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp,
        platformStyle = AuraPlatformTextStyle
    ),
    headlineMedium = TextStyle(
        fontFamily = ManropeDisplayFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp,
        platformStyle = AuraPlatformTextStyle
    ),
    titleLarge = TextStyle(
        fontFamily = ManropeSansFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp,
        platformStyle = AuraPlatformTextStyle
    ),
    titleMedium = TextStyle(
        fontFamily = ManropeSansFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp,
        platformStyle = AuraPlatformTextStyle
    ),
    bodyLarge = TextStyle(
        fontFamily = ManropeSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        platformStyle = AuraPlatformTextStyle
    ),
    bodyMedium = TextStyle(
        fontFamily = ManropeSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        platformStyle = AuraPlatformTextStyle
    ),
    labelLarge = TextStyle(
        fontFamily = ManropeSansFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
        platformStyle = AuraPlatformTextStyle
    ),
    labelMedium = TextStyle(
        fontFamily = ManropeSansFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        platformStyle = AuraPlatformTextStyle
    )
)
