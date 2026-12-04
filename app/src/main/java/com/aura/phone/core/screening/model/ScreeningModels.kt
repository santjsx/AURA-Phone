package com.aura.phone.core.screening.model

enum class ScreeningAction {
    ALLOW,
    SILENCE,
    REJECT
}

enum class ScreeningOutcome {
    ALLOW,
    ALLOW_WITH_WARNING,
    SILENCE,
    BLOCK
}

enum class SpamProtectionLevel(val title: String, val description: String) {
    OFF(
        title = "Off",
        description = "Disable automatic spam filtering. Manual blocks and system blocks remain active."
    ),
    BASIC(
        title = "Basic",
        description = "Display caller warnings for suspected or known spam while letting calls ring."
    ),
    BALANCED(
        title = "Balanced",
        description = "Automatically block high-confidence spam from trusted sources; warn on suspected spam."
    ),
    STRICT(
        title = "Strict",
        description = "Block known and high-confidence spam and silence suspected spam. Legitimate unknown callers still ring."
    )
}

enum class SpamClassification(val label: String) {
    TRUSTED("Trusted"),
    KNOWN_CONTACT("Known contact"),
    VERIFIED_BUSINESS("Verified business"),
    UNKNOWN("Unknown"),
    SUSPECTED_SPAM("Suspected spam"),
    HIGH_CONFIDENCE_SPAM("High-confidence spam"),
    SUSPECTED_SCAM("Suspected scam"),
    MANUALLY_BLOCKED("Manually blocked"),
    VERIFICATION_UNAVAILABLE("Verification unavailable"),
    REPUTATION_UNAVAILABLE("Reputation unavailable")
}

enum class ReputationConfidence {
    NONE,
    LOW,
    MEDIUM,
    HIGH,
    EXPLICIT_USER
}

enum class ReputationSource(val displayName: String) {
    USER_BLOCKLIST("Manual blocklist"),
    USER_ALLOWLIST("Trusted allowlist"),
    USER_SPAM_REPORT("Local spam report"),
    SAVED_CONTACTS("Saved contacts"),
    CARRIER_STIR_SHAKEN("Carrier verification"),
    AUTHORIZED_PROVIDER("Authorized reputation dataset"),
    LOCAL_POLICY("Local screening policy"),
    UNAVAILABLE("No reputation provider")
}

enum class CallerVerificationStatus {
    NOT_VERIFIED,
    PASSED,
    FAILED
}

enum class ScreeningReason(val title: String) {
    NOT_BLOCKED("Allowed"),
    EMERGENCY_NUMBER("Emergency number"),
    OUTGOING_CALL("Outgoing call"),
    CONTACT_ALLOWLIST("Saved contact"),
    TRUSTED_ALLOWLIST("Trusted allowlist"),
    IMPORTANT_NUMBER("Important number"),
    SYSTEM_BLOCKLIST("System blocklist"),
    LOCAL_BLOCKLIST("Explicit manual block"),
    PREFIX_RULE("Blocked number prefix"),
    HIGH_CONFIDENCE_REPUTATION("High-confidence spam match"),
    SUSPECTED_SPAM("Suspected spam"),
    FAILED_VERIFICATION("Caller verification failed"),
    UNKNOWN_CALLER_RULE("Unsaved-number rule"),
    PRIVATE_NUMBER_RULE("Private / withheld rule"),
    PROTECTION_DISABLED("Spam protection disabled"),
    REPUTATION_UNAVAILABLE("Reputation unavailable"),
    SCREENING_DEADLINE_REACHED("Screening deadline reached"),
    UNSUPPORTED_CAPABILITY("Unsupported capability")
}

