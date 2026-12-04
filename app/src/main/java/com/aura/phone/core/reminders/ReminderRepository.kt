package com.aura.phone.core.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import com.aura.phone.core.reminders.model.CallReminder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

interface ReminderRepository {
    fun getActiveReminders(): Flow<List<CallReminder>>
    fun getAllReminders(): Flow<List<CallReminder>>
    suspend fun scheduleReminder(number: String, contactName: String?, delayMinutes: Int, note: String? = null): CallReminder
    suspend fun scheduleReminderAt(number: String, contactName: String?, triggerAtMillis: Long, note: String? = null): CallReminder
    suspend fun cancelReminder(id: String): Boolean
    suspend fun markCompleted(id: String): Boolean
    suspend fun deleteReminder(id: String): Boolean
    fun rescheduleAllPending()
}

class LocalReminderRepository(
    private val context: Context,
    private val prefs: SharedPreferences = context.getSharedPreferences("aura_reminders_prefs", Context.MODE_PRIVATE)
) : ReminderRepository {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    private val _allReminders = MutableStateFlow(readReminders())
    private val _activeReminders = MutableStateFlow(_allReminders.value.filter { !it.isCompleted })

    companion object {
        private const val TAG = "ReminderRepo"
        private const val KEY_REMINDERS_JSON = "reminders_json"

        /**
         * Calculates wall-clock time for the next day (e.g. 9:00 AM) safely across
         * Daylight Saving Time (DST) spring-forward and fall-back boundaries (EC-413).
         */
        fun calculateNextDayTime(
            hour: Int,
            minute: Int,
            referenceTimeMillis: Long = System.currentTimeMillis(),
            timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
        ): Long {
            val cal = java.util.Calendar.getInstance(timeZone).apply {
                timeInMillis = referenceTimeMillis
                add(java.util.Calendar.DAY_OF_YEAR, 1)
                set(java.util.Calendar.HOUR_OF_DAY, hour)
                set(java.util.Calendar.MINUTE, minute)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis
        }
    }

    override fun getActiveReminders(): Flow<List<CallReminder>> = _activeReminders.asStateFlow()

    override fun getAllReminders(): Flow<List<CallReminder>> = _allReminders.asStateFlow()

    override suspend fun scheduleReminder(
        number: String,
        contactName: String?,
        delayMinutes: Int,
        note: String?
    ): CallReminder {
        val triggerTime = System.currentTimeMillis() + (delayMinutes.coerceAtLeast(1) * 60 * 1000L)
        return scheduleReminderAt(number, contactName, triggerTime, note)
    }

    override suspend fun scheduleReminderAt(
        number: String,
        contactName: String?,
        triggerAtMillis: Long,
        note: String?
    ): CallReminder {
        val reminder = CallReminder(
            id = UUID.randomUUID().toString(),
            number = number.trim(),
            contactName = contactName?.trim()?.ifBlank { null },
            scheduledTimeMillis = triggerAtMillis,
            note = note?.trim()?.ifBlank { null },
            isCompleted = false,
            createdTimestamp = System.currentTimeMillis()
        )

        val updated = _allReminders.value.toMutableList()
        updated.add(0, reminder)
        saveReminders(updated)
        updateStateFlows(updated)

        scheduleSystemAlarm(reminder)
        return reminder
    }

    override suspend fun cancelReminder(id: String): Boolean {
        cancelSystemAlarm(id)
        val updated = _allReminders.value.filter { it.id != id }
        saveReminders(updated)
        updateStateFlows(updated)
        return true
    }

    override suspend fun markCompleted(id: String): Boolean {
        cancelSystemAlarm(id)
        val updated = _allReminders.value.map {
            if (it.id == id) it.copy(isCompleted = true) else it
        }
        saveReminders(updated)
        updateStateFlows(updated)
        return true
    }

    override suspend fun deleteReminder(id: String): Boolean {
        return cancelReminder(id)
    }

    override fun rescheduleAllPending() {
        val now = System.currentTimeMillis()
        val pending = _allReminders.value.filter { !it.isCompleted && it.scheduledTimeMillis > now }
        for (reminder in pending) {
            scheduleSystemAlarm(reminder)
        }
    }

    private fun scheduleSystemAlarm(reminder: CallReminder) {
        if (alarmManager == null) return
        val pendingIntent = createAlarmPendingIntent(reminder) ?: return

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        reminder.scheduledTimeMillis,
                        pendingIntent
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        reminder.scheduledTimeMillis,
                        pendingIntent
                    )
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    reminder.scheduledTimeMillis,
                    pendingIntent
                )
            } else {
                alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    reminder.scheduledTimeMillis,
                    pendingIntent
                )
            }
            Log.i(TAG, "Scheduled reminder alarm for ${com.aura.phone.core.telecom.PhoneNumberSanitizer.redactForLog(reminder.number)} at ${reminder.scheduledTimeMillis}")
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm permission missing, falling back to inexact alarm", e)
            try {
                alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    reminder.scheduledTimeMillis,
                    pendingIntent
                )
            } catch (ex: Exception) {
                Log.e(TAG, "Failed to schedule reminder alarm fallback", ex)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error scheduling alarm", e)
        }
    }

    private fun cancelSystemAlarm(reminderId: String) {
        if (alarmManager == null) return
        val reminder = _allReminders.value.find { it.id == reminderId } ?: return
        val pendingIntent = createAlarmPendingIntent(reminder) ?: return
        try {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        } catch (e: Exception) {
            Log.w(TAG, "Error cancelling alarm", e)
        }
    }

    private fun createAlarmPendingIntent(reminder: CallReminder): PendingIntent? {
        val intent = Intent(context, ReminderBroadcastReceiver::class.java).apply {
            action = ReminderBroadcastReceiver.ACTION_FIRE_REMINDER
            putExtra(ReminderBroadcastReceiver.EXTRA_REMINDER_ID, reminder.id)
            putExtra(ReminderBroadcastReceiver.EXTRA_NUMBER, reminder.number)
            putExtra(ReminderBroadcastReceiver.EXTRA_NAME, reminder.contactName ?: reminder.number)
            putExtra(ReminderBroadcastReceiver.EXTRA_NOTE, reminder.note ?: "")
        }
        return try {
            PendingIntent.getBroadcast(
                context,
                reminder.id.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun updateStateFlows(list: List<CallReminder>) {
        _allReminders.value = list
        _activeReminders.value = list.filter { !it.isCompleted }
    }

    private fun readReminders(): List<CallReminder> {
        val jsonStr = prefs.getString(KEY_REMINDERS_JSON, null) ?: return emptyList()
        val list = mutableListOf<CallReminder>()
        try {
            val array = JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    CallReminder(
                        id = obj.getString("id"),
                        number = obj.getString("number"),
                        contactName = if (obj.has("name")) obj.getString("name") else null,
                        scheduledTimeMillis = obj.getLong("time"),
                        note = if (obj.has("note")) obj.getString("note") else null,
                        isCompleted = obj.optBoolean("completed", false),
                        createdTimestamp = obj.optLong("created", System.currentTimeMillis())
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error deserializing reminders", e)
        }
        return list
    }

    private fun saveReminders(list: List<CallReminder>) {
        val array = JSONArray()
        for (item in list) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("number", item.number)
                item.contactName?.let { put("name", it) }
                put("time", item.scheduledTimeMillis)
                item.note?.let { put("note", it) }
                put("completed", item.isCompleted)
                put("created", item.createdTimestamp)
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_REMINDERS_JSON, array.toString()).apply()
    }
}
