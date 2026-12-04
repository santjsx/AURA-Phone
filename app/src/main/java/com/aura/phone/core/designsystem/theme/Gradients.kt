package com.aura.phone.core.designsystem.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Restrained Vice City After Dark gradients and subtle atmospheric washes.
 *
 * One refined sunset blend (muted indigo -> lavender -> dusty rose -> sunset peach)
 * reserved strictly for subtle atmospheric backgrounds and signature highlights.
 */
object ViceGradients {

    /** Quiet nocturnal plum ground gradient (`#261A29 -> #201723 -> #18101C`). */
    val pageCanvasBrush: Brush = Brush.verticalGradient(
        0.0f to ViceColors.TopPlumWash,
        0.48f to ViceColors.PrimaryCanvas,
        1.0f to ViceColors.MidnightPlum
    )

    /** One signature Vice City sunset gradient: muted indigo, lavender, dusty rose, peach. */
    val signatureSunsetBrush: Brush = Brush.linearGradient(
        0.0f to ViceColors.DeepTwilightIndigo,
        0.30f to ViceColors.SunsetViolet,
        0.65f to ViceColors.Orchid,
        1.0f to ViceColors.SunsetPeach
    )

    /** Nocturnal plum-to-twilight canvas for caller presentation. */
    val twilightCallBackground: Brush = Brush.verticalGradient(
        0.0f to ViceColors.TopPlumWash,
        0.40f to ViceColors.PrimaryCanvas,
        0.82f to ViceColors.MidnightPlum,
        1.0f to Color(0xFF1D1528)
    )

    fun signatureAccentHorizontal(alpha: Float = 1f): Brush = Brush.horizontalGradient(
        0.0f to ViceColors.TwilightViolet.copy(alpha = alpha),
        0.50f to ViceColors.FlamingoPink.copy(alpha = alpha),
        1.0f to ViceColors.SunsetPeach.copy(alpha = alpha)
    )

    /** Neutral low-opacity divider brush rather than colored decorative outlines. */
    fun cardRimVertical(alpha: Float = 0.08f): Brush = Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = alpha),
        1.0f to Color.White.copy(alpha = alpha * 0.5f)
    )

    fun twilightBorderRim(accentAlpha: Float = 0.24f): Brush = Brush.linearGradient(
        0.0f to ViceColors.TwilightViolet.copy(alpha = accentAlpha),
        0.5f to ViceColors.FlamingoPink.copy(alpha = accentAlpha),
        1.0f to ViceColors.SunsetPeach.copy(alpha = accentAlpha)
    )

    fun artDecoHairline(alpha: Float = 0.14f): Brush = Brush.horizontalGradient(
        0.0f to Color.Transparent,
        0.25f to Color.White.copy(alpha = alpha * 0.6f),
        0.50f to ViceColors.SunsetPeach.copy(alpha = alpha),
        0.75f to Color.White.copy(alpha = alpha * 0.6f),
        1.0f to Color.Transparent
    )
}

/**
 * Quiet plum atmospheric canvas for utility screens.
 * Kept understated so typography and call semantics stay primary.
 */
fun Modifier.vicePageBackground(): Modifier = drawWithCache {
    val baseGradient = Brush.verticalGradient(
        0.0f to ViceColors.TopPlumWash,
        0.50f to ViceColors.PrimaryCanvas,
        1.0f to ViceColors.MidnightPlum
    )
    onDrawBehind {
        drawRect(baseGradient)
    }
}

/**
 * Whisper-subtle twilight dusk horizon glow for bottom sheets/call stages.
 */
fun Modifier.viceBottomAtmosphere(
    violetAlpha: Float = 0.07f,
    orchidAlpha: Float = 0.04f,
    @Suppress("UNUSED_PARAMETER") aquaAlpha: Float = 0f,
    @Suppress("UNUSED_PARAMETER") includeArtDecoHorizon: Boolean = false
): Modifier = drawWithCache {
    val bottomGlow = Brush.radialGradient(
        colors = listOf(
            ViceColors.SunsetViolet.copy(alpha = violetAlpha),
            ViceColors.Orchid.copy(alpha = orchidAlpha),
            Color.Transparent
        ),
        center = Offset(size.width * 0.5f, size.height * 1.0f),
        radius = size.width.coerceAtLeast(size.height * 0.45f) * 0.85f
    )
    onDrawBehind {
        drawRect(bottomGlow)
    }
}
