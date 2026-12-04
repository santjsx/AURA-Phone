package com.aura.phone.core

import android.content.Context
import com.aura.phone.core.calllog.SystemCallLogRepository
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallRecord
import com.aura.phone.core.reminders.LocalReminderRepository
import com.aura.phone.core.search.T9SearchEngine
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Automated regression test suite for Batch 17 Edge Cases (EC-401 to EC-425).
 * Focuses on complex locale internationalization, temporal boundary conditions,
 * Daylight Saving Time transitions, calendar year boundaries, and call log grouping.
 */
class Batch17EdgeCasesTest {

    private val context = mockk<Context>(relaxed = true)
    private val repo = SystemCallLogRepository(context)

    @Test
    fun testEC401_EC411_complexLocaleLanguageStrings() {
        // EC-401: Vietnamese accents (Nguyễn) -> 648936
        val nguyen = T9SearchEngine.stringToT9("Nguyễn")
        assertEquals("648936", nguyen)

        // EC-402: Romanian comma-below (Ștefan) -> 783326
        val stefan = T9SearchEngine.stringToT9("Ștefan")
        assertTrue(stefan.startsWith("7833"))

        // EC-403: Dutch IJ ligature
        val ijs = T9SearchEngine.stringToT9("IJsbrand")
        assertTrue(ijs.startsWith("457"))

        // EC-404: Cyrillic Serbian (Ђорђе)
        val dordje = T9SearchEngine.stringToT9("Дорђе")
        assertTrue(dordje.isNotEmpty())

        // EC-405: Mixed Latin and Cyrillic script
        val mixed = T9SearchEngine.stringToT9("Max Иванов")
        assertTrue(mixed.contains("629"))

        // EC-406: Greek title (Κύριος)
        val kyrios = T9SearchEngine.stringToT9("Κύριος")
        assertTrue(kyrios.startsWith("58"))

        // EC-407: Hebrew with vowels / niqqud
        val shalom = T9SearchEngine.stringToT9("שָׁלוֹם")
        assertEquals("7435", shalom)

        // EC-408: Arabic with harakat diacritics
        val ali = T9SearchEngine.stringToT9("عَلِيّ")
        assertTrue(ali.isNotEmpty())

        // EC-409: Spanish inverted punctuation (¡Hola!)
        val hola = T9SearchEngine.stringToT9("¡Hola!")
        assertEquals("4652", hola)

        // EC-410: German double-s expansion across case variants
        assertEquals(T9SearchEngine.stringToT9("weiss"), T9SearchEngine.stringToT9("weiß"))

        // EC-411: Scandinavian Å/å vowel normalization
        assertEquals("278743", T9SearchEngine.stringToT9("Åstrid"))
    }

    @Test
    fun testEC412_recentsDateHeaderDuringDstFallBackTransition() {
        // DST Fall-Back: clocks fall back 1 hour from 2:00 AM to 1:00 AM in New York (EDT -> EST)
        val tz = TimeZone.getTimeZone("America/New_York")
        val cal = Calendar.getInstance(tz).apply {
            set(2025, Calendar.NOVEMBER, 2, 1, 30, 0) // Nov 2, 2025, 1:30 AM (before shift)
        }
        val t1 = cal.timeInMillis

        cal.apply {
            set(2025, Calendar.NOVEMBER, 2, 1, 45, 0) // Nov 2, 2025, 1:45 AM (after shift)
        }
        val t2 = cal.timeInMillis

        // Both calls must map to the same calendar day
        assertTrue(repo.isSameCalendarDay(t1, t2, tz))

        // Same day relative to 12:00 PM on that day must return "Today"
        val refNow = Calendar.getInstance(tz).apply {
            set(2025, Calendar.NOVEMBER, 2, 12, 0, 0)
        }.timeInMillis
        assertEquals("Today", repo.formatCallDateHeader(t1, refNow))
        assertEquals("Today", repo.formatCallDateHeader(t2, refNow))
    }

