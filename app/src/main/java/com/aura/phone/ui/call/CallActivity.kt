package com.aura.phone.ui.call

import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.ContactsContract
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aura.phone.AuraApplication
import com.aura.phone.core.contacts.ContactResolutionState
import com.aura.phone.core.designsystem.components.SimSelectionDialog
import com.aura.phone.core.designsystem.components.prewarmPosterImage
import com.aura.phone.core.designsystem.theme.AuraMidnight
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.model.CallState
import com.aura.phone.core.notification.CallNotificationManager
import com.aura.phone.core.telecom.AndroidPresentationSurfaceAdapter
import com.aura.phone.core.telecom.IncomingUiVisibility
import com.aura.phone.core.telecom.IntentValidationResult
import com.aura.phone.core.telecom.PhoneNumberSanitizer
import kotlinx.coroutines.delay

class CallActivity : ComponentActivity() {

    companion object {
        const val EXTRA_CALL_ID = "extra_call_id"
        const val EXTRA_OUTGOING_NUMBER = "extra_outgoing_number"
        const val EXTRA_GENERATION = "extra_presentation_generation"
    }

    private val app: AuraApplication
        get() = application as AuraApplication

    private val callViewModel: CallViewModel by viewModels {
        CallViewModel.Factory(app)
    }

