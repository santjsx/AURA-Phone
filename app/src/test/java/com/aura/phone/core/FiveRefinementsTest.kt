package com.aura.phone.core

import android.provider.CallLog
import com.aura.phone.core.calllog.CallStatisticsPeriod
import com.aura.phone.core.calllog.RawCallStatRow
import com.aura.phone.core.calllog.computeCallStatistics
import com.aura.phone.core.calllog.formatStatisticsDuration
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallGroup
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.ui.search.buildIdleRecentSearchEntries
import com.aura.phone.ui.search.findMatchingRecentCalls
import com.aura.phone.ui.search.resolveBestMatchedPhone
import com.aura.phone.ui.settings.formatAppLanguageSubtitle
import com.aura.phone.ui.settings.resolveCanonicalSupportedLocaleTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class FiveRefinementsTest {

    @Test
    fun `computeCallStatistics reconciles 1163 total against 404 outgoing 294 incoming 453 missed and 12 blocked`() {
        val now = 1_733_250_000_000L
        val rows = buildList {
            repeat(404) { add(RawCallStatRow(CallLog.Calls.OUTGOING_TYPE, now - 10_000L, 120L)) }
            repeat(294) { add(RawCallStatRow(CallLog.Calls.INCOMING_TYPE, now - 20_000L, 224L)) }
            repeat(400) { add(RawCallStatRow(CallLog.Calls.MISSED_TYPE, now - 30_000L, 0L)) }
            repeat(53) { add(RawCallStatRow(CallLog.Calls.REJECTED_TYPE, now - 40_000L, 0L)) }
            repeat(12) { add(RawCallStatRow(CallLog.Calls.BLOCKED_TYPE, now - 50_000L, 0L)) }
        }
        val summary = computeCallStatistics(rows, CallStatisticsPeriod.ALL_TIME, now)
        assertEquals(1163L, summary.totalCalls)
        assertEquals(404L, summary.outgoingCalls)
        assertEquals(294L, summary.incomingCalls)
        assertEquals(453L, summary.missedDeclinedCalls)
        assertEquals(12L, summary.blockedCalls)
        assertEquals(0L, summary.otherCalls)
        assertEquals(
            summary.totalCalls,
            summary.outgoingCalls + summary.incomingCalls + summary.missedDeclinedCalls + summary.blockedCalls + summary.otherCalls
        )
        // Verify formatting above 24 hours without wrapping
        assertEquals("31h 45m 59s", formatStatisticsDuration(31L * 3600L + 45L * 60L + 59L))
    }

    @Test
    fun `computeCallStatistics classifies unknown and voicemail types into Other and filters local calendar periods`() {
        val tz = TimeZone.getTimeZone("UTC")
        val nowCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 4, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = nowCal.timeInMillis
        val sixDaysAgo = now - 6L * 86_400_000L
        val eightDaysAgo = now - 8L * 86_400_000L
        val fortyDaysAgo = now - 40L * 86_400_000L

        val rows = listOf(
            RawCallStatRow(CallLog.Calls.OUTGOING_TYPE, now - 60_000L, 90L),
            RawCallStatRow(CallLog.Calls.VOICEMAIL_TYPE, sixDaysAgo, 35L),
            RawCallStatRow(999, eightDaysAgo, -50L),
            RawCallStatRow(CallLog.Calls.INCOMING_TYPE, fortyDaysAgo, 100L)
        )

        val all = computeCallStatistics(rows, CallStatisticsPeriod.ALL_TIME, now, tz)
        assertEquals(4L, all.totalCalls)
        assertEquals(2L, all.otherCalls)
        assertEquals(225L, all.totalDurationSeconds)

        val d30 = computeCallStatistics(rows, CallStatisticsPeriod.THIRTY_DAYS, now, tz)
        assertEquals(3L, d30.totalCalls)
        assertEquals(0L, d30.incomingCalls)

        val d7 = computeCallStatistics(rows, CallStatisticsPeriod.SEVEN_DAYS, now, tz)
        assertEquals(2L, d7.totalCalls)
        assertEquals(1L, d7.outgoingCalls)
        assertEquals(1L, d7.otherCalls)

        val empty = computeCallStatistics(emptyList(), CallStatisticsPeriod.SEVEN_DAYS, now, tz)
        assertEquals(0L, empty.totalCalls)
        assertEquals(0L, empty.totalDurationSeconds)
    }

    @Test
    fun `search idle recent and matching helpers exclude duplicates blocked callers and pick matching phone`() {
        val amma = ContactItem(
            id = 1L,
            lookupKey = "k1",
            displayName = "Amma",
            phones = listOf(
                ContactPhone("+91 98400 11111", "+919840011111", "Mobile"),
                ContactPhone("+91 44 2815 9999", "+914428159999", "Home")
            )
        )
        val recents = listOf(
            CallGroup(1L, "+919840011111", "Amma", 1000L, CallDirection.INCOMING),
            CallGroup(2L, "+919988776655", "Delivery Courier", 900L, CallDirection.MISSED),
            CallGroup(3L, "+919111222333", "Blocked Caller", 800L, CallDirection.BLOCKED),
            CallGroup(4L, "", "Private number", 700L, CallDirection.INCOMING)
        )

        val idleRecents = buildIdleRecentSearchEntries(
            recentCallGroups = recents,
            contacts = listOf(amma),
            excludedContacts = listOf(amma),
            limit = 4
        )
        assertEquals(listOf("+919988776655"), idleRecents.map { it.number })

        val typedMatches = findMatchingRecentCalls(
            query = "Delivery",
            recentCallGroups = recents,
            contacts = listOf(amma),
            excludedContacts = emptyList(),
            limit = 10
        )
        assertEquals(1, typedMatches.size)
        assertEquals("Delivery Courier", typedMatches[0].displayName)

        assertEquals("+91 44 2815 9999", resolveBestMatchedPhone(amma, "2815")?.number)
        assertEquals("+91 98400 11111", resolveBestMatchedPhone(amma, "Amma")?.number)
    }

    @Test
    fun `app language helpers canonicalize supported tags and format native subtitles`() {
        assertEquals("en", resolveCanonicalSupportedLocaleTag("en-US"))
        assertEquals("hi", resolveCanonicalSupportedLocaleTag("hi-IN"))
        assertEquals("te", resolveCanonicalSupportedLocaleTag("te_IN"))
        assertNull(resolveCanonicalSupportedLocaleTag("fr-FR"))
        assertNull(resolveCanonicalSupportedLocaleTag(null))

        assertTrue(formatAppLanguageSubtitle(null, "Choose display language").startsWith("System default"))
        assertEquals("हिन्दी (Hindi)", formatAppLanguageSubtitle("hi-IN", "Choose display language"))
        assertEquals("తెలుగు (Telugu)", formatAppLanguageSubtitle("te", "Choose display language"))
    }
}
