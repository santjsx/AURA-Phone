package com.aura.phone.core.poster

import com.aura.phone.core.poster.model.FontCatalog
import com.aura.phone.core.poster.model.FontCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FontCatalogTest {

    @Test
    fun studioFontChoicesUseDistinctFamiliesAndSemiboldWeight() {
        org.junit.Assert.assertNotEquals(FontCatalog.getFontFamily("Inter"), FontCatalog.getFontFamily("Outfit"))
        val typography = com.aura.phone.core.poster.model.PosterTypography(weight = 600)
        assertEquals(androidx.compose.ui.text.font.FontWeight.SemiBold, typography.fontWeight)
    }

    @Test
    fun fontCatalog_containsAtLeast50Fonts() {
        val fonts = FontCatalog.FONTS
        assertTrue("Catalog should contain at least 50 fonts, found ${fonts.size}", fonts.size >= 50)
    }

    @Test
    fun fontCatalog_allCategoriesAreRepresented() {
        val categories = FontCatalog.FONTS.map { it.category }.distinct()
        assertTrue(categories.contains(FontCategory.SANS))
        assertTrue(categories.contains(FontCategory.SERIF))
        assertTrue(categories.contains(FontCategory.DISPLAY))
        assertTrue(categories.contains(FontCategory.SCRIPT))
        assertTrue(categories.contains(FontCategory.MONO))
    }

    @Test
    fun fontCatalog_getFontFamily_resolvesKnownAndUnknown() {
        val interFamily = FontCatalog.getFontFamily("Inter")
        assertNotNull(interFamily)

        val robotoFamily = FontCatalog.getFontFamily("Roboto")
        assertNotNull(robotoFamily)

        val fallback = FontCatalog.getFontFamily("UnknownNonExistentFont")
        assertNotNull(fallback)
    }

    @Test
    fun fontCatalog_appleColorsAreAvailable() {
        assertTrue(FontCatalog.APPLE_PALETTE_COLORS.size >= 20)
        assertTrue(FontCatalog.APPLE_PALETTE_COLORS.any { it.equals("#FFFFFF", ignoreCase = true) })
    }
}
