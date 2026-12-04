package com.aura.phone.ui.call

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aura.phone.R
import com.aura.phone.core.designsystem.components.ContactAvatar
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.SimOrCarrierIcon
import com.aura.phone.core.designsystem.theme.AuraPlatformTextStyle
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.LocalReducedMotion
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.ViceColors
import com.aura.phone.core.designsystem.theme.ViceGradients
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.model.SimAccount
import com.aura.phone.core.model.formatCallDuration
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterBackground
import com.aura.phone.core.poster.model.safeParseHexColor
import com.aura.phone.core.settings.CallScreenThemeId
import com.aura.phone.core.settings.CallerNameFontStyle
import com.aura.phone.core.settings.CustomCallThemeConfig
import com.aura.phone.core.telecom.PhoneNumberSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Suppress("UNUSED_PARAMETER")
fun isCallScreenThemeLight(
    themeId: CallScreenThemeId,
    customConfig: CustomCallThemeConfig = CustomCallThemeConfig()
): Boolean = false

/**
 * Resolves the formatted display name and formatted phone number for any CallSnapshot.
 */
data class ResolvedCallerIdentity(
    val displayName: String,
    val formattedNumberWithLabel: String,
    val isUnknownNumber: Boolean
)

fun resolveCallerIdentity(call: CallSnapshot): ResolvedCallerIdentity {
    val country = runCatching { Locale.getDefault().country.ifBlank { "US" } }.getOrDefault("US")
    val formattedNum = if (call.number.isNotBlank()) {
        PhoneNumberSanitizer.formatDisplayNumber(call.number, country)
    } else ""

    val rawName = if (call.isSavedContact) {
        call.displayName.ifBlank { formattedNum.ifBlank { "Unknown Caller" } }
    } else {
        call.networkCallerId?.takeIf { it.isNotBlank() }
            ?: call.displayName.ifBlank { formattedNum.ifBlank { "Unknown Caller" } }
    }
    val isUnknown = !call.isSavedContact && (
        call.number.isBlank() ||
            rawName == formattedNum ||
            rawName == call.number ||
            rawName.equals("Unknown Caller", ignoreCase = true) ||
            rawName.equals("Private Number", ignoreCase = true) ||
            rawName.equals("Payphone", ignoreCase = true)
        )

    val subline = buildList {
        val hasCallerId = !call.isSavedContact && !call.networkCallerId.isNullOrBlank() && call.networkCallerId != call.number
        if (hasCallerId) {
            add("Caller ID")
        }
        if (formattedNum.isNotBlank()) add(formattedNum)
        val label = call.numberLabel?.takeIf { it.isNotBlank() }
            ?: if (!hasCallerId && formattedNum.isNotBlank()) "Mobile" else null
        if (label != null) add(label)
    }.joinToString(" · ")

    return ResolvedCallerIdentity(
        displayName = rawName,
        formattedNumberWithLabel = subline,
        isUnknownNumber = isUnknown
    )
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun CallScreenBackground(
    themeId: CallScreenThemeId = CallScreenThemeId.VICE_CITY,
    customConfig: CustomCallThemeConfig = CustomCallThemeConfig(),
    photoUri: String? = null,
    poster: ContactPoster? = null,
    useContactPhoto: Boolean = true,
    callState: CallState = CallState.ACTIVE,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    val (targetUpperAccent, targetLowerAccent) = when (callState) {
        CallState.DIALING -> ViceColors.SunsetPeach to ViceColors.Orchid
        CallState.CONNECTING -> ViceColors.Orchid to ViceColors.SunsetPeach
        CallState.RINGING_INCOMING -> ViceColors.FlamingoPink to ViceColors.TwilightViolet
        CallState.DISCONNECTED, CallState.DISCONNECTING -> ViceColors.MutedText to ViceColors.DeepAubergine
        else -> ViceColors.TwilightViolet to ViceColors.CharacterPink
    }
    val upperAccent by animateColorAsState(
        targetValue = targetUpperAccent,
        animationSpec = tween(durationMillis = if (reducedMotion) 1 else 360),
        label = "CallBgUpperAccent"
    )
    val lowerAccent by animateColorAsState(
        targetValue = targetLowerAccent,
        animationSpec = tween(durationMillis = if (reducedMotion) 1 else 360),
        label = "CallBgLowerAccent"
    )

    val customPhotoPath = customConfig.customBackgroundImagePath
    var customPhotoExists by remember(customPhotoPath) { mutableStateOf(false) }
    LaunchedEffect(customPhotoPath) {
        customPhotoExists = if (customPhotoPath.isNullOrBlank()) {
            false
        } else {
            withContext(Dispatchers.IO) { File(customPhotoPath).exists() }
        }
    }

    val posterPhoto = (poster?.background as? PosterBackground.Photo)?.localFilePath
    var posterPhotoExists by remember(posterPhoto) { mutableStateOf(false) }
    LaunchedEffect(posterPhoto) {
        posterPhotoExists = if (posterPhoto.isNullOrBlank()) {
            false
        } else {
            withContext(Dispatchers.IO) { File(posterPhoto).exists() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ViceColors.MidnightPlum)
    ) {
        when {
            customPhotoExists && !customPhotoPath.isNullOrBlank() -> {
                AsyncImage(
                    model = File(customPhotoPath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                VicePosterContrastScrim()
            }
            useContactPhoto && posterPhotoExists && !posterPhoto.isNullOrBlank() -> {
                AsyncImage(
                    model = File(posterPhoto),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                VicePosterContrastScrim()
            }
            poster?.background is PosterBackground.Gradient -> {
                val bg = poster.background as PosterBackground.Gradient
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            if (bg.horizontal) {
                                Brush.horizontalGradient(listOf(bg.topColor, bg.midColor, bg.bottomColor))
                            } else {
                                Brush.verticalGradient(listOf(bg.topColor, bg.midColor, bg.bottomColor))
                            }
                        )
                )
                VicePosterContrastScrim(subtle = true)
            }
            poster?.background is PosterBackground.Monogram -> {
                val bg = poster.background as PosterBackground.Monogram
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(bg.backgroundColor)
                )
                VicePosterContrastScrim(subtle = true)
            }
            else -> {
                // Seamless Vice City twilight horizon: calm, static atmospheric depth without flashing/pulsing.
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(brush = ViceGradients.twilightCallBackground)

                    val upperGlowCenter = Offset(size.width * 0.5f, size.height * 0.26f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                upperAccent.copy(alpha = if (callState == CallState.DISCONNECTED) 0.08f else 0.14f),
                                ViceColors.TwilightViolet.copy(alpha = 0.07f),
                                Color.Transparent
                            ),
                            center = upperGlowCenter,
                            radius = size.minDimension * 0.90f
                        ),
                        center = upperGlowCenter,
                        radius = size.minDimension * 0.90f
                    )

                    val lowerHorizonCenter = Offset(size.width * 0.5f, size.height * 0.88f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                lowerAccent.copy(alpha = if (callState == CallState.DISCONNECTED) 0.04f else 0.09f),
                                Color.Transparent
                            ),
                            center = lowerHorizonCenter,
                            radius = size.minDimension * 0.85f
                        ),
                        center = lowerHorizonCenter,
                        radius = size.minDimension * 0.85f
                    )
                }
            }
        }
        content()
    }
}