    @Test
    fun testEC413_reminderAcrossSpringForwardDstTransition() {
        // DST Spring-Forward: 2:00 AM jumps to 3:00 AM in New York (EST -> EDT)
        val tz = TimeZone.getTimeZone("America/New_York")
        val refTime = Calendar.getInstance(tz).apply {
            set(2025, Calendar.MARCH, 8, 14, 0, 0) // March 8, 2025 at 2:00 PM
        }.timeInMillis

        // Calculate next day 9:00 AM (March 9, 2025 at 9:00 AM EDT)
        val targetMillis = LocalReminderRepository.calculateNextDayTime(9, 0, refTime, tz)
        val targetCal = Calendar.getInstance(tz).apply { timeInMillis = targetMillis }

        assertEquals(2025, targetCal.get(Calendar.YEAR))
        assertEquals(Calendar.MARCH, targetCal.get(Calendar.MONTH))
        assertEquals(9, targetCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, targetCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, targetCal.get(Calendar.MINUTE))
    }

    @Test
    fun testEC414_crossYearNewYearsEveYesterdayBoundary() {
        val tz = TimeZone.getTimeZone("UTC")
        val newYearsEve = Calendar.getInstance(tz).apply {
            set(2025, Calendar.DECEMBER, 31, 23, 45, 0)
        }.timeInMillis

        val newYearsDay = Calendar.getInstance(tz).apply {
            set(2026, Calendar.JANUARY, 1, 8, 0, 0)
        }.timeInMillis

        // Call on Dec 31 viewed on Jan 1 must be labeled "Yesterday"
        val label = repo.formatCallDateHeader(newYearsEve, newYearsDay, timeZone = tz)
        assertEquals("Yesterday", label)
    }

    @Test
    fun testEC415_leapYearFebruary29Handling() {
        val tz = TimeZone.getTimeZone("UTC")
        val leapDay = Calendar.getInstance(tz).apply {
            set(2024, Calendar.FEBRUARY, 29, 14, 0, 0)
        }.timeInMillis

        val marchFirst = Calendar.getInstance(tz).apply {
            set(2024, Calendar.MARCH, 1, 10, 0, 0)
        }.timeInMillis

        // Feb 29 call viewed on March 1 must be "Yesterday"
        assertEquals("Yesterday", repo.formatCallDateHeader(leapDay, marchFirst, timeZone = tz))

        // Feb 29 call viewed on Feb 29 must be "Today"
        assertEquals("Today", repo.formatCallDateHeader(leapDay, leapDay, timeZone = tz))
    }

    @Test
    fun testEC416_relativeWeekdayForCallsWithinSixDays() {
        val tz = TimeZone.getTimeZone("UTC")
        val wednesday = Calendar.getInstance(tz).apply {
            set(2025, Calendar.OCTOBER, 15, 12, 0, 0) // Wednesday
        }.timeInMillis

        val friday = Calendar.getInstance(tz).apply {
            set(2025, Calendar.OCTOBER, 17, 12, 0, 0) // Friday (2 days later)
        }.timeInMillis

        val label = repo.formatCallDateHeader(wednesday, friday, Locale.US, tz)
        assertEquals("Wednesday", label)
    }

    @Test
    fun testEC417_futureClockSkewTreatedAsToday() {
        val now = System.currentTimeMillis()
        val futureSlight = now + 60_000L // 1 minute in future due to carrier clock drift
        assertEquals("Today", repo.formatCallDateHeader(futureSlight, now))
    }

    @Test
    fun testEC418_epochZeroOrNegativeHandledGracefully() {
        val labelZero = repo.formatCallDateHeader(0L)
        assertEquals("Today", labelZero)

        val labelNeg = repo.formatCallDateHeader(-1000L)
        assertEquals("Today", labelNeg)
    }

