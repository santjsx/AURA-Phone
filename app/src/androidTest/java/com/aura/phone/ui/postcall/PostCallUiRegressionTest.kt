package com.aura.phone.ui.postcall

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.aura.phone.core.contacts.ContactResolutionState
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.ui.call.UnifiedCallScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PostCallUiRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun savedContactDisplaysContactActionAndSameSlotBoundsAsAddContact() {
        var resolutionState by mutableStateOf(ContactResolutionState.RESOLVING)
        var isSaved by mutableStateOf(false)
        var interactions = 0

        val call = CallSnapshot(
            id = "pc-1",
            number = "+919876543210",
            displayName = "Ananya Rao",
            state = CallState.DISCONNECTED,
            isIncoming = false,
            disconnectReason = "Call ended",
            finalDurationSeconds = 75L
        )

        composeRule.setContent {
            AuraTheme {
                UnifiedCallScreen(
                    call = call,
                    frozenDurationSeconds = 75L,
                    isContactSaved = isSaved,
                    contactResolutionState = resolutionState,
                    onAnswer = {},
                    onDecline = {},
                    onEndCall = {},
                    onMuteToggle = {},
                    onHoldToggle = {},
                    onAudioRouteSelect = {},
                    onDtmfDigitPress = {},
                    onDtmfDigitRelease = {},
                    onPostCallInteraction = { interactions++ }
                )
            }
        }

        // Resolving state keeps Contact slot disabled without misleading "Add contact"
        composeRule.waitForIdle()
        val resolvingNode = composeRule.onNodeWithText("Contact")
        resolvingNode.assertIsDisplayed().assertIsNotEnabled()
        val resolvingBounds = resolvingNode.getUnclippedBoundsInRoot()

        // Saved contact transitions to enabled "Contact" in identical layout slot
        composeRule.runOnUiThread {
            isSaved = true
            resolutionState = ContactResolutionState.SAVED_CONTACT
        }
        composeRule.waitForIdle()
        val savedNode = composeRule.onNodeWithText("Contact")
        savedNode.assertIsDisplayed().assertIsEnabled()
        val savedBounds = savedNode.getUnclippedBoundsInRoot()

        assertEquals(resolvingBounds.left.value, savedBounds.left.value, 0.5f)
        assertEquals(resolvingBounds.top.value, savedBounds.top.value, 0.5f)
        assertEquals(resolvingBounds.right.value, savedBounds.right.value, 0.5f)
        assertEquals(resolvingBounds.bottom.value, savedBounds.bottom.value, 0.5f)

        // Status label and duration match user-facing expectations (never "LOCAL")
        composeRule.onNodeWithText("Call ended").assertIsDisplayed()
        composeRule.onNodeWithText("01:15").assertIsDisplayed()

        // Opening Note dialog signals interaction and stays open
        composeRule.onNodeWithText("Note").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Call note").assertIsDisplayed()
        assertTrue(interactions > 0)
    }

    @Test
    fun unsavedNumberDisplaysAddContactAndPrivateNumberDisablesAction() {
        var number by mutableStateOf("+15551234567")
        var state by mutableStateOf(ContactResolutionState.UNSAVED_NUMBER)

        composeRule.setContent {
            AuraTheme {
                PostCallSummaryScreen(
                    call = CallSnapshot(
                        id = "pc-2",
                        number = number,
                        displayName = if (number.isBlank()) "Private Number" else number,
                        state = CallState.DISCONNECTED,
                        isIncoming = true
                    ),
                    frozenDurationSeconds = 12L,
                    isContactSaved = false,
                    contactResolutionState = state,
                    onRedial = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Add contact").assertIsDisplayed().assertIsEnabled()

        composeRule.runOnUiThread {
            number = ""
            state = ContactResolutionState.PRIVATE_OR_UNAVAILABLE
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Contact").assertIsDisplayed().assertIsNotEnabled()
    }
}
