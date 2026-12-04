package com.aura.phone.core.telecom

import android.content.Context
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallSessionState
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.model.safeElapsedRealtimeMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Centralized, validation-first command dispatcher for all calling operations.
 * Enforces state/capability/permission validation, prevents duplicate concurrent operations,
 * reconciles pending requests with authoritative Telecom callbacks, and emits structured errors.
 */
class CallActionDispatcher(
    private val context: Context?,
    private val callRegistry: CallRegistry,
    private val telecomController: TelecomController,
    private val diagnostics: CallingDiagnostics? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val elapsedMsProvider: () -> Long = { safeElapsedRealtimeMillis() },
    private val lifecycleTimeoutMs: Long = 2_500L,
    private val audioTimeoutMs: Long = 2_000L,
    private val muteTimeoutMs: Long = 1_500L,
    var presentationCoordinator: CallPresentationCoordinator? = null
) {
    private val lock = Any()
    private val timeoutJobs = HashMap<String, Job>()
    private var activeDtmfCallId: String? = null
    private var lastPlacedKey: String? = null
    private var lastPlacedAtMs: Long = 0L

    private val _pendingOperations = MutableStateFlow<Map<String, PendingOperation>>(emptyMap())
    val pendingOperations: StateFlow<Map<String, PendingOperation>> = _pendingOperations.asStateFlow()

    private val _errors = MutableSharedFlow<CallOperationError>(extraBufferCapacity = 16)
    val errors: SharedFlow<CallOperationError> = _errors.asSharedFlow()

    init {
        callRegistry.addSessionListener { session ->
            reconcileWithSession(session)
        }
        scope.launch {
            callRegistry.sessionState.collect { session ->
                reconcileWithSession(session)
            }
        }
    }

    fun submit(action: CallAction): CallActionResult = dispatch(action)

    fun dispatch(action: CallAction): CallActionResult {
        return when (action) {
            is CallAction.PlaceCall -> handlePlaceCall(action)
            is CallAction.AnswerCall -> handleAnswerCall(action)
            is CallAction.RejectCall -> handleRejectCall(action)
            is CallAction.DisconnectCall -> handleDisconnectCall(action)
            is CallAction.HoldCall -> handleHoldCall(action)
            is CallAction.UnholdCall -> handleUnholdCall(action)
            is CallAction.SetMuted -> handleSetMuted(action)
            is CallAction.SelectAudioRoute -> handleSelectAudioRoute(action)
            is CallAction.PlayDtmf -> handlePlayDtmf(action)
            is CallAction.StopDtmf -> handleStopDtmf(action)
            is CallAction.SelectPhoneAccount -> handleSelectPhoneAccount(action)
            is CallAction.SwapCalls -> handleSwapCalls()
            is CallAction.MergeCalls -> handleMergeCalls()
            is CallAction.SeparateFromConference -> handleSeparateFromConference(action)
            is CallAction.DisconnectConferenceChild -> handleDisconnectConferenceChild(action)
            is CallAction.UpgradeToVideo -> handleUpgradeToVideo(action)
        }
    }

    private fun handlePlaceCall(action: CallAction.PlaceCall): CallActionResult {
        val sanitized = if (action.isVoicemail) "voicemail" else PhoneNumberSanitizer.sanitizePhoneNumber(action.number)
        if (sanitized.isBlank()) {
            return rejectWithError(
                CallErrorCategory.INVALID_CALL_STATE,
                "Enter a valid phone number to place a call.",
                "PlaceCall rejected: blank number"
            )
        }

        val isEmergency = !action.isVoicemail && context != null &&
            PhoneNumberSanitizer.isEmergencyNumber(context, sanitized)

        if (!isEmergency) {
            if (!telecomController.isTelecomAvailable()) {
                return rejectWithError(
                    CallErrorCategory.TELECOM_UNAVAILABLE,
                    "Phone service is temporarily unavailable.",
                    "PlaceCall failed: TelecomManager unavailable"
                )
            }
            if (!telecomController.hasCallPhonePermission()) {
                return rejectWithError(
                    CallErrorCategory.MISSING_PERMISSION,
                    "Phone permission is required to place calls.",
                    "PlaceCall failed: CALL_PHONE not granted"
                )
            }

            // Duplicate call guard against rapid double-taps or already-dialing identical number
            val now = elapsedMsProvider()
            val normDigits = sanitized.filter { it.isDigit() }
            val key = normDigits.ifBlank { sanitized }
            synchronized(lock) {
                val alreadyDialingSame = callRegistry.sessionState.value.calls.any { c ->
                    !c.state.isTerminated && !c.isIncoming &&
                        (c.number.filter { it.isDigit() } == key && key.isNotEmpty()) &&
                        c.state.isDialingOrConnecting
                }
                if (alreadyDialingSame || (lastPlacedKey == key && (now - lastPlacedAtMs) in 0L..1200L)) {
                    diagnostics?.record("DISP_PLACE", null, "Suppressed duplicate PlaceCall within guard window")
                    return CallActionResult.NoOpAlreadyInState("Call is already being placed")
                }
                lastPlacedKey = key
                lastPlacedAtMs = now
            }
        }

        val dispatched = if (action.isVoicemail) {
            telecomController.callVoicemail(action.accountHandle)
        } else {
            telecomController.placeCall(sanitized, action.accountHandle)
        }
        return if (dispatched) {
            CallActionResult.Dispatched(UUID.randomUUID().toString(), null)
        } else {
            synchronized(lock) {
                lastPlacedKey = null
            }
            rejectWithError(
                CallErrorCategory.PLATFORM_REJECTED,
                "Could not place the call.",
                "PlaceCall rejected by Telecom"
            )
        }
    }

    private fun handleAnswerCall(action: CallAction.AnswerCall): CallActionResult {
        val snapshot = findSnapshot(action.callId)
            ?: return rejectHarmlessNotFound(action.callId, "Call ended before answer").also {
                presentationCoordinator?.onAnswerOutcome(action.callId, it, "dispatcher")
            }
        if (snapshot.state == CallState.ACTIVE || snapshot.state == CallState.CONNECTING) {
            return CallActionResult.NoOpAlreadyInState("Call is already answering or active").also {
                presentationCoordinator?.onAnswerOutcome(action.callId, it, "dispatcher")
            }
        }
        if (!snapshot.state.isRinging) {
            val rejected = rejectWithError(
                CallErrorCategory.INVALID_CALL_STATE,
                "This call can no longer be answered.",
                "Answer rejected: state=${snapshot.state}",
                callId = action.callId
            )
            presentationCoordinator?.onAnswerOutcome(action.callId, rejected, "dispatcher")
            return rejected
        }

        val opKey = keyFor(action.callId, PendingActionKind.ANSWER)
        if (hasInFlightOperation(opKey)) {
            return CallActionResult.NoOpAlreadyInState("Answer request already in progress")
        }

        presentationCoordinator?.onAnswerRequested(action.callId, "dispatcher")
        val op = createPendingOp(opKey, PendingActionKind.ANSWER, action.callId)
        val ok = telecomController.answerCall(action.callId)
        if (!ok) {
            clearPendingOperation(opKey)
            val rejected = rejectWithError(
                CallErrorCategory.PLATFORM_REJECTED,
                "Could not answer the call.",
                "Telecom answerCall returned false",
                callId = action.callId
            )
            presentationCoordinator?.onAnswerOutcome(action.callId, rejected, "dispatcher")
            return rejected
        }
        scheduleTimeout(opKey, op, lifecycleTimeoutMs)
        val dispatched = CallActionResult.Dispatched(op.operationId, action.callId)
        presentationCoordinator?.onAnswerOutcome(action.callId, dispatched, "dispatcher")
        return dispatched
    }

    private fun handleRejectCall(action: CallAction.RejectCall): CallActionResult {
        val snapshot = findSnapshot(action.callId)
            ?: return rejectHarmlessNotFound(action.callId, "Call already ended").also {
                presentationCoordinator?.onRejectOrDisconnectRequested(action.callId, "reject_missing")
            }
        if (snapshot.state.isTerminated) {
            presentationCoordinator?.onRejectOrDisconnectRequested(action.callId, "reject_already_term")
            return CallActionResult.NoOpAlreadyInState("Call already terminating")
        }
        if (!snapshot.state.isRinging) {
            return handleDisconnectCall(CallAction.DisconnectCall(action.callId))
        }

        val opKey = keyFor(action.callId, PendingActionKind.REJECT)
        if (hasInFlightOperation(opKey)) {
            return CallActionResult.NoOpAlreadyInState("Reject already in progress")
        }

        presentationCoordinator?.onRejectOrDisconnectRequested(action.callId, "reject")
        val op = createPendingOp(opKey, PendingActionKind.REJECT, action.callId)
        val ok = telecomController.rejectCall(action.callId, action.rejectReason)
        if (!ok) {
            clearPendingOperation(opKey)
            return rejectWithError(
                CallErrorCategory.PLATFORM_REJECTED,
                "Could not decline the call.",
                "Telecom rejectCall returned false",
                callId = action.callId
            )
        }
        scheduleTimeout(opKey, op, lifecycleTimeoutMs)
        return CallActionResult.Dispatched(op.operationId, action.callId)
    }

    private fun handleDisconnectCall(action: CallAction.DisconnectCall): CallActionResult {
        val snapshot = findSnapshot(action.callId)
            ?: return rejectHarmlessNotFound(action.callId, "This call has already ended.").also {
                presentationCoordinator?.onRejectOrDisconnectRequested(action.callId, "disconnect_missing")
            }
        if (snapshot.state == CallState.DISCONNECTED) {
            presentationCoordinator?.onRejectOrDisconnectRequested(action.callId, "disconnect_already")
            return CallActionResult.NoOpAlreadyInState("Call already disconnected")
        }
        stopActiveDtmfIfForCall(action.callId)

        val opKey = keyFor(action.callId, PendingActionKind.DISCONNECT)
        // Allow retry if previous disconnect timed out; only deduplicate while actively awaiting confirmation
        if (hasInFlightOperation(opKey)) {
            return CallActionResult.NoOpAlreadyInState("Disconnect already awaiting confirmation")
        }

        presentationCoordinator?.onRejectOrDisconnectRequested(action.callId, "disconnect")
        val op = createPendingOp(opKey, PendingActionKind.DISCONNECT, action.callId)
        val ok = telecomController.disconnectCall(action.callId)
        if (!ok) {
            clearPendingOperation(opKey)
            return rejectWithError(
                CallErrorCategory.PLATFORM_REJECTED,
                "Could not end the call. Try again.",
                "Telecom disconnectCall returned false",
                callId = action.callId
            )
        }
        scheduleTimeout(opKey, op, lifecycleTimeoutMs)
        return CallActionResult.Dispatched(op.operationId, action.callId)
    }

    private fun handleHoldCall(action: CallAction.HoldCall): CallActionResult {
        val snapshot = findSnapshot(action.callId)
            ?: return rejectWithError(
                CallErrorCategory.CALL_NOT_FOUND,
                "This call has already ended.",
                "HoldCall: call not found",
                callId = action.callId
            )
        if (snapshot.state == CallState.ON_HOLD) {
            return CallActionResult.NoOpAlreadyInState("Call is already on hold")
        }
        if (snapshot.state != CallState.ACTIVE) {
            return rejectWithError(
                CallErrorCategory.INVALID_CALL_STATE,
                "Only an active call can be placed on hold.",
                "HoldCall invalid state=${snapshot.state}",
                callId = action.callId
            )
        }
        if (!snapshot.capabilities.canHold && !snapshot.capabilities.canSupportHold) {
            return rejectWithError(
                CallErrorCategory.UNSUPPORTED_CAPABILITY,
                "This call does not support hold.",
                "HoldCall: CAPABILITY_HOLD not present",
                callId = action.callId
            )
        }

        val opKey = keyFor(action.callId, PendingActionKind.HOLD)
        if (hasInFlightOperation(opKey)) {
            return CallActionResult.NoOpAlreadyInState("Hold request already pending")
        }

        val op = createPendingOp(opKey, PendingActionKind.HOLD, action.callId)
        val ok = telecomController.holdCall(action.callId)
        if (!ok) {
            clearPendingOperation(opKey)
            return rejectWithError(
                CallErrorCategory.PLATFORM_REJECTED,
                "This call does not support hold.",
                "Telecom holdCall returned false",
                callId = action.callId
            )
        }
        scheduleTimeout(opKey, op, lifecycleTimeoutMs)
        return CallActionResult.Dispatched(op.operationId, action.callId)
    }

    private fun handleUnholdCall(action: CallAction.UnholdCall): CallActionResult {
        val snapshot = findSnapshot(action.callId)
            ?: return rejectWithError(
                CallErrorCategory.CALL_NOT_FOUND,
                "This call has already ended.",
                "UnholdCall: call not found",
                callId = action.callId
            )
        if (snapshot.state == CallState.ACTIVE) {
            return CallActionResult.NoOpAlreadyInState("Call is already active")
        }
        if (snapshot.state != CallState.ON_HOLD) {
            return rejectWithError(
                CallErrorCategory.INVALID_CALL_STATE,
                "This call is not on hold.",
                "UnholdCall invalid state=${snapshot.state}",
                callId = action.callId
            )
        }

        val opKey = keyFor(action.callId, PendingActionKind.UNHOLD)
        if (hasInFlightOperation(opKey)) {
            return CallActionResult.NoOpAlreadyInState("Resume request already pending")
        }

        val op = createPendingOp(opKey, PendingActionKind.UNHOLD, action.callId)
        val ok = telecomController.unholdCall(action.callId)
        if (!ok) {
            clearPendingOperation(opKey)
            return rejectWithError(
                CallErrorCategory.PLATFORM_REJECTED,
                "Could not resume the call.",
                "Telecom unholdCall returned false",
                callId = action.callId
            )
        }
        scheduleTimeout(opKey, op, lifecycleTimeoutMs)
        return CallActionResult.Dispatched(op.operationId, action.callId)
    }

    private fun handleSetMuted(action: CallAction.SetMuted): CallActionResult {
        val session = callRegistry.sessionState.value
        if (!session.hasActiveOrRingingCall) {
            return rejectWithError(
                CallErrorCategory.INVALID_CALL_STATE,
                "No live call to mute.",
                "SetMuted rejected: no active or ringing call"
            )
        }
        if (!telecomController.isServiceBound()) {
            return rejectWithError(
                CallErrorCategory.TELECOM_UNAVAILABLE,
                "Phone service is temporarily unavailable.",
                "SetMuted failed: InCallService unbound"
            )
        }
        if (session.isMuted == action.muted && !hasInFlightOperation("audio:mute")) {
            return CallActionResult.NoOpAlreadyInState("Mute already ${action.muted}")
        }

        val opKey = "audio:mute"
        val op = createPendingOp(
            key = opKey,
            kind = PendingActionKind.MUTE,
            targetCallId = null,
            requestedMute = action.muted
        )
        val ok = telecomController.setMuted(action.muted)
        if (!ok) {
            clearPendingOperation(opKey)
            return rejectWithError(
                CallErrorCategory.PLATFORM_REJECTED,
                if (action.muted) "Microphone could not be muted." else "Microphone could not be unmuted.",
                "Telecom setMuted(${action.muted}) returned false"
            )
        }
        scheduleTimeout(opKey, op, muteTimeoutMs)
        return CallActionResult.Dispatched(op.operationId, null)
    }

    private fun handleSelectAudioRoute(action: CallAction.SelectAudioRoute): CallActionResult {
        val session = callRegistry.sessionState.value
        if (!session.hasActiveOrRingingCall) {
            return rejectWithError(
                CallErrorCategory.INVALID_CALL_STATE,
                "No live call for audio routing.",
                "SelectAudioRoute rejected: no live call"
            )
        }
        if (!telecomController.isServiceBound()) {
            return rejectWithError(
                CallErrorCategory.TELECOM_UNAVAILABLE,
                "Phone service is temporarily unavailable.",
                "SelectAudioRoute failed: InCallService unbound"
            )
        }
        if (action.route !in session.availableAudioRoutes && action.endpointId == null) {
            val msg = when (action.route) {
                AudioRoute.BLUETOOTH -> "Bluetooth device disconnected."
                AudioRoute.HEADSET -> "Wired headset is unavailable."
                AudioRoute.SPEAKER -> "Speaker could not be enabled."
                AudioRoute.EARPIECE -> "Earpiece is unavailable."
                AudioRoute.STREAMING -> "Streaming audio device is unavailable."
            }
            return rejectWithError(
                CallErrorCategory.AUDIO_ENDPOINT_UNAVAILABLE,
                msg,
                "Route ${action.route} not in ${session.availableAudioRoutes}"
            )
        }
        if (session.audioRoute == action.route &&
            (action.endpointId == null || session.activeEndpointId == action.endpointId)
        ) {
            return CallActionResult.NoOpAlreadyInState("Audio already routed to ${action.route}")
        }

        val opKey = "audio:route"
        val op = createPendingOp(
            key = opKey,
            kind = PendingActionKind.AUDIO_ROUTE,
            targetCallId = null,
            requestedRoute = action.route,
            requestedEndpointId = action.endpointId
        )
        val ok = telecomController.requestAudioChange(action.route, action.endpointId) { success, errMsg ->
            if (!success) {
                clearPendingOperation(opKey)
                val userMsg = when (action.route) {
                    AudioRoute.SPEAKER -> "Speaker could not be enabled."
                    AudioRoute.BLUETOOTH -> "Bluetooth device disconnected."
                    AudioRoute.HEADSET -> "Could not switch to headset."
                    AudioRoute.EARPIECE -> "Could not switch to earpiece."
                    AudioRoute.STREAMING -> "Could not switch to streaming audio."
                }
                emitError(
                    CallOperationError(
                        category = CallErrorCategory.PLATFORM_REJECTED,
                        userMessage = userMsg,
                        diagnosticDetail = errMsg ?: "CallEndpoint request rejected",
                        occurredAtElapsedMs = elapsedMsProvider()
                    )
                )
            }
        }
        if (!ok) {
            clearPendingOperation(opKey)
            val userMsg = if (action.route == AudioRoute.SPEAKER) {
                "Speaker could not be enabled."
            } else {
                "Audio route could not be changed."
            }
            return rejectWithError(
                CallErrorCategory.PLATFORM_REJECTED,
                userMsg,
                "requestAudioChange(${action.route}) returned false"
            )
        }
        scheduleTimeout(opKey, op, audioTimeoutMs)
        return CallActionResult.Dispatched(op.operationId, null)
    }

    private fun handlePlayDtmf(action: CallAction.PlayDtmf): CallActionResult {
        val snapshot = findSnapshot(action.callId)
            ?: return rejectWithError(
                CallErrorCategory.CALL_NOT_FOUND,
                "This call has already ended.",
                "PlayDtmf: call not found",
                callId = action.callId
            )
        if (snapshot.state != CallState.ACTIVE) {
            return rejectWithError(
                CallErrorCategory.INVALID_CALL_STATE,
                "Keypad tones are available only during an active call.",
                "PlayDtmf invalid state=${snapshot.state}",
                callId = action.callId
            )
        }
        if (activeDtmfCallId != null && activeDtmfCallId != action.callId) {
            telecomController.stopDtmf(activeDtmfCallId!!)
        }
        val ok = telecomController.playDtmf(action.callId, action.digit)
        if (ok) {
            activeDtmfCallId = action.callId
            return CallActionResult.Dispatched(UUID.randomUUID().toString(), action.callId)
        }
        return rejectWithError(
            CallErrorCategory.PLATFORM_REJECTED,
            "Unable to send keypad tone.",
            "playDtmf returned false",
            callId = action.callId
        )
    }

    private fun handleStopDtmf(action: CallAction.StopDtmf): CallActionResult {
        if (activeDtmfCallId == action.callId) {
            activeDtmfCallId = null
        }
        telecomController.stopDtmf(action.callId)
        return CallActionResult.Dispatched(UUID.randomUUID().toString(), action.callId)
    }

    private fun handleSelectPhoneAccount(action: CallAction.SelectPhoneAccount): CallActionResult {
        val snapshot = findSnapshot(action.callId)
            ?: return rejectWithError(
                CallErrorCategory.CALL_NOT_FOUND,
                "This call has already ended.",
                "SelectPhoneAccount: call not found",
                callId = action.callId
            )
        if (!snapshot.needsAccountSelection) {
            return CallActionResult.NoOpAlreadyInState("Phone account already selected")
        }
        val opKey = keyFor(action.callId, PendingActionKind.SELECT_ACCOUNT)
        val op = createPendingOp(opKey, PendingActionKind.SELECT_ACCOUNT, action.callId)
        val ok = telecomController.selectAccount(action.callId, action.account, action.setAsDefault)
        if (!ok) {
            clearPendingOperation(opKey)
            return rejectWithError(
                CallErrorCategory.PHONE_ACCOUNT_UNAVAILABLE,
                "The selected SIM is unavailable.",
                "selectAccount returned false",
                callId = action.callId
            )
        }
        scheduleTimeout(opKey, op, lifecycleTimeoutMs)
        return CallActionResult.Dispatched(op.operationId, action.callId)
    }

    private fun handleSwapCalls(): CallActionResult {
        val ok = telecomController.swapCalls()
        return if (ok) {
            CallActionResult.Dispatched(UUID.randomUUID().toString(), null)
        } else {
            rejectWithError(
                CallErrorCategory.UNSUPPORTED_OPERATION,
                "Unable to swap calls right now.",
                "swapCalls returned false"
            )
        }
    }

    private fun handleMergeCalls(): CallActionResult {
        val ok = telecomController.mergeCalls()
        return if (ok) {
            CallActionResult.Dispatched(UUID.randomUUID().toString(), null)
        } else {
            rejectWithError(
                CallErrorCategory.UNSUPPORTED_OPERATION,
                "Calls cannot be merged right now.",
                "mergeCalls returned false"
            )
        }
    }

    private fun handleSeparateFromConference(action: CallAction.SeparateFromConference): CallActionResult {
        val ok = telecomController.separateCallFromConference(action.callId)
        return if (ok) {
            CallActionResult.Dispatched(UUID.randomUUID().toString(), action.callId)
        } else {
            rejectWithError(
                CallErrorCategory.UNSUPPORTED_CAPABILITY,
                "This participant cannot be separated from the conference.",
                "separateCallFromConference returned false",
                callId = action.callId
            )
        }
    }

    private fun handleDisconnectConferenceChild(action: CallAction.DisconnectConferenceChild): CallActionResult {
        val ok = telecomController.disconnectConferenceChild(action.callId)
        return if (ok) {
            CallActionResult.Dispatched(UUID.randomUUID().toString(), action.callId)
        } else {
            rejectWithError(
                CallErrorCategory.PLATFORM_REJECTED,
                "Could not remove participant from conference.",
                "disconnectConferenceChild returned false",
                callId = action.callId
            )
        }
    }

    private fun handleUpgradeToVideo(action: CallAction.UpgradeToVideo): CallActionResult {
        val snapshot = findSnapshot(action.callId)
            ?: return rejectWithError(
                CallErrorCategory.CALL_NOT_FOUND,
                "This call has already ended.",
                "UpgradeToVideo: call not found",
                callId = action.callId
            )
        if (!snapshot.capabilities.supportsVideo) {
            return rejectWithError(
                CallErrorCategory.UNSUPPORTED_CAPABILITY,
                "Video calling is not supported on this call.",
                "supportsVideo=false",
                callId = action.callId
            )
        }
        val ok = telecomController.upgradeToVideo(action.callId)
        return if (ok) {
            CallActionResult.Dispatched(UUID.randomUUID().toString(), action.callId)
        } else {
            rejectWithError(
                CallErrorCategory.PLATFORM_REJECTED,
                "Video upgrade could not be requested.",
                "upgradeToVideo returned false",
                callId = action.callId
            )
        }
    }

    private fun reconcileWithSession(session: CallSessionState) {
        // Stop active DTMF if call disappeared or left ACTIVE state
        val dtmfToStop = synchronized(lock) {
            val dtmfId = activeDtmfCallId
            if (dtmfId != null) {
                val snap = session.calls.firstOrNull { it.id == dtmfId }
                if (snap == null || snap.state != CallState.ACTIVE) {
                    activeDtmfCallId = null
                    dtmfId
                } else {
                    null
                }
            } else {
                null
            }
        }
        if (dtmfToStop != null) {
            telecomController.stopDtmf(dtmfToStop)
        }

        val keysToClear = synchronized(lock) {
            val currentOps = _pendingOperations.value
            if (currentOps.isEmpty()) {
                emptyList()
            } else {
                currentOps.entries.mapNotNull { (key, op) ->
                    val call = op.targetCallId?.let { id -> session.calls.firstOrNull { it.id == id } }
                    val resolved = when (op.kind) {
                        PendingActionKind.ANSWER -> call == null || call.state != CallState.RINGING_INCOMING
                        PendingActionKind.REJECT, PendingActionKind.DISCONNECT -> call == null || call.state.isTerminated
                        PendingActionKind.HOLD -> call == null || call.state == CallState.ON_HOLD || call.state.isTerminated
                        PendingActionKind.UNHOLD -> call == null || call.state == CallState.ACTIVE || call.state.isTerminated
                        PendingActionKind.MUTE -> !session.hasActiveOrRingingCall || session.isMuted == op.requestedMute
                        PendingActionKind.AUDIO_ROUTE -> !session.hasActiveOrRingingCall ||
                            (session.audioRoute == op.requestedRoute &&
                                (op.requestedEndpointId == null || session.activeEndpointId == op.requestedEndpointId))
                        PendingActionKind.SELECT_ACCOUNT -> call == null || !call.needsAccountSelection || call.state.isTerminated
                        PendingActionKind.SWAP, PendingActionKind.MERGE, PendingActionKind.VIDEO -> true
                    }
                    if (resolved) key else null
                }
            }
        }
        keysToClear.forEach { clearPendingOperation(it) }
    }

    private fun scheduleTimeout(opKey: String, op: PendingOperation, timeoutMs: Long) {
        synchronized(lock) {
            timeoutJobs[opKey]?.cancel()
            timeoutJobs[opKey] = scope.launch {
                delay(timeoutMs)
                handleTimeout(opKey, op)
            }
        }
    }

    private fun handleTimeout(opKey: String, op: PendingOperation) {
        val currentOp = _pendingOperations.value[opKey]
        if (currentOp == null || currentOp.operationId != op.operationId) return

        // Reconcile against latest Telecom state before declaring timeout
        val session = callRegistry.sessionState.value
        val call = op.targetCallId?.let { id -> session.calls.firstOrNull { it.id == id } }
        clearPendingOperation(opKey)

        when (op.kind) {
            PendingActionKind.ANSWER -> {
                if (call == null || call.state != CallState.RINGING_INCOMING) return
                op.targetCallId?.let { presentationCoordinator?.onAnswerTimedOut(it) }
                emitError(
                    CallOperationError(
                        category = CallErrorCategory.CONFIRMATION_TIMEOUT,
                        userMessage = "Could not confirm call answer. Tap Answer to retry.",
                        diagnosticDetail = "Answer timed out while call remained RINGING_INCOMING",
                        callId = op.targetCallId,
                        occurredAtElapsedMs = elapsedMsProvider()
                    )
                )
            }
            PendingActionKind.DISCONNECT, PendingActionKind.REJECT -> {
                if (call == null || call.state.isTerminated) return
                emitError(
                    CallOperationError(
                        category = CallErrorCategory.CONFIRMATION_TIMEOUT,
                        userMessage = "End call is taking longer than expected. Tap End Call to retry.",
                        diagnosticDetail = "${op.kind} timed out while call state=${call.state}",
                        callId = op.targetCallId,
                        occurredAtElapsedMs = elapsedMsProvider()
                    )
                )
            }
            PendingActionKind.HOLD -> {
                if (call == null || call.state == CallState.ON_HOLD || call.state.isTerminated) return
                emitError(
                    CallOperationError(
                        category = CallErrorCategory.CONFIRMATION_TIMEOUT,
                        userMessage = "This call could not be placed on hold.",
                        diagnosticDetail = "Hold timed out while state=${call.state}",
                        callId = op.targetCallId,
                        occurredAtElapsedMs = elapsedMsProvider()
                    )
                )
            }
            PendingActionKind.UNHOLD -> {
                if (call == null || call.state == CallState.ACTIVE || call.state.isTerminated) return
                emitError(
                    CallOperationError(
                        category = CallErrorCategory.CONFIRMATION_TIMEOUT,
                        userMessage = "Could not resume the call.",
                        diagnosticDetail = "Unhold timed out while state=${call.state}",
                        callId = op.targetCallId,
                        occurredAtElapsedMs = elapsedMsProvider()
                    )
                )
            }
            PendingActionKind.AUDIO_ROUTE -> {
                if (!session.hasActiveOrRingingCall || session.audioRoute == op.requestedRoute) return
                val msg = when (op.requestedRoute) {
                    AudioRoute.SPEAKER -> "Speaker could not be enabled."
                    AudioRoute.BLUETOOTH -> "Bluetooth device disconnected."
                    else -> "Audio route could not be changed."
                }
                emitError(
                    CallOperationError(
                        category = CallErrorCategory.CONFIRMATION_TIMEOUT,
                        userMessage = msg,
                        diagnosticDetail = "Audio route timed out; confirmed=${session.audioRoute}",
                        occurredAtElapsedMs = elapsedMsProvider()
                    )
                )
            }
            PendingActionKind.MUTE -> {
                if (!session.hasActiveOrRingingCall || session.isMuted == op.requestedMute) return
                emitError(
                    CallOperationError(
                        category = CallErrorCategory.CONFIRMATION_TIMEOUT,
                        userMessage = "Mute state could not be updated.",
                        diagnosticDetail = "Mute timed out; confirmed=${session.isMuted}",
                        occurredAtElapsedMs = elapsedMsProvider()
                    )
                )
            }
            PendingActionKind.SELECT_ACCOUNT -> {
                if (call == null || !call.needsAccountSelection) return
                emitError(
                    CallOperationError(
                        category = CallErrorCategory.CONFIRMATION_TIMEOUT,
                        userMessage = "The selected SIM is unavailable.",
                        diagnosticDetail = "Select SIM timed out",
                        callId = op.targetCallId,
                        occurredAtElapsedMs = elapsedMsProvider()
                    )
                )
            }
            else -> Unit
        }
    }

    private fun stopActiveDtmfIfForCall(callId: String) {
        if (activeDtmfCallId == callId) {
            activeDtmfCallId = null
            telecomController.stopDtmf(callId)
        }
    }

    private fun findSnapshot(callId: String): CallSnapshot? =
        callRegistry.sessionState.value.calls.firstOrNull { it.id == callId }

    private fun keyFor(callId: String, kind: PendingActionKind): String = "call:$callId:${kind.name}"

    private fun hasInFlightOperation(key: String): Boolean {
        val op = _pendingOperations.value[key] ?: return false
        return op.status == PendingActionStatus.AWAITING_CONFIRMATION ||
            op.status == PendingActionStatus.DISPATCHED ||
            op.status == PendingActionStatus.REQUESTED
    }

    private fun createPendingOp(
        key: String,
        kind: PendingActionKind,
        targetCallId: String?,
        requestedMute: Boolean? = null,
        requestedRoute: AudioRoute? = null,
        requestedEndpointId: String? = null
    ): PendingOperation {
        val op = PendingOperation(
            operationId = UUID.randomUUID().toString(),
            kind = kind,
            targetCallId = targetCallId,
            requestedAtElapsedMs = elapsedMsProvider(),
            status = PendingActionStatus.AWAITING_CONFIRMATION,
            requestedMute = requestedMute,
            requestedRoute = requestedRoute,
            requestedEndpointId = requestedEndpointId
        )
        _pendingOperations.update { it + (key to op) }
        return op
    }

    private fun clearPendingOperation(key: String) {
        synchronized(lock) {
            timeoutJobs.remove(key)?.cancel()
        }
        _pendingOperations.update { current ->
            if (!current.containsKey(key)) current else current - key
        }
    }

    private fun rejectHarmlessNotFound(callId: String, diag: String): CallActionResult {
        diagnostics?.record("DISP_NOOP", callId, diag)
        return CallActionResult.NoOpAlreadyInState(diag)
    }

    private fun rejectWithError(
        category: CallErrorCategory,
        userMessage: String,
        diagnosticDetail: String,
        callId: String? = null
    ): CallActionResult.Rejected {
        val error = CallOperationError(
            category = category,
            userMessage = userMessage,
            diagnosticDetail = diagnosticDetail,
            recoverable = true,
            callId = callId,
            occurredAtElapsedMs = elapsedMsProvider()
        )
        emitError(error)
        return CallActionResult.Rejected(error)
    }

    private fun emitError(error: CallOperationError) {
        diagnostics?.record("ERROR", error.callId, "${error.category}: ${error.diagnosticDetail}")
        _errors.tryEmit(error)
    }
}
