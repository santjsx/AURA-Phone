package com.aura.phone.core.screening

import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.screening.model.ScreeningAction
import com.aura.phone.core.screening.model.ScreeningReason
import com.aura.phone.core.screening.model.ScreeningSettings
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class CallScreeningEngineTest {

    private val spamShieldRepository: SpamShieldRepository = mockk()
    private val contactsRepository: ContactsRepository = mockk()
    private lateinit var engine: CallScreeningEngine

    @Before
    fun setUp() {
        engine = CallScreeningEngine(spamShieldRepository, contactsRepository)
    }

    @Test
    fun `emergency call bypasses all screening unconditionally`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(ScreeningSettings(enabled = true, blockPrivateNumbers = true, blockUnknownNumbers = true))
        coEvery { spamShieldRepository.isNumberBlocked("911") } returns true

        val decision = engine.evaluate("911", isEmergency = true)

        assertEquals(ScreeningAction.ALLOW, decision.action)
        assertEquals(ScreeningReason.EMERGENCY_NUMBER, decision.reason)
    }

    @Test
    fun `standard emergency digits bypass screening even without flag`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(ScreeningSettings(enabled = true))

        val decision = engine.evaluate("112", isEmergency = false)

        assertEquals(ScreeningAction.ALLOW, decision.action)
        assertEquals(ScreeningReason.EMERGENCY_NUMBER, decision.reason)
    }

    @Test
    fun `disabled screening allows all calls`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(ScreeningSettings(enabled = false))

        val decision = engine.evaluate("+15551234567")

        assertEquals(ScreeningAction.ALLOW, decision.action)
        assertEquals(ScreeningReason.NOT_BLOCKED, decision.reason)
    }

    @Test
    fun `private number is rejected when blockPrivateNumbers is enabled`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(enabled = true, blockPrivateNumbers = true, silenceInsteadOfReject = false)
        )

        val decision = engine.evaluate("Private")

        assertEquals(ScreeningAction.REJECT, decision.action)
        assertEquals(ScreeningReason.PRIVATE_NUMBER_RULE, decision.reason)
    }

    @Test
    fun `private number is silenced when silenceInsteadOfReject is enabled`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(enabled = true, blockPrivateNumbers = true, silenceInsteadOfReject = true)
        )

        val decision = engine.evaluate(null)

        assertEquals(ScreeningAction.SILENCE, decision.action)
        assertEquals(ScreeningReason.PRIVATE_NUMBER_RULE, decision.reason)
    }

    @Test
    fun `blocked number in blocklist is rejected`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(enabled = true, silenceInsteadOfReject = false)
        )
        coEvery { spamShieldRepository.isNumberBlocked("+19998887777") } returns true

        val decision = engine.evaluate("+19998887777")

        assertEquals(ScreeningAction.REJECT, decision.action)
        assertEquals(ScreeningReason.LOCAL_BLOCKLIST, decision.reason)
    }

    @Test
    fun `contact allowlist allows call even when blockUnknownNumbers is enabled`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(enabled = true, blockUnknownNumbers = true)
        )
        coEvery { spamShieldRepository.isNumberBlocked("+15554443333") } returns false
        coEvery { contactsRepository.isContact("+15554443333") } returns true

        val decision = engine.evaluate("+15554443333")

        assertEquals(ScreeningAction.ALLOW, decision.action)
        assertEquals(ScreeningReason.CONTACT_ALLOWLIST, decision.reason)
    }

    @Test
    fun `unknown number is rejected when blockUnknownNumbers is enabled`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(enabled = true, blockUnknownNumbers = true, silenceInsteadOfReject = false)
        )
        coEvery { spamShieldRepository.isNumberBlocked("+15559990000") } returns false
        coEvery { contactsRepository.isContact("+15559990000") } returns false

        val decision = engine.evaluate("+15559990000")

        assertEquals(ScreeningAction.REJECT, decision.action)
        assertEquals(ScreeningReason.UNKNOWN_CALLER_RULE, decision.reason)
    }

    @Test
    fun `regular number is allowed when no blocking rules match`() = runTest {
        coEvery { spamShieldRepository.getSettings() } returns flowOf(
            ScreeningSettings(enabled = true, blockUnknownNumbers = false)
        )
        coEvery { spamShieldRepository.isNumberBlocked("+15551239876") } returns false
        coEvery { contactsRepository.isContact("+15551239876") } returns false

        val decision = engine.evaluate("+15551239876")

        assertEquals(ScreeningAction.ALLOW, decision.action)
        assertEquals(ScreeningReason.NOT_BLOCKED, decision.reason)
    }
}
