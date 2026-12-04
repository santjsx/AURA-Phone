package com.aura.phone.core.poster.model

import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font as GoogleComposeFont
import androidx.compose.ui.text.googlefonts.GoogleFont
import com.aura.phone.R

enum class FontCategory(val label: String) {
    ALL("All"),
    SANS("Modern Sans"),
    SERIF("Luxury Serif"),
    DISPLAY("Poster & Bold"),
    SCRIPT("Script & Signature"),
    MONO("Tech & Mono")
}

data class FontOption(
    val name: String,
    val category: FontCategory,
    val sampleText: String = "Aa",
    val systemFamily: String = "sans-serif",
    val defaultWeight: Int = 400,
    val defaultLetterSpacingSp: Float = 0f,
    val defaultStyle: Int = Typeface.NORMAL
)

object FontCatalog {

    val APPLE_PALETTE_COLORS: List<String> = listOf(
        "#FFFFFF", "#F2F2F7", "#E5E5EA", "#8E8E93",
        "#007AFF", "#5856D6", "#AF52DE", "#FF2D55",
        "#FF3B30", "#FF9500", "#FFCC00", "#34C759",
        "#00C7BE", "#30B0C7", "#32ADE6", "#64D2FF",
        "#BF5AF2", "#FF375F", "#FF9F0A", "#FFD60A",
        "#30D158", "#40CBE0", "#66D4CF", "#1C1C1E"
    )

