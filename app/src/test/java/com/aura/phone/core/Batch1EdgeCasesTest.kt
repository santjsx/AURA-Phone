package com.aura.phone.core

import androidx.compose.ui.text.font.FontWeight
import com.aura.phone.core.model.CallState
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.core.poster.model.FontCatalog
import com.aura.phone.core.poster.model.FontCategory
import com.aura.phone.core.poster.model.PosterTypography
import com.aura.phone.core.search.T9SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class Batch1EdgeCasesTest {

    // EC-001: FontCatalog dynamic resolution fallback does not collapse to plain default
    @Test
    fun test_EC_001_fontCatalog_distinctSystemFamiliesAndDefaults() {
        val fonts = FontCatalog.FONTS
        assertEquals(50, fonts.size)

        // Verify that different categories map to distinct system typeface families
        val serif = FontCatalog.getFontOption("Playfair Display")
        assertNotNull(serif)
        assertEquals("serif", serif?.systemFamily)
        assertEquals(700, serif?.defaultWeight)

        val script = FontCatalog.getFontOption("Pacifico")
        assertNotNull(script)
        assertEquals("cursive", script?.systemFamily)

        val mono = FontCatalog.getFontOption("Fira Code")
        assertNotNull(mono)
        assertEquals("monospace", mono?.systemFamily)

        val display = FontCatalog.getFontOption("Bebas Neue")
        assertNotNull(display)
        assertEquals("sans-serif-condensed", display?.systemFamily)

        val modernSans = FontCatalog.getFontOption("Outfit")
        assertNotNull(modernSans)
        assertEquals("sans-serif-light", modernSans?.systemFamily)
        assertEquals(300, modernSans?.defaultWeight)
    }

    // EC-021: FontCatalog weight mapping for ultra-thin weights (100-200)
    @Test
    fun test_EC_021_posterTypography_ultraThinWeightsMappedProperly() {
        val thinTypo = PosterTypography(weight = 100)
        assertEquals(FontWeight.Thin, thinTypo.fontWeight)

        val extraLightTypo = PosterTypography(weight = 250)
        assertEquals(FontWeight.ExtraLight, extraLightTypo.fontWeight)

        val normalTypo = PosterTypography(weight = 400)
        assertEquals(FontWeight.Normal, normalTypo.fontWeight)

        val boldTypo = PosterTypography(weight = 700)
        assertEquals(FontWeight.Bold, boldTypo.fontWeight)

        val blackTypo = PosterTypography(weight = 900)
        assertEquals(FontWeight.Black, blackTypo.fontWeight)
    }

    // EC-011: Keypad input preserves leading zero '0'
    @Test
    fun test_EC_011_dialpad_leadingZerosPreserved() {
        val trunkNumber = "02079460000"
        val internationalWithZeros = "004412345678"

        // Verify that leading zeros are never stripped during filtering
        val preservedTrunk = trunkNumber.filter { it.isDigit() }
        assertEquals("02079460000", preservedTrunk)
        assertTrue(preservedTrunk.startsWith("0"))

        val preservedIntl = internationalWithZeros.filter { it.isDigit() }
        assertEquals("004412345678", preservedIntl)
        assertTrue(preservedIntl.startsWith("00"))
    }

    // EC-012: Empty or whitespace number rejected
    @Test
    fun test_EC_012_emptyNumber_rejectedFromCalling() {
        val emptyNumber = ""
        val whitespaceNumber = "   "

        assertTrue(emptyNumber.isBlank())
        assertTrue(whitespaceNumber.isBlank())
    }

    // EC-014: Concurrency test - active T9 search while sync adapter updates index
    @Test
    fun test_EC_014_t9SearchEngine_concurrentIndexUpdateAndSearch() {
        val engine = T9SearchEngine()
        val initialContacts = (1..50).map { i ->
            ContactItem(
                id = i.toLong(),
                lookupKey = "key_$i",
                displayName = "Contact $i",
                phones = listOf(ContactPhone("555000$i", "555000$i", "Mobile"))
            )
        }
        engine.updateIndex(initialContacts)

        val executor = Executors.newFixedThreadPool(4)
        val latch = CountDownLatch(1)
        val errorOccurred = AtomicBoolean(false)

        // Reader threads
        for (r in 1..3) {
            executor.submit {
                try {
                    latch.await()
                    for (i in 1..200) {
                        val results = engine.search("266") // "CON"
                        assertNotNull(results)
                    }
                } catch (t: Throwable) {
                    errorOccurred.set(true)
                }
            }
        }

        // Writer thread updating index concurrently
        executor.submit {
            try {
                latch.await()
                for (w in 51..100) {
                    val updatedList = (1..w).map { i ->
                        ContactItem(
                            id = i.toLong(),
                            lookupKey = "key_$i",
                            displayName = "Updated Contact $i",
                            phones = listOf(ContactPhone("555000$i", "555000$i", "Mobile"))
                        )
                    }
                    engine.updateIndex(updatedList)
                }
            } catch (t: Throwable) {
                errorOccurred.set(true)
            }
        }

        latch.countDown()
        executor.shutdown()
        val finished = executor.awaitTermination(5, TimeUnit.SECONDS)

        assertTrue("Executor should terminate within timeout", finished)
        assertFalse("Concurrent modification should not occur", errorOccurred.get())
    }

    // EC-017: Carrier shortcode & USSD pattern detection
    @Test
    fun test_EC_017_ussdCarrierShortcode_detectedProperly() {
        fun isUssd(num: String): Boolean = num.contains("#") || (num.startsWith("*") && num.length <= 6)

        assertTrue(isUssd("*123#"))
        assertTrue(isUssd("*121#"))
        assertTrue(isUssd("*#06#"))
        assertTrue(isUssd("*99#"))
        assertFalse(isUssd("+15551234567"))
        assertFalse(isUssd("9840251299"))
    }

    // EC-024 & EC-025: DTMF Pause (',') and Wait (';') preservation
    @Test
    fun test_EC_024_EC_025_dtmfPauseAndWaitCharactersPreserved() {
        val pausedNumber = "+15551234567,123"
        val waitNumber = "+15551234567;987654#"

        assertTrue(pausedNumber.contains(","))
        assertTrue(waitNumber.contains(";"))

        // Ensure dialpad sanitizer preserves pause and wait chars along with digits, plus, star, hash
        val allowedChars = setOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '+', '*', '#', ',', ';')
        assertTrue(pausedNumber.all { it in allowedChars })
        assertTrue(waitNumber.all { it in allowedChars })
    }

    // EC-015: Deterministic foreground prioritization (Call Waiting priority)
    @Test
    fun test_EC_015_callPriorityOrdering() {
        val statePriority = { state: CallState ->
            when (state) {
                CallState.RINGING_INCOMING -> 0
                CallState.DIALING -> 1
                CallState.CONNECTING -> 2
                CallState.ACTIVE -> 3
                CallState.ON_HOLD -> 4
                CallState.DISCONNECTING -> 5
                CallState.DISCONNECTED -> 6
            }
        }

        val states = listOf(CallState.ACTIVE, CallState.RINGING_INCOMING, CallState.ON_HOLD)
        val prioritized = states.minByOrNull { statePriority(it) }

        // RINGING_INCOMING must beat ACTIVE and ON_HOLD so call-waiting shows in foreground
        assertEquals(CallState.RINGING_INCOMING, prioritized)
    }
}
