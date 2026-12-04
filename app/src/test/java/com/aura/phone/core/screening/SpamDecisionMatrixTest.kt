package com.aura.phone.core.screening

import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.screening.model.CallerVerificationStatus
import com.aura.phone.core.screening.model.ReputationConfidence
import com.aura.phone.core.screening.model.ReputationRecord
import com.aura.phone.core.screening.model.ReputationSource
import com.aura.phone.core.screening.model.ScreeningAction
import com.aura.phone.core.screening.model.ScreeningOutcome
import com.aura.phone.core.screening.model.ScreeningReason
import com.aura.phone.core.screening.model.ScreeningRequest
import com.aura.phone.core.screening.model.ScreeningSettings
import com.aura.phone.core.screening.model.SpamClassification
import com.aura.phone.core.screening.model.SpamProtectionLevel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SpamDecisionMatrixTest {

    private val spamShieldRepository: SpamShieldRepository = mockk(relaxed = true)
    private val contactsRepository: ContactsRepository = mockk(relaxed = true)
    private val remoteProvider: NumberReputationProvider = mockk(relaxed = true)

    private fun engineWithRemote(configured: Boolean = false): CallScreeningEngine {
        coEvery { remoteProvider.isConfigured } returns configured
        coEvery { remoteProvider.providerName } returns "MockProvider"
        return CallScreeningEngine(
            spamShieldRepository = spamShieldRepository,
            contactsRepository = contactsRepository,
            reputationProvider = remoteProvider
        )
    }

    @Before
    fun setUp() {
        coEvery { spamShieldRepository.isNumberBlocked(any()) } returns false
        coEvery { spamShieldRepository.isNumberTrusted(any()) } returns false
        coEvery { spamShieldRepository.lookupLocalReputation(any()) } returns null
        coEvery { contactsRepository.isContact(any()) } returns false
    }

    @Test
    fun `outgoing call direction never blocks or silences even if number is manually blocked`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(ScreeningSettings(enabled = true, protectionLevel = SpamProtectionLevel.STRICT))
        coEvery { spamShieldRepository.isNumberBlocked("+15551112222") } returns true
        val engine = engineWithRemote()

        val decision = engine.evaluate(ScreeningRequest(rawNumber = "+15551112222", isOutgoing = true))

        assertEquals(ScreeningAction.ALLOW, decision.action)
        assertEquals(ScreeningReason.OUTGOING_CALL, decision.reason)
    }

    @Test
    fun `outgoing call surfaces non-blocking warning when local reputation indicates spam`() = runTest {
        val record = ReputationRecord(
            canonicalNumber = "+15557778888",
            classification = SpamClassification.SUSPECTED_SCAM,
            confidence = ReputationConfidence.HIGH,
            source = ReputationSource.USER_SPAM_REPORT,
            sourceLabel = "Reported on device",
            category = "Impersonation scam",
            verifiedAtMillis = 1000L
        )
        coEvery { spamShieldRepository.lookupLocalReputation("+15557778888") } returns record
        val engine = engineWithRemote()

        val decision = engine.evaluate(ScreeningRequest(rawNumber = "+15557778888", isOutgoing = true))

        assertEquals(ScreeningAction.ALLOW, decision.action)
        assertEquals(ScreeningOutcome.ALLOW_WITH_WARNING, decision.outcome)
        assertTrue(decision.showWarning)
    }

    @Test
    fun `manual blocklist rejects even under OFF protection and overrides saved contact`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(enabled = true, protectionLevel = SpamProtectionLevel.OFF)
        )
        coEvery { spamShieldRepository.isNumberBlocked("+15550009999") } returns true
        coEvery { contactsRepository.isContact("+15550009999") } returns true

        val decision = engineWithRemote().evaluate(ScreeningRequest(rawNumber = "+15550009999"))

        assertEquals(ScreeningAction.REJECT, decision.action)
        assertEquals(ScreeningOutcome.BLOCK, decision.outcome)
        assertEquals(ScreeningReason.LOCAL_BLOCKLIST, decision.reason)
    }

    @Test
    fun `trusted allowlist overrides high-confidence spam reputation`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(enabled = true, protectionLevel = SpamProtectionLevel.STRICT)
        )
        coEvery { spamShieldRepository.isNumberTrusted("+18005551234") } returns true
        coEvery { spamShieldRepository.lookupLocalReputation("+18005551234") } returns ReputationRecord(
            canonicalNumber = "+18005551234",
            classification = SpamClassification.HIGH_CONFIDENCE_SPAM,
            confidence = ReputationConfidence.HIGH,
            source = ReputationSource.AUTHORIZED_PROVIDER,
            sourceLabel = "Dataset",
            verifiedAtMillis = 1000L
        )

        val decision = engineWithRemote().evaluate(ScreeningRequest(rawNumber = "+18005551234"))

        assertEquals(ScreeningAction.ALLOW, decision.action)
        assertEquals(ScreeningReason.TRUSTED_ALLOWLIST, decision.reason)
        assertEquals(SpamClassification.TRUSTED, decision.classification)
    }

    @Test
    fun `saved contacts bypass reputation spam reports and prefix rules`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(
                enabled = true,
                protectionLevel = SpamProtectionLevel.STRICT,
                blockedPrefixes = listOf("+1800"),
                blockUnknownNumbers = true
            )
        )
        coEvery { contactsRepository.isContact("+18005550101") } returns true
        coEvery { spamShieldRepository.lookupLocalReputation("+18005550101") } returns ReputationRecord(
            canonicalNumber = "+18005550101",
            classification = SpamClassification.HIGH_CONFIDENCE_SPAM,
            confidence = ReputationConfidence.HIGH,
            source = ReputationSource.AUTHORIZED_PROVIDER,
            sourceLabel = "Dataset",
            verifiedAtMillis = 1000L
        )

        val decision = engineWithRemote().evaluate(ScreeningRequest(rawNumber = "+18005550101"))

        assertEquals(ScreeningAction.ALLOW, decision.action)
        assertEquals(ScreeningReason.CONTACT_ALLOWLIST, decision.reason)
    }

    @Test
    fun `protection level BASIC warns without blocking even on high-confidence spam`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(enabled = true, protectionLevel = SpamProtectionLevel.BASIC)
        )
        coEvery { spamShieldRepository.lookupLocalReputation("+15553334444") } returns ReputationRecord(
            canonicalNumber = "+15553334444",
            classification = SpamClassification.HIGH_CONFIDENCE_SPAM,
            confidence = ReputationConfidence.HIGH,
            source = ReputationSource.USER_SPAM_REPORT,
            sourceLabel = "Local report",
            category = "Telemarketing",
            verifiedAtMillis = 1000L
        )

        val decision = engineWithRemote().evaluate(ScreeningRequest(rawNumber = "+15553334444"))

        assertEquals(ScreeningAction.ALLOW, decision.action)
        assertEquals(ScreeningOutcome.ALLOW_WITH_WARNING, decision.outcome)
        assertTrue(decision.showWarning)
    }

    @Test
    fun `protection level BALANCED blocks high-confidence spam and warns on suspected spam`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(enabled = true, protectionLevel = SpamProtectionLevel.BALANCED)
        )
        coEvery { spamShieldRepository.lookupLocalReputation("+15554440001") } returns ReputationRecord(
            canonicalNumber = "+15554440001",
            classification = SpamClassification.HIGH_CONFIDENCE_SPAM,
            confidence = ReputationConfidence.HIGH,
            source = ReputationSource.USER_SPAM_REPORT,
            sourceLabel = "Local",
            verifiedAtMillis = 1000L
        )
        coEvery { spamShieldRepository.lookupLocalReputation("+15554440002") } returns ReputationRecord(
            canonicalNumber = "+15554440002",
            classification = SpamClassification.SUSPECTED_SPAM,
            confidence = ReputationConfidence.MEDIUM,
            source = ReputationSource.AUTHORIZED_PROVIDER,
            sourceLabel = "Feed",
            verifiedAtMillis = 1000L
        )

        val high = engineWithRemote().evaluate(ScreeningRequest(rawNumber = "+15554440001"))
        val suspected = engineWithRemote().evaluate(ScreeningRequest(rawNumber = "+15554440002"))

        assertEquals(ScreeningAction.REJECT, high.action)
        assertEquals(ScreeningOutcome.BLOCK, high.outcome)
        assertEquals(ScreeningAction.ALLOW, suspected.action)
        assertEquals(ScreeningOutcome.ALLOW_WITH_WARNING, suspected.outcome)
        assertTrue(suspected.showWarning)
    }

    @Test
    fun `protection level STRICT silences suspected spam but allows unknown callers without spam evidence`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(enabled = true, protectionLevel = SpamProtectionLevel.STRICT)
        )
        coEvery { spamShieldRepository.lookupLocalReputation("+15556660001") } returns ReputationRecord(
            canonicalNumber = "+15556660001",
            classification = SpamClassification.SUSPECTED_SPAM,
            confidence = ReputationConfidence.MEDIUM,
            source = ReputationSource.AUTHORIZED_PROVIDER,
            sourceLabel = "Feed",
            verifiedAtMillis = 1000L
        )

        val suspected = engineWithRemote().evaluate(ScreeningRequest(rawNumber = "+15556660001"))
        val bankOrDelivery = engineWithRemote().evaluate(
            ScreeningRequest(rawNumber = "+18002221111", verificationStatus = CallerVerificationStatus.PASSED)
        )

        assertEquals(ScreeningAction.SILENCE, suspected.action)
        assertEquals(ScreeningOutcome.SILENCE, suspected.outcome)
        assertEquals(ScreeningAction.ALLOW, bankOrDelivery.action)
        assertEquals(ScreeningOutcome.ALLOW, bankOrDelivery.outcome)
        assertFalse(bankOrDelivery.showWarning)
    }

    @Test
    fun `failed STIR SHAKEN verification warns without standalone auto-blocking`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(enabled = true, protectionLevel = SpamProtectionLevel.STRICT)
        )

        val decision = engineWithRemote().evaluate(
            ScreeningRequest(rawNumber = "+15552223333", verificationStatus = CallerVerificationStatus.FAILED)
        )

        assertEquals(ScreeningAction.ALLOW, decision.action)
        assertEquals(ScreeningOutcome.ALLOW_WITH_WARNING, decision.outcome)
        assertEquals(ScreeningReason.FAILED_VERIFICATION, decision.reason)
        assertTrue(decision.showWarning)
    }

    @Test
    fun `expired local reputation is ignored and allows call safely`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(enabled = true, protectionLevel = SpamProtectionLevel.STRICT)
        )
        coEvery { spamShieldRepository.lookupLocalReputation("+15559876543") } returns ReputationRecord(
            canonicalNumber = "+15559876543",
            classification = SpamClassification.HIGH_CONFIDENCE_SPAM,
            confidence = ReputationConfidence.HIGH,
            source = ReputationSource.AUTHORIZED_PROVIDER,
            sourceLabel = "Cached",
            verifiedAtMillis = 100L,
            expiresAtMillis = 500L
        )

        val decision = engineWithRemote().evaluate(
            ScreeningRequest(rawNumber = "+15559876543", timestampMillis = 2_000L)
        )

        assertEquals(ScreeningAction.ALLOW, decision.action)
        assertEquals(ScreeningOutcome.ALLOW, decision.outcome)
    }

    @Test
    fun `remote provider timeout fails open gracefully`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(
                enabled = true,
                protectionLevel = SpamProtectionLevel.BALANCED,
                remoteReputationEnabled = true
            )
        )
        val engine = engineWithRemote(configured = true)
        coEvery { remoteProvider.lookup(any(), any()) } coAnswers {
            delay(2_000L)
            ReputationLookupResult.Found(
                ReputationRecord(
                    canonicalNumber = "+15551230000",
                    classification = SpamClassification.HIGH_CONFIDENCE_SPAM,
                    confidence = ReputationConfidence.HIGH,
                    source = ReputationSource.AUTHORIZED_PROVIDER,
                    sourceLabel = "Remote",
                    verifiedAtMillis = 1000L
                )
            )
        }

        val decision = engine.evaluate(ScreeningRequest(rawNumber = "+15551230000"))

        assertEquals(ScreeningAction.ALLOW, decision.action)
        assertEquals(ScreeningReason.REPUTATION_UNAVAILABLE, decision.reason)
        assertEquals(SpamClassification.REPUTATION_UNAVAILABLE, decision.classification)
    }

    @Test
    fun `remote provider match is cached locally and applied to balanced decision`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(
                enabled = true,
                protectionLevel = SpamProtectionLevel.BALANCED,
                remoteReputationEnabled = true
            )
        )
        val remoteRecord = ReputationRecord(
            canonicalNumber = "+15551230009",
            classification = SpamClassification.HIGH_CONFIDENCE_SPAM,
            confidence = ReputationConfidence.HIGH,
            source = ReputationSource.AUTHORIZED_PROVIDER,
            sourceLabel = "Verified Feed",
            verifiedAtMillis = 1000L,
            expiresAtMillis = Long.MAX_VALUE
        )
        val engine = engineWithRemote(configured = true)
        coEvery { remoteProvider.lookup(any(), any()) } returns ReputationLookupResult.Found(remoteRecord)

        val decision = engine.evaluate(ScreeningRequest(rawNumber = "+15551230009", timestampMillis = 5000L))

        assertEquals(ScreeningAction.REJECT, decision.action)
        assertEquals(ScreeningReason.HIGH_CONFIDENCE_REPUTATION, decision.reason)
        coVerify { spamShieldRepository.upsertCachedReputation(remoteRecord) }
    }

    @Test
    fun `blocked prefix rule blocks matching prefix when not in contacts or allowlist`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(
                enabled = true,
                protectionLevel = SpamProtectionLevel.BALANCED,
                blockedPrefixes = listOf("1409")
            )
        )

        val decision = engineWithRemote().evaluate(ScreeningRequest(rawNumber = "1409555123"))

        assertEquals(ScreeningAction.REJECT, decision.action)
        assertEquals(ScreeningReason.PREFIX_RULE, decision.reason)
    }
}
