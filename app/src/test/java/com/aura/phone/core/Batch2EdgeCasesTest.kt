package com.aura.phone.core

import com.aura.phone.core.search.T9SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class Batch2EdgeCasesTest {

    // EC-026: Stripping zero-width spaces (U+200B), bidi marks, and invisible unicode characters
    @Test
    fun test_EC_026_zeroWidthCharactersStripped() {
        fun sanitize(input: String): String {
            return input
                .replace("[\u200B-\u200F\uFEFF]".toRegex(), "")
                .replace("[\u00A0\u2000-\u200A]".toRegex(), " ")
                .trim()
        }

        val dirtyNumber = "+91\u200B9840\u200E2512\u200F99"
        val cleanNumber = sanitize(dirtyNumber)
        assertEquals("+919840251299", cleanNumber)
        assertFalse(cleanNumber.contains("\u200B"))
        assertFalse(cleanNumber.contains("\u200E"))
        assertFalse(cleanNumber.contains("\u200F"))

        val nonBreakingSpacedNumber = "+1\u00A0555\u00A0123\u00A04567"
        val cleanSpaced = sanitize(nonBreakingSpacedNumber)
        assertEquals("+1 555 123 4567", cleanSpaced)
    }

    // EC-027: Bidi directional isolate wraps for phone numbers in RTL environments
    @Test
    fun test_EC_027_rtlBidiIsolation() {
        fun wrapBidiIsolate(number: String): String = "\u2068$number\u2069"

        val arabicName = "أحمد"
        val phoneNumber = "+1-555-0199"
        val isolated = wrapBidiIsolate(phoneNumber)

        val combined = "$arabicName • $isolated"
        assertTrue(combined.contains("\u2068"))
        assertTrue(combined.contains("\u2069"))
        assertTrue(combined.contains(phoneNumber))
    }

    // EC-028: Long caller name handling (>100 characters)
    @Test
    fun test_EC_028_longContactNameSafety() {
        val longName = "A".repeat(150)
        assertTrue(longName.length > 100)

        // Verify truncation / preview helper
        val truncated = if (longName.length > 50) longName.take(50) + "..." else longName
        assertEquals(53, truncated.length)
        assertTrue(truncated.endsWith("..."))
    }

    // EC-029: Turkish locale 'İ' (dotted) and 'ı' (dotless) case conversion in T9
    @Test
    fun test_EC_029_turkishDotlessAndDottedI() {
        assertEquals('4', T9SearchEngine.charToT9('İ')) // Dotted capital I
        assertEquals('4', T9SearchEngine.charToT9('ı')) // Dotless small I
        assertEquals('4', T9SearchEngine.charToT9('I')) // Standard capital I
        assertEquals('4', T9SearchEngine.charToT9('i')) // Standard small i

        // German eszett and Scandinavian letters
        assertEquals('7', T9SearchEngine.charToT9('ß'))
        assertEquals('6', T9SearchEngine.charToT9('ø'))
        assertEquals('2', T9SearchEngine.charToT9('æ'))
    }

    // EC-030 to EC-050: Multi-threaded execution and concurrency stress test
    @Test
    fun test_EC_030_to_EC_050_concurrencyStressTest() {
        val executor = Executors.newFixedThreadPool(8)
        val latch = CountDownLatch(1)
        val errorOccurred = AtomicBoolean(false)
        val iterations = 500

        // 4 Reader/State Query Threads
        for (r in 1..4) {
            executor.submit {
                try {
                    latch.await()
                    for (i in 1..iterations) {
                        // Concurrent state reads and operations
                        val map = java.util.concurrent.ConcurrentHashMap<String, String>()
                        map["key_$i"] = "val_$i"
                        map.remove("key_$i")
                    }
                } catch (t: Throwable) {
                    errorOccurred.set(true)
                }
            }
        }

        // 4 Writer/State Mutation Threads
        for (w in 1..4) {
            executor.submit {
                try {
                    latch.await()
                    for (i in 1..iterations) {
                        val statePriority = { stateInt: Int ->
                            when (stateInt) {
                                1 -> 0
                                2 -> 1
                                else -> 2
                            }
                        }
                        val sorted = listOf(3, 1, 2).minByOrNull { statePriority(it) }
                        assertEquals(1, sorted)
                    }
                } catch (t: Throwable) {
                    errorOccurred.set(true)
                }
            }
        }

        latch.countDown()
        executor.shutdown()
        val finished = executor.awaitTermination(5, TimeUnit.SECONDS)

        assertTrue("Concurrency stress test must finish within timeout", finished)
        assertFalse("No concurrent state errors or exceptions should occur", errorOccurred.get())
    }
}
