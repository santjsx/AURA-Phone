package com.aura.phone.core.calllog

import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.CallLog
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallLogFilter
import com.aura.phone.core.model.CallRecord
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.Calendar
import kotlin.system.measureTimeMillis

class CallLogGroupingTest {

    private val context = mockk<Context>(relaxed = true)
    private val repository = SystemCallLogRepository(context)

    @Test
    fun groupCallRecords_consecutiveSameCallerSameDay_areGrouped() {
        val now = System.currentTimeMillis()
        val r1 = CallRecord(
            id = 101L,
            number = "+1234567890",
            cachedName = "Alice",
            timestampMillis = now,
            durationSeconds = 60L,
            direction = CallDirection.OUTGOING
        )
        val r2 = CallRecord(
            id = 102L,
            number = "+1234567890",
            cachedName = "Alice",
            timestampMillis = now - 5000L, // 5 seconds earlier
            durationSeconds = 0L,
            direction = CallDirection.MISSED
        )
        val r3 = CallRecord(
            id = 103L,
            number = "9876543210",
            cachedName = "Bob",
            timestampMillis = now - 10000L,
            durationSeconds = 120L,
            direction = CallDirection.INCOMING
        )

        val groups = repository.groupCallRecords(listOf(r1, r2, r3))

        assertEquals(2, groups.size)
        // Group 1: Alice (2 calls)
        assertEquals("Alice", groups[0].displayName)
        assertEquals(2, groups[0].count)
        assertEquals(101L, groups[0].primaryId)
        assertEquals(CallDirection.OUTGOING, groups[0].direction)

        // Group 2: Bob (1 call)
        assertEquals("Bob", groups[1].displayName)
        assertEquals(1, groups[1].count)
        assertEquals(103L, groups[1].primaryId)
    }

    @Test
    fun groupCallRecords_sameCallerDifferentDays_createsSeparateGroups() {
        val today = System.currentTimeMillis()
        val yesterday = Calendar.getInstance().apply {
            timeInMillis = today
            add(Calendar.DAY_OF_YEAR, -1)
        }.timeInMillis

        val rToday = CallRecord(
            id = 1L,
            number = "555",
            cachedName = "Charlie",
            timestampMillis = today,
            durationSeconds = 10L,
            direction = CallDirection.INCOMING
        )
        val rYesterday = CallRecord(
            id = 2L,
            number = "555",
            cachedName = "Charlie",
            timestampMillis = yesterday,
            durationSeconds = 15L,
            direction = CallDirection.OUTGOING
        )

        val groups = repository.groupCallRecords(listOf(rToday, rYesterday))
        assertEquals(2, groups.size)
        assertEquals("Today", groups[0].dateGroup)
        assertEquals("Yesterday", groups[1].dateGroup)
    }

    @Test
    fun formattedDuration_formatsCorrectly() {
        val record1 = CallRecord(1L, "1", "A", 0L, 0L, CallDirection.MISSED)
        assertEquals("", record1.formattedDuration)

        val record2 = CallRecord(2L, "1", "A", 0L, 45L, CallDirection.INCOMING)
        assertEquals("45s", record2.formattedDuration)

        val record3 = CallRecord(3L, "1", "A", 0L, 125L, CallDirection.OUTGOING)
        assertEquals("2m 5s", record3.formattedDuration)
    }

    @Test
    fun groupCallRecords_5000RecordsCompletesRapidlyWithoutPerRowCalendarOverhead() {
        val now = 1_733_160_000_000L
        val records = (0 until 5000).map { i ->
            CallRecord(
                id = (5000 - i).toLong(),
                number = "+1555000${(i / 3) % 40}",
                cachedName = "Contact ${(i / 3) % 40}",
                timestampMillis = now - (i * 120_000L),
                durationSeconds = (i % 90).toLong(),
                direction = CallDirection.entries[i % 4]
            )
        }
        val elapsedMs = measureTimeMillis {
            val grouped = repository.groupCallRecords(records, groupSubsequent = true)
            assertTrue(grouped.isNotEmpty())
        }
        println("BENCHMARK CallLog 5000 records groupCallRecords: ${elapsedMs}ms")
        assertTrue("Expected grouping 5000 records < 1000ms, took ${elapsedMs}ms", elapsedMs < 1000L)
    }

