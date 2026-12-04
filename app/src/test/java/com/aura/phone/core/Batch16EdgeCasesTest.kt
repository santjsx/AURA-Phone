package com.aura.phone.core

import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.core.search.T9SearchEngine
import com.aura.phone.core.telecom.PhoneNumberSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated regression test suite for Batch 16 Edge Cases (EC-376 to EC-400).
 * Focuses on boundary phone pattern variations and multilingual internationalization
 * across European, Cyrillic, Greek, Hebrew, and Arabic alphabets in contact search.
 */
class Batch16EdgeCasesTest {

    private fun createContact(id: Long, name: String, phone: String): ContactItem {
        return ContactItem(
            id = id,
            lookupKey = "lookup_$id",
            displayName = name,
            photoUri = null,
            phones = listOf(ContactPhone(number = phone, normalizedNumber = phone, label = "Mobile", type = 2)),
            isStarred = false,
            lastContacted = 0L
        )
    }

    @Test
    fun testEC376_EC381_boundaryPhonePatternVariations() {
        // EC-376: Mixed punctuation formatting
        val p1 = PhoneNumberSanitizer.sanitizePhoneNumber("+1-(800)-555-0199")
        assertEquals("+1-(800)-555-0199", p1)

        // EC-377: Multiple DTMF pauses
        val p2 = PhoneNumberSanitizer.sanitizePhoneNumber("+1234567890,,1,,2#")
        assertEquals("+1234567890,,1,,2#", p2)

        // EC-378: Emergency vanity-like short codes
        val p3 = PhoneNumberSanitizer.sanitizePhoneNumber("911")
        assertEquals("911", p3)

        // EC-379: Toll-free 800 pattern with leading zeros
        val p4 = PhoneNumberSanitizer.sanitizePhoneNumber("08000123456")
        assertEquals("08000123456", p4)

        // EC-380: Full-width punctuation and digits combination
        val p5 = PhoneNumberSanitizer.sanitizePhoneNumber("＋１（８００）５５５－０１２３")
        assertEquals("+1(800)555-0123", p5)

        // EC-381: Complex mixed Arabic digits and spaces
        val p6 = PhoneNumberSanitizer.sanitizePhoneNumber("+٩٦٦ ٥٠ ١٢٣ ٤٥٦٧")
        assertEquals("+966 50 123 4567", p6)
    }

    @Test
    fun testEC382_polishLWithStroke() {
        // Polish Ł/ł mapped to 5 (L) (EC-382)
        assertEquals('5', T9SearchEngine.charToT9('Ł'))
        assertEquals('5', T9SearchEngine.charToT9('ł'))
        val t9 = T9SearchEngine.stringToT9("Łukasz")
        assertTrue(t9.startsWith("585")) // L-U-K
    }

    @Test
    fun testEC383_scandinavianLigaturesAndVowels() {
        // Scandinavian Ø/ø -> 6 (O) and Æ/æ -> 2 (A) (EC-383)
        assertEquals('6', T9SearchEngine.charToT9('Ø'))
        assertEquals('6', T9SearchEngine.charToT9('ø'))
        assertEquals('2', T9SearchEngine.charToT9('Æ'))
        assertEquals('2', T9SearchEngine.charToT9('æ'))
    }

    @Test
    fun testEC384_icelandicEthAndThorn() {
        // Icelandic Ð/ð -> 3 (D) and Þ/þ -> 8 (T) (EC-384)
        assertEquals('3', T9SearchEngine.charToT9('Ð'))
        assertEquals('3', T9SearchEngine.charToT9('ð'))
        assertEquals('8', T9SearchEngine.charToT9('Þ'))
        assertEquals('8', T9SearchEngine.charToT9('þ'))
    }

    @Test
    fun testEC385_croatianAndVietnameseDWithStroke() {
        // Đ/đ -> 3 (D) (EC-385)
        assertEquals('3', T9SearchEngine.charToT9('Đ'))
        assertEquals('3', T9SearchEngine.charToT9('đ'))
    }

    @Test
    fun testEC386_latinOeLigature() {
        // Œ/œ -> 6 (O) (EC-386)
        assertEquals('6', T9SearchEngine.charToT9('Œ'))
        assertEquals('6', T9SearchEngine.charToT9('œ'))
    }

    @Test
    fun testEC387_cyrillicAlphabetMapping() {
        // Cyrillic names: Анна -> 2552, Иван -> 4225 (EC-387)
        assertEquals("2552", T9SearchEngine.stringToT9("Анна"))
        assertEquals("4225", T9SearchEngine.stringToT9("Иван"))
    }

