package com.aura.phone.core.poster

import android.content.Context
import android.content.SharedPreferences
import com.aura.phone.core.contacts.ContactLookupOutcome
import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.contacts.ResolvedContactIdentity
import com.aura.phone.core.model.CallSessionState
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.notification.CallNotificationManager
import com.aura.phone.core.poster.model.PosterBackground
import com.aura.phone.core.poster.model.PosterPresets
import com.aura.phone.core.reminders.ReminderRepository
import com.aura.phone.core.screening.SpamShieldRepository
import com.aura.phone.core.settings.AppSettings
import com.aura.phone.core.settings.CallExtrasRepository
import com.aura.phone.core.settings.SettingsRepository
import com.aura.phone.core.telecom.CallActionDispatcher
import com.aura.phone.core.telecom.CallOperationError
import com.aura.phone.core.telecom.CallRegistry
import com.aura.phone.core.telecom.CallingDiagnostics
import com.aura.phone.core.telecom.PendingOperation
import com.aura.phone.core.telecom.TelecomController
import com.aura.phone.ui.call.CallViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
class PosterLifecycleAndCallIntegrationTest {

    private lateinit var tempFilesDir: File
    private lateinit var prefs: InMemorySharedPreferences
    private lateinit var context: Context

    @Before
    fun setUp() {
        tempFilesDir = Files.createTempDirectory("aura_poster_test").toFile()
        prefs = InMemorySharedPreferences()
        context = mockk(relaxed = true)
        every { context.filesDir } returns tempFilesDir
        every { context.getSharedPreferences(any(), any()) } returns prefs
    }

    private fun newRepo(dispatcher: CoroutineDispatcher = Dispatchers.Unconfined): LocalPosterRepository = LocalPosterRepository(
        context = context,
        timeProvider = { 1_733_160_000_000L },
        validateBitmapDecode = false, // Host JVM unit test environment (bitmap bounds are stubbed)
        ioDispatcher = dispatcher
    )