    @Test
    fun testEC419_callsOlderThanOneYearFormattedWithYear() {
        val tz = TimeZone.getTimeZone("UTC")
        val oldCall = Calendar.getInstance(tz).apply {
            set(2023, Calendar.MAY, 10, 10, 0, 0)
        }.timeInMillis

        val now = Calendar.getInstance(tz).apply {
            set(2025, Calendar.MAY, 10, 10, 0, 0)
        }.timeInMillis

        val label = repo.formatCallDateHeader(oldCall, now, Locale.US, tz)
        assertEquals("May 10, 2023", label)
    }

    @Test
    fun testEC420_consecutiveCallsSameDaySameNumberGrouped() {
        val now = System.currentTimeMillis()
        val r1 = CallRecord(1L, "+15551234567", "John", now, 45, CallDirection.INCOMING, null, null)
        val r2 = CallRecord(2L, "+15551234567", "John", now - 10000, 30, CallDirection.INCOMING, null, null)

        val groups = repo.groupCallRecords(listOf(r1, r2))
        assertEquals(1, groups.size)
        assertEquals(2, groups[0].records.size)
    }

    @Test
    fun testEC421_consecutiveCallsAcrossMidnightSplitIntoSeparateGroups() {
        val tz = TimeZone.getDefault()
        val tToday = Calendar.getInstance(tz).apply {
            set(2025, Calendar.JUNE, 10, 1, 0, 0)
        }.timeInMillis

        val tYesterday = Calendar.getInstance(tz).apply {
            set(2025, Calendar.JUNE, 9, 23, 0, 0)
        }.timeInMillis

        val rToday = CallRecord(1L, "+15551234567", "John", tToday, 45, CallDirection.INCOMING, null, null)
        val rYesterday = CallRecord(2L, "+15551234567", "John", tYesterday, 30, CallDirection.INCOMING, null, null)

        val groups = repo.groupCallRecords(listOf(rToday, rYesterday))
        assertEquals(2, groups.size)
    }

    @Test
    fun testEC422_equivalentNumbersDifferentFormattingGrouped() {
        assertTrue(repo.areNumbersEquivalent("+1-555-123-4567", "(555) 123-4567"))
        assertTrue(repo.areNumbersEquivalent("0800 123 456", "0800123456"))
        assertTrue(repo.areNumbersEquivalent("5551234", "555-1234"))
    }

    @Test
    fun testEC423_differentNumbersNeverGrouped() {
        assertFalse(repo.areNumbersEquivalent("+15551234567", "+15559876543"))
        assertFalse(repo.areNumbersEquivalent("", "+15551234567"))
        assertFalse(repo.areNumbersEquivalent("", ""))
    }

    @Test
    fun testEC424_sameYearOldCallsFormattedWithoutYear() {
        val tz = TimeZone.getTimeZone("UTC")
        val janCall = Calendar.getInstance(tz).apply {
            set(2025, Calendar.JANUARY, 15, 10, 0, 0)
        }.timeInMillis

        val novRef = Calendar.getInstance(tz).apply {
            set(2025, Calendar.NOVEMBER, 15, 10, 0, 0)
        }.timeInMillis

        val label = repo.formatCallDateHeader(janCall, novRef, Locale.US, tz)
        assertEquals("January 15", label)
    }

    @Test
    fun testEC425_dateHeaderLocaleFormattingGerman() {
        val tz = TimeZone.getTimeZone("UTC")
        val call = Calendar.getInstance(tz).apply {
            set(2023, Calendar.MARCH, 15, 10, 0, 0)
        }.timeInMillis

        val ref = Calendar.getInstance(tz).apply {
            set(2025, Calendar.MARCH, 15, 10, 0, 0)
        }.timeInMillis

        val labelDe = repo.formatCallDateHeader(call, ref, Locale.GERMANY, tz)
        assertEquals("März 15, 2023", labelDe)
    }
}
