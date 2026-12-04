package com.aura.phone.ui.call

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.aura.phone.core.designsystem.theme.ViceColors
import com.aura.phone.core.poster.ContrastGuard
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Local adaptive call-control color tokens derived from the active [ContactPoster].
 * Scoped strictly to full-screen call control surfaces; preserves semantic green/red call actions
 * and falls back safely to [Default] when no poster is resolved.
 */
@Immutable
data class CallControlPalette(
    val panelBg: Color,
    val panelBorder: Color,
    val chipBg: Color,
    val chipSelectedBg: Color,
    val chipDisabledBg: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkDisabled: Color,
    val pillDefaultBg: Color,
    val pillDefaultFg: Color,
    val pillSelectedBg: Color,
    val pillSelectedFg: Color,
    val handleBg: Color,
    val handleIconTint: Color,
    val handleBorderTint: Color,
    val ringAccent: Color,
    val accentPrimary: Color,
    val speakerAccent: Color,
    val bluetoothAccent: Color,
    val muteAccent: Color,
    val holdAccent: Color,
    val incomingBackdropInk: Color,
    val isLightPanel: Boolean
) {
    fun selectedTileBg(accentTint: Color): Color = if (this == Default) {
        accentTint.copy(alpha = 0.18f)
    } else if (isLightPanel) {
        lerp(chipSelectedBg, accentTint, 0.16f)
    } else {
        lerp(panelBg, accentTint, 0.22f)
    }

    companion object {
        val Default = CallControlPalette(
            panelBg = ViceColors.DeepAubergine,
            panelBorder = ViceColors.SubtleOutline,
            chipBg = ViceColors.PrimarySurface,
            chipSelectedBg = ViceColors.SecondarySurface,
            chipDisabledBg = ViceColors.MidnightInk,
            inkPrimary = ViceColors.PrimaryText,
            inkSecondary = ViceColors.SecondaryText,
            inkDisabled = ViceColors.DisabledText,
            pillDefaultBg = ViceColors.PrimarySurface,
            pillDefaultFg = ViceColors.PrimaryText,
            pillSelectedBg = ViceColors.PrimaryText,
            pillSelectedFg = ViceColors.MidnightInk,
            handleBg = ViceColors.PrimaryText,
            handleIconTint = ViceColors.MidnightInk,
            handleBorderTint = ViceColors.PrimaryText,
            ringAccent = ViceColors.Orchid,
            accentPrimary = ViceColors.CharacterPink,
            speakerAccent = ViceColors.SpeakerLavender,
            bluetoothAccent = ViceColors.BluetoothCyan,
            muteAccent = ViceColors.MuteRose,
            holdAccent = ViceColors.WarningAmber,
            incomingBackdropInk = ViceColors.SecondaryText,
            isLightPanel = false
        )

        fun fromPosterSync(poster: ContactPoster?): CallControlPalette {
            if (poster == null) return Default
            return when (val bg = poster.background) {
                is PosterBackground.Monogram -> fromMonogram(bg)
                is PosterBackground.Gradient -> fromGradient(bg)
                is PosterBackground.Photo -> CallControlPaletteCache.get(bg.cacheKey(poster.revision)) ?: Default
            }
        }

        suspend fun resolve(poster: ContactPoster?, hasActivePoster: Boolean): CallControlPalette {
            if (!hasActivePoster || poster == null) return Default
            return when (val bg = poster.background) {
                is PosterBackground.Monogram -> fromMonogram(bg)
                is PosterBackground.Gradient -> fromGradient(bg)
                is PosterBackground.Photo -> {
                    val key = bg.cacheKey(poster.revision)
                    CallControlPaletteCache.get(key)?.let { return it }
                    val extracted = extractPhotoControlPalette(bg)
                    CallControlPaletteCache.put(key, extracted)
                    extracted
                }
            }
        }

        fun fromMonogram(bg: PosterBackground.Monogram): CallControlPalette =
            fromSeedColor(bg.backgroundColor)

        fun fromGradient(bg: PosterBackground.Gradient): CallControlPalette {
            val seed = if (bg.horizontal) {
                val endsMid = lerp(bg.topColor, bg.bottomColor, 0.5f)
                lerp(bg.midColor, endsMid, 0.35f)
            } else {
                val bottomLum = ContrastGuard.calculateLuminance(bg.bottomColor)
                if (bottomLum < 0.06f) {
                    // Preserve hue identity from mid/top stops when bottom fades near pure black.
                    val lower = lerp(bg.midColor, bg.bottomColor, 0.30f)
                    lerp(lower, bg.topColor, 0.14f)
                } else {
                    lerp(bg.midColor, bg.bottomColor, 0.58f)
                }
            }
            return fromSeedColor(seed)
        }

        fun fromSeedColor(
            seed: Color,
            isMonochromeHint: Boolean = false
        ): CallControlPalette {
            val hsl = rgbToHsl(seed)
            val hue = hsl[0]
            val rawSat = hsl[1]
            val rawLight = hsl[2]
            val seedLum = ContrastGuard.calculateLuminance(seed)
            val isMonochrome = isMonochromeHint || rawSat < 0.09f
            val isLight = seedLum >= 0.42f

            return if (isLight) {
                deriveLightPalette(hue = hue, rawSat = if (isMonochrome) 0f else rawSat)
            } else {
                deriveDarkPalette(
                    hue = hue,
                    rawSat = if (isMonochrome) 0f else rawSat,
                    rawLight = rawLight
                )
            }
        }

        private fun deriveDarkPalette(
            hue: Float,
            rawSat: Float,
            rawLight: Float
        ): CallControlPalette {
            val isMono = rawSat <= 0.01f
            val panelSat = if (isMono) 0.03f else (rawSat * 0.55f).coerceIn(0.18f, 0.46f)
            val panelLight = (rawLight * 0.45f + 0.07f).coerceIn(0.10f, 0.17f)
            val panelBg = hslToColor(hue, panelSat, panelLight)

            val chipSat = if (isMono) 0.04f else (rawSat * 0.52f).coerceIn(0.18f, 0.44f)
            val chipLight = (panelLight + 0.065f).coerceAtMost(0.24f)
            val chipBg = hslToColor(hue, chipSat, chipLight)

            val chipSelectedBg = hslToColor(hue, chipSat, (panelLight + 0.115f).coerceAtMost(0.31f))
            val chipDisabledBg = hslToColor(hue, panelSat * 0.8f, (panelLight - 0.025f).coerceAtLeast(0.06f))

            val inkPrimary = ensureContrast(
                foreground = hslToColor(hue, if (isMono) 0.02f else (rawSat * 0.14f).coerceAtMost(0.16f), 0.96f),
                background = chipBg,
                minRatio = 4.5f,
                preferDarkInk = false
            )
            val inkSecondary = ensureContrast(
                foreground = hslToColor(hue, if (isMono) 0.04f else (rawSat * 0.18f).coerceAtMost(0.20f), 0.76f),
                background = chipBg,
                minRatio = 4.5f,
                preferDarkInk = false
            )
            val inkDisabled = ensureContrast(
                foreground = hslToColor(hue, if (isMono) 0.03f else (rawSat * 0.14f).coerceAtMost(0.16f), 0.52f),
                background = chipDisabledBg,
                minRatio = 3.0f,
                preferDarkInk = false
            )

            val accentSat = if (isMono) 0.08f else (rawSat * 0.74f).coerceIn(0.42f, 0.72f)
            val rawAccent = hslToColor(hue, accentSat, 0.76f)
            val selectedAccentBg = lerp(panelBg, rawAccent, 0.22f)
            val accentPrimary = ensureContrast(rawAccent, selectedAccentBg, minRatio = 4.8f, preferDarkInk = false)
            val speakerAccent = ensureContrast(
                hslToColor((hue + 10f) % 360f, accentSat, 0.78f),
                selectedAccentBg,
                minRatio = 4.8f,
                preferDarkInk = false
            )
            val bluetoothAccent = ensureContrast(
                ViceColors.BluetoothCyan,
                lerp(panelBg, ViceColors.BluetoothCyan, 0.22f),
                minRatio = 4.5f,
                preferDarkInk = false
            )
            val muteAccent = ensureContrast(
                ViceColors.MuteRose,
                lerp(panelBg, ViceColors.MuteRose, 0.22f),
                minRatio = 4.5f,
                preferDarkInk = false
            )
            val holdAccent = ensureContrast(
                ViceColors.WarningAmber,
                lerp(panelBg, ViceColors.WarningAmber, 0.22f),
                minRatio = 4.5f,
                preferDarkInk = false
            )
            val incomingBackdropInk = ensureContrast(
                inkSecondary,
                ViceColors.MidnightInk,
                minRatio = 4.5f,
                preferDarkInk = false
            )

            return CallControlPalette(
                panelBg = panelBg,
                panelBorder = Color.White.copy(alpha = 0.08f),
                chipBg = chipBg,
                chipSelectedBg = chipSelectedBg,
                chipDisabledBg = chipDisabledBg,
                inkPrimary = inkPrimary,
                inkSecondary = inkSecondary,
                inkDisabled = inkDisabled,
                pillDefaultBg = chipBg,
                pillDefaultFg = inkPrimary,
                pillSelectedBg = inkPrimary,
                pillSelectedFg = ensureContrast(panelBg, inkPrimary, minRatio = 4.5f, preferDarkInk = true),
                handleBg = inkPrimary,
                handleIconTint = ensureContrast(panelBg, inkPrimary, minRatio = 4.5f, preferDarkInk = true),
                handleBorderTint = inkPrimary,
                ringAccent = accentPrimary,
                accentPrimary = accentPrimary,
                speakerAccent = speakerAccent,
                bluetoothAccent = bluetoothAccent,
                muteAccent = muteAccent,
                holdAccent = holdAccent,
                incomingBackdropInk = incomingBackdropInk,
                isLightPanel = false
            )
        }

        private fun deriveLightPalette(
            hue: Float,
            rawSat: Float
        ): CallControlPalette {
            val isMono = rawSat <= 0.01f
            val panelSat = if (isMono) 0.03f else (rawSat * 0.34f).coerceIn(0.08f, 0.24f)
            val panelBg = hslToColor(hue, panelSat, 0.88f)
            val chipBg = hslToColor(hue, panelSat, 0.80f)
            val chipSelectedBg = hslToColor(hue, panelSat, 0.72f)
            val chipDisabledBg = hslToColor(hue, panelSat * 0.7f, 0.75f)

            val inkPrimary = ensureContrast(
                foreground = hslToColor(hue, if (isMono) 0.04f else (rawSat * 0.16f).coerceAtMost(0.18f), 0.11f),
                background = chipBg,
                minRatio = 4.5f,
                preferDarkInk = true
            )
            val inkSecondary = ensureContrast(
                foreground = hslToColor(hue, if (isMono) 0.04f else (rawSat * 0.18f).coerceAtMost(0.20f), 0.28f),
                background = chipBg,
                minRatio = 4.5f,
                preferDarkInk = true
            )
            val inkDisabled = ensureContrast(
                foreground = hslToColor(hue, if (isMono) 0.03f else (rawSat * 0.14f).coerceAtMost(0.16f), 0.42f),
                background = chipDisabledBg,
                minRatio = 3.0f,
                preferDarkInk = true
            )

            val accentSat = if (isMono) 0.08f else (rawSat * 0.72f).coerceIn(0.38f, 0.72f)
            val rawAccent = hslToColor(hue, accentSat, 0.30f)
            val selectedAccentBg = lerp(chipSelectedBg, rawAccent, 0.18f)
            val accentPrimary = ensureContrast(rawAccent, selectedAccentBg, minRatio = 4.8f, preferDarkInk = true)
            val speakerAccent = ensureContrast(
                hslToColor((hue + 10f) % 360f, accentSat, 0.30f),
                selectedAccentBg,
                minRatio = 4.8f,
                preferDarkInk = true
            )
            val btBase = Color(0xFF0F6B5C)
            val bluetoothAccent = ensureContrast(
                btBase,
                lerp(chipSelectedBg, btBase, 0.16f),
                minRatio = 4.5f,
                preferDarkInk = true
            )
            val muteBase = Color(0xFF9F294D)
            val muteAccent = ensureContrast(
                muteBase,
                lerp(chipSelectedBg, muteBase, 0.16f),
                minRatio = 4.5f,
                preferDarkInk = true
            )
            val holdBase = Color(0xFF8C5312)
            val holdAccent = ensureContrast(
                holdBase,
                lerp(chipSelectedBg, holdBase, 0.16f),
                minRatio = 4.5f,
                preferDarkInk = true
            )
            val incomingBackdropInk = ensureContrast(
                hslToColor(hue, if (isMono) 0.04f else (rawSat * 0.22f).coerceAtMost(0.24f), 0.82f),
                ViceColors.MidnightInk,
                minRatio = 4.5f,
                preferDarkInk = false
            )
            val handleBg = ensureContrast(
                hslToColor(hue, if (isMono) 0.03f else (rawSat * 0.16f).coerceAtMost(0.20f), 0.94f),
                ViceColors.MidnightInk,
                minRatio = 4.5f,
                preferDarkInk = false
            )
            val handleIcon = ensureContrast(inkPrimary, handleBg, minRatio = 4.5f, preferDarkInk = true)

            return CallControlPalette(
                panelBg = panelBg,
                panelBorder = Color.Black.copy(alpha = 0.09f),
                chipBg = chipBg,
                chipSelectedBg = chipSelectedBg,
                chipDisabledBg = chipDisabledBg,
                inkPrimary = inkPrimary,
                inkSecondary = inkSecondary,
                inkDisabled = inkDisabled,
                pillDefaultBg = chipBg,
                pillDefaultFg = inkPrimary,
                pillSelectedBg = inkPrimary,
                pillSelectedFg = ensureContrast(panelBg, inkPrimary, minRatio = 4.5f, preferDarkInk = false),
                handleBg = handleBg,
                handleIconTint = handleIcon,
                handleBorderTint = handleBg,
                ringAccent = hslToColor(hue, accentSat, 0.74f),
                accentPrimary = accentPrimary,
                speakerAccent = speakerAccent,
                bluetoothAccent = bluetoothAccent,
                muteAccent = muteAccent,
                holdAccent = holdAccent,
                incomingBackdropInk = incomingBackdropInk,
                isLightPanel = true
            )
        }
    }
}

