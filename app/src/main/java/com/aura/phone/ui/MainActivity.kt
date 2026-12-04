package com.aura.phone.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.aura.phone.AuraApplication
import com.aura.phone.R
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.calllog.CallLogFastCache
import com.aura.phone.core.contacts.MyProfileCard
import com.aura.phone.core.contacts.SystemContactsRepository
import com.aura.phone.core.designsystem.components.SimSelectionDialog
import com.aura.phone.core.designsystem.components.blockOrReportNumber
import com.aura.phone.core.designsystem.components.isolateBackgroundWhen
import com.aura.phone.core.designsystem.components.modalTouchBoundary
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.ViceGradients
import com.aura.phone.core.designsystem.theme.viceBottomAtmosphere
import com.aura.phone.core.designsystem.theme.vicePageBackground
import com.aura.phone.core.model.CallLogFilter
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.SimAccount
import com.aura.phone.core.settings.AppSettings
import com.aura.phone.core.settings.ContactClickAction
import com.aura.phone.core.settings.DefaultStartTab
import com.aura.phone.core.telecom.PhoneNumberSanitizer
import com.aura.phone.core.telecom.SpecialCodeDispatchResult
import com.aura.phone.core.telecom.SpecialCodeDispatcher
import com.aura.phone.ui.call.CallActivity
import com.aura.phone.ui.contacts.ContactDirectory
import com.aura.phone.ui.contacts.ContactsScreen
import com.aura.phone.ui.contacts.sortDirectoryContacts
import com.aura.phone.ui.keypad.DialpadBottomSheetOverlay
import com.aura.phone.ui.keypad.sanitizeDialedInput
import com.aura.phone.ui.navigation.FloatingDialerNavigation
import com.aura.phone.ui.navigation.MainBackResolution
import com.aura.phone.ui.navigation.MainDestination
import com.aura.phone.ui.navigation.resolveMainBackAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.aura.phone.ui.poster.PosterStudioScreen
import com.aura.phone.ui.recents.rememberRecentData
import com.aura.phone.ui.recents.RecentsScreen
import com.aura.phone.ui.reminders.RemindersBottomSheet
import com.aura.phone.ui.search.SearchScreen
import com.aura.phone.ui.settings.SettingsScreen
import com.aura.phone.ui.spam.SpamShieldScreen

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_ADD_CALL = "extra_add_call"
    }

    private val roleManagerHelper
        get() = (application as AuraApplication).roleManagerHelper

    private val telecomController
        get() = (application as AuraApplication).telecomController

    private val callActionDispatcher
        get() = (application as AuraApplication).callActionDispatcher

    private val callPresentationCoordinator
        get() = (application as AuraApplication).callPresentationCoordinator

    private val callLogRepository
        get() = (application as AuraApplication).callLogRepository

    private val contactsRepository
        get() = (application as AuraApplication).contactsRepository

    private val t9SearchEngine
        get() = (application as AuraApplication).t9SearchEngine

    private val posterRepository
        get() = (application as AuraApplication).posterRepository

    private val reminderRepository
        get() = (application as AuraApplication).reminderRepository

    private val settingsRepository
        get() = (application as AuraApplication).settingsRepository

    private val callExtrasRepository
        get() = (application as AuraApplication).callExtrasRepository

    private val otaUpdateManager
        get() = (application as AuraApplication).otaUpdateManager

    private var initialDialNumber by mutableStateOf("")
    private var openDialpadOnLaunch by mutableStateOf(false)
    private var pendingExternalActionCallNumber by mutableStateOf<String?>(null)
    private var launchNonce by mutableIntStateOf(0)
    private var clearOverlaysOnDialpadLaunch by mutableStateOf(false)
    private var isDefaultDialer by mutableStateOf(false)
    private var canUseFullScreenIntent by mutableStateOf(true)
    private var hasAllPermissions by mutableStateOf(false)
    private var providerPermissions by mutableStateOf(emptySet<String>())
    private var currentDestination by mutableStateOf(MainDestination.RECENTS)
    private var showPosterStudio by mutableStateOf(false)
    private var studioContactKey by mutableStateOf<String?>(null)
    private var studioContactName by mutableStateOf("Default poster")
    private var studioContactId by mutableStateOf<Long?>(null)
    private var studioContactLookupUri by mutableStateOf<String?>(null)
    private var studioContactNumbers by mutableStateOf<List<String>>(emptyList())

    private val requiredPermissions: Array<String> by lazy {
        buildList {
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.READ_CALL_LOG)
            add(Manifest.permission.WRITE_CALL_LOG)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.WRITE_CONTACTS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultDialer = roleManagerHelper.isDefaultDialer()
    }

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        refreshPermissions()
    }

    private fun refreshPermissions() {
        providerPermissions = requiredPermissions.filter { perm ->
            ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
        }.toSet()
        hasAllPermissions = providerPermissions.size == requiredPermissions.size
        canUseFullScreenIntent = roleManagerHelper.canUseFullScreenIntent()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (savedInstanceState == null) {
            handleIntent(intent)
        } else {
            currentDestination = runCatching {
                MainDestination.valueOf(savedInstanceState.getString("dest") ?: MainDestination.RECENTS.name)
            }.getOrDefault(MainDestination.RECENTS)
            initialDialNumber = savedInstanceState.getString("number").orEmpty()
            openDialpadOnLaunch = savedInstanceState.getBoolean("dialpad")
            showPosterStudio = savedInstanceState.getBoolean("studio")
            studioContactKey = savedInstanceState.getString("studioKey")
            studioContactName = savedInstanceState.getString("studioName") ?: "Default poster"
            studioContactId = if (savedInstanceState.containsKey("studioId")) savedInstanceState.getLong("studioId") else null
            studioContactLookupUri = savedInstanceState.getString("studioUri")
            studioContactNumbers = savedInstanceState.getStringArrayList("studioNumbers").orEmpty()
        }

        refreshPermissions()
        if (!hasAllPermissions) {
            permissionsLauncher.launch(requiredPermissions)
        }

        setContent {
            var startupLastUsedTab by remember { mutableStateOf<String?>(null) }
            val appSettings by remember(settingsRepository) {
                settingsRepository.settings
                    .onEach { if (startupLastUsedTab == null) startupLastUsedTab = it.lastUsedTab }
                    .map { it.copy(lastUsedTab = "") }
                    .distinctUntilChanged()
            }.collectAsState(initial = AppSettings())

            AuraTheme(
                themeMode = appSettings.themeMode,
                reducedMotion = appSettings.reducedMotion
            ) {
                val palette = LocalAuraPalette.current
                SideEffect {
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = !palette.isDark
                    controller.isAppearanceLightNavigationBars = !palette.isDark
                }
                val sessionState by telecomController.sessionState.collectAsState()
                val presentationState by callPresentationCoordinator.state.collectAsState()
                val otaState by otaUpdateManager.state.collectAsState()
                val keyguardManager = remember { getSystemService(android.app.KeyguardManager::class.java) }
                var isKeyguardLocked by remember { mutableStateOf(keyguardManager?.isKeyguardLocked == true) }
                var foregroundResumeNonce by remember { mutableIntStateOf(0) }
                val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner, keyguardManager) {
                    val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                        if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME ||
                            event == androidx.lifecycle.Lifecycle.Event.ON_START
                        ) {
                            isKeyguardLocked = keyguardManager?.isKeyguardLocked == true
                            otaUpdateManager.refreshPermissionState()
                            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                                foregroundResumeNonce++
                            }
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }
                val availableSims = remember(isDefaultDialer, providerPermissions) {
                    telecomController.getAvailablePhoneAccounts()
                }
                LaunchedEffect(isDefaultDialer, providerPermissions) {
                    (callLogRepository as? CallLogFastCache)?.refreshCallLogs()
                    (contactsRepository as? SystemContactsRepository)?.refreshContacts()
                }
                val hasContactsPerm = Manifest.permission.READ_CONTACTS in providerPermissions
                val directory = if (hasContactsPerm) {
                    remember(contactsRepository) {
                        contactsRepository.getContacts().mapLatest { snapshot ->
                            withContext(Dispatchers.Default) { ContactDirectory(sortDirectoryContacts(snapshot)) }
                        }
                    }.collectAsState(initial = ContactDirectory.Empty).value
                } else ContactDirectory.Empty
                val contacts = directory.contacts
                var myProfile by remember { mutableStateOf<MyProfileCard?>(null) }
                LaunchedEffect(contactsRepository, hasContactsPerm) {
                    myProfile = if (hasContactsPerm) contactsRepository.getMyProfile() else null
                }
                val initialRecentLogs = remember(appSettings.groupSubsequentCalls) {
                    (callLogRepository as? CallLogFastCache)?.peekCallLogs(CallLogFilter.ALL, appSettings.groupSubsequentCalls)
                        ?: emptyList()
                }
                val recentLogsForSearch by remember(callLogRepository, appSettings.groupSubsequentCalls) {
                    callLogRepository.getCallLogs(CallLogFilter.ALL, appSettings.groupSubsequentCalls)
                }.collectAsState(initial = initialRecentLogs)
                val speedDialSlots by callExtrasRepository.speedDialSlots.collectAsState(initial = emptyMap())

                var showDialpad by rememberSaveable { mutableStateOf(openDialpadOnLaunch) }
                var dialedNumber by rememberSaveable { mutableStateOf(sanitizeDialedInput(initialDialNumber)) }
                var showSearchScreen by rememberSaveable { mutableStateOf(false) }
                var showSpamShield by rememberSaveable { mutableStateOf(false) }
                var showRemindersSheet by rememberSaveable { mutableStateOf(false) }
                var showSettingsScreen by rememberSaveable { mutableStateOf(false) }
                var returnToSettingsFromOverlay by rememberSaveable { mutableStateOf(false) }
                var settingsInitialSubpage by remember { mutableStateOf<String?>(null) }
                var pendingContactDetail by remember { mutableStateOf<ContactItem?>(null) }
                var pendingSimCallNumber by remember { mutableStateOf<String?>(null) }
                var pendingConfirmCall by remember { mutableStateOf<Pair<String, SimAccount?>?>(null) }
                var ussdDialogState by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }
                var contactEditorDraft by remember { mutableStateOf<com.aura.phone.core.contacts.EditableContactDraft?>(null) }
                var clearDialpadOnEditorSave by rememberSaveable { mutableStateOf(false) }
                var appliedStartupPrefs by rememberSaveable { mutableStateOf(false) }
                var lastExitBackMillis by remember { mutableLongStateOf(0L) }
                var showExitConfirmPill by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()

                val recentsListState = rememberLazyListState()
                val contactsListState = rememberLazyListState()

                LaunchedEffect(showExitConfirmPill) {
                    if (showExitConfirmPill) {
                        delay(2000L)
                        showExitConfirmPill = false
                    }
                }

                LaunchedEffect(initialDialNumber, openDialpadOnLaunch, launchNonce) {
                    if (openDialpadOnLaunch) {
                        if (clearOverlaysOnDialpadLaunch) {
                            showSearchScreen = false
                            showSettingsScreen = false
                            showSpamShield = false
                            showPosterStudio = false
                            showRemindersSheet = false
                            contactEditorDraft = null
                            clearDialpadOnEditorSave = false
                            pendingSimCallNumber = null
                            clearOverlaysOnDialpadLaunch = false
                        }
                        dialedNumber = sanitizeDialedInput(initialDialNumber)
                        showDialpad = true
                        openDialpadOnLaunch = false
                    }
                }

                LaunchedEffect(contacts) {
                    t9SearchEngine.updateIndex(contacts)
                }

                LaunchedEffect(
                    recentLogsForSearch,
                    contacts,
                    appSettings.showFrequentContactsShortcuts,
                    providerPermissions
                ) {
                    val logsSnapshot = recentLogsForSearch
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val flatRecords = logsSnapshot.flatMap { it.records }
                        com.aura.phone.core.contacts.FrequentContactsShortcutManager.syncShortcuts(
                            context = this@MainActivity,
                            enabled = appSettings.showFrequentContactsShortcuts,
                            records = flatRecords,
                            contacts = contacts
                        )
                    }
                }

                LaunchedEffect(Unit) {
                    isDefaultDialer = roleManagerHelper.isDefaultDialer()
                    refreshPermissions()
                }

                LaunchedEffect(appSettings.defaultStartTab, appSettings.openDialpadAtLaunch) {
                    if (!appliedStartupPrefs) {
                        appliedStartupPrefs = true
                        if (intent?.action == Intent.ACTION_MAIN) {
                            val savedTab = startupLastUsedTab ?: appSettings.lastUsedTab
                            currentDestination = when (appSettings.defaultStartTab) {
                                DefaultStartTab.RECENTS -> MainDestination.RECENTS
                                DefaultStartTab.CONTACTS -> MainDestination.CONTACTS
                                DefaultStartTab.LAST_USED -> if (savedTab == MainDestination.CONTACTS.name) {
                                    MainDestination.CONTACTS
                                } else {
                                    MainDestination.RECENTS
                                }
                            }
                            if (appSettings.openDialpadAtLaunch) {
                                showDialpad = true
                            }
                        }
                    }
                }

                LaunchedEffect(currentDestination) {
                    settingsRepository.setLastUsedTab(currentDestination.name)
                    if (currentDestination == MainDestination.RECENTS && isDefaultDialer) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            cancelSystemMissedCallsIfDefault(this@MainActivity)
                            (application as AuraApplication).callNotificationManager.cancelAllMissedCallNotifications()
                        }
                    }
                }

                val closePosterOverlay: () -> Unit = {
                    showPosterStudio = false
                    if (returnToSettingsFromOverlay) {
                        returnToSettingsFromOverlay = false
                        showSettingsScreen = true
                    }
                }
                val closeSpamShieldOverlay: () -> Unit = {
                    showSpamShield = false
                    if (returnToSettingsFromOverlay) {
                        returnToSettingsFromOverlay = false
                        showSettingsScreen = true
                    }
                }
                val closeRemindersOverlay: () -> Unit = {
                    showRemindersSheet = false
                    if (returnToSettingsFromOverlay) {
                        returnToSettingsFromOverlay = false
                        showSettingsScreen = true
                    }
                }

                BackHandler {
                    if (pendingSimCallNumber != null) {
                        pendingSimCallNumber = null
                        return@BackHandler
                    }
                    when (
                        resolveMainBackAction(
                            showPosterStudio = showPosterStudio,
                            showSettingsScreen = showSettingsScreen,
                            showSpamShield = showSpamShield,
                            showRemindersSheet = showRemindersSheet,
                            showSearchScreen = showSearchScreen,
                            showDialpad = showDialpad,
                            currentDestination = currentDestination,
                            nowMillis = System.currentTimeMillis(),
                            lastExitBackMillis = lastExitBackMillis
                        )
                    ) {
                        MainBackResolution.CLOSE_POSTER_STUDIO -> closePosterOverlay()
                        MainBackResolution.CLOSE_SETTINGS -> {
                            showSettingsScreen = false
                            settingsInitialSubpage = null
                        }
                        MainBackResolution.CLOSE_SPAM_SHIELD -> closeSpamShieldOverlay()
                        MainBackResolution.CLOSE_REMINDERS -> closeRemindersOverlay()
                        MainBackResolution.CLOSE_SEARCH -> showSearchScreen = false
                        MainBackResolution.CLOSE_DIALPAD -> showDialpad = false
                        MainBackResolution.NAVIGATE_TO_RECENTS -> {
                            showExitConfirmPill = false
                            currentDestination = MainDestination.RECENTS
                        }
                        MainBackResolution.PROMPT_EXIT_APP -> {
                            lastExitBackMillis = System.currentTimeMillis()
                            showExitConfirmPill = true
                        }
                        MainBackResolution.EXIT_APP -> {
                            showExitConfirmPill = false
                            lastExitBackMillis = 0L
                            moveTaskToBack(true)
                        }
                    }
                }

                val executeCallNow: (String, SimAccount?) -> Unit = { number, simAccount ->
                    val resolvedSim = simAccount ?: availableSims.firstOrNull { it.id == appSettings.defaultSimId }
                    val sanitizedNumber = if (number == "voicemail") "voicemail" else PhoneNumberSanitizer.sanitizePhoneNumber(number)
                    val isEmergency = number != "voicemail" && PhoneNumberSanitizer.isEmergencyNumber(this, sanitizedNumber)

                    if (!isEmergency && number != "voicemail") {
                        val specialResult = SpecialCodeDispatcher.dispatch(
                            context = this,
                            rawInput = sanitizedNumber,
                            accountHandle = resolvedSim?.handle,
                            isDefaultDialer = roleManagerHelper.isDefaultDialer(),
                            onUssdResponse = { title, message, isError ->
                                ussdDialogState = Triple(title, message, isError)
                            }
                        )
                        when (specialResult) {
                            SpecialCodeDispatchResult.HandledImmediately,
                            SpecialCodeDispatchResult.PendingUssdResponse -> {
                                showDialpad = false
                                Unit
                            }
                            SpecialCodeDispatchResult.RequiresDefaultDialer -> {
                                roleManagerHelper.requestDefaultDialer(roleLauncher)
                            }
                            is SpecialCodeDispatchResult.Failed -> {
                                Toast.makeText(this, specialResult.userMessage, Toast.LENGTH_SHORT).show()
                            }
                            SpecialCodeDispatchResult.NotSpecialCode -> {
                                if (!roleManagerHelper.isDefaultDialer()) {
                                    roleManagerHelper.requestDefaultDialer(roleLauncher)
                                } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
                                    permissionsLauncher.launch(arrayOf(Manifest.permission.CALL_PHONE))
                                } else if (resolvedSim == null && availableSims.size > 1) {
                                    pendingSimCallNumber = sanitizedNumber
                                } else {
                                    val result = callActionDispatcher.dispatch(
                                        com.aura.phone.core.telecom.CallAction.PlaceCall(
                                            number = sanitizedNumber,
                                            accountHandle = resolvedSim?.handle
                                        )
                                    )
                                    if (result is com.aura.phone.core.telecom.CallActionResult.Rejected) {
                                        Toast.makeText(this, result.error.userMessage, Toast.LENGTH_SHORT).show()
                                    } else {
                                        showDialpad = false
                                    }
                                }
                            }
                        }
                    } else if (isEmergency) {
                        val result = callActionDispatcher.dispatch(
                            com.aura.phone.core.telecom.CallAction.PlaceCall(
                                number = sanitizedNumber,
                                accountHandle = resolvedSim?.handle
                            )
                        )
                        val placed = result !is com.aura.phone.core.telecom.CallActionResult.Rejected ||
                            telecomController.openSystemDialer(sanitizedNumber)
                        if (placed) {
                            showDialpad = false
                        } else {
                            Toast.makeText(this, "Could not open emergency dialer", Toast.LENGTH_SHORT).show()
                        }
                    } else if (!roleManagerHelper.isDefaultDialer()) {
                        roleManagerHelper.requestDefaultDialer(roleLauncher)
                    } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
                        permissionsLauncher.launch(arrayOf(Manifest.permission.CALL_PHONE))
                    } else {
                        val result = if (appSettings.customVoicemailNumber.isNotBlank()) {
                            callActionDispatcher.dispatch(
                                com.aura.phone.core.telecom.CallAction.PlaceCall(
                                    number = appSettings.customVoicemailNumber,
                                    accountHandle = resolvedSim?.handle
                                )
                            )
                        } else {
                            callActionDispatcher.dispatch(
                                com.aura.phone.core.telecom.CallAction.PlaceCall(
                                    number = "voicemail",
                                    accountHandle = resolvedSim?.handle,
                                    isVoicemail = true
                                )
                            )
                        }
                        if (result is com.aura.phone.core.telecom.CallActionResult.Rejected) {
                            Toast.makeText(this, result.error.userMessage, Toast.LENGTH_SHORT).show()
                        } else {
                            showDialpad = false
                        }
                    }
                }

                val makeCall: (String, SimAccount?) -> Unit = { number, simAccount ->
                    val sanitizedNumber = if (number == "voicemail") "voicemail" else PhoneNumberSanitizer.sanitizePhoneNumber(number)
                    val isEmergency = number != "voicemail" && PhoneNumberSanitizer.isEmergencyNumber(this, sanitizedNumber)
                    if (appSettings.showCallConfirmation && !isEmergency && sanitizedNumber.isNotBlank()) {
                        pendingConfirmCall = sanitizedNumber to simAccount
                    } else {
                        executeCallNow(number, simAccount)
                    }
                }

                LaunchedEffect(pendingExternalActionCallNumber, isDefaultDialer) {
                    val extNumber = pendingExternalActionCallNumber ?: return@LaunchedEffect
                    pendingExternalActionCallNumber = null
                    val blocked: Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        (application as AuraApplication).spamShieldRepository.isNumberBlocked(extNumber)
                    }
                    if (blocked) {
                        Toast.makeText(this@MainActivity, "Cannot place call to blocked number", Toast.LENGTH_SHORT).show()
                    } else {
                        executeCallNow(extNumber, null)
                    }
                }

                val editNumberBeforeCall: (String) -> Unit = { rawNumber ->
                    dialedNumber = sanitizeDialedInput(rawNumber)
                    showSearchScreen = false
                    showDialpad = true
                }

                val hasCallLogPerm = Manifest.permission.READ_CALL_LOG in providerPermissions
                val visibleLogs = if (hasCallLogPerm) recentLogsForSearch else emptyList()
                val recentData = androidx.compose.runtime.key(hasContactsPerm, hasCallLogPerm) {
                    rememberRecentData(
                        visibleLogs, directory.phoneIndex, (application as AuraApplication).spamShieldRepository,
                        callExtrasRepository, appSettings.showSuggestedContacts, foregroundResumeNonce
                    )
                }

                val hasFullOverlay = showSearchScreen || showSettingsScreen || showSpamShield || showPosterStudio || contactEditorDraft != null
                val hasBlockingOverlay = hasFullOverlay || showDialpad || showRemindersSheet || pendingSimCallNumber != null || pendingConfirmCall != null || ussdDialogState != null

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = palette.background
                ) {
                    Box(modifier = Modifier.fillMaxSize().vicePageBackground().viceBottomAtmosphere()) {
                        // Root Destination Host (Recent / Contacts) isolated when foreground modal/sheet is active
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .isolateBackgroundWhen(hasBlockingOverlay)
                        ) {
                            val ongoingBannerCall = sessionState.calls.firstOrNull { !it.state.isTerminated && !it.state.isRinging }
                            val showOngoingBanner = ongoingBannerCall != null && !presentationState.isFullScreenVisible
                            val showFsiBanner = !canUseFullScreenIntent
                            val hasTopBanner = showOngoingBanner || showFsiBanner

                            if (hasTopBanner) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(palette.canvasTop.copy(alpha = 0.92f))
                                        .statusBarsPadding()
                                ) {
                                    if (showOngoingBanner && ongoingBannerCall != null) {
                                        OngoingCallBanner(
                                            callerName = ongoingBannerCall.displayName.ifBlank { ongoingBannerCall.number }.ifBlank { "Call in progress" },
                                            applyStatusBarPadding = false,
                                            onClick = {
                                                callPresentationCoordinator.requestExpandMinimizedCall(ongoingBannerCall.id)
                                            }
                                        )
                                    }
                                    if (showFsiBanner) {
                                        LockScreenPermissionBanner(
                                            applyStatusBarPadding = false,
                                            onEnableClick = {
                                                runCatching {
                                                    startActivity(roleManagerHelper.buildFullScreenIntentSettingsIntent())
                                                }
                                            }
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                AnimatedContent(
                                    targetState = currentDestination,
                                    transitionSpec = {
                                        if (appSettings.reducedMotion) {
                                            fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                                        } else {
                                            fadeIn(tween(110, easing = FastOutSlowInEasing)) togetherWith
                                                fadeOut(tween(75))
                                        }
                                    },
                                    label = "MainDestinationCrossfade"
                                ) { destination ->
                                    when (destination) {
                                        MainDestination.RECENTS -> RecentsScreen(
                                            callLogRepository = callLogRepository,
                                            onCallClick = { num -> makeCall(num, null) },
                                            contacts = contacts,
                                            preloadedAllLogs = visibleLogs,
                                            preparedData = recentData,
                                            preloadedContactIndex = directory.phoneIndex,
                                            simAccounts = availableSims,
                                            callExtrasRepository = callExtrasRepository,
                                            showSuggestedContacts = appSettings.showSuggestedContacts,
                                            groupSubsequentCalls = appSettings.groupSubsequentCalls,
                                            useDotMatrixAvatars = appSettings.dotMatrixAvatars,
                                            hasCallLogPermission = hasCallLogPerm,
                                            isDefaultDialer = isDefaultDialer,
                                            applyStatusBarPadding = !hasTopBanner,
                                            listState = recentsListState,
                                            onRequestPermissions = { permissionsLauncher.launch(requiredPermissions) },
                                            onRequestDefaultDialer = { roleManagerHelper.requestDefaultDialer(roleLauncher) },
                                            onOpenSettings = {
                                                settingsInitialSubpage = null
                                                showSettingsScreen = true
                                            },
                                            onOpenReminders = { showRemindersSheet = true },
                                            onOpenHelpFeedback = {
                                                settingsInitialSubpage = "tips"
                                                showSettingsScreen = true
                                            },
                                            onEditBeforeCall = editNumberBeforeCall,
                                            onOpenContactByNumber = { num ->
                                                val digits = num.filter { it.isDigit() }
                                                val match = contacts.firstOrNull { c ->
                                                    c.phones.any { p ->
                                                        val pDigits = p.normalizedNumber.ifBlank { p.number }.filter { it.isDigit() }
                                                        p.number == num || (digits.isNotEmpty() && if (digits.length >= 10 && pDigits.length >= 10) pDigits.takeLast(10) == digits.takeLast(10) else pDigits == digits)
                                                    }
                                                }
                                                if (match != null) {
                                                    pendingContactDetail = match
                                                    currentDestination = MainDestination.CONTACTS
                                                }
                                            }
                                        )
                                        MainDestination.CONTACTS -> ContactsScreen(
                                            contactsRepository = contactsRepository,
                                            onCallClick = makeCall,
                                            onCustomizePoster = { contact ->
                                                studioContactKey = contact.lookupKey
                                                studioContactName = contact.displayName
                                                studioContactId = contact.id
                                                studioContactLookupUri = if (contact.lookupKey.isNotBlank() && contact.id > 0L) {
                                                    android.provider.ContactsContract.Contacts.getLookupUri(contact.id, contact.lookupKey)?.toString()
                                                } else null
                                                studioContactNumbers = contact.phones.mapNotNull {
                                                    it.normalizedNumber.ifBlank { it.number }.takeIf { num -> num.isNotBlank() }
                                                }
                                                showPosterStudio = true
                                            },
                                            directory = directory,
                                            preloadedMyProfile = myProfile,
                                            hasPreloadedMyProfile = true,
                                            preloadedBlockedKeys = recentData.blockedKeys,
                                            simAccounts = availableSims,
                                            callExtrasRepository = callExtrasRepository,
                                            useDotMatrixAvatars = appSettings.dotMatrixAvatars,
                                            hasContactsPermission = hasContactsPerm,
                                            applyStatusBarPadding = !hasTopBanner,
                                            listState = contactsListState,
                                            externalSelectedContact = pendingContactDetail,
                                            onExternalContactConsumed = { pendingContactDetail = null },
                                            onRequestPermission = { permissionsLauncher.launch(requiredPermissions) },
                                            onOpenSettings = {
                                                settingsInitialSubpage = null
                                                showSettingsScreen = true
                                            },
                                            onOpenHelpFeedback = {
                                                settingsInitialSubpage = "tips"
                                                showSettingsScreen = true
                                            },
                                            onEditBeforeCall = editNumberBeforeCall,
                                            onOpenContactEditor = { draft ->
                                                clearDialpadOnEditorSave = false
                                                contactEditorDraft = draft
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Subtle Back-Again-To-Exit guard pill for Gesture & 3-Button nav safety
                        AnimatedVisibility(
                            visible = showExitConfirmPill && !showDialpad && !showSearchScreen && !showSettingsScreen && !showSpamShield && !showPosterStudio && !showRemindersSheet && contactEditorDraft == null,
                            enter = fadeIn(tween(150)) + slideInVertically(tween(180)) { it / 2 },
                            exit = fadeOut(tween(140)) + slideOutVertically(tween(150)) { it / 2 },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 86.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(palette.primaryText)
                                    .padding(horizontal = 16.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = "Swipe or press back again to exit",
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.background
                                )
                            }
                        }

                        // Floating Bottom Navigation (matches 15672.png & 15674.png)
                        AnimatedVisibility(
                            visible = !showDialpad && !showSearchScreen && !showSettingsScreen && !showSpamShield && !showPosterStudio && contactEditorDraft == null,
                            enter = if (appSettings.reducedMotion) fadeIn(tween(1)) else {
                                fadeIn(tween(200)) + slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it / 2 }
                            },
                            exit = if (appSettings.reducedMotion) fadeOut(tween(1)) else {
                                fadeOut(tween(130)) + slideOutVertically(tween(160)) { it / 2 }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .isolateBackgroundWhen(hasBlockingOverlay)
                        ) {
                            FloatingDialerNavigation(
                                selectedDestination = currentDestination,
                                hapticEnabled = appSettings.hapticFeedback,
                                onSelectDestination = { currentDestination = it },
                                onOpenDialpad = { showDialpad = true },
                                onOpenSearch = { showSearchScreen = true }
                            )
                        }

                        // Dialpad Bottom Sheet Overlay (matches 15673.png)
                        DialpadBottomSheetOverlay(
                            visible = showDialpad,
                            dialedNumber = dialedNumber,
                            onDialedNumberChange = { dialedNumber = it },
                            simAccounts = availableSims,
                            defaultSimId = appSettings.defaultSimId,
                            t9SearchEngine = t9SearchEngine,
                            speedDialSlots = speedDialSlots,
                            dialpadTonesEnabled = appSettings.dialpadTones,
                            hapticEnabled = appSettings.hapticFeedback,
                            hideDialpadLetters = appSettings.hideDialpadLetters,
                            hasContactsPermission = hasContactsPerm,
                            onPlaceCall = makeCall,
                            onAddContact = { num ->
                                showDialpad = false
                                clearDialpadOnEditorSave = true
                                contactEditorDraft = com.aura.phone.core.contacts.EditableContactDraft(
                                    phones = listOf(com.aura.phone.core.contacts.EditableContactPhone(num))
                                )
                            },
                            onSetDefaultSim = { simId ->
                                scope.launch { settingsRepository.setDefaultSimId(simId) }
                            },
                            onSecretCodeDetected = { secretInput ->
                                val res = SpecialCodeDispatcher.dispatch(
                                    context = this@MainActivity,
                                    rawInput = secretInput,
                                    accountHandle = null,
                                    isDefaultDialer = roleManagerHelper.isDefaultDialer()
                                )
                                when (res) {
                                    SpecialCodeDispatchResult.HandledImmediately -> {
                                        dialedNumber = ""
                                    }
                                    SpecialCodeDispatchResult.RequiresDefaultDialer -> {
                                        roleManagerHelper.requestDefaultDialer(roleLauncher)
                                    }
                                    is SpecialCodeDispatchResult.Failed -> {
                                        Toast.makeText(this@MainActivity, res.userMessage, Toast.LENGTH_SHORT).show()
                                    }
                                    else -> Unit
                                }
                            },
                            onDismiss = { showDialpad = false }
                        )

                        // Full-screen Search Overlay (matches 15675.png)
                        AnimatedVisibility(
                            visible = showSearchScreen,
                            modifier = Modifier.fillMaxSize().modalTouchBoundary(showSearchScreen),
                            enter = if (appSettings.reducedMotion) fadeIn(tween(1)) else {
                                slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 10 } + fadeIn(tween(200))
                            },
                            exit = if (appSettings.reducedMotion) fadeOut(tween(1)) else {
                                slideOutVertically(tween(190)) { it / 12 } + fadeOut(tween(150))
                            }
                        ) {
                            val suggestedForSearch = remember(recentLogsForSearch, contacts) {
                                val fromRecents = recentLogsForSearch.asSequence().mapNotNull { g ->
                                    contacts.firstOrNull { c ->
                                        c.phones.any { p -> p.number == g.number } || c.displayName.equals(g.displayName, true)
                                    }
                                }
                                (fromRecents + contacts.asSequence().filter { it.isStarred } + contacts.asSequence())
                                    .distinctBy { it.id }
                                    .take(5).toList()
                            }
                            SearchScreen(
                                contacts = contacts,
                                suggestedContacts = suggestedForSearch,
                                t9SearchEngine = t9SearchEngine,
                                hasContactsPermission = hasContactsPerm,
                                useDotMatrixAvatars = appSettings.dotMatrixAvatars,
                                onCallClick = { num -> makeCall(num, null) },
                                onSelectContact = { contact ->
                                    showSearchScreen = false
                                    pendingContactDetail = contact
                                    currentDestination = MainDestination.CONTACTS
                                },
                                onRequestPermission = { permissionsLauncher.launch(requiredPermissions) },
                                onNavigateBack = { showSearchScreen = false },
                                onEditBeforeCall = editNumberBeforeCall,
                                onBlockOrReport = { num, reason, reportSpam ->
                                    scope.launch {
                                        val repo = (application as AuraApplication).spamShieldRepository
                                        blockOrReportNumber(repo, num, reason, reportSpam)
                                    }
                                },
                                recentCallGroups = recentLogsForSearch
                            )
                        }

                        // Settings Screen (matches 15678.png)
                        AnimatedVisibility(
                            visible = showSettingsScreen,
                            modifier = Modifier.fillMaxSize().modalTouchBoundary(showSettingsScreen),
                            enter = if (appSettings.reducedMotion) fadeIn(tween(1)) else {
                                slideInHorizontally(tween(270, easing = FastOutSlowInEasing)) { it / 5 } + fadeIn(tween(210))
                            },
                            exit = if (appSettings.reducedMotion) fadeOut(tween(1)) else {
                                slideOutHorizontally(tween(200)) { it / 6 } + fadeOut(tween(160))
                            }
                        ) {
                            SettingsScreen(
                                settingsRepository = settingsRepository,
                                initialSubpage = settingsInitialSubpage,
                                onNavigateBack = {
                                    showSettingsScreen = false
                                    settingsInitialSubpage = null
                                },
                                onOpenPosterStudio = {
                                    showSettingsScreen = false
                                    returnToSettingsFromOverlay = true
                                    studioContactKey = null
                                    studioContactName = "Default poster"
                                    studioContactId = null
                                    studioContactLookupUri = null
                                    studioContactNumbers = emptyList()
                                    showPosterStudio = true
                                },
                                onOpenSpamShield = {
                                    showSettingsScreen = false
                                    returnToSettingsFromOverlay = true
                                    showSpamShield = true
                                },
                                onOpenReminders = {
                                    showSettingsScreen = false
                                    returnToSettingsFromOverlay = true
                                    showRemindersSheet = true
                                }
                            )
                        }

                        // Spam Shield Screen
                        AnimatedVisibility(
                            visible = showSpamShield,
                            modifier = Modifier.fillMaxSize().modalTouchBoundary(showSpamShield),
                            enter = if (appSettings.reducedMotion) fadeIn(tween(1)) else {
                                slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 5 } + fadeIn(tween(200))
                            },
                            exit = if (appSettings.reducedMotion) fadeOut(tween(1)) else {
                                slideOutHorizontally(tween(190)) { it / 6 } + fadeOut(tween(150))
                            }
                        ) {
                            SpamShieldScreen(onNavigateBack = closeSpamShieldOverlay)
                        }

                        // Contact Poster Studio
                        AnimatedVisibility(
                            visible = showPosterStudio,
                            modifier = Modifier.fillMaxSize().modalTouchBoundary(showPosterStudio),
                            enter = if (appSettings.reducedMotion) fadeIn(tween(1)) else {
                                fadeIn(tween(220)) + scaleIn(initialScale = 0.96f, animationSpec = spring(dampingRatio = 0.85f))
                            },
                            exit = if (appSettings.reducedMotion) fadeOut(tween(1)) else fadeOut(tween(160))
                        ) {
                            PosterStudioScreen(
                                posterRepository = posterRepository,
                                contactLookupKey = studioContactKey,
                                contactName = studioContactName,
                                contactId = studioContactId,
                                contactLookupUri = studioContactLookupUri,
                                contactNumbers = studioContactNumbers,
                                onDismiss = closePosterOverlay,
                                onSaved = closePosterOverlay
                            )
                        }

                        // Callback Reminders Sheet
                        if (showRemindersSheet) {
                            RemindersBottomSheet(
                                reminderRepository = reminderRepository,
                                onCallClick = { num -> makeCall(num, null) },
                                onDismiss = closeRemindersOverlay
                            )
                        }

                        // Contact Editor Overlay (Create & Edit Contact above bottom navigation)
                        contactEditorDraft?.let { draft ->
                            com.aura.phone.ui.contacts.ContactEditorOverlay(
                                initialDraft = draft,
                                contactsRepository = contactsRepository,
                                defaultAccountName = appSettings.defaultContactAccountName,
                                defaultAccountType = appSettings.defaultContactAccountType,
                                hasDefaultAccountChoice = appSettings.hasDefaultContactAccountChoice,
                                onSaved = {
                                    val shouldClearDialpad = clearDialpadOnEditorSave
                                    contactEditorDraft = null
                                    clearDialpadOnEditorSave = false
                                    if (shouldClearDialpad) dialedNumber = ""
                                    scope.launch {
                                        (contactsRepository as? SystemContactsRepository)?.refreshContacts()
                                    }
                                },
                                onDismiss = {
                                    contactEditorDraft = null
                                    clearDialpadOnEditorSave = false
                                }
                            )
                        }

                        // Outgoing Call Confirmation Dialog (opt-in setting)
                        pendingConfirmCall?.let { (targetNum, targetSim) ->
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = { pendingConfirmCall = null },
                                containerColor = palette.bottomSheet,
                                title = {
                                    Text(
                                        text = "Place call?",
                                        color = palette.primaryText,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                text = {
                                    Text(
                                        text = "Call $targetNum?",
                                        color = palette.secondaryText
                                    )
                                },
                                confirmButton = {
                                    androidx.compose.material3.TextButton(onClick = {
                                        pendingConfirmCall = null
                                        executeCallNow(targetNum, targetSim)
                                    }) {
                                        Text("Call", color = palette.callGreen, fontWeight = FontWeight.SemiBold)
                                    }
                                },
                                dismissButton = {
                                    androidx.compose.material3.TextButton(onClick = { pendingConfirmCall = null }) {
                                        Text("Cancel", color = palette.secondaryText)
                                    }
                                }
                            )
                        }

                        // USSD / MMI Carrier Response Dialog
                        ussdDialogState?.let { (codeTitle, responseText, isErr) ->
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = { ussdDialogState = null },
                                containerColor = palette.bottomSheet,
                                title = {
                                    Text(
                                        text = if (isErr) "Service error ($codeTitle)" else codeTitle,
                                        color = palette.primaryText,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                text = {
                                    Text(
                                        text = responseText,
                                        color = palette.secondaryText
                                    )
                                },
                                confirmButton = {
                                    androidx.compose.material3.TextButton(onClick = { ussdDialogState = null }) {
                                        Text("OK", color = palette.primaryText, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            )
                        }

                        // Pre-call SIM Picker with "Use this as default SIM" when no default is set
                        pendingSimCallNumber?.let { targetNumber ->
                            if (availableSims.isNotEmpty()) {
                                SimSelectionDialog(
                                    accounts = availableSims,
                                    currentDefaultSimId = appSettings.defaultSimId,
                                    subtitle = targetNumber,
                                    hapticEnabled = appSettings.hapticFeedback,
                                    allowDismissOnClickOutside = true,
                                    onSelectSim = { account, useAsDefault ->
                                        pendingSimCallNumber = null
                                        if (useAsDefault) {
                                            scope.launch { settingsRepository.setDefaultSimId(account.id) }
                                        }
                                        val result = callActionDispatcher.dispatch(
                                            com.aura.phone.core.telecom.CallAction.PlaceCall(
                                                number = targetNumber,
                                                accountHandle = account.handle
                                            )
                                        )
                                        if (result is com.aura.phone.core.telecom.CallActionResult.Rejected) {
                                            Toast.makeText(this@MainActivity, result.error.userMessage, Toast.LENGTH_SHORT).show()
                                        } else {
                                            showDialpad = false
                                        }
                                    },
                                    onDismiss = { pendingSimCallNumber = null }
                                )
                            } else {
                                pendingSimCallNumber = null
                            }
                        }

                        // Native In-App Update Prompt (strictly suppressed during calls, lock screen, and editors)
                        val hasActiveOrIncomingCall = sessionState.calls.any { !it.state.isTerminated }
                        val hasBlockingSurfaceForUpdate = hasActiveOrIncomingCall ||
                            presentationState.isFullScreenVisible ||
                            isKeyguardLocked ||
                            showDialpad ||
                            showSearchScreen ||
                            showSettingsScreen ||
                            showSpamShield ||
                            showPosterStudio ||
                            showRemindersSheet ||
                            contactEditorDraft != null ||
                            pendingConfirmCall != null ||
                            pendingSimCallNumber != null ||
                            ussdDialogState != null ||
                            pendingContactDetail != null

                        LaunchedEffect(
                            hasBlockingSurfaceForUpdate,
                            hasActiveOrIncomingCall,
                            presentationState.isFullScreenVisible,
                            isKeyguardLocked,
                            foregroundResumeNonce
                        ) {
                            otaUpdateManager.onForegroundSafetyChanged(
                                isSafe = !hasBlockingSurfaceForUpdate,
                                interruptedByCallOrLock = hasActiveOrIncomingCall || presentationState.isFullScreenVisible || isKeyguardLocked
                            )
                        }

                        LaunchedEffect(otaState.pendingInstallerConfirmIntent, hasBlockingSurfaceForUpdate) {
                            if (otaState.pendingInstallerConfirmIntent != null && !hasBlockingSurfaceForUpdate) {
                                val confirmIntent = otaUpdateManager.consumeInstallerConfirmIntent() ?: return@LaunchedEffect
                                runCatching {
                                    this@MainActivity.startActivity(confirmIntent)
                                }.onFailure { err ->
                                    otaUpdateManager.onInstallerLaunchFailed(
                                        err.localizedMessage ?: "Unable to open Android package installer."
                                    )
                                }
                            }
                        }

                        if (otaState.isPromptVisible && !hasBlockingSurfaceForUpdate) {
                            com.aura.phone.ui.updates.UpdatePromptDialog(
                                state = otaState,
                                onDownload = { release -> otaUpdateManager.downloadUpdate(release) },
                                onLater = { release -> otaUpdateManager.deferUpdate(release) },
                                onCancelDownload = { otaUpdateManager.cancelDownload() },
                                onInstall = { release, apkFile ->
                                    val safeNow = telecomController.sessionState.value.calls.none { !it.state.isTerminated } &&
                                        !callPresentationCoordinator.state.value.isFullScreenVisible &&
                                        keyguardManager?.isKeyguardLocked != true &&
                                        contactEditorDraft == null &&
                                        !showPosterStudio
                                    if (safeNow) {
                                        otaUpdateManager.installWithPackageInstaller(release, apkFile)
                                    } else {
                                        otaUpdateManager.dismissPromptTemporarily()
                                    }
                                },
                                onRequestInstallPermission = {
                                    runCatching { startActivity(otaUpdateManager.createManageInstallPermissionIntent()) }
                                },
                                onDismiss = { otaUpdateManager.dismissPromptTemporarily() }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("dest", currentDestination.name)
        outState.putString("number", initialDialNumber)
        outState.putBoolean("dialpad", openDialpadOnLaunch)
        outState.putBoolean("studio", showPosterStudio)
        outState.putString("studioKey", studioContactKey)
        outState.putString("studioName", studioContactName)
        studioContactId?.let { outState.putLong("studioId", it) }
        outState.putString("studioUri", studioContactLookupUri)
        outState.putStringArrayList("studioNumbers", ArrayList(studioContactNumbers))
    }

    override fun onStart() {
        super.onStart()
        callPresentationCoordinator.onDialerForegroundChanged(true)
    }

    override fun onResume() {
        super.onResume()
        isDefaultDialer = roleManagerHelper.isDefaultDialer()
        refreshPermissions()
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            callPresentationCoordinator.onDialerForegroundChanged(false)
        }
        super.onStop()
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        isDefaultDialer = roleManagerHelper.isDefaultDialer()
        refreshPermissions()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_CALL_BUTTON) {
            val active = telecomController.sessionState.value.foregroundCall
            if (active != null && !active.state.isTerminated) {
                callPresentationCoordinator.onBringToForegroundRequested(active.id)
            } else {
                openDialpadOnLaunch = true
                launchNonce++
            }
            return
        }
        if (intent.action == Intent.ACTION_CALL && intent.data != null && intent.data?.scheme == "tel") {
            val raw = intent.data?.schemeSpecificPart.orEmpty()
            val clean = raw.split("?").firstOrNull().orEmpty()
            val sanitized = clean
                .replace("\u0000", "")
                .filter { it.isDigit() || it in "+*#,; " }
                .trim()
            if (sanitized.isNotBlank()) {
                pendingExternalActionCallNumber = sanitized
            }
            return
        }
        val isAddCall = intent.getBooleanExtra(EXTRA_ADD_CALL, false)
        if (intent.action == Intent.ACTION_DIAL || isAddCall) {
            if (isAddCall) {
                initialDialNumber = ""
                clearOverlaysOnDialpadLaunch = true
            }
            openDialpadOnLaunch = true
            launchNonce++
        }
        val data: Uri? = intent.data
        if (data != null && data.scheme == "tel") {
            val raw = data.schemeSpecificPart ?: ""
            val clean = raw.split("?").firstOrNull() ?: ""
            val sanitized = clean
                .replace("\u0000", "")
                .filter { it.isDigit() || it in "+*#,; " }
                .trim()
            initialDialNumber = sanitized
            clearOverlaysOnDialpadLaunch = true
            openDialpadOnLaunch = true
            launchNonce++
        }
    }
}

@Composable
fun LockScreenPermissionBanner(
    onEnableClick: () -> Unit,
    applyStatusBarPadding: Boolean = true
) {
    val palette = LocalAuraPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (applyStatusBarPadding) Modifier.statusBarsPadding() else Modifier)
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.primarySurface)
            .clickable(role = Role.Button, onClick = onEnableClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "Allow full-screen incoming calls over lock screen",
            fontFamily = NeutralSansFamily,
            fontSize = 12.5.sp,
            color = palette.primaryText,
            modifier = Modifier.weight(1f).padding(end = 10.dp)
        )
        Text(
            text = "Enable",
            fontFamily = NeutralSansFamily,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.characterPink
        )
    }
}

@Composable
fun OngoingCallBanner(
    callerName: String,
    onClick: () -> Unit,
    applyStatusBarPadding: Boolean = true
) {
    val palette = LocalAuraPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (applyStatusBarPadding) Modifier.statusBarsPadding() else Modifier)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(CircleShape)
            .background(palette.callGreen)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LineIcon(
            iconRes = R.drawable.ic_line_call,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = "Return to call · $callerName",
            fontFamily = NeutralSansFamily,
            fontSize = 14.sp,
            color = Color.White,
            fontWeight = FontWeight.Medium
        )
    }
}

@android.annotation.SuppressLint("MissingPermission")
private fun cancelSystemMissedCallsIfDefault(context: android.content.Context) {
    runCatching {
        context.getSystemService(android.telecom.TelecomManager::class.java)
            ?.cancelMissedCallsNotification()
    }
}