    val FONTS: List<FontOption> = listOf(
        // Category 1: Clean Modern Sans (12)
        FontOption("Inter", FontCategory.SANS, sampleText = "Aa", systemFamily = "sans-serif", defaultWeight = 400, defaultLetterSpacingSp = 0.5f),
        FontOption("Roboto", FontCategory.SANS, sampleText = "Aa", systemFamily = "sans-serif-medium", defaultWeight = 500),
        FontOption("Montserrat", FontCategory.SANS, sampleText = "Aa", systemFamily = "sans-serif-black", defaultWeight = 900, defaultLetterSpacingSp = 1.2f),
        FontOption("Poppins", FontCategory.SANS, sampleText = "Aa", systemFamily = "sans-serif", defaultWeight = 600, defaultLetterSpacingSp = 0.2f),
        FontOption("Outfit", FontCategory.SANS, sampleText = "Aa", systemFamily = "sans-serif-light", defaultWeight = 300, defaultLetterSpacingSp = 1.5f),
        FontOption("Plus Jakarta Sans", FontCategory.SANS, sampleText = "Aa", systemFamily = "sans-serif-condensed", defaultWeight = 700, defaultLetterSpacingSp = 0.5f),
        FontOption("Urbanist", FontCategory.SANS, sampleText = "Aa", systemFamily = "sans-serif-thin", defaultWeight = 100, defaultLetterSpacingSp = 2.0f),
        FontOption("Lexend", FontCategory.SANS, sampleText = "Aa", systemFamily = "sans-serif", defaultWeight = 400, defaultLetterSpacingSp = 0.8f),
        FontOption("Manrope", FontCategory.SANS, sampleText = "Aa", systemFamily = "sans-serif-black", defaultWeight = 800),
        FontOption("DM Sans", FontCategory.SANS, sampleText = "Aa", systemFamily = "sans-serif-light", defaultWeight = 300),
        FontOption("Space Grotesk", FontCategory.SANS, sampleText = "Aa", systemFamily = "sans-serif-medium", defaultWeight = 700, defaultLetterSpacingSp = 1.0f),
        FontOption("Work Sans", FontCategory.SANS, sampleText = "Aa", systemFamily = "sans-serif-condensed-light", defaultWeight = 300),

        // Category 2: Editorial & Luxury Serif (10)
        FontOption("Playfair Display", FontCategory.SERIF, sampleText = "Aa", systemFamily = "serif", defaultWeight = 700, defaultStyle = Typeface.BOLD),
        FontOption("Cinzel", FontCategory.SERIF, sampleText = "Aa", systemFamily = "serif-monospace", defaultWeight = 700, defaultLetterSpacingSp = 2.0f, defaultStyle = Typeface.BOLD),
        FontOption("Cormorant Garamond", FontCategory.SERIF, sampleText = "Aa", systemFamily = "serif", defaultWeight = 300, defaultLetterSpacingSp = 1.0f, defaultStyle = Typeface.ITALIC),
        FontOption("Bodoni Moda", FontCategory.SERIF, sampleText = "Aa", systemFamily = "serif", defaultWeight = 800, defaultLetterSpacingSp = 1.5f, defaultStyle = Typeface.BOLD_ITALIC),
        FontOption("Prata", FontCategory.SERIF, sampleText = "Aa", systemFamily = "serif", defaultWeight = 400, defaultLetterSpacingSp = 1.2f, defaultStyle = Typeface.NORMAL),
        FontOption("Lora", FontCategory.SERIF, sampleText = "Aa", systemFamily = "serif", defaultWeight = 500, defaultStyle = Typeface.ITALIC),
        FontOption("Merriweather", FontCategory.SERIF, sampleText = "Aa", systemFamily = "serif", defaultWeight = 700, defaultStyle = Typeface.BOLD),
        FontOption("Libre Baskerville", FontCategory.SERIF, sampleText = "Aa", systemFamily = "serif", defaultWeight = 400, defaultStyle = Typeface.NORMAL),
        FontOption("Spectral", FontCategory.SERIF, sampleText = "Aa", systemFamily = "serif", defaultWeight = 300, defaultStyle = Typeface.ITALIC),
        FontOption("Fraunces", FontCategory.SERIF, sampleText = "Aa", systemFamily = "serif", defaultWeight = 900, defaultStyle = Typeface.BOLD),

        // Category 3: Display & Bold Poster (10)
        FontOption("Bebas Neue", FontCategory.DISPLAY, sampleText = "Aa", systemFamily = "sans-serif-condensed", defaultWeight = 800, defaultLetterSpacingSp = 2.0f, defaultStyle = Typeface.BOLD),
        FontOption("Anton", FontCategory.DISPLAY, sampleText = "Aa", systemFamily = "sans-serif-black", defaultWeight = 900, defaultLetterSpacingSp = 1.0f),
        FontOption("Oswald", FontCategory.DISPLAY, sampleText = "Aa", systemFamily = "sans-serif-condensed", defaultWeight = 700, defaultLetterSpacingSp = 0.8f),
        FontOption("Archivo Black", FontCategory.DISPLAY, sampleText = "Aa", systemFamily = "sans-serif-black", defaultWeight = 900, defaultStyle = Typeface.BOLD),
        FontOption("Syne", FontCategory.DISPLAY, sampleText = "Aa", systemFamily = "sans-serif-medium", defaultWeight = 800, defaultLetterSpacingSp = 1.5f),
        FontOption("Cabinet Grotesk", FontCategory.DISPLAY, sampleText = "Aa", systemFamily = "sans-serif-black", defaultWeight = 800),
        FontOption("Clash Display", FontCategory.DISPLAY, sampleText = "Aa", systemFamily = "sans-serif-condensed", defaultWeight = 700, defaultLetterSpacingSp = 1.0f, defaultStyle = Typeface.BOLD),
        FontOption("Unbounded", FontCategory.DISPLAY, sampleText = "Aa", systemFamily = "sans-serif-black", defaultWeight = 800, defaultLetterSpacingSp = 1.0f),
        FontOption("Russo One", FontCategory.DISPLAY, sampleText = "Aa", systemFamily = "sans-serif-black", defaultWeight = 800, defaultStyle = Typeface.BOLD),
        FontOption("Impact", FontCategory.DISPLAY, sampleText = "Aa", systemFamily = "sans-serif-condensed", defaultWeight = 900, defaultStyle = Typeface.BOLD),

        // Category 4: Signature & Script (10)
        FontOption("Pacifico", FontCategory.SCRIPT, sampleText = "Aa", systemFamily = "cursive", defaultWeight = 400, defaultStyle = Typeface.NORMAL),
        FontOption("Dancing Script", FontCategory.SCRIPT, sampleText = "Aa", systemFamily = "cursive", defaultWeight = 700, defaultLetterSpacingSp = 0.5f, defaultStyle = Typeface.BOLD),
        FontOption("Great Vibes", FontCategory.SCRIPT, sampleText = "Aa", systemFamily = "cursive", defaultWeight = 400, defaultLetterSpacingSp = 1.0f, defaultStyle = Typeface.ITALIC),
        FontOption("Sacramento", FontCategory.SCRIPT, sampleText = "Aa", systemFamily = "casual", defaultWeight = 300, defaultLetterSpacingSp = 1.2f, defaultStyle = Typeface.NORMAL),
        FontOption("Caveat", FontCategory.SCRIPT, sampleText = "Aa", systemFamily = "casual", defaultWeight = 700, defaultLetterSpacingSp = 0.5f, defaultStyle = Typeface.BOLD),
        FontOption("Satisfy", FontCategory.SCRIPT, sampleText = "Aa", systemFamily = "cursive", defaultWeight = 400, defaultStyle = Typeface.NORMAL),
        FontOption("Yellowtail", FontCategory.SCRIPT, sampleText = "Aa", systemFamily = "casual", defaultWeight = 600, defaultStyle = Typeface.BOLD),
        FontOption("Shadows Into Light", FontCategory.SCRIPT, sampleText = "Aa", systemFamily = "casual", defaultWeight = 300, defaultStyle = Typeface.NORMAL),
        FontOption("Allura", FontCategory.SCRIPT, sampleText = "Aa", systemFamily = "cursive", defaultWeight = 300, defaultLetterSpacingSp = 1.5f, defaultStyle = Typeface.ITALIC),
        FontOption("Parisienne", FontCategory.SCRIPT, sampleText = "Aa", systemFamily = "cursive", defaultWeight = 700, defaultStyle = Typeface.BOLD_ITALIC),

        // Category 5: Futuristic & Monospace (8)
        FontOption("Fira Code", FontCategory.MONO, sampleText = "Aa", systemFamily = "monospace", defaultWeight = 500, defaultLetterSpacingSp = 0.5f, defaultStyle = Typeface.NORMAL),
        FontOption("JetBrains Mono", FontCategory.MONO, sampleText = "Aa", systemFamily = "monospace", defaultWeight = 700, defaultStyle = Typeface.BOLD),
        FontOption("Space Mono", FontCategory.MONO, sampleText = "Aa", systemFamily = "monospace", defaultWeight = 600, defaultLetterSpacingSp = 1.0f, defaultStyle = Typeface.ITALIC),
        FontOption("Orbitron", FontCategory.MONO, sampleText = "Aa", systemFamily = "sans-serif-condensed", defaultWeight = 800, defaultLetterSpacingSp = 2.5f, defaultStyle = Typeface.BOLD),
        FontOption("Audiowide", FontCategory.MONO, sampleText = "Aa", systemFamily = "monospace", defaultWeight = 800, defaultLetterSpacingSp = 1.8f, defaultStyle = Typeface.BOLD),
        FontOption("Michroma", FontCategory.MONO, sampleText = "Aa", systemFamily = "sans-serif-condensed", defaultWeight = 700, defaultLetterSpacingSp = 2.0f),
        FontOption("Share Tech Mono", FontCategory.MONO, sampleText = "Aa", systemFamily = "monospace", defaultWeight = 400, defaultStyle = Typeface.NORMAL),
        FontOption("VT323", FontCategory.MONO, sampleText = "Aa", systemFamily = "monospace", defaultWeight = 600, defaultLetterSpacingSp = 3.0f, defaultStyle = Typeface.BOLD)
    )