    private fun createValidPhotoFile(name: String): File {
        val postersDir = File(tempFilesDir, "posters").apply { mkdirs() }
        return File(postersDir, name).apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4))
        }
    }

    private fun buildCallViewModel(
        sessionFlow: MutableStateFlow<CallSessionState>,
        contactsRepository: ContactsRepository,
        posterRepository: PosterRepository
    ): CallViewModel {
        val callRegistry = mockk<CallRegistry>(relaxed = true) {
            every { sessionState } returns sessionFlow
        }
        val telecomController = mockk<TelecomController>(relaxed = true) {
            every { sessionState } returns sessionFlow
            every { getVoicemailNumber() } returns ""
        }
        val settingsRepo = mockk<SettingsRepository>(relaxed = true) {
            every { settings } returns flowOf(AppSettings())
        }
        val extrasRepo = mockk<CallExtrasRepository>(relaxed = true) {
            every { quickReplies } returns MutableStateFlow(emptyList())
            every { notes } returns MutableStateFlow(emptyMap())
        }
        val actionDispatcher = mockk<CallActionDispatcher>(relaxed = true) {
            every { pendingOperations } returns MutableStateFlow<Map<String, PendingOperation>>(emptyMap())
            every { errors } returns MutableSharedFlow<CallOperationError>()
        }

        return CallViewModel(
            callRegistry = callRegistry,
            telecomController = telecomController,
            actionDispatcher = actionDispatcher,
            callNotificationManager = mockk<CallNotificationManager>(relaxed = true),
            contactsRepository = contactsRepository,
            posterRepository = posterRepository,
            settingsRepository = settingsRepo,
            callExtrasRepository = extrasRepo,
            reminderRepository = mockk<ReminderRepository>(relaxed = true),
            spamShieldRepository = mockk<SpamShieldRepository>(relaxed = true),
            diagnostics = mockk<CallingDiagnostics>(relaxed = true)
        )
    }

    @Test
    fun `saved poster persists across repository recreation and survives contact lookupKey change via uri id and canonical numbers`() = runTest {
        val repo1 = newRepo()
        val photoFile = createValidPhotoFile("alice_poster.jpg")
        val poster = PosterPresets.VICE_CITY.poster.copy(
            id = "poster_alice",
            contactLookupKey = "0r1-oldkey",
            contactId = 42L,
            contactLookupUri = "content://com.android.contacts/contacts/lookup/0r1-oldkey/42",
            associatedNumbers = listOf("+91 98402 51299", "09840251299", "+1 (555) 210-1001"),
            presetId = "custom",
            background = PosterBackground.Photo(
                localFilePath = photoFile.absolutePath,
                scale = 1.8f,
                focalX = 0.25f,
                focalY = 0.65f,
                brightness = 0.1f,
                contrast = 1.15f,
                saturation = 0.9f
            )
        )

        val saveResult = repo1.savePosterDetailed(poster)
        assertTrue(saveResult is PosterSaveResult.Success)
        val saved = (saveResult as PosterSaveResult.Success).poster
        assertEquals(2L, saved.revision)

        val repo2 = newRepo()

        val byKey = repo2.observeCallPoster(
            ContactPosterQuery(lookupKey = "0r1-oldkey", isSavedContact = true)
        ).first()
        assertEquals("poster_alice", byKey?.id)

        val byUri = repo2.observeCallPoster(
            ContactPosterQuery(
                lookupKey = "0r9-newkey-after-sync",
                lookupUri = "content://com.android.contacts/contacts/lookup/0r1-oldkey/42",
                isSavedContact = true
            )
        ).first()
        assertEquals("poster_alice", byUri?.id)

        val byId = repo2.observeCallPoster(
            ContactPosterQuery(lookupKey = "0r9-newkey", contactId = 42L, isSavedContact = true)
        ).first()
        assertEquals("poster_alice", byId?.id)

        val byNumber = repo2.observeCallPoster(
            ContactPosterQuery(
                lookupKey = "completely_new_key",
                normalizedNumber = "9840251299",
                isSavedContact = true
            )
        ).first()
        assertEquals("poster_alice", byNumber?.id)
    }

    @Test
    fun `ambiguous number shared by two posters falls back safely to default instead of leaking another contacts poster`() = runTest {
        val repo = newRepo()
        assertTrue(
            repo.savePoster(
                PosterPresets.VICE_CITY.poster.copy(
                    id = "p1",
                    contactLookupKey = "k1",
                    associatedNumbers = listOf("+15550009999")
                )
            )
        )
        assertTrue(
            repo.savePoster(
                PosterPresets.VICE_CITY.poster.copy(
                    id = "p2",
                    contactLookupKey = "k2",
                    associatedNumbers = listOf("+15550009999")
                )
            )
        )

        val resolved = repo.observeCallPoster(
            ContactPosterQuery(
                lookupKey = "unknown_merged_key",
                normalizedNumber = "+15550009999",
                isSavedContact = true
            )
        ).first()
        assertNull("Ambiguous multi-contact number match must return null", resolved)
    }

    @Test
    fun `missing or zero-byte photo fails save safely while keeping previous poster and fallback returns null if deleted later`() = runTest {
        val repo = newRepo()
        val goodPhoto = createValidPhotoFile("good.jpg")
        val initial = PosterPresets.VICE_CITY.poster.copy(
            id = "p_good",
            contactLookupKey = "k_good",
            presetId = "custom",
            background = PosterBackground.Photo(goodPhoto.absolutePath)
        )
        val firstSave = repo.savePosterDetailed(initial)
        assertTrue(firstSave is PosterSaveResult.Success)

        val missingResult = repo.savePosterDetailed(
            initial.copy(background = PosterBackground.Photo(File(tempFilesDir, "posters/missing.jpg").absolutePath))
        )
        assertTrue(missingResult is PosterSaveResult.Failure)
        assertEquals(PosterErrorReason.IMAGE_UNAVAILABLE, (missingResult as PosterSaveResult.Failure).error.reason)

        val stillSaved = repo.observeCallPoster(ContactPosterQuery(lookupKey = "k_good", isSavedContact = true)).first()
        assertEquals(goodPhoto.absolutePath, (stillSaved?.background as? PosterBackground.Photo)?.localFilePath)

        val replacementPhoto = createValidPhotoFile("replacement.jpg")
        val replaceSave = repo.savePosterDetailed(
            stillSaved!!.copy(background = PosterBackground.Photo(replacementPhoto.absolutePath))
        )
        assertTrue(replaceSave is PosterSaveResult.Success)
        assertEquals(3L, (replaceSave as PosterSaveResult.Success).poster.revision)
        assertFalse("Obsolete unreferenced photo should be pruned after replacement", goodPhoto.exists())

        assertTrue(replacementPhoto.delete())
        val afterDelete = repo.observeCallPoster(ContactPosterQuery(lookupKey = "k_good", isSavedContact = true)).first()
        assertNull(afterDelete)
    }

    @Test
    fun `incoming and outgoing call lifecycles resolve updated posters, switch callers cleanly, and avoid leaks on conference or no-poster calls`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = newRepo(dispatcher)
            val photoA = createValidPhotoFile("contact_a.jpg")
            assertTrue(
                repo.savePoster(
                    PosterPresets.VICE_CITY.poster.copy(
                        id = "poster_A",
                        contactLookupKey = "key_A",
                        contactId = 101L,
                        associatedNumbers = listOf("+919840251299"),
                        presetId = "custom",
                        background = PosterBackground.Photo(photoA.absolutePath)
                    )
                )
            )
            assertTrue(
                repo.savePoster(
                    PosterPresets.VICE_CITY.poster.copy(
                        id = "poster_B",
                        contactLookupKey = "key_B",
                        contactId = 102L,
                        associatedNumbers = listOf("+15553334444"),
                        background = PosterBackground.Monogram("#291B49")
                    )
                )
            )

            val sessionFlow = MutableStateFlow(CallSessionState())
            val contactsRepo = mockk<ContactsRepository>(relaxed = true)
            coEvery { contactsRepo.lookupContactByNumber("+919840251299") } returns ContactLookupOutcome.SavedContact(
                ResolvedContactIdentity("Alice", "Mobile", "key_A", null, 101L, "content://lookup/key_A/101")
            )
            coEvery { contactsRepo.lookupContactByNumber("9840251299") } returns ContactLookupOutcome.SavedContact(
                ResolvedContactIdentity("Alice", "Mobile", "key_A", null, 101L, "content://lookup/key_A/101")
            )
            coEvery { contactsRepo.lookupContactByNumber("+15553334444") } returns ContactLookupOutcome.SavedContact(
                ResolvedContactIdentity("Bob", "Work", "key_B", null, 102L, "content://lookup/key_B/102")
            )
            coEvery { contactsRepo.lookupContactByNumber("+15559990000") } returns ContactLookupOutcome.SavedContact(
                ResolvedContactIdentity("No Poster Contact", "Mobile", "key_C", null, 103L, "content://lookup/key_C/103")
            )
            coEvery { contactsRepo.findPhotoUriByNumber(any()) } returns null
            coEvery { contactsRepo.findLookupKeyByNumber(any()) } returns null

            val vm = buildCallViewModel(sessionFlow, contactsRepo, repo)
            advanceUntilIdle()

            // Incoming call from Alice -> Active preserves Alice's poster
            val c1Incoming = CallSnapshot("call_1", "+919840251299", "Alice", CallState.RINGING_INCOMING, isIncoming = true)
            sessionFlow.value = CallSessionState(calls = listOf(c1Incoming), activeCallId = "call_1")
            advanceUntilIdle()
            assertEquals("poster_A", vm.uiState.value.resolvedPoster?.id)

            val c1Active = c1Incoming.copy(state = CallState.ACTIVE)
            sessionFlow.value = CallSessionState(calls = listOf(c1Active), activeCallId = "call_1")
            advanceUntilIdle()
            assertEquals("poster_A", vm.uiState.value.resolvedPoster?.id)

            // Outgoing call to Alice dialed via national digits without +91 -> Dialing -> Active keeps Alice's poster
            val c2Dialing = CallSnapshot("call_2", "9840251299", "", CallState.DIALING, isIncoming = false)
            sessionFlow.value = CallSessionState(calls = listOf(c2Dialing), activeCallId = "call_2")
            advanceUntilIdle()
            assertEquals("poster_A", vm.uiState.value.resolvedPoster?.id)

            // Editing Alice's poster live emits updated placement immediately
            assertTrue(repo.savePoster(vm.uiState.value.resolvedPoster!!.copy(nameX = 0.0f)))
            advanceUntilIdle()
            assertEquals(0.0f, vm.uiState.value.resolvedPoster?.nameX ?: -1f, 0.01f)

            // Switching to Bob shows Bob's poster without showing Alice's
            val c3Dialing = CallSnapshot("call_3", "+15553334444", "Bob", CallState.DIALING, isIncoming = false)
            sessionFlow.value = CallSessionState(calls = listOf(c3Dialing), activeCallId = "call_3")
            advanceUntilIdle()
            assertEquals("poster_B", vm.uiState.value.resolvedPoster?.id)

            // Contact without custom poster shows default (null poster)
            val c4Incoming = CallSnapshot("call_4", "+15559990000", "No Poster Contact", CallState.RINGING_INCOMING, isIncoming = true)
            sessionFlow.value = CallSessionState(calls = listOf(c4Incoming), activeCallId = "call_4")
            advanceUntilIdle()
            assertNull(vm.uiState.value.resolvedPoster)

            // Conference call safely uses default presentation (null poster)
            val confCall = CallSnapshot(
                id = "conf_1",
                number = "+919840251299",
                displayName = "Conference",
                state = CallState.ACTIVE,
                isIncoming = false,
                isConference = true
            )
            sessionFlow.value = CallSessionState(calls = listOf(confCall), activeCallId = "conf_1")
            advanceUntilIdle()
            assertNull(vm.uiState.value.resolvedPoster)

            // Removing Bob's poster clears it cleanly
            assertTrue(repo.deletePosterByAssociation("key_B", 102L, "content://lookup/key_B/102"))
            val removed = repo.observeCallPoster(ContactPosterQuery(lookupKey = "key_B", isSavedContact = true)).first()
            assertNull(removed)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `delayed contact lookup from previous call never overwrites newer caller poster`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = newRepo(dispatcher)
            assertTrue(
                repo.savePoster(
                    PosterPresets.VICE_CITY.poster.copy(
                        id = "poster_slow_A",
                        contactLookupKey = "key_slow_A"
                    )
                )
            )
            assertTrue(
                repo.savePoster(
                    PosterPresets.VICE_CITY.poster.copy(
                        id = "poster_fast_B",
                        contactLookupKey = "key_fast_B"
                    )
                )
            )

            val sessionFlow = MutableStateFlow(CallSessionState())
            val contactsRepo = mockk<ContactsRepository>(relaxed = true)
            coEvery { contactsRepo.lookupContactByNumber("+15550000001") } coAnswers {
                delay(500L)
                ContactLookupOutcome.SavedContact(ResolvedContactIdentity("Slow A", null, "key_slow_A", null, 1L, null))
            }
            coEvery { contactsRepo.lookupContactByNumber("+15550000002") } returns ContactLookupOutcome.SavedContact(
                ResolvedContactIdentity("Fast B", null, "key_fast_B", null, 2L, null)
            )
            coEvery { contactsRepo.findPhotoUriByNumber(any()) } returns null
            coEvery { contactsRepo.findLookupKeyByNumber(any()) } returns null

            val vm = buildCallViewModel(sessionFlow, contactsRepo, repo)
            advanceUntilIdle()

            val slowCall = CallSnapshot("c1", "+15550000001", "Slow A", CallState.RINGING_INCOMING, isIncoming = true)
            sessionFlow.value = CallSessionState(calls = listOf(slowCall), activeCallId = "c1")

            val fastCall = CallSnapshot("c2", "+15550000002", "Fast B", CallState.RINGING_INCOMING, isIncoming = true)
            sessionFlow.value = CallSessionState(calls = listOf(fastCall), activeCallId = "c2")

            advanceUntilIdle()
            assertEquals("poster_fast_B", vm.uiState.value.resolvedPoster?.id)
            assertEquals(PosterResolutionState.POSTER_AVAILABLE, vm.uiState.value.posterResolutionState)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `cached poster resolves synchronously without intermediate NO_CUSTOM_POSTER flash on incoming and outgoing calls`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = newRepo(dispatcher)
            val savedPoster = PosterPresets.VICE_CITY.poster.copy(
                id = "poster_instant",
                contactLookupKey = "key_instant",
                contactId = 777L,
                associatedNumbers = listOf("+15557778888"),
                background = PosterBackground.Monogram("#2D2159")
            )
            assertTrue(repo.savePoster(savedPoster))

            val sessionFlow = MutableStateFlow(CallSessionState())
            val identity = ResolvedContactIdentity("Instant Contact", "Mobile", "key_instant", null, 777L, "content://lookup/key_instant/777")
            val contactsRepo = object : ContactsRepository, com.aura.phone.core.contacts.ContactsFastCache {
                override fun peekContactByNumber(number: String): ResolvedContactIdentity? =
                    if (number.contains("7778888")) identity else null
                override fun getContacts() = flowOf(emptyList<com.aura.phone.core.model.ContactItem>())
                override fun getStarredContacts() = flowOf(emptyList<com.aura.phone.core.model.ContactItem>())
                override suspend fun toggleStar(contactId: Long, isStarred: Boolean) = false
                override suspend fun isContact(number: String) = true
                override suspend fun findLookupKeyByNumber(number: String) = "key_instant"
                override suspend fun resolveContactIdentityByNumber(number: String) = identity
            }

            val observedStates = mutableListOf<PosterResolutionState>()
            val vm = buildCallViewModel(sessionFlow, contactsRepo, repo)
            advanceUntilIdle()

            // Incoming call hits cached contact + cached poster synchronously on first emission
            val incomingCall = CallSnapshot("call_sync", "+15557778888", "Instant Contact", CallState.RINGING_INCOMING, isIncoming = true)
            sessionFlow.value = CallSessionState(calls = listOf(incomingCall), activeCallId = "call_sync")
            testScheduler.runCurrent()
            observedStates.add(vm.uiState.value.posterResolutionState)
            assertEquals("poster_instant", vm.uiState.value.resolvedPoster?.id)
            assertEquals(PosterResolutionState.POSTER_AVAILABLE, vm.uiState.value.posterResolutionState)
            assertFalse(observedStates.contains(PosterResolutionState.NO_CUSTOM_POSTER))

            // Outgoing call also transitions cleanly with zero NO_CUSTOM_POSTER flash
            val outgoingCall = CallSnapshot("call_out_sync", "+15557778888", "Instant Contact", CallState.DIALING, isIncoming = false)
            sessionFlow.value = CallSessionState(calls = listOf(outgoingCall), activeCallId = "call_out_sync")
            testScheduler.runCurrent()
            assertEquals("poster_instant", vm.uiState.value.resolvedPoster?.id)
            assertEquals(PosterResolutionState.POSTER_AVAILABLE, vm.uiState.value.posterResolutionState)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `cold contact lookup stays in resolving state and falls back to NO_CUSTOM_POSTER when absent`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = newRepo(dispatcher)
            val sessionFlow = MutableStateFlow(CallSessionState())
            val contactsRepo = mockk<ContactsRepository>(relaxed = true)
            coEvery { contactsRepo.lookupContactByNumber("+15554443333") } coAnswers {
                delay(120L)
                ContactLookupOutcome.UnsavedNumber
            }
            coEvery { contactsRepo.findPhotoUriByNumber(any()) } returns null
            coEvery { contactsRepo.findLookupKeyByNumber(any()) } returns null

            val vm = buildCallViewModel(sessionFlow, contactsRepo, repo)
            advanceUntilIdle()

            val incomingCall = CallSnapshot("call_cold", "+15554443333", "", CallState.RINGING_INCOMING, isIncoming = true)
            sessionFlow.value = CallSessionState(calls = listOf(incomingCall), activeCallId = "call_cold")
            testScheduler.runCurrent()
            assertEquals(PosterResolutionState.RESOLVING_CALLER, vm.uiState.value.posterResolutionState)
            assertNull(vm.uiState.value.resolvedPoster)

            advanceUntilIdle()
            assertEquals(PosterResolutionState.NO_CUSTOM_POSTER, vm.uiState.value.posterResolutionState)
            assertNull(vm.uiState.value.resolvedPoster)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val map = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(map)
        override fun getString(key: String?, defValue: String?): String? = (map[key] as? String) ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (map[key] as? MutableSet<String>) ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (map[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (map[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private val removed = mutableSetOf<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply {
                if (key != null) pending[key] = value
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                if (key != null) pending[key] = values
            }
            override fun putInt(key: String?, value: Int) = apply {
                if (key != null) pending[key] = value
            }
            override fun putLong(key: String?, value: Long) = apply {
                if (key != null) pending[key] = value
            }
            override fun putFloat(key: String?, value: Float) = apply {
                if (key != null) pending[key] = value
            }
            override fun putBoolean(key: String?, value: Boolean) = apply {
                if (key != null) pending[key] = value
            }
            override fun remove(key: String?) = apply {
                if (key != null) removed.add(key)
            }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean {
                if (clearAll) map.clear()
                removed.forEach { map.remove(it) }
                pending.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
                return true
            }
            override fun apply() {
                commit()
            }
        }
    }
}
