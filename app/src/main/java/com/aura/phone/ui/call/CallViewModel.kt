package com.aura.phone.ui.call

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.aura.phone.AuraApplication
import com.aura.phone.core.contacts.ContactLookupOutcome
import com.aura.phone.core.contacts.ContactResolutionState
import com.aura.phone.core.contacts.ContactsFastCache
import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.contacts.ResolvedContactIdentity
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallSessionState
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.model.CompletedCallSnapshot
import com.aura.phone.core.model.SimAccount
import com.aura.phone.core.model.safeElapsedRealtimeMillis
import com.aura.phone.core.notification.CallNotificationManager
import com.aura.phone.core.poster.ContactPosterQuery
import com.aura.phone.core.poster.PosterFastCache
import com.aura.phone.core.poster.PosterRepository
import com.aura.phone.core.poster.PosterResolutionState
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterBackground
import com.aura.phone.core.reminders.ReminderRepository
import com.aura.phone.core.screening.CallScreeningDecisionCache
import com.aura.phone.core.screening.CallScreeningEngine
import com.aura.phone.core.screening.PhoneNumberNormalizer
import com.aura.phone.core.screening.SpamShieldRepository
import com.aura.phone.core.screening.model.ScreeningRequest
import com.aura.phone.core.screening.model.SpamClassification
import com.aura.phone.core.settings.AppSettings
import com.aura.phone.core.settings.CallExtrasRepository
import com.aura.phone.core.settings.SettingsRepository
import com.aura.phone.core.telecom.CallAction
import com.aura.phone.core.telecom.CallActionDispatcher
import com.aura.phone.core.telecom.CallActionResult
import com.aura.phone.core.telecom.CallOperationError
import com.aura.phone.core.telecom.CallRegistry
import com.aura.phone.core.telecom.CallingDiagnostics
import com.aura.phone.core.telecom.PendingOperation
import com.aura.phone.core.telecom.TelecomController
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class CallScreenUiState(
    val sessionState: CallSessionState = CallSessionState(),
    val activeCall: CallSnapshot? = null,
    val secondaryCall: CallSnapshot? = null,
    val postCallSnapshot: CallSnapshot? = null,
    val completedCallSnapshot: CompletedCallSnapshot? = null,
    val frozenDurationSeconds: Long? = null,
    val resolvedPoster: ContactPoster? = null,
    val resolvedPhotoUri: String? = null,
    val isContactSaved: Boolean = false,
    val resolvedContactId: Long? = null,
    val resolvedLookupKey: String? = null,
    val resolvedLookupUri: String? = null,
    val contactResolutionState: ContactResolutionState = ContactResolutionState.RESOLVING,
    val posterResolutionState: PosterResolutionState = PosterResolutionState.NO_CUSTOM_POSTER,
    val postCallDismissCallId: String? = null,
    val hasAttachedCall: Boolean = false,
    val pendingOperations: Map<String, PendingOperation> = emptyMap(),
    val activeError: CallOperationError? = null,
    val appSettings: AppSettings = AppSettings(),
    val quickReplies: List<String> = CallExtrasRepository.DEFAULT_QUICK_REPLIES,
    val notesMap: Map<String, com.aura.phone.core.settings.CallNote> = emptyMap(),
    val hasVoicemailConfigured: Boolean = false,
    val spamNotice: CallSpamDisplayInfo? = null
)

sealed interface CallUiIntent {
    data class Answer(val callId: String) : CallUiIntent
    data class Decline(val callId: String) : CallUiIntent
    data class SendToVoicemail(val callId: String) : CallUiIntent
    data class RejectWithMessage(val callId: String, val message: String) : CallUiIntent
    data class EndCall(val callId: String) : CallUiIntent
    data object ToggleMute : CallUiIntent
    data class ToggleHold(val callId: String) : CallUiIntent
    data class SelectAudioRoute(val route: AudioRoute, val endpointId: String? = null) : CallUiIntent
    data object SwapCalls : CallUiIntent
    data object MergeCalls : CallUiIntent
    data class SeparateFromConference(val callId: String) : CallUiIntent
    data class DisconnectConferenceChild(val callId: String) : CallUiIntent
    data class UpgradeToVideo(val callId: String) : CallUiIntent
    data class PlayDtmf(val callId: String, val digit: Char) : CallUiIntent
    data class StopDtmf(val callId: String) : CallUiIntent
    data class SelectAccount(val callId: String, val account: SimAccount, val setAsDefault: Boolean) : CallUiIntent
    data class SaveNote(val number: String, val displayName: String, val noteText: String) : CallUiIntent
    data class BlockCaller(val number: String) : CallUiIntent
    data class ScheduleReminder(val number: String, val displayName: String, val delayMinutes: Int, val note: String?) : CallUiIntent
    data class CallBack(val number: String) : CallUiIntent
    data object DismissError : CallUiIntent
    data object ClearPostCall : CallUiIntent
    data class NotifyPostCallVisible(val callId: String, val isAutoDismissEligible: Boolean = true) : CallUiIntent
    data class PostCallUserInteraction(val callId: String) : CallUiIntent
    data class PosterRenderFailed(val callId: String) : CallUiIntent
}