    private var pendingAnswerCallId by mutableStateOf<String?>(null)
    private var lockRefreshTrigger by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (app.presentationSurfaceAdapter as? AndroidPresentationSurfaceAdapter)?.attachCallActivity(this)
        syncCoordinatorDeviceState()
        if (handleCallIntent(intent, finishIfStale = true)) {
            return
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        applyCallWindowFlags(keepScreenOn = true)

        setContent {
            val uiState by callViewModel.uiState.collectAsState()
            val appSettings = uiState.appSettings
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }

            AuraTheme(
                reducedMotion = appSettings.reducedMotion
            ) {
                val sessionState = uiState.sessionState
                val activeCall = uiState.activeCall
                val postCallSnapshot = uiState.postCallSnapshot

                val keyguardManager = remember { getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager }
                var isLocked by remember { mutableStateOf(keyguardManager?.isKeyguardLocked == true) }
                val lifecycleOwner = LocalLifecycleOwner.current

                LaunchedEffect(lockRefreshTrigger) {
                    isLocked = keyguardManager?.isKeyguardLocked == true
                }
                DisposableEffect(lifecycleOwner, keyguardManager) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                            isLocked = keyguardManager?.isKeyguardLocked == true
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                // Defensive fallback for Notification ACTION_ANSWER delivered via CallActivity intent
                LaunchedEffect(pendingAnswerCallId, sessionState.calls) {
                    val targetId = pendingAnswerCallId ?: return@LaunchedEffect
                    val ringingCall = sessionState.calls.firstOrNull { it.id == targetId && it.state.isRinging }
                    if (ringingCall != null) {
                        callViewModel.onIntent(CallUiIntent.Answer(targetId))
                        pendingAnswerCallId = null
                    } else if (sessionState.calls.any { it.id == targetId && !it.state.isRinging }) {
                        pendingAnswerCallId = null
                    }
                }

                // Announce caller via TTS if enabled and incoming call is ringing
                LaunchedEffect(activeCall?.id, activeCall?.state, activeCall?.displayName, appSettings.announceCallerTTS) {
                    if (activeCall != null && activeCall.state == CallState.RINGING_INCOMING && appSettings.announceCallerTTS) {
                        val nameOrNumber = activeCall.displayName.ifBlank { activeCall.number }
                        app.ttsAnnouncer.announceCaller(nameOrNumber)
                    } else {
                        app.ttsAnnouncer.stop()
                    }
                }

                // Prewarm poster photo bitmap into Coil cache as soon as poster resolves
                LaunchedEffect(uiState.resolvedPoster?.id, uiState.resolvedPoster?.revision) {
                    prewarmPosterImage(this@CallActivity, uiState.resolvedPoster)
                }

                // Keep screen awake during live call states (proximity owned by AuraInCallService)
                SideEffect {
                    val liveCall = activeCall != null && !activeCall.state.isTerminated
                    applyCallWindowFlags(keepScreenOn = liveCall)
                }

                // Handle disconnection & cold-start Telecom attach grace window
                LaunchedEffect(
                    activeCall,
                    postCallSnapshot?.id,
                    isLocked,
                    uiState.hasAttachedCall,
                    appSettings.showPostCallScreen
                ) {
                    val hasAnyLiveCall = sessionState.calls.any { !it.state.isTerminated }
                    if (!hasAnyLiveCall && !uiState.hasAttachedCall && postCallSnapshot == null) {
                        delay(1500L)
                        val latest = callViewModel.uiState.value
                        if (latest.sessionState.calls.none { !it.state.isTerminated } &&
                            !latest.hasAttachedCall &&
                            latest.postCallSnapshot == null &&
                            !isFinishing && !isDestroyed
                        ) {
                            finish()
                        }
                        return@LaunchedEffect
                    }

                    if (!hasAnyLiveCall && postCallSnapshot != null) {
                        val duration = uiState.frozenDurationSeconds ?: postCallSnapshot.finalDurationSeconds ?: 0L
                        val wasConnected = duration > 0L || postCallSnapshot.connectTimeMillis > 0L
                        val wasMissedOrUnanswered = postCallSnapshot.isIncoming && !wasConnected
                        if (isLocked || wasMissedOrUnanswered || !appSettings.showPostCallScreen) {
                            callViewModel.onIntent(CallUiIntent.NotifyPostCallVisible(postCallSnapshot.id, isAutoDismissEligible = false))
                            delay(if (wasMissedOrUnanswered) 800L else 450L)
                            val stillNoLiveCall = callViewModel.uiState.value.sessionState.calls.none { !it.state.isTerminated }
                            if (!isFinishing && !isDestroyed && stillNoLiveCall) finish()
                        } else {
                            // Unlocked Post-Call UI: start single 3000ms auto-dismiss timer per completed call ID
                            callViewModel.onIntent(CallUiIntent.NotifyPostCallVisible(postCallSnapshot.id, isAutoDismissEligible = true))
                        }
                    }
                }

                // Subtle fade-out transition when ViewModel's 3000ms post-call auto-dismiss fires
                var isAutoClosingPostCall by remember(postCallSnapshot?.id) { mutableStateOf(false) }
                val postCallDismissTarget = uiState.postCallDismissCallId
                LaunchedEffect(postCallDismissTarget, sessionState.calls) {
                    val targetId = postCallDismissTarget ?: return@LaunchedEffect
                    val hasAnyLiveCall = sessionState.calls.any { !it.state.isTerminated }
                    if (!hasAnyLiveCall && postCallSnapshot?.id == targetId) {
                        isAutoClosingPostCall = true
                        delay(if (appSettings.reducedMotion) 1L else 140L)
                        val stillNoLiveCall = callViewModel.uiState.value.sessionState.calls.none { !it.state.isTerminated }
                        if (stillNoLiveCall) {
                            callViewModel.onIntent(CallUiIntent.ClearPostCall)
                            if (!isFinishing && !isDestroyed) finish()
                        } else {
                            isAutoClosingPostCall = false
                        }
                    }
                }

                val surfaceAlpha by animateFloatAsState(
                    targetValue = if (isAutoClosingPostCall) 0f else 1f,
                    animationSpec = tween(durationMillis = if (appSettings.reducedMotion) 1 else 140),
                    label = "PostCallAutoDismissFade"
                )

                BackHandler {
                    if (activeCall != null && !activeCall.state.isTerminated) {
                        val minimized = app.callPresentationCoordinator.requestMinimizeCallScreen(activeCall.id)
                        if (!minimized && !activeCall.state.isRinging) {
                            moveTaskToBack(true)
                        }
                    } else {
                        callViewModel.onIntent(CallUiIntent.ClearPostCall)
                        if (!isFinishing && !isDestroyed) finish()
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = surfaceAlpha },
                    color = AuraMidnight
                ) {
                    if (activeCall != null && activeCall.state != CallState.DISCONNECTED) {
                        key(activeCall.id) {
                            val noteKey = remember(activeCall.number) { app.callExtrasRepository.normalizeKey(activeCall.number) }
                            val existingNote = uiState.notesMap[noteKey]?.text
                                ?: app.callExtrasRepository.getNoteForNumber(activeCall.number)?.text
                            UnifiedCallScreen(
                                call = activeCall,
                                themeId = appSettings.callScreenTheme,
                                customConfig = appSettings.customCallTheme,
                                poster = uiState.resolvedPoster,
                                posterResolutionState = uiState.posterResolutionState,
                                photoUri = uiState.resolvedPhotoUri,
                                useContactPhoto = appSettings.useContactPhotoInCall,
                                useDotMatrixAvatars = appSettings.dotMatrixAvatars,
                                frozenDurationSeconds = uiState.frozenDurationSeconds,
                                isMuted = sessionState.isMuted,
                                audioRoute = sessionState.audioRoute,
                                availableAudioRoutes = sessionState.availableAudioRoutes,
                                bluetoothDeviceName = sessionState.bluetoothDeviceName,
                                hasMultipleCalls = sessionState.calls.count { !it.state.isTerminated } > 1,
                                secondaryCall = uiState.secondaryCall,
                                availableEndpoints = sessionState.availableEndpoints,
                                activeEndpointId = sessionState.activeEndpointId,
                                pendingOperations = uiState.pendingOperations,
                                activeError = uiState.activeError,
                                hasVoicemailConfigured = uiState.hasVoicemailConfigured,
                                isContactSaved = uiState.isContactSaved,
                                quickReplies = uiState.quickReplies,
                                existingNote = existingNote,
                                reducedMotion = appSettings.reducedMotion,
                                hapticEnabled = appSettings.hapticFeedback,
                                startIncomingRevealed = appSettings.simpleMode,
                                spamNotice = uiState.spamNotice,
                                onAnswer = { callViewModel.onIntent(CallUiIntent.Answer(activeCall.id)) },
                                onDecline = { callViewModel.onIntent(CallUiIntent.Decline(activeCall.id)) },
                                onSendToVoicemail = { callViewModel.onIntent(CallUiIntent.SendToVoicemail(activeCall.id)) },
                                onRejectWithMessage = { msg -> callViewModel.onIntent(CallUiIntent.RejectWithMessage(activeCall.id, msg)) },
                                onEndCall = { callViewModel.onIntent(CallUiIntent.EndCall(activeCall.id)) },
                                onMuteToggle = { callViewModel.onIntent(CallUiIntent.ToggleMute) },
                                onHoldToggle = { callViewModel.onIntent(CallUiIntent.ToggleHold(activeCall.id)) },
                                onAudioRouteSelect = { route -> callViewModel.onIntent(CallUiIntent.SelectAudioRoute(route)) },
                                onSelectAudioEndpoint = { ep -> callViewModel.onIntent(CallUiIntent.SelectAudioRoute(ep.route, ep.id)) },
                                onAddCall = {
                                    app.callPresentationCoordinator.requestMinimizeForAddCall(activeCall.id)
                                    val dialIntent = Intent(this@CallActivity, com.aura.phone.ui.MainActivity::class.java).apply {
                                        action = Intent.ACTION_DIAL
                                        putExtra(com.aura.phone.ui.MainActivity.EXTRA_ADD_CALL, true)
                                        addFlags(
                                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                                Intent.FLAG_ACTIVITY_CLEAR_TOP
                                        )
                                    }
                                    runCatching { startActivity(dialIntent) }.onFailure {
                                        app.callPresentationCoordinator.requestExpandMinimizedCall(activeCall.id)
                                    }
                                },
                                onSwapCalls = {
                                    app.callAudioFeedbackManager.playSwapHaptic(appSettings.hapticFeedback)
                                    callViewModel.onIntent(CallUiIntent.SwapCalls)
                                },
                                onMergeCalls = {
                                    app.callAudioFeedbackManager.playMergeHaptic(appSettings.hapticFeedback)
                                    callViewModel.onIntent(CallUiIntent.MergeCalls)
                                },
                                onSeparateConferenceParticipant = { childId ->
                                    callViewModel.onIntent(CallUiIntent.SeparateFromConference(childId))
                                },
                                onDisconnectConferenceParticipant = { childId ->
                                    callViewModel.onIntent(CallUiIntent.DisconnectConferenceChild(childId))
                                },
                                onVideoCall = { callViewModel.onIntent(CallUiIntent.UpgradeToVideo(activeCall.id)) },
                                onDtmfDigitPress = { digit -> callViewModel.onIntent(CallUiIntent.PlayDtmf(activeCall.id, digit)) },
                                onDtmfDigitRelease = { _ -> callViewModel.onIntent(CallUiIntent.StopDtmf(activeCall.id)) },
                                onOpenContact = {
                                    openContactOrInsert(
                                        context = this@CallActivity,
                                        number = activeCall.number,
                                        isSavedContact = uiState.isContactSaved,
                                        lookupUri = uiState.resolvedLookupUri ?: activeCall.contactLookupUri,
                                        lookupKey = uiState.resolvedLookupKey ?: activeCall.contactLookupKey
                                    )
                                },
                                onSaveNote = { noteText ->
                                    callViewModel.onIntent(CallUiIntent.SaveNote(activeCall.number, activeCall.displayName, noteText))
                                },
                                onBlockCaller = {
                                    callViewModel.onIntent(CallUiIntent.BlockCaller(activeCall.number))
                                },
                                onDismissError = { callViewModel.onIntent(CallUiIntent.DismissError) },
                                onPosterRenderFailed = { callViewModel.onIntent(CallUiIntent.PosterRenderFailed(activeCall.id)) }
                            )

                            if (activeCall.needsAccountSelection) {
                                val accounts = remember(activeCall.id, activeCall.needsAccountSelection) {
                                    app.telecomController.accountsForCall(activeCall.id)
                                        .ifEmpty { app.telecomController.getAvailablePhoneAccounts() }
                                }
                                SimSelectionDialog(
                                    accounts = accounts,
                                    currentDefaultSimId = appSettings.defaultSimId,
                                    subtitle = activeCall.displayName.takeIf { it.isNotBlank() },
                                    hapticEnabled = appSettings.hapticFeedback,
                                    allowDismissOnClickOutside = false,
                                    onSelectSim = { account, useAsDefault ->
                                        callViewModel.onIntent(CallUiIntent.SelectAccount(activeCall.id, account, useAsDefault))
                                    },
                                    onDismiss = { callViewModel.onIntent(CallUiIntent.EndCall(activeCall.id)) }
                                )
                            }
                        }
                    } else if (!isLocked && postCallSnapshot != null) {
                        val endedCall = remember(postCallSnapshot) {
                            postCallSnapshot.copy(state = CallState.DISCONNECTED)
                        }
                        val endedNoteKey = remember(endedCall.number) { app.callExtrasRepository.normalizeKey(endedCall.number) }
                        val existingNote = uiState.notesMap[endedNoteKey]?.text
                            ?: app.callExtrasRepository.getNoteForNumber(endedCall.number)?.text
                        UnifiedCallScreen(
                            call = endedCall,
                            themeId = appSettings.callScreenTheme,
                            customConfig = appSettings.customCallTheme,
                            poster = uiState.resolvedPoster,
                            posterResolutionState = uiState.posterResolutionState,
                            photoUri = uiState.resolvedPhotoUri,
                            useContactPhoto = appSettings.useContactPhotoInCall,
                            useDotMatrixAvatars = appSettings.dotMatrixAvatars,
                            frozenDurationSeconds = endedCall.finalDurationSeconds ?: uiState.frozenDurationSeconds,
                            isContactSaved = uiState.completedCallSnapshot?.isSavedContact ?: uiState.isContactSaved,
                            contactResolutionState = uiState.completedCallSnapshot?.contactResolutionState ?: uiState.contactResolutionState,
                            existingNote = existingNote,
                            activeError = uiState.activeError,
                            reducedMotion = appSettings.reducedMotion,
                            hapticEnabled = appSettings.hapticFeedback,
                            onAnswer = {},
                            onDecline = {},
                            onEndCall = {
                                callViewModel.onIntent(CallUiIntent.ClearPostCall)
                                if (!isFinishing && !isDestroyed) finish()
                            },
                            onMuteToggle = {},
                            onHoldToggle = {},
                            onAudioRouteSelect = {},
                            onDtmfDigitPress = {},
                            onDtmfDigitRelease = {},
                            onCallBack = {
                                callViewModel.onIntent(CallUiIntent.PostCallUserInteraction(endedCall.id))
                                callViewModel.onIntent(CallUiIntent.CallBack(endedCall.number))
                            },
                            onMessage = {
                                callViewModel.onIntent(CallUiIntent.PostCallUserInteraction(endedCall.id))
                                if (endedCall.number.isNotBlank()) {
                                    val smsIntent = Intent(Intent.ACTION_VIEW, PhoneNumberSanitizer.buildSmsUri(endedCall.number)).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    runCatching { startActivity(smsIntent) }
                                }
                                callViewModel.onIntent(CallUiIntent.ClearPostCall)
                                if (!isFinishing && !isDestroyed) finish()
                            },
                            onOpenContact = {
                                callViewModel.onIntent(CallUiIntent.PostCallUserInteraction(endedCall.id))
                                openContactOrInsert(
                                    context = this@CallActivity,
                                    number = endedCall.number,
                                    isSavedContact = uiState.completedCallSnapshot?.isSavedContact ?: uiState.isContactSaved,
                                    lookupUri = uiState.completedCallSnapshot?.lookupUri ?: uiState.resolvedLookupUri ?: endedCall.contactLookupUri,
                                    lookupKey = uiState.completedCallSnapshot?.lookupKey ?: uiState.resolvedLookupKey ?: endedCall.contactLookupKey
                                )
                            },
                            onPosterRenderFailed = { callViewModel.onIntent(CallUiIntent.PosterRenderFailed(endedCall.id)) },
                            onSaveNote = { noteText ->
                                callViewModel.onIntent(CallUiIntent.PostCallUserInteraction(endedCall.id))
                                callViewModel.onIntent(CallUiIntent.SaveNote(endedCall.number, endedCall.displayName, noteText))
                            },
                            onScheduleReminder = { minutes, note ->
                                callViewModel.onIntent(CallUiIntent.PostCallUserInteraction(endedCall.id))
                                callViewModel.onIntent(
                                    CallUiIntent.ScheduleReminder(endedCall.number, endedCall.displayName, minutes, note)
                                )
                            },
                            onDismissError = { callViewModel.onIntent(CallUiIntent.DismissError) },
                            onClosePostCall = {
                                callViewModel.onIntent(CallUiIntent.ClearPostCall)
                                if (!isFinishing && !isDestroyed) finish()
                            },
                            onPostCallInteraction = {
                                callViewModel.onIntent(CallUiIntent.PostCallUserInteraction(endedCall.id))
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        syncCoordinatorDeviceState()
        applyCallWindowFlags(keepScreenOn = true)
        handleCallIntent(intent, finishIfStale = false)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            lockRefreshTrigger++
            syncCoordinatorDeviceState()
        }
    }

    /** Returns true if caller should abort setup (stale launch finished). */
    private fun handleCallIntent(intent: Intent, finishIfStale: Boolean): Boolean {
        val id = intent.getStringExtra(EXTRA_CALL_ID)
        val gen = intent.getLongExtra(EXTRA_GENERATION, 0L)
        if (intent.action == CallNotificationManager.ACTION_SHOW_INCOMING_CALL && !id.isNullOrBlank()) {
            val validation = app.callPresentationCoordinator.onCallActivityCreated(id, gen)
            if (validation == IntentValidationResult.STALE_REJECTED) {
                if (finishIfStale && !isFinishing) finish()
                return finishIfStale
            }
        } else {
            val validation = app.callPresentationCoordinator.onCallActivityCreated(id, gen)
            if (validation == IntentValidationResult.STALE_REJECTED && finishIfStale) {
                if (!isFinishing) finish()
                return true
            }
        }

        if (!id.isNullOrBlank()) {
            callViewModel.prepareForNewIncomingCallIntent(id)
        }
        lockRefreshTrigger++
        if (intent.action != CallNotificationManager.ACTION_ANSWER) return false
        intent.action = null
        val answerCallId = id ?: return false
        if (app.callRegistry.sessionState.value.calls.any { it.id == answerCallId && it.state.isRinging }) {
            callViewModel.onIntent(CallUiIntent.Answer(answerCallId))
            pendingAnswerCallId = null
        } else {
            pendingAnswerCallId = answerCallId
        }
        return false
    }

    private fun syncCoordinatorDeviceState() {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val locked = km?.isKeyguardLocked == true || km?.isDeviceLocked == true
        val interactive = pm?.isInteractive != false
        app.callPresentationCoordinator.onDeviceStateChanged(locked, interactive)
    }

    private fun currentVisibleCallId(): String? =
        callViewModel.uiState.value.activeCall?.id
            ?: app.callRegistry.sessionState.value.foregroundCall?.id
            ?: intent?.getStringExtra(EXTRA_CALL_ID)

    private fun applyCallWindowFlags(keepScreenOn: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            window.addFlags(WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        if (keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun onStart() {
        super.onStart()
        (app.presentationSurfaceAdapter as? AndroidPresentationSurfaceAdapter)?.attachCallActivity(this)
        syncCoordinatorDeviceState()
        IncomingUiVisibility.setCallActivityVisible(true)
        app.callPresentationCoordinator.onCallActivityVisibilityChanged(
            visible = true,
            callId = currentVisibleCallId()
        )
    }

    override fun onResume() {
        super.onResume()
        com.aura.phone.core.notification.FloatingCallBubbleService.resetHiddenForCall()
        syncCoordinatorDeviceState()
        IncomingUiVisibility.setCallActivityVisible(true)
        app.callPresentationCoordinator.onCallActivityVisibilityChanged(
            visible = true,
            callId = currentVisibleCallId()
        )
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            IncomingUiVisibility.setCallActivityVisible(false)
            app.callPresentationCoordinator.onCallActivityVisibilityChanged(
                visible = false,
                callId = currentVisibleCallId()
            )
        }
        super.onStop()
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) {
            IncomingUiVisibility.setCallActivityVisible(false)
            app.callPresentationCoordinator.onCallActivityVisibilityChanged(
                visible = false,
                callId = currentVisibleCallId()
            )
            (app.presentationSurfaceAdapter as? AndroidPresentationSurfaceAdapter)?.detachCallActivity(this)
        }
        app.ttsAnnouncer.stop()
        super.onDestroy()
    }
}

internal fun openContactOrInsert(
    context: Context,
    number: String,
    isSavedContact: Boolean,
    lookupUri: String?,
    lookupKey: String?
) {
    if (isSavedContact) {
        val targetUri = when {
            !lookupUri.isNullOrBlank() -> runCatching { Uri.parse(lookupUri) }.getOrNull()
            !lookupKey.isNullOrBlank() -> ContactsContract.Contacts.CONTENT_LOOKUP_URI.buildUpon().appendPath(lookupKey).build()
            else -> null
        }
        if (targetUri != null) {
            val viewIntent = Intent(Intent.ACTION_VIEW, targetUri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val started = runCatching {
                context.startActivity(viewIntent)
                true
            }.getOrDefault(false)
            if (started) return
        }
        Toast.makeText(context, "Contact details unavailable", Toast.LENGTH_SHORT).show()
        return
    }

    if (number.isBlank()) return
    val insertIntent = Intent(Intent.ACTION_INSERT).apply {
        type = ContactsContract.Contacts.CONTENT_TYPE
        putExtra(ContactsContract.Intents.Insert.PHONE, number)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
    }
    try {
        context.startActivity(insertIntent)
    } catch (_: ActivityNotFoundException) {
        val fallback = Intent(Intent.ACTION_INSERT_OR_EDIT).apply {
            type = ContactsContract.Contacts.CONTENT_ITEM_TYPE
            putExtra(ContactsContract.Intents.Insert.PHONE, number)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { context.startActivity(fallback) }.onFailure {
            Toast.makeText(context, "Contacts app unavailable", Toast.LENGTH_SHORT).show()
        }
    }
}
