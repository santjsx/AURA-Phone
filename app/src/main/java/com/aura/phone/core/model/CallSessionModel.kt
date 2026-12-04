package com.aura.phone.core.model

import android.os.SystemClock
import android.telecom.PhoneAccountHandle

internal fun safeElapsedRealtimeMillis(): Long = try {
    SystemClock.elapsedRealtime()
} catch (_: Throwable) {
    0L
}

internal fun safeElapsedRealtimeNanos(): Long = try {
    SystemClock.elapsedRealtimeNanos()
} catch (_: Throwable) {
    0L
}

/**
 * Authoritative domain call states mapped from Android Telecom Call.STATE_*
 */
enum class CallState {
    RINGING_INCOMING,
    DIALING,
    CONNECTING,
    ACTIVE,
    ON_HOLD,
    DISCONNECTING,
    DISCONNECTED;

    val isActive: Boolean
        get() = this == ACTIVE

    val isRinging: Boolean
        get() = this == RINGING_INCOMING

    val isDialingOrConnecting: Boolean
        get() = this == DIALING || this == CONNECTING

    val isTerminated: Boolean
        get() = this == DISCONNECTED || this == DISCONNECTING
}

enum class AudioRoute(val displayName: String) {
    EARPIECE("Earpiece"),
    SPEAKER("Speaker"),
    BLUETOOTH("Bluetooth"),
    HEADSET("Headset"),
    STREAMING("Streaming");

    companion object {
        private const val ROUTE_STREAMING_MASK = 0x00000010

        fun fromTelecomRoute(route: Int): AudioRoute {
            return when (route) {
                android.telecom.CallAudioState.ROUTE_SPEAKER -> SPEAKER
                android.telecom.CallAudioState.ROUTE_BLUETOOTH -> BLUETOOTH
                android.telecom.CallAudioState.ROUTE_WIRED_HEADSET -> HEADSET
                ROUTE_STREAMING_MASK -> STREAMING
                else -> EARPIECE
            }
        }
    }
}

data class AudioEndpointInfo(
    val id: String,
    val name: String,
    val route: AudioRoute,
    val isActive: Boolean = false
)

data class SimAccount(
    val id: String,
    val label: String,
    val slotIndex: Int,
    val colorHex: String = "#5BD4F5",
    val handle: PhoneAccountHandle? = null
)

data class CallCapabilities(
    val canHold: Boolean = true,
    val canMute: Boolean = true,
    val canSwap: Boolean = false,
    val canMerge: Boolean = false,
    val supportsVideo: Boolean = false,
    val canSupportHold: Boolean = canHold,
    val canSeparateFromConference: Boolean = false
)

data class ConferenceParticipant(
    val callId: String,
    val displayName: String,
    val number: String,
    val canSeparate: Boolean = false,
    val canDisconnect: Boolean = true
)