@Composable
internal fun rememberAnimatedCallControlPalette(
    target: CallControlPalette,
    reducedMotion: Boolean
): CallControlPalette {
    val duration = if (reducedMotion) 1 else 150
    val spec = tween<Color>(durationMillis = duration)
    val panelBg by animateColorAsState(target.panelBg, spec, label = "CallPanelBg")
    val panelBorder by animateColorAsState(target.panelBorder, spec, label = "CallPanelBorder")
    val chipBg by animateColorAsState(target.chipBg, spec, label = "CallChipBg")
    val chipSelectedBg by animateColorAsState(target.chipSelectedBg, spec, label = "CallChipSelBg")
    val chipDisabledBg by animateColorAsState(target.chipDisabledBg, spec, label = "CallChipDisBg")
    val inkPrimary by animateColorAsState(target.inkPrimary, spec, label = "CallInkPri")
    val inkSecondary by animateColorAsState(target.inkSecondary, spec, label = "CallInkSec")
    val inkDisabled by animateColorAsState(target.inkDisabled, spec, label = "CallInkDis")
    val pillDefaultBg by animateColorAsState(target.pillDefaultBg, spec, label = "CallPillDefBg")
    val pillDefaultFg by animateColorAsState(target.pillDefaultFg, spec, label = "CallPillDefFg")
    val pillSelectedBg by animateColorAsState(target.pillSelectedBg, spec, label = "CallPillSelBg")
    val pillSelectedFg by animateColorAsState(target.pillSelectedFg, spec, label = "CallPillSelFg")
    val handleBg by animateColorAsState(target.handleBg, spec, label = "CallHandleBg")
    val handleIconTint by animateColorAsState(target.handleIconTint, spec, label = "CallHandleIcon")
    val handleBorderTint by animateColorAsState(target.handleBorderTint, spec, label = "CallHandleBorder")
    val ringAccent by animateColorAsState(target.ringAccent, spec, label = "CallRingAccent")
    val accentPrimary by animateColorAsState(target.accentPrimary, spec, label = "CallAccentPri")
    val speakerAccent by animateColorAsState(target.speakerAccent, spec, label = "CallSpeakerAcc")
    val bluetoothAccent by animateColorAsState(target.bluetoothAccent, spec, label = "CallBtAcc")
    val muteAccent by animateColorAsState(target.muteAccent, spec, label = "CallMuteAcc")
    val holdAccent by animateColorAsState(target.holdAccent, spec, label = "CallHoldAcc")
    val incomingBackdropInk by animateColorAsState(target.incomingBackdropInk, spec, label = "CallIncomingInk")

    return CallControlPalette(
        panelBg = panelBg,
        panelBorder = panelBorder,
        chipBg = chipBg,
        chipSelectedBg = chipSelectedBg,
        chipDisabledBg = chipDisabledBg,
        inkPrimary = inkPrimary,
        inkSecondary = inkSecondary,
        inkDisabled = inkDisabled,
        pillDefaultBg = pillDefaultBg,
        pillDefaultFg = pillDefaultFg,
        pillSelectedBg = pillSelectedBg,
        pillSelectedFg = pillSelectedFg,
        handleBg = handleBg,
        handleIconTint = handleIconTint,
        handleBorderTint = handleBorderTint,
        ringAccent = ringAccent,
        accentPrimary = accentPrimary,
        speakerAccent = speakerAccent,
        bluetoothAccent = bluetoothAccent,
        muteAccent = muteAccent,
        holdAccent = holdAccent,
        incomingBackdropInk = incomingBackdropInk,
        isLightPanel = target.isLightPanel
    )
}

