package com.aura.phone.core.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.aura.phone.R
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.telecom.PhoneNumberSanitizer
import com.aura.phone.ui.MainActivity
import com.aura.phone.ui.call.CallActivity

class CallNotificationManager(private val context: Context) {

    companion object {
        private const val TAG = "AuraCallNotif"
        const val CHANNEL_INCOMING_ID = "aura_channel_incoming_calls"
        const val CHANNEL_ACTIVE_ID = "aura_channel_active_calls"
        const val CHANNEL_MISSED_ID = "aura_channel_missed_calls"
        const val NOTIFICATION_ID_BASE = 4001
        const val NOTIFICATION_ID_MISSED_BASE = 5000

        const val ACTION_ANSWER = "com.aura.phone.ACTION_ANSWER_CALL"
        const val ACTION_REJECT = "com.aura.phone.ACTION_REJECT_CALL"
        const val ACTION_HANG_UP = "com.aura.phone.ACTION_HANG_UP_CALL"
        const val ACTION_TOGGLE_MUTE = "com.aura.phone.ACTION_TOGGLE_MUTE_CALL"
        const val ACTION_TOGGLE_SPEAKER = "com.aura.phone.ACTION_TOGGLE_SPEAKER"
        const val ACTION_SHOW_INCOMING_CALL = "com.aura.phone.ACTION_SHOW_INCOMING_CALL"
        const val EXTRA_CALL_ID = "extra_call_id"
    }

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val postedMissedNotificationIds = java.util.Collections.synchronizedSet(mutableSetOf<Int>())

    @Volatile
    private var lastIncomingAlertedCallId: String? = null

    @Volatile
    private var currentIncomingCallId: String? = null

