package com.aura.phone.core.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.aura.phone.core.designsystem.theme.ViceColors
import com.aura.phone.core.poster.PhotoFrame
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterBackground
import java.io.File
import kotlin.math.abs

fun prewarmPosterImage(context: android.content.Context, poster: ContactPoster?) {
    val bg = poster?.background as? PosterBackground.Photo ?: return
    val photoFile = File(bg.localFilePath)
    if (!photoFile.exists() || !photoFile.isFile || photoFile.length() <= 0L) return
    val cacheKey = "${photoFile.absolutePath}@${poster.revision}"
    val request = ImageRequest.Builder(context.applicationContext ?: context)
        .data(photoFile)
        .memoryCacheKey(cacheKey)
        .diskCacheKey(cacheKey)
        .apply {
            if (bg.focalX != null && bg.focalY != null) {
                size(coil.size.Size.ORIGINAL)
            }
        }
        .build()
    runCatching { coil.Coil.imageLoader(context.applicationContext ?: context).enqueue(request) }
}

/**
 * Maps filter preset names and non-destructive image adjustments into a single hardware-friendly ColorFilter.
 */
fun getPosterColorFilter(
    filterPreset: String,
    brightness: Float = 0f,
    contrast: Float = 1f,
    saturation: Float = 1f
): ColorFilter? {
    val presetUpper = filterPreset.uppercase()
    val hasPreset = presetUpper != "ORIGINAL" && presetUpper.isNotBlank()
    val hasAdjustments = abs(brightness) > 0.005f ||
        abs(contrast - 1f) > 0.005f ||
        abs(saturation - 1f) > 0.005f

    if (!hasPreset && !hasAdjustments) return null

    val combined = ColorMatrix()

    if (hasPreset) {
        val presetMatrix = when (presetUpper) {
            "NOIR" -> ColorMatrix().apply { setToSaturation(0.0f) }
            "CHROME" -> ColorMatrix().apply { setToSaturation(1.45f) }
            "WARM" -> ColorMatrix(
                floatArrayOf(
                    1.16f, 0f, 0f, 0f, 16f,
                    0f, 1.0f, 0f, 0f, 8f,
                    0f, 0f, 0.84f, 0f, -8f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            "COOL" -> ColorMatrix(
                floatArrayOf(
                    0.84f, 0f, 0f, 0f, -8f,
                    0f, 1.0f, 0f, 0f, 8f,
                    0f, 0f, 1.24f, 0f, 20f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            "VINTAGE" -> ColorMatrix(
                floatArrayOf(
                    0.92f, 0f, 0f, 0f, 24f,
                    0f, 0.84f, 0f, 0f, 12f,
                    0f, 0f, 0.68f, 0f, -4f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            else -> null
        }
        if (presetMatrix != null) {
            combined.timesAssign(presetMatrix)
        }
    }

    if (abs(saturation - 1f) > 0.005f) {
        val satMatrix = ColorMatrix().apply { setToSaturation(saturation.coerceIn(0f, 1.6f)) }
        combined.timesAssign(satMatrix)
    }

    if (abs(contrast - 1f) > 0.005f || abs(brightness) > 0.005f) {
        val c = contrast.coerceIn(0.7f, 1.45f)
        val b = brightness.coerceIn(-0.35f, 0.35f) * 255f
        val t = (1f - c) * 127.5f + b
        val bcMatrix = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
        combined.timesAssign(bcMatrix)
    }

    return ColorFilter.colorMatrix(combined)
}

/**
 * Shared Poster Background Canvas:
 * Renders custom gradient, monogram, or non-destructively cropped/adjusted photograph
 * consistently across Poster Studio, Live Call Preview, and real Incoming/Outgoing call screens.
 */
@Composable
fun AtmosphericCanvas(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 32.dp,
    background: PosterBackground? = null,
    posterRevision: Long = 1L,
    onPhotoSize: ((IntSize) -> Unit)? = null,
    onPhotoDecodeFailed: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = if (cornerRadius > 0.dp) RoundedCornerShape(cornerRadius) else RoundedCornerShape(0.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(ViceColors.MidnightInk)
    ) {
        when (background) {
            is PosterBackground.Gradient -> {
                val stops = arrayOf(
                    0f to background.topColor,
                    0.46f to background.midColor,
                    1f to background.bottomColor
                )
                val brush = if (background.horizontal) {
                    Brush.horizontalGradient(*stops)
                } else {
                    Brush.verticalGradient(*stops)
                }
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .background(brush)
                ) {
                    val glowCenter = Offset(size.width * 0.25f, size.height * 0.24f)
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(background.topColor.copy(alpha = 0.38f), Color.Transparent),
                            center = glowCenter,
                            radius = size.minDimension * 0.88f
                        )
                    )
                }
            }
            is PosterBackground.Photo -> {
                val photoFile = remember(background.localFilePath) { File(background.localFilePath) }
                val fileExists = remember(background.localFilePath, posterRevision) {
                    photoFile.exists() && photoFile.isFile && photoFile.length() > 0L
                }
                if (!fileExists) {
                    ViceFallbackPosterGradient()
                    LaunchedEffect(background.localFilePath, posterRevision) {
                        onPhotoDecodeFailed?.invoke()
                    }
                } else if (background.focalX != null && background.focalY != null) {
                    CroppedPosterPhoto(
                        photo = background,
                        file = photoFile,
                        posterRevision = posterRevision,
                        onPhotoSize = onPhotoSize,
                        onPhotoDecodeFailed = onPhotoDecodeFailed
                    )
                } else {
                    val context = LocalContext.current
                    val cacheKey = "${photoFile.absolutePath}@$posterRevision"
                    val request = remember(context, cacheKey) {
                        ImageRequest.Builder(context)
                            .data(photoFile)
                            .memoryCacheKey(cacheKey)
                            .diskCacheKey(cacheKey)
                            .build()
                    }
                    val filter = remember(
                        background.filterPreset,
                        background.brightness,
                        background.contrast,
                        background.saturation
                    ) {
                        getPosterColorFilter(
                            filterPreset = background.filterPreset,
                            brightness = background.brightness,
                            contrast = background.contrast,
                            saturation = background.saturation
                        )
                    }
                    val isNearPerpendicular = abs((background.rotation % 180f) - 90f) < 45f
                    val aspectCompensation = if (isNearPerpendicular) 1.78f else 1.0f

                    AsyncImage(
                        model = request,
                        onSuccess = { result ->
                            val d = result.result.drawable
                            onPhotoSize?.invoke(IntSize(d.intrinsicWidth, d.intrinsicHeight))
                        },
                        onError = {
                            onPhotoDecodeFailed?.invoke()
                        },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        colorFilter = filter,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = background.scale * aspectCompensation
                                scaleY = background.scale * aspectCompensation
                                translationX = background.panX
                                translationY = background.panY
                                rotationZ = background.rotation
                            }
                    )

                    val scrimAlpha = background.scrimAlpha.coerceIn(0f, 0.85f)
                    if (scrimAlpha > 0.01f) {
                        val scrimBrush = Brush.verticalGradient(
                            0.0f to ViceColors.MidnightInk.copy(alpha = (scrimAlpha * 0.85f).coerceAtLeast(0.12f)),
                            0.42f to ViceColors.MidnightInk.copy(alpha = (scrimAlpha * 0.25f)),
                            0.74f to ViceColors.DeepAubergine.copy(alpha = (scrimAlpha * 0.72f).coerceAtLeast(0.12f)),
                            1.0f to ViceColors.AmoledBlack.copy(alpha = scrimAlpha.coerceAtLeast(0.24f))
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(scrimBrush)
                        )
                    }
                }
            }
            is PosterBackground.Monogram -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(background.backgroundColor)
                )
            }
            null -> ViceFallbackPosterGradient()
        }

        content()
    }
}

