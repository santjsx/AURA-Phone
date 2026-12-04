package com.aura.phone.core

import com.aura.phone.core.telecom.PhoneNumberSanitizer
import com.aura.phone.ui.keypad.formatDisplayNumber
import com.aura.phone.ui.keypad.sanitizeDialedInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated regression test suite for Batch 15 Edge Cases (EC-351 to EC-375).
 * Focuses on international phone number sanitization, digit normalization,
 * E.164 boundary representations, and dialpad display formatting.
 */
class Batch15EdgeCasesTest {

    @Test
    fun testEC351_fullWidthDigitsNormalization() {
        // Japanese / Chinese full-width unicode digits (EC-351)
        val fullWidth = "＋８１３１２３４５６７８"
        val normalized = PhoneNumberSanitizer.sanitizePhoneNumber(fullWidth)
        assertEquals("+81312345678", normalized)
        assertEquals("+81312345678", sanitizeDialedInput(fullWidth))
    }

    @Test
    fun testEC352_easternArabicIndicDigitsNormalization() {
        // Eastern Arabic-Indic digits (EC-352)
        val arabic = "+٩٦٦٥٠١٢٣٤٥٦٧"
        val normalized = PhoneNumberSanitizer.sanitizePhoneNumber(arabic)
        assertEquals("+966501234567", normalized)
    }

    @Test
    fun testEC353_persoArabicUrduDigitsNormalization() {
        // Perso-Arabic / Urdu digits (EC-353)
        val urdu = "۰۳۰۰۱۲۳۴۵۶۷"
        val normalized = PhoneNumberSanitizer.sanitizePhoneNumber(urdu)
        assertEquals("03001234567", normalized)
    }

    @Test
    fun testEC354_devanagariDigitsNormalization() {
        // Devanagari Hindi digits (EC-354)
        val hindi = "+९१-९८७६५४३२१०"
        val normalized = PhoneNumberSanitizer.sanitizePhoneNumber(hindi)
        assertEquals("+91-9876543210", normalized)
    }

    @Test
    fun testEC355_bengaliDigitsNormalization() {
        // Bengali digits (EC-355)
        val bengali = "+৮৮০১৭১২৩৪৫৬৭৮"
        val normalized = PhoneNumberSanitizer.sanitizePhoneNumber(bengali)
        assertEquals("+8801712345678", normalized)
    }

    @Test
    fun testEC356_vanityLettersCompleteAlphabet() {
        // All letters A-Z mapping to dialpad digits (EC-356)
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val mapped = PhoneNumberSanitizer.sanitizePhoneNumber(alphabet)
        assertEquals("22233344455566677778889999", mapped)
    }

    @Test
    fun testEC357_vanityPopularServiceNumbers() {
        // Common vanity phone numbers (EC-357)
        val flowers = sanitizeDialedInput("1-800-FLOWERS")
        assertEquals("1-800-3569377", flowers)

        val goog411 = sanitizeDialedInput("1-800-GOOG-411")
        assertEquals("1-800-4664-411", goog411)
    }

    @Test
    fun testEC358_ussdImeiCodePreservation() {
        // Standard IMEI USSD string (EC-358)
        val ussd = "*#06#"
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(ussd)
        assertEquals("*#06#", sanitized)
        val display = formatDisplayNumber(ussd)
        assertEquals("*#06#", display)
    }

    @Test
    fun testEC359_ussdBalanceCodeWithHash() {
        // Balance check USSD string (EC-359)
        val ussd = "*123#"
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(ussd)
        assertEquals("*123#", sanitized)
        assertEquals("*123#", formatDisplayNumber(ussd))
    }

    @Test
    fun testEC360_ussdEngineeringMenuCode() {
        // Android Engineering Test Menu USSD (EC-360)
        val code = "*#*#4636#*#*"
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(code)
        assertEquals("*#*#4636#*#*", sanitized)
        assertEquals("*#*#4636#*#*", formatDisplayNumber(code))
    }

    @Test
    fun testEC361_ussdCallForwardingQuery() {
        // GSM Call Forwarding interrogation code (EC-361)
        val code = "*#21#"
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(code)
        assertEquals("*#21#", sanitized)
        assertEquals("*#21#", formatDisplayNumber(code))
    }

