package com.aura.phone.core

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.telecom.Call
import android.telecom.VideoProfile
import androidx.compose.ui.unit.dp
import com.aura.phone.core.designsystem.components.blockOrReportNumber
import com.aura.phone.core.model.CallState
import com.aura.phone.core.notification.CallNotificationManager
import com.aura.phone.core.notification.CallNotificationReceiver
import com.aura.phone.core.screening.LocalSpamShieldRepository
import com.aura.phone.core.screening.model.ScreeningAction
import com.aura.phone.core.telecom.AndroidTelecomController
import com.aura.phone.core.telecom.CallPresentationTracker
import com.aura.phone.core.telecom.CallRegistry
import com.aura.phone.core.telecom.IncomingPresentationMode
import com.aura.phone.core.telecom.resolveIncomingPresentationMode
import com.aura.phone.ui.call.incomingCommitThresholdDp
import com.aura.phone.ui.call.resolveIncomingDragTargetName
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap

class CallAnswerAndActionsTest {

    @Test
    fun answerCallRoutesThroughTelecomAudioOnlyAndHandlesMissingOrThrowingCall() {
        val context = mockk<Context>(relaxed = true)
        val registry = CallRegistry()
        val controller = AndroidTelecomController(context, registry)

        val call = mockk<Call>(relaxed = true)
        every { call.state } returns Call.STATE_RINGING
        every { call.details.accountHandle } returns null
        val callId = registry.registerCall(call)

        assertTrue(controller.answerCall(callId))
        verify(exactly = 1) { call.answer(VideoProfile.STATE_AUDIO_ONLY) }

        assertFalse(controller.answerCall("non-existent-call"))

        every { call.answer(any()) } throws IllegalStateException("Telecom failure")
        assertFalse(controller.answerCall(callId))
    }

    @Test
    fun incomingNotificationAnswerTargetsBroadcastReceiverLikeDecline() {
        val context = mockk<Context>(relaxed = true)
        every { context.getSystemService(Context.NOTIFICATION_SERVICE) } returns mockk<NotificationManager>(relaxed = true)
        val manager = CallNotificationManager(context)

        val answerRoute = manager.incomingAnswerRoute("call-123")
        val declineRoute = manager.incomingDeclineRoute("call-123")

        assertEquals(CallNotificationManager.ACTION_ANSWER, answerRoute.action)
        assertEquals(CallNotificationReceiver::class.java.name, answerRoute.receiverClassName)
        assertEquals("call-123", answerRoute.callId)

        assertEquals(CallNotificationManager.ACTION_REJECT, declineRoute.action)
        assertEquals(CallNotificationReceiver::class.java.name, declineRoute.receiverClassName)
        assertEquals("call-123", declineRoute.callId)

        mockkStatic(Uri::class)
        mockkStatic(PendingIntent::class)
        try {
            every { Uri.parse(any()) } returns mockk(relaxed = true)
            every { PendingIntent.getBroadcast(any(), any(), any(), any()) } returns mockk(relaxed = true)
            manager.buildIncomingBroadcastPendingIntent(answerRoute)
            manager.buildIncomingBroadcastPendingIntent(declineRoute)
            verify(exactly = 1) {
                PendingIntent.getBroadcast(context, "call-123".hashCode() + 1, any(), any())
            }
            verify(exactly = 1) {
                PendingIntent.getBroadcast(context, "call-123".hashCode() + 2, any(), any())
            }
        } finally {
            unmockkStatic(Uri::class)
            unmockkStatic(PendingIntent::class)
        }
    }

    @Test
    fun callPresentationTrackerLaunchesActivityOnceWhenRingingCallIsAnswered() {
        val tracker = CallPresentationTracker()

        // Non-ringing outgoing call should not trigger answered transition launch
        assertFalse(tracker.shouldLaunchOnAnswered("out-1", CallState.DIALING))
        assertFalse(tracker.shouldLaunchOnAnswered("out-1", CallState.ACTIVE))

        // Ringing call becomes tracked, then transitions to ACTIVE (e.g. answered via notification)
        assertFalse(tracker.shouldLaunchOnAnswered("in-1", CallState.RINGING_INCOMING))
        assertTrue(tracker.shouldLaunchOnAnswered("in-1", CallState.CONNECTING))
        // Repeated emissions for the same answered call must not re-launch
        assertFalse(tracker.shouldLaunchOnAnswered("in-1", CallState.ACTIVE))

        // Pruning inactive call and re-ringing resets cleanly
        tracker.retainActive(emptySet<String>())
        assertFalse(tracker.shouldLaunchOnAnswered("in-1", CallState.RINGING_INCOMING))
        assertTrue(tracker.shouldLaunchOnAnswered("in-1", CallState.ACTIVE))
    }

