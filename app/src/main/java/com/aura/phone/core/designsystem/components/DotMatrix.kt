package com.aura.phone.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.aura.phone.R
import com.aura.phone.core.designsystem.theme.AuraPlatformTextStyle
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.ManropeDisplayFamily
import kotlin.math.roundToInt

/**
 * Circular contact avatar displaying:
 * 1. Real contact photo when [photoUri] is provided and [showPhoto] is true.
 * 2. Clean centered solid monogram initial using [ManropeDisplayFamily] with platform script fallback.
 * 3. Line Signature person icon for unknown/unnamed numbers.
 */
@Composable
fun ContactAvatar(
    displayName: String,
    modifier: Modifier = Modifier,
    photoUri: String? = null,
    size: Dp = 42.dp,
    showPhoto: Boolean = true,
    @Suppress("UNUSED_PARAMETER") useDotMatrix: Boolean = false,
    isUnknownNumber: Boolean = false,
    isMissed: Boolean = false,
    containerColor: Color = LocalAuraPalette.current.avatarBackground,
    borderColor: Color = Color.Transparent,
    contentColor: Color = LocalAuraPalette.current.primaryText
) {
    val palette = LocalAuraPalette.current
    val resolvedBg = if (isMissed) palette.missedCallRed.copy(alpha = 0.14f) else containerColor
    val resolvedInk = if (isMissed) palette.missedCallRed else contentColor

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(resolvedBg)
            .then(
                if (borderColor != Color.Transparent) {
                    Modifier.border(0.75.dp, borderColor, CircleShape)
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        val trimmed = displayName.trim()
        val firstChar = trimmed.firstOrNull()
        val treatAsUnknown = isUnknownNumber ||
            trimmed.isBlank() ||
            trimmed.equals("Unknown Caller", ignoreCase = true) ||
            trimmed.equals("Private Number", ignoreCase = true) ||
            trimmed.equals("Payphone", ignoreCase = true) ||
            (firstChar != null && !firstChar.isLetter() && trimmed.all { it.isDigit() || it in "+-() ." })

        val resolvedGlyphInk = remember(trimmed, isMissed, resolvedInk) {
            if (isMissed) {
                resolvedInk
            } else {
                val tones = listOf(
                    palette.primaryText,
                    palette.accentPeach,
                    palette.accentOrchid,
                    palette.accentCoral
                )
                val hash = (trimmed.hashCode() and 0x7FFFFFFF) % tones.size
                tones[hash]
            }
        }

        if (treatAsUnknown || firstChar == null) {
            LineIcon(
                iconRes = R.drawable.ic_line_person,
                contentDescription = null,
                tint = resolvedInk.copy(alpha = 0.85f),
                modifier = Modifier.size(size * 0.44f)
            )
        } else {
            val initial = remember(firstChar) { firstChar.uppercaseChar().toString() }
            Text(
                text = initial,
                color = resolvedGlyphInk,
                style = TextStyle(
                    fontFamily = ManropeDisplayFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = (size.value * 0.42f).sp,
                    platformStyle = AuraPlatformTextStyle
                ),
                maxLines = 1
            )
        }

        if (showPhoto && !photoUri.isNullOrBlank()) {
            val context = LocalContext.current
            val sizePx = with(LocalDensity.current) { size.toPx().roundToInt().coerceAtLeast(48) }
            val imageRequest = remember(photoUri, sizePx) {
                ImageRequest.Builder(context)
                    .data(photoUri)
                    .size(sizePx)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * 10-dot keypad grid icon (3x3 + bottom center dot) matching the reference dialpad toggle.
 */
@Composable
fun DotGridKeypadIcon(
    modifier: Modifier = Modifier,
    color: Color = LocalAuraPalette.current.primaryText,
    size: Dp = 22.dp
) {
    LineIcon(
        iconRes = R.drawable.ic_line_keypad,
        contentDescription = null,
        tint = color,
        modifier = modifier.size(size)
    )
}
