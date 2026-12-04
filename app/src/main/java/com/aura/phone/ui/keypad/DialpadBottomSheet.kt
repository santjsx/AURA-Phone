@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.aura.phone.ui.keypad

import android.content.ClipboardManager
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.R
import com.aura.phone.core.designsystem.components.ContactAvatar
import com.aura.phone.core.designsystem.components.DIALPAD_KEYS
import com.aura.phone.core.designsystem.components.DotGridKeypadIcon
import com.aura.phone.core.designsystem.components.KeypadKey
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.MonochromeMenuItem
import com.aura.phone.core.designsystem.components.MonochromePopupMenu
import com.aura.phone.core.designsystem.components.SimOrCarrierIcon
import com.aura.phone.core.designsystem.components.modalTouchBoundary
import com.aura.phone.core.designsystem.components.tactilePressScale
import com.aura.phone.core.designsystem.diagnostics.trackLayoutStability
import com.aura.phone.core.designsystem.theme.AuraPlatformTextStyle
import com.aura.phone.core.designsystem.theme.BottomSheetTopShape
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.LocalReducedMotion
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.model.SimAccount
import com.aura.phone.core.model.T9MatchResult
import com.aura.phone.core.model.T9MatchType
import com.aura.phone.core.search.T9SearchEngine
import com.aura.phone.core.settings.SpeedDialSlot
import com.aura.phone.core.telecom.PhoneNumberSanitizer
import com.aura.phone.core.telecom.SpecialCodeDispatcher
import com.aura.phone.core.telecom.SpecialCodeType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

sealed interface DialpadSearchState {
    data object Idle : DialpadSearchState
    data object Loading : DialpadSearchState
    data class Results(val matches: List<T9MatchResult>) : DialpadSearchState
    data object NoMatches : DialpadSearchState
    data object PermissionUnavailable : DialpadSearchState
    data class Error(val message: String) : DialpadSearchState
}

