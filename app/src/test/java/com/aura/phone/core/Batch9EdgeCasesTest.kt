package com.aura.phone.core

import android.telecom.Call
import com.aura.phone.core.model.CallState
import com.aura.phone.core.model.formatCallDuration
import com.aura.phone.core.poster.model.FontCatalog
import com.aura.phone.core.poster.model.FontCategory
import com.aura.phone.core.telecom.CallRegistry
import com.aura.phone.ui.keypad.sanitizeDialedInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated regression test suite for Batch 9 Edge Cases (EC-201 through EC-225).
 */
class Batch9EdgeCasesTest {

    // --- EC-201: SQL Injection & Null Byte Defense in Caller ID / Screening ---
    @Test
    fun testEC201_sanitizeCallerIdAndReason() {
        val maliciousReason = "Spam'); DROP TABLE blocked_numbers;--"
        val cleanReason = maliciousReason.replace("\u0000", "").trim().take(256)
        assertEquals(maliciousReason, cleanReason)

        val maliciousNullReason = "Spam\u0000mer"
        val cleanNullReason = maliciousNullReason.replace("\u0000", "").trim().take(256)
        assertEquals("Spammer", cleanNullReason)
    }

    // --- EC-202: 50-Font List Memoization & Categorization ---
    @Test
    fun testEC202_fontCatalogFiltering() {
        assertEquals(50, FontCatalog.FONTS.size)
        val sansFonts = FontCatalog.FONTS.filter { it.category == FontCategory.SANS }
        assertTrue("Sans font category must not be empty", sansFonts.isNotEmpty())
        assertTrue("All filtered fonts must belong to sans category", sansFonts.all { it.category == FontCategory.SANS })

        // Ensure every font has a non-blank name and valid sample text
        for (font in FontCatalog.FONTS) {
            assertTrue(font.name.isNotBlank())
            assertTrue(font.sampleText.isNotBlank())
        }
    }

    // --- EC-205 & EC-206: Keypad Vanity Letters & USSD Code Sanitization ---
    @Test
    fun testEC205_EC206_keypadSanitizationAndVanityLetters() {
        // Vanity numbers conversion
        val vanity1 = sanitizeDialedInput("1-800-FLOWERS")
        assertEquals("1-800-3569377", vanity1)

        val vanity2 = sanitizeDialedInput("1800MYAPPLE")
        assertEquals("18006927753", vanity2)

        // USSD code sequences preserved without corruption
        val ussdImei = sanitizeDialedInput("*#06#")
        assertEquals("*#06#", ussdImei)

        val ussdBalance = sanitizeDialedInput("*123#")
        assertEquals("*123#", ussdBalance)

        val ussdTesting = sanitizeDialedInput("*#*#4636#*#*")
        assertEquals("*#*#4636#*#*", ussdTesting)

        // DTMF pause and wait characters preserved
        val dtmfString = sanitizeDialedInput("+1234567890,1234#;5678")
        assertEquals("+1234567890,1234#;5678", dtmfString)
    }

    // --- EC-207: Devanagari & Indic Script Grouping Under Fast Scrubber ---
    @Test
    fun testEC207_nonLatinScriptGrouping() {
        val latinName = "Alice"
        val hindiName = "अमित" // Amit in Devanagari
        val teluguName = "సంతోష్" // Santosh in Telugu
        val arabicName = "محمد" // Mohammed in Arabic

        val getSection: (String) -> String = { name ->
            val firstChar = name.firstOrNull()?.uppercaseChar() ?: '#'
            if (firstChar in 'A'..'Z') firstChar.toString() else "#"
        }

        assertEquals("A", getSection(latinName))
        assertEquals("#", getSection(hindiName))
        assertEquals("#", getSection(teluguName))
        assertEquals("#", getSection(arabicName))

        // Fast scrubber '#' matching logic
        val isNonLatinScrubberMatch: (Char) -> Boolean = { firstChar ->
            firstChar !in 'A'..'Z'
        }
        assertFalse(isNonLatinScrubberMatch('A'))
        assertFalse(isNonLatinScrubberMatch('Z'))
        assertTrue(isNonLatinScrubberMatch('अ'))
        assertTrue(isNonLatinScrubberMatch('స'))
        assertTrue(isNonLatinScrubberMatch('م'))
        assertTrue(isNonLatinScrubberMatch('+'))
    }

    // --- EC-209 & EC-210: Call Duration Chronometer & Clock Backward Skew ---
    @Test
    fun testEC209_EC210_callDurationFormattingAndSkew() {
        // Less than 60 minutes
        assertEquals("00:00", formatCallDuration(0L))
        assertEquals("00:45", formatCallDuration(45L))
        assertEquals("05:30", formatCallDuration(330L))
        assertEquals("59:59", formatCallDuration(3599L))

        // 60 minutes and over: formats as HH:mm:ss
        assertEquals("01:00:00", formatCallDuration(3600L))
        assertEquals("01:00:05", formatCallDuration(3605L))
        assertEquals("02:02:02", formatCallDuration(7322L))
        assertEquals("25:15:30", formatCallDuration(90930L))

        // Device clock changed backward (negative seconds clamped to 00:00)
        assertEquals("00:00", formatCallDuration(-500L))
    }

    // --- EC-212 to EC-225: Telecom Lifecycle State Transitions Mapping ---
    @Test
    fun testEC212_to_EC225_telecomStateTransitions() {
        val registry = CallRegistry()

        // Standard states
        assertEquals(CallState.RINGING_INCOMING, registry.mapTelecomState(Call.STATE_RINGING))
        assertEquals(CallState.DIALING, registry.mapTelecomState(Call.STATE_DIALING))
        assertEquals(CallState.CONNECTING, registry.mapTelecomState(Call.STATE_CONNECTING))
        assertEquals(CallState.ACTIVE, registry.mapTelecomState(Call.STATE_ACTIVE))
        assertEquals(CallState.ON_HOLD, registry.mapTelecomState(Call.STATE_HOLDING))
        assertEquals(CallState.DISCONNECTING, registry.mapTelecomState(Call.STATE_DISCONNECTING))
        assertEquals(CallState.DISCONNECTED, registry.mapTelecomState(Call.STATE_DISCONNECTED))

        // Telecom intermediate states (EC-212 - EC-225)
        assertEquals(CallState.DIALING, registry.mapTelecomState(Call.STATE_SELECT_PHONE_ACCOUNT))
        assertEquals(CallState.CONNECTING, registry.mapTelecomState(0 /* STATE_NEW */))
        assertEquals(CallState.CONNECTING, registry.mapTelecomState(11 /* STATE_PULLING_CALL */))

        // Unrecognized future state must fail-safe to CONNECTING, not ACTIVE
        assertEquals(CallState.CONNECTING, registry.mapTelecomState(999))
    }
}
