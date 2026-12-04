package com.aura.phone.core

import android.telecom.Call
import android.telecom.DisconnectCause
import com.aura.phone.core.model.CallState
import com.aura.phone.core.telecom.CallRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Automated regression test suite for Batch 10 Edge Cases (EC-226 through EC-250).
 * Covers Android Telecom DisconnectCause mapping, carrier restrictions, and multi-call lifecycle transitions.
 */
class Batch10EdgeCasesTest {

    private val registry = CallRegistry()

    // --- EC-226 to EC-250: DisconnectCause Mapping & Network Rejection UX ---
    @Test
    fun testEC226_to_EC250_disconnectCauseMapping() {
        // Null cause fallback
        assertEquals("Call ended", registry.mapDisconnectCause(null))

        // Custom description overrides default code label
        assertEquals("Server Timeout (504)", registry.mapDisconnectCode(DisconnectCause.ERROR, "Server Timeout (504)"))

        // Standard Telecom disconnect causes
        assertEquals("Busy", registry.mapDisconnectCode(DisconnectCause.BUSY))
        assertEquals("Call declined", registry.mapDisconnectCode(DisconnectCause.REJECTED))
        assertEquals("Missed call", registry.mapDisconnectCode(DisconnectCause.MISSED))
        assertEquals("Call ended", registry.mapDisconnectCode(DisconnectCause.LOCAL))
        assertEquals("Call ended", registry.mapDisconnectCode(DisconnectCause.REMOTE))
        assertEquals("Call failed", registry.mapDisconnectCode(DisconnectCause.RESTRICTED))
        assertEquals("Call cancelled", registry.mapDisconnectCode(DisconnectCause.CANCELED))
        assertEquals("Call failed", registry.mapDisconnectCode(DisconnectCause.ERROR))
        assertEquals("Answered elsewhere", registry.mapDisconnectCode(DisconnectCause.ANSWERED_ELSEWHERE))
        assertEquals("Transferred elsewhere", registry.mapDisconnectCode(DisconnectCause.CALL_PULLED))
        assertEquals("Call failed", registry.mapDisconnectCode(DisconnectCause.CONNECTION_MANAGER_NOT_SUPPORTED))

        // Internal Telecom tokens like LOCAL / NORMAL must never pass through raw
        assertEquals("Call ended", registry.mapDisconnectCode(DisconnectCause.LOCAL, "LOCAL"))
        assertEquals("Call cancelled", registry.mapDisconnectCode(DisconnectCause.CANCELED, "UNOBTAINABLE_NUMBER"))

        // Unknown code fallback
        assertEquals("Call ended", registry.mapDisconnectCode(9999))
    }

    // --- EC-230 to EC-245: Telecom Lifecycle State Transitions ---
    @Test
    fun testEC230_to_EC245_lifecycleStateSequence() {
        // Lifecycle progression: STATE_NEW -> STATE_DIALING -> STATE_CONNECTING -> STATE_ACTIVE -> STATE_HOLDING -> STATE_DISCONNECTED
        val stateNew = registry.mapTelecomState(0 /* STATE_NEW */)
        assertEquals(CallState.CONNECTING, stateNew)

        val stateDialing = registry.mapTelecomState(Call.STATE_DIALING)
        assertEquals(CallState.DIALING, stateDialing)

        val stateConnecting = registry.mapTelecomState(Call.STATE_CONNECTING)
        assertEquals(CallState.CONNECTING, stateConnecting)

        val stateActive = registry.mapTelecomState(Call.STATE_ACTIVE)
        assertEquals(CallState.ACTIVE, stateActive)

        val stateHolding = registry.mapTelecomState(Call.STATE_HOLDING)
        assertEquals(CallState.ON_HOLD, stateHolding)

        val stateDisconnecting = registry.mapTelecomState(Call.STATE_DISCONNECTING)
        assertEquals(CallState.DISCONNECTING, stateDisconnecting)

        val stateDisconnected = registry.mapTelecomState(Call.STATE_DISCONNECTED)
        assertEquals(CallState.DISCONNECTED, stateDisconnected)
    }
}
