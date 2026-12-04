package com.aura.phone.core.poster.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

sealed class PosterBackground : java.io.Serializable {
    data class Gradient(
        val topColorHex: String,
        val midColorHex: String,
        val bottomColorHex: String,
        val horizontal: Boolean = false
    ) : PosterBackground() {
        val topColor: Color get() = safeParseHexColor(topColorHex, Color(0xFF291B49))
        val midColor: Color get() = safeParseHexColor(midColorHex, Color(0xFF161022))
        val bottomColor: Color get() = safeParseHexColor(bottomColorHex, Color(0xFF09090E))
    }

    data class Photo(
        val localFilePath: String,
        val scale: Float = 1.0f,
        val panX: Float = 0.0f,
        val panY: Float = 0.0f,
        val rotation: Float = 0.0f,
        val filterPreset: String = "ORIGINAL",
        val scrimAlpha: Float = 0.35f,
        val focalX: Float? = null,
        val focalY: Float? = null,
        val brightness: Float = 0.0f,
        val contrast: Float = 1.0f,
        val saturation: Float = 1.0f
    ) : PosterBackground()

    data class Monogram(
        val backgroundColorHex: String
    ) : PosterBackground() {
        val backgroundColor: Color get() = safeParseHexColor(backgroundColorHex, Color(0xFF100D17))
    }
}

/**
 * Defensive color parser: validates hex format (#RRGGBB or #AARRGGBB) and falls back safely (EC-179).
 */
fun safeParseHexColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    val clean = hex.trim()
    val formatted = if (clean.startsWith("#")) clean else "#$clean"
    val hexDigits = formatted.removePrefix("#")
    if (hexDigits.length != 6 && hexDigits.length != 8) return fallback
    if (!hexDigits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return fallback

    return try {
        val parsed = android.graphics.Color.parseColor(formatted)
        if (parsed == 0 && formatted != "#00000000" && formatted != "#000000") {
            // Support JVM unit test environments where parseColor stub returns 0
            val intVal = hexDigits.toLong(16).toInt()
            val fullColorInt = if (hexDigits.length == 6) (0xFF000000.toInt() or intVal) else intVal
            Color(fullColorInt)
        } else {
            Color(parsed)
        }
    } catch (e: Exception) {
        fallback
    }
}

data class PosterTypography(
    val fontName: String = "Playfair Display",
    val weight: Int = 600,
    val textColorHex: String = "#F7F2F8",
    val rotationDegrees: Float = 0.0f,
    val letterSpacingSp: Float = 0.0f,
    val fontSizeSp: Float = 38.0f,
    val shadowColorHex: String = "#09090E",
    val shadowRadius: Float = 6.0f
) : java.io.Serializable {
    val fontWeight: FontWeight
        get() = FontWeight((weight.coerceIn(100, 900) / 100) * 100)

    val fontFamily: FontFamily
        get() = FontCatalog.getFontFamily(fontName)

    val textColor: Color
        get() = safeParseHexColor(textColorHex, Color(0xFFF7F2F8))

    val shadowColor: Color
        get() = safeParseHexColor(shadowColorHex, Color(0xFF09090E))
}

private val DarkIdentitySurface = Color(0xFF191620)
private val LightIdentitySurface = Color(0xFFF7F2F8)

val PosterTypography?.identitySurface: Color
    get() {
        val ink = this?.textColor ?: Color.White
        return if (com.aura.phone.core.poster.ContrastGuard.calculateContrastRatio(ink, DarkIdentitySurface) >= 3f)
            DarkIdentitySurface else LightIdentitySurface
    }

val PosterTypography?.identityCaption: Color
    get() = if (identitySurface == DarkIdentitySurface) Color(0xFFB7AABF) else Color(0xFF211C2A)

data class PosterOrbConfig(
    val enabled: Boolean = false,
    val intensity: Float = 0.8f,
    val style: String = "atmospheric",
    val sizeDp: Float = 180.0f,
    val colorHex: String? = null
) : java.io.Serializable

