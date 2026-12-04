package com.aura.phone.core.telecom

import android.net.Uri
import android.telecom.Call
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import com.aura.phone.core.model.CallSessionState
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.settings.AppSettings
import com.aura.phone.core.settings.SettingsRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CallPresentationCoordinatorTest {

    private class FakeSurfaceAdapter : PresentationSurfaceAdapter {
        var notificationsEnabled = true
        var failNextPopupShow = false
        var failNextPopupDismiss = false
        var failNextFullScreenLaunch = false

        var isPopupVisible = false
        var popupCallId: String? = null
        var popupUsesFsi = false
        var popupShowCount = 0
        var popupDismissCount = 0
        var fullScreenLaunchCount = 0
        var fullScreenMinimizeCount = 0
        var lastLaunchedCallId: String? = null
        var isOngoingServiceRunning = false
        var stopAllCount = 0

        val simultaneousHistory = mutableListOf<Boolean>()
        var simulatedFullScreenVisible = false

        private fun recordSimultaneousCheck() {
            simultaneousHistory += (isPopupVisible && simulatedFullScreenVisible)
        }

        override fun canShowIncomingNotifications(): Boolean = notificationsEnabled

        override fun showIncomingPopup(call: CallSnapshot, generation: Long, useFullScreenIntent: Boolean): Boolean {
            if (failNextPopupShow) {
                failNextPopupShow = false
                return false
            }
            isPopupVisible = true
            popupCallId = call.id
            popupUsesFsi = useFullScreenIntent
            popupShowCount++
            recordSimultaneousCheck()
            return true
        }

        override fun dismissIncomingPopup(expectedCallId: String?, reason: String): Boolean {
            if (failNextPopupDismiss) {
                failNextPopupDismiss = false
                return false
            }
            if (expectedCallId == null || popupCallId == null || popupCallId == expectedCallId) {
                isPopupVisible = false
                popupCallId = null
                popupUsesFsi = false
            }
            popupDismissCount++
            recordSimultaneousCheck()
            return true
        }

        override fun launchFullScreenCall(callId: String, generation: Long, intentAction: String?): Boolean {
            if (failNextFullScreenLaunch) {
                failNextFullScreenLaunch = false
                return false
            }
            fullScreenLaunchCount++
            lastLaunchedCallId = callId
            recordSimultaneousCheck()
            return true
        }

        override fun minimizeFullScreenCall(callId: String, generation: Long): Boolean {
            fullScreenMinimizeCount++
            simulatedFullScreenVisible = false
            recordSimultaneousCheck()
            return true
        }

        override fun syncOngoingService(session: CallSessionState, hasOngoingCall: Boolean) {
            isOngoingServiceRunning = hasOngoingCall
        }

        override fun stopAllCallNotifications(reason: String) {
            isPopupVisible = false
            popupCallId = null
            isOngoingServiceRunning = false
            stopAllCount++
            recordSimultaneousCheck()
        }
    }

    private class FakeSettingsRepo(initial: AppSettings = AppSettings()) : SettingsRepository {
        val flow = MutableStateFlow(initial)
        override val settings: Flow<AppSettings> = flow
        override suspend fun updateSettings(newSettings: AppSettings) { flow.value = newSettings }
        override suspend fun setSimpleMode(enabled: Boolean) {}
        override suspend fun setHighContrast(enabled: Boolean) {}
        override suspend fun setAnnounceCallerTTS(enabled: Boolean) {}
        override suspend fun setReducedMotion(enabled: Boolean) {}
        override suspend fun setProximitySensorEnabled(enabled: Boolean) {}
        override suspend fun setCustomVoicemailNumber(number: String) {}
        override suspend fun setThemeMode(mode: com.aura.phone.core.designsystem.theme.ThemeMode) {}
        override suspend fun setCallScreenTheme(theme: com.aura.phone.core.settings.CallScreenThemeId) {}
        override suspend fun setUseContactPhotoInCall(enabled: Boolean) {}
        override suspend fun setDotMatrixAvatars(enabled: Boolean) {}
        override suspend fun setDialpadTones(enabled: Boolean) {}
        override suspend fun setHapticFeedback(enabled: Boolean) {}
        override suspend fun setShowPostCallScreen(enabled: Boolean) {}
        override suspend fun setShowSuggestedContacts(enabled: Boolean) {}
        override suspend fun setDefaultSimId(simId: String?) {}
        override suspend fun setCustomCallTheme(config: com.aura.phone.core.settings.CustomCallThemeConfig) {}
    }

    private fun mockCall(
        @Suppress("DEPRECATION") initialState: Int = Call.STATE_RINGING,
        number: String = "+15550101234",
        incoming: Boolean = true
    ): Call {
        val call = mockk<Call>(relaxed = true)
        val details = mockk<Call.Details>(relaxed = true)
        val uri = mockk<Uri>(relaxed = true)
        every { uri.schemeSpecificPart } returns number
        every { details.handle } returns uri
        every { details.handlePresentation } returns TelecomManager.PRESENTATION_ALLOWED
        every { details.callDirection } returns if (incoming) Call.Details.DIRECTION_INCOMING else Call.Details.DIRECTION_OUTGOING
        every { details.can(any()) } returns true
        @Suppress("DEPRECATION")
        every { call.state } returns initialState
        every { call.details } returns details
        every { call.parent } returns null
        return call
    }

    private fun assertMutualExclusivityInvariant(
        coordinator: CallPresentationCoordinator,
        surface: FakeSurfaceAdapter
    ) {
        val s = coordinator.state.value
        assertFalse("Simultaneous popup & fullscreen in coordinator state: $s", s.hasSimultaneousPresentationViolation)
        assertEquals(0, s.invariantViolationCount)
        assertFalse("Simultaneous popup & fullscreen in surface history", surface.simultaneousHistory.any { it })
    }

    @Test
    fun unlockedDeviceWhileOtherAppOpenShowsOnlyPopupNeverFullscreen() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val diag = CallingDiagnostics(enabled = true)
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), diag, backgroundScope)

        coord.onDeviceStateChanged(isLocked = false, isScreenInteractive = true)
        coord.onDialerForegroundChanged(false)

        val call = mockCall(Call.STATE_RINGING)
        val callId = registry.registerCall(call)
        coord.onCallAdded(callId)
        advanceUntilIdle()

        assertEquals(CallPresentationMode.INCOMING_POPUP, coord.state.value.mode)
        assertTrue(surface.isPopupVisible)
        assertFalse(surface.popupUsesFsi)
        assertEquals(0, surface.fullScreenLaunchCount)
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun lockedDeviceShowsOnlyFullscreenWithNoCompetingPopupWhenActivityAttaches() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

        coord.onDeviceStateChanged(isLocked = true, isScreenInteractive = true)
        val call = mockCall(Call.STATE_RINGING)
        val callId = registry.registerCall(call)
        coord.onCallAdded(callId)

        assertEquals(CallPresentationMode.INCOMING_FULLSCREEN, coord.state.value.mode)
        assertEquals(1, surface.fullScreenLaunchCount)
        assertFalse(surface.isPopupVisible)

        // CallActivity attaches & becomes visible before 700ms FSI fallback timer fires
        surface.simulatedFullScreenVisible = true
        assertEquals(IntentValidationResult.VALID_LIVE, coord.onCallActivityCreated(callId))
        coord.onCallActivityVisibilityChanged(true, callId)
        advanceTimeBy(1_000L)
        advanceUntilIdle()

        assertEquals(0, surface.popupShowCount)
        assertFalse(surface.isPopupVisible)
        assertTrue(coord.state.value.isFullScreenVisible)
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun dialerOpenShowsFullscreenAndSuppressesPopupAcrossDialerStopTransition() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

        coord.onDeviceStateChanged(isLocked = false, isScreenInteractive = true)
        coord.onDialerForegroundChanged(true)

        val call = mockCall(Call.STATE_RINGING)
        val callId = registry.registerCall(call)
        coord.onCallAdded(callId)

        assertEquals(CallPresentationMode.INCOMING_FULLSCREEN, coord.state.value.mode)
        assertEquals(1, surface.fullScreenLaunchCount)
        assertFalse(surface.isPopupVisible)

        // MainActivity stops while CallActivity is still launching -> must NOT flash popup!
        coord.onDialerForegroundChanged(false)
        assertFalse(surface.isPopupVisible)

        surface.simulatedFullScreenVisible = true
        coord.onCallActivityVisibilityChanged(true, callId)
        advanceUntilIdle()

        assertEquals(0, surface.popupShowCount)
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun popupExpansionDismissesPopupBeforeLaunchingFullscreen() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

        coord.onDeviceStateChanged(isLocked = false, isScreenInteractive = true)
        val call = mockCall(Call.STATE_RINGING)
        val callId = registry.registerCall(call)
        coord.onCallAdded(callId)
        assertTrue(surface.isPopupVisible)

        val expanded = coord.requestExpandIncomingPopup(callId)
        assertTrue(expanded)
        assertFalse("Popup must be dismissed before full-screen opens", surface.isPopupVisible)
        assertEquals(1, surface.fullScreenLaunchCount)

        surface.simulatedFullScreenVisible = true
        coord.onCallActivityVisibilityChanged(true, callId)
        advanceUntilIdle()

        assertEquals(CallPresentationMode.INCOMING_FULLSCREEN, coord.state.value.mode)
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun staleUnansweredPopupIsRemovedWhenCallAnsweredFromFullscreenNotificationOrBluetooth() = runTest {
        // Test A: Answered from Notification / Popup -> clears popup, promotes CallActivity when ACTIVE
        run {
            val registry = CallRegistry()
            val surface = FakeSurfaceAdapter()
            val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)
            val controller = mockk<TelecomController>(relaxed = true) {
                every { sessionState } answers { registry.sessionState }
                every { answerCall(any()) } returns true
            }
            val dispatcher = CallActionDispatcher(null, registry, controller, scope = backgroundScope, presentationCoordinator = coord)

            val call = mockCall(Call.STATE_RINGING)
            val callId = registry.registerCall(call)
            coord.onCallAdded(callId)
            assertTrue(surface.isPopupVisible)

            assertTrue(dispatcher.dispatch(CallAction.AnswerCall(callId)) is CallActionResult.Dispatched)

            // Telecom transitions call -> ACTIVE
            @Suppress("DEPRECATION")
            every { call.state } returns Call.STATE_ACTIVE
            registry.reconcileCalls(listOf(call))
            registry.updateCallState()
            // Simulate onStateChanged transition via direct re-registration or state change:
            @Suppress("DEPRECATION")
            every { call.details.connectTimeMillis } returns 1_000L
            registry.updateCallState()

            assertFalse("Popup must never remain visible once call leaves RINGING", surface.isPopupVisible)
            assertEquals(CallPresentationMode.ACTIVE_FULLSCREEN, coord.state.value.mode)
            assertEquals(1, surface.fullScreenLaunchCount)
            assertMutualExclusivityInvariant(coord, surface)
        }

        // Test B: Answered via Bluetooth/external hardware -> removes popup automatically & shows active UI
        run {
            val registry = CallRegistry()
            val surface = FakeSurfaceAdapter()
            val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)
            val call = mockCall(Call.STATE_RINGING)
            val callId = registry.registerCall(call)
            coord.onCallAdded(callId)
            assertTrue(surface.isPopupVisible)

            // Bluetooth answers externally; Telecom pushes STATE_ACTIVE without UI button press
            @Suppress("DEPRECATION")
            every { call.state } returns Call.STATE_ACTIVE
            registry.updateCallState()

            assertFalse("Bluetooth answer must remove unanswered popup", surface.isPopupVisible)
            assertEquals(CallPresentationMode.ACTIVE_FULLSCREEN, coord.state.value.mode)
            assertEquals(1, surface.fullScreenLaunchCount)
            assertMutualExclusivityInvariant(coord, surface)
        }
    }

    @Test
    fun answerFailureRestoresSingleIncomingPresentationWithoutLeavingUserStranded() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)
        val controller = mockk<TelecomController>(relaxed = true) {
            every { sessionState } answers { registry.sessionState }
            every { answerCall(any()) } returns false
        }
        val dispatcher = CallActionDispatcher(null, registry, controller, scope = backgroundScope, presentationCoordinator = coord)

        val call = mockCall(Call.STATE_RINGING)
        val callId = registry.registerCall(call)
        coord.onCallAdded(callId)
        assertTrue(surface.isPopupVisible)

        val res = dispatcher.dispatch(CallAction.AnswerCall(callId))
        assertTrue(res is CallActionResult.Rejected)

        // Telecom is still RINGING; coordinator keeps single incoming presentation active
        assertEquals(CallPresentationMode.INCOMING_POPUP, coord.state.value.mode)
        assertTrue(surface.isPopupVisible)
        assertFalse(coord.state.value.pendingAnswerCallIds.contains(callId))
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun rejectRemoteCancelAndDisconnectCleanUpAllIncomingPresentations() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

        val call = mockCall(Call.STATE_RINGING)
        val callId = registry.registerCall(call)
        coord.onCallAdded(callId)
        assertTrue(surface.isPopupVisible)

        // Caller cancels remotely
        val cause = mockk<DisconnectCause>(relaxed = true) { every { code } returns DisconnectCause.CANCELED }
        @Suppress("DEPRECATION")
        every { call.state } returns Call.STATE_DISCONNECTED
        every { call.details.disconnectCause } returns cause
        registry.updateCallState()
        registry.unregisterCall(call)
        coord.onCallRemoved(callId)

        assertFalse(surface.isPopupVisible)
        assertEquals(CallPresentationMode.NONE, coord.state.value.mode)
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun lockAndUnlockTransitionsMaintainSinglePresentationInvariant() = runTest {
        // Unlocked popup -> device locks -> dismisses popup, switches to fullscreen
        run {
            val registry = CallRegistry()
            val surface = FakeSurfaceAdapter()
            val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

            val call = mockCall(Call.STATE_RINGING)
            val callId = registry.registerCall(call)
            coord.onCallAdded(callId)
            assertEquals(CallPresentationMode.INCOMING_POPUP, coord.state.value.mode)
            assertTrue(surface.isPopupVisible)

            coord.onDeviceStateChanged(isLocked = true, isScreenInteractive = true)
            assertFalse(surface.isPopupVisible)
            assertEquals(CallPresentationMode.INCOMING_FULLSCREEN, coord.state.value.mode)
            assertEquals(1, surface.fullScreenLaunchCount)
            assertMutualExclusivityInvariant(coord, surface)
        }

        // Locked fullscreen -> user unlocks while ringing -> stays fullscreen, never spawns competing popup
        run {
            val registry = CallRegistry()
            val surface = FakeSurfaceAdapter()
            val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

            coord.onDeviceStateChanged(isLocked = true, isScreenInteractive = true)
            val call = mockCall(Call.STATE_RINGING)
            val callId = registry.registerCall(call)
            coord.onCallAdded(callId)
            surface.simulatedFullScreenVisible = true
            coord.onCallActivityVisibilityChanged(true, callId)

            coord.onDeviceStateChanged(isLocked = false, isScreenInteractive = true)
            assertEquals(CallPresentationMode.INCOMING_FULLSCREEN, coord.state.value.mode)
            assertFalse(surface.isPopupVisible)
            assertEquals(1, surface.fullScreenLaunchCount)
            assertMutualExclusivityInvariant(coord, surface)
        }
    }

    @Test
    fun callWaitingAndMultipleCallsNeverCorruptPresentationOwnership() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

        val callA = mockCall(Call.STATE_ACTIVE, number = "111", incoming = false)
        val idA = registry.registerCall(callA)
        coord.onCallAdded(idA)
        surface.simulatedFullScreenVisible = true
        coord.onCallActivityVisibilityChanged(true, idA)
        assertEquals(CallPresentationMode.ACTIVE_FULLSCREEN, coord.state.value.mode)

        // Call B arrives while CallActivity is visible -> Call Waiting stays in CallActivity, no competing popup!
        val callB = mockCall(Call.STATE_RINGING, number = "222", incoming = true)
        val idB = registry.registerCall(callB)
        coord.onCallAdded(idB)
        assertFalse(surface.isPopupVisible)
        assertEquals(CallPresentationMode.ACTIVE_FULLSCREEN, coord.state.value.mode)
        assertEquals(idB, coord.state.value.ownerCallId)

        // Reject Call B -> Call A remains active & visible
        registry.unregisterCall(callB)
        coord.onCallRemoved(idB)
        assertEquals(CallPresentationMode.ACTIVE_FULLSCREEN, coord.state.value.mode)
        assertEquals(idA, coord.state.value.ownerCallId)
        assertTrue(surface.isOngoingServiceRunning)
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun callWaitingWhileMinimizedShowsPopupForSecondCallAndEndingItKeepsFirstCallAlive() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

        val callA = mockCall(Call.STATE_ACTIVE, number = "111", incoming = false)
        val idA = registry.registerCall(callA)
        coord.onCallAdded(idA)
        surface.simulatedFullScreenVisible = true
        coord.onCallActivityVisibilityChanged(true, idA)

        // User minimizes Call A
        assertTrue(coord.requestMinimizeCallScreen(idA))
        assertEquals(CallPresentationMode.ACTIVE_MINIMIZED, coord.state.value.mode)
        assertTrue(surface.isOngoingServiceRunning)

        // Call B rings while minimized in another app
        val callB = mockCall(Call.STATE_RINGING, number = "222", incoming = true)
        val idB = registry.registerCall(callB)
        coord.onCallAdded(idB)
        assertTrue(surface.isPopupVisible)
        assertEquals(idB, surface.popupCallId)
        assertTrue(surface.isOngoingServiceRunning)

        // Call B disconnects -> popup removed cleanly, Call A stays ACTIVE_MINIMIZED & FGS running
        registry.unregisterCall(callB)
        coord.onCallRemoved(idB)
        assertFalse(surface.isPopupVisible)
        assertEquals(CallPresentationMode.ACTIVE_MINIMIZED, coord.state.value.mode)
        assertTrue(surface.isOngoingServiceRunning)
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun overlayRemovalFailureAbortsCompetingLaunchWhileRingingAndPreservesControls() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

        val call = mockCall(Call.STATE_RINGING)
        val callId = registry.registerCall(call)
        coord.onCallAdded(callId)
        assertTrue(surface.isPopupVisible)

        // Simulate NotificationManager throwing/failing when dismissing popup during expand or lock
        surface.failNextPopupDismiss = true
        assertFalse(coord.requestExpandIncomingPopup(callId))
        assertEquals(0, surface.fullScreenLaunchCount)
        assertTrue(surface.isPopupVisible)
        assertNotNull(coord.state.value.lastError)
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun activityLaunchFailureFallsBackToFullScreenIntentWithoutCrash() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

        coord.onDeviceStateChanged(isLocked = true, isScreenInteractive = true)
        surface.failNextFullScreenLaunch = true

        val call = mockCall(Call.STATE_RINGING)
        val callId = registry.registerCall(call)
        coord.onCallAdded(callId)

        assertTrue(surface.isPopupVisible)
        assertTrue(surface.popupUsesFsi)
        assertNotNull(coord.state.value.lastError)
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun staleIntentAfterCallEndedIsRejectedAndDoesNotOpenUi() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val diag = CallingDiagnostics(enabled = true)
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), diag, backgroundScope)

        assertEquals(IntentValidationResult.STALE_REJECTED, coord.onCallActivityCreated("dead-call-999", 5L))
        assertFalse(coord.validateActionTarget("dead-call-999"))
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun serviceRebindRecoveryAdoptsActiveCallWithoutSpuriousIncomingPopup() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

        val call = mockCall(Call.STATE_ACTIVE, number = "5550199", incoming = true)
        registry.reconcileCalls(listOf(call))
        coord.reconcileNow("onBind")

        assertFalse(surface.isPopupVisible)
        assertEquals(CallPresentationMode.ACTIVE_FULLSCREEN, coord.state.value.mode)
        assertEquals(1, surface.fullScreenLaunchCount)
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun rapidLockUnlockAndDuplicateRequestsDoNotLaunchDuplicateActivitiesOrPopups() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

        val call = mockCall(Call.STATE_RINGING, number = "5550111", incoming = true)
        val callId = registry.registerCall(call)

        // Rapid duplicate onCallAdded + rapid unlock/lock/unlock jitter while CallActivity launches
        coord.onDeviceStateChanged(isLocked = true, isScreenInteractive = true)
        coord.onCallAdded(callId)
        coord.onCallAdded(callId)
        coord.onDeviceStateChanged(isLocked = false, isScreenInteractive = true)
        coord.onDeviceStateChanged(isLocked = true, isScreenInteractive = true)

        assertEquals(1, surface.fullScreenLaunchCount)
        assertFalse(surface.isPopupVisible)
        surface.simulatedFullScreenVisible = true
        coord.onCallActivityVisibilityChanged(true, callId)
        coord.onDeviceStateChanged(isLocked = false, isScreenInteractive = true)
        advanceUntilIdle()

        assertEquals(1, surface.fullScreenLaunchCount)
        assertFalse(surface.isPopupVisible)
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun contactLookupUpdatingWhileAnsweredFromFullscreenNeverResurrectsPopup() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)
        val controller = mockk<TelecomController>(relaxed = true) {
            every { sessionState } answers { registry.sessionState }
            every { answerCall(any()) } returns true
        }
        val dispatcher = CallActionDispatcher(null, registry, controller, scope = backgroundScope, presentationCoordinator = coord)

        coord.onDeviceStateChanged(isLocked = false, isScreenInteractive = true)
        coord.onDialerForegroundChanged(true)

        val call = mockCall(Call.STATE_RINGING, number = "+15550198", incoming = true)
        val callId = registry.registerCall(call)
        coord.onCallAdded(callId)
        surface.simulatedFullScreenVisible = true
        coord.onCallActivityVisibilityChanged(true, callId)

        // Answer pressed in full-screen; meanwhile dialer backgrounded + late contact identity completes
        assertTrue(dispatcher.dispatch(CallAction.AnswerCall(callId)) is CallActionResult.Dispatched)
        coord.onDialerForegroundChanged(false)
        registry.updateCallerIdentity(callId, "+15550198", "Jane Doe", isSavedContact = true)

        assertFalse("Late contact resolution during Answer must never spawn a popup", surface.isPopupVisible)
        @Suppress("DEPRECATION")
        every { call.state } returns Call.STATE_ACTIVE
        registry.updateCallState()
        assertEquals(CallPresentationMode.ACTIVE_FULLSCREEN, coord.state.value.mode)
        assertFalse(surface.isPopupVisible)
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun notificationsDisabledFallsBackToFullscreenEvenWhenUnlocked() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter().apply { notificationsEnabled = false }
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

        val call = mockCall(Call.STATE_RINGING)
        val callId = registry.registerCall(call)
        coord.onCallAdded(callId)

        assertEquals(CallPresentationMode.INCOMING_FULLSCREEN, coord.state.value.mode)
        assertEquals(1, surface.fullScreenLaunchCount)
        assertFalse(surface.isPopupVisible)
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun addCallMinimizeDoesNotMoveTaskToBackAndPromotesSecondOutgoingCallCleanly() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

        val call1 = mockCall(Call.STATE_ACTIVE, number = "5550101", incoming = false)
        val call1Id = registry.registerCall(call1)
        coord.onCallAdded(call1Id)
        surface.simulatedFullScreenVisible = true
        coord.onCallActivityVisibilityChanged(true, call1Id)
        val initialLaunches = surface.fullScreenLaunchCount

        assertTrue(coord.requestMinimizeForAddCall(call1Id))
        assertEquals(0, surface.fullScreenMinimizeCount)
        assertEquals(CallPresentationMode.ACTIVE_MINIMIZED, coord.state.value.mode)
        assertEquals(call1Id, coord.state.value.minimizedCallId)

        // Switching to MainActivity dialpad keeps Call 1 minimized instead of bouncing back to CallActivity
        coord.onDialerForegroundChanged(true)
        surface.simulatedFullScreenVisible = false
        coord.onCallActivityVisibilityChanged(false, call1Id)
        advanceUntilIdle()
        assertEquals(initialLaunches, surface.fullScreenLaunchCount)
        assertEquals(CallPresentationMode.ACTIVE_MINIMIZED, coord.state.value.mode)

        // Placing Call 2 puts Call 1 on hold and opens CallActivity for Call 2
        @Suppress("DEPRECATION")
        every { call1.state } returns Call.STATE_HOLDING
        val call2 = mockCall(Call.STATE_DIALING, number = "5550202", incoming = false)
        val call2Id = registry.registerCall(call2)
        coord.onCallAdded(call2Id)

        assertEquals(CallPresentationMode.OUTGOING_FULLSCREEN, coord.state.value.mode)
        assertEquals(call2Id, coord.state.value.ownerCallId)
        assertEquals(initialLaunches + 1, surface.fullScreenLaunchCount)
        assertNull(coord.state.value.minimizedCallId)

        // When CallActivity becomes visible and Call 2 disconnects, Call 1 stays visible on screen
        surface.simulatedFullScreenVisible = true
        coord.onCallActivityVisibilityChanged(true, call2Id)
        @Suppress("DEPRECATION")
        every { call1.state } returns Call.STATE_ACTIVE
        registry.unregisterCall(call2)
        coord.onCallRemoved(call2Id)

        assertEquals(CallPresentationMode.ACTIVE_FULLSCREEN, coord.state.value.mode)
        assertEquals(call1Id, coord.state.value.ownerCallId)
        assertNull(coord.state.value.minimizedCallId)
        assertMutualExclusivityInvariant(coord, surface)
    }

    @Test
    fun requestMinimizeForAddCallRejectsRingingOrTerminatedCall() = runTest {
        val registry = CallRegistry()
        val surface = FakeSurfaceAdapter()
        val coord = CallPresentationCoordinator(registry, surface, FakeSettingsRepo(), CallingDiagnostics(true), backgroundScope)

        val ringingCall = mockCall(Call.STATE_RINGING, number = "5550303", incoming = true)
        val ringingId = registry.registerCall(ringingCall)
        assertFalse(coord.requestMinimizeForAddCall(ringingId))
        assertFalse(coord.requestMinimizeForAddCall("non-existent-id"))
    }
}
