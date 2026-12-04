package com.aura.phone.core.screening

import android.content.Context
import android.content.SharedPreferences
import com.aura.phone.core.screening.model.ScreeningAction
import com.aura.phone.core.screening.model.ScreeningLogEntry
import com.aura.phone.core.screening.model.ScreeningReason
import com.aura.phone.core.screening.model.ScreeningSettings
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

class SpamShieldRepositoryTest {

    private val context: Context = mockk(relaxed = true)
    private val prefs: SharedPreferences = mockk(relaxed = true)
    private val editor: SharedPreferences.Editor = mockk(relaxed = true)
    private val memoryStorage = mutableMapOf<String, Any?>()
    private lateinit var previousLocale: Locale

    private lateinit var repository: LocalSpamShieldRepository

    @Before
    fun setUp() {
        previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        memoryStorage.clear()

        every { prefs.edit() } returns editor
        every { editor.commit() } returns true
        every { editor.putBoolean(any(), any()) } answers {
            val key = args[0] as String
            val value = args[1] as Boolean
            memoryStorage[key] = value
            editor
        }
        every { editor.putString(any(), any()) } answers {
            val key = args[0] as String
            val value = args[1] as? String
            if (value != null) {
                memoryStorage[key] = value
            } else {
                memoryStorage.remove(key)
            }
            editor
        }
        every { editor.remove(any()) } answers {
            val key = args[0] as String
            memoryStorage.remove(key)
            editor
        }
        every { editor.apply() } returns Unit

        every { prefs.getBoolean(any(), any()) } answers {
            val key = args[0] as String
            val defVal = args[1] as Boolean
            (memoryStorage[key] as? Boolean) ?: defVal
        }
        every { prefs.getString(any(), any()) } answers {
            val key = args[0] as String
            val defVal = args[1] as? String
            (memoryStorage[key] as? String) ?: defVal
        }

        repository = LocalSpamShieldRepository(context, prefs, useDatabaseStorage = false)
    }

    @After
    fun tearDown() {
        Locale.setDefault(previousLocale)
    }

    @Test
    fun `default settings are properly initialized`() = runTest {
        val settings = repository.getSettings().first()
        assertTrue(settings.enabled)
        assertTrue(settings.blockPrivateNumbers)
        assertFalse(settings.blockUnknownNumbers)
        assertFalse(settings.silenceInsteadOfReject)
    }

    @Test
    fun `updateSettings updates and emits new values`() = runTest {
        val newSettings = ScreeningSettings(
            enabled = false,
            blockPrivateNumbers = false,
            blockUnknownNumbers = true,
            silenceInsteadOfReject = true
        )
        repository.updateSettings(newSettings)

        val retrieved = repository.getSettings().first()
        assertEquals(newSettings, retrieved)
    }

    @Test
    fun `blockNumber adds item and matches normalized numbers`() = runTest {
        val blocked = repository.blockNumber("+1 (555) 234-5678", "Spam Telemarketer")
        assertTrue(blocked)

        val list = repository.getBlockedNumbers().first()
        assertEquals(1, list.size)
        assertEquals("+1 (555) 234-5678", list[0].number)
        assertEquals("15552345678", list[0].normalizedNumber)

        // Matching test
        assertTrue(repository.isNumberBlocked("5552345678"))
        assertTrue(repository.isNumberBlocked("+15552345678"))
        assertFalse(repository.isNumberBlocked("5559990000"))
    }

    @Test
    fun `unblockNumber removes item from blocklist`() = runTest {
        repository.blockNumber("15550001111", "Robocall")
        assertTrue(repository.isNumberBlocked("15550001111"))

        val unblocked = repository.unblockNumber("15550001111")
        assertTrue(unblocked)
        assertFalse(repository.isNumberBlocked("15550001111"))
        assertEquals(0, repository.getBlockedNumbers().first().size)
    }

    @Test
    fun `screening logs are saved and retrieved accurately`() = runTest {
        val log = ScreeningLogEntry(
            id = "log-1",
            number = "+15559998888",
            timestamp = 1000000L,
            action = ScreeningAction.REJECT,
            reason = ScreeningReason.LOCAL_BLOCKLIST,
            details = "Blocked per user rule"
        )
        repository.addScreeningLog(log)

        val logs = repository.getScreeningLogs().first()
        assertEquals(1, logs.size)
        assertEquals(log.id, logs[0].id)
        assertEquals(log.number, logs[0].number)
        assertEquals(ScreeningAction.REJECT, logs[0].action)
        assertEquals(ScreeningReason.LOCAL_BLOCKLIST, logs[0].reason)

        repository.clearScreeningLogs()
        assertEquals(0, repository.getScreeningLogs().first().size)
    }

    @Test
    fun `sim preference can be saved and retrieved`() = runTest {
        repository.setSimPreference("lookup_alice", "phone_account_sim_2")
        val pref = repository.getSimPreference("lookup_alice")
        assertEquals("phone_account_sim_2", pref)
    }

    @Test
    fun `reportSpam and markNotSpam maintain allowlist and blocklist mutual consistency`() = runTest {
        assertTrue(repository.reportSpam("+15557654321", "Scam / Fraud", alsoBlock = true))
        assertTrue(repository.isNumberBlocked("+15557654321"))
        assertFalse(repository.isNumberTrusted("+15557654321"))
        val rep = repository.lookupLocalReputation("+15557654321")
        assertNotNull(rep)

        assertTrue(repository.markNotSpam("+15557654321", addToAllowlist = true))
        assertFalse(repository.isNumberBlocked("+15557654321"))
        assertTrue(repository.isNumberTrusted("+15557654321"))
        assertNull(repository.lookupLocalReputation("+15557654321"))
    }

    @Test
    fun `settings, blocked numbers, trusted numbers, and logs persist cleanly via JSON serialization`() = runTest {
        val customSettings = ScreeningSettings(
            enabled = true,
            blockedPrefixes = listOf("+140", "+1844"),
            keepBlockedCallHistory = true
        )
        repository.updateSettings(customSettings)
        repository.blockNumber("+15551002000", "Telemarketer")
        repository.trustNumber("+15553004000", "Family Doctor")
        repository.addScreeningLog(
            ScreeningLogEntry(
                id = "persist-log-1",
                number = "+15551002000",
                timestamp = 12345L,
                action = ScreeningAction.REJECT,
                reason = ScreeningReason.LOCAL_BLOCKLIST,
                details = "Blocked telemarketer"
            )
        )

        val reloaded = LocalSpamShieldRepository(context, prefs, useDatabaseStorage = false)
        assertEquals(listOf("+140", "+1844"), reloaded.getSettings().first().blockedPrefixes)
        assertTrue(reloaded.isNumberBlocked("+15551002000"))
        assertTrue(reloaded.isNumberTrusted("+15553004000"))
        assertEquals("persist-log-1", reloaded.getScreeningLogs().first().first().id)
    }
}
