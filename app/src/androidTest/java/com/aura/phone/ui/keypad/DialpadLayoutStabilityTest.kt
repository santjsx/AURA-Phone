package com.aura.phone.ui.keypad

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import com.aura.phone.core.designsystem.diagnostics.LayoutStabilityDiagnostics
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.core.model.SimAccount
import com.aura.phone.core.search.T9SearchEngine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class DialpadLayoutStabilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val allKeyTags = listOf(
        "dialpad_key_1", "dialpad_key_2", "dialpad_key_3",
        "dialpad_key_4", "dialpad_key_5", "dialpad_key_6",
        "dialpad_key_7", "dialpad_key_8", "dialpad_key_9",
        "dialpad_key_star", "dialpad_key_0", "dialpad_key_hash"
    )

    private val anchoredRegionTags = listOf(
        "dialpad_number_region",
        "dialpad_suggestions_region",
        "dialpad_keypad_grid",
        "dialpad_bottom_bar",
        "dialpad_hide_button",
        "dialpad_call_button",
        "dialpad_add_contact_button"
    )

    @Before
    fun setUp() {
        LayoutStabilityDiagnostics.reset()
        LayoutStabilityDiagnostics.isEnabled = true
    }

    @After
    fun tearDown() {
        LayoutStabilityDiagnostics.isEnabled = false
        LayoutStabilityDiagnostics.reset()
    }

    @Test
    fun dialpadKeysAndActionBarMaintainZeroDisplacementAcrossTypingDeletingAndSearchTransitions() {
        val searchEngine = T9SearchEngine().apply {
            updateIndex(
                listOf(
                    ContactItem(
                        id = 1L,
                        lookupKey = "alice",
                        displayName = "Alice Johnson",
                        phones = listOf(ContactPhone("+15552542301", "15552542301", "Mobile")),
                        photoUri = null,
                        isStarred = true
                    ),
                    ContactItem(
                        id = 2L,
                        lookupKey = "bob",
                        displayName = "Bob Alvarez",
                        phones = listOf(ContactPhone("+15552620002", "15552620002", "Work")),
                        photoUri = null,
                        isStarred = false
                    )
                )
            )
        }
        val sims = listOf(
            SimAccount(id = "sim1", label = "Carrier A", slotIndex = 0),
            SimAccount(id = "sim2", label = "Carrier B", slotIndex = 1)
        )

        var dialedNumber by mutableStateOf("")
        var hasContactsPermission by mutableStateOf(true)
        var isCallPending by mutableStateOf(false)

        composeRule.setContent {
            AuraTheme {
                DialpadBottomSheetOverlay(
                    visible = true,
                    dialedNumber = dialedNumber,
                    onDialedNumberChange = { dialedNumber = it },
                    simAccounts = sims,
                    t9SearchEngine = searchEngine,
                    dialpadTonesEnabled = false,
                    hapticEnabled = false,
                    hasContactsPermission = hasContactsPermission,
                    isCallPending = isCallPending,
                    onPlaceCall = { _, _ -> },
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()

        val initialKeyBounds = captureBounds(allKeyTags)
        val initialRegionBounds = captureBounds(anchoredRegionTags)
        val handle = composeRule.onNodeWithTag("dialpad_handle").getUnclippedBoundsInRoot()
        val selector = composeRule.onNodeWithTag("dialpad_sim_selector").getUnclippedBoundsInRoot()
        assertEquals(12f, (selector.top - handle.bottom).value, 0.5f)
        assertTrue(initialKeyBounds.values.all { (it.bottom - it.top).value >= 48f })

        // 1. First digit triggers non-empty number state, delete button, add-contact button, and T9 matches
        composeRule.onNodeWithTag("dialpad_key_2").performClick()
        composeRule.waitForIdle()
        assertBoundsUnchanged("first-digit", initialKeyBounds + initialRegionBounds)

        // 2. Typing a long 18-digit sequence that overflows horizontal scroll
        "54239998887776665".forEach { ch ->
            val tag = when (ch) {
                '*' -> "dialpad_key_star"
                '#' -> "dialpad_key_hash"
                else -> "dialpad_key_$ch"
            }
            composeRule.onNodeWithTag(tag).performClick()
        }
        composeRule.waitForIdle()
        assertBoundsUnchanged("18-digit-overflow", initialKeyBounds + initialRegionBounds)

        // 3. Pending call spinner inside CALL button & permission state change
        composeRule.runOnUiThread {
            isCallPending = true
            hasContactsPermission = false
        }
        composeRule.waitForIdle()
        assertBoundsUnchanged("pending-and-no-permission", initialKeyBounds + initialRegionBounds)

        // 4. Delete back down to empty state
        composeRule.runOnUiThread {
            isCallPending = false
            hasContactsPermission = true
        }
        repeat(18) {
            composeRule.onNodeWithTag("dialpad_delete_button").performClick()
        }
        composeRule.waitForIdle()
        assertEquals("", dialedNumber)
        assertBoundsUnchanged("cleared-back-to-empty", initialKeyBounds + initialRegionBounds)

        assertTrue(
            "Expected zero LayoutStabilityDiagnostics violations, found: ${LayoutStabilityDiagnostics.getViolations()}",
            LayoutStabilityDiagnostics.getViolations().isEmpty()
        )
    }

    @Test
    fun pasteReplacesWholeNumberAndOnlyCallsOnExplicitTap() {
        val clipboard = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(ClipboardManager::class.java)
        val calls = mutableListOf<Pair<String, SimAccount?>>()
        var secretEvents = 0
        var number = ""
        var visible by mutableStateOf(true)
        val sims = listOf(SimAccount("a", "Carrier A", 0), SimAccount("b", "Carrier B", 1))
        val restoration = StateRestorationTester(composeRule)
        val engine = T9SearchEngine().apply {
            updateIndex(listOf(ContactItem(1L, "fixture", "Alice", phones = listOf(
                ContactPhone("2025550142", "2025550142")
            ))))
        }
        restoration.setContent {
            var input by rememberSaveable { mutableStateOf("") }
            number = input
            AuraTheme {
                DialpadBottomSheetOverlay(
                    visible = visible, dialedNumber = input, onDialedNumberChange = { input = it },
                    simAccounts = sims, t9SearchEngine = engine, hapticEnabled = false, dialpadTonesEnabled = false,
                    onPlaceCall = { target, sim -> calls.add(target to sim) },
                    onSecretCodeDetected = { secretEvents++ }, onDismiss = { visible = false }
                )
            }
        }
        fun paste(clip: ClipData) {
            composeRule.runOnIdle { clipboard.setPrimaryClip(clip) }
            composeRule.onNodeWithTag("dialpad_paste_button").performClick()
            composeRule.waitForIdle()
        }
        fun pasteText(text: String) = paste(ClipData.newPlainText("fixture", text))

        val bounds = captureBounds(allKeyTags + anchoredRegionTags)
        pasteText("254")
        composeRule.onNodeWithText("Alice").performClick()
        composeRule.runOnIdle { assertEquals("2025550142", number) }
        composeRule.onNodeWithText("Carrier B").performClick()
        repeat(2) { pasteText("+４４ (20) 7946-0123") }
        paste(ClipData.newPlainText("fixture", "911").apply { addItem(ClipData.Item("112")) })
        paste(ClipData.newRawUri("fixture", Uri.parse("example:fixture")))
        pasteText("Please call 911")
        composeRule.runOnIdle {
            assertEquals("+442079460123", number)
            assertTrue(calls.isEmpty())
        }
        composeRule.onNodeWithTag("dialpad_call_button").performClick()
        composeRule.runOnIdle { assertEquals(listOf("+442079460123" to sims[1]), calls) }
        composeRule.onNodeWithTag("dialpad_delete_button").performClick()
        composeRule.runOnIdle { assertEquals("+44207946012", number) }
        pasteText("*#*#123#*#*")
        composeRule.onNodeWithTag("dialpad_hide_button").performClick()
        composeRule.runOnIdle { visible = true }
        restoration.emulateSavedInstanceStateRestore()
        composeRule.runOnIdle {
            assertEquals("*#*#123#*#*", number)
            assertEquals(0, secretEvents)
            assertEquals(1, calls.size)
        }
        assertBoundsUnchanged("paste", bounds)
    }

    private fun captureBounds(tags: List<String>): Map<String, DpRect> =
        tags.associateWith { tag -> composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot() }

    private fun assertBoundsUnchanged(stage: String, expected: Map<String, DpRect>) {
        expected.forEach { (tag, baseline) ->
            val actual = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertEquals("$tag left shifted at $stage", baseline.left.value, actual.left.value, 0.5f)
            assertEquals("$tag top shifted at $stage", baseline.top.value, actual.top.value, 0.5f)
            assertEquals("$tag right shifted at $stage", baseline.right.value, actual.right.value, 0.5f)
            assertEquals("$tag bottom shifted at $stage", baseline.bottom.value, actual.bottom.value, 0.5f)
        }
    }
}
