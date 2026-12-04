package com.aura.phone.core.calllog

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import androidx.core.content.ContextCompat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class CallStatisticsPeriod(val label: String, val scopeDescription: String) {
    ALL_TIME("All time", "Full device call log"),
    THIRTY_DAYS("30 days", "Last 30 local calendar days"),
    SEVEN_DAYS("7 days", "Last 7 local calendar days")
}

data class RawCallStatRow(
    val type: Int,
    val timestampMillis: Long,
    val durationSeconds: Long
)

data class CallStatisticsSummary(
    val period: CallStatisticsPeriod,
    val totalCalls: Long,
    val outgoingCalls: Long,
    val incomingCalls: Long,
    val missedDeclinedCalls: Long,
    val blockedCalls: Long,
    val otherCalls: Long,
    val totalDurationSeconds: Long,
    val scopeDescription: String
)

sealed interface CallStatisticsLoadState {
    data object Loading : CallStatisticsLoadState
    data object PermissionDenied : CallStatisticsLoadState
    data object Error : CallStatisticsLoadState
    data class Loaded(val rows: List<RawCallStatRow>) : CallStatisticsLoadState
}

internal fun periodCutoffMillis(
    period: CallStatisticsPeriod,
    nowMillis: Long,
    timeZone: TimeZone = TimeZone.getDefault()
): Long {
    val daysBack = when (period) {
        CallStatisticsPeriod.ALL_TIME -> return Long.MIN_VALUE
        CallStatisticsPeriod.THIRTY_DAYS -> 29
        CallStatisticsPeriod.SEVEN_DAYS -> 6
    }
    return Calendar.getInstance(timeZone).apply {
        timeInMillis = nowMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, -daysBack)
    }.timeInMillis
}

internal fun computeCallStatistics(
    rows: List<RawCallStatRow>,
    period: CallStatisticsPeriod,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
): CallStatisticsSummary {
    val cutoff = periodCutoffMillis(period, nowMillis, timeZone)
    var total = 0L
    var outgoing = 0L
    var incoming = 0L
    var missedDeclined = 0L
    var blocked = 0L
    var other = 0L
    var durationTotal = 0L

    for (row in rows) {
        if (row.timestampMillis < cutoff) continue
        total++
        durationTotal += row.durationSeconds.coerceAtLeast(0L)
        when (row.type) {
            CallLog.Calls.OUTGOING_TYPE -> outgoing++
            CallLog.Calls.INCOMING_TYPE -> incoming++
            CallLog.Calls.MISSED_TYPE,
            CallLog.Calls.REJECTED_TYPE -> missedDeclined++
            CallLog.Calls.BLOCKED_TYPE -> blocked++
            else -> other++
        }
    }

    return CallStatisticsSummary(
        period = period,
        totalCalls = total,
        outgoingCalls = outgoing,
        incomingCalls = incoming,
        missedDeclinedCalls = missedDeclined,
        blockedCalls = blocked,
        otherCalls = other,
        totalDurationSeconds = durationTotal,
        scopeDescription = period.scopeDescription
    )
}

internal fun formatStatisticsDuration(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val hours = safe / 3600L
    val minutes = (safe % 3600L) / 60L
    val seconds = safe % 60L
    return when {
        hours > 0L -> "${hours}h ${minutes}m ${seconds}s"
        minutes > 0L -> "${minutes}m ${seconds}s"
        else -> "${seconds}s"
    }
}

internal fun queryRawCallStatistics(context: Context): CallStatisticsLoadState {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
        return CallStatisticsLoadState.PermissionDenied
    }
    return runCatching {
        val projection = arrayOf(
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION
        )
        val rows = ArrayList<RawCallStatRow>(256)
        val cursor = context.contentResolver?.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            null,
            null,
            "${CallLog.Calls.DATE} DESC"
        ) ?: return CallStatisticsLoadState.Error

        cursor.use { c ->
            val typeIdx = c.getColumnIndex(CallLog.Calls.TYPE)
            val dateIdx = c.getColumnIndex(CallLog.Calls.DATE)
            val durIdx = c.getColumnIndex(CallLog.Calls.DURATION)
            while (c.moveToNext()) {
                val type = if (typeIdx != -1) c.getInt(typeIdx) else CallLog.Calls.INCOMING_TYPE
                val date = if (dateIdx != -1) c.getLong(dateIdx) else 0L
                val dur = if (durIdx != -1) c.getLong(durIdx).coerceAtLeast(0L) else 0L
                rows.add(RawCallStatRow(type = type, timestampMillis = date, durationSeconds = dur))
            }
        }
        CallStatisticsLoadState.Loaded(rows)
    }.getOrElse {
        CallStatisticsLoadState.Error
    }
}
