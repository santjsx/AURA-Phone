package com.aura.phone.ui.call

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.phone.R
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallCapabilities
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CallScreenLayoutStabilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val dtmfTags = listOf(
        "in_call_dtmf_1", "in_call_dtmf_2", "in_call_dtmf_3",
        "in_call_dtmf_4", "in_call_dtmf_5", "in_call_dtmf_6",
        "in_call_dtmf_7", "in_call_dtmf_8", "in_call_dtmf_9",
        "in_call_dtmf_star", "in_call_dtmf_0", "in_call_dtmf_hash"
    )

    @Test
    fun callerCardControlsAndDtmfKeypadMaintainZeroDisplacementAcrossCallUpdates() {
        var callState by mutableStateOf(
            CallSnapshot(
                id = "call-1",
                number = "+15551234567",
                displayName = "Unknown Caller",
                state = CallState.ACTIVE,
                isIncoming = false,
                capabilities = CallCapabilities(canHold = true, canMute = true)
            )
        )
        var spamNotice by mutableStateOf<CallSpamDisplayInfo?>(null)
        var isMuted by mutableStateOf(false)
        var audioRoute by mutableStateOf(AudioRoute.EARPIECE)

        composeRule.setContent {
            AuraTheme {
                UnifiedCallScreen(
                    call = callState,
                    isMuted = isMuted,
                    audioRoute = audioRoute,
                    spamNotice = spamNotice,
                    onAnswer = {},
                    onDecline = {},
                    onEndCall = {},
                    onMuteToggle = { isMuted = !isMuted },
                    onHoldToggle = {},
                    onAudioRouteSelect = { audioRoute = it },
                    onDtmfDigitPress = {},
                    onDtmfDigitRelease = {}
                )
            }
        }
        composeRule.waitForIdle()

        val endLabel = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.action_end_call)
        val cardBefore = composeRule.onNodeWithTag("caller_identity_card").getUnclippedBoundsInRoot()
        val endBefore = composeRule.onNodeWithContentDescription(endLabel).getUnclippedBoundsInRoot()
        val speakerBefore = composeRule.onNodeWithTag("call_control_speaker").getUnclippedBoundsInRoot()
        val muteBefore = composeRule.onNodeWithTag("call_control_mute").getUnclippedBoundsInRoot()

        // 1. Asynchronous spam classification arrival & contact name update must not shift caller card or buttons
        composeRule.runOnUiThread {
            spamNotice = CallSpamDisplayInfo(
                label = "Suspected spam",
                detail = "Reported telemarketer",
                severity = CallSpamSeverity.SUSPECTED_SPAM
            )
            callState = callState.copy(displayName = "Telemarketer Co.")
            isMuted = true
            audioRoute = AudioRoute.SPEAKER
        }
        composeRule.waitForIdle()

        assertRectEquals("caller_identity_card", cardBefore, composeRule.onNodeWithTag("caller_identity_card").getUnclippedBoundsInRoot())
        assertRectEquals("end_call", endBefore, composeRule.onNodeWithContentDescription(endLabel).getUnclippedBoundsInRoot())
        assertRectEquals("speaker", speakerBefore, composeRule.onNodeWithTag("call_control_speaker").getUnclippedBoundsInRoot())
        assertRectEquals("mute", muteBefore, composeRule.onNodeWithTag("call_control_mute").getUnclippedBoundsInRoot())

        // 2. Open in-call DTMF keypad and type 12 digits; all 12 keys and END CALL remain anchored
        composeRule.onNodeWithContentDescription("Keypad").performClick()
        composeRule.waitForIdle()

        val initialDtmfBounds = dtmfTags.associateWith { tag ->
            composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        }

        dtmfTags.forEach { tag ->
            composeRule.onNodeWithTag(tag).performClick()
        }
        composeRule.waitForIdle()

        assertRectEquals("end_call_after_dtmf", endBefore, composeRule.onNodeWithContentDescription(endLabel).getUnclippedBoundsInRoot())
        initialDtmfBounds.forEach { (tag, expected) ->
            assertRectEquals(tag, expected, composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot())
        }
    }

    @Test
    fun addCallControlInvokesCallbackWhenActiveOrHeld() {
        var callState by mutableStateOf(
            CallSnapshot(
                id = "call-active",
                number = "+15551234567",
                displayName = "Aria",
                state = CallState.ACTIVE,
                isIncoming = false,
                capabilities = CallCapabilities(canHold = true, canMute = true)
            )
        )
        var addCallClicks by mutableIntStateOf(0)

        composeRule.setContent {
            AuraTheme {
                UnifiedCallScreen(
                    call = callState,
                    isMuted = false,
                    audioRoute = AudioRoute.EARPIECE,
                    onAnswer = {},
                    onDecline = {},
                    onEndCall = {},
                    onMuteToggle = {},
                    onHoldToggle = {},
                    onAudioRouteSelect = {},
                    onAddCall = { addCallClicks++ },
                    onDtmfDigitPress = {},
                    onDtmfDigitRelease = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("call_control_add").performClick()
        assertEquals(1, addCallClicks)

        composeRule.runOnUiThread {
            callState = callState.copy(state = CallState.ON_HOLD)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("call_control_add").performClick()
        assertEquals(2, addCallClicks)
    }

    private fun assertRectEquals(label: String, expected: DpRect, actual: DpRect) {
        assertEquals("$label left shifted", expected.left.value, actual.left.value, 0.5f)
        assertEquals("$label top shifted", expected.top.value, actual.top.value, 0.5f)
        assertEquals("$label right shifted", expected.right.value, actual.right.value, 0.5f)
        assertEquals("$label bottom shifted", expected.bottom.value, actual.bottom.value, 0.5f)
    }
}
