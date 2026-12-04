package com.aura.phone.core.calllog

import android.content.Context
import android.content.SharedPreferences
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallRecord
import com.aura.phone.core.settings.AppSettings
import com.aura.phone.core.settings.ContactClickAction
import com.aura.phone.core.settings.ContactNameFormat
import com.aura.phone.core.settings.DefaultStartTab
import com.aura.phone.core.settings.LocalSettingsRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallLogAndBackupParityTest {

    @Test
    fun groupCallRecordsHonorsGroupingToggleAndSuffixSafety() {
        val ctx = mockk<Context>(relaxed = true)
        val repo = SystemCallLogRepository(ctx)
        val dayAnchor = 1_700_000_000_000L
        val records = listOf(
            CallRecord(1L, "+15555551234", "Alice", dayAnchor, 10L, CallDirection.INCOMING, null),
            CallRecord(2L, "5555551234", "Alice", dayAnchor - 5_000L, 12L, CallDirection.OUTGOING, null),
            // 7-digit number must NOT merge with 10-digit number
            CallRecord(3L, "5551234", "Local", dayAnchor - 10_000L, 5L, CallDirection.MISSED, null)
        )

        val grouped = repo.groupCallRecords(records, groupSubsequent = true)
        assertEquals(2, grouped.size)
        assertEquals(2, grouped[0].records.size)
        assertEquals(1, grouped[1].records.size)

        val ungrouped = repo.groupCallRecords(records, groupSubsequent = false)
        assertEquals(3, ungrouped.size)
        assertTrue(ungrouped.all { it.records.size == 1 })
    }

    @Test
    fun callLogBackupJsonRoundTripAndMalformedGuards() {
        val sample = listOf(
            CallRecord(10L, "+15551230001", "Alice", 1_700_000_100_000L, 45L, CallDirection.OUTGOING, "sim1"),
            CallRecord(11L, "5551230002", "", 1_700_000_200_000L, 0L, CallDirection.MISSED, null),
            CallRecord(12L, "", "Private", 1_700_000_300_000L, 5L, CallDirection.INCOMING, null)
        )
        val json = CallLogBackupService.exportToJson(sample)
        val parsed = CallLogBackupService.parseFromJson(json)
        assertEquals(2, parsed.size)
        assertEquals("+15551230001", parsed[0].number)
        assertEquals("Alice", parsed[0].cachedName)
        assertEquals(45L, parsed[0].durationSeconds)
        assertEquals(CallDirection.OUTGOING, parsed[0].direction)
        assertEquals(CallDirection.MISSED, parsed[1].direction)

        assertTrue(CallLogBackupService.parseFromJson("not-json").isEmpty())
    }

    @Test
    fun localSettingsRepositoryPersistsAllParityPreferences() = runBlocking {
        val backing = mutableMapOf<String, Any?>()
        val prefs = createInMemoryPrefs(backing)
        val ctx = mockk<Context>(relaxed = true)

        val repo = LocalSettingsRepository(ctx, prefs)
        repo.setVibrateOnConnect(false)
        repo.setVibrateOnDisconnect(false)
        repo.setMaxRingtoneVolumeIncoming(true)
        repo.setFloatingCallBubbleEnabled(true)
        repo.setOpenDialpadAtLaunch(true)
        repo.setGroupSubsequentCalls(false)
        repo.setShowFrequentContactsShortcuts(false)
        repo.setShowCallConfirmation(true)
        repo.setHideDialpadLetters(true)
        repo.setFormatPhoneNumbers(false)
        repo.setOnContactClickAction(ContactClickAction.CALL)
        repo.setDefaultStartTab(DefaultStartTab.CONTACTS)
        repo.setLastUsedTab("CONTACTS")
        repo.setContactNameFormat(ContactNameFormat.SURNAME_COMMA_FIRST)
        repo.setDefaultContactAccount("user@example.com", "com.google")

        // Recreate repository over the same SharedPreferences backing map to verify disk round-trip
        val reloaded: AppSettings = LocalSettingsRepository(ctx, prefs).settings.first()
        assertFalse(reloaded.vibrateOnConnect)
        assertFalse(reloaded.vibrateOnDisconnect)
        assertTrue(reloaded.maxRingtoneVolumeIncoming)
        assertTrue(reloaded.floatingCallBubbleEnabled)
        assertTrue(reloaded.openDialpadAtLaunch)
        assertFalse(reloaded.groupSubsequentCalls)
        assertFalse(reloaded.showFrequentContactsShortcuts)
        assertTrue(reloaded.showCallConfirmation)
        assertTrue(reloaded.hideDialpadLetters)
        assertFalse(reloaded.formatPhoneNumbers)
        assertEquals(ContactClickAction.CALL, reloaded.onContactClickAction)
        assertEquals(DefaultStartTab.CONTACTS, reloaded.defaultStartTab)
        assertEquals("CONTACTS", reloaded.lastUsedTab)
        assertEquals(ContactNameFormat.SURNAME_COMMA_FIRST, reloaded.contactNameFormat)
        assertEquals("user@example.com", reloaded.defaultContactAccountName)
        assertEquals("com.google", reloaded.defaultContactAccountType)
        assertTrue(reloaded.hasDefaultContactAccountChoice)
    }

    private fun createInMemoryPrefs(backing: MutableMap<String, Any?>): SharedPreferences {
        val prefs = mockk<SharedPreferences>()
        val editor = mockk<SharedPreferences.Editor>()
        every { prefs.contains(any()) } answers { backing.containsKey(firstArg()) }
        every { prefs.getBoolean(any(), any()) } answers { backing[firstArg()] as? Boolean ?: secondArg() }
        every { prefs.getInt(any(), any()) } answers { backing[firstArg()] as? Int ?: secondArg() }
        every { prefs.getString(any(), any()) } answers { backing[firstArg()] as? String ?: secondArg() }
        every { prefs.edit() } returns editor
        every { editor.putBoolean(any(), any()) } answers { backing[firstArg()] = secondArg<Boolean>(); editor }
        every { editor.putInt(any(), any()) } answers { backing[firstArg()] = secondArg<Int>(); editor }
        every { editor.putString(any(), any()) } answers {
            val key = firstArg<String>()
            val value = secondArg<String?>()
            if (value == null) backing.remove(key) else backing[key] = value
            editor
        }
        every { editor.remove(any()) } answers { backing.remove(firstArg()); editor }
        every { editor.commit() } returns true
        every { editor.apply() } returns Unit
        return prefs
    }
}
