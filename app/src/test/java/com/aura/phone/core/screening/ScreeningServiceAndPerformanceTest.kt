package com.aura.phone.core.screening

import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.screening.model.ReputationConfidence
import com.aura.phone.core.screening.model.ReputationRecord
import com.aura.phone.core.screening.model.ReputationSource
import com.aura.phone.core.screening.model.ScreeningAction
import com.aura.phone.core.screening.model.ScreeningRequest
import com.aura.phone.core.screening.model.ScreeningSettings
import com.aura.phone.core.screening.model.SpamClassification
import com.aura.phone.core.screening.model.SpamProtectionLevel
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreeningServiceAndPerformanceTest {

    @Test
    fun `reputation lru cache evicts oldest entry beyond capacity and respects expiry`() {
        val cache = SpamReputationCache(maxEntries = 2, defaultTtlMillis = 10_000L)
        val r1 = ReputationRecord("+15550000001", SpamClassification.SUSPECTED_SPAM, ReputationConfidence.MEDIUM, ReputationSource.USER_SPAM_REPORT, "Local", verifiedAtMillis = 100L)
        val r2 = ReputationRecord("+15550000002", SpamClassification.SUSPECTED_SPAM, ReputationConfidence.MEDIUM, ReputationSource.USER_SPAM_REPORT, "Local", verifiedAtMillis = 100L)
        val r3 = ReputationRecord("+15550000003", SpamClassification.SUSPECTED_SPAM, ReputationConfidence.MEDIUM, ReputationSource.USER_SPAM_REPORT, "Local", verifiedAtMillis = 100L)

        cache.put("+15550000001", r1, nowMillis = 1_000L)
        cache.put("+15550000002", r2, nowMillis = 1_000L)
        assertNotNull(cache.get("+15550000001", nowMillis = 1_050L))
        cache.put("+15550000003", r3, nowMillis = 1_100L)

        assertEquals(2, cache.size())
        assertNull(cache.get("+15550000002", nowMillis = 1_200L))
        assertNotNull(cache.get("+15550000001", nowMillis = 1_200L))
        assertNull(cache.get("+15550000001", nowMillis = 20_000L))
    }

    @Test
    fun `dataset integrity verification rejects tampered payloads`() {
        val bytes = """{"version":"2026.11","records":[]}""".toByteArray()
        val digest = ReputationDatasetIntegrity.sha256Hex(bytes)

        assertTrue(ReputationDatasetIntegrity.verifyDatasetPayload(bytes, digest))
        assertFalse(ReputationDatasetIntegrity.verifyDatasetPayload("tampered".toByteArray(), digest))
        assertFalse(ReputationDatasetIntegrity.verifyDatasetPayload(ByteArray(0), null))
    }

    @Test
    fun `local screening engine completes warm and cold evaluations well under 100ms p95`() = runTest {
        val spamRepo = mockk<SpamShieldRepository>(relaxed = true)
        val contactsRepo = mockk<ContactsRepository>(relaxed = true)
        val diagnostics = ScreeningDiagnostics()

        coEvery { spamRepo.getSettings() } returns flowOf(
            ScreeningSettings(enabled = true, protectionLevel = SpamProtectionLevel.BALANCED)
        )
        coEvery { spamRepo.isNumberBlocked(any()) } returns false
        coEvery { spamRepo.isNumberTrusted(any()) } returns false
        coEvery { contactsRepo.isContact(any()) } returns false
        coEvery { spamRepo.lookupLocalReputation("+15558880000") } returns ReputationRecord(
            canonicalNumber = "+15558880000",
            classification = SpamClassification.HIGH_CONFIDENCE_SPAM,
            confidence = ReputationConfidence.HIGH,
            source = ReputationSource.USER_SPAM_REPORT,
            sourceLabel = "Local",
            verifiedAtMillis = 1000L,
            expiresAtMillis = Long.MAX_VALUE
        )

        val engine = CallScreeningEngine(
            spamShieldRepository = spamRepo,
            contactsRepository = contactsRepo,
            reputationProvider = LocalOnlyReputationProvider(),
            diagnostics = diagnostics
        )

        repeat(100) { idx ->
            val number = if (idx % 2 == 0) "+15558880000" else "+1555111${1000 + idx}"
            val decision = engine.evaluate(ScreeningRequest(rawNumber = number, timestampMillis = 5000L))
            if (idx % 2 == 0) assertEquals(ScreeningAction.REJECT, decision.action)
            else assertEquals(ScreeningAction.ALLOW, decision.action)
        }

        val p95 = diagnostics.p95LatencyMs()
        assertTrue("Expected p95 screening latency < 100ms, got ${p95}ms", p95 < 100L)
        assertEquals(0, diagnostics.getDeadlineViolationCount())
        diagnostics.getRecentSamples().forEach { sample ->
            assertFalse("Diagnostics must never store full raw numbers", sample.redactedNumber.contains("5558880000"))
        }
    }
}