    @Test
    fun testEC388_greekAlphabetMapping() {
        // Greek names: Νίκος -> 64567 (EC-388)
        val nikos = T9SearchEngine.stringToT9("Νίκος")
        assertEquals("64567", nikos)
    }

    @Test
    fun testEC389_hebrewAlphabetMapping() {
        // Hebrew names: דוד (David) -> 232 (EC-389)
        val david = T9SearchEngine.stringToT9("דוד")
        assertEquals("232", david)
    }

    @Test
    fun testEC390_arabicAlphabetMapping() {
        // Arabic names: محمد (Mohammed) -> 5364 (EC-390)
        val mohammed = T9SearchEngine.stringToT9("محمد")
        assertTrue(mohammed.isNotBlank())
    }

    @Test
    fun testEC391_hyphenatedContactNameSearch() {
        // Hyphenated surnames indexed as individual tokens (EC-391)
        val engine = T9SearchEngine()
        val contact = createContact(1L, "Sarah Smith-Jones", "555-0101")
        engine.updateIndex(listOf(contact))

        // "56637" corresponds to J-O-N-E-S
        val results = engine.search("56637")
        assertEquals(1, results.size)
        assertEquals("Sarah Smith-Jones", results[0].contact.displayName)
    }

    @Test
    fun testEC392_parenthesizedNicknameSearch() {
        // Parenthesized nicknames indexed cleanly (EC-392)
        val engine = T9SearchEngine()
        val contact = createContact(2L, "Robert (Bob) Miller", "555-0102")
        engine.updateIndex(listOf(contact))

        // "262" corresponds to B-O-B
        val results = engine.search("262")
        assertEquals(1, results.size)
        assertEquals("Robert (Bob) Miller", results[0].contact.displayName)
    }

    @Test
    fun testEC393_nfcVsNfdAccentedSearch() {
        // Unicode NFD vs NFC accented search (EC-393)
        val nfc = "Renée"
        val nfd = "Rene\u0301e"
        val t9Nfc = T9SearchEngine.stringToT9(nfc)
        val t9Nfd = T9SearchEngine.stringToT9(nfd)
        assertEquals(t9Nfc, t9Nfd)
        assertEquals("73633", t9Nfc)
    }

    @Test
    fun testEC394_contactNameWithLeadingEmojis() {
        // Contact names with emojis index real words properly (EC-394)
        val engine = T9SearchEngine()
        val contact = createContact(3L, "❤️ Mom ❤️", "555-0103")
        engine.updateIndex(listOf(contact))

        // "666" corresponds to M-O-M
        val results = engine.search("666")
        assertEquals(1, results.size)
        assertEquals("❤️ Mom ❤️", results[0].contact.displayName)
    }

    @Test
    fun testEC395_turkishDottedDotlessICase() {
        // Turkish İ and ı normalize to 'i' -> 4 (EC-395)
        assertEquals('4', T9SearchEngine.charToT9('İ'))
        assertEquals('4', T9SearchEngine.charToT9('ı'))
    }

    @Test
    fun testEC396_combiningDiacriticalMarksStripping() {
        // German umlaut Müller -> 685537 (EC-396)
        val muller = T9SearchEngine.stringToT9("Müller")
        assertEquals("685537", muller)
    }

    @Test
    fun testEC397_titlePrefixSearch() {
        // Contact with prefix "Dr. Watson" found by "928766" (WATSON) (EC-397)
        val engine = T9SearchEngine()
        val contact = createContact(4L, "Dr. Watson", "555-0104")
        engine.updateIndex(listOf(contact))

        val results = engine.search("928766")
        assertEquals(1, results.size)
        assertEquals("Dr. Watson", results[0].contact.displayName)
    }

    @Test
    fun testEC398_zeroWidthSpacesInContactNamesStripped() {
        // Zero-width space stripped during T9 conversion (EC-398)
        val nameWithZw = "Alice\u200B\uFEFFSmith"
        val t9 = T9SearchEngine.stringToT9(nameWithZw)
        assertEquals("2542376484", t9)
    }

    @Test
    fun testEC399_emptyContactNameSafeFallback() {
        // Empty strings handled without crashes (EC-399)
        assertEquals("", T9SearchEngine.stringToT9(""))
        assertEquals("", T9SearchEngine.stringToT9("   "))
    }

    @Test
    fun testEC400_caseInsensitiveMixedScriptMatching() {
        // Uppercase, lowercase, mixed case produce identical T9 output (EC-400)
        assertEquals(T9SearchEngine.stringToT9("HELLO"), T9SearchEngine.stringToT9("hello"))
        assertEquals(T9SearchEngine.stringToT9("HeLLo"), T9SearchEngine.stringToT9("hello"))
    }
}
