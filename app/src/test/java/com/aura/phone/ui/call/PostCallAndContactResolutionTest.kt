package com.aura.phone.ui.call

import android.app.NotificationManager
import android.content.Context
import android.telecom.Call
import android.telecom.DisconnectCause
import com.aura.phone.core.contacts.ContactLookupOutcome
import com.aura.phone.core.contacts.ContactResolutionState
import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.contacts.ResolvedContactIdentity
import com.aura.phone.core.notification.CallNotificationManager
import com.aura.phone.core.poster.PosterRepository
import com.aura.phone.core.reminders.ReminderRepository
import com.aura.phone.core.screening.SpamShieldRepository
import com.aura.phone.core.settings.AppSettings
import com.aura.phone.core.settings.CallExtrasRepository
import com.aura.phone.core.settings.SettingsRepository
import com.aura.phone.core.telecom.CallActionDispatcher
import com.aura.phone.core.telecom.CallRegistry
import com.aura.phone.core.telecom.CallingDiagnostics
import com.aura.phone.core.telecom.TelecomController
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
class PostCallAndContactResolutionTest {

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
        number: String,
        isIncoming: Boolean = false,
        connectTimeMillis: Long = 1000L
    ): Pair<Call, () -> Call.Callback> {
        val call = mockk<Call>(relaxed = true)
        val details = mockk<Call.Details>(relaxed = true)
        val uri = mockk<android.net.Uri>(relaxed = true)
        every { uri.schemeSpecificPart } returns number
        every { details.handle } returns uri
        every { details.handlePresentation } returns android.telecom.TelecomManager.PRESENTATION_ALLOWED
        every { details.callerDisplayName } returns null
        every { details.callerDisplayNamePresentation } returns android.telecom.TelecomManager.PRESENTATION_ALLOWED
        every { details.connectTimeMillis } returns connectTimeMillis
        every { details.callDirection } returns if (isIncoming) Call.Details.DIRECTION_INCOMING else Call.Details.DIRECTION_OUTGOING
        @Suppress("DEPRECATION")
        every { call.state } returns initialState
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            every { details.state } returns initialState
        }
        every { call.details } returns details
        var capturedCb: Call.Callback? = null
        every { call.registerCallback(any()) } answers {
            capturedCb = args[0] as Call.Callback
        }
        every { call.registerCallback(any(), any()) } answers {
            capturedCb = args[0] as Call.Callback
        }
        return call to { capturedCb!! }
    }

    private fun createViewModel(
        registry: CallRegistry,
        contactsRepository: ContactsRepository,
        elapsedNow: () -> Long = { testDispatcher.scheduler.currentTime }
    ): CallViewModel {
        val context = mockk<Context>(relaxed = true)
        every { context.getSystemService(Context.NOTIFICATION_SERVICE) } returns mockk<NotificationManager>(relaxed = true)
        val controller = mockk<TelecomController>(relaxed = true) {
            every { hasCallPhonePermission() } returns true
            every { isTelecomAvailable() } returns true
            every { isServiceBound() } returns true
        }
        val diagnostics = CallingDiagnostics(enabled = true)
        val dispatcher = CallActionDispatcher(
            context = context,
            callRegistry = registry,
            telecomController = controller,
            diagnostics = diagnostics
        )
        return CallViewModel(
            callRegistry = registry,
            telecomController = controller,
            actionDispatcher = dispatcher,
            callNotificationManager = CallNotificationManager(context),
            contactsRepository = contactsRepository,
            posterRepository = mockk<PosterRepository>(relaxed = true) {
                every { resolvePoster(any()) } returns emptyFlow()
            },
            settingsRepository = mockk<SettingsRepository>(relaxed = true) {
                every { settings } returns MutableStateFlow(AppSettings())
            },
            callExtrasRepository = mockk<CallExtrasRepository>(relaxed = true) {
                every { quickReplies } returns MutableStateFlow(CallExtrasRepository.DEFAULT_QUICK_REPLIES)
                every { notes } returns MutableStateFlow(emptyMap())
            },
            reminderRepository = mockk<ReminderRepository>(relaxed = true),
            spamShieldRepository = mockk<SpamShieldRepository>(relaxed = true),
            diagnostics = diagnostics,
            postCallAutoDismissDelayMs = 3_000L,
            elapsedRealtimeProvider = elapsedNow
        )
    }

    @Test
    fun `post call auto dismiss fires at exactly 3000ms and does not restart on recomposition`() = runTest(testDispatcher) {
        var elapsed = 10_000L
        val registry = CallRegistry(elapsedRealtimeProvider = { elapsed })
        val contactsRepo = mockk<ContactsRepository>(relaxed = true)
        coEvery { contactsRepo.lookupContactByNumber(any()) } returns ContactLookupOutcome.UnsavedNumber
        val vm = createViewModel(registry, contactsRepo) { elapsed }

        val (call, getCb) = mockTelecomCall(Call.STATE_ACTIVE, "+15551234567")
        val callId = registry.registerCall(call)
        runCurrent()

        elapsed += 35_000L
        every { call.state } returns Call.STATE_DISCONNECTED
        getCb().onStateChanged(call, Call.STATE_DISCONNECTED)
        registry.unregisterCall(call)
        runCurrent()

        vm.onIntent(CallUiIntent.NotifyPostCallVisible(callId, isAutoDismissEligible = true))
        runCurrent()

        // 2900ms elapsed + repeated NotifyPostCallVisible (simulating recomposition/recreation): NOT dismissed yet
        advanceTimeBy(2_900L)
        elapsed += 2_900L
        vm.onIntent(CallUiIntent.NotifyPostCallVisible(callId, isAutoDismissEligible = true))
        runCurrent()
        assertNull(vm.uiState.value.postCallDismissCallId)

        // Advance remaining 100ms (total 3000ms from original appearance): dismissed!
        advanceTimeBy(100L)
        elapsed += 100L
        runCurrent()
        assertEquals(callId, vm.uiState.value.postCallDismissCallId)
    }

    @Test
    fun `user interaction cancels post call auto dismiss permanently for completed call`() = runTest(testDispatcher) {
        val registry = CallRegistry()
        val contactsRepo = mockk<ContactsRepository>(relaxed = true)
        coEvery { contactsRepo.lookupContactByNumber(any()) } returns ContactLookupOutcome.UnsavedNumber
        val vm = createViewModel(registry, contactsRepo)

        val (call, getCb) = mockTelecomCall(Call.STATE_ACTIVE, "+15551234567")
        val callId = registry.registerCall(call)
        runCurrent()

        every { call.state } returns Call.STATE_DISCONNECTED
        getCb().onStateChanged(call, Call.STATE_DISCONNECTED)
        registry.unregisterCall(call)
        runCurrent()

        vm.onIntent(CallUiIntent.NotifyPostCallVisible(callId, isAutoDismissEligible = true))
        advanceTimeBy(1_500L)
        runCurrent()

        // User opens Note or Reminder editor
        vm.onIntent(CallUiIntent.PostCallUserInteraction(callId))
        advanceTimeBy(10_000L)
        runCurrent()

        assertNull(vm.uiState.value.postCallDismissCallId)
    }

    @Test
    fun `new incoming call cancels old post call dismissal timer and never closes active call`() = runTest(testDispatcher) {
        val registry = CallRegistry()
        val contactsRepo = mockk<ContactsRepository>(relaxed = true)
        coEvery { contactsRepo.lookupContactByNumber(any()) } returns ContactLookupOutcome.UnsavedNumber
        val vm = createViewModel(registry, contactsRepo)

        val (call1, getCb1) = mockTelecomCall(Call.STATE_ACTIVE, "+15551110001")
        val id1 = registry.registerCall(call1)
        runCurrent()
        every { call1.state } returns Call.STATE_DISCONNECTED
        getCb1().onStateChanged(call1, Call.STATE_DISCONNECTED)
        registry.unregisterCall(call1)
        runCurrent()

        vm.onIntent(CallUiIntent.NotifyPostCallVisible(id1, isAutoDismissEligible = true))
        advanceTimeBy(2_000L)
        runCurrent()

        // New incoming call arrives at t=2000ms
        val (call2, _) = mockTelecomCall(Call.STATE_RINGING, "+15551110002", isIncoming = true, connectTimeMillis = 0L)
        val id2 = registry.registerCall(call2)
        runCurrent()

        // Advancing another 5000ms must NEVER set postCallDismissCallId or touch call2
        advanceTimeBy(5_000L)
        runCurrent()

        assertEquals(id2, vm.uiState.value.activeCall?.id)
        assertNull(vm.uiState.value.postCallSnapshot)
        assertNull(vm.uiState.value.postCallDismissCallId)
    }

    @Test
    fun `saved contact stays saved across disconnect and preserves lookup URI in CompletedCallSnapshot`() = runTest(testDispatcher) {
        val registry = CallRegistry()
        val contactsRepo = mockk<ContactsRepository>(relaxed = true)
        val savedIdentity = ResolvedContactIdentity(
            displayName = "Ananya Rao",
            numberLabel = "Mobile",
            lookupKey = "lookup-ananya",
            photoUri = "content://contacts/photo/42",
            contactId = 42L,
            lookupUri = "content://com.android.contacts/contacts/lookup/lookup-ananya/42"
        )
        coEvery { contactsRepo.lookupContactByNumber("+91 98765 43210") } returns
            ContactLookupOutcome.SavedContact(savedIdentity)
        coEvery { contactsRepo.resolveContactIdentityByNumber("+91 98765 43210") } returns savedIdentity

        val vm = createViewModel(registry, contactsRepo)
        val (call, getCb) = mockTelecomCall(Call.STATE_ACTIVE, "+91 98765 43210")
        registry.registerCall(call)
        runCurrent()

        assertTrue(vm.uiState.value.isContactSaved)
        assertEquals(ContactResolutionState.SAVED_CONTACT, vm.uiState.value.contactResolutionState)

        // Telecom disconnects & unregisters the Call object -> post-call MUST keep isContactSaved = true!
        every { call.state } returns Call.STATE_DISCONNECTED
        getCb().onStateChanged(call, Call.STATE_DISCONNECTED)
        registry.unregisterCall(call)
        runCurrent()

        assertTrue(vm.uiState.value.isContactSaved)
        assertEquals(ContactResolutionState.SAVED_CONTACT, vm.uiState.value.contactResolutionState)
        assertEquals(savedIdentity.lookupUri, vm.uiState.value.resolvedLookupUri)
        val completed = vm.uiState.value.completedCallSnapshot
        assertNotNull(completed)
        assertTrue(completed!!.isSavedContact)
        assertEquals("Ananya Rao", completed.displayName)
        assertEquals(42L, completed.contactId)
        assertEquals(savedIdentity.lookupUri, completed.lookupUri)
    }

    @Test
    fun `contact lookup failure never falsely classifies caller as unsaved`() = runTest(testDispatcher) {
        val registry = CallRegistry()
        val contactsRepo = mockk<ContactsRepository>(relaxed = true)
        coEvery { contactsRepo.lookupContactByNumber(any()) } returns ContactLookupOutcome.LookupFailed
        val vm = createViewModel(registry, contactsRepo)

        val (call, getCb) = mockTelecomCall(Call.STATE_ACTIVE, "+15559990001")
        registry.registerCall(call)
        runCurrent()

        every { call.state } returns Call.STATE_DISCONNECTED
        getCb().onStateChanged(call, Call.STATE_DISCONNECTED)
        registry.unregisterCall(call)
        runCurrent()

        assertFalse(vm.uiState.value.isContactSaved)
        assertEquals(ContactResolutionState.LOOKUP_FAILED, vm.uiState.value.contactResolutionState)
    }

    @Test
    fun `raw Telecom disconnect tokens like LOCAL are never exposed in postCallStatusLabel`() = runTest(testDispatcher) {
        val registry = CallRegistry()
        val (call, getCb) = mockTelecomCall(Call.STATE_ACTIVE, "+15554443333")
        registry.registerCall(call)

        val cause = mockk<DisconnectCause>(relaxed = true)
        every { cause.code } returns DisconnectCause.LOCAL
        every { cause.reason } returns "LOCAL"
        every { cause.description } returns "LOCAL"
        every { call.state } returns Call.STATE_DISCONNECTED
        every { call.details.disconnectCause } returns cause
        getCb().onStateChanged(call, Call.STATE_DISCONNECTED)
        registry.unregisterCall(call)

        val terminated = registry.sessionState.value.lastTerminatedCall
        assertEquals("Call ended", terminated?.disconnectReason)
    }
}
