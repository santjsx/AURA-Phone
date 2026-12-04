package com.aura.phone.ui.spam

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.annotation.DrawableRes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import com.aura.phone.R
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aura.phone.AuraApplication
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.MonochromeSearchField
import com.aura.phone.core.designsystem.components.SegmentedListItem
import com.aura.phone.core.designsystem.components.SegmentedSectionLabel
import com.aura.phone.core.designsystem.components.modalTouchBoundary
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.LocalReducedMotion
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.vicePageBackground
import com.aura.phone.core.screening.model.BlockedNumberItem
import com.aura.phone.core.screening.model.ReputationDatabaseStatus
import com.aura.phone.core.screening.model.ScreeningAction
import com.aura.phone.core.screening.model.ScreeningLogEntry
import com.aura.phone.core.screening.model.ScreeningReason
import com.aura.phone.core.screening.model.ScreeningSettings
import com.aura.phone.core.screening.model.SpamProtectionLevel
import com.aura.phone.core.screening.model.TrustedNumberItem
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SpamSubpage {
    MAIN,
    BLOCKED_CALLS,
    BLOCKED_NUMBERS,
    TRUSTED_NUMBERS
}

private enum class BlockedHistoryFilter(val label: String) {
    ALL("All filtered"),
    AUTO_BLOCKED("Auto-blocked"),
    SILENCED("Silenced"),
    MANUAL("Manual")
}

