package com.aura.phone.core

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.telecom.Call
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.aura.phone.core.calllog.SystemCallLogRepository
import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallGroup
import com.aura.phone.core.model.CallLogFilter
import com.aura.phone.core.model.CallRecord
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.screening.CallScreeningEngine
import com.aura.phone.core.screening.SpamShieldRepository
import com.aura.phone.core.screening.model.ScreeningAction
import com.aura.phone.core.screening.model.ScreeningSettings
import com.aura.phone.core.settings.CallExtrasRepository
import com.aura.phone.core.settings.LocalSettingsRepository
import com.aura.phone.core.telecom.AndroidTelecomController
import com.aura.phone.core.telecom.CallRegistry
import com.aura.phone.core.telecom.PhoneNumberSanitizer
import com.aura.phone.core.updates.OtaVersionUtils
import com.aura.phone.ui.recents.filterPreloadedCallGroups
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap

class AuditRegressionTest {

    @Test
    fun emergencyNumberFallsBackToSystemDialerWithoutCallPhonePermission() {
        val context = mockk<Context>(relaxed = true)
        val telecomManager = mockk<TelecomManager>(relaxed = true)
        val telephonyManager = mockk<TelephonyManager>(relaxed = true)
        every { context.getSystemService(Context.TELECOM_SERVICE) } returns telecomManager
        every { context.getSystemService(Context.TELEPHONY_SERVICE) } returns telephonyManager
        every { telephonyManager.isEmergencyNumber("911") } returns true

        val telUri = mockk<Uri>(relaxed = true)
        mockkStatic(ContextCompat::class)
        mockkStatic(Uri::class)
        mockkStatic(PhoneNumberUtils::class)
        try {
            every { ContextCompat.checkSelfPermission(context, android.Manifest.permission.CALL_PHONE) } returns PackageManager.PERMISSION_DENIED
            every { Uri.fromParts("tel", "911", null) } returns telUri
            @Suppress("DEPRECATION")
            every { PhoneNumberUtils.isEmergencyNumber("911") } returns true

            val controller = AndroidTelecomController(context, CallRegistry())
            val result = controller.placeCall("911", null)

            assertTrue(result)
            verify(exactly = 1) { context.startActivity(any()) }
        } finally {
            unmockkStatic(ContextCompat::class)
            unmockkStatic(Uri::class)
            unmockkStatic(PhoneNumberUtils::class)
        }
    }

    @Test
    fun redactForLogMasksSensitiveDigits() {
        assertEquals("***1299", PhoneNumberSanitizer.redactForLog("+91 98402 51299"))
        assertEquals("***", PhoneNumberSanitizer.redactForLog("911"))
        assertEquals("<empty>", PhoneNumberSanitizer.redactForLog("   "))
        assertEquals("<empty>", PhoneNumberSanitizer.redactForLog(null))
    }

    @Test
    fun otaAuthHeaderOnlySentOverHttpsToGitHubHosts() {
        assertTrue(OtaVersionUtils.canAttachAuthHeader("https://api.github.com/repos/santjsx/AURA-Phone/releases/latest"))
        assertTrue(OtaVersionUtils.canAttachAuthHeader("https://github.com/santjsx/AURA-Phone/releases/download/v2.1/app.apk"))
        assertTrue(OtaVersionUtils.canAttachAuthHeader("https://objects.githubusercontent.com/some/asset.apk"))
        assertFalse(OtaVersionUtils.canAttachAuthHeader("http://api.github.com/repos/santjsx/AURA-Phone/releases/latest"))
        assertFalse(OtaVersionUtils.canAttachAuthHeader("https://evil.example.com/feed.json"))
        assertFalse(OtaVersionUtils.canAttachAuthHeader("not a url"))
    }

