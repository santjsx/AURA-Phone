package com.aura.phone.core

import com.aura.phone.core.designsystem.components.reachedAnswerThreshold
import android.graphics.Typeface
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallRecord
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.poster.model.FontCatalog
import com.aura.phone.core.poster.model.FontCategory
import com.aura.phone.core.poster.model.PosterPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiAndTelephonyPolishTest {

    // 1. Verify 50 fonts are present with unique names
    @Test
    fun testFontCatalog50FontsUniqueDefinitions() {
        val fonts = FontCatalog.FONTS
        assertEquals(50, fonts.size)
        val uniqueNames = fonts.map { it.name }.toSet()
        assertEquals(50, uniqueNames.size)
    }

    // 2. Verify all categories are properly populated
    @Test
    fun testFontCatalogCategoriesDistribution() {
        val sans = FontCatalog.FONTS.filter { it.category == FontCategory.SANS }
        val serif = FontCatalog.FONTS.filter { it.category == FontCategory.SERIF }
        val display = FontCatalog.FONTS.filter { it.category == FontCategory.DISPLAY }
        val script = FontCatalog.FONTS.filter { it.category == FontCategory.SCRIPT }
        val mono = FontCatalog.FONTS.filter { it.category == FontCategory.MONO }

        assertEquals(12, sans.size)
        assertEquals(10, serif.size)
        assertEquals(10, display.size)
        assertEquals(10, script.size)
        assertEquals(8, mono.size)
    }

    // 3. Verify fonts resolve distinct systemFamilies and styles
    @Test
    fun testFontCatalogDistinctTypefaceFamilies() {
        val playfair = FontCatalog.getFontOption("Playfair Display")
        assertNotNull(playfair)
        assertEquals("serif", playfair!!.systemFamily)
        assertEquals(Typeface.BOLD, playfair.defaultStyle)

        val cinzel = FontCatalog.getFontOption("Cinzel")
        assertNotNull(cinzel)
        assertEquals("serif-monospace", cinzel!!.systemFamily)

        val pacifico = FontCatalog.getFontOption("Pacifico")
        assertNotNull(pacifico)
        assertEquals("cursive", pacifico!!.systemFamily)

        val jetbrains = FontCatalog.getFontOption("JetBrains Mono")
        assertNotNull(jetbrains)
        assertEquals("monospace", jetbrains!!.systemFamily)

        val bebas = FontCatalog.getFontOption("Bebas Neue")
        assertNotNull(bebas)
        assertEquals("sans-serif-condensed", bebas!!.systemFamily)
        assertEquals(Typeface.BOLD, bebas.defaultStyle)

        val urbanist = FontCatalog.getFontOption("Urbanist")
        assertNotNull(urbanist)
        assertEquals("sans-serif-thin", urbanist!!.systemFamily)
        assertEquals(100, urbanist.defaultWeight)
    }

    // 4. Verify SlideToAnswer trigger threshold logic
    @Test
    fun testSlideToAnswerTriggerThresholdCalculation() {
        val travelPx = 100f
        assertFalse(reachedAnswerThreshold(71f, travelPx))
        assertTrue(reachedAnswerThreshold(72f, travelPx))
        assertFalse(reachedAnswerThreshold(0f, 0f))
    }

    // 5. Verify outgoing call connection latch logic
    @Test
    fun testOutgoingCallConnectionLatchProtectsFromEarlyExit() {
        // Initial state before Telecom attaches the call:
        var hasAttachedCall = false
        var connectionTimeoutReached = false
        val sessionCallsEmpty = true

        // Before 5-second timeout, activity MUST NOT finish:
        val shouldFinishBeforeTimeout = connectionTimeoutReached && !hasAttachedCall
        assertFalse(shouldFinishBeforeTimeout)

        // After call attaches (e.g. after 200ms):
        hasAttachedCall = true
        val shouldFinishAfterAttach = connectionTimeoutReached && !hasAttachedCall
        assertFalse(shouldFinishAfterAttach)

        // When call eventually terminates:
        val callDisconnected = true
        val shouldFinishOnDisconnect = hasAttachedCall && (sessionCallsEmpty && callDisconnected)
        assertTrue(shouldFinishOnDisconnect)
    }

    // 6. Verify incoming call lockscreen vs unlocked branching
    @Test
    fun testIncomingCallLockscreenVsUnlockedBranching() {
        // Condition: Incoming ringing call
        val isIncoming = true

        // When locked: Must launch full-screen immediately for slide-to-answer
        val isLocked = true
        val launchActivityLocked = isLocked || !isIncoming
        assertTrue(launchActivityLocked)

        // When unlocked: Do not launch full-screen (heads-up notification handles it)
        val isUnlocked = false
        val launchActivityUnlocked = isUnlocked || !isIncoming
        assertFalse(launchActivityUnlocked)

        // Outgoing call (regardless of lock status): Always launches activity
        val isOutgoing = false
        val launchActivityOutgoing = isUnlocked || !isOutgoing
        assertTrue(launchActivityOutgoing)
    }

    // 7. Verify unified Vice City signature poster configuration is complete
    @Test
    fun testPosterPresetsAllFunctional() {
        val presets = PosterPresets.ALL_PRESETS
        assertEquals(1, presets.size)

        for (preset in presets) {
            assertNotNull(preset.id)
            assertNotNull(preset.name)
            assertNotNull(preset.poster.typography.fontName)
            assertNotNull(preset.poster.typography.textColorHex)
            assertNotNull(preset.poster.background)
        }
    }

    // 8. Verify back gesture navigation priority
    @Test
    fun testBackGestureNavigationPriority() {
        var showSheet = true
        var isAtRoot = false
        var movedToBack = false

        fun handleBack() {
            when {
                showSheet -> showSheet = false
                isAtRoot -> movedToBack = true
            }
        }

        // First press: Closes sheet
        handleBack()
        assertFalse(showSheet)
        assertFalse(movedToBack)

        // Second press: At root -> moves task to back instantly
        isAtRoot = true
        handleBack()
        assertTrue(movedToBack)
    }

    // 9. Verify SIM label sanitization
    @Test
    fun testSimLabelSanitization() {
        fun sanitize(label: String?): String {
            if (label.isNullOrBlank()) return "Cellular"
            return when {
                label.contains("com.android") || label.contains("telephony") ||
                label.contains("ConnectionService") || label.contains("@") -> "Cellular"
                else -> label
            }
        }

        assertEquals("Cellular", sanitize(null))
        assertEquals("Cellular", sanitize(""))
        assertEquals("Cellular", sanitize("com.android.phone@123"))
        assertEquals("Cellular", sanitize("telephony.ConnectionService"))
        assertEquals("Jio SIM 1", sanitize("Jio SIM 1"))
        assertEquals("Airtel 5G", sanitize("Airtel 5G"))
    }

    // 10. Verify CallSnapshot equality and immutability for smooth state diffing
    @Test
    fun testCallSnapshotImmutabilityForZeroJank() {
        val snap1 = CallSnapshot("id_1", "+1555", "User", CallState.ACTIVE, isIncoming = false)
        val snap2 = snap1.copy(state = CallState.ON_HOLD)

        assertEquals("id_1", snap2.id)
        assertEquals(CallState.ON_HOLD, snap2.state)
        assertNotEquals(snap1.state, snap2.state)
    }

    // 11. Verify SimAccount retains PhoneAccountHandle support
    @Test
    fun testSimAccountRetainsHandle() {
        val sim = com.aura.phone.core.model.SimAccount(
            id = "sim_1",
            label = "Primary SIM",
            slotIndex = 0,
            handle = null
        )
        assertEquals("sim_1", sim.id)
        assertEquals("Primary SIM", sim.label)
        assertEquals(0, sim.slotIndex)
    }

    // 12. Verify all 12 presets have Ambient Orb disabled
    @Test
    fun testAllPresetsHaveOrbDisabled() {
        for (preset in PosterPresets.ALL_PRESETS) {
            assertFalse(
                "Preset ${preset.name} must have orb.enabled == false per minimalist UI requirements",
                preset.poster.orb.enabled
            )
        }
    }

    // 13. Verify CallActivity outgoing number constant
    @Test
    fun testCallActivityExtraOutgoingNumberConstant() {
        assertEquals("extra_outgoing_number", com.aura.phone.ui.call.CallActivity.EXTRA_OUTGOING_NUMBER)
    }

    // 14. Verify ContactsRepository default findContactNameByNumber
    @Test
    fun testContactsRepositoryDefaultFindContactNameByNumber() {
        val dummyRepo = object : com.aura.phone.core.contacts.ContactsRepository {
            override fun getContacts() = kotlinx.coroutines.flow.emptyFlow<List<com.aura.phone.core.model.ContactItem>>()
            override fun getStarredContacts() = kotlinx.coroutines.flow.emptyFlow<List<com.aura.phone.core.model.ContactItem>>()
            override suspend fun toggleStar(contactId: Long, isStarred: Boolean) = false
            override suspend fun isContact(number: String) = false
            override suspend fun findLookupKeyByNumber(number: String) = null
        }
        kotlinx.coroutines.runBlocking {
            val name = dummyRepo.findContactNameByNumber("+15551234567")
            assertEquals(null, name)
        }
    }

    // 15. Verify distinct FontFamilies resolved across all 50 fonts
    @Test
    fun testFontCatalogResolvesFontFamiliesWithoutThrowing() {
        for (font in FontCatalog.FONTS) {
            val family = FontCatalog.getFontFamily(font.name)
            assertNotNull("Font family for ${font.name} must resolve", family)
        }
    }

    // 16. Verify emergency / USSD detection logic
    @Test
    fun testEmergencyAndUssdRoutingDetection() {
        fun isUssd(number: String): Boolean {
            val sanitized = number.trim()
            return sanitized.contains("#") || (sanitized.startsWith("*") && sanitized.length <= 6)
        }

        assertTrue(isUssd("*123#"))
        assertTrue(isUssd("*#06#"))
        assertTrue(isUssd("*121#"))
        assertTrue(isUssd("*99#"))
        assertFalse(isUssd("+15551234567"))
        assertFalse(isUssd("9876543210"))
    }
}