private data class PhotoPaletteCacheKey(
    val path: String,
    val revision: Long,
    val scale: Float,
    val panX: Float,
    val panY: Float,
    val rotation: Float,
    val filterPreset: String,
    val scrimAlpha: Float,
    val focalX: Float?,
    val focalY: Float?,
    val brightness: Float,
    val contrast: Float,
    val saturation: Float
)

private fun PosterBackground.Photo.cacheKey(revision: Long) = PhotoPaletteCacheKey(
    path = localFilePath,
    revision = revision,
    scale = scale,
    panX = panX,
    panY = panY,
    rotation = rotation,
    filterPreset = filterPreset.uppercase(),
    scrimAlpha = scrimAlpha,
    focalX = focalX,
    focalY = focalY,
    brightness = brightness,
    contrast = contrast,
    saturation = saturation
)

private object CallControlPaletteCache {
    private const val MAX_ENTRIES = 24
    private val map = object : LinkedHashMap<PhotoPaletteCacheKey, CallControlPalette>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<PhotoPaletteCacheKey, CallControlPalette>?): Boolean {
            return size > MAX_ENTRIES
        }
    }

    @Synchronized
    fun get(key: PhotoPaletteCacheKey): CallControlPalette? = map[key]

    @Synchronized
    fun put(key: PhotoPaletteCacheKey, value: CallControlPalette) {
        map[key] = value
    }
}

