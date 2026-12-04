package com.aura.phone.core.notification

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.PopupMenu
import com.aura.phone.AuraApplication
import com.aura.phone.R
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallSessionState
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.telecom.CallAction
import com.aura.phone.core.telecom.IncomingUiVisibility
import com.aura.phone.ui.call.CallActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Clean-room optional floating call bubble overlay shown only when:
 * - User enabled floating bubble and granted SYSTEM_ALERT_WINDOW,
 * - An ongoing (non-ringing) call exists,
 * - No incoming RINGING call is active, and
 * - CallActivity is not currently visible in the foreground.
 *
 * Uses explicit [ACTION_STOP] before [stopSelf] so startForeground() always runs
 * first and avoids ForegroundServiceDidNotStartInTimeException on Android 12+.
 */
class FloatingCallBubbleService : Service() {

    companion object {
        private const val TAG = "AuraFloatingBubble"
        private const val CHANNEL_ID = "aura_floating_bubble_channel"
        private const val NOTIFICATION_ID = 4109
        const val ACTION_START_OR_SYNC = "com.aura.phone.ACTION_BUBBLE_START"
        const val ACTION_STOP = "com.aura.phone.ACTION_BUBBLE_STOP"

        @Volatile
        private var hiddenForCallId: String? = null

        @Volatile
        private var isRunning: Boolean = false

        fun resetHiddenForCall() {
            hiddenForCallId = null
        }

        fun sync(
            context: Context,
            enabled: Boolean,
            session: CallSessionState,
            isCallActivityVisible: Boolean
        ) {
            val hasOverlayPermission = Settings.canDrawOverlays(context)
            val hasRinging = session.calls.any { it.state == CallState.RINGING_INCOMING }
            val ongoingCall = session.foregroundCall?.takeIf { !it.state.isTerminated && !it.state.isRinging }
                ?: session.calls.firstOrNull { !it.state.isTerminated && !it.state.isRinging }

            if (ongoingCall == null) {
                hiddenForCallId = null
            }

            val shouldShow = enabled &&
                hasOverlayPermission &&
                ongoingCall != null &&
                !hasRinging &&
                !isCallActivityVisible &&
                hiddenForCallId != ongoingCall.id

            if (shouldShow) {
                val intent = Intent(context, FloatingCallBubbleService::class.java).apply {
                    action = ACTION_START_OR_SYNC
                }
                runCatching {
                    isRunning = true
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                }.onFailure {
                    isRunning = false
                    Log.w(TAG, "Unable to start FloatingCallBubbleService", it)
                }
            } else if (isRunning) {
                val stopIntent = Intent(context, FloatingCallBubbleService::class.java).apply {
                    action = ACTION_STOP
                }
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(stopIntent)
                    } else {
                        context.startService(stopIntent)
                    }
                }.onFailure {
                    Log.w(TAG, "Unable to send ACTION_STOP to FloatingCallBubbleService", it)
                }
            }
        }
    }

    private val app: AuraApplication
        get() = application as AuraApplication

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var bubbleView: ImageButton? = null
    private var bubbleWindowParams: WindowManager.LayoutParams? = null
    private var dockedLeft = false
    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        ensureForeground()
        serviceScope.launch {
            combine(
                app.callRegistry.sessionState,
                app.settingsRepository.settings,
                IncomingUiVisibility.isCallActivityVisible
            ) { session, settings, activityVisible ->
                Triple(session, settings.floatingCallBubbleEnabled, activityVisible)
            }.collect { (session, enabled, activityVisible) ->
                val ongoing = selectOngoingCall(session)
                val hasRinging = session.calls.any { it.state == CallState.RINGING_INCOMING }
                if (!enabled ||
                    !Settings.canDrawOverlays(this@FloatingCallBubbleService) ||
                    ongoing == null ||
                    hasRinging ||
                    activityVisible ||
                    hiddenForCallId == ongoing.id
                ) {
                    removeBubbleView()
                    if (ongoing == null || !enabled || !Settings.canDrawOverlays(this@FloatingCallBubbleService)) {
                        stopGracefully()
                    }
                } else {
                    ensureBubbleAttached(ongoing, session)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureForeground()
        if (intent?.action == ACTION_STOP) {
            removeBubbleView()
            stopGracefully()
            return START_NOT_STICKY
        }

        val session = app.callRegistry.sessionState.value
        val ongoing = selectOngoingCall(session)
        val hasRinging = session.calls.any { it.state == CallState.RINGING_INCOMING }
        if (ongoing == null || hasRinging || IncomingUiVisibility.isCallActivityVisible.value) {
            removeBubbleView()
            if (ongoing == null) {
                stopGracefully()
            }
            return START_NOT_STICKY
        }
        if (hiddenForCallId != ongoing.id && Settings.canDrawOverlays(this)) {
            ensureBubbleAttached(ongoing, session)
        }
        return START_STICKY
    }

    private fun selectOngoingCall(session: CallSessionState): CallSnapshot? {
        return session.foregroundCall?.takeIf { !it.state.isTerminated && !it.state.isRinging }
            ?: session.calls.firstOrNull { !it.state.isTerminated && !it.state.isRinging }
    }

    private fun ensureForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Floating call bubble",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                setSound(null, null)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
        val returnIntent = Intent(this, CallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            returnIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
            .setSmallIcon(R.drawable.ic_notification_call)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Tap to return to ongoing call")
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility", "RtlHardcoded")
    private fun ensureBubbleAttached(call: CallSnapshot, session: CallSessionState) {
        if (bubbleView != null) {
            bubbleView?.contentDescription = "Ongoing call with ${call.displayName.ifBlank { call.number }}. Tap for call options."
            return
        }

        val wm = getSystemService(WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm

        val sizePx = dp(56)
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or if (dockedLeft) Gravity.LEFT else Gravity.RIGHT
            x = dp(12)
            y = dp(140)
            alpha = 0.92f
        }
        bubbleWindowParams = params

        val button = ImageButton(this).apply {
            setImageResource(R.drawable.ic_notification_call)
            setColorFilter(Color.parseColor("#F8EFF6"))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val bg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2C2231"))
                setStroke(dp(1), Color.parseColor("#22FFFFFF"))
            }
            background = bg
            elevation = dp(6).toFloat()
            contentDescription = "Ongoing call with ${call.displayName.ifBlank { call.number }}. Tap for call options."
            setOnClickListener { anchor -> showBubbleMenu(anchor, session) }
            setOnTouchListener { view, event ->
                val p = bubbleWindowParams ?: return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = p.x
                        initialY = p.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        p.alpha = 1.0f
                        runCatching { windowManager?.updateViewLayout(view, p) }
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - initialTouchX).toInt()
                        p.x = if (dockedLeft) initialX + dx else initialX - dx
                        p.y = initialY + (event.rawY - initialTouchY).toInt()
                        runCatching { windowManager?.updateViewLayout(view, p) }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val dx = abs(event.rawX - initialTouchX)
                        val dy = abs(event.rawY - initialTouchY)
                        if (dx < dp(6) && dy < dp(6)) {
                            view.performClick()
                        } else {
                            snapToEdge(dockLeft = event.rawX < resources.displayMetrics.widthPixels / 2f)
                        }
                        p.alpha = 0.92f
                        runCatching { windowManager?.updateViewLayout(view, p) }
                        true
                    }
                    else -> false
                }
            }
        }

        runCatching {
            wm.addView(button, params)
            bubbleView = button
        }.onFailure {
            Log.w(TAG, "Unable to attach floating call bubble", it)
        }
    }

    @SuppressLint("RtlHardcoded")
    private fun showBubbleMenu(anchor: View, session: CallSessionState) {
        val currentCall = selectOngoingCall(app.callRegistry.sessionState.value) ?: return
        val gravity = if (dockedLeft) Gravity.LEFT else Gravity.RIGHT
        val popup = runCatching {
            PopupMenu(this, anchor, gravity)
        }.getOrElse {
            openCallScreen()
            return
        }
        popup.menu.add(0, 1, 0, "Return to call")
        popup.menu.add(0, 2, 1, if (session.isMuted) "Unmute" else "Mute")
        popup.menu.add(0, 3, 2, if (session.audioRoute == AudioRoute.SPEAKER) "Turn speaker off" else "Speaker")
        popup.menu.add(0, 4, 3, "Hide bubble")
        popup.menu.add(0, 5, 4, "End call")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> {
                    openCallScreen()
                    true
                }
                2 -> {
                    app.callActionDispatcher.dispatch(CallAction.SetMuted(!app.callRegistry.sessionState.value.isMuted))
                    true
                }
                3 -> {
                    val state = app.callRegistry.sessionState.value
                    val nextRoute = if (state.audioRoute == AudioRoute.SPEAKER) {
                        when {
                            AudioRoute.BLUETOOTH in state.availableAudioRoutes -> AudioRoute.BLUETOOTH
                            AudioRoute.HEADSET in state.availableAudioRoutes -> AudioRoute.HEADSET
                            else -> AudioRoute.EARPIECE
                        }
                    } else {
                        AudioRoute.SPEAKER
                    }
                    app.callActionDispatcher.dispatch(CallAction.SelectAudioRoute(nextRoute))
                    true
                }
                4 -> {
                    hiddenForCallId = currentCall.id
                    removeBubbleView()
                    stopGracefully()
                    true
                }
                5 -> {
                    app.callActionDispatcher.dispatch(CallAction.DisconnectCall(currentCall.id))
                    true
                }
                else -> false
            }
        }
        runCatching { popup.show() }.onFailure { openCallScreen() }
    }

    private fun openCallScreen() {
        val intent = Intent(this, CallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        runCatching { startActivity(intent) }
    }

    @SuppressLint("RtlHardcoded")
    private fun snapToEdge(dockLeft: Boolean) {
        val view = bubbleView ?: return
        val p = bubbleWindowParams ?: return
        dockedLeft = dockLeft
        p.gravity = Gravity.TOP or if (dockLeft) Gravity.LEFT else Gravity.RIGHT
        p.x = dp(12)
        p.y = p.y.coerceIn(0, (drawableAreaHeight() - p.height).coerceAtLeast(0))
        runCatching { windowManager?.updateViewLayout(view, p) }
    }

    private fun drawableAreaHeight(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager?.currentWindowMetrics ?: return resources.displayMetrics.heightPixels
            val bars = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            return metrics.bounds.height() - bars.top - bars.bottom
        }
        return resources.displayMetrics.heightPixels
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        bubbleView?.post {
            if (bubbleView?.isAttachedToWindow == true) {
                snapToEdge(dockedLeft)
            }
        }
    }

    private fun removeBubbleView() {
        bubbleView?.let { v ->
            runCatching { windowManager?.removeView(v) }
        }
        bubbleView = null
    }

    private fun stopGracefully() {
        isRunning = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        serviceScope.cancel()
        removeBubbleView()
        windowManager = null
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