@Composable
fun SpamShieldScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val app = context.applicationContext as AuraApplication
    val spamRepo = app.spamShieldRepository
    val roleManager = app.roleManagerHelper
    val scope = rememberCoroutineScope()

    val settings by spamRepo.getSettings().collectAsState(initial = ScreeningSettings())
    val blockedList by spamRepo.getBlockedNumbers().collectAsState(initial = emptyList())
    val trustedList by spamRepo.getTrustedNumbers().collectAsState(initial = emptyList())
    val logs by spamRepo.getScreeningLogs().collectAsState(initial = emptyList())

    var activeSubpage by remember { mutableStateOf(SpamSubpage.MAIN) }
    var isScreeningRoleHeld by remember { mutableStateOf(roleManager.isCallScreeningRoleHeld()) }
    var dbStatus by remember { mutableStateOf<ReputationDatabaseStatus?>(null) }

    var showAddBlockedDialog by remember { mutableStateOf(false) }
    var showAddTrustedDialog by remember { mutableStateOf(false) }
    var showAddPrefixDialog by remember { mutableStateOf(false) }
    var showUnknownRuleWarning by remember { mutableStateOf(false) }
    var showClearLogsDialog by remember { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }

    LaunchedEffect(blockedList.size, trustedList.size, logs.size, activeSubpage) {
        dbStatus = spamRepo.getDatabaseStatus()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isScreeningRoleHeld = roleManager.isCallScreeningRoleHeld()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val predictiveBackMod = com.aura.phone.ui.navigation.rememberPredictiveBackModifier(enabled = true) {
        when {
            showAddBlockedDialog -> showAddBlockedDialog = false
            showAddTrustedDialog -> showAddTrustedDialog = false
            showAddPrefixDialog -> showAddPrefixDialog = false
            showUnknownRuleWarning -> showUnknownRuleWarning = false
            showClearLogsDialog -> showClearLogsDialog = false
            showClearDataDialog -> showClearDataDialog = false
            activeSubpage != SpamSubpage.MAIN -> activeSubpage = SpamSubpage.MAIN
            else -> onNavigateBack()
        }
    }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        isScreeningRoleHeld = roleManager.isCallScreeningRoleHeld()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .modalTouchBoundary()
            .then(predictiveBackMod)
            .vicePageBackground()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = {
                    if (activeSubpage != SpamSubpage.MAIN) activeSubpage = SpamSubpage.MAIN
                    else onNavigateBack()
                },
                modifier = Modifier.size(48.dp)
            ) {
                LineIcon(R.drawable.ic_line_back, contentDescription = "Back", tint = palette.primaryText)
            }

            if (activeSubpage == SpamSubpage.BLOCKED_NUMBERS) {
                AddPillButton("Add number") { showAddBlockedDialog = true }
            } else if (activeSubpage == SpamSubpage.TRUSTED_NUMBERS) {
                AddPillButton("Add trusted") { showAddTrustedDialog = true }
            }
        }

        AnimatedContent(
            targetState = activeSubpage,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                } else {
                    val forward = targetState != SpamSubpage.MAIN
                    val spec = tween<androidx.compose.ui.unit.IntOffset>(220, easing = FastOutSlowInEasing)
                    if (forward) {
                        (slideInHorizontally(spec) { it / 5 } + fadeIn(tween(180))) togetherWith
                            (slideOutHorizontally(spec) { -it / 8 } + fadeOut(tween(140)))
                    } else {
                        (slideInHorizontally(spec) { -it / 6 } + fadeIn(tween(180))) togetherWith
                            (slideOutHorizontally(spec) { it / 5 } + fadeOut(tween(140)))
                    }
                }
            },
            label = "SpamSubpageNav"
        ) { page ->
            when (page) {
                SpamSubpage.MAIN -> SpamMainSettingsPage(
                    settings = settings,
                    isScreeningRoleHeld = isScreeningRoleHeld,
                    blockedCount = blockedList.size,
                    trustedCount = trustedList.size,
                    logsCount = logs.size,
                    dbStatus = dbStatus,
                    onRequestRole = { roleManager.requestCallScreeningRole(roleLauncher) },
                    onUpdateSettings = { updated -> scope.launch { spamRepo.updateSettings(updated) } },
                    onPromptBlockUnknown = { showUnknownRuleWarning = true },
                    onOpenBlockedCalls = { activeSubpage = SpamSubpage.BLOCKED_CALLS },
                    onOpenBlockedNumbers = { activeSubpage = SpamSubpage.BLOCKED_NUMBERS },
                    onOpenTrustedNumbers = { activeSubpage = SpamSubpage.TRUSTED_NUMBERS },
                    onPromptAddPrefix = { showAddPrefixDialog = true },
                    onRemovePrefix = { prefix ->
                        scope.launch {
                            spamRepo.updateSettings(settings.copy(blockedPrefixes = settings.blockedPrefixes - prefix))
                        }
                    },
                    onPromptClearData = { showClearDataDialog = true }
                )

                SpamSubpage.BLOCKED_CALLS -> BlockedCallHistoryPage(
                    logs = logs,
                    onMarkNotSpam = { entry, allowlist ->
                        scope.launch {
                            spamRepo.markNotSpam(entry.number, addToAllowlist = allowlist)
                        }
                    },
                    onClearLogs = { showClearLogsDialog = true }
                )

                SpamSubpage.BLOCKED_NUMBERS -> BlockedNumbersManagePage(
                    blockedList = blockedList,
                    blockedPrefixes = settings.blockedPrefixes,
                    onUnblock = { item -> scope.launch { spamRepo.unblockNumber(item.number) } },
                    onAddPrefix = { showAddPrefixDialog = true },
                    onRemovePrefix = { prefix ->
                        scope.launch {
                            spamRepo.updateSettings(settings.copy(blockedPrefixes = settings.blockedPrefixes - prefix))
                        }
                    }
                )

                SpamSubpage.TRUSTED_NUMBERS -> TrustedNumbersManagePage(
                    trustedList = trustedList,
                    onRemoveTrusted = { item -> scope.launch { spamRepo.untrustNumber(item.number) } }
                )
            }
        }
    }

    if (showUnknownRuleWarning) {
        AlertDialog(
            onDismissRequest = { showUnknownRuleWarning = false },
            containerColor = palette.bottomSheet,
            title = {
                Text("Block all unsaved numbers?", fontFamily = EditorialSerifFamily, color = palette.primaryText)
            },
            text = {
                Text(
                    "Blocking every number outside your contacts can reject important legitimate calls from banks, delivery agents, hospitals, recruiters, government offices, and family members using new numbers.\n\nConsider using Balanced or Strict spam protection, or Silence unsaved numbers instead.",
                    fontFamily = NeutralSansFamily,
                    fontSize = 13.5.sp,
                    color = palette.secondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        spamRepo.updateSettings(settings.copy(blockUnknownNumbers = true, silenceUnknownNumbers = false))
                    }
                    showUnknownRuleWarning = false
                }) {
                    Text("Enable anyway", color = palette.missedCallRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnknownRuleWarning = false }) {
                    Text("Cancel", color = palette.secondaryText)
                }
            }
        )
    }

    if (showAddBlockedDialog) {
        AddPhoneRuleDialog(
            title = "Block phone number",
            primaryLabel = "Phone number",
            secondaryLabel = "Reason (optional)",
            confirmLabel = "Block",
            isDestructive = true,
            onDismiss = { showAddBlockedDialog = false },
            onConfirm = { number, reason ->
                scope.launch {
                    spamRepo.blockNumber(number, reason.ifBlank { null })
                    showAddBlockedDialog = false
                }
            }
        )
    }

    if (showAddTrustedDialog) {
        AddPhoneRuleDialog(
            title = "Add trusted number",
            primaryLabel = "Phone number",
            secondaryLabel = "Label (e.g. Clinic, Courier)",
            confirmLabel = "Trust",
            isDestructive = false,
            onDismiss = { showAddTrustedDialog = false },
            onConfirm = { number, label ->
                scope.launch {
                    spamRepo.trustNumber(number, label.ifBlank { null })
                    showAddTrustedDialog = false
                }
            }
        )
    }

    if (showAddPrefixDialog) {
        AddPhoneRuleDialog(
            title = "Block number prefix",
            primaryLabel = "Prefix (min 4 digits, e.g. +1800 or 140)",
            secondaryLabel = null,
            confirmLabel = "Add rule",
            isDestructive = true,
            warningText = "Broad prefix rules can block legitimate businesses, banks, hospitals, or government offices using that prefix.",
            minDigits = 4,
            onDismiss = { showAddPrefixDialog = false },
            onConfirm = { prefix, _ ->
                scope.launch {
                    val clean = prefix.trim()
                    if (clean.filter { it.isDigit() }.length >= 4) {
                        spamRepo.updateSettings(
                            settings.copy(blockedPrefixes = (settings.blockedPrefixes + clean).distinct())
                        )
                    }
                    showAddPrefixDialog = false
                }
            }
        )
    }

    if (showClearLogsDialog) {
        AlertDialog(
            onDismissRequest = { showClearLogsDialog = false },
            containerColor = palette.bottomSheet,
            title = { Text("Clear blocked call history?", fontFamily = EditorialSerifFamily, color = palette.primaryText) },
            text = { Text("Remove all locally recorded screening log entries.", fontFamily = NeutralSansFamily, color = palette.secondaryText) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        spamRepo.clearScreeningLogs()
                        showClearLogsDialog = false
                    }
                }) {
                    Text("Clear", color = palette.missedCallRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearLogsDialog = false }) {
                    Text("Cancel", color = palette.secondaryText)
                }
            }
        )
    }

    if (showClearDataDialog) {
        AlertDialog(
            onDismissRequest = { showClearDataDialog = false },
            containerColor = palette.bottomSheet,
            title = { Text("Clear local reputation data?", fontFamily = EditorialSerifFamily, color = palette.primaryText) },
            text = {
                Text(
                    "Deletes cached spam classifications and screening logs stored on this device. Your manual blocklist and trusted numbers stay intact.",
                    fontFamily = NeutralSansFamily,
                    color = palette.secondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        spamRepo.clearAllScreeningData()
                        dbStatus = spamRepo.getDatabaseStatus()
                        showClearDataDialog = false
                    }
                }) {
                    Text("Delete data", color = palette.missedCallRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDataDialog = false }) {
                    Text("Cancel", color = palette.secondaryText)
                }
            }
        )
    }
}