private suspend fun extractPhotoControlPalette(photo: PosterBackground.Photo): CallControlPalette =
    withContext(Dispatchers.IO) {
        runCatching {
            val file = File(photo.localFilePath)
            if (!file.exists() || !file.isFile || file.length() <= 0L) return@runCatching CallControlPalette.Default

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return@runCatching CallControlPalette.Default

            val sampleOpts = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, 96)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap: Bitmap = BitmapFactory.decodeFile(file.absolutePath, sampleOpts)
                ?: return@runCatching CallControlPalette.Default

            try {
                sampleLowerRegionPalette(bitmap, photo)
            } finally {
                bitmap.recycle()
            }
        }.getOrElse {
            CallControlPalette.Default
        }
    }

internal fun sampleLowerRegionPalette(
    bitmap: Bitmap,
    photo: PosterBackground.Photo
): CallControlPalette {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return CallControlPalette.Default

    val focalCenterY = (photo.focalY ?: 0.5f).coerceIn(0f, 1f)
    val startY = ((h * (0.58f + (focalCenterY - 0.5f) * 0.25f)).roundToInt()).coerceIn(0, max(0, h - 1))
    val endY = h
    val rowStep = max(1, (endY - startY) / 24)
    val colStep = max(1, w / 24)

    var sumR = 0.0
    var sumG = 0.0
    var sumB = 0.0
    var count = 0

    for (y in startY until endY step rowStep) {
        for (x in 0 until w step colStep) {
            val px = bitmap.getPixel(x, y)
            val a = (px ushr 24) and 0xFF
            if (a < 24) continue
            sumR += ((px ushr 16) and 0xFF) / 255.0
            sumG += ((px ushr 8) and 0xFF) / 255.0
            sumB += (px and 0xFF) / 255.0
            count++
        }
    }

    if (count == 0) return CallControlPalette.Default

    val rawColor = Color(
        red = (sumR / count).toFloat().coerceIn(0f, 1f),
        green = (sumG / count).toFloat().coerceIn(0f, 1f),
        blue = (sumB / count).toFloat().coerceIn(0f, 1f),
        alpha = 1f
    )
    val adjusted = applyPhotoAdjustments(rawColor, photo)
    val isNoir = photo.filterPreset.equals("NOIR", ignoreCase = true)
    return CallControlPalette.fromSeedColor(adjusted, isMonochromeHint = isNoir)
}

