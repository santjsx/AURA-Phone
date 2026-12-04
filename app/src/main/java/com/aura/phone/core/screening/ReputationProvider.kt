package com.aura.phone.core.screening

import com.aura.phone.core.screening.model.ReputationRecord
import com.aura.phone.core.screening.model.ScreeningAction
import com.aura.phone.core.screening.model.ScreeningOutcome
import com.aura.phone.core.screening.model.ScreeningReason
import com.aura.phone.core.telecom.PhoneNumberSanitizer
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

sealed interface ReputationLookupResult {
    data class Found(val record: ReputationRecord) : ReputationLookupResult
    data object NotFound : ReputationLookupResult
    data class Unavailable(val reason: String) : ReputationLookupResult
}

sealed interface ReputationSyncResult {
    data class Success(val version: String, val recordCount: Int, val syncedAtMillis: Long) : ReputationSyncResult
    data class Skipped(val reason: String) : ReputationSyncResult
    data class Failure(val error: String) : ReputationSyncResult
}

/**
 * Provider-independent reputation lookup & dataset synchronization contract.
 * Implementations must strictly respect privacy disclosures, HTTPS, timeouts, and provenance.
 */
interface NumberReputationProvider {
    val providerName: String
    val isConfigured: Boolean

    suspend fun lookup(identity: NormalizedPhoneIdentity, timeoutMs: Long): ReputationLookupResult
    suspend fun syncDatabase(force: Boolean = false): ReputationSyncResult
    suspend fun submitReport(identity: NormalizedPhoneIdentity, isSpam: Boolean, category: String?): Boolean
}

/**
 * Honest default reputation provider when no licensed external reputation backend is configured.
 * Clearly reports unavailability of global reputation lookups while local protection stays active.
 */
class LocalOnlyReputationProvider : NumberReputationProvider {
    override val providerName: String = "Local-only protection (no remote provider configured)"
    override val isConfigured: Boolean = false

    override suspend fun lookup(identity: NormalizedPhoneIdentity, timeoutMs: Long): ReputationLookupResult =
        ReputationLookupResult.Unavailable("No global reputation provider configured")

    override suspend fun syncDatabase(force: Boolean): ReputationSyncResult =
        ReputationSyncResult.Skipped("No remote reputation feed configured")

    override suspend fun submitReport(identity: NormalizedPhoneIdentity, isSpam: Boolean, category: String?): Boolean =
        false
}

/**
 * Bounded LRU cache for reputation lookups with automatic expiration enforcement.
 */
class SpamReputationCache(
    private val maxEntries: Int = 512,
    private val defaultTtlMillis: Long = 6L * 60L * 60L * 1000L
) {
    private data class CacheEntry(
        val record: ReputationRecord?,
        val cachedAtMillis: Long,
        val expiresAtMillis: Long
    )

    private val map = Collections.synchronizedMap(
        object : LinkedHashMap<String, CacheEntry>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
                size > maxEntries
        }
    )

    fun get(canonicalKey: String, nowMillis: Long = System.currentTimeMillis()): ReputationRecord? {
        if (canonicalKey.isBlank()) return null
        val entry = map[canonicalKey] ?: return null
        if (nowMillis > entry.expiresAtMillis || entry.record?.isExpired(nowMillis) == true) {
            map.remove(canonicalKey)
            return null
        }
        return entry.record
    }

    fun put(canonicalKey: String, record: ReputationRecord, nowMillis: Long = System.currentTimeMillis()) {
        if (canonicalKey.isBlank()) return
        val recordExp = if (record.expiresAtMillis > 0L) record.expiresAtMillis else nowMillis + defaultTtlMillis
        val boundedExp = minOf(recordExp, nowMillis + defaultTtlMillis)
        map[canonicalKey] = CacheEntry(
            record = record,
            cachedAtMillis = nowMillis,
            expiresAtMillis = boundedExp
        )
    }

    fun invalidate(canonicalKey: String) {
        if (canonicalKey.isNotBlank()) map.remove(canonicalKey)
    }

    fun clear() {
        map.clear()
    }

    fun size(): Int = map.size
}

