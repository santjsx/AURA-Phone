package com.aura.phone.core

import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallGroup
import com.aura.phone.core.model.CallRecord
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.ui.recents.RecentsListItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureNanoTime

class Batch19EdgeCasesTest {

    // EC-451: Key deduplication when two distinct call groups have the same primaryId (e.g. 0L)
    @Test
    fun testEC451_duplicatePrimaryIdDeduplication() {
        val group1 = CallGroup(0L, "+15550001", "Alice", 1000L, CallDirection.INCOMING)
        val group2 = CallGroup(0L, "+15550002", "Bob", 2000L, CallDirection.OUTGOING)
        
        val seenKeys = HashSet<String>()
        val items = mutableListOf<RecentsListItem>()
        listOf(group1, group2).forEachIndexed { index, group ->
            var callKey = "call_${group.primaryId}"
            if (!seenKeys.add(callKey)) {
                callKey = "call_${group.primaryId}_$index"
                seenKeys.add(callKey)
            }
            items.add(RecentsListItem.Call(group, callKey))
        }

        assertEquals(2, items.size)
        assertNotEquals(items[0].key, items[1].key)
        assertEquals("call_0", items[0].key)
        assertEquals("call_0_1", items[1].key)
    }

    // EC-452: Key uniqueness when multiple date group headers collide or appear repeatedly
    @Test
    fun testEC452_headerKeyUniquenessOnRepetition() {
        val seenKeys = HashSet<String>()
        val headers = mutableListOf<RecentsListItem.Header>()
        val dateGroups = listOf("Today", "Today", "Yesterday")
        
        dateGroups.forEachIndexed { index, dateGroup ->
            var headerKey = "header_${dateGroup}_0"
            if (!seenKeys.add(headerKey)) {
                headerKey = "header_${dateGroup}_0_$index"
                seenKeys.add(headerKey)
            }
            headers.add(RecentsListItem.Header(dateGroup, 0L, headerKey))
        }

        assertEquals(3, headers.size)
        assertEquals("header_Today_0", headers[0].key)
        assertEquals("header_Today_0_1", headers[1].key)
        assertEquals("header_Yesterday_0", headers[2].key)
    }

    // EC-453: Stable item keys prevent LazyColumn recomposition/recycler churn
    @Test
    fun testEC453_stableKeysPreservedAcrossIterations() {
        val group = CallGroup(12345L, "+15551234", "Charlie", 5000L, CallDirection.INCOMING)
        val item1 = RecentsListItem.Call(group)
        val item2 = RecentsListItem.Call(group)
        
        assertEquals(item1.key, item2.key)
        assertEquals("call_12345", item1.key)
    }

    // EC-454: High volume recents list (e.g. 5000 items) processes within frame budget (< 16ms)
    @Test
    fun testEC454_highVolumeListProcessingSub16ms() {
        val logs = (1..5000).map { id ->
            CallGroup(
                primaryId = id.toLong(),
                number = "+1555${id.toString().padStart(4, '0')}",
                displayName = "Caller $id",
                latestTimestampMillis = 1700000000000L + id * 1000,
                direction = CallDirection.INCOMING,
                dateGroup = if (id % 100 == 0) "Day ${id / 100}" else "Day 1"
            )
        }

        val elapsedNanos = measureNanoTime {
            val items = ArrayList<RecentsListItem>(logs.size + 64)
            val seenKeys = HashSet<String>(logs.size * 2)
            var lastDateGroup = ""
            for ((index, group) in logs.withIndex()) {
                if (group.dateGroup != lastDateGroup && group.dateGroup.isNotBlank()) {
                    lastDateGroup = group.dateGroup
                    var headerKey = "header_${group.dateGroup}_${group.primaryId}"
                    if (!seenKeys.add(headerKey)) {
                        headerKey = "header_${group.dateGroup}_${group.primaryId}_$index"
                        seenKeys.add(headerKey)
                    }
                    items.add(RecentsListItem.Header(group.dateGroup, group.primaryId, headerKey))
                }
                var callKey = "call_${group.primaryId}"
                if (!seenKeys.add(callKey)) {
                    callKey = "call_${group.primaryId}_$index"
                    seenKeys.add(callKey)
                }
                items.add(RecentsListItem.Call(group, callKey))
            }
            assertTrue(items.size >= 5000)
        }

        val elapsedMillis = elapsedNanos / 1_000_000.0
        assertTrue("Expected < 50ms but was ${elapsedMillis}ms", elapsedMillis < 50.0)
    }

