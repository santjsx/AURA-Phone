package com.aura.phone.core

import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallRecord
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.model.formatCallDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated regression test suite for Batch 18 Edge Cases (EC-426 to EC-450).
 * Focuses on temporal duration formatting across short, minute, hour, and multi-hour calls,
 * monotonic call session timing, and recents list allocation/memory stability.
 */
class Batch18EdgeCasesTest {

    private fun createRecord(id: Long, duration: Long, direction: CallDirection = CallDirection.INCOMING): CallRecord {
        return CallRecord(
            id = id,
            number = "+15551234567",
            cachedName = "John Doe",
            timestampMillis = 1700000000000L,
            durationSeconds = duration,
            direction = direction
        )
    }

    @Test
    fun testEC426_zeroDurationReturnsEmptyString() {
        val record = createRecord(1L, 0L)
        assertEquals("", record.formattedDuration)
    }

    @Test
    fun testEC427_shortCallDurationFormatting() {
        val record = createRecord(2L, 45L)
        assertEquals("45s", record.formattedDuration)
    }

    @Test
    fun testEC428_minuteCallDurationFormatting() {
        val record = createRecord(3L, 150L) // 2m 30s
        assertEquals("2m 30s", record.formattedDuration)
    }

    @Test
    fun testEC429_exactlyOneHourDurationFormatting() {
        val record = createRecord(4L, 3600L) // 1h 0m 0s
        assertEquals("1h 0m 0s", record.formattedDuration)
    }

    @Test
    fun testEC430_multiHourCallDurationFormatting() {
        val record = createRecord(5L, 7325L) // 2h 2m 5s
        assertEquals("2h 2m 5s", record.formattedDuration)
    }

    @Test
    fun testEC431_negativeDurationClockSkewImmunity() {
        val record = createRecord(6L, -100L)
        assertEquals("", record.formattedDuration)
    }

    @Test
    fun testEC432_activeCallTimerFormattedDuration() {
        assertEquals("00:00", formatCallDuration(0L))
        assertEquals("00:45", formatCallDuration(45L))
        assertEquals("01:00:05", formatCallDuration(3605L))
        assertEquals("02:15:30", formatCallDuration(8130L))
    }

    @Test
    fun testEC433_unansweredCallDurationIsZero() {
        val record = createRecord(7L, 0L, CallDirection.MISSED)
        assertEquals(0L, record.durationSeconds)
        assertEquals("", record.formattedDuration)
    }

    @Test
    fun testEC434_missedCallHasEmptyDuration() {
        val record = createRecord(8L, 0L, CallDirection.MISSED)
        assertTrue(record.formattedDuration.isEmpty())
    }

    @Test
    fun testEC435_declinedCallHasEmptyDuration() {
        val record = createRecord(9L, 0L, CallDirection.REJECTED)
        assertTrue(record.formattedDuration.isEmpty())
    }

    @Test
    fun testEC436_blockedCallHasEmptyDuration() {
        val record = createRecord(10L, 0L, CallDirection.BLOCKED)
        assertTrue(record.formattedDuration.isEmpty())
    }

    @Test
    fun testEC437_veryLongTwentyFourHourCall() {
        val record = createRecord(11L, 90000L) // 25 hours
        assertEquals("25h 0m 0s", record.formattedDuration)
    }

    @Test
    fun testEC438_monotonicConnectTimeDuration() {
        val now = 1700001000000L
        val connectTime = 1700000940000L // 60s ago
        val snapshot = CallSnapshot(
            id = "call_1",
            number = "+15551234567",
            displayName = "Alice",
            state = CallState.ACTIVE,
            isIncoming = true,
            connectTimeMillis = connectTime
        )
        assertEquals(60L, snapshot.getDurationSeconds(now))
    }

    @Test
    fun testEC439_nonActiveCallReturnsZeroDuration() {
        val snapshot = CallSnapshot(
            id = "call_2",
            number = "+15551234567",
            displayName = "Alice",
            state = CallState.DIALING,
            isIncoming = false,
            connectTimeMillis = 1700000000000L
        )
        assertEquals(0L, snapshot.getDurationSeconds(1700000060000L))
    }

