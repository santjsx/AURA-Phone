package com.aura.phone.ui.call

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallCapabilities
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.model.SimAccount
import com.aura.phone.core.poster.PosterResolutionState
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterBackground
import com.aura.phone.core.poster.model.PosterTypography
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

class AdaptiveCallControlsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun saveScreenshot(name: String): Bitmap {
        composeRule.waitForIdle()
        val bmp = composeRule.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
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
        return bmp
    }

    private fun sampleBottomPanelRgb(bmp: Bitmap): Triple<Int, Int, Int> {
        val anchor = composeRule.onAllNodes(
            androidx.compose.ui.test.hasTestTag("caller_poster_controls")
        ).fetchSemanticsNodes().firstOrNull()
        val (x, y) = if (anchor != null) {
            anchor.boundsInRoot.center.x.toInt() to (anchor.boundsInRoot.top + 8f).toInt()
        } else {
            val speakerBounds = composeRule.onNodeWithTag("call_control_speaker").fetchSemanticsNode().boundsInRoot
            speakerBounds.center.x.toInt() to (speakerBounds.top - 10f).toInt()
        }
        val px = bmp.getPixel(x.coerceIn(0, bmp.width - 1), y.coerceIn(0, bmp.height - 1))
        return Triple(
            (px ushr 16) and 0xFF,
            (px ushr 8) and 0xFF,
            px and 0xFF
        )
    }

    @Test
    fun navyGradientAdaptsActiveExpandedKeypadAndPostCallControlsConsistently() {
        val navyPoster = ContactPoster(
            id = "poster_navy",
            background = PosterBackground.Gradient(
                topColorHex = "#1F234A",
                midColorHex = "#121324",
                bottomColorHex = "#07070B"
            ),
            typography = PosterTypography(textColorHex = "#F7F2F8")
        )
        var callState by mutableStateOf(CallState.RINGING_INCOMING)
        var isMuted by mutableStateOf(false)
        var audioRoute by mutableStateOf(AudioRoute.EARPIECE)

        composeRule.setContent {
            AuraTheme(reducedMotion = true) {
                UnifiedCallScreen(
                    call = CallSnapshot(
                        id = "call_navy_1",
                        number = "+1 555 210 1001",
                        displayName = "Elena Vance",
                        state = callState,
                        isIncoming = callState == CallState.RINGING_INCOMING,
                        simAccount = SimAccount("s1", "SIM 1", 0),
                        connectTimeMillis = System.currentTimeMillis() - 12_000L,
                        capabilities = CallCapabilities(canHold = true, canMute = true)
                    ),
                    poster = navyPoster,
                    posterResolutionState = PosterResolutionState.POSTER_AVAILABLE,
                    frozenDurationSeconds = if (callState == CallState.DISCONNECTED) 18L else null,
                    isMuted = isMuted,
                    audioRoute = audioRoute,
                    availableAudioRoutes = setOf(AudioRoute.EARPIECE, AudioRoute.SPEAKER),
                    hasVoicemailConfigured = true,
                    startIncomingRevealed = true,
                    reducedMotion = true,
                    onAnswer = { callState = CallState.ACTIVE },
                    onDecline = {},
                    onEndCall = {},
                    onMuteToggle = { isMuted = !isMuted },
                    onHoldToggle = {},
                    onAudioRouteSelect = {
                        audioRoute = if (audioRoute == AudioRoute.EARPIECE) AudioRoute.SPEAKER else AudioRoute.EARPIECE
                    },
                    onDtmfDigitPress = {},
                    onDtmfDigitRelease = {}
                )
            }
        }

        // Incoming state: pills & ring adapt while Answer stays green / Decline stays red
        composeRule.onNodeWithText("Send to Voicemail").assertIsDisplayed()
        composeRule.onNodeWithText("Quick reply").assertIsDisplayed()
        saveScreenshot("verify_call_navy_incoming")

        // Transition to Active and select Speaker & Mute
        callState = CallState.ACTIVE
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("caller_poster_controls").assertIsDisplayed()
        composeRule.onNodeWithTag("call_control_speaker").performClick()
        composeRule.onNodeWithTag("call_control_mute").performClick()
        composeRule.waitForIdle()
        val activeBmp = saveScreenshot("verify_call_navy_active")
        val (rActive, _, bActive) = sampleBottomPanelRgb(activeBmp)
        assertTrue("Expected navy panel blue($bActive) > red($rActive)", bActive > rActive)

        // Expanded & Keypad states remain responsive and adapted
        composeRule.onNodeWithContentDescription("More call controls").performClick()
        composeRule.onNodeWithText("Block").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Keypad").performClick()
        composeRule.onNodeWithTag("in_call_dtmf_5").assertIsDisplayed()

        // Same call transitions to DISCONNECTED -> Post-Call retains ink-navy harmony + green Call back
        callState = CallState.DISCONNECTED
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Call back").assertIsDisplayed()
        composeRule.onNodeWithText("Close").assertIsDisplayed()
        val postBmp = saveScreenshot("verify_call_navy_postcall")
        val (rPost, _, bPost) = sampleBottomPanelRgb(postBmp)
        assertTrue("Expected post-call navy panel blue($bPost) > red($rPost)", bPost > rPost)
    }

    @Test
    fun greenSunsetPhotoAndCallerSwitchAdaptAndRejectStaleFallback() {
        val greenFile = File(ctx.cacheDir, "test_photo_forest_poster.png")
        try {
            val photoBmp = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(photoBmp)
            canvas.drawColor(android.graphics.Color.rgb(22, 92, 58))
            val paint = Paint().apply { color = android.graphics.Color.rgb(34, 128, 82) }
            canvas.drawRect(0f, 100f, 120f, 180f, paint)
            FileOutputStream(greenFile).use { photoBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            photoBmp.recycle()

            val greenMonogram = ContactPoster(
                id = "poster_green",
                background = PosterBackground.Monogram("#0E3B2C")
            )
            val sunsetGradient = ContactPoster(
                id = "poster_sunset",
                background = PosterBackground.Gradient("#5E345A", "#26162E", "#09090E")
            )
            val photoPoster = ContactPoster(
                id = "poster_photo",
                background = PosterBackground.Photo(
                    localFilePath = greenFile.absolutePath,
                    scrimAlpha = 0.25f
                ),
                revision = 2L
            )

            var callId by mutableStateOf("c_green")
            var activePoster by mutableStateOf<ContactPoster?>(greenMonogram)
            var resState by mutableStateOf(PosterResolutionState.POSTER_AVAILABLE)

            composeRule.setContent {
                AuraTheme(reducedMotion = true) {
                    UnifiedCallScreen(
                        call = CallSnapshot(
                            id = callId,
                            number = "+1 555 210 2002",
                            displayName = "Marcus Cole",
                            state = CallState.ACTIVE,
                            isIncoming = false,
                            capabilities = CallCapabilities(canHold = true, canMute = true)
                        ),
                        poster = activePoster,
                        posterResolutionState = resState,
                        reducedMotion = true,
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

            // 1. Forest Green monogram
            val greenBmp = saveScreenshot("verify_call_green_active")
            val (rg, gg, bg) = sampleBottomPanelRgb(greenBmp)
            assertTrue("Expected green dominance gg=$gg rg=$rg bg=$bg", gg >= rg && gg >= bg)

            // 2. Sunset Rose gradient
            callId = "c_sunset"
            activePoster = sunsetGradient
            composeRule.waitForIdle()
            saveScreenshot("verify_call_sunset_active")

            // 3. Real Photo poster (wait for IO extraction to populate cache & update UI)
            callId = "c_photo"
            activePoster = photoPoster
            composeRule.waitUntil(timeoutMillis = 3000L) {
                CallControlPalette.fromPosterSync(photoPoster) != CallControlPalette.Default
            }
            composeRule.waitForIdle()
            val photoScreenBmp = saveScreenshot("verify_call_photo_active")
            val (rp, gp, bp) = sampleBottomPanelRgb(photoScreenBmp)
            assertTrue("Expected extracted green photo surface gp=$gp rp=$rp bp=$bp", gp >= rp && gp >= bp)

            // 4. Rapid switch to call without poster -> cleanly uses Line default (not green!)
            callId = "c_default"
            activePoster = null
            resState = PosterResolutionState.NO_CUSTOM_POSTER
            composeRule.waitForIdle()
            val defaultBmp = saveScreenshot("verify_call_default_active")
            val (rd, gd, _) = sampleBottomPanelRgb(defaultBmp)
            assertTrue("Expected default aubergine (rd=$rd >= gd=$gd)", rd >= gd)
        } finally {
            greenFile.delete()
        }
    }
}