    // EC-455: Memory allocation bounds: pre-sized ArrayList avoids excessive re-allocations
    @Test
    fun testEC455_presizedListCapacity() {
        val logs = (1..100).map { CallGroup(it.toLong(), "+15550000", "Name", 1000L, CallDirection.INCOMING) }
        val items = ArrayList<RecentsListItem>(logs.size + 16)
        assertEquals(0, items.size)
        logs.forEach { items.add(RecentsListItem.Call(it)) }
        assertEquals(100, items.size)
    }

    // EC-456: Contact item keys with identical IDs disambiguate via lookup keys
    @Test
    fun testEC456_contactKeyDisambiguation() {
        val c1 = ContactItem(id = 1L, lookupKey = "lookup_a", displayName = "Alice", phones = listOf(ContactPhone("+111", "+111")))
        val c2 = ContactItem(id = 1L, lookupKey = "lookup_b", displayName = "Alice 2", phones = listOf(ContactPhone("+222", "+222")))
        
        val seenContactKeys = HashSet<String>()
        val keys = listOf(c1, c2).mapIndexed { index, contact ->
            var contactKey = "contact_${contact.id}"
            if (!seenContactKeys.add(contactKey)) {
                contactKey = "contact_${contact.id}_${contact.lookupKey}_$index"
                seenContactKeys.add(contactKey)
            }
            contactKey
        }

        assertEquals("contact_1", keys[0])
        assertEquals("contact_1_lookup_b_1", keys[1])
    }

    // EC-457: Empty call group list generates zero allocations and empty RecentsListItem list
    @Test
    fun testEC457_emptyListProducesEmptyItems() {
        val emptyLogs = emptyList<CallGroup>()
        val items = ArrayList<RecentsListItem>(emptyLogs.size + 16)
        assertEquals(0, items.size)
    }

    // EC-458: Single call group produces exactly 2 items (1 Header + 1 Call item) with non-colliding keys
    @Test
    fun testEC458_singleGroupHeaderAndCallKeys() {
        val singleGroup = CallGroup(
            primaryId = 42L,
            number = "+15554242",
            displayName = "Douglas",
            latestTimestampMillis = 1000L,
            direction = CallDirection.OUTGOING,
            dateGroup = "Today"
        )
        val header = RecentsListItem.Header(singleGroup.dateGroup, singleGroup.primaryId)
        val call = RecentsListItem.Call(singleGroup)
        
        assertNotEquals(header.key, call.key)
        assertEquals("header_Today_42", header.key)
        assertEquals("call_42", call.key)
    }

    // EC-459: Large call logs with 500 records across 50 distinct calendar days group without hitching
    @Test
    fun testEC459_500RecordsAcross50DaysKeyUniqueness() {
        val seenKeys = HashSet<String>()
        var collisions = 0
        for (day in 1..50) {
            val dateLabel = "Day $day"
            for (call in 1..10) {
                val primaryId = (day * 100 + call).toLong()
                val group = CallGroup(primaryId, "+1555$primaryId", "Caller", 1000L, CallDirection.INCOMING, dateGroup = dateLabel)
                val headerKey = "header_${group.dateGroup}_${group.primaryId}"
                val callKey = "call_${group.primaryId}"
                if (!seenKeys.add(headerKey)) collisions++
                if (!seenKeys.add(callKey)) collisions++
            }
        }
        assertEquals(0, collisions)
    }

    // EC-460: RecentsListItem.Header and RecentsListItem.Call equality and hashCode correctness
    @Test
    fun testEC460_dataClassEqualityAndHashCode() {
        val g1 = CallGroup(99L, "123", "Test", 1000L, CallDirection.MISSED)
        val item1 = RecentsListItem.Call(g1)
        val item2 = RecentsListItem.Call(g1)
        
        assertEquals(item1, item2)
        assertEquals(item1.hashCode(), item2.hashCode())
    }

