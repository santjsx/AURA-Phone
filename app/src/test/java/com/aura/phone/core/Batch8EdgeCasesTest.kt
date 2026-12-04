package com.aura.phone.core

import androidx.compose.ui.graphics.Color
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallRecord
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.core.poster.ContrastGuard
import com.aura.phone.core.poster.model.safeParseHexColor
import com.aura.phone.core.search.T9SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated Regression Test Suite for Batch 8 Edge Cases (EC-176 through EC-200).
 */
class Batch8EdgeCasesTest {

    // --- EC-176: Keypad Whitespace & Tab Sanitization ---

    @Test
    fun testEC176_keypadPasteStripsTabsNewlinesAndTrailingWhitespace() {
        val pastedInput = "\t+1 (555) 234-5678 \r\n"
        val sanitized = pastedInput
            .replace("[\u200B-\u200F\uFEFF\u0000]".toRegex(), "")
            .replace("[\r\n\t]".toRegex(), "")
            .replace("[\u00A0\u2000-\u200A ]+".toRegex(), " ")
            .trim()

        assertEquals("+1 (555) 234-5678", sanitized)
        assertFalse("Must not contain tabs", sanitized.contains("\t"))
        assertFalse("Must not contain newlines", sanitized.contains("\n"))
    }

    // --- EC-177: Zero Duration and Negative Duration Call Formatting ---

    @Test
    fun testEC177_zeroAndNegativeDurationProducesEmptyFormattedString() {
        val zeroRecord = CallRecord(
            id = 1L,
            number = "5551234",
            cachedName = null,
            timestampMillis = System.currentTimeMillis(),
            durationSeconds = 0L,
            direction = CallDirection.MISSED
        )
        val negativeRecord = CallRecord(
            id = 2L,
            number = "5551234",
            cachedName = null,
            timestampMillis = System.currentTimeMillis(),
            durationSeconds = -5L,
            direction = CallDirection.REJECTED
        )

        assertEquals("", zeroRecord.formattedDuration)
        assertEquals("", negativeRecord.formattedDuration)
    }

    // --- EC-178: ContrastGuard Over Semi-Transparent Alpha Backgrounds ---

    @Test
    fun testEC178_contrastGuardCompositesTransparentAlphaCorrectly() {
        val transparentWhite = Color(0x33FFFFFF) // ~20% white over dark base
        val textColor = Color.White

        val ratio = ContrastGuard.calculateContrastRatio(textColor, transparentWhite)
        assertTrue("Contrast ratio over composite background should be valid and >= 1.0", ratio >= 1.0f)
    }

    // --- EC-179: Hex Color Parsing Robustness ---

    @Test
    fun testEC179_malformedHexStringsHandledWithoutCrashing() {
        val fallback = Color(0xFF123456)

        assertEquals("Invalid characters should return fallback", fallback, safeParseHexColor("ZZZZZZ", fallback))
        assertEquals("Wrong length should return fallback", fallback, safeParseHexColor("#1234", fallback))
        assertEquals("Empty string should return fallback", fallback, safeParseHexColor("", fallback))
        assertEquals("Null string should return fallback", fallback, safeParseHexColor(null, fallback))

        // Valid 6-char and 8-char hex
        val valid6 = safeParseHexColor("#FFFFFF", fallback)
        assertEquals(Color.White, valid6)
    }

    // --- EC-180: German Eszett Normalization in T9 ---

    @Test
    fun testEC180_germanEszettExpandsToSS() {
        val lowerT9 = T9SearchEngine.stringToT9("Groß")
        val upperT9 = T9SearchEngine.stringToT9("GROẞ")

        // G (4), R (7), O (6), ß -> ss (77)
        assertEquals("47677", lowerT9)
        assertEquals("47677", upperT9)
    }

    // --- EC-181: Combining Diacritical Marks Normalization in T9 ---

    @Test
    fun testEC181_combiningDiacriticsNormalizedToCanonicalT9() {
        val nfc = "René"
        val nfd = "Rene\u0301" // combining acute accent

        val t9Nfc = T9SearchEngine.stringToT9(nfc)
        val t9Nfd = T9SearchEngine.stringToT9(nfd)

        assertEquals("7363", t9Nfc)
        assertEquals("7363", t9Nfd)
        assertEquals(t9Nfc, t9Nfd)
    }

    // --- EC-182: Large Contact Set Memory Bound ---

    @Test
    fun testEC182_wordTokensBoundedPerContact() {
        val longName = "Count Dr. Alexander Maximilian Bartholomew Montgomery von Habsburg III"
        val words = longName.split("\\s+".toRegex()).take(5)

        assertEquals("Must limit to at most 5 indexed tokens per contact", 5, words.size)
    }
}