class CallViewModel(
    private val callRegistry: CallRegistry,
    private val telecomController: TelecomController,
    private val actionDispatcher: CallActionDispatcher,
    private val callNotificationManager: CallNotificationManager,
    private val contactsRepository: ContactsRepository,
    private val posterRepository: PosterRepository,
    private val settingsRepository: SettingsRepository,
    private val callExtrasRepository: CallExtrasRepository,
    private val reminderRepository: ReminderRepository,
    private val spamShieldRepository: SpamShieldRepository,
    private val diagnostics: CallingDiagnostics,
    private val callScreeningEngine: CallScreeningEngine? = null,
    private val callScreeningCache: CallScreeningDecisionCache? = null,
    private val postCallAutoDismissDelayMs: Long = 3_000L,
    private val elapsedRealtimeProvider: () -> Long = { safeElapsedRealtimeMillis() }
) : ViewModel() {

    companion object {
        private const val POSTER_RESOLVE_TIMEOUT_MS = 600L
    }

    private val _uiState = MutableStateFlow(CallScreenUiState())
    val uiState: StateFlow<CallScreenUiState> = _uiState.asStateFlow()

    private var contactLookupJob: Job? = null
    private var posterCollectJob: Job? = null
    private var posterTimeoutJob: Job? = null
    private var spamLookupJob: Job? = null
    private var errorDismissJob: Job? = null
    private var postCallAutoDismissJob: Job? = null
    private var activeAutoDismissCallId: String? = null
    private var postCallDeadlineElapsedMs: Long = 0L
    private val cancelledOrDismissedPostCallIds = HashSet<String>()
    private var currentLookupKey: Pair<String, String>? = null
    private var lookupGeneration: Long = 0L
    private var activePosterQuery: ContactPosterQuery? = null
    private var cachedIdentity: Pair<String, ResolvedContactIdentity?>? = null
    private var cachedResolutionState: Pair<String, ContactResolutionState>? = null
    private var lastTrackedCallSnapshot: CallSnapshot? = null

    init {
        observeSession()
        observePendingAndErrors()
        observeSettingsAndExtras()
    }

    private fun observeSession() {
        viewModelScope.launch {
            callRegistry.sessionState.collect { session ->
                val fg = session.foregroundCall
                val hasLiveCall = session.calls.any { !it.state.isTerminated }
                val terminatedPre = when {
                    hasLiveCall -> null
                    fg != null && fg.state == CallState.DISCONNECTED -> fg
                    session.lastTerminatedCall != null -> enrichTerminated(session.lastTerminatedCall)
                    else -> _uiState.value.postCallSnapshot
                }

                // Cancel any previous post-call auto-dismiss immediately when a new live call is present
                if (hasLiveCall) {
                    cancelPostCallAutoDismiss(clearDismissedSignal = true)
                }

                // Preserve lookup key across ACTIVE -> DISCONNECTED transition so resolved contact metadata
                // is never wiped right when Telecom removes the Call object!
                val lookupSource = fg ?: terminatedPre
                val lookupPair = if (lookupSource != null && lookupSource.number.isNotBlank()) {
                    lookupSource.id to lookupSource.number
                } else {
                    lookupSource?.let { it.id to "" }
                }

                if (lookupPair != currentLookupKey) {
                    currentLookupKey = lookupPair
                    triggerIdentityAndPosterLookup(lookupPair, lookupSource)
                }

                val enrichedFg = enrichSnapshot(fg)
                val enrichedSecondary = enrichSnapshot(session.secondaryCall)
                val terminated = if (hasLiveCall) null else enrichSnapshot(terminatedPre) ?: terminatedPre

                if (enrichedFg != null && !enrichedFg.state.isTerminated) {
                    lastTrackedCallSnapshot = enrichedFg
                }

                val nextFrozen = when {
                    enrichedFg != null && (enrichedFg.state == CallState.ACTIVE || enrichedFg.state == CallState.ON_HOLD) -> {
                        enrichedFg.resolvedDurationSeconds().takeIf { it >= 0L }
                    }
                    enrichedFg != null && (enrichedFg.state == CallState.RINGING_INCOMING || enrichedFg.state.isDialingOrConnecting) -> {
                        if (lastTrackedCallSnapshot?.id != enrichedFg.id) null else _uiState.value.frozenDurationSeconds
                    }
                    terminated != null -> terminated.finalDurationSeconds ?: _uiState.value.frozenDurationSeconds
                    else -> _uiState.value.frozenDurationSeconds
                }

                _uiState.update { current ->
                    val attached = current.hasAttachedCall || fg != null
                    val nextCompleted = if (!hasLiveCall && terminated != null) {
                        buildCompletedSnapshot(
                            call = terminated,
                            durationSeconds = nextFrozen ?: 0L,
                            resolutionState = resolveStateFor(terminated, current.contactResolutionState),
                            identity = cachedIdentity?.takeIf { it.first == terminated.id }?.second,
                            photoUri = current.resolvedPhotoUri
                        )
                    } else null
                    current.copy(
                        sessionState = session,
                        activeCall = enrichedFg,
                        secondaryCall = enrichedSecondary,
                        postCallSnapshot = if (hasLiveCall) null else terminated,
                        completedCallSnapshot = nextCompleted,
                        frozenDurationSeconds = nextFrozen,
                        hasAttachedCall = attached
                    )
                }
            }
        }
    }

    private fun observePendingAndErrors() {
        viewModelScope.launch {
            actionDispatcher.pendingOperations.collect { ops ->
                _uiState.update { it.copy(pendingOperations = ops) }
            }
        }
        viewModelScope.launch {
            actionDispatcher.errors.collect { err ->
                showError(err)
            }
        }
    }

    private fun observeSettingsAndExtras() {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                val vmConfigured = settings.customVoicemailNumber.isNotBlank() ||
                    runCatching { telecomController.getVoicemailNumber().isNotBlank() }.getOrDefault(false)
                _uiState.update {
                    it.copy(appSettings = settings, hasVoicemailConfigured = vmConfigured)
                }
            }
        }
        viewModelScope.launch {
            callExtrasRepository.quickReplies.collect { replies ->
                _uiState.update { it.copy(quickReplies = replies) }
            }
        }
        viewModelScope.launch {
            callExtrasRepository.notes.collect { notes ->
                _uiState.update { it.copy(notesMap = notes) }
            }
        }
    }

    private fun triggerIdentityAndPosterLookup(
        pair: Pair<String, String>?,
        sourceSnapshot: CallSnapshot?
    ) {
        contactLookupJob?.cancel()
        posterCollectJob?.cancel()
        posterTimeoutJob?.cancel()
        spamLookupJob?.cancel()
        activePosterQuery = null
        val generation = ++lookupGeneration

        if (pair == null) {
            cachedIdentity = null
            cachedResolutionState = null
            _uiState.update {
                it.copy(
                    resolvedPoster = null,
                    resolvedPhotoUri = null,
                    isContactSaved = false,
                    resolvedContactId = null,
                    resolvedLookupKey = null,
                    resolvedLookupUri = null,
                    contactResolutionState = ContactResolutionState.PRIVATE_OR_UNAVAILABLE,
                    posterResolutionState = PosterResolutionState.NO_CUSTOM_POSTER,
                    spamNotice = null
                )
            }
            return
        }
        val (callId, number) = pair
        val norm = PhoneNumberNormalizer.normalize(number)
        val initialPrivateOrBlank = norm.isPrivateOrWithheld || number.isBlank()
        val isNonResolvable = initialPrivateOrBlank || sourceSnapshot?.isConference == true
        val existingSavedIdentity = cachedIdentity?.takeIf { it.first == callId }?.second
        val fastIdentity = if (isNonResolvable) null else {
            existingSavedIdentity ?: (contactsRepository as? ContactsFastCache)?.peekContactByNumber(number)
        }
        val fallbackSnapshotSaved = !isNonResolvable && sourceSnapshot?.isSavedContact == true

        if (fastIdentity != null) {
            cachedIdentity = callId to fastIdentity
        } else if (cachedIdentity?.first != callId) {
            cachedIdentity = null
            cachedResolutionState = null
        }

        val initialState = when {
            initialPrivateOrBlank || isNonResolvable -> ContactResolutionState.PRIVATE_OR_UNAVAILABLE
            fastIdentity != null || fallbackSnapshotSaved -> ContactResolutionState.SAVED_CONTACT
            else -> ContactResolutionState.RESOLVING
        }
        cachedResolutionState = callId to initialState

        val fastQuery = if (isNonResolvable) null else ContactPosterQuery(
            lookupKey = fastIdentity?.lookupKey ?: sourceSnapshot?.contactLookupKey,
            lookupUri = fastIdentity?.lookupUri ?: sourceSnapshot?.contactLookupUri,
            contactId = fastIdentity?.contactId ?: sourceSnapshot?.contactId,
            normalizedNumber = norm.canonicalKey.ifBlank { number },
            isSavedContact = fastIdentity != null || fallbackSnapshotSaved
        )
        val fastCache = posterRepository as? PosterFastCache
        val fastPoster = if (fastQuery != null && fastCache != null) {
            fastCache.peekCallPoster(fastQuery)?.takeIf { isPosterRenderable(it) }
        } else null

        val initialPosterState = when {
            isNonResolvable -> PosterResolutionState.NO_CUSTOM_POSTER
            fastPoster != null -> PosterResolutionState.POSTER_AVAILABLE
            fastIdentity != null && fastCache?.isCacheReady() == true -> PosterResolutionState.NO_CUSTOM_POSTER
            fastIdentity != null || fallbackSnapshotSaved -> PosterResolutionState.RESOLVING_POSTER
            else -> PosterResolutionState.RESOLVING_CALLER
        }

        _uiState.update {
            it.copy(
                resolvedPoster = fastPoster,
                resolvedPhotoUri = fastIdentity?.photoUri,
                isContactSaved = fastIdentity != null || fallbackSnapshotSaved,
                resolvedContactId = fastIdentity?.contactId ?: sourceSnapshot?.contactId,
                resolvedLookupKey = fastIdentity?.lookupKey ?: sourceSnapshot?.contactLookupKey,
                resolvedLookupUri = fastIdentity?.lookupUri ?: sourceSnapshot?.contactLookupUri,
                contactResolutionState = initialState,
                posterResolutionState = initialPosterState,
                spamNotice = null
            )
        }

        if (isNonResolvable) {
            cachedResolutionState = callId to ContactResolutionState.PRIVATE_OR_UNAVAILABLE
            return
        }

        if (initialPosterState == PosterResolutionState.RESOLVING_CALLER ||
            initialPosterState == PosterResolutionState.RESOLVING_POSTER
        ) {
            posterTimeoutJob = viewModelScope.launch {
                delay(POSTER_RESOLVE_TIMEOUT_MS)
                if (currentLookupKey == pair && lookupGeneration == generation) {
                    _uiState.update { current ->
                        if (current.posterResolutionState == PosterResolutionState.RESOLVING_CALLER ||
                            current.posterResolutionState == PosterResolutionState.RESOLVING_POSTER
                        ) {
                            current.copy(posterResolutionState = PosterResolutionState.NO_CUSTOM_POSTER)
                        } else {
                            current
                        }
                    }
                }
            }
        }

        if (fastQuery != null && (fastIdentity != null || fallbackSnapshotSaved)) {
            startPosterCollection(pair, generation, fastQuery)
        }

        contactLookupJob = viewModelScope.launch {
            val outcome = runCatching { contactsRepository.lookupContactByNumber(number) }
                .getOrElse { ContactLookupOutcome.LookupFailed }

            if (currentLookupKey != pair || lookupGeneration != generation) return@launch

            val identity: ResolvedContactIdentity? = when (outcome) {
                is ContactLookupOutcome.SavedContact -> outcome.identity
                else -> existingSavedIdentity ?: fastIdentity
            }
            val resolutionState: ContactResolutionState = when (outcome) {
                is ContactLookupOutcome.SavedContact -> ContactResolutionState.SAVED_CONTACT
                ContactLookupOutcome.UnsavedNumber -> if (fallbackSnapshotSaved) {
                    ContactResolutionState.SAVED_CONTACT
                } else {
                    ContactResolutionState.UNSAVED_NUMBER
                }
                ContactLookupOutcome.PrivateOrUnavailable -> ContactResolutionState.PRIVATE_OR_UNAVAILABLE
                ContactLookupOutcome.PermissionUnavailable -> if (fallbackSnapshotSaved) {
                    ContactResolutionState.SAVED_CONTACT
                } else {
                    ContactResolutionState.PERMISSION_UNAVAILABLE
                }
                ContactLookupOutcome.LookupFailed -> if (fallbackSnapshotSaved) {
                    ContactResolutionState.SAVED_CONTACT
                } else {
                    ContactResolutionState.LOOKUP_FAILED
                }
            }

            val isSaved = resolutionState == ContactResolutionState.SAVED_CONTACT
            val photo = identity?.photoUri ?: if (isSaved) contactsRepository.findPhotoUriByNumber(number) else null
            val lookupKey = identity?.lookupKey
                ?: sourceSnapshot?.contactLookupKey
                ?: if (isSaved) contactsRepository.findLookupKeyByNumber(number) else null

            if (currentLookupKey != pair || lookupGeneration != generation) return@launch

            cachedIdentity = callId to identity
            cachedResolutionState = callId to resolutionState

            val resolvedUri = identity?.lookupUri ?: sourceSnapshot?.contactLookupUri
            val resolvedId = identity?.contactId ?: sourceSnapshot?.contactId
            val posterQuery = ContactPosterQuery(
                lookupKey = lookupKey,
                lookupUri = resolvedUri,
                contactId = resolvedId,
                normalizedNumber = norm.canonicalKey.ifBlank { number },
                isSavedContact = isSaved
            )

            _uiState.update { current ->
                val fg = enrichSnapshot(current.sessionState.foregroundCall)
                val post = enrichSnapshot(current.postCallSnapshot) ?: current.postCallSnapshot
                val completed = if (post != null && post.id == callId) {
                    buildCompletedSnapshot(
                        call = post,
                        durationSeconds = post.finalDurationSeconds ?: current.frozenDurationSeconds ?: 0L,
                        resolutionState = resolutionState,
                        identity = identity,
                        photoUri = photo
                    )
                } else current.completedCallSnapshot

                val nextPosterState = when (current.posterResolutionState) {
                    PosterResolutionState.POSTER_AVAILABLE,
                    PosterResolutionState.NO_CUSTOM_POSTER,
                    PosterResolutionState.POSTER_FAILED -> current.posterResolutionState
                    else -> PosterResolutionState.RESOLVING_POSTER
                }

                current.copy(
                    activeCall = fg,
                    postCallSnapshot = post,
                    completedCallSnapshot = completed,
                    resolvedPhotoUri = photo,
                    isContactSaved = isSaved,
                    resolvedContactId = resolvedId,
                    resolvedLookupKey = lookupKey,
                    resolvedLookupUri = resolvedUri,
                    contactResolutionState = resolutionState,
                    posterResolutionState = nextPosterState,
                    spamNotice = if (isSaved) null else current.spamNotice
                )
            }

            if (posterCollectJob == null || posterQuery != activePosterQuery) {
                startPosterCollection(pair, generation, posterQuery)
            }

            if (!isSaved) {
                spamLookupJob = viewModelScope.launch {
                    val resolvedSpamNotice = resolveSpamNoticeForCall(callId, number)
                    if (currentLookupKey == pair && lookupGeneration == generation && resolvedSpamNotice != null) {
                        _uiState.update { it.copy(spamNotice = resolvedSpamNotice) }
                    }
                }
            }
        }
    }

    private fun startPosterCollection(
        pair: Pair<String, String>,
        generation: Long,
        posterQuery: ContactPosterQuery
    ) {
        activePosterQuery = posterQuery
        posterCollectJob?.cancel()
        posterCollectJob = viewModelScope.launch {
            posterRepository.observeCallPoster(posterQuery)
                .onCompletion { cause ->
                    if (cause == null && currentLookupKey == pair && lookupGeneration == generation) {
                        posterTimeoutJob?.cancel()
                        _uiState.update { current ->
                            if (current.posterResolutionState == PosterResolutionState.RESOLVING_CALLER ||
                                current.posterResolutionState == PosterResolutionState.RESOLVING_POSTER
                            ) {
                                current.copy(posterResolutionState = PosterResolutionState.NO_CUSTOM_POSTER)
                            } else {
                                current
                            }
                        }
                    }
                }
                .collect { poster ->
                    if (currentLookupKey == pair && lookupGeneration == generation) {
                        posterTimeoutJob?.cancel()
                        val validPoster = poster?.takeIf { isPosterRenderable(it) }
                        val nextState = when {
                            poster == null -> PosterResolutionState.NO_CUSTOM_POSTER
                            validPoster != null -> PosterResolutionState.POSTER_AVAILABLE
                            else -> PosterResolutionState.POSTER_FAILED
                        }
                        _uiState.update {
                            it.copy(
                                resolvedPoster = validPoster,
                                posterResolutionState = nextState
                            )
                        }
                    }
                }
        }
    }

    private fun isPosterRenderable(poster: ContactPoster): Boolean {
        val fastCache = posterRepository as? PosterFastCache
        if (fastCache != null) return fastCache.isPosterRenderable(poster)
        val bg = poster.background
        return if (bg is PosterBackground.Photo) {
            val f = File(bg.localFilePath)
            f.exists() && f.isFile && f.length() > 0L
        } else true
    }

    private suspend fun resolveSpamNoticeForCall(callId: String, number: String): CallSpamDisplayInfo? {
        val fg = _uiState.value.sessionState.calls.firstOrNull { it.id == callId }
        val cached = callScreeningCache?.peekLatestDecision(number)
        val decision = when {
            cached != null -> cached
            fg != null && !fg.isIncoming && callScreeningEngine != null ->
                callScreeningEngine.evaluateOutgoingCallerInfo(number)
            callScreeningEngine != null ->
                callScreeningEngine.evaluate(ScreeningRequest(rawNumber = number, isOutgoing = fg?.isIncoming == false))
            else -> null
        } ?: return null

        return when (decision.classification) {
            SpamClassification.HIGH_CONFIDENCE_SPAM,
            SpamClassification.SUSPECTED_SCAM,
            SpamClassification.MANUALLY_BLOCKED -> CallSpamDisplayInfo(
                label = decision.classification.label,
                detail = decision.category ?: decision.reason.title,
                severity = CallSpamSeverity.HIGH_CONFIDENCE_SPAM
            )
            SpamClassification.SUSPECTED_SPAM -> CallSpamDisplayInfo(
                label = decision.classification.label,
                detail = decision.category ?: decision.reason.title,
                severity = CallSpamSeverity.SUSPECTED_SPAM
            )
            SpamClassification.TRUSTED,
            SpamClassification.VERIFIED_BUSINESS -> CallSpamDisplayInfo(
                label = decision.classification.label,
                detail = decision.category,
                severity = CallSpamSeverity.TRUSTED
            )
            else -> null
        }
    }

    private fun enrichSnapshot(call: CallSnapshot?): CallSnapshot? {
        if (call == null) return null
        val idPair = cachedIdentity
        val identity = if (idPair != null && idPair.first == call.id) idPair.second else null
        return if (identity != null && call.number.isNotBlank()) {
            call.copy(
                displayName = identity.displayName,
                isSavedContact = true,
                networkCallerId = null,
                numberLabel = identity.numberLabel ?: call.numberLabel,
                contactId = identity.contactId ?: call.contactId,
                contactLookupKey = identity.lookupKey ?: call.contactLookupKey,
                contactLookupUri = identity.lookupUri ?: call.contactLookupUri
            )
        } else {
            call
        }
    }

    private fun enrichTerminated(terminated: CallSnapshot): CallSnapshot {
        val tracked = lastTrackedCallSnapshot
        return if (tracked != null && tracked.id == terminated.id && tracked.isSavedContact && !terminated.isSavedContact) {
            terminated.copy(
                displayName = tracked.displayName,
                isSavedContact = true,
                networkCallerId = null,
                numberLabel = tracked.numberLabel ?: terminated.numberLabel,
                contactId = tracked.contactId ?: terminated.contactId,
                contactLookupKey = tracked.contactLookupKey ?: terminated.contactLookupKey,
                contactLookupUri = tracked.contactLookupUri ?: terminated.contactLookupUri
            )
        } else {
            terminated
        }
    }

    private fun resolveStateFor(call: CallSnapshot, currentState: ContactResolutionState): ContactResolutionState {
        val cachedForCall = cachedResolutionState?.takeIf { it.first == call.id }?.second
        if (cachedForCall != null) return cachedForCall
        val norm = PhoneNumberNormalizer.normalize(call.number)
        if (norm.isPrivateOrWithheld || call.number.isBlank()) return ContactResolutionState.PRIVATE_OR_UNAVAILABLE
        if (call.isSavedContact) return ContactResolutionState.SAVED_CONTACT
        return currentState
    }

    private fun buildCompletedSnapshot(
        call: CallSnapshot,
        durationSeconds: Long,
        resolutionState: ContactResolutionState,
        identity: ResolvedContactIdentity?,
        photoUri: String?
    ): CompletedCallSnapshot {
        val norm = PhoneNumberNormalizer.normalize(call.number)
        return CompletedCallSnapshot(
            callId = call.id,
            number = call.number,
            normalizedIdentityKey = norm.canonicalKey,
            displayName = identity?.displayName ?: call.displayName,
            contactId = identity?.contactId ?: call.contactId,
            lookupKey = identity?.lookupKey ?: call.contactLookupKey,
            lookupUri = identity?.lookupUri ?: call.contactLookupUri,
            photoUri = identity?.photoUri ?: photoUri,
            contactResolutionState = resolutionState,
            isIncoming = call.isIncoming,
            simAccount = call.simAccount,
            finalDurationSeconds = durationSeconds,
            disconnectCauseCode = call.disconnectCauseCode,
            postCallStatusLabel = call.disconnectReason?.takeIf { it.isNotBlank() } ?: "Call ended"
        )
    }

    private fun schedulePostCallAutoDismiss(callId: String) {
        if (callId in cancelledOrDismissedPostCallIds) return
        if (activeAutoDismissCallId == callId && postCallAutoDismissJob?.isActive == true) return

        val nowElapsed = elapsedRealtimeProvider()
        val remainingMs = if (activeAutoDismissCallId == callId && postCallDeadlineElapsedMs > 0L) {
            (postCallDeadlineElapsedMs - nowElapsed).coerceAtLeast(0L)
        } else {
            activeAutoDismissCallId = callId
            if (nowElapsed > 0L) {
                postCallDeadlineElapsedMs = nowElapsed + postCallAutoDismissDelayMs
            } else {
                postCallDeadlineElapsedMs = 0L
            }
            postCallAutoDismissDelayMs
        }

        postCallAutoDismissJob?.cancel()
        postCallAutoDismissJob = viewModelScope.launch {
            delay(remainingMs)
            val snapshot = _uiState.value
            val hasLiveCall = snapshot.sessionState.calls.any { !it.state.isTerminated }
            if (!hasLiveCall &&
                snapshot.postCallSnapshot?.id == callId &&
                callId !in cancelledOrDismissedPostCallIds
            ) {
                cancelledOrDismissedPostCallIds.add(callId)
                _uiState.update { it.copy(postCallDismissCallId = callId) }
            }
        }
    }

    private fun cancelPostCallAutoDismiss(
        markCallCancelled: String? = null,
        clearDismissedSignal: Boolean = false
    ) {
        if (markCallCancelled != null) {
            cancelledOrDismissedPostCallIds.add(markCallCancelled)
        }
        postCallAutoDismissJob?.cancel()
        postCallAutoDismissJob = null
        activeAutoDismissCallId = null
        postCallDeadlineElapsedMs = 0L
        if (clearDismissedSignal && _uiState.value.postCallDismissCallId != null) {
            _uiState.update { it.copy(postCallDismissCallId = null) }
        }
    }

    fun onIntent(intent: CallUiIntent) {
        when (intent) {
            is CallUiIntent.Answer -> {
                actionDispatcher.dispatch(CallAction.AnswerCall(intent.callId))
            }
            is CallUiIntent.Decline -> {
                actionDispatcher.dispatch(CallAction.RejectCall(intent.callId))
            }
            is CallUiIntent.SendToVoicemail -> {
                actionDispatcher.dispatch(CallAction.RejectCall(intent.callId, null))
            }
            is CallUiIntent.RejectWithMessage -> {
                actionDispatcher.dispatch(CallAction.RejectCall(intent.callId, intent.message))
            }
            is CallUiIntent.EndCall -> {
                val fg = _uiState.value.activeCall
                if (fg != null && fg.id == intent.callId && (fg.state == CallState.ACTIVE || fg.state == CallState.ON_HOLD)) {
                    val dur = fg.getDurationSeconds()
                    _uiState.update { it.copy(frozenDurationSeconds = dur.takeIf { d -> d > 0L } ?: it.frozenDurationSeconds) }
                }
                actionDispatcher.dispatch(CallAction.DisconnectCall(intent.callId))
            }
            is CallUiIntent.ToggleMute -> {
                val currentMuted = _uiState.value.sessionState.isMuted
                actionDispatcher.dispatch(CallAction.SetMuted(!currentMuted))
            }
            is CallUiIntent.ToggleHold -> {
                val target = _uiState.value.sessionState.calls.firstOrNull { it.id == intent.callId }
                    ?: _uiState.value.activeCall
                if (target?.state == CallState.ON_HOLD) {
                    actionDispatcher.dispatch(CallAction.UnholdCall(intent.callId))
                } else {
                    actionDispatcher.dispatch(CallAction.HoldCall(intent.callId))
                }
            }
            is CallUiIntent.SelectAudioRoute -> {
                actionDispatcher.dispatch(CallAction.SelectAudioRoute(intent.route, intent.endpointId))
            }
            is CallUiIntent.SwapCalls -> {
                actionDispatcher.dispatch(CallAction.SwapCalls)
            }
            is CallUiIntent.MergeCalls -> {
                actionDispatcher.dispatch(CallAction.MergeCalls)
            }
            is CallUiIntent.SeparateFromConference -> {
                actionDispatcher.dispatch(CallAction.SeparateFromConference(intent.callId))
            }
            is CallUiIntent.DisconnectConferenceChild -> {
                actionDispatcher.dispatch(CallAction.DisconnectConferenceChild(intent.callId))
            }
            is CallUiIntent.UpgradeToVideo -> {
                actionDispatcher.dispatch(CallAction.UpgradeToVideo(intent.callId))
            }
            is CallUiIntent.PlayDtmf -> {
                actionDispatcher.dispatch(CallAction.PlayDtmf(intent.callId, intent.digit))
            }
            is CallUiIntent.StopDtmf -> {
                actionDispatcher.dispatch(CallAction.StopDtmf(intent.callId))
            }
            is CallUiIntent.SelectAccount -> {
                val result = actionDispatcher.dispatch(
                    CallAction.SelectPhoneAccount(intent.callId, intent.account, intent.setAsDefault)
                )
                if (result is CallActionResult.Dispatched && intent.setAsDefault) {
                    viewModelScope.launch { settingsRepository.setDefaultSimId(intent.account.id) }
                }
            }
            is CallUiIntent.SaveNote -> {
                if (intent.number.isNotBlank()) {
                    callExtrasRepository.saveNote(intent.number, intent.displayName, intent.noteText)
                }
            }
            is CallUiIntent.BlockCaller -> {
                if (intent.number.isNotBlank()) {
                    viewModelScope.launch {
                        spamShieldRepository.blockNumber(intent.number, "Blocked in call")
                    }
                }
            }
            is CallUiIntent.ScheduleReminder -> {
                if (intent.number.isNotBlank()) {
                    viewModelScope.launch {
                        reminderRepository.scheduleReminder(
                            number = intent.number,
                            contactName = intent.displayName.ifBlank { null },
                            delayMinutes = intent.delayMinutes,
                            note = intent.note
                        )
                    }
                }
            }
            is CallUiIntent.CallBack -> {
                if (intent.number.isNotBlank()) {
                    val activePostCallId = _uiState.value.postCallSnapshot?.id
                    cancelPostCallAutoDismiss(markCallCancelled = activePostCallId, clearDismissedSignal = true)
                    callRegistry.clearLastTerminatedCall()
                    lastTrackedCallSnapshot = null
                    _uiState.update {
                        it.copy(
                            postCallSnapshot = null,
                            completedCallSnapshot = null,
                            frozenDurationSeconds = null,
                            postCallDismissCallId = null
                        )
                    }
                    val result = actionDispatcher.dispatch(CallAction.PlaceCall(number = intent.number))
                    if (result is CallActionResult.Rejected) {
                        telecomController.openSystemDialer(intent.number)
                    }
                }
            }
            is CallUiIntent.DismissError -> {
                errorDismissJob?.cancel()
                _uiState.update { it.copy(activeError = null) }
            }
            is CallUiIntent.ClearPostCall -> {
                val activePostCallId = _uiState.value.postCallSnapshot?.id
                cancelPostCallAutoDismiss(markCallCancelled = activePostCallId, clearDismissedSignal = true)
                callRegistry.clearLastTerminatedCall()
                lastTrackedCallSnapshot = null
                _uiState.update {
                    it.copy(
                        postCallSnapshot = null,
                        completedCallSnapshot = null,
                        frozenDurationSeconds = null,
                        postCallDismissCallId = null
                    )
                }
            }
            is CallUiIntent.NotifyPostCallVisible -> {
                if (intent.isAutoDismissEligible) {
                    schedulePostCallAutoDismiss(intent.callId)
                } else {
                    cancelPostCallAutoDismiss(markCallCancelled = intent.callId)
                }
            }
            is CallUiIntent.PostCallUserInteraction -> {
                cancelPostCallAutoDismiss(markCallCancelled = intent.callId)
            }
            is CallUiIntent.PosterRenderFailed -> {
                if (currentLookupKey?.first == intent.callId || _uiState.value.postCallSnapshot?.id == intent.callId) {
                    posterTimeoutJob?.cancel()
                    _uiState.update {
                        it.copy(
                            resolvedPoster = null,
                            posterResolutionState = PosterResolutionState.POSTER_FAILED
                        )
                    }
                }
            }
        }
    }

    fun prepareForNewIncomingCallIntent(callId: String) {
        val currentLive = _uiState.value.sessionState.calls.any { it.id == callId && !it.state.isTerminated }
        if (!currentLive && _uiState.value.postCallSnapshot?.id != callId) {
            cancelPostCallAutoDismiss(clearDismissedSignal = true)
            callRegistry.clearLastTerminatedCall()
            _uiState.update {
                it.copy(
                    postCallSnapshot = null,
                    completedCallSnapshot = null,
                    frozenDurationSeconds = null,
                    postCallDismissCallId = null
                )
            }
        }
        diagnostics.record("UI_INTENT", callId, "CallActivity prepared for callId (live=$currentLive)")
    }

    override fun onCleared() {
        cancelPostCallAutoDismiss()
        super.onCleared()
    }

    private fun showError(error: CallOperationError) {
        errorDismissJob?.cancel()
        _uiState.update { it.copy(activeError = error) }
        errorDismissJob = viewModelScope.launch {
            delay(4_000L)
            _uiState.update { current ->
                if (current.activeError == error) current.copy(activeError = null) else current
            }
        }
    }

    class Factory(private val app: AuraApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CallViewModel(
                callRegistry = app.callRegistry,
                telecomController = app.telecomController,
                actionDispatcher = app.callActionDispatcher,
                callNotificationManager = app.callNotificationManager,
                contactsRepository = app.contactsRepository,
                posterRepository = app.posterRepository,
                settingsRepository = app.settingsRepository,
                callExtrasRepository = app.callExtrasRepository,
                reminderRepository = app.reminderRepository,
                spamShieldRepository = app.spamShieldRepository,
                diagnostics = app.callingDiagnostics,
                callScreeningEngine = app.callScreeningEngine,
                callScreeningCache = app.callScreeningCache
            ) as T
        }
    }
}
