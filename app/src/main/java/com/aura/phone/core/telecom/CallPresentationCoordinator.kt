package com.aura.phone.core.telecom

import com.aura.phone.core.model.CallSessionState
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.settings.AppSettings
import com.aura.phone.core.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Single authoritative coordinator for all application-controlled call presentation surfaces.
 *
 * Enforces strict mutual exclusivity between the compact incoming call popup
 * ([CallPresentationMode.INCOMING_POPUP]) and the full-screen call interface ([CallActivity]):
 * - Only one primary presentation owner exists at any instant.
 * - All transitions are serialized, generation-tagged, and re-validated against [CallRegistry].
 * - Answering, rejecting, disconnecting, or leaving RINGING cleans up obsolete incoming UI.
 */
class CallPresentationCoordinator(
    private val callRegistry: CallRegistry,
    private val surface: PresentationSurfaceAdapter,
    private val settingsRepository: SettingsRepository? = null,
    private val diagnostics: CallingDiagnostics? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val fsiFallbackDelayMs: Long = 700L,
    private val launchGuardTimeoutMs: Long = 1_500L
) {
    private val lock = Any()

    private val _state = MutableStateFlow(CallPresentationState())
    val state: StateFlow<CallPresentationState> = _state.asStateFlow()

    private var currentSettings: AppSettings = AppSettings()
    private val knownRingingCallIds = HashSet<String>()
    private val promotedFromRingingCallIds = HashSet<String>()
    private var fsiFallbackJob: Job? = null
    private var launchGuardJob: Job? = null

    init {
        callRegistry.addSessionListener { session ->
            reconcileWithSession(session, reason = "registry_sync")
        }
        scope.launch {
            callRegistry.sessionState.collect { session ->
                reconcileWithSession(session, reason = "session_flow")
            }
        }
        settingsRepository?.let { repo ->
            scope.launch {
                repo.settings.collect { settings ->
                    synchronized(lock) {
                        currentSettings = settings
                        reconcileLocked(callRegistry.sessionState.value, reason = "settings_changed")
                    }
                }
            }
        }
    }

    fun onCallAdded(callId: String) {
        synchronized(lock) {
            diagnostics?.record("PRES_ADD", callId, "onCallAdded")
            reconcileLocked(callRegistry.sessionState.value, reason = "onCallAdded")
        }
    }

    fun onCallRemoved(callId: String?) {
        synchronized(lock) {
            diagnostics?.record("PRES_REM", callId, "onCallRemoved")
            if (callId != null) {
                knownRingingCallIds.remove(callId)
                promotedFromRingingCallIds.remove(callId)
                val cur = _state.value
                if (cur.minimizedCallId == callId) {
                    _state.value = cur.copy(minimizedCallId = null)
                }
                if (callId in cur.pendingAnswerCallIds) {
                    _state.value = _state.value.copy(pendingAnswerCallIds = cur.pendingAnswerCallIds - callId)
                }
            }
            reconcileLocked(callRegistry.sessionState.value, reason = "onCallRemoved")
        }
    }

    fun onDeviceStateChanged(isLocked: Boolean, isScreenInteractive: Boolean) {
        synchronized(lock) {
            val prev = _state.value
            if (prev.isDeviceLocked == isLocked && prev.isScreenInteractive == isScreenInteractive) return
            _state.value = prev.copy(
                isDeviceLocked = isLocked,
                isScreenInteractive = isScreenInteractive
            )
            diagnostics?.record("PRES_DEV", prev.ownerCallId, "locked=$isLocked interactive=$isScreenInteractive")
            reconcileLocked(callRegistry.sessionState.value, reason = "device_state_changed")
        }
    }

    fun onDialerForegroundChanged(isInForeground: Boolean) {
        synchronized(lock) {
            val prev = _state.value
            if (prev.isDialerInForeground == isInForeground) return
            _state.value = prev.copy(isDialerInForeground = isInForeground)
            diagnostics?.record("PRES_DIALER_FG", prev.ownerCallId, "dialerForeground=$isInForeground")
            reconcileLocked(callRegistry.sessionState.value, reason = "dialer_fg_changed")
        }
    }

    fun onCallActivityCreated(callId: String?, intentGeneration: Long = 0L): IntentValidationResult {
        synchronized(lock) {
            val session = callRegistry.sessionState.value
            val result = validateIntentLocked(session, callId)
            diagnostics?.record("PRES_ACT_INTENT", callId, "result=$result intentGen=$intentGeneration")
            if (result == IntentValidationResult.STALE_REJECTED) {
                if (callId != null && _state.value.attachedPopupCallId == callId) {
                    dismissPopupLocked("stale_intent_$callId", callId)
                }
                return IntentValidationResult.STALE_REJECTED
            }
            // Activity is launching/creating for a valid call: cancel any pending FSI fallback timer immediately
            // and clear any incoming popup so notification heads-up never overlaps Activity entrance.
            cancelAsyncJobsLocked()
            if (result == IntentValidationResult.VALID_LIVE && callId != null) {
                val cur = _state.value
                val liveCall = session.calls.firstOrNull { it.id == callId }
                if (liveCall != null && (!liveCall.state.isRinging || cur.isPopupAttached)) {
                    dismissPopupLocked("activity_created_$callId", null)
                }
                if (cur.minimizedCallId == callId) {
                    _state.value = _state.value.copy(minimizedCallId = null)
                }
            }
            return result
        }
    }

    fun onCallActivityVisibilityChanged(visible: Boolean, callId: String? = null) {
        synchronized(lock) {
            val prev = _state.value
            val session = callRegistry.sessionState.value
            val resolvedCallId = callId ?: prev.fullScreenCallId ?: session.foregroundCall?.id
            if (visible) {
                cancelAsyncJobsLocked()
                dismissPopupLocked("fullscreen_became_visible", null)
                _state.value = _state.value.copy(
                    isFullScreenVisible = true,
                    fullScreenCallId = resolvedCallId,
                    isCallActivityLaunching = false,
                    launchingCallId = null,
                    minimizedCallId = null
                )
                diagnostics?.record("PRES_FS_VIS", resolvedCallId, "visible=true gen=${_state.value.generation}")
            } else {
                _state.value = _state.value.copy(
                    isFullScreenVisible = false,
                    fullScreenCallId = null
                )
                diagnostics?.record("PRES_FS_VIS", resolvedCallId, "visible=false gen=${_state.value.generation}")
            }
            reconcileLocked(session, reason = if (visible) "activity_visible" else "activity_hidden")
        }
    }

    fun onBringToForegroundRequested(callId: String?) {
        synchronized(lock) {
            val session = callRegistry.sessionState.value
            val target = callId?.let { id -> session.calls.firstOrNull { it.id == id && !it.state.isTerminated } }
                ?: session.foregroundCall?.takeIf { !it.state.isTerminated }
                ?: return
            _state.value = _state.value.copy(minimizedCallId = null)
            dismissPopupLocked("bring_to_foreground", null)
            if (!_state.value.isFullScreenVisible) {
                launchFullScreenLocked(target.id, reason = "bring_to_foreground")
            }
            reconcileLocked(session, reason = "bring_to_foreground")
        }
    }

    fun requestExpandIncomingPopup(callId: String, generationFromIntent: Long = 0L): Boolean {
        synchronized(lock) {
            val session = callRegistry.sessionState.value
            val target = session.calls.firstOrNull { it.id == callId && !it.state.isTerminated }
            if (target == null) {
                diagnostics?.record("STALE_EVENT_REJECTED", callId, "Expand rejected: call no longer live (gen=$generationFromIntent)")
                dismissPopupLocked("stale_expand_$callId", callId)
                return false
            }
            // Atomic transition: dismiss popup & confirm removal BEFORE launching full-screen
            cancelAsyncJobsLocked()
            val dismissed = dismissPopupLocked("user_expand_popup", callId)
            if (!dismissed) {
                _state.value = _state.value.copy(lastError = "Failed dismissing popup before expand")
                return false
            }
            // Revalidate Telecom state after dismissal confirmation
            val revalidated = callRegistry.sessionState.value.calls.firstOrNull { it.id == callId && !it.state.isTerminated }
            if (revalidated == null) {
                diagnostics?.record("STALE_EVENT_REJECTED", callId, "Call ended during popup dismissal")
                reconcileLocked(callRegistry.sessionState.value, reason = "expand_revalidation_ended")
                return false
            }
            _state.value = _state.value.copy(minimizedCallId = null)
            val launched = launchFullScreenLocked(callId, reason = "user_expand_popup")
            reconcileLocked(callRegistry.sessionState.value, reason = "user_expand_popup")
            return launched
        }
    }

    fun requestExpandMinimizedCall(callId: String): Boolean {
        synchronized(lock) {
            val session = callRegistry.sessionState.value
            val target = session.calls.firstOrNull { it.id == callId && !it.state.isTerminated }
            if (target == null) {
                diagnostics?.record("STALE_EVENT_REJECTED", callId, "Expand minimized rejected: call not live")
                reconcileLocked(session, reason = "minimized_call_missing")
                return false
            }
            _state.value = _state.value.copy(minimizedCallId = null)
            dismissPopupLocked("expand_minimized", null)
            val launched = if (!_state.value.isFullScreenVisible) {
                launchFullScreenLocked(callId, reason = "expand_minimized")
            } else true
            reconcileLocked(session, reason = "expand_minimized")
            return launched
        }
    }

    fun requestMinimizeCallScreen(callId: String): Boolean {
        synchronized(lock) {
            val session = callRegistry.sessionState.value
            val call = session.calls.firstOrNull { it.id == callId && !it.state.isTerminated }
                ?: return false
            // Never abandon a lock-screen ringing call without a presentation
            if (call.state.isRinging && _state.value.isDeviceLocked) {
                diagnostics?.record("PRES_MIN_BLOCKED", callId, "Cannot minimize ringing call on lock screen")
                return false
            }
            val gen = nextGenerationLocked()
            _state.value = _state.value.copy(
                minimizedCallId = callId,
                isCallActivityLaunching = false,
                launchingCallId = null,
                pendingTargetMode = if (call.state.isRinging) CallPresentationMode.INCOMING_POPUP else CallPresentationMode.ACTIVE_MINIMIZED,
                lastTransitionReason = "user_minimize_request"
            )
            cancelAsyncJobsLocked()
            val minimized = surface.minimizeFullScreenCall(callId, gen)
            if (minimized) {
                _state.value = _state.value.copy(
                    isFullScreenVisible = false,
                    fullScreenCallId = null
                )
                reconcileLocked(callRegistry.sessionState.value, reason = "user_minimized")
            }
            return minimized
        }
    }

    /**
     * Marks the active/held call minimized inside coordinator state so launching the AURA dialer
     * for "Add call" does not trigger moveTaskToBack() or bounce back into [CallActivity].
     */
    fun requestMinimizeForAddCall(callId: String): Boolean {
        synchronized(lock) {
            val session = callRegistry.sessionState.value
            val call = session.calls.firstOrNull { it.id == callId && !it.state.isTerminated }
                ?: return false
            if (call.state.isRinging) {
                return false
            }
            nextGenerationLocked()
            cancelAsyncJobsLocked()
            _state.value = _state.value.copy(
                minimizedCallId = callId,
                isFullScreenVisible = false,
                fullScreenCallId = null,
                isCallActivityLaunching = false,
                launchingCallId = null,
                pendingTargetMode = CallPresentationMode.ACTIVE_MINIMIZED,
                lastTransitionReason = "add_call_dialer"
            )
            diagnostics?.record("PRES_ADD_CALL_MIN", callId, "Minimized for in-app Add call dialer")
            reconcileLocked(session, reason = "add_call_dialer")
            return true
        }
    }

    fun onAnswerRequested(callId: String, source: String) {
        synchronized(lock) {
            val session = callRegistry.sessionState.value
            val target = session.calls.firstOrNull { it.id == callId }
            if (target == null || target.state.isTerminated) {
                diagnostics?.record("STALE_EVENT_REJECTED", callId, "Answer requested on missing/terminated call src=$source")
                dismissPopupLocked("answer_stale_$callId", callId)
                return
            }
            _state.value = _state.value.copy(
                pendingAnswerCallIds = _state.value.pendingAnswerCallIds + callId,
                minimizedCallId = if (_state.value.minimizedCallId == callId) null else _state.value.minimizedCallId
            )
            diagnostics?.record("PRES_ANS_REQ", callId, "source=$source")
            if (target.state.isRinging && source.startsWith("NOTIF")) {
                // Keep popup dismissed immediately only when Telecom leaves RINGING, OR clear notification actions?
                // Do not pre-mark ACTIVE; once Telecom transitions out of RINGING, reconcileLocked clears popup & promotes FullScreen.
                // Canceling fallback FSI prevents a competing delayed FSI popup during answer.
                cancelAsyncJobsLocked()
            }
        }
    }

    fun onAnswerOutcome(callId: String, result: CallActionResult, source: String) {
        synchronized(lock) {
            val session = callRegistry.sessionState.value
            val call = session.calls.firstOrNull { it.id == callId }
            when (result) {
                is CallActionResult.NoOpAlreadyInState -> {
                    _state.value = _state.value.copy(pendingAnswerCallIds = _state.value.pendingAnswerCallIds - callId)
                    if (call == null || !call.state.isRinging) {
                        dismissPopupLocked("answer_noop_not_ringing", callId)
                    }
                    reconcileLocked(session, reason = "answer_noop_$source")
                }
                is CallActionResult.Rejected -> {
                    _state.value = _state.value.copy(pendingAnswerCallIds = _state.value.pendingAnswerCallIds - callId)
                    diagnostics?.record("PRES_ANS_FAIL", callId, "src=$source err=${result.error.category}")
                    // Call may still be RINGING in Telecom -> restore eligible incoming UI immediately
                    reconcileLocked(session, reason = "answer_rejected_$source")
                }
                is CallActionResult.Dispatched -> {
                    // Wait for Telecom callback (or timeout failure via onAnswerTimedOut)
                    if (call != null && !call.state.isRinging) {
                        _state.value = _state.value.copy(pendingAnswerCallIds = _state.value.pendingAnswerCallIds - callId)
                        reconcileLocked(session, reason = "answer_already_progressed_$source")
                    }
                }
                is CallActionResult.TimedOut -> {
                    _state.value = _state.value.copy(pendingAnswerCallIds = _state.value.pendingAnswerCallIds - callId)
                    reconcileLocked(session, reason = "answer_timed_out_$source")
                }
            }
        }
    }

    fun onAnswerTimedOut(callId: String) {
        synchronized(lock) {
            if (callId in _state.value.pendingAnswerCallIds) {
                _state.value = _state.value.copy(pendingAnswerCallIds = _state.value.pendingAnswerCallIds - callId)
                diagnostics?.record("PRES_ANS_TIMEOUT", callId, "Restoring incoming presentation if still ringing")
                reconcileLocked(callRegistry.sessionState.value, reason = "answer_timeout")
            }
        }
    }

    fun onRejectOrDisconnectRequested(callId: String, source: String) {
        synchronized(lock) {
            _state.value = _state.value.copy(pendingAnswerCallIds = _state.value.pendingAnswerCallIds - callId)
            if (_state.value.attachedPopupCallId == callId) {
                dismissPopupLocked("reject_requested_$source", callId)
            }
            diagnostics?.record("PRES_REJ_REQ", callId, "src=$source")
        }
    }

    fun validateActionTarget(callId: String): Boolean {
        val session = callRegistry.sessionState.value
        val call = session.calls.firstOrNull { it.id == callId }
        return call != null && !call.state.isTerminated
    }

    fun reconcileNow(reason: String = "manual") {
        synchronized(lock) {
            reconcileLocked(callRegistry.sessionState.value, reason = reason)
        }
    }

    private fun reconcileWithSession(session: CallSessionState, reason: String) {
        synchronized(lock) {
            reconcileLocked(session, reason = reason)
        }
    }

    private fun validateIntentLocked(session: CallSessionState, callId: String?): IntentValidationResult {
        if (callId.isNullOrBlank()) {
            return when {
                session.calls.any { !it.state.isTerminated } -> IntentValidationResult.VALID_LIVE
                session.lastTerminatedCall != null && !_state.value.isDeviceLocked && currentSettings.showPostCallScreen ->
                    IntentValidationResult.VALID_POST_CALL
                else -> IntentValidationResult.STALE_REJECTED
            }
        }
        val liveMatch = session.calls.firstOrNull { it.id == callId && !it.state.isTerminated }
        if (liveMatch != null) return IntentValidationResult.VALID_LIVE

        val anyLiveOther = session.calls.any { !it.state.isTerminated }
        if (anyLiveOther) {
            diagnostics?.record("STALE_EVENT_REJECTED", callId, "Ignoring stale callId while another live call exists")
            dismissPopupLocked("stale_intent_other_live_$callId", callId)
            return IntentValidationResult.VALID_LIVE
        }
        val postCall = session.lastTerminatedCall
        if (postCall != null && postCall.id == callId && !_state.value.isDeviceLocked && currentSettings.showPostCallScreen) {
            return IntentValidationResult.VALID_POST_CALL
        }
        return IntentValidationResult.STALE_REJECTED
    }

    private fun reconcileLocked(session: CallSessionState, reason: String) {
        val liveCalls = session.calls.filter { !it.state.isTerminated }
        val activeIds = session.calls.mapTo(HashSet()) { it.id }
        val liveIds = liveCalls.mapTo(HashSet()) { it.id }

        knownRingingCallIds.retainAll(liveIds)
        promotedFromRingingCallIds.retainAll(liveIds)

        liveCalls.forEach { snap ->
            if (snap.state.isRinging) {
                knownRingingCallIds.add(snap.id)
            }
        }

        val cur = _state.value
        val cleanedPendingAnswers = cur.pendingAnswerCallIds.filterTo(HashSet()) { id ->
            val call = liveCalls.firstOrNull { it.id == id }
            call != null && call.state.isRinging
        }
        val cleanedMinimizedId = cur.minimizedCallId?.takeIf { it in liveIds }
        val cleanedFullScreenId = if (cur.isFullScreenVisible) {
            session.foregroundCall?.id ?: cur.fullScreenCallId
        } else null

        if (cleanedPendingAnswers != cur.pendingAnswerCallIds ||
            cleanedMinimizedId != cur.minimizedCallId ||
            cleanedFullScreenId != cur.fullScreenCallId
        ) {
            _state.value = _state.value.copy(
                pendingAnswerCallIds = cleanedPendingAnswers,
                minimizedCallId = cleanedMinimizedId,
                fullScreenCallId = cleanedFullScreenId
            )
        }

        // Sync phoneCall ForegroundService strictly for non-ringing live calls
        val hasOngoingNonRinging = liveCalls.any { !it.state.isRinging }
        surface.syncOngoingService(session, hasOngoingNonRinging)

        val fgCall = session.foregroundCall
        val ringingCalls = liveCalls.filter { it.state.isRinging }

        // If any call transitioned out of RINGING into CONNECTING/ACTIVE/ON_HOLD, cancel incoming popup immediately
        if (ringingCalls.isEmpty() && _state.value.isPopupAttached) {
            dismissPopupLocked("no_ringing_calls_$reason", null)
        }

        // Check if an incoming call was answered (from notification, Bluetooth, wearable, etc.)
        val nonRingingFg = fgCall?.takeIf { !it.state.isTerminated && !it.state.isRinging }
        var forcePromoteAnswered = false
        if (nonRingingFg != null &&
            knownRingingCallIds.contains(nonRingingFg.id) &&
            promotedFromRingingCallIds.add(nonRingingFg.id)
        ) {
            forcePromoteAnswered = true
            _state.value = _state.value.copy(minimizedCallId = null)
        }

        // No live calls remaining
        if (liveCalls.isEmpty()) {
            cancelAsyncJobsLocked()
            if (_state.value.isPopupAttached || !hasOngoingNonRinging) {
                dismissPopupLocked("no_live_calls_$reason", null)
            }
            val terminated = session.calls.firstOrNull { it.state == CallState.DISCONNECTED }
                ?: session.lastTerminatedCall
            val showPostCall = terminated != null &&
                !_state.value.isDeviceLocked &&
                currentSettings.showPostCallScreen &&
                _state.value.isFullScreenVisible
            if (!showPostCall && terminated == null) {
                surface.stopAllCallNotifications("session_empty_$reason")
            }
            val nextMode = if (showPostCall) CallPresentationMode.POST_CALL else CallPresentationMode.NONE
            _state.value = _state.value.copy(
                mode = nextMode,
                ownerCallId = if (showPostCall) terminated?.id else null,
                pendingTargetMode = null,
                isCallActivityLaunching = false,
                launchingCallId = null,
                lastTransitionReason = reason
            )
            checkInvariantLocked()
            return
        }

        // Determine single desired presentation mode + owner
        val primaryCall = fgCall ?: liveCalls.first()
        val stateSnapshot = _state.value
        val canNotify = surface.canShowIncomingNotifications()

        if (primaryCall.state.isRinging) {
            val hasOtherNonRinging = liveCalls.any { it.id != primaryCall.id && !it.state.isRinging }
            val isLaunchingThis = stateSnapshot.isCallActivityLaunching &&
                stateSnapshot.launchingCallId == primaryCall.id &&
                stateSnapshot.minimizedCallId != primaryCall.id
            val desiredMode = when {
                stateSnapshot.isFullScreenVisible || isLaunchingThis -> {
                    // Never open popup over already visible or in-flight full-screen UI (e.g. Call Waiting, Dialer stop race, or unlock)
                    if (hasOtherNonRinging) CallPresentationMode.ACTIVE_FULLSCREEN else CallPresentationMode.INCOMING_FULLSCREEN
                }
                stateSnapshot.isDeviceLocked || !stateSnapshot.isScreenInteractive -> {
                    CallPresentationMode.INCOMING_FULLSCREEN
                }
                stateSnapshot.isDialerInForeground && stateSnapshot.minimizedCallId != primaryCall.id -> {
                    if (hasOtherNonRinging) CallPresentationMode.ACTIVE_FULLSCREEN else CallPresentationMode.INCOMING_FULLSCREEN
                }
                canNotify -> {
                    CallPresentationMode.INCOMING_POPUP
                }
                else -> {
                    if (hasOtherNonRinging) CallPresentationMode.ACTIVE_FULLSCREEN else CallPresentationMode.INCOMING_FULLSCREEN
                }
            }

            if (desiredMode == CallPresentationMode.INCOMING_POPUP) {
                // Invariant guard: if CallActivity launch is in flight and hasn't timed out yet while full-screen was requested,
                // keep popup suppressed unless explicitly minimized or outside dialer
                if (stateSnapshot.isFullScreenVisible) {
                    dismissPopupLocked("invariant_fs_visible", null)
                    return
                }
                val signature = "${primaryCall.id}|${primaryCall.displayName}|${primaryCall.number}|${primaryCall.networkCallerId}|${primaryCall.isSavedContact}"
                val needsPost = !_state.value.isPopupAttached ||
                    _state.value.attachedPopupCallId != primaryCall.id ||
                    (_state.value.popupSignature != signature && primaryCall.id !in _state.value.pendingAnswerCallIds)

                if (needsPost) {
                    val gen = if (_state.value.ownerCallId == primaryCall.id && _state.value.mode == CallPresentationMode.INCOMING_POPUP) {
                        _state.value.generation
                    } else {
                        nextGenerationLocked()
                    }
                    val posted = surface.showIncomingPopup(primaryCall, gen, useFullScreenIntent = false)
                    if (posted) {
                        _state.value = _state.value.copy(
                            mode = CallPresentationMode.INCOMING_POPUP,
                            ownerCallId = primaryCall.id,
                            generation = gen,
                            pendingTargetMode = null,
                            isPopupAttached = true,
                            attachedPopupCallId = primaryCall.id,
                            popupSignature = signature,
                            lastTransitionReason = reason,
                            lastError = null
                        )
                    } else {
                        // Notification popup failed -> safe single fallback to full-screen via coordinator
                        _state.value = _state.value.copy(lastError = "Popup notification failed; using full-screen")
                        transitionToFullScreenLocked(primaryCall, CallPresentationMode.INCOMING_FULLSCREEN, reason = "popup_post_failed", allowFsiFallback = false)
                    }
                } else {
                    _state.value = _state.value.copy(
                        mode = CallPresentationMode.INCOMING_POPUP,
                        ownerCallId = primaryCall.id,
                        pendingTargetMode = null,
                        lastTransitionReason = reason
                    )
                }
            } else {
                // INCOMING_FULLSCREEN or ACTIVE_FULLSCREEN (call waiting)
                transitionToFullScreenLocked(
                    call = primaryCall,
                    targetMode = desiredMode,
                    reason = reason,
                    allowFsiFallback = primaryCall.state.isRinging && (stateSnapshot.isDeviceLocked || !stateSnapshot.isScreenInteractive)
                )
            }
        } else {
            // Non-ringing foreground call: DIALING, CONNECTING, ACTIVE, ON_HOLD, DISCONNECTING
            cancelAsyncJobsLocked()
            if (_state.value.isPopupAttached) {
                dismissPopupLocked("call_left_ringing_$reason", null)
            }
            val isMinimized = _state.value.minimizedCallId == primaryCall.id &&
                !forcePromoteAnswered &&
                !primaryCall.state.isDialingOrConnecting
            val targetMode = when {
                isMinimized -> CallPresentationMode.ACTIVE_MINIMIZED
                primaryCall.state.isDialingOrConnecting && !primaryCall.isIncoming -> CallPresentationMode.OUTGOING_FULLSCREEN
                else -> CallPresentationMode.ACTIVE_FULLSCREEN
            }
            if (targetMode == CallPresentationMode.ACTIVE_MINIMIZED) {
                _state.value = _state.value.copy(
                    mode = CallPresentationMode.ACTIVE_MINIMIZED,
                    ownerCallId = primaryCall.id,
                    pendingTargetMode = null,
                    isCallActivityLaunching = false,
                    launchingCallId = null,
                    lastTransitionReason = reason
                )
            } else {
                transitionToFullScreenLocked(
                    call = primaryCall,
                    targetMode = targetMode,
                    reason = reason,
                    allowFsiFallback = false
                )
            }
        }
        checkInvariantLocked()
    }

    private fun transitionToFullScreenLocked(
        call: CallSnapshot,
        targetMode: CallPresentationMode,
        reason: String,
        allowFsiFallback: Boolean
    ) {
        val cur = _state.value
        val alreadyHoldingFsiForThisCall = cur.isPopupAttached &&
            cur.attachedPopupCallId == call.id &&
            cur.popupSignature?.contains("|fsi") == true &&
            allowFsiFallback &&
            call.state.isRinging &&
            !cur.isFullScreenVisible
        if (alreadyHoldingFsiForThisCall) {
            _state.value = cur.copy(
                mode = targetMode,
                ownerCallId = call.id,
                lastTransitionReason = reason
            )
            return
        }
        if (cur.isPopupAttached) {
            val dismissed = dismissPopupLocked("transition_to_$targetMode", null)
            if (!dismissed && call.state.isRinging && !cur.isFullScreenVisible) {
                // Previous incoming popup could not be dismissed cleanly: keep existing accessible
                // incoming presentation rather than spawning a simultaneous competing full-screen UI.
                diagnostics?.record(
                    "PRES_TRANSITION_ABORTED",
                    call.id,
                    "Aborting transition to $targetMode: popup dismissal failed while ringing"
                )
                return
            }
        }
        val alreadyShowingThisOrVisible = cur.isFullScreenVisible
        val alreadyLaunchingThis = cur.isCallActivityLaunching && cur.launchingCallId == call.id

        if (alreadyShowingThisOrVisible) {
            _state.value = _state.value.copy(
                mode = targetMode,
                ownerCallId = call.id,
                fullScreenCallId = call.id,
                minimizedCallId = null,
                pendingTargetMode = null,
                isCallActivityLaunching = false,
                launchingCallId = null,
                lastTransitionReason = reason
            )
            return
        }

        if (alreadyLaunchingThis) {
            _state.value = _state.value.copy(
                mode = targetMode,
                ownerCallId = call.id,
                minimizedCallId = null,
                pendingTargetMode = targetMode,
                lastTransitionReason = reason
            )
            return
        }

        val gen = launchFullScreenLocked(
            callId = call.id,
            reason = reason,
            intentAction = null,
            returnGen = true
        )
        val launched = _state.value.isCallActivityLaunching

        _state.value = _state.value.copy(
            mode = targetMode,
            ownerCallId = call.id,
            minimizedCallId = null,
            pendingTargetMode = if (launched) targetMode else null,
            lastTransitionReason = reason
        )

        if (allowFsiFallback && call.state.isRinging) {
            if (!launched || !cur.isScreenInteractive) {
                if (surface.canShowIncomingNotifications()) {
                    // Only post FSI notification when Activity launch was blocked or screen is off
                    val posted = surface.showIncomingPopup(call, gen, useFullScreenIntent = true)
                    if (posted) {
                        _state.value = _state.value.copy(
                            isPopupAttached = true,
                            attachedPopupCallId = call.id,
                            popupSignature = "${call.id}|fsi|$gen"
                        )
                    }
                }
            } else {
                scheduleFsiFallbackLocked(call.id, gen)
            }
        }
    }

    private fun launchFullScreenLocked(
        callId: String,
        reason: String,
        intentAction: String? = null
    ): Boolean {
        launchFullScreenLocked(callId, reason, intentAction, returnGen = false)
        return _state.value.isCallActivityLaunching
    }

    private fun launchFullScreenLocked(
        callId: String,
        reason: String,
        intentAction: String?,
        returnGen: Boolean
    ): Long {
        val gen = nextGenerationLocked()
        val ok = surface.launchFullScreenCall(callId, gen, intentAction)
        launchGuardJob?.cancel()
        if (ok) {
            _state.value = _state.value.copy(
                isCallActivityLaunching = true,
                launchingCallId = callId,
                generation = gen,
                lastTransitionReason = reason
            )
            launchGuardJob = scope.launch {
                delay(launchGuardTimeoutMs)
                synchronized(lock) {
                    val current = _state.value
                    if (current.generation == gen && current.isCallActivityLaunching && !current.isFullScreenVisible) {
                        diagnostics?.record("PRES_LAUNCH_TIMEOUT", callId, "Clearing stuck launching flag gen=$gen")
                        _state.value = current.copy(
                            isCallActivityLaunching = false,
                            launchingCallId = null
                        )
                    }
                }
            }
        } else {
            _state.value = _state.value.copy(
                isCallActivityLaunching = false,
                launchingCallId = null,
                generation = gen,
                lastError = "Unable to open call screen directly"
            )
        }
        return gen
    }

    private fun scheduleFsiFallbackLocked(callId: String, expectedGen: Long) {
        fsiFallbackJob?.cancel()
        fsiFallbackJob = scope.launch {
            delay(fsiFallbackDelayMs)
            synchronized(lock) {
                val cur = _state.value
                val session = callRegistry.sessionState.value
                val liveCall = session.calls.firstOrNull { it.id == callId }
                if (cur.generation == expectedGen &&
                    cur.ownerCallId == callId &&
                    !cur.isFullScreenVisible &&
                    liveCall != null &&
                    liveCall.state.isRinging &&
                    (cur.isDeviceLocked || !cur.isScreenInteractive) &&
                    surface.canShowIncomingNotifications()
                ) {
                    diagnostics?.record("PRES_FSI_FALLBACK", callId, "gen=$expectedGen triggered")
                    val posted = surface.showIncomingPopup(liveCall, expectedGen, useFullScreenIntent = true)
                    if (posted) {
                        _state.value = cur.copy(
                            isPopupAttached = true,
                            attachedPopupCallId = callId,
                            popupSignature = "$callId|fsi_delayed|$expectedGen"
                        )
                    }
                }
            }
        }
    }

    private fun dismissPopupLocked(reason: String, expectedCallId: String?): Boolean {
        val currentPopupId = _state.value.attachedPopupCallId
        val shouldCancel = _state.value.isPopupAttached || expectedCallId != null
        val ok = if (shouldCancel) {
            surface.dismissIncomingPopup(expectedCallId, reason)
        } else {
            true
        }
        if (ok) {
            if (expectedCallId == null || currentPopupId == null || currentPopupId == expectedCallId) {
                _state.value = _state.value.copy(
                    isPopupAttached = false,
                    attachedPopupCallId = null,
                    popupSignature = null
                )
            }
        } else {
            diagnostics?.record("PRES_DISMISS_FAIL", expectedCallId ?: currentPopupId, "reason=$reason")
            _state.value = _state.value.copy(lastError = "Failed dismissing incoming popup ($reason)")
        }
        return ok
    }

    private fun cancelAsyncJobsLocked() {
        fsiFallbackJob?.cancel()
        fsiFallbackJob = null
        launchGuardJob?.cancel()
        launchGuardJob = null
    }

    private fun nextGenerationLocked(): Long {
        val next = _state.value.generation + 1L
        _state.value = _state.value.copy(generation = next)
        return next
    }

    private fun checkInvariantLocked() {
        val s = _state.value
        if (s.hasSimultaneousPresentationViolation) {
            val newCount = s.invariantViolationCount + 1
            diagnostics?.record(
                "INVARIANT_VIOLATION",
                s.ownerCallId,
                "Simultaneous popup ($s.attachedPopupCallId) & fullscreen (${s.fullScreenCallId}) detected! Reconciling."
            )
            _state.value = s.copy(invariantViolationCount = newCount)
            dismissPopupLocked("invariant_violation_reconcile", null)
        }
    }
}