@Composable
private fun ViceFallbackPosterGradient() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to ViceColors.DeepAubergine,
                    0.48f to ViceColors.MidnightInk,
                    1.0f to ViceColors.AmoledBlack
                )
            )
    )
}

@Composable
private fun CroppedPosterPhoto(
    photo: PosterBackground.Photo,
    file: File,
    posterRevision: Long,
    onPhotoSize: ((IntSize) -> Unit)?,
    onPhotoDecodeFailed: (() -> Unit)?
) {
    val context = LocalContext.current
    val cacheKey = "${file.absolutePath}@$posterRevision"
    val request = remember(context, cacheKey) {
        ImageRequest.Builder(context)
            .data(file)
            .memoryCacheKey(cacheKey)
            .diskCacheKey(cacheKey)
            .size(coil.size.Size.ORIGINAL)
            .build()
    }
    val painter = rememberAsyncImagePainter(request)
    val painterState = painter.state
    LaunchedEffect(painterState, file.absolutePath, posterRevision) {
        if (painterState is AsyncImagePainter.State.Error) {
            onPhotoDecodeFailed?.invoke()
        }
    }
    val imageSize = painter.intrinsicSize
    LaunchedEffect(imageSize, file.absolutePath, posterRevision) {
        if (imageSize != Size.Unspecified && imageSize.width > 0 && imageSize.height > 0) {
            onPhotoSize?.invoke(IntSize(imageSize.width.toInt(), imageSize.height.toInt()))
        }
    }
    val filter = remember(photo.filterPreset, photo.brightness, photo.contrast, photo.saturation) {
        getPosterColorFilter(
            filterPreset = photo.filterPreset,
            brightness = photo.brightness,
            contrast = photo.contrast,
            saturation = photo.saturation
        )
    }
    Canvas(Modifier.fillMaxSize()) {
        val image = painter.intrinsicSize
        if (image == Size.Unspecified || image.width <= 0 || image.height <= 0) return@Canvas
        val frame = PhotoFrame.fit(size.width, size.height, image.width, image.height, photo.scale, photo.rotation)
        val x = frame.centerX(photo.focalX ?: 0.5f)
        val y = frame.centerY(photo.focalY ?: 0.5f)
        rotate(photo.rotation, center) {
            translate(center.x - x, center.y - y) {
                with(painter) {
                    draw(Size(frame.width, frame.height), colorFilter = filter)
                }
            }
        }
        val scrim = photo.scrimAlpha.coerceIn(0f, 0.85f)
        if (scrim > 0.01f) {
            drawRect(ViceColors.MidnightInk.copy(alpha = scrim))
        }
    }
}
