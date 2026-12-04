package com.aura.phone.core.designsystem

import android.content.Context
import android.content.SharedPreferences
import com.aura.phone.core.designsystem.theme.AmoledDarkPalette
import com.aura.phone.core.designsystem.theme.ThemeMode
import com.aura.phone.core.designsystem.theme.ViceCitySignaturePalette
import com.aura.phone.core.designsystem.theme.ViceColors
import com.aura.phone.core.poster.model.PosterPresets
import com.aura.phone.core.settings.CallScreenThemeId
import com.aura.phone.core.settings.LocalSettingsRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViceCityThemeTest {

    @Test
    fun `single signature theme enforces Vice City plum hierarchy and distinct semantic colors`() {
        assertEquals(listOf(ThemeMode.VICE_CITY), ThemeMode.entries)
        assertEquals(listOf(CallScreenThemeId.VICE_CITY), CallScreenThemeId.entries)
        assertEquals(1, PosterPresets.ALL_PRESETS.size)

        assertTrue(ViceCitySignaturePalette.isDark)
        assertEquals(ViceCitySignaturePalette, AmoledDarkPalette)
        assertEquals(ViceColors.PrimaryCanvas, ViceCitySignaturePalette.background)
        assertEquals(ViceColors.MidnightPlum, ViceCitySignaturePalette.callBackground)
        assertEquals(ViceColors.TopPlumWash, ViceCitySignaturePalette.canvasTop)
        assertEquals(ViceColors.DeepAubergine, ViceCitySignaturePalette.deepSurface)
        assertEquals(ViceColors.PrimarySurface, ViceCitySignaturePalette.primarySurface)
        assertEquals(ViceColors.SecondarySurface, ViceCitySignaturePalette.secondarySurface)
        assertEquals(ViceColors.ElevatedSurface, ViceCitySignaturePalette.elevatedSurface)
        assertEquals(ViceColors.SelectedPearl, ViceCitySignaturePalette.selectedNav)
        assertEquals(ViceColors.InkOnPearl, ViceCitySignaturePalette.selectedNavText)

        val semanticColors = setOf(
            ViceCitySignaturePalette.callGreen,
            ViceCitySignaturePalette.endCallRed,
            ViceCitySignaturePalette.missedCallRed,
            ViceCitySignaturePalette.holdAmber,
            ViceCitySignaturePalette.successGreen
        )
        assertEquals(5, semanticColors.size)

        val callTypeColors = setOf(
            ViceCitySignaturePalette.missedCallRed,
            ViceCitySignaturePalette.outgoingLavender,
            ViceCitySignaturePalette.incomingMint,
            ViceCitySignaturePalette.declinedAmber,
            ViceCitySignaturePalette.blockedMauve,
            ViceCitySignaturePalette.failedCoral,
            ViceCitySignaturePalette.confirmedSpamRed
        )
        assertEquals(7, callTypeColors.size)

        assertNotEquals(ViceCitySignaturePalette.accentViolet, ViceCitySignaturePalette.callGreen)
        assertNotEquals(ViceCitySignaturePalette.accentPeach, ViceCitySignaturePalette.endCallRed)
    }

    @Test
    fun `legacy persisted theme and call screen preferences migrate to Vice City while preserving user settings`() = runTest {
        val storage = mutableMapOf<String, Any?>(
            "theme_mode" to "LIGHT",
            "call_screen_theme" to "DOT_MATRIX",
            "dialpad_tones" to false,
            "haptic_feedback" to true,
            "show_post_call" to false
        )
        val context = mockk<Context>(relaxed = true)
        val prefs = mockk<SharedPreferences>(relaxed = true)
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { prefs.edit() } returns editor
        every { editor.putBoolean(any(), any()) } answers {
            storage[args[0] as String] = args[1]
            editor
        }
        every { editor.putString(any(), any()) } answers {
            val v = args[1] as? String
            if (v != null) storage[args[0] as String] = v else storage.remove(args[0] as String)
            editor
        }
        every { editor.commit() } returns true
        every { editor.apply() } returns Unit
        every { prefs.getBoolean(any(), any()) } answers {
            (storage[args[0] as String] as? Boolean) ?: (args[1] as Boolean)
        }
        every { prefs.getString(any(), any()) } answers {
            (storage[args[0] as String] as? String) ?: (args[1] as? String)
        }

        val repo = LocalSettingsRepository(context, prefs)
        val migrated = repo.settings.first()
        assertEquals(ThemeMode.VICE_CITY, migrated.themeMode)
        assertEquals(CallScreenThemeId.VICE_CITY, migrated.callScreenTheme)
        assertFalse(migrated.dialpadTones)
        assertTrue(migrated.hapticFeedback)
        assertFalse(migrated.showPostCallScreen)
    }
}
