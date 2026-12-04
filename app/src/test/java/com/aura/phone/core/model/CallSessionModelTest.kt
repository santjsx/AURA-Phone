package com.aura.phone.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallSessionModelTest {

    @Test
    fun callState_classification_isAccurate() {
        assertTrue(CallState.ACTIVE.isActive)
        assertFalse(CallState.RINGING_INCOMING.isActive)

        assertTrue(CallState.RINGING_INCOMING.isRinging)
        assertFalse(CallState.ACTIVE.isRinging)

        assertTrue(CallState.DISCONNECTED.isTerminated)
        assertTrue(CallState.DISCONNECTING.isTerminated)
        assertFalse(CallState.ACTIVE.isTerminated)
        assertFalse(CallState.ON_HOLD.isTerminated)
    }

    @Test
    fun callSnapshot_durationCalculation_usesMonotonicClockCorrectly() {
        val connectTime = 10000L
        val snapshot = CallSnapshot(
            id = "call-1",
            number = "+1234567890",
            displayName = "Test Contact",
            state = CallState.ACTIVE,
            isIncoming = false,
            connectTimeMillis = connectTime
        )

        // 45 seconds later
        val duration45 = snapshot.getDurationSeconds(nowMillis = connectTime + 45_000L)
        assertEquals(45L, duration45)

        // 125 seconds later (2 mins, 5 secs)
        val duration125 = snapshot.getDurationSeconds(nowMillis = connectTime + 125_000L)
        assertEquals(125L, duration125)

        // Formatted output test
        val mins = duration125 / 60
        val secs = duration125 % 60
        assertEquals("02:05", "%02d:%02d".format(mins, secs))
    }

    @Test
    fun callSnapshot_durationIsZero_whenNotConnectedOrZeroConnectTime() {
        val snapshotDialing = CallSnapshot(
            id = "call-2",
            number = "999",
            displayName = "Service",
            state = CallState.DIALING,
            isIncoming = false,
            connectTimeMillis = 0L
        )
        assertEquals(0L, snapshotDialing.getDurationSeconds(System.currentTimeMillis()))
    }

    @Test
    fun callSessionState_foregroundCallSelection_prioritizesActiveOrIncoming() {
        val holdingCall = CallSnapshot(
            id = "call-hold",
            number = "111",
            displayName = "Holding Caller",
            state = CallState.ON_HOLD,
            isIncoming = false
        )
        val incomingCall = CallSnapshot(
            id = "call-in",
            number = "222",
            displayName = "Incoming Caller",
            state = CallState.RINGING_INCOMING,
            isIncoming = true
        )

        val sessionState = CallSessionState(
            calls = listOf(holdingCall, incomingCall),
            activeCallId = "call-in"
        )

        assertEquals("call-in", sessionState.foregroundCall?.id)
        assertTrue(sessionState.hasActiveOrRingingCall)
        assertNotNull(sessionState.incomingCall)
        assertEquals("call-in", sessionState.incomingCall?.id)
    }

    @Test
    fun audioRoute_fromTelecomRoute_mapsAccurately() {
        assertEquals(AudioRoute.SPEAKER, AudioRoute.fromTelecomRoute(android.telecom.CallAudioState.ROUTE_SPEAKER))
        assertEquals(AudioRoute.BLUETOOTH, AudioRoute.fromTelecomRoute(android.telecom.CallAudioState.ROUTE_BLUETOOTH))
        assertEquals(AudioRoute.HEADSET, AudioRoute.fromTelecomRoute(android.telecom.CallAudioState.ROUTE_WIRED_HEADSET))
        assertEquals(AudioRoute.EARPIECE, AudioRoute.fromTelecomRoute(android.telecom.CallAudioState.ROUTE_EARPIECE))
    }
}