    init {
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Incoming Call Channel: High Importance + sound/vibration
            val incomingChannel = NotificationChannel(
                CHANNEL_INCOMING_ID,
                context.getString(R.string.incoming_call_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.incoming_call_channel_desc)
                enableLights(true)
                lightColor = Color.CYAN
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            // Active Call Channel: Low/Default Importance (Ongoing, non-intrusive)
            val activeChannel = NotificationChannel(
                CHANNEL_ACTIVE_ID,
                context.getString(R.string.call_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.call_notification_channel_desc)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val missedChannel = NotificationChannel(
                CHANNEL_MISSED_ID,
                "Missed Calls",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications for missed incoming calls"
                enableLights(true)
                lightColor = Color.RED
                enableVibration(true)
                setShowBadge(true)
            }

            notificationManager.createNotificationChannel(incomingChannel)
            notificationManager.createNotificationChannel(activeChannel)
            notificationManager.createNotificationChannel(missedChannel)
        }
    }

    fun canShowIncomingCalls(): Boolean = notificationManager.areNotificationsEnabled() &&
        notificationManager.getNotificationChannel(CHANNEL_INCOMING_ID)?.importance != NotificationManager.IMPORTANCE_NONE

    fun showIncomingPopupNotification(
        call: CallSnapshot,
        generation: Long,
        useFullScreenIntent: Boolean = false
    ) {
        if (call.state != CallState.RINGING_INCOMING) {
            cancelIncomingCallNotification(call.id)
            return
        }
        notificationManager.cancel(NOTIFICATION_ID_BASE)
        currentIncomingCallId = call.id
        showIncomingCallNotification(
            call = call,
            generation = generation,
            useFullScreenIntent = useFullScreenIntent
        )
    }

    fun showCallNotification(
        call: CallSnapshot,
        isMuted: Boolean = false,
        useFullScreenIntent: Boolean = true,
        isSpeakerOn: Boolean = false
    ) {
        if (call.state.isTerminated) {
            cancelAllCallNotifications()
            return
        }

        if (call.state == CallState.RINGING_INCOMING) {
            notificationManager.cancel(NOTIFICATION_ID_BASE)
            currentIncomingCallId = call.id
            showIncomingCallNotification(call, generation = 0L, useFullScreenIntent = useFullScreenIntent)
        } else {
            cancelIncomingCallNotification(expectedCallId = call.id)
            safeNotify(
                NOTIFICATION_ID_BASE,
                ongoingNotification(
                    call = call,
                    isMuted = isMuted,
                    isSpeakerOn = isSpeakerOn,
                    useCallStyle = false
                )
            )
        }
    }

    private fun safeNotify(id: Int, notification: Notification) {
        try {
            notificationManager.notify(id, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission denied when posting notification $id", e)
        }
    }

    private fun resolveNotificationCallerTitle(call: CallSnapshot, fallback: String): String {
        val baseName = if (call.isSavedContact) {
            call.displayName.ifBlank { call.number.ifBlank { fallback } }
        } else {
            call.networkCallerId?.takeIf { it.isNotBlank() }
                ?: call.displayName.ifBlank { call.number.ifBlank { fallback } }
        }
        return baseName
    }

    private fun resolveNotificationSubtitle(call: CallSnapshot, baseText: String): String {
        return if (!call.isSavedContact && !call.networkCallerId.isNullOrBlank() && call.number.isNotBlank()) {
            "$baseText · Caller ID (${call.number})"
        } else {
            baseText
        }
    }

    internal data class IncomingActionRoute(
        val action: String,
        val receiverClassName: String,
        val callId: String,
        val requestCodeOffset: Int
    )

    internal fun incomingAnswerRoute(callId: String): IncomingActionRoute =
        IncomingActionRoute(
            action = ACTION_ANSWER,
            receiverClassName = CallNotificationReceiver::class.java.name,
            callId = callId,
            requestCodeOffset = 1
        )

    internal fun incomingDeclineRoute(callId: String): IncomingActionRoute =
        IncomingActionRoute(
            action = ACTION_REJECT,
            receiverClassName = CallNotificationReceiver::class.java.name,
            callId = callId,
            requestCodeOffset = 2
        )

    internal fun buildIncomingBroadcastPendingIntent(route: IncomingActionRoute): PendingIntent {
        val intent = Intent(context, CallNotificationReceiver::class.java).apply {
            action = route.action
            data = Uri.parse("aura://call-action/${route.action}/${route.callId}")
            putExtra(EXTRA_CALL_ID, route.callId)
        }
        return PendingIntent.getBroadcast(
            context,
            route.callId.hashCode() + route.requestCodeOffset,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun showIncomingCallNotification(
        call: CallSnapshot,
        generation: Long = 0L,
        useFullScreenIntent: Boolean = true
    ) {
        val fullScreenIntent = Intent(context, CallActivity::class.java).apply {
            action = ACTION_SHOW_INCOMING_CALL
            data = Uri.parse("aura://incoming/${call.id}")
            putExtra(CallActivity.EXTRA_CALL_ID, call.id)
            putExtra(CallActivity.EXTRA_GENERATION, generation)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            call.id.hashCode(),
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Route both Answer and Decline through CallNotificationReceiver so Telecom executes immediately
        // regardless of lock-screen keyguard or Android 12-16 background activity launch restrictions.
        val answerPendingIntent = buildIncomingBroadcastPendingIntent(incomingAnswerRoute(call.id))
        val declinePendingIntent = buildIncomingBroadcastPendingIntent(incomingDeclineRoute(call.id))

        val callerTitle = resolveNotificationCallerTitle(call, "Incoming Call")
        val person = Person.Builder()
            .setName(callerTitle)
            .setImportant(true)
            .build()

        val alreadyAlertedThisCall = lastIncomingAlertedCallId == call.id
        lastIncomingAlertedCallId = call.id

        val builder = NotificationCompat.Builder(context, CHANNEL_INCOMING_ID)
            .setSmallIcon(R.drawable.ic_notification_call)
            .setContentTitle(callerTitle)
            .setContentText(resolveNotificationSubtitle(call, context.getString(R.string.call_state_incoming)))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(fullScreenPendingIntent)
            .setOnlyAlertOnce(alreadyAlertedThisCall)
            .setAutoCancel(false)
            .setOngoing(true)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    person,
                    declinePendingIntent,
                    answerPendingIntent
                )
            )
            .setColor(0xFFC16AA9.toInt())

        // Only attach FullScreenIntent when phone state calls for full-screen wakeup fallback.
        // Unlocked incoming calls use the heads-up notification only so full-screen + popup never show together.
        if (useFullScreenIntent) {
            builder.setFullScreenIntent(fullScreenPendingIntent, true)
        }

        val notification = builder.build()
        safeNotify(NOTIFICATION_ID_BASE + 1, notification)
    }

    internal fun ongoingNotification(
        call: CallSnapshot,
        isMuted: Boolean = false,
        useCallStyle: Boolean = false,
        isSpeakerOn: Boolean = false
    ): Notification {
        val contentIntent = Intent(context, CallActivity::class.java).apply {
            data = Uri.parse("aura://ongoing/${call.id}")
            putExtra(CallActivity.EXTRA_CALL_ID, call.id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            call.id.hashCode(),
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hangUpIntent = Intent(context, CallNotificationReceiver::class.java).apply {
            action = ACTION_HANG_UP
            data = Uri.parse("aura://call-action/$ACTION_HANG_UP/${call.id}")
            putExtra(EXTRA_CALL_ID, call.id)
        }
        val hangUpPendingIntent = PendingIntent.getBroadcast(
            context,
            call.id.hashCode() + 3,
            hangUpIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val muteIntent = Intent(context, CallNotificationReceiver::class.java).apply {
            action = ACTION_TOGGLE_MUTE
            data = Uri.parse("aura://call-action/$ACTION_TOGGLE_MUTE/${call.id}")
            putExtra(EXTRA_CALL_ID, call.id)
        }
        val mutePendingIntent = PendingIntent.getBroadcast(
            context,
            call.id.hashCode() + 4,
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val speakerIntent = Intent(context, CallNotificationReceiver::class.java).apply {
            action = ACTION_TOGGLE_SPEAKER
            data = Uri.parse("aura://call-action/$ACTION_TOGGLE_SPEAKER/${call.id}")
            putExtra(EXTRA_CALL_ID, call.id)
        }
        val speakerPendingIntent = PendingIntent.getBroadcast(
            context,
            call.id.hashCode() + 5,
            speakerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusText = when {
            call.needsAccountSelection -> "Select SIM"
            call.state == CallState.DIALING -> context.getString(R.string.call_state_dialing)
            call.state == CallState.CONNECTING -> context.getString(R.string.call_state_connecting)
            call.state == CallState.ON_HOLD -> context.getString(R.string.call_state_on_hold)
            call.state == CallState.DISCONNECTING -> "Disconnecting…"
            else -> context.getString(R.string.call_state_active)
        }

        val callerTitle = resolveNotificationCallerTitle(call, "Active Call")
        val builder = NotificationCompat.Builder(context, CHANNEL_ACTIVE_ID)
            .setSmallIcon(R.drawable.ic_notification_call)
            .setContentTitle(callerTitle)
            .setContentText(resolveNotificationSubtitle(call, statusText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setColor(0xFFC16AA9.toInt())

        if (useCallStyle) {
            val person = Person.Builder()
                .setName(callerTitle)
                .setImportant(true)
                .build()
            builder.setStyle(
                NotificationCompat.CallStyle.forOngoingCall(person, hangUpPendingIntent)
            )
            builder.addAction(
                R.drawable.ic_notification_call,
                if (isMuted) "Unmute" else "Mute",
                mutePendingIntent
            )
            builder.addAction(
                R.drawable.ic_notification_call,
                if (isSpeakerOn) "Speaker Off" else "Speaker",
                speakerPendingIntent
            )
        } else {
            builder.addAction(
                R.drawable.ic_notification_call,
                context.getString(R.string.action_end_call),
                hangUpPendingIntent
            )
        }

        if (call.state == CallState.ACTIVE && call.connectTimeMillis > 0L) {
            builder.setUsesChronometer(true)
            builder.setWhen(call.connectTimeMillis)
        }

        return builder.build()
    }

    fun cancelIncomingCallNotification() {
        cancelIncomingCallNotification(expectedCallId = null)
    }

    fun cancelIncomingCallNotification(expectedCallId: String?): Boolean {
        val activeIncomingId = currentIncomingCallId
        if (expectedCallId != null && activeIncomingId != null && activeIncomingId != expectedCallId) {
            return false
        }
        lastIncomingAlertedCallId = null
        currentIncomingCallId = null
        notificationManager.cancel(NOTIFICATION_ID_BASE + 1)
        return true
    }

    fun cancelAllCallNotifications() {
        cancelIncomingCallNotification(expectedCallId = null)
        notificationManager.cancel(NOTIFICATION_ID_BASE)
    }

    fun showMissedCallNotification(number: String, displayName: String, count: Int = 1) {
        val trimmedNumber = number.trim()
        val notificationId = NOTIFICATION_ID_MISSED_BASE

        val mainIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            mainIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callerLabel = displayName.ifBlank { trimmedNumber.ifBlank { "Unknown Caller" } }
        val title = if (count > 1) {
            "$count missed calls"
        } else {
            "Missed Call: $callerLabel"
        }
        val bodyText = when {
            count > 1 && callerLabel != "Unknown Caller" -> "Latest: $callerLabel"
            trimmedNumber.isNotBlank() && displayName != trimmedNumber -> trimmedNumber
            else -> "Tap to view call history"
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_MISSED_ID)
            .setSmallIcon(R.drawable.ic_notification_call)
            .setContentTitle(title)
            .setContentText(bodyText)
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)

        if (isDialableMissedNumber(trimmedNumber)) {
            val callbackIntent = Intent(context, MissedCallReceiver::class.java).apply {
                action = MissedCallReceiver.ACTION_CALLBACK_MISSED
                putExtra(MissedCallReceiver.EXTRA_NUMBER, trimmedNumber)
                putExtra(MissedCallReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            val callbackPendingIntent = PendingIntent.getBroadcast(
                context,
                notificationId + 1,
                callbackIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val smsIntent = Intent(Intent.ACTION_VIEW, PhoneNumberSanitizer.buildSmsUri(trimmedNumber)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val smsPendingIntent = PendingIntent.getActivity(
                context,
                notificationId + 2,
                smsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            builder
                .addAction(android.R.drawable.ic_menu_call, "Call Back", callbackPendingIntent)
                .addAction(android.R.drawable.ic_dialog_email, "Message", smsPendingIntent)
        }

        postedMissedNotificationIds.add(notificationId)
        safeNotify(notificationId, builder.build())
    }

    fun cancelMissedCallNotification(number: String) {
        val notificationId = NOTIFICATION_ID_MISSED_BASE + (number.hashCode() and 0xFFFF)
        notificationManager.cancel(notificationId)
        notificationManager.cancel(NOTIFICATION_ID_MISSED_BASE)
        postedMissedNotificationIds.remove(notificationId)
        postedMissedNotificationIds.remove(NOTIFICATION_ID_MISSED_BASE)
    }

    fun cancelAllMissedCallNotifications() {
        notificationManager.cancel(NOTIFICATION_ID_MISSED_BASE)
        synchronized(postedMissedNotificationIds) {
            postedMissedNotificationIds.forEach { notificationManager.cancel(it) }
            postedMissedNotificationIds.clear()
        }
    }

    internal fun isDialableMissedNumber(number: String): Boolean {
        val trimmed = number.trim()
        if (trimmed.isEmpty() || !trimmed.any { it.isDigit() }) return false
        if (com.aura.phone.core.screening.PhoneNumberNormalizer.normalize(trimmed).isPrivateOrWithheld) return false
        return PhoneNumberSanitizer.sanitizePhoneNumber(trimmed).any { it.isDigit() }
    }
}
