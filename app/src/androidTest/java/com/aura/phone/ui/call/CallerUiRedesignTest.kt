package com.aura.phone.ui.call

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.phone.core.contacts.ContactResolutionState
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.model.AudioEndpointInfo
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallCapabilities
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.model.ConferenceParticipant
import com.aura.phone.core.model.SimAccount
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterBackground
import com.aura.phone.core.poster.model.PosterTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CallerUiRedesignTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun saveScreenshot(name: String) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        composeRule.waitForIdle()
        val bmp = try {
            composeRule.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
        } catch (_: Throwable) {
            Thread.sleep(300)
            composeRule.waitForIdle()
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

    @Test
    fun captureAndVerifyAllCallerStates() {
        var callState by mutableStateOf(
            CallSnapshot(
                id = "call-1",
                number = "+1 (305) 555-0148",
                displayName = "Lucia Caminos",
                state = CallState.DIALING,
                isIncoming = false,
                simAccount = SimAccount("s1", "SIM 1", 0),
                capabilities = CallCapabilities(canHold = true, canMute = true)
            )
        )
        var isContactSaved by mutableStateOf(true)
        var contactResolutionState by mutableStateOf(ContactResolutionState.SAVED_CONTACT)
        var dtmfPressedCount by mutableIntStateOf(0)
        var contactClicks by mutableIntStateOf(0)
        var messageClicks by mutableIntStateOf(0)
        var callBackClicks by mutableIntStateOf(0)
        var endClicks by mutableIntStateOf(0)
        var closeClicks by mutableIntStateOf(0)

        composeRule.setContent {
            AuraTheme(reducedMotion = true) {
                UnifiedCallScreen(
                    call = callState,
                    isMuted = false,
                    audioRoute = AudioRoute.EARPIECE,
                    isContactSaved = isContactSaved,
                    contactResolutionState = contactResolutionState,
                    frozenDurationSeconds = if (callState.state == CallState.DISCONNECTED) 102L else null,
                    onAnswer = {},
                    onDecline = {},
                    onEndCall = { endClicks++ },
                    onMuteToggle = {},
                    onHoldToggle = {},
                    onAudioRouteSelect = {},
                    onAddCall = {},
                    onDtmfDigitPress = { dtmfPressedCount++ },
                    onDtmfDigitRelease = {},
                    onCallBack = { callBackClicks++ },
                    onMessage = { messageClicks++ },
                    onOpenContact = { contactClicks++ },
                    onClosePostCall = { closeClicks++ }
                )
            }
        }

        // 1. Outgoing / Dialing
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Calling…").assertIsDisplayed()
        composeRule.onNodeWithText("Lucia Caminos").assertIsDisplayed()
        composeRule.onNodeWithText("SIM 1").assertIsDisplayed()
        composeRule.onNodeWithTag("call_control_speaker").assertIsDisplayed()
        composeRule.onNodeWithTag("call_control_mute").assertIsDisplayed()
        composeRule.onNodeWithTag("call_control_hold").assertIsDisplayed()
        composeRule.onNodeWithTag("call_control_add").assertIsDisplayed()
        saveScreenshot("caller_01_dialing")

        // 2. Active ongoing call
        composeRule.runOnUiThread {
            callState = callState.copy(
                state = CallState.ACTIVE,
                connectTimeMillis = System.currentTimeMillis() - 102_000L
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("On call").assertIsDisplayed()
        saveScreenshot("caller_02_active")

        // 3. Expanded Horizon controls ("More")
        composeRule.onNodeWithContentDescription("More call controls").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Contact").assertIsDisplayed()
        composeRule.onNodeWithText("Note").assertIsDisplayed()
        composeRule.onNodeWithText("Video call").assertIsDisplayed()
        composeRule.onNodeWithText("Record").assertIsDisplayed()
        composeRule.onNodeWithText("Block").assertIsDisplayed()
        saveScreenshot("caller_03_expanded")

        composeRule.onNodeWithText("Contact").performClick()
        assertEquals(1, contactClicks)

        // 4. Open Horizon DTMF Keypad
        composeRule.onNodeWithContentDescription("Collapse call controls").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Keypad").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("in_call_dtmf_4").performClick()
        composeRule.onNodeWithTag("in_call_dtmf_2").performClick()
        composeRule.onNodeWithTag("in_call_dtmf_hash").performClick()
        assertTrue("Expected DTMF callbacks", dtmfPressedCount >= 3)
        saveScreenshot("caller_04_keypad")

        composeRule.onNodeWithContentDescription("Keypad").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("End call").performClick()
        assertEquals(1, endClicks)

        // 5. Post-call minimal conversation summary
        composeRule.runOnUiThread {
            callState = callState.copy(state = CallState.DISCONNECTED)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Call ended").assertIsDisplayed()
        composeRule.onNodeWithText("01:42").assertIsDisplayed()
        composeRule.onNodeWithText("Call back").assertIsDisplayed()
        composeRule.onNodeWithText("Message").assertIsDisplayed()
        composeRule.onNodeWithText("Contact").assertIsDisplayed()
        composeRule.onNodeWithText("Note").assertIsDisplayed()
        composeRule.onNodeWithText("Remind me").assertIsDisplayed()
        composeRule.onNodeWithText("Close").assertIsDisplayed()
        saveScreenshot("caller_05_post_call")

        composeRule.onNodeWithText("Call back").performClick()
        composeRule.onNodeWithText("Message").performClick()
        assertEquals(1, callBackClicks)
        assertEquals(1, messageClicks)

        composeRule.runOnUiThread {
            isContactSaved = false
            contactResolutionState = ContactResolutionState.UNSAVED_NUMBER
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Add contact").assertIsDisplayed().assertIsEnabled()

        composeRule.onNodeWithText("Close").performClick()
        assertEquals(1, closeClicks)
    }

    @Test
    fun multiCallConferenceAudioRouteAndQuickReplyHonorHorizonDesign() {
        var isIncomingWaiting by mutableStateOf(false)
        var swapClicks by mutableIntStateOf(0)
        var mergeClicks by mutableIntStateOf(0)
        var selectedEndpointId by mutableStateOf("bt-1")

        val primaryActive = CallSnapshot(
            id = "call-main",
            number = "+1 305 555 0101",
            displayName = "Jason Duval",
            state = CallState.ACTIVE,
            isIncoming = false,
            simAccount = SimAccount("s1", "SIM 1", 0),
            connectTimeMillis = System.currentTimeMillis() - 65_000L,
            capabilities = CallCapabilities(canHold = true, canMute = true, canSwap = true, canMerge = true),
            conferenceParticipants = listOf(
                ConferenceParticipant("p1", "Jason Duval", "+1 305 555 0101", canSeparate = true, canDisconnect = true),
                ConferenceParticipant("p2", "Cal Hampton", "+1 305 555 0172", canSeparate = true, canDisconnect = true)
            )
        )
        val heldSecondary = CallSnapshot(
            id = "call-held",
            number = "+1 305 555 0188",
            displayName = "Boobie Ike",
            state = CallState.ON_HOLD,
            isIncoming = false
        )
        val waitingIncoming = CallSnapshot(
            id = "call-wait",
            number = "+1 305 555 0166",
            displayName = "Dre'Quan Priest",
            state = CallState.RINGING_INCOMING,
            isIncoming = true,
            simAccount = SimAccount("s1", "SIM 1", 0)
        )
        val endpoints = listOf(
            AudioEndpointInfo("ep-1", "Phone earpiece", AudioRoute.EARPIECE, isActive = false),
            AudioEndpointInfo("sp-1", "Speaker", AudioRoute.SPEAKER, isActive = false),
            AudioEndpointInfo("bt-1", "Sony WH-1000XM5", AudioRoute.BLUETOOTH, isActive = true)
        )

        composeRule.setContent {
            AuraTheme(reducedMotion = true) {
                UnifiedCallScreen(
                    call = if (isIncomingWaiting) waitingIncoming else primaryActive,
                    secondaryCall = heldSecondary,
                    hasMultipleCalls = true,
                    audioRoute = AudioRoute.BLUETOOTH,
                    availableAudioRoutes = setOf(AudioRoute.EARPIECE, AudioRoute.SPEAKER, AudioRoute.BLUETOOTH),
                    availableEndpoints = endpoints,
                    activeEndpointId = selectedEndpointId,
                    bluetoothDeviceName = "Sony WH-1000XM5",
                    hasVoicemailConfigured = true,
                    startIncomingRevealed = true,
                    onAnswer = {},
                    onDecline = {},
                    onEndCall = {},
                    onMuteToggle = {},
                    onHoldToggle = {},
                    onSwapCalls = { swapClicks++ },
                    onMergeCalls = { mergeClicks++ },
                    onAudioRouteSelect = {},
                    onSelectAudioEndpoint = { selectedEndpointId = it.id },
                    onDtmfDigitPress = {},
                    onDtmfDigitRelease = {}
                )
            }
        }

        // 1. Multi-call held + conference Horizon controls
        composeRule.waitForIdle()
        composeRule.onNodeWithText("On hold · Boobie Ike").assertIsDisplayed()
        composeRule.onNodeWithText("Swap calls").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Merge").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Manage conference (2)").assertIsDisplayed()
        assertEquals(1, swapClicks)
        assertEquals(1, mergeClicks)
        saveScreenshot("caller_07_multicall_conference")

        // 2. Open Audio Route / Bluetooth selector sheet
        composeRule.onNodeWithTag("call_control_speaker").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Audio route").assertIsDisplayed()
        composeRule.onNodeWithText("Phone earpiece").assertIsDisplayed()
        composeRule.onAllNodesWithText("Sony WH-1000XM5").assertCountEquals(2)
        composeRule.onNodeWithText("Speaker").performClick()
        assertEquals("sp-1", selectedEndpointId)

        // 3. Call waiting / incoming screen with Quick reply
        composeRule.runOnUiThread { isIncomingWaiting = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Incoming call").assertIsDisplayed()
        composeRule.onNodeWithText("Send to Voicemail").assertIsDisplayed()
        saveScreenshot("caller_08_incoming_waiting")
        composeRule.onNodeWithText("Quick reply").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Write a custom message").assertIsDisplayed()
        composeRule.onNodeWithText("Send").assertIsDisplayed()
    }

    @Test
    fun compactViewportLargeFontLongNameAndDisabledControlsStayLegibleAndInteractive() {
        val compactCall = CallSnapshot(
            id = "call-compact",
            number = "+1 305 555 0199",
            displayName = "Alexandria-Montgomery-Whitaker",
            state = CallState.ACTIVE,
            isIncoming = false,
            simAccount = SimAccount("s2", "SIM 2", 1),
            connectTimeMillis = System.currentTimeMillis() - 45_000L,
            capabilities = CallCapabilities(canHold = false, canMute = false)
        )
        val gradientPoster = ContactPoster(
            id = "poster_compact_sunset",
            background = PosterBackground.Gradient(
                topColorHex = "#3A1C3E",
                midColorHex = "#24172C",
                bottomColorHex = "#140D1B"
            ),
            typography = PosterTypography(textColorHex = "#FFF3EB")
        )

        composeRule.setContent {
            AuraTheme(reducedMotion = true) {
                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.35f)
                ) {
                    Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                        UnifiedCallScreen(
                            call = compactCall,
                            isMuted = false,
                            audioRoute = AudioRoute.SPEAKER,
                            poster = gradientPoster,
                            onAnswer = {},
                            onDecline = {},
                            onEndCall = {},
                            onMuteToggle = {},
                            onHoldToggle = {},
                            onAudioRouteSelect = {},
                            onAddCall = {},
                            onDtmfDigitPress = {},
                            onDtmfDigitRelease = {}
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("On call").assertIsDisplayed()
        composeRule.onNodeWithTag("call_control_speaker").assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithTag("call_control_mute").assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithTag("call_control_hold").assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithTag("call_control_add").assertIsDisplayed()
        composeRule.onNodeWithText("End call").assertIsDisplayed()
        saveScreenshot("caller_06_compact_poster")
    }
}
