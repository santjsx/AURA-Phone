package com.aura.phone.core.settings

import android.content.Context
import android.content.SharedPreferences
import android.speech.tts.TextToSpeech
import android.util.Log
import com.aura.phone.core.designsystem.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Single unified call-screen theme (Vice City — Signature Edition).
 * Legacy persisted CallScreenThemeId values safely migrate into [VICE_CITY].
 */
enum class CallScreenThemeId(val title: String, val subtitle: String) {
    VICE_CITY("Signature Edition", "Midnight ink surfaces with tropical twilight accents");

    companion object {
        fun fromPersisted(@Suppress("UNUSED_PARAMETER") raw: String?): CallScreenThemeId = VICE_CITY
    }
}

enum class CallerNameFontStyle(val label: String) {
    SERIF("Editorial Serif"),
    SANS("Neutral Sans"),
    DOT_MATRIX("Dot Matrix"),
    MONO("Monospace")
}

enum class ContactClickAction(val label: String) {
    VIEW("View contact details"),
    CALL("Call directly"),
    ASK("Ask before calling")
}

enum class DefaultStartTab(val label: String) {
    RECENTS("Recent"),
    CONTACTS("Contacts"),
    LAST_USED("Last used")
}

enum class ContactNameFormat(val label: String) {
    FIRST_SURNAME("First Surname"),
    SURNAME_COMMA_FIRST("Surname, First"),
    SURNAME_FIRST("Surname First"),
    FIRST_MIDDLE_SURNAME("First Middle Surname"),
    SURNAME_FIRST_MIDDLE("Surname First Middle")
}

data class CustomCallThemeConfig(
    val showContactPhoto: Boolean = true,
    val useDotMatrixAvatar: Boolean = true,
    val backgroundHex: String = "#09090E",
    val customBackgroundImagePath: String? = null,
    val callerNameFont: CallerNameFontStyle = CallerNameFontStyle.SERIF,
    val useLightAppearance: Boolean = false,
    val incomingRingAnimation: Boolean = true,
    val roundedControlCorners: Boolean = true
)

data class AppSettings(
    val simpleMode: Boolean = false,
    val highContrast: Boolean = false,
    val announceCallerTTS: Boolean = false,
    val reducedMotion: Boolean = false,
    val proximitySensorEnabled: Boolean = true,
    val customVoicemailNumber: String = "",
    val themeMode: ThemeMode = ThemeMode.VICE_CITY,
    val callScreenTheme: CallScreenThemeId = CallScreenThemeId.VICE_CITY,
    val useContactPhotoInCall: Boolean = true,
    val dotMatrixAvatars: Boolean = true,
    val dialpadTones: Boolean = true,
    val hapticFeedback: Boolean = true,
    val showPostCallScreen: Boolean = true,
    val showSuggestedContacts: Boolean = true,
    val defaultSimId: String? = null,
    val customCallTheme: CustomCallThemeConfig = CustomCallThemeConfig(),
    val vibrateOnConnect: Boolean = true,
    val vibrateOnDisconnect: Boolean = true,
    val maxRingtoneVolumeIncoming: Boolean = false,
    val floatingCallBubbleEnabled: Boolean = false,
    val openDialpadAtLaunch: Boolean = false,
    val groupSubsequentCalls: Boolean = true,
    val showFrequentContactsShortcuts: Boolean = true,
    val showCallConfirmation: Boolean = false,
    val hideDialpadLetters: Boolean = false,
    val formatPhoneNumbers: Boolean = true,
    val onContactClickAction: ContactClickAction = ContactClickAction.VIEW,
    val defaultStartTab: DefaultStartTab = DefaultStartTab.RECENTS,
    val lastUsedTab: String = "RECENTS",
    val contactNameFormat: ContactNameFormat = ContactNameFormat.FIRST_SURNAME,
    val defaultContactAccountName: String = "",
    val defaultContactAccountType: String = "",
    val hasDefaultContactAccountChoice: Boolean = false
)

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun updateSettings(newSettings: AppSettings)
    suspend fun setSimpleMode(enabled: Boolean)
    suspend fun setHighContrast(enabled: Boolean)
    suspend fun setAnnounceCallerTTS(enabled: Boolean)
    suspend fun setReducedMotion(enabled: Boolean)
    suspend fun setProximitySensorEnabled(enabled: Boolean)
    suspend fun setCustomVoicemailNumber(number: String)
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setCallScreenTheme(theme: CallScreenThemeId)
    suspend fun setUseContactPhotoInCall(enabled: Boolean)
    suspend fun setDotMatrixAvatars(enabled: Boolean)
    suspend fun setDialpadTones(enabled: Boolean)
    suspend fun setHapticFeedback(enabled: Boolean)
    suspend fun setShowPostCallScreen(enabled: Boolean)
    suspend fun setShowSuggestedContacts(enabled: Boolean)
    suspend fun setDefaultSimId(simId: String?)
    suspend fun setCustomCallTheme(config: CustomCallThemeConfig)
    suspend fun setVibrateOnConnect(enabled: Boolean) {}
    suspend fun setVibrateOnDisconnect(enabled: Boolean) {}
    suspend fun setMaxRingtoneVolumeIncoming(enabled: Boolean) {}
    suspend fun setFloatingCallBubbleEnabled(enabled: Boolean) {}
    suspend fun setOpenDialpadAtLaunch(enabled: Boolean) {}
    suspend fun setGroupSubsequentCalls(enabled: Boolean) {}
    suspend fun setShowFrequentContactsShortcuts(enabled: Boolean) {}
    suspend fun setShowCallConfirmation(enabled: Boolean) {}
    suspend fun setHideDialpadLetters(enabled: Boolean) {}
    suspend fun setFormatPhoneNumbers(enabled: Boolean) {}
    suspend fun setOnContactClickAction(action: ContactClickAction) {}
    suspend fun setDefaultStartTab(tab: DefaultStartTab) {}
    suspend fun setLastUsedTab(tabName: String) {}
    suspend fun setContactNameFormat(format: ContactNameFormat) {}
    suspend fun setDefaultContactAccount(name: String, type: String) {}
}

