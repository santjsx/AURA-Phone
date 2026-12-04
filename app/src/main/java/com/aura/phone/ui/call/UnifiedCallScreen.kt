package com.aura.phone.ui.call

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.aura.phone.R
import com.aura.phone.core.designsystem.components.DIALPAD_KEYS
import com.aura.phone.core.designsystem.components.DotGridKeypadIcon
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.PosterSurface
import com.aura.phone.core.designsystem.components.modalTouchBoundary
import com.aura.phone.core.designsystem.components.safeNavigationAndImePadding
import com.aura.phone.core.designsystem.components.tactilePressScale
import com.aura.phone.core.designsystem.diagnostics.trackLayoutStability
import com.aura.phone.core.designsystem.theme.AuraPlatformTextStyle
import com.aura.phone.core.designsystem.theme.BottomSheetTopShape
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.ViceColors
import com.aura.phone.core.designsystem.theme.ViceGradients
import com.aura.phone.core.contacts.ContactResolutionState
import com.aura.phone.core.model.AudioEndpointInfo
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.poster.PosterResolutionState
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterBackground
import com.aura.phone.core.settings.CallExtrasRepository
import com.aura.phone.core.settings.CallScreenThemeId
import com.aura.phone.core.settings.CustomCallThemeConfig
import com.aura.phone.core.telecom.CallOperationError
import com.aura.phone.core.telecom.PendingActionKind
import com.aura.phone.core.telecom.PendingOperation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class CallPanelMode {
    COLLAPSED,
    EXPANDED,
    KEYPAD
}

private enum class CallUiStage {
    INCOMING,
    CALL_SESSION,
    POST_CALL
}

