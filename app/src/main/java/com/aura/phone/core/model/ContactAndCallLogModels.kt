package com.aura.phone.core.model

import android.provider.CallLog

enum class CallDirection {
    INCOMING,
    OUTGOING,
    MISSED,
    REJECTED,
    BLOCKED;

    companion object {
        fun fromCallLogType(type: Int): CallDirection {
            return when (type) {
                CallLog.Calls.INCOMING_TYPE, CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> INCOMING
                CallLog.Calls.OUTGOING_TYPE -> OUTGOING
                CallLog.Calls.MISSED_TYPE -> MISSED
                CallLog.Calls.REJECTED_TYPE -> REJECTED
                CallLog.Calls.BLOCKED_TYPE -> BLOCKED
                else -> INCOMING
            }
        }
    }
}

enum class CallLogFilter {
    ALL,
    MISSED,
    INCOMING,
    OUTGOING
}

data class CallRecord(
    val id: Long,
    val number: String,
    val cachedName: String?,
    val timestampMillis: Long,
    val durationSeconds: Long,
    val direction: CallDirection,
    val simAccountId: String? = null,
    val geocodedLocation: String? = null
) {
    val displayName: String
        get() = cachedName?.takeIf { it.isNotBlank() } ?: number.ifBlank { "Unknown Caller" }

    val formattedDuration: String
        get() {
            if (durationSeconds <= 0L) return ""
            val hours = durationSeconds / 3600
            val mins = (durationSeconds % 3600) / 60
            val secs = durationSeconds % 60
            return when {
                hours > 0 -> "${hours}h ${mins}m ${secs}s"
                mins > 0 -> "${mins}m ${secs}s"
                else -> "${secs}s"
            }
        }
}

data class CallGroup(
    val primaryId: Long,
    val number: String,
    val displayName: String,
    val latestTimestampMillis: Long,
    val direction: CallDirection,
    val simAccountId: String? = null,
    val records: List<CallRecord> = emptyList(),
    val dateGroup: String = ""
) {
    val count: Int
        get() = records.size
}

data class ContactPhone(
    val number: String,
    val normalizedNumber: String,
    val label: String = "Mobile",
    val type: Int = 2
)

data class ContactItem(
    val id: Long,
    val lookupKey: String,
    val displayName: String,
    val photoUri: String? = null,
    val phones: List<ContactPhone> = emptyList(),
    val isStarred: Boolean = false,
    val lastContacted: Long = 0L
) {
    val primaryPhone: ContactPhone?
        get() = phones.firstOrNull()

    val initials: String
        get() {
            val parts = displayName.trim().split("\\s+".toRegex())
            return when {
                parts.size >= 2 -> "${parts[0].firstOrNull()?.uppercaseChar() ?: ""}${parts[1].firstOrNull()?.uppercaseChar() ?: ""}"
                parts.size == 1 && parts[0].isNotEmpty() -> "${parts[0].first().uppercaseChar()}"
                else -> "#"
            }
        }
}

data class T9MatchResult(
    val contact: ContactItem,
    val matchedPhone: ContactPhone,
    val matchType: T9MatchType,
    val highlightStart: Int = -1,
    val highlightLength: Int = 0
)

enum class T9MatchType {
    EXACT_NAME_PREFIX,
    T9_NAME_PREFIX,
    PHONE_NUMBER_MATCH,
    T9_NAME_SUBSTRING
}
