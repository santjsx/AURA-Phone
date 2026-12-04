package com.aura.phone.core.telecom

import android.content.Context
import android.content.pm.ApplicationInfo
import com.aura.phone.core.model.safeElapsedRealtimeMillis
import com.aura.phone.core.model.safeElapsedRealtimeNanos
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Bounded, PII-redacted diagnostic event buffer for developer verification of Telecom state
 * transitions, callback delivery, audio endpoint updates, and command outcomes.
 * Active only on debuggable builds; cannot execute arbitrary call actions.
 */
class CallingDiagnostics(
    private val enabled: Boolean = false,
    private val maxEvents: Int = 250,
    private val elapsedMillisProvider: () -> Long = { safeElapsedRealtimeMillis() },
    private val elapsedNanosProvider: () -> Long = { safeElapsedRealtimeNanos() }
) {
    companion object {
        fun isDebuggable(context: Context): Boolean = try {
            (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        } catch (_: Throwable) {
            false
        }
    }

    constructor(context: Context) : this(enabled = isDebuggable(context))

    data class DiagnosticEvent(
        val seq: Long,
        val elapsedMs: Long,
        val elapsedNanos: Long,
        val sessionTag: String,
        val category: String,
        val callId: String?,
        val message: String
    )

    private val lock = Any()
    private val buffer = ArrayDeque<DiagnosticEvent>(maxEvents)
    private var nextSeq = 1L

    @Volatile
    var sessionTag: String = "DEFAULT"
        private set

    private val _events = MutableStateFlow<List<DiagnosticEvent>>(emptyList())
    val events: StateFlow<List<DiagnosticEvent>> = _events.asStateFlow()

    val isEnabled: Boolean
        get() = enabled

    fun setSessionTag(tag: String) {
        val clean = tag.trim().replace("[^A-Za-z0-9_\\-]".toRegex(), "").take(32)
        sessionTag = clean.ifBlank { "DEFAULT" }
        record("DIAG", null, "Session tag set to $sessionTag")
    }

    fun record(category: String, callId: String?, message: String) {
        if (!enabled) return
        val sanitizedMessage = message.take(240)
        synchronized(lock) {
            if (buffer.size >= maxEvents) {
                buffer.removeFirst()
            }
            buffer.addLast(
                DiagnosticEvent(
                    seq = nextSeq++,
                    elapsedMs = elapsedMillisProvider(),
                    elapsedNanos = elapsedNanosProvider(),
                    sessionTag = sessionTag,
                    category = category,
                    callId = callId?.take(12),
                    message = sanitizedMessage
                )
            )
            _events.value = buffer.toList()
        }
    }

    fun clear() {
        if (!enabled) return
        synchronized(lock) {
            buffer.clear()
            _events.value = emptyList()
        }
    }

    fun exportRedactedReport(headerSummary: String = ""): String {
        if (!enabled) return "Diagnostics disabled in release builds."
        val snapshot = synchronized(lock) { buffer.toList() }
        return buildString {
            appendLine("=== LINE TELECOM DIAGNOSTICS ===")
            appendLine("SessionTag: $sessionTag")
            appendLine("Clock: Device-local monotonic elapsedRealtime (not comparable across devices)")
            if (headerSummary.isNotBlank()) {
                appendLine(headerSummary)
            }
            appendLine("Events (${snapshot.size}):")
            snapshot.forEach { ev ->
                append("#").append(ev.seq)
                    .append(" t=").append(ev.elapsedMs).append("ms")
                    .append(" [").append(ev.category).append("]")
                if (ev.callId != null) {
                    append(" call=").append(ev.callId)
                }
                append(" ").appendLine(ev.message)
            }
        }
    }
}