data class ScreeningDecision(
    val action: ScreeningAction,
    val reason: ScreeningReason,
    val details: String,
    val outcome: ScreeningOutcome = when (action) {
        ScreeningAction.ALLOW -> ScreeningOutcome.ALLOW
        ScreeningAction.SILENCE -> ScreeningOutcome.SILENCE
        ScreeningAction.REJECT -> ScreeningOutcome.BLOCK
    },
    val classification: SpamClassification = when (reason) {
        ScreeningReason.CONTACT_ALLOWLIST -> SpamClassification.KNOWN_CONTACT
        ScreeningReason.TRUSTED_ALLOWLIST -> SpamClassification.TRUSTED
        ScreeningReason.LOCAL_BLOCKLIST, ScreeningReason.SYSTEM_BLOCKLIST -> SpamClassification.MANUALLY_BLOCKED
        ScreeningReason.HIGH_CONFIDENCE_REPUTATION -> SpamClassification.HIGH_CONFIDENCE_SPAM
        ScreeningReason.SUSPECTED_SPAM -> SpamClassification.SUSPECTED_SPAM
        else -> SpamClassification.UNKNOWN
    },
    val source: ReputationSource = ReputationSource.LOCAL_POLICY,
    val showWarning: Boolean = outcome == ScreeningOutcome.ALLOW_WITH_WARNING,
    val category: String? = null
)

data class ScreeningRequest(
    val rawNumber: String?,
    val isEmergency: Boolean = false,
    val isOutgoing: Boolean = false,
    val verificationStatus: CallerVerificationStatus = CallerVerificationStatus.NOT_VERIFIED,
    val supportsSilence: Boolean = true,
    val supportsReject: Boolean = true,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class ScreeningSettings(
    val enabled: Boolean = true,
    val protectionLevel: SpamProtectionLevel = SpamProtectionLevel.BALANCED,
    val blockPrivateNumbers: Boolean = true,
    val blockUnknownNumbers: Boolean = false,
    val silenceUnknownNumbers: Boolean = false,
    val allowContacts: Boolean = true,
    val allowImportantNumbers: Boolean = true,
    val silenceInsteadOfReject: Boolean = false,
    val showBlockedCallNotifications: Boolean = false,
    val keepBlockedCallHistory: Boolean = true,
    val blockedPrefixes: List<String> = emptyList(),
    val remoteReputationEnabled: Boolean = false
)

data class BlockedNumberItem(
    val id: Long,
    val number: String,
    val normalizedNumber: String,
    val reason: String? = null,
    val addedTimestamp: Long = System.currentTimeMillis(),
    val canonicalKey: String = normalizedNumber
)

data class TrustedNumberItem(
    val id: Long,
    val number: String,
    val canonicalKey: String,
    val label: String? = null,
    val addedTimestamp: Long = System.currentTimeMillis()
)

data class ReputationRecord(
    val canonicalNumber: String,
    val classification: SpamClassification,
    val confidence: ReputationConfidence,
    val source: ReputationSource,
    val sourceLabel: String,
    val category: String? = null,
    val verifiedAtMillis: Long,
    val expiresAtMillis: Long = 0L,
    val reportCount: Int? = null,
    val datasetVersion: String? = null
) {
    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        expiresAtMillis > 0L && nowMillis > expiresAtMillis
}

data class ScreeningLogEntry(
    val id: String,
    val number: String,
    val timestamp: Long,
    val action: ScreeningAction,
    val reason: ScreeningReason,
    val details: String,
    val outcome: ScreeningOutcome = when (action) {
        ScreeningAction.ALLOW -> ScreeningOutcome.ALLOW
        ScreeningAction.SILENCE -> ScreeningOutcome.SILENCE
        ScreeningAction.REJECT -> ScreeningOutcome.BLOCK
    },
    val classification: SpamClassification = SpamClassification.UNKNOWN,
    val callerName: String? = null,
    val canonicalKey: String = ""
)

data class ReputationDatabaseStatus(
    val localRuleCount: Int,
    val trustedCount: Int,
    val cachedReputationCount: Int,
    val datasetVersion: String?,
    val lastUpdatedMillis: Long?,
    val externalProviderName: String?,
    val isExternalProviderConfigured: Boolean
)