class LocalSettingsRepository(
    private val context: Context,
    private val prefs: SharedPreferences = context.getSharedPreferences("aura_app_settings", Context.MODE_PRIVATE)
) : SettingsRepository {

    companion object {
        private const val KEY_SIMPLE_MODE = "simple_mode"
        private const val KEY_HIGH_CONTRAST = "high_contrast"
        private const val KEY_ANNOUNCE_TTS = "announce_caller_tts"
        private const val KEY_REDUCED_MOTION = "reduced_motion"
        private const val KEY_PROXIMITY_ENABLED = "proximity_enabled"
        private const val KEY_VOICEMAIL_NUM = "custom_voicemail_number"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_CALL_SCREEN_THEME = "call_screen_theme"
        private const val KEY_USE_CONTACT_PHOTO_CALL = "use_contact_photo_call"
        private const val KEY_DOT_MATRIX_AVATARS = "dot_matrix_avatars"
        private const val KEY_DIALPAD_TONES = "dialpad_tones"
        private const val KEY_HAPTIC_FEEDBACK = "haptic_feedback"
        private const val KEY_SHOW_POST_CALL = "show_post_call"
        private const val KEY_SHOW_SUGGESTED = "show_suggested_contacts"
        private const val KEY_DEFAULT_SIM_ID = "default_sim_id"
        private const val KEY_CUSTOM_THEME_BG_HEX = "custom_theme_bg_hex"
        private const val KEY_CUSTOM_THEME_BG_IMG = "custom_theme_bg_img"
        private const val KEY_CUSTOM_THEME_FONT = "custom_theme_font"
        private const val KEY_CUSTOM_THEME_LIGHT = "custom_theme_light"
        private const val KEY_CUSTOM_THEME_RING = "custom_theme_ring"
        private const val KEY_CUSTOM_THEME_ROUNDED = "custom_theme_rounded"
        private const val KEY_CUSTOM_THEME_PHOTO = "custom_theme_photo"
        private const val KEY_CUSTOM_THEME_DOT_AVATAR = "custom_theme_dot_avatar"
        private const val KEY_VIBRATE_ON_CONNECT = "vibrate_on_connect"
        private const val KEY_VIBRATE_ON_DISCONNECT = "vibrate_on_disconnect"
        private const val KEY_MAX_RINGTONE_VOL = "max_ringtone_volume_incoming"
        private const val KEY_FLOATING_BUBBLE = "floating_call_bubble_enabled"
        private const val KEY_OPEN_DIALPAD_LAUNCH = "open_dialpad_at_launch"
        private const val KEY_GROUP_SUBSEQUENT_CALLS = "group_subsequent_calls"
        private const val KEY_FREQUENT_SHORTCUTS = "show_frequent_contacts_shortcuts"
        private const val KEY_CALL_CONFIRMATION = "show_call_confirmation"
        private const val KEY_HIDE_DIALPAD_LETTERS = "hide_dialpad_letters"
        private const val KEY_FORMAT_PHONE_NUMBERS = "format_phone_numbers"
        private const val KEY_ON_CONTACT_CLICK = "on_contact_click_action"
        private const val KEY_DEFAULT_START_TAB = "default_start_tab"
        private const val KEY_LAST_USED_TAB = "last_used_tab"
        private const val KEY_CONTACT_NAME_FORMAT = "contact_name_format"
        private const val KEY_DEFAULT_CONTACT_ACCT_NAME = "default_contact_account_name"
        private const val KEY_DEFAULT_CONTACT_ACCT_TYPE = "default_contact_account_type"
    }

    private val writeMutex = Mutex()
    private val _settings = MutableStateFlow(readSettings())
    override val settings: Flow<AppSettings> = _settings.asStateFlow()

    override suspend fun updateSettings(newSettings: AppSettings) {
        val migrated = newSettings.copy(
            themeMode = ThemeMode.VICE_CITY,
            callScreenTheme = CallScreenThemeId.VICE_CITY,
            customCallTheme = newSettings.customCallTheme.copy(useLightAppearance = false)
        )
        writeMutex.withLock {
            persistSettings(migrated)
        }
    }

    private suspend fun mutateSettings(transform: (AppSettings) -> AppSettings) {
        writeMutex.withLock {
            val next = transform(_settings.value)
            if (next != _settings.value) {
                persistSettings(next)
            }
        }
    }

    private suspend fun persistSettings(newSettings: AppSettings) {
        withContext(Dispatchers.IO) {
            val editor = prefs.edit()
                .putBoolean(KEY_SIMPLE_MODE, newSettings.simpleMode)
                .putBoolean(KEY_HIGH_CONTRAST, newSettings.highContrast)
                .putBoolean(KEY_ANNOUNCE_TTS, newSettings.announceCallerTTS)
                .putBoolean(KEY_REDUCED_MOTION, newSettings.reducedMotion)
                .putBoolean(KEY_PROXIMITY_ENABLED, newSettings.proximitySensorEnabled)
                .putString(KEY_VOICEMAIL_NUM, newSettings.customVoicemailNumber)
                .putString(KEY_THEME_MODE, newSettings.themeMode.name)
                .putString(KEY_CALL_SCREEN_THEME, newSettings.callScreenTheme.name)
                .putBoolean(KEY_USE_CONTACT_PHOTO_CALL, newSettings.useContactPhotoInCall)
                .putBoolean(KEY_DOT_MATRIX_AVATARS, newSettings.dotMatrixAvatars)
                .putBoolean(KEY_DIALPAD_TONES, newSettings.dialpadTones)
                .putBoolean(KEY_HAPTIC_FEEDBACK, newSettings.hapticFeedback)
                .putBoolean(KEY_SHOW_POST_CALL, newSettings.showPostCallScreen)
                .putBoolean(KEY_SHOW_SUGGESTED, newSettings.showSuggestedContacts)
                .putString(KEY_DEFAULT_SIM_ID, newSettings.defaultSimId)
                .putString(KEY_CUSTOM_THEME_BG_HEX, newSettings.customCallTheme.backgroundHex)
                .putString(KEY_CUSTOM_THEME_BG_IMG, newSettings.customCallTheme.customBackgroundImagePath)
                .putString(KEY_CUSTOM_THEME_FONT, newSettings.customCallTheme.callerNameFont.name)
                .putBoolean(KEY_CUSTOM_THEME_LIGHT, newSettings.customCallTheme.useLightAppearance)
                .putBoolean(KEY_CUSTOM_THEME_RING, newSettings.customCallTheme.incomingRingAnimation)
                .putBoolean(KEY_CUSTOM_THEME_ROUNDED, newSettings.customCallTheme.roundedControlCorners)
                .putBoolean(KEY_CUSTOM_THEME_PHOTO, newSettings.customCallTheme.showContactPhoto)
                .putBoolean(KEY_CUSTOM_THEME_DOT_AVATAR, newSettings.customCallTheme.useDotMatrixAvatar)
                .putBoolean(KEY_VIBRATE_ON_CONNECT, newSettings.vibrateOnConnect)
                .putBoolean(KEY_VIBRATE_ON_DISCONNECT, newSettings.vibrateOnDisconnect)
                .putBoolean(KEY_MAX_RINGTONE_VOL, newSettings.maxRingtoneVolumeIncoming)
                .putBoolean(KEY_FLOATING_BUBBLE, newSettings.floatingCallBubbleEnabled)
                .putBoolean(KEY_OPEN_DIALPAD_LAUNCH, newSettings.openDialpadAtLaunch)
                .putBoolean(KEY_GROUP_SUBSEQUENT_CALLS, newSettings.groupSubsequentCalls)
                .putBoolean(KEY_FREQUENT_SHORTCUTS, newSettings.showFrequentContactsShortcuts)
                .putBoolean(KEY_CALL_CONFIRMATION, newSettings.showCallConfirmation)
                .putBoolean(KEY_HIDE_DIALPAD_LETTERS, newSettings.hideDialpadLetters)
                .putBoolean(KEY_FORMAT_PHONE_NUMBERS, newSettings.formatPhoneNumbers)
                .putString(KEY_ON_CONTACT_CLICK, newSettings.onContactClickAction.name)
                .putString(KEY_DEFAULT_START_TAB, newSettings.defaultStartTab.name)
                .putString(KEY_LAST_USED_TAB, newSettings.lastUsedTab)
                .putString(KEY_CONTACT_NAME_FORMAT, newSettings.contactNameFormat.name)
                .putString(KEY_DEFAULT_CONTACT_ACCT_NAME, newSettings.defaultContactAccountName)
            if (newSettings.hasDefaultContactAccountChoice) {
                editor.putString(KEY_DEFAULT_CONTACT_ACCT_TYPE, newSettings.defaultContactAccountType)
            }
            try {
                val committed = editor.commit()
                if (!committed) {
                    editor.apply()
                }
            } catch (e: Exception) {
                Log.e("AppSettingsRepo", "Error committing app settings to storage", e)
                editor.apply()
            }
        }
        _settings.value = newSettings
    }

    override suspend fun setSimpleMode(enabled: Boolean) = mutateSettings { it.copy(simpleMode = enabled) }

    override suspend fun setHighContrast(enabled: Boolean) = mutateSettings { it.copy(highContrast = enabled) }

    override suspend fun setAnnounceCallerTTS(enabled: Boolean) = mutateSettings { it.copy(announceCallerTTS = enabled) }

    override suspend fun setReducedMotion(enabled: Boolean) = mutateSettings { it.copy(reducedMotion = enabled) }

    override suspend fun setProximitySensorEnabled(enabled: Boolean) = mutateSettings { it.copy(proximitySensorEnabled = enabled) }

    override suspend fun setCustomVoicemailNumber(number: String) = mutateSettings { it.copy(customVoicemailNumber = number.trim()) }

    override suspend fun setThemeMode(@Suppress("UNUSED_PARAMETER") mode: ThemeMode) =
        mutateSettings { it.copy(themeMode = ThemeMode.VICE_CITY) }

    override suspend fun setCallScreenTheme(@Suppress("UNUSED_PARAMETER") theme: CallScreenThemeId) =
        mutateSettings { it.copy(callScreenTheme = CallScreenThemeId.VICE_CITY) }

    override suspend fun setUseContactPhotoInCall(enabled: Boolean) = mutateSettings { it.copy(useContactPhotoInCall = enabled) }

    override suspend fun setDotMatrixAvatars(enabled: Boolean) = mutateSettings { it.copy(dotMatrixAvatars = enabled) }

    override suspend fun setDialpadTones(enabled: Boolean) = mutateSettings { it.copy(dialpadTones = enabled) }

    override suspend fun setHapticFeedback(enabled: Boolean) = mutateSettings { it.copy(hapticFeedback = enabled) }

    override suspend fun setShowPostCallScreen(enabled: Boolean) = mutateSettings { it.copy(showPostCallScreen = enabled) }

    override suspend fun setShowSuggestedContacts(enabled: Boolean) = mutateSettings { it.copy(showSuggestedContacts = enabled) }

    override suspend fun setDefaultSimId(simId: String?) = mutateSettings { it.copy(defaultSimId = simId?.takeIf { s -> s.isNotBlank() }) }

    override suspend fun setCustomCallTheme(config: CustomCallThemeConfig) =
        mutateSettings { it.copy(customCallTheme = config.copy(useLightAppearance = false)) }
    override suspend fun setVibrateOnConnect(enabled: Boolean) = mutateSettings { it.copy(vibrateOnConnect = enabled) }
    override suspend fun setVibrateOnDisconnect(enabled: Boolean) = mutateSettings { it.copy(vibrateOnDisconnect = enabled) }
    override suspend fun setMaxRingtoneVolumeIncoming(enabled: Boolean) = mutateSettings { it.copy(maxRingtoneVolumeIncoming = enabled) }
    override suspend fun setFloatingCallBubbleEnabled(enabled: Boolean) = mutateSettings { it.copy(floatingCallBubbleEnabled = enabled) }
    override suspend fun setOpenDialpadAtLaunch(enabled: Boolean) = mutateSettings { it.copy(openDialpadAtLaunch = enabled) }
    override suspend fun setGroupSubsequentCalls(enabled: Boolean) = mutateSettings { it.copy(groupSubsequentCalls = enabled) }
    override suspend fun setShowFrequentContactsShortcuts(enabled: Boolean) = mutateSettings { it.copy(showFrequentContactsShortcuts = enabled) }
    override suspend fun setShowCallConfirmation(enabled: Boolean) = mutateSettings { it.copy(showCallConfirmation = enabled) }
    override suspend fun setHideDialpadLetters(enabled: Boolean) = mutateSettings { it.copy(hideDialpadLetters = enabled) }
    override suspend fun setFormatPhoneNumbers(enabled: Boolean) = mutateSettings { it.copy(formatPhoneNumbers = enabled) }
    override suspend fun setOnContactClickAction(action: ContactClickAction) = mutateSettings { it.copy(onContactClickAction = action) }
    override suspend fun setDefaultStartTab(tab: DefaultStartTab) = mutateSettings { it.copy(defaultStartTab = tab) }
    override suspend fun setLastUsedTab(tabName: String) = mutateSettings { it.copy(lastUsedTab = tabName) }
    override suspend fun setContactNameFormat(format: ContactNameFormat) = mutateSettings { it.copy(contactNameFormat = format) }
    override suspend fun setDefaultContactAccount(name: String, type: String) = mutateSettings {
        it.copy(
            defaultContactAccountName = name,
            defaultContactAccountType = type,
            hasDefaultContactAccountChoice = true
        )
    }

    private fun readSettings(): AppSettings {
        val themeMode = ThemeMode.fromPersisted(prefs.getString(KEY_THEME_MODE, null))
        val callTheme = CallScreenThemeId.fromPersisted(prefs.getString(KEY_CALL_SCREEN_THEME, null))

        val fontStyle = runCatching {
            CallerNameFontStyle.valueOf(
                prefs.getString(KEY_CUSTOM_THEME_FONT, CallerNameFontStyle.SERIF.name)
                    ?: CallerNameFontStyle.SERIF.name
            )
        }.getOrDefault(CallerNameFontStyle.SERIF)

        val contactClickAction = runCatching {
            ContactClickAction.valueOf(
                prefs.getString(KEY_ON_CONTACT_CLICK, ContactClickAction.VIEW.name)
                    ?: ContactClickAction.VIEW.name
            )
        }.getOrDefault(ContactClickAction.VIEW)

        val defaultStartTab = runCatching {
            DefaultStartTab.valueOf(
                prefs.getString(KEY_DEFAULT_START_TAB, DefaultStartTab.RECENTS.name)
                    ?: DefaultStartTab.RECENTS.name
            )
        }.getOrDefault(DefaultStartTab.RECENTS)

        val contactNameFormat = runCatching {
            ContactNameFormat.valueOf(
                prefs.getString(KEY_CONTACT_NAME_FORMAT, ContactNameFormat.FIRST_SURNAME.name)
                    ?: ContactNameFormat.FIRST_SURNAME.name
            )
        }.getOrDefault(ContactNameFormat.FIRST_SURNAME)

        return AppSettings(
            simpleMode = prefs.getBoolean(KEY_SIMPLE_MODE, false),
            highContrast = prefs.getBoolean(KEY_HIGH_CONTRAST, false),
            announceCallerTTS = prefs.getBoolean(KEY_ANNOUNCE_TTS, false),
            reducedMotion = prefs.getBoolean(KEY_REDUCED_MOTION, false),
            proximitySensorEnabled = prefs.getBoolean(KEY_PROXIMITY_ENABLED, true),
            customVoicemailNumber = prefs.getString(KEY_VOICEMAIL_NUM, "") ?: "",
            themeMode = themeMode,
            callScreenTheme = callTheme,
            useContactPhotoInCall = prefs.getBoolean(KEY_USE_CONTACT_PHOTO_CALL, true),
            dotMatrixAvatars = prefs.getBoolean(KEY_DOT_MATRIX_AVATARS, true),
            dialpadTones = prefs.getBoolean(KEY_DIALPAD_TONES, true),
            hapticFeedback = prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true),
            showPostCallScreen = prefs.getBoolean(KEY_SHOW_POST_CALL, true),
            showSuggestedContacts = prefs.getBoolean(KEY_SHOW_SUGGESTED, true),
            defaultSimId = prefs.getString(KEY_DEFAULT_SIM_ID, null)?.takeIf { it.isNotBlank() },
            customCallTheme = CustomCallThemeConfig(
                showContactPhoto = prefs.getBoolean(KEY_CUSTOM_THEME_PHOTO, true),
                useDotMatrixAvatar = prefs.getBoolean(KEY_CUSTOM_THEME_DOT_AVATAR, true),
                backgroundHex = prefs.getString(KEY_CUSTOM_THEME_BG_HEX, "#09090E") ?: "#09090E",
                customBackgroundImagePath = prefs.getString(KEY_CUSTOM_THEME_BG_IMG, null),
                callerNameFont = fontStyle,
                useLightAppearance = false,
                incomingRingAnimation = prefs.getBoolean(KEY_CUSTOM_THEME_RING, true),
                roundedControlCorners = prefs.getBoolean(KEY_CUSTOM_THEME_ROUNDED, true)
            ),
            vibrateOnConnect = prefs.getBoolean(KEY_VIBRATE_ON_CONNECT, true),
            vibrateOnDisconnect = prefs.getBoolean(KEY_VIBRATE_ON_DISCONNECT, true),
            maxRingtoneVolumeIncoming = prefs.getBoolean(KEY_MAX_RINGTONE_VOL, false),
            floatingCallBubbleEnabled = prefs.getBoolean(KEY_FLOATING_BUBBLE, false),
            openDialpadAtLaunch = prefs.getBoolean(KEY_OPEN_DIALPAD_LAUNCH, false),
            groupSubsequentCalls = prefs.getBoolean(KEY_GROUP_SUBSEQUENT_CALLS, true),
            showFrequentContactsShortcuts = prefs.getBoolean(KEY_FREQUENT_SHORTCUTS, true),
            showCallConfirmation = prefs.getBoolean(KEY_CALL_CONFIRMATION, false),
            hideDialpadLetters = prefs.getBoolean(KEY_HIDE_DIALPAD_LETTERS, false),
            formatPhoneNumbers = prefs.getBoolean(KEY_FORMAT_PHONE_NUMBERS, true),
            onContactClickAction = contactClickAction,
            defaultStartTab = defaultStartTab,
            lastUsedTab = prefs.getString(KEY_LAST_USED_TAB, "RECENTS") ?: "RECENTS",
            contactNameFormat = contactNameFormat,
            defaultContactAccountName = prefs.getString(KEY_DEFAULT_CONTACT_ACCT_NAME, "") ?: "",
            defaultContactAccountType = prefs.getString(KEY_DEFAULT_CONTACT_ACCT_TYPE, "") ?: "",
            hasDefaultContactAccountChoice = prefs.contains(KEY_DEFAULT_CONTACT_ACCT_TYPE)
        )
    }
}

