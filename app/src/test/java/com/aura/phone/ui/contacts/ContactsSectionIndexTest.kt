package com.aura.phone.ui.contacts

import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactsSectionIndexTest {

    @Test
    fun replacementProviderSnapshotRefreshesFavoritesPhoneMatchesAndRailTogether() {
        val alice = contact(1, "Alice", starred = true)
        val first = ContactDirectory(listOf(alice))
        val renamed = alice.copy(displayName = "Zara", isStarred = false, phones = listOf(
            ContactPhone("+12025550142", "12025550142")
        ))
        val next = ContactDirectory(listOf(renamed))
        assertEquals(listOf(alice), first.favorites)
        assertEquals(emptyList<ContactItem>(), next.favorites)
        assertNull(next.phoneIndex[alice.phones.first().number])
        assertEquals(renamed, next.phoneIndex["2025550142"])
        assertEquals(5, next.sections.sectionStartIndices["Z"])
        assertNull(next.sections.sectionStartIndices["A"])
        assertTrue(ContactDirectory.Empty.phoneIndex.isEmpty())
    }

    private fun contact(id: Long, name: String, starred: Boolean = false) = ContactItem(
        id = id,
        lookupKey = "k_$id",
        displayName = name,
        phones = listOf(ContactPhone("+1555000$id", "+1555000$id", "Mobile")),
        isStarred = starred
    )

    @Test
    fun sectionKeyFoldsLatinDiacriticsPreservesRegionalLettersAndMapsSymbolsToHash() {
        assertEquals("A", ContactsSectionIndex.sectionKeyForName("Alice"))
        assertEquals("A", ContactsSectionIndex.sectionKeyForName("Álex"))
        assertEquals("E", ContactsSectionIndex.sectionKeyForName("élodie"))
        assertEquals("N", ContactsSectionIndex.sectionKeyForName("Ñoño"))
        assertEquals("ర", ContactsSectionIndex.sectionKeyForName("రాము"))
        assertEquals("#", ContactsSectionIndex.sectionKeyForName("911 Support"))
        assertEquals("#", ContactsSectionIndex.sectionKeyForName("*Voicemail"))
        assertEquals("#", ContactsSectionIndex.sectionKeyForName("Unnamed"))
        assertEquals("#", ContactsSectionIndex.sectionKeyForName("   "))
    }

    @Test
    fun sectionIndexAccountsForProfileGroupsAndFavouritesAndPlacesHashLast() {
        val sorted = listOf(
            contact(1, "999 Support"),
            contact(2, "Alice", starred = true),
            contact(3, "Bob"),
            contact(4, "Charlie", starred = true),
            contact(5, "Zara")
        )
        // leading = 3 (profile_header, card, groups), favourites = 1 header + 2 starred = 3 => A starts at 6
        val idx = ContactsSectionIndex.build(sortedContacts = sorted, starredCount = 2, leadingItemCount = 3)
        assertEquals(listOf("A", "B", "C", "Z", "#"), idx.sections.map { it.first })
        assertEquals(6, idx.sectionStartIndices["A"])
        assertEquals(8, idx.sectionStartIndices["B"])
        assertEquals(10, idx.sectionStartIndices["C"])
        assertEquals(12, idx.sectionStartIndices["Z"])
        assertEquals(14, idx.sectionStartIndices["#"])

        assertNull(idx.sectionForItemIndex(2))
        assertNull(idx.sectionForItemIndex(5))
        assertEquals("A", idx.sectionForItemIndex(6))
        assertEquals("A", idx.sectionForItemIndex(7))
        assertEquals("B", idx.sectionForItemIndex(8))
        assertEquals("Z", idx.sectionForItemIndex(13))
        assertEquals("#", idx.sectionForItemIndex(15))
    }

    @Test
    fun missingLetterResolvesNearestPopulatedSectionForwardThenBackward() {
        val sorted = listOf(
            contact(1, "Alice"),
            contact(2, "Charlie"),
            contact(3, "Zoe")
        )
        val idx = ContactsSectionIndex.build(sortedContacts = sorted, starredCount = 0, leadingItemCount = 3)
        assertEquals(3, idx.sectionStartIndices["A"])
        assertEquals("C", idx.resolvedSectionForRailLabel("B"))
        assertEquals(5, idx.targetItemIndexForRailLabel("B"))
        assertEquals("Z", idx.resolvedSectionForRailLabel("M"))
        assertEquals(7, idx.targetItemIndexForRailLabel("M"))
        assertEquals("Z", idx.resolvedSectionForRailLabel("#"))
    }

    @Test
    fun smallContactListsWithFourOrFewerSectionsStillProvideFullAlphabetRailAndRegionalKeys() {
        val sorted = listOf(
            contact(1, "Alice"),
            contact(2, "రాము")
        )
        val idx = ContactsSectionIndex.build(sortedContacts = sorted, starredCount = 0)
        assertTrue(idx.railLabels.contains("A"))
        assertTrue(idx.railLabels.contains("Z"))
        assertTrue(idx.railLabels.contains("ర"))
        assertEquals("#", idx.railLabels.last())
    }
}