    @Test
    fun callSnapshotDurationUsesMonotonicAnchorRegardlessOfWallClockShift() {
        var monotonicNow = 200_000L
        var wallNow = 1_700_000_000_000L
        val registry = CallRegistry(
            elapsedRealtimeProvider = { monotonicNow },
            wallClockProvider = { wallNow }
        )

        val call = mockk<Call>(relaxed = true)
        every { call.state } returns Call.STATE_ACTIVE
        every { call.parent } returns null
        every { call.details.connectTimeMillis } returns 1_700_000_000_000L
        every { call.details.handlePresentation } returns TelecomManager.PRESENTATION_ALLOWED
        every { call.details.handle.schemeSpecificPart } returns "+15551234567"
        every { call.details.accountHandle } returns null

        registry.registerCall(call)
        monotonicNow += 30_000L
        // Simulate backward wall clock NTP/timezone jump during call
        wallNow -= 3_600_000L
        val snapshot = registry.sessionState.value.foregroundCall!!
        val computed = snapshot.getDurationSeconds(nowMillis = null, nowElapsedRealtimeMillis = monotonicNow)
        assertEquals(30L, computed)
    }

    @Test
    fun callRegistryDefaultsCapabilitiesSafelyAndIgnoresConferenceChildrenForSwap() {
        val registry = CallRegistry()
        val confCall = mockk<Call>(relaxed = true)
        val child1 = mockk<Call>(relaxed = true)
        val child2 = mockk<Call>(relaxed = true)

        every { confCall.state } returns Call.STATE_ACTIVE
        every { confCall.parent } returns null
        every { confCall.details } returns null
        every { child1.state } returns Call.STATE_ACTIVE
        every { child1.parent } returns confCall
        every { child2.state } returns Call.STATE_ACTIVE
        every { child2.parent } returns confCall

        registry.registerCall(confCall)
        registry.registerCall(child1)
        registry.registerCall(child2)

        val snapshot = registry.sessionState.value.foregroundCall!!
        assertFalse(snapshot.capabilities.canHold)
        assertFalse(snapshot.capabilities.canMute)
        assertFalse(snapshot.capabilities.canSwap)

        // Adding an independent second top-level held call with CAPABILITY_HOLD enables swap
        val secondTopLevel = mockk<Call>(relaxed = true)
        every { secondTopLevel.state } returns Call.STATE_HOLDING
        every { secondTopLevel.parent } returns null
        every { secondTopLevel.details.can(Call.Details.CAPABILITY_HOLD) } returns true
        every { secondTopLevel.details.can(Call.Details.CAPABILITY_MUTE) } returns true
        every { secondTopLevel.details.accountHandle } returns null

        val confDetails = mockk<Call.Details>(relaxed = true)
        every { confDetails.can(Call.Details.CAPABILITY_HOLD) } returns true
        every { confDetails.can(Call.Details.CAPABILITY_MUTE) } returns true
        every { confDetails.accountHandle } returns null
        every { confCall.details } returns confDetails

        registry.registerCall(secondTopLevel)
        val updated = registry.sessionState.value.foregroundCall!!
        assertTrue(updated.capabilities.canHold)
        assertTrue(updated.capabilities.canSwap)
    }

    @Test
    fun callLogAndExtrasAvoidSevenDigitCrossAreaCollision() {
        val context = mockk<Context>(relaxed = true)
        val callLogRepo = SystemCallLogRepository(context)

        assertFalse(callLogRepo.areNumbersEquivalent("+12125550100", "5550100"))
        assertFalse(callLogRepo.areNumbersEquivalent("+12125550100", "+16465550100"))
        assertTrue(callLogRepo.areNumbersEquivalent("+91 98402 51299", "09840251299"))
        assertTrue(callLogRepo.areNumbersEquivalent("555-0100", "5550100"))

        val prefs = InMemorySharedPreferences()
        val extras = CallExtrasRepository(context, prefs)
        assertFalse(extras.normalizeKey("5550100") == extras.normalizeKey("2125550100"))
        assertEquals(extras.normalizeKey("+91 98402 51299"), extras.normalizeKey("09840251299"))
    }

