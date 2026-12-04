package com.aura.phone.core.search

import android.provider.CallLog
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SevenDialerBatch2SearchTest {

    @Test
    fun searchContacts_matchesDiacriticsAndLigaturesCaseInsensitively() {
        val engine = T9SearchEngine()
        val contacts = listOf(
            ContactItem(1L, "k1", "José García", phones = listOf(ContactPhone("+15550001", "15550001"))),
            ContactItem(2L, "k2", "Hélène Moreau", phones = listOf(ContactPhone("+15550002", "15550002"))),
            ContactItem(3L, "k3", "Søren Kierkegaard", phones = listOf(ContactPhone("+15550003", "15550003"))),
            ContactItem(4L, "k4", "Große Straße", phones = listOf(ContactPhone("+15550004", "15550004")))
        )

        assertEquals(listOf(1L), engine.searchContacts("jose", contacts).map { it.id })
        assertEquals(listOf(1L), engine.searchContacts("garc", contacts).map { it.id })
        assertEquals(listOf(2L), engine.searchContacts("helene", contacts).map { it.id })
        assertEquals(listOf(3L), engine.searchContacts("soren", contacts).map { it.id })
        assertEquals(listOf(4L), engine.searchContacts("strasse", contacts).map { it.id })
    }

    @Test
    fun findHighlightRanges_highlightsDiacriticsAndFormattedPhoneDigits() {
        val nameRanges = T9SearchEngine.findHighlightRanges("José García", "jose")
        assertEquals(listOf(0..3), nameRanges)

        val secondWordRanges = T9SearchEngine.findHighlightRanges("Hélène Moreau", "moreau")
        assertEquals(listOf(7..12), secondWordRanges)

        // "+1 (800) 555-0199" -> indices 9..11 ("555") and 13..14 ("01")
        val phone = "+1 (800) 555-0199"
        val digitRanges = T9SearchEngine.findHighlightRanges(phone, "55501")
        assertEquals(listOf(9..11, 13..14), digitRanges)
        assertEquals("555", phone.substring(digitRanges[0]))
        assertEquals("01", phone.substring(digitRanges[1]))
    }

    @Test
    fun callDirection_mapsAnsweredExternallyConsistentWithCallLogRepository() {
        assertEquals(CallDirection.INCOMING, CallDirection.fromCallLogType(CallLog.Calls.ANSWERED_EXTERNALLY_TYPE))
    }

    @Test
    fun searchLatency_2000ContactsStaysWellUnder50msBudget() {
        val contacts = (1..2000).map { idx ->
            ContactItem(
                id = idx.toLong(),
                lookupKey = "k$idx",
                displayName = if (idx == 1500) "José María Alvarez" else "Contact User $idx",
                isStarred = idx % 20 == 0,
                phones = listOf(ContactPhone("+1555%07d".format(idx), "1555%07d".format(idx)))
            )
        }
        val engine = T9SearchEngine()
        engine.updateIndex(contacts)

        // Warm JIT before timing
        repeat(5) {
            engine.search("5673")
            engine.searchContacts("jose", contacts)
        }

        val t9TimingsMs = DoubleArray(25)
        val textTimingsMs = DoubleArray(25)
        for (i in 0 until 25) {
            val t0 = System.nanoTime()
            val t9Res = engine.search("5673")
            val t1 = System.nanoTime()
            assertTrue(t9Res.isNotEmpty())
            t9TimingsMs[i] = (t1 - t0) / 1_000_000.0

            val t2 = System.nanoTime()
            val txtRes = engine.searchContacts("jose", contacts)
            val t3 = System.nanoTime()
            assertEquals(1, txtRes.size)
            textTimingsMs[i] = (t3 - t2) / 1_000_000.0
        }

        t9TimingsMs.sort()
        textTimingsMs.sort()
        val t9P95 = t9TimingsMs[(25 * 0.95).toInt().coerceAtMost(24)]
        val textP95 = textTimingsMs[(25 * 0.95).toInt().coerceAtMost(24)]
        println("BENCHMARK T9_2000 p50=${"%.2f".format(t9TimingsMs[12])}ms p95=${"%.2f".format(t9P95)}ms")
        println("BENCHMARK Text_2000 p50=${"%.2f".format(textTimingsMs[12])}ms p95=${"%.2f".format(textP95)}ms")
        assertTrue("Expected T9 p95 < 50ms, was $t9P95", t9P95 < 50.0)
        assertTrue("Expected Text search p95 < 50ms, was $textP95", textP95 < 50.0)
    }
}
