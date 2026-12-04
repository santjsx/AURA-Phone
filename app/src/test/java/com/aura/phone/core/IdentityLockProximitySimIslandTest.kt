package com.aura.phone.core

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import android.telecom.Call
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.model.SimAccount
import com.aura.phone.core.telecom.AndroidTelecomController
import com.aura.phone.core.telecom.CallRegistry
import com.aura.phone.core.telecom.ProximityController
import com.aura.phone.ui.call.resolveCallerIdentity
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentityLockProximitySimIslandTest {

    @Test
    fun savedContactNameOverridesNetworkCallerIdAndSuppressesCallerIdBadge() {
        val registry = CallRegistry()
        val call = mockk<Call>(relaxed = true)
        every { call.state } returns Call.STATE_RINGING
        every { call.details.handlePresentation } returns TelecomManager.PRESENTATION_ALLOWED
        every { call.details.handle } returns mockk<Uri>().also { every { it.schemeSpecificPart } returns "+15551234567" }
        every { call.details.callerDisplayName } returns "Carrier CNAP Biz"
        every { call.details.callerDisplayNamePresentation } returns TelecomManager.PRESENTATION_ALLOWED
        every { call.details.accountHandle } returns null

        val callId = registry.registerCall(call)
        // Before ContactsContract lookup completes, non-contact CNAP shows
        val initial = registry.sessionState.value.foregroundCall!!
        assertEquals("Carrier CNAP Biz", initial.displayName)
        assertFalse(initial.isSavedContact)
        assertEquals("Carrier CNAP Biz", initial.networkCallerId)

        // Authoritative saved contact lookup arrives -> saved name must win & suppress CNAP
        registry.updateCallerIdentity(
            callId = callId,
            number = "+15551234567",
            savedContactName = "Aarav Sharma",
            isSavedContact = true,
            numberLabel = "Work"
        )

        // Subsequent Telecom details refresh must not overwrite saved contact name with CNAP
        registry.updateCallState()

        val updated = registry.sessionState.value.foregroundCall!!
        assertTrue(updated.isSavedContact)
        assertEquals("Aarav Sharma", updated.displayName)
        assertNull(updated.networkCallerId)

        val rendered = resolveCallerIdentity(updated)
        assertEquals("Aarav Sharma", rendered.displayName)
        assertFalse(rendered.formattedNumberWithLabel.contains("Caller ID"))
        assertTrue(rendered.formattedNumberWithLabel.contains("Work"))
    }

    @Test
    fun unsavedCallerDisplaysNetworkCallerIdCleanly() {
        val registry = CallRegistry()
        val call = mockk<Call>(relaxed = true)
        every { call.state } returns Call.STATE_RINGING
        every { call.details.handlePresentation } returns TelecomManager.PRESENTATION_ALLOWED
        every { call.details.handle } returns mockk<Uri>().also { every { it.schemeSpecificPart } returns "+15559876543" }
        every { call.details.callerDisplayName } returns "City Clinic"
        every { call.details.callerDisplayNamePresentation } returns TelecomManager.PRESENTATION_ALLOWED
        every { call.details.accountHandle } returns null

        val callId = registry.registerCall(call)
        registry.updateCallerIdentity(
            callId = callId,
            number = "+15559876543",
            savedContactName = null,
            isSavedContact = false,
            numberLabel = null
        )

        val snap = registry.sessionState.value.foregroundCall!!
        assertFalse(snap.isSavedContact)
        assertEquals("City Clinic", snap.displayName)
        assertEquals("City Clinic", snap.networkCallerId)

        val rendered = resolveCallerIdentity(snap)
        assertEquals("City Clinic", rendered.displayName)
        assertTrue(rendered.formattedNumberWithLabel.startsWith("Caller ID"))
    }

    @Test
    fun restrictedCallNeverLeaksSavedContactOverride() {
        val registry = CallRegistry()
        val call = mockk<Call>(relaxed = true)
        every { call.state } returns Call.STATE_RINGING
        every { call.details.handlePresentation } returns TelecomManager.PRESENTATION_RESTRICTED
        every { call.details.callerDisplayName } returns "Spoofed Name"
        every { call.details.callerDisplayNamePresentation } returns TelecomManager.PRESENTATION_ALLOWED
        every { call.details.accountHandle } returns null

        val callId = registry.registerCall(call)
        registry.updateCallerIdentity(
            callId = callId,
            number = "",
            savedContactName = "Should Not Show",
            isSavedContact = true,
            numberLabel = "Mobile"
        )

        val snap = registry.sessionState.value.foregroundCall!!
        assertFalse(snap.isSavedContact)
        assertEquals("Private Number", snap.displayName)
        assertNull(snap.networkCallerId)
    }

    @Test
    fun proximityImmediateReleaseDropsWakeLockWithoutWaitFlag() {
        val context = mockk<Context>(relaxed = true)
        val pm = mockk<PowerManager>(relaxed = true)
        val wakeLock = mockk<PowerManager.WakeLock>(relaxed = true)
        every { context.getSystemService(Context.POWER_SERVICE) } returns pm
        every { pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK) } returns true
        every { pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, any()) } returns wakeLock

        var held = false
        every { wakeLock.isHeld } answers { held }
        every { wakeLock.acquire() } answers { held = true }
        every { wakeLock.release() } answers { held = false }
        every { wakeLock.release(any()) } answers { held = false }

        val controller = ProximityController(context)
        controller.onCallStateOrRouteChanged(isCallActive = true, route = AudioRoute.EARPIECE)
        assertTrue(controller.isHeld)

        // Switching to speaker uses WAIT_FOR_NO_PROXIMITY_FLAG
        controller.onCallStateOrRouteChanged(isCallActive = true, route = AudioRoute.SPEAKER)
        verify { wakeLock.release(ProximityController.WAIT_FOR_NO_PROXIMITY_FLAG) }

        // Re-acquire then force immediate release on unbind/setting off
        controller.onCallStateOrRouteChanged(isCallActive = true, route = AudioRoute.EARPIECE)
        assertTrue(controller.isHeld)
        controller.releaseImmediately()
        verify(exactly = 1) { wakeLock.release() }
        assertFalse(controller.isHeld)
    }

    @Test
    fun selectAccountForwardsUseAsDefaultFlagToTelecom() {
        val context = mockk<Context>(relaxed = true)
        val registry = CallRegistry()
        val controller = AndroidTelecomController(context, registry)
        val call = mockk<Call>(relaxed = true)
        val handle = mockk<PhoneAccountHandle>(relaxed = true)
        every { call.state } returns Call.STATE_SELECT_PHONE_ACCOUNT
        every { call.details.accountHandle } returns null
        every { handle.id } returns "sim_1"

        val callId = registry.registerCall(call)
        val sim = SimAccount(id = "sim_1", label = "Airtel", slotIndex = 0, handle = handle)

        assertTrue(controller.selectAccount(callId, sim, setAsDefault = true))
        verify { call.phoneAccountSelected(handle, true) }

        assertTrue(controller.selectAccount(callId, sim, setAsDefault = false))
        verify { call.phoneAccountSelected(handle, false) }
    }

    @Test
    fun resolveCallerIdentityUsesDefaultMobileLabelForSavedContacts() {
        val saved = CallSnapshot(
            id = "c1",
            number = "+14155550100",
            displayName = "Alex Mercer",
            state = CallState.ACTIVE,
            isIncoming = false,
            isSavedContact = true,
            networkCallerId = null
        )
        val identity = resolveCallerIdentity(saved)
        assertEquals("Alex Mercer", identity.displayName)
        assertFalse(identity.isUnknownNumber)
        assertTrue(identity.formattedNumberWithLabel.endsWith("Mobile"))
    }
}
