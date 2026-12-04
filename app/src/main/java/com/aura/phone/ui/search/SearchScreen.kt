package com.aura.phone.ui.search

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.R
import com.aura.phone.core.designsystem.components.BlockOrReportDialog
import com.aura.phone.core.designsystem.components.ContactAvatar
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.MonochromeSearchField
import com.aura.phone.core.designsystem.components.NumberActionSheet
import com.aura.phone.core.designsystem.components.SegmentedListItem
import com.aura.phone.core.designsystem.components.SegmentedSectionLabel
import com.aura.phone.core.designsystem.components.modalTouchBoundary
import com.aura.phone.core.designsystem.components.safeNavigationAndImePadding
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.vicePageBackground
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallGroup
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.screening.PhoneNumberNormalizer
import com.aura.phone.core.search.T9SearchEngine
import com.aura.phone.core.telecom.PhoneNumberSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal data class SearchRecentEntry(
    val key: String,
    val displayName: String,
    val number: String,
    val subtitle: String,
    val photoUri: String?,
    val matchedContact: ContactItem?
)

@Composable
fun SearchScreen(
    contacts: List<ContactItem>,
    suggestedContacts: List<ContactItem>,
    t9SearchEngine: T9SearchEngine,
    hasContactsPermission: Boolean = true,
    useDotMatrixAvatars: Boolean = true,
    onCallClick: (String) -> Unit,
    onSelectContact: (ContactItem) -> Unit,
    onRequestPermission: () -> Unit = {},
    onNavigateBack: () -> Unit,
    onEditBeforeCall: (String) -> Unit = {},
    onBlockOrReport: (number: String, reason: String, reportAsSpam: Boolean) -> Unit = { _, _, _ -> },
    recentCallGroups: List<CallGroup> = emptyList(),
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val haptic = LocalHapticFeedback.current
    var query by rememberSaveable { mutableStateOf("") }
    var longPressNumberTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var blockReportTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    val predictiveBackMod = com.aura.phone.ui.navigation.rememberPredictiveBackModifier(enabled = true) {
        when {
            blockReportTarget != null -> blockReportTarget = null
            longPressNumberTarget != null -> longPressNumberTarget = null
            else -> {
                keyboardController?.hide()
                onNavigateBack()
            }
        }
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val idleSuggested = remember(suggestedContacts) {
        suggestedContacts
            .filter { it.displayName.isNotBlank() || it.primaryPhone != null }
            .distinctBy { it.id }
            .take(4)
    }

    val idleRecentCalls = remember(recentCallGroups, contacts, idleSuggested) {
        buildIdleRecentSearchEntries(
            recentCallGroups = recentCallGroups,
            contacts = contacts,
            excludedContacts = idleSuggested,
            limit = 4
        )
    }

    var searchSnapshot by remember { mutableStateOf(SearchQueryResult("", emptyList(), emptyList())) }
    val trimmedQuery = query.trim()

    LaunchedEffect(trimmedQuery, contacts, recentCallGroups) {
        if (trimmedQuery.isEmpty()) {
            searchSnapshot = SearchQueryResult("", emptyList(), emptyList())
        } else {
            if (trimmedQuery.length >= 2) {
                delay(20L)
            }
            val currentQuery = trimmedQuery
            val (foundContacts, foundRecents) = withContext(Dispatchers.Default) {
                val matchedContacts = t9SearchEngine.searchContacts(currentQuery, contacts, limit = 60)
                val matchedRecents = findMatchingRecentCalls(
                    query = currentQuery,
                    recentCallGroups = recentCallGroups,
                    contacts = contacts,
                    excludedContacts = matchedContacts,
                    limit = 15
                )
                matchedContacts to matchedRecents
            }
            // Latest-query-wins guard: only commit if this coroutine still owns the active query
            searchSnapshot = SearchQueryResult(
                query = currentQuery,
                contacts = foundContacts,
                recentCalls = foundRecents
            )
        }
    }

    val activeResults = if (searchSnapshot.query == trimmedQuery) searchSnapshot else SearchQueryResult(trimmedQuery, emptyList(), emptyList())

    Column(
        modifier = modifier
            .fillMaxSize()
            .modalTouchBoundary()
            .then(predictiveBackMod)
            .vicePageBackground()
            .statusBarsPadding()
            .safeNavigationAndImePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    keyboardController?.hide()
                    onNavigateBack()
                },
                modifier = Modifier.size(48.dp)
            ) {
                LineIcon(
                    iconRes = R.drawable.ic_line_back,
                    contentDescription = "Back",
                    tint = palette.primaryText,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            MonochromeSearchField(
                query = query,
                onQueryChange = { query = it },
                placeholder = "Search contacts and numbers",
                focusRequester = focusRequester,
                onSearch = { keyboardController?.hide() },
                modifier = Modifier.weight(1f)
            )
        }

        if (!hasContactsPermission && recentCallGroups.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Contacts permission required to search your phonebook.",
                    fontFamily = NeutralSansFamily,
                    fontSize = 14.sp,
                    color = palette.secondaryText,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .background(palette.primarySurface)
                        .clickable(role = Role.Button) { onRequestPermission() }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Grant access",
                        fontFamily = NeutralSansFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.primaryText
                    )
                }
            }
        } else if (trimmedQuery.isEmpty()) {
            if (idleSuggested.isEmpty() && idleRecentCalls.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (!hasContactsPermission) {
                            "Grant contacts access or type a number to dial."
                        } else {
                            "Type a name or number to search contacts."
                        },
                        fontFamily = NeutralSansFamily,
                        fontSize = 14.sp,
                        color = palette.secondaryText,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("search_idle_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (idleSuggested.isNotEmpty()) {
                        item(key = "idle_suggested_header") {
                            SegmentedSectionLabel(title = "Suggested people")
                        }
                        itemsIndexed(idleSuggested, key = { _, c -> "sug_${c.id}_${c.lookupKey}" }) { index, contact ->
                            val number = contact.primaryPhone?.number.orEmpty()
                            SearchContactRow(
                                index = index,
                                count = idleSuggested.size,
                                contact = contact,
                                query = "",
                                useDotMatrixAvatars = useDotMatrixAvatars,
                                onSelect = {
                                    keyboardController?.hide()
                                    onSelectContact(contact)
                                },
                                onCall = if (number.isNotBlank()) {
                                    {
                                        keyboardController?.hide()
                                        onCallClick(number)
                                    }
                                } else null,
                                onLongClick = if (number.isNotBlank()) {
                                    {
                                        keyboardController?.hide()
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        longPressNumberTarget = contact.displayName to number
                                    }
                                } else null
                            )
                        }
                    }

                    if (idleRecentCalls.isNotEmpty()) {
                        item(key = "idle_recents_spacer") {
                            Spacer(modifier = Modifier.height(if (idleSuggested.isNotEmpty()) 10.dp else 0.dp))
                        }
                        item(key = "idle_recents_header") {
                            SegmentedSectionLabel(title = "Recent calls")
                        }
                        itemsIndexed(idleRecentCalls, key = { _, r -> "idle_rec_${r.key}" }) { index, recent ->
                            SearchRecentRow(
                                index = index,
                                count = idleRecentCalls.size,
                                entry = recent,
                                query = "",
                                useDotMatrixAvatars = useDotMatrixAvatars,
                                onSelect = {
                                    keyboardController?.hide()
                                    if (recent.matchedContact != null) {
                                        onSelectContact(recent.matchedContact)
                                    } else {
                                        onEditBeforeCall(recent.number)
                                    }
                                },
                                onCall = {
                                    keyboardController?.hide()
                                    onCallClick(recent.number)
                                },
                                onLongClick = {
                                    keyboardController?.hide()
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    longPressNumberTarget = recent.displayName to recent.number
                                }
                            )
                        }
                    }
                }
            }
        } else if (activeResults.contacts.isEmpty() && activeResults.recentCalls.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (contacts.isEmpty() && recentCallGroups.isEmpty()) {
                        "No contacts available"
                    } else {
                        "No results for \"$trimmedQuery\""
                    },
                    fontFamily = NeutralSansFamily,
                    fontSize = 15.sp,
                    color = palette.secondaryText,
                    textAlign = TextAlign.Center
                )
                if (trimmedQuery.any { it.isDigit() }) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .background(palette.callGreen)
                            .clickable(role = Role.Button) {
                                keyboardController?.hide()
                                onCallClick(trimmedQuery)
                            }
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LineIcon(
                            iconRes = R.drawable.ic_line_call,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Call $trimmedQuery",
                            fontFamily = NeutralSansFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("search_results_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (activeResults.contacts.isNotEmpty()) {
                    item(key = "results_contacts_label") {
                        SegmentedSectionLabel(title = "Contacts (${activeResults.contacts.size})")
                    }
                    itemsIndexed(activeResults.contacts, key = { _, c -> "sr_${c.id}_${c.lookupKey}" }) { index, contact ->
                        val matchedPhone = resolveBestMatchedPhone(contact, trimmedQuery)
                        val primaryNum = matchedPhone?.number.orEmpty()
                        SearchContactRow(
                            index = index,
                            count = activeResults.contacts.size,
                            contact = contact,
                            displayPhone = matchedPhone,
                            query = trimmedQuery,
                            useDotMatrixAvatars = useDotMatrixAvatars,
                            onSelect = {
                                keyboardController?.hide()
                                onSelectContact(contact)
                            },
                            onCall = if (primaryNum.isNotBlank()) {
                                {
                                    keyboardController?.hide()
                                    onCallClick(primaryNum)
                                }
                            } else null,
                            onLongClick = if (primaryNum.isNotBlank()) {
                                {
                                    keyboardController?.hide()
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    longPressNumberTarget = contact.displayName to primaryNum
                                }
                            } else null
                        )
                    }
                }

                if (activeResults.recentCalls.isNotEmpty()) {
                    item(key = "results_recents_spacer") {
                        Spacer(modifier = Modifier.height(if (activeResults.contacts.isNotEmpty()) 10.dp else 0.dp))
                    }
                    item(key = "results_recents_label") {
                        SegmentedSectionLabel(title = "Recent calls (${activeResults.recentCalls.size})")
                    }
                    itemsIndexed(activeResults.recentCalls, key = { _, r -> "sr_rec_${r.key}" }) { index, recent ->
                        SearchRecentRow(
                            index = index,
                            count = activeResults.recentCalls.size,
                            entry = recent,
                            query = trimmedQuery,
                            useDotMatrixAvatars = useDotMatrixAvatars,
                            onSelect = {
                                keyboardController?.hide()
                                if (recent.matchedContact != null) {
                                    onSelectContact(recent.matchedContact)
                                } else {
                                    onEditBeforeCall(recent.number)
                                }
                            },
                            onCall = {
                                keyboardController?.hide()
                                onCallClick(recent.number)
                            },
                            onLongClick = {
                                keyboardController?.hide()
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                longPressNumberTarget = recent.displayName to recent.number
                            }
                        )
                    }
                }
            }
        }
    }

    longPressNumberTarget?.let { (name, number) ->
        if (number.isNotBlank()) {
            NumberActionSheet(
                title = name,
                number = number,
                onDismiss = { longPressNumberTarget = null },
                onEditBeforeCall = { onEditBeforeCall(number) },
                onBlockOrReport = { blockReportTarget = name to number }
            )
        } else {
            longPressNumberTarget = null
        }
    }

    blockReportTarget?.let { (name, number) ->
        BlockOrReportDialog(
            displayName = name,
            number = number,
            onDismiss = { blockReportTarget = null },
            onConfirm = { reason, reportAsSpam ->
                onBlockOrReport(number, reason, reportAsSpam)
                blockReportTarget = null
            }
        )
    }
}