private fun resolveNextSpeakerToggleRoute(
    currentRoute: AudioRoute,
    availableRoutes: Set<AudioRoute>
): AudioRoute {
    if (currentRoute != AudioRoute.SPEAKER) {
        return AudioRoute.SPEAKER
    }
    return when {
        AudioRoute.BLUETOOTH in availableRoutes -> AudioRoute.BLUETOOTH
        AudioRoute.HEADSET in availableRoutes -> AudioRoute.HEADSET
        AudioRoute.EARPIECE in availableRoutes -> AudioRoute.EARPIECE
        else -> availableRoutes.firstOrNull { it != AudioRoute.SPEAKER } ?: AudioRoute.EARPIECE
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnifiedCallScreen(
    call: CallSnapshot,
    themeId: CallScreenThemeId = CallScreenThemeId.VICE_CITY,
    customConfig: CustomCallThemeConfig = CustomCallThemeConfig(),
    poster: ContactPoster? = null,
    posterResolutionState: PosterResolutionState = if (poster != null) PosterResolutionState.POSTER_AVAILABLE else PosterResolutionState.NO_CUSTOM_POSTER,
    photoUri: String? = null,
    useContactPhoto: Boolean = true,
    useDotMatrixAvatars: Boolean = true,
    frozenDurationSeconds: Long? = null,
    isMuted: Boolean = false,
    audioRoute: AudioRoute = AudioRoute.EARPIECE,
    availableAudioRoutes: Set<AudioRoute> = setOf(AudioRoute.EARPIECE, AudioRoute.SPEAKER),
    bluetoothDeviceName: String? = null,
    hasMultipleCalls: Boolean = false,
    secondaryCall: CallSnapshot? = null,
    availableEndpoints: List<AudioEndpointInfo> = emptyList(),
    activeEndpointId: String? = null,
    pendingOperations: Map<String, PendingOperation> = emptyMap(),
    activeError: CallOperationError? = null,
    hasVoicemailConfigured: Boolean = false,
    isContactSaved: Boolean = false,
    contactResolutionState: ContactResolutionState? = null,
    quickReplies: List<String> = CallExtrasRepository.DEFAULT_QUICK_REPLIES,
    existingNote: String? = null,
    reducedMotion: Boolean = false,
    hapticEnabled: Boolean = true,
    startIncomingRevealed: Boolean = false,
    spamNotice: CallSpamDisplayInfo? = null,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onSendToVoicemail: () -> Unit = onDecline,
    onRejectWithMessage: (String) -> Unit = { onDecline() },
    onEndCall: () -> Unit,
    onMuteToggle: () -> Unit,
    onHoldToggle: () -> Unit,
    onAudioRouteSelect: (AudioRoute) -> Unit,
    onSelectAudioEndpoint: (AudioEndpointInfo) -> Unit = { onAudioRouteSelect(it.route) },
    onAddCall: () -> Unit = {},
    onSwapCalls: () -> Unit = {},
    onMergeCalls: () -> Unit = {},
    onSeparateConferenceParticipant: (String) -> Unit = {},
    onDisconnectConferenceParticipant: (String) -> Unit = {},
    onVideoCall: () -> Unit = {},
    onDtmfDigitPress: (Char) -> Unit,
    onDtmfDigitRelease: (Char) -> Unit,
    onOpenContact: () -> Unit = {},
    onMessage: () -> Unit = {},
    onCallBack: () -> Unit = {},
    onSaveNote: (String) -> Unit = {},
    onScheduleReminder: (minutes: Int, note: String?) -> Unit = { _, _ -> },
    onBlockCaller: () -> Unit = {},
    onDismissError: () -> Unit = {},
    onClosePostCall: () -> Unit = {},
    onPostCallInteraction: () -> Unit = {},
    onPosterRenderFailed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var panelMode by remember(call.id) { mutableStateOf(CallPanelMode.COLLAPSED) }
    var showAudioRouteSheet by remember { mutableStateOf(false) }
    var showConferenceSheet by remember { mutableStateOf(false) }
    var showQuickReplySheet by remember { mutableStateOf(false) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var showBlockDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var dtmfDigits by remember(call.id) { mutableStateOf("") }

    LaunchedEffect(call.id, call.state) {
        if (!call.state.isRinging) {
            showQuickReplySheet = false
        }
        if (!call.state.isActive && panelMode == CallPanelMode.KEYPAD) {
            panelMode = CallPanelMode.COLLAPSED
        }
        if (call.state.isTerminated) {
            showAudioRouteSheet = false
            showConferenceSheet = false
            panelMode = CallPanelMode.COLLAPSED
        }
    }

    BackHandler(enabled = panelMode != CallPanelMode.COLLAPSED || showAudioRouteSheet || showConferenceSheet || showQuickReplySheet || showNoteDialog || showBlockDialog || showReminderDialog) {
        when {
            showNoteDialog -> showNoteDialog = false
            showBlockDialog -> showBlockDialog = false
            showReminderDialog -> showReminderDialog = false
            showConferenceSheet -> showConferenceSheet = false
            showAudioRouteSheet -> showAudioRouteSheet = false
            showQuickReplySheet -> showQuickReplySheet = false
            panelMode != CallPanelMode.COLLAPSED -> panelMode = CallPanelMode.COLLAPSED
        }
    }

    val isLightSurface = isCallScreenThemeLight(themeId, customConfig)
    val uiStage = when (call.state) {
        CallState.RINGING_INCOMING -> CallUiStage.INCOMING
        CallState.DISCONNECTED -> CallUiStage.POST_CALL
        else -> CallUiStage.CALL_SESSION
    }

    LaunchedEffect(showNoteDialog, showReminderDialog, showBlockDialog, uiStage) {
        if (uiStage == CallUiStage.POST_CALL && (showNoteDialog || showReminderDialog || showBlockDialog)) {
            onPostCallInteraction()
        }
    }

    var posterRenderFailed by remember(poster?.id, poster?.revision, call.id) { mutableStateOf(false) }
    val posterPhotoBg = poster?.background as? PosterBackground.Photo
    var posterPhotoValid by remember(poster?.id, poster?.revision, posterPhotoBg?.localFilePath) {
        mutableStateOf(true)
    }
    LaunchedEffect(poster?.id, poster?.revision, posterPhotoBg?.localFilePath) {
        posterPhotoValid = if (posterPhotoBg == null) {
            true
        } else {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val f = java.io.File(posterPhotoBg.localFilePath)
                f.exists() && f.isFile && f.length() > 0L
            }
        }
    }
    val hasActivePoster = poster != null &&
        !call.isConference &&
        posterPhotoValid &&
        !posterRenderFailed &&
        posterResolutionState == PosterResolutionState.POSTER_AVAILABLE
    val isResolvingPoster = !call.isConference &&
        (posterResolutionState == PosterResolutionState.RESOLVING_CALLER ||
            posterResolutionState == PosterResolutionState.RESOLVING_POSTER) &&
        !hasActivePoster

    val activePosterBg = if (hasActivePoster) poster.background else null
    val syncPalette = remember(call.id, hasActivePoster, poster?.id, poster?.revision, activePosterBg) {
        if (hasActivePoster) {
            CallControlPalette.fromPosterSync(poster)
        } else {
            CallControlPalette.Default
        }
    }
    var resolvedPaletteState by remember(call.id, hasActivePoster, poster?.id, poster?.revision, activePosterBg) {
        mutableStateOf(syncPalette)
    }
    var stickyCallPalette by remember(call.id) {
        mutableStateOf<CallControlPalette?>(null)
    }
    LaunchedEffect(call.id, poster?.id, poster?.revision, activePosterBg, hasActivePoster) {
        val expectedCallId = call.id
        val expectedPosterId = poster?.id
        val expectedRevision = poster?.revision
        if (!hasActivePoster) {
            resolvedPaletteState = CallControlPalette.Default
            return@LaunchedEffect
        }
        val resolved = CallControlPalette.resolve(poster, hasActivePoster = true)
        if (call.id == expectedCallId &&
            poster?.id == expectedPosterId &&
            poster?.revision == expectedRevision &&
            hasActivePoster
        ) {
            resolvedPaletteState = resolved
            stickyCallPalette = resolved
        }
    }
    LaunchedEffect(hasActivePoster, syncPalette, uiStage) {
        if (hasActivePoster && uiStage != CallUiStage.POST_CALL && poster?.background !is PosterBackground.Photo) {
            stickyCallPalette = syncPalette
        }
    }
    val effectiveTargetPalette = if (uiStage == CallUiStage.POST_CALL && !hasActivePoster) {
        stickyCallPalette ?: resolvedPaletteState
    } else {
        resolvedPaletteState
    }
    val callPalette = key(call.id) {
        rememberAnimatedCallControlPalette(
            target = effectiveTargetPalette,
            reducedMotion = reducedMotion
        )
    }

    val bottomControlsOverlay: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Non-blocking contextual error banner (never obscures Answer, Decline, or End Call)
            AnimatedVisibility(
                visible = activeError != null,
                enter = fadeIn(tween(150)) + expandVertically(),
                exit = fadeOut(tween(150)) + shrinkVertically()
            ) {
                activeError?.let { err ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(callPalette.panelBg.copy(alpha = 0.88f))
                            .clickable(role = Role.Button, onClick = onDismissError)
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(ViceColors.EndCallRed)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = err.userMessage,
                            fontFamily = NeutralSansFamily,
                            fontSize = 13.sp,
                            color = callPalette.inkPrimary,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        LineIcon(
                            iconRes = R.drawable.ic_line_close,
                            contentDescription = "Dismiss error",
                            tint = callPalette.inkSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Bottom Control Stage grouped into 3 stable stages so active controls never flicker/remount across DIALING -> ACTIVE -> ON_HOLD
            AnimatedContent(
                targetState = uiStage,
                transitionSpec = {
                    fadeIn(tween(if (reducedMotion) 1 else 200)) togetherWith
                        fadeOut(tween(if (reducedMotion) 1 else 160))
                },
                label = "CallStageTransition"
            ) { stage ->
                when (stage) {
                    CallUiStage.INCOMING -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (secondaryCall != null) {
                                val secStatusColor = when (secondaryCall.state) {
                                    CallState.ON_HOLD -> callPalette.holdAccent
                                    CallState.ACTIVE -> ViceColors.AnswerCallGreen
                                    else -> ViceColors.SunsetPeach
                                }
                                val secLabel = when (secondaryCall.state) {
                                    CallState.ON_HOLD -> "On hold"
                                    CallState.ACTIVE -> "Active call"
                                    else -> "Current call"
                                }
                                Row(
                                    modifier = Modifier
                                        .padding(horizontal = 24.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.5.dp)
                                            .clip(CircleShape)
                                            .background(secStatusColor)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "$secLabel · ${secondaryCall.displayName.ifBlank { secondaryCall.number }}",
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = callPalette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IncomingCallStage(
                                callId = call.id,
                                forceRevealed = startIncomingRevealed,
                                hasVoicemailConfigured = hasVoicemailConfigured,
                                isLightSurface = isLightSurface,
                                palette = callPalette,
                                reducedMotion = reducedMotion || !customConfig.incomingRingAnimation,
                                hapticEnabled = hapticEnabled,
                                isAnswerPending = pendingOperations.values.any {
                                    it.kind == PendingActionKind.ANSWER && it.targetCallId == call.id
                                },
                                onAnswer = {
                                    if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onAnswer()
                                },
                                onDecline = {
                                    if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onDecline()
                                },
                                onSendToVoicemail = onSendToVoicemail,
                                onOpenQuickReply = { showQuickReplySheet = true }
                            )
                        }
                    }
                    CallUiStage.POST_CALL -> {
                        PostCallControlPanel(
                            hasNumber = call.number.isNotBlank(),
                            isContactSaved = isContactSaved,
                            contactResolutionState = contactResolutionState,
                            isLightSurface = isLightSurface,
                            palette = callPalette,
                            onCallBack = {
                                onPostCallInteraction()
                                onCallBack()
                            },
                            onMessage = {
                                onPostCallInteraction()
                                onMessage()
                            },
                            onOpenContact = {
                                onPostCallInteraction()
                                onOpenContact()
                            },
                            onOpenNote = {
                                onPostCallInteraction()
                                showNoteDialog = true
                            },
                            onOpenReminder = {
                                onPostCallInteraction()
                                showReminderDialog = true
                            },
                            onClose = onClosePostCall,
                            onAnyInteraction = onPostCallInteraction
                        )
                    }
                    CallUiStage.CALL_SESSION -> {
                        ActiveCallControlPanel(
                            call = call,
                            secondaryCall = secondaryCall,
                            panelMode = panelMode,
                            dtmfDigits = dtmfDigits,
                            isMuted = isMuted,
                            audioRoute = audioRoute,
                            availableAudioRoutes = availableAudioRoutes,
                            availableEndpoints = availableEndpoints,
                            bluetoothDeviceName = bluetoothDeviceName,
                            hasMultipleCalls = hasMultipleCalls,
                            pendingOperations = pendingOperations,
                            roundedCorners = customConfig.roundedControlCorners,
                            isLightSurface = isLightSurface,
                            palette = callPalette,
                            reducedMotion = reducedMotion,
                            hapticEnabled = hapticEnabled,
                            onSpeakerClick = {
                                val hasMultiBt = availableEndpoints.count { it.route == AudioRoute.BLUETOOTH } > 1
                                if (availableAudioRoutes.size > 2 || availableEndpoints.size > 2 || hasMultiBt) {
                                    showAudioRouteSheet = true
                                } else {
                                    val next = resolveNextSpeakerToggleRoute(audioRoute, availableAudioRoutes)
                                    onAudioRouteSelect(next)
                                }
                            },
                            onMuteToggle = onMuteToggle,
                            onHoldToggle = onHoldToggle,
                            onAddCall = onAddCall,
                            onSwapCalls = onSwapCalls,
                            onMergeCalls = onMergeCalls,
                            onManageConference = { showConferenceSheet = true },
                            onVideoCall = onVideoCall,
                            onOpenContact = onOpenContact,
                            onOpenBlock = { showBlockDialog = true },
                            onOpenNote = { showNoteDialog = true },
                            onToggleKeypad = {
                                panelMode = if (panelMode == CallPanelMode.KEYPAD) CallPanelMode.COLLAPSED else CallPanelMode.KEYPAD
                            },
                            onToggleExpand = {
                                panelMode = if (panelMode == CallPanelMode.EXPANDED) CallPanelMode.COLLAPSED else CallPanelMode.EXPANDED
                            },
                            onDtmfPress = { digit ->
                                dtmfDigits = (dtmfDigits + digit).takeLast(18)
                                onDtmfDigitPress(digit)
                            },
                            onDtmfRelease = onDtmfDigitRelease,
                            onEndCall = onEndCall
                        )
                    }
                }
            }
        }
    }

    if (hasActivePoster) {
        val activePoster = checkNotNull(poster)
        val callerIdentity = remember(
            call.displayName,
            call.number,
            call.numberLabel,
            call.isSavedContact,
            call.networkCallerId
        ) { resolveCallerIdentity(call) }
        val simText = call.simAccount?.label?.takeIf { it.isNotBlank() }

        PosterSurface(
            poster = activePoster,
            name = callerIdentity.displayName,
            applySystemBarsPadding = false,
            modifier = modifier
                .modalTouchBoundary()
                .testTag("caller_poster_stage"),
            onPhotoDecodeFailed = {
                posterRenderFailed = true
                onPosterRenderFailed()
            },
            topBar = {
                CallStatusHeaderBar(
                    call = call,
                    frozenDurationSeconds = frozenDurationSeconds,
                    timerColor = ViceColors.PrimaryText,
                    showHorizonDivider = false,
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                )
            },
            status = { captionInk ->
                if (callerIdentity.formattedNumberWithLabel.isNotBlank()) {
                    Text(
                        text = callerIdentity.formattedNumberWithLabel,
                        fontFamily = NeutralSansFamily,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        color = captionInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            subheadline = {
                val isLightPoster = com.aura.phone.core.poster.ContrastGuard.calculateContrastRatio(
                    activePoster.typography.textColor,
                    Color(0xFF191620)
                ) < 3f
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (simText != null) {
                        SimChipBadge(label = simText, isLight = isLightPoster, simAccount = call.simAccount)
                    }
                    CallSpamNoticeSlot(
                        spamInfo = spamNotice,
                        isLight = isLightPoster,
                        centered = true
                    )
                }
            },
            controls = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("caller_poster_controls")
                ) {
                    bottomControlsOverlay()
                }
            }
        )
    } else if (isResolvingPoster) {
        val callerIdentity = remember(
            call.displayName,
            call.number,
            call.numberLabel,
            call.isSavedContact,
            call.networkCallerId
        ) { resolveCallerIdentity(call) }
        val simText = call.simAccount?.label?.takeIf { it.isNotBlank() }

        Box(
            modifier = modifier
                .fillMaxSize()
                .background(ViceGradients.twilightCallBackground)
                .modalTouchBoundary()
                .testTag("poster_resolving_stage")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CallStatusHeaderBar(
                        call = call,
                        frozenDurationSeconds = frozenDurationSeconds,
                        timerColor = ViceColors.PrimaryText,
                        showHorizonDivider = true
                    )
                    Spacer(Modifier.height(28.dp))
                    Text(
                        text = callerIdentity.displayName,
                        fontFamily = EditorialSerifFamily,
                        fontSize = 32.sp,
                        lineHeight = 38.sp,
                        color = ViceColors.PrimaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (callerIdentity.formattedNumberWithLabel.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = callerIdentity.formattedNumberWithLabel,
                            fontFamily = NeutralSansFamily,
                            fontSize = 14.sp,
                            color = ViceColors.SecondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (simText != null) {
                        Spacer(Modifier.height(8.dp))
                        SimChipBadge(label = simText, isLight = false, simAccount = call.simAccount)
                    }
                }
                bottomControlsOverlay()
            }
        }
    } else {
        CallScreenBackground(
            themeId = themeId,
            customConfig = customConfig,
            photoUri = photoUri,
            poster = null,
            useContactPhoto = useContactPhoto,
            callState = call.state,
            modifier = modifier.modalTouchBoundary()
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isCompact = maxHeight < 700.dp || maxWidth > maxHeight
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Upper Stage: Stationary Caller Identity Card bounded so bottom call controls never clip
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 15.dp)
                            .padding(top = if (isCompact) 6.dp else 14.dp, bottom = 6.dp),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        CallerIdentityStage(
                            call = call,
                            themeId = themeId,
                            photoUri = photoUri,
                            frozenDurationSeconds = frozenDurationSeconds,
                            useContactPhoto = useContactPhoto,
                            useDotMatrixAvatar = useDotMatrixAvatars,
                            customConfig = customConfig,
                            compactMode = isCompact,
                            spamNotice = spamNotice,
                            modifier = Modifier
                                .testTag("caller_identity_card")
                                .trackLayoutStability("caller_identity_card", stateLabel = call.state.name)
                        )
                    }

                    bottomControlsOverlay()
                }
            }
        }
    }

    val modalContainer = callPalette.panelBg
    val modalRowBg = callPalette.chipBg
    val modalSelectedRowBg = callPalette.chipSelectedBg
    val modalInk = callPalette.inkPrimary
    val modalSubInk = callPalette.inkSecondary
    val modalHairline = modalInk.copy(alpha = 0.08f)
    val modalFieldColors = TextFieldDefaults.colors(
        focusedContainerColor = modalRowBg.copy(alpha = 0.45f),
        unfocusedContainerColor = modalRowBg.copy(alpha = 0.28f),
        focusedTextColor = modalInk,
        unfocusedTextColor = modalInk,
        focusedIndicatorColor = callPalette.accentPrimary,
        unfocusedIndicatorColor = Color.Transparent,
        cursorColor = callPalette.accentPrimary
    )

    // Audio Route Bottom Sheet (supports API 34+ multi-device endpoints and legacy CallAudioState routes)
    if (showAudioRouteSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAudioRouteSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = modalContainer,
            shape = BottomSheetTopShape
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text(
                    text = "Audio route",
                    fontFamily = EditorialSerifFamily,
                    fontSize = 24.sp,
                    color = modalInk
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (availableEndpoints.isNotEmpty()) {
                    availableEndpoints.forEachIndexed { idx, endpoint ->
                        val isSelected = if (activeEndpointId != null) {
                            endpoint.id == activeEndpointId
                        } else {
                            endpoint.isActive || endpoint.route == audioRoute
                        }
                        val label = when (endpoint.route) {
                            AudioRoute.EARPIECE -> "Phone earpiece"
                            AudioRoute.SPEAKER -> "Speaker"
                            AudioRoute.HEADSET -> endpoint.name.ifBlank { "Wired headset" }
                            AudioRoute.BLUETOOTH -> endpoint.name.ifBlank { bluetoothDeviceName ?: "Bluetooth" }
                            AudioRoute.STREAMING -> endpoint.name.ifBlank { "Streaming" }
                        }
                        val iconRes = when (endpoint.route) {
                            AudioRoute.BLUETOOTH -> R.drawable.ic_line_bluetooth
                            AudioRoute.SPEAKER -> R.drawable.ic_line_speaker
                            AudioRoute.HEADSET -> R.drawable.ic_line_headset
                            AudioRoute.EARPIECE -> R.drawable.ic_line_earpiece
                            AudioRoute.STREAMING -> R.drawable.ic_line_earpiece
                        }
                        val rowInk = if (isSelected) callPalette.accentPrimary else modalInk
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable(role = Role.Button) {
                                    onSelectAudioEndpoint(endpoint)
                                    showAudioRouteSheet = false
                                }
                                .padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LineIcon(iconRes = iconRes, contentDescription = null, tint = rowInk, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(
                                text = label,
                                fontFamily = NeutralSansFamily,
                                fontSize = 15.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = rowInk,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                LineIcon(R.drawable.ic_line_check, contentDescription = "Selected", tint = callPalette.accentPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                        if (idx < availableEndpoints.lastIndex) {
                            Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(modalHairline))
                        }
                    }
                } else {
                    val routes = availableAudioRoutes.toList()
                    routes.forEachIndexed { idx, route ->
                        val isSelected = route == audioRoute
                        val label = when (route) {
                            AudioRoute.BLUETOOTH -> bluetoothDeviceName ?: "Bluetooth"
                            AudioRoute.EARPIECE -> "Phone earpiece"
                            AudioRoute.SPEAKER -> "Speaker"
                            AudioRoute.HEADSET -> "Wired headset"
                            AudioRoute.STREAMING -> "Streaming"
                        }
                        val iconRes = when (route) {
                            AudioRoute.BLUETOOTH -> R.drawable.ic_line_bluetooth
                            AudioRoute.SPEAKER -> R.drawable.ic_line_speaker
                            AudioRoute.HEADSET -> R.drawable.ic_line_headset
                            AudioRoute.EARPIECE -> R.drawable.ic_line_earpiece
                            AudioRoute.STREAMING -> R.drawable.ic_line_earpiece
                        }
                        val rowInk = if (isSelected) callPalette.accentPrimary else modalInk
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable(role = Role.Button) {
                                    onAudioRouteSelect(route)
                                    showAudioRouteSheet = false
                                }
                                .padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LineIcon(iconRes = iconRes, contentDescription = null, tint = rowInk, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(
                                text = label,
                                fontFamily = NeutralSansFamily,
                                fontSize = 15.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = rowInk,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                LineIcon(R.drawable.ic_line_check, contentDescription = "Selected", tint = callPalette.accentPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                        if (idx < routes.lastIndex) {
                            Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(modalHairline))
                        }
                    }
                }
            }
        }
    }

    if (showConferenceSheet && call.conferenceParticipants.isNotEmpty()) {
        ModalBottomSheet(
            onDismissRequest = { showConferenceSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = modalContainer,
            shape = BottomSheetTopShape
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text(
                    text = "Conference (${call.conferenceParticipants.size})",
                    fontFamily = EditorialSerifFamily,
                    fontSize = 24.sp,
                    color = modalInk
                )
                Spacer(modifier = Modifier.height(12.dp))
                call.conferenceParticipants.forEachIndexed { idx, participant ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = participant.displayName.ifBlank { participant.number.ifBlank { "Participant" } },
                                fontFamily = NeutralSansFamily,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = modalInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (participant.number.isNotBlank() && participant.number != participant.displayName) {
                                Text(
                                    text = participant.number,
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 12.sp,
                                    color = modalSubInk
                                )
                            }
                        }
                        if (participant.canSeparate) {
                            TextButton(onClick = {
                                onSeparateConferenceParticipant(participant.callId)
                                showConferenceSheet = false
                            }) {
                                Text("Split", fontFamily = NeutralSansFamily, color = modalInk, fontSize = 13.sp)
                            }
                        }
                        if (participant.canDisconnect) {
                            TextButton(onClick = {
                                onDisconnectConferenceParticipant(participant.callId)
                            }) {
                                Text("Remove", fontFamily = NeutralSansFamily, color = ViceColors.EndCallRed, fontSize = 13.sp)
                            }
                        }
                    }
                    if (idx < call.conferenceParticipants.lastIndex) {
                        Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(modalHairline))
                    }
                }
            }
        }
    }

    // Quick Reply Bottom Sheet
    if (showQuickReplySheet) {
        var customReply by remember(call.id) { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { showQuickReplySheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = modalContainer,
            shape = BottomSheetTopShape
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .safeNavigationAndImePadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text(
                    text = "Quick reply",
                    fontFamily = EditorialSerifFamily,
                    fontSize = 24.sp,
                    color = modalInk
                )
                Spacer(modifier = Modifier.height(12.dp))
                quickReplies.forEachIndexed { idx, message ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .clickable(role = Role.Button) {
                                showQuickReplySheet = false
                                onRejectWithMessage(message)
                            }
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = message,
                            fontFamily = NeutralSansFamily,
                            fontSize = 15.sp,
                            color = modalInk,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (idx < quickReplies.lastIndex) {
                        Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(modalHairline))
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                TextField(
                    value = customReply,
                    onValueChange = { customReply = it },
                    placeholder = { Text("Write a custom message", color = modalSubInk) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = modalFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { showQuickReplySheet = false },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Cancel", fontFamily = NeutralSansFamily, color = modalSubInk)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(CircleShape)
                            .background(if (customReply.isNotBlank()) ViceColors.AnswerCallGreen else modalSelectedRowBg.copy(alpha = 0.45f))
                            .clickable(enabled = customReply.isNotBlank(), role = Role.Button) {
                                showQuickReplySheet = false
                                onRejectWithMessage(customReply.trim())
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Send",
                            fontFamily = NeutralSansFamily,
                            color = if (customReply.isNotBlank()) Color.White else modalSubInk,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }

    // Call Note Editor Dialog
    if (showNoteDialog) {
        var draftNote by remember(call.id, existingNote) { mutableStateOf(existingNote.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true),
            containerColor = modalContainer,
            title = { Text("Call note", fontFamily = EditorialSerifFamily, color = modalInk) },
            text = {
                TextField(
                    value = draftNote,
                    onValueChange = { draftNote = it },
                    placeholder = { Text("Write a note for ${call.displayName}", color = modalSubInk) },
                    shape = RoundedCornerShape(12.dp),
                    colors = modalFieldColors,
                    modifier = Modifier.fillMaxWidth().imePadding()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveNote(draftNote.trim())
                    showNoteDialog = false
                }) {
                    Text("Save", color = modalInk, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNoteDialog = false }) {
                    Text("Cancel", color = modalSubInk)
                }
            }
        )
    }

    // Block Confirmation Dialog (does NOT auto-disconnect call)
    if (showBlockDialog) {
        AlertDialog(
            onDismissRequest = { showBlockDialog = false },
            properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true),
            containerColor = modalContainer,
            title = { Text("Block ${call.displayName}?", fontFamily = EditorialSerifFamily, color = modalInk) },
            text = {
                Text(
                    "Future calls from ${call.number.ifBlank { "this caller" }} will be filtered by Spam Shield.",
                    fontFamily = NeutralSansFamily,
                    color = modalSubInk
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showBlockDialog = false
                    onBlockCaller()
                }) {
                    Text("Block", color = ViceColors.EndCallRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBlockDialog = false }) {
                    Text("Cancel", color = modalSubInk)
                }
            }
        )
    }

    // Callback Reminder Dialog
    if (showReminderDialog) {
        var selectedMinutes by remember(call.id) { mutableIntStateOf(15) }
        var noteText by remember(call.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showReminderDialog = false },
            properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true),
            containerColor = modalContainer,
            title = { Text("Remind me", fontFamily = EditorialSerifFamily, color = modalInk) },
            text = {
                Column(modifier = Modifier.imePadding()) {
                    Text(
                        "Schedule a callback reminder for ${call.displayName}:",
                        fontFamily = NeutralSansFamily,
                        fontSize = 13.sp,
                        color = modalSubInk
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(15 to "15m", 60 to "1h", 180 to "3h", 1440 to "1d").forEach { (mins, label) ->
                            val isSelected = selectedMinutes == mins
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) callPalette.accentPrimary.copy(alpha = 0.22f) else modalRowBg.copy(alpha = 0.35f))
                                    .clickable { selectedMinutes = mins }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) callPalette.accentPrimary else modalInk
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    TextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        placeholder = { Text("Optional note", color = modalSubInk) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = modalFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onScheduleReminder(selectedMinutes, noteText.trim().ifBlank { null })
                    showReminderDialog = false
                }) {
                    Text("Schedule", color = modalInk, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showReminderDialog = false }) {
                    Text("Cancel", color = modalSubInk)
                }
            }
        )
    }
}

