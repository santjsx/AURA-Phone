package com.aura.phone.core.telecom

import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import androidx.core.content.ContextCompat
import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.contacts.ResolvedContactIdentity
import com.aura.phone.core.model.AudioEndpointInfo
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.notification.CallNotificationManager
import com.aura.phone.core.poster.PosterRepository
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.reminders.ReminderRepository
import com.aura.phone.core.reminders.model.CallReminder
import com.aura.phone.core.screening.SpamShieldRepository
import com.aura.phone.core.screening.model.BlockedNumberItem
import com.aura.phone.core.screening.model.ScreeningLogEntry
import com.aura.phone.core.screening.model.ScreeningSettings
import com.aura.phone.core.settings.AppSettings
import com.aura.phone.core.settings.CallExtrasRepository
import com.aura.phone.core.settings.SettingsRepository
import com.aura.phone.ui.call.CallUiIntent
import com.aura.phone.ui.call.CallViewModel
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CallingEngineRegressionTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun mockTelecomCall(
        initialState: Int,
        number: String = "+15550101234",
        isIncoming: Boolean = false,
        canHold: Boolean = true,
        canMute: Boolean = true,
        connectTimeMillis: Long = 0L
    ): Pair<Call, Call.Callback?> {
        val call = mockk<Call>(relaxed = true)
        val details = mockk<Call.Details>(relaxed = true)
        val uri = mockk<Uri>(relaxed = true)
        every { uri.schemeSpecificPart } returns number
        every { details.handle } returns uri
        every { details.handlePresentation } returns TelecomManager.PRESENTATION_ALLOWED
        every { details.callDirection } returns if (isIncoming) Call.Details.DIRECTION_INCOMING else Call.Details.DIRECTION_OUTGOING
        every { details.can(Call.Details.CAPABILITY_HOLD) } returns canHold
        every { details.can(Call.Details.CAPABILITY_SUPPORT_HOLD) } returns canHold
        every { details.can(Call.Details.CAPABILITY_MUTE) } returns canMute
        every { details.connectTimeMillis } returns connectTimeMillis
        every { details.accountHandle } returns null
        every { call.state } returns initialState
        every { call.details } returns details
        every { call.parent } returns null
        return call to null
    }

    private fun captureCallback(call: Call): () -> Call.Callback {
        val slot = slot<Call.Callback>()
        every { call.registerCallback(capture(slot), any()) } returns Unit
        every { call.registerCallback(capture(slot)) } returns Unit
        return { slot.captured }
    }

    @Test
    fun outgoingCallTransitionsToActiveViaCallbackAndStartsDurationOnlyAfterActive() = runTest {
        var elapsed = 10_000L
        val registry = CallRegistry(elapsedRealtimeProvider = { elapsed })
        val call = mockTelecomCall(Call.STATE_DIALING, isIncoming = false).first
        val getCb = captureCallback(call)

        val callId = registry.registerCall(call)
        val dialingSnap = registry.sessionState.value.foregroundCall!!
        assertEquals(CallState.DIALING, dialingSnap.state)
        assertEquals(0L, dialingSnap.getDurationSeconds(nowElapsedRealtimeMillis = elapsed + 10_000L))

        // Remote accepts -> Telecom invokes onStateChanged(STATE_ACTIVE)
        every { call.state } returns Call.STATE_ACTIVE
        elapsed += 5_000L
        getCb().onStateChanged(call, Call.STATE_ACTIVE)

        val activeSnap = registry.sessionState.value.foregroundCall!!
        assertEquals(callId, activeSnap.id)
        assertEquals(CallState.ACTIVE, activeSnap.state)
        assertEquals(0L, activeSnap.getDurationSeconds(nowElapsedRealtimeMillis = elapsed))

        elapsed += 12_000L
        assertEquals(12L, activeSnap.getDurationSeconds(nowElapsedRealtimeMillis = elapsed))
    }

    @Test
    fun incomingCallTransitionsToActiveAndSharesCommandInfrastructureWithOutgoing() = runTest {
        val registry = CallRegistry()
        registry.setServiceBound(true)
        val context = mockk<Context>(relaxed = true)
        val controller = spiedFakeTelecomController(registry)
        val dispatcher = CallActionDispatcher(
            context = context,
            callRegistry = registry,
            telecomController = controller,
            scope = backgroundScope
        )

        val call = mockTelecomCall(Call.STATE_RINGING, isIncoming = true, canHold = true, canMute = true).first
        val getCb = captureCallback(call)
        val callId = registry.registerCall(call)

        // Answer incoming call
        val answerRes = dispatcher.dispatch(CallAction.AnswerCall(callId))
        assertTrue(answerRes is CallActionResult.Dispatched)
        verify(exactly = 1) { controller.answerCall(callId) }

        // Duplicate answer while awaiting confirmation is suppressed
        val dupRes = dispatcher.dispatch(CallAction.AnswerCall(callId))
        assertTrue(dupRes is CallActionResult.NoOpAlreadyInState)

        // Telecom transitions call to ACTIVE (even skipping CONNECTING)
        every { call.state } returns Call.STATE_ACTIVE
        getCb().onStateChanged(call, Call.STATE_ACTIVE)
        advanceUntilIdle()
        assertTrue(dispatcher.pendingOperations.value.isEmpty())

        // Recipient-side Mute, Hold, Speaker, DTMF, and End Call all dispatch on the same callId
        assertTrue(dispatcher.dispatch(CallAction.SetMuted(true)) is CallActionResult.Dispatched)
        registry.updateMuteState(true)
        advanceUntilIdle()
        assertTrue(registry.sessionState.value.isMuted)

        assertTrue(dispatcher.dispatch(CallAction.SelectAudioRoute(AudioRoute.SPEAKER)) is CallActionResult.Dispatched)
        registry.updateCallEndpoint(AudioEndpointInfo("spk", "Speaker", AudioRoute.SPEAKER, isActive = true))
        advanceUntilIdle()
        assertEquals(AudioRoute.SPEAKER, registry.sessionState.value.audioRoute)

        assertTrue(dispatcher.dispatch(CallAction.HoldCall(callId)) is CallActionResult.Dispatched)
        every { call.state } returns Call.STATE_HOLDING
        // Simulate OEM clearing CAPABILITY_HOLD while STATE_HOLDING
        every { call.details.can(Call.Details.CAPABILITY_HOLD) } returns false
        getCb().onStateChanged(call, Call.STATE_HOLDING)
        advanceUntilIdle()
        assertEquals(CallState.ON_HOLD, registry.sessionState.value.foregroundCall?.state)

        // Recipient MUST still be able to Resume (Unhold) even when CAPABILITY_HOLD is false in HOLDING!
        assertTrue(dispatcher.dispatch(CallAction.UnholdCall(callId)) is CallActionResult.Dispatched)
        every { call.state } returns Call.STATE_ACTIVE
        getCb().onStateChanged(call, Call.STATE_ACTIVE)
        advanceUntilIdle()
        assertEquals(CallState.ACTIVE, registry.sessionState.value.foregroundCall?.state)

        // Disconnect
        assertTrue(dispatcher.dispatch(CallAction.DisconnectCall(callId)) is CallActionResult.Dispatched)
        verify(exactly = 1) { controller.disconnectCall(callId) }
    }

    @Test
    fun staleCommandForCallANeverAffectsCallB() = runTest {
        val registry = CallRegistry()
        registry.setServiceBound(true)
        val controller = spiedFakeTelecomController(registry)
        val dispatcher = CallActionDispatcher(
            context = null,
            callRegistry = registry,
            telecomController = controller,
            scope = backgroundScope
        )

        val callA = mockTelecomCall(Call.STATE_ACTIVE, number = "5550101").first
        val callB = mockTelecomCall(Call.STATE_ACTIVE, number = "5550202").first
        val idA = registry.registerCall(callA)
        val idB = registry.registerCall(callB)

        registry.unregisterCall(callA)

        // Delayed disconnect / hold for Call A must NOT touch Call B
        val resDisconnectA = dispatcher.dispatch(CallAction.DisconnectCall(idA))
        assertTrue(resDisconnectA is CallActionResult.NoOpAlreadyInState)
        verify(exactly = 0) { controller.disconnectCall(idB) }

        val resHoldA = dispatcher.dispatch(CallAction.HoldCall(idA))
        assertTrue(resHoldA is CallActionResult.Rejected)
        assertEquals(CallErrorCategory.CALL_NOT_FOUND, (resHoldA as CallActionResult.Rejected).error.category)
        verify(exactly = 0) { controller.holdCall(idB) }
    }

    @Test
    fun timeoutReconciliationPreservesStateAndAllowsRetryWithoutFabricatingSuccess() = runTest {
        val registry = CallRegistry()
        registry.setServiceBound(true)
        val controller = spiedFakeTelecomController(registry)
        val dispatcher = CallActionDispatcher(
            context = null,
            callRegistry = registry,
            telecomController = controller,
            scope = backgroundScope,
            lifecycleTimeoutMs = 500L,
            audioTimeoutMs = 400L,
            muteTimeoutMs = 300L
        )

        val call = mockTelecomCall(Call.STATE_RINGING, isIncoming = true).first
        val callId = registry.registerCall(call)

        val errors = mutableListOf<CallOperationError>()
        val collectJob = backgroundScope.launch {
            dispatcher.errors.collect { errors += it }
        }

        // Answer dispatched, but Telecom never transitions out of RINGING
        assertTrue(dispatcher.dispatch(CallAction.AnswerCall(callId)) is CallActionResult.Dispatched)
        advanceTimeBy(600L)
        advanceUntilIdle()

        // Pending operation cleared, call remains RINGING, error emitted, retry permitted
        assertTrue(dispatcher.pendingOperations.value.isEmpty())
        assertEquals(CallState.RINGING_INCOMING, registry.sessionState.value.foregroundCall?.state)
        assertEquals(1, errors.size)
        assertEquals(CallErrorCategory.CONFIRMATION_TIMEOUT, errors.first().category)

        // Retry works cleanly
        assertTrue(dispatcher.dispatch(CallAction.AnswerCall(callId)) is CallActionResult.Dispatched)
        collectJob.cancel()
    }

    @Test
    fun audioEndpointUnavailableAndSpeakerFailureDoNotMutateConfirmedRoute() = runTest {
        val registry = CallRegistry()
        registry.setServiceBound(true)
        val controller = spiedFakeTelecomController(registry, audioSuccess = false)
        val dispatcher = CallActionDispatcher(
            context = null,
            callRegistry = registry,
            telecomController = controller,
            scope = backgroundScope
        )

        val call = mockTelecomCall(Call.STATE_ACTIVE).first
        registry.registerCall(call)

        // Requesting Bluetooth when unavailable fails immediately with clear message
        val btRes = dispatcher.dispatch(CallAction.SelectAudioRoute(AudioRoute.BLUETOOTH))
        assertTrue(btRes is CallActionResult.Rejected)
        assertEquals("Bluetooth device disconnected.", (btRes as CallActionResult.Rejected).error.userMessage)

        // Requesting Speaker when platform returns false preserves EARPIECE
        val spkRes = dispatcher.dispatch(CallAction.SelectAudioRoute(AudioRoute.SPEAKER))
        assertTrue(spkRes is CallActionResult.Rejected)
        assertEquals("Speaker could not be enabled.", (spkRes as CallActionResult.Rejected).error.userMessage)
        assertEquals(AudioRoute.EARPIECE, registry.sessionState.value.audioRoute)
    }

    @Test
    fun dtmfAutomaticallyStopsWhenCallLeavesActiveState() = runTest {
        val registry = CallRegistry()
        registry.setServiceBound(true)
        val controller = spiedFakeTelecomController(registry)
        val dispatcher = CallActionDispatcher(
            context = null,
            callRegistry = registry,
            telecomController = controller,
            scope = backgroundScope
        )

        val call = mockTelecomCall(Call.STATE_ACTIVE).first
        val getCb = captureCallback(call)
        val callId = registry.registerCall(call)

        assertTrue(dispatcher.dispatch(CallAction.PlayDtmf(callId, '5')) is CallActionResult.Dispatched)
        verify(exactly = 1) { controller.playDtmf(callId, '5') }

        // Remote puts call on hold or disconnects before release
        every { call.state } returns Call.STATE_DISCONNECTED
        getCb().onStateChanged(call, Call.STATE_DISCONNECTED)
        advanceUntilIdle()

        verify(atLeast = 1) { controller.stopDtmf(callId) }
    }

    @Test
    fun postCallSummaryCapturesFinalDurationAndDisconnectReasonBeforeUnregister() = runTest {
        var elapsed = 100_000L
        val registry = CallRegistry(elapsedRealtimeProvider = { elapsed })
        val call = mockTelecomCall(Call.STATE_ACTIVE, number = "+15550199").first
        val getCb = captureCallback(call)
        registry.registerCall(call)

        elapsed += 47_000L // 47s active call
        val cause = mockk<DisconnectCause>(relaxed = true)
        every { cause.code } returns DisconnectCause.REMOTE
        every { cause.description } returns null
        every { cause.reason } returns null
        every { call.state } returns Call.STATE_DISCONNECTED
        every { call.details.disconnectCause } returns cause
        getCb().onStateChanged(call, Call.STATE_DISCONNECTED)
        registry.unregisterCall(call)

        val terminated = registry.sessionState.value.lastTerminatedCall
        assertNotNull(terminated)
        assertEquals(47L, terminated?.finalDurationSeconds)
        assertEquals("Call ended", terminated?.disconnectReason)
        assertEquals(CallState.DISCONNECTED, terminated?.state)
    }

    @Test
    fun reconcileCallsRecoversActiveCallsAfterServiceRebindAndPrunesDeadCalls() {
        val registry = CallRegistry()
        val deadCall = mockTelecomCall(Call.STATE_ACTIVE, number = "111").first
        val liveCall = mockTelecomCall(Call.STATE_ACTIVE, number = "222").first

        registry.registerCall(deadCall)
        assertEquals(1, registry.sessionState.value.calls.size)

        // Simulate service rebound with only liveCall present in InCallService.calls
        registry.reconcileCalls(listOf(liveCall))
        assertEquals(1, registry.sessionState.value.calls.size)
        assertEquals("222", registry.sessionState.value.foregroundCall?.number)
    }

    @Test
    fun duplicatePlaceCallWithinGuardWindowIsSuppressed() {
        var now = 5_000L
        val registry = CallRegistry()
        val controller = spiedFakeTelecomController(registry)
        val dispatcher = CallActionDispatcher(
            context = null,
            callRegistry = registry,
            telecomController = controller,
            elapsedMsProvider = { now }
        )

        val first = dispatcher.dispatch(CallAction.PlaceCall("+1 555 010 1234"))
        assertTrue(first is CallActionResult.Dispatched)

        now += 300L
        val second = dispatcher.dispatch(CallAction.PlaceCall("+1 555 010 1234"))
        assertTrue(second is CallActionResult.NoOpAlreadyInState)
        verify(exactly = 1) { controller.placeCall(any(), any()) }
    }

    @Test
    fun slowContactLookupCannotOverwriteNewerCallIdentityInViewModel() = runTest {
        val registry = CallRegistry()
        val controller = spiedFakeTelecomController(registry)
        val dispatcher = CallActionDispatcher(null, registry, controller, scope = backgroundScope)
        val slowContactsRepo = object : ContactsRepository {
            override fun getContacts(): Flow<List<ContactItem>> = emptyFlow()
            override fun getStarredContacts(): Flow<List<ContactItem>> = emptyFlow()
            override suspend fun toggleStar(contactId: Long, isStarred: Boolean) = false
            override suspend fun isContact(number: String) = false
            override suspend fun findLookupKeyByNumber(number: String) = null
            override suspend fun resolveContactIdentityByNumber(number: String): ResolvedContactIdentity? {
                return if (number == "1111111111") {
                    delay(1000L)
                    ResolvedContactIdentity("Slow Old Caller", "Home", "k1", null)
                } else {
                    delay(50L)
                    ResolvedContactIdentity("Fast New Caller", "Mobile", "k2", null)
                }
            }
        }
        val viewModel = createTestViewModel(registry, controller, dispatcher, slowContactsRepo)

        val call1 = mockTelecomCall(Call.STATE_RINGING, number = "1111111111", isIncoming = true).first
        registry.registerCall(call1)
        advanceTimeBy(100L) // Call 1 lookup still in flight

        // Call 1 removed and Call 2 arrives
        registry.unregisterCall(call1)
        val call2 = mockTelecomCall(Call.STATE_RINGING, number = "2222222222", isIncoming = true).first
        registry.registerCall(call2)

        advanceTimeBy(1500L)
        advanceUntilIdle()

        val active = viewModel.uiState.value.activeCall
        assertNotNull(active)
        assertEquals("2222222222", active?.number)
        assertEquals("Fast New Caller", active?.displayName)
    }

    @Test
    fun viewModelPlaceCallbackClearsPostCallWithoutLeavingStaleSummary() = runTest {
        val registry = CallRegistry()
        val controller = spiedFakeTelecomController(registry)
        val dispatcher = CallActionDispatcher(null, registry, controller, scope = backgroundScope)
        val emptyContacts = object : ContactsRepository {
            override fun getContacts(): Flow<List<ContactItem>> = emptyFlow()
            override fun getStarredContacts(): Flow<List<ContactItem>> = emptyFlow()
            override suspend fun toggleStar(contactId: Long, isStarred: Boolean) = false
            override suspend fun isContact(number: String) = false
            override suspend fun findLookupKeyByNumber(number: String) = null
        }
        val viewModel = createTestViewModel(registry, controller, dispatcher, emptyContacts)

        val call = mockTelecomCall(Call.STATE_ACTIVE, number = "+15550144").first
        registry.registerCall(call)
        registry.unregisterCall(call)
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.postCallSnapshot)
        viewModel.onIntent(CallUiIntent.CallBack("+15550144"))
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.postCallSnapshot)
        verify(exactly = 1) { controller.placeCall("+15550144", null) }
    }

    @Test
    fun callingDiagnosticsRespectsBoundedBufferAndRedactsNumbers() {
        var t = 100L
        val diag = CallingDiagnostics(enabled = true, maxEvents = 5, elapsedMillisProvider = { t++ })
        diag.setSessionTag("TEST_01")
        for (i in 1..10) {
            diag.record("STATE", "call-$i", "num=${PhoneNumberSanitizer.redactForLog("+15550101234")}")
        }
        assertEquals(5, diag.events.value.size)
        val report = diag.exportRedactedReport()
        assertTrue(report.contains("SessionTag: TEST_01"))
        assertFalse(report.contains("555010"))
        assertTrue(report.contains("***1234"))
    }

    @Test
    fun swapCallsIssuesUnholdOnHeldCallRatherThanConflictingDualHoldUnhold() {
        val registry = CallRegistry()
        val context = mockk<Context>(relaxed = true)
        val controller = AndroidTelecomController(context, registry)

        val activeCall = mockTelecomCall(Call.STATE_ACTIVE, number = "100").first
        val heldCall = mockTelecomCall(Call.STATE_HOLDING, number = "200").first
        registry.registerCall(activeCall)
        registry.registerCall(heldCall)

        assertTrue(controller.swapCalls())
        verify(exactly = 1) { heldCall.unhold() }
        verify(exactly = 0) { activeCall.hold() }
    }

    @Test
    fun holdUnsupportedCapabilityEmitsClearError() = runTest {
        val registry = CallRegistry()
        registry.setServiceBound(true)
        val controller = spiedFakeTelecomController(registry)
        val dispatcher = CallActionDispatcher(null, registry, controller, scope = backgroundScope)

        val call = mockTelecomCall(Call.STATE_ACTIVE, canHold = false).first
        val callId = registry.registerCall(call)

        val res = dispatcher.dispatch(CallAction.HoldCall(callId))
        assertTrue(res is CallActionResult.Rejected)
        assertEquals("This call does not support hold.", (res as CallActionResult.Rejected).error.userMessage)
    }

    private fun spiedFakeTelecomController(
        registry: CallRegistry,
        audioSuccess: Boolean = true
    ): TelecomController {
        val controller = mockk<TelecomController>(relaxed = true)
        every { controller.sessionState } answers { registry.sessionState }
        every { controller.hasCallPhonePermission() } returns true
        every { controller.isTelecomAvailable() } returns true
        every { controller.isServiceBound() } answers { registry.sessionState.value.isServiceBound }
        every { controller.placeCall(any(), any()) } returns true
        every { controller.answerCall(any()) } returns true
        every { controller.rejectCall(any(), any()) } returns true
        every { controller.disconnectCall(any()) } returns true
        every { controller.holdCall(any()) } returns true
        every { controller.unholdCall(any()) } returns true
        every { controller.setMuted(any()) } returns true
        every { controller.requestAudioChange(any(), any(), any()) } returns audioSuccess
        every { controller.playDtmf(any(), any()) } returns true
        every { controller.stopDtmf(any()) } returns true
        return controller
    }

    private fun createTestViewModel(
        registry: CallRegistry,
        controller: TelecomController,
        dispatcher: CallActionDispatcher,
        contactsRepository: ContactsRepository
    ): CallViewModel {
        val context = mockk<Context>(relaxed = true)
        every { context.getSystemService(Context.NOTIFICATION_SERVICE) } returns mockk<NotificationManager>(relaxed = true)
        val notifManager = CallNotificationManager(context)
        val posterRepo = mockk<PosterRepository>(relaxed = true) {
            every { resolvePoster(any()) } returns emptyFlow()
        }
        val settingsRepo = mockk<SettingsRepository>(relaxed = true) {
            every { settings } returns MutableStateFlow(AppSettings())
        }
        val extrasRepo = mockk<CallExtrasRepository>(relaxed = true) {
            every { quickReplies } returns MutableStateFlow(CallExtrasRepository.DEFAULT_QUICK_REPLIES)
            every { notes } returns MutableStateFlow(emptyMap())
        }
        val reminderRepo = mockk<ReminderRepository>(relaxed = true)
        val spamRepo = mockk<SpamShieldRepository>(relaxed = true)
        return CallViewModel(
            callRegistry = registry,
            telecomController = controller,
            actionDispatcher = dispatcher,
            callNotificationManager = notifManager,
            contactsRepository = contactsRepository,
            posterRepository = posterRepo,
            settingsRepository = settingsRepo,
            callExtrasRepository = extrasRepo,
            reminderRepository = reminderRepo,
            spamShieldRepository = spamRepo,
            diagnostics = CallingDiagnostics(enabled = true)
        )
    }
}