/**
 * Integrity & version verification utilities for downloaded or imported reputation datasets.
 */
object ReputationDatasetIntegrity {
    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verifyDatasetPayload(
        payload: ByteArray,
        expectedSha256: String?
    ): Boolean {
        if (payload.isEmpty()) return false
        if (expectedSha256.isNullOrBlank()) return true
        return sha256Hex(payload).equals(expectedSha256.trim(), ignoreCase = true)
    }
}

data class ScreeningTraceSample(
    val timestampMillis: Long,
    val redactedNumber: String,
    val latencyMs: Long,
    val outcome: ScreeningOutcome,
    val action: ScreeningAction,
    val reason: ScreeningReason,
    val warmCacheHit: Boolean,
    val deadlineExceeded: Boolean
)

/**
 * Bounded, PII-redacted diagnostics collector for screening latency & deadline compliance.
 */
class ScreeningDiagnostics(private val maxSamples: Int = 100) {
    private val samples = CopyOnWriteArrayList<ScreeningTraceSample>()
    private val deadlineViolations = AtomicInteger(0)

    fun record(
        rawNumber: String?,
        latencyMs: Long,
        outcome: ScreeningOutcome,
        action: ScreeningAction,
        reason: ScreeningReason,
        warmCacheHit: Boolean,
        deadlineMs: Long = 1800L
    ) {
        val exceeded = latencyMs > deadlineMs
        if (exceeded) deadlineViolations.incrementAndGet()
        samples.add(
            0,
            ScreeningTraceSample(
                timestampMillis = System.currentTimeMillis(),
                redactedNumber = PhoneNumberSanitizer.redactForLog(rawNumber),
                latencyMs = latencyMs,
                outcome = outcome,
                action = action,
                reason = reason,
                warmCacheHit = warmCacheHit,
                deadlineExceeded = exceeded
            )
        )
        while (samples.size > maxSamples) {
            runCatching { samples.removeAt(samples.size - 1) }
        }
    }

    fun getRecentSamples(): List<ScreeningTraceSample> = samples.toList()

    fun getDeadlineViolationCount(): Int = deadlineViolations.get()

    fun p95LatencyMs(): Long {
        val list = samples.map { it.latencyMs }.sorted()
        if (list.isEmpty()) return 0L
        val idx = ((list.size - 1) * 0.95).toInt().coerceIn(0, list.lastIndex)
        return list[idx]
    }

    fun clear() {
        samples.clear()
        deadlineViolations.set(0)
    }
}

/**
 * Short-lived thread-safe bridge carrying native CallScreeningService decisions to CallViewModel
 * for allowed-with-warning incoming calls without launching duplicate UI or popups.
 */
class CallScreeningDecisionCache(private val ttlMillis: Long = 120_000L) {
    private data class Entry(
        val decision: com.aura.phone.core.screening.model.ScreeningDecision,
        val timestampMillis: Long
    )

    private val entries = java.util.concurrent.ConcurrentHashMap<String, Entry>()

    fun recordLatestDecision(rawNumber: String, decision: com.aura.phone.core.screening.model.ScreeningDecision) {
        val key = PhoneNumberNormalizer.normalize(rawNumber).canonicalKey
        if (key.isBlank()) return
        entries[key] = Entry(decision, System.currentTimeMillis())
    }

    fun peekLatestDecision(rawNumber: String): com.aura.phone.core.screening.model.ScreeningDecision? {
        val key = PhoneNumberNormalizer.normalize(rawNumber).canonicalKey
        if (key.isBlank()) return null
        val entry = entries[key] ?: return null
        if (System.currentTimeMillis() - entry.timestampMillis > ttlMillis) {
            entries.remove(key)
            return null
        }
        return entry.decision
    }

    fun clear(rawNumber: String) {
        val key = PhoneNumberNormalizer.normalize(rawNumber).canonicalKey
        if (key.isNotBlank()) entries.remove(key)
    }
}
