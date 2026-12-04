package com.aura.phone.core.screening

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.BlockedNumberContract
import android.util.Log
import com.aura.phone.core.screening.model.BlockedNumberItem
import com.aura.phone.core.screening.model.ReputationConfidence
import com.aura.phone.core.screening.model.ReputationDatabaseStatus
import com.aura.phone.core.screening.model.ReputationRecord
import com.aura.phone.core.screening.model.ReputationSource
import com.aura.phone.core.screening.model.ScreeningAction
import com.aura.phone.core.screening.model.ScreeningLogEntry
import com.aura.phone.core.screening.model.ScreeningOutcome
import com.aura.phone.core.screening.model.ScreeningReason
import com.aura.phone.core.screening.model.ScreeningSettings
import com.aura.phone.core.screening.model.SpamClassification
import com.aura.phone.core.screening.model.SpamProtectionLevel
import com.aura.phone.core.screening.model.TrustedNumberItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import java.util.UUID

interface SpamShieldRepository {
    fun getSettings(): Flow<ScreeningSettings>
    suspend fun updateSettings(settings: ScreeningSettings)

    fun getBlockedNumbers(): Flow<List<BlockedNumberItem>>
    suspend fun blockNumber(number: String, reason: String? = null): Boolean
    suspend fun unblockNumber(number: String): Boolean
    suspend fun isNumberBlocked(number: String): Boolean

    fun getTrustedNumbers(): Flow<List<TrustedNumberItem>> = flowOf(emptyList())
    suspend fun trustNumber(number: String, label: String? = null): Boolean = false
    suspend fun untrustNumber(number: String): Boolean = false
    suspend fun isNumberTrusted(number: String): Boolean = false

    suspend fun reportSpam(number: String, category: String = "Spam / Telemarketer", alsoBlock: Boolean = true): Boolean = false
    suspend fun markNotSpam(number: String, addToAllowlist: Boolean = false): Boolean = false
    suspend fun lookupLocalReputation(number: String): ReputationRecord? = null
    suspend fun upsertCachedReputation(record: ReputationRecord): Boolean = false
    suspend fun getDatabaseStatus(): ReputationDatabaseStatus = ReputationDatabaseStatus(
        localRuleCount = 0,
        trustedCount = 0,
        cachedReputationCount = 0,
        datasetVersion = null,
        lastUpdatedMillis = null,
        externalProviderName = null,
        isExternalProviderConfigured = false
    )
    suspend fun clearAllScreeningData(): Boolean = false

    fun getScreeningLogs(): Flow<List<ScreeningLogEntry>>
    suspend fun addScreeningLog(entry: ScreeningLogEntry)
    suspend fun clearScreeningLogs()

    suspend fun getSimPreference(contactLookupKey: String): String?
    suspend fun setSimPreference(contactLookupKey: String, phoneAccountId: String)
}