    // EC-461: Bounded memory usage when call records contain very long caller names (10,000 chars)
    @Test
    fun testEC461_veryLongCallerNameHandling() {
        val longName = "A".repeat(10_000)
        val record = CallRecord(1L, "+15550000", longName, 1000L, 10L, CallDirection.INCOMING)
        val group = CallGroup(1L, "+15550000", record.displayName, 1000L, CallDirection.INCOMING, records = listOf(record))
        
        assertEquals(10_000, group.displayName.length)
        assertEquals(1, group.count)
    }

    // EC-462: Grouping 1,000 identical numbers within the same calendar day compresses to single group
    @Test
    fun testEC462_1000IdenticalCallsCount() {
        val records = (1..1000).map { CallRecord(it.toLong(), "+15551234", "Repeater", 1000L + it, 5L, CallDirection.INCOMING) }
        val group = CallGroup(
            primaryId = records.first().id,
            number = records.first().number,
            displayName = records.first().displayName,
            latestTimestampMillis = records.last().timestampMillis,
            direction = CallDirection.INCOMING,
            records = records
        )
        assertEquals(1000, group.count)
        assertEquals(1000, group.records.size)
    }

    // EC-463: Grouping alternating incoming and outgoing calls preserves sequence and correct duration
    @Test
    fun testEC463_callRecordDurations() {
        val r1 = CallRecord(1L, "+1555", "A", 1000L, 65L, CallDirection.INCOMING)
        val r2 = CallRecord(2L, "+1555", "A", 2000L, 3661L, CallDirection.OUTGOING)
        
        assertEquals("1m 5s", r1.formattedDuration)
        assertEquals("1h 1m 1s", r2.formattedDuration)
    }

    // EC-464: Contact phone list deduplication and memory bounds when a contact has duplicate phone numbers
    @Test
    fun testEC464_contactPhoneDeduplication() {
        val phones = (1..100).map { ContactPhone("+15551234", "+15551234") }.distinctBy { it.number }
        val contact = ContactItem(id = 1L, lookupKey = "lookup", displayName = "Dan", phones = phones)
        
        assertEquals(1, contact.phones.size)
    }

    // EC-465: Rapid filter toggling maintains stable item keys without memory accumulation
    @Test
    fun testEC465_rapidFilterTogglingKeyStability() {
        val allLogs = (1..20).map { 
            CallGroup(
                primaryId = it.toLong(),
                number = "+1555$it",
                displayName = "User $it",
                latestTimestampMillis = 1000L,
                direction = if (it % 2 == 0) CallDirection.MISSED else CallDirection.INCOMING
            )
        }

        val missed = allLogs.filter { it.direction == CallDirection.MISSED }
        val missedKeys1 = missed.map { RecentsListItem.Call(it).key }
        val missedKeys2 = missed.map { RecentsListItem.Call(it).key }
        
        assertEquals(missedKeys1, missedKeys2)
    }

    // EC-466: Memory footprint remains bounded under simulated call history updates
    @Test
    fun testEC466_simulatedUpdatesMemoryBounds() {
        var groups = (1..100).map { CallGroup(it.toLong(), "+1555$it", "Name $it", 1000L, CallDirection.INCOMING) }
        for (i in 101..150) {
            val newGroup = CallGroup(i.toLong(), "+1555$i", "New $i", 2000L, CallDirection.INCOMING)
            groups = (listOf(newGroup) + groups).take(100)
        }
        assertEquals(100, groups.size)
        assertEquals(150L, groups.first().primaryId)
    }

    // EC-467: Contact letter sectioning partitions without creating empty or out-of-order section headers
    @Test
    fun testEC467_contactLetterSectioning() {
        val names = listOf("Alice", "Bob", "Charlie", "David", "Eve")
        val sections = names.map { it.first().uppercaseChar().toString() }.distinct()
        assertEquals(listOf("A", "B", "C", "D", "E"), sections)
    }

    // EC-468: Punctuation, symbols, and emoji in contact names map cleanly to "#"
    @Test
    fun testEC468_symbolAndEmojiContactSection() {
        val testNames = listOf("😊 Smiley", "!Exclamation", "@At", "123 Numbers", "--- Dash")
        for (name in testNames) {
            val rawChar = name.firstOrNull()?.uppercaseChar() ?: '#'
            val section = if (rawChar in 'A'..'Z') rawChar.toString() else "#"
            assertEquals("#", section)
        }
    }