@Composable
private fun SpamMainSettingsPage(
    settings: ScreeningSettings,
    isScreeningRoleHeld: Boolean,
    blockedCount: Int,
    trustedCount: Int,
    logsCount: Int,
    dbStatus: ReputationDatabaseStatus?,
    onRequestRole: () -> Unit,
    onUpdateSettings: (ScreeningSettings) -> Unit,
    onPromptBlockUnknown: () -> Unit,
    onOpenBlockedCalls: () -> Unit,
    onOpenBlockedNumbers: () -> Unit,
    onOpenTrustedNumbers: () -> Unit,
    onPromptAddPrefix: () -> Unit,
    onRemovePrefix: (String) -> Unit,
    onPromptClearData: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val statusSummary = when {
        !isScreeningRoleHeld && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
            "Call-screening permission required"
        !settings.enabled ->
            "Protection paused"
        dbStatus?.isExternalProviderConfigured == true ->
            "Protection active"
        else ->
            "Local protection active"
    }
    val statusSubtext = when {
        !isScreeningRoleHeld && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
            "Grant the Call Screening role to enable native pre-ring filtering"
        !settings.enabled ->
            "Turn on protection to screen incoming calls"
        dbStatus?.isExternalProviderConfigured == true ->
            "Native screening & ${dbStatus.externalProviderName ?: "reputation provider"} active"
        else ->
            "On-device screening active · Global reputation provider unavailable"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "spam_header") {
            Column {
                Text(
                    text = "Caller ID & spam",
                    fontFamily = EditorialSerifFamily,
                    fontSize = 34.sp,
                    lineHeight = 40.sp,
                    color = palette.primaryText
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Local caller verification, spam protection, and blocklists",
                    fontFamily = NeutralSansFamily,
                    fontSize = 13.sp,
                    color = palette.secondaryText
                )
            }
        }

        // Honest Protection Status Card
        item(key = "spam_status") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.primarySurface)
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(palette.secondarySurface),
                            contentAlignment = Alignment.Center
                        ) {
                            LineIcon(
                                iconRes = R.drawable.ic_line_shield,
                                contentDescription = null,
                                tint = if (isScreeningRoleHeld && settings.enabled) palette.callGreen else palette.primaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = statusSummary,
                                fontFamily = NeutralSansFamily,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.primaryText
                            )
                            Text(
                                text = statusSubtext,
                                fontFamily = NeutralSansFamily,
                                fontSize = 12.sp,
                                color = if (isScreeningRoleHeld && settings.enabled) palette.callGreen else palette.secondaryText
                            )
                        }
                    }

                    Switch(
                        checked = settings.enabled,
                        onCheckedChange = { onUpdateSettings(settings.copy(enabled = it)) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = palette.background,
                            checkedTrackColor = palette.primaryText,
                            uncheckedThumbColor = palette.secondaryText,
                            uncheckedTrackColor = palette.secondarySurface
                        )
                    )
                }

                if (!isScreeningRoleHeld && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.secondarySurface)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            LineIcon(R.drawable.ic_line_warning, contentDescription = null, tint = palette.holdAmber, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Call-screening role is required to block or silence calls before ringing",
                                fontFamily = NeutralSansFamily,
                                fontSize = 12.sp,
                                color = palette.primaryText
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(palette.primaryText)
                                .clickable { onRequestRole() }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Enable", fontFamily = NeutralSansFamily, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.background)
                        }
                    }
                }
            }
        }

        // Protection Level Selector (Off, Basic, Balanced, Strict)
        item(key = "protection_levels") {
            SegmentedSectionLabel("Protection level")
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val levels = SpamProtectionLevel.entries
                levels.forEachIndexed { idx, level ->
                    val selected = settings.protectionLevel == level
                    SegmentedListItem(
                        index = idx,
                        count = levels.size,
                        containerColor = if (selected) palette.secondarySurface else palette.primarySurface,
                        onClick = { onUpdateSettings(settings.copy(protectionLevel = level)) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 66.dp)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = level.title,
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 15.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = palette.primaryText
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = level.description,
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 12.sp,
                                    color = palette.secondaryText
                                )
                            }
                            Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                                if (selected) {
                                    LineIcon(R.drawable.ic_line_check, contentDescription = "Selected", tint = palette.primaryText, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Lists & History Navigation
        item(key = "lists_history") {
            SegmentedSectionLabel("Lists & call history")
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SpamNavRow(0, 3, "Blocked calls", "$logsCount filtered call events logged", R.drawable.ic_line_recent, onOpenBlockedCalls)
                SpamNavRow(1, 3, "Blocked numbers", "$blockedCount manually blocked numbers", R.drawable.ic_line_block, onOpenBlockedNumbers)
                SpamNavRow(2, 3, "Trusted numbers", "$trustedCount allowlisted numbers", R.drawable.ic_line_shield_verified, onOpenTrustedNumbers)
            }
        }

        // Screening Behaviour & Unknown-Number Rules
        item(key = "filtering_rules") {
            SegmentedSectionLabel("Filtering behaviour")
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                PolicyToggleRow(
                    0, 7,
                    "Allow saved contacts",
                    "Trust callers in your phonebook unless manually blocked",
                    settings.allowContacts
                ) { onUpdateSettings(settings.copy(allowContacts = it)) }

                PolicyToggleRow(
                    1, 7,
                    "Allow important numbers",
                    "Preserve delivery for priority and emergency callbacks",
                    settings.allowImportantNumbers
                ) { onUpdateSettings(settings.copy(allowImportantNumbers = it)) }

                PolicyToggleRow(
                    2, 7,
                    "Silence instead of reject",
                    "Suppress ringing for blocked calls without sending busy tone",
                    settings.silenceInsteadOfReject
                ) { onUpdateSettings(settings.copy(silenceInsteadOfReject = it)) }

                PolicyToggleRow(
                    3, 7,
                    "Filter private & hidden callers",
                    "Screen withheld or restricted caller IDs",
                    settings.blockPrivateNumbers
                ) { onUpdateSettings(settings.copy(blockPrivateNumbers = it)) }

                PolicyToggleRow(
                    4, 7,
                    "Silence unsaved numbers",
                    "Mute calls from visible numbers not in contacts (still rings silently to history)",
                    settings.silenceUnknownNumbers
                ) {
                    onUpdateSettings(
                        settings.copy(
                            silenceUnknownNumbers = it,
                            blockUnknownNumbers = if (it) false else settings.blockUnknownNumbers
                        )
                    )
                }

                PolicyToggleRow(
                    5, 7,
                    "Block unsaved numbers",
                    "Reject all callers outside contacts (may block banks, hospitals, or deliveries)",
                    settings.blockUnknownNumbers
                ) { enabled ->
                    if (enabled) onPromptBlockUnknown()
                    else onUpdateSettings(settings.copy(blockUnknownNumbers = false))
                }

                PolicyToggleRow(
                    6, 7,
                    "Keep blocked call history",
                    "Retain filtered call explanations in Blocked calls",
                    settings.keepBlockedCallHistory
                ) { onUpdateSettings(settings.copy(keepBlockedCallHistory = it)) }
            }
        }

        // Prefix Rules Summary
        item(key = "prefix_rules") {
            SegmentedSectionLabel(
                title = "Blocked prefixes (${settings.blockedPrefixes.size})",
                trailing = {
                    Text(
                        text = "Add prefix",
                        fontFamily = NeutralSansFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.primaryText,
                        modifier = Modifier.clickable { onPromptAddPrefix() }
                    )
                }
            )
            if (settings.blockedPrefixes.isEmpty()) {
                EmptyMonochromeCard(R.drawable.ic_line_block, "No prefix or range rules configured.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    settings.blockedPrefixes.forEachIndexed { idx, prefix ->
                        SegmentedListItem(index = idx, count = settings.blockedPrefixes.size) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 54.dp)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Prefix $prefix*", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                TextButton(onClick = { onRemovePrefix(prefix) }) {
                                    Text("Remove", fontFamily = NeutralSansFamily, fontSize = 13.sp, color = palette.missedCallRed)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Spam Database Status & Privacy Disclosure
        item(key = "db_privacy") {
            SegmentedSectionLabel("Spam database & privacy")
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SegmentedListItem(index = 0, count = 3) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LineIcon(R.drawable.ic_line_info, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Spam database status", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                            Spacer(Modifier.height(2.dp))
                            val providerLine = if (dbStatus?.isExternalProviderConfigured == true) {
                                "Provider: ${dbStatus.externalProviderName} · ${dbStatus.cachedReputationCount} cached records"
                            } else {
                                "Local-only protection active (${dbStatus?.cachedReputationCount ?: 0} local reports). No remote Google or global spam database is connected."
                            }
                            Text(providerLine, fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                        }
                    }
                }
                SegmentedListItem(index = 1, count = 3) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LineIcon(R.drawable.ic_line_lock, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Privacy & data usage", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                stringResource(R.string.spam_privacy_desc, stringResource(R.string.app_name)),
                                fontFamily = NeutralSansFamily,
                                fontSize = 12.sp,
                                color = palette.secondaryText
                            )
                        }
                    }
                }
                SegmentedListItem(index = 2, count = 3, onClick = onPromptClearData) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LineIcon(R.drawable.ic_line_delete, contentDescription = null, tint = palette.missedCallRed, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Clear local screening data", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.missedCallRed)
                    }
                }
            }
        }

        item(key = "spam_bottom_pad") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun BlockedCallHistoryPage(
    logs: List<ScreeningLogEntry>,
    onMarkNotSpam: (ScreeningLogEntry, allowlist: Boolean) -> Unit,
    onClearLogs: () -> Unit
) {
    val palette = LocalAuraPalette.current
    var filter by remember { mutableStateOf(BlockedHistoryFilter.ALL) }
    var correctionTarget by remember { mutableStateOf<ScreeningLogEntry?>(null) }

    val filteredLogs = remember(logs, filter) {
        when (filter) {
            BlockedHistoryFilter.ALL -> logs
            BlockedHistoryFilter.AUTO_BLOCKED -> logs.filter {
                it.action == ScreeningAction.REJECT &&
                    it.reason != ScreeningReason.LOCAL_BLOCKLIST &&
                    it.reason != ScreeningReason.SYSTEM_BLOCKLIST
            }
            BlockedHistoryFilter.SILENCED -> logs.filter { it.action == ScreeningAction.SILENCE }
            BlockedHistoryFilter.MANUAL -> logs.filter {
                it.reason == ScreeningReason.LOCAL_BLOCKLIST || it.reason == ScreeningReason.SYSTEM_BLOCKLIST
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "bh_hdr") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Blocked calls", fontFamily = EditorialSerifFamily, fontSize = 32.sp, color = palette.primaryText)
                    Text("Transparent local screening log & false-positive recovery", fontFamily = NeutralSansFamily, fontSize = 12.5.sp, color = palette.secondaryText)
                }
                if (logs.isNotEmpty()) {
                    Text(
                        text = "Clear",
                        fontFamily = NeutralSansFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.missedCallRed,
                        modifier = Modifier.clickable { onClearLogs() }.padding(8.dp)
                    )
                }
            }
        }

        item(key = "bh_filters") {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BlockedHistoryFilter.entries.forEach { item ->
                    val selected = filter == item
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(CircleShape)
                            .background(if (selected) palette.primaryText else palette.primarySurface)
                            .border(0.75.dp, if (selected) palette.primaryText else palette.subtleOutline, CircleShape)
                            .clickable { filter = item }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = item.label,
                            fontFamily = NeutralSansFamily,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) palette.background else palette.secondaryText
                        )
                    }
                }
            }
        }

        if (filteredLogs.isEmpty()) {
            item(key = "bh_empty") {
                EmptyMonochromeCard(R.drawable.ic_line_recent, "No filtered calls match this view.")
            }
        } else {
            itemsIndexed(filteredLogs, key = { _, e -> "bh_${e.id}" }) { idx, entry ->
                SegmentedListItem(index = idx, count = filteredLogs.size) {
                    ScreeningLogRow(
                        log = entry,
                        onCorrectFalsePositive = { correctionTarget = entry }
                    )
                }
            }
        }
        item(key = "bh_pad") { Spacer(Modifier.height(20.dp)) }
    }

    correctionTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { correctionTarget = null },
            containerColor = palette.bottomSheet,
            title = { Text("Mark as not spam?", fontFamily = EditorialSerifFamily, color = palette.primaryText) },
            text = {
                Text(
                    "Remove local spam classification and any active local block for ${entry.number}. You can also add this number to your trusted allowlist.",
                    fontFamily = NeutralSansFamily,
                    color = palette.secondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onMarkNotSpam(entry, true)
                    correctionTarget = null
                }) {
                    Text("Not spam & trust", color = palette.callGreen, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        onMarkNotSpam(entry, false)
                        correctionTarget = null
                    }) {
                        Text("Not spam only", color = palette.primaryText)
                    }
                    TextButton(onClick = { correctionTarget = null }) {
                        Text("Cancel", color = palette.secondaryText)
                    }
                }
            }
        )
    }
}

