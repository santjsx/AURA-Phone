package com.aura.phone.core

import android.content.Context
import android.content.SharedPreferences
import com.aura.phone.core.designsystem.theme.ThemeMode
import com.aura.phone.core.designsystem.theme.segmentedItemShape
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallGroup
import com.aura.phone.core.model.CallRecord
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.core.model.formatCallDuration
import com.aura.phone.core.search.T9SearchEngine
import com.aura.phone.core.settings.AppSettings
import com.aura.phone.core.settings.CallExtrasRepository
import com.aura.phone.core.settings.CallerNameFontStyle
import com.aura.phone.core.settings.CallScreenThemeId
import com.aura.phone.core.settings.CustomCallThemeConfig
import com.aura.phone.core.settings.LocalSettingsRepository
import com.aura.phone.ui.call.isCallScreenThemeLight
import com.aura.phone.ui.call.resolveCallerIdentity
import com.aura.phone.ui.contacts.contactSectionKey
import com.aura.phone.ui.navigation.MainBackResolution
import com.aura.phone.ui.navigation.MainDestination
import com.aura.phone.ui.navigation.resolveMainBackAction
import com.aura.phone.ui.recents.buildRealSuggestions
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MonochromeRedesignTest {

    private lateinit var memoryStorage: MutableMap<String, Any?>
    private lateinit var context: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var editor: SharedPreferences.Editor

    @Before
    fun setUp() {
        memoryStorage = mutableMapOf()
        context = mockk(relaxed = true)
        prefs = mockk(relaxed = true)
        editor = mockk(relaxed = true)

        every { prefs.edit() } returns editor
        every { editor.putBoolean(any(), any()) } answers {
            memoryStorage[args[0] as String] = args[1]
            editor
        }
        every { editor.putString(any(), any()) } answers {
            val k = args[0] as String
            val v = args[1] as? String
            if (v != null) memoryStorage[k] = v else memoryStorage.remove(k)
            editor
        }
        every { editor.commit() } returns true
        every { editor.apply() } returns Unit
        every { prefs.getBoolean(any(), any()) } answers {
            (memoryStorage[args[0] as String] as? Boolean) ?: (args[1] as Boolean)
        }
        every { prefs.getString(any(), any()) } answers {
            (memoryStorage[args[0] as String] as? String) ?: (args[1] as? String)
        }
    }

    @Test
    fun `legacy dotted font IDs resolve safely to solid non-dotted fallback`() {
        assertEquals(
            com.aura.phone.core.designsystem.theme.ManropeDisplayFamily,
            com.aura.phone.core.poster.model.FontCatalog.getFontFamily("Dot Matrix")
        )
        assertEquals(
            com.aura.phone.core.designsystem.theme.ManropeDisplayFamily,
            com.aura.phone.core.poster.model.FontCatalog.getFontFamily("Nothing Dotted")
        )
        assertEquals(CallerNameFontStyle.DOT_MATRIX, CallerNameFontStyle.valueOf("DOT_MATRIX"))
    }

    @Test
    fun `segmentedItemShape differentiates single, first, middle, and last items`() {
        val single = segmentedItemShape(0, 1)
        val first = segmentedItemShape(0, 4)
        val middle = segmentedItemShape(1, 4)
        val last = segmentedItemShape(3, 4)

        assertTrue(single != first)
        assertTrue(first != middle)
        assertTrue(middle != last)
    }

    @Test
    fun `buildRealSuggestions prioritizes recent missed calls and hides dismissed items until newer call`() {
        val now = 1_700_000_000_000L
        val missedGroup = CallGroup(
            primaryId = 1L,
            number = "+919948827700",
            displayName = "Abhiram Naidu",
            latestTimestampMillis = now - 3_600_000L,
            direction = CallDirection.MISSED,
            records = listOf(CallRecord(1L, "+919948827700", "Abhiram Naidu", now - 3_600_000L, 0L, CallDirection.MISSED))
        )
        val frequentGroup = CallGroup(
            primaryId = 2L,
            number = "+919840251299",
            displayName = "Nanna",
            latestTimestampMillis = now - 7_200_000L,
            direction = CallDirection.OUTGOING,
            records = List(6) {
                CallRecord(2L + it, "+919840251299", "Nanna", now - 7_200_000L, 45L, CallDirection.OUTGOING)
            }
        )

        val dismissed = mutableSetOf<String>()
        val results = buildRealSuggestions(
            groups = listOf(frequentGroup, missedGroup),
            resolveContact = { null },
            isDismissed = { key, _ -> key in dismissed },
            nowMillis = now
        )
        assertEquals(2, results.size)
        assertEquals("Abhiram Naidu", results[0].displayName)
        assertTrue(results[0].isMissed)
        assertEquals("Frequently called", results[1].reason)

        dismissed.add(results[0].key)
        val afterDismiss = buildRealSuggestions(
            groups = listOf(frequentGroup, missedGroup),
            resolveContact = { null },
            isDismissed = { key, _ -> key in dismissed },
            nowMillis = now
        )
        assertEquals(1, afterDismiss.size)
        assertEquals("Nanna", afterDismiss[0].displayName)
    }

    @Test
    fun `buildRealSuggestions clears missed priority after positive connected callback but keeps after zero duration attempt`() {
        val now = 1_700_000_000_000L
        val zeroAttemptGroup = CallGroup(
            primaryId = 10L,
            number = "+919900112233",
            displayName = "Ravi",
            latestTimestampMillis = now - 1_200_000L,
            direction = CallDirection.OUTGOING,
            records = listOf(
                CallRecord(11L, "+919900112233", "Ravi", now - 1_200_000L, 0L, CallDirection.OUTGOING),
                CallRecord(10L, "+919900112233", "Ravi", now - 3_600_000L, 0L, CallDirection.MISSED)
            )
        )
        val connectedCallbackGroup = CallGroup(
            primaryId = 20L,
            number = "+919900445566",
            displayName = "Meera",
            latestTimestampMillis = now - 600_000L,
            direction = CallDirection.OUTGOING,
            records = listOf(
                CallRecord(21L, "+919900445566", "Meera", now - 600_000L, 95L, CallDirection.OUTGOING),
                CallRecord(20L, "+919900445566", "Meera", now - 3_000_000L, 0L, CallDirection.MISSED)
            )
        )
        val staleMissedGroup = CallGroup(
            primaryId = 30L,
            number = "+919900778899",
            displayName = "Old Caller",
            latestTimestampMillis = now - (60L * 60L * 60L * 1000L),
            direction = CallDirection.MISSED,
            records = listOf(
                CallRecord(30L, "+919900778899", "Old Caller", now - (60L * 60L * 60L * 1000L), 0L, CallDirection.MISSED)
            )
        )
        val blockedOrPrivate = listOf(
            CallGroup(40L, "", "Private number", now - 100_000L, CallDirection.MISSED),
            CallGroup(41L, "+919911223344", "Blocked", now - 100_000L, CallDirection.BLOCKED)
        )

        val results = buildRealSuggestions(
            groups = listOf(zeroAttemptGroup, connectedCallbackGroup, staleMissedGroup) + blockedOrPrivate,
            resolveContact = { null },
            isDismissed = { _, _ -> false },
            nowMillis = now
        )
        val ravi = results.first { it.displayName == "Ravi" }
        val meera = results.first { it.displayName == "Meera" }
        val old = results.first { it.displayName == "Old Caller" }
        assertTrue(ravi.isMissed)
        assertEquals("Missed today", ravi.reason)
        assertFalse(meera.isMissed)
        assertEquals("Recently called", meera.reason)
        assertFalse(old.isMissed)
        assertEquals(3, results.size)
    }

    @Test
    fun `callExtrasRepository persists notes, speed dial, and suggestion dismissal`() = runTest {
        val repo = CallExtrasRepository(context, prefs)
        repo.saveNote("+1 (555) 123-4567", "Alex", "Call back with contract")
        assertEquals("Call back with contract", repo.getNoteForNumber("5551234567")?.text)

        repo.setSpeedDial('2', "+15550001122", "Mom")
        assertEquals("Mom", repo.getSpeedDialForDigit('2')?.displayName)

        repo.dismissSuggestion("5551234567")
        assertTrue(repo.isSuggestionDismissed("5551234567", System.currentTimeMillis() - 10_000L))
        assertFalse(repo.isSuggestionDismissed("5551234567", System.currentTimeMillis() + 10_000L))

        repo.clearSpeedDial('2')
        assertNull(repo.getSpeedDialForDigit('2'))
    }

    @Test
    fun `t9SearchEngine searchContacts supports Unicode Telugu, partial names, T9 digits, and numbers`() {
        val engine = T9SearchEngine()
        val contacts = listOf(
            ContactItem(1L, "k1", "రాము", phones = listOf(ContactPhone("+91 98402 51299", "+919840251299"))),
            ContactItem(2L, "k2", "Santhosh", phones = listOf(ContactPhone("+91 99488 27700", "+919948827700")), isStarred = true),
            ContactItem(3L, "k3", "Abhiram Naidu", phones = listOf(ContactPhone("+1 555 234 5678", "+15552345678")))
        )
        engine.updateIndex(contacts)

        assertEquals(1, engine.searchContacts("రాము", contacts).size)
        assertEquals("Santhosh", engine.searchContacts("726", contacts).first().displayName)
        assertEquals("Abhiram Naidu", engine.searchContacts("naidu", contacts).first().displayName)
        assertEquals("Abhiram Naidu", engine.searchContacts("2345678", contacts).first().displayName)
        assertEquals("ర", contactSectionKey("రాము"))
        assertEquals("#", contactSectionKey("Unnamed"))
    }

    @Test
    fun `settingsRepository migrates legacy theme preferences to Vice City signature theme while preserving call toggles`() = runTest {
        val repo = LocalSettingsRepository(context, prefs)
        assertEquals(ThemeMode.VICE_CITY, ThemeMode.fromPersisted("LIGHT"))
        assertEquals(ThemeMode.VICE_CITY, ThemeMode.fromPersisted("DARK"))
        assertEquals(CallScreenThemeId.VICE_CITY, CallScreenThemeId.fromPersisted("DOT_MATRIX"))
        assertEquals(CallScreenThemeId.VICE_CITY, CallScreenThemeId.fromPersisted("MINIMAL_LIGHT"))

        repo.setThemeMode(ThemeMode.VICE_CITY)
        repo.setCallScreenTheme(CallScreenThemeId.VICE_CITY)
        repo.setDialpadTones(false)
        repo.setShowPostCallScreen(false)

        val current = repo.settings.first()
        assertEquals(ThemeMode.VICE_CITY, current.themeMode)
        assertEquals(CallScreenThemeId.VICE_CITY, current.callScreenTheme)
        assertFalse(current.dialpadTones)
        assertFalse(current.showPostCallScreen)
    }

    @Test
    fun `call duration formatter and caller identity handle long durations and unknown callers`() {
        assertEquals("00:08", formatCallDuration(8))
        assertEquals("01:05:09", formatCallDuration(3909))

        val unknown = CallSnapshot("c1", "+918328249611", "+918328249611", CallState.ACTIVE, isIncoming = true)
        val identity = resolveCallerIdentity(unknown)
        assertTrue(identity.isUnknownNumber)
        assertTrue(identity.formattedNumberWithLabel.contains("Mobile"))
    }

    @Test
    fun `resolveMainBackAction steps back through overlays and Contacts tab before prompting exit`() {
        assertEquals(
            MainBackResolution.CLOSE_SETTINGS,
            resolveMainBackAction(
                showPosterStudio = false,
                showSettingsScreen = true,
                showSpamShield = false,
                showRemindersSheet = false,
                showSearchScreen = false,
                showDialpad = false,
                currentDestination = MainDestination.CONTACTS,
                nowMillis = 5000L,
                lastExitBackMillis = 4800L
            )
        )
        assertEquals(
            MainBackResolution.NAVIGATE_TO_RECENTS,
            resolveMainBackAction(
                showPosterStudio = false,
                showSettingsScreen = false,
                showSpamShield = false,
                showRemindersSheet = false,
                showSearchScreen = false,
                showDialpad = false,
                currentDestination = MainDestination.CONTACTS,
                nowMillis = 5000L,
                lastExitBackMillis = 4800L
            )
        )
        assertEquals(
            MainBackResolution.PROMPT_EXIT_APP,
            resolveMainBackAction(
                showPosterStudio = false,
                showSettingsScreen = false,
                showSpamShield = false,
                showRemindersSheet = false,
                showSearchScreen = false,
                showDialpad = false,
                currentDestination = MainDestination.RECENTS,
                nowMillis = 5000L,
                lastExitBackMillis = 0L
            )
        )
        assertEquals(
            MainBackResolution.EXIT_APP,
            resolveMainBackAction(
                showPosterStudio = false,
                showSettingsScreen = false,
                showSpamShield = false,
                showRemindersSheet = false,
                showSearchScreen = false,
                showDialpad = false,
                currentDestination = MainDestination.RECENTS,
                nowMillis = 6500L,
                lastExitBackMillis = 5000L
            )
        )
        assertEquals(
            MainBackResolution.PROMPT_EXIT_APP,
            resolveMainBackAction(
                showPosterStudio = false,
                showSettingsScreen = false,
                showSpamShield = false,
                showRemindersSheet = false,
                showSearchScreen = false,
                showDialpad = false,
                currentDestination = MainDestination.RECENTS,
                nowMillis = 9000L,
                lastExitBackMillis = 5000L
            )
        )
    }

    @Test
    fun `isCallScreenThemeLight always returns false for unified Vice City signature theme`() {
        assertFalse(isCallScreenThemeLight(CallScreenThemeId.VICE_CITY))
        assertFalse(
            isCallScreenThemeLight(
                CallScreenThemeId.VICE_CITY,
                CustomCallThemeConfig(useLightAppearance = true)
            )
        )
    }
}