@Composable
private fun VicePosterContrastScrim(subtle: Boolean = false) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val scrim = Brush.verticalGradient(
                    0.0f to ViceColors.MidnightInk.copy(alpha = if (subtle) 0.44f else 0.62f),
                    0.34f to ViceColors.MidnightInk.copy(alpha = if (subtle) 0.18f else 0.24f),
                    0.66f to ViceColors.DeepAubergine.copy(alpha = if (subtle) 0.36f else 0.48f),
                    1.0f to ViceColors.AmoledBlack.copy(alpha = if (subtle) 0.86f else 0.92f)
                )
                onDrawBehind { drawRect(scrim) }
            }
    )
}

@Composable
fun CallStatusIndicator(
    state: CallState,
    textColor: Color = ViceColors.PrimaryText,
    modifier: Modifier = Modifier,
    needsAccountSelection: Boolean = false,
    disconnectReason: String? = null
) {
    val palette = LocalAuraPalette.current
    val reducedMotion = LocalReducedMotion.current
    val (targetDotColor, label) = when {
        needsAccountSelection -> palette.accentPeach to "Select SIM"
        state == CallState.RINGING_INCOMING -> palette.accentCoral to "Incoming call"
        state == CallState.CONNECTING -> palette.accentOrchid to "Connecting…"
        state == CallState.DIALING -> palette.accentPeach to "Calling…"
        state == CallState.ACTIVE -> palette.callGreen to "On call"
        state == CallState.ON_HOLD -> palette.holdAmber to "On hold"
        state == CallState.DISCONNECTING -> palette.tertiaryText to "Disconnecting…"
        else -> palette.tertiaryText to (disconnectReason?.takeIf { it.isNotBlank() } ?: "Call ended")
    }
    val dotColor by animateColorAsState(
        targetValue = targetDotColor,
        animationSpec = tween(durationMillis = if (reducedMotion) 1 else 220),
        label = "CallStatusAccent"
    )
    val labelTint = when {
        needsAccountSelection || state == CallState.DIALING -> ViceColors.SunsetPeach
        state == CallState.DISCONNECTED || state == CallState.DISCONNECTING -> textColor.copy(alpha = 0.72f)
        else -> textColor
    }

    // Typographic borderless Horizon status (no outlined pill or pulsing badge).
    Row(
        modifier = modifier.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.5.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            fontFamily = NeutralSansFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.35.sp,
            color = labelTint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
internal fun CallStatusPill(
    state: CallState,
    isLight: Boolean,
    modifier: Modifier = Modifier,
    needsAccountSelection: Boolean = false,
    disconnectReason: String? = null
) {
    val palette = LocalAuraPalette.current
    CallStatusIndicator(
        state = state,
        textColor = palette.primaryText,
        modifier = modifier,
        needsAccountSelection = needsAccountSelection,
        disconnectReason = disconnectReason
    )
}

@Composable
internal fun CallStatusHeaderBar(
    call: CallSnapshot,
    frozenDurationSeconds: Long?,
    timerColor: Color = ViceColors.PrimaryText,
    showHorizonDivider: Boolean = true,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CallStatusPill(
                state = call.state,
                isLight = false,
                needsAccountSelection = call.needsAccountSelection,
                disconnectReason = call.disconnectReason
            )
            CallDurationText(
                call = call,
                frozenDurationSeconds = frozenDurationSeconds,
                textColor = timerColor
            )
        }
        if (showHorizonDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.6.dp)
                    .background(ViceGradients.artDecoHairline(alpha = 0.28f))
            )
        }
    }
}