/**
 * Text-to-Speech announcer for accessible incoming caller announcements (A11Y-02)
 */
class TTSAnnouncer(private val context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isReady = false

    companion object {
        private const val TAG = "TTSAnnouncer"
    }

    init {
        try {
            tts = TextToSpeech(context.applicationContext, this)
        } catch (e: Exception) {
            Log.w(TAG, "TextToSpeech engine initialization failed", e)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.getDefault()
            isReady = true
            Log.i(TAG, "TTSAnnouncer ready with locale: ${Locale.getDefault()}")
        } else {
            Log.w(TAG, "TTSAnnouncer initialization status failed: $status")
            isReady = false
        }
    }

    fun announceCaller(callerName: String) {
        if (!isReady || tts == null) return
        val textToSpeak = "Incoming call from $callerName"
        try {
            tts?.speak(textToSpeak, TextToSpeech.QUEUE_FLUSH, null, "aura_caller_announcement")
        } catch (e: Exception) {
            Log.e(TAG, "Error speaking caller announcement", e)
        }
    }

    fun stop() {
        try {
            tts?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping TTS announcer", e)
        }
    }

    fun shutdown() {
        try {
            tts?.shutdown()
            tts = null
            isReady = false
        } catch (e: Exception) {
            Log.w(TAG, "Error shutting down TTS announcer", e)
        }
    }
}
