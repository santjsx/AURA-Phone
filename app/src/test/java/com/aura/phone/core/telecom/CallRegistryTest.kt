package com.aura.phone.core.telecom

import android.telecom.Call
import android.telecom.TelecomManager
import android.telecom.CallAudioState
import com.aura.phone.core.model.AudioRoute
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallRegistryTest {

    @Test
    fun restrictedIncomingCallKeepsDirectionAndPrivateIdentityAfterAnswer() {
        val registry = CallRegistry()
        val call = mockk<Call>(relaxed = true)
        every { call.state } returns Call.STATE_RINGING
        every { call.details.handlePresentation } returns TelecomManager.PRESENTATION_RESTRICTED
        every { call.details.handle.schemeSpecificPart } returns "5550107"
        every { call.details.accountHandle } returns null
        val id = registry.registerCall(call)
        every { call.state } returns Call.STATE_ACTIVE
        registry.updateCallState()
        val answered = registry.sessionState.value.foregroundCall!!
        assertEquals(id, answered.id)
        assertTrue(answered.isIncoming)
        assertEquals("", answered.number)
        assertEquals("Private Number", answered.displayName)
    }

    @Test
    fun removingWaitingCallRestoresFirstCallAsForeground() {
        val registry = CallRegistry()
        val active = mockk<Call>(relaxed = true)
        val waiting = mockk<Call>(relaxed = true)
        every { active.state } returns Call.STATE_ACTIVE
        every { waiting.state } returns Call.STATE_RINGING
        every { active.details.accountHandle } returns null
        every { waiting.details.accountHandle } returns null
        val activeId = registry.registerCall(active)
        val waitingId = registry.registerCall(waiting)
        assertEquals(waitingId, registry.sessionState.value.foregroundCall?.id)
        registry.unregisterCall(waiting)
        assertEquals(activeId, registry.sessionState.value.foregroundCall?.id)
    }

    @Test
    fun updateAudioState_updatesSessionStateFlow() {
        val registry = CallRegistry()

        // Initially earpiece and unmuted
        assertEquals(AudioRoute.EARPIECE, registry.sessionState.value.audioRoute)
        assertFalse(registry.sessionState.value.isMuted)

        // Mock CallAudioState using MockK
        val audioState = mockk<CallAudioState>()
        every { audioState.isMuted } returns true
        every { audioState.route } returns CallAudioState.ROUTE_SPEAKER
        every { audioState.supportedRouteMask } returns (CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_EARPIECE)

        registry.updateAudioState(audioState)

        val updated = registry.sessionState.value
        assertTrue(updated.isMuted)
        assertEquals(AudioRoute.SPEAKER, updated.audioRoute)
        assertTrue(updated.availableAudioRoutes.contains(AudioRoute.SPEAKER))
        assertTrue(updated.availableAudioRoutes.contains(AudioRoute.EARPIECE))
        assertFalse(updated.availableAudioRoutes.contains(AudioRoute.BLUETOOTH))
    }

    @Test
    fun platformRingingAfterCallScreeningStillPresentsAnswerAndDecline() {
        assertEquals(com.aura.phone.core.model.CallState.RINGING_INCOMING,
            CallRegistry().mapTelecomState(Call.STATE_SIMULATED_RINGING))
    }

    @Test
    fun clearAll_resetsState() {
        val registry = CallRegistry()
        registry.clearAll()
        assertTrue(registry.sessionState.value.calls.isEmpty())
        assertFalse(registry.sessionState.value.hasActiveOrRingingCall)
    }
}
