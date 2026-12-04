package com.aura.phone.ui.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aura.phone.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.AuraApplication
import com.aura.phone.core.calllog.CallStatisticsLoadState
import com.aura.phone.core.calllog.CallStatisticsPeriod
import com.aura.phone.core.calllog.computeCallStatistics
import com.aura.phone.core.calllog.formatStatisticsDuration
import com.aura.phone.core.calllog.queryRawCallStatistics
import com.aura.phone.core.contacts.ContactGroupItem
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.SegmentedListItem
import com.aura.phone.core.designsystem.components.SegmentedSectionLabel
import com.aura.phone.core.designsystem.components.SheetGroupedSurface
import com.aura.phone.core.designsystem.components.SheetHairlineDivider
import com.aura.phone.core.designsystem.components.modalTouchBoundary
import com.aura.phone.core.designsystem.components.safeNavigationAndImePadding
import com.aura.phone.core.designsystem.theme.AuraPlatformTextStyle
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.viceBottomAtmosphere
import com.aura.phone.core.designsystem.theme.vicePageBackground
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallLogFilter
import com.aura.phone.core.model.formatCallDuration
import com.aura.phone.core.settings.AppSettings
import com.aura.phone.core.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsSubpageHost(
    subpage: SettingsSubpage,
    settings: AppSettings,
    settingsRepository: SettingsRepository,
    app: AuraApplication,
    onNavigateBack: () -> Unit,
    onOpenPosterStudio: () -> Unit,
    onOpenDiagnostics: () -> Unit = {},
    onOpenUpdates: () -> Unit = {}
) {
    val palette = LocalAuraPalette.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val predictiveBackMod = com.aura.phone.ui.navigation.rememberPredictiveBackModifier(enabled = true, onBack = onNavigateBack)

    val title = when (subpage) {
        SettingsSubpage.SPEED_DIAL -> "Speed dial"
        SettingsSubpage.GROUPS -> "Groups"
        SettingsSubpage.SIM_SELECTION -> "SIM selection"
        SettingsSubpage.CALL_SETTINGS -> "Call settings"
        SettingsSubpage.CALL_ACTIONS -> "Call actions"
        SettingsSubpage.CONTACTS_AND_CALLING -> "Contacts & calling"
        SettingsSubpage.NAVIGATION_GESTURES -> "Navigation & gestures"
        SettingsSubpage.SOUND_VIBRATION -> "Sound & vibration"
        SettingsSubpage.BACKUP_RESTORE -> "Backup & restore"
        SettingsSubpage.CALL_STATS -> "Call statistics"
        SettingsSubpage.TIPS_FEEDBACK -> "Tips & feedback"
        SettingsSubpage.APP_UPDATES -> "App updates"
        SettingsSubpage.APP_INFO -> "About Line"
        SettingsSubpage.CALL_DIAGNOSTICS -> "Call diagnostics"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .modalTouchBoundary()
            .then(predictiveBackMod)
            .vicePageBackground()
            .viceBottomAtmosphere()
            .statusBarsPadding()
            .safeNavigationAndImePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                LineIcon(R.drawable.ic_line_back, contentDescription = "Back", tint = palette.primaryText)
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (subpage != SettingsSubpage.APP_INFO) {
                item(key = "subpage_heading") {
                    Text(
                        text = title,
                        fontFamily = EditorialSerifFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        letterSpacing = (-0.5).sp,
                        color = palette.primaryText,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }

            when (subpage) {
                SettingsSubpage.CALL_SETTINGS -> {
                    item {
                        val canUseFsi = remember { app.roleManagerHelper.canUseFullScreenIntent() }
                        val canOverlay = remember { android.provider.Settings.canDrawOverlays(context) }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            SubpageToggleRow(0, 7, "Hardware proximity sensor", "Turn off screen near ear during calls", settings.proximitySensorEnabled) {
                                scope.launch { settingsRepository.setProximitySensorEnabled(it) }
                            }
                            SubpageToggleRow(1, 7, "Post-call action screen", "Show call back, note, and reminder actions after calls", settings.showPostCallScreen) {
                                scope.launch { settingsRepository.setShowPostCallScreen(it) }
                            }
                            SubpageToggleRow(2, 7, "Suggested contacts", "Show suggested callers at the top of Recent", settings.showSuggestedContacts) {
                                scope.launch { settingsRepository.setShowSuggestedContacts(it) }
                            }
                            SubpageToggleRow(3, 7, "Group subsequent calls", "Merge repeated calls from the same caller on the same day", settings.groupSubsequentCalls) {
                                scope.launch { settingsRepository.setGroupSubsequentCalls(it) }
                            }
                            SubpageToggleRow(4, 7, "Confirm before calling", "Show a confirmation dialog before dialing non-emergency numbers", settings.showCallConfirmation) {
                                scope.launch { settingsRepository.setShowCallConfirmation(it) }
                            }
                            SubpageToggleRow(5, 7, "Floating ongoing call bubble", "Show a movable bubble to return to active calls while multitasking", settings.floatingCallBubbleEnabled) { enabled ->
                                if (enabled && !android.provider.Settings.canDrawOverlays(context)) {
                                    val overlayIntent = Intent(
                                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.fromParts("package", context.packageName, null)
                                    )
                                    runCatching { context.startActivity(overlayIntent) }
                                    Toast.makeText(context, "Grant Display over other apps permission first", Toast.LENGTH_SHORT).show()
                                } else {
                                    scope.launch { settingsRepository.setFloatingCallBubbleEnabled(enabled) }
                                }
                            }
                            SubpageToggleRow(6, 7, "Simple mode", "Larger interactive labels for simplified calling", settings.simpleMode) {
                                scope.launch { settingsRepository.setSimpleMode(it) }
                            }
                        }
                        if (!canUseFsi || (settings.floatingCallBubbleEnabled && !canOverlay)) {
                            Spacer(Modifier.height(12.dp))
                            SegmentedSectionLabel("System permissions")
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val permCount = (if (!canUseFsi) 1 else 0) + (if (settings.floatingCallBubbleEnabled && !canOverlay) 1 else 0)
                                var idx = 0
                                if (!canUseFsi) {
                                    SegmentedListItem(
                                        index = idx++,
                                        count = permCount,
                                        onClick = {
                                            runCatching { context.startActivity(app.roleManagerHelper.buildFullScreenIntentSettingsIntent()) }
                                        }
                                    ) {
                                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Lock-screen call display", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                                Text("Allow full-screen incoming calls when screen is locked", fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                                            }
                                            Text("Allow", fontFamily = NeutralSansFamily, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryText)
                                        }
                                    }
                                }
                                if (settings.floatingCallBubbleEnabled && !canOverlay) {
                                    SegmentedListItem(
                                        index = idx,
                                        count = permCount,
                                        onClick = {
                                            val overlayIntent = Intent(
                                                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                Uri.fromParts("package", context.packageName, null)
                                            )
                                            runCatching { context.startActivity(overlayIntent) }
                                        }
                                    ) {
                                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Display over other apps", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                                Text("Required for the floating ongoing call bubble", fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                                            }
                                            Text("Allow", fontFamily = NeutralSansFamily, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryText)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsSubpage.CONTACTS_AND_CALLING -> {
                    item {
                        val saveAccounts by produceState<List<com.aura.phone.core.contacts.ContactAccountOption>>(emptyList()) {
                            value = withContext(Dispatchers.IO) {
                                com.aura.phone.core.contacts.ContactAccountManager.getAvailableAccounts(context)
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            SubpageToggleRow(0, 5, "Voice caller announcement", "Speak caller name aloud on incoming calls", settings.announceCallerTTS) {
                                scope.launch { settingsRepository.setAnnounceCallerTTS(it) }
                            }
                            SubpageToggleRow(1, 5, "High contrast text", "Maximize text contrast across call themes", settings.highContrast) {
                                scope.launch { settingsRepository.setHighContrast(it) }
                            }
                            SubpageToggleRow(2, 5, "Format phone numbers", "Apply standardized national and international spacing", settings.formatPhoneNumbers) {
                                scope.launch { settingsRepository.setFormatPhoneNumbers(it) }
                            }
                            SubpageToggleRow(3, 5, "Hide dialpad letters", "Display numbers only on dialpad keys", settings.hideDialpadLetters) {
                                scope.launch { settingsRepository.setHideDialpadLetters(it) }
                            }
                            SubpageToggleRow(4, 5, "Frequent contact launcher shortcuts", "Show top 3 frequent callers on app icon long-press", settings.showFrequentContactsShortcuts) {
                                scope.launch { settingsRepository.setShowFrequentContactsShortcuts(it) }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        SegmentedSectionLabel("When tapping a contact")
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val actions = com.aura.phone.core.settings.ContactClickAction.entries
                            actions.forEachIndexed { idx, action ->
                                SegmentedListItem(
                                    index = idx,
                                    count = actions.size,
                                    onClick = { scope.launch { settingsRepository.setOnContactClickAction(action) } }
                                ) {
                                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(action.label, fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                        if (settings.onContactClickAction == action) {
                                            LineIcon(R.drawable.ic_line_check, contentDescription = "Selected", tint = palette.primaryText, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        SegmentedSectionLabel("Contact name format")
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val formats = com.aura.phone.core.settings.ContactNameFormat.entries
                            formats.forEachIndexed { idx, fmt ->
                                SegmentedListItem(
                                    index = idx,
                                    count = formats.size,
                                    onClick = { scope.launch { settingsRepository.setContactNameFormat(fmt) } }
                                ) {
                                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(fmt.label, fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                        if (settings.contactNameFormat == fmt) {
                                            LineIcon(R.drawable.ic_line_check, contentDescription = "Selected", tint = palette.primaryText, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }

                        if (saveAccounts.isNotEmpty()) {
                            Spacer(Modifier.height(14.dp))
                            SegmentedSectionLabel("Default save account for new contacts")
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                saveAccounts.forEachIndexed { idx, acc ->
                                    val isSelected = settings.hasDefaultContactAccountChoice &&
                                        settings.defaultContactAccountName == acc.name &&
                                        settings.defaultContactAccountType == acc.type
                                    SegmentedListItem(
                                        index = idx,
                                        count = saveAccounts.size,
                                        onClick = { scope.launch { settingsRepository.setDefaultContactAccount(acc.name, acc.type) } }
                                    ) {
                                        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(acc.label, fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText, modifier = Modifier.weight(1f))
                                            if (isSelected) {
                                                LineIcon(R.drawable.ic_line_check, contentDescription = "Selected", tint = palette.primaryText, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsSubpage.NAVIGATION_GESTURES -> {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            SubpageToggleRow(0, 2, "Reduce motion", "Minimize transition and ring animations", settings.reducedMotion) {
                                scope.launch { settingsRepository.setReducedMotion(it) }
                            }
                            SubpageToggleRow(1, 2, "Open dialpad at launch", stringResource(R.string.settings_open_dialpad_desc, stringResource(R.string.app_name)), settings.openDialpadAtLaunch) {
                                scope.launch { settingsRepository.setOpenDialpadAtLaunch(it) }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        SegmentedSectionLabel("Default start screen")
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val tabs = com.aura.phone.core.settings.DefaultStartTab.entries
                            tabs.forEachIndexed { idx, tab ->
                                SegmentedListItem(
                                    index = idx,
                                    count = tabs.size,
                                    onClick = { scope.launch { settingsRepository.setDefaultStartTab(tab) } }
                                ) {
                                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(tab.label, fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                        if (settings.defaultStartTab == tab) {
                                            LineIcon(R.drawable.ic_line_check, contentDescription = "Selected", tint = palette.primaryText, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsSubpage.SOUND_VIBRATION -> {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            SubpageToggleRow(0, 5, "Dialpad tones", "Play DTMF tones when tapping keypad keys", settings.dialpadTones) {
                                scope.launch { settingsRepository.setDialpadTones(it) }
                            }
                            SubpageToggleRow(1, 5, "Haptic feedback", "Subtle tactile feedback on navigation and dialpad", settings.hapticFeedback) {
                                scope.launch { settingsRepository.setHapticFeedback(it) }
                            }
                            SubpageToggleRow(2, 5, "Vibrate on call answer", "Gentle haptic pulse when outgoing or swapped calls connect", settings.vibrateOnConnect) {
                                scope.launch { settingsRepository.setVibrateOnConnect(it) }
                            }
                            SubpageToggleRow(3, 5, "Vibrate on call end", "Haptic pulse when calls disconnect", settings.vibrateOnDisconnect) {
                                scope.launch { settingsRepository.setVibrateOnDisconnect(it) }
                            }
                            SubpageToggleRow(4, 5, "Max incoming ringtone volume", "Temporarily maximize ringtone during incoming calls unless Silent/Vibrate or DND is active", settings.maxRingtoneVolumeIncoming) {
                                scope.launch { settingsRepository.setMaxRingtoneVolumeIncoming(it) }
                            }
                        }
                    }
                }

                SettingsSubpage.SIM_SELECTION -> {
                    item {
                        val sims = remember { app.telecomController.getAvailablePhoneAccounts() }
                        if (sims.isEmpty()) {
                            EmptySubpageCard("No SIM accounts detected or Phone State permission missing.")
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val count = sims.size + 1
                                SegmentedListItem(
                                    index = 0,
                                    count = count,
                                    onClick = { scope.launch { settingsRepository.setDefaultSimId(null) } }
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        LineIcon(R.drawable.ic_line_sim, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(14.dp))
                                        Text("Ask or use system default", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText, modifier = Modifier.weight(1f))
                                        if (settings.defaultSimId == null) {
                                            LineIcon(R.drawable.ic_line_check, contentDescription = "Selected", tint = palette.primaryText, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                sims.forEachIndexed { idx, sim ->
                                    SegmentedListItem(
                                        index = idx + 1,
                                        count = count,
                                        onClick = { scope.launch { settingsRepository.setDefaultSimId(sim.id) } }
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth().padding(16.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            LineIcon(R.drawable.ic_line_sim, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(20.dp))
                                            Spacer(Modifier.width(14.dp))
                                            Text(sim.label, fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText, modifier = Modifier.weight(1f))
                                            if (settings.defaultSimId == sim.id) {
                                                LineIcon(R.drawable.ic_line_check, contentDescription = "Selected", tint = palette.primaryText, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsSubpage.SPEED_DIAL -> {
                    item {
                        SpeedDialSection(app = app)
                    }
                }

                SettingsSubpage.GROUPS -> {
                    item {
                        val groups by produceState<List<ContactGroupItem>>(emptyList()) {
                            value = app.contactsRepository.getContactGroups()
                        }
                        if (groups.isEmpty()) {
                            EmptySubpageCard("No contact groups found on this device.")
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                groups.forEachIndexed { idx, group ->
                                    SegmentedListItem(index = idx, count = groups.size) {
                                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                            LineIcon(R.drawable.ic_line_contacts, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(20.dp))
                                            Spacer(Modifier.width(14.dp))
                                            Text(group.title, fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsSubpage.CALL_ACTIONS -> {
                    item {
                        QuickRepliesEditorSection(app = app)
                    }
                }

                SettingsSubpage.BACKUP_RESTORE -> {
                    item {
                        BackupRestoreSection(
                            settings = settings,
                            settingsRepository = settingsRepository,
                            app = app
                        )
                    }
                }

                SettingsSubpage.CALL_STATS -> {
                    item {
                        CallStatisticsSection(app = app)
                    }
                }

                SettingsSubpage.TIPS_FEEDBACK -> {
                    item {
                        val tips = listOf(
                            "Long-press 0" to "Insert + for international calls",
                            "Long-press 1" to "Dial your carrier voicemail",
                            "Long-press 2–9" to "Dial assigned Speed Dial contacts",
                            "Incoming call" to "Hold the white ring and slide left to Decline, right to Answer, up for Voicemail, or down for Quick reply. Lifting in the center hides controls.",
                            "In-call more (...)" to "Expand additional controls for Contact, Block, and Call Notes"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            tips.forEachIndexed { idx, (head, desc) ->
                                SegmentedListItem(index = idx, count = tips.size) {
                                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                        Text(head, fontFamily = NeutralSansFamily, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = palette.primaryText)
                                        Spacer(Modifier.height(3.dp))
                                        Text(desc, fontFamily = NeutralSansFamily, fontSize = 13.sp, color = palette.secondaryText)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        val appName = stringResource(R.string.app_name)
                        val feedbackSubject = stringResource(R.string.settings_feedback_subject, appName)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .background(palette.primarySurface)
                                .border(0.75.dp, palette.subtleOutline, CircleShape)
                                .clickable {
                                    val email = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
                                        putExtra(Intent.EXTRA_SUBJECT, feedbackSubject)
                                    }
                                    runCatching { context.startActivity(email) }
                                }
                                .padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Send feedback", fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.primaryText)
                        }
                    }
                }

                SettingsSubpage.APP_INFO -> {
                    item(key = "about_line") {
                        val appName = stringResource(R.string.app_name)
                        val pkgInfo = remember {
                            runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
                        }
                        val versionName = pkgInfo?.versionName ?: "Unknown"
                        val versionCode = remember(pkgInfo) {
                            pkgInfo?.let { PackageInfoCompat.getLongVersionCode(it) }
                        }
                        val isDefault = remember { app.roleManagerHelper.isDefaultDialer() }
                        val isScreening = remember { app.roleManagerHelper.isCallScreeningRoleHeld() }
                        var showLicensesDialog by remember { mutableStateOf(false) }
                        var technicalExpanded by remember { mutableStateOf(false) }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, bottom = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_aura_launcher),
                                contentDescription = "$appName icon",
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(18.dp))
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = appName,
                                fontFamily = EditorialSerifFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 28.sp,
                                lineHeight = 32.sp,
                                color = palette.primaryText
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Version $versionName",
                                style = androidx.compose.ui.text.TextStyle(
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 13.5.sp,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = palette.secondaryText
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Native Android dialer with custom contact posters and local call screening.",
                                fontFamily = NeutralSansFamily,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = palette.tertiaryText,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )
                        }

                        SheetGroupedSurface {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Default dialer", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                Text(
                                    text = if (isDefault) "Active" else "Not set",
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isDefault) palette.incomingMint else palette.secondaryText
                                )
                            }
                            SheetHairlineDivider(startIndent = 16.dp, endIndent = 16.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Call screening", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                Text(
                                    text = if (isScreening) "Active" else "Standard",
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isScreening) palette.incomingMint else palette.secondaryText
                                )
                            }
                            SheetHairlineDivider(startIndent = 16.dp, endIndent = 16.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .clickable(role = Role.Button) { onOpenUpdates() }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Check for updates", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                LineIcon(
                                    iconRes = R.drawable.ic_line_chevron_right,
                                    contentDescription = "Check for updates",
                                    tint = palette.tertiaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            SheetHairlineDivider(startIndent = 16.dp, endIndent = 16.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .clickable(role = Role.Button) { showLicensesDialog = true }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Open-source licenses", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                LineIcon(
                                    iconRes = R.drawable.ic_line_chevron_right,
                                    contentDescription = "View licenses",
                                    tint = palette.tertiaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        SheetGroupedSurface {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .clickable(role = Role.Button) { technicalExpanded = !technicalExpanded }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Technical information", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                LineIcon(
                                    iconRes = R.drawable.ic_line_chevron_down,
                                    contentDescription = if (technicalExpanded) "Collapse technical information" else "Expand technical information",
                                    tint = palette.tertiaryText,
                                    modifier = Modifier
                                        .size(19.dp)
                                        .rotate(if (technicalExpanded) 180f else 0f)
                                )
                            }
                            AnimatedVisibility(
                                visible = technicalExpanded,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SheetHairlineDivider(startIndent = 16.dp, endIndent = 16.dp)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 50.dp)
                                            .clickable(role = Role.Button) {
                                                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Package identifier", context.packageName))
                                                Toast.makeText(context, "Package ID copied", Toast.LENGTH_SHORT).show()
                                            }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Package ID", fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.secondaryText)
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = context.packageName,
                                                fontFamily = NeutralSansFamily,
                                                fontSize = 13.5.sp,
                                                color = palette.primaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            LineIcon(
                                                iconRes = R.drawable.ic_line_copy,
                                                contentDescription = "Copy package identifier",
                                                tint = palette.tertiaryText,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                    if (versionCode != null) {
                                        SheetHairlineDivider(startIndent = 16.dp, endIndent = 16.dp)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Build", fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.secondaryText)
                                            Text(
                                                text = "$versionName ($versionCode)",
                                                style = androidx.compose.ui.text.TextStyle(
                                                    fontFamily = NeutralSansFamily,
                                                    fontSize = 13.5.sp,
                                                    fontFeatureSettings = "tnum"
                                                ),
                                                color = palette.primaryText
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (showLicensesDialog) {
                            val notices = listOf(
                                "Google libphonenumber — Apache License 2.0",
                                "ez-vcard — BSD 2-Clause License (Copyright (c) 2012-2024, Michael Angstadt)",
                                "ZXing Core — Apache License 2.0",
                                "AndroidX & Jetpack Compose — Apache License 2.0",
                                "Kotlin & Coroutines — Apache License 2.0",
                                "Coil Compose — Apache License 2.0"
                            )
                            AlertDialog(
                                onDismissRequest = { showLicensesDialog = false },
                                containerColor = palette.bottomSheet,
                                title = {
                                    Text("Open-source licenses", fontFamily = EditorialSerifFamily, color = palette.primaryText)
                                },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        notices.forEach { notice ->
                                            Text(notice, fontFamily = NeutralSansFamily, fontSize = 13.sp, color = palette.secondaryText)
                                        }
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = { showLicensesDialog = false }) {
                                        Text("Close", color = palette.primaryText, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            )
                        }

                        if (app.callingDiagnostics.isEnabled) {
                            Spacer(Modifier.height(14.dp))
                            SegmentedSectionLabel("Developer")
                            SheetGroupedSurface {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .clickable(role = Role.Button, onClick = onOpenDiagnostics)
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Call diagnostics", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                        Text("Debug-only Telecom state & event log", fontFamily = NeutralSansFamily, fontSize = 12.5.sp, color = palette.secondaryText)
                                    }
                                    LineIcon(
                                        iconRes = R.drawable.ic_line_chevron_right,
                                        contentDescription = "Open diagnostics",
                                        tint = palette.tertiaryText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                SettingsSubpage.CALL_DIAGNOSTICS -> {
                    item {
                        CallDiagnosticsSection(app = app)
                    }
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun SubpageToggleRow(
    index: Int,
    count: Int,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalAuraPalette.current
    SegmentedListItem(index = index, count = count) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.primaryText,
                    checkedTrackColor = palette.characterPink.copy(alpha = 0.72f),
                    checkedBorderColor = Color.Transparent,
                    uncheckedThumbColor = palette.secondaryText,
                    uncheckedTrackColor = palette.secondarySurface,
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }
    }
}

@Composable
private fun SpeedDialSection(app: AuraApplication) {
    val palette = LocalAuraPalette.current
    val slots by app.callExtrasRepository.speedDialSlots.collectAsState(initial = emptyMap())
    var editingDigit by remember { mutableStateOf<Char?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val digits = ('2'..'9').toList()
        digits.forEachIndexed { idx, digit ->
            val slot = slots[digit]
            SegmentedListItem(
                index = idx,
                count = digits.size,
                onClick = { editingDigit = digit }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(palette.secondarySurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(digit.toString(), fontFamily = EditorialSerifFamily, fontSize = 18.sp, color = palette.primaryText)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = slot?.displayName ?: "Not assigned",
                            fontFamily = NeutralSansFamily,
                            fontSize = 15.sp,
                            color = if (slot != null) palette.primaryText else palette.tertiaryText
                        )
                        if (slot != null) {
                            Text(slot.number, fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                        }
                    }
                    if (slot != null) {
                        IconButton(onClick = { app.callExtrasRepository.clearSpeedDial(digit) }) {
                            LineIcon(R.drawable.ic_line_delete, contentDescription = "Clear slot $digit", tint = palette.secondaryText, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    editingDigit?.let { digit ->
        val existing = slots[digit]
        val allContacts by remember { app.contactsRepository.getContacts() }.collectAsState(initial = emptyList())
        var showContactPicker by remember(digit) { mutableStateOf(false) }
        var numberInput by remember(digit) { mutableStateOf(existing?.number.orEmpty()) }
        var nameInput by remember(digit) { mutableStateOf(existing?.displayName.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editingDigit = null },
            containerColor = palette.bottomSheet,
            title = { Text("Speed dial $digit", fontFamily = EditorialSerifFamily, color = palette.primaryText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (allContacts.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.primarySurface)
                                .border(0.75.dp, palette.subtleOutline, RoundedCornerShape(12.dp))
                                .clickable { showContactPicker = !showContactPicker }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = if (showContactPicker) "Hide contact picker" else "Choose from contacts (${allContacts.size})",
                                fontFamily = NeutralSansFamily,
                                fontSize = 13.sp,
                                color = palette.primaryText
                            )
                        }
                    }
                    if (showContactPicker) {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            val callableContacts = allContacts.filter { it.primaryPhone != null }
                            itemsIndexed(callableContacts) { cIdx, c ->
                                val phoneNum = c.primaryPhone?.number.orEmpty()
                                SegmentedListItem(
                                    index = cIdx,
                                    count = callableContacts.size,
                                    onClick = {
                                        nameInput = c.displayName
                                        numberInput = phoneNum
                                        showContactPicker = false
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(c.displayName, fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        Spacer(Modifier.width(8.dp))
                                        Text(phoneNum, fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                                    }
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Name", color = palette.secondaryText) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = palette.primaryText,
                            unfocusedTextColor = palette.primaryText,
                            focusedBorderColor = palette.primaryText,
                            unfocusedBorderColor = palette.subtleOutline
                        )
                    )
                    OutlinedTextField(
                        value = numberInput,
                        onValueChange = { numberInput = it },
                        label = { Text("Phone number", color = palette.secondaryText) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = palette.primaryText,
                            unfocusedTextColor = palette.primaryText,
                            focusedBorderColor = palette.primaryText,
                            unfocusedBorderColor = palette.subtleOutline
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = numberInput.isNotBlank() || existing != null,
                    onClick = {
                        app.callExtrasRepository.setSpeedDial(digit, numberInput.trim(), nameInput.trim())
                        editingDigit = null
                    }
                ) {
                    Text(if (numberInput.isBlank() && existing != null) "Clear" else "Save", color = palette.primaryText, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingDigit = null }) {
                    Text("Cancel", color = palette.secondaryText)
                }
            }
        )
    }
}

@Composable
private fun QuickRepliesEditorSection(app: AuraApplication) {
    val palette = LocalAuraPalette.current
    val replies by app.callExtrasRepository.quickReplies.collectAsState(initial = emptyList())
    var newReply by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SegmentedSectionLabel("Quick reply messages")
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            replies.forEachIndexed { idx, msg ->
                SegmentedListItem(index = idx, count = replies.size) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(msg, fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.primaryText, modifier = Modifier.weight(1f))
                        if (replies.size > 1) {
                            IconButton(onClick = { app.callExtrasRepository.updateQuickReplies(replies - msg) }) {
                                LineIcon(R.drawable.ic_line_close, contentDescription = "Remove", tint = palette.secondaryText, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
        OutlinedTextField(
            value = newReply,
            onValueChange = { newReply = it },
            placeholder = { Text("Add quick reply message", color = palette.tertiaryText) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = palette.primaryText,
                unfocusedTextColor = palette.primaryText,
                focusedBorderColor = palette.primaryText,
                unfocusedBorderColor = palette.subtleOutline
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(palette.primarySurface)
                .border(0.75.dp, palette.subtleOutline, CircleShape)
                .clickable(enabled = newReply.isNotBlank()) {
                    app.callExtrasRepository.updateQuickReplies(replies + newReply.trim())
                    newReply = ""
                }
                .padding(vertical = 13.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("Add response", fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.primaryText)
        }
    }
}

@Composable
private fun BackupRestoreSection(
    settings: AppSettings,
    settingsRepository: SettingsRepository,
    app: AuraApplication
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allContacts by remember { app.contactsRepository.getContacts() }.collectAsState(initial = emptyList())
    val allCallGroups by remember { app.callLogRepository.getCallLogs(CallLogFilter.ALL, groupSubsequent = false) }.collectAsState(initial = emptyList())

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val exported = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = app.callExtrasRepository.exportBackupJson(settings)
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                            out.flush()
                        } != null
                    }.getOrDefault(false)
                }
                Toast.makeText(
                    context,
                    if (exported) "Backup exported" else "Export failed",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val imported = withContext(Dispatchers.IO) {
                    runCatching {
                        val maxBytes = 2 * 1024 * 1024
                        val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                            val buf = ByteArray(8192)
                            val out = java.io.ByteArrayOutputStream()
                            var total = 0
                            while (true) {
                                val n = stream.read(buf)
                                if (n <= 0) break
                                total += n
                                if (total > maxBytes) return@use null
                                out.write(buf, 0, n)
                            }
                            out.toString(Charsets.UTF_8.name())
                        }
                        text?.let { app.callExtrasRepository.importBackupJson(it, settings) }
                    }.getOrNull()
                }
                if (imported != null) {
                    settingsRepository.updateSettings(imported)
                    Toast.makeText(context, "Backup restored", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Invalid or oversized backup file", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val exportVcfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-vcard")) { uri ->
        if (uri != null) {
            scope.launch {
                val count = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            com.aura.phone.core.contacts.VcfContactService.exportContactsToStream(
                                contacts = allContacts,
                                contactsRepository = app.contactsRepository,
                                outputStream = out
                            )
                        } ?: 0
                    }.getOrDefault(0)
                }
                Toast.makeText(
                    context,
                    if (count > 0) "Exported $count contacts" else "No contacts exported",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val importVcfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            com.aura.phone.core.contacts.VcfContactService.importVcfStream(
                                contactsRepository = app.contactsRepository,
                                existingContacts = allContacts,
                                inputStream = stream,
                                accountName = settings.defaultContactAccountName,
                                accountType = settings.defaultContactAccountType
                            )
                        }
                    }.getOrNull()
                }
                val msg = if (result != null) {
                    "Imported ${result.imported}, skipped ${result.skippedDuplicates} duplicates"
                } else {
                    "Failed to import .vcf file"
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val exportCallLogLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val records = allCallGroups.flatMap { it.records }
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = com.aura.phone.core.calllog.CallLogBackupService.exportToJson(records)
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                            out.flush()
                        } != null
                    }.getOrDefault(false)
                }
                Toast.makeText(
                    context,
                    if (ok) "Exported ${records.size} call records" else "Call history export failed",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val importCallLogLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val count = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val entries = com.aura.phone.core.calllog.CallLogBackupService.parseFromJson(text)
                        com.aura.phone.core.calllog.CallLogBackupService.restoreEntries(context, entries)
                    }.getOrDefault(0)
                }
                Toast.makeText(
                    context,
                    if (count > 0) "Restored $count call records" else "No new call records restored",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SegmentedSectionLabel("App settings & notes")
            SegmentedListItem(
                index = 0,
                count = 2,
                onClick = { exportLauncher.launch("line_backup.json") }
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Export settings & notes", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                    Spacer(Modifier.height(2.dp))
                    Text("Save preferences, speed dial, quick replies, and call notes to JSON", fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                }
            }
            SegmentedListItem(
                index = 1,
                count = 2,
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) }
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Restore settings & notes", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                    Spacer(Modifier.height(2.dp))
                    Text(stringResource(R.string.settings_import_backup_desc, stringResource(R.string.app_name)), fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SegmentedSectionLabel("Contacts (.vcf)")
            SegmentedListItem(
                index = 0,
                count = 2,
                onClick = { exportVcfLauncher.launch("line_contacts.vcf") }
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Export contacts (.vcf)", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                    Spacer(Modifier.height(2.dp))
                    Text("Save all ${allContacts.size} contacts in portable vCard 4.0 format", fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                }
            }
            SegmentedListItem(
                index = 1,
                count = 2,
                onClick = { importVcfLauncher.launch(arrayOf("text/x-vcard", "text/vcard", "*/*")) }
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Import contacts (.vcf)", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                    Spacer(Modifier.height(2.dp))
                    Text("Import vCard contacts while automatically skipping duplicates", fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SegmentedSectionLabel("Call history (.json)")
            SegmentedListItem(
                index = 0,
                count = 2,
                onClick = { exportCallLogLauncher.launch("line_call_history.json") }
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Export call history", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                    Spacer(Modifier.height(2.dp))
                    Text("Save call log entries to portable JSON", fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                }
            }
            SegmentedListItem(
                index = 1,
                count = 2,
                onClick = { importCallLogLauncher.launch(arrayOf("application/json", "text/plain")) }
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Restore call history", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                    Spacer(Modifier.height(2.dp))
                    Text("Restore missing calls into device CallLog", fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                }
            }
        }
    }
}

@Composable
private fun CallStatisticsSection(app: AuraApplication) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val logs by remember { app.callLogRepository.getCallLogs(CallLogFilter.ALL) }.collectAsState(initial = emptyList())
    var resumeTick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var selectedPeriod by androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableStateOf(CallStatisticsPeriod.ALL_TIME)
    }

    var loadState by remember { mutableStateOf<CallStatisticsLoadState>(CallStatisticsLoadState.Loading) }
    androidx.compose.runtime.LaunchedEffect(logs, resumeTick) {
        loadState = withContext(Dispatchers.IO) { queryRawCallStatistics(context) }
    }

    CallStatisticsOverviewContent(
        loadState = loadState,
        selectedPeriod = selectedPeriod,
        onSelectPeriod = { selectedPeriod = it }
    )
}

@Composable
internal fun CallStatisticsOverviewContent(
    loadState: CallStatisticsLoadState,
    selectedPeriod: CallStatisticsPeriod,
    onSelectPeriod: (CallStatisticsPeriod) -> Unit
) {
    val palette = LocalAuraPalette.current
    val locale = java.util.Locale.getDefault()
    val intFormat = remember(locale) { java.text.NumberFormat.getIntegerInstance(locale) }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // Compact Period Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.primarySurface)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CallStatisticsPeriod.entries.forEach { period ->
                val selected = period == selectedPeriod
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) palette.secondarySurface else Color.Transparent)
                        .clickable(role = Role.Tab) { onSelectPeriod(period) }
                        .padding(horizontal = 8.dp, vertical = 10.dp)
                        .testTag("stats_period_${period.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = period.label,
                        fontFamily = NeutralSansFamily,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 13.sp,
                        color = if (selected) palette.primaryText else palette.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        when (loadState) {
            CallStatisticsLoadState.Loading -> {
                EmptySubpageCard("Loading call statistics…")
            }
            CallStatisticsLoadState.PermissionDenied -> {
                EmptySubpageCard("Call log permission is required to view call statistics.")
            }
            CallStatisticsLoadState.Error -> {
                EmptySubpageCard("Unable to read device call log right now.")
            }
            is CallStatisticsLoadState.Loaded -> {
                val summary = remember(loadState.rows, selectedPeriod) {
                    computeCallStatistics(loadState.rows, selectedPeriod)
                }
                if (summary.totalCalls == 0L) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "${intFormat.format(0)} total calls",
                            style = TextStyle(
                                fontFamily = EditorialSerifFamily,
                                fontSize = 34.sp,
                                lineHeight = 38.sp,
                                fontFeatureSettings = "tnum",
                                platformStyle = AuraPlatformTextStyle
                            ),
                            color = palette.primaryText
                        )
                        Text(
                            text = "0s total recorded duration · ${summary.scopeDescription}",
                            fontFamily = NeutralSansFamily,
                            fontSize = 13.sp,
                            color = palette.secondaryText
                        )
                        Spacer(Modifier.height(6.dp))
                        EmptySubpageCard("No calls logged for ${selectedPeriod.label.lowercase(locale)}.")
                    }
                } else {
                    val segments = remember(summary, palette) {
                        buildList {
                            add(StatsBreakdownEntry("Outgoing", summary.outgoingCalls, palette.outgoingLavender))
                            add(StatsBreakdownEntry("Incoming", summary.incomingCalls, palette.incomingMint))
                            add(StatsBreakdownEntry("Missed / declined", summary.missedDeclinedCalls, palette.missedCallRed))
                            if (summary.blockedCalls > 0L) {
                                add(StatsBreakdownEntry("Blocked", summary.blockedCalls, palette.blockedMauve))
                            }
                            if (summary.otherCalls > 0L) {
                                add(StatsBreakdownEntry("Other", summary.otherCalls, palette.tertiaryText))
                            }
                        }
                    }

                    // Hero Summary Block
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${intFormat.format(summary.totalCalls)} total calls",
                            style = TextStyle(
                                fontFamily = EditorialSerifFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 36.sp,
                                lineHeight = 40.sp,
                                fontFeatureSettings = "tnum",
                                platformStyle = AuraPlatformTextStyle
                            ),
                            color = palette.primaryText,
                            modifier = Modifier.testTag("stats_total_calls")
                        )
                        Text(
                            text = "${formatStatisticsDuration(summary.totalDurationSeconds)} total recorded duration · ${summary.scopeDescription}",
                            style = TextStyle(
                                fontFamily = NeutralSansFamily,
                                fontSize = 13.5.sp,
                                fontFeatureSettings = "tnum",
                                platformStyle = AuraPlatformTextStyle
                            ),
                            color = palette.secondaryText,
                            modifier = Modifier.testTag("stats_total_duration")
                        )
                    }

                    // Breakdown + Proportional Bar
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SegmentedSectionLabel("Call breakdown")

                        val barAccessibilityDesc = remember(segments, summary.totalCalls) {
                            segments.joinToString(", ") { seg ->
                                val pct = (seg.count * 100.0) / summary.totalCalls
                                "${seg.label}: ${intFormat.format(seg.count)} (${String.format(locale, "%.1f%%", pct)})"
                            }
                        }
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .semantics { contentDescription = barAccessibilityDesc }
                                .testTag("stats_proportion_bar")
                        ) {
                            val radius = CornerRadius(size.height / 2f, size.height / 2f)
                            drawRoundRect(
                                color = palette.secondarySurface,
                                size = size,
                                cornerRadius = radius
                            )
                            clipRect(0f, 0f, size.width, size.height) {
                                val nonZero = segments.filter { it.count > 0L }
                                var xOffset = 0f
                                val gapPx = if (nonZero.size > 1) 2.dp.toPx() else 0f
                                val usableWidth = (size.width - gapPx * (nonZero.size - 1)).coerceAtLeast(0f)
                                nonZero.forEachIndexed { idx, seg ->
                                    val w = if (idx == nonZero.lastIndex) {
                                        (size.width - xOffset).coerceAtLeast(0f)
                                    } else {
                                        usableWidth * (seg.count.toFloat() / summary.totalCalls.toFloat())
                                    }
                                    if (w > 0f) {
                                        drawRoundRect(
                                            color = seg.color,
                                            topLeft = Offset(xOffset, 0f),
                                            size = Size(w, size.height),
                                            cornerRadius = radius
                                        )
                                        xOffset += w + gapPx
                                    }
                                }
                            }
                        }

                        // Borderless aligned breakdown list
                        Column(modifier = Modifier.fillMaxWidth()) {
                            segments.forEachIndexed { idx, seg ->
                                val pctText = String.format(locale, "%.1f%%", (seg.count * 100.0) / summary.totalCalls)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .padding(horizontal = 4.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(seg.color)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = seg.label,
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 15.sp,
                                        color = palette.primaryText,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = intFormat.format(seg.count),
                                        style = TextStyle(
                                            fontFamily = NeutralSansFamily,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 15.sp,
                                            fontFeatureSettings = "tnum",
                                            platformStyle = AuraPlatformTextStyle
                                        ),
                                        color = palette.primaryText,
                                        textAlign = TextAlign.End
                                    )
                                    Spacer(Modifier.width(14.dp))
                                    Text(
                                        text = pctText,
                                        style = TextStyle(
                                            fontFamily = NeutralSansFamily,
                                            fontSize = 13.sp,
                                            fontFeatureSettings = "tnum",
                                            platformStyle = AuraPlatformTextStyle
                                        ),
                                        color = palette.secondaryText,
                                        modifier = Modifier.width(50.dp),
                                        textAlign = TextAlign.End
                                    )
                                }
                                if (idx < segments.lastIndex) {
                                    SheetHairlineDivider()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class StatsBreakdownEntry(
    val label: String,
    val count: Long,
    val color: Color
)

@Composable
internal fun EmptySubpageCard(message: String) {
    val palette = LocalAuraPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(palette.primarySurface)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(message, fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.secondaryText)
    }
}
