package com.aura.phone.ui.recents

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.AuraApplication
import com.aura.phone.ui.contacts.indexContactPhones
import com.aura.phone.R
import com.aura.phone.core.calllog.CallLogFastCache
import com.aura.phone.core.calllog.CallLogRepository
import com.aura.phone.core.designsystem.components.BlockOrReportDialog
import com.aura.phone.core.designsystem.components.ContactAvatar
import com.aura.phone.core.designsystem.components.EditorialScreenHeader
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.MonochromeMenuItem
import com.aura.phone.core.designsystem.components.MonochromePopupMenu
import com.aura.phone.core.designsystem.components.NumberActionSheet
import com.aura.phone.core.designsystem.components.SegmentedListItem
import com.aura.phone.core.designsystem.components.SegmentedSectionLabel
import com.aura.phone.core.designsystem.components.SheetActionRow
import com.aura.phone.core.designsystem.components.SheetCircularAction
import com.aura.phone.core.designsystem.components.SheetDetailHeader
import com.aura.phone.core.designsystem.components.SheetGroupedSurface
import com.aura.phone.core.designsystem.components.SheetHairlineDivider
import com.aura.phone.core.designsystem.components.blockOrReportNumber
import com.aura.phone.core.designsystem.components.copyPhoneNumberToClipboard
import com.aura.phone.core.designsystem.components.modalTouchBoundary
import com.aura.phone.ui.contacts.formatTimelineDayHeading
import com.aura.phone.core.designsystem.theme.BottomSheetTopShape
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.SuggestedCardShape
import com.aura.phone.core.designsystem.theme.vicePageBackground
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallGroup
import com.aura.phone.core.model.CallLogFilter
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.SimAccount
import com.aura.phone.core.screening.PhoneNumberNormalizer
import com.aura.phone.core.screening.SpamShieldRepository
import com.aura.phone.core.screening.model.ScreeningAction
import com.aura.phone.core.screening.model.ScreeningLogEntry
import com.aura.phone.core.screening.model.SpamClassification
import com.aura.phone.core.settings.CallExtrasRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class SuggestedCallItem(
    val key: String,
    val number: String,
    val displayName: String,
    val photoUri: String?,
    val reason: String,
    val isMissed: Boolean,
    val latestTimestampMillis: Long
)

private fun resolveRecentContact(contactsByKey: Map<String, ContactItem>, number: String): ContactItem? {
    if (number.isBlank()) return null
    val digits = number.filter { it.isDigit() }
    return when {
        digits.length >= 10 -> contactsByKey[digits.takeLast(10)] ?: contactsByKey[number.trim()]
        digits.isNotEmpty() -> contactsByKey[digits] ?: contactsByKey[number.trim()]
        else -> contactsByKey[number.trim()]
    }
}

data class RecentRowMeta(
    val contact: ContactItem?,
    val phoneLabel: String?,
    val formattedDate: String,
    val canonicalKey: String
)

data class RecentTabData(
    val blockedKeys: Set<String>,
    val trustedKeys: Set<String>,
    val screeningByNumber: Map<String, ScreeningLogEntry>,
    val suggestions: List<SuggestedCallItem>,
    val canonicalByNumber: Map<String, String> = emptyMap(),
    val allSections: List<Map.Entry<String, List<CallGroup>>> = emptyList(),
    val rowMetaById: Map<Long, RecentRowMeta> = emptyMap()
)

private fun resolvePhoneLabelForNumber(contact: ContactItem?, number: String): String? {
    if (contact == null || contact.phones.isEmpty()) return null
    val groupDigits = number.filter(Char::isDigit)
    return contact.phones.firstOrNull { phone ->
        val pDigits = phone.normalizedNumber.ifBlank { phone.number }.filter(Char::isDigit)
        phone.number == number || (groupDigits.isNotEmpty() && if (groupDigits.length >= 10 && pDigits.length >= 10) {
            pDigits.takeLast(10) == groupDigits.takeLast(10)
        } else {
            pDigits == groupDigits
        })
    }?.label
}

private var cachedRecentLocale: Locale? = null
private var cachedRecentDateFormatter: SimpleDateFormat? = null

private fun rememberRecentDateFormatter(): SimpleDateFormat {
    val locale = Locale.getDefault()
    val existing = cachedRecentDateFormatter
    if (existing != null && cachedRecentLocale == locale) return existing
    return SimpleDateFormat("d MMM, h:mm a", locale).also {
        cachedRecentLocale = locale
        cachedRecentDateFormatter = it
    }
}

private fun groupCallLogsByDate(callLogs: List<CallGroup>): List<Map.Entry<String, List<CallGroup>>> {
    if (callLogs.isEmpty()) return emptyList()
    val grouped = LinkedHashMap<String, MutableList<CallGroup>>()
    for (group in callLogs) {
        val section = group.dateGroup.ifBlank { "Recent" }
        grouped.getOrPut(section) { mutableListOf() }.add(group)
    }
    return grouped.entries.toList()
}

