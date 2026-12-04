package com.aura.phone.ui.contacts

import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.core.model.SimAccount
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FavoritesCardsTest {

    @get:Rule
    val compose = createComposeRule()

    private class FakeStarRepository(
        initialContacts: List<ContactItem>,
        var failWrites: Boolean = false
    ) : ContactsRepository {
        val backing = MutableStateFlow(initialContacts)
        val toggleCalls = mutableListOf<Pair<Long, Boolean>>()

        override fun getContacts(): Flow<List<ContactItem>> = backing
        override fun getStarredContacts(): Flow<List<ContactItem>> = backing.map { list -> list.filter { it.isStarred } }
        override suspend fun toggleStar(contactId: Long, isStarred: Boolean): Boolean {
            toggleCalls.add(contactId to isStarred)
            if (failWrites) return false
            backing.value = backing.value.map { c ->
                if (c.id == contactId) c.copy(isStarred = isStarred) else c
            }
            return true
        }
        override suspend fun isContact(number: String): Boolean = false
        override suspend fun findLookupKeyByNumber(number: String): String? = null
    }

    private fun buildSampleContacts(): List<ContactItem> = listOf(
        ContactItem(1L, "k1", "Amma", isStarred = true, phones = listOf(ContactPhone("+91 98400 10001", "+919840010001", label = "Mobile"))),
        ContactItem(2L, "k2", "Nanna", isStarred = true, phones = listOf(ContactPhone("+91 98400 10002", "+919840010002", label = "Mobile"))),
        ContactItem(3L, "k3", "Alex", isStarred = true, phones = listOf(
            ContactPhone("+1 555 210 1003", "+15552101003", label = "Work"),
            ContactPhone("+1 555 210 9903", "+15552109903", label = "Home")
        )),
        ContactItem(4L, "k4", "Maya Rao", isStarred = true, phones = listOf(ContactPhone("+1 555 210 1004", "+15552101004", label = "Mobile"))),
        ContactItem(5L, "k5", "రాము తెలుగు", isStarred = true, phones = listOf(ContactPhone("+91 98402 51299", "+919840251299", label = "Mobile"))),
        ContactItem(6L, "k6", "No Number Contact", isStarred = false, phones = emptyList()),
        ContactItem(7L, "k7", "Alex", isStarred = false, phones = listOf(ContactPhone("+1 555 210 7777", "+15552107777", label = "Personal")))
    )

    @Test
    fun emptyFavoritesShowsCompactPromptPickerAddsAndRollsBackOnWriteFailure() {
        val unstarred = buildSampleContacts().map { it.copy(isStarred = false) }
        val repo = FakeStarRepository(unstarred, failWrites = false)

        compose.setContent {
            AuraTheme(reducedMotion = true) {
                ContactsScreen(
                    contactsRepository = repo,
                    onCallClick = { _, _ -> },
                    onCustomizePoster = {}
                )
            }
        }

        compose.onNodeWithText("Favorites").assertIsDisplayed()
        compose.onNodeWithTag("favorites_empty_card").assertIsDisplayed()
        compose.onNodeWithText("Add people you call often").assertIsDisplayed()

        // Tap Add -> opens picker sheet -> star "Amma"
        compose.onNodeWithTag("favorites_add_button").performClick()
        compose.onNodeWithTag("favorites_picker_sheet").assertIsDisplayed()
        compose.onNodeWithTag("favorite_picker_row_1").performClick()
        compose.waitForIdle()
        assertEquals(listOf(1L to true), repo.toggleCalls)

        // Failure rollback when WRITE_CONTACTS/read-only returns false
        repo.failWrites = true
        compose.onNodeWithTag("favorite_picker_row_2").performClick()
        compose.waitForIdle()
        assertEquals(0, repo.backing.value.count { it.id == 2L && it.isStarred })

        // Close picker -> verify newly starred card rendered cleanly without duplicate cards
        compose.onNodeWithTag("favorites_picker_close").performClick()
        compose.onNodeWithTag("favorite_card_1").assertIsDisplayed()
        compose.onNodeWithTag("favorite_card_2").assertDoesNotExist()
    }

    @Test
    fun populatedGridRespectsSeeAllMultiNumberAndIndependentCallVersusDetails() {
        val repo = FakeStarRepository(buildSampleContacts())
        var calledNumber: String? = null
        val listState = LazyListState()

        compose.setContent {
            AuraTheme(reducedMotion = true) {
                ContactsScreen(
                    contactsRepository = repo,
                    listState = listState,
                    simAccounts = listOf(SimAccount("s1", "SIM 1", 0)),
                    onCallClick = { num, _ -> calledNumber = num },
                    onCustomizePoster = {}
                )
            }
        }

        // First 4 displayed initially; 5th hidden behind "See all"
        compose.onNodeWithTag("favorites_grid").assertIsDisplayed()
        compose.onNodeWithTag("favorite_card_1").assertIsDisplayed()
        compose.onNodeWithTag("favorite_card_4").assertIsDisplayed()
        compose.onNodeWithTag("favorite_card_5").assertDoesNotExist()
        compose.onNodeWithTag("favorite_call_1").assertHeightIsAtLeast(48.dp)

        // Expand with See all -> 5th Unicode favorite card appears
        compose.onNodeWithTag("favorites_see_all_button").performClick()
        compose.onNodeWithTag("favorite_card_5").assertIsDisplayed()

        // Tap single-number card call icon -> places call WITHOUT opening Contact Details
        compose.onNodeWithTag("favorite_call_1").performClick()
        assertEquals("+91 98400 10001", calledNumber)
        assertEquals(0, compose.onAllNodesWithText("Favourite").fetchSemanticsNodes().size)

        // Tap multi-number card (Alex) call icon -> shows distinct number chooser instead of guessing
        compose.onNodeWithTag("favorite_call_3").performClick()
        compose.onNodeWithText("Call Alex").assertIsDisplayed()
        compose.onNodeWithText("+1 555 210 9903").performClick()
        assertEquals("+1 555 210 9903", calledNumber)

        // Tap card body on Nanna -> opens Contact Details
        compose.onNodeWithTag("favorite_card_2").performClick()
        compose.onNodeWithText("Edit").assertIsDisplayed()
    }

    @Test
    fun disabledCallOnEmptyNumberLongPressRemoveNarrowWidthLargeFontAndFastScroll() {
        val initial = buildSampleContacts().map {
            if (it.id == 6L) it.copy(isStarred = true) else it
        }
        val repo = FakeStarRepository(initial)
        val listState = LazyListState()

        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1.5f)) {
                AuraTheme(reducedMotion = true) {
                    Box(modifier = Modifier.width(290.dp)) {
                        ContactsScreen(
                            contactsRepository = repo,
                            listState = listState,
                            onCallClick = { _, _ -> },
                            onCustomizePoster = {}
                        )
                    }
                }
            }
        }

        // Contact without number has disabled call icon on its Favorite card
        compose.onNodeWithTag("favorites_see_all_button").performClick()
        compose.onNodeWithTag("favorite_call_6").assertIsNotEnabled()

        // Long-press card removes favorite via toggleStar
        compose.onNodeWithTag("favorite_card_6").performTouchInput { longClick() }
        compose.onNodeWithText("Remove from favorites").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertTrue(repo.toggleCalls.contains(6L to false))

        // Fast-scroll rail stays accurately aligned after toggling favorites
        compose.onNodeWithTag("contacts_fast_scroll_item_N").performTouchInput { click() }
        compose.waitForIdle()
        compose.onAllNodesWithText("Nanna").assertCountEquals(2)
        compose.onAllNodesWithText("Nanna")[1].assertIsDisplayed()
    }

    @Test
    fun captureEmptyAndPopulatedFavoritesScreenshots() {
        var usePopulated by mutableStateOf(false)
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val emptyRepo = FakeStarRepository(buildSampleContacts().map { it.copy(isStarred = false) })
        val populatedRepo = FakeStarRepository(buildSampleContacts())

        compose.setContent {
            AuraTheme(reducedMotion = true) {
                ContactsScreen(
                    contactsRepository = if (usePopulated) populatedRepo else emptyRepo,
                    onCallClick = { _, _ -> },
                    onCustomizePoster = {}
                )
            }
        }

        fun saveBitmap(filename: String, bmp: Bitmap) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$filename.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/aura_redesign")
            }
            ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)?.let { uri ->
                ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }

        compose.waitForIdle()
        saveBitmap("fav_01_empty", compose.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap())

        compose.runOnIdle { usePopulated = true }
        compose.waitForIdle()
        saveBitmap("fav_02_populated_2col", compose.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap())

        compose.onNodeWithTag("favorites_add_button").performClick()
        compose.waitForIdle()
        saveBitmap("fav_03_picker_sheet", compose.onNodeWithTag("favorites_picker_sheet").captureToImage().asAndroidBitmap())
    }
}