private data class SearchQueryResult(
    val query: String,
    val contacts: List<ContactItem>,
    val recentCalls: List<SearchRecentEntry>
)

@Composable
private fun SearchContactRow(
    index: Int,
    count: Int,
    contact: ContactItem,
    query: String,
    useDotMatrixAvatars: Boolean,
    onSelect: () -> Unit,
    onCall: (() -> Unit)?,
    onLongClick: (() -> Unit)?,
    displayPhone: com.aura.phone.core.model.ContactPhone? = contact.primaryPhone
) {
    val palette = LocalAuraPalette.current
    SegmentedListItem(
        index = index,
        count = count,
        onClick = onSelect,
        onLongClick = onLongClick,
        onLongClickLabel = if (onLongClick != null) "Number options" else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ContactAvatar(
                displayName = contact.displayName,
                photoUri = contact.photoUri,
                size = 38.dp,
                useDotMatrix = useDotMatrixAvatars
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                HighlightedMatchText(
                    text = contact.displayName,
                    query = query,
                    baseColor = palette.primaryText,
                    highlightColor = palette.characterPink,
                    fontSize = 15.5f
                )
                displayPhone?.let { phone ->
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (phone.label.isNotBlank()) {
                            Text(
                                text = "${phone.label} · ",
                                fontFamily = NeutralSansFamily,
                                fontSize = 12.5.sp,
                                color = palette.tertiaryText,
                                maxLines = 1
                            )
                        }
                        HighlightedMatchText(
                            text = phone.number,
                            query = query,
                            baseColor = palette.secondaryText,
                            highlightColor = palette.characterPink,
                            fontSize = 12.5f
                        )
                    }
                }
            }
            if (onCall != null) {
                IconButton(
                    onClick = onCall,
                    modifier = Modifier.size(48.dp)
                ) {
                    LineIcon(
                        iconRes = R.drawable.ic_line_call,
                        contentDescription = "Call ${contact.displayName}",
                        tint = palette.secondaryText,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchRecentRow(
    index: Int,
    count: Int,
    entry: SearchRecentEntry,
    query: String,
    useDotMatrixAvatars: Boolean,
    onSelect: () -> Unit,
    onCall: () -> Unit,
    onLongClick: () -> Unit
) {
    val palette = LocalAuraPalette.current
    SegmentedListItem(
        index = index,
        count = count,
        onClick = onSelect,
        onLongClick = onLongClick,
        onLongClickLabel = "Number options"
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ContactAvatar(
                displayName = entry.displayName,
                photoUri = entry.photoUri,
                size = 38.dp,
                useDotMatrix = useDotMatrixAvatars
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                HighlightedMatchText(
                    text = entry.displayName,
                    query = query,
                    baseColor = palette.primaryText,
                    highlightColor = palette.characterPink,
                    fontSize = 15.5f
                )
                Spacer(modifier = Modifier.height(2.dp))
                HighlightedMatchText(
                    text = entry.subtitle,
                    query = if (entry.subtitle == entry.number) query else "",
                    baseColor = palette.secondaryText,
                    highlightColor = palette.characterPink,
                    fontSize = 12.5f
                )
            }
            IconButton(
                onClick = onCall,
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Call ${entry.displayName}" }
            ) {
                LineIcon(
                    iconRes = R.drawable.ic_line_call,
                    contentDescription = null,
                    tint = palette.secondaryText,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

internal fun buildIdleRecentSearchEntries(
    recentCallGroups: List<CallGroup>,
    contacts: List<ContactItem>,
    excludedContacts: List<ContactItem>,
    limit: Int
): List<SearchRecentEntry> {
    if (recentCallGroups.isEmpty() || limit <= 0) return emptyList()
    val excludedIds = excludedContacts.map { it.id }.toSet()
    val seenKeys = HashSet<String>(limit * 2)
    val contactByCanonical = contacts.flatMap { c ->
        c.phones.mapNotNull { p ->
            val canon = PhoneNumberNormalizer.normalize(p.normalizedNumber.ifBlank { p.number }).canonicalKey
            canon.takeIf { it.isNotBlank() }?.to(c)
        }
    }.toMap()

    val out = ArrayList<SearchRecentEntry>(limit)
    for (group in recentCallGroups) {
        if (group.direction == CallDirection.BLOCKED) continue
        val callable = PhoneNumberSanitizer.sanitizePhoneNumber(group.number)
        if (callable.isBlank()) continue
        val canonical = PhoneNumberNormalizer.normalize(callable).canonicalKey
        val key = canonical.ifBlank { callable }
        if (!seenKeys.add(key)) continue
        val matchedContact = if (canonical.isNotBlank()) contactByCanonical[canonical] else null
        if (matchedContact != null && matchedContact.id in excludedIds) continue

        val name = matchedContact?.displayName?.takeIf { it.isNotBlank() } ?: group.displayName
        val sub = if (name == group.number) group.dateGroup.ifBlank { "Recent call" } else group.number
        out.add(
            SearchRecentEntry(
                key = key,
                displayName = name,
                number = group.number,
                subtitle = sub,
                photoUri = matchedContact?.photoUri,
                matchedContact = matchedContact
            )
        )
        if (out.size >= limit) break
    }
    return out
}

internal fun findMatchingRecentCalls(
    query: String,
    recentCallGroups: List<CallGroup>,
    contacts: List<ContactItem>,
    excludedContacts: List<ContactItem>,
    limit: Int
): List<SearchRecentEntry> {
    val cleanQuery = query.trim()
    if (cleanQuery.isEmpty() || recentCallGroups.isEmpty()) return emptyList()
    val queryDigits = cleanQuery.filter { it.isDigit() }
    val excludedIds = excludedContacts.map { it.id }.toSet()
    val excludedPhoneKeys = excludedContacts.flatMap { c ->
        c.phones.mapNotNull { PhoneNumberNormalizer.normalize(it.normalizedNumber.ifBlank { it.number }).canonicalKey.takeIf { k -> k.isNotBlank() } }
    }.toSet()

    val contactByCanonical = contacts.flatMap { c ->
        c.phones.mapNotNull { p ->
            val canon = PhoneNumberNormalizer.normalize(p.normalizedNumber.ifBlank { p.number }).canonicalKey
            canon.takeIf { it.isNotBlank() }?.to(c)
        }
    }.toMap()

    val seen = HashSet<String>(limit)
    val out = ArrayList<SearchRecentEntry>(limit)
    for (group in recentCallGroups) {
        if (group.direction == CallDirection.BLOCKED) continue
        val callable = PhoneNumberSanitizer.sanitizePhoneNumber(group.number)
        if (callable.isBlank()) continue
        val canonical = PhoneNumberNormalizer.normalize(callable).canonicalKey
        val dedupeKey = canonical.ifBlank { callable }
        if (canonical in excludedPhoneKeys) continue
        val matchedContact = if (canonical.isNotBlank()) contactByCanonical[canonical] else null
        if (matchedContact != null && matchedContact.id in excludedIds) continue

        val name = matchedContact?.displayName?.takeIf { it.isNotBlank() } ?: group.displayName
        val numberDigits = callable.filter { it.isDigit() }
        val foldedQuery = com.aura.phone.core.search.T9SearchEngine.foldForSearch(cleanQuery)
        val matchesText = (foldedQuery.isNotEmpty() &&
            com.aura.phone.core.search.T9SearchEngine.foldForSearch(name).contains(foldedQuery)) ||
            name.contains(cleanQuery, ignoreCase = true) ||
            group.number.contains(cleanQuery, ignoreCase = true) ||
            (queryDigits.length >= 2 && numberDigits.contains(queryDigits))
        if (!matchesText) continue
        if (!seen.add(dedupeKey)) continue

        out.add(
            SearchRecentEntry(
                key = dedupeKey,
                displayName = name,
                number = group.number,
                subtitle = group.number,
                photoUri = matchedContact?.photoUri,
                matchedContact = matchedContact
            )
        )
        if (out.size >= limit) break
    }
    return out
}

internal fun resolveBestMatchedPhone(contact: ContactItem, query: String): com.aura.phone.core.model.ContactPhone? {
    val cleanDigits = query.filter { it.isDigit() }
    if (cleanDigits.length >= 2) {
        val exactMatch = contact.phones.firstOrNull { phone ->
            phone.number.filter { it.isDigit() }.contains(cleanDigits) ||
                phone.normalizedNumber.filter { it.isDigit() }.contains(cleanDigits)
        }
        if (exactMatch != null) return exactMatch
    }
    return contact.primaryPhone
}

@Composable
private fun HighlightedMatchText(
    text: String,
    query: String,
    baseColor: Color,
    highlightColor: Color,
    fontSize: Float
) {
    val clean = query.trim()
    val annotated = remember(text, clean, highlightColor) {
        buildAnnotatedString {
            val ranges = com.aura.phone.core.search.T9SearchEngine.findHighlightRanges(text, clean)
            if (ranges.isEmpty()) {
                append(text)
            } else {
                var cursor = 0
                for (range in ranges) {
                    val start = range.first.coerceIn(cursor, text.length)
                    val end = (range.last + 1).coerceIn(start, text.length)
                    if (start > cursor) {
                        append(text.substring(cursor, start))
                    }
                    if (end > start) {
                        withStyle(SpanStyle(color = highlightColor, fontWeight = FontWeight.SemiBold)) {
                            append(text.substring(start, end))
                        }
                    }
                    cursor = end
                }
                if (cursor < text.length) {
                    append(text.substring(cursor))
                }
            }
        }
    }
    Text(
        text = annotated,
        fontFamily = NeutralSansFamily,
        fontSize = fontSize.sp,
        color = baseColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}