@Composable
internal fun rememberRecentData(
    allLogsForSuggestions: List<CallGroup>,
    contactsByKey: Map<String, ContactItem>,
    resolvedSpamRepo: SpamShieldRepository?,
    callExtrasRepository: CallExtrasRepository?,
    showSuggestedContacts: Boolean,
    refreshKey: Int = 0
): RecentTabData {
    val blockedNumbers by (remember(resolvedSpamRepo) { resolvedSpamRepo?.getBlockedNumbers() }?.collectAsState(initial = emptyList())
        ?: remember { mutableStateOf(emptyList()) })
    val trustedNumbers by (remember(resolvedSpamRepo) { resolvedSpamRepo?.getTrustedNumbers() }?.collectAsState(initial = emptyList())
        ?: remember { mutableStateOf(emptyList()) })
    val screeningLogs by (remember(resolvedSpamRepo) { resolvedSpamRepo?.getScreeningLogs() }?.collectAsState(initial = emptyList())
        ?: remember { mutableStateOf(emptyList()) })
    val blockedCanonicalSet = remember(blockedNumbers) {
        blockedNumbers.mapNotNull { item ->
            item.canonicalKey.ifBlank {
                PhoneNumberNormalizer.normalize(item.number).canonicalKey
            }.takeIf { it.isNotBlank() }
        }.toSet()
    }
    val trustedCanonicalSet = remember(trustedNumbers) {
        trustedNumbers.mapNotNull { item ->
            item.canonicalKey.ifBlank {
                PhoneNumberNormalizer.normalize(item.number).canonicalKey
            }.takeIf { it.isNotBlank() }
        }.toSet()
    }
    val latestLogByCanonical = remember(screeningLogs) {
        val map = LinkedHashMap<String, ScreeningLogEntry>(screeningLogs.size)
        for (entry in screeningLogs) {
            val canonical = entry.canonicalKey.ifBlank {
                PhoneNumberNormalizer.normalize(entry.number).canonicalKey
            }
            if (canonical.isNotBlank() && !map.containsKey(canonical)) {
                map[canonical] = entry
            }
        }
        map
    }
    val needsScreeningLookup = blockedCanonicalSet.isNotEmpty() ||
        trustedCanonicalSet.isNotEmpty() ||
        latestLogByCanonical.isNotEmpty()
    var allSections by remember { mutableStateOf<List<Map.Entry<String, List<CallGroup>>>>(emptyList()) }
    var canonicalByNumber by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var rowMetaById by remember { mutableStateOf<Map<Long, RecentRowMeta>>(emptyMap()) }
    LaunchedEffect(allLogsForSuggestions, contactsByKey, needsScreeningLookup) {
        if (allLogsForSuggestions.isEmpty()) {
            allSections = emptyList()
            canonicalByNumber = emptyMap()
            rowMetaById = emptyMap()
        } else {
            val (grouped, canonicalMap, metaMap) = withContext(Dispatchers.Default) {
                val sections = groupCallLogsByDate(allLogsForSuggestions)
                val resolved = if (!needsScreeningLookup) {
                    emptyMap()
                } else {
                    val map = HashMap<String, String>()
                    for (group in allLogsForSuggestions) {
                        val number = group.number
                        if (number.isNotBlank() && !map.containsKey(number)) {
                            map[number] = PhoneNumberNormalizer.normalize(number).canonicalKey
                        }
                    }
                    map
                }
                val dateFmt = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault())
                val precomputedLimit = minOf(allLogsForSuggestions.size, 60)
                val meta = HashMap<Long, RecentRowMeta>(precomputedLimit * 2)
                for (i in 0 until precomputedLimit) {
                    val group = allLogsForSuggestions[i]
                    val contact = resolveRecentContact(contactsByKey, group.number)
                    val phoneLabel = resolvePhoneLabelForNumber(contact, group.number)
                    val canonical = if (needsScreeningLookup && group.number.isNotBlank()) {
                        resolved[group.number].orEmpty()
                    } else ""
                    meta[group.primaryId] = RecentRowMeta(
                        contact = contact,
                        phoneLabel = phoneLabel,
                        formattedDate = dateFmt.format(Date(group.latestTimestampMillis)),
                        canonicalKey = canonical
                    )
                }
                Triple(sections, resolved, meta)
            }
            allSections = grouped
            canonicalByNumber = canonicalMap
            rowMetaById = metaMap
        }
    }

    val dismissedMap by (callExtrasRepository?.dismissedSuggestions?.collectAsState(initial = emptyMap())
        ?: remember { mutableStateOf(emptyMap()) })
    val suggestions by produceState(emptyList<SuggestedCallItem>(), allLogsForSuggestions, contactsByKey, dismissedMap,
        blockedCanonicalSet, trustedCanonicalSet, latestLogByCanonical, showSuggestedContacts, refreshKey) {
        value = if (!showSuggestedContacts || allLogsForSuggestions.isEmpty()) {
            emptyList()
        } else withContext(Dispatchers.Default) {
            val blockedOrSpamKeys = buildSet {
                addAll(blockedCanonicalSet)
                latestLogByCanonical.forEach { (canonical, entry) ->
                    if (canonical !in trustedCanonicalSet &&
                        (entry.classification == SpamClassification.HIGH_CONFIDENCE_SPAM ||
                            entry.classification == SpamClassification.MANUALLY_BLOCKED ||
                            entry.action == ScreeningAction.REJECT)
                    ) {
                        add(canonical)
                    }
                }
            }
            val nonBlockedLogs = allLogsForSuggestions.asSequence()
                .take(300)
                .filter { group ->
                    group.direction != CallDirection.BLOCKED && (blockedOrSpamKeys.isEmpty() ||
                        PhoneNumberNormalizer.normalize(group.number).canonicalKey !in blockedOrSpamKeys)
                }
                .toList()
            buildRealSuggestions(
                groups = nonBlockedLogs,
                resolveContact = { resolveRecentContact(contactsByKey, it) },
                isDismissed = { key, ts ->
                    callExtrasRepository?.isSuggestionDismissed(key, ts) == true
                }
            )
        }
    }

    return RecentTabData(
        blockedKeys = blockedCanonicalSet,
        trustedKeys = trustedCanonicalSet,
        screeningByNumber = latestLogByCanonical,
        suggestions = suggestions,
        canonicalByNumber = canonicalByNumber,
        allSections = allSections,
        rowMetaById = rowMetaById
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun RecentsScreen(
    callLogRepository: CallLogRepository,
    onCallClick: (number: String) -> Unit,
    modifier: Modifier = Modifier,
    contacts: List<ContactItem> = emptyList(),
    preloadedAllLogs: List<CallGroup>? = null,
    simAccounts: List<SimAccount> = emptyList(),
    callExtrasRepository: CallExtrasRepository? = null,
    spamShieldRepository: SpamShieldRepository? = null,
    showSuggestedContacts: Boolean = true,
    groupSubsequentCalls: Boolean = true,
    useDotMatrixAvatars: Boolean = true,
    hasCallLogPermission: Boolean = true,
    isDefaultDialer: Boolean = true,
    applyStatusBarPadding: Boolean = true,
    listState: LazyListState = rememberLazyListState(),
    onRequestPermissions: () -> Unit = {},
    onRequestDefaultDialer: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenReminders: () -> Unit = {},
    onOpenHelpFeedback: () -> Unit = {},
    onEditBeforeCall: (String) -> Unit = {},
    onOpenContactByNumber: (String) -> Unit = {},
    preloadedContactIndex: Map<String, ContactItem>? = null,
    preparedData: RecentTabData? = null
) {
    val palette = LocalAuraPalette.current
    val haptic = LocalHapticFeedback.current
    var selectedFilter by remember { mutableStateOf(CallLogFilter.ALL) }
    var selectedGroupForDetail by remember { mutableStateOf<CallGroup?>(null) }
    var longPressGroupTarget by remember { mutableStateOf<CallGroup?>(null) }
    var recordToDelete by remember { mutableStateOf<CallGroup?>(null) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var numberToBlock by remember { mutableStateOf<String?>(null) }
    var blockReportTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var noteEditorTarget by remember { mutableStateOf<CallGroup?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resolvedSpamRepo = remember(spamShieldRepository, context) {
        spamShieldRepository ?: (context.applicationContext as? AuraApplication)?.spamShieldRepository
    }
    BackHandler(
        enabled = menuExpanded || selectedGroupForDetail != null || longPressGroupTarget != null ||
            recordToDelete != null || numberToBlock != null || blockReportTarget != null ||
            noteEditorTarget != null || showClearAllDialog
    ) {
        when {
            menuExpanded -> menuExpanded = false
            noteEditorTarget != null -> noteEditorTarget = null
            recordToDelete != null -> recordToDelete = null
            numberToBlock != null -> numberToBlock = null
            blockReportTarget != null -> blockReportTarget = null
            longPressGroupTarget != null -> longPressGroupTarget = null
            showClearAllDialog -> showClearAllDialog = false
            selectedGroupForDetail != null -> selectedGroupForDetail = null
        }
    }

    val allLogsForSuggestions by if (preloadedAllLogs != null) {
        remember(preloadedAllLogs) { mutableStateOf(preloadedAllLogs) }
    } else {
        val initialLogs = remember(callLogRepository, groupSubsequentCalls) {
            (callLogRepository as? CallLogFastCache)?.peekCallLogs(CallLogFilter.ALL, groupSubsequentCalls) ?: emptyList()
        }
        remember(callLogRepository, groupSubsequentCalls) {
            callLogRepository.getCallLogs(CallLogFilter.ALL, groupSubsequentCalls)
        }.collectAsState(initial = initialLogs)
    }

    val queriedFilteredLogs by if (preloadedAllLogs != null) {
        remember(preloadedAllLogs, selectedFilter) {
            mutableStateOf(filterPreloadedCallGroups(preloadedAllLogs, selectedFilter))
        }
    } else {
        val initialFiltered = remember(callLogRepository, selectedFilter, groupSubsequentCalls) {
            (callLogRepository as? CallLogFastCache)?.peekCallLogs(selectedFilter, groupSubsequentCalls) ?: emptyList()
        }
        remember(callLogRepository, selectedFilter, groupSubsequentCalls) {
            callLogRepository.getCallLogs(selectedFilter, groupSubsequentCalls)
        }.collectAsState(initial = initialFiltered)
    }
    var lastLoadedByFilter by remember { mutableStateOf<Map<CallLogFilter, List<CallGroup>>>(emptyMap()) }
    LaunchedEffect(queriedFilteredLogs, selectedFilter) {
        lastLoadedByFilter = lastLoadedByFilter + (selectedFilter to queriedFilteredLogs)
    }
    val callLogs = if (preloadedAllLogs != null) {
        queriedFilteredLogs
    } else if (queriedFilteredLogs.isEmpty() && lastLoadedByFilter[selectedFilter]?.isNotEmpty() == true) {
        lastLoadedByFilter[selectedFilter].orEmpty()
    } else {
        queriedFilteredLogs
    }

    val notesMap by (callExtrasRepository?.notes?.collectAsState(initial = emptyMap())
        ?: remember { mutableStateOf(emptyMap()) })

    val contactsByKey = preloadedContactIndex ?: remember(contacts) { indexContactPhones(contacts) }

    fun resolveContact(number: String) = resolveRecentContact(contactsByKey, number)

    val simSlotByAccountId = remember(simAccounts) {
        simAccounts.mapIndexed { idx, sim ->
            val slotNumber = if (sim.slotIndex >= 0) sim.slotIndex + 1 else idx + 1
            sim.id to slotNumber
        }.toMap()
    }

    val recentData = preparedData ?: rememberRecentData(
        allLogsForSuggestions, contactsByKey, resolvedSpamRepo, callExtrasRepository, showSuggestedContacts
    )
    val (blockedCanonicalSet, trustedCanonicalSet, latestLogByCanonical, suggestions, canonicalByNumber, precomputedAllSections, rowMetaById) = recentData
    val needsScreeningLookup = blockedCanonicalSet.isNotEmpty() ||
        trustedCanonicalSet.isNotEmpty() ||
        latestLogByCanonical.isNotEmpty()

    val sections = if (preloadedAllLogs != null && selectedFilter == CallLogFilter.ALL && precomputedAllSections.isNotEmpty()) {
        precomputedAllSections
    } else {
        remember(callLogs) { groupCallLogsByDate(callLogs) }
    }
    val dateFormatter = rememberRecentDateFormatter()

    Box(
        modifier = modifier
            .fillMaxSize()
            .vicePageBackground()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box {
                EditorialScreenHeader(
                    title = "Recent",
                    applyStatusBarPadding = applyStatusBarPadding,
                    trailingActionContent = {
                        if (!hasCallLogPermission) {
                            MonochromeHeaderPill("Grant access", onClick = onRequestPermissions)
                        } else if (!isDefaultDialer) {
                            MonochromeHeaderPill("Set default", onClick = onRequestDefaultDialer)
                        }
                    },
                    onOverflowClick = { menuExpanded = true }
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 56.dp, end = 16.dp)
                ) {
                    val menuItems = buildList {
                        add(MonochromeMenuItem("Settings", R.drawable.ic_line_settings, onOpenSettings))
                        add(MonochromeMenuItem("Callback reminders", R.drawable.ic_line_reminder, onOpenReminders))
                        if (callLogs.isNotEmpty()) {
                            add(MonochromeMenuItem("Clear call history", R.drawable.ic_line_delete) {
                                showClearAllDialog = true
                            })
                        }
                        add(MonochromeMenuItem("Help and feedback", R.drawable.ic_line_feedback, onOpenHelpFeedback))
                    }
                    MonochromePopupMenu(
                        expanded = menuExpanded,
                        items = menuItems,
                        onDismiss = { menuExpanded = false }
                    )
                }
            }

            val navBottomPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = navBottomPad + 92.dp)
            ) {
                // Suggested Contacts Horizontal Carousel
                if (suggestions.isNotEmpty() && selectedFilter == CallLogFilter.ALL) {
                    item(key = "suggested_header") {
                        SegmentedSectionLabel(
                            title = "Suggested",
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                    item(key = "suggested_row") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(
                            items = suggestions,
                            key = { it.key },
                            contentType = { "suggested_card" }
                        ) { item ->
                                SuggestedContactCard(
                                    item = item,
                                    useDotMatrixAvatars = useDotMatrixAvatars,
                                    onCall = { onCallClick(item.number) },
                                    onDismiss = { callExtrasRepository?.dismissSuggestion(item.key) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                }

                // Sticky Filter Selector (compact, flat, unbordered unselected tabs)
                stickyHeader(key = "recent_filter_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.canvasTop.copy(alpha = 0.96f))
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (filter in CallLogFilter.entries) {
                            val selected = filter == selectedFilter
                            val label = filter.name.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) palette.secondarySurface else Color.Transparent)
                                    .selectable(
                                        selected = selected,
                                        role = Role.Tab
                                    ) {
                                        selectedFilter = filter
                                    }
                                    .heightIn(min = 32.dp)
                                    .padding(horizontal = 13.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) palette.primaryText else palette.tertiaryText
                                )
                            }
                        }
                    }
                }

                if (!hasCallLogPermission) {
                    item(key = "permission_empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 20.dp)
                                .clip(SuggestedCardShape)
                                .background(palette.primarySurface)
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Call log access required",
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.primaryText
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Grant Phone & Call Log permissions to view recent calls.",
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 13.sp,
                                    color = palette.secondaryText,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(palette.secondarySurface)
                                        .clickable { onRequestPermissions() }
                                        .padding(horizontal = 20.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "Grant Access",
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.primaryText
                                    )
                                }
                            }
                        }
                    }
                } else if (callLogs.isEmpty()) {
                    item(key = "empty_recents") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 32.dp)
                                .clip(SuggestedCardShape)
                                .background(palette.primarySurface)
                                .padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = when (selectedFilter) {
                                    CallLogFilter.ALL -> "No recent calls yet"
                                    CallLogFilter.MISSED -> "No missed calls"
                                    CallLogFilter.INCOMING -> "No incoming calls"
                                    CallLogFilter.OUTGOING -> "No outgoing calls"
                                },
                                fontFamily = NeutralSansFamily,
                                fontSize = 15.sp,
                                color = palette.secondaryText
                            )
                        }
                    }
                } else {
                    sections.forEachIndexed { sectionIndex, (sectionTitle, groups) ->
                        if (sectionIndex > 0) {
                            item(key = "sec_${sectionIndex}_$sectionTitle") {
                                SegmentedSectionLabel(
                                    title = sectionTitle,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                )
                            }
                        }

                        itemsIndexed(
                            items = groups,
                            key = { _, g -> "rec_${g.primaryId}" },
                            contentType = { _, _ -> "recent_call_row" }
                        ) { index, group ->
                            val precomputed = rowMetaById[group.primaryId]
                            val matchedContact = precomputed?.contact ?: resolveContact(group.number)
                            val simSlot = group.simAccountId?.let { simSlotByAccountId[it] }
                            val phoneLabel = if (precomputed != null) {
                                precomputed.phoneLabel
                            } else {
                                resolvePhoneLabelForNumber(matchedContact, group.number)
                            }
                            val groupCanonical = if (!needsScreeningLookup || group.number.isBlank()) {
                                ""
                            } else {
                                precomputed?.canonicalKey?.takeIf { it.isNotEmpty() }
                                    ?: canonicalByNumber[group.number]
                                    ?: PhoneNumberNormalizer.normalize(group.number).canonicalKey
                            }
                            val formattedRowDate = precomputed?.formattedDate
                                ?: dateFormatter.format(Date(group.latestTimestampMillis))
                            val isNumberBlocked = groupCanonical.isNotBlank() && groupCanonical in blockedCanonicalSet
                            val isNumberTrusted = groupCanonical.isNotBlank() && groupCanonical in trustedCanonicalSet
                            val screeningLog = groupCanonical.takeIf { it.isNotBlank() }?.let { latestLogByCanonical[it] }
                            val spamBadgeText = when {
                                group.direction == CallDirection.BLOCKED &&
                                    (screeningLog?.classification == SpamClassification.HIGH_CONFIDENCE_SPAM ||
                                        screeningLog?.classification == SpamClassification.SUSPECTED_SCAM) -> "Blocked · Spam"
                                group.direction == CallDirection.BLOCKED -> "Blocked"
                                isNumberBlocked -> "Blocked"
                                screeningLog?.classification == SpamClassification.SUSPECTED_SCAM -> "Suspected scam"
                                screeningLog?.classification == SpamClassification.HIGH_CONFIDENCE_SPAM -> "Spam"
                                screeningLog?.classification == SpamClassification.SUSPECTED_SPAM -> "Suspected spam"
                                isNumberTrusted -> "Trusted"
                                else -> null
                            }
                            val isSpamWarning = group.direction == CallDirection.BLOCKED ||
                                isNumberBlocked ||
                                screeningLog?.classification == SpamClassification.SUSPECTED_SPAM ||
                                screeningLog?.classification == SpamClassification.HIGH_CONFIDENCE_SPAM ||
                                screeningLog?.classification == SpamClassification.SUSPECTED_SCAM

                            Column(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onLongClickLabel = "Number options",
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                longPressGroupTarget = group
                                            },
                                            onClick = { selectedGroupForDetail = group }
                                        )
                                ) {
                                    RecentCallItem(
                                        group = group,
                                        resolvedDisplayName = matchedContact?.displayName ?: group.displayName,
                                        isSavedContact = matchedContact != null,
                                        photoUri = matchedContact?.photoUri,
                                        isStarred = matchedContact?.isStarred == true,
                                        phoneLabel = phoneLabel,
                                        simSlotNumber = simSlot,
                                        formattedDate = formattedRowDate,
                                        useDotMatrixAvatars = useDotMatrixAvatars,
                                        spamBadgeText = spamBadgeText,
                                        isSpamOrBlocked = isSpamWarning,
                                        isTrustedCaller = isNumberTrusted,
                                        onCallClick = {
                                            if (group.number.isBlank()) selectedGroupForDetail = group
                                            else onCallClick(group.number)
                                        }
                                    )
                                }
                                if (index < groups.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 66.dp, end = 16.dp)
                                            .height(0.5.dp)
                                            .background(palette.subtleOutline)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Call Detail Bottom Sheet
    selectedGroupForDetail?.let { group ->
        val matchedContact = resolveContact(group.number)
        val existingNote = callExtrasRepository?.getNoteForNumber(group.number) ?: notesMap[callExtrasRepository?.normalizeKey(group.number)]
        val groupCanonical = PhoneNumberNormalizer.normalize(group.number).canonicalKey
        val isNumberBlocked = groupCanonical.isNotBlank() && groupCanonical in blockedCanonicalSet
        val isNumberTrusted = groupCanonical.isNotBlank() && groupCanonical in trustedCanonicalSet
        val screeningLog = groupCanonical.takeIf { it.isNotBlank() }?.let { latestLogByCanonical[it] }
        ModalBottomSheet(
            onDismissRequest = { selectedGroupForDetail = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.bottomSheet,
            shape = BottomSheetTopShape
        ) {
            Box(modifier = Modifier.modalTouchBoundary()) {
                CallDetailBottomSheetContent(
                    group = group,
                    contact = matchedContact,
                    existingNote = existingNote?.text,
                    useDotMatrixAvatars = useDotMatrixAvatars,
                    screeningLog = screeningLog,
                    simSlotByAccountId = simSlotByAccountId,
                    isBlocked = isNumberBlocked,
                    isTrusted = isNumberTrusted,
                    onCall = {
                        selectedGroupForDetail = null
                        onCallClick(group.number)
                    },
                    onMessage = {
                        selectedGroupForDetail = null
                        val smsIntent = Intent(
                            Intent.ACTION_VIEW,
                            com.aura.phone.core.telecom.PhoneNumberSanitizer.buildSmsUri(group.number)
                        )
                        runCatching { context.startActivity(smsIntent) }
                    },
                    onAddOrOpenContact = {
                        selectedGroupForDetail = null
                        if (matchedContact != null) {
                            onOpenContactByNumber(group.number)
                        } else {
                            val intent = Intent(Intent.ACTION_INSERT).apply {
                                type = ContactsContract.Contacts.CONTENT_TYPE
                                putExtra(ContactsContract.Intents.Insert.PHONE, group.number)
                            }
                            runCatching { context.startActivity(intent) }
                        }
                    },
                    onEditNote = {
                        selectedGroupForDetail = null
                        noteEditorTarget = group
                    },
                    onCopyNumber = {
                        copyPhoneNumberToClipboard(context, group.number)
                    },
                    onEditBeforeCall = {
                        selectedGroupForDetail = null
                        onEditBeforeCall(group.number)
                    },
                    onDelete = {
                        selectedGroupForDetail = null
                        recordToDelete = group
                    },
                    onBlock = {
                        selectedGroupForDetail = null
                        if (isNumberBlocked && resolvedSpamRepo != null) {
                            scope.launch { resolvedSpamRepo.unblockNumber(group.number) }
                        } else {
                            val resolvedName = matchedContact?.displayName ?: group.displayName
                            blockReportTarget = group.number to resolvedName
                        }
                    },
                    onMarkNotSpam = {
                        selectedGroupForDetail = null
                        resolvedSpamRepo?.let { repo ->
                            scope.launch { repo.markNotSpam(group.number, addToAllowlist = false) }
                        }
                    },
                    onToggleTrust = {
                        selectedGroupForDetail = null
                        resolvedSpamRepo?.let { repo ->
                            scope.launch {
                                if (isNumberTrusted) {
                                    repo.untrustNumber(group.number)
                                } else {
                                    repo.markNotSpam(group.number, addToAllowlist = true)
                                }
                            }
                        }
                    }
                )
            }
        }
    }

    longPressGroupTarget?.let { group ->
        val matchedContact = resolveContact(group.number)
        val resolvedName = matchedContact?.displayName ?: group.displayName
        NumberActionSheet(
            title = resolvedName,
            number = group.number,
            onDismiss = { longPressGroupTarget = null },
            onEditBeforeCall = if (group.number.isNotBlank()) {
                { onEditBeforeCall(group.number) }
            } else null,
            onBlockOrReport = if (group.number.isNotBlank()) {
                { blockReportTarget = group.number to resolvedName }
            } else null,
            onDelete = { recordToDelete = group }
        )
    }

    blockReportTarget?.let { (number, displayName) ->
        BlockOrReportDialog(
            displayName = displayName,
            number = number,
            onDismiss = { blockReportTarget = null },
            onConfirm = { reason, reportAsSpam ->
                resolvedSpamRepo?.let { repo ->
                    scope.launch {
                        blockOrReportNumber(repo, number, reason, reportAsSpam)
                    }
                }
                blockReportTarget = null
            }
        )
    }

    // Note Editor Dialog
    noteEditorTarget?.let { group ->
        val matchedContact = resolveContact(group.number)
        val resolvedTitleName = matchedContact?.displayName ?: group.displayName
        val existing = callExtrasRepository?.getNoteForNumber(group.number)?.text.orEmpty()
        var draftNote by remember(group.primaryId) { mutableStateOf(existing) }
        AlertDialog(
            onDismissRequest = { noteEditorTarget = null },
            containerColor = palette.bottomSheet,
            title = {
                Text(
                    text = "Call note",
                    fontFamily = EditorialSerifFamily,
                    color = palette.primaryText
                )
            },
            text = {
                Column(modifier = Modifier.imePadding()) {
                    Text(
                        text = resolvedTitleName,
                        fontFamily = NeutralSansFamily,
                        fontSize = 13.sp,
                        color = palette.secondaryText
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = draftNote,
                        onValueChange = { draftNote = it },
                        placeholder = { Text("Add a note for this caller", color = palette.tertiaryText) },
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
                    callExtrasRepository?.saveNote(group.number, resolvedTitleName, draftNote.trim())
                    noteEditorTarget = null
                }) {
                    Text("Save", color = palette.primaryText, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { noteEditorTarget = null }) {
                    Text("Cancel", color = palette.secondaryText)
                }
            }
        )
    }

    // Delete Confirmation Dialog
    recordToDelete?.let { group ->
        AlertDialog(
            onDismissRequest = { recordToDelete = null },
            containerColor = palette.bottomSheet,
            title = { Text("Delete call record", fontFamily = EditorialSerifFamily, color = palette.primaryText) },
            text = {
                Text(
                    "Remove call history with ${group.displayName}?",
                    fontFamily = NeutralSansFamily,
                    color = palette.secondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val ids = group.records.map { it.id }
                    scope.launch { callLogRepository.deleteCalls(ids) }
                    recordToDelete = null
                }) {
                    Text("Delete", color = palette.missedCallRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { recordToDelete = null }) {
                    Text("Cancel", color = palette.secondaryText)
                }
            }
        )
    }

    // Clear All Dialog
    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            containerColor = palette.bottomSheet,
            title = { Text("Clear call history", fontFamily = EditorialSerifFamily, color = palette.primaryText) },
            text = {
                Text(
                    "Delete all visible call records from your device call log?",
                    fontFamily = NeutralSansFamily,
                    color = palette.secondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val ids = callLogs.flatMap { g -> g.records.map { it.id } }
                    scope.launch { callLogRepository.deleteCalls(ids) }
                    showClearAllDialog = false
                }) {
                    Text("Clear", color = palette.missedCallRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) {
                    Text("Cancel", color = palette.secondaryText)
                }
            }
        )
    }

    // Block Number Confirmation Dialog
    numberToBlock?.let { number ->
        AlertDialog(
            onDismissRequest = { numberToBlock = null },
            containerColor = palette.bottomSheet,
            title = { Text("Block $number?", fontFamily = EditorialSerifFamily, color = palette.primaryText) },
            text = {
                Text(
                    "Future calls from this number will be filtered by Spam Shield.",
                    fontFamily = NeutralSansFamily,
                    color = palette.secondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val auraApp = context.applicationContext as AuraApplication
                        auraApp.spamShieldRepository.blockNumber(number, "Blocked from Recents")
                    }
                    numberToBlock = null
                }) {
                    Text("Block", color = palette.missedCallRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { numberToBlock = null }) {
                    Text("Cancel", color = palette.secondaryText)
                }
            }
        )
    }
}

