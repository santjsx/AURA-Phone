package com.aura.phone.core.reminders

import android.app.AlarmManager
import android.content.Context
import android.content.SharedPreferences
import com.aura.phone.core.reminders.model.CallReminder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ReminderRepositoryTest {

    private val context: Context = mockk(relaxed = true)
    private val prefs: SharedPreferences = mockk(relaxed = true)
    private val editor: SharedPreferences.Editor = mockk(relaxed = true)
    private val alarmManager: AlarmManager = mockk(relaxed = true)
    private val memoryStorage = mutableMapOf<String, Any?>()

    private lateinit var repository: LocalReminderRepository

    @Before
    fun setUp() {
        memoryStorage.clear()

        every { context.getSystemService(Context.ALARM_SERVICE) } returns alarmManager
        every { prefs.edit() } returns editor

        every { editor.putString(any(), any()) } answers {
            val key = args[0] as String
            val value = args[1] as? String
            if (value != null) {
                memoryStorage[key] = value
            } else {
                memoryStorage.remove(key)
            }
            editor
        }
        every { editor.remove(any()) } answers {
            val key = args[0] as String
            memoryStorage.remove(key)
            editor
        }
        every { editor.apply() } returns Unit

        every { prefs.getString(any(), any()) } answers {
            val key = args[0] as String
            val defVal = args[1] as? String
            (memoryStorage[key] as? String) ?: defVal
        }

        repository = LocalReminderRepository(context, prefs)
    }

    @Test
    fun `scheduleReminder creates active reminder and calculates future trigger time`() = runTest {
        val before = System.currentTimeMillis()
        val reminder = repository.scheduleReminder(
            number = "+15551234567",
            contactName = "Sarah Connor",
            delayMinutes = 15,
            note = "Follow up on contract"
        )

        assertNotNull(reminder.id)
        assertEquals("+15551234567", reminder.number)
        assertEquals("Sarah Connor", reminder.contactName)
        assertEquals("Follow up on contract", reminder.note)
        assertFalse(reminder.isCompleted)
        assertTrue(reminder.scheduledTimeMillis >= before + (15 * 60 * 1000L))

        val activeList = repository.getActiveReminders().first()
        assertEquals(1, activeList.size)
        assertEquals(reminder.id, activeList[0].id)
    }

    @Test
    fun `markCompleted updates reminder state and removes from active list`() = runTest {
        val reminder = repository.scheduleReminder(
            number = "+15559876543",
            contactName = "John Doe",
            delayMinutes = 30
        )

        val completed = repository.markCompleted(reminder.id)
        assertTrue(completed)

        val activeList = repository.getActiveReminders().first()
        assertEquals(0, activeList.size)

        val allList = repository.getAllReminders().first()
        assertEquals(1, allList.size)
        assertTrue(allList[0].isCompleted)
    }

    @Test
    fun `cancelReminder deletes reminder completely`() = runTest {
        val reminder = repository.scheduleReminder(
            number = "+15550009999",
            contactName = null,
            delayMinutes = 60
        )

        val cancelled = repository.cancelReminder(reminder.id)
        assertTrue(cancelled)

        val activeList = repository.getActiveReminders().first()
        assertEquals(0, activeList.size)

        val allList = repository.getAllReminders().first()
        assertEquals(0, allList.size)
    }

    @Test
    fun `scheduleReminderAt with explicit epoch timestamp`() = runTest {
        val targetEpoch = System.currentTimeMillis() + 3600000L
        val reminder = repository.scheduleReminderAt(
            number = "18005550199",
            contactName = "Customer Support",
            triggerAtMillis = targetEpoch,
            note = "Urgent ticket update"
        )

        assertEquals(targetEpoch, reminder.scheduledTimeMillis)
        val active = repository.getActiveReminders().first()
        assertEquals(1, active.size)
        assertEquals("Urgent ticket update", active[0].note)
    }
}
