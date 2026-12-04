package com.aura.phone.core.screening

import android.telephony.PhoneNumberUtils
import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.screening.model.CallerVerificationStatus
import com.aura.phone.core.screening.model.ReputationConfidence
import com.aura.phone.core.screening.model.ReputationRecord
import com.aura.phone.core.screening.model.ReputationSource
import com.aura.phone.core.screening.model.ScreeningAction
import com.aura.phone.core.screening.model.ScreeningDecision
import com.aura.phone.core.screening.model.ScreeningOutcome
import com.aura.phone.core.screening.model.ScreeningReason
import com.aura.phone.core.screening.model.ScreeningRequest
import com.aura.phone.core.screening.model.ScreeningSettings
import com.aura.phone.core.screening.model.SpamClassification
import com.aura.phone.core.screening.model.SpamProtectionLevel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 7-layer deterministic, explainable spam-screening decision engine.
 *
 * Layer 1: Protected call handling (Emergency numbers, Outgoing direction guard)
 * Layer 2: Explicit user rules (Manual blocklist, System blocklist, Explicit allowlist)
 * Layer 3: Saved contacts & important numbers
 * Layer 4: Trusted reputation data (Local reports, indexed local DB, optional authorized provider)
 * Layer 5: Carrier caller-number verification (STIR/SHAKEN)
 * Layer 6: Explicit user-enabled unknown-number & prefix rules
 * Layer 7: Safe fail-open default
 */
