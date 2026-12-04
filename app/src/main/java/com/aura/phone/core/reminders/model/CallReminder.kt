package com.aura.phone.core.reminders.model

data class CallReminder(
    val id: String,
    val number: String,
    val contactName: String?,
    val scheduledTimeMillis: Long,
    val note: String? = null,
    val isCompleted: Boolean = false,
    val createdTimestamp: Long = System.currentTimeMillis()
)
