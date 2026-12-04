package com.aura.phone.ui.call

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.phone.R
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallCapabilities
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.ui.postcall.PostCallSummaryScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LockScreenCallActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun activeKeypadKeepsEndCallAnchoredAndDeliversDigits() {
        val events = mutableListOf<String>()
        compose.setContent {
            ActiveCallScreen(
                CallSnapshot("active", "5550101", "Morgan", CallState.ACTIVE, false),
                isMuted = false,
                audioRoute = AudioRoute.EARPIECE,
                onMuteToggle = {},
                onHoldToggle = {},
                onAudioRouteToggle = {},
                onEndCall = { events += "end" },
                onDtmfDigitPress = { events += "press $it" },
                onDtmfDigitRelease = { events += "release $it" }
            )
        }
        val endLabel = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.action_end_call)
        val end = compose.onNodeWithContentDescription(endLabel)
        val initial = end.getUnclippedBoundsInRoot()
        compose.onNodeWithContentDescription("Keypad").performClick()
        assertEquals(initial, end.getUnclippedBoundsInRoot())
        compose.onNodeWithContentDescription("5, JKL").performClick()
        end.performClick()
        compose.runOnIdle { assertEquals(listOf("press 5", "release 5", "end"), events) }
    }

    @Test fun expandedControlsShowFourColumnGridAndAnchorEndCall() {
        compose.setContent {
            ActiveCallScreen(
                CallSnapshot(
                    "active2",
                    "5550101",
                    "Morgan",
                    CallState.ACTIVE,
                    false,
                    capabilities = CallCapabilities(canHold = true, canMute = true, supportsVideo = false)
                ),
                isMuted = false,
                audioRoute = AudioRoute.EARPIECE,
                onMuteToggle = {},
                onHoldToggle = {},
                onAudioRouteToggle = {},
                onEndCall = {},
                onDtmfDigitPress = {},
                onDtmfDigitRelease = {}
            )
        }
        val endLabel = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.action_end_call)
        val end = compose.onNodeWithContentDescription(endLabel)
        val before = end.getUnclippedBoundsInRoot()
        compose.onNodeWithContentDescription("More call controls").performClick()
        compose.onNodeWithText("Record").assertIsDisplayed()
        compose.onNodeWithText("Video call").assertIsDisplayed()
        compose.onNodeWithText("Contact").assertIsDisplayed()
        compose.onNodeWithText("Block").assertIsDisplayed()
        compose.onNodeWithText("Note").assertIsDisplayed()
        assertEquals(before, end.getUnclippedBoundsInRoot())
    }

    @Test fun postCallDisplaysFrozenDurationAndThreeColumnActions() {
        compose.setContent {
            PostCallSummaryScreen(
                call = CallSnapshot("ended", "+15550101", "Morgan", CallState.DISCONNECTED, false),
                frozenDurationSeconds = 75L,
                isContactSaved = true,
                onRedial = {},
                onDismiss = {}
            )
        }
        compose.onNodeWithText("Call ended").assertIsDisplayed()
        compose.onNodeWithText("01:15").assertIsDisplayed()
        compose.onNodeWithText("Call back").assertIsDisplayed()
        compose.onNodeWithText("Message").assertIsDisplayed()
        compose.onNodeWithText("Contact").assertIsDisplayed()
        compose.onNodeWithText("Note").assertIsDisplayed()
        compose.onNodeWithText("Remind me").assertIsDisplayed()
        compose.onNodeWithText("Close").assertIsDisplayed()
    }

    @Test fun lockedIncomingCallHoldRevealsAlignedTargetsAndLiftHides() {
        var answered = 0
        var declined = 0
        compose.setContent {
            IncomingCallScreen(
                call = CallSnapshot("test", "5550101", "AURA Test", CallState.RINGING_INCOMING, true),
                isLocked = true,
                hasVoicemailConfigured = true,
                onAnswer = { answered++ },
                onDecline = { declined++ }
            )
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val answerLabel = context.getString(R.string.action_answer)
        val declineLabel = context.getString(R.string.action_decline)
        val handle = compose.onNodeWithContentDescription("Incoming call control. Hold to reveal answer and decline.")

        // Quick tap must NOT reveal Answer or Decline
        handle.performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(answerLabel).assertDoesNotExist()
        compose.onNodeWithContentDescription(declineLabel).assertDoesNotExist()

        // Press and hold reveals aligned Decline (left) & Answer (right)
        handle.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(150)
        compose.waitForIdle()

        val answer = compose.onNodeWithContentDescription(answerLabel)
        val decline = compose.onNodeWithContentDescription(declineLabel)
        answer.assertIsDisplayed()
        decline.assertIsDisplayed()
        val a = answer.getUnclippedBoundsInRoot()
        val d = decline.getUnclippedBoundsInRoot()
        assertEquals(a.top, d.top)
        assertEquals(a.bottom, d.bottom)
        assertTrue(a.right - a.left >= 64.dp && d.right - d.left >= 64.dp)
        assertTrue(d.right <= a.left)

        // Lifting the finger hides Answer & Decline without answering/declining
        handle.performTouchInput { up() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription(answerLabel).assertDoesNotExist()
        compose.onNodeWithContentDescription(declineLabel).assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, answered); assertEquals(0, declined) }

        // Hold + short drag & lift hides without answering/declining
        handle.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(150)
        handle.performTouchInput {
            moveBy(Offset(with(compose.density) { 20.dp.toPx() }, 0f), delayMillis = 60)
            up()
        }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(0, answered); assertEquals(0, declined) }

        // Hold + slide left declines; hold + slide right answers
        handle.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(150)
        handle.performTouchInput {
            moveBy(Offset(-with(compose.density) { 96.dp.toPx() }, 0f), delayMillis = 120)
            up()
        }
        compose.runOnIdle { assertEquals(0, answered); assertEquals(1, declined) }

        handle.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(150)
        handle.performTouchInput {
            moveBy(Offset(with(compose.density) { 96.dp.toPx() }, 0f), delayMillis = 120)
            up()
        }
        compose.runOnIdle { assertEquals(1, answered); assertEquals(1, declined) }
    }
}
