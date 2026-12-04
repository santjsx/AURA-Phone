package com.aura.phone.core.notification

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import com.aura.phone.AuraApplication
import com.aura.phone.core.model.AudioRoute
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Dedicated phoneCall ForegroundService so ongoing CallStyle notifications remain valid on Android 12+.
 */
class OngoingCallForegroundService : Service() {

    companion object {
        private const val TAG = "AuraOngoingCallFgs"
        private const val MIN_POST_INTERVAL_MS = 300L

        fun startOrUpdate(context: Context) {
            val intent = Intent(context, OngoingCallForegroundService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Unable to start OngoingCallForegroundService directly", e)
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, OngoingCallForegroundService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "Unable to stop OngoingCallForegroundService cleanly", e)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastPostUptimeMs: Long = 0L
    private var pendingPromoteJob: Job? = null

    private val app: AuraApplication
        get() = application as AuraApplication

    private fun selectOngoingCall(session: com.aura.phone.core.model.CallSessionState): com.aura.phone.core.model.CallSnapshot? {
        return session.foregroundCall?.takeIf { !it.state.isTerminated && !it.state.isRinging }
            ?: session.calls.firstOrNull { it.state == com.aura.phone.core.model.CallState.ACTIVE }
            ?: session.calls.firstOrNull { !it.state.isTerminated && !it.state.isRinging }
    }

    override fun onCreate() {
        super.onCreate()
        serviceScope.launch {
            app.callRegistry.sessionState.map { session ->
                Triple(
                    selectOngoingCall(session),
                    session.isMuted,
                    session.audioRoute == AudioRoute.SPEAKER
                )
            }.distinctUntilChanged().collect { (call, isMuted, isSpeakerOn) ->
                if (call == null) {
                    pendingPromoteJob?.cancel()
                    ServiceCompat.stopForeground(this@OngoingCallForegroundService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    schedulePromoteForeground(call, isMuted, isSpeakerOn)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val session = app.callRegistry.sessionState.value
        val ongoing = selectOngoingCall(session)
        if (ongoing == null) {
            // Never post a competing incoming notification on channel/ID 4001 for a ringing call;
            // fulfill API 26+ startForeground contract briefly if needed and immediately stop cleanly.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val transient = androidx.core.app.NotificationCompat.Builder(
                    this,
                    CallNotificationManager.CHANNEL_ACTIVE_ID
                )
                    .setSmallIcon(com.aura.phone.R.drawable.ic_notification_call)
                    .setContentTitle(getString(com.aura.phone.R.string.app_name))
                    .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MIN)
                    .build()
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceCompat.startForeground(
                            this,
                            CallNotificationManager.NOTIFICATION_ID_BASE,
                            transient,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                        )
                    } else {
                        startForeground(CallNotificationManager.NOTIFICATION_ID_BASE, transient)
                    }
                }
            }
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        promoteForeground(ongoing, session.isMuted, session.audioRoute == AudioRoute.SPEAKER)
        return START_NOT_STICKY
    }

    private fun schedulePromoteForeground(
        call: com.aura.phone.core.model.CallSnapshot,
        isMuted: Boolean,
        isSpeakerOn: Boolean
    ) {
        pendingPromoteJob?.cancel()
        val elapsedSinceLast = SystemClock.uptimeMillis() - lastPostUptimeMs
        if (elapsedSinceLast >= MIN_POST_INTERVAL_MS || lastPostUptimeMs == 0L) {
            promoteForeground(call, isMuted, isSpeakerOn)
        } else {
            val waitMs = (MIN_POST_INTERVAL_MS - elapsedSinceLast).coerceAtLeast(1L)
            pendingPromoteJob = serviceScope.launch {
                delay(waitMs)
                promoteForeground(call, isMuted, isSpeakerOn)
            }
        }
    }

    private fun promoteForeground(
        call: com.aura.phone.core.model.CallSnapshot,
        isMuted: Boolean,
        isSpeakerOn: Boolean
    ) {
        lastPostUptimeMs = SystemClock.uptimeMillis()
        val notification = app.callNotificationManager.ongoingNotification(
            call = call,
            isMuted = isMuted,
            useCallStyle = true,
            isSpeakerOn = isSpeakerOn
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    CallNotificationManager.NOTIFICATION_ID_BASE,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                )
            } else {
                startForeground(CallNotificationManager.NOTIFICATION_ID_BASE, notification)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed calling startForeground for ongoing call", e)
            app.callNotificationManager.showCallNotification(call, isMuted, isSpeakerOn = isSpeakerOn)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
