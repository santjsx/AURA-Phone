package com.aura.phone.core.calllog

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import android.util.Log
import androidx.core.content.ContextCompat
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class CallLogBackupEntry(
    val number: String,
    val cachedName: String,
    val timestampMillis: Long,
    val durationSeconds: Long,
    val direction: CallDirection
)

/**
 * Clean-room Call Log JSON backup and restore helper with duplicate suppression and batched inserts.
 */
object CallLogBackupService {
    private const val TAG = "AuraCallLogBackup"
    private const val MAX_JSON_BYTES = 5 * 1024 * 1024

    fun exportToJson(records: List<CallRecord>): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"format\": \"aura_call_log_v1\",\n")
        sb.append("  \"exportedAtMillis\": ").append(System.currentTimeMillis()).append(",\n")
        sb.append("  \"calls\": [\n")
        var wroteAny = false
        for (record in records) {
            if (record.number.isBlank()) continue
            if (wroteAny) sb.append(",\n")
            wroteAny = true
            sb.append("    {")
            sb.append("\"number\": \"").append(escapeJson(record.number)).append("\", ")
            sb.append("\"name\": \"").append(escapeJson(record.cachedName.orEmpty())).append("\", ")
            sb.append("\"timestampMillis\": ").append(record.timestampMillis).append(", ")
            sb.append("\"durationSeconds\": ").append(record.durationSeconds).append(", ")
            sb.append("\"direction\": \"").append(record.direction.name).append("\"")
            sb.append("}")
        }
        if (wroteAny) sb.append("\n")
        sb.append("  ]\n")
        sb.append("}")
        return sb.toString()
    }

    fun parseFromJson(jsonText: String): List<CallLogBackupEntry> {
        if (jsonText.isBlank() || jsonText.length > MAX_JSON_BYTES) return emptyList()
        return runCatching {
            val root = PureJsonParser(jsonText).parseValue() as? Map<*, *> ?: return@runCatching emptyList()
            val arr = root["calls"] as? List<*> ?: return@runCatching emptyList()
            buildList(arr.size) {
                for (item in arr) {
                    val obj = item as? Map<*, *> ?: continue
                    val number = (obj["number"] as? String)?.trim().orEmpty()
                    if (number.isEmpty()) continue
                    val ts = (obj["timestampMillis"] as? Number)?.toLong() ?: 0L
                    if (ts <= 0L) continue
                    val dur = ((obj["durationSeconds"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
                    val name = (obj["name"] as? String)?.trim().orEmpty()
                    val dirName = (obj["direction"] as? String) ?: CallDirection.INCOMING.name
                    val direction = runCatching { CallDirection.valueOf(dirName) }
                        .getOrDefault(CallDirection.INCOMING)
                    add(
                        CallLogBackupEntry(
                            number = number,
                            cachedName = name,
                            timestampMillis = ts,
                            durationSeconds = dur,
                            direction = direction
                        )
                    )
                }
            }
        }.getOrElse {
            Log.w(TAG, "Failed parsing CallLog backup JSON", it)
            emptyList()
        }
    }

    internal fun escapeJson(raw: String): String = buildString(raw.length + 8) {
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
    }

    internal class PureJsonParser(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end")
            return when (val ch = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected char $ch at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                if (pos >= src.length || src[pos] != ':') throw IllegalArgumentException("Expected ':' at $pos")
                pos++
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated object")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated array")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            if (pos >= src.length || src[pos] != '"') throw IllegalArgumentException("Expected '\"' at $pos")
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Invalid unicode escape")
                                sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseNumber(): Number {
            val start = pos
            while (pos < src.length && src[pos] in "0123456789-+.eE") pos++
            val token = src.substring(start, pos)
            return token.toLongOrNull() ?: token.toDouble()
        }

        private fun parseBoolean(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4
                true
            } else if (src.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                throw IllegalArgumentException("Invalid boolean at $pos")
            }
        }

        private fun parseNull(): Any? {
            if (src.startsWith("null", pos)) {
                pos += 4
                return null
            }
            throw IllegalArgumentException("Invalid literal at $pos")
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }

    suspend fun restoreEntries(context: Context, entries: List<CallLogBackupEntry>): Int =
        withContext(Dispatchers.IO) {
            if (entries.isEmpty()) return@withContext 0
            val hasWrite = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_CALL_LOG
            ) == PackageManager.PERMISSION_GRANTED
            val hasRead = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CALL_LOG
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasWrite) return@withContext 0

            val existingKeys = HashSet<String>()
            if (hasRead) {
                runCatching {
                    context.contentResolver.query(
                        CallLog.Calls.CONTENT_URI,
                        arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.TYPE),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        while (cursor.moveToNext()) {
                            val num = cursor.getString(0).orEmpty().filter { it.isDigit() }
                            val date = cursor.getLong(1)
                            val type = cursor.getInt(2)
                            existingKeys.add("$date|$num|$type")
                        }
                    }
                }
            }

            var insertedTotal = 0
            val toInsert = ArrayList<ContentValues>()
            for (entry in entries) {
                val androidType = when (entry.direction) {
                    CallDirection.INCOMING -> CallLog.Calls.INCOMING_TYPE
                    CallDirection.OUTGOING -> CallLog.Calls.OUTGOING_TYPE
                    CallDirection.MISSED -> CallLog.Calls.MISSED_TYPE
                    CallDirection.REJECTED -> CallLog.Calls.REJECTED_TYPE
                    CallDirection.BLOCKED -> CallLog.Calls.BLOCKED_TYPE
                }
                val key = "${entry.timestampMillis}|${entry.number.filter { it.isDigit() }}|$androidType"
                if (!existingKeys.add(key)) continue
                toInsert.add(
                    ContentValues().apply {
                        put(CallLog.Calls.NUMBER, entry.number)
                        if (entry.cachedName.isNotBlank()) {
                            put(CallLog.Calls.CACHED_NAME, entry.cachedName)
                        }
                        put(CallLog.Calls.DATE, entry.timestampMillis)
                        put(CallLog.Calls.DURATION, entry.durationSeconds)
                        put(CallLog.Calls.TYPE, androidType)
                        put(CallLog.Calls.NEW, 0)
                    }
                )
            }

            for (chunk in toInsert.chunked(200)) {
                runCatching {
                    insertedTotal += context.contentResolver.bulkInsert(
                        CallLog.Calls.CONTENT_URI,
                        chunk.toTypedArray()
                    )
                }.onFailure {
                    Log.w(TAG, "Chunk call log restore failed", it)
                }
            }
            insertedTotal
        }
}
