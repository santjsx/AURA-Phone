package com.aura.phone.core.screening

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNumberNormalizerTest {

    @Test
    fun `indian formats normalize to consistent +91 canonical key`() {
        val e164 = PhoneNumberNormalizer.normalize("+91 98765 43210", "IN")
        val trunkZero = PhoneNumberNormalizer.normalize("09876543210", "IN")
        val national = PhoneNumberNormalizer.normalize("9876543210", "IN")
        val bareCc = PhoneNumberNormalizer.normalize("919876543210", "IN")

        assertEquals("+919876543210", e164.canonicalKey)
        assertEquals("+919876543210", trunkZero.canonicalKey)
        assertEquals("+919876543210", national.canonicalKey)
        assertEquals("+919876543210", bareCc.canonicalKey)
        assertTrue(PhoneNumberNormalizer.areCanonicalKeysEquivalent(e164.canonicalKey, national.canonicalKey))
    }

    @Test
    fun `nanpa formats normalize to consistent +1 canonical key`() {
        val formatted = PhoneNumberNormalizer.normalize("+1 (555) 234-5678", "US")
        val bare11 = PhoneNumberNormalizer.normalize("15552345678", "US")
        val tenDigit = PhoneNumberNormalizer.normalize("5552345678", "US")

        assertEquals("+15552345678", formatted.canonicalKey)
        assertEquals("+15552345678", bare11.canonicalKey)
        assertEquals("+15552345678", tenDigit.canonicalKey)
    }

    @Test
    fun `numbers with same last 10 digits across different countries never collide`() {
        val us = PhoneNumberNormalizer.normalize("+15552345678", "US")
        val uk = PhoneNumberNormalizer.normalize("+445552345678", "US")
        val india = PhoneNumberNormalizer.normalize("+915552345678", "US")
        val local7 = PhoneNumberNormalizer.normalize("2345678", "US")

        assertNotEquals(us.canonicalKey, uk.canonicalKey)
        assertNotEquals(us.canonicalKey, india.canonicalKey)
        assertNotEquals(uk.canonicalKey, india.canonicalKey)
        assertNotEquals(us.canonicalKey, local7.canonicalKey)
        assertFalse(PhoneNumberNormalizer.areCanonicalKeysEquivalent(us.canonicalKey, uk.canonicalKey))
    }

    @Test
    fun `short codes and ussd service codes are classified cleanly`() {
        val shortCode = PhoneNumberNormalizer.normalize("1909", "IN")
        val ussd = PhoneNumberNormalizer.normalize("*#06#", "IN")

        assertTrue(shortCode.isShortCode)
        assertEquals("short:1909", shortCode.canonicalKey)
        assertTrue(ussd.isShortCode)
        assertEquals("svc:*#06#", ussd.canonicalKey)
    }

    @Test
    fun `private restricted and blank inputs never fabricate canonical keys`() {
        listOf(null, "", "   ", "Private", "RESTRICTED", "anonymous", "-1", "-2").forEach { input ->
            val identity = PhoneNumberNormalizer.normalize(input, "US")
            assertTrue("Expected private/withheld for '$input'", identity.isPrivateOrWithheld)
            assertEquals("", identity.canonicalKey)
        }
    }

    @Test
    fun `unicode digits and dtmf pause suffixes normalize cleanly while preserving original dial string`() {
        val devanagari = PhoneNumberNormalizer.normalize("+९१ ९८७६५ ४३२१०", "IN")
        val dtmf = PhoneNumberNormalizer.normalize("+1 (555) 234-5678,123#", "US")

        assertEquals("+919876543210", devanagari.canonicalKey)
        assertEquals("+15552345678", dtmf.canonicalKey)
        assertEquals("+1 (555) 234-5678,123#", dtmf.originalDialString)
    }
}