    @Test
    fun settingsRepositoryConcurrentMutationsNeverLoseUpdates() = runBlocking {
        val context = mockk<Context>(relaxed = true)
        val repo = LocalSettingsRepository(context, InMemorySharedPreferences())

        val jobs = listOf(
            async { repo.setSimpleMode(true) },
            async { repo.setHighContrast(true) },
            async { repo.setAnnounceCallerTTS(true) },
            async { repo.setReducedMotion(true) },
            async { repo.setProximitySensorEnabled(false) },
            async { repo.setDialpadTones(false) },
            async { repo.setHapticFeedback(false) },
            async { repo.setCustomVoicemailNumber("*86") }
        )
        jobs.awaitAll()

        val final = repo.settings.first()
        assertTrue(final.simpleMode)
        assertTrue(final.highContrast)
        assertTrue(final.announceCallerTTS)
        assertTrue(final.reducedMotion)
        assertFalse(final.proximitySensorEnabled)
        assertFalse(final.dialpadTones)
        assertFalse(final.hapticFeedback)
        assertEquals("*86", final.customVoicemailNumber)
    }

    @Test
    fun screeningEngineHandlesNullAndBlankSafely() = runBlocking {
        val spamRepo = mockk<SpamShieldRepository>(relaxed = true)
        val contactsRepo = mockk<ContactsRepository>(relaxed = true)
        coEvery { spamRepo.getSettings() } returns flowOf(ScreeningSettings(enabled = true, blockPrivateNumbers = false))
        coEvery { spamRepo.isNumberBlocked(any()) } returns false

        val engine = CallScreeningEngine(spamRepo, contactsRepo)
        assertEquals(ScreeningAction.ALLOW, engine.evaluate(null).action)
        assertEquals(ScreeningAction.ALLOW, engine.evaluate("   ").action)
    }

    @Test
    fun filterPreloadedCallGroupsExtractsMatchingRecordsWithoutCrossFilterLeak() {
        val rOut = CallRecord(10L, "5550100", "Alice", 1000L, 12L, CallDirection.OUTGOING)
        val rMiss = CallRecord(11L, "5550100", "Alice", 900L, 0L, CallDirection.MISSED)
        val mixedGroup = CallGroup(
            primaryId = 10L,
            number = "5550100",
            displayName = "Alice",
            latestTimestampMillis = 1000L,
            direction = CallDirection.OUTGOING,
            records = listOf(rOut, rMiss),
            dateGroup = "Today"
        )
        val incomingOnlyGroup = CallGroup(
            primaryId = 20L,
            number = "5550200",
            displayName = "Bob",
            latestTimestampMillis = 800L,
            direction = CallDirection.INCOMING,
            records = listOf(CallRecord(20L, "5550200", "Bob", 800L, 30L, CallDirection.INCOMING)),
            dateGroup = "Today"
        )

        val missedFiltered = filterPreloadedCallGroups(listOf(mixedGroup, incomingOnlyGroup), CallLogFilter.MISSED)
        assertEquals(1, missedFiltered.size)
        assertEquals(11L, missedFiltered.first().primaryId)
        assertEquals(CallDirection.MISSED, missedFiltered.first().direction)
        assertEquals(1, missedFiltered.first().records.size)

        val outgoingFiltered = filterPreloadedCallGroups(listOf(incomingOnlyGroup), CallLogFilter.OUTGOING)
        assertTrue(outgoingFiltered.isEmpty())
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val map = ConcurrentHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = HashMap(map)
        override fun getString(key: String?, defValue: String?): String? = (map[key] as? String) ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (map[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (map[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = key != null && map.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = HashMap<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clearAll = true }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) map.clear()
                pending.forEach { (k, v) ->
                    if (v == null) map.remove(k) else map[k] = v
                }
            }
        }
    }
}
