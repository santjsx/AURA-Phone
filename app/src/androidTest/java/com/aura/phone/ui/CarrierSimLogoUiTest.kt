package com.aura.phone.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.phone.core.designsystem.components.CarrierLogoResolver
import com.aura.phone.core.designsystem.components.SimSelectionDialog
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.model.CallCapabilities
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.model.ConferenceParticipant
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.core.model.SimAccount
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterBackground
import com.aura.phone.core.poster.model.PosterTypography
import com.aura.phone.core.search.T9SearchEngine
import com.aura.phone.ui.call.UnifiedCallScreen
import com.aura.phone.ui.keypad.DialpadBottomSheetOverlay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class CarrierSimLogoUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        CarrierLogoResolver.clearCache()
    }

    @After
    fun tearDown() {
        CarrierLogoResolver.clearCache()
    }

    private fun saveRootScreenshot(filename: String, nodeTag: String? = null) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val node = if (nodeTag != null) {
            composeRule.onNodeWithTag(nodeTag)
        } else {
            composeRule.onNode(isRoot())
        }
        val bitmap = node.captureToImage().asAndroidBitmap()
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "${android.os.Environment.DIRECTORY_PICTURES}/carrier_showcase")
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    @Test
    fun simSelectionDialogDisplaysCarrierLogosFallbackAndLargeFontWithoutClipping() {
        val jio = SimAccount("s1", "Jio 4G", 0)
        val airtel = SimAccount("s2", "airtel", 1)
        val unknown = SimAccount("s3", "T-Mobile Roaming", 2)
        var accounts by mutableStateOf(listOf(jio, airtel))

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.6f)) {
                AuraTheme(reducedMotion = true) {
                    SimSelectionDialog(
                        accounts = accounts,
                        currentDefaultSimId = "s1",
                        subtitle = "+91 98402 51299",
                        onSelectSim = { _, _ -> },
                        onDismiss = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("carrier_logo_jio", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("carrier_logo_airtel", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("01").assertIsDisplayed()
        composeRule.onNodeWithText("02").assertIsDisplayed()
        composeRule.onNodeWithTag("sim_option_1").assertHeightIsAtLeast(56.dp)

        // Same-carrier dual SIM + unknown international carrier fallback
        composeRule.runOnUiThread {
            accounts = listOf(jio, SimAccount("s2b", "Reliance Jio eSIM", 1), unknown)
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("carrier_logo_jio", useUnmergedTree = true).assertCountEquals(2)
        composeRule.onNodeWithTag("carrier_logo_fallback", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun dialpadSimBarShowsCarrierLogosAndMaintainsZeroKeypadShiftDuringRapidInput() {
        val searchEngine = T9SearchEngine().apply {
            updateIndex(
                listOf(
                    ContactItem(
                        id = 1L,
                        lookupKey = "k1",
                        displayName = "Alice",
                        photoUri = null,
                        phones = listOf(ContactPhone("123456", "123456"))
                    )
                )
            )
        }
        val sims = listOf(
            SimAccount("s1", "Jio 4G", 0),
            SimAccount("s2", "Vi India", 1)
        )
        var dialedNumber by mutableStateOf("")

        composeRule.setContent {
            AuraTheme(reducedMotion = true) {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFF201723))) {
                    DialpadBottomSheetOverlay(
                        visible = true,
                        dialedNumber = dialedNumber,
                        onDialedNumberChange = { dialedNumber = it },
                        simAccounts = sims,
                        t9SearchEngine = searchEngine,
                        dialpadTonesEnabled = false,
                        hapticEnabled = false,
                        hasContactsPermission = true,
                        onPlaceCall = { _, _ -> },
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("carrier_logo_jio", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("carrier_logo_vi", useUnmergedTree = true).assertIsDisplayed()
        saveRootScreenshot("carrier_dialpad_jio_vi.png")

        val initialKey1 = composeRule.onNodeWithTag("dialpad_key_1").getUnclippedBoundsInRoot()
        val initialCallBtn = composeRule.onNodeWithTag("dialpad_call_button").getUnclippedBoundsInRoot()

        "9876543210".forEach { ch ->
            composeRule.onNodeWithTag("dialpad_key_$ch").performClick()
        }
        composeRule.waitForIdle()
        assertEquals(initialKey1, composeRule.onNodeWithTag("dialpad_key_1").getUnclippedBoundsInRoot())
        assertEquals(initialCallBtn, composeRule.onNodeWithTag("dialpad_call_button").getUnclippedBoundsInRoot())

        composeRule.runOnUiThread { dialedNumber = "" }
        composeRule.waitForIdle()
        assertEquals(initialKey1, composeRule.onNodeWithTag("dialpad_key_1").getUnclippedBoundsInRoot())
    }

    @Test
    fun unifiedCallScreenFollowsActualAccountAcrossAllStatesAndConsecutiveCallsWithoutStaleLogo() {
        val jioSim = SimAccount("jio-1", "Jio True5G", 0)
        val airtelSim = SimAccount("airtel-2", "Bharti Airtel", 1)
        val bsnlSim = SimAccount("bsnl-1", "BSNL MOBILE", 0)
        val unknownSim = SimAccount("intl-1", "Carrier X", 0)

        var call by mutableStateOf(
            CallSnapshot(
                id = "c1",
                number = "+919840251299",
                displayName = "Aarav Sharma",
                state = CallState.RINGING_INCOMING,
                isIncoming = true,
                simAccount = jioSim,
                capabilities = CallCapabilities(canHold = true, canMute = true)
            )
        )
        var poster by mutableStateOf<ContactPoster?>(null)

        composeRule.setContent {
            AuraTheme(reducedMotion = true) {
                UnifiedCallScreen(
                    call = call,
                    poster = poster,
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
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("carrier_logo_jio", useUnmergedTree = true).assertIsDisplayed()
        saveRootScreenshot("carrier_call_incoming_jio.png")

        // Outgoing -> Active -> Held -> Conference -> Disconnected (Post-Call) all preserve Jio logo
        val states = listOf(
            CallState.CONNECTING,
            CallState.DIALING,
            CallState.ACTIVE,
            CallState.ON_HOLD,
            CallState.DISCONNECTED
        )
        for (state in states) {
            composeRule.runOnUiThread {
                call = call.copy(
                    state = state,
                    isIncoming = false,
                    isConference = state == CallState.ACTIVE,
                    conferenceParticipants = if (state == CallState.ACTIVE) {
                        listOf(ConferenceParticipant("p1", "Member 1", "+919800000001"))
                    } else emptyList()
                )
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("carrier_logo_jio", useUnmergedTree = true).assertIsDisplayed()
        }

        // Light custom poster + Airtel consecutive call -> switches cleanly to Airtel
        composeRule.runOnUiThread {
            poster = ContactPoster(
                id = "poster-light",
                contactLookupKey = "k1",
                background = PosterBackground.Monogram(backgroundColorHex = "#F5F2F8"),
                typography = PosterTypography(textColorHex = "#1A1421")
            )
            call = call.copy(id = "c2", state = CallState.ACTIVE, simAccount = airtelSim, isConference = false, conferenceParticipants = emptyList())
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("carrier_logo_airtel", useUnmergedTree = true).assertIsDisplayed()
        saveRootScreenshot("carrier_call_active_airtel_light_poster.png")

        // Consecutive BSNL call on dark poster -> switches to BSNL
        composeRule.runOnUiThread {
            poster = ContactPoster(
                id = "poster-dark",
                contactLookupKey = "k1",
                background = PosterBackground.Gradient(
                    topColorHex = "#1A1123",
                    midColorHex = "#120B19",
                    bottomColorHex = "#0D0812"
                )
            )
            call = call.copy(id = "c3", state = CallState.DISCONNECTED, simAccount = bsnlSim)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("carrier_logo_bsnl", useUnmergedTree = true).assertIsDisplayed()
        saveRootScreenshot("carrier_call_post_bsnl.png")

        // Unsupported carrier clears previous logo and renders fallback generic SIM icon
        composeRule.runOnUiThread {
            poster = null
            call = call.copy(id = "c4", state = CallState.ACTIVE, simAccount = unknownSim)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("carrier_logo_fallback", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("carrier_logo_bsnl", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun simChooserVisualCaptureWithFourCarriers() {
        composeRule.setContent {
            AuraTheme(reducedMotion = true) {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFF201723))) {
                    SimSelectionDialog(
                        accounts = listOf(
                            SimAccount("jio", "Jio 4G", 0),
                            SimAccount("airtel", "Airtel 5G", 1),
                            SimAccount("vi", "Vi India", 2),
                            SimAccount("bsnl", "BSNL", 3)
                        ),
                        currentDefaultSimId = "jio",
                        subtitle = "+91 98402 51299",
                        onSelectSim = { _, _ -> },
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        saveRootScreenshot("carrier_sim_chooser_all4.png", nodeTag = "sim_selection_dialog")
    }
}