@Composable
internal fun SimChipBadge(
    label: String,
    isLight: Boolean,
    mono: Boolean = false,
    simAccount: SimAccount? = null
) {
    val palette = LocalAuraPalette.current
    val chipInk = if (isLight) {
        Color(0xFF2B2230).copy(alpha = 0.88f)
    } else {
        palette.secondaryText.copy(alpha = 0.90f)
    }
    // Natural inline-style metadata caption without decorative pill borders.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (simAccount != null) {
            SimOrCarrierIcon(
                account = simAccount,
                height = 16.dp,
                fallbackTint = chipInk
            )
        } else {
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(ViceColors.SunsetPeach.copy(alpha = 0.78f))
            )
        }
        Text(
            text = label,
            fontFamily = if (mono) FontFamily.Monospace else NeutralSansFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.4.sp,
            color = chipInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

enum class CallSpamSeverity {
    NONE,
    TRUSTED,
    SUSPECTED_SPAM,
    HIGH_CONFIDENCE_SPAM
}

data class CallSpamDisplayInfo(
    val label: String,
    val detail: String? = null,
    val severity: CallSpamSeverity = CallSpamSeverity.NONE
)

@Suppress("UNUSED_PARAMETER")
@Composable
fun CallSpamNoticeSlot(
    spamInfo: CallSpamDisplayInfo?,
    isLight: Boolean = false,
    modifier: Modifier = Modifier,
    centered: Boolean = false
) {
    val palette = LocalAuraPalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp),
        contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart
    ) {
        if (spamInfo != null && spamInfo.severity != CallSpamSeverity.NONE) {
            val isHigh = spamInfo.severity == CallSpamSeverity.HIGH_CONFIDENCE_SPAM
            val isSuspected = spamInfo.severity == CallSpamSeverity.SUSPECTED_SPAM
            val fgColor = when {
                isHigh -> palette.missedCallRed
                isSuspected -> palette.holdAmber
                else -> palette.successGreen
            }
            val iconRes = if (isHigh || isSuspected) R.drawable.ic_line_warning else R.drawable.ic_line_shield_verified
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                LineIcon(
                    iconRes = iconRes,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (!spamInfo.detail.isNullOrBlank()) "${spamInfo.label} · ${spamInfo.detail}" else spamInfo.label,
                    fontFamily = NeutralSansFamily,
                    fontSize = 11.5.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = fgColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Isolated duration timer composable with tabular numerals (`tnum`) and reserved width
 * so ticking digits never cause horizontal jitter or sibling movement.
 */
@Composable
fun CallDurationText(
    call: CallSnapshot,
    frozenDurationSeconds: Long?,
    textColor: Color = ViceColors.SecondaryText,
    fontFamily: FontFamily = NeutralSansFamily,
    modifier: Modifier = Modifier
) {
    val label = when (call.state) {
        CallState.ACTIVE, CallState.ON_HOLD -> {
            var seconds by remember(call.id, call.connectTimeMillis, call.connectElapsedRealtimeMillis) {
                mutableLongStateOf(call.getDurationSeconds())
            }
            LaunchedEffect(call.id, call.connectTimeMillis, call.connectElapsedRealtimeMillis, call.state) {
                while (true) {
                    seconds = call.getDurationSeconds()
                    delay(1000L)
                }
            }
            formatCallDuration(seconds)
        }
        CallState.DIALING, CallState.CONNECTING, CallState.RINGING_INCOMING -> ""
        CallState.DISCONNECTED, CallState.DISCONNECTING -> {
            val resolved = call.finalDurationSeconds ?: frozenDurationSeconds
            if (resolved != null && resolved > 0L) {
                formatCallDuration(resolved)
            } else {
                ""
            }
        }
    }

    val minWidth = if (label.length > 5) 72.dp else 54.dp
    Box(
        modifier = modifier
            .widthIn(min = minWidth)
            .height(20.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        if (label.isNotEmpty()) {
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                    platformStyle = AuraPlatformTextStyle
                ),
                color = textColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Unified Vice City — Signature Edition Caller Identity Stage.
 * Fixed geometry across async contact photo, badge, and timer updates to guarantee zero layout shift.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun CallerIdentityStage(
    call: CallSnapshot,
    themeId: CallScreenThemeId = CallScreenThemeId.VICE_CITY,
    photoUri: String?,
    frozenDurationSeconds: Long?,
    useContactPhoto: Boolean = true,
    useDotMatrixAvatar: Boolean = true,
    customConfig: CustomCallThemeConfig = CustomCallThemeConfig(),
    compactMode: Boolean = false,
    spamNotice: CallSpamDisplayInfo? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val identity = remember(
        call.displayName,
        call.number,
        call.numberLabel,
        call.isSavedContact,
        call.networkCallerId
    ) { resolveCallerIdentity(call) }
    val reducedMotion = LocalReducedMotion.current

    val nameFontFamily = when (customConfig.callerNameFont) {
        CallerNameFontStyle.SANS -> NeutralSansFamily
        CallerNameFontStyle.MONO -> FontFamily.Monospace
        CallerNameFontStyle.SERIF, CallerNameFontStyle.DOT_MATRIX -> EditorialSerifFamily
    }

    val desiredHeight = if (compactMode) 280.dp else 440.dp

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val cardHeight = if (maxHeight.value.isFinite() && maxHeight < desiredHeight) {
            maxHeight.coerceAtLeast(180.dp)
        } else {
            desiredHeight
        }
        val effectiveCompact = compactMode || cardHeight < 310.dp
        val avatarSize = if (effectiveCompact) 84.dp else 112.dp
        val showPhoto = useContactPhoto && customConfig.showContactPhoto
        val showDotAvatar = useDotMatrixAvatar && customConfig.useDotMatrixAvatar

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(cardHeight)
                .padding(horizontal = 20.dp, vertical = if (effectiveCompact) 10.dp else 14.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CallStatusHeaderBar(
                    call = call,
                    frozenDurationSeconds = frozenDurationSeconds,
                    timerColor = palette.primaryText,
                    showHorizonDivider = true
                )

                // Restrained, un-pulsed avatar focal anchor
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(avatarSize)
                ) {
                    ContactAvatar(
                        displayName = identity.displayName,
                        photoUri = if (showPhoto) photoUri else null,
                        size = avatarSize,
                        useDotMatrix = showDotAvatar,
                        isUnknownNumber = identity.isUnknownNumber
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (effectiveCompact) 4.dp else 6.dp)
                ) {
                    CallerNameHeadline(
                        displayName = identity.displayName,
                        customConfig = customConfig,
                        fontFamily = nameFontFamily,
                        ink = palette.primaryText,
                        compactMode = effectiveCompact,
                        sizeSp = if (effectiveCompact) 27 else 37,
                        textAlign = TextAlign.Center
                    )

                    if (identity.formattedNumberWithLabel.isNotBlank()) {
                        Text(
                            text = identity.formattedNumberWithLabel,
                            style = TextStyle(
                                fontFamily = NeutralSansFamily,
                                fontSize = 13.5.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.Normal,
                                letterSpacing = 0.2.sp,
                                fontFeatureSettings = "tnum",
                                platformStyle = AuraPlatformTextStyle
                            ),
                            color = palette.secondaryText,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Spacer(modifier = Modifier.height(18.dp))
                    }

                    val simText = call.simAccount?.label?.takeIf { it.isNotBlank() }
                    Box(
                        modifier = Modifier.height(22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (simText != null) {
                            SimChipBadge(label = simText, isLight = false, simAccount = call.simAccount)
                        }
                    }

                    CallSpamNoticeSlot(
                        spamInfo = spamNotice,
                        isLight = false,
                        centered = true
                    )
                }
            }
        }
    }
}

@Composable
private fun CallerNameHeadline(
    displayName: String,
    @Suppress("UNUSED_PARAMETER") customConfig: CustomCallThemeConfig,
    fontFamily: FontFamily,
    ink: Color,
    @Suppress("UNUSED_PARAMETER") compactMode: Boolean,
    sizeSp: Int,
    textAlign: TextAlign = TextAlign.Start
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val maxWidthPx = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
        val candidates = remember(sizeSp) {
            listOf(sizeSp, (sizeSp - 5).coerceAtLeast(22), (sizeSp - 10).coerceAtLeast(20), 19).distinct()
        }
        val chosenSizeSp = remember(displayName, maxWidthPx, fontFamily, candidates) {
            candidates.firstOrNull { candidateSp ->
                val result = measurer.measure(
                    text = displayName,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = candidateSp.sp,
                        lineHeight = (candidateSp + 5).sp,
                        letterSpacing = (-0.5).sp
                    ),
                    maxLines = 2,
                    constraints = Constraints(maxWidth = maxWidthPx)
                )
                if (result.hasVisualOverflow) {
                    false
                } else if (result.lineCount >= 2) {
                    val lastLineLen = result.getLineEnd(1) - result.getLineStart(1)
                    // Avoid leaving a short 1-2 char/digit trailing token orphaned on a huge second line
                    lastLineLen > 3
                } else {
                    true
                }
            } ?: candidates.last()
        }

        Text(
            text = displayName,
            style = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = chosenSizeSp.sp,
                lineHeight = (chosenSizeSp + 5).sp,
                letterSpacing = (-0.5).sp,
                lineBreak = LineBreak.Heading,
                hyphens = Hyphens.None,
                platformStyle = AuraPlatformTextStyle
            ),
            color = ink,
            textAlign = textAlign,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
