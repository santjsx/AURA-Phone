package com.aura.phone.core

import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallSessionState
import com.aura.phone.core.telecom.CallRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class Batch3EdgeCasesTest {

    // EC-051 to EC-065: Concurrent execution of updateAudioState and updateCallState
    @Test
    fun test_EC_051_to_EC_065_rapidConcurrentAudioAndCallStateMutations() {
        val registry = CallRegistry()
        val executor = Executors.newFixedThreadPool(8)
        val latch = CountDownLatch(1)
        val errorOccurred = AtomicBoolean(false)
        val iterations = 1000

        // Threads calling updateAudioState
        for (i in 1..4) {
            executor.submit {
                try {
                    latch.await()
                    for (step in 1..iterations) {
                        registry.updateAudioState(null)
                    }
                } catch (t: Throwable) {
                    errorOccurred.set(true)
                }
            }
        }

        // Threads calling updateCallState
        for (i in 1..4) {
            executor.submit {
                try {
                    latch.await()
                    for (step in 1..iterations) {
                        registry.updateCallState()
                    }
                } catch (t: Throwable) {
                    errorOccurred.set(true)
                }
            }
        }

        latch.countDown()
        executor.shutdown()
        val finished = executor.awaitTermination(5, TimeUnit.SECONDS)

        assertTrue("Execution should complete within timeout", finished)
        assertFalse("No concurrency errors should occur", errorOccurred.get())
        assertNotNull(registry.sessionState.value)
    }

    // EC-066 to EC-075: Session state atomicity under high-frequency clear and query
    @Test
    fun test_EC_066_to_EC_075_sessionStateAtomicityUnderConcurrentClear() {
        val registry = CallRegistry()
        val executor = Executors.newFixedThreadPool(6)
        val latch = CountDownLatch(1)
        val errorOccurred = AtomicBoolean(false)
        val iterations = 500

        // ClearAll threads
        for (i in 1..3) {
            executor.submit {
                try {
                    latch.await()
                    for (step in 1..iterations) {
                        registry.clearAll()
                    }
                } catch (t: Throwable) {
                    errorOccurred.set(true)
                }
            }
        }

        // State query threads
        for (i in 1..3) {
            executor.submit {
                try {
                    latch.await()
                    for (step in 1..iterations) {
                        val state: CallSessionState = registry.sessionState.value
                        assertNotNull(state)
                        assertNotNull(state.calls)
                    }
                } catch (t: Throwable) {
                    errorOccurred.set(true)
                }
            }
        }

        latch.countDown()
        executor.shutdown()
        val finished = executor.awaitTermination(5, TimeUnit.SECONDS)

        assertTrue("Execution should complete within timeout", finished)
        assertFalse("No errors should occur during concurrent clear and read", errorOccurred.get())
    }

    // Audio route isolation and mapping test
    @Test
    fun test_EC_070_audioRouteMappingIntegrity() {
        val earpiece = AudioRoute.fromTelecomRoute(1) // ROUTE_EARPIECE
        assertEquals(AudioRoute.EARPIECE, earpiece)

        val speaker = AudioRoute.fromTelecomRoute(8) // ROUTE_SPEAKER
        assertEquals(AudioRoute.SPEAKER, speaker)

        val bluetooth = AudioRoute.fromTelecomRoute(2) // ROUTE_BLUETOOTH
        assertEquals(AudioRoute.BLUETOOTH, bluetooth)

        val headset = AudioRoute.fromTelecomRoute(4) // ROUTE_WIRED_HEADSET
        assertEquals(AudioRoute.HEADSET, headset)

        val fallback = AudioRoute.fromTelecomRoute(999)
        assertEquals(AudioRoute.EARPIECE, fallback)
    }
}