data class CallSnapshot(
    val id: String,
    val number: String,
    val displayName: String,
    val state: CallState,
    val isIncoming: Boolean,
    val simAccount: SimAccount? = null,
    val connectTimeMillis: Long = 0L,
    val connectElapsedRealtimeMillis: Long = 0L,
    val capabilities: CallCapabilities = CallCapabilities(),
    val disconnectReason: String? = null,
    val needsAccountSelection: Boolean = false,
    val numberLabel: String? = null,
    val isConference: Boolean = false,
    val isSavedContact: Boolean = false,
    val networkCallerId: String? = null,
    val telecomState: Int = -1,
    val finalDurationSeconds: Long? = null,
    val disconnectCauseCode: Int? = null,
    val childCallCount: Int = 0,
    val conferenceParticipants: List<ConferenceParticipant> = emptyList(),
    val contactId: Long? = null,
    val contactLookupKey: String? = null,
    val contactLookupUri: String? = null
) {
    /**
     * Compute duration from monotonic elapsedRealtime when available, or explicit wall-clock [nowMillis] for tests.
     * Always returns 0L when the call is not ACTIVE or ON_HOLD so dialing/ringing time is never counted.
     */
    fun getDurationSeconds(
        nowMillis: Long? = null,
        nowElapsedRealtimeMillis: Long = safeElapsedRealtimeMillis()
    ): Long {
        if (state != CallState.ACTIVE && state != CallState.ON_HOLD) return 0L
        if (nowMillis != null) {
            if (connectTimeMillis <= 0L) return 0L
            return ((nowMillis - connectTimeMillis) / 1000L).coerceAtLeast(0L)
        }
        if (connectElapsedRealtimeMillis > 0L && nowElapsedRealtimeMillis > 0L) {
            return ((nowElapsedRealtimeMillis - connectElapsedRealtimeMillis) / 1000L).coerceAtLeast(0L)
        }
        if (connectTimeMillis <= 0L) return 0L
        return ((System.currentTimeMillis() - connectTimeMillis) / 1000L).coerceAtLeast(0L)
    }

    /**
     * Authoritative duration across live and terminated states, preserving final frozen duration on disconnect.
     */
    fun resolvedDurationSeconds(
        nowElapsedRealtimeMillis: Long = safeElapsedRealtimeMillis()
    ): Long {
        if (state == CallState.ACTIVE || state == CallState.ON_HOLD) {
            return getDurationSeconds(nowElapsedRealtimeMillis = nowElapsedRealtimeMillis)
        }
        return (finalDurationSeconds ?: 0L).coerceAtLeast(0L)
    }

    val formattedDuration: String
        get() = formatCallDuration(getDurationSeconds())
}

/**
 * Robust call duration formatter supporting 1h+ calls (HH:mm:ss) and clock skew immunity (EC-209, EC-210).
 */
fun formatCallDuration(seconds: Long): String {
    val sec = seconds.coerceAtLeast(0L)
    val hours = sec / 3600L
    val mins = (sec % 3600L) / 60L
    val secs = sec % 60L
    return if (hours > 0L) {
        "%02d:%02d:%02d".format(hours, mins, secs)
    } else {
        "%02d:%02d".format(mins, secs)
    }
}

data class CompletedCallSnapshot(
    val callId: String,
    val number: String,
    val normalizedIdentityKey: String,
    val displayName: String,
    val contactId: Long? = null,
    val lookupKey: String? = null,
    val lookupUri: String? = null,
    val photoUri: String? = null,
    val contactResolutionState: com.aura.phone.core.contacts.ContactResolutionState =
        com.aura.phone.core.contacts.ContactResolutionState.RESOLVING,
    val isIncoming: Boolean = false,
    val simAccount: SimAccount? = null,
    val finalDurationSeconds: Long = 0L,
    val disconnectCauseCode: Int? = null,
    val postCallStatusLabel: String = "Call ended"
) {
    val isSavedContact: Boolean
        get() = contactResolutionState == com.aura.phone.core.contacts.ContactResolutionState.SAVED_CONTACT
}

data class CallSessionState(
    val calls: List<CallSnapshot> = emptyList(),
    val activeCallId: String? = null,
    val isMuted: Boolean = false,
    val audioRoute: AudioRoute = AudioRoute.EARPIECE,
    val availableAudioRoutes: Set<AudioRoute> = setOf(AudioRoute.EARPIECE, AudioRoute.SPEAKER),
    val bluetoothDeviceName: String? = null,
    val availableEndpoints: List<AudioEndpointInfo> = emptyList(),
    val activeEndpointId: String? = null,
    val isServiceBound: Boolean = false,
    val canAddCall: Boolean = true,
    val lastTerminatedCall: CallSnapshot? = null
) {
    val foregroundCall: CallSnapshot?
        get() = calls.firstOrNull { it.id == activeCallId } ?: calls.firstOrNull()

    val secondaryCall: CallSnapshot?
        get() {
            val fgId = foregroundCall?.id
            return calls.firstOrNull { it.id != fgId && !it.state.isTerminated }
        }

    val hasActiveOrRingingCall: Boolean
        get() = calls.any { !it.state.isTerminated }

    val incomingCall: CallSnapshot?
        get() = calls.firstOrNull { it.state == CallState.RINGING_INCOMING }
}
