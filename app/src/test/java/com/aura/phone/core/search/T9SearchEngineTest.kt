package com.aura.phone.core.search

import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.core.model.T9MatchType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class T9SearchEngineTest {

    private lateinit var searchEngine: T9SearchEngine

    @Before
    fun setup() {
        searchEngine = T9SearchEngine()
    }

    @Test
    fun charToT9_mapsCorrectly() {
        assertEquals('2', T9SearchEngine.charToT9('a'))
        assertEquals('2', T9SearchEngine.charToT9('B'))
        assertEquals('2', T9SearchEngine.charToT9('c'))
        assertEquals('3', T9SearchEngine.charToT9('d'))
        assertEquals('4', T9SearchEngine.charToT9('g'))
        assertEquals('5', T9SearchEngine.charToT9('j'))
        assertEquals('6', T9SearchEngine.charToT9('m'))
        assertEquals('7', T9SearchEngine.charToT9('p'))
        assertEquals('8', T9SearchEngine.charToT9('t'))
        assertEquals('9', T9SearchEngine.charToT9('w'))
        assertEquals('9', T9SearchEngine.charToT9('Z'))
        assertEquals('0', T9SearchEngine.charToT9('0'))
        assertEquals('5', T9SearchEngine.charToT9('5'))
    }

    @Test
    fun stringToT9_normalizesAccentedCharacters() {
        // "René" -> "7363"
        assertEquals("7363", T9SearchEngine.stringToT9("René"))
        // "Hélène" -> "435363"
        assertEquals("435363", T9SearchEngine.stringToT9("Hélène"))
    }

    @Test
    fun search_exactNamePrefix_matchesFirst() {
        val contact1 = ContactItem(
            id = 1L,
            lookupKey = "key1",
            displayName = "John Doe",
            phones = listOf(ContactPhone(number = "12345", normalizedNumber = "12345"))
        )
        val contact2 = ContactItem(
            id = 2L,
            lookupKey = "key2",
            displayName = "Alice Smith",
            phones = listOf(ContactPhone(number = "54321", normalizedNumber = "54321"))
        )

        searchEngine.updateIndex(listOf(contact1, contact2))

        // "5646" = "JOHN"
        val results = searchEngine.search("5646")
        assertEquals(1, results.size)
        assertEquals("John Doe", results.first().contact.displayName)
        assertEquals(T9MatchType.EXACT_NAME_PREFIX, results.first().matchType)
    }

    @Test
    fun search_wordPrefix_matchesSurname() {
        val contact = ContactItem(
            id = 1L,
            lookupKey = "key1",
            displayName = "John Doe",
            phones = listOf(ContactPhone(number = "98765", normalizedNumber = "98765"))
        )
        searchEngine.updateIndex(listOf(contact))

        // "363" = "DOE"
        val results = searchEngine.search("363")
        assertEquals(1, results.size)
        assertEquals("John Doe", results.first().contact.displayName)
        assertEquals(T9MatchType.T9_NAME_PREFIX, results.first().matchType)
    }

    @Test
    fun search_phoneNumberMatch_findsContactByDigits() {
        val contact = ContactItem(
            id = 1L,
            lookupKey = "key1",
            displayName = "Office",
            phones = listOf(ContactPhone(number = "+1 (800) 555-0199", normalizedNumber = "18005550199"))
        )
        searchEngine.updateIndex(listOf(contact))

        val results = searchEngine.search("55501")
        assertEquals(1, results.size)
        assertEquals("Office", results.first().contact.displayName)
        assertEquals(T9MatchType.PHONE_NUMBER_MATCH, results.first().matchType)
    }

    @Test
    fun search_starredContact_isRankedHigherThanNonStarred() {
        val contactNormal = ContactItem(
            id = 1L,
            lookupKey = "k1",
            displayName = "Bob Regular",
            isStarred = false,
            phones = listOf(ContactPhone(number = "111", normalizedNumber = "111"))
        )
        val contactStar = ContactItem(
            id = 2L,
            lookupKey = "k2",
            displayName = "Bob Star",
            isStarred = true,
            phones = listOf(ContactPhone(number = "222", normalizedNumber = "222"))
        )

        searchEngine.updateIndex(listOf(contactNormal, contactStar))

        // "262" = "BOB"
        val results = searchEngine.search("262")
        assertEquals(2, results.size)
        assertEquals("Bob Star", results[0].contact.displayName)
        assertEquals("Bob Regular", results[1].contact.displayName)
    }

    @Test
    fun search_phoneNumberMatch_withPlusAndFormatting_findsContact() {
        val contact = ContactItem(
            id = 10L,
            lookupKey = "key10",
            displayName = "Dr. Smith",
            phones = listOf(ContactPhone(number = "+1 (800) 555-0199", normalizedNumber = "18005550199"))
        )
        searchEngine.updateIndex(listOf(contact))

        // Query with '+' and spaces: "+1 800"
        val results = searchEngine.search("+1 800")
        assertEquals(1, results.size)
        assertEquals("Dr. Smith", results.first().contact.displayName)
        assertEquals(T9MatchType.PHONE_NUMBER_MATCH, results.first().matchType)
    }

    @Test
    fun search_emptyQuery_returnsEmpty() {
        searchEngine.updateIndex(
            listOf(
                ContactItem(id = 1L, lookupKey = "k", displayName = "Test", phones = listOf(ContactPhone("1", "1")))
            )
        )
        assertTrue(searchEngine.search("").isEmpty())
        assertTrue(searchEngine.search("   ").isEmpty())
    }
}
