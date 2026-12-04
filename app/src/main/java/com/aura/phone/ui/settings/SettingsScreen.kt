package com.aura.phone.ui.settings

import android.annotation.TargetApi
import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.provider.Settings
import android.widget.Toast
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.annotation.DrawableRes
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.AuraApplication
import com.aura.phone.R
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.MonochromeSearchField
import com.aura.phone.core.designsystem.components.SegmentedListItem
import com.aura.phone.core.designsystem.components.SegmentedSectionLabel
import com.aura.phone.core.designsystem.components.modalTouchBoundary
import com.aura.phone.core.designsystem.components.safeNavigationAndImePadding
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.LocalReducedMotion
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.vicePageBackground
import com.aura.phone.core.settings.AppSettings
import com.aura.phone.core.settings.SettingsRepository
import kotlinx.coroutines.launch

internal enum class SettingsSubpage {
    SPEED_DIAL,
    GROUPS,
    SIM_SELECTION,
    CALL_SETTINGS,
    CALL_ACTIONS,
    CONTACTS_AND_CALLING,
    NAVIGATION_GESTURES,
    SOUND_VIBRATION,
    BACKUP_RESTORE,
    CALL_STATS,
    TIPS_FEEDBACK,
    APP_UPDATES,
    APP_INFO,
    CALL_DIAGNOSTICS
}

private data class SettingsEntry(
    val title: String,
    val subtitle: String,
    @DrawableRes val iconRes: Int,
    val onClick: () -> Unit
)

private data class SettingsGroupModel(
    val header: String?,
    val entries: List<SettingsEntry>
)

