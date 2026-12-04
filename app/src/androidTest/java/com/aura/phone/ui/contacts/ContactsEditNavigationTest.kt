package com.aura.phone.ui.contacts

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import android.provider.ContactsContract
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import com.aura.phone.core.contacts.ContactDetailsFull
import com.aura.phone.core.contacts.ContactGroupItem
import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.contacts.EditableContactDraft
import com.aura.phone.core.contacts.EditableContactPhone
import com.aura.phone.core.contacts.MyProfileCard
import com.aura.phone.core.designsystem.components.isolateBackgroundWhen
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.ui.navigation.FloatingDialerNavigation
import com.aura.phone.ui.navigation.MainDestination
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test

class ContactsEditNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun grantContactsPermissions() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.executeShellCommand("pm grant ${ctx.packageName} android.permission.READ_CONTACTS").close()
        automation.executeShellCommand("pm grant ${ctx.packageName} android.permission.WRITE_CONTACTS").close()
    }

    private fun saveScreenshot(name: String, useUiAutomation: Boolean = false) {
        composeRule.waitForIdle()
        val bmp = if (useUiAutomation) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        } else {
            composeRule.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/aura_redesign")
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            resolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private class FakeEditableContactsRepository(
        private val loadDelayMillis: Long = 0L
    ) : ContactsRepository {
        val contactsFlow = MutableStateFlow(
            listOf(
                ContactItem(
                    id = 42L,
                    lookupKey = "elena_k",
                    displayName = "Elena Vance",
                    isStarred = true,
                    phones = listOf(
                        ContactPhone("+1 555 010 1234", "+15550101234", "Mobile", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE),
                        ContactPhone("+1 555 010 5678", "+15550105678", "Work", ContactsContract.CommonDataKinds.Phone.TYPE_WORK)
                    )
                ),
                ContactItem(
                    id = 43L,
                    lookupKey = "marcus_k",
                    displayName = "Marcus Cole",
                    isStarred = false,
                    phones = listOf(
                        ContactPhone("+1 555 010 9999", "+15550109999", "Mobile", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                    )
                )
            )
        )
        var loadCalls = 0
        var updateCalls = 0
        var lastUpdatedDraft: EditableContactDraft? = null

        override fun getContacts(): Flow<List<ContactItem>> = contactsFlow
        override fun getStarredContacts(): Flow<List<ContactItem>> = MutableStateFlow(contactsFlow.value.filter { it.isStarred })
        override suspend fun toggleStar(contactId: Long, isStarred: Boolean): Boolean = true
        override suspend fun isContact(number: String): Boolean = true
        override suspend fun findLookupKeyByNumber(number: String): String? = null
        override suspend fun getMyProfile(): MyProfileCard? = null
        override suspend fun getContactGroups(): List<ContactGroupItem> = emptyList()

        override suspend fun loadFullContactDetails(contactId: Long): ContactDetailsFull? {
            loadCalls++
            if (loadDelayMillis > 0L) delay(loadDelayMillis)
            val contact = contactsFlow.value.firstOrNull { it.id == contactId } ?: return null
            val parts = contact.displayName.split(" ", limit = 2)
            return ContactDetailsFull(
                contactId = contact.id,
                lookupKey = contact.lookupKey,
                rawContactId = contact.id,
                displayName = contact.displayName,
                draft = EditableContactDraft(
                    contactId = contact.id,
                    lookupKey = contact.lookupKey,
                    firstName = parts.getOrNull(0).orEmpty(),
                    surname = parts.getOrNull(1).orEmpty(),
                    phones = contact.phones.map { EditableContactPhone(it.number, it.type) },
                    starred = contact.isStarred
                )
            )
        }

        override suspend fun updateContact(draft: EditableContactDraft): Boolean {
            updateCalls++
            lastUpdatedDraft = draft
            val updatedName = listOf(draft.firstName.trim(), draft.surname.trim()).filter { it.isNotBlank() }.joinToString(" ")
            contactsFlow.value = contactsFlow.value.map { item ->
                if (item.id == draft.contactId) {
                    item.copy(
                        displayName = updatedName.ifBlank { item.displayName },
                        phones = draft.phones.map {
                            ContactPhone(it.number, it.number.replace(" ", ""), "Mobile", it.type)
                        }
                    )
                } else item
            }
            return true
        }
    }

    @Test
    fun editOpensDirectlyInForeground_dismissesDetails_hidesBottomNav_andRestoresOnCloseAndSave() {
        val repo = FakeEditableContactsRepository()
        var openedEditorCount by mutableIntStateOf(0)
        var callClicks by mutableIntStateOf(0)

        composeRule.setContent {
            AuraTheme(reducedMotion = true) {
                var editorDraft by remember { mutableStateOf<EditableContactDraft?>(null) }

                Box(Modifier.fillMaxSize()) {
                    ContactsScreen(
                        contactsRepository = repo,
                        onCallClick = { _, _ -> callClicks++ },
                        onCustomizePoster = {},
                        onOpenContactEditor = { draft ->
                            openedEditorCount++
                            editorDraft = draft
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .isolateBackgroundWhen(editorDraft != null)
                    )

                    if (editorDraft == null) {
                        FloatingDialerNavigation(
                            selectedDestination = MainDestination.CONTACTS,
                            onSelectDestination = {},
                            onOpenDialpad = {},
                            onOpenSearch = {},
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }

                    editorDraft?.let { draft ->
                        BackHandler { editorDraft = null }
                        ContactEditorOverlay(
                            initialDraft = draft,
                            contactsRepository = repo,
                            onSaved = { editorDraft = null },
                            onDismiss = { editorDraft = null }
                        )
                    }
                }
            }
        }

        // Open Contact Details bottom sheet
        composeRule.onAllNodesWithText("Elena Vance")[0].performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Call history").assertIsDisplayed()
        composeRule.onNodeWithText("Share contact").assertIsDisplayed()
        composeRule.onNodeWithText("Edit").assertIsDisplayed()
        saveScreenshot("verify_edit_details_before", useUiAutomation = true)

        // Tap Edit ONCE
        composeRule.onNodeWithText("Edit").performClick()
        composeRule.waitForIdle()

        // Editor must appear directly in the foreground without manual swipe, sheet dismissed, nav hidden
        composeRule.onNodeWithText("Edit contact").assertIsDisplayed()
        composeRule.onNodeWithText("Save").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Edit").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Call history").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Share contact").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Recent").fetchSemanticsNodes().size)
        // Background list remains hidden from accessibility & pointer input while editor is active
        var cursor = composeRule.onNodeWithText("Marcus Cole").fetchSemanticsNode()
        var hiddenByAncestor = false
        while (true) {
            if (cursor.config.any { it.key.name == "InvisibleToUser" || it.key.name == "HideFromAccessibility" }) {
                hiddenByAncestor = true
                break
            }
            cursor = cursor.parent ?: break
        }
        org.junit.Assert.assertTrue("Background contact row must be hidden from TalkBack", hiddenByAncestor)
        assertEquals(1, openedEditorCount)
        saveScreenshot("verify_edit_contact_foreground", useUiAutomation = true)

        // Close editor -> returns to Contacts with bottom nav restored and no stale details sheet
        composeRule.onNodeWithContentDescription("Close editor").performClick()
        composeRule.waitForIdle()

        assertEquals(0, composeRule.onAllNodesWithText("Edit contact").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Call history").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Recent").assertIsDisplayed()
        composeRule.onAllNodesWithText("Elena Vance")[0].assertIsDisplayed()

        // Open again, modify name, Save -> persists & exits cleanly
        composeRule.onAllNodesWithText("Elena Vance")[0].performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Edit").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Elena").performTextReplacement("Evelyn")
        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitForIdle()

        assertEquals(1, repo.updateCalls)
        assertNotNull(repo.lastUpdatedDraft)
        assertEquals("Evelyn", repo.lastUpdatedDraft?.firstName)
        composeRule.onAllNodesWithText("Evelyn Vance")[0].assertIsDisplayed()
        composeRule.onNodeWithText("Recent").assertIsDisplayed()
        assertEquals(0, callClicks)
    }

    @Test
    fun rapidEditTapsGuardAgainstDuplicateOpens_andStandaloneModeAlsoDismissesSheet() {
        val repo = FakeEditableContactsRepository(loadDelayMillis = 120L)

        composeRule.setContent {
            AuraTheme(reducedMotion = true) {
                ContactsScreen(
                    contactsRepository = repo,
                    onCallClick = { _, _ -> },
                    onCustomizePoster = {}
                )
            }
        }

        composeRule.onAllNodesWithText("Elena Vance")[0].performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Edit").assertIsDisplayed()

        // Double tap rapidly during async detail loading
        val editNode = composeRule.onNodeWithText("Edit")
        editNode.performClick()
        runCatching { editNode.performClick() }

        composeRule.waitUntil(timeoutMillis = 3000L) {
            composeRule.onAllNodesWithText("Edit contact").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        assertEquals(1, repo.loadCalls)
        assertEquals(0, composeRule.onAllNodesWithText("Customize poster").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Edit contact").assertIsDisplayed()
        composeRule.onNodeWithText("Save").assertIsDisplayed()
    }
}