@Composable
private fun BlockedNumbersManagePage(
    blockedList: List<BlockedNumberItem>,
    blockedPrefixes: List<String>,
    onUnblock: (BlockedNumberItem) -> Unit,
    onAddPrefix: () -> Unit,
    onRemovePrefix: (String) -> Unit
) {
    val palette = LocalAuraPalette.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(blockedList, query) {
        if (query.isBlank()) blockedList
        else blockedList.filter {
            it.number.contains(query, true) || (it.reason?.contains(query, true) == true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "bn_hdr") {
            Text("Blocked numbers", fontFamily = EditorialSerifFamily, fontSize = 32.sp, color = palette.primaryText)
        }
        item(key = "bn_search") {
            MonochromeSearchField(query = query, onQueryChange = { query = it }, placeholder = "Search blocked numbers")
        }
        if (filtered.isEmpty()) {
            item(key = "bn_empty") {
                EmptyMonochromeCard(R.drawable.ic_line_block, if (query.isBlank()) "No numbers blocked yet." else "No matching blocked numbers.")
            }
        } else {
            itemsIndexed(filtered, key = { _, item -> "blk_${item.id}_${item.canonicalKey}" }) { idx, item ->
                SegmentedListItem(index = idx, count = filtered.size) {
                    BlockedNumberRow(item = item) { onUnblock(item) }
                }
            }
        }
        item(key = "bn_pfx_hdr") {
            SegmentedSectionLabel(
                title = "Blocked prefixes (${blockedPrefixes.size})",
                trailing = {
                    Text(
                        text = "Add prefix",
                        fontFamily = NeutralSansFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.primaryText,
                        modifier = Modifier.clickable { onAddPrefix() }
                    )
                }
            )
        }
        if (blockedPrefixes.isEmpty()) {
            item(key = "bn_pfx_empty") { EmptyMonochromeCard(R.drawable.ic_line_block, "No prefix rules set.") }
        } else {
            itemsIndexed(blockedPrefixes, key = { _, p -> "pfx_$p" }) { idx, prefix ->
                SegmentedListItem(index = idx, count = blockedPrefixes.size) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Prefix $prefix*", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                        TextButton(onClick = { onRemovePrefix(prefix) }) {
                            Text("Remove", color = palette.missedCallRed)
                        }
                    }
                }
            }
        }
        item(key = "bn_pad") { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun TrustedNumbersManagePage(
    trustedList: List<TrustedNumberItem>,
    onRemoveTrusted: (TrustedNumberItem) -> Unit
) {
    val palette = LocalAuraPalette.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "tn_hdr") {
            Column {
                Text("Trusted numbers", fontFamily = EditorialSerifFamily, fontSize = 32.sp, color = palette.primaryText)
                Text("Numbers in your allowlist bypass automatic spam filtering", fontFamily = NeutralSansFamily, fontSize = 12.5.sp, color = palette.secondaryText)
            }
        }
        if (trustedList.isEmpty()) {
            item(key = "tn_empty") {
                EmptyMonochromeCard(R.drawable.ic_line_shield_verified, "No trusted numbers added yet.")
            }
        } else {
            itemsIndexed(trustedList, key = { _, item -> "trn_${item.id}_${item.canonicalKey}" }) { idx, item ->
                SegmentedListItem(index = idx, count = trustedList.size) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LineIcon(R.drawable.ic_line_shield_verified, contentDescription = null, tint = palette.callGreen, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.number, fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                            if (!item.label.isNullOrBlank()) {
                                Text(item.label, fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                            }
                        }
                        TextButton(onClick = { onRemoveTrusted(item) }) {
                            Text("Remove", fontFamily = NeutralSansFamily, fontSize = 13.sp, color = palette.primaryText)
                        }
                    }
                }
            }
        }
        item(key = "tn_pad") { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun AddPillButton(label: String, onClick: () -> Unit) {
    val palette = LocalAuraPalette.current
    Row(
        modifier = Modifier
            .padding(end = 8.dp)
            .clip(CircleShape)
            .background(palette.primarySurface)
            .border(0.75.dp, palette.subtleOutline, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LineIcon(R.drawable.ic_line_add, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.primaryText)
    }
}

@Composable
private fun SpamNavRow(
    index: Int,
    count: Int,
    title: String,
    subtitle: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit
) {
    val palette = LocalAuraPalette.current
    SegmentedListItem(index = index, count = count, onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LineIcon(iconRes, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
            }
            LineIcon(R.drawable.ic_line_chevron_right, contentDescription = null, tint = palette.secondaryText, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PolicyToggleRow(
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
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.background,
                    checkedTrackColor = palette.primaryText,
                    uncheckedThumbColor = palette.secondaryText,
                    uncheckedTrackColor = palette.secondarySurface
                )
            )
        }
    }
}

@Composable
private fun BlockedNumberRow(item: BlockedNumberItem, onUnblock: () -> Unit) {
    val palette = LocalAuraPalette.current
    val dateStr = remember(item.addedTimestamp) {
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(item.addedTimestamp))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LineIcon(R.drawable.ic_line_block, contentDescription = null, tint = palette.missedCallRed, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.number, fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.reason ?: "Added $dateStr", fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = onUnblock) {
            Text("Unblock", fontFamily = NeutralSansFamily, fontSize = 13.sp, color = palette.primaryText)
        }
    }
}