    @Test
    fun snapshotCachePersistsAndClearsImmediatelyOnPermissionRevocation() = runTest {
        val tempCache = Files.createTempDirectory("calllog_cache_test").toFile()
        var granted = true
        val ctx = mockk<Context>(relaxed = true)
        val resolver = mockk<ContentResolver>(relaxed = true)
        every { ctx.cacheDir } returns tempCache
        every { ctx.contentResolver } returns resolver
        every {
            ctx.checkPermission(android.Manifest.permission.READ_CALL_LOG, any(), any())
        } answers {
            if (granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
        }

        val now = 1_733_160_000_000L
        val cursor = buildSingleRowCallCursor(
            id = 42L,
            number = "+15559990001",
            name = "Cached Caller",
            date = now,
            duration = 33L,
            type = CallLog.Calls.INCOMING_TYPE
        )
        val mockUri = mockk<Uri>(relaxed = true)
        every { resolver.query(any(), any(), any(), any(), any()) } returns cursor

        val repo1 = SystemCallLogRepository(ctx, ioDispatcher = Dispatchers.Unconfined, timeProvider = { now }).apply {
            callLogContentUriProvider = { mockUri }
        }
        val firstGroups = withTimeout(2_000L) {
            repo1.getCallLogs(CallLogFilter.ALL, true).first { it.isNotEmpty() }
        }
        assertEquals(1, firstGroups.size)
        assertEquals("Cached Caller", firstGroups[0].displayName)
        assertEquals("Cached Caller", repo1.peekCallLogs(CallLogFilter.ALL, true).firstOrNull()?.displayName)

        // Second repository warms snapshot cleanly even before provider returns
        every { resolver.query(any(), any(), any(), any(), any()) } returns null
        val repo2 = SystemCallLogRepository(ctx, ioDispatcher = Dispatchers.Unconfined, timeProvider = { now }).apply {
            callLogContentUriProvider = { mockUri }
        }
        repo2.warmCache()
        val warmGroups = repo2.peekCallLogs(CallLogFilter.ALL, true)
        assertEquals(1, warmGroups.size)
        assertEquals("Cached Caller", warmGroups[0].displayName)

        // Revoking permission clears in-memory and disk snapshot immediately
        granted = false
        assertTrue(repo2.peekCallLogs(CallLogFilter.ALL, true).isEmpty())
        assertFalse(tempCache.listFiles().orEmpty().any { it.name.contains("calllog") })
    }

    private fun buildSingleRowCallCursor(
        id: Long,
        number: String,
        name: String,
        date: Long,
        duration: Long,
        type: Int
    ): Cursor {
        var pos = -1
        return mockk<Cursor>(relaxed = true).also { c ->
            val cols = mapOf(
                CallLog.Calls._ID to 0,
                CallLog.Calls.NUMBER to 1,
                CallLog.Calls.NUMBER_PRESENTATION to 2,
                CallLog.Calls.CACHED_NAME to 3,
                CallLog.Calls.DATE to 4,
                CallLog.Calls.DURATION to 5,
                CallLog.Calls.TYPE to 6,
                CallLog.Calls.PHONE_ACCOUNT_ID to 7,
                CallLog.Calls.GEOCODED_LOCATION to 8
            )
            every { c.getColumnIndex(any()) } answers { cols[firstArg()] ?: -1 }
            every { c.moveToNext() } answers {
                pos++
                pos == 0
            }
            every { c.getLong(0) } returns id
            every { c.getString(1) } returns number
            every { c.getInt(2) } returns CallLog.Calls.PRESENTATION_ALLOWED
            every { c.getString(3) } returns name
            every { c.getLong(4) } returns date
            every { c.getLong(5) } returns duration
            every { c.getInt(6) } returns type
            every { c.getString(7) } returns null
            every { c.getString(8) } returns null
        }
    }
}