class CallScreeningEngine(
    private val spamShieldRepository: SpamShieldRepository,
    private val contactsRepository: ContactsRepository,
    private val reputationProvider: NumberReputationProvider = LocalOnlyReputationProvider(),
    private val diagnostics: ScreeningDiagnostics? = null
) {

    private val emergencyNumbers = setOf("911", "112", "999", "000", "100", "101", "102", "108")

    suspend fun evaluate(rawNumber: String?, isEmergency: Boolean = false): ScreeningDecision =
        evaluate(ScreeningRequest(rawNumber = rawNumber, isEmergency = isEmergency))

    suspend fun evaluate(request: ScreeningRequest): ScreeningDecision {
        val startNs = System.nanoTime()
        var warmCacheHit = false
        val decision = try {
            evaluateInternal(request) { hit -> warmCacheHit = hit }
        } catch (_: Throwable) {
            ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.NOT_BLOCKED,
                details = "Screening error: safe fail-open",
                outcome = ScreeningOutcome.ALLOW,
                classification = SpamClassification.REPUTATION_UNAVAILABLE,
                source = ReputationSource.UNAVAILABLE
            )
        }
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
        diagnostics?.record(
            rawNumber = request.rawNumber,
            latencyMs = elapsedMs,
            outcome = decision.outcome,
            action = decision.action,
            reason = decision.reason,
            warmCacheHit = warmCacheHit
        )
        return decision
    }

    /**
     * Non-blocking caller identification for outgoing calls. Never blocks or silences outgoing calls.
     */
    suspend fun evaluateOutgoingCallerInfo(rawNumber: String?): ScreeningDecision {
        val identity = PhoneNumberNormalizer.normalize(rawNumber)
        if (identity.isPrivateOrWithheld || identity.canonicalKey.isBlank()) {
            return ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.OUTGOING_CALL,
                details = "Outgoing call",
                outcome = ScreeningOutcome.ALLOW,
                classification = SpamClassification.UNKNOWN,
                source = ReputationSource.LOCAL_POLICY
            )
        }
        val isContact = runCatching { contactsRepository.isContact(identity.originalDialString) }.getOrDefault(false)
        if (isContact) {
            return ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.CONTACT_ALLOWLIST,
                details = "Saved contact",
                outcome = ScreeningOutcome.ALLOW,
                classification = SpamClassification.KNOWN_CONTACT,
                source = ReputationSource.SAVED_CONTACTS
            )
        }
        val localRep = runCatching { spamShieldRepository.lookupLocalReputation(identity.originalDialString) }.getOrNull()
        if (localRep != null && !localRep.isExpired()) {
            val isWarn = localRep.classification == SpamClassification.SUSPECTED_SPAM ||
                localRep.classification == SpamClassification.HIGH_CONFIDENCE_SPAM ||
                localRep.classification == SpamClassification.SUSPECTED_SCAM
            return ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = if (isWarn) ScreeningReason.HIGH_CONFIDENCE_REPUTATION else ScreeningReason.OUTGOING_CALL,
                details = localRep.category ?: localRep.classification.label,
                outcome = if (isWarn) ScreeningOutcome.ALLOW_WITH_WARNING else ScreeningOutcome.ALLOW,
                classification = localRep.classification,
                source = localRep.source,
                showWarning = isWarn,
                category = localRep.category
            )
        }
        return ScreeningDecision(
            action = ScreeningAction.ALLOW,
            reason = ScreeningReason.OUTGOING_CALL,
            details = "Outgoing call",
            outcome = ScreeningOutcome.ALLOW,
            classification = SpamClassification.UNKNOWN,
            source = ReputationSource.LOCAL_POLICY
        )
    }

    private suspend fun evaluateInternal(
        request: ScreeningRequest,
        onCacheHit: (Boolean) -> Unit
    ): ScreeningDecision {
        // LAYER 1 — Protected call handling (Emergency & Outgoing direction guard)
        if (request.isEmergency || isEmergency(request.rawNumber)) {
            return ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.EMERGENCY_NUMBER,
                details = "Emergency call - bypasses all screening",
                outcome = ScreeningOutcome.ALLOW,
                classification = SpamClassification.TRUSTED,
                source = ReputationSource.LOCAL_POLICY
            )
        }
        if (request.isOutgoing) {
            return evaluateOutgoingCallerInfo(request.rawNumber)
        }

        val settings: ScreeningSettings = runCatching {
            spamShieldRepository.getSettings().first()
        }.getOrElse { ScreeningSettings() }

        if (!settings.enabled) {
            return ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.NOT_BLOCKED,
                details = "Call screening is disabled",
                outcome = ScreeningOutcome.ALLOW,
                classification = SpamClassification.UNKNOWN,
                source = ReputationSource.LOCAL_POLICY
            )
        }

        val identity = PhoneNumberNormalizer.normalize(request.rawNumber)

        // Private / Hidden / Withheld caller ID
        if (identity.isPrivateOrWithheld) {
            return if (settings.protectionLevel != SpamProtectionLevel.OFF && settings.blockPrivateNumbers) {
                val (action, outcome) = resolveFilterAction(settings, request)
                ScreeningDecision(
                    action = action,
                    reason = ScreeningReason.PRIVATE_NUMBER_RULE,
                    details = "Filtered private / withheld caller ID",
                    outcome = outcome,
                    classification = SpamClassification.UNKNOWN,
                    source = ReputationSource.LOCAL_POLICY
                )
            } else {
                ScreeningDecision(
                    action = ScreeningAction.ALLOW,
                    reason = ScreeningReason.NOT_BLOCKED,
                    details = "Allowed private caller per policy",
                    outcome = ScreeningOutcome.ALLOW,
                    classification = SpamClassification.UNKNOWN,
                    source = ReputationSource.LOCAL_POLICY
                )
            }
        }

        val nonNullNumber = identity.originalDialString
        if (nonNullNumber.isEmpty() || identity.isInvalid) {
            return ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.NOT_BLOCKED,
                details = "Allowed unparsed caller ID safely",
                outcome = ScreeningOutcome.ALLOW,
                classification = SpamClassification.UNKNOWN,
                source = ReputationSource.LOCAL_POLICY
            )
        }

        // LAYER 2 — Explicit user rules (Manual blocklist, system BlockedNumberContract, explicit allowlist)
        // Explicit user blocks always take precedence even over saved contacts or OFF protection mode.
        val isBlocked = runCatching { spamShieldRepository.isNumberBlocked(nonNullNumber) }.getOrDefault(false)
        if (isBlocked) {
            val (action, outcome) = resolveFilterAction(settings, request)
            return ScreeningDecision(
                action = action,
                reason = ScreeningReason.LOCAL_BLOCKLIST,
                details = "Matched user or system blocklist",
                outcome = outcome,
                classification = SpamClassification.MANUALLY_BLOCKED,
                source = ReputationSource.USER_BLOCKLIST
            )
        }

        val isTrusted = runCatching { spamShieldRepository.isNumberTrusted(nonNullNumber) }.getOrDefault(false)
        if (isTrusted) {
            return ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.TRUSTED_ALLOWLIST,
                details = "Caller is in your trusted allowlist",
                outcome = ScreeningOutcome.ALLOW,
                classification = SpamClassification.TRUSTED,
                source = ReputationSource.USER_ALLOWLIST
            )
        }

        // LAYER 3 — Saved Contacts allowlist (evaluated before automatic reputation & prefix rules)
        val isContact = runCatching { contactsRepository.isContact(nonNullNumber) }.getOrDefault(false)
        if (settings.allowContacts && isContact) {
            return ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.CONTACT_ALLOWLIST,
                details = "Caller verified in saved contacts",
                outcome = ScreeningOutcome.ALLOW,
                classification = SpamClassification.KNOWN_CONTACT,
                source = ReputationSource.SAVED_CONTACTS
            )
        }

        // If protection level is OFF, stop automatic reputation / policy filtering after Layer 2/3
        if (settings.protectionLevel == SpamProtectionLevel.OFF) {
            return ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.PROTECTION_DISABLED,
                details = "Automatic spam protection is Off; manual & system blocks active",
                outcome = ScreeningOutcome.ALLOW,
                classification = SpamClassification.UNKNOWN,
                source = ReputationSource.LOCAL_POLICY
            )
        }

        // Explicit user-configured prefix rules
        if (matchesBlockedPrefix(identity, settings.blockedPrefixes)) {
            val (action, outcome) = resolveFilterAction(settings, request)
            return ScreeningDecision(
                action = action,
                reason = ScreeningReason.PREFIX_RULE,
                details = "Matched user-configured blocked prefix rule",
                outcome = outcome,
                classification = SpamClassification.MANUALLY_BLOCKED,
                source = ReputationSource.USER_BLOCKLIST
            )
        }

        // LAYER 4 — Trusted reputation data (local reports/DB + optional authorized remote provider)
        var reputationUnavailable = false
        var localRep: ReputationRecord? = runCatching {
            spamShieldRepository.lookupLocalReputation(nonNullNumber)
        }.getOrNull()
        if (localRep != null) {
            onCacheHit(true)
            if (localRep.isExpired(request.timestampMillis)) {
                localRep = null
            }
        }

        if (localRep == null && settings.remoteReputationEnabled && reputationProvider.isConfigured) {
            val lookupResult = withTimeoutOrNull(800L) {
                runCatching { reputationProvider.lookup(identity, timeoutMs = 750L) }
                    .getOrElse { ReputationLookupResult.Unavailable("Provider error") }
            }
            when (lookupResult) {
                is ReputationLookupResult.Found -> {
                    if (!lookupResult.record.isExpired(request.timestampMillis)) {
                        localRep = lookupResult.record
                        runCatching { spamShieldRepository.upsertCachedReputation(lookupResult.record) }
                    }
                }
                is ReputationLookupResult.Unavailable, null -> {
                    reputationUnavailable = true
                }
                ReputationLookupResult.NotFound -> Unit
            }
        }

        if (localRep != null) {
            val repDecision = evaluateReputationRecord(localRep, settings, request)
            if (repDecision != null) return repDecision
        }

        // LAYER 5 — Carrier STIR/SHAKEN verification (never standalone auto-block)
        if (request.verificationStatus == CallerVerificationStatus.FAILED) {
            return ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.FAILED_VERIFICATION,
                details = "Caller number failed carrier verification",
                outcome = ScreeningOutcome.ALLOW_WITH_WARNING,
                classification = SpamClassification.SUSPECTED_SPAM,
                source = ReputationSource.CARRIER_STIR_SHAKEN,
                showWarning = true
            )
        }

        // LAYER 6 — User-enabled unknown-number policies (strictly opt-in, never on by default)
        if (settings.blockUnknownNumbers) {
            val (action, outcome) = resolveFilterAction(settings, request)
            return ScreeningDecision(
                action = action,
                reason = ScreeningReason.UNKNOWN_CALLER_RULE,
                details = "Filtered number not present in saved contacts",
                outcome = outcome,
                classification = SpamClassification.UNKNOWN,
                source = ReputationSource.LOCAL_POLICY
            )
        }
        if (settings.silenceUnknownNumbers && request.supportsSilence) {
            return ScreeningDecision(
                action = ScreeningAction.SILENCE,
                reason = ScreeningReason.UNKNOWN_CALLER_RULE,
                details = "Silenced unsaved caller per user preference",
                outcome = ScreeningOutcome.SILENCE,
                classification = SpamClassification.UNKNOWN,
                source = ReputationSource.LOCAL_POLICY
            )
        }

        // LAYER 7 — Safe fail-open default
        return if (reputationUnavailable) {
            ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.REPUTATION_UNAVAILABLE,
                details = "Reputation lookup unavailable; call allowed safely",
                outcome = ScreeningOutcome.ALLOW,
                classification = SpamClassification.REPUTATION_UNAVAILABLE,
                source = ReputationSource.UNAVAILABLE
            )
        } else {
            ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.NOT_BLOCKED,
                details = "Call verified and allowed",
                outcome = ScreeningOutcome.ALLOW,
                classification = SpamClassification.UNKNOWN,
                source = ReputationSource.LOCAL_POLICY
            )
        }
    }

    private fun evaluateReputationRecord(
        record: ReputationRecord,
        settings: ScreeningSettings,
        request: ScreeningRequest
    ): ScreeningDecision? {
        val isHighConfidenceSpam = (record.classification == SpamClassification.HIGH_CONFIDENCE_SPAM ||
            record.classification == SpamClassification.SUSPECTED_SCAM) &&
            (record.confidence == ReputationConfidence.HIGH || record.confidence == ReputationConfidence.EXPLICIT_USER)

        val isSuspectedSpam = record.classification == SpamClassification.SUSPECTED_SPAM ||
            record.classification == SpamClassification.HIGH_CONFIDENCE_SPAM ||
            record.classification == SpamClassification.SUSPECTED_SCAM

        if (record.classification == SpamClassification.TRUSTED || record.classification == SpamClassification.VERIFIED_BUSINESS) {
            return ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.NOT_BLOCKED,
                details = record.sourceLabel,
                outcome = ScreeningOutcome.ALLOW,
                classification = record.classification,
                source = record.source,
                category = record.category
            )
        }

        if (!isSuspectedSpam) return null

        return when (settings.protectionLevel) {
            SpamProtectionLevel.OFF -> null
            SpamProtectionLevel.BASIC -> {
                ScreeningDecision(
                    action = ScreeningAction.ALLOW,
                    reason = if (isHighConfidenceSpam) ScreeningReason.HIGH_CONFIDENCE_REPUTATION else ScreeningReason.SUSPECTED_SPAM,
                    details = record.category ?: record.classification.label,
                    outcome = ScreeningOutcome.ALLOW_WITH_WARNING,
                    classification = record.classification,
                    source = record.source,
                    showWarning = true,
                    category = record.category
                )
            }
            SpamProtectionLevel.BALANCED -> {
                if (isHighConfidenceSpam) {
                    val (action, outcome) = resolveFilterAction(settings, request)
                    ScreeningDecision(
                        action = action,
                        reason = ScreeningReason.HIGH_CONFIDENCE_REPUTATION,
                        details = record.category ?: "High-confidence spam match (${record.source.displayName})",
                        outcome = outcome,
                        classification = record.classification,
                        source = record.source,
                        category = record.category
                    )
                } else {
                    ScreeningDecision(
                        action = ScreeningAction.ALLOW,
                        reason = ScreeningReason.SUSPECTED_SPAM,
                        details = record.category ?: "Suspected spam (${record.source.displayName})",
                        outcome = ScreeningOutcome.ALLOW_WITH_WARNING,
                        classification = record.classification,
                        source = record.source,
                        showWarning = true,
                        category = record.category
                    )
                }
            }
            SpamProtectionLevel.STRICT -> {
                if (isHighConfidenceSpam) {
                    val (action, outcome) = resolveFilterAction(settings, request)
                    ScreeningDecision(
                        action = action,
                        reason = ScreeningReason.HIGH_CONFIDENCE_REPUTATION,
                        details = record.category ?: "Blocked known spam (${record.source.displayName})",
                        outcome = outcome,
                        classification = record.classification,
                        source = record.source,
                        category = record.category
                    )
                } else if (request.supportsSilence) {
                    ScreeningDecision(
                        action = ScreeningAction.SILENCE,
                        reason = ScreeningReason.SUSPECTED_SPAM,
                        details = record.category ?: "Silenced suspected spam (${record.source.displayName})",
                        outcome = ScreeningOutcome.SILENCE,
                        classification = record.classification,
                        source = record.source,
                        showWarning = true,
                        category = record.category
                    )
                } else {
                    ScreeningDecision(
                        action = ScreeningAction.ALLOW,
                        reason = ScreeningReason.SUSPECTED_SPAM,
                        details = record.category ?: "Suspected spam (${record.source.displayName})",
                        outcome = ScreeningOutcome.ALLOW_WITH_WARNING,
                        classification = record.classification,
                        source = record.source,
                        showWarning = true,
                        category = record.category
                    )
                }
            }
        }
    }

    private fun resolveFilterAction(
        settings: ScreeningSettings,
        request: ScreeningRequest
    ): Pair<ScreeningAction, ScreeningOutcome> {
        return when {
            settings.silenceInsteadOfReject && request.supportsSilence -> ScreeningAction.SILENCE to ScreeningOutcome.SILENCE
            request.supportsReject -> ScreeningAction.REJECT to ScreeningOutcome.BLOCK
            request.supportsSilence -> ScreeningAction.SILENCE to ScreeningOutcome.SILENCE
            else -> ScreeningAction.ALLOW to ScreeningOutcome.ALLOW_WITH_WARNING
        }
    }

    private fun matchesBlockedPrefix(identity: NormalizedPhoneIdentity, prefixes: List<String>): Boolean {
        if (prefixes.isEmpty()) return false
        return prefixes.any { rawPrefix ->
            val p = rawPrefix.trim()
            val pDigits = p.filter { it.isDigit() }
            if (pDigits.length < 4) return@any false
            (p.startsWith("+") && identity.canonicalKey.startsWith("+$pDigits")) ||
                (!p.startsWith("+") && identity.digitsOnly.startsWith(pDigits))
        }
    }

    private fun isEmergency(num: String?): Boolean {
        if (num.isNullOrBlank()) return false
        val digits = num.filter { it.isDigit() }
        if (emergencyNumbers.contains(digits)) return true
        return try {
            PhoneNumberUtils.isEmergencyNumber(num)
        } catch (_: Exception) {
            false
        }
    }
}