@Composable
fun DialpadBottomSheetOverlay(
    visible: Boolean,
    dialedNumber: String,
    onDialedNumberChange: (String) -> Unit,
    simAccounts: List<SimAccount>,
    defaultSimId: String? = null,
    t9SearchEngine: T9SearchEngine?,
    speedDialSlots: Map<Char, SpeedDialSlot> = emptyMap(),
    dialpadTonesEnabled: Boolean = true,
    hapticEnabled: Boolean = true,
    hideDialpadLetters: Boolean = false,
    hasContactsPermission: Boolean = true,
    isCallPending: Boolean = false,
    onPlaceCall: (number: String, simAccount: SimAccount?) -> Unit,
    onSetDefaultSim: (simId: String?) -> Unit = {},
    onSecretCodeDetected: ((String) -> Unit)? = null,
    onAddContact: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current

    BackHandler(enabled = visible) {
        onDismiss()
    }

    LaunchedEffect(visible) {
        if (visible) {
            keyboardController?.hide()
        }
    }

    val audioManager = remember {
        runCatching { context.getSystemService(android.content.Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()
    }
    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 65) }.getOrNull()
    }
    DisposableEffect(Unit) {
        onDispose { runCatching { toneGenerator?.release() } }
    }

    fun playKeyTone(digit: Char) {
        if (!dialpadTonesEnabled || toneGenerator == null) return
        val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        if (ringerMode == AudioManager.RINGER_MODE_SILENT || ringerMode == AudioManager.RINGER_MODE_VIBRATE) {
            return
        }
        val tone = when (digit) {
            '0' -> ToneGenerator.TONE_DTMF_0
            '1' -> ToneGenerator.TONE_DTMF_1
            '2' -> ToneGenerator.TONE_DTMF_2
            '3' -> ToneGenerator.TONE_DTMF_3
            '4' -> ToneGenerator.TONE_DTMF_4
            '5' -> ToneGenerator.TONE_DTMF_5
            '6' -> ToneGenerator.TONE_DTMF_6
            '7' -> ToneGenerator.TONE_DTMF_7
            '8' -> ToneGenerator.TONE_DTMF_8
            '9' -> ToneGenerator.TONE_DTMF_9
            '*' -> ToneGenerator.TONE_DTMF_S
            '#' -> ToneGenerator.TONE_DTMF_P
            else -> return
        }
        runCatching { toneGenerator.startTone(tone, 90) }
    }

    val initialSimIndex = remember(simAccounts, defaultSimId) {
        when {
            simAccounts.size <= 1 -> 0
            defaultSimId == null -> -1
            else -> simAccounts.indexOfFirst { it.id == defaultSimId }
        }
    }
    var selectedSimIndex by remember(simAccounts, defaultSimId) { mutableIntStateOf(initialSimIndex) }
    val selectedSim = when {
        simAccounts.size <= 1 -> simAccounts.firstOrNull()
        selectedSimIndex in simAccounts.indices -> simAccounts[selectedSimIndex]
        else -> null
    }

    var searchState by remember { mutableStateOf<DialpadSearchState>(DialpadSearchState.Idle) }
    var latestSearchSeq by remember { mutableIntStateOf(0) }

    // Pasted secret codes require an explicit tap on Call, including after recreation.
    var pastedSecretCode by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(dialedNumber, visible) {
        if (dialedNumber == pastedSecretCode) return@LaunchedEffect
        pastedSecretCode = null
        if (visible && dialedNumber.isNotEmpty() && SpecialCodeDispatcher.classify(dialedNumber) == SpecialCodeType.SECRET_CODE) {
            onSecretCodeDetected?.invoke(dialedNumber)
        }
    }

    LaunchedEffect(dialedNumber, t9SearchEngine, visible, hasContactsPermission) {
        val seq = ++latestSearchSeq
        if (!visible || dialedNumber.isBlank()) {
            searchState = DialpadSearchState.Idle
            return@LaunchedEffect
        }
        if (!hasContactsPermission) {
            searchState = DialpadSearchState.PermissionUnavailable
            return@LaunchedEffect
        }
        if (t9SearchEngine == null) {
            searchState = DialpadSearchState.NoMatches
            return@LaunchedEffect
        }
        try {
            val matches = withContext(Dispatchers.Default) {
                t9SearchEngine.search(dialedNumber)
            }
            if (isActive && seq == latestSearchSeq) {
                searchState = if (matches.isEmpty()) {
                    DialpadSearchState.NoMatches
                } else {
                    DialpadSearchState.Results(matches)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (isActive && seq == latestSearchSeq) {
                searchState = DialpadSearchState.Error(t.message ?: "Search unavailable")
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isCompactScreen = maxHeight < 640.dp || maxWidth > maxHeight
        val density = LocalDensity.current
        val keyHeight = maxOf(if (isCompactScreen) 50.dp else 62.dp, with(density) { 48.sp.toDp() })
        val suggestionsHeight = if (isCompactScreen) 46.dp else 52.dp
        val numberDisplayHeight = maxOf(48.dp, with(density) { 38.sp.toDp() })

        // Dimming Scrim
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(if (reducedMotion) 1 else 200)),
            exit = fadeOut(tween(if (reducedMotion) 1 else 180))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .modalTouchBoundary()
                    .clickable(
                        enabled = visible,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "Close dialpad",
                        onClick = { if (visible) onDismiss() }
                    )
            )
        }

        // Bottom Sheet with strictly fixed-geometry layout regions (0px layout shift invariant)
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = if (reducedMotion) fadeIn(tween(1)) else {
                slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = tween(290, easing = FastOutSlowInEasing)
                ) + fadeIn(tween(210))
            },
            exit = if (reducedMotion) fadeOut(tween(1)) else {
                slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = tween(230, easing = FastOutSlowInEasing)
                ) + fadeOut(tween(160))
            }
        ) {
            var dragTargetY by remember(visible) { mutableFloatStateOf(0f) }
            val animatedDragY by animateFloatAsState(
                targetValue = dragTargetY,
                animationSpec = if (reducedMotion) tween(1) else spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium),
                label = "DialpadDragSpring"
            )

            val sheetScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, animatedDragY.roundToInt().coerceAtLeast(0)) }
                    .clip(BottomSheetTopShape)
                    .background(palette.deepSurface)
                    .modalTouchBoundary()
                    .pointerInput(visible) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragTargetY > 140f) {
                                    onDismiss()
                                }
                                dragTargetY = 0f
                            },
                            onDragCancel = { dragTargetY = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                if (dragTargetY > 0f || dragAmount > 0f) {
                                    dragTargetY = (dragTargetY + dragAmount).coerceAtLeast(0f)
                                }
                            }
                        )
                    }
                    .navigationBarsPadding()
                    .verticalScroll(sheetScroll, enabled = sheetScroll.maxValue > 0)
                    .padding(horizontal = 16.dp)
                    .padding(top = 10.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Drag Handle
                Box(
                    modifier = Modifier
                        .testTag("dialpad_handle")
                        .width(32.dp)
                        .height(3.5.dp)
                        .clip(CircleShape)
                        .background(palette.tertiaryText.copy(alpha = 0.55f))
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Optional Dual-SIM bar (independent of dialedNumber so typing 1st digit never shifts layout)
                if (simAccounts.size > 1) {
                    var showSimDefaultMenu by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .padding(bottom = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .testTag("dialpad_sim_selector")
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.primarySurface)
                                .border(0.5.dp, palette.subtleOutline, RoundedCornerShape(12.dp))
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            simAccounts.forEachIndexed { idx, sim ->
                                val isSelected = idx == selectedSimIndex
                                val isDefault = sim.id == defaultSimId
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (isSelected) palette.selectedNav else Color.Transparent)
                                        .clickable {
                                            if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            selectedSimIndex = idx
                                        }
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SimOrCarrierIcon(
                                        account = sim,
                                        height = 17.dp,
                                        fallbackTint = if (isSelected) palette.selectedNavText else palette.secondaryText
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = buildString {
                                            append(sim.label.ifBlank { "SIM ${idx + 1}" })
                                            if (isDefault) append(" · Default")
                                        },
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isSelected) palette.selectedNavText else palette.secondaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .clickable { showSimDefaultMenu = true }
                                    .semantics {
                                        contentDescription = "Default SIM options"
                                        role = Role.Button
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                LineIcon(
                                    iconRes = R.drawable.ic_line_more_vert,
                                    contentDescription = null,
                                    tint = palette.secondaryText,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }

                        val simMenuItems = buildList {
                            simAccounts.forEachIndexed { idx, sim ->
                                val label = sim.label.ifBlank { "SIM ${idx + 1}" }
                                val isDefault = sim.id == defaultSimId
                                add(
                                    MonochromeMenuItem(
                                        label = if (isDefault) "Default: $label" else "Use $label as default",
                                        iconRes = if (isDefault) R.drawable.ic_line_check else R.drawable.ic_line_sim
                                    ) {
                                        selectedSimIndex = idx
                                        onSetDefaultSim(sim.id)
                                    }
                                )
                            }
                            add(
                                MonochromeMenuItem(
                                    label = if (defaultSimId == null) "Ask every time (Active)" else "Ask every time",
                                    iconRes = if (defaultSimId == null) R.drawable.ic_line_check else R.drawable.ic_line_sim
                                ) {
                                    onSetDefaultSim(null)
                                }
                            )
                        }
                        MonochromePopupMenu(
                            expanded = showSimDefaultMenu,
                            items = simMenuItems,
                            onDismiss = { showSimDefaultMenu = false }
                        )
                    }
                }

                // REGION A — Permanently Reserved Number Display & Editing Controls (fixed height)
                val formatted = remember(dialedNumber) {
                    if (dialedNumber.isEmpty()) "" else {
                        val country = runCatching { Locale.getDefault().country.ifBlank { "US" } }.getOrDefault("US")
                        PhoneNumberSanitizer.formatDisplayNumber(dialedNumber, country)
                    }
                }
                val numberScrollState = rememberScrollState()
                LaunchedEffect(formatted) {
                    if (formatted.isNotEmpty()) {
                        numberScrollState.scrollTo(numberScrollState.maxValue)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(numberDisplayHeight)
                        .testTag("dialpad_number_region")
                        .trackLayoutStability("dialpad_number_region", stateLabel = "len=${dialedNumber.length}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val pasteLabel = stringResource(
                        if (dialedNumber.isEmpty()) R.string.keypad_paste else R.string.keypad_replace
                    )
                    val pasteDescription = stringResource(
                        if (dialedNumber.isEmpty()) R.string.keypad_paste else R.string.keypad_replace_from_clipboard
                    )
                    fun pasteNumber() {
                        val target = try {
                            val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                            if (clip?.itemCount == 1 && clip.description.hasMimeType("text/*")) {
                                val item = clip.getItemAt(0)
                                if (item.uri == null && item.intent == null) parsePastedDialString(item.text) else null
                            } else null
                        } catch (_: RuntimeException) {
                            null
                        }
                        if (target == null) {
                            Toast.makeText(context, R.string.keypad_paste_invalid, Toast.LENGTH_SHORT).show()
                        } else {
                            if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            pastedSecretCode = target.takeIf { SpecialCodeDispatcher.classify(it) == SpecialCodeType.SECRET_CODE }
                            onDialedNumberChange(target)
                        }
                    }
                    val editSlotWidth = maxOf(60.dp, with(density) { 56.sp.toDp() })
                    Box(
                        modifier = Modifier.width(editSlotWidth).fillMaxHeight()
                            .testTag("dialpad_paste_button")
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = ::pasteNumber)
                            .semantics { contentDescription = pasteDescription },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = pasteLabel,
                            fontFamily = NeutralSansFamily,
                            fontSize = 13.sp,
                            color = palette.secondaryText,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .horizontalScroll(numberScrollState)
                            .testTag("dialpad_number_display"),
                        contentAlignment = Alignment.Center
                    ) {
                        val digitFontSize = when {
                            formatted.length > 16 -> 22.sp
                            formatted.length > 12 -> 28.sp
                            else -> 34.sp
                        }
                        Text(
                            text = formatted.ifEmpty { " " },
                            style = TextStyle(
                                fontFamily = EditorialSerifFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = digitFontSize,
                                lineHeight = 36.sp,
                                letterSpacing = (-0.5).sp,
                                fontFeatureSettings = "tnum",
                                platformStyle = AuraPlatformTextStyle
                            ),
                            color = if (formatted.isEmpty()) Color.Transparent else palette.primaryText,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            modifier = if (formatted.isEmpty()) {
                                Modifier.clearAndSetSemantics { }
                            } else {
                                Modifier
                            }
                        )
                    }

                    // Fixed 48dp Delete Slot (always reserves space; non-clickable and hidden from a11y when empty)
                    val hasInput = dialedNumber.isNotEmpty()
                    Box(
                        modifier = Modifier
                            .width(editSlotWidth).fillMaxHeight()
                            .testTag("dialpad_delete_button")
                            .then(
                                if (hasInput) {
                                    Modifier
                                        .clip(CircleShape)
                                        .combinedClickable(
                                            role = Role.Button,
                                            onLongClickLabel = "Clear number",
                                            onLongClick = {
                                                if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onDialedNumberChange("")
                                            },
                                            onClick = {
                                                if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onDialedNumberChange(dialedNumber.dropLast(1))
                                            }
                                        )
                                        .semantics { contentDescription = "Delete digit" }
                                } else {
                                    Modifier.clearAndSetSemantics { }
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (hasInput) {
                            LineIcon(
                                iconRes = R.drawable.ic_line_backspace,
                                contentDescription = null,
                                tint = palette.secondaryText,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Sunset horizon rule anchoring the dialed number above the suggestions strip
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 3.dp)
                        .height(1.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    palette.accentPeach.copy(alpha = 0.28f),
                                    palette.characterPink.copy(alpha = 0.22f),
                                    Color.Transparent
                                )
                            )
                        )
                )

                // REGION B — Permanently Reserved T9 Contact Suggestions Strip (fixed height)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(suggestionsHeight)
                        .testTag("dialpad_suggestions_region")
                        .trackLayoutStability("dialpad_suggestions_region", stateLabel = searchState::class.simpleName.orEmpty()),
                    contentAlignment = Alignment.Center
                ) {
                    when (val s = searchState) {
                        is DialpadSearchState.Results -> {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(
                                    items = s.matches,
                                    key = { "${it.contact.id}_${it.matchedPhone.number}" },
                                    contentType = { "t9_chip" }
                                ) { match ->
                                    MonochromeT9MatchChip(
                                        match = match,
                                        onSelect = {
                                            if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onDialedNumberChange(match.matchedPhone.number)
                                        },
                                        onCall = {
                                            if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onPlaceCall(match.matchedPhone.number, selectedSim)
                                        }
                                    )
                                }
                            }
                        }
                        DialpadSearchState.Loading -> {
                            Text(
                                text = "Searching contacts…",
                                fontFamily = NeutralSansFamily,
                                fontSize = 12.sp,
                                color = palette.tertiaryText,
                                maxLines = 1
                            )
                        }
                        DialpadSearchState.PermissionUnavailable -> {
                            Text(
                                text = "Grant contacts permission for T9 suggestions",
                                fontFamily = NeutralSansFamily,
                                fontSize = 12.sp,
                                color = palette.tertiaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DialpadSearchState.NoMatches -> {
                            Text(
                                text = "No matching contacts",
                                fontFamily = NeutralSansFamily,
                                fontSize = 12.sp,
                                color = palette.tertiaryText,
                                maxLines = 1
                            )
                        }
                        is DialpadSearchState.Error -> {
                            Text(
                                text = "Contact search unavailable",
                                fontFamily = NeutralSansFamily,
                                fontSize = 12.sp,
                                color = palette.tertiaryText,
                                maxLines = 1
                            )
                        }
                        DialpadSearchState.Idle -> {
                            // Intentionally blank fixed-height reservation so typing 1st digit never shifts keypad
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Column(
                    modifier = Modifier.fillMaxWidth().testTag("dialpad_keypad_grid"),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DIALPAD_KEYS.forEach { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(keyHeight),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            row.forEach { key ->
                                val speedSlot = speedDialSlots[key.digit]
                                val keyTag = when (key.digit) {
                                    '*' -> "dialpad_key_star"
                                    '#' -> "dialpad_key_hash"
                                    else -> "dialpad_key_${key.digit}"
                                }
                                SunsetTypeDialpadKey(
                                    key = key,
                                    speedDialHint = speedSlot?.displayName,
                                    hideLetters = hideDialpadLetters,
                                    onTap = {
                                        playKeyTone(key.digit)
                                        if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (dialedNumber.length < MAX_KEYPAD_LENGTH) {
                                            onDialedNumberChange(dialedNumber + key.digit)
                                        }
                                    },
                                    onLongPress = {
                                        if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        when (key.digit) {
                                            '0' -> if (dialedNumber.length < MAX_KEYPAD_LENGTH) onDialedNumberChange(dialedNumber + '+')
                                            '1' -> onPlaceCall("voicemail", selectedSim)
                                            '*' -> if (dialedNumber.length < MAX_KEYPAD_LENGTH) onDialedNumberChange(dialedNumber + ',')
                                            '#' -> if (dialedNumber.length < MAX_KEYPAD_LENGTH) onDialedNumberChange(dialedNumber + ';')
                                            in '2'..'9' -> {
                                                if (speedSlot != null) {
                                                    onPlaceCall(speedSlot.number, selectedSim)
                                                } else {
                                                    Toast.makeText(
                                                        context,
                                                        "Speed dial ${key.digit} not assigned",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .testTag(keyTag)
                                        .trackLayoutStability(keyTag, stateLabel = "len=${dialedNumber.length}")
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // REGION D — Anchored Bottom Action Bar: Dialpad Toggle | Call | Add Contact
                val callButtonShape = RoundedCornerShape(16.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(maxOf(64.dp, with(density) { 24.sp.toDp() }))
                        .testTag("dialpad_bottom_bar"),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left dialpad toggle (collapses sheet)
                    val dismissInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("dialpad_hide_button")
                            .tactilePressScale(dismissInteraction, reducedMotion, pressedScale = 0.96f, durationMs = 85)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = dismissInteraction,
                                indication = null,
                                onClick = onDismiss
                            )
                            .semantics {
                                contentDescription = "Hide dialpad"
                                role = Role.Button
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        DotGridKeypadIcon(color = palette.primaryText, size = 20.dp)
                    }

                    // Center Green Call Button (solid crisp typography, constant geometry)
                    val hasDialedNumber = dialedNumber.isNotBlank()
                    val canCall = hasDialedNumber && !isCallPending
                    val callDesc = stringResource(R.string.action_place_call)
                    val callLabel = stringResource(R.string.action_call)
                    val callInteraction = remember { MutableInteractionSource() }
                    val callBg by animateColorAsState(
                        targetValue = if (hasDialedNumber) palette.callGreen else palette.primarySurface,
                        animationSpec = tween(if (reducedMotion) 1 else 160),
                        label = "DialpadCallBg"
                    )
                    val callContentTint = if (hasDialedNumber) Color.White else palette.tertiaryText
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("dialpad_call_button")
                            .trackLayoutStability("dialpad_call_button", stateLabel = "canCall=$canCall")
                            .tactilePressScale(callInteraction, reducedMotion, pressedScale = 0.97f, durationMs = 85)
                            .clip(callButtonShape)
                            .background(callBg)
                            .clickable(
                                enabled = canCall,
                                interactionSource = callInteraction,
                                indication = null,
                                onClick = {
                                    if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onPlaceCall(PhoneNumberSanitizer.sanitizePhoneNumber(dialedNumber), selectedSim)
                                }
                            )
                            .semantics {
                                contentDescription = callDesc
                                role = Role.Button
                                if (!canCall) disabled()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (isCallPending) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                LineIcon(
                                    iconRes = R.drawable.ic_line_call_filled,
                                    contentDescription = null,
                                    tint = callContentTint,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = callLabel,
                                style = TextStyle(
                                    fontFamily = NeutralSansFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    lineHeight = 18.sp,
                                    letterSpacing = 0.2.sp,
                                    platformStyle = AuraPlatformTextStyle
                                ),
                                color = callContentTint,
                                maxLines = 1
                            )
                        }
                    }

                    // Right Add-Contact Button (fixed 52dp slot even when disabled)
                    val canAddContact = dialedNumber.isNotBlank()
                    val addInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("dialpad_add_contact_button")
                            .tactilePressScale(addInteraction, reducedMotion, pressedScale = 0.96f, durationMs = 85)
                            .clip(CircleShape)
                            .alpha(if (canAddContact) 1f else 0.48f)
                            .clickable(
                                enabled = canAddContact,
                                interactionSource = addInteraction,
                                indication = null,
                                onClick = {
                                    if (onAddContact != null) {
                                        onAddContact(dialedNumber)
                                    } else {
                                        val insertIntent = Intent(Intent.ACTION_INSERT).apply {
                                            type = ContactsContract.Contacts.CONTENT_TYPE
                                            putExtra(ContactsContract.Intents.Insert.PHONE, dialedNumber)
                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                        }
                                        runCatching { context.startActivity(insertIntent) }
                                    }
                                }
                            )
                            .semantics {
                                contentDescription = "Add contact"
                                role = Role.Button
                                if (!canAddContact) disabled()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        LineIcon(
                            iconRes = R.drawable.ic_line_add,
                            contentDescription = null,
                            tint = if (canAddContact) palette.primaryText else palette.tertiaryText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SunsetTypeDialpadKey(
    key: KeypadKey,
    speedDialHint: String?,
    hideLetters: Boolean = false,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val pressWash by animateColorAsState(
        targetValue = if (pressed || focused) palette.characterPink.copy(alpha = if (focused) 0.28f else 0.16f) else Color.Transparent,
        animationSpec = tween(if (reducedMotion) 1 else 80),
        label = "DialpadKeyWash"
    )
    val subText = when {
        key.digit == '1' -> "Voicemail"
        !speedDialHint.isNullOrBlank() -> speedDialHint.take(6)
        else -> key.letters
    }
    val description = if (subText.isNotBlank()) "${key.digit}, $subText" else "${key.digit}"

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(pressWash)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onLongClick = onLongPress,
                onClick = onTap
            )
            .semantics {
                contentDescription = description
                role = Role.Button
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = key.digit.toString(),
                style = TextStyle(
                    fontFamily = EditorialSerifFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 32.sp,
                    lineHeight = 33.sp,
                    letterSpacing = (-0.5).sp,
                    fontFeatureSettings = "tnum",
                    platformStyle = AuraPlatformTextStyle
                ),
                color = palette.primaryText,
                maxLines = 1
            )
            // Reserve the same scaled label height even on keys without letters.
            Box(
                modifier = Modifier.height(with(LocalDensity.current) { 14.sp.toDp() }),
                contentAlignment = Alignment.Center
            ) {
                when {
                    key.digit == '1' -> {
                        LineIcon(
                            iconRes = R.drawable.ic_line_voicemail,
                            contentDescription = null,
                            tint = palette.tertiaryText,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    key.letters.isNotBlank() && !hideLetters -> {
                        Text(
                            text = key.letters,
                            style = TextStyle(
                                fontFamily = NeutralSansFamily,
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.1.sp,
                                platformStyle = AuraPlatformTextStyle
                            ),
                            color = palette.secondaryText,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonochromeT9MatchChip(
    match: T9MatchResult,
    onSelect: () -> Unit,
    onCall: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val contact = match.contact
    val isPhoneMatch = match.matchType == T9MatchType.PHONE_NUMBER_MATCH

    val annotatedName = remember(contact.displayName, isPhoneMatch, match.highlightStart, match.highlightLength, palette.primaryText) {
        buildAnnotatedString {
            val name = contact.displayName
            if (!isPhoneMatch && match.highlightStart >= 0 && match.highlightLength > 0 &&
                match.highlightStart + match.highlightLength <= name.length
            ) {
                append(name.substring(0, match.highlightStart))
                withStyle(SpanStyle(color = palette.characterPink, fontWeight = FontWeight.SemiBold)) {
                    append(name.substring(match.highlightStart, match.highlightStart + match.highlightLength))
                }
                append(name.substring(match.highlightStart + match.highlightLength))
            } else {
                append(name)
            }
        }
    }

    val chipShape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .height(44.dp)
            .widthIn(min = 148.dp, max = 232.dp)
            .clip(chipShape)
            .background(palette.primarySurface)
            .border(0.5.dp, palette.subtleOutline, chipShape)
            .clickable { onSelect() }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ContactAvatar(
            displayName = contact.displayName,
            photoUri = contact.photoUri,
            size = 30.dp
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .padding(end = 6.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = annotatedName,
                fontFamily = NeutralSansFamily,
                fontSize = 13.sp,
                lineHeight = 15.sp,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = match.matchedPhone.number,
                fontFamily = NeutralSansFamily,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                color = palette.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(palette.callGreen)
                .clickable { onCall() },
            contentAlignment = Alignment.Center
        ) {
            LineIcon(
                iconRes = R.drawable.ic_line_call_filled,
                contentDescription = "Call ${contact.displayName}",
                tint = Color.White,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
