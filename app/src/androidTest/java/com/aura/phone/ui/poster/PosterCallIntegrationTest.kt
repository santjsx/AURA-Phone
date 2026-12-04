package com.aura.phone.ui.poster

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.poster.PosterRepository
import com.aura.phone.core.poster.PosterResolutionState
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterBackground
import com.aura.phone.core.poster.model.PosterPresets
import com.aura.phone.ui.call.UnifiedCallScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PosterCallIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun incomingAndOutgoingCallsRenderSavedCustomPosterAndFallbackSafelyWhenMissing() {
        var posterState: ContactPoster? = PosterPresets.VICE_CITY.poster.copy(
            id = "custom_poster",
            contactLookupKey = "k_alice",
            presetId = "custom",
            background = PosterBackground.Monogram("#4E3EA1")
        )
        var callState = CallSnapshot(
            id = "call_1",
            number = "+1 555 210 1001",
            displayName = "Alice Bennett",
            state = CallState.RINGING_INCOMING,
            isIncoming = true,
            isSavedContact = true
        )

        val tick = androidx.compose.runtime.mutableIntStateOf(0)

        composeRule.setContent {
            tick.intValue
            AuraTheme {
                UnifiedCallScreen(
                    call = callState,
                    poster = posterState,
                    onAnswer = {},
                    onDecline = {},
                    onEndCall = {},
                    onMuteToggle = {},
                    onHoldToggle = {},
                    onAudioRouteSelect = {},
                    onDtmfDigitPress = {},
                    onDtmfDigitRelease = {}
                )
            }
        }

        // Incoming call renders saved custom poster and identity without duplicate text
        composeRule.onNodeWithTag("caller_poster_stage").assertIsDisplayed()
        composeRule.onNodeWithText("Alice Bennett").assertIsDisplayed()

        // Transition to Outgoing / Active keeps custom poster visible
        composeRule.runOnUiThread {
            callState = callState.copy(state = CallState.ACTIVE, isIncoming = false)
            tick.intValue++
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("caller_poster_stage").assertIsDisplayed()

        // Removing custom poster restores default CallerIdentityStage cleanly
        composeRule.runOnUiThread {
            posterState = null
            tick.intValue++
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("caller_poster_stage").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("caller_identity_card").assertIsDisplayed()
    }

    @Test
    fun resolvingPosterShowsNeutralStageWithoutDefaultFlashThenRevealsPosterDirectly() {
        var posterState: ContactPoster? = null
        var resolutionState = PosterResolutionState.RESOLVING_POSTER
        val callState = CallSnapshot(
            id = "call_no_flash",
            number = "+1 555 210 1002",
            displayName = "Elena Vance",
            state = CallState.DIALING,
            isIncoming = false,
            isSavedContact = true
        )
        val tick = androidx.compose.runtime.mutableIntStateOf(0)

        composeRule.setContent {
            tick.intValue
            AuraTheme {
                UnifiedCallScreen(
                    call = callState,
                    poster = posterState,
                    posterResolutionState = resolutionState,
                    onAnswer = {},
                    onDecline = {},
                    onEndCall = {},
                    onMuteToggle = {},
                    onHoldToggle = {},
                    onAudioRouteSelect = {},
                    onDtmfDigitPress = {},
                    onDtmfDigitRelease = {}
                )
            }
        }

        // While resolving, neither default CallerIdentityStage nor poster stage flashes
        composeRule.onNodeWithTag("poster_resolving_stage").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("caller_identity_card").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("caller_poster_stage").fetchSemanticsNodes().size)

        // Once resolved, PosterSurface appears directly without ever showing CallerIdentityStage
        composeRule.runOnUiThread {
            posterState = PosterPresets.VICE_CITY.poster.copy(
                id = "poster_elena",
                contactLookupKey = "k_elena",
                background = PosterBackground.Monogram("#3D2C6E")
            )
            resolutionState = PosterResolutionState.POSTER_AVAILABLE
            tick.intValue++
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("caller_poster_stage").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("caller_identity_card").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("poster_resolving_stage").fetchSemanticsNodes().size)
    }

    @Test
    fun previewModeIsolatesSimulatedCallControlsWithoutTriggeringRealTelecom() {
        val fakeRepo = object : PosterRepository {
            override fun getPosterForContact(lookupKey: String): Flow<ContactPoster?> = flowOf(null)
            override fun getGlobalPoster(): Flow<ContactPoster> = flowOf(PosterPresets.VICE_CITY.poster)
            override fun resolvePoster(lookupKey: String?): Flow<ContactPoster> = flowOf(PosterPresets.VICE_CITY.poster)
            override suspend fun savePoster(poster: ContactPoster): Boolean = true
            override suspend fun deletePoster(lookupKey: String): Boolean = true
            override suspend fun importPhotoAsset(sourceUri: android.net.Uri): String? = null
        }
        composeRule.setContent {
            AuraTheme {
                PosterStudioScreen(
                    posterRepository = fakeRepo,
                    contactLookupKey = "k1",
                    contactName = "Ada",
                    onDismiss = {},
                    onSaved = {}
                )
            }
        }
        composeRule.onNodeWithText("Preview").performClick()
        composeRule.onNodeWithTag("poster_live_preview_controls").assertIsDisplayed()
        composeRule.onNodeWithText("Outgoing").performClick()
        composeRule.onNodeWithText("Calling…").assertIsDisplayed()
    }
}
