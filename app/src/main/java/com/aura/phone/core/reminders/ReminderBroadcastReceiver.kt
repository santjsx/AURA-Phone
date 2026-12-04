package com.aura.phone.core.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import com.aura.phone.AuraApplication
import com.aura.phone.R
import com.aura.phone.ui.MainActivity
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class ReminderBroadcastReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "AuraReminderReceiver"
        const val CHANNEL_REMINDERS_ID = "aura_channel_reminders"
        const val NOTIFICATION_ID_BASE = 6000

        const val ACTION_FIRE_REMINDER = "com.aura.phone.ACTION_FIRE_REMINDER"
        const val ACTION_COMPLETE_REMINDER = "com.aura.phone.ACTION_COMPLETE_REMINDER"
        const val ACTION_CALL_REMINDER = "com.aura.phone.ACTION_CALL_REMINDER"

        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_NUMBER = "extra_number"
        const val EXTRA_NAME = "extra_name"
        const val EXTRA_NOTE = "extra_note"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? AuraApplication ?: return
        val reminderId = intent.getStringExtra(EXTRA_REMINDER_ID) ?: return
        val number = intent.getStringExtra(EXTRA_NUMBER) ?: ""
        val name = intent.getStringExtra(EXTRA_NAME) ?: number
        val note = intent.getStringExtra(EXTRA_NOTE) ?: ""

        when (intent.action) {
            ACTION_FIRE_REMINDER -> {
                showReminderNotification(context, reminderId, number, name, note)
            }
            ACTION_COMPLETE_REMINDER -> {
                val pendingResult = goAsync()
                scope.launch {
                    try {
                        withTimeoutOrNull(8_000L) {
                            app.reminderRepository.markCompleted(reminderId)
                            cancelNotification(context, reminderId)
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            ACTION_CALL_REMINDER -> {
                val pendingResult = goAsync()
                scope.launch {
                    try {
                        withTimeoutOrNull(8_000L) {
                            app.reminderRepository.markCompleted(reminderId)
                            cancelNotification(context, reminderId)
                            if (number.isNotBlank()) {
                                val result = app.callActionDispatcher.dispatch(
                                    com.aura.phone.core.telecom.CallAction.PlaceCall(number = number)
                                )
                                if (result is com.aura.phone.core.telecom.CallActionResult.Rejected) {
                                    app.telecomController.openSystemDialer(number)
                                }
                            }
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    private fun showReminderNotification(
        context: Context,
        reminderId: String,
        number: String,
        name: String,
        note: String
    ) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createChannelIfNeeded(context, notificationManager)

        val notificationId = NOTIFICATION_ID_BASE + (reminderId.hashCode() and 0xFFFF)

        // Tap content -> Launch MainActivity
        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Action: Call Back
        val callIntent = Intent(context, ReminderBroadcastReceiver::class.java).apply {
            action = ACTION_CALL_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminderId)
            putExtra(EXTRA_NUMBER, number)
        }
        val callPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId + 1,
            callIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Action: Dismiss / Mark Completed
        val dismissIntent = Intent(context, ReminderBroadcastReceiver::class.java).apply {
            action = ACTION_COMPLETE_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        val dismissPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId + 2,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = if (note.isNotBlank()) "$number • $note" else "Callback requested: $number"

        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS_ID)
            .setSmallIcon(R.drawable.ic_notification_call)
            .setContentTitle("Callback: $name")
            .setContentText(contentText)
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .addAction(android.R.drawable.ic_menu_call, "Call Now", callPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", dismissPendingIntent)
            .build()

        try {
            notificationManager.notify(notificationId, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission denied when posting reminder notification", e)
        }
    }

    private fun cancelNotification(context: Context, reminderId: String) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notificationId = NOTIFICATION_ID_BASE + (reminderId.hashCode() and 0xFFFF)
        notificationManager.cancel(notificationId)
    }

    private fun createChannelIfNeeded(context: Context, manager: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_REMINDERS_ID,
                "Call Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications for scheduled call callbacks and follow-ups"
                enableLights(true)
                lightColor = Color.CYAN
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }
}
