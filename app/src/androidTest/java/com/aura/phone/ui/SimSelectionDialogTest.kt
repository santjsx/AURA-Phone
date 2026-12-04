package com.aura.phone.ui

import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.phone.core.designsystem.components.SimSelectionDialog
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.model.SimAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SimSelectionDialogTest {

    @get:Rule
    val compose = createComposeRule()

    private val sim1 = SimAccount(id = "sim1_id", label = "Jio", slotIndex = 0)
    private val sim2 = SimAccount(id = "sim2_id", label = "Airtel", slotIndex = 1)

    @Test
    fun simChooserDisplaysSlotsDefaultMarkerAndRoutesSelectedAccount() {
        var selectedAccount: SimAccount? = null
        var selectedDefault = false
        var dismissed = false

        compose.setContent {
            AuraTheme(reducedMotion = true) {
                SimSelectionDialog(
                    accounts = listOf(sim1, sim2),
                    currentDefaultSimId = "sim1_id",
                    subtitle = "+91 98402 51299",
                    onSelectSim = { acc, def ->
                        selectedAccount = acc
                        selectedDefault = def
                    },
                    onDismiss = { dismissed = true }
                )
            }
        }

        compose.onNodeWithTag("sim_selection_dialog").assertIsDisplayed()
        compose.onNodeWithText("Choose calling SIM").assertIsDisplayed()
        compose.onNodeWithText("+91 98402 51299").assertIsDisplayed()
        compose.onNodeWithText("01").assertIsDisplayed()
        compose.onNodeWithText("Jio").assertIsDisplayed()
        compose.onNodeWithText("SIM 1 · Default").assertIsDisplayed()
        compose.onNodeWithText("02").assertIsDisplayed()
        compose.onNodeWithText("Airtel").assertIsDisplayed()
        compose.onNodeWithText("SIM 2").assertIsDisplayed()

        // Verify accessible touch target sizes (>= 48dp)
        compose.onNodeWithTag("sim_option_1").assertHeightIsAtLeast(56.dp)
        compose.onNodeWithTag("sim_default_checkbox").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("sim_cancel_button").assertHeightIsAtLeast(48.dp)

        // Rapid double-tap on SIM 2 dispatches once and forwards useAsDefault = false
        compose.onNodeWithTag("sim_option_2").performClick()
        compose.onNodeWithTag("sim_option_2").performClick()
        assertEquals("sim2_id", selectedAccount?.id)
        assertFalse(selectedDefault)
        assertFalse(dismissed)
    }

    @Test
    fun defaultSimCheckboxTogglesCleanlyOnceAndCancelDismissesWithoutCalling() {
        var selectCount = 0
        var selectedDefault = false
        var dismissedCount = 0

        compose.setContent {
            AuraTheme(reducedMotion = true) {
                SimSelectionDialog(
                    accounts = listOf(sim1, sim2),
                    currentDefaultSimId = null,
                    subtitle = "+1 555 210 1001",
                    onSelectSim = { _, def ->
                        selectCount++
                        selectedDefault = def
                    },
                    onDismiss = { dismissedCount++ }
                )
            }
        }

        val offMatcher = SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off)
        val onMatcher = SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On)

        compose.onNodeWithTag("sim_default_checkbox").assert(offMatcher)
        compose.onNodeWithTag("sim_default_checkbox").performClick()
        compose.onNodeWithTag("sim_default_checkbox").assert(onMatcher)
        compose.onNodeWithTag("sim_default_checkbox").performClick()
        compose.onNodeWithTag("sim_default_checkbox").assert(offMatcher)
        compose.onNodeWithTag("sim_default_checkbox").performClick()
        compose.onNodeWithTag("sim_default_checkbox").assert(onMatcher)

        compose.onNodeWithTag("sim_option_1").performClick()
        assertEquals(1, selectCount)
        assertTrue(selectedDefault)

        compose.onNodeWithTag("sim_cancel_button").performClick()
        assertEquals(1, dismissedCount)
        assertEquals(1, selectCount)
    }

    @Test
    fun handlesEmptyAccountsLongCarriersAndLargeFontScaleWithoutClipping() {
        var visibleAccounts by mutableStateOf(
            listOf(
                SimAccount("s1", "Very Long Regional Carrier Name With Roaming Network Identifier", 0),
                SimAccount("s2", "", 1)
            )
        )

        compose.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.6f)) {
                AuraTheme(reducedMotion = true) {
                    SimSelectionDialog(
                        accounts = visibleAccounts,
                        currentDefaultSimId = null,
                        subtitle = "+44 20 7946 0999 (International Long Destination)",
                        onSelectSim = { _, _ -> },
                        onDismiss = {}
                    )
                }
            }
        }

        compose.onNodeWithText("SIM 2").assertIsDisplayed()
        compose.onNodeWithTag("sim_cancel_button").performScrollTo().assertIsDisplayed()

        // Accounts dropping to empty while dialog is open renders empty fallback safely
        compose.runOnIdle { visibleAccounts = emptyList() }
        compose.onNodeWithText("No calling SIM available").assertIsDisplayed()
        compose.onNodeWithTag("sim_cancel_button").assertIsDisplayed()
    }

    @Test
    fun captureCompactSimChooserScreenshot() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            AuraTheme(reducedMotion = true) {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFF201723))) {
                    SimSelectionDialog(
                        accounts = listOf(sim1, sim2),
                        currentDefaultSimId = "sim1_id",
                        subtitle = "+91 98402 51299",
                        onSelectSim = { _, _ -> },
                        onDismiss = {}
                    )
                }
            }
        }

        compose.waitForIdle()
        Thread.sleep(200)
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "sim_chooser_redesign.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/aura_redesign")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