@Composable
fun SettingsScreen(
    settingsRepository: SettingsRepository,
    onNavigateBack: () -> Unit,
    onOpenPosterStudio: () -> Unit,
    onOpenSpamShield: () -> Unit,
    onOpenReminders: () -> Unit,
    initialSubpage: String? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current
    val app = context.applicationContext as AuraApplication
    val settings by settingsRepository.settings.collectAsState(initial = AppSettings())
    val scope = rememberCoroutineScope()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showVoicemailDialog by rememberSaveable { mutableStateOf(false) }
    var showLanguageFallbackDialog by rememberSaveable { mutableStateOf(false) }
    var activeSubpage by rememberSaveable(initialSubpage) {
        mutableStateOf(
            when (initialSubpage) {
                "tips" -> SettingsSubpage.TIPS_FEEDBACK
                "updates" -> SettingsSubpage.APP_UPDATES
                else -> null
            }
        )
    }

    val predictiveBackMod = com.aura.phone.ui.navigation.rememberPredictiveBackModifier(enabled = true) {
        when {
            showLanguageFallbackDialog -> showLanguageFallbackDialog = false
            showVoicemailDialog -> showVoicemailDialog = false
            activeSubpage != null -> activeSubpage = null
            searchQuery.isNotBlank() -> searchQuery = ""
            else -> onNavigateBack()
        }
    }

    AnimatedContent(
        targetState = activeSubpage,
        modifier = predictiveBackMod,
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(tween(1)) togetherWith fadeOut(tween(1))
            } else {
                val enteringSubpage = targetState != null && initialState == null
                val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(250, easing = FastOutSlowInEasing)
                if (enteringSubpage) {
                    (slideInHorizontally(slideSpec) { it / 4 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(slideSpec) { -it / 8 } + fadeOut(tween(150)))
                } else {
                    (slideInHorizontally(slideSpec) { -it / 6 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(slideSpec) { it / 4 } + fadeOut(tween(150)))
                }
            }
        },
        label = "SettingsSubpageTransition"
    ) { subpage ->
        if (subpage != null) {
            when (subpage) {
                SettingsSubpage.APP_UPDATES -> com.aura.phone.ui.updates.OtaUpdateScreen(
                    otaManager = app.otaUpdateManager,
                    onNavigateBack = { activeSubpage = null }
                )
                else -> SettingsSubpageHost(
                    subpage = subpage,
                    settings = settings,
                    settingsRepository = settingsRepository,
                    app = app,
                    onNavigateBack = { activeSubpage = null },
                    onOpenPosterStudio = onOpenPosterStudio,
                    onOpenDiagnostics = { activeSubpage = SettingsSubpage.CALL_DIAGNOSTICS },
                    onOpenUpdates = {
                        app.otaUpdateManager.checkForUpdates(isManual = true, openPopupOnSuccess = false)
                        activeSubpage = SettingsSubpage.APP_UPDATES
                    }
                )
            }
        } else {
            SettingsMainListContent(
                settings = settings,
                settingsRepository = settingsRepository,
                app = app,
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                onNavigateBack = onNavigateBack,
                onOpenPosterStudio = onOpenPosterStudio,
                onOpenSpamShield = onOpenSpamShield,
                onOpenReminders = onOpenReminders,
                onOpenSubpage = { activeSubpage = it },
                onShowVoicemailDialog = { showVoicemailDialog = true },
                onShowLanguageFallback = { showLanguageFallbackDialog = true },
                modifier = modifier
            )
        }
    }

    if (showVoicemailDialog) {
        var vmInput by remember { mutableStateOf(settings.customVoicemailNumber) }
        AlertDialog(
            onDismissRequest = { showVoicemailDialog = false },
            containerColor = palette.bottomSheet,
            title = {
                Text("Voicemail number", fontFamily = EditorialSerifFamily, color = palette.primaryText)
            },
            text = {
                Column {
                    Text(
                        text = "Enter your carrier voicemail access number. Long-pressing 1 on the dialpad dials this number.",
                        fontFamily = NeutralSansFamily,
                        fontSize = 13.sp,
                        color = palette.secondaryText
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = vmInput,
                        onValueChange = { vmInput = it },
                        placeholder = { Text("Carrier default", color = palette.tertiaryText) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = palette.primaryText,
                            unfocusedTextColor = palette.primaryText,
                            focusedBorderColor = palette.primaryText,
                            unfocusedBorderColor = palette.subtleOutline
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        settingsRepository.setCustomVoicemailNumber(vmInput)
                        showVoicemailDialog = false
                    }
                }) {
                    Text("Save", color = palette.primaryText, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showVoicemailDialog = false }) {
                    Text("Cancel", color = palette.secondaryText)
                }
            }
        )
    }

    if (showLanguageFallbackDialog && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val currentTag = remember(showLanguageFallbackDialog) { readCurrentAppLanguageTag(context) }
        AppLanguageFallbackDialog(
            currentTag = currentTag,
            onSelectLanguage = { selectedTag ->
                val hasActiveCall = app.telecomController.sessionState.value.calls.isNotEmpty()
                if (hasActiveCall) {
                    Toast.makeText(
                        context,
                        "Finish your current call before changing app language.",
                        Toast.LENGTH_SHORT
                    ).show()
                    showLanguageFallbackDialog = false
                } else {
                    showLanguageFallbackDialog = false
                    if (selectedTag != currentTag) {
                        val applied = applyPlatformAppLocale(context, selectedTag)
                        if (!applied) {
                            Toast.makeText(
                                context,
                                "Unable to change language on this device.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            },
            onDismiss = { showLanguageFallbackDialog = false }
        )
    }
}

@Composable
private fun SettingsMainListContent(
    settings: AppSettings,
    settingsRepository: SettingsRepository,
    app: AuraApplication,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenPosterStudio: () -> Unit,
    onOpenSpamShield: () -> Unit,
    onOpenReminders: () -> Unit,
    onOpenSubpage: (SettingsSubpage) -> Unit,
    onShowVoicemailDialog: () -> Unit,
    onShowLanguageFallback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var languageRefreshTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                languageRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val defaultLanguageDesc = stringResource(R.string.settings_language_desc, stringResource(R.string.app_name))
    val languageDesc = remember(languageRefreshTick, defaultLanguageDesc) {
        formatAppLanguageSubtitle(
            currentTag = readCurrentAppLanguageTag(context),
            fallbackDesc = defaultLanguageDesc
        )
    }

    val groups = remember(settings, languageDesc) {
        listOf(
            SettingsGroupModel(
                header = null,
                entries = listOf(
                    SettingsEntry("Blocked numbers", "Manage blocked numbers, trusted callers, and screening", R.drawable.ic_line_block, onOpenSpamShield),
                    SettingsEntry("Speed dial", "Assign one-tap calling to keys 2–9", R.drawable.ic_line_keypad) {
                        onOpenSubpage(SettingsSubpage.SPEED_DIAL)
                    },
                    SettingsEntry("Groups", "View your device contact groups", R.drawable.ic_line_contacts) {
                        onOpenSubpage(SettingsSubpage.GROUPS)
                    },
                    SettingsEntry("SIM selection", "Choose default SIM account for calls", R.drawable.ic_line_sim) {
                        onOpenSubpage(SettingsSubpage.SIM_SELECTION)
                    }
                )
            ),
            SettingsGroupModel(
                header = null,
                entries = listOf(
                    SettingsEntry("Call settings", "Proximity sensor, call grouping, confirmation, floating bubble", R.drawable.ic_line_call) {
                        onOpenSubpage(SettingsSubpage.CALL_SETTINGS)
                    },
                    SettingsEntry("Call actions", "Quick reply messages and call handling", R.drawable.ic_line_flash) {
                        onOpenSubpage(SettingsSubpage.CALL_ACTIONS)
                    },
                    SettingsEntry("Contacts and calling", "Voice caller ID, name format, tap action, dialpad letters", R.drawable.ic_line_accessibility) {
                        onOpenSubpage(SettingsSubpage.CONTACTS_AND_CALLING)
                    }
                )
            ),
            SettingsGroupModel(
                header = null,
                entries = buildList {
                    add(
                        SettingsEntry(
                            "Contact poster studio",
                            "Customize contact photos, typography, and signature layouts",
                            R.drawable.ic_line_contact_poster,
                            onOpenPosterStudio
                        )
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        add(
                            SettingsEntry(
                                "App language",
                                languageDesc,
                                R.drawable.ic_line_style
                            ) {
                                // Root fix uses android:localeConfig; launch from Activity context when possible
                                // to avoid task bounce, with native LocaleManager dialog fallback on OEMs that strip it.
                                if (!launchSystemAppLocaleSettings(context)) {
                                    onShowLanguageFallback()
                                }
                            }
                        )
                    }
                    add(
                        SettingsEntry("Navigation and gestures", "Start tab, dialpad launch, reduced motion", R.drawable.ic_line_gesture) {
                            onOpenSubpage(SettingsSubpage.NAVIGATION_GESTURES)
                        }
                    )
                    add(
                        SettingsEntry("Sound & vibration", "Dialpad tones, call connect/end vibration, ringtone boost", R.drawable.ic_line_speaker) {
                            onOpenSubpage(SettingsSubpage.SOUND_VIBRATION)
                        }
                    )
                }
            ),
            SettingsGroupModel(
                header = null,
                entries = listOf(
                    SettingsEntry("Caller ID & spam", "Protection levels, blocked call history, and privacy", R.drawable.ic_line_shield, onOpenSpamShield),
                    SettingsEntry("Backup and restore", "Export or import contacts (.vcf), call history, and settings", R.drawable.ic_line_backup) {
                        onOpenSubpage(SettingsSubpage.BACKUP_RESTORE)
                    }
                )
            ),
            SettingsGroupModel(
                header = "Features",
                entries = listOf(
                    SettingsEntry(
                        "Voicemail",
                        settings.customVoicemailNumber.ifBlank { "Carrier default (long-press 1)" },
                        R.drawable.ic_line_voicemail
                    ) { onShowVoicemailDialog() },
                    SettingsEntry("Callback reminders", "Scheduled follow-up alarms", R.drawable.ic_line_reminder, onOpenReminders),
                    SettingsEntry("Call statistics", "Call activity summary from your call log", R.drawable.ic_line_stats) {
                        onOpenSubpage(SettingsSubpage.CALL_STATS)
                    }
                )
            ),
            SettingsGroupModel(
                header = null,
                entries = listOf(
                    SettingsEntry("Tips and feedback", "Gestures, shortcuts, and support", R.drawable.ic_line_feedback) {
                        onOpenSubpage(SettingsSubpage.TIPS_FEEDBACK)
                    },
                    SettingsEntry("App updates", "Check, download, and install OTA updates in-app", R.drawable.ic_line_update) {
                        onOpenSubpage(SettingsSubpage.APP_UPDATES)
                    },
                    SettingsEntry("About Line", "Version, default dialer role, licenses", R.drawable.ic_line_info) {
                        onOpenSubpage(SettingsSubpage.APP_INFO)
                    }
                )
            )
        )
    }

    val filteredGroups = remember(groups, searchQuery) {
        if (searchQuery.isBlank()) {
            groups
        } else {
            groups.mapNotNull { group ->
                val matches = group.entries.filter {
                    it.title.contains(searchQuery, ignoreCase = true) ||
                        it.subtitle.contains(searchQuery, ignoreCase = true)
                }
                if (matches.isEmpty()) null else group.copy(entries = matches)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .modalTouchBoundary()
            .vicePageBackground()
            .statusBarsPadding()
    ) {
        // Top Bar: Back Button + Circular Account/Info Button (matches 15678.png)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onNavigateBack,
                modifier = Modifier.size(48.dp)
            ) {
                LineIcon(
                    iconRes = R.drawable.ic_line_back,
                    contentDescription = "Back",
                    tint = palette.primaryText,
                    modifier = Modifier.size(22.dp)
                )
            }

            Box(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { onOpenSubpage(SettingsSubpage.APP_INFO) }
                    .semantics { contentDescription = "App information" },
                contentAlignment = Alignment.Center
            ) {
                LineIcon(
                    iconRes = R.drawable.ic_line_person,
                    contentDescription = null,
                    tint = palette.secondaryText,
                    modifier = Modifier.size(21.dp)
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .safeNavigationAndImePadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "settings_title") {
                Text(
                    text = "Settings",
                    fontFamily = EditorialSerifFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 28.sp,
                    lineHeight = 32.sp,
                    letterSpacing = (-0.5).sp,
                    color = palette.primaryText,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }

            item(key = "settings_search") {
                MonochromeSearchField(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    placeholder = "Search settings"
                )
            }

            if (filteredGroups.isEmpty()) {
                item(key = "settings_no_match") {
                    Text(
                        text = "No matching settings",
                        fontFamily = NeutralSansFamily,
                        fontSize = 14.sp,
                        color = palette.secondaryText,
                        modifier = Modifier.padding(vertical = 24.dp, horizontal = 8.dp)
                    )
                }
            } else {
                filteredGroups.forEachIndexed { groupIdx, group ->
                    item(key = "group_$groupIdx") {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (group.header != null) {
                                SegmentedSectionLabel(title = group.header)
                            }
                            group.entries.forEachIndexed { idx, entry ->
                                SegmentedListItem(
                                    index = idx,
                                    count = group.entries.size,
                                    onClick = entry.onClick
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 56.dp)
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        LineIcon(
                                            iconRes = entry.iconRes,
                                            contentDescription = null,
                                            tint = palette.secondaryText,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(16.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.title,
                                                fontFamily = NeutralSansFamily,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Normal,
                                                color = palette.primaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (searchQuery.isNotBlank()) {
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = entry.subtitle,
                                                    fontFamily = NeutralSansFamily,
                                                    fontSize = 12.sp,
                                                    color = palette.secondaryText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "settings_bottom_pad") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

internal data class AppLanguageOption(
    val tag: String?,
    val nativeLabel: String,
    val englishLabel: String
)

internal val SUPPORTED_APP_LANGUAGE_OPTIONS = listOf(
    AppLanguageOption(null, "System default", "Follow device language"),
    AppLanguageOption("en", "English", "English"),
    AppLanguageOption("hi", "हिन्दी", "Hindi"),
    AppLanguageOption("te", "తెలుగు", "Telugu")
)

internal fun resolveCanonicalSupportedLocaleTag(rawTag: String?): String? {
    val clean = rawTag?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val lang = clean.substringBefore('-').substringBefore('_').lowercase()
    return SUPPORTED_APP_LANGUAGE_OPTIONS.firstOrNull { it.tag == lang }?.tag
}

internal fun formatAppLanguageSubtitle(currentTag: String?, fallbackDesc: String): String {
    val canonical = resolveCanonicalSupportedLocaleTag(currentTag) ?: return "System default · $fallbackDesc"
    val option = SUPPORTED_APP_LANGUAGE_OPTIONS.firstOrNull { it.tag == canonical } ?: return fallbackDesc
    return if (option.nativeLabel == option.englishLabel) {
        option.nativeLabel
    } else {
        "${option.nativeLabel} (${option.englishLabel})"
    }
}

@TargetApi(Build.VERSION_CODES.TIRAMISU)
internal fun buildAppLocaleSettingsIntent(packageName: String, isActivityContext: Boolean): Intent {
    return Intent(Settings.ACTION_APP_LOCALE_SETTINGS).apply {
        data = Uri.fromParts("package", packageName, null)
        if (!isActivityContext) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}

internal fun readCurrentAppLanguageTag(context: Context): String? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    val lm = context.getSystemService(LocaleManager::class.java) ?: return null
    val locales = runCatching { lm.applicationLocales }.getOrNull() ?: return null
    if (locales.isEmpty) return null
    return resolveCanonicalSupportedLocaleTag(locales[0]?.toLanguageTag())
}

internal fun applyPlatformAppLocale(context: Context, tag: String?): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    val lm = context.getSystemService(LocaleManager::class.java) ?: return false
    val canonical = resolveCanonicalSupportedLocaleTag(tag)
    val list = if (canonical == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(canonical)
    return runCatching {
        lm.applicationLocales = list
        true
    }.getOrDefault(false)
}

internal fun launchSystemAppLocaleSettings(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    val intent = buildAppLocaleSettingsIntent(
        packageName = context.packageName,
        isActivityContext = context is Activity
    )
    val resolved = runCatching { intent.resolveActivity(context.packageManager) }.getOrNull() ?: return false
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false).also { _ -> resolved }
}

@Composable
internal fun AppLanguageFallbackDialog(
    currentTag: String?,
    onSelectLanguage: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val normalizedCurrent = resolveCanonicalSupportedLocaleTag(currentTag)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.bottomSheet,
        title = {
            Text(
                text = "App language",
                fontFamily = EditorialSerifFamily,
                color = palette.primaryText
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SUPPORTED_APP_LANGUAGE_OPTIONS.forEach { option ->
                    val selected = option.tag == normalizedCurrent
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) palette.secondarySurface else palette.primarySurface.copy(alpha = 0.45f))
                            .clickable(role = Role.RadioButton) { onSelectLanguage(option.tag) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = option.nativeLabel,
                                fontFamily = NeutralSansFamily,
                                fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                color = palette.primaryText
                            )
                            if (option.tag != null && option.englishLabel != option.nativeLabel) {
                                Text(
                                    text = option.englishLabel,
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 12.sp,
                                    color = palette.secondaryText
                                )
                            } else if (option.tag == null) {
                                Text(
                                    text = option.englishLabel,
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 12.sp,
                                    color = palette.secondaryText
                                )
                            }
                        }
                        if (selected) {
                            LineIcon(
                                iconRes = R.drawable.ic_line_check,
                                contentDescription = "Selected",
                                tint = palette.characterPink,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.secondaryText)
            }
        }
    )
}
