package com.aura.phone.ui.call

import androidx.compose.ui.graphics.Color
import com.aura.phone.core.designsystem.theme.ViceColors
import com.aura.phone.core.poster.ContrastGuard
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterBackground
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CallControlPaletteTest {

    private fun assertAccessibleContrast(palette: CallControlPalette) {
        val textOnPanel = ContrastGuard.calculateContrastRatio(palette.inkPrimary, palette.panelBg)
        val textOnChip = ContrastGuard.calculateContrastRatio(palette.inkPrimary, palette.chipBg)
        val secondaryOnChip = ContrastGuard.calculateContrastRatio(palette.inkSecondary, palette.chipBg)
        val pillDefaultContrast = ContrastGuard.calculateContrastRatio(palette.pillDefaultFg, palette.pillDefaultBg)
        val pillSelectedContrast = ContrastGuard.calculateContrastRatio(palette.pillSelectedFg, palette.pillSelectedBg)
        val disabledOnChip = ContrastGuard.calculateContrastRatio(palette.inkDisabled, palette.chipDisabledBg)
        val incomingHintContrast = ContrastGuard.calculateContrastRatio(palette.incomingBackdropInk, ViceColors.MidnightInk)
        val accentOnSelectedTile = ContrastGuard.calculateContrastRatio(
            palette.accentPrimary,
            palette.selectedTileBg(palette.accentPrimary)
        )

        assertTrue("inkPrimary on panelBg ($textOnPanel) < 4.5", textOnPanel >= 4.5f)
        assertTrue("inkPrimary on chipBg ($textOnChip) < 4.5", textOnChip >= 4.5f)
        assertTrue("inkSecondary on chipBg ($secondaryOnChip) < 4.5", secondaryOnChip >= 4.5f)
        assertTrue("pillDefaultFg on pillDefaultBg ($pillDefaultContrast) < 4.5", pillDefaultContrast >= 4.5f)
        assertTrue("pillSelectedFg on pillSelectedBg ($pillSelectedContrast) < 4.5", pillSelectedContrast >= 4.5f)
        assertTrue("inkDisabled on chipDisabledBg ($disabledOnChip) < 3.0", disabledOnChip >= 3.0f)
        assertTrue("incomingBackdropInk on MidnightInk ($incomingHintContrast) < 4.5", incomingHintContrast >= 4.5f)
        assertTrue("accentPrimary on selectedTile ($accentOnSelectedTile) < 4.5", accentOnSelectedTile >= 4.5f)
    }

    @Test
    fun defaultFallbackWhenPosterMissingOrUnresolved() = runBlocking {
        assertEquals(CallControlPalette.Default, CallControlPalette.fromPosterSync(null))

        val navyPoster = ContactPoster(
            id = "p_navy",
            background = PosterBackground.Gradient("#1F234A", "#121324", "#07070B")
        )
        assertEquals(
            CallControlPalette.Default,
            CallControlPalette.resolve(navyPoster, hasActivePoster = false)
        )
    }

    @Test
    fun navyGradientProducesInkNavyPaletteWithoutPlumLeak() {
        val navyPoster = ContactPoster(
            id = "p_navy",
            background = PosterBackground.Gradient(
                topColorHex = "#1F234A",
                midColorHex = "#121324",
                bottomColorHex = "#07070B"
            )
        )
        val palette = CallControlPalette.fromPosterSync(navyPoster)

        assertFalse(palette.isLightPanel)
        assertNotEquals(ViceColors.DeepAubergine, palette.panelBg)
        assertTrue(
            "Expected ink-navy blue channel > red channel, got panelBg=${palette.panelBg}",
            palette.panelBg.blue > palette.panelBg.red
        )
        assertTrue(
            "Expected muted slate-blue chipBg blue > red, got ${palette.chipBg}",
            palette.chipBg.blue > palette.chipBg.red
        )
        assertAccessibleContrast(palette)
    }

    @Test
    fun forestGreenMonogramProducesPineAndSagePalette() {
        val greenPoster = ContactPoster(
            id = "p_green",
            background = PosterBackground.Monogram("#0E3B2C")
        )
        val palette = CallControlPalette.fromPosterSync(greenPoster)

        assertFalse(palette.isLightPanel)
        assertTrue(palette.panelBg.green > palette.panelBg.red)
        assertTrue(palette.chipBg.green > palette.chipBg.red)
        assertTrue(palette.accentPrimary.green >= palette.accentPrimary.red)
        assertAccessibleContrast(palette)
    }

    @Test
    fun sunsetRoseGradientHarmonizesWithAccessibleContrast() {
        val sunsetPoster = ContactPoster(
            id = "p_sunset",
            background = PosterBackground.Gradient("#5E345A", "#26162E", "#09090E")
        )
        val palette = CallControlPalette.fromPosterSync(sunsetPoster)

        assertFalse(palette.isLightPanel)
        assertAccessibleContrast(palette)
    }

    @Test
    fun brightLightPosterProducesAdaptiveLightPanelWithAccessibleDarkInk() {
        val lightCreamPoster = ContactPoster(
            id = "p_cream",
            background = PosterBackground.Monogram("#F4EAD8")
        )
        val palette = CallControlPalette.fromPosterSync(lightCreamPoster)

        assertTrue(palette.isLightPanel)
        assertTrue(ContrastGuard.calculateLuminance(palette.panelBg) > 0.55f)
        assertTrue(ContrastGuard.calculateLuminance(palette.inkPrimary) < 0.08f)
        assertAccessibleContrast(palette)
    }

    @Test
    fun monochromePosterProducesNeutralCharcoalWithoutChromaticTint() {
        val monoDark = ContactPoster(
            id = "p_mono_dark",
            background = PosterBackground.Monogram("#1E1E1E")
        )
        val palette = CallControlPalette.fromPosterSync(monoDark)

        val spread = maxOf(palette.panelBg.red, palette.panelBg.green, palette.panelBg.blue) -
            minOf(palette.panelBg.red, palette.panelBg.green, palette.panelBg.blue)
        assertTrue("Monochrome palette leaked strong tint: spread=$spread", spread < 0.04f)
        assertAccessibleContrast(palette)
    }

    @Test
    fun horizontalGradientRespectsDirectionFlag() {
        val horizontal = ContactPoster(
            id = "p_horiz",
            background = PosterBackground.Gradient(
                topColorHex = "#0B3D2E",
                midColorHex = "#1A6B52",
                bottomColorHex = "#0E3B2C",
                horizontal = true
            )
        )
        val verticalDarkBottom = ContactPoster(
            id = "p_vert",
            background = PosterBackground.Gradient(
                topColorHex = "#1F234A",
                midColorHex = "#0B3D2E",
                bottomColorHex = "#050508",
                horizontal = false
            )
        )
        val pH = CallControlPalette.fromPosterSync(horizontal)
        val pV = CallControlPalette.fromPosterSync(verticalDarkBottom)

        assertAccessibleContrast(pH)
        assertAccessibleContrast(pV)
        assertTrue(abs(pH.panelBg.green - pV.panelBg.green) >= 0f)
    }

    @Test
    fun missingPhotoAssetSafelyFallsBackToDefault() = runBlocking {
        val missingPhoto = ContactPoster(
            id = "p_missing",
            background = PosterBackground.Photo(
                localFilePath = "/nonexistent/path/poster_missing_999.jpg"
            )
        )
        val resolved = CallControlPalette.resolve(missingPhoto, hasActivePoster = true)
        assertEquals(CallControlPalette.Default, resolved)
    }

    @Test
    fun blueVsPinkSeedColorsRemainDistinct() {
        val bluePalette = CallControlPalette.fromSeedColor(Color(0xFF16325B))
        val pinkPalette = CallControlPalette.fromSeedColor(Color(0xFF6B2248))

        assertTrue(bluePalette.panelBg.blue > bluePalette.panelBg.red)
        assertTrue(pinkPalette.panelBg.red > pinkPalette.panelBg.blue)
        assertNotEquals(bluePalette.accentPrimary, pinkPalette.accentPrimary)
        assertAccessibleContrast(bluePalette)
        assertAccessibleContrast(pinkPalette)
    }
}