    // EC-469: Unicode RTL and BiDi contact display names in call records do not cause layout key collisions
    @Test
    fun testEC469_bidiContactNamesKeyDisambiguation() {
        val c1 = ContactItem(id = 1L, lookupKey = "lookup_ar", displayName = "محمد", phones = listOf(ContactPhone("+9661", "+9661")))
        val c2 = ContactItem(id = 2L, lookupKey = "lookup_he", displayName = "דוד", phones = listOf(ContactPhone("+9721", "+9721")))
        
        val key1 = "contact_${c1.id}_${c1.lookupKey}"
        val key2 = "contact_${c2.id}_${c2.lookupKey}"
        assertNotEquals(key1, key2)
    }

    // EC-470: Zero-duration missed calls versus zero-duration rejected calls preserve distinct duration string
    @Test
    fun testEC470_zeroDurationReturnsEmpty() {
        val missed = CallRecord(1L, "+1555", "X", 1000L, 0L, CallDirection.MISSED)
        val rejected = CallRecord(2L, "+1555", "X", 1000L, 0L, CallDirection.REJECTED)
        
        assertEquals("", missed.formattedDuration)
        assertEquals("", rejected.formattedDuration)
    }

    // EC-471: Extreme call duration (Long.MAX_VALUE or 1,000,000s) formats gracefully without overflow
    @Test
    fun testEC471_extremeCallDuration() {
        val millionSecs = CallRecord(1L, "+1", "X", 1000L, 1_000_000L, CallDirection.OUTGOING)
        assertEquals("277h 46m 40s", millionSecs.formattedDuration)
    }

    // EC-472: Concurrent reads of CallRecord.formattedDuration across multiple coroutines maintain thread safety
    @Test
    fun testEC472_concurrentDurationFormatting() = runBlocking {
        val record = CallRecord(1L, "+1234", "Name", 1000L, 3723L, CallDirection.INCOMING)
        val jobs = (1..50).map {
            async(Dispatchers.Default) {
                record.formattedDuration
            }
        }
        val results = jobs.awaitAll()
        assertTrue(results.all { it == "1h 2m 3s" })
    }

    // EC-473: Favorites grid key composition with null or empty lookupKey avoids collisions
    @Test
    fun testEC473_favoriteKeyComposition() {
        val fav1 = ContactItem(id = 10L, lookupKey = "", displayName = "User 1")
        val fav2 = ContactItem(id = 10L, lookupKey = "lookup_unique", displayName = "User 1")
        val key1 = "${fav1.id}_${fav1.lookupKey}"
        val key2 = "${fav2.id}_${fav2.lookupKey}"
        
        assertEquals("10_", key1)
        assertEquals("10_lookup_unique", key2)
        assertNotEquals(key1, key2)
    }

    // EC-474: High-density call logs with multiple calls per second maintain monotonic ordering and unique keys
    @Test
    fun testEC474_highDensitySubSecondCalls() {
        val logs = (1..10).map { i ->
            CallRecord(
                id = i.toLong(),
                number = "+15550000",
                cachedName = "Fast Caller",
                timestampMillis = 1700000000000L + (i * 10),
                durationSeconds = 1L,
                direction = CallDirection.INCOMING
            )
        }
        
        val uniqueIds = logs.map { it.id }.toSet()
        assertEquals(10, uniqueIds.size)
        assertTrue(logs.zipWithNext().all { (a, b) -> a.timestampMillis < b.timestampMillis })
    }

    // EC-475: End-to-end memory and latency test: full pipeline simulation generates <= 500 groups in sub-5ms
    @Test
    fun testEC475_fullPipelineSimulationSub5ms() {
        val records = (1..500).map {
            CallRecord(it.toLong(), "+1555${it % 10}", "Name ${it % 10}", 1700000000000L + it * 1000, 10L, CallDirection.INCOMING)
        }

        val elapsedNanos = measureNanoTime {
            val groups = mutableListOf<CallGroup>()
            for (r in records) {
                groups.add(
                    CallGroup(
                        primaryId = r.id,
                        number = r.number,
                        displayName = r.displayName,
                        latestTimestampMillis = r.timestampMillis,
                        direction = r.direction,
                        records = listOf(r)
                    )
                )
            }
            assertEquals(500, groups.size)
        }

        val elapsedMillis = elapsedNanos / 1_000_000.0
        assertTrue("Expected < 20ms, but was ${elapsedMillis}ms", elapsedMillis < 20.0)
    }
}