    @Test
    fun incomingDragTargetResolvesSymmetricallyForLtrAndRtl() {
        val threshold = 80f
        val vertical = 64f

        // LTR: right (+85) answers, left (-85) declines
        assertEquals("ANSWER", resolveIncomingDragTargetName(85f, 0f, threshold, vertical, hasVoicemail = true, isRtl = false))
        assertEquals("DECLINE", resolveIncomingDragTargetName(-85f, 0f, threshold, vertical, hasVoicemail = true, isRtl = false))

        // RTL: Start is right, End is left -> dragging left (-85) answers, dragging right (+85) declines
        assertEquals("ANSWER", resolveIncomingDragTargetName(-85f, 0f, threshold, vertical, hasVoicemail = true, isRtl = true))
        assertEquals("DECLINE", resolveIncomingDragTargetName(85f, 0f, threshold, vertical, hasVoicemail = true, isRtl = true))

        // Vertical targets
        assertEquals("VOICEMAIL", resolveIncomingDragTargetName(0f, -70f, threshold, vertical, hasVoicemail = true, isRtl = false))
        assertEquals("QUICK_REPLY", resolveIncomingDragTargetName(0f, 70f, threshold, vertical, hasVoicemail = true, isRtl = false))
    }

    @Test
    fun blockOrReportPersistsBlockedNumberAndOptionalSpamLog() = runBlocking {
        val context = mockk<Context>(relaxed = true)
        val repo = LocalSpamShieldRepository(context, InMemoryPrefs())

        assertTrue(blockOrReportNumber(repo, "+1 555 010 9988", "Spam / Telemarketer", reportAsSpam = true))
        assertTrue(repo.isNumberBlocked("+15550109988"))
        val logs = repo.getScreeningLogs().first()
        assertEquals(1, logs.size)
        assertEquals(ScreeningAction.REJECT, logs.first().action)
        assertTrue(logs.first().details.contains("Spam / Telemarketer"))

        assertTrue(blockOrReportNumber(repo, "+1 555 010 7766", "Blocked manually", reportAsSpam = false))
        assertTrue(repo.isNumberBlocked("+15550107766"))
        assertEquals(1, repo.getScreeningLogs().first().size)
    }

    @Test
    fun incomingCommitThresholdStaysWithinLockScreenSafetyAndReachabilityBounds() {
        listOf(88.dp, 128.dp, 140.dp, 168.dp, 180.dp).forEach { targetOffset ->
            val threshold = incomingCommitThresholdDp(targetOffset)
            // Must reject short < 20dp drags required by LockScreenCallActionsTest, and stay reachable on wide screens
            assertTrue("threshold=$threshold for $targetOffset should be >= 52.dp", threshold >= 52.dp)
            assertTrue("threshold=$threshold for $targetOffset should be <= 64.dp", threshold <= 64.dp)
            assertTrue("threshold=$threshold should leave headroom below $targetOffset", threshold < targetOffset)
        }
        // Short accidental drag (< 20dp mapped to px) must never resolve to an action target
        assertEquals("NONE", resolveIncomingDragTargetName(50f, 0f, 150f, 120f, hasVoicemail = true, isRtl = false))
        assertEquals("NONE", resolveIncomingDragTargetName(-50f, 0f, 150f, 120f, hasVoicemail = true, isRtl = false))
    }

    @Test
    fun cancelIncomingNotificationCancelsIncomingPopupIdAndAllCancelsBoth() {
        val context = mockk<Context>(relaxed = true)
        val notificationManager = mockk<NotificationManager>(relaxed = true)
        every { context.getSystemService(Context.NOTIFICATION_SERVICE) } returns notificationManager
        val manager = CallNotificationManager(context)

        manager.cancelIncomingCallNotification()
        verify(exactly = 1) { notificationManager.cancel(CallNotificationManager.NOTIFICATION_ID_BASE + 1) }
        verify(exactly = 0) { notificationManager.cancel(CallNotificationManager.NOTIFICATION_ID_BASE) }

        manager.cancelAllCallNotifications()
        verify(exactly = 2) { notificationManager.cancel(CallNotificationManager.NOTIFICATION_ID_BASE + 1) }
        verify(exactly = 1) { notificationManager.cancel(CallNotificationManager.NOTIFICATION_ID_BASE) }
    }

    @Test
    fun incomingPresentationModeIsMutuallyExclusiveByPhoneState() {
        // Unlocked & screen on outside CallActivity -> only heads-up popup
        assertEquals(
            IncomingPresentationMode.HEADS_UP_POPUP,
            resolveIncomingPresentationMode(
                isDeviceLockedOrScreenOff = false,
                isCallActivityVisible = false,
                canShowIncomingNotifications = true
            )
        )

        // Locked or screen off -> only full-screen CallActivity
        assertEquals(
            IncomingPresentationMode.FULL_SCREEN,
            resolveIncomingPresentationMode(
                isDeviceLockedOrScreenOff = true,
                isCallActivityVisible = false,
                canShowIncomingNotifications = true
            )
        )

        // Unlocked, CallActivity already visible -> stay full-screen, suppress heads-up popup
        assertEquals(
            IncomingPresentationMode.FULL_SCREEN,
            resolveIncomingPresentationMode(
                isDeviceLockedOrScreenOff = false,
                isCallActivityVisible = true,
                canShowIncomingNotifications = true
            )
        )

        // Unlocked, incoming notification channel blocked -> fall back to full-screen
        assertEquals(
            IncomingPresentationMode.FULL_SCREEN,
            resolveIncomingPresentationMode(
                isDeviceLockedOrScreenOff = false,
                isCallActivityVisible = false,
                canShowIncomingNotifications = false
            )
        )
    }

    private class InMemoryPrefs : SharedPreferences {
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
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clearAll) map.clear()
                pending.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
            }
        }
    }
}