    @Test
    fun testEC362_dtmfPausePreservation() {
        // DTMF pause comma sequence (EC-362)
        val dtmfPause = "+1234567890,,1234"
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(dtmfPause)
        assertEquals("+1234567890,,1234", sanitized)
        assertEquals("+1234567890,,1234", formatDisplayNumber(dtmfPause))
    }

    @Test
    fun testEC363_dtmfWaitPreservation() {
        // DTMF wait semicolon sequence (EC-363)
        val dtmfWait = "+1234567890;5678#"
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(dtmfWait)
        assertEquals("+1234567890;5678#", sanitized)
        assertEquals("+1234567890;5678#", formatDisplayNumber(dtmfWait))
    }

    @Test
    fun testEC364_leadingZeroesUkEuropeanTollFree() {
        // UK toll-free and landline leading zeros preservation (EC-364)
        val ukLandline = "020 7946 0919"
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(ukLandline)
        assertEquals("020 7946 0919", sanitized)
        assertTrue(sanitized.startsWith("0"))
    }

    @Test
    fun testEC365_internationalPlusLeadingPreservation() {
        // Plus leading symbol preservation (EC-365)
        val intl = "+442079460919"
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(intl)
        assertEquals("+442079460919", sanitized)
        assertTrue(sanitized.startsWith("+"))
    }

    @Test
    fun testEC366_internationalDoubleZeroExitCode() {
        // European exit code 00 (EC-366)
        val intl = "00442079460919"
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(intl)
        assertEquals("00442079460919", sanitized)
        assertTrue(sanitized.startsWith("00"))
    }

    @Test
    fun testEC367_northAmericanExitCode() {
        // North American 011 exit code (EC-367)
        val naIntl = "011442079460919"
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(naIntl)
        assertEquals("011442079460919", sanitized)
        assertTrue(sanitized.startsWith("011"))
    }

    @Test
    fun testEC368_bidiControlCharsStripping() {
        // Stripping right-to-left and left-to-right isolate marks (EC-368)
        val bidiInput = "\u202A+1\u202E (555) \u2066123\u2069-4567"
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(bidiInput)
        assertEquals("+1 (555) 123-4567", sanitized)
    }

    @Test
    fun testEC369_zeroWidthSpacesStripping() {
        // Stripping zero-width spaces, BOM and NUL (EC-369)
        val zwInput = "\u200B+1\u200C555\u200D123\uFEFF4567\u0000"
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(zwInput)
        assertEquals("+15551234567", sanitized)
    }

    @Test
    fun testEC370_excessiveWhitespaceCollapse() {
        // Collapsing multiple non-breaking and standard spaces (EC-370)
        val spacedInput = "  +1  \u00A0 555   123   4567  "
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(spacedInput)
        assertEquals("+1 555 123 4567", sanitized)
    }

    @Test
    fun testEC371_bufferOverrunLengthCappingAt64Chars() {
        // Bounding input to 64 chars max (EC-371)
        val longString = "9".repeat(120)
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(longString)
        assertEquals(64, sanitized.length)
        assertEquals("9".repeat(64), sanitized)
    }

    @Test
    fun testEC372_blankInputHandling() {
        // Empty or whitespace-only strings return empty safely (EC-372)
        assertEquals("", PhoneNumberSanitizer.sanitizePhoneNumber(""))
        assertEquals("", PhoneNumberSanitizer.sanitizePhoneNumber("   "))
        assertEquals("", formatDisplayNumber(""))
        assertEquals("", formatDisplayNumber("   "))
    }

    @Test
    fun testEC373_parenthesesAndHyphensPreservation() {
        // Standard US formatting symbols preserved (EC-373)
        val usFormatted = "(555) 123-4567"
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(usFormatted)
        assertEquals("(555) 123-4567", sanitized)
    }

    @Test
    fun testEC374_mixedSymbolsVanityAndDtmf() {
        // Mixed vanity, symbols, and DTMF pauses (EC-374)
        val complex = "+1 (800) CALL-NOW,,123#"
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(complex)
        assertEquals("+1 (800) 2255-669,,123#", sanitized)
    }

    @Test
    fun testEC375_displayFormatterCrashImmunityOnMalformedNumbers() {
        // Display formatter never throws on edge input sequences (EC-375)
        val malformed = "+++***;;;,,,###"
        val result = formatDisplayNumber(malformed)
        assertEquals("+++***;;;,,,###", result)
    }
}