@Composable
private fun ScreeningLogRow(
    log: ScreeningLogEntry,
    onCorrectFalsePositive: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val dateStr = remember(log.timestamp) {
        SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(log.timestamp))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = log.callerName?.takeIf { it.isNotBlank() } ?: log.number,
                    fontFamily = NeutralSansFamily,
                    fontSize = 15.sp,
                    color = palette.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when (log.action) {
                        ScreeningAction.REJECT -> "BLOCKED"
                        ScreeningAction.SILENCE -> "SILENCED"
                        ScreeningAction.ALLOW -> "WARNED"
                    },
                    fontFamily = NeutralSansFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = when (log.action) {
                        ScreeningAction.REJECT -> palette.missedCallRed
                        ScreeningAction.SILENCE -> palette.holdAmber
                        ScreeningAction.ALLOW -> palette.secondaryText
                    }
                )
            }
            if (!log.callerName.isNullOrBlank()) {
                Text(log.number, fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
            }
            Spacer(Modifier.height(2.dp))
            Text("${log.reason.title} · ${log.details}", fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${log.classification.label} · $dateStr", fontFamily = NeutralSansFamily, fontSize = 11.sp, color = palette.tertiaryText)
        }
        if (log.number.isNotBlank() && !log.number.equals("Private / Unknown", true)) {
            TextButton(onClick = onCorrectFalsePositive) {
                Text("Not spam", fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.primaryText)
            }
        }
    }
}