    private val fontProvider by lazy {
        GoogleFont.Provider(
            providerAuthority = "com.google.android.gms.fonts",
            providerPackage = "com.google.android.gms",
            certificates = R.array.com_google_android_gms_fonts_certs
        )
    }

    private val fontFamilies = java.util.concurrent.ConcurrentHashMap<String, FontFamily>()

    fun getFontOption(fontName: String): FontOption? {
        return FONTS.firstOrNull { it.name.equals(fontName, ignoreCase = true) }
    }

    fun getFontFamily(fontName: String): FontFamily {
        // Deliberate compatibility substitution: legacy dotted font IDs map cleanly to solid sans/display without mutating saved data.
        if (fontName.contains("dot", ignoreCase = true) || fontName.contains("matrix", ignoreCase = true)) {
            return com.aura.phone.core.designsystem.theme.ManropeDisplayFamily
        }
        return fontFamilies.computeIfAbsent(fontName.lowercase()) {
            val found = getFontOption(fontName)
            val systemFamily = found?.systemFamily ?: when {
                fontName.contains("serif", ignoreCase = true) -> "serif"
                fontName.contains("mono", ignoreCase = true) || fontName.contains("code", ignoreCase = true) -> "monospace"
                fontName.contains("script", ignoreCase = true) || fontName.contains("dance", ignoreCase = true) -> "cursive"
                fontName.contains("casual", ignoreCase = true) -> "casual"
                fontName.contains("condensed", ignoreCase = true) -> "sans-serif-condensed"
                else -> "sans-serif"
            }
            if (found == null) {
                when (systemFamily) {
                    "serif" -> FontFamily.Serif
                    "monospace" -> FontFamily.Monospace
                    "cursive", "casual" -> FontFamily.Cursive
                    else -> FontFamily.SansSerif
                }
            } else {
                val weight = FontWeight(found.defaultWeight)
                FontFamily(
                    GoogleComposeFont(GoogleFont(found.name), fontProvider, weight = weight),
                    androidx.compose.ui.text.font.Font(
                        androidx.compose.ui.text.font.DeviceFontFamilyName(systemFamily), weight = weight
                    )
                )
            }
        }
    }
}