class LocalSpamShieldRepository(
    private val context: Context,
    private val prefs: SharedPreferences = context.getSharedPreferences("aura_spam_shield_prefs", Context.MODE_PRIVATE),
    private val reputationProvider: NumberReputationProvider = LocalOnlyReputationProvider(),
    private val useDatabaseStorage: Boolean = runCatching { context.applicationInfo != null }.getOrDefault(false)
) : SpamShieldRepository {

    private val _settings = MutableStateFlow(readSettings())
    private val _blockedNumbers = MutableStateFlow(readBlockedNumbers())
    private val _trustedNumbers = MutableStateFlow(readTrustedNumbers())
    private val _screeningLogs = MutableStateFlow(readScreeningLogs())
    private val localReputationFallback = HashMap<String, ReputationRecord>()
    private val reputationCache = SpamReputationCache()

    private val dbHelper: SpamDatabaseHelper? by lazy {
        if (!useDatabaseStorage) null else runCatching { SpamDatabaseHelper(context) }.getOrNull()
    }

    companion object {
        private const val TAG = "SpamShieldRepo"
        private const val KEY_SETTINGS_ENABLED = "screening_enabled"
        private const val KEY_PROTECTION_LEVEL = "protection_level"
        private const val KEY_SETTINGS_PRIVATE = "block_private_numbers"
        private const val KEY_SETTINGS_UNKNOWN = "block_unknown_numbers"
        private const val KEY_SETTINGS_SILENCE_UNKNOWN = "silence_unknown_numbers"
        private const val KEY_SETTINGS_ALLOW_CONTACTS = "allow_contacts"
        private const val KEY_SETTINGS_ALLOW_IMPORTANT = "allow_important_numbers"
        private const val KEY_SETTINGS_SILENCE = "silence_instead_of_reject"
        private const val KEY_SETTINGS_BLOCKED_NOTIF = "show_blocked_call_notifications"
        private const val KEY_SETTINGS_KEEP_HISTORY = "keep_blocked_call_history"
        private const val KEY_SETTINGS_PREFIXES = "blocked_prefixes_json"
        private const val KEY_SETTINGS_REMOTE_REP = "remote_reputation_enabled"
        private const val KEY_BLOCKED_JSON = "blocked_numbers_json"
        private const val KEY_TRUSTED_JSON = "trusted_numbers_json"
        private const val KEY_LOGS_JSON = "screening_logs_json"
        private const val KEY_DATASET_VERSION = "dataset_version"
        private const val KEY_DATASET_UPDATED = "dataset_updated_at"
        private const val PREF_SIM_PREFIX = "pref_sim_"
        private const val MAX_LOGS = 200
    }

    override fun getSettings(): Flow<ScreeningSettings> = _settings.asStateFlow()

    override suspend fun updateSettings(settings: ScreeningSettings) {
        val prefixesJson = encodeStringListJson(settings.blockedPrefixes.distinct())
        val editor = prefs.edit()
            .putBoolean(KEY_SETTINGS_ENABLED, settings.enabled)
            .putString(KEY_PROTECTION_LEVEL, settings.protectionLevel.name)
            .putBoolean(KEY_SETTINGS_PRIVATE, settings.blockPrivateNumbers)
            .putBoolean(KEY_SETTINGS_UNKNOWN, settings.blockUnknownNumbers)
            .putBoolean(KEY_SETTINGS_SILENCE_UNKNOWN, settings.silenceUnknownNumbers)
            .putBoolean(KEY_SETTINGS_ALLOW_CONTACTS, settings.allowContacts)
            .putBoolean(KEY_SETTINGS_ALLOW_IMPORTANT, settings.allowImportantNumbers)
            .putBoolean(KEY_SETTINGS_SILENCE, settings.silenceInsteadOfReject)
            .putBoolean(KEY_SETTINGS_BLOCKED_NOTIF, settings.showBlockedCallNotifications)
            .putBoolean(KEY_SETTINGS_KEEP_HISTORY, settings.keepBlockedCallHistory)
            .putString(KEY_SETTINGS_PREFIXES, prefixesJson)
            .putBoolean(KEY_SETTINGS_REMOTE_REP, settings.remoteReputationEnabled)
        if (!editor.commit()) {
            editor.apply()
        }
        _settings.value = settings
    }

    override fun getBlockedNumbers(): Flow<List<BlockedNumberItem>> = _blockedNumbers.asStateFlow()

    override suspend fun blockNumber(number: String, reason: String?): Boolean {
        val cleanNumber = number.replace("\u0000", "").trim()
        if (cleanNumber.isBlank()) return false
        val cleanReason = reason?.replace("\u0000", "")?.trim()?.take(256)
        val identity = PhoneNumberNormalizer.normalize(cleanNumber)
        val normalized = identity.digitsOnly.ifBlank { cleanNumber.filter { it.isDigit() } }
        val canonicalKey = identity.canonicalKey.ifBlank { normalized }

        // Prevent contradiction: remove from trusted allowlist if explicitly blocked
        removeFromTrustedInternal(cleanNumber, canonicalKey)

        val currentList = _blockedNumbers.value.toMutableList()
        if (currentList.any { matchesBlockedEntry(it, cleanNumber, normalized, canonicalKey) }) {
            return true
        }

        val newItem = BlockedNumberItem(
            id = System.currentTimeMillis(),
            number = cleanNumber,
            normalizedNumber = normalized,
            reason = cleanReason,
            addedTimestamp = System.currentTimeMillis(),
            canonicalKey = canonicalKey
        )
        currentList.add(0, newItem)
        saveBlockedNumbers(currentList)
        _blockedNumbers.value = currentList

        // Synchronize with system BlockedNumberContract if supported
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                BlockedNumberContract.canCurrentUserBlockNumbers(context)
            ) {
                val values = ContentValues().apply {
                    put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, cleanNumber)
                }
                context.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not insert to BlockedNumberContract (non-fatal)", e)
        }

        return true
    }

    override suspend fun unblockNumber(number: String): Boolean {
        val cleanNumber = number.trim()
        if (cleanNumber.isBlank()) return false
        val identity = PhoneNumberNormalizer.normalize(cleanNumber)
        val normalized = identity.digitsOnly.ifBlank { cleanNumber.filter { it.isDigit() } }
        val canonicalKey = identity.canonicalKey.ifBlank { normalized }

        val currentList = _blockedNumbers.value.toMutableList()
        val removed = currentList.removeAll { matchesBlockedEntry(it, cleanNumber, normalized, canonicalKey) }
        if (removed) {
            saveBlockedNumbers(currentList)
            _blockedNumbers.value = currentList
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                BlockedNumberContract.canCurrentUserBlockNumbers(context)
            ) {
                context.contentResolver.delete(
                    BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                    "${BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER} = ?",
                    arrayOf(cleanNumber)
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not delete from BlockedNumberContract (non-fatal)", e)
        }

        return true
    }

    override suspend fun isNumberBlocked(number: String): Boolean {
        val clean = number.trim()
        if (clean.isBlank()) return false
        val identity = PhoneNumberNormalizer.normalize(clean)
        val normalized = identity.digitsOnly.ifBlank { clean.filter { it.isDigit() } }
        val canonicalKey = identity.canonicalKey.ifBlank { normalized }

        val localMatch = _blockedNumbers.value.any { matchesBlockedEntry(it, clean, normalized, canonicalKey) }
        if (localMatch) return true

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                BlockedNumberContract.isBlocked(context, clean)
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    override fun getTrustedNumbers(): Flow<List<TrustedNumberItem>> = _trustedNumbers.asStateFlow()

    override suspend fun trustNumber(number: String, label: String?): Boolean {
        val clean = number.replace("\u0000", "").trim()
        if (clean.isBlank()) return false
        val identity = PhoneNumberNormalizer.normalize(clean)
        val canonicalKey = identity.canonicalKey.ifBlank { identity.digitsOnly }
        if (canonicalKey.isBlank()) return false

        // Prevent contradiction: remove from manual blocklist and clear local spam mark
        unblockNumber(clean)
        deleteLocalReputationInternal(canonicalKey)

        val currentList = _trustedNumbers.value.toMutableList()
        currentList.removeAll { it.canonicalKey == canonicalKey || it.number == clean }
        val item = TrustedNumberItem(
            id = System.currentTimeMillis(),
            number = clean,
            canonicalKey = canonicalKey,
            label = label?.replace("\u0000", "")?.trim()?.take(128)?.ifBlank { null },
            addedTimestamp = System.currentTimeMillis()
        )
        currentList.add(0, item)
        saveTrustedNumbers(currentList)
        dbHelper?.upsertTrusted(item)
        _trustedNumbers.value = currentList
        return true
    }

    override suspend fun untrustNumber(number: String): Boolean {
        val clean = number.trim()
        if (clean.isBlank()) return false
        val identity = PhoneNumberNormalizer.normalize(clean)
        val canonicalKey = identity.canonicalKey.ifBlank { identity.digitsOnly }
        return removeFromTrustedInternal(clean, canonicalKey)
    }

    override suspend fun isNumberTrusted(number: String): Boolean {
        val clean = number.trim()
        if (clean.isBlank()) return false
        val identity = PhoneNumberNormalizer.normalize(clean)
        val canonicalKey = identity.canonicalKey.ifBlank { identity.digitsOnly }
        if (canonicalKey.isBlank()) return false
        if (_trustedNumbers.value.any { it.canonicalKey == canonicalKey || it.number == clean }) return true
        return dbHelper?.isTrusted(canonicalKey) == true
    }

    override suspend fun reportSpam(number: String, category: String, alsoBlock: Boolean): Boolean {
        val clean = number.replace("\u0000", "").trim()
        if (clean.isBlank()) return false
        val identity = PhoneNumberNormalizer.normalize(clean)
        val canonicalKey = identity.canonicalKey.ifBlank { identity.digitsOnly }
        if (canonicalKey.isBlank()) return false
        val cleanCategory = category.replace("\u0000", "").trim().ifBlank { "Spam / Telemarketer" }
        val now = System.currentTimeMillis()

        // Remove from allowlist if present to keep rules consistent
        removeFromTrustedInternal(clean, canonicalKey)

        val record = ReputationRecord(
            canonicalNumber = canonicalKey,
            classification = if (cleanCategory.contains("scam", true) || cleanCategory.contains("fraud", true)) {
                SpamClassification.SUSPECTED_SCAM
            } else {
                SpamClassification.HIGH_CONFIDENCE_SPAM
            },
            confidence = ReputationConfidence.EXPLICIT_USER,
            source = ReputationSource.USER_SPAM_REPORT,
            sourceLabel = "Reported on this device",
            category = cleanCategory,
            verifiedAtMillis = now,
            expiresAtMillis = 0L,
            reportCount = null
        )
        upsertCachedReputation(record)

        if (alsoBlock) {
            blockNumber(clean, cleanCategory)
        }

        addScreeningLog(
            ScreeningLogEntry(
                id = UUID.randomUUID().toString(),
                number = clean,
                timestamp = now,
                action = if (alsoBlock) ScreeningAction.REJECT else ScreeningAction.ALLOW,
                reason = ScreeningReason.LOCAL_BLOCKLIST,
                details = "Reported locally as spam: $cleanCategory",
                outcome = if (alsoBlock) ScreeningOutcome.BLOCK else ScreeningOutcome.ALLOW_WITH_WARNING,
                classification = record.classification,
                canonicalKey = canonicalKey
            )
        )
        return true
    }

    override suspend fun markNotSpam(number: String, addToAllowlist: Boolean): Boolean {
        val clean = number.replace("\u0000", "").trim()
        if (clean.isBlank()) return false
        val identity = PhoneNumberNormalizer.normalize(clean)
        val canonicalKey = identity.canonicalKey.ifBlank { identity.digitsOnly }
        if (canonicalKey.isBlank()) return false

        deleteLocalReputationInternal(canonicalKey)
        unblockNumber(clean)
        if (addToAllowlist) {
            trustNumber(clean, label = "Marked not spam")
        }
        return true
    }

    override suspend fun lookupLocalReputation(number: String): ReputationRecord? {
        val identity = PhoneNumberNormalizer.normalize(number)
        val canonicalKey = identity.canonicalKey
        if (canonicalKey.isBlank()) return null

        val cached = reputationCache.get(canonicalKey)
        if (cached != null && !cached.isExpired()) return cached

        val stored = dbHelper?.lookupReputation(canonicalKey) ?: synchronized(localReputationFallback) {
            localReputationFallback[canonicalKey]
        }
        if (stored != null) {
            if (stored.isExpired()) {
                deleteLocalReputationInternal(canonicalKey)
                return null
            }
            reputationCache.put(canonicalKey, stored)
            return stored
        }
        return null
    }

    override suspend fun upsertCachedReputation(record: ReputationRecord): Boolean {
        if (record.canonicalNumber.isBlank()) return false
        reputationCache.put(record.canonicalNumber, record)
        synchronized(localReputationFallback) {
            localReputationFallback[record.canonicalNumber] = record
        }
        dbHelper?.upsertReputation(record)
        return true
    }

    override suspend fun getDatabaseStatus(): ReputationDatabaseStatus {
        val repCount = dbHelper?.countReputationRecords() ?: synchronized(localReputationFallback) {
            localReputationFallback.size
        }
        val version = prefs.getString(KEY_DATASET_VERSION, null)
        val updated = prefs.getLong(KEY_DATASET_UPDATED, 0L).takeIf { it > 0L }
        return ReputationDatabaseStatus(
            localRuleCount = _blockedNumbers.value.size,
            trustedCount = _trustedNumbers.value.size,
            cachedReputationCount = repCount,
            datasetVersion = version,
            lastUpdatedMillis = updated,
            externalProviderName = reputationProvider.providerName,
            isExternalProviderConfigured = reputationProvider.isConfigured
        )
    }

    override suspend fun clearAllScreeningData(): Boolean {
        reputationCache.clear()
        synchronized(localReputationFallback) { localReputationFallback.clear() }
        dbHelper?.clearAllReputation()
        clearScreeningLogs()
        return true
    }

    override fun getScreeningLogs(): Flow<List<ScreeningLogEntry>> = _screeningLogs.asStateFlow()

    override suspend fun addScreeningLog(entry: ScreeningLogEntry) {
        val cleanEntry = entry.copy(
            number = entry.number.replace("\u0000", "").trim(),
            details = entry.details.replace("\u0000", "").take(512),
            canonicalKey = entry.canonicalKey.ifBlank {
                PhoneNumberNormalizer.normalize(entry.number).canonicalKey
            }
        )
        val currentLogs = _screeningLogs.value.toMutableList()
        currentLogs.add(0, cleanEntry)
        while (currentLogs.size > MAX_LOGS) {
            currentLogs.removeAt(currentLogs.size - 1)
        }
        saveScreeningLogs(currentLogs)
        _screeningLogs.value = currentLogs
    }

    override suspend fun clearScreeningLogs() {
        val editor = prefs.edit().remove(KEY_LOGS_JSON)
        if (!editor.commit()) {
            editor.apply()
        }
        _screeningLogs.value = emptyList()
    }

    override suspend fun getSimPreference(contactLookupKey: String): String? =
        prefs.getString(PREF_SIM_PREFIX + contactLookupKey, null)

    override suspend fun setSimPreference(contactLookupKey: String, phoneAccountId: String) {
        val editor = prefs.edit().putString(PREF_SIM_PREFIX + contactLookupKey, phoneAccountId)
        if (!editor.commit()) {
            editor.apply()
        }
    }

    private fun removeFromTrustedInternal(cleanNumber: String, canonicalKey: String): Boolean {
        val currentList = _trustedNumbers.value.toMutableList()
        val removed = currentList.removeAll {
            (canonicalKey.isNotBlank() && it.canonicalKey == canonicalKey) || it.number == cleanNumber
        }
        if (removed) {
            saveTrustedNumbers(currentList)
            _trustedNumbers.value = currentList
        }
        if (canonicalKey.isNotBlank()) {
            dbHelper?.deleteTrusted(canonicalKey)
        }
        return removed
    }

    private fun deleteLocalReputationInternal(canonicalKey: String) {
        reputationCache.invalidate(canonicalKey)
        synchronized(localReputationFallback) { localReputationFallback.remove(canonicalKey) }
        dbHelper?.deleteReputation(canonicalKey)
    }

    private fun matchesBlockedEntry(
        item: BlockedNumberItem,
        rawClean: String,
        digitsOnly: String,
        canonicalKey: String
    ): Boolean {
        if (item.number == rawClean) return true
        val itemCanonical = item.canonicalKey.ifBlank { PhoneNumberNormalizer.normalize(item.number).canonicalKey }
        if (canonicalKey.isNotBlank() && itemCanonical.isNotBlank()) {
            return PhoneNumberNormalizer.areCanonicalKeysEquivalent(itemCanonical, canonicalKey)
        }
        return digitsOnly.isNotBlank() && item.normalizedNumber == digitsOnly
    }

    private fun readSettings(): ScreeningSettings {
        val levelName = prefs.getString(KEY_PROTECTION_LEVEL, SpamProtectionLevel.BALANCED.name)
            ?: SpamProtectionLevel.BALANCED.name
        val level = runCatching { SpamProtectionLevel.valueOf(levelName) }
            .getOrDefault(SpamProtectionLevel.BALANCED)
        val prefixes = prefs.getString(KEY_SETTINGS_PREFIXES, null)
            ?.let { decodeStringListJson(it) }
            .orEmpty()
        return ScreeningSettings(
            enabled = prefs.getBoolean(KEY_SETTINGS_ENABLED, true),
            protectionLevel = level,
            blockPrivateNumbers = prefs.getBoolean(KEY_SETTINGS_PRIVATE, true),
            blockUnknownNumbers = prefs.getBoolean(KEY_SETTINGS_UNKNOWN, false),
            silenceUnknownNumbers = prefs.getBoolean(KEY_SETTINGS_SILENCE_UNKNOWN, false),
            allowContacts = prefs.getBoolean(KEY_SETTINGS_ALLOW_CONTACTS, true),
            allowImportantNumbers = prefs.getBoolean(KEY_SETTINGS_ALLOW_IMPORTANT, true),
            silenceInsteadOfReject = prefs.getBoolean(KEY_SETTINGS_SILENCE, false),
            showBlockedCallNotifications = prefs.getBoolean(KEY_SETTINGS_BLOCKED_NOTIF, false),
            keepBlockedCallHistory = prefs.getBoolean(KEY_SETTINGS_KEEP_HISTORY, true),
            blockedPrefixes = prefixes,
            remoteReputationEnabled = prefs.getBoolean(KEY_SETTINGS_REMOTE_REP, false)
        )
    }

    private fun readBlockedNumbers(): List<BlockedNumberItem> {
        val jsonStr = prefs.getString(KEY_BLOCKED_JSON, null) ?: return emptyList()
        return runCatching {
            decodeObjectListJson(jsonStr).mapNotNull { obj ->
                val number = obj["number"] ?: return@mapNotNull null
                val norm = obj["normalized"] ?: return@mapNotNull null
                val canonical = obj["canonical"]?.takeIf { it.isNotBlank() }
                    ?: PhoneNumberNormalizer.normalize(number).canonicalKey.ifBlank { norm }
                BlockedNumberItem(
                    id = obj["id"]?.toLongOrNull() ?: System.currentTimeMillis(),
                    number = number,
                    normalizedNumber = norm,
                    reason = obj["reason"],
                    addedTimestamp = obj["timestamp"]?.toLongOrNull() ?: System.currentTimeMillis(),
                    canonicalKey = canonical
                )
            }
        }.onFailure { e ->
            Log.e(TAG, "Error deserializing blocked numbers", e)
        }.getOrDefault(emptyList())
    }

    private fun saveBlockedNumbers(items: List<BlockedNumberItem>) {
        val json = encodeObjectListJson(
            items.map { item ->
                linkedMapOf<String, Any?>(
                    "id" to item.id,
                    "number" to item.number,
                    "normalized" to item.normalizedNumber,
                    "canonical" to item.canonicalKey,
                    "reason" to item.reason,
                    "timestamp" to item.addedTimestamp
                )
            }
        )
        val editor = prefs.edit().putString(KEY_BLOCKED_JSON, json)
        if (!editor.commit()) {
            editor.apply()
        }
    }

    private fun readTrustedNumbers(): List<TrustedNumberItem> {
        val jsonStr = prefs.getString(KEY_TRUSTED_JSON, null) ?: return emptyList()
        return runCatching {
            decodeObjectListJson(jsonStr).mapNotNull { obj ->
                val number = obj["number"] ?: return@mapNotNull null
                val canonical = obj["canonical"] ?: return@mapNotNull null
                TrustedNumberItem(
                    id = obj["id"]?.toLongOrNull() ?: System.currentTimeMillis(),
                    number = number,
                    canonicalKey = canonical,
                    label = obj["label"],
                    addedTimestamp = obj["timestamp"]?.toLongOrNull() ?: System.currentTimeMillis()
                )
            }
        }.onFailure { e ->
            Log.e(TAG, "Error deserializing trusted numbers", e)
        }.getOrDefault(emptyList())
    }

    private fun saveTrustedNumbers(items: List<TrustedNumberItem>) {
        val json = encodeObjectListJson(
            items.map { item ->
                linkedMapOf<String, Any?>(
                    "id" to item.id,
                    "number" to item.number,
                    "canonical" to item.canonicalKey,
                    "label" to item.label,
                    "timestamp" to item.addedTimestamp
                )
            }
        )
        val editor = prefs.edit().putString(KEY_TRUSTED_JSON, json)
        if (!editor.commit()) {
            editor.apply()
        }
    }

    private fun readScreeningLogs(): List<ScreeningLogEntry> {
        val jsonStr = prefs.getString(KEY_LOGS_JSON, null) ?: return emptyList()
        return runCatching {
            decodeObjectListJson(jsonStr).mapNotNull { obj ->
                val id = obj["id"] ?: return@mapNotNull null
                val number = obj["number"] ?: return@mapNotNull null
                val ts = obj["timestamp"]?.toLongOrNull() ?: return@mapNotNull null
                val action = runCatching { ScreeningAction.valueOf(obj["action"].orEmpty()) }
                    .getOrDefault(ScreeningAction.ALLOW)
                val reason = runCatching { ScreeningReason.valueOf(obj["reason"].orEmpty()) }
                    .getOrDefault(ScreeningReason.NOT_BLOCKED)
                val outcome = runCatching {
                    ScreeningOutcome.valueOf(obj["outcome"].orEmpty())
                }.getOrElse {
                    when (action) {
                        ScreeningAction.ALLOW -> ScreeningOutcome.ALLOW
                        ScreeningAction.SILENCE -> ScreeningOutcome.SILENCE
                        ScreeningAction.REJECT -> ScreeningOutcome.BLOCK
                    }
                }
                val classification = runCatching {
                    SpamClassification.valueOf(obj["classification"].orEmpty())
                }.getOrDefault(SpamClassification.UNKNOWN)
                ScreeningLogEntry(
                    id = id,
                    number = number,
                    timestamp = ts,
                    action = action,
                    reason = reason,
                    details = obj["details"].orEmpty(),
                    outcome = outcome,
                    classification = classification,
                    callerName = obj["callerName"],
                    canonicalKey = obj["canonicalKey"].orEmpty()
                )
            }
        }.onFailure { e ->
            Log.e(TAG, "Error deserializing screening logs", e)
        }.getOrDefault(emptyList())
    }

    private fun saveScreeningLogs(logs: List<ScreeningLogEntry>) {
        val json = encodeObjectListJson(
            logs.map { log ->
                linkedMapOf<String, Any?>(
                    "id" to log.id,
                    "number" to log.number,
                    "timestamp" to log.timestamp,
                    "action" to log.action.name,
                    "reason" to log.reason.name,
                    "details" to log.details,
                    "outcome" to log.outcome.name,
                    "classification" to log.classification.name,
                    "callerName" to log.callerName,
                    "canonicalKey" to log.canonicalKey.takeIf { it.isNotBlank() }
                )
            }
        )
        val editor = prefs.edit().putString(KEY_LOGS_JSON, json)
        if (!editor.commit()) {
            editor.apply()
        }
    }

    private fun encodeStringListJson(values: List<String>): String = buildString {
        append('[')
        values.forEachIndexed { idx, value ->
            if (idx > 0) append(',')
            appendJsonString(value)
        }
        append(']')
    }

    private fun encodeObjectListJson(objects: List<Map<String, Any?>>): String = buildString {
        append('[')
        objects.forEachIndexed { objIdx, map ->
            if (objIdx > 0) append(',')
            append('{')
            var firstField = true
            for ((k, v) in map) {
                if (v == null) continue
                if (!firstField) append(',')
                firstField = false
                appendJsonString(k)
                append(':')
                when (v) {
                    is Number, is Boolean -> append(v.toString())
                    else -> appendJsonString(v.toString())
                }
            }
            append('}')
        }
        append(']')
    }

    private fun StringBuilder.appendJsonString(raw: String) {
        append('"')
        for (ch in raw) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
        append('"')
    }

    private fun decodeStringListJson(json: String): List<String> {
        val result = mutableListOf<String>()
        val parser = JsonReader(json)
        if (!parser.expect('[')) return result
        while (parser.hasNext() && parser.peek() != ']') {
            parser.readString()?.takeIf { it.isNotBlank() }?.let { result.add(it) }
            parser.consumeIf(',')
        }
        return result
    }

    private fun decodeObjectListJson(json: String): List<Map<String, String>> {
        val result = mutableListOf<Map<String, String>>()
        val parser = JsonReader(json)
        if (!parser.expect('[')) return result
        while (parser.hasNext() && parser.peek() != ']') {
            if (!parser.expect('{')) break
            val obj = LinkedHashMap<String, String>()
            while (parser.hasNext() && parser.peek() != '}') {
                val key = parser.readString() ?: break
                if (!parser.expect(':')) break
                val value = parser.readScalarAsString()
                if (value != null) {
                    obj[key] = value
                }
                parser.consumeIf(',')
            }
            parser.expect('}')
            result.add(obj)
            parser.consumeIf(',')
        }
        return result
    }

    private class JsonReader(private val input: String) {
        private var pos = 0

        fun hasNext(): Boolean {
            skipWhitespace()
            return pos < input.length
        }

        fun peek(): Char? {
            skipWhitespace()
            return input.getOrNull(pos)
        }

        fun expect(expected: Char): Boolean {
            skipWhitespace()
            if (input.getOrNull(pos) == expected) {
                pos++
                return true
            }
            return false
        }

        fun consumeIf(expected: Char) {
            skipWhitespace()
            if (input.getOrNull(pos) == expected) pos++
        }

        fun readString(): String? {
            skipWhitespace()
            if (input.getOrNull(pos) != '"') return null
            pos++
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> if (pos < input.length) {
                        val esc = input[pos++]
                        when (esc) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> if (pos + 4 <= input.length) {
                                val hex = input.substring(pos, pos + 4)
                                hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return sb.toString()
        }

        fun readScalarAsString(): String? {
            skipWhitespace()
            val ch = input.getOrNull(pos) ?: return null
            if (ch == '"') return readString()
            val start = pos
            while (pos < input.length && input[pos] !in charArrayOf(',', '}', ']')) {
                pos++
            }
            val token = input.substring(start, pos).trim()
            return if (token == "null" || token.isEmpty()) null else token
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }
    }
}