data class ContactPoster(
    val id: String,
    val contactLookupKey: String? = null, // null for global default
    val presetId: String = "vice_city",
    val background: PosterBackground,
    val typography: PosterTypography = PosterTypography(),
    val orb: PosterOrbConfig = PosterOrbConfig(),
    val version: Int = 4,
    val nameX: Float = 0.5f,
    val nameY: Float = 0.42f,
    val contrastStrength: Float = 0.78f,
    val contactId: Long? = null,
    val contactLookupUri: String? = null,
    val associatedNumbers: List<String> = emptyList(),
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
    val revision: Long = 1L
) : java.io.Serializable

data class PosterColorSwatch(
    val label: String,
    val hex: String
)

/**
 * Curated tonal swatches aligned with Vice City — Signature Edition.
 * Preserves tasteful restraint across backgrounds, gradients, and caller ink.
 */
object PosterCuratedPalette {
    val BACKGROUND_SWATCHES: List<PosterColorSwatch> = listOf(
        PosterColorSwatch("Midnight", "#09090E"),
        PosterColorSwatch("Obsidian", "#100D17"),
        PosterColorSwatch("Charcoal", "#191620"),
        PosterColorSwatch("Aubergine", "#291B49"),
        PosterColorSwatch("Twilight Violet", "#4E3EA1"),
        PosterColorSwatch("Muted Orchid", "#7454A6"),
        PosterColorSwatch("Dusty Rose", "#9D5579"),
        PosterColorSwatch("Coral Dusk", "#B55D6E"),
        PosterColorSwatch("Sunset Amber", "#9A6C4B")
    )

    val INK_SWATCHES: List<PosterColorSwatch> = listOf(
        PosterColorSwatch("Pearl", "#F7F2F8"),
        PosterColorSwatch("Silver", "#D7CEDE"),
        PosterColorSwatch("Sunset Peach", "#FFC58C"),
        PosterColorSwatch("Coral Rose", "#F58E99"),
        PosterColorSwatch("Flamingo", "#EA7FB5"),
        PosterColorSwatch("Orchid", "#A87BE6"),
        PosterColorSwatch("Lavender", "#C7B8EE"),
        PosterColorSwatch("Warm Ivory", "#F4EAD8"),
        PosterColorSwatch("Slate Ink", "#191620")
    )

    val GRADIENT_PAIRS: List<Triple<String, Triple<String, String, String>, String>> = listOf(
        Triple("Vice Twilight", Triple("#291B49", "#161022", "#09090E"), "Default"),
        Triple("Sunset Dusk", Triple("#5E345A", "#26162E", "#09090E"), "Sunset"),
        Triple("Flamingo Noir", Triple("#4A223C", "#1E1220", "#09090E"), "Flamingo"),
        Triple("Midnight Indigo", Triple("#1F234A", "#121324", "#07070B"), "Indigo"),
        Triple("Warm Amber", Triple("#5A3E36", "#23191A", "#09090E"), "Amber"),
        Triple("Obsidian Silk", Triple("#211C2A", "#120F18", "#050508"), "Silk")
    )
}

data class PosterPreset(
    val id: String,
    val name: String,
    val description: String,
    val poster: ContactPoster
)

/**
 * Single signature poster composition (Vice City — Signature Edition).
 * Legacy preset IDs safely resolve to [VICE_CITY] while custom user contact photos remain intact.
 */
object PosterPresets {
    val VICE_CITY = PosterPreset(
        id = "vice_city",
        name = "Signature Edition",
        description = "Midnight ink and restrained Miami twilight atmosphere",
        poster = ContactPoster(
            id = "preset_vice_city",
            presetId = "vice_city",
            background = PosterBackground.Gradient(
                topColorHex = "#291B49",
                midColorHex = "#161022",
                bottomColorHex = "#09090E"
            ),
            typography = PosterTypography(
                fontName = "Playfair Display",
                weight = 600,
                textColorHex = "#F7F2F8",
                shadowColorHex = "#09090E",
                shadowRadius = 6.0f
            ),
            orb = PosterOrbConfig(enabled = false)
        )
    )

    val ALL_PRESETS: List<PosterPreset> = listOf(VICE_CITY)

    fun getById(@Suppress("UNUSED_PARAMETER") presetId: String): PosterPreset = VICE_CITY

    fun findById(@Suppress("UNUSED_PARAMETER") presetId: String): PosterPreset = VICE_CITY
}
