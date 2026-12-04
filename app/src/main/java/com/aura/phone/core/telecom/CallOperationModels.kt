package com.aura.phone.core.telecom

import android.telecom.PhoneAccountHandle
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.SimAccount

enum class PendingActionKind {
    ANSWER,
    REJECT,
    DISCONNECT,
    HOLD,
    UNHOLD,
    MUTE,
    AUDIO_ROUTE,
    SELECT_ACCOUNT,
    SWAP,
    MERGE,
    VIDEO
}

enum class PendingActionStatus {
    REQUESTED,
    DISPATCHED,
    AWAITING_CONFIRMATION,
    CONFIRMED,
    REJECTED,
    CANCELLED,
    TIMED_OUT,
    NO_LONGER_APPLICABLE
}

data class PendingOperation(
    val operationId: String,
    val kind: PendingActionKind,
    val targetCallId: String?,
    val requestedAtElapsedMs: Long,
    val status: PendingActionStatus = PendingActionStatus.AWAITING_CONFIRMATION,
    val requestedMute: Boolean? = null,
    val requestedRoute: AudioRoute? = null,
    val requestedEndpointId: String? = null
)

enum class CallErrorCategory {
    INVALID_CALL_STATE,
    CALL_NOT_FOUND,
    MISSING_PERMISSION,
    DEFAULT_DIALER_UNAVAILABLE,
    TELECOM_UNAVAILABLE,
    UNSUPPORTED_OPERATION,
    UNSUPPORTED_CAPABILITY,
    AUDIO_ENDPOINT_UNAVAILABLE,
    PHONE_ACCOUNT_UNAVAILABLE,
    PLATFORM_REJECTED,
    CONFIRMATION_TIMEOUT,
    PROVIDER_FAILURE,
    INTERNAL_ERROR
}

data class CallOperationError(
    val category: CallErrorCategory,
    val userMessage: String,
    val diagnosticDetail: String,
    val recoverable: Boolean = true,
    val callId: String? = null,
    val occurredAtElapsedMs: Long = 0L
)

sealed interface CallActionResult {
    data class Dispatched(
        val operationId: String,
        val targetCallId: String?
    ) : CallActionResult

    data class NoOpAlreadyInState(
        val reason: String
    ) : CallActionResult

    data class Rejected(
        val error: CallOperationError
    ) : CallActionResult

    data class TimedOut(
        val error: CallOperationError
    ) : CallActionResult
}

sealed interface CallAction {
    data class PlaceCall(
        val number: String,
        val accountHandle: PhoneAccountHandle? = null,
        val isVoicemail: Boolean = false
    ) : CallAction

    data class AnswerCall(val callId: String) : CallAction
    data class RejectCall(val callId: String, val rejectReason: String? = null) : CallAction
    data class DisconnectCall(val callId: String) : CallAction
    data class HoldCall(val callId: String) : CallAction
    data class UnholdCall(val callId: String) : CallAction
    data class SetMuted(val muted: Boolean) : CallAction
    data class SelectAudioRoute(val route: AudioRoute, val endpointId: String? = null) : CallAction
    data class PlayDtmf(val callId: String, val digit: Char) : CallAction
    data class StopDtmf(val callId: String) : CallAction
    data class SelectPhoneAccount(
        val callId: String,
        val account: SimAccount,
        val setAsDefault: Boolean = false
    ) : CallAction
    data object SwapCalls : CallAction
    data object MergeCalls : CallAction
    data class SeparateFromConference(val callId: String) : CallAction
    data class DisconnectConferenceChild(val callId: String) : CallAction
    data class UpgradeToVideo(val callId: String) : CallAction
}
