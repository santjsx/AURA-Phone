package com.aura.phone.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.core.designsystem.theme.ViceColors
import com.aura.phone.core.designsystem.theme.ViceGradients
import com.aura.phone.core.poster.ContrastGuard
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterBackground
import com.aura.phone.core.poster.model.PosterPresets

/**
 * Single Shared Poster Renderer:
 * Renders identical background framing, typography, contrast protection, and name placement
 * in both Contact Poster Studio (editing/live call preview) and live Incoming/Outgoing/Active calls.
 */
@Composable
fun PosterSurface(
    poster: ContactPoster?,
    name: String,
    modifier: Modifier = Modifier,
    artworkModifier: Modifier = Modifier,
    onPhotoSize: ((IntSize) -> Unit)? = null,
    onPhotoDecodeFailed: (() -> Unit)? = null,
    simpleMode: Boolean = false,
    applySystemBarsPadding: Boolean = true,
    onSelectName: (() -> Unit)? = null,
    onMoveName: ((Float, Float) -> Unit)? = null,
    onMoveFinished: () -> Unit = {},
    topBar: @Composable (ColumnScope.() -> Unit)? = null,
    status: @Composable (Color) -> Unit,
    subheadline: (@Composable (Color) -> Unit)? = null,
    controls: @Composable ColumnScope.() -> Unit
) {
    val design = poster ?: PosterPresets.VICE_CITY.poster
    val type = design.typography
    val ink = type.textColor
    val shade = if (ink.luminance() > 0.18f) ViceColors.MidnightInk else ViceColors.PrimaryText
    val caption = if (ink.luminance() > 0.18f) ViceColors.PrimaryText.copy(alpha = 0.86f) else ViceColors.DeepAubergine.copy(alpha = 0.90f)
    val substrate = when (val bg = design.background) {
        is PosterBackground.Monogram -> bg.backgroundColor
        is PosterBackground.Gradient -> {
            val pos = if (bg.horizontal) design.nameX else design.nameY
            if (pos < 0.45f) lerp(bg.topColor, bg.midColor, pos / 0.45f)
            else lerp(bg.midColor, bg.bottomColor, (pos - 0.45f) / 0.55f)
        }
        else -> null
    }
    val needsStrongHalo = substrate == null ||
        ContrastGuard.calculateContrastRatio(ink, substrate) < 4.5f ||
        ContrastGuard.calculateContrastRatio(caption, substrate) < 4.5f
    val contrast = if (needsStrongHalo) design.contrastStrength else design.contrastStrength * 0.14f

    val topAndBottomProtection = remember {
        Brush.verticalGradient(
            0.0f to ViceColors.MidnightInk.copy(alpha = 0.48f),
            0.22f to Color.Transparent,
            0.46f to Color.Transparent,
            0.76f to ViceColors.MidnightInk.copy(alpha = 0.62f),
            1.0f to ViceColors.AmoledBlack.copy(alpha = 0.90f)
        )
    }
    val decoLine = remember { ViceGradients.artDecoHairline(alpha = 0.36f) }
    val move by rememberUpdatedState(onMoveName)
    val done by rememberUpdatedState(onMoveFinished)
    val select by rememberUpdatedState(onSelectName)
    var moving by remember { mutableStateOf(false) }

    AtmosphericCanvas(
        modifier = modifier.fillMaxSize(),
        cornerRadius = 0.dp,
        background = design.background,
        posterRevision = design.revision,
        onPhotoSize = onPhotoSize,
        onPhotoDecodeFailed = onPhotoDecodeFailed
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(topAndBottomProtection)
                .then(artworkModifier)
        )
        Column(
            Modifier
                .fillMaxSize()
                .then(if (applySystemBarsPadding) Modifier.systemBarsPadding() else Modifier.padding(vertical = 12.dp))
        ) {
            if (topBar != null) {
                topBar()
            } else {
                Spacer(Modifier.height(44.dp))
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 4.dp)
                    .height(1.dp)
                    .background(decoLine)
            )
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 24.dp, vertical = 10.dp)
            ) {
                val area = constraints
                var labelSize by remember { mutableStateOf(IntSize.Zero) }
                val alignment = BiasAbsoluteAlignment(
                    design.nameX.coerceIn(0f, 1f) * 2f - 1f,
                    design.nameY.coerceIn(0f, 1f) * 2f - 1f
                )
                if (moving) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .width(1.dp)
                            .align(Alignment.Center)
                            .background(ViceColors.SunsetPeach.copy(alpha = 0.42f))
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .align(Alignment.Center)
                            .background(ViceColors.SunsetPeach.copy(alpha = 0.42f))
                    )
                }
                val editor = if (onSelectName == null && onMoveName == null) Modifier else Modifier
                    .semantics {
                        if (onSelectName != null) {
                            onClick(label = "Edit caller name style") { select?.invoke(); true }
                        }
                    }
                    .then(
                        if (onSelectName != null) {
                            Modifier.pointerInput(Unit) { detectTapGestures { select?.invoke() } }
                        } else Modifier
                    )
                    .then(
                        if (onMoveName != null) {
                            Modifier.pointerInput(area.maxWidth, area.maxHeight) {
                                detectDragGestures(
                                    onDragStart = { moving = true },
                                    onDragCancel = { moving = false; done() },
                                    onDragEnd = { moving = false; done() }
                                ) { change, delta ->
                                    change.consume()
                                    move?.invoke(
                                        delta.x / (area.maxWidth - labelSize.width).coerceAtLeast(1),
                                        delta.y / (area.maxHeight - labelSize.height).coerceAtLeast(1)
                                    )
                                }
                            }
                        } else Modifier
                    )
                val textAlign = when {
                    design.nameX < 0.34f -> TextAlign.Left
                    design.nameX > 0.66f -> TextAlign.Right
                    else -> TextAlign.Center
                }
                Column(
                    modifier = Modifier
                        .align(alignment)
                        .onSizeChanged { labelSize = it }
                        .drawBehind {
                            if (contrast > 0.02f) {
                                val radius = maxOf(size.width * 0.88f, size.height * 1.55f, 1f)
                                drawCircle(
                                    Brush.radialGradient(
                                        0f to shade.copy(alpha = contrast),
                                        0.55f to shade.copy(alpha = contrast * 0.78f),
                                        1f to Color.Transparent,
                                        center = center,
                                        radius = radius
                                    ),
                                    radius = radius
                                )
                            }
                        }
                        .then(editor),
                    horizontalAlignment = when (textAlign) {
                        TextAlign.Left -> AbsoluteAlignment.Left
                        TextAlign.Right -> AbsoluteAlignment.Right
                        else -> Alignment.CenterHorizontally
                    }
                ) {
                    val fontSize = (if (simpleMode) maxOf(40f, type.fontSizeSp) else type.fontSizeSp).coerceIn(20f, 72f)
                    Text(
                        text = name,
                        style = TextStyle(
                            color = ink,
                            fontFamily = type.fontFamily,
                            fontWeight = type.fontWeight,
                            fontSize = fontSize.sp,
                            lineHeight = (fontSize * 1.06f).sp,
                            letterSpacing = type.letterSpacingSp.sp,
                            shadow = if (type.shadowRadius > 0.5f) {
                                Shadow(
                                    color = type.shadowColor.copy(alpha = 0.65f),
                                    offset = Offset(0f, 2f),
                                    blurRadius = type.shadowRadius
                                )
                            } else null
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = textAlign,
                        modifier = Modifier.graphicsLayer { rotationZ = type.rotationDegrees }
                    )
                    Spacer(Modifier.height(6.dp))
                    status(caption)
                    if (subheadline != null) {
                        Spacer(Modifier.height(4.dp))
                        subheadline(caption)
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = controls
            )
        }
    }
}
