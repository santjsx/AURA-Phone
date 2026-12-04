package com.aura.phone.core.designsystem.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class ThemeMode(val label: String) {
    VICE_CITY("Vice City After Dark");

    companion object {
        fun fromPersisted(@Suppress("UNUSED_PARAMETER") raw: String?): ThemeMode = VICE_CITY
    }
}

/**
 * Restrained Vice City After Dark color system for Line.
 *
 * Designed by subtraction: ~85% quiet neutral plum & midnight surfaces (`#201723`,
 * `#2C2231`, `#352839`), ~10% deliberate typography & muted tonal hierarchy (`#F8EFF6`,
 * `#BDAABD`, `#A997AF`), and ~5% purposeful rose/lavender/peach/mint semantic accents
 * with ultra-subtle neutral white separators instead of decorative colored borders.
 */
object ViceColors {
    // 1. Neutral Plum & Midnight Surfaces (~85%)
    val TopPlumWash = Color(0xFF261A29)
    val PrimaryCanvas = Color(0xFF201723)
    val MidnightPlum = Color(0xFF18101C)
    val DeepAubergine = Color(0xFF231827)
    val MidnightInk = Color(0xFF18101C)
    val AmoledBlack = Color(0xFF18101C)

    val PrimarySurface = Color(0xFF2C2231)
    val SecondarySurface = Color(0xFF352839)
    val ElevatedSurface = Color(0xFF352839)
    val InteractiveSurface = Color(0xFF413247)
    val HoverSurface = Color(0xFF4C3B53)
    val NavBarSurface = Color(0xFF2A202F)
    val KeypadSurface = Color(0xFF2C2231)

    // 2. Whisper-Thin Separators & Meaningful Boundary Strokes Only
    val PanelTopSheen = Color(0x14FFFFFF)
    val TopInsetHighlight = Color(0x10FFFFFF)
    val HairlineSeparator = Color(0x14FFFFFF) // ~8% white
    val PanelTealBorder = Color(0x10FFFFFF)   // ~6% white subtle boundary
    val SubtleOutline = Color(0x14FFFFFF)     // ~8% white separator
    val NavAquaBorder = Color(0x10FFFFFF)     // ~6% white
    val ActiveAquaBorder = Color(0x47E99DBF)  // Selected/focus highlight only
    val OrchidBorder = Color(0x42E99DBF)      // Selected/focus highlight only
    val PlumHairline = Color(0xFF3A2D40)

    // 3. Typographic & Ink Hierarchy (~10%)
    val PrimaryText = Color(0xFFF8EFF6)
    val CreamWhite = Color(0xFFF8EFF6)
    val CharacterPink = Color(0xFFE99DBF)     // Restrained primary rose accent
    val SecondaryText = Color(0xFFBDAABD)
    val MutedText = Color(0xFFA997AF)         // Metadata & timestamps
    val DisabledText = Color(0xFF7B6982)
    val InkOnPearl = Color(0xFFF8EFF6)        // Ink on tonal active pill

    // 4. Restrained Sunset & Tonal Accents (~5%)
    val SelectedPearl = Color(0xFF3A2D40)     // Soft localized active surface (non-glare)
    val OceanAqua = Color(0xFF79CBB4)         // Muted ocean mint
    val OceanTeal = Color(0xFF79CBB4)
    val DeepTwilightIndigo = Color(0xFF251E38)
    val SunsetViolet = Color(0xFF6B5B9A)
    val TwilightViolet = Color(0xFFB5A0E8)    // Muted twilight lavender
    val Orchid = Color(0xFFD689B3)            // Dusty rose orchid
    val BougainvilleaMagenta = Color(0xFFD689B3)
    val FlamingoPink = Color(0xFFE99DBF)
    val DuskRose = Color(0xFFE99DBF)
    val SunsetPeach = Color(0xFFE8AD91)       // Restrained sunset peach
    val CoralRose = Color(0xFFF47A88)

    // 5. Semantic Call-Type Colors (paired with distinct icons for accessibility)
    val MissedCallRed = Color(0xFFF47A88)
    val OutgoingLavender = Color(0xFFB5A0E8)
    val IncomingMint = Color(0xFF79CBB4)
    val DeclinedAmber = Color(0xFFE8AD91)
    val BlockedMauve = Color(0xFFB994AA)
    val FailedCoral = Color(0xFFE38D7B)
    val ConfirmedSpamRed = Color(0xFFF26377)

    // 6. Primary Telephony Actions
    val AnswerCallGreen = Color(0xFF2B8F63)
    val AnswerCallMintHighlight = Color(0xFF79CBB4)
    val EndCallRed = Color(0xFFD94356)
    val SuccessMint = Color(0xFF79CBB4)
    val WarningAmber = Color(0xFFE8AD91)
    val SpeakerLavender = Color(0xFFB5A0E8)
    val MuteRose = Color(0xFFE99DBF)
    val BluetoothCyan = Color(0xFF79CBB4)
}

