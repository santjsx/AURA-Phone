package com.aura.phone.core

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.CallAudioState
import android.telecom.PhoneAccount
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.aura.phone.core.calllog.SystemCallLogRepository
import com.aura.phone.core.contacts.ContactLookupOutcome
import com.aura.phone.core.contacts.SystemContactsRepository
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.notification.CallNotificationManager
import com.aura.phone.core.settings.AppSettings
import com.aura.phone.core.settings.CallExtrasRepository
import com.aura.phone.core.settings.ContactClickAction
import com.aura.phone.core.settings.ContactNameFormat
import com.aura.phone.core.settings.DefaultStartTab
import com.aura.phone.core.telecom.AndroidTelecomController
import com.aura.phone.core.telecom.CallRegistry
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SevenDialerBatch1Test {

    @Before
    fun setup() {
        mockkStatic(ContextCompat::class)
        mockkStatic(Uri::class)
    }

    @After
    fun tearDown() {
        unmockkStatic(ContextCompat::class)
        unmockkStatic(Uri::class)
    }

    @Test
    fun getCallsForNumbers_usesParameterized7DigitLikeFilterWhenAllNumbersAreLong() = runBlocking {
        val context = mockk<Context>(relaxed = true)
        val resolver = mockk<ContentResolver>(relaxed = true)
        every { context.contentResolver } returns resolver
        every {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG)
        } returns PackageManager.PERMISSION_GRANTED

        val rows = listOf(
            arrayOf<Any?>(10L, "+15551234567", "Alice", 1_700_000_000_000L, 12L, CallLog.Calls.INCOMING_TYPE, "sim1", CallLog.Calls.PRESENTATION_ALLOWED),
            arrayOf<Any?>(11L, "+19991234567", "Other", 1_700_000_001_000L, 5L, CallLog.Calls.OUTGOING_TYPE, "sim1", CallLog.Calls.PRESENTATION_ALLOWED)
        )
        var pos = -1
        val cols = mapOf(
            CallLog.Calls._ID to 0,
            CallLog.Calls.NUMBER to 1,
            CallLog.Calls.CACHED_NAME to 2,
            CallLog.Calls.DATE to 3,
            CallLog.Calls.DURATION to 4,
            CallLog.Calls.TYPE to 5,
            CallLog.Calls.PHONE_ACCOUNT_ID to 6,
            CallLog.Calls.NUMBER_PRESENTATION to 7
        )
        val cursor = mockk<Cursor>(relaxed = true).also { c ->
            every { c.getColumnIndex(any()) } answers { cols[firstArg()] ?: -1 }
            every { c.moveToNext() } answers { pos++; pos < rows.size }
            every { c.getLong(0) } answers { rows[pos][0] as Long }
            every { c.getString(1) } answers { rows[pos][1] as String? }
            every { c.getString(2) } answers { rows[pos][2] as String? }
            every { c.getLong(3) } answers { rows[pos][3] as Long }
            every { c.getLong(4) } answers { rows[pos][4] as Long }
            every { c.getInt(5) } answers { rows[pos][5] as Int }
            every { c.getString(6) } answers { rows[pos][6] as String? }
            every { c.getInt(7) } answers { rows[pos][7] as Int }
        }

        val selectionSlot = slot<String>()
        val argsSlot = slot<Array<String>>()
        every {
            resolver.query(
                CallLog.Calls.CONTENT_URI,
                any(),
                capture(selectionSlot),
                capture(argsSlot),
                any()
            )
        } returns cursor

        val repo = SystemCallLogRepository(context, ioDispatcher = Dispatchers.Unconfined)
        val records = repo.getCallsForNumbers(listOf("+15551234567"))

        assertEquals("(${CallLog.Calls.NUMBER} LIKE ?)", selectionSlot.captured)
        assertEquals(listOf("%1234567"), argsSlot.captured.toList())
        assertEquals(1, records.size)
        assertEquals(10L, records.single().id)
    }

    @Test
    fun getCallsForNumbers_fallsBackToUnfilteredSelectionForShortCodes() = runBlocking {
        val context = mockk<Context>(relaxed = true)
        val resolver = mockk<ContentResolver>(relaxed = true)
        every { context.contentResolver } returns resolver
        every {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG)
        } returns PackageManager.PERMISSION_GRANTED
        every { resolver.query(CallLog.Calls.CONTENT_URI, any(), isNull(), isNull(), any()) } returns null

        val repo = SystemCallLogRepository(context, ioDispatcher = Dispatchers.Unconfined)
        val records = repo.getCallsForNumbers(listOf("*99"))

        assertTrue(records.isEmpty())
        verify(exactly = 1) { resolver.query(CallLog.Calls.CONTENT_URI, any(), isNull(), isNull(), any()) }
    }

    @Test
    fun lookupContactByNumber_usesWarmPhoneIndexBeforePhoneLookupIpc() = runBlocking {
        val context = mockk<Context>(relaxed = true)
        val resolver = mockk<ContentResolver>(relaxed = true)
        every { context.contentResolver } returns resolver
        every {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
        } returns PackageManager.PERMISSION_GRANTED
        every { Uri.encode(any()) } answers { firstArg<String>() ?: "" }
        mockkStatic(ContactsContract.CommonDataKinds.Phone::class)
        try {
            every {
                ContactsContract.CommonDataKinds.Phone.getTypeLabel(any(), any(), any())
            } returns "Mobile"

            var pos = -1
            val cols = mapOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID to 0,
                ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY to 1,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY to 2,
                ContactsContract.CommonDataKinds.Phone.NUMBER to 3,
                ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER to 4,
                ContactsContract.CommonDataKinds.Phone.TYPE to 5,
                ContactsContract.CommonDataKinds.Phone.LABEL to 6,
                ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI to 7,
                ContactsContract.CommonDataKinds.Phone.STARRED to 8,
                ContactsContract.CommonDataKinds.Phone.LAST_TIME_CONTACTED to 9
            )
            val phoneCursor = mockk<Cursor>(relaxed = true).also { c ->
                every { c.getColumnIndex(any()) } answers { cols[firstArg()] ?: -1 }
                every { c.moveToNext() } answers { pos++; pos == 0 }
                every { c.getLong(0) } returns 7L
                every { c.getString(1) } returns "lk7"
                every { c.getString(2) } returns "Aarav Sharma"
                every { c.getString(3) } returns "+1 (555) 222-3344"
                every { c.getString(4) } returns "+15552223344"
                every { c.getInt(5) } returns ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                every { c.getString(6) } returns null
                every { c.getString(7) } returns null
                every { c.getInt(8) } returns 0
                every { c.getLong(9) } returns 0L
            }
            every {
                resolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, any(), any(), any(), any())
            } returns phoneCursor

            val repo = SystemContactsRepository(context, ioDispatcher = Dispatchers.Unconfined)
            val contacts = repo.getContacts().first()
            assertEquals(1, contacts.size)

            val outcome = repo.lookupContactByNumber("+15552223344")
            assertTrue(outcome is ContactLookupOutcome.SavedContact)
            assertEquals("Aarav Sharma", (outcome as ContactLookupOutcome.SavedContact).identity.displayName)
            verify(exactly = 1) {
                resolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, any(), any(), any(), any())
            }
        } finally {
            unmockkStatic(ContactsContract.CommonDataKinds.Phone::class)
        }
    }

    @Test
    fun audioRouteStreamingAndCanAddCallUpdateSessionState() {
        assertEquals(AudioRoute.STREAMING, AudioRoute.fromTelecomRoute(0x00000010))

        val registry = CallRegistry()
        assertTrue(registry.sessionState.value.canAddCall)
        registry.setCanAddCall(false)
        assertFalse(registry.sessionState.value.canAddCall)

        val audioState = mockk<CallAudioState>()
        every { audioState.isMuted } returns false
        every { audioState.route } returns 0x00000010
        every { audioState.supportedRouteMask } returns (CallAudioState.ROUTE_EARPIECE or 0x00000010)
        every { audioState.activeBluetoothDevice } returns null
        every { audioState.supportedBluetoothDevices } returns emptyList()

        registry.updateAudioState(audioState)
        assertEquals(AudioRoute.STREAMING, registry.sessionState.value.audioRoute)
        assertTrue(AudioRoute.STREAMING in registry.sessionState.value.availableAudioRoutes)
    }

    @Test
    fun placeCall_usesSipSchemeForSipAddresses() {
        val context = mockk<Context>(relaxed = true)
        val telecomManager = mockk<TelecomManager>(relaxed = true)
        every { context.getSystemService(Context.TELECOM_SERVICE) } returns telecomManager
        every { context.getSystemService(TelecomManager::class.java) } returns telecomManager
        every {
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE)
        } returns PackageManager.PERMISSION_GRANTED

        val sipUri = mockk<Uri>(relaxed = true)
        every { sipUri.scheme } returns PhoneAccount.SCHEME_SIP
        every { sipUri.schemeSpecificPart } returns "alice@sip.example.org"
        every { Uri.fromParts(PhoneAccount.SCHEME_SIP, "alice@sip.example.org", null) } returns sipUri

        val uriSlot = slot<Uri>()
        every { telecomManager.placeCall(capture(uriSlot), any()) } returns Unit

        val controller = AndroidTelecomController(context, CallRegistry())
        val ok = controller.placeCall("alice@sip.example.org")

        assertTrue(ok)
        assertEquals(PhoneAccount.SCHEME_SIP, uriSlot.captured.scheme)
        assertEquals("alice@sip.example.org", uriSlot.captured.schemeSpecificPart)
    }

    @Test
    fun settingsBackupMapRoundTripsAllAppSettingsFieldsAndRestoresLegacy() {
        val full = AppSettings(
            simpleMode = true,
            highContrast = true,
            announceCallerTTS = true,
            reducedMotion = true,
            proximitySensorEnabled = false,
            customVoicemailNumber = "*86",
            defaultSimId = "sim-2",
            vibrateOnConnect = false,
            vibrateOnDisconnect = false,
            maxRingtoneVolumeIncoming = true,
            floatingCallBubbleEnabled = true,
            openDialpadAtLaunch = true,
            groupSubsequentCalls = false,
            showFrequentContactsShortcuts = false,
            showCallConfirmation = true,
            hideDialpadLetters = true,
            formatPhoneNumbers = false,
            onContactClickAction = ContactClickAction.CALL,
            defaultStartTab = DefaultStartTab.CONTACTS,
            lastUsedTab = "CONTACTS",
            contactNameFormat = ContactNameFormat.SURNAME_COMMA_FIRST,
            defaultContactAccountName = "user@example.com",
            defaultContactAccountType = "com.google",
            hasDefaultContactAccountChoice = true
        )

        val serializedMap = CallExtrasRepository.settingsToMap(full)
        val restored = CallExtrasRepository.settingsFromMap(serializedMap, AppSettings())
        assertEquals(full, restored)

        // Legacy v1 payload lacking newer keys preserves currentSettings values safely
        val baseline = AppSettings(vibrateOnConnect = false, hideDialpadLetters = true)
        val legacyRestored = CallExtrasRepository.settingsFromMap(mapOf("simpleMode" to true), baseline)
        assertTrue(legacyRestored.simpleMode)
        assertFalse(legacyRestored.vibrateOnConnect)
        assertTrue(legacyRestored.hideDialpadLetters)
    }

    @Test
    fun dialableMissedNumber_rejectsPrivateAndUnknownLabels() {
        val context = mockk<Context>(relaxed = true)
        val notifManager = mockk<android.app.NotificationManager>(relaxed = true)
        every { context.getSystemService(Context.NOTIFICATION_SERVICE) } returns notifManager
        val manager = CallNotificationManager(context)
        assertFalse(manager.isDialableMissedNumber(""))
        assertFalse(manager.isDialableMissedNumber("   "))
        assertFalse(manager.isDialableMissedNumber("Private Number"))
        assertFalse(manager.isDialableMissedNumber("Unknown"))
        assertTrue(manager.isDialableMissedNumber("+1 (555) 123-4567"))
        assertTrue(manager.isDialableMissedNumber("*86"))
    }
}
