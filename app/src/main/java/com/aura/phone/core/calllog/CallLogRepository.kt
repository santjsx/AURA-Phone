package com.aura.phone.core.calllog

import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.provider.CallLog
import android.util.Log
import androidx.core.content.ContextCompat
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallGroup
import com.aura.phone.core.model.CallLogFilter
import com.aura.phone.core.model.CallRecord
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

interface CallLogFastCache {
    fun peekCallLogs(filter: CallLogFilter = CallLogFilter.ALL, groupSubsequent: Boolean = true): List<CallGroup>
    fun refreshCallLogs()
    fun warmCache()
}

interface CallLogRepository {
    fun getCallLogs(filter: CallLogFilter = CallLogFilter.ALL): Flow<List<CallGroup>>
    fun getCallLogs(filter: CallLogFilter, groupSubsequent: Boolean): Flow<List<CallGroup>> =
        getCallLogs(filter)
    suspend fun deleteCall(callId: Long): Boolean
    suspend fun deleteCalls(callIds: List<Long>): Boolean
    suspend fun getCallsForNumbers(numbers: List<String>): List<CallRecord> = emptyList()
}

class SystemCallLogRepository(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val timeProvider: () -> Long = { System.currentTimeMillis() }
) : CallLogRepository, CallLogFastCache {

    companion object {
        private const val TAG = "AuraCallLogRepo"
        private const val FAST_INITIAL_BATCH_SIZE = 80
        private const val MAX_DISK_CACHE_GROUPS = 120
        private const val OBSERVER_COALESCE_MS = 80L
        private const val SNAPSHOT_FILE_PREFIX = "line_calllog_snapshot_v1_"

        private val PROJECTION = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.NUMBER,
            CallLog.Calls.NUMBER_PRESENTATION,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION,
            CallLog.Calls.TYPE,
            CallLog.Calls.PHONE_ACCOUNT_ID,
            CallLog.Calls.GEOCODED_LOCATION
        )
    }

    private data class CacheKey(
        val filter: CallLogFilter,
        val groupSubsequent: Boolean
    )

    private data class PhoneMatchKey(
        val raw: String,
        val digits: String,
        val suffix10: String?,
        val trimmedDigits: String
    ) {
        fun matches(other: PhoneMatchKey): Boolean {
            if (raw.isBlank() || other.raw.isBlank()) return false
            if (raw == other.raw) return true
            if (digits.isEmpty() || other.digits.isEmpty()) return false
            if (digits == other.digits) return true
            if (suffix10 != null && other.suffix10 != null) {
                return suffix10 == other.suffix10
            }
            return trimmedDigits == other.trimmedDigits && trimmedDigits.isNotEmpty()
        }

        companion object {
            fun from(number: String): PhoneMatchKey {
                val digits = if (number.isEmpty()) "" else number.filter(Char::isDigit)
                val suffix10 = if (digits.length >= 10) digits.takeLast(10) else null
                val trimmed = if (digits.isNotEmpty() && suffix10 == null) digits.trimStart('0') else ""
                return PhoneMatchKey(raw = number, digits = digits, suffix10 = suffix10, trimmedDigits = trimmed)
            }
        }
    }

    private class CallDateClassifier(
        private val referenceNowMillis: Long,
        private val locale: Locale = Locale.getDefault(),
        private val timeZone: TimeZone = TimeZone.getDefault()
    ) {
        private val cal = Calendar.getInstance(timeZone, locale)
        private val dayLabelCache = HashMap<Int, String>(32)
        private var weekdayFormat: SimpleDateFormat? = null
        private var sameYearFormat: SimpleDateFormat? = null
        private var diffYearFormat: SimpleDateFormat? = null

        private val nowYear: Int
        private val nowDayOfYear: Int
        private val yesterdayYear: Int
        private val yesterdayDayOfYear: Int
        private val minSixDaysAgoMillis: Long

        init {
            cal.timeInMillis = referenceNowMillis
            nowYear = cal.get(Calendar.YEAR)
            nowDayOfYear = cal.get(Calendar.DAY_OF_YEAR)
            cal.add(Calendar.DAY_OF_YEAR, -1)
            yesterdayYear = cal.get(Calendar.YEAR)
            yesterdayDayOfYear = cal.get(Calendar.DAY_OF_YEAR)
            minSixDaysAgoMillis = referenceNowMillis - 6L * 86_400_000L
        }

        fun dayBucket(timestampMillis: Long): Int {
            cal.timeInMillis = timestampMillis
            return (cal.get(Calendar.YEAR) shl 9) or cal.get(Calendar.DAY_OF_YEAR)
        }

        fun formatHeader(timestampMillis: Long): String {
            val safeTime = if (timestampMillis <= 0L) referenceNowMillis else timestampMillis
            cal.timeInMillis = safeTime
            val year = cal.get(Calendar.YEAR)
            val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
            val bucket = (year shl 9) or dayOfYear
            dayLabelCache[bucket]?.let { return it }

            val label = when {
                year == nowYear && dayOfYear == nowDayOfYear -> "Today"
                year == yesterdayYear && dayOfYear == yesterdayDayOfYear -> "Yesterday"
                else -> {
                    val daysDiff = ((referenceNowMillis - safeTime) / 86_400_000L).toInt()
                    if (daysDiff in 2..6 && referenceNowMillis >= safeTime && safeTime >= minSixDaysAgoMillis) {
                        val fmt = weekdayFormat ?: SimpleDateFormat("EEEE", locale).apply {
                            timeZone = this@CallDateClassifier.timeZone
                        }.also { weekdayFormat = it }
                        fmt.format(Date(safeTime))
                    } else if (year == nowYear) {
                        val fmt = sameYearFormat ?: SimpleDateFormat("MMMM d", locale).apply {
                            timeZone = this@CallDateClassifier.timeZone
                        }.also { sameYearFormat = it }
                        fmt.format(Date(safeTime))
                    } else {
                        val fmt = diffYearFormat ?: SimpleDateFormat("MMMM d, yyyy", locale).apply {
                            timeZone = this@CallDateClassifier.timeZone
                        }.also { diffYearFormat = it }
                        fmt.format(Date(safeTime))
                    }
                }
            }
            dayLabelCache[bucket] = label
            return label
        }
    }

    private val repoScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val stateLock = Any()
    private val flowMap = HashMap<CacheKey, MutableStateFlow<List<CallGroup>>>()
    private val refreshJobs = HashMap<CacheKey, Job>()
    private val initializedKeys = HashSet<CacheKey>()
    private val fullSyncCompletedKeys = HashSet<CacheKey>()
    private var debouncedObserverJob: Job? = null
    @Volatile private var observerRegistered = false
    internal var callLogContentUriProvider: () -> Uri? = { CallLog.Calls.CONTENT_URI }

    private val callLogObserver = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean) {
            scheduleDebouncedRefreshAll()
        }
    }

    private fun hasReadCallLogPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_CALL_LOG
        ) == PackageManager.PERMISSION_GRANTED

    private fun ensureObserverRegistered() {
        if (!hasReadCallLogPermission()) {
            clearCachesOnPermissionRevoked()
            return
        }
        if (observerRegistered) return
        val contentUri = callLogContentUriProvider() ?: return
        synchronized(stateLock) {
            if (observerRegistered) return
            val registered = try {
                context.contentResolver?.registerContentObserver(
                    contentUri,
                    true,
                    callLogObserver
                )
                true
            } catch (e: Exception) {
                Log.w(TAG, "Error registering CallLog ContentObserver", e)
                false
            }
            observerRegistered = registered
        }
    }

    private fun clearCachesOnPermissionRevoked() {
        synchronized(stateLock) {
            if (observerRegistered) {
                runCatching { context.contentResolver?.unregisterContentObserver(callLogObserver) }
                observerRegistered = false
            }
            debouncedObserverJob?.cancel()
            refreshJobs.values.forEach { it.cancel() }
            refreshJobs.clear()
            initializedKeys.clear()
            fullSyncCompletedKeys.clear()
            flowMap.values.forEach { it.value = emptyList() }
        }
        deleteDiskSnapshots()
    }

    private fun scheduleDebouncedRefreshAll() {
        synchronized(stateLock) {
            debouncedObserverJob?.cancel()
            debouncedObserverJob = repoScope.launch {
                delay(OBSERVER_COALESCE_MS)
                refreshAllActiveKeys(force = true)
            }
        }
    }

    override fun peekCallLogs(filter: CallLogFilter, groupSubsequent: Boolean): List<CallGroup> {
        if (!hasReadCallLogPermission()) {
            clearCachesOnPermissionRevoked()
            return emptyList()
        }
        return synchronized(stateLock) {
            flowMap[CacheKey(filter, groupSubsequent)]?.value.orEmpty()
        }
    }

    override fun warmCache() {
        if (!hasReadCallLogPermission()) {
            clearCachesOnPermissionRevoked()
            return
        }
        ensureObserverRegistered()
        repoScope.launch {
            val defaultKey = CacheKey(CallLogFilter.ALL, true)
            getOrCreateFlow(defaultKey)
            loadSnapshotIfNeeded(defaultKey)
            launchRefresh(defaultKey, allowTwoPhase = true)
        }
    }

    override fun refreshCallLogs() {
        if (!hasReadCallLogPermission()) {
            clearCachesOnPermissionRevoked()
            return
        }
        ensureObserverRegistered()
        refreshAllActiveKeys(force = true)
    }

    private fun refreshAllActiveKeys(force: Boolean) {
        val keys = synchronized(stateLock) {
            if (flowMap.isEmpty()) listOf(CacheKey(CallLogFilter.ALL, true)) else flowMap.keys.toList()
        }
        for (key in keys) {
            if (force) {
                launchRefresh(key, allowTwoPhase = false)
            } else {
                ensureKeyLoaded(key)
            }
        }
    }

    private fun getOrCreateFlow(key: CacheKey): MutableStateFlow<List<CallGroup>> =
        synchronized(stateLock) {
            flowMap.getOrPut(key) { MutableStateFlow(emptyList()) }
        }

    private fun ensureKeyLoaded(key: CacheKey) {
        val shouldStart = synchronized(stateLock) {
            initializedKeys.add(key)
        }
        if (shouldStart) {
            launchRefresh(key, allowTwoPhase = true)
        }
    }

    private fun launchRefresh(key: CacheKey, allowTwoPhase: Boolean) {
        synchronized(stateLock) {
            refreshJobs[key]?.cancel()
            refreshJobs[key] = repoScope.launch {
                val flow = getOrCreateFlow(key)
                if (!hasReadCallLogPermission()) {
                    clearCachesOnPermissionRevoked()
                    return@launch
                }

                // Step 0: Warm disk snapshot immediately on cold start if memory flow is still empty
                if (flow.value.isEmpty()) {
                    loadSnapshotIfNeeded(key)
                }

                val hasCompletedBefore = synchronized(stateLock) { key in fullSyncCompletedKeys }
                if (allowTwoPhase && !hasCompletedBefore) {
                    val fastResult = queryCallRecords(key.filter, limit = FAST_INITIAL_BATCH_SIZE)
                    if (!fastResult.querySucceeded) return@launch
                    val fastGroups = groupCallRecords(fastResult.records, key.groupSubsequent)
                    if (fastResult.records.size < FAST_INITIAL_BATCH_SIZE) {
                        // Entire call log fits inside the fast batch — no second query needed
                        flow.value = fastGroups
                        synchronized(stateLock) { fullSyncCompletedKeys.add(key) }
                        saveDiskSnapshot(key, fastGroups)
                        return@launch
                    } else if (fastGroups.isNotEmpty() && flow.value.isEmpty()) {
                        flow.value = fastGroups
                    }
                }

                val fullResult = queryCallRecords(key.filter, limit = null)
                if (!fullResult.querySucceeded) return@launch
                val fullGroups = groupCallRecords(fullResult.records, key.groupSubsequent)
                flow.value = fullGroups
                synchronized(stateLock) { fullSyncCompletedKeys.add(key) }
                saveDiskSnapshot(key, fullGroups)
            }
        }
    }

    override fun getCallLogs(filter: CallLogFilter): Flow<List<CallGroup>> =
        getCallLogs(filter, groupSubsequent = true)

    override fun getCallLogs(filter: CallLogFilter, groupSubsequent: Boolean): Flow<List<CallGroup>> {
        val key = CacheKey(filter, groupSubsequent)
        val flow = getOrCreateFlow(key)
        ensureObserverRegistered()
        if (hasReadCallLogPermission()) {
            ensureKeyLoaded(key)
        }
        return flow.asStateFlow()
    }

    private data class QueryBatchResult(
        val records: List<CallRecord>,
        val querySucceeded: Boolean
    )

    private fun queryCallRecords(filter: CallLogFilter, limit: Int?): QueryBatchResult {
        if (!hasReadCallLogPermission()) {
            Log.w(TAG, "READ_CALL_LOG permission not granted")
            return QueryBatchResult(emptyList(), querySucceeded = false)
        }

        val rawRecords = ArrayList<CallRecord>(limit ?: 128)
        val selection = when (filter) {
            CallLogFilter.ALL -> null
            CallLogFilter.MISSED -> "${CallLog.Calls.TYPE} = ${CallLog.Calls.MISSED_TYPE}"
            CallLogFilter.INCOMING -> "${CallLog.Calls.TYPE} = ${CallLog.Calls.INCOMING_TYPE}"
            CallLogFilter.OUTGOING -> "${CallLog.Calls.TYPE} = ${CallLog.Calls.OUTGOING_TYPE}"
        }

        val sortOrder = "${CallLog.Calls.DATE} DESC, ${CallLog.Calls._ID} DESC"
        val baseUri = callLogContentUriProvider()
            ?: return QueryBatchResult(emptyList(), querySucceeded = false)
        val targetUri: Uri = if (limit != null && limit > 0) {
            runCatching {
                baseUri.buildUpon()
                    ?.appendQueryParameter(CallLog.Calls.LIMIT_PARAM_KEY, limit.toString())
                    ?.build()
            }.getOrNull() ?: baseUri
        } else {
            baseUri
        }

        try {
            val cursor = try {
                context.contentResolver?.query(targetUri, PROJECTION, selection, null, sortOrder)
            } catch (e: IllegalArgumentException) {
                if (targetUri != baseUri) {
                    context.contentResolver?.query(baseUri, PROJECTION, selection, null, sortOrder)
                } else {
                    throw e
                }
            }
            if (cursor == null) {
                return QueryBatchResult(emptyList(), querySucceeded = false)
            }
            cursor.use { c ->
                val idIdx = c.getColumnIndex(CallLog.Calls._ID)
                val presentationIdx = c.getColumnIndex(CallLog.Calls.NUMBER_PRESENTATION)
                val numberIdx = c.getColumnIndex(CallLog.Calls.NUMBER)
                val nameIdx = c.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val dateIdx = c.getColumnIndex(CallLog.Calls.DATE)
                val durationIdx = c.getColumnIndex(CallLog.Calls.DURATION)
                val typeIdx = c.getColumnIndex(CallLog.Calls.TYPE)
                val accountIdx = c.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID)
                val locationIdx = c.getColumnIndex(CallLog.Calls.GEOCODED_LOCATION)

                while (c.moveToNext()) {
                    if (limit != null && rawRecords.size >= limit) break
                    val id = if (idIdx != -1) c.getLong(idIdx) else 0L
                    val presentation = if (presentationIdx != -1) c.getInt(presentationIdx) else CallLog.Calls.PRESENTATION_ALLOWED
                    val allowed = presentation == CallLog.Calls.PRESENTATION_ALLOWED
                    val number = if (allowed && numberIdx != -1) c.getString(numberIdx) ?: "" else ""
                    val cachedName = when {
                        !allowed -> if (presentation == CallLog.Calls.PRESENTATION_RESTRICTED) "Private number" else "Unknown caller"
                        nameIdx != -1 -> c.getString(nameIdx)
                        else -> null
                    }
                    val date = if (dateIdx != -1) c.getLong(dateIdx) else 0L
                    val duration = if (durationIdx != -1) c.getLong(durationIdx) else 0L
                    val type = if (typeIdx != -1) c.getInt(typeIdx) else CallLog.Calls.INCOMING_TYPE
                    val accountId = if (accountIdx != -1) c.getString(accountIdx) else null
                    val location = if (locationIdx != -1) c.getString(locationIdx) else null

                    rawRecords.add(
                        CallRecord(
                            id = id,
                            number = number,
                            cachedName = cachedName,
                            timestampMillis = date,
                            durationSeconds = duration,
                            direction = CallDirection.fromCallLogType(type),
                            simAccountId = accountId,
                            geocodedLocation = location
                        )
                    )
                }
            }
            return QueryBatchResult(rawRecords, querySucceeded = true)
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException querying CallLog", e)
            return QueryBatchResult(emptyList(), querySucceeded = false)
        } catch (e: Exception) {
            Log.e(TAG, "Error querying CallLog", e)
            return QueryBatchResult(emptyList(), querySucceeded = false)
        }
    }

    /**
     * Group consecutive repeated calls from the same normalized number/day (REC-02)
     * when [groupSubsequent] is enabled, or emit each call separately otherwise.
     */
    internal fun groupCallRecords(
        records: List<CallRecord>,
        groupSubsequent: Boolean = true
    ): List<CallGroup> {
        if (records.isEmpty()) return emptyList()

        val classifier = CallDateClassifier(referenceNowMillis = timeProvider())

        if (!groupSubsequent) {
            val out = ArrayList<CallGroup>(records.size)
            for (record in records) {
                out.add(
                    CallGroup(
                        primaryId = record.id,
                        number = record.number,
                        displayName = record.displayName,
                        latestTimestampMillis = record.timestampMillis,
                        direction = record.direction,
                        simAccountId = record.simAccountId,
                        records = listOf(record),
                        dateGroup = classifier.formatHeader(record.timestampMillis)
                    )
                )
            }
            return out
        }

        val groups = ArrayList<CallGroup>(records.size)
        var currentGroupRecords = ArrayList<CallRecord>(4)
        var prevDayBucket = 0
        var prevMatchKey: PhoneMatchKey? = null

        fun flushGroup() {
            if (currentGroupRecords.isNotEmpty()) {
                val latest = currentGroupRecords.first()
                groups.add(
                    CallGroup(
                        primaryId = latest.id,
                        number = latest.number,
                        displayName = latest.displayName,
                        latestTimestampMillis = latest.timestampMillis,
                        direction = latest.direction,
                        simAccountId = latest.simAccountId,
                        records = currentGroupRecords,
                        dateGroup = classifier.formatHeader(latest.timestampMillis)
                    )
                )
                currentGroupRecords = ArrayList(4)
            }
        }

        for (record in records) {
            val dayBucket = classifier.dayBucket(record.timestampMillis)
            val matchKey = PhoneMatchKey.from(record.number)
            if (currentGroupRecords.isEmpty()) {
                currentGroupRecords.add(record)
                prevDayBucket = dayBucket
                prevMatchKey = matchKey
            } else {
                val isSameDay = dayBucket == prevDayBucket
                val isSameNumber = isSameDay && prevMatchKey != null && prevMatchKey.matches(matchKey)

                if (isSameNumber) {
                    currentGroupRecords.add(record)
                } else {
                    flushGroup()
                    currentGroupRecords.add(record)
                    prevDayBucket = dayBucket
                    prevMatchKey = matchKey
                }
            }
        }
        flushGroup()

        return groups
    }

    private fun snapshotFileFor(key: CacheKey): File? {
        val dir = runCatching { context.cacheDir }.getOrNull() ?: return null
        if (!dir.isDirectory && !dir.mkdirs()) return null
        return File(dir, "$SNAPSHOT_FILE_PREFIX${key.filter.name.lowercase()}_${key.groupSubsequent}.json")
    }

    private fun deleteDiskSnapshots() {
        runCatching {
            val dir = context.cacheDir ?: return
            if (!dir.isDirectory) return
            dir.listFiles()?.forEach { file ->
                if (file.name.startsWith(SNAPSHOT_FILE_PREFIX)) {
                    file.delete()
                }
            }
        }
    }

    private fun loadSnapshotIfNeeded(key: CacheKey) {
        if (!hasReadCallLogPermission()) return
        val file = snapshotFileFor(key) ?: return
        if (!file.exists() || !file.isFile || file.length() <= 0L) return
        val loaded = runCatching {
            val raw = file.readText()
            val arr = CallLogBackupService.PureJsonParser(raw).parseValue() as? List<*> ?: return@runCatching emptyList()
            val classifier = CallDateClassifier(referenceNowMillis = timeProvider())
            val out = ArrayList<CallGroup>(arr.size)
            for (item in arr) {
                val obj = item as? Map<*, *> ?: continue
                val recList = obj["records"] as? List<*> ?: emptyList<Any?>()
                val recs = ArrayList<CallRecord>(recList.size)
                for (rItem in recList) {
                    val rObj = rItem as? Map<*, *> ?: continue
                    val id = (rObj["id"] as? Number)?.toLong() ?: continue
                    val ts = (rObj["ts"] as? Number)?.toLong() ?: 0L
                    val dirName = (rObj["dir"] as? String) ?: CallDirection.INCOMING.name
                    val direction = runCatching { CallDirection.valueOf(dirName) }.getOrDefault(CallDirection.INCOMING)
                    recs.add(
                        CallRecord(
                            id = id,
                            number = (rObj["number"] as? String).orEmpty(),
                            cachedName = (rObj["cachedName"] as? String)?.takeIf { it.isNotEmpty() },
                            timestampMillis = ts,
                            durationSeconds = (rObj["dur"] as? Number)?.toLong() ?: 0L,
                            direction = direction,
                            simAccountId = (rObj["sim"] as? String)?.takeIf { it.isNotEmpty() },
                            geocodedLocation = null
                        )
                    )
                }
                val primaryId = (obj["primaryId"] as? Number)?.toLong() ?: continue
                val latestTs = (obj["ts"] as? Number)?.toLong() ?: 0L
                val gDirName = (obj["dir"] as? String) ?: CallDirection.INCOMING.name
                val gDirection = runCatching { CallDirection.valueOf(gDirName) }.getOrDefault(CallDirection.INCOMING)
                out.add(
                    CallGroup(
                        primaryId = primaryId,
                        number = (obj["number"] as? String).orEmpty(),
                        displayName = (obj["displayName"] as? String).orEmpty(),
                        latestTimestampMillis = latestTs,
                        direction = gDirection,
                        simAccountId = (obj["sim"] as? String)?.takeIf { it.isNotEmpty() },
                        records = recs,
                        dateGroup = classifier.formatHeader(latestTs)
                    )
                )
            }
            out
        }.getOrNull() ?: return

        if (loaded.isNotEmpty()) {
            val flow = getOrCreateFlow(key)
            if (flow.value.isEmpty()) {
                flow.value = loaded
            }
        }
    }

    private fun saveDiskSnapshot(key: CacheKey, groups: List<CallGroup>) {
        if (!hasReadCallLogPermission()) {
            deleteDiskSnapshots()
            return
        }
        val file = snapshotFileFor(key) ?: return
        runCatching {
            val top = groups.take(MAX_DISK_CACHE_GROUPS)
            val sb = StringBuilder(top.size * 180)
            sb.append('[')
            top.forEachIndexed { idx, g ->
                if (idx > 0) sb.append(',')
                sb.append('{')
                sb.append("\"primaryId\":").append(g.primaryId)
                sb.append(",\"number\":\"").append(CallLogBackupService.escapeJson(g.number)).append('"')
                sb.append(",\"displayName\":\"").append(CallLogBackupService.escapeJson(g.displayName)).append('"')
                sb.append(",\"ts\":").append(g.latestTimestampMillis)
                sb.append(",\"dir\":\"").append(g.direction.name).append('"')
                if (!g.simAccountId.isNullOrBlank()) {
                    sb.append(",\"sim\":\"").append(CallLogBackupService.escapeJson(g.simAccountId)).append('"')
                }
                sb.append(",\"records\":[")
                val recs = g.records.take(16)
                recs.forEachIndexed { rIdx, r ->
                    if (rIdx > 0) sb.append(',')
                    sb.append('{')
                    sb.append("\"id\":").append(r.id)
                    sb.append(",\"number\":\"").append(CallLogBackupService.escapeJson(r.number)).append('"')
                    if (!r.cachedName.isNullOrBlank()) {
                        sb.append(",\"cachedName\":\"").append(CallLogBackupService.escapeJson(r.cachedName)).append('"')
                    }
                    sb.append(",\"ts\":").append(r.timestampMillis)
                    sb.append(",\"dur\":").append(r.durationSeconds)
                    sb.append(",\"dir\":\"").append(r.direction.name).append('"')
                    if (!r.simAccountId.isNullOrBlank()) {
                        sb.append(",\"sim\":\"").append(CallLogBackupService.escapeJson(r.simAccountId)).append('"')
                    }
                    sb.append('}')
                }
                sb.append("]}")
            }
            sb.append(']')
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(sb.toString())
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    internal fun areNumbersEquivalent(n1: String, n2: String): Boolean {
        if (n1.isBlank() || n2.isBlank()) return false
        if (n1 == n2) return true
        val d1 = n1.filter { it.isDigit() }
        val d2 = n2.filter { it.isDigit() }
        if (d1.isEmpty() || d2.isEmpty()) return false
        if (d1 == d2) return true
        // Only apply 10-digit suffix matching when both numbers include at least a full 10-digit subscriber+area number
        // so 7-digit local numbers never falsely merge with 10-digit numbers from different area/country codes.
        if (d1.length >= 10 && d2.length >= 10) {
            return d1.takeLast(10) == d2.takeLast(10)
        }
        return d1.trimStart('0') == d2.trimStart('0') && d1.trimStart('0').isNotEmpty()
    }

    internal fun isSameCalendarDay(t1: Long, t2: Long, timeZone: TimeZone = TimeZone.getDefault()): Boolean {
        val cal1 = Calendar.getInstance(timeZone).apply { timeInMillis = t1 }
        val cal2 = Calendar.getInstance(timeZone).apply { timeInMillis = t2 }
        return cal1.get(Calendar.YEAR) == cal2.get(Calendar.YEAR) &&
                cal1.get(Calendar.DAY_OF_YEAR) == cal2.get(Calendar.DAY_OF_YEAR)
    }

    internal fun formatCallDateHeader(
        timestampMillis: Long,
        referenceNowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val safeTime = if (timestampMillis <= 0L) referenceNowMillis else timestampMillis
        val nowCal = Calendar.getInstance(timeZone, locale).apply { timeInMillis = referenceNowMillis }
        val callCal = Calendar.getInstance(timeZone, locale).apply { timeInMillis = safeTime }

        // 1. Same calendar day (EC-412, EC-414)
        if (nowCal.get(Calendar.YEAR) == callCal.get(Calendar.YEAR) &&
            nowCal.get(Calendar.DAY_OF_YEAR) == callCal.get(Calendar.DAY_OF_YEAR)
        ) {
            return "Today"
        }

        // 2. Yesterday across day/year boundaries (e.g. Dec 31 -> Jan 1, leap years) (EC-412)
        val yesterdayCal = (nowCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, -1)
        }
        if (yesterdayCal.get(Calendar.YEAR) == callCal.get(Calendar.YEAR) &&
            yesterdayCal.get(Calendar.DAY_OF_YEAR) == callCal.get(Calendar.DAY_OF_YEAR)
        ) {
            return "Yesterday"
        }

        // 3. Relative weekday if within last 6 days
        val daysDiff = ((nowCal.timeInMillis - callCal.timeInMillis) / (1000 * 60 * 60 * 24)).toInt()
        if (daysDiff in 2..6 && nowCal.timeInMillis >= callCal.timeInMillis) {
            return SimpleDateFormat("EEEE", locale).format(Date(safeTime))
        }

        // 4. Same year vs different year
        return if (nowCal.get(Calendar.YEAR) == callCal.get(Calendar.YEAR)) {
            SimpleDateFormat("MMMM d", locale).format(Date(safeTime))
        } else {
            SimpleDateFormat("MMMM d, yyyy", locale).format(Date(safeTime))
        }
    }

    override suspend fun deleteCall(callId: Long): Boolean = withContext(Dispatchers.IO) {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.WRITE_CALL_LOG
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            Log.w(TAG, "WRITE_CALL_LOG permission not granted")
            return@withContext false
        }

        try {
            val uri = ContentUris.withAppendedId(CallLog.Calls.CONTENT_URI, callId)
            val deleted = context.contentResolver.delete(uri, null, null)
            if (deleted > 0) refreshAllActiveKeys(force = true)
            deleted > 0
        } catch (e: Exception) {
            Log.e(TAG, "Error deleting call log record $callId", e)
            false
        }
    }

    override suspend fun deleteCalls(callIds: List<Long>): Boolean = withContext(Dispatchers.IO) {
        if (callIds.isEmpty()) return@withContext true
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.WRITE_CALL_LOG
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) return@withContext false

        try {
            var totalDeleted = 0
            // Chunk deletions into groups of 500 to avoid SQLite variable limit (EC-083)
            for (chunk in callIds.chunked(500)) {
                val selection = "${CallLog.Calls._ID} IN (${chunk.joinToString(",")})"
                val count = context.contentResolver.delete(CallLog.Calls.CONTENT_URI, selection, null)
                totalDeleted += count
            }
            if (totalDeleted > 0) refreshAllActiveKeys(force = true)
            totalDeleted > 0
        } catch (e: Exception) {
            Log.e(TAG, "Error batch deleting call log records", e)
            false
        }
    }

    override suspend fun getCallsForNumbers(numbers: List<String>): List<CallRecord> = withContext(Dispatchers.IO) {
        if (numbers.isEmpty()) return@withContext emptyList()
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_CALL_LOG
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) return@withContext emptyList()

        // Clean-room 7-digit suffix SQLite pre-filter (zero full-table scan on large call logs)
        val suffixArgs = numbers.mapNotNull { candidate ->
            val digits = candidate.filter { it.isDigit() }
            if (digits.length >= 7) "%${digits.takeLast(7)}" else null
        }.distinct()
        val canPreFilter = suffixArgs.size == numbers.size && suffixArgs.size in 1..10
        val selection = if (canPreFilter) {
            suffixArgs.joinToString(separator = " OR ", prefix = "(", postfix = ")") {
                "${CallLog.Calls.NUMBER} LIKE ?"
            }
        } else {
            null
        }
        val selectionArgs = if (canPreFilter) suffixArgs.toTypedArray() else null

        val result = mutableListOf<CallRecord>()
        try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls._ID,
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.DATE,
                    CallLog.Calls.DURATION,
                    CallLog.Calls.TYPE,
                    CallLog.Calls.PHONE_ACCOUNT_ID,
                    CallLog.Calls.NUMBER_PRESENTATION
                ),
                selection,
                selectionArgs,
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(CallLog.Calls._ID)
                val numIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                val nameIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)
                val durIdx = cursor.getColumnIndex(CallLog.Calls.DURATION)
                val typeIdx = cursor.getColumnIndex(CallLog.Calls.TYPE)
                val accIdx = cursor.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID)
                val presIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER_PRESENTATION)

                while (cursor.moveToNext()) {
                    val number = if (numIdx != -1) cursor.getString(numIdx).orEmpty() else ""
                    if (number.isBlank() || numbers.none { candidate -> areNumbersEquivalent(candidate, number) }) {
                        continue
                    }
                    val presentation = if (presIdx != -1) cursor.getInt(presIdx) else CallLog.Calls.PRESENTATION_ALLOWED
                    if (presentation != CallLog.Calls.PRESENTATION_ALLOWED) continue

                    val callId = if (idIdx != -1) cursor.getLong(idIdx) else 0L
                    val rawName = if (nameIdx != -1) cursor.getString(nameIdx) else null
                    val timestamp = if (dateIdx != -1) cursor.getLong(dateIdx) else 0L
                    val duration = if (durIdx != -1) cursor.getLong(durIdx) else 0L
                    val callType = if (typeIdx != -1) cursor.getInt(typeIdx) else CallLog.Calls.INCOMING_TYPE
                    val simAcc = if (accIdx != -1) cursor.getString(accIdx) else null
                    val direction = CallDirection.fromCallLogType(callType)
                    result.add(
                        CallRecord(
                            id = callId,
                            number = number,
                            cachedName = rawName?.takeIf { it.isNotBlank() },
                            timestampMillis = timestamp,
                            durationSeconds = duration,
                            direction = direction,
                            simAccountId = simAcc
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying contact call history", e)
        }
        result
    }
}
