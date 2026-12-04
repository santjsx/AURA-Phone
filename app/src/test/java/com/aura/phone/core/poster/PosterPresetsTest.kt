package com.aura.phone.core.poster

import com.aura.phone.core.poster.model.PosterBackground
import com.aura.phone.core.poster.model.PosterPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PosterPresetsTest {

    @Test
    fun viceCitySignature_isConfiguredAsSingleDefaultPreset() {
        val presets = PosterPresets.ALL_PRESETS
        assertEquals(1, presets.size)

        val signature = PosterPresets.VICE_CITY
        assertEquals("vice_city", signature.id)
        assertTrue(signature.poster.background is PosterBackground.Gradient)
        assertFalse(signature.poster.orb.enabled)
    }

    @Test
    fun getById_legacyOrUnknownPreset_fallsBackToViceCity() {
        assertEquals(PosterPresets.VICE_CITY, PosterPresets.getById("aurora"))
        assertEquals(PosterPresets.VICE_CITY, PosterPresets.getById("obsidian"))
        assertEquals(PosterPresets.VICE_CITY, PosterPresets.getById("solstice"))
        assertEquals(PosterPresets.VICE_CITY, PosterPresets.getById("unknown_preset_xyz"))
    }
}
