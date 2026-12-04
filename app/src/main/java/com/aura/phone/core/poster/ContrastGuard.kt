package com.aura.phone.core.poster

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

object ContrastGuard {

    /**
     * Compute ITU-R BT.709 relative luminance in range [0.0, 1.0].
     */
    fun calculateLuminance(color: Color): Float {
        val r = linearizeComponent(color.red)
        val g = linearizeComponent(color.green)
        val b = linearizeComponent(color.blue)
        return (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
    }

    private fun linearizeComponent(c: Float): Float {
        return if (c <= 0.03928f) {
            c / 12.92f
        } else {
            Math.pow(((c + 0.055) / 1.055), 2.4).toFloat()
        }
    }

    /**
     * Compute WCAG 2.1 contrast ratio between two colors (range: 1.0 to 21.0).
     * Composites semi-transparent colors over dark canvas base (EC-178).
     */
    fun calculateContrastRatio(foreground: Color, background: Color): Float {
        val effectiveBg = compositeOverDarkBase(background)
        val lum1 = calculateLuminance(foreground)
        val lum2 = calculateLuminance(effectiveBg)
        val lighter = maxOf(lum1, lum2)
        val darker = minOf(lum1, lum2)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    private fun compositeOverDarkBase(color: Color): Color {
        val a = color.alpha
        if (a >= 1.0f) return color
        // AuraMidnight base color: #101116 -> (16/255, 17/255, 22/255)
        val baseR = 16f / 255f
        val baseG = 17f / 255f
        val baseB = 22f / 255f
        val blendedR = color.red * a + baseR * (1f - a)
        val blendedG = color.green * a + baseG * (1f - a)
        val blendedB = color.blue * a + baseB * (1f - a)
        return Color(blendedR, blendedG, blendedB, 1.0f)
    }

    /**
     * Ensures minimum WCAG AA contrast (3.0 for large caller text).
     * If contrast fails, returns high-contrast white or midnight depending on background brightness.
     */
    fun ensureLegibleTextColor(requestedColor: Color, backgroundColor: Color, minRatio: Float = 3.0f): Color {
        val ratio = calculateContrastRatio(requestedColor, backgroundColor)
        if (ratio >= minRatio) {
            return requestedColor
        }

        val bgLum = calculateLuminance(backgroundColor)
        return if (bgLum > 0.45f) {
            Color(0xFF101116) // Midnight dark text for bright background
        } else {
            Color(0xFFF4F6FA) // Crisp white text for dark background
        }
    }
}
