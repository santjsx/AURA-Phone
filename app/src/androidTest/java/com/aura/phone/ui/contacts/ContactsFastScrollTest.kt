package com.aura.phone.ui.contacts

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ContactsFastScrollTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun fakeContactsRepo(list: List<ContactItem>): ContactsRepository = object : ContactsRepository {
        override fun getContacts(): Flow<List<ContactItem>> = flowOf(list)
        override fun getStarredContacts(): Flow<List<ContactItem>> = flowOf(list.filter { it.isStarred })
        override suspend fun toggleStar(contactId: Long, isStarred: Boolean): Boolean = false
        override suspend fun isContact(number: String): Boolean = false
        override suspend fun findLookupKeyByNumber(number: String): String? = null
    }

    private fun buildDirectory(): List<ContactItem> {
        val letters = ('A'..'Z').filter { it != 'Q' }
        val result = mutableListOf<ContactItem>()
        var id = 1L
        for (ch in letters) {
            repeat(2) { idx ->
                result.add(
                    ContactItem(
                        id = id++,
                        lookupKey = "k_$ch$idx",
                        displayName = "$ch Person $idx",
                        phones = listOf(ContactPhone("+1555000$id", "+1555000$id")),
                        isStarred = ch == 'A' && idx == 0
                    )
                )
            }
        }
        result.add(
            ContactItem(
                id = id++,
                lookupKey = "k_te",
                displayName = "రాము తెలుగు",
                phones = listOf(ContactPhone("+919840000001", "+919840000001"))
            )
        )
        result.add(
            ContactItem(
                id = id,
                lookupKey = "k_hash",
                displayName = "911 Emergency",
                phones = listOf(ContactPhone("911", "911"))
            )
        )
        return result
    }

    @Test
    fun tapAndContinuousDragScrollContactsAccuratelyWithoutLeakingTouchesToRows() {
        val directory = buildDirectory()
        val listState = LazyListState()
        var clickedCount = 0

        composeRule.setContent {
            AuraTheme {
                ContactsScreen(
                    contactsRepository = fakeContactsRepo(directory),
                    preloadedContacts = directory,
                    listState = listState,
                    onCallClick = { _, _ -> clickedCount++ },
                    onCustomizePoster = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("contacts_fast_scroll_rail").assertIsDisplayed()

        // 1. Tap letter 'M' directly and verify scroll + preview indicator
        composeRule.onNodeWithTag("contacts_fast_scroll_item_M").performTouchInput { click() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("M Person 0").assertIsDisplayed()
        composeRule.onNodeWithTag("contacts_fast_scroll_indicator").assertIsDisplayed()

        // 2. Tap missing letter 'Q' -> resolves cleanly to next populated section ('R') without crash
        composeRule.onNodeWithTag("contacts_fast_scroll_item_Q").performTouchInput { click() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("R Person 0").assertIsDisplayed()

        // 3. Drag continuously from 'A' (top) down to '#' (bottom) and back up to 'A'
        composeRule.onNodeWithTag("contacts_fast_scroll_rail").performTouchInput {
            val x = width / 2f
            down(Offset(x, 4f))
            moveTo(Offset(x, height * 0.55f))
            moveTo(Offset(x, height - 4f))
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("911 Emergency").assertIsDisplayed()

        composeRule.onNodeWithTag("contacts_fast_scroll_rail").performTouchInput {
            val x = width / 2f
            down(Offset(x, height - 4f))
            moveTo(Offset(x, 4f))
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("A Person 0").assertIsDisplayed()
        assertTrue(listState.firstVisibleItemIndex <= 6)
        assertEquals(0, clickedCount)
    }

    @Test
    fun railRemainsAvailableEvenWhenSectionCountIsSmall() {
        val small = listOf(
            ContactItem(1, "k1", "Alice", phones = listOf(ContactPhone("+15550001", "+15550001"))),
            ContactItem(2, "k2", "Bob", phones = listOf(ContactPhone("+15550002", "+15550002")))
        )
        composeRule.setContent {
            AuraTheme {
                ContactsScreen(
                    contactsRepository = fakeContactsRepo(small),
                    preloadedContacts = small,
                    onCallClick = { _, _ -> },
                    onCustomizePoster = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("contacts_fast_scroll_rail").assertIsDisplayed()
        assertFalse(small.isEmpty())
    }
}
