package com.aura.phone.core.settings

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SettingsRepositoryTest {

    private val context: Context = mockk(relaxed = true)
    private val prefs: SharedPreferences = mockk(relaxed = true)
    private val editor: SharedPreferences.Editor = mockk(relaxed = true)
    private val memoryStorage = mutableMapOf<String, Any?>()

    private lateinit var repository: LocalSettingsRepository

    @Before
    fun setUp() {
        memoryStorage.clear()

        every { prefs.edit() } returns editor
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

        repository = LocalSettingsRepository(context, prefs)
    }

    @Test
    fun `default settings are properly initialized`() = runTest {
        val settings = repository.settings.first()
        assertFalse(settings.simpleMode)
        assertFalse(settings.highContrast)
        assertFalse(settings.announceCallerTTS)
        assertFalse(settings.reducedMotion)
        assertTrue(settings.proximitySensorEnabled)
        assertEquals("", settings.customVoicemailNumber)
    }

    @Test
    fun `updateSettings updates all settings and emits new values`() = runTest {
        val newSettings = AppSettings(
            simpleMode = true,
            highContrast = true,
            announceCallerTTS = true,
            reducedMotion = true,
            proximitySensorEnabled = false,
            customVoicemailNumber = "123456"
        )
        repository.updateSettings(newSettings)

        val retrieved = repository.settings.first()
        assertEquals(newSettings, retrieved)
    }

    @Test
    fun `setSimpleMode updates state correctly`() = runTest {
        repository.setSimpleMode(true)
        assertTrue(repository.settings.first().simpleMode)

        repository.setSimpleMode(false)
        assertFalse(repository.settings.first().simpleMode)
    }

    @Test
    fun `setHighContrast updates state correctly`() = runTest {
        repository.setHighContrast(true)
        assertTrue(repository.settings.first().highContrast)

        repository.setHighContrast(false)
        assertFalse(repository.settings.first().highContrast)
    }

    @Test
    fun `setAnnounceCallerTTS updates state correctly`() = runTest {
        repository.setAnnounceCallerTTS(true)
        assertTrue(repository.settings.first().announceCallerTTS)

        repository.setAnnounceCallerTTS(false)
        assertFalse(repository.settings.first().announceCallerTTS)
    }

    @Test
    fun `setReducedMotion updates state correctly`() = runTest {
        repository.setReducedMotion(true)
        assertTrue(repository.settings.first().reducedMotion)

        repository.setReducedMotion(false)
        assertFalse(repository.settings.first().reducedMotion)
    }

    @Test
    fun `setProximitySensorEnabled updates state correctly`() = runTest {
        repository.setProximitySensorEnabled(false)
        assertFalse(repository.settings.first().proximitySensorEnabled)

        repository.setProximitySensorEnabled(true)
        assertTrue(repository.settings.first().proximitySensorEnabled)
    }

    @Test
    fun `setCustomVoicemailNumber trims and updates correctly`() = runTest {
        repository.setCustomVoicemailNumber("  +18005550199  ")
        assertEquals("+18005550199", repository.settings.first().customVoicemailNumber)
    }
}