@Composable
private fun EmptyMonochromeCard(@DrawableRes iconRes: Int, message: String) {
    val palette = LocalAuraPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(palette.primarySurface)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LineIcon(iconRes, contentDescription = null, tint = palette.tertiaryText, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(message, fontFamily = NeutralSansFamily, fontSize = 13.sp, color = palette.secondaryText)
    }
}

@Composable
private fun AddPhoneRuleDialog(
    title: String,
    primaryLabel: String,
    secondaryLabel: String?,
    confirmLabel: String,
    isDestructive: Boolean,
    warningText: String? = null,
    minDigits: Int = 1,
    onDismiss: () -> Unit,
    onConfirm: (primary: String, secondary: String) -> Unit
) {
    val palette = LocalAuraPalette.current
    var primaryText by remember { mutableStateOf("") }
    var secondaryText by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }

    val isValid = primaryText.filter { it.isDigit() }.length >= minDigits && primaryText.isNotBlank()

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        containerColor = palette.bottomSheet,
        title = { Text(title, fontFamily = EditorialSerifFamily, color = palette.primaryText) },
        text = {
            Column(
                modifier = Modifier.imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!warningText.isNullOrBlank()) {
                    Text(warningText, fontFamily = NeutralSansFamily, fontSize = 12.5.sp, color = palette.secondaryText)
                }
                OutlinedTextField(
                    value = primaryText,
                    onValueChange = { primaryText = it },
                    label = { Text(primaryLabel, color = palette.secondaryText) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = palette.primaryText,
                        unfocusedTextColor = palette.primaryText,
                        focusedBorderColor = palette.primaryText,
                        unfocusedBorderColor = palette.subtleOutline
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                if (secondaryLabel != null) {
                    OutlinedTextField(
                        value = secondaryText,
                        onValueChange = { secondaryText = it },
                        label = { Text(secondaryLabel, color = palette.secondaryText) },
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
            }
        },
        confirmButton = {
            TextButton(
                enabled = isValid && !isSubmitting,
                onClick = {
                    isSubmitting = true
                    onConfirm(primaryText.trim(), secondaryText.trim())
                }
            ) {
                Text(
                    confirmLabel,
                    color = if (isDestructive) palette.missedCallRed else palette.callGreen,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !isSubmitting, onClick = onDismiss) {
                Text("Cancel", color = palette.secondaryText)
            }
        }
    )
}
