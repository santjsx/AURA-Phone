package com.aura.phone.core.telecom

import com.aura.phone.core.model.CallSessionState
import com.aura.phone.core.model.CallSnapshot

/**
 * Authoritative UI presentation states owned by [CallPresentationCoordinator].
 * Kept strictly separate from Telecom [com.aura.phone.core.model.CallState].
 */
enum class CallPresentationMode {
    NONE,
    INCOMING_POPUP,
    INCOMING_FULLSCREEN,
    OUTGOING_FULLSCREEN,
    ACTIVE_FULLSCREEN,
    ACTIVE_MINIMIZED,
    POST_CALL
}

enum class IntentValidationResult {
    VALID_LIVE,
    VALID_POST_CALL,
    STALE_REJECTED
}

/**
 * Immutable snapshot of the application's single authorized call presentation state.
 * Invariant: [isPopupAttached] and [isFullScreenVisible] must NEVER both be true.
 */
data class CallPresentationState(
    val mode: CallPresentationMode = CallPresentationMode.NONE,
    val ownerCallId: String? = null,
    val generation: Long = 0L,
    val pendingTargetMode: CallPresentationMode? = null,
    val isPopupAttached: Boolean = false,
    val attachedPopupCallId: String? = null,
    val popupSignature: String? = null,
    val isFullScreenVisible: Boolean = false,
    val fullScreenCallId: String? = null,
    val isCallActivityLaunching: Boolean = false,
    val launchingCallId: String? = null,
    val isDialerInForeground: Boolean = false,
    val isDeviceLocked: Boolean = false,
    val isScreenInteractive: Boolean = true,
    val minimizedCallId: String? = null,
    val pendingAnswerCallIds: Set<String> = emptySet(),
    val invariantViolationCount: Int = 0,
    val lastTransitionReason: String = "init",
    val lastError: String? = null
) {
    val hasSimultaneousPresentationViolation: Boolean
        get() = isPopupAttached && isFullScreenVisible
}

/**
 * Platform adapter isolating Android NotificationManager, ForegroundService, and Activity launches
 * from [CallPresentationCoordinator] so transitions can be unit-tested deterministically.
 */
interface PresentationSurfaceAdapter {
    fun canShowIncomingNotifications(): Boolean
    fun showIncomingPopup(call: CallSnapshot, generation: Long, useFullScreenIntent: Boolean): Boolean
    fun dismissIncomingPopup(expectedCallId: String? = null, reason: String): Boolean
    fun launchFullScreenCall(callId: String, generation: Long, intentAction: String? = null): Boolean
    fun minimizeFullScreenCall(callId: String, generation: Long): Boolean
    fun syncOngoingService(session: CallSessionState, hasOngoingCall: Boolean)
    fun stopAllCallNotifications(reason: String)
}