@Composable
private fun MonochromeHeaderPill(
    label: String,
    onClick: () -> Unit
) {
    val palette = LocalAuraPalette.current
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(palette.secondarySurface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = NeutralSansFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = palette.primaryText,
            maxLines = 1
        )
    }
}

@Composable
private fun SuggestedContactCard(
    item: SuggestedCallItem,
    useDotMatrixAvatars: Boolean,
    onCall: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val config = LocalConfiguration.current
    val fontScale = LocalDensity.current.fontScale
    // Show ~2 complete compact cards at standard phone width, expanding smoothly for large fonts
    val cardWidth = remember(config.screenWidthDp, fontScale) {
        val twoColTarget = ((config.screenWidthDp - 32) / 2f).coerceIn(178f, 220f)
        if (fontScale >= 1.3f) twoColTarget.coerceAtLeast(204f).dp else twoColTarget.dp
    }

    Row(
        modifier = Modifier
            .width(cardWidth)
            .heightIn(min = 96.dp)
            .clip(SuggestedCardShape)
            .background(palette.primarySurface)
            .clickable(
                role = Role.Button,
                onClickLabel = "Call ${item.displayName}",
                onClick = onCall
            )
            .semantics { contentDescription = "${item.displayName}, ${item.reason}" }
            .padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ContactAvatar(
            displayName = item.displayName,
            photoUri = item.photoUri,
            size = 34.dp,
            useDotMatrix = useDotMatrixAvatars,
            isMissed = item.isMissed
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = item.displayName,
                fontFamily = NeutralSansFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 14.5.sp,
                lineHeight = 18.sp,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.reason,
                fontFamily = NeutralSansFamily,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                color = if (item.isMissed) palette.missedCallRed else palette.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Dismiss ${item.displayName}",
                        onClick = onDismiss
                    )
                    .semantics { contentDescription = "Dismiss ${item.displayName}" },
                contentAlignment = Alignment.Center
            ) {
                LineIcon(
                    iconRes = R.drawable.ic_line_close,
                    contentDescription = null,
                    tint = palette.tertiaryText,
                    modifier = Modifier.size(14.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Call ${item.displayName}",
                        onClick = onCall
                    )
                    .semantics { contentDescription = "Call ${item.displayName}" },
                contentAlignment = Alignment.Center
            ) {
                LineIcon(
                    iconRes = R.drawable.ic_line_call,
                    contentDescription = null,
                    tint = if (item.isMissed) palette.missedCallRed else palette.characterPink,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

private fun semanticCallDirectionVisuals(
    direction: CallDirection,
    isSpamOrBlocked: Boolean,
    spamBadgeText: String?,
    palette: com.aura.phone.core.designsystem.theme.AuraPalette
): Pair<Int, Color> {
    val isConfirmedSpam = isSpamOrBlocked && spamBadgeText?.contains("Spam", ignoreCase = true) == true
    return when {
        isConfirmedSpam -> R.drawable.ic_line_block to palette.confirmedSpamRed
        direction == CallDirection.BLOCKED || isSpamOrBlocked -> R.drawable.ic_line_block to palette.blockedMauve
        direction == CallDirection.MISSED -> R.drawable.ic_line_call_missed to palette.missedCallRed
        direction == CallDirection.REJECTED -> R.drawable.ic_line_call_missed to palette.declinedAmber
        direction == CallDirection.OUTGOING -> R.drawable.ic_line_call_outgoing to palette.outgoingLavender
        direction == CallDirection.INCOMING -> R.drawable.ic_line_call_incoming to palette.incomingMint
        else -> R.drawable.ic_line_call to palette.failedCoral
    }
}

@Composable
fun RecentCallItem(
    group: CallGroup,
    resolvedDisplayName: String = group.displayName,
    isSavedContact: Boolean = false,
    photoUri: String? = null,
    isStarred: Boolean = false,
    phoneLabel: String? = null,
    simSlotNumber: Int? = null,
    formattedDate: String? = null,
    useDotMatrixAvatars: Boolean = true,
    spamBadgeText: String? = null,
    isSpamOrBlocked: Boolean = false,
    isTrustedCaller: Boolean = false,
    onCallClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val isMissed = group.direction == CallDirection.MISSED || group.direction == CallDirection.REJECTED
    val latestRecord = group.records.firstOrNull()
    val dateStr = formattedDate ?: remember(group.latestTimestampMillis) {
        SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(Date(group.latestTimestampMillis))
    }

    val hasNonContactCallerId = !isSavedContact &&
        !latestRecord?.cachedName.isNullOrBlank() &&
        latestRecord?.cachedName != group.number &&
        !latestRecord?.cachedName.equals("Private number", ignoreCase = true) &&
        !latestRecord?.cachedName.equals("Unknown caller", ignoreCase = true)

    val metadataParts = remember(group, resolvedDisplayName, isSavedContact, hasNonContactCallerId, latestRecord, phoneLabel, dateStr, spamBadgeText) {
        buildList {
            if (!spamBadgeText.isNullOrBlank()) {
                add(spamBadgeText)
            }
            if (hasNonContactCallerId) {
                add("Caller ID")
                if (group.number.isNotBlank()) add(group.number)
            } else {
                val typeOrLocation = phoneLabel?.takeIf { it.isNotBlank() }
                    ?: latestRecord?.geocodedLocation?.takeIf { it.isNotBlank() }
                    ?: if (isSavedContact && group.number.isNotBlank()) "Mobile" else null
                if (typeOrLocation != null) add(typeOrLocation)
            }
            add(dateStr)
            val dur = latestRecord?.formattedDuration.orEmpty()
            if (dur.isNotBlank()) add(dur)
        }.joinToString(" · ")
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .padding(start = 16.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ContactAvatar(
            displayName = resolvedDisplayName,
            photoUri = photoUri,
            size = 38.dp,
            useDotMatrix = useDotMatrixAvatars,
            isMissed = isMissed || (isSpamOrBlocked && spamBadgeText?.contains("Spam", ignoreCase = true) == true)
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            val isConfirmedSpam = isSpamOrBlocked && spamBadgeText?.contains("Spam", ignoreCase = true) == true
            val nameColor = when {
                isConfirmedSpam -> palette.confirmedSpamRed
                group.direction == CallDirection.MISSED -> palette.missedCallRed
                group.direction == CallDirection.REJECTED -> palette.declinedAmber
                group.direction == CallDirection.BLOCKED -> palette.blockedMauve
                else -> palette.primaryText
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = resolvedDisplayName,
                    fontFamily = NeutralSansFamily,
                    fontSize = 16.sp,
                    fontWeight = if (isMissed) FontWeight.Medium else FontWeight.Normal,
                    color = nameColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (group.count > 1) {
                    Text(
                        text = "(${group.count})",
                        fontFamily = NeutralSansFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        color = if (isMissed) nameColor.copy(alpha = 0.85f) else palette.tertiaryText
                    )
                }
                if (isStarred) {
                    LineIcon(
                        iconRes = R.drawable.ic_line_star_filled,
                        contentDescription = "Favorite",
                        tint = palette.accentPeach.copy(alpha = 0.85f),
                        modifier = Modifier.size(12.dp)
                    )
                }
                if (isTrustedCaller && !isStarred) {
                    LineIcon(
                        iconRes = R.drawable.ic_line_shield_verified,
                        contentDescription = "Trusted caller",
                        tint = palette.incomingMint,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(3.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val (dirIconRes, dirTint) = semanticCallDirectionVisuals(
                    direction = group.direction,
                    isSpamOrBlocked = isSpamOrBlocked,
                    spamBadgeText = spamBadgeText,
                    palette = palette
                )
                LineIcon(
                    iconRes = dirIconRes,
                    contentDescription = null,
                    tint = dirTint,
                    modifier = Modifier.size(13.dp)
                )
                if (simSlotNumber != null) {
                    MinimalSimSlotBadge(slotNumber = simSlotNumber)
                }
                val metaColor = when {
                    isConfirmedSpam -> palette.confirmedSpamRed
                    isSpamOrBlocked -> palette.blockedMauve
                    else -> palette.tertiaryText
                }
                Text(
                    text = metadataParts,
                    fontFamily = NeutralSansFamily,
                    fontSize = 12.5.sp,
                    color = metaColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = "Call ${group.displayName}",
                    onClick = onCallClick
                ),
            contentAlignment = Alignment.Center
        ) {
            LineIcon(
                iconRes = R.drawable.ic_line_call,
                contentDescription = "Call ${group.displayName}",
                tint = palette.secondaryText,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun MinimalSimSlotBadge(
    slotNumber: Int,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    Text(
        text = "SIM$slotNumber",
        style = androidx.compose.ui.text.TextStyle(
            fontFamily = NeutralSansFamily,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Medium,
            fontFeatureSettings = "tnum"
        ),
        color = palette.tertiaryText,
        maxLines = 1,
        modifier = modifier.semantics {
            contentDescription = "SIM $slotNumber"
        }
    )
}

@Composable
private fun CallDetailBottomSheetContent(
    group: CallGroup,
    contact: ContactItem?,
    existingNote: String?,
    useDotMatrixAvatars: Boolean,
    screeningLog: ScreeningLogEntry? = null,
    simSlotByAccountId: Map<String, Int> = emptyMap(),
    isBlocked: Boolean = false,
    isTrusted: Boolean = false,
    onCall: () -> Unit,
    onMessage: () -> Unit,
    onAddOrOpenContact: () -> Unit,
    onEditNote: () -> Unit,
    onCopyNumber: () -> Unit,
    onEditBeforeCall: () -> Unit,
    onDelete: () -> Unit,
    onBlock: () -> Unit,
    onMarkNotSpam: () -> Unit = {},
    onToggleTrust: () -> Unit = {}
) {
    val palette = LocalAuraPalette.current
    val resolvedName = contact?.displayName ?: group.displayName
    val hasNumber = group.number.isNotBlank()
    val subtitle = if (hasNumber && group.number != resolvedName) {
        if (contact == null) "Caller ID · ${group.number}" else group.number
    } else null
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val groupedHistory = remember(group.records) {
        group.records.take(15).groupBy { formatTimelineDayHeading(it.timestampMillis) }.entries.toList()
    }
    val showSpamRecovery = hasNumber && (
        isBlocked ||
            group.direction == CallDirection.BLOCKED ||
            isTrusted ||
            screeningLog?.classification == SpamClassification.SUSPECTED_SPAM ||
            screeningLog?.classification == SpamClassification.HIGH_CONFIDENCE_SPAM ||
            screeningLog?.classification == SpamClassification.SUSPECTED_SCAM
        )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Caller Identity Header
        SheetDetailHeader(
            displayName = resolvedName,
            photoUri = contact?.photoUri,
            useDotMatrixAvatars = useDotMatrixAvatars,
            subtitle = subtitle,
            isFavorite = contact?.isStarred == true
        )

        // 2. Compact Primary Actions
        if (hasNumber) {
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SheetCircularAction(
                    iconRes = R.drawable.ic_line_call,
                    label = "Call back",
                    containerColor = palette.callGreen,
                    contentColor = Color.White,
                    labelColor = palette.primaryText,
                    onClick = onCall,
                    modifier = Modifier.weight(1f)
                )
                SheetCircularAction(
                    iconRes = R.drawable.ic_line_message,
                    label = "Message",
                    onClick = onMessage,
                    modifier = Modifier.weight(1f)
                )
                SheetCircularAction(
                    iconRes = if (contact != null) R.drawable.ic_line_person else R.drawable.ic_line_person_add,
                    label = if (contact != null) "Contact" else "Add contact",
                    onClick = onAddOrOpenContact,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 3. Screening Context (only when relevant)
        if (screeningLog != null || group.direction == CallDirection.BLOCKED || isBlocked || isTrusted) {
            Spacer(modifier = Modifier.height(16.dp))
            SheetGroupedSurface {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LineIcon(
                        iconRes = R.drawable.ic_line_shield,
                        contentDescription = null,
                        tint = if (isBlocked || group.direction == CallDirection.BLOCKED) {
                            palette.missedCallRed
                        } else if (isTrusted) {
                            palette.incomingMint
                        } else {
                            palette.secondaryText
                        },
                        modifier = Modifier.padding(top = 2.dp).size(18.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = when {
                                isTrusted -> "Trusted caller"
                                screeningLog != null -> "${screeningLog.classification.label} · ${screeningLog.action.name.lowercase().replaceFirstChar { it.uppercase() }}"
                                isBlocked || group.direction == CallDirection.BLOCKED -> "Blocked by local screening"
                                else -> "Call screening details"
                            },
                            fontFamily = NeutralSansFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.primaryText
                        )
                        Text(
                            text = screeningLog?.details?.takeIf { it.isNotBlank() }
                                ?: if (isTrusted) "Allowed via Trusted numbers allowlist." else "Handled via local screening rules.",
                            fontFamily = NeutralSansFamily,
                            fontSize = 12.5.sp,
                            color = palette.secondaryText
                        )
                        if (screeningLog != null) {
                            Text(
                                text = "Reason: ${screeningLog.reason.title}",
                                fontFamily = NeutralSansFamily,
                                fontSize = 11.5.sp,
                                color = palette.tertiaryText
                            )
                        }
                    }
                }
            }
        }

        // 4. Date-Grouped Chronological Call Timeline
        if (groupedHistory.isNotEmpty()) {
            Spacer(modifier = Modifier.height(18.dp))
            groupedHistory.forEachIndexed { dayIndex, (dayHeading, dayRecords) ->
                if (dayIndex > 0) Spacer(modifier = Modifier.height(10.dp))
                SegmentedSectionLabel(title = dayHeading)
                SheetGroupedSurface {
                    dayRecords.forEachIndexed { idx, record ->
                        val (dirIconRes, dirTint) = semanticCallDirectionVisuals(
                            direction = record.direction,
                            isSpamOrBlocked = record.direction == CallDirection.BLOCKED,
                            spamBadgeText = null,
                            palette = palette
                        )
                        val callLabel = when (record.direction) {
                            CallDirection.INCOMING -> "Incoming call"
                            CallDirection.OUTGOING -> "Outgoing call"
                            CallDirection.MISSED -> "Missed call"
                            CallDirection.REJECTED -> "Declined call"
                            CallDirection.BLOCKED -> "Blocked call"
                        }
                        val slot = record.simAccountId?.let { simSlotByAccountId[it] }
                        val timeText = if (record.timestampMillis > 0L) timeFmt.format(Date(record.timestampMillis)) else ""
                        val metaParts = buildList {
                            if (timeText.isNotBlank()) add(timeText)
                            if (record.formattedDuration.isNotBlank()) add(record.formattedDuration)
                            if (slot != null) add("SIM$slot")
                        }.joinToString(" · ")

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LineIcon(
                                iconRes = dirIconRes,
                                contentDescription = callLabel,
                                tint = dirTint,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = callLabel,
                                fontFamily = NeutralSansFamily,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Normal,
                                color = if (record.direction == CallDirection.MISSED) palette.missedCallRed else palette.primaryText,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (metaParts.isNotBlank()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = metaParts,
                                    style = androidx.compose.ui.text.TextStyle(
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 12.5.sp,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = palette.secondaryText,
                                    maxLines = 1
                                )
                            }
                        }
                        if (idx < dayRecords.lastIndex) {
                            SheetHairlineDivider(startIndent = 44.dp, endIndent = 14.dp)
                        }
                    }
                }
            }
        }

        // 5. Organized Secondary Actions
        if (hasNumber) {
            Spacer(modifier = Modifier.height(16.dp))
            SheetGroupedSurface {
                SheetActionRow(
                    iconRes = R.drawable.ic_line_copy,
                    label = "Copy number",
                    trailingText = group.number,
                    showDividerAfter = true,
                    onClick = onCopyNumber
                )
                SheetActionRow(
                    iconRes = R.drawable.ic_line_edit,
                    label = "Edit before call",
                    showDividerAfter = true,
                    onClick = onEditBeforeCall
                )
                SheetActionRow(
                    iconRes = R.drawable.ic_line_note,
                    label = "Note",
                    subtitle = existingNote?.takeIf { it.isNotBlank() } ?: "Add a note",
                    showDividerAfter = showSpamRecovery,
                    onClick = onEditNote
                )
                if (showSpamRecovery) {
                    val showNotSpam = isBlocked ||
                        group.direction == CallDirection.BLOCKED ||
                        screeningLog?.classification == SpamClassification.SUSPECTED_SPAM ||
                        screeningLog?.classification == SpamClassification.HIGH_CONFIDENCE_SPAM ||
                        screeningLog?.classification == SpamClassification.SUSPECTED_SCAM
                    if (showNotSpam) {
                        SheetActionRow(
                            iconRes = R.drawable.ic_line_success,
                            label = "Not spam",
                            iconTint = palette.callGreen,
                            labelColor = palette.callGreen,
                            showDividerAfter = true,
                            onClick = onMarkNotSpam
                        )
                    }
                    SheetActionRow(
                        iconRes = R.drawable.ic_line_shield_verified,
                        label = if (isTrusted) "Remove from trusted" else "Trust caller",
                        iconTint = if (isTrusted) palette.secondaryText else palette.callGreen,
                        onClick = onToggleTrust
                    )
                }
            }
        }

        // 6. Separated Destructive Actions
        Spacer(modifier = Modifier.height(16.dp))
        SheetGroupedSurface {
            if (hasNumber) {
                SheetActionRow(
                    iconRes = if (isBlocked) R.drawable.ic_line_success else R.drawable.ic_line_block,
                    label = if (isBlocked) "Unblock" else "Block",
                    iconTint = if (isBlocked) palette.callGreen else palette.missedCallRed,
                    labelColor = if (isBlocked) palette.callGreen else palette.missedCallRed,
                    showDividerAfter = true,
                    onClick = onBlock
                )
            }
            SheetActionRow(
                iconRes = R.drawable.ic_line_delete,
                label = "Delete call history",
                iconTint = palette.missedCallRed,
                labelColor = palette.missedCallRed,
                onClick = onDelete
            )
        }
    }
}

private const val SUGGESTION_MISSED_WINDOW_HOURS = 48.0
private const val SUGGESTION_FREQUENCY_WINDOW_MS = 21L * 24L * 60L * 60L * 1000L

internal fun buildRealSuggestions(
    groups: List<CallGroup>,
    resolveContact: (String) -> ContactItem?,
    isDismissed: (String, Long) -> Boolean,
    nowMillis: Long = System.currentTimeMillis()
): List<SuggestedCallItem> {
    if (groups.isEmpty()) return emptyList()

    val byNumber = LinkedHashMap<String, MutableList<CallGroup>>()
    for (g in groups) {
        if (g.direction == CallDirection.BLOCKED) continue
        val callable = com.aura.phone.core.telecom.PhoneNumberSanitizer.sanitizePhoneNumber(g.number)
        if (callable.isBlank()) continue
        val canonical = PhoneNumberNormalizer.normalize(callable).canonicalKey
        val key = canonical.ifBlank {
            callable.filter { it.isDigit() }.let { if (it.length >= 7) it.takeLast(10) else callable }
        }
        if (key.isBlank()) continue
        byNumber.getOrPut(key) { mutableListOf() }.add(g)
    }

    val windowStartMillis = nowMillis - SUGGESTION_FREQUENCY_WINDOW_MS
    val candidates = mutableListOf<Pair<Double, SuggestedCallItem>>()
    for ((key, list) in byNumber) {
        val records = list.flatMap { grp ->
            grp.records.ifEmpty {
                listOf(
                    com.aura.phone.core.model.CallRecord(
                        id = grp.primaryId,
                        number = grp.number,
                        cachedName = grp.displayName,
                        timestampMillis = grp.latestTimestampMillis,
                        durationSeconds = 0L,
                        direction = grp.direction,
                        simAccountId = grp.simAccountId
                    )
                )
            }
        }
            .filter { it.direction != CallDirection.BLOCKED }
            .sortedByDescending { it.timestampMillis }
        if (records.isEmpty()) continue

        val latest = records.first()
        if (isDismissed(key, latest.timestampMillis)) continue

        val latestMissed = records.firstOrNull { it.direction == CallDirection.MISSED }
        val hasConnectedFollowUp = latestMissed != null && records.any { rec ->
            rec.timestampMillis > latestMissed.timestampMillis &&
                (rec.direction == CallDirection.OUTGOING || rec.direction == CallDirection.INCOMING) &&
                rec.durationSeconds > 0L
        }
        val missedAgeHours = latestMissed?.let {
            ((nowMillis - it.timestampMillis) / (1000.0 * 60.0 * 60.0)).coerceAtLeast(0.0)
        } ?: Double.MAX_VALUE
        val isPendingMissedCallback = latestMissed != null &&
            !hasConnectedFollowUp &&
            missedAgeHours <= SUGGESTION_MISSED_WINDOW_HOURS

        val callsInWindow = records.count { it.timestampMillis >= windowStartMillis }
        if (!isPendingMissedCallback && callsInWindow == 0) continue

        val contact = resolveContact(latest.number)
        val displayName = contact?.displayName?.takeIf { it.isNotBlank() } ?: latest.displayName
        val ageHours = ((nowMillis - latest.timestampMillis) / (1000.0 * 60.0 * 60.0)).coerceAtLeast(0.0)

        val reason = when {
            isPendingMissedCallback -> formatPendingMissedReason(latestMissed!!.timestampMillis, nowMillis)
            callsInWindow >= 4 -> "Frequently called"
            else -> "Recently called"
        }

        val score = when {
            isPendingMissedCallback -> 200.0 - missedAgeHours * 0.8 + callsInWindow.coerceAtMost(20) * 1.5
            callsInWindow >= 4 -> 40.0 + callsInWindow.coerceAtMost(30) * 3.0 + (if (contact?.isStarred == true) 12.0 else 0.0) - ageHours * 0.15
            else -> callsInWindow.coerceAtMost(15) * 3.0 + (if (contact?.isStarred == true) 8.0 else 0.0) - ageHours * 0.15
        }

        candidates.add(
            score to SuggestedCallItem(
                key = key,
                number = latest.number,
                displayName = displayName,
                photoUri = contact?.photoUri,
                reason = reason,
                isMissed = isPendingMissedCallback,
                latestTimestampMillis = latest.timestampMillis
            )
        )
    }

    return candidates
        .sortedWith(
            compareByDescending<Pair<Double, SuggestedCallItem>> { it.first }
                .thenByDescending { it.second.latestTimestampMillis }
                .thenBy { it.second.key }
        )
        .map { it.second }
        .take(6)
}

private fun formatPendingMissedReason(timestampMillis: Long, nowMillis: Long): String {
    val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val cal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
    if (nowCal.get(Calendar.YEAR) == cal.get(Calendar.YEAR) &&
        nowCal.get(Calendar.DAY_OF_YEAR) == cal.get(Calendar.DAY_OF_YEAR)
    ) {
        return "Missed today"
    }
    val yest = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (yest.get(Calendar.YEAR) == cal.get(Calendar.YEAR) &&
        yest.get(Calendar.DAY_OF_YEAR) == cal.get(Calendar.DAY_OF_YEAR)
    ) {
        return "Missed yesterday"
    }
    return "Missed ${SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(timestampMillis))}"
}

internal sealed class RecentsListItem(val key: String) {
    data class Header(val dateGroup: String, val primaryId: Long, val itemKey: String = "header_${dateGroup}_$primaryId") : RecentsListItem(itemKey)
    data class Call(val group: CallGroup, val itemKey: String = "call_${group.primaryId}") : RecentsListItem(itemKey)
}

internal fun filterPreloadedCallGroups(
    allGroups: List<CallGroup>,
    filter: CallLogFilter
): List<CallGroup> {
    if (filter == CallLogFilter.ALL) return allGroups
    return allGroups.mapNotNull { group ->
        val matchingRecords = if (group.records.isNotEmpty()) {
            group.records.filter { record ->
                when (filter) {
                    CallLogFilter.ALL -> true
                    CallLogFilter.MISSED -> record.direction == CallDirection.MISSED
                    CallLogFilter.INCOMING -> record.direction == CallDirection.INCOMING
                    CallLogFilter.OUTGOING -> record.direction == CallDirection.OUTGOING
                }
            }
        } else {
            emptyList()
        }
        if (matchingRecords.isNotEmpty()) {
            val latest = matchingRecords.first()
            group.copy(
                primaryId = latest.id,
                displayName = latest.displayName,
                latestTimestampMillis = latest.timestampMillis,
                direction = latest.direction,
                simAccountId = latest.simAccountId,
                records = matchingRecords
            )
        } else {
            val groupMatches = when (filter) {
                CallLogFilter.ALL -> true
                CallLogFilter.MISSED -> group.direction == CallDirection.MISSED
                CallLogFilter.INCOMING -> group.direction == CallDirection.INCOMING
                CallLogFilter.OUTGOING -> group.direction == CallDirection.OUTGOING
            }
            if (group.records.isEmpty() && groupMatches) group else null
        }
    }
}
