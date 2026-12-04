package com.aura.phone.ui.contacts

import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.aura.phone.R
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.AuraApplication
import com.aura.phone.core.contacts.ContactGroupItem
import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.contacts.MyProfileCard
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
import com.aura.phone.core.designsystem.theme.AuraPlatformTextStyle
import com.aura.phone.core.designsystem.theme.BottomSheetTopShape
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.SuggestedCardShape
import com.aura.phone.core.designsystem.theme.vicePageBackground
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.core.model.SimAccount
import com.aura.phone.core.screening.PhoneNumberNormalizer
import com.aura.phone.core.settings.CallExtrasRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ContactsScreen(
    contactsRepository: ContactsRepository,
    onCallClick: (number: String, sim: SimAccount?) -> Unit,
    onCustomizePoster: (ContactItem) -> Unit,
    modifier: Modifier = Modifier,
    preloadedContacts: List<ContactItem>? = null,
    simAccounts: List<SimAccount>? = null,
    callExtrasRepository: CallExtrasRepository? = null,
    useDotMatrixAvatars: Boolean = true,
    hasContactsPermission: Boolean = true,
    applyStatusBarPadding: Boolean = true,
    listState: LazyListState = rememberLazyListState(),
    externalSelectedContact: ContactItem? = null,
    onExternalContactConsumed: () -> Unit = {},
    onRequestPermission: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenHelpFeedback: () -> Unit = {},
    onEditBeforeCall: (String) -> Unit = {},
    onOpenContactEditor: ((com.aura.phone.core.contacts.EditableContactDraft) -> Unit)? = null,
    directory: ContactDirectory? = null,
    preloadedMyProfile: MyProfileCard? = null,
    hasPreloadedMyProfile: Boolean = false,
    preloadedBlockedKeys: Set<String>? = null
) {
    val palette = LocalAuraPalette.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val app = context.applicationContext as AuraApplication
    val spamRepo = app.spamShieldRepository
    val availableSims = remember(simAccounts) {
        simAccounts ?: app.telecomController.getAvailablePhoneAccounts()
    }

    var selectedContactForDetail by remember { mutableStateOf<ContactItem?>(null) }
    var isOpeningEditor by remember { mutableStateOf(false) }
    var contactToBlock by remember { mutableStateOf<ContactItem?>(null) }
    var longPressNumberTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var blockReportNumberTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var noteTargetContact by remember { mutableStateOf<ContactItem?>(null) }
    var showGroupsSheet by remember { mutableStateOf(false) }
    var showMyProfileSheet by remember { mutableStateOf(false) }
    var preferredSimId by remember { mutableStateOf<String?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showAllFavorites by rememberSaveable { mutableStateOf(false) }
    var showFavoritePicker by remember { mutableStateOf(false) }
    var favoriteCallPickerContact by remember { mutableStateOf<ContactItem?>(null) }
    var favoriteLongPressTarget by remember { mutableStateOf<ContactItem?>(null) }
    var optimisticStarOverrides by remember { mutableStateOf<Map<Long, Boolean>>(emptyMap()) }

    LaunchedEffect(externalSelectedContact) {
        if (externalSelectedContact != null) {
            selectedContactForDetail = externalSelectedContact
            onExternalContactConsumed()
        }
    }

    BackHandler(
        enabled = menuExpanded || selectedContactForDetail != null || contactToBlock != null ||
            longPressNumberTarget != null || blockReportNumberTarget != null ||
            noteTargetContact != null || showGroupsSheet || showMyProfileSheet ||
            showFavoritePicker || favoriteCallPickerContact != null || favoriteLongPressTarget != null
    ) {
        when {
            menuExpanded -> menuExpanded = false
            favoriteCallPickerContact != null -> favoriteCallPickerContact = null
            favoriteLongPressTarget != null -> favoriteLongPressTarget = null
            showFavoritePicker -> showFavoritePicker = false
            noteTargetContact != null -> noteTargetContact = null
            contactToBlock != null -> contactToBlock = null
            blockReportNumberTarget != null -> blockReportNumberTarget = null
            longPressNumberTarget != null -> longPressNumberTarget = null
            showGroupsSheet -> showGroupsSheet = false
            showMyProfileSheet -> showMyProfileSheet = false
            selectedContactForDetail != null -> selectedContactForDetail = null
        }
    }

    fun callContact(contact: ContactItem, number: String) {
        scope.launch {
            val preferredId = spamRepo.getSimPreference(contact.lookupKey)
            onCallClick(number, availableSims.firstOrNull { it.id == preferredId })
        }
    }

    fun launchFavoriteCall(contact: ContactItem) {
        val callablePhones = consolidateDisplayPhones(contact.phones).filter { it.number.isNotBlank() }
        when {
            callablePhones.isEmpty() -> return
            callablePhones.size == 1 -> callContact(contact, callablePhones.first().number)
            else -> favoriteCallPickerContact = contact
        }
    }

    fun toggleFavorite(contact: ContactItem, targetStarred: Boolean) {
        optimisticStarOverrides = optimisticStarOverrides + (contact.id to targetStarred)
        if (selectedContactForDetail?.id == contact.id) {
            selectedContactForDetail = selectedContactForDetail?.copy(isStarred = targetStarred)
        }
        scope.launch {
            val ok = contactsRepository.toggleStar(contact.id, targetStarred)
            if (!ok) {
                optimisticStarOverrides = optimisticStarOverrides - contact.id
                if (selectedContactForDetail?.id == contact.id) {
                    selectedContactForDetail = selectedContactForDetail?.copy(isStarred = !targetStarred)
                }
                android.widget.Toast.makeText(
                    context,
                    "Unable to update favorites",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    LaunchedEffect(selectedContactForDetail) {
        selectedContactForDetail?.let {
            preferredSimId = spamRepo.getSimPreference(it.lookupKey)
        }
    }

    val currentDirectory = when {
        !hasContactsPermission -> ContactDirectory.Empty
        directory != null -> directory
        else -> {
            val contacts = preloadedContacts ?: remember(contactsRepository) {
                contactsRepository.getContacts()
            }.collectAsState(initial = emptyList()).value
            var fallbackDirectory by remember { mutableStateOf(ContactDirectory.Empty) }
            LaunchedEffect(contacts) {
                fallbackDirectory = withContext(Dispatchers.Default) { ContactDirectory(sortDirectoryContacts(contacts)) }
            }
            fallbackDirectory
        }
    }
    val sortedContacts = currentDirectory.contacts
    var queriedMyProfile by remember { mutableStateOf<MyProfileCard?>(null) }
    LaunchedEffect(contactsRepository, hasContactsPermission, hasPreloadedMyProfile) {
        if (hasPreloadedMyProfile) return@LaunchedEffect
        queriedMyProfile = if (hasContactsPermission) contactsRepository.getMyProfile() else null
    }
    val myProfile = if (hasPreloadedMyProfile) preloadedMyProfile else queriedMyProfile
    val notesMap by (callExtrasRepository?.notes?.collectAsState(initial = emptyMap())
        ?: remember { mutableStateOf(emptyMap()) })
    val blockedCanonicalSet = preloadedBlockedKeys ?: run {
        val blockedNumbers by spamRepo.getBlockedNumbers().collectAsState(initial = emptyList())
        remember(blockedNumbers) {
            blockedNumbers.mapNotNull { item ->
                item.canonicalKey.ifBlank {
                    PhoneNumberNormalizer.normalize(item.number).canonicalKey
                }.takeIf { it.isNotBlank() }
            }.toSet()
        }
    }

    LaunchedEffect(sortedContacts) {
        if (optimisticStarOverrides.isNotEmpty()) {
            val remaining = optimisticStarOverrides.filter { (id, wanted) ->
                val actual = sortedContacts.firstOrNull { it.id == id }?.isStarred
                actual != null && actual != wanted
            }
            if (remaining.size != optimisticStarOverrides.size) {
                optimisticStarOverrides = remaining
            }
        }
    }

    val effectiveSortedContacts = remember(sortedContacts, optimisticStarOverrides) {
        if (optimisticStarOverrides.isEmpty()) {
            sortedContacts
        } else {
            sortedContacts.map { c ->
                optimisticStarOverrides[c.id]?.let { c.copy(isStarred = it) } ?: c
            }
        }
    }

    val starredContacts = remember(currentDirectory, effectiveSortedContacts) {
        if (effectiveSortedContacts === sortedContacts) currentDirectory.favorites
        else effectiveSortedContacts.filter { it.isStarred }.distinctBy { it.id to it.lookupKey }
    }
    val hasFavoritesSection = hasContactsPermission && sortedContacts.isNotEmpty()
    val sectionIndex = currentDirectory.sections
    val sectionedContacts = sectionIndex.sections
    val hasFastScrollRail = hasContactsPermission && sortedContacts.isNotEmpty() && sectionIndex.railLabels.isNotEmpty()

    var editorDraft by remember { mutableStateOf<com.aura.phone.core.contacts.EditableContactDraft?>(null) }
    var contactToDelete by remember { mutableStateOf<ContactItem?>(null) }
    var historyTargetContact by remember { mutableStateOf<ContactItem?>(null) }
    var qrTargetContact by remember { mutableStateOf<ContactItem?>(null) }
    var askContactActionTarget by remember { mutableStateOf<ContactItem?>(null) }
    var ringtoneTargetContactId by remember { mutableStateOf<Long?>(null) }

    val contactsAppSettingsFlow = remember(context) {
        (context.applicationContext as? AuraApplication)?.settingsRepository?.settings
    }
    val contactsAppSettings by (contactsAppSettingsFlow?.collectAsState(initial = com.aura.phone.core.settings.AppSettings())
        ?: remember { mutableStateOf(com.aura.phone.core.settings.AppSettings()) })

    fun onContactRowClick(contact: ContactItem) {
        when (contactsAppSettings.onContactClickAction) {
            com.aura.phone.core.settings.ContactClickAction.CALL -> {
                val primary = contact.primaryPhone?.number.orEmpty()
                if (primary.isNotBlank()) {
                    onCallClick(primary, null)
                } else {
                    selectedContactForDetail = contact
                }
            }
            com.aura.phone.core.settings.ContactClickAction.ASK -> {
                if (contact.primaryPhone != null) {
                    askContactActionTarget = contact
                } else {
                    selectedContactForDetail = contact
                }
            }
            com.aura.phone.core.settings.ContactClickAction.VIEW -> {
                selectedContactForDetail = contact
            }
        }
    }

    val contactRingtoneLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val targetId = ringtoneTargetContactId
        ringtoneTargetContactId = null
        if (targetId != null && result.resultCode == android.app.Activity.RESULT_OK) {
            val pickedUri = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            scope.launch {
                val ok = contactsRepository.updateContactRingtone(targetId, pickedUri?.toString())
                android.widget.Toast.makeText(
                    context,
                    if (ok) "Contact ringtone updated" else "Could not update ringtone",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun launchCreateContact(prefillNumber: String = "") {
        if (isOpeningEditor) return
        val draft = com.aura.phone.core.contacts.EditableContactDraft(
            phones = listOf(com.aura.phone.core.contacts.EditableContactPhone(prefillNumber))
        )
        if (onOpenContactEditor != null) {
            onOpenContactEditor(draft)
        } else {
            editorDraft = draft
        }
    }

    fun shareMyProfile() {
        val profile = myProfile
        if (profile == null) {
            showMyProfileSheet = true
            return
        }
        val text = buildString {
            append(profile.displayName)
            profile.phoneNumbers.forEach { append("\n").append(it) }
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share my contact card")) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .vicePageBackground()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box {
                EditorialScreenHeader(
                    title = "Contacts",
                    applyStatusBarPadding = applyStatusBarPadding,
                    onOverflowClick = { menuExpanded = true }
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 56.dp, end = 16.dp)
                ) {
                    val menuItems = listOf(
                        MonochromeMenuItem("Create contact", R.drawable.ic_line_person_add, ::launchCreateContact),
                        MonochromeMenuItem("Settings", R.drawable.ic_line_settings, onOpenSettings),
                        MonochromeMenuItem("Help and feedback", R.drawable.ic_line_feedback, onOpenHelpFeedback)
                    )
                    MonochromePopupMenu(
                        expanded = menuExpanded,
                        items = menuItems,
                        onDismiss = { menuExpanded = false }
                    )
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                val navBottomPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = if (hasFastScrollRail) 36.dp else 14.dp,
                        bottom = navBottomPad + 92.dp
                    )
                ) {
                    // My profile Section
                    item(key = "my_profile_header") {
                        SegmentedSectionLabel(title = "My profile")
                    }
                    item(key = "my_contact_card") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = { shareMyProfile() })
                                    .padding(horizontal = 12.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LineIcon(
                                    iconRes = R.drawable.ic_line_person,
                                    contentDescription = null,
                                    tint = palette.secondaryText,
                                    modifier = Modifier.size(21.dp)
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = myProfile?.displayName?.takeIf { it != "Me" } ?: "My contact card",
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 15.5.sp,
                                    color = palette.primaryText,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                LineIcon(
                                    iconRes = R.drawable.ic_line_share,
                                    contentDescription = "Share contact card",
                                    tint = palette.secondaryText,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 48.dp, end = 12.dp)
                                    .height(0.5.dp)
                                    .background(palette.subtleOutline)
                            )
                        }
                    }
                    item(key = "my_groups") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = { showGroupsSheet = true })
                                .padding(horizontal = 12.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LineIcon(
                                iconRes = R.drawable.ic_line_contacts,
                                contentDescription = null,
                                tint = palette.secondaryText,
                                modifier = Modifier.size(21.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(
                                text = "My groups",
                                fontFamily = NeutralSansFamily,
                                fontSize = 15.5.sp,
                                color = palette.primaryText,
                                modifier = Modifier.weight(1f)
                            )
                            LineIcon(
                                iconRes = R.drawable.ic_line_chevron_right,
                                contentDescription = null,
                                tint = palette.secondaryText,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    // Compact Premium Favorites Card Section
                    if (hasFavoritesSection) {
                        item(key = "favorites_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 4.dp, end = 2.dp, top = 6.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Favorites",
                                    fontFamily = NeutralSansFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    letterSpacing = 0.2.sp,
                                    color = palette.secondaryText,
                                    modifier = Modifier.weight(1f)
                                )
                                if (starredContacts.size > 4) {
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(role = Role.Button) {
                                                showAllFavorites = !showAllFavorites
                                            }
                                            .padding(horizontal = 10.dp)
                                            .testTag("favorites_see_all_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (showAllFavorites) "Show less" else "See all",
                                            fontFamily = NeutralSansFamily,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 13.sp,
                                            color = palette.accentPeach
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { showFavoritePicker = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("favorites_add_button")
                                ) {
                                    LineIcon(
                                        iconRes = R.drawable.ic_line_add,
                                        contentDescription = "Add favorite",
                                        tint = palette.primaryText,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        item(key = "favorites_content") {
                            if (starredContacts.isEmpty()) {
                                val emptyShape = RoundedCornerShape(16.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 12.dp)
                                        .heightIn(min = 54.dp)
                                        .clip(emptyShape)
                                        .background(palette.primarySurface)
                                        .border(0.5.dp, palette.subtleOutline, emptyShape)
                                        .clickable(role = Role.Button) { showFavoritePicker = true }
                                        .padding(horizontal = 14.dp, vertical = 12.dp)
                                        .testTag("favorites_empty_card"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    LineIcon(
                                        iconRes = R.drawable.ic_line_star,
                                        contentDescription = null,
                                        tint = palette.accentPeach,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Add people you call often",
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 14.sp,
                                        color = palette.secondaryText,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Add",
                                        fontFamily = NeutralSansFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.sp,
                                        color = palette.characterPink
                                    )
                                }
                            } else {
                                val displayedFavorites = if (showAllFavorites || starredContacts.size <= 4) {
                                    starredContacts
                                } else {
                                    starredContacts.take(4)
                                }
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 12.dp)
                                        .testTag("favorites_grid")
                                ) {
                                    val density = LocalDensity.current
                                    val useTwoColumns = maxWidth >= 300.dp && density.fontScale < 1.35f
                                    if (useTwoColumns) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            displayedFavorites.chunked(2).forEach { pair ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    pair.forEach { fav ->
                                                        FavoriteContactCard(
                                                            contact = fav,
                                                            useDotMatrixAvatars = useDotMatrixAvatars,
                                                            onOpenDetails = { selectedContactForDetail = fav },
                                                            onCallClick = { launchFavoriteCall(fav) },
                                                            onLongClick = {
                                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                favoriteLongPressTarget = fav
                                                            },
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                    if (pair.size == 1) {
                                                        Spacer(modifier = Modifier.weight(1f))
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            displayedFavorites.forEach { fav ->
                                                FavoriteContactCard(
                                                    contact = fav,
                                                    useDotMatrixAvatars = useDotMatrixAvatars,
                                                    onOpenDetails = { selectedContactForDetail = fav },
                                                    onCallClick = { launchFavoriteCall(fav) },
                                                    onLongClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        favoriteLongPressTarget = fav
                                                    },
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!hasContactsPermission) {
                        item(key = "contacts_permission_missing") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp)
                                    .clip(SuggestedCardShape)
                                    .background(palette.primarySurface)
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "Contacts permission required",
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 16.sp,
                                        color = palette.primaryText
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(palette.secondarySurface)
                                            .clickable { onRequestPermission() }
                                            .padding(horizontal = 20.dp, vertical = 10.dp)
                                    ) {
                                        Text("Grant Access", fontFamily = NeutralSansFamily, color = palette.primaryText)
                                    }
                                }
                            }
                        }
                    } else if (sortedContacts.isEmpty()) {
                        item(key = "contacts_empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp)
                                    .clip(SuggestedCardShape)
                                    .background(palette.primarySurface)
                                    .padding(28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No contacts saved yet",
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 15.sp,
                                    color = palette.secondaryText
                                )
                            }
                        }
                    } else {
                        sectionedContacts.forEach { (section, list) ->
                            item(key = "sec_hdr_$section") {
                                SegmentedSectionLabel(title = section)
                            }
                            itemsIndexed(
                                items = list,
                                key = { _, c -> "con_${c.id}_${c.lookupKey}" },
                                contentType = { _, _ -> "contact_row" }
                            ) { index, contact ->
                                val primaryNum = contact.primaryPhone?.number.orEmpty()
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    val rowShape = RoundedCornerShape(12.dp)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(rowShape)
                                            .combinedClickable(
                                                onLongClickLabel = if (primaryNum.isNotBlank()) "Number options" else null,
                                                onLongClick = if (primaryNum.isNotBlank()) {
                                                    {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        longPressNumberTarget = contact.displayName to primaryNum
                                                    }
                                                } else null,
                                                onClick = { onContactRowClick(contact) }
                                            )
                                    ) {
                                        ContactListItem(
                                            contact = contact,
                                            useDotMatrixAvatars = useDotMatrixAvatars
                                        )
                                    }
                                    if (index < list.lastIndex) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 66.dp, end = 12.dp)
                                                .height(0.5.dp)
                                                .background(palette.subtleOutline)
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.height(8.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                // Responsive Monochrome Alphabet Fast-Scroll Rail (tap + continuous drag + active sync)
                if (hasFastScrollRail) {
                    ContactsAlphabetFastScrollBar(
                        sectionIndex = sectionIndex,
                        listState = listState,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .navigationBarsPadding()
                            .padding(top = 8.dp, bottom = 76.dp, end = 4.dp)
                    )
                }
            }
        }
    }

    // Contact Detail Bottom Sheet
    selectedContactForDetail?.let { contact ->
        val primaryNumber = contact.primaryPhone?.number.orEmpty()
        val existingNote = primaryNumber.takeIf { it.isNotBlank() }?.let {
            callExtrasRepository?.getNoteForNumber(it)?.text ?: notesMap[callExtrasRepository?.normalizeKey(it)]?.text
        }
        val isContactBlocked = remember(contact.phones, blockedCanonicalSet) {
            contact.phones.any { phone ->
                val canonical = PhoneNumberNormalizer.normalize(phone.normalizedNumber.ifBlank { phone.number }).canonicalKey
                canonical.isNotBlank() && canonical in blockedCanonicalSet
            }
        }
        val detailSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedContactForDetail = null },
            sheetState = detailSheetState,
            containerColor = palette.bottomSheet,
            shape = BottomSheetTopShape
        ) {
            Box(modifier = Modifier.modalTouchBoundary()) {
                ContactDetailContent(
                contact = contact,
                existingNote = existingNote,
                useDotMatrixAvatars = useDotMatrixAvatars,
                isBlocked = isContactBlocked,
                onCall = { phone ->
                    selectedContactForDetail = null
                    callContact(contact, phone.number)
                },
                onMessage = { phone ->
                    selectedContactForDetail = null
                    val smsIntent = Intent(
                        Intent.ACTION_VIEW,
                        com.aura.phone.core.telecom.PhoneNumberSanitizer.buildSmsUri(phone.number)
                    )
                    runCatching { context.startActivity(smsIntent) }
                },
                onEdit = {
                    if (!isOpeningEditor) {
                        isOpeningEditor = true
                        val target = contact
                        scope.launch {
                            try {
                                val loaded = runCatching {
                                    contactsRepository.loadFullContactDetails(target.id)
                                }.getOrNull()
                                if (selectedContactForDetail?.id != target.id) return@launch
                                val draft = loaded?.draft ?: com.aura.phone.core.contacts.EditableContactDraft(
                                    contactId = target.id,
                                    lookupKey = target.lookupKey,
                                    firstName = target.displayName,
                                    phones = target.phones.map {
                                        com.aura.phone.core.contacts.EditableContactPhone(
                                            number = it.number,
                                            type = it.type
                                        )
                                    }.ifEmpty { listOf(com.aura.phone.core.contacts.EditableContactPhone("")) },
                                    photoUri = target.photoUri,
                                    starred = target.isStarred
                                )
                                runCatching { detailSheetState.hide() }
                                selectedContactForDetail = null
                                if (onOpenContactEditor != null) {
                                    onOpenContactEditor(draft)
                                } else {
                                    editorDraft = draft
                                }
                            } finally {
                                isOpeningEditor = false
                            }
                        }
                    }
                },
                onShare = {
                    val target = contact
                    scope.launch {
                        val vcfUri = com.aura.phone.core.contacts.VcfContactService.createShareVcfUri(
                            context = context,
                            contact = target,
                            contactsRepository = contactsRepository
                        )
                        if (vcfUri != null) {
                            com.aura.phone.core.contacts.VcfContactService.launchShareVcfIntent(
                                context = context,
                                vcfUri = vcfUri,
                                title = target.displayName
                            )
                        } else {
                            val shareText = "${target.displayName}\n" + target.phones.joinToString("\n") { "${it.label}: ${it.number}" }
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share Contact")) }
                        }
                    }
                },
                onCallHistory = {
                    selectedContactForDetail = null
                    historyTargetContact = contact
                },
                onQrShare = {
                    qrTargetContact = contact
                },
                onRingtone = {
                    val targetId = contact.id
                    ringtoneTargetContactId = targetId
                    scope.launch {
                        val existing = contactsRepository.loadFullContactDetails(targetId)?.draft?.customRingtoneUri
                        val pickerIntent = Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_RINGTONE)
                            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, "Ringtone for ${contact.displayName}")
                            if (!existing.isNullOrBlank()) {
                                putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(existing))
                            }
                        }
                        runCatching { contactRingtoneLauncher.launch(pickerIntent) }
                    }
                },
                onCopyNumber = { number ->
                    copyPhoneNumberToClipboard(context, number)
                },
                onDelete = {
                    contactToDelete = contact
                },
                onStarToggle = {
                    toggleFavorite(contact, !contact.isStarred)
                },
                onCustomizePoster = {
                    selectedContactForDetail = null
                    onCustomizePoster(contact)
                },
                onEditNote = {
                    noteTargetContact = contact
                },
                onBlock = {
                    val c = selectedContactForDetail
                    if (isContactBlocked && c != null) {
                        scope.launch {
                            c.phones.forEach { phone ->
                                spamRepo.unblockNumber(phone.number)
                            }
                        }
                    } else {
                        selectedContactForDetail = null
                        contactToBlock = c
                    }
                },
                availableSims = availableSims,
                preferredSimId = preferredSimId,
                onSelectPreferredSim = { simId ->
                    scope.launch {
                        spamRepo.setSimPreference(contact.lookupKey, simId ?: "")
                        preferredSimId = simId
                    }
                },
                onLongPressPhone = { phone ->
                    if (phone.number.isNotBlank()) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        selectedContactForDetail = null
                        longPressNumberTarget = contact.displayName to phone.number
                    }
                }
            )
            }
        }
    }

    longPressNumberTarget?.let { (name, number) ->
        NumberActionSheet(
            title = name,
            number = number,
            onDismiss = { longPressNumberTarget = null },
            onEditBeforeCall = { onEditBeforeCall(number) },
            onBlockOrReport = { blockReportNumberTarget = name to number }
        )
    }

    blockReportNumberTarget?.let { (name, number) ->
        BlockOrReportDialog(
            displayName = name,
            number = number,
            onDismiss = { blockReportNumberTarget = null },
            onConfirm = { reason, reportAsSpam ->
                scope.launch {
                    blockOrReportNumber(spamRepo, number, reason, reportAsSpam)
                }
                blockReportNumberTarget = null
            }
        )
    }

    // My Groups Modal Sheet
    if (showGroupsSheet) {
        var contactGroups by remember { mutableStateOf<List<ContactGroupItem>>(emptyList()) }
        LaunchedEffect(contactsRepository, hasContactsPermission) {
            contactGroups = if (hasContactsPermission) contactsRepository.getContactGroups() else emptyList()
        }
        ModalBottomSheet(
            onDismissRequest = { showGroupsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.bottomSheet,
            shape = BottomSheetTopShape
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp)
            ) {
                Text(
                    text = "My groups",
                    fontFamily = EditorialSerifFamily,
                    fontSize = 26.sp,
                    color = palette.primaryText
                )
                Spacer(modifier = Modifier.height(14.dp))
                if (contactGroups.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(SuggestedCardShape)
                            .background(palette.primarySurface)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No contact groups found on this device.",
                            fontFamily = NeutralSansFamily,
                            fontSize = 14.sp,
                            color = palette.secondaryText
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        contactGroups.forEachIndexed { idx, group ->
                            SegmentedListItem(index = idx, count = contactGroups.size) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    LineIcon(
                                        iconRes = R.drawable.ic_line_contacts,
                                        contentDescription = null,
                                        tint = palette.primaryText,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Text(
                                        text = group.title,
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 15.sp,
                                        color = palette.primaryText,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Empty Profile Guidance Sheet
    if (showMyProfileSheet) {
        AlertDialog(
            onDismissRequest = { showMyProfileSheet = false },
            containerColor = palette.bottomSheet,
            title = { Text("My contact card", fontFamily = EditorialSerifFamily, color = palette.primaryText) },
            text = {
                Text(
                    stringResource(R.string.contacts_profile_hint, stringResource(R.string.app_name)),
                    fontFamily = NeutralSansFamily,
                    color = palette.secondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showMyProfileSheet = false
                    val intent = Intent(Intent.ACTION_VIEW, ContactsContract.Profile.CONTENT_URI)
                    runCatching { context.startActivity(intent) }
                }) {
                    Text("Open Profile", color = palette.primaryText, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showMyProfileSheet = false }) {
                    Text("Close", color = palette.secondaryText)
                }
            }
        )
    }

    // Contact Note Dialog
    noteTargetContact?.let { contact ->
        val num = contact.primaryPhone?.number.orEmpty()
        if (num.isNotBlank()) {
            val existing = callExtrasRepository?.getNoteForNumber(num)?.text.orEmpty()
            var draft by remember(contact.id) { mutableStateOf(existing) }
            AlertDialog(
                onDismissRequest = { noteTargetContact = null },
                containerColor = palette.bottomSheet,
                title = { Text("Caller note", fontFamily = EditorialSerifFamily, color = palette.primaryText) },
                text = {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("Add a note for ${contact.displayName}", color = palette.tertiaryText) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = palette.primaryText,
                            unfocusedTextColor = palette.primaryText,
                            focusedBorderColor = palette.primaryText,
                            unfocusedBorderColor = palette.subtleOutline
                        ),
                        modifier = Modifier.fillMaxWidth().imePadding()
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        callExtrasRepository?.saveNote(num, contact.displayName, draft)
                        noteTargetContact = null
                    }) {
                        Text("Save", color = palette.primaryText, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { noteTargetContact = null }) {
                        Text("Cancel", color = palette.secondaryText)
                    }
                }
            )
        } else {
            noteTargetContact = null
        }
    }

    // Block Confirmation
    contactToBlock?.let { contact ->
        AlertDialog(
            onDismissRequest = { contactToBlock = null },
            containerColor = palette.bottomSheet,
            title = { Text("Block ${contact.displayName}?", fontFamily = EditorialSerifFamily, color = palette.primaryText) },
            text = {
                Text(
                    "All numbers for ${contact.displayName} will be filtered by Spam Shield.",
                    fontFamily = NeutralSansFamily,
                    color = palette.secondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        contact.phones.forEach { phone ->
                            spamRepo.blockNumber(phone.number, "Blocked contact: ${contact.displayName}")
                        }
                    }
                    contactToBlock = null
                }) {
                    Text("Block", color = palette.missedCallRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { contactToBlock = null }) {
                    Text("Cancel", color = palette.secondaryText)
                }
            }
        )
    }

    // Delete Contact Confirmation
    contactToDelete?.let { contact ->
        AlertDialog(
            onDismissRequest = { contactToDelete = null },
            containerColor = palette.bottomSheet,
            title = { Text("Delete ${contact.displayName}?", fontFamily = EditorialSerifFamily, color = palette.primaryText) },
            text = {
                Text(
                    "This removes ${contact.displayName} from your device contacts.",
                    fontFamily = NeutralSansFamily,
                    color = palette.secondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val deletingId = contact.id
                    contactToDelete = null
                    selectedContactForDetail = null
                    scope.launch {
                        val deleted = contactsRepository.deleteContact(deletingId)
                        android.widget.Toast.makeText(
                            context,
                            if (deleted) "Contact deleted" else "Could not delete contact",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }) {
                    Text("Delete", color = palette.missedCallRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { contactToDelete = null }) {
                    Text("Cancel", color = palette.secondaryText)
                }
            }
        )
    }

    // Contact Ask-Before-Calling Dialog
    askContactActionTarget?.let { contact ->
        AlertDialog(
            onDismissRequest = { askContactActionTarget = null },
            containerColor = palette.bottomSheet,
            title = { Text(contact.displayName, fontFamily = EditorialSerifFamily, color = palette.primaryText) },
            text = {
                Text(
                    text = contact.primaryPhone?.number.orEmpty(),
                    fontFamily = NeutralSansFamily,
                    color = palette.secondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val num = contact.primaryPhone?.number.orEmpty()
                    askContactActionTarget = null
                    if (num.isNotBlank()) onCallClick(num, null)
                }) {
                    Text("Call", color = palette.callGreen, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    askContactActionTarget = null
                    selectedContactForDetail = contact
                }) {
                    Text("View details", color = palette.primaryText)
                }
            }
        )
    }

    // Contact Call History & Stats Sheet
    historyTargetContact?.let { contact ->
        val callLogRepo = remember(context) {
            (context.applicationContext as? AuraApplication)?.callLogRepository
                ?: com.aura.phone.core.calllog.SystemCallLogRepository(context.applicationContext)
        }
        ContactCallHistorySheet(
            contact = contact,
            callLogRepository = callLogRepo,
            onCallClick = { num ->
                historyTargetContact = null
                onCallClick(num, null)
            },
            onDismiss = { historyTargetContact = null }
        )
    }

    // Add Favorites Picker Bottom Sheet
    if (showFavoritePicker) {
        FavoritePickerSheet(
            contacts = effectiveSortedContacts,
            useDotMatrixAvatars = useDotMatrixAvatars,
            onToggleFavorite = { target, star -> toggleFavorite(target, star) },
            onDismiss = { showFavoritePicker = false }
        )
    }

    // Multi-number Picker when calling a Favorite with multiple distinct numbers
    favoriteCallPickerContact?.let { contact ->
        val distinctNumbers = remember(contact.phones) {
            consolidateDisplayPhones(contact.phones).filter { it.number.isNotBlank() }
        }
        AlertDialog(
            onDismissRequest = { favoriteCallPickerContact = null },
            containerColor = palette.bottomSheet,
            title = {
                Text(
                    text = "Call ${contact.displayName}",
                    fontFamily = EditorialSerifFamily,
                    fontSize = 20.sp,
                    color = palette.primaryText
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    distinctNumbers.forEach { phone ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button) {
                                    favoriteCallPickerContact = null
                                    callContact(contact, phone.number)
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = phone.number,
                                    fontFamily = NeutralSansFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 15.sp,
                                    color = palette.primaryText
                                )
                                phone.label.trim().takeIf { it.isNotBlank() }?.let { lbl ->
                                    Text(
                                        text = lbl,
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 12.sp,
                                        color = palette.tertiaryText
                                    )
                                }
                            }
                            LineIcon(
                                iconRes = R.drawable.ic_line_call,
                                contentDescription = null,
                                tint = palette.accentPeach,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { favoriteCallPickerContact = null }) {
                    Text("Cancel", color = palette.secondaryText)
                }
            }
        )
    }

    // Restrained Long-Press Context Dialog for Favorite Cards
    favoriteLongPressTarget?.let { contact ->
        val hasCallable = contact.phones.any { it.number.isNotBlank() }
        AlertDialog(
            onDismissRequest = { favoriteLongPressTarget = null },
            containerColor = palette.bottomSheet,
            title = {
                Text(
                    text = contact.displayName,
                    fontFamily = EditorialSerifFamily,
                    fontSize = 20.sp,
                    color = palette.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (hasCallable) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button) {
                                    favoriteLongPressTarget = null
                                    launchFavoriteCall(contact)
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LineIcon(R.drawable.ic_line_call, contentDescription = null, tint = palette.accentPeach, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(12.dp))
                            Text("Call", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) {
                                favoriteLongPressTarget = null
                                selectedContactForDetail = contact
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LineIcon(R.drawable.ic_line_person, contentDescription = null, tint = palette.secondaryText, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("View contact", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) {
                                favoriteLongPressTarget = null
                                toggleFavorite(contact, false)
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LineIcon(R.drawable.ic_line_star, contentDescription = null, tint = palette.missedCallRed, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Remove from favorites", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.missedCallRed)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { favoriteLongPressTarget = null }) {
                    Text("Close", color = palette.secondaryText)
                }
            }
        )
    }

    // Contact QR vCard Dialog
    qrTargetContact?.let { contact ->
        ContactQrShareDialog(
            contact = contact,
            contactsRepository = contactsRepository,
            onDismiss = { qrTargetContact = null }
        )
    }

    // Full-screen Monochrome Contact Editor
    editorDraft?.let { draft ->
        val appSettingsFlow = remember(context) {
            (context.applicationContext as? AuraApplication)?.settingsRepository?.settings
        }
        val appSettings by (appSettingsFlow?.collectAsState(initial = com.aura.phone.core.settings.AppSettings())
            ?: remember { mutableStateOf(com.aura.phone.core.settings.AppSettings()) })

        ContactEditorOverlay(
            initialDraft = draft,
            contactsRepository = contactsRepository,
            defaultAccountName = appSettings.defaultContactAccountName,
            defaultAccountType = appSettings.defaultContactAccountType,
            hasDefaultAccountChoice = appSettings.hasDefaultContactAccountChoice,
            onSaved = {
                editorDraft = null
                selectedContactForDetail = null
            },
            onDismiss = { editorDraft = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteContactCard(
    contact: ContactItem,
    useDotMatrixAvatars: Boolean,
    onOpenDetails: () -> Unit,
    onCallClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val callablePhones = remember(contact.phones) {
        consolidateDisplayPhones(contact.phones).filter { it.number.isNotBlank() }
    }
    val hasCallableNumber = callablePhones.isNotEmpty()
    val secondaryLabel = callablePhones.firstOrNull()?.label?.trim()?.takeIf { it.isNotBlank() }
    val cardShape = RoundedCornerShape(16.dp)

    Row(
        modifier = modifier
            .heightIn(min = 72.dp)
            .clip(cardShape)
            .background(palette.primarySurface)
            .border(0.5.dp, palette.subtleOutline, cardShape)
            .combinedClickable(
                onClickLabel = "Open ${contact.displayName}",
                onLongClickLabel = "Favorite options",
                onLongClick = onLongClick,
                onClick = onOpenDetails
            )
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
            .testTag("favorite_card_${contact.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ContactAvatar(
            displayName = contact.displayName,
            photoUri = contact.photoUri,
            size = 38.dp,
            useDotMatrix = useDotMatrixAvatars
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = contact.displayName }
        ) {
            Text(
                text = contact.displayName,
                style = TextStyle(
                    fontFamily = NeutralSansFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    platformStyle = AuraPlatformTextStyle
                ),
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (secondaryLabel != null) {
                Text(
                    text = secondaryLabel,
                    style = TextStyle(
                        fontFamily = NeutralSansFamily,
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        platformStyle = AuraPlatformTextStyle
                    ),
                    color = palette.tertiaryText,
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
                    enabled = hasCallableNumber,
                    role = Role.Button,
                    onClickLabel = if (hasCallableNumber) "Call ${contact.displayName}" else null,
                    onClick = onCallClick
                )
                .semantics {
                    contentDescription = if (hasCallableNumber) {
                        "Call ${contact.displayName}"
                    } else {
                        "No phone number for ${contact.displayName}"
                    }
                    role = Role.Button
                    if (!hasCallableNumber) disabled()
                }
                .testTag("favorite_call_${contact.id}"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(palette.secondarySurface),
                contentAlignment = Alignment.Center
            ) {
                LineIcon(
                    iconRes = R.drawable.ic_line_call,
                    contentDescription = null,
                    tint = if (hasCallableNumber) palette.accentPeach else palette.tertiaryText.copy(alpha = 0.4f),
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FavoritePickerSheet(
    contacts: List<ContactItem>,
    useDotMatrixAvatars: Boolean,
    onToggleFavorite: (ContactItem, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAuraPalette.current
    var query by rememberSaveable { mutableStateOf("") }
    val filteredContacts = remember(contacts, query) {
        val q = query.trim()
        if (q.isEmpty()) contacts else {
            val digits = q.filter { it.isDigit() }
            contacts.filter { c ->
                c.displayName.contains(q, ignoreCase = true) ||
                    (digits.isNotEmpty() && c.phones.any { p -> p.number.filter { ch -> ch.isDigit() }.contains(digits) })
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.bottomSheet,
        shape = BottomSheetTopShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .modalTouchBoundary()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .testTag("favorites_picker_sheet")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Add favorites",
                    fontFamily = EditorialSerifFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 22.sp,
                    color = palette.primaryText,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("favorites_picker_close")
                ) {
                    LineIcon(
                        iconRes = R.drawable.ic_line_close,
                        contentDescription = "Close",
                        tint = palette.secondaryText,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search contacts", color = palette.tertiaryText, fontSize = 14.sp) },
                singleLine = true,
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            LineIcon(R.drawable.ic_line_close, contentDescription = "Clear search", tint = palette.secondaryText, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accentPeach,
                    unfocusedBorderColor = palette.subtleOutline,
                    focusedTextColor = palette.primaryText,
                    unfocusedTextColor = palette.primaryText,
                    cursorColor = palette.accentPeach
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (filteredContacts.isEmpty()) {
                    item(key = "picker_empty") {
                        Text(
                            text = "No matching contacts",
                            fontFamily = NeutralSansFamily,
                            fontSize = 14.sp,
                            color = palette.secondaryText,
                            modifier = Modifier.padding(vertical = 18.dp)
                        )
                    }
                } else {
                    itemsIndexed(
                        items = filteredContacts,
                        key = { _, c -> "pick_${c.id}_${c.lookupKey}" }
                    ) { _, contact ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button) {
                                    onToggleFavorite(contact, !contact.isStarred)
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                                .testTag("favorite_picker_row_${contact.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ContactAvatar(
                                displayName = contact.displayName,
                                photoUri = contact.photoUri,
                                size = 36.dp,
                                useDotMatrix = useDotMatrixAvatars
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = contact.displayName,
                                    fontFamily = NeutralSansFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 15.sp,
                                    color = palette.primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                contact.primaryPhone?.label?.trim()?.takeIf { it.isNotBlank() }?.let { lbl ->
                                    Text(
                                        text = lbl,
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 12.sp,
                                        color = palette.tertiaryText
                                    )
                                }
                            }
                            LineIcon(
                                iconRes = if (contact.isStarred) R.drawable.ic_line_star_filled else R.drawable.ic_line_star,
                                contentDescription = if (contact.isStarred) "Starred" else "Add to favorites",
                                tint = if (contact.isStarred) palette.accentPeach else palette.tertiaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ContactListItem(
    contact: ContactItem,
    useDotMatrixAvatars: Boolean = true,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ContactAvatar(
            displayName = contact.displayName,
            photoUri = contact.photoUri,
            size = 40.dp,
            useDotMatrix = useDotMatrixAvatars
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = contact.displayName,
            fontFamily = NeutralSansFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = palette.primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * Consolidates visually equivalent representations of the exact same canonical phone number
 * (e.g., "+91 98765 43210" and "9876543210" stored twice by ContactsContract sync accounts)
 * without ever merging distinct phone numbers.
 */
internal fun consolidateDisplayPhones(phones: List<ContactPhone>): List<ContactPhone> {
    if (phones.size <= 1) return phones
    val grouped = LinkedHashMap<String, ContactPhone>(phones.size)
    for (phone in phones) {
        val raw = phone.number.trim()
        val canonical = PhoneNumberNormalizer.normalize(phone.normalizedNumber.ifBlank { raw }).canonicalKey
        val digitCount = canonical.count { it.isDigit() }
        val key = if (canonical.isNotBlank() && digitCount >= 7) {
            canonical
        } else {
            "raw:${raw.lowercase(Locale.ROOT)}:${phone.type}:${phone.label.lowercase(Locale.ROOT)}"
        }
        val existing = grouped[key]
        if (existing == null) {
            grouped[key] = phone
        } else {
            val preferredNumber = listOf(existing.number, phone.number)
                .maxByOrNull { candidate ->
                    val trimmed = candidate.trim()
                    (if (trimmed.startsWith("+")) 100 else 0) +
                        (if (trimmed.any { it == ' ' || it == '-' }) 20 else 0) +
                        trimmed.length
                } ?: existing.number
            val labels = listOf(existing.label.trim(), phone.label.trim())
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase(Locale.ROOT) }
            grouped[key] = existing.copy(
                number = preferredNumber,
                label = labels.joinToString(" · ").ifBlank { existing.label }
            )
        }
    }
    return grouped.values.toList()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContactDetailContent(
    contact: ContactItem,
    existingNote: String? = null,
    useDotMatrixAvatars: Boolean = true,
    onCall: (ContactPhone) -> Unit,
    onMessage: (ContactPhone) -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onStarToggle: () -> Unit,
    onCustomizePoster: () -> Unit,
    onEditNote: () -> Unit = {},
    onBlock: () -> Unit,
    isBlocked: Boolean = false,
    onCopyNumber: ((String) -> Unit)? = null,
    availableSims: List<SimAccount> = emptyList(),
    preferredSimId: String? = null,
    onSelectPreferredSim: (String?) -> Unit = {},
    onLongPressPhone: (ContactPhone) -> Unit = {},
    onCallHistory: () -> Unit = {},
    onQrShare: () -> Unit = {},
    onRingtone: () -> Unit = {},
    onDelete: () -> Unit = {}
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    val displayPhones = remember(contact.phones) { consolidateDisplayPhones(contact.phones) }
    val primaryPhone = displayPhones.firstOrNull() ?: contact.primaryPhone
    val copyAction: (String) -> Unit = onCopyNumber ?: { number -> copyPhoneNumberToClipboard(context, number) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Editorial Identity Header
        SheetDetailHeader(
            displayName = contact.displayName,
            photoUri = contact.photoUri,
            useDotMatrixAvatars = useDotMatrixAvatars,
            subtitle = primaryPhone?.number?.takeIf { it.isNotBlank() },
            isFavorite = contact.isStarred
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 2. Essential Primary Action Row (4 balanced circular actions)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SheetCircularAction(
                iconRes = R.drawable.ic_line_call,
                label = "Call",
                enabled = primaryPhone != null,
                containerColor = palette.callGreen,
                contentColor = Color.White,
                labelColor = palette.primaryText,
                onClick = { primaryPhone?.let(onCall) },
                modifier = Modifier.weight(1f)
            )
            SheetCircularAction(
                iconRes = R.drawable.ic_line_message,
                label = "Message",
                enabled = primaryPhone != null,
                onClick = { primaryPhone?.let(onMessage) },
                modifier = Modifier.weight(1f)
            )
            SheetCircularAction(
                iconRes = if (contact.isStarred) R.drawable.ic_line_star_filled else R.drawable.ic_line_star,
                label = if (contact.isStarred) "Starred" else "Favourite",
                containerColor = if (contact.isStarred) palette.accentPeach.copy(alpha = 0.16f) else palette.secondarySurface,
                contentColor = if (contact.isStarred) palette.accentPeach else palette.primaryText,
                labelColor = if (contact.isStarred) palette.accentPeach else palette.secondaryText,
                onClick = onStarToggle,
                modifier = Modifier.weight(1f)
            )
            SheetCircularAction(
                iconRes = R.drawable.ic_line_edit,
                label = "Edit",
                onClick = onEdit,
                modifier = Modifier.weight(1f)
            )
        }

        // 3. Phone Numbers (Single cohesive grouped surface with subtle hairlines)
        if (displayPhones.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            SegmentedSectionLabel(title = if (displayPhones.size > 1) "Phone numbers" else "Phone number")
            SheetGroupedSurface {
                displayPhones.forEachIndexed { idx, phone ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .combinedClickable(
                                    onLongClickLabel = "Number options",
                                    onLongClick = { onLongPressPhone(phone) },
                                    onClick = { onCall(phone) }
                                )
                                .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = phone.number,
                                    style = androidx.compose.ui.text.TextStyle(
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = palette.primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (phone.label.isNotBlank()) {
                                    Text(
                                        text = phone.label,
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 12.5.sp,
                                        color = palette.secondaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onCall(phone) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                LineIcon(
                                    iconRes = R.drawable.ic_line_call,
                                    contentDescription = "Call ${phone.number}",
                                    tint = palette.callGreen,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(
                                onClick = { onMessage(phone) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                LineIcon(
                                    iconRes = R.drawable.ic_line_message,
                                    contentDescription = "Message ${phone.number}",
                                    tint = palette.secondaryText,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        if (idx < displayPhones.lastIndex) {
                            SheetHairlineDivider(startIndent = 16.dp, endIndent = 14.dp)
                        }
                    }
                }
            }
        }

        // 4. Unified Preferred SIM Segmented Control
        if (availableSims.size > 1 || (availableSims.isNotEmpty() && preferredSimId != null)) {
            Spacer(modifier = Modifier.height(16.dp))
            SegmentedSectionLabel(title = "Preferred SIM")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.primarySurface)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val isAuto = preferredSimId == null
                Box(
                    modifier = Modifier
                        .weight(0.85f)
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (isAuto) palette.interactiveSurface else Color.Transparent)
                        .clickable(role = Role.RadioButton) { onSelectPreferredSim(null) }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Auto",
                        fontFamily = NeutralSansFamily,
                        fontSize = 13.sp,
                        fontWeight = if (isAuto) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isAuto) palette.characterPink else palette.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                availableSims.forEach { sim ->
                    val isSelected = preferredSimId == sim.id
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (isSelected) palette.interactiveSurface else Color.Transparent)
                            .clickable(role = Role.RadioButton) {
                                onSelectPreferredSim(if (isSelected) null else sim.id)
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LineIcon(
                            iconRes = R.drawable.ic_line_sim,
                            contentDescription = null,
                            tint = if (isSelected) palette.characterPink else palette.tertiaryText,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = sim.label,
                            fontFamily = NeutralSansFamily,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) palette.characterPink else palette.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 5. Personalization Group
        Spacer(modifier = Modifier.height(18.dp))
        SheetGroupedSurface {
            SheetActionRow(
                iconRes = R.drawable.ic_line_contact_poster,
                label = "Contact poster",
                showChevron = true,
                showDividerAfter = true,
                onClick = onCustomizePoster
            )
            SheetActionRow(
                iconRes = R.drawable.ic_line_ringtone,
                label = "Ringtone",
                showChevron = true,
                onClick = onRingtone
            )
        }

        // 6. Utilities Group
        Spacer(modifier = Modifier.height(12.dp))
        SheetGroupedSurface {
            SheetActionRow(
                iconRes = R.drawable.ic_line_recent,
                label = "Call history",
                showChevron = true,
                showDividerAfter = true,
                onClick = onCallHistory
            )
            SheetActionRow(
                iconRes = R.drawable.ic_line_share,
                label = "Share contact",
                showDividerAfter = true,
                onClick = onShare
            )
            SheetActionRow(
                iconRes = R.drawable.ic_line_qr,
                label = "QR code",
                showDividerAfter = primaryPhone != null,
                onClick = onQrShare
            )
            if (primaryPhone != null) {
                SheetActionRow(
                    iconRes = R.drawable.ic_line_copy,
                    label = "Copy number",
                    trailingText = primaryPhone.number,
                    showDividerAfter = true,
                    onClick = { copyAction(primaryPhone.number) }
                )
                SheetActionRow(
                    iconRes = R.drawable.ic_line_note,
                    label = "Note",
                    subtitle = existingNote?.takeIf { it.isNotBlank() } ?: "Add a note",
                    onClick = onEditNote
                )
            }
        }

        // 7. Destructive Actions (Visually separated)
        Spacer(modifier = Modifier.height(16.dp))
        SheetGroupedSurface {
            if (displayPhones.isNotEmpty()) {
                SheetActionRow(
                    iconRes = if (isBlocked) R.drawable.ic_line_success else R.drawable.ic_line_block,
                    label = if (isBlocked) "Unblock contact" else "Block contact",
                    iconTint = if (isBlocked) palette.callGreen else palette.missedCallRed,
                    labelColor = if (isBlocked) palette.callGreen else palette.missedCallRed,
                    showDividerAfter = true,
                    onClick = onBlock
                )
            }
            SheetActionRow(
                iconRes = R.drawable.ic_line_delete,
                label = "Delete contact",
                iconTint = palette.missedCallRed,
                labelColor = palette.missedCallRed,
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun ContactsAlphabetFastScrollBar(
    sectionIndex: ContactsSectionIndex,
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val railLabels = sectionIndex.railLabels
    val scrollChannel = remember { Channel<Int>(Channel.CONFLATED) }
    var railHeightPx by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var showIndicator by remember { mutableStateOf(false) }
    var activeIndicatorLabel by remember { mutableStateOf<String?>(null) }
    var activePointerY by remember { mutableFloatStateOf(0f) }

    val activeVisibleSection by remember(sectionIndex) {
        derivedStateOf { sectionIndex.sectionForItemIndex(listState.firstVisibleItemIndex) }
    }

    LaunchedEffect(scrollChannel, listState) {
        for (targetIdx in scrollChannel) {
            listState.scrollToItem(targetIdx)
        }
    }

    LaunchedEffect(isDragging, activeIndicatorLabel) {
        if (!isDragging && showIndicator) {
            delay(420L)
            showIndicator = false
        }
    }

    val activeHighlight = if (isDragging) activeIndicatorLabel ?: activeVisibleSection else activeVisibleSection
    val desiredHeight = (railLabels.size * 17).dp
    val minContainerPx = with(density) { 120.dp.roundToPx() }
    val fallbackMaxPx = with(density) { 520.dp.roundToPx() }
    val desiredPx = with(density) { desiredHeight.roundToPx() }

    Layout(
        modifier = modifier,
        content = {
            Box(
                modifier = Modifier.fillMaxHeight(),
                contentAlignment = Alignment.CenterEnd
            ) {
                if (showIndicator && activeIndicatorLabel != null) {
                    val bubbleSizePx = with(density) { 46.dp.roundToPx() }
                    val xOffsetPx = with(density) { (-52).dp.roundToPx() }
                    val clampedY = if (railHeightPx > bubbleSizePx) {
                        (activePointerY - bubbleSizePx / 2f).roundToInt().coerceIn(0, railHeightPx - bubbleSizePx)
                    } else 0

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset { IntOffset(xOffsetPx, clampedY) }
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(palette.elevatedSurface.copy(alpha = 0.96f))
                            .testTag("contacts_fast_scroll_indicator"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = activeIndicatorLabel.orEmpty(),
                            fontFamily = EditorialSerifFamily,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.characterPink,
                            maxLines = 1
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .width(24.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isDragging) palette.primarySurface.copy(alpha = 0.72f) else Color.Transparent)
                        .padding(vertical = 4.dp)
                        .onSizeChanged { railHeightPx = it.height }
                        .semantics {
                            contentDescription = "Alphabet fast scroll bar"
                            activeHighlight?.let { stateDescription = it }
                        }
                        .testTag("contacts_fast_scroll_rail")
                        .pointerInput(sectionIndex) {
                            var lastSectionTriggered: String? = null
                            fun dispatchTouchAt(y: Float) {
                                val height = railHeightPx
                                if (height <= 0 || railLabels.isEmpty()) return
                                val fraction = (y / height.toFloat()).coerceIn(0f, 0.9999f)
                                val slot = (fraction * railLabels.size).toInt().coerceIn(0, railLabels.lastIndex)
                                val rawLabel = railLabels[slot]
                                activePointerY = y.coerceIn(0f, height.toFloat())
                                val resolvedSection = sectionIndex.resolvedSectionForRailLabel(rawLabel)
                                activeIndicatorLabel = resolvedSection ?: rawLabel
                                val targetIdx = sectionIndex.targetItemIndexForRailLabel(rawLabel)
                                if (targetIdx != null) {
                                    scrollChannel.trySend(targetIdx)
                                }
                                if (resolvedSection != null && resolvedSection != lastSectionTriggered) {
                                    lastSectionTriggered = resolvedSection
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }

                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.consume()
                                isDragging = true
                                showIndicator = true
                                lastSectionTriggered = null
                                try {
                                    dispatchTouchAt(down.position.y)
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                        if (change == null || !change.pressed) {
                                            change?.consume()
                                            break
                                        }
                                        change.consume()
                                        dispatchTouchAt(change.position.y)
                                    }
                                } finally {
                                    isDragging = false
                                }
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    railLabels.forEach { label ->
                        val isPopulated = sectionIndex.sectionStartIndices.containsKey(label)
                        val isSelected = activeHighlight == label
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("contacts_fast_scroll_item_$label"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontFamily = NeutralSansFamily,
                                fontSize = if (isSelected) 11.sp else 9.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = when {
                                    isSelected -> palette.characterPink
                                    isPopulated -> palette.tertiaryText
                                    else -> palette.tertiaryText.copy(alpha = 0.35f)
                                },
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    ) { measurables, constraints ->
        val maxH = if (constraints.hasBoundedHeight && constraints.maxHeight > minContainerPx) {
            constraints.maxHeight
        } else {
            fallbackMaxPx
        }
        val railH = desiredPx.coerceAtMost(maxH)
        val placeable = measurables.first().measure(
            constraints.copy(minHeight = railH, maxHeight = railH)
        )
        layout(placeable.width, maxH.coerceAtLeast(railH)) {
            val y = ((maxH - railH) / 2).coerceAtLeast(0)
            placeable.placeRelative(0, y)
        }
    }
}

internal fun contactSectionKey(displayName: String): String =
    ContactsSectionIndex.sectionKeyForName(displayName)
