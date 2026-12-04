package com.aura.phone.core.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class CallNote(
    val numberKey: String,
    val displayNumber: String,
    val contactName: String?,
    val text: String,
    val updatedAtMillis: Long
)

data class SpeedDialSlot(
    val digit: Char,
    val number: String,
    val displayName: String
)

data class DismissedSuggestion(
    val key: String,
    val dismissedAtMillis: Long
)

/**
 * Local storage for AURA-owned call notes, speed dial slots (2-9), quick replies,
 * and dismissed Recents suggestions.
 */
class CallExtrasRepository(
    context: Context,
    private val prefs: SharedPreferences = context.getSharedPreferences("aura_call_extras", Context.MODE_PRIVATE)
) {
    companion object {
        private const val KEY_NOTES_JSON = "call_notes_json"
        private const val KEY_SPEED_DIAL_JSON = "speed_dial_json"
        private const val KEY_DISMISSED_JSON = "dismissed_suggestions_json"
        private const val KEY_QUICK_REPLIES_JSON = "quick_replies_json"
        private const val DISMISS_TTL_MILLIS = 7L * 24L * 60L * 60L * 1000L

        val DEFAULT_QUICK_REPLIES = listOf(
            "Can't talk right now. I'll call you back.",
            "I'm in a meeting. What's up?",
            "On my way, call you shortly.",
            "Please send a message instead."
        )

        internal fun settingsToMap(settings: AppSettings): Map<String, Any?> = linkedMapOf(
            "simpleMode" to settings.simpleMode,
            "highContrast" to settings.highContrast,
            "announceCallerTTS" to settings.announceCallerTTS,
            "reducedMotion" to settings.reducedMotion,
            "proximitySensorEnabled" to settings.proximitySensorEnabled,
            "customVoicemailNumber" to settings.customVoicemailNumber,
            "themeMode" to settings.themeMode.name,
            "callScreenTheme" to settings.callScreenTheme.name,
            "useContactPhotoInCall" to settings.useContactPhotoInCall,
            "dotMatrixAvatars" to settings.dotMatrixAvatars,
            "dialpadTones" to settings.dialpadTones,
            "hapticFeedback" to settings.hapticFeedback,
            "showPostCallScreen" to settings.showPostCallScreen,
            "showSuggestedContacts" to settings.showSuggestedContacts,
            "defaultSimId" to settings.defaultSimId,
            "vibrateOnConnect" to settings.vibrateOnConnect,
            "vibrateOnDisconnect" to settings.vibrateOnDisconnect,
            "maxRingtoneVolumeIncoming" to settings.maxRingtoneVolumeIncoming,
            "floatingCallBubbleEnabled" to settings.floatingCallBubbleEnabled,
            "openDialpadAtLaunch" to settings.openDialpadAtLaunch,
            "groupSubsequentCalls" to settings.groupSubsequentCalls,
            "showFrequentContactsShortcuts" to settings.showFrequentContactsShortcuts,
            "showCallConfirmation" to settings.showCallConfirmation,
            "hideDialpadLetters" to settings.hideDialpadLetters,
            "formatPhoneNumbers" to settings.formatPhoneNumbers,
            "onContactClickAction" to settings.onContactClickAction.name,
            "defaultStartTab" to settings.defaultStartTab.name,
            "lastUsedTab" to settings.lastUsedTab,
            "contactNameFormat" to settings.contactNameFormat.name,
            "defaultContactAccountName" to settings.defaultContactAccountName,
            "defaultContactAccountType" to settings.defaultContactAccountType,
            "hasDefaultContactAccountChoice" to settings.hasDefaultContactAccountChoice
        )

        internal fun settingsFromMap(map: Map<String, Any?>, currentSettings: AppSettings): AppSettings {
            fun bool(k: String, fallback: Boolean): Boolean = (map[k] as? Boolean) ?: fallback
            fun str(k: String, fallback: String): String = (map[k] as? String) ?: fallback
            return currentSettings.copy(
                simpleMode = bool("simpleMode", currentSettings.simpleMode),
                highContrast = bool("highContrast", currentSettings.highContrast),
                announceCallerTTS = bool("announceCallerTTS", currentSettings.announceCallerTTS),
                reducedMotion = bool("reducedMotion", currentSettings.reducedMotion),
                proximitySensorEnabled = bool("proximitySensorEnabled", currentSettings.proximitySensorEnabled),
                customVoicemailNumber = str("customVoicemailNumber", currentSettings.customVoicemailNumber),
                themeMode = com.aura.phone.core.designsystem.theme.ThemeMode.fromPersisted(map["themeMode"] as? String),
                callScreenTheme = CallScreenThemeId.fromPersisted(map["callScreenTheme"] as? String),
                useContactPhotoInCall = bool("useContactPhotoInCall", currentSettings.useContactPhotoInCall),
                dotMatrixAvatars = bool("dotMatrixAvatars", currentSettings.dotMatrixAvatars),
                dialpadTones = bool("dialpadTones", currentSettings.dialpadTones),
                hapticFeedback = bool("hapticFeedback", currentSettings.hapticFeedback),
                showPostCallScreen = bool("showPostCallScreen", currentSettings.showPostCallScreen),
                showSuggestedContacts = bool("showSuggestedContacts", currentSettings.showSuggestedContacts),
                defaultSimId = if ("defaultSimId" in map) {
                    (map["defaultSimId"] as? String)?.takeIf { it.isNotBlank() }
                } else currentSettings.defaultSimId,
                vibrateOnConnect = bool("vibrateOnConnect", currentSettings.vibrateOnConnect),
                vibrateOnDisconnect = bool("vibrateOnDisconnect", currentSettings.vibrateOnDisconnect),
                maxRingtoneVolumeIncoming = bool("maxRingtoneVolumeIncoming", currentSettings.maxRingtoneVolumeIncoming),
                floatingCallBubbleEnabled = bool("floatingCallBubbleEnabled", currentSettings.floatingCallBubbleEnabled),
                openDialpadAtLaunch = bool("openDialpadAtLaunch", currentSettings.openDialpadAtLaunch),
                groupSubsequentCalls = bool("groupSubsequentCalls", currentSettings.groupSubsequentCalls),
                showFrequentContactsShortcuts = bool("showFrequentContactsShortcuts", currentSettings.showFrequentContactsShortcuts),
                showCallConfirmation = bool("showCallConfirmation", currentSettings.showCallConfirmation),
                hideDialpadLetters = bool("hideDialpadLetters", currentSettings.hideDialpadLetters),
                formatPhoneNumbers = bool("formatPhoneNumbers", currentSettings.formatPhoneNumbers),
                onContactClickAction = runCatching {
                    ContactClickAction.valueOf(map["onContactClickAction"] as? String ?: "")
                }.getOrDefault(currentSettings.onContactClickAction),
                defaultStartTab = runCatching {
                    DefaultStartTab.valueOf(map["defaultStartTab"] as? String ?: "")
                }.getOrDefault(currentSettings.defaultStartTab),
                lastUsedTab = str("lastUsedTab", currentSettings.lastUsedTab).ifBlank { currentSettings.lastUsedTab },
                contactNameFormat = runCatching {
                    ContactNameFormat.valueOf(map["contactNameFormat"] as? String ?: "")
                }.getOrDefault(currentSettings.contactNameFormat),
                defaultContactAccountName = str("defaultContactAccountName", currentSettings.defaultContactAccountName),
                defaultContactAccountType = str("defaultContactAccountType", currentSettings.defaultContactAccountType),
                hasDefaultContactAccountChoice = bool("hasDefaultContactAccountChoice", currentSettings.hasDefaultContactAccountChoice)
            )
        }
    }

    private val _notes = MutableStateFlow(readNotes())
    val notes: Flow<Map<String, CallNote>> = _notes.asStateFlow()

    private val _speedDialSlots = MutableStateFlow(readSpeedDial())
    val speedDialSlots: Flow<Map<Char, SpeedDialSlot>> = _speedDialSlots.asStateFlow()

    private val _dismissedSuggestions = MutableStateFlow(readDismissed())
    val dismissedSuggestions: Flow<Map<String, Long>> = _dismissedSuggestions.asStateFlow()

    private val _quickReplies = MutableStateFlow(readQuickReplies())
    val quickReplies: Flow<List<String>> = _quickReplies.asStateFlow()

    private val stateLock = Any()

    fun normalizeKey(number: String): String {
        val digits = number.filter { it.isDigit() }
        return when {
            digits.length >= 10 -> digits.takeLast(10)
            digits.isNotEmpty() -> digits
            else -> number.trim()
        }
    }

    fun getNoteForNumber(number: String): CallNote? {
        if (number.isBlank()) return null
        return _notes.value[normalizeKey(number)]
    }

    fun saveNote(number: String, contactName: String?, noteText: String) {
        val key = normalizeKey(number)
        if (key.isBlank()) return
        synchronized(stateLock) {
            val current = _notes.value.toMutableMap()
            val trimmed = noteText.trim()
            if (trimmed.isEmpty()) {
                current.remove(key)
            } else {
                current[key] = CallNote(
                    numberKey = key,
                    displayNumber = number.trim(),
                    contactName = contactName?.takeIf { it.isNotBlank() },
                    text = trimmed,
                    updatedAtMillis = System.currentTimeMillis()
                )
            }
            writeNotes(current)
            _notes.value = current
        }
    }

    fun getSpeedDialForDigit(digit: Char): SpeedDialSlot? = _speedDialSlots.value[digit]

    fun setSpeedDial(digit: Char, number: String, displayName: String) {
        if (digit !in '2'..'9') return
        synchronized(stateLock) {
            val current = _speedDialSlots.value.toMutableMap()
            if (number.isBlank()) {
                current.remove(digit)
            } else {
                current[digit] = SpeedDialSlot(digit, number.trim(), displayName.ifBlank { number.trim() })
            }
            writeSpeedDial(current)
            _speedDialSlots.value = current
        }
    }

    fun clearSpeedDial(digit: Char) {
        synchronized(stateLock) {
            val current = _speedDialSlots.value.toMutableMap()
            current.remove(digit)
            writeSpeedDial(current)
            _speedDialSlots.value = current
        }
    }

    fun dismissSuggestion(key: String) {
        if (key.isBlank()) return
        synchronized(stateLock) {
            val current = _dismissedSuggestions.value.toMutableMap()
            current[key] = System.currentTimeMillis()
            writeDismissed(current)
            _dismissedSuggestions.value = current
        }
    }

    fun isSuggestionDismissed(key: String, latestInteractionMillis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val dismissedAt = _dismissedSuggestions.value[key] ?: return false
        if (latestInteractionMillis > dismissedAt) return false
        return (nowMillis - dismissedAt) < DISMISS_TTL_MILLIS
    }

    fun resetDismissedSuggestions() {
        synchronized(stateLock) {
            writeDismissed(emptyMap())
            _dismissedSuggestions.value = emptyMap()
        }
    }

    fun updateQuickReplies(replies: List<String>) {
        synchronized(stateLock) {
            val clean = replies.map { it.trim() }.filter { it.isNotBlank() }.take(8)
            val finalList = clean.ifEmpty { DEFAULT_QUICK_REPLIES }
            val arr = JSONArray()
            finalList.forEach { arr.put(it) }
            prefs.edit().putString(KEY_QUICK_REPLIES_JSON, arr.toString()).apply()
            _quickReplies.value = finalList
        }
    }

    fun exportBackupJson(settings: AppSettings): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("settings", JSONObject().apply {
            settingsToMap(settings).forEach { (key, value) ->
                if (value != null) put(key, value)
            }
        })
        root.put("speedDial", JSONArray().apply {
            _speedDialSlots.value.values.forEach { slot ->
                put(JSONObject().apply {
                    put("digit", slot.digit.toString())
                    put("number", slot.number)
                    put("displayName", slot.displayName)
                })
            }
        })
        root.put("notes", JSONArray().apply {
            _notes.value.values.forEach { note ->
                put(JSONObject().apply {
                    put("numberKey", note.numberKey)
                    put("displayNumber", note.displayNumber)
                    note.contactName?.let { put("contactName", it) }
                    put("text", note.text)
                    put("updatedAtMillis", note.updatedAtMillis)
                })
            }
        })
        root.put("quickReplies", JSONArray().apply {
            _quickReplies.value.forEach { put(it) }
        })
        return root.toString(2)
    }

    fun importBackupJson(jsonString: String, currentSettings: AppSettings): AppSettings? {
        if (jsonString.isBlank() || jsonString.length > 2 * 1024 * 1024) return null
        return runCatching {
            val root = JSONObject(jsonString)
            val hasKnownSection = root.has("settings") || root.has("speedDial") || root.has("notes") || root.has("quickReplies")
            if (!root.has("version") || !hasKnownSection) return null
            val s = root.optJSONObject("settings")
            val nextSettings = if (s != null) {
                val map = HashMap<String, Any?>(s.length())
                val keys = s.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    map[key] = if (s.isNull(key)) null else s.opt(key)
                }
                settingsFromMap(map, currentSettings)
            } else currentSettings

            root.optJSONArray("speedDial")?.let { arr ->
                val map = mutableMapOf<Char, SpeedDialSlot>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val d = obj.optString("digit").firstOrNull()
                    val num = obj.optString("number")
                    val name = obj.optString("displayName")
                    if (d != null && d in '2'..'9' && num.isNotBlank()) {
                        map[d] = SpeedDialSlot(d, num, name.ifBlank { num })
                    }
                }
                writeSpeedDial(map)
                _speedDialSlots.value = map
            }

            root.optJSONArray("notes")?.let { arr ->
                val map = mutableMapOf<String, CallNote>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val key = obj.optString("numberKey")
                    val text = obj.optString("text")
                    if (key.isNotBlank() && text.isNotBlank()) {
                        map[key] = CallNote(
                            numberKey = key,
                            displayNumber = obj.optString("displayNumber", key),
                            contactName = obj.optString("contactName").takeIf { it.isNotBlank() },
                            text = text,
                            updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis())
                        )
                    }
                }
                writeNotes(map)
                _notes.value = map
            }

            root.optJSONArray("quickReplies")?.let { arr ->
                val list = (0 until arr.length()).mapNotNull { idx -> arr.optString(idx).takeIf { it.isNotBlank() } }
                if (list.isNotEmpty()) updateQuickReplies(list)
            }

            nextSettings
        }.getOrNull()
    }

    private fun readNotes(): Map<String, CallNote> {
        val raw = prefs.getString(KEY_NOTES_JSON, null) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val map = mutableMapOf<String, CallNote>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val key = obj.getString("numberKey")
                map[key] = CallNote(
                    numberKey = key,
                    displayNumber = obj.optString("displayNumber", key),
                    contactName = obj.optString("contactName").takeIf { it.isNotBlank() },
                    text = obj.getString("text"),
                    updatedAtMillis = obj.optLong("updatedAtMillis", 0L)
                )
            }
            map.toMap()
        }.getOrDefault(emptyMap())
    }

    private fun writeNotes(notes: Map<String, CallNote>) {
        val arr = JSONArray()
        notes.values.forEach { note ->
            arr.put(JSONObject().apply {
                put("numberKey", note.numberKey)
                put("displayNumber", note.displayNumber)
                note.contactName?.let { put("contactName", it) }
                put("text", note.text)
                put("updatedAtMillis", note.updatedAtMillis)
            })
        }
        prefs.edit().putString(KEY_NOTES_JSON, arr.toString()).apply()
    }

    private fun readSpeedDial(): Map<Char, SpeedDialSlot> {
        val raw = prefs.getString(KEY_SPEED_DIAL_JSON, null) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val map = mutableMapOf<Char, SpeedDialSlot>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val d = obj.optString("digit").firstOrNull() ?: continue
                map[d] = SpeedDialSlot(d, obj.getString("number"), obj.optString("displayName"))
            }
            map.toMap()
        }.getOrDefault(emptyMap())
    }

    private fun writeSpeedDial(map: Map<Char, SpeedDialSlot>) {
        val arr = JSONArray()
        map.values.forEach { slot ->
            arr.put(JSONObject().apply {
                put("digit", slot.digit.toString())
                put("number", slot.number)
                put("displayName", slot.displayName)
            })
        }
        prefs.edit().putString(KEY_SPEED_DIAL_JSON, arr.toString()).apply()
    }

    private fun readDismissed(): Map<String, Long> {
        val raw = prefs.getString(KEY_DISMISSED_JSON, null) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val map = mutableMapOf<String, Long>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                map[obj.getString("key")] = obj.getLong("ts")
            }
            map.toMap()
        }.getOrDefault(emptyMap())
    }

    private fun writeDismissed(map: Map<String, Long>) {
        val arr = JSONArray()
        map.forEach { (key, ts) ->
            arr.put(JSONObject().apply {
                put("key", key)
                put("ts", ts)
            })
        }
        prefs.edit().putString(KEY_DISMISSED_JSON, arr.toString()).apply()
    }

    private fun readQuickReplies(): List<String> {
        val raw = prefs.getString(KEY_QUICK_REPLIES_JSON, null) ?: return DEFAULT_QUICK_REPLIES
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }.ifEmpty { DEFAULT_QUICK_REPLIES }
        }.getOrDefault(DEFAULT_QUICK_REPLIES)
    }
}