private fun applyPhotoAdjustments(
    color: Color,
    photo: PosterBackground.Photo
): Color {
    var r = color.red
    var g = color.green
    var b = color.blue

    when (photo.filterPreset.uppercase()) {
        "NOIR" -> {
            val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
            r = lum; g = lum; b = lum
        }
        "CHROME" -> {
            val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
            r = (lum + (r - lum) * 1.45f).coerceIn(0f, 1f)
            g = (lum + (g - lum) * 1.45f).coerceIn(0f, 1f)
            b = (lum + (b - lum) * 1.45f).coerceIn(0f, 1f)
        }
        "WARM" -> {
            r = (r * 1.16f + 16f / 255f).coerceIn(0f, 1f)
            g = (g + 8f / 255f).coerceIn(0f, 1f)
            b = (b * 0.84f - 8f / 255f).coerceIn(0f, 1f)
        }
        "COOL" -> {
            r = (r * 0.84f - 8f / 255f).coerceIn(0f, 1f)
            g = (g + 8f / 255f).coerceIn(0f, 1f)
            b = (b * 1.24f + 20f / 255f).coerceIn(0f, 1f)
        }
        "VINTAGE" -> {
            r = (r * 0.92f + 24f / 255f).coerceIn(0f, 1f)
            g = (g * 0.84f + 12f / 255f).coerceIn(0f, 1f)
            b = (b * 0.68f - 4f / 255f).coerceIn(0f, 1f)
        }
    }

    val sat = photo.saturation.coerceIn(0f, 1.6f)
    if (abs(sat - 1f) > 0.005f) {
        val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
        r = (lum + (r - lum) * sat).coerceIn(0f, 1f)
        g = (lum + (g - lum) * sat).coerceIn(0f, 1f)
        b = (lum + (b - lum) * sat).coerceIn(0f, 1f)
    }

    val c = photo.contrast.coerceIn(0.7f, 1.45f)
    val br = photo.brightness.coerceIn(-0.35f, 0.35f)
    if (abs(c - 1f) > 0.005f || abs(br) > 0.005f) {
        val offset = (1f - c) * 0.5f + br
        r = (r * c + offset).coerceIn(0f, 1f)
        g = (g * c + offset).coerceIn(0f, 1f)
        b = (b * c + offset).coerceIn(0f, 1f)
    }

    val filtered = Color(r, g, b, 1f)
    val scrim = photo.scrimAlpha.coerceIn(0f, 0.85f)
    return if (scrim > 0.01f) lerp(filtered, ViceColors.MidnightInk, scrim * 0.65f) else filtered
}