private enum class IncomingHoldTarget {
    NONE,
    DECLINE,
    ANSWER,
    VOICEMAIL,
    QUICK_REPLY
}

private fun resolveIncomingHoldTarget(
    dragX: Float,
    dragY: Float,
    commitThresholdPx: Float,
    verticalCommitPx: Float,
    hasVoicemailConfigured: Boolean,
    isRtl: Boolean
): IncomingHoldTarget {
    val logicalX = if (isRtl) -dragX else dragX
    return when {
        logicalX >= commitThresholdPx -> IncomingHoldTarget.ANSWER
        logicalX <= -commitThresholdPx -> IncomingHoldTarget.DECLINE
        hasVoicemailConfigured && dragY <= -verticalCommitPx && abs(logicalX) < commitThresholdPx * 0.65f ->
            IncomingHoldTarget.VOICEMAIL
        dragY >= verticalCommitPx && abs(logicalX) < commitThresholdPx * 0.65f ->
            IncomingHoldTarget.QUICK_REPLY
        else -> IncomingHoldTarget.NONE
    }
}

internal fun incomingCommitThresholdDp(targetOffsetDp: Dp): Dp =
    (targetOffsetDp * 0.48f).coerceIn(52.dp, 64.dp)

internal fun resolveIncomingDragTargetName(
    dragX: Float,
    dragY: Float,
    commitThresholdPx: Float,
    verticalCommitPx: Float,
    hasVoicemail: Boolean,
    isRtl: Boolean = false
): String = resolveIncomingHoldTarget(
    dragX = dragX,
    dragY = dragY,
    commitThresholdPx = commitThresholdPx,
    verticalCommitPx = verticalCommitPx,
    hasVoicemailConfigured = hasVoicemail,
    isRtl = isRtl
).name