data class AuraPalette(
    val isDark: Boolean,
    val background: Color,
    val callBackground: Color,
    val canvasTop: Color,
    val deepSurface: Color,
    val primarySurface: Color,
    val avatarBackground: Color = ViceColors.SecondarySurface,
    val secondarySurface: Color,
    val elevatedSurface: Color,
    val interactiveSurface: Color,
    val bottomSheet: Color,
    val floatingNav: Color,
    val selectedNav: Color,
    val selectedNavText: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val tertiaryText: Color,
    val subtleOutline: Color,
    val panelBorder: Color,
    val navBorder: Color,
    val orchidBorder: Color,
    val accentViolet: Color,
    val accentOrchid: Color,
    val accentPeach: Color,
    val accentCoral: Color,
    val characterPink: Color,
    val oceanAqua: Color,
    val callGreen: Color,
    val endCallRed: Color,
    val missedCallRed: Color,
    val outgoingLavender: Color,
    val incomingMint: Color,
    val declinedAmber: Color,
    val blockedMauve: Color,
    val failedCoral: Color,
    val confirmedSpamRed: Color,
    val holdAmber: Color,
    val successGreen: Color,
    val speakerLavender: Color,
    val muteRose: Color,
    val bluetoothCyan: Color
)

val ViceCitySignaturePalette = AuraPalette(
    isDark = true,
    background = ViceColors.PrimaryCanvas,
    callBackground = ViceColors.MidnightPlum,
    canvasTop = ViceColors.TopPlumWash,
    deepSurface = ViceColors.DeepAubergine,
    primarySurface = ViceColors.PrimarySurface,
    avatarBackground = ViceColors.SecondarySurface,
    secondarySurface = ViceColors.SecondarySurface,
    elevatedSurface = ViceColors.ElevatedSurface,
    interactiveSurface = ViceColors.InteractiveSurface,
    bottomSheet = ViceColors.PrimaryCanvas,
    floatingNav = ViceColors.NavBarSurface,
    selectedNav = ViceColors.SelectedPearl,
    selectedNavText = ViceColors.InkOnPearl,
    primaryText = ViceColors.PrimaryText,
    secondaryText = ViceColors.SecondaryText,
    tertiaryText = ViceColors.MutedText,
    subtleOutline = ViceColors.SubtleOutline,
    panelBorder = ViceColors.PanelTealBorder,
    navBorder = ViceColors.NavAquaBorder,
    orchidBorder = ViceColors.OrchidBorder,
    accentViolet = ViceColors.TwilightViolet,
    accentOrchid = ViceColors.Orchid,
    accentPeach = ViceColors.SunsetPeach,
    accentCoral = ViceColors.FlamingoPink,
    characterPink = ViceColors.CharacterPink,
    oceanAqua = ViceColors.OceanAqua,
    callGreen = ViceColors.AnswerCallGreen,
    endCallRed = ViceColors.EndCallRed,
    missedCallRed = ViceColors.MissedCallRed,
    outgoingLavender = ViceColors.OutgoingLavender,
    incomingMint = ViceColors.IncomingMint,
    declinedAmber = ViceColors.DeclinedAmber,
    blockedMauve = ViceColors.BlockedMauve,
    failedCoral = ViceColors.FailedCoral,
    confirmedSpamRed = ViceColors.ConfirmedSpamRed,
    holdAmber = ViceColors.WarningAmber,
    successGreen = ViceColors.SuccessMint,
    speakerLavender = ViceColors.SpeakerLavender,
    muteRose = ViceColors.MuteRose,
    bluetoothCyan = ViceColors.BluetoothCyan
)

val AmoledDarkPalette = ViceCitySignaturePalette

val LocalAuraPalette = staticCompositionLocalOf { ViceCitySignaturePalette }

val AuraMidnight = ViceColors.MidnightPlum
val AuraDeepNavy = ViceColors.DeepAubergine
val AuraTwilightIndigo = ViceColors.PrimarySurface
val AuraSurfaceCobalt = ViceColors.ElevatedSurface
val AuraBorderSlate = ViceColors.PlumHairline
val AuraElectricAzure = ViceColors.TwilightViolet
val AuraCyanShimmer = ViceColors.SunsetPeach
val AuraMist = ViceColors.SecondaryText
val AuraIce = ViceColors.PrimaryText
val AuraCloud = ViceColors.CreamWhite
val AuraCoral = ViceColors.CoralRose
val AuraSemanticGreen = ViceColors.AnswerCallGreen
val AuraSemanticRed = ViceColors.EndCallRed
val AuraSemanticAmber = ViceColors.WarningAmber