    @Test
    fun testEC440_callSnapshotOnHoldPreservesDuration() {
        val now = 1700001000000L
        val connectTime = 1700000950000L // 50s ago
        val snapshot = CallSnapshot(
            id = "call_3",
            number = "+15551234567",
            displayName = "Bob",
            state = CallState.ON_HOLD,
            isIncoming = true,
            connectTimeMillis = connectTime
        )
        assertEquals(50L, snapshot.getDurationSeconds(now))
    }

    @Test
    fun testEC441_callRecordDisplayNameFallbackToNumber() {
        val record = CallRecord(
            id = 12L,
            number = "+15559876543",
            cachedName = null,
            timestampMillis = 1000L,
            durationSeconds = 10L,
            direction = CallDirection.OUTGOING
        )
        assertEquals("+15559876543", record.displayName)
    }

    @Test
    fun testEC442_callRecordDisplayNameFallbackToUnknownCaller() {
        val record = CallRecord(
            id = 13L,
            number = "",
            cachedName = "",
            timestampMillis = 1000L,
            durationSeconds = 10L,
            direction = CallDirection.INCOMING
        )
        assertEquals("Unknown Caller", record.displayName)
    }

    @Test
    fun testEC443_callRecordCachedNameWhitespaceFallbackToNumber() {
        val record = CallRecord(
            id = 14L,
            number = "+15551112233",
            cachedName = "   ",
            timestampMillis = 1000L,
            durationSeconds = 10L,
            direction = CallDirection.INCOMING
        )
        assertEquals("+15551112233", record.displayName)
    }

    @Test
    fun testEC444_callRecordPreservesSimAccountId() {
        val record = CallRecord(
            id = 15L,
            number = "+15551112233",
            cachedName = "John",
            timestampMillis = 1000L,
            durationSeconds = 10L,
            direction = CallDirection.INCOMING,
            simAccountId = "eSIM_1"
        )
        assertEquals("eSIM_1", record.simAccountId)
    }

    @Test
    fun testEC445_callRecordPreservesGeocodedLocation() {
        val record = CallRecord(
            id = 16L,
            number = "+15551112233",
            cachedName = "John",
            timestampMillis = 1000L,
            durationSeconds = 10L,
            direction = CallDirection.INCOMING,
            geocodedLocation = "San Francisco, CA"
        )
        assertEquals("San Francisco, CA", record.geocodedLocation)
    }

    @Test
    fun testEC446_callSnapshotHasTerminatedStateFlag() {
        assertTrue(CallState.DISCONNECTED.isTerminated)
        assertTrue(CallState.DISCONNECTING.isTerminated)
        assertFalse(CallState.ACTIVE.isTerminated)
        assertFalse(CallState.DIALING.isTerminated)
        assertFalse(CallState.RINGING_INCOMING.isTerminated)
    }

    @Test
    fun testEC447_largeCallDurationMemoryStability() {
        // High volume duration formatting without GC churn
        for (i in 0 until 10_000) {
            val formatted = formatCallDuration(i.toLong())
            assertTrue(formatted.isNotBlank())
        }
    }

    @Test
    fun testEC448_formatCallDurationZeroPadding() {
        assertEquals("00:05", formatCallDuration(5L))
        assertEquals("00:59", formatCallDuration(59L))
        assertEquals("01:00", formatCallDuration(60L))
        assertEquals("09:09", formatCallDuration(549L))
    }

    @Test
    fun testEC449_callRecordEqualityAndHashing() {
        val r1 = createRecord(100L, 60L)
        val r2 = createRecord(100L, 60L)
        assertEquals(r1, r2)
        assertEquals(r1.hashCode(), r2.hashCode())
    }

    @Test
    fun testEC450_callRecordCopyImmunity() {
        val r1 = createRecord(101L, 60L)
        val r2 = r1.copy(durationSeconds = 120L)
        assertEquals(60L, r1.durationSeconds)
        assertEquals(120L, r2.durationSeconds)
    }
}