@Composable
private fun IncomingCallStage(
    callId: String,
    forceRevealed: Boolean,
    hasVoicemailConfigured: Boolean,
    isLightSurface: Boolean = false,
    palette: CallControlPalette = CallControlPalette.Default,
    reducedMotion: Boolean,
    hapticEnabled: Boolean,
    isAnswerPending: Boolean = false,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onSendToVoicemail: () -> Unit,
    onOpenQuickReply: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentOnAnswer by rememberUpdatedState(onAnswer)
    val currentOnDecline by rememberUpdatedState(onDecline)
    val currentOnSendToVoicemail by rememberUpdatedState(onSendToVoicemail)
    val currentOnOpenQuickReply by rememberUpdatedState(onOpenQuickReply)
    val answerLabel = stringResource(R.string.action_answer)
    val declineLabel = stringResource(R.string.action_decline)
    val ringStrokeColor = palette.ringAccent
    val pillDefaultBg = palette.pillDefaultBg
    val pillDefaultFg = palette.pillDefaultFg
    val pillSelectedBg = palette.pillSelectedBg
    val pillSelectedFg = palette.pillSelectedFg
    val pillBorder = palette.panelBorder
    val hintInk = palette.incomingBackdropInk
    val thumbIdleBg = palette.handleBg
    val thumbIdleIcon = palette.handleIconTint

    var isHolding by remember(callId) { mutableStateOf(false) }
    var dragX by remember(callId) { mutableFloatStateOf(0f) }
    var dragY by remember(callId) { mutableFloatStateOf(0f) }
    var activeTarget by remember(callId) { mutableStateOf(IncomingHoldTarget.NONE) }
    var actionInFlight by remember(callId) { mutableStateOf(false) }
    var showTapHint by remember(callId) { mutableStateOf(false) }
    var tapBounceNonce by remember(callId) { mutableIntStateOf(0) }

    LaunchedEffect(callId, actionInFlight) {
        if (actionInFlight) {
            delay(200L)
            actionInFlight = false
        }
    }

    val triggerTerminalAction: (() -> Unit) -> Unit = { action ->
        if (!actionInFlight) {
            actionInFlight = true
            action()
        }
    }

    LaunchedEffect(showTapHint, tapBounceNonce) {
        if (showTapHint) {
            delay(1800L)
            showTapHint = false
        }
    }

    val effectivelyRevealed = forceRevealed || isHolding
    val verticalCommitPx = with(density) { 64.dp.toPx() }
    val maxDragYPx = with(density) { 78.dp.toPx() }

    val animDragX by animateFloatAsState(
        targetValue = dragX,
        animationSpec = if (isHolding || reducedMotion) tween(0) else spring(
            dampingRatio = 0.7f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "IncomingThumbX"
    )
    val animDragY by animateFloatAsState(
        targetValue = dragY,
        animationSpec = if (isHolding || reducedMotion) tween(0) else spring(
            dampingRatio = 0.7f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "IncomingThumbY"
    )
    val tapNudgeScale by animateFloatAsState(
        targetValue = if (showTapHint && !isHolding && !reducedMotion) 1.07f else if (isHolding) 0.9f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "IncomingThumbScale"
    )

    val staticArenaGlow = remember(ringStrokeColor) {
        Brush.radialGradient(
            colors = listOf(
                ringStrokeColor.copy(alpha = 0.08f),
                ringStrokeColor.copy(alpha = 0.02f),
                Color.Transparent
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(bottom = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top Voicemail Horizon action (smoothly revealed on hold when configured, unboxed at rest)
        Box(
            modifier = Modifier.height(44.dp),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = effectivelyRevealed && hasVoicemailConfigured,
                enter = if (reducedMotion) fadeIn(tween(1)) else {
                    fadeIn(tween(180)) + scaleIn(initialScale = 0.88f, animationSpec = spring(dampingRatio = 0.75f))
                },
                exit = if (reducedMotion) fadeOut(tween(1)) else {
                    fadeOut(tween(140)) + scaleOut(targetScale = 0.9f)
                }
            ) {
                val vmSelected = activeTarget == IncomingHoldTarget.VOICEMAIL
                val vmBg by animateColorAsState(
                    targetValue = if (vmSelected) pillSelectedBg else Color.Transparent,
                    animationSpec = tween(140),
                    label = "VmPillBg"
                )
                val vmFg by animateColorAsState(
                    targetValue = if (vmSelected) pillSelectedFg else palette.inkPrimary,
                    animationSpec = tween(140),
                    label = "VmPillFg"
                )
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(vmBg)
                        .then(
                            if (forceRevealed) {
                                Modifier.clickable(role = Role.Button) { triggerTerminalAction(onSendToVoicemail) }
                            } else Modifier
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LineIcon(
                        iconRes = R.drawable.ic_line_voicemail,
                        contentDescription = null,
                        tint = vmFg,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Send to Voicemail",
                        fontFamily = NeutralSansFamily,
                        fontSize = 13.sp,
                        fontWeight = if (vmSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = vmFg
                    )
                }
            }
        }

        // Main Gesture Arena: Stationary Horizon track + sliding center handle docking cleanly onto Answer / Decline
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(192.dp),
            contentAlignment = Alignment.Center
        ) {
            val targetOffsetDp = (maxWidth / 2f - 44.dp).coerceAtLeast(88.dp)
            val targetOffsetPx = with(density) { targetOffsetDp.toPx() }
            val commitThresholdPx = with(density) { incomingCommitThresholdDp(targetOffsetDp).toPx() }
            val physicalSign = if (isRtl) -1f else 1f
            val logicalDragX = dragX * physicalSign
            val dockDragX = when (activeTarget) {
                IncomingHoldTarget.ANSWER -> targetOffsetPx * physicalSign
                IncomingHoldTarget.DECLINE -> -targetOffsetPx * physicalSign
                else -> animDragX
            }
            val smoothDockX by animateFloatAsState(
                targetValue = dockDragX,
                animationSpec = if (reducedMotion) tween(1) else spring(
                    dampingRatio = 0.78f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "IncomingDockX"
            )

            // Calm Horizon guide line + subtle static center glow (no pulsing concentric circles)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxGlowRadius = size.minDimension * 0.42f
                drawCircle(
                    brush = staticArenaGlow,
                    center = center,
                    radius = maxGlowRadius
                )

                val trackSpan = (size.width * 0.34f).coerceAtMost(132.dp.toPx())
                drawLine(
                    brush = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.5f to ringStrokeColor.copy(alpha = if (effectivelyRevealed) 0.24f else 0.14f),
                        1f to Color.Transparent,
                        startX = center.x - trackSpan,
                        endX = center.x + trackSpan
                    ),
                    start = Offset(center.x - trackSpan, center.y),
                    end = Offset(center.x + trackSpan, center.y),
                    strokeWidth = 0.8.dp.toPx()
                )

                // Precision directional progress dots on Horizon axis when holding
                if (effectivelyRevealed) {
                    val leftActive = dragX < -10f
                    val rightActive = dragX > 10f
                    val leftColor = if (isRtl) ViceColors.AnswerCallGreen else ViceColors.EndCallRed
                    val rightColor = if (isRtl) ViceColors.EndCallRed else ViceColors.AnswerCallGreen
                    listOf(48.dp.toPx(), 64.dp.toPx(), 80.dp.toPx()).forEachIndexed { idx, dx ->
                        val leftFactor = ((-dragX / commitThresholdPx) - idx * 0.22f).coerceIn(0f, 1f)
                        val rightFactor = ((dragX / commitThresholdPx) - idx * 0.22f).coerceIn(0f, 1f)
                        drawCircle(
                            color = if (leftActive) {
                                leftColor.copy(alpha = 0.28f + 0.65f * leftFactor)
                            } else {
                                ringStrokeColor.copy(alpha = 0.24f)
                            },
                            radius = (1.5f + leftFactor * 0.9f).dp.toPx(),
                            center = Offset(center.x - dx, center.y)
                        )
                        drawCircle(
                            color = if (rightActive) {
                                rightColor.copy(alpha = 0.28f + 0.65f * rightFactor)
                            } else {
                                ringStrokeColor.copy(alpha = 0.24f)
                            },
                            radius = (1.5f + rightFactor * 0.9f).dp.toPx(),
                            center = Offset(center.x + dx, center.y)
                        )
                    }
                }
            }

            // Left (Start): Un-boxed minimalist Decline icon centered on track axis (fades smoothly as slider docks on it)
            IncomingActionTargetOrb(
                visible = effectivelyRevealed,
                reducedMotion = reducedMotion,
                iconRes = R.drawable.ic_line_call_end,
                label = declineLabel,
                accentColor = ViceColors.EndCallRed,
                isLightSurface = isLightSurface,
                secondaryInk = palette.incomingBackdropInk,
                selected = activeTarget == IncomingHoldTarget.DECLINE,
                progress = (-logicalDragX / commitThresholdPx).coerceIn(0f, 1f),
                forceClickable = forceRevealed,
                onAction = { triggerTerminalAction { currentOnDecline() } },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 6.dp)
            )

            // Right (End): Un-boxed minimalist Answer icon centered on track axis (fades smoothly as slider docks on it)
            IncomingActionTargetOrb(
                visible = effectivelyRevealed,
                reducedMotion = reducedMotion,
                iconRes = R.drawable.ic_line_call,
                label = answerLabel,
                accentColor = ViceColors.AnswerCallGreen,
                isLightSurface = isLightSurface,
                secondaryInk = palette.incomingBackdropInk,
                selected = activeTarget == IncomingHoldTarget.ANSWER,
                progress = (logicalDragX / commitThresholdPx).coerceIn(0f, 1f),
                forceClickable = forceRevealed,
                onAction = { triggerTerminalAction { currentOnAnswer() } },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp)
            )

            // Center Continuous Hold-and-Slide Handle (remains mounted cleanly throughout the gesture!)
            if (!forceRevealed) {
                val handleColor by animateColorAsState(
                    targetValue = when (activeTarget) {
                        IncomingHoldTarget.ANSWER -> ViceColors.AnswerCallGreen
                        IncomingHoldTarget.DECLINE -> ViceColors.EndCallRed
                        else -> if (isHolding) thumbIdleBg.copy(alpha = 0.92f) else thumbIdleBg
                    },
                    animationSpec = tween(110),
                    label = "HandleColor"
                )
                val handleIconTint by animateColorAsState(
                    targetValue = when (activeTarget) {
                        IncomingHoldTarget.ANSWER, IncomingHoldTarget.DECLINE -> Color.White
                        else -> thumbIdleIcon
                    },
                    animationSpec = tween(110),
                    label = "HandleIconTint"
                )

                Box(
                    modifier = Modifier
                        .size(124.dp)
                        .pointerInput(callId, hasVoicemailConfigured, hapticEnabled, targetOffsetPx) {
                            coroutineScope {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    var stillPressed = true
                                    var totalDragX = 0f
                                    var totalDragY = 0f
                                    var revealedInGesture = false
                                    var lastTarget = IncomingHoldTarget.NONE

                                    val holdRevealJob = launch {
                                        delay(85L)
                                        if (stillPressed && !revealedInGesture) {
                                            revealedInGesture = true
                                            isHolding = true
                                            showTapHint = false
                                            if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    }

                                    var committed = IncomingHoldTarget.NONE
                                    try {
                                        while (stillPressed) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                            if (change == null || !change.pressed) {
                                                stillPressed = false
                                                break
                                            }

                                            val delta = change.position - change.previousPosition
                                            totalDragX += delta.x
                                            totalDragY += delta.y

                                            if (!revealedInGesture &&
                                                kotlin.math.hypot(totalDragX.toDouble(), totalDragY.toDouble()) > viewConfiguration.touchSlop
                                            ) {
                                                revealedInGesture = true
                                                isHolding = true
                                                showTapHint = false
                                                if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }

                                            if (revealedInGesture) {
                                                change.consume()
                                                val clampedX = totalDragX.coerceIn(-targetOffsetPx, targetOffsetPx)
                                                val clampedY = totalDragY.coerceIn(-maxDragYPx, maxDragYPx)
                                                dragX = clampedX
                                                dragY = clampedY

                                                val target = resolveIncomingHoldTarget(
                                                    dragX = clampedX,
                                                    dragY = clampedY,
                                                    commitThresholdPx = commitThresholdPx,
                                                    verticalCommitPx = verticalCommitPx,
                                                    hasVoicemailConfigured = hasVoicemailConfigured,
                                                    isRtl = isRtl
                                                )
                                                if (target != lastTarget) {
                                                    lastTarget = target
                                                    if (target != IncomingHoldTarget.NONE && hapticEnabled) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                }
                                                activeTarget = target
                                            }
                                        }

                                        committed = if (revealedInGesture) activeTarget else IncomingHoldTarget.NONE
                                        if (!revealedInGesture) {
                                            tapBounceNonce++
                                            showTapHint = true
                                            if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    } finally {
                                        holdRevealJob.cancel()
                                        isHolding = false
                                        dragX = 0f
                                        dragY = 0f
                                        activeTarget = IncomingHoldTarget.NONE
                                    }

                                    when (committed) {
                                        IncomingHoldTarget.ANSWER -> triggerTerminalAction { currentOnAnswer() }
                                        IncomingHoldTarget.DECLINE -> triggerTerminalAction { currentOnDecline() }
                                        IncomingHoldTarget.VOICEMAIL -> triggerTerminalAction { currentOnSendToVoicemail() }
                                        IncomingHoldTarget.QUICK_REPLY -> currentOnOpenQuickReply()
                                        IncomingHoldTarget.NONE -> Unit
                                    }
                                }
                            }
                        }
                        .semantics {
                            contentDescription = "Incoming call control. Hold to reveal answer and decline."
                            role = Role.Button
                            customActions = buildList {
                                add(CustomAccessibilityAction(answerLabel) { triggerTerminalAction { currentOnAnswer() }; true })
                                add(CustomAccessibilityAction(declineLabel) { triggerTerminalAction { currentOnDecline() }; true })
                                add(CustomAccessibilityAction("Quick reply") { currentOnOpenQuickReply(); true })
                                if (hasVoicemailConfigured) {
                                    add(CustomAccessibilityAction("Send to Voicemail") { triggerTerminalAction { currentOnSendToVoicemail() }; true })
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(smoothDockX.roundToInt(), (animDragY * 0.42f).roundToInt()) }
                            .size(56.dp)
                            .graphicsLayer {
                                scaleX = tapNudgeScale
                                scaleY = tapNudgeScale
                            }
                            .clip(CircleShape)
                            .background(handleColor)
                            .border(
                                width = if (isHolding) 1.dp else 0.75.dp,
                                color = palette.handleBorderTint.copy(alpha = if (isHolding) 0.36f else 0.14f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        LineIcon(
                            iconRes = if (activeTarget == IncomingHoldTarget.DECLINE) R.drawable.ic_line_call_end else R.drawable.ic_line_call,
                            contentDescription = null,
                            tint = handleIconTint,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        // Bottom: Quick reply Horizon action (when held or forceRevealed) OR subtle tap hint caption on quick tap
        Box(
            modifier = Modifier.height(44.dp),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = effectivelyRevealed,
                enter = if (reducedMotion) fadeIn(tween(1)) else {
                    fadeIn(tween(180)) + scaleIn(initialScale = 0.88f, animationSpec = spring(dampingRatio = 0.75f))
                },
                exit = if (reducedMotion) fadeOut(tween(1)) else {
                    fadeOut(tween(140)) + scaleOut(targetScale = 0.9f)
                }
            ) {
                val qrSelected = activeTarget == IncomingHoldTarget.QUICK_REPLY
                val qrBg by animateColorAsState(
                    targetValue = if (qrSelected) pillSelectedBg else Color.Transparent,
                    animationSpec = tween(140),
                    label = "QrPillBg"
                )
                val qrFg by animateColorAsState(
                    targetValue = if (qrSelected) pillSelectedFg else palette.inkPrimary,
                    animationSpec = tween(140),
                    label = "QrPillFg"
                )
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(qrBg)
                        .then(
                            if (forceRevealed) {
                                Modifier.clickable(role = Role.Button, onClick = onOpenQuickReply)
                            } else Modifier
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LineIcon(
                        iconRes = R.drawable.ic_line_message,
                        contentDescription = null,
                        tint = qrFg,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Quick reply",
                        fontFamily = NeutralSansFamily,
                        fontSize = 13.sp,
                        fontWeight = if (qrSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = qrFg
                    )
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = !effectivelyRevealed && (showTapHint || isAnswerPending),
                enter = fadeIn(tween(160)),
                exit = fadeOut(tween(240))
            ) {
                Text(
                    text = if (isAnswerPending) "Answering…" else "Hold to answer or decline",
                    fontFamily = NeutralSansFamily,
                    fontSize = 13.sp,
                    color = hintInk
                )
            }
        }
    }
}

@Composable
private fun IncomingActionTargetOrb(
    visible: Boolean,
    reducedMotion: Boolean,
    @DrawableRes iconRes: Int,
    label: String,
    accentColor: Color,
    isLightSurface: Boolean,
    secondaryInk: Color = ViceColors.SecondaryText,
    selected: Boolean,
    progress: Float,
    forceClickable: Boolean,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (reducedMotion) fadeIn(tween(1)) else {
            fadeIn(tween(160)) + scaleIn(initialScale = 0.84f, animationSpec = spring(dampingRatio = 0.78f))
        },
        exit = if (reducedMotion) fadeOut(tween(1)) else {
            fadeOut(tween(130)) + scaleOut(targetScale = 0.86f)
        }
    ) {
        // Static bare icon fades smoothly as the sliding handle arrives onto the exact slot (prevents double circles!)
        val staticIconAlpha by animateFloatAsState(
            targetValue = if (forceClickable) 1f else (1f - progress * 1.45f).coerceIn(0f, 1f),
            animationSpec = tween(90),
            label = "IncomingStaticAlpha"
        )
        val labelInk = if (selected) accentColor else secondaryInk

        Box(
            modifier = Modifier
                .size(width = 76.dp, height = 104.dp)
                .then(
                    if (forceClickable) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onAction
                        )
                    } else Modifier
                )
                .semantics {
                    contentDescription = label
                    role = Role.Button
                    onClick(label = label) { onAction(); true }
                },
            contentAlignment = Alignment.Center
        ) {
            // Bare minimal glyph dead-center on the horizontal slider track axis (zero rounded frame)
            LineIcon(
                iconRes = iconRes,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier
                    .size(26.dp)
                    .alpha(staticIconAlpha)
            )
            Text(
                text = label.uppercase(),
                fontFamily = NeutralSansFamily,
                fontSize = 10.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = 1.2.sp,
                color = labelInk,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = 42.dp)
            )
        }
    }
}

private fun Modifier.horizonScrimBackdrop(panelBg: Color): Modifier =
    this.background(
        Brush.verticalGradient(
            0.0f to panelBg.copy(alpha = 0.72f),
            0.22f to panelBg.copy(alpha = 0.90f),
            0.55f to panelBg.copy(alpha = 0.97f),
            1.0f to panelBg
        )
    )

@Composable
private fun HorizonDivider(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(
                Brush.horizontalGradient(
                    0.0f to Color.Transparent,
                    0.18f to color.copy(alpha = 0.14f),
                    0.82f to color.copy(alpha = 0.14f),
                    1.0f to Color.Transparent
                )
            )
    )
}

@Suppress("UNUSED_PARAMETER")
@Composable
private fun ActiveCallControlPanel(
    call: CallSnapshot,
    secondaryCall: CallSnapshot? = null,
    panelMode: CallPanelMode,
    dtmfDigits: String,
    isMuted: Boolean,
    audioRoute: AudioRoute,
    availableAudioRoutes: Set<AudioRoute>,
    availableEndpoints: List<AudioEndpointInfo> = emptyList(),
    bluetoothDeviceName: String?,
    hasMultipleCalls: Boolean,
    pendingOperations: Map<String, PendingOperation> = emptyMap(),
    roundedCorners: Boolean,
    isLightSurface: Boolean = false,
    palette: CallControlPalette = CallControlPalette.Default,
    reducedMotion: Boolean,
    hapticEnabled: Boolean,
    onSpeakerClick: () -> Unit,
    onMuteToggle: () -> Unit,
    onHoldToggle: () -> Unit,
    onAddCall: () -> Unit,
    onSwapCalls: () -> Unit,
    onMergeCalls: () -> Unit,
    onManageConference: () -> Unit = {},
    onVideoCall: () -> Unit,
    onOpenContact: () -> Unit,
    onOpenBlock: () -> Unit,
    onOpenNote: () -> Unit,
    onToggleKeypad: () -> Unit,
    onToggleExpand: () -> Unit,
    onDtmfPress: (Char) -> Unit,
    onDtmfRelease: (Char) -> Unit,
    onEndCall: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val isDisconnecting = call.state == CallState.DISCONNECTING
    val isConnectedOrHeld = call.state == CallState.ACTIVE || call.state == CallState.ON_HOLD
    val isOnHold = call.state == CallState.ON_HOLD
    val isHoldPending = pendingOperations.values.any {
        (it.kind == PendingActionKind.HOLD || it.kind == PendingActionKind.UNHOLD) && it.targetCallId == call.id
    }
    val isMutePending = pendingOperations.values.any { it.kind == PendingActionKind.MUTE }
    val isAudioPending = pendingOperations.values.any { it.kind == PendingActionKind.AUDIO_ROUTE }
    val isDisconnectPending = pendingOperations.values.any {
        it.kind == PendingActionKind.DISCONNECT && it.targetCallId == call.id
    }

    val speakerLabel = when {
        isAudioPending -> "Routing…"
        audioRoute == AudioRoute.BLUETOOTH -> bluetoothDeviceName?.takeIf { it.isNotBlank() } ?: "Bluetooth"
        audioRoute == AudioRoute.HEADSET -> "Headset"
        else -> "Speaker"
    }
    val speakerIconRes = when (audioRoute) {
        AudioRoute.BLUETOOTH -> R.drawable.ic_line_bluetooth
        AudioRoute.HEADSET -> R.drawable.ic_line_headset
        else -> R.drawable.ic_line_speaker
    }
    val speakerSelected = audioRoute != AudioRoute.EARPIECE
    val canSwitchAudio = !isDisconnecting && (availableAudioRoutes.size > 1 || availableEndpoints.size > 1)
    val canToggleMute = !isDisconnecting && (call.capabilities.canMute || isConnectedOrHeld || call.state.isDialingOrConnecting)
    val canToggleHold = !isDisconnecting && isConnectedOrHeld && (isOnHold || call.capabilities.canHold || call.capabilities.canSupportHold)
    val inkPrimary = palette.inkPrimary
    val inkSecondary = palette.inkSecondary
    val endCallGradient = remember {
        Brush.horizontalGradient(
            listOf(Color(0xFFD6324B), Color(0xFFEC4A63))
        )
    }

    // Horizon Controls: edge-to-edge poster-harmonized backdrop with unboxed utilities, zero outer frames
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizonScrimBackdrop(palette.panelBg)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Multi-call / Held / Waiting Switcher + Conference Bar (unboxed Horizon strip)
        if ((secondaryCall != null || hasMultipleCalls) && panelMode != CallPanelMode.KEYPAD) {
            if (secondaryCall != null) {
                val secStatusColor = when (secondaryCall.state) {
                    CallState.ON_HOLD -> palette.holdAccent
                    CallState.ACTIVE -> ViceColors.AnswerCallGreen
                    else -> ViceColors.SunsetPeach
                }
                val secStatus = when (secondaryCall.state) {
                    CallState.ON_HOLD -> "On hold"
                    CallState.ACTIVE -> "Active"
                    CallState.DIALING, CallState.CONNECTING -> "Calling"
                    else -> secondaryCall.state.name.lowercase().replaceFirstChar { it.uppercase() }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .then(
                            if (call.capabilities.canSwap && !isDisconnecting) {
                                Modifier.clickable(role = Role.Button, onClick = onSwapCalls)
                            } else Modifier
                        )
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(secStatusColor)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "$secStatus · ${secondaryCall.displayName.ifBlank { secondaryCall.number }}",
                            fontFamily = NeutralSansFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (call.capabilities.canSwap) {
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Switch",
                            fontFamily = NeutralSansFamily,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accentPrimary
                        )
                    }
                }
            }
            if (hasMultipleCalls && (call.capabilities.canSwap || call.capabilities.canMerge)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (call.capabilities.canSwap) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable(enabled = !isDisconnecting, role = Role.Button, onClick = onSwapCalls),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LineIcon(R.drawable.ic_line_call_swap, contentDescription = null, tint = inkPrimary, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Swap calls", fontFamily = NeutralSansFamily, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = inkPrimary)
                        }
                    }
                    if (call.capabilities.canMerge) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable(enabled = !isDisconnecting, role = Role.Button, onClick = onMergeCalls),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LineIcon(R.drawable.ic_line_call_merge, contentDescription = null, tint = inkPrimary, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Merge", fontFamily = NeutralSansFamily, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = inkPrimary)
                        }
                    }
                }
            }
        }
        if (call.conferenceParticipants.isNotEmpty() && panelMode != CallPanelMode.KEYPAD) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(enabled = !isDisconnecting, role = Role.Button, onClick = onManageConference)
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LineIcon(R.drawable.ic_line_person, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(7.dp))
                Text(
                    text = "Manage conference (${call.conferenceParticipants.size})",
                    fontFamily = NeutralSansFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = inkPrimary
                )
            }
        }
        if ((secondaryCall != null || hasMultipleCalls || call.conferenceParticipants.isNotEmpty()) && panelMode != CallPanelMode.KEYPAD) {
            HorizonDivider(color = inkPrimary)
        }

        if (panelMode == CallPanelMode.KEYPAD) {
            // In-Call Horizon DTMF Keypad (open typographic numerals with soft press feedback, 0dp shift)
            val dtmfScroll = rememberScrollState()
            LaunchedEffect(dtmfDigits) {
                if (dtmfDigits.isNotEmpty()) dtmfScroll.scrollTo(dtmfScroll.maxValue)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 312.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(dtmfScroll)
                            .testTag("in_call_dtmf_display"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = dtmfDigits.ifBlank { "Keypad" },
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = if (dtmfDigits.isBlank()) NeutralSansFamily else EditorialSerifFamily,
                                fontSize = 20.sp,
                                lineHeight = 24.sp,
                                fontFeatureSettings = "tnum",
                                platformStyle = AuraPlatformTextStyle
                            ),
                            color = if (dtmfDigits.isBlank()) inkSecondary else inkPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    TextButton(onClick = onToggleKeypad) {
                        Text("Hide", fontFamily = NeutralSansFamily, color = palette.accentPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
                HorizonDivider(color = inkPrimary, modifier = Modifier.padding(bottom = 4.dp))

                DIALPAD_KEYS.forEachIndexed { rowIndex, row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        row.forEach { key ->
                            val desc = if (key.letters.isNotBlank()) "${key.digit}, ${key.letters}" else "${key.digit}"
                            val dtmfTag = when (key.digit) {
                                '*' -> "in_call_dtmf_star"
                                '#' -> "in_call_dtmf_hash"
                                else -> "in_call_dtmf_${key.digit}"
                            }
                            val keyInteraction = remember { MutableInteractionSource() }
                            val keyPressed by keyInteraction.collectIsPressedAsState()
                            val keyBg by animateColorAsState(
                                targetValue = if (keyPressed) inkPrimary.copy(alpha = 0.14f) else Color.Transparent,
                                animationSpec = tween(durationMillis = if (reducedMotion) 1 else 90),
                                label = "DtmfHorizonPress"
                            )
                            val keyScale by animateFloatAsState(
                                targetValue = if (keyPressed && !reducedMotion) 0.94f else 1f,
                                animationSpec = tween(durationMillis = if (reducedMotion) 1 else 80),
                                label = "DtmfHorizonScale"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag(dtmfTag)
                                    .graphicsLayer {
                                        scaleX = keyScale
                                        scaleY = keyScale
                                    }
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(keyBg)
                                    .pointerInput(key.digit, call.id, call.state) {
                                        detectTapGestures(
                                            onPress = {
                                                if (!call.state.isActive) return@detectTapGestures
                                                if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                val press = androidx.compose.foundation.interaction.PressInteraction.Press(it)
                                                keyInteraction.tryEmit(press)
                                                onDtmfPress(key.digit)
                                                try {
                                                    tryAwaitRelease()
                                                } finally {
                                                    keyInteraction.tryEmit(androidx.compose.foundation.interaction.PressInteraction.Release(press))
                                                    onDtmfRelease(key.digit)
                                                }
                                            }
                                        )
                                    }
                                    .semantics {
                                        contentDescription = desc
                                        role = Role.Button
                                        onClick {
                                            if (call.state.isActive) {
                                                onDtmfPress(key.digit)
                                                onDtmfRelease(key.digit)
                                            }
                                            true
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = key.digit.toString(),
                                        style = androidx.compose.ui.text.TextStyle(
                                            fontFamily = EditorialSerifFamily,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 24.sp,
                                            lineHeight = 26.sp,
                                            fontFeatureSettings = "tnum",
                                            platformStyle = AuraPlatformTextStyle
                                        ),
                                        color = inkPrimary,
                                        maxLines = 1
                                    )
                                    Box(modifier = Modifier.height(11.dp), contentAlignment = Alignment.Center) {
                                        if (key.letters.isNotBlank()) {
                                            Text(
                                                text = key.letters,
                                                fontFamily = NeutralSansFamily,
                                                fontSize = 9.sp,
                                                lineHeight = 11.sp,
                                                letterSpacing = 0.8.sp,
                                                color = inkSecondary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (rowIndex < DIALPAD_KEYS.lastIndex) {
                        HorizonDivider(color = inkPrimary, modifier = Modifier.alpha(0.45f))
                    }
                }
            }
        } else {
            // Primary Horizon Row: Speaker — Mute — Hold — Add call (unboxed icons & crisp labels)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HorizonControlItem(
                    iconRes = speakerIconRes,
                    label = speakerLabel,
                    selected = speakerSelected,
                    enabled = canSwitchAudio,
                    palette = palette,
                    accentTint = if (audioRoute == AudioRoute.BLUETOOTH) palette.bluetoothAccent else palette.speakerAccent,
                    stateDesc = audioRoute.displayName,
                    onClick = onSpeakerClick,
                    modifier = Modifier.weight(1f).testTag("call_control_speaker")
                )
                HorizonControlItem(
                    iconRes = if (isMuted) R.drawable.ic_line_mic_off else R.drawable.ic_line_mic,
                    label = if (isMutePending) "Updating…" else if (isMuted) "Unmute" else "Mute",
                    selected = isMuted,
                    enabled = canToggleMute,
                    palette = palette,
                    accentTint = palette.muteAccent,
                    stateDesc = if (isMuted) "Muted" else "Unmuted",
                    onClick = onMuteToggle,
                    modifier = Modifier.weight(1f).testTag("call_control_mute")
                )
                HorizonControlItem(
                    iconRes = if (isOnHold) R.drawable.ic_line_resume else R.drawable.ic_line_hold,
                    label = when {
                        isHoldPending && isOnHold -> "Resuming…"
                        isHoldPending -> "Holding…"
                        isOnHold -> "Resume"
                        else -> "Hold"
                    },
                    selected = isOnHold,
                    enabled = canToggleHold,
                    palette = palette,
                    accentTint = palette.holdAccent,
                    stateDesc = if (isOnHold) "On hold" else "Active",
                    onClick = onHoldToggle,
                    modifier = Modifier.weight(1f).testTag("call_control_hold")
                )
                HorizonControlItem(
                    iconRes = R.drawable.ic_line_add,
                    label = "Add call",
                    selected = false,
                    enabled = !isDisconnecting && isConnectedOrHeld,
                    palette = palette,
                    onClick = onAddCall,
                    modifier = Modifier.weight(1f).testTag("call_control_add")
                )
            }

            // Expanded Horizon Shelf: open borderless extension (keeps End call pinned identically below)
            AnimatedVisibility(
                visible = panelMode == CallPanelMode.EXPANDED,
                enter = if (reducedMotion) fadeIn(tween(1)) else {
                    fadeIn(tween(190)) + expandVertically(animationSpec = tween(230, easing = FastOutSlowInEasing))
                },
                exit = if (reducedMotion) fadeOut(tween(1)) else {
                    fadeOut(tween(140)) + shrinkVertically(animationSpec = tween(190, easing = FastOutSlowInEasing))
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizonDivider(color = inkPrimary, modifier = Modifier.padding(vertical = 2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        HorizonControlItem(
                            iconRes = R.drawable.ic_line_person,
                            label = "Contact",
                            selected = false,
                            enabled = call.number.isNotBlank(),
                            palette = palette,
                            compact = true,
                            onClick = onOpenContact,
                            modifier = Modifier.weight(1f)
                        )
                        HorizonControlItem(
                            iconRes = R.drawable.ic_line_video,
                            label = "Video call",
                            selected = false,
                            enabled = call.capabilities.supportsVideo && isConnectedOrHeld,
                            palette = palette,
                            compact = true,
                            onClick = onVideoCall,
                            modifier = Modifier.weight(1f)
                        )
                        HorizonControlItem(
                            iconRes = R.drawable.ic_line_note,
                            label = "Note",
                            selected = false,
                            enabled = call.number.isNotBlank(),
                            palette = palette,
                            compact = true,
                            onClick = onOpenNote,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        HorizonControlItem(
                            iconRes = R.drawable.ic_line_record,
                            label = "Record",
                            selected = false,
                            enabled = false,
                            palette = palette,
                            compact = true,
                            stateDesc = "Unavailable on this device",
                            onClick = {},
                            modifier = Modifier.weight(1f)
                        )
                        HorizonControlItem(
                            iconRes = R.drawable.ic_line_block,
                            label = "Block",
                            selected = false,
                            enabled = call.number.isNotBlank(),
                            palette = palette,
                            accentTint = ViceColors.EndCallRed,
                            forceAccentIcon = true,
                            compact = true,
                            onClick = onOpenBlock,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Bottom Signature Communication Row: Unboxed Keypad — Proportioned Crimson End call — Unboxed More
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val keypadActive = panelMode == CallPanelMode.KEYPAD
            val keypadEnabled = call.state.isActive
            val keypadInteraction = remember { MutableInteractionSource() }
            val keypadTint by animateColorAsState(
                targetValue = when {
                    keypadActive -> palette.accentPrimary
                    keypadEnabled -> inkPrimary
                    else -> palette.inkDisabled
                },
                animationSpec = tween(if (reducedMotion) 1 else 160),
                label = "HorizonKeypadTint"
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp)
                    .tactilePressScale(keypadInteraction, reducedMotion, pressedScale = 0.92f)
                    .clickable(
                        enabled = keypadEnabled,
                        interactionSource = keypadInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onToggleKeypad
                    )
                    .semantics {
                        contentDescription = "Keypad"
                        if (keypadActive) stateDescription = "Selected"
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                DotGridKeypadIcon(
                    color = keypadTint,
                    size = 20.dp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Keypad",
                    fontFamily = NeutralSansFamily,
                    fontSize = 11.sp,
                    fontWeight = if (keypadActive) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (keypadActive) palette.accentPrimary else if (keypadEnabled) inkSecondary else palette.inkDisabled,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .width(14.dp)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(if (keypadActive) palette.accentPrimary else Color.Transparent)
                )
            }

            // Signature End Call pill: proportioned focal reach (not an oversized slab)
            val endDesc = stringResource(R.string.action_end_call)
            val endInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .width(164.dp)
                    .height(50.dp)
                    .tactilePressScale(endInteraction, reducedMotion, pressedScale = 0.95f)
                    .clip(CircleShape)
                    .background(endCallGradient)
                    .clickable(
                        interactionSource = endInteraction,
                        indication = null,
                        onClick = {
                            if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onEndCall()
                        }
                    )
                    .semantics {
                        contentDescription = endDesc
                        role = Role.Button
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    LineIcon(
                        iconRes = R.drawable.ic_line_call_end_filled,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isDisconnectPending || isDisconnecting) "Ending…" else "End call",
                        fontFamily = NeutralSansFamily,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.15.sp,
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }

            val expanded = panelMode == CallPanelMode.EXPANDED
            val moreTint by animateColorAsState(
                targetValue = if (expanded) palette.accentPrimary else inkPrimary,
                animationSpec = tween(if (reducedMotion) 1 else 160),
                label = "HorizonMoreTint"
            )
            val moreInteraction = remember { MutableInteractionSource() }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp)
                    .tactilePressScale(moreInteraction, reducedMotion, pressedScale = 0.92f)
                    .clickable(
                        interactionSource = moreInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onToggleExpand
                    )
                    .semantics {
                        contentDescription = if (expanded) "Collapse call controls" else "More call controls"
                        if (expanded) stateDescription = "Expanded"
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                LineIcon(
                    iconRes = if (expanded) R.drawable.ic_line_close else R.drawable.ic_line_more_horiz,
                    contentDescription = null,
                    tint = moreTint,
                    modifier = Modifier.size(21.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (expanded) "Less" else "More",
                    fontFamily = NeutralSansFamily,
                    fontSize = 11.sp,
                    fontWeight = if (expanded) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (expanded) palette.accentPrimary else inkSecondary,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .width(14.dp)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(if (expanded) palette.accentPrimary else Color.Transparent)
                )
            }
        }
    }
}

@Composable
private fun HorizonControlItem(
    @DrawableRes iconRes: Int,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    palette: CallControlPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentTint: Color = palette.accentPrimary,
    forceAccentIcon: Boolean = false,
    quiet: Boolean = false,
    compact: Boolean = false,
    stateDesc: String? = null
) {
    val reducedMotion = com.aura.phone.core.designsystem.theme.LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val iconWash by animateColorAsState(
        targetValue = when {
            !enabled -> Color.Transparent
            selected -> accentTint.copy(alpha = 0.16f)
            pressed -> palette.inkPrimary.copy(alpha = 0.10f)
            else -> Color.Transparent
        },
        animationSpec = tween(if (reducedMotion) 1 else 140),
        label = "HorizonIconWash"
    )
    val iconFgColor by animateColorAsState(
        targetValue = when {
            !enabled -> palette.inkDisabled
            selected || forceAccentIcon -> accentTint
            quiet -> palette.inkSecondary
            else -> palette.inkPrimary
        },
        animationSpec = tween(if (reducedMotion) 1 else 140),
        label = "HorizonIconFg"
    )
    val labelFgColor by animateColorAsState(
        targetValue = when {
            !enabled -> palette.inkDisabled
            selected -> palette.inkPrimary
            forceAccentIcon -> accentTint
            else -> palette.inkSecondary
        },
        animationSpec = tween(if (reducedMotion) 1 else 140),
        label = "HorizonLabelFg"
    )

    val density = LocalDensity.current
    val labelSizeSp = if (density.fontScale > 1.15f) 10.5.sp else 11.5.sp

    Column(
        modifier = modifier
            .heightIn(min = if (compact) 52.dp else 64.dp)
            .tactilePressScale(interactionSource, reducedMotion, pressedScale = 0.94f)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                if (stateDesc != null) stateDescription = stateDesc
            }
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 34.dp else 38.dp)
                .clip(CircleShape)
                .background(iconWash),
            contentAlignment = Alignment.Center
        ) {
            LineIcon(
                iconRes = iconRes,
                contentDescription = null,
                tint = iconFgColor,
                modifier = Modifier.size(if (compact) 20.dp else 22.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            fontFamily = NeutralSansFamily,
            fontSize = labelSizeSp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            letterSpacing = 0.sp,
            color = labelFgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .width(16.dp)
                .height(2.dp)
                .clip(CircleShape)
                .background(if (selected && enabled) accentTint else Color.Transparent)
        )
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
private fun PostCallControlPanel(
    hasNumber: Boolean,
    isContactSaved: Boolean,
    contactResolutionState: ContactResolutionState? = null,
    isLightSurface: Boolean = false,
    palette: CallControlPalette = CallControlPalette.Default,
    onCallBack: () -> Unit,
    onMessage: () -> Unit,
    onOpenContact: () -> Unit,
    onOpenNote: () -> Unit,
    onOpenReminder: () -> Unit,
    onClose: () -> Unit,
    onAnyInteraction: () -> Unit = {}
) {
    val reducedMotion = com.aura.phone.core.designsystem.theme.LocalReducedMotion.current
    val callBackGradient = remember {
        Brush.horizontalGradient(
            listOf(Color(0xFF1A965F), Color(0xFF23B172))
        )
    }

    val effectiveSaved = isContactSaved || contactResolutionState == ContactResolutionState.SAVED_CONTACT
    val contactTileIconRes = when {
        effectiveSaved -> R.drawable.ic_line_person
        contactResolutionState == ContactResolutionState.UNSAVED_NUMBER -> R.drawable.ic_line_person_add
        contactResolutionState == null -> R.drawable.ic_line_person_add
        else -> R.drawable.ic_line_person
    }
    val contactTileLabel = when {
        effectiveSaved -> "Contact"
        contactResolutionState == ContactResolutionState.UNSAVED_NUMBER -> "Add contact"
        contactResolutionState == null -> "Add contact"
        else -> "Contact"
    }
    val contactTileEnabled = when {
        !hasNumber -> false
        effectiveSaved -> true
        contactResolutionState == ContactResolutionState.UNSAVED_NUMBER -> true
        contactResolutionState == null -> true
        else -> false
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizonScrimBackdrop(palette.panelBg)
            .navigationBarsPadding()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.pressed }) {
                            onAnyInteraction()
                        }
                    }
                }
            }
            .padding(horizontal = 24.dp)
            .padding(top = 14.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Primary Action: Centered Emerald-Mint Call back pill
        val callBackInteraction = remember { MutableInteractionSource() }
        Row(
            modifier = Modifier
                .widthIn(min = 196.dp, max = 236.dp)
                .height(50.dp)
                .tactilePressScale(callBackInteraction, reducedMotion, pressedScale = 0.96f)
                .clip(CircleShape)
                .background(if (hasNumber) callBackGradient else Brush.horizontalGradient(listOf(palette.chipDisabledBg.copy(alpha = 0.45f), palette.chipDisabledBg.copy(alpha = 0.45f))))
                .clickable(
                    enabled = hasNumber,
                    interactionSource = callBackInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onCallBack
                )
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LineIcon(
                iconRes = R.drawable.ic_line_call,
                contentDescription = null,
                tint = if (hasNumber) Color.White else palette.inkDisabled,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Call back",
                fontFamily = NeutralSansFamily,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (hasNumber) Color.White else palette.inkDisabled,
                maxLines = 1
            )
        }

        // Secondary Communication Row: Message | Contact (or Add contact) with locked bounds
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HorizonControlItem(
                iconRes = R.drawable.ic_line_message,
                label = "Message",
                selected = false,
                enabled = hasNumber,
                palette = palette,
                compact = true,
                onClick = onMessage,
                modifier = Modifier.weight(1f)
            )
            HorizonControlItem(
                iconRes = contactTileIconRes,
                label = contactTileLabel,
                selected = false,
                enabled = contactTileEnabled,
                palette = palette,
                compact = true,
                onClick = onOpenContact,
                modifier = Modifier.weight(1f)
            )
        }

        HorizonDivider(color = palette.inkPrimary)

        // Understated Follow-up Utilities: Note | Remind me
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HorizonControlItem(
                iconRes = R.drawable.ic_line_note,
                label = "Note",
                selected = false,
                enabled = hasNumber,
                palette = palette,
                quiet = true,
                compact = true,
                onClick = onOpenNote,
                modifier = Modifier.weight(1f)
            )
            HorizonControlItem(
                iconRes = R.drawable.ic_line_reminder,
                label = "Remind me",
                selected = false,
                enabled = hasNumber,
                palette = palette,
                quiet = true,
                compact = true,
                onClick = onOpenReminder,
                modifier = Modifier.weight(1f)
            )
        }

        // Minimal centered Close dismissal (never full-width)
        val closeInteraction = remember { MutableInteractionSource() }
        val closePressed by closeInteraction.collectIsPressedAsState()
        Box(
            modifier = Modifier
                .widthIn(min = 112.dp)
                .height(48.dp)
                .clip(CircleShape)
                .background(if (closePressed) palette.inkPrimary.copy(alpha = 0.08f) else Color.Transparent)
                .clickable(
                    interactionSource = closeInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onClose
                )
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Close",
                fontFamily = NeutralSansFamily,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = palette.inkSecondary
            )
        }
    }
}
