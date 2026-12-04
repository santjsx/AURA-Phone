package com.aura.phone.core.poster

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastGuardTest {

    @Test
    fun calculateLuminance_pureBlackAndWhite_areAccurate() {
        val lumWhite = ContrastGuard.calculateLuminance(Color.White)
        val lumBlack = ContrastGuard.calculateLuminance(Color.Black)

        assertEquals(1.0f, lumWhite, 0.01f)
        assertEquals(0.0f, lumBlack, 0.01f)
    }

    @Test
    fun calculateContrastRatio_whiteOnBlack_isMax() {
        val ratio = ContrastGuard.calculateContrastRatio(Color.White, Color.Black)
        assertEquals(21.0f, ratio, 0.1f)
    }

    @Test
    fun calculateContrastRatio_sameColor_isOne() {
        val ratio = ContrastGuard.calculateContrastRatio(Color.Black, Color.Black)
        assertEquals(1.0f, ratio, 0.01f)
    }

    @Test
    fun ensureLegibleTextColor_onBrightBackground_returnsDarkText() {
        val brightBg = Color(0xFFFFF0E0)
        val requestedWhite = Color.White

        val guaranteed = ContrastGuard.ensureLegibleTextColor(requestedWhite, brightBg, minRatio = 3.0f)
        assertEquals(Color(0xFF101116), guaranteed)
    }

    @Test
    fun ensureLegibleTextColor_onDarkBackground_preservesLegibleText() {
        val darkBg = Color(0xFF101116)
        val requestedWhite = Color(0xFFF4F6FA)

        val guaranteed = ContrastGuard.ensureLegibleTextColor(requestedWhite, darkBg, minRatio = 3.0f)
        assertEquals(requestedWhite, guaranteed)
    }
}