private fun computeSampleSize(width: Int, height: Int, targetMaxDim: Int): Int {
    var sample = 1
    while (width / (sample * 2) >= targetMaxDim || height / (sample * 2) >= targetMaxDim) {
        sample *= 2
    }
    return sample
}

private fun ensureContrast(
    foreground: Color,
    background: Color,
    minRatio: Float,
    preferDarkInk: Boolean
): Color {
    if (ContrastGuard.calculateContrastRatio(foreground, background) >= minRatio) {
        return foreground
    }
    val target = if (preferDarkInk) Color(0xFF0E1015) else Color(0xFFF8F8FC)
    for (step in 1..16) {
        val candidate = lerp(foreground, target, step / 16f)
        if (ContrastGuard.calculateContrastRatio(candidate, background) >= minRatio) {
            return candidate
        }
    }
    return target
}

private fun rgbToHsl(color: Color): FloatArray {
    val r = color.red.coerceIn(0f, 1f)
    val g = color.green.coerceIn(0f, 1f)
    val b = color.blue.coerceIn(0f, 1f)
    val maxVal = max(r, max(g, b))
    val minVal = min(r, min(g, b))
    val d = maxVal - minVal
    val l = (maxVal + minVal) / 2f

    if (d < 1e-4f) {
        return floatArrayOf(0f, 0f, l)
    }

    val s = if (l > 0.5f) d / (2f - maxVal - minVal) else d / (maxVal + minVal)
    val hRaw = when (maxVal) {
        r -> (g - b) / d + (if (g < b) 6f else 0f)
        g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    }
    val h = ((hRaw / 6f) * 360f).let { if (it < 0f) it + 360f else it % 360f }
    return floatArrayOf(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
}

private fun hslToColor(h: Float, s: Float, l: Float, alpha: Float = 1f): Color {
    val hue = ((h % 360f) + 360f) % 360f
    val sat = s.coerceIn(0f, 1f)
    val light = l.coerceIn(0f, 1f)

    if (sat < 1e-4f) {
        return Color(light, light, light, alpha)
    }

    val q = if (light < 0.5f) light * (1f + sat) else light + sat - light * sat
    val p = 2f * light - q
    val hk = hue / 360f

    fun hueToRgb(tRaw: Float): Float {
        var t = tRaw
        if (t < 0f) t += 1f
        if (t > 1f) t -= 1f
        return when {
            t < 1f / 6f -> p + (q - p) * 6f * t
            t < 0.5f -> q
            t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
            else -> p
        }.coerceIn(0f, 1f)
    }

    return Color(
        red = hueToRgb(hk + 1f / 3f),
        green = hueToRgb(hk),
        blue = hueToRgb(hk - 1f / 3f),
        alpha = alpha
    )
}
