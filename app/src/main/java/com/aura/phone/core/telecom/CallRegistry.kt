package com.aura.phone.core.telecom

import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import android.util.Log
import com.aura.phone.core.model.AudioEndpointInfo
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallCapabilities
import com.aura.phone.core.model.CallSessionState
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.model.ConferenceParticipant
import com.aura.phone.core.model.SimAccount
import com.aura.phone.core.model.safeElapsedRealtimeMillis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/**
 * Thread-safe authoritative registry mapping native Android Telecom [Call] objects to stable session IDs.
 * Serializes state updates, preserves monotonic timing & post-call summaries across rapid removals,
 * and publishes immutable [CallSessionState] via StateFlow.
 */
class CallRegistry(
    private val accountLabel: (android.telecom.PhoneAccountHandle) -> String? = { null },
    private val bluetoothNameResolver: (android.bluetooth.BluetoothDevice?) -> String? = { null },
    private val elapsedRealtimeProvider: () -> Long = { safeElapsedRealtimeMillis() },
    private val wallClockProvider: () -> Long = { System.currentTimeMillis() },
    private val diagnostics: CallingDiagnostics? = null
) {

    companion object {
        private const val TAG = "AuraCallRegistry"
        private val KNOWN_INTERNAL_DISCONNECT_TOKENS = setOf(
            "LOCAL",
            "REMOTE",
            "NORMAL",
            "CANCELED",
            "CANCELLED",
            "MISSED",
            "REJECTED",
            "BUSY",
            "ERROR",
            "RESTRICTED",
            "UNKNOWN",
            "OTHER",
            "UNOBTAINABLE_NUMBER",
            "CONNECTION_MANAGER_NOT_SUPPORTED",
            "ANSWERED_ELSEWHERE",
            "CALL_PULLED"
        )

        internal fun readCallState(call: Call): Int {
            return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                runCatching { call.details?.state }.getOrNull()
                    ?: @Suppress("DEPRECATION") call.state
            } else {
                @Suppress("DEPRECATION") call.state
            }
        }
    }

    private data class ContactOverride(
        val normalizedNumber: String,
        val savedName: String?,
        val isSavedContact: Boolean,
        val numberLabel: String?,
        val contactId: Long? = null,
        val lookupKey: String? = null,
        val lookupUri: String? = null
    )

    private val lock = Any()
    private val callToIdMap = LinkedHashMap<Call, String>()
    private val idToCallMap = LinkedHashMap<String, Call>()
    private val callCallbacks = LinkedHashMap<Call, Call.Callback>()
    private val lastObservedTelecomState = HashMap<Call, Int>()
    private val callbackReportedState = HashMap<Call, Int>()
    private val callElapsedConnectAnchors = HashMap<String, Long>()
    private val callFinalDurations = HashMap<String, Long>()
    private val resolvedContactOverrides = HashMap<String, ContactOverride>()
    private val lastSnapshotsById = HashMap<String, CallSnapshot>()
    private val sessionListeners = java.util.concurrent.CopyOnWriteArrayList<(CallSessionState) -> Unit>()

    private val _sessionState = MutableStateFlow(CallSessionState())
    val sessionState: StateFlow<CallSessionState> = _sessionState.asStateFlow()

    fun addSessionListener(listener: (CallSessionState) -> Unit): () -> Unit {
        sessionListeners.add(listener)
        return { sessionListeners.remove(listener) }
    }

    private fun notifySessionListeners(snapshot: CallSessionState) {
        sessionListeners.forEach { listener ->
            try {
                listener(snapshot)
            } catch (e: Throwable) {
                Log.w(TAG, "Error in CallRegistry session listener", e)
            }
        }
    }

    fun getCall(callId: String): Call? = synchronized(lock) { idToCallMap[callId] }

    fun getCallId(call: Call): String? = synchronized(lock) { callToIdMap[call] }

    fun setServiceBound(bound: Boolean) {
        val snapshot = synchronized(lock) {
            _sessionState.update { it.copy(isServiceBound = bound) }
            diagnostics?.record("SERVICE", null, "InCallService bound=$bound")
            _sessionState.value
        }
        notifySessionListeners(snapshot)
    }

    fun setCanAddCall(canAddCall: Boolean) {
        val snapshot = synchronized(lock) {
            if (_sessionState.value.canAddCall == canAddCall) return
            _sessionState.update { it.copy(canAddCall = canAddCall) }
            diagnostics?.record("CAN_ADD_CALL", null, "canAddCall=$canAddCall")
            _sessionState.value
        }
        notifySessionListeners(snapshot)
    }

    fun clearLastTerminatedCall() {
        val snapshot = synchronized(lock) {
            _sessionState.update { it.copy(lastTerminatedCall = null) }
            _sessionState.value
        }
        notifySessionListeners(snapshot)
    }

    fun registerCall(call: Call): String {
        val (id, snapshot) = synchronized(lock) {
            val regId = registerCallInternal(call)
            updateCallStateInternal()
            regId to _sessionState.value
        }
        notifySessionListeners(snapshot)
        return id
    }

    private fun registerCallInternal(call: Call): String {
        val existingId = callToIdMap[call]
        if (existingId != null) {
            return existingId
        }

        val newId = UUID.randomUUID().toString()
        callToIdMap[call] = newId
        idToCallMap[newId] = call
        val initialState = runCatching { readCallState(call) }.getOrDefault(0)
        lastObservedTelecomState[call] = initialState

        val callback = object : Call.Callback() {
            override fun onStateChanged(c: Call, state: Int) {
                val emitted = synchronized(lock) {
                    val prev = callbackReportedState.put(c, state) ?: lastObservedTelecomState[c]
                    diagnostics?.record("CB_STATE", newId, "onStateChanged $prev -> $state (call.state=${runCatching { readCallState(c) }.getOrDefault(-1)})")
                    updateCallStateInternal()
                    _sessionState.value
                }
                notifySessionListeners(emitted)
            }

            override fun onDetailsChanged(c: Call, details: Call.Details) {
                val emitted = synchronized(lock) {
                    diagnostics?.record(
                        "CB_DETAILS",
                        newId,
                        "onDetailsChanged state=${runCatching { readCallState(c) }.getOrDefault(-1)} canHold=${details.can(Call.Details.CAPABILITY_HOLD)} canMute=${details.can(Call.Details.CAPABILITY_MUTE)}"
                    )
                    updateCallStateInternal()
                    _sessionState.value
                }
                notifySessionListeners(emitted)
            }

            override fun onConferenceableCallsChanged(c: Call, conferenceableCalls: MutableList<Call>?) {
                val emitted = synchronized(lock) {
                    diagnostics?.record("CB_CONF", newId, "onConferenceableCallsChanged count=${conferenceableCalls?.size ?: 0}")
                    updateCallStateInternal()
                    _sessionState.value
                }
                notifySessionListeners(emitted)
            }

            override fun onParentChanged(c: Call, parent: Call?) {
                val emitted = synchronized(lock) {
                    diagnostics?.record("CB_PARENT", newId, "onParentChanged hasParent=${parent != null}")
                    updateCallStateInternal()
                    _sessionState.value
                }
                notifySessionListeners(emitted)
            }

            override fun onChildrenChanged(c: Call, children: MutableList<Call>?) {
                val emitted = synchronized(lock) {
                    diagnostics?.record("CB_CHILDREN", newId, "onChildrenChanged count=${children?.size ?: 0}")
                    updateCallStateInternal()
                    _sessionState.value
                }
                notifySessionListeners(emitted)
            }

            override fun onCallDestroyed(c: Call) {
                diagnostics?.record("CB_DESTROY", newId, "onCallDestroyed")
                unregisterCall(c)
            }
        }

        callCallbacks[call] = callback
        registerCallbackSafely(call, callback)
        diagnostics?.record("REG_CALL", newId, "Registered call initialState=$initialState")
        return newId
    }

    private fun registerCallbackSafely(call: Call, callback: Call.Callback) {
        val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
        if (mainLooper != null) {
            try {
                call.registerCallback(callback, Handler(mainLooper))
                return
            } catch (_: Throwable) {
                // Fallback for environments where Handler construction is mocked/unavailable
            }
        }
        call.registerCallback(callback)
    }

    fun reconcileCalls(liveCalls: List<Call>) {
        val snapshot = synchronized(lock) {
            val liveSet = LinkedHashSet<Call>(liveCalls)
            val staleCalls = callToIdMap.keys.filter { it !in liveSet }
            staleCalls.forEach { stale ->
                diagnostics?.record("RECONCILE", callToIdMap[stale], "Pruning stale call missing from InCallService.calls")
                unregisterCallInternal(stale)
            }
            liveCalls.forEach { call ->
                if (!callToIdMap.containsKey(call)) {
                    diagnostics?.record("RECONCILE", null, "Recovering un-tracked call from InCallService.calls")
                    registerCallInternal(call)
                }
            }
            updateCallStateInternal()
            _sessionState.value
        }
        notifySessionListeners(snapshot)
    }

    fun unregisterCall(call: Call) {
        val snapshot = synchronized(lock) {
            unregisterCallInternal(call)
            updateCallStateInternal()
            _sessionState.value
        }
        notifySessionListeners(snapshot)
    }

    private fun unregisterCallInternal(call: Call) {
        val id = callToIdMap.remove(call)
        if (id != null) {
            val finalSnapshot = buildFinalSnapshotBeforeRemoval(id, call)
            idToCallMap.remove(id)
            lastObservedTelecomState.remove(call)
            callbackReportedState.remove(call)
            callElapsedConnectAnchors.remove(id)
            callFinalDurations.remove(id)
            resolvedContactOverrides.remove(id)
            lastSnapshotsById.remove(id)

            val callback = callCallbacks.remove(call)
            if (callback != null) {
                try {
                    call.unregisterCallback(callback)
                } catch (e: Exception) {
                    Log.w(TAG, "Error unregistering callback for call $id", e)
                }
            }

            if (finalSnapshot != null && callToIdMap.isEmpty()) {
                _sessionState.update { it.copy(lastTerminatedCall = finalSnapshot) }
            }
            diagnostics?.record(
                "UNREG_CALL",
                id,
                "Unregistered call finalDuration=${finalSnapshot?.finalDurationSeconds ?: 0}s cause=${finalSnapshot?.disconnectReason ?: "none"}"
            )
        }
    }

    private fun buildFinalSnapshotBeforeRemoval(id: String, call: Call): CallSnapshot? {
        val previous = lastSnapshotsById[id]
        val details = runCatching { call.details }.getOrNull()
        val disconnectCause = details?.disconnectCause
        val reason = if (disconnectCause != null) {
            mapDisconnectCause(disconnectCause)
        } else {
            previous?.disconnectReason
        }
        val duration = captureFinalDurationLocked(id, previous?.connectTimeMillis ?: details?.connectTimeMillis ?: 0L)
        if (previous != null) {
            return previous.copy(
                state = CallState.DISCONNECTED,
                disconnectReason = reason ?: previous.disconnectReason ?: "Call ended",
                disconnectCauseCode = disconnectCause?.code ?: previous.disconnectCauseCode,
                finalDurationSeconds = duration ?: previous.finalDurationSeconds
            )
        }
        val mapped = runCatching { mapToSnapshot(id, call, 0) }.getOrNull() ?: return null
        return mapped.copy(
            state = CallState.DISCONNECTED,
            disconnectReason = reason ?: mapped.disconnectReason ?: "Call ended",
            disconnectCauseCode = disconnectCause?.code ?: mapped.disconnectCauseCode,
            finalDurationSeconds = duration ?: mapped.finalDurationSeconds
        )
    }

    private fun captureFinalDurationLocked(id: String, connectTimeMillis: Long): Long? {
        callFinalDurations[id]?.let { return it }
        val anchor = callElapsedConnectAnchors[id]
        val nowElapsed = elapsedRealtimeProvider()
        val duration = when {
            anchor != null && anchor > 0L && nowElapsed > 0L ->
                ((nowElapsed - anchor) / 1000L).coerceAtLeast(0L)
            connectTimeMillis > 0L ->
                ((wallClockProvider() - connectTimeMillis) / 1000L).coerceAtLeast(0L)
            else -> null
        }
        if (duration != null) {
            callFinalDurations[id] = duration
        }
        return duration
    }

    fun updateAudioState(audioState: CallAudioState?) {
        if (audioState == null) return
        val snapshot = synchronized(lock) {
            val currentRoute = AudioRoute.fromTelecomRoute(audioState.route)
            val available = mutableSetOf<AudioRoute>()
            val mask = audioState.supportedRouteMask
            if ((mask and CallAudioState.ROUTE_EARPIECE) != 0) available.add(AudioRoute.EARPIECE)
            if ((mask and CallAudioState.ROUTE_SPEAKER) != 0) available.add(AudioRoute.SPEAKER)
            if ((mask and CallAudioState.ROUTE_BLUETOOTH) != 0) available.add(AudioRoute.BLUETOOTH)
            if ((mask and CallAudioState.ROUTE_WIRED_HEADSET) != 0) available.add(AudioRoute.HEADSET)
            if ((mask and 0x00000010) != 0) available.add(AudioRoute.STREAMING)

            val btName = try {
                @Suppress("DEPRECATION")
                bluetoothNameResolver(audioState.activeBluetoothDevice)
                    ?: bluetoothNameResolver(audioState.supportedBluetoothDevices.firstOrNull())
            } catch (_: SecurityException) {
                null
            } catch (_: Throwable) {
                null
            }

            _sessionState.update { current ->
                current.copy(
                    isMuted = audioState.isMuted,
                    audioRoute = currentRoute,
                    availableAudioRoutes = available,
                    bluetoothDeviceName = btName ?: current.availableEndpoints.firstOrNull {
                        it.route == AudioRoute.BLUETOOTH && it.isActive
                    }?.name
                )
            }
            diagnostics?.record("AUDIO", null, "AudioState route=$currentRoute muted=${audioState.isMuted} avail=$available")
            _sessionState.value
        }
        notifySessionListeners(snapshot)
    }

    fun updateCallEndpoint(endpoint: AudioEndpointInfo) {
        val snapshot = synchronized(lock) {
            _sessionState.update { current ->
                val updatedList = if (current.availableEndpoints.any { it.id == endpoint.id }) {
                    current.availableEndpoints.map { it.copy(isActive = it.id == endpoint.id) }
                } else {
                    current.availableEndpoints
                }
                val btName = if (endpoint.route == AudioRoute.BLUETOOTH) endpoint.name else current.bluetoothDeviceName
                current.copy(
                    audioRoute = endpoint.route,
                    activeEndpointId = endpoint.id,
                    availableEndpoints = updatedList,
                    bluetoothDeviceName = btName
                )
            }
            diagnostics?.record("ENDPOINT", null, "Active endpoint=${endpoint.route} (${endpoint.id})")
            _sessionState.value
        }
        notifySessionListeners(snapshot)
    }

    fun updateAvailableEndpoints(endpoints: List<AudioEndpointInfo>) {
        val snapshot = synchronized(lock) {
            val routes = endpoints.mapTo(LinkedHashSet()) { it.route }
            val activeEndpoint = endpoints.firstOrNull { it.isActive }
            val btName = endpoints.firstOrNull { it.route == AudioRoute.BLUETOOTH && it.isActive }?.name
                ?: endpoints.firstOrNull { it.route == AudioRoute.BLUETOOTH }?.name
            _sessionState.update { current ->
                val resolvedActive = activeEndpoint
                    ?: current.activeEndpointId?.let { id -> endpoints.firstOrNull { it.id == id } }
                current.copy(
                    availableEndpoints = endpoints,
                    availableAudioRoutes = if (routes.isNotEmpty()) routes else current.availableAudioRoutes,
                    audioRoute = resolvedActive?.route ?: current.audioRoute,
                    activeEndpointId = resolvedActive?.id ?: current.activeEndpointId,
                    bluetoothDeviceName = btName
                )
            }
            diagnostics?.record("ENDPOINTS", null, "Available endpoints=${endpoints.map { it.route }}")
            _sessionState.value
        }
        notifySessionListeners(snapshot)
    }

    fun updateMuteState(muted: Boolean) {
        val snapshot = synchronized(lock) {
            _sessionState.update { it.copy(isMuted = muted) }
            diagnostics?.record("MUTE", null, "onMuteStateChanged muted=$muted")
            _sessionState.value
        }
        notifySessionListeners(snapshot)
    }

    fun clearAll() {
        val snapshot = synchronized(lock) {
            for ((call, callback) in callCallbacks) {
                try {
                    call.unregisterCallback(callback)
                } catch (e: Exception) {
                    Log.w(TAG, "Error during clearAll unregister", e)
                }
            }
            callToIdMap.clear()
            idToCallMap.clear()
            callCallbacks.clear()
            lastObservedTelecomState.clear()
            callbackReportedState.clear()
            callElapsedConnectAnchors.clear()
            callFinalDurations.clear()
            resolvedContactOverrides.clear()
            lastSnapshotsById.clear()
            _sessionState.value = CallSessionState()
            diagnostics?.record("CLEAR_ALL", null, "CallRegistry cleared")
            _sessionState.value
        }
        notifySessionListeners(snapshot)
    }

    fun updateCallerIdentity(
        callId: String,
        number: String,
        savedContactName: String?,
        isSavedContact: Boolean,
        numberLabel: String? = null,
        contactId: Long? = null,
        lookupKey: String? = null,
        lookupUri: String? = null
    ) {
        val snapshot = synchronized(lock) {
            if (!idToCallMap.containsKey(callId)) return
            resolvedContactOverrides[callId] = ContactOverride(
                normalizedNumber = PhoneNumberSanitizer.sanitizePhoneNumber(number),
                savedName = savedContactName?.let(::sanitizeCallerString)?.takeIf { it.isNotBlank() },
                isSavedContact = isSavedContact,
                numberLabel = numberLabel?.let(::sanitizeCallerString)?.takeIf { it.isNotBlank() },
                contactId = contactId,
                lookupKey = lookupKey?.takeIf { it.isNotBlank() },
                lookupUri = lookupUri?.takeIf { it.isNotBlank() }
            )
            updateCallStateInternal()
            _sessionState.value
        }
        notifySessionListeners(snapshot)
    }

    fun updateCallState() {
        val snapshot = synchronized(lock) {
            updateCallStateInternal()
            _sessionState.value
        }
        notifySessionListeners(snapshot)
    }

    private fun updateCallStateInternal() {
        val snapshots = mutableListOf<CallSnapshot>()
        val topLevelCalls = callToIdMap.entries.filter { (call, _) ->
            val parent = runCatching { call.parent }.getOrNull()
            parent == null || !callToIdMap.containsKey(parent)
        }
        val swappableTopLevelCount = topLevelCalls.count { (call, _) ->
            val mapped = mapTelecomState(resolveEffectiveTelecomState(call))
            mapped == CallState.ACTIVE || mapped == CallState.ON_HOLD
        }

        for ((call, id) in topLevelCalls) {
            val snapshot = mapToSnapshot(id, call, swappableTopLevelCount)
            snapshots.add(snapshot)
            lastSnapshotsById[id] = snapshot
        }

        // Prioritize foreground call deterministically:
        // RINGING_INCOMING (call waiting) > ACTIVE > DIALING > CONNECTING > ON_HOLD > terminated
        // Wait: keep existing Batch11 prioritization order for live calls (RINGING > DIALING > CONNECTING > ACTIVE > ON_HOLD)
        val statePriority = { state: CallState ->
            when (state) {
                CallState.RINGING_INCOMING -> 0
                CallState.DIALING -> 1
                CallState.CONNECTING -> 2
                CallState.ACTIVE -> 3
                CallState.ON_HOLD -> 4
                CallState.DISCONNECTING -> 5
                CallState.DISCONNECTED -> 6
            }
        }
        val prioritizedSnapshot = snapshots.filter { !it.state.isTerminated }.minByOrNull { statePriority(it.state) }
            ?: snapshots.firstOrNull()

        val hasAnyLiveCall = snapshots.any { !it.state.isTerminated }
        val latestTerminated = snapshots.firstOrNull { it.state == CallState.DISCONNECTED }

        _sessionState.update { current ->
            current.copy(
                calls = snapshots,
                activeCallId = prioritizedSnapshot?.id,
                lastTerminatedCall = when {
                    hasAnyLiveCall -> null
                    latestTerminated != null -> latestTerminated
                    else -> current.lastTerminatedCall
                }
            )
        }
    }

    private fun resolveEffectiveTelecomState(call: Call): Int {
        val directState = runCatching { readCallState(call) }.getOrDefault(0)
        val prevObserved = lastObservedTelecomState[call]
        val cbState = callbackReportedState[call]
        val effective = when {
            prevObserved != null && directState != prevObserved -> directState
            cbState != null -> cbState
            else -> directState
        }
        lastObservedTelecomState[call] = effective
        return effective
    }

    private fun mapToSnapshot(id: String, call: Call, swappableTopLevelCount: Int): CallSnapshot {
        val details = runCatching { call.details }.getOrNull()
        val rawTelecomState = resolveEffectiveTelecomState(call)
        val state = mapTelecomState(rawTelecomState)
        val handle = details?.handle
        val presentation = details?.handlePresentation ?: TelecomManager.PRESENTATION_ALLOWED
        val rawNumber = if (presentation == TelecomManager.PRESENTATION_ALLOWED)
            sanitizeCallerString(handle?.schemeSpecificPart.orEmpty()) else ""
        val sanitizedKeyNumber = PhoneNumberSanitizer.sanitizePhoneNumber(rawNumber)
        val override = resolvedContactOverrides[id]?.takeIf {
            it.normalizedNumber.isEmpty() || it.normalizedNumber == sanitizedKeyNumber
        }
        val identityFields = resolveIdentityFields(
            details = details,
            rawNumber = rawNumber,
            presentation = presentation,
            override = override
        )
        val (displayName, isSavedContact, networkCallerId, resolvedLabel) = identityFields
        val isIncoming = details?.callDirection == Call.Details.DIRECTION_INCOMING ||
            state.isRinging || _sessionState.value.calls.any { it.id == id && it.isIncoming }
        val connectTime = details?.connectTimeMillis ?: 0L
        val elapsedConnectAnchor = if (state == CallState.ACTIVE || state == CallState.ON_HOLD) {
            callElapsedConnectAnchors.getOrPut(id) {
                val nowElapsed = elapsedRealtimeProvider()
                if (nowElapsed <= 0L) {
                    0L
                } else if (connectTime > 0L) {
                    val delta = (wallClockProvider() - connectTime).coerceAtLeast(0L)
                    (nowElapsed - delta).coerceAtLeast(1L)
                } else {
                    nowElapsed
                }
            }
        } else {
            callElapsedConnectAnchors[id] ?: 0L
        }

        val finalDuration = if (state.isTerminated) {
            captureFinalDurationLocked(id, connectTime)
        } else {
            null
        }

        val canHold = details?.can(Call.Details.CAPABILITY_HOLD) ?: false
        val canSupportHold = (details?.can(Call.Details.CAPABILITY_SUPPORT_HOLD) == true) || canHold
        val canMute = details?.can(Call.Details.CAPABILITY_MUTE) ?: false
        val canSwap = (details?.can(Call.Details.CAPABILITY_SWAP_CONFERENCE) == true) ||
            (canHold && swappableTopLevelCount > 1) ||
            (state == CallState.ON_HOLD && swappableTopLevelCount > 1)
        val canMerge = (details?.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) == true) ||
            (try { call.conferenceableCalls.isNotEmpty() } catch (_: Exception) { false })
        val supportsVideo = (details?.can(Call.Details.CAPABILITY_SUPPORTS_VT_LOCAL_TX) == true) &&
            (details.can(Call.Details.CAPABILITY_SUPPORTS_VT_REMOTE_RX) == true) &&
            (try { call.videoCall != null } catch (_: Exception) { false })
        val children = runCatching { call.children }.getOrNull().orEmpty()
        val childrenCount = children.size
        val isConference = (details?.hasProperty(Call.Details.PROPERTY_CONFERENCE) == true) || childrenCount > 0
        val canSeparate = details?.can(Call.Details.CAPABILITY_SEPARATE_FROM_CONFERENCE) == true
        val participants = children.map { child ->
            val childId = registerCallInternal(child)
            val childDetails = runCatching { child.details }.getOrNull()
            val childPres = childDetails?.handlePresentation ?: TelecomManager.PRESENTATION_ALLOWED
            val childNum = if (childPres == TelecomManager.PRESENTATION_ALLOWED) {
                sanitizeCallerString(childDetails?.handle?.schemeSpecificPart.orEmpty())
            } else ""
            val childOverride = resolvedContactOverrides[childId]
            val childIdentity = resolveIdentityFields(childDetails, childNum, childPres, childOverride)
            ConferenceParticipant(
                callId = childId,
                displayName = childIdentity.displayName,
                number = childNum,
                canSeparate = childDetails?.can(Call.Details.CAPABILITY_SEPARATE_FROM_CONFERENCE) == true,
                canDisconnect = true
            )
        }

        val simAccount = details?.accountHandle?.let { handleRef ->
            val rawId = handleRef.id ?: ""
            val resolvedLabelStr = accountLabel(handleRef)?.takeIf { it.isNotBlank() } ?: "Phone"
            SimAccount(
                id = rawId,
                label = resolvedLabelStr,
                slotIndex = -1,
                handle = handleRef
            )
        }

        val disconnectCauseObj = if (rawTelecomState == Call.STATE_DISCONNECTED) details?.disconnectCause else null
        val disconnectCause = if (rawTelecomState == Call.STATE_DISCONNECTED) {
            mapDisconnectCause(disconnectCauseObj)
        } else null

        return CallSnapshot(
            id = id,
            number = rawNumber,
            displayName = displayName,
            state = state,
            isIncoming = isIncoming,
            simAccount = simAccount,
            connectTimeMillis = connectTime,
            connectElapsedRealtimeMillis = elapsedConnectAnchor,
            capabilities = CallCapabilities(
                canHold = canHold,
                canMute = canMute,
                canSwap = canSwap,
                canMerge = canMerge,
                supportsVideo = supportsVideo,
                canSupportHold = canSupportHold,
                canSeparateFromConference = canSeparate
            ),
            needsAccountSelection = rawTelecomState == Call.STATE_SELECT_PHONE_ACCOUNT,
            disconnectReason = disconnectCause,
            numberLabel = resolvedLabel,
            isConference = isConference,
            isSavedContact = isSavedContact,
            networkCallerId = networkCallerId,
            telecomState = rawTelecomState,
            finalDurationSeconds = finalDuration,
            disconnectCauseCode = disconnectCauseObj?.code,
            childCallCount = childrenCount,
            conferenceParticipants = participants,
            contactId = identityFields.contactId,
            contactLookupKey = identityFields.lookupKey,
            contactLookupUri = identityFields.lookupUri
        )
    }

    private data class IdentityFields(
        val displayName: String,
        val isSavedContact: Boolean,
        val networkCallerId: String?,
        val numberLabel: String?,
        val contactId: Long? = null,
        val lookupKey: String? = null,
        val lookupUri: String? = null
    )

    private fun resolveIdentityFields(
        details: Call.Details?,
        rawNumber: String,
        presentation: Int,
        override: ContactOverride?
    ): IdentityFields {
        when (presentation) {
            TelecomManager.PRESENTATION_RESTRICTED ->
                return IdentityFields("Private Number", isSavedContact = false, networkCallerId = null, numberLabel = null)
            TelecomManager.PRESENTATION_PAYPHONE ->
                return IdentityFields("Payphone", isSavedContact = false, networkCallerId = null, numberLabel = null)
            TelecomManager.PRESENTATION_UNKNOWN ->
                return IdentityFields("Unknown Caller", isSavedContact = false, networkCallerId = null, numberLabel = null)
        }

        val cnap = extractNetworkCallerId(details, presentation)
        if (override != null) {
            return if (override.isSavedContact && (!override.savedName.isNullOrBlank() || override.contactId != null || !override.lookupKey.isNullOrBlank())) {
                IdentityFields(
                    displayName = override.savedName ?: rawNumber.ifBlank { "Saved Contact" },
                    isSavedContact = true,
                    networkCallerId = null,
                    numberLabel = override.numberLabel,
                    contactId = override.contactId,
                    lookupKey = override.lookupKey,
                    lookupUri = override.lookupUri
                )
            } else {
                IdentityFields(
                    displayName = cnap ?: rawNumber.ifBlank { "Unknown Caller" },
                    isSavedContact = false,
                    networkCallerId = cnap,
                    numberLabel = override.numberLabel
                )
            }
        }

        val contactDisplayName = if (android.os.Build.VERSION.SDK_INT >= 30) {
            details?.contactDisplayName?.let(::sanitizeCallerString)?.takeIf { it.isNotBlank() }
        } else null
        if (contactDisplayName != null) {
            return IdentityFields(
                displayName = contactDisplayName,
                isSavedContact = true,
                networkCallerId = null,
                numberLabel = null
            )
        }

        return IdentityFields(
            displayName = cnap ?: rawNumber.ifBlank { "Unknown Caller" },
            isSavedContact = false,
            networkCallerId = cnap,
            numberLabel = null
        )
    }

    private fun extractNetworkCallerId(details: Call.Details?, presentation: Int): String? {
        if (presentation != TelecomManager.PRESENTATION_ALLOWED) return null
        val callerDisplayName = details?.callerDisplayName ?: return null
        if (details.callerDisplayNamePresentation != TelecomManager.PRESENTATION_ALLOWED) return null
        return sanitizeCallerString(callerDisplayName).takeIf { it.isNotBlank() }
    }

    private fun sanitizeCallerString(input: String): String {
        return input
            .replace("\u0000", "")
            .replace("[\u0001-\u0008\u000B\u000C\u000E-\u001F]".toRegex(), "")
            .trim()
    }

    internal fun mapTelecomState(telecomState: Int): CallState {
        return when (telecomState) {
            Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING -> CallState.RINGING_INCOMING
            Call.STATE_DIALING, Call.STATE_SELECT_PHONE_ACCOUNT -> CallState.DIALING
            Call.STATE_CONNECTING,
            0 /* Call.STATE_NEW */,
            11 /* Call.STATE_PULLING_CALL */,
            12 /* Call.STATE_AUDIO_PROCESSING */ -> CallState.CONNECTING
            Call.STATE_ACTIVE -> CallState.ACTIVE
            Call.STATE_HOLDING -> CallState.ON_HOLD
            Call.STATE_DISCONNECTING -> CallState.DISCONNECTING
            Call.STATE_DISCONNECTED -> CallState.DISCONNECTED
            else -> CallState.CONNECTING
        }
    }

    /**
     * Map native Android Telecom DisconnectCause to user-facing localized status (EC-253, EC-226-EC-250).
     * Never exposes raw internal Telecom/telephony reason constants (e.g. "LOCAL", "REMOTE", "NORMAL").
     */
    internal fun mapDisconnectCause(cause: DisconnectCause?): String {
        if (cause == null) return "Call ended"
        val desc = cause.description?.toString()?.trim()?.takeIf {
            it.isNotBlank() && !isInternalDisconnectToken(it)
        }
        return mapDisconnectCode(cause.code, desc)
    }

    internal fun mapDisconnectCode(code: Int, customDescription: String? = null): String {
        val safeCustom = customDescription?.trim()?.takeIf {
            it.isNotBlank() && !isInternalDisconnectToken(it)
        }
        if (safeCustom != null) return safeCustom

        return when (code) {
            DisconnectCause.BUSY -> "Busy"
            DisconnectCause.REJECTED -> "Call declined"
            DisconnectCause.MISSED -> "Missed call"
            DisconnectCause.LOCAL -> "Call ended"
            DisconnectCause.REMOTE -> "Call ended"
            DisconnectCause.RESTRICTED -> "Call failed"
            DisconnectCause.CANCELED -> "Call cancelled"
            DisconnectCause.ERROR -> "Call failed"
            DisconnectCause.ANSWERED_ELSEWHERE -> "Answered elsewhere"
            DisconnectCause.CALL_PULLED -> "Transferred elsewhere"
            DisconnectCause.CONNECTION_MANAGER_NOT_SUPPORTED -> "Call failed"
            else -> "Call ended"
        }
    }

    private fun isInternalDisconnectToken(raw: String): Boolean {
        val upper = raw.trim().uppercase(java.util.Locale.ROOT)
        if (upper in KNOWN_INTERNAL_DISCONNECT_TOKENS) return true
        // Raw ALL_CAPS_CONSTANTS / SIP_486 / UNOBTAINABLE_NUMBER without natural spaces
        return !raw.contains(' ') && raw.all { it.isUpperCase() || it.isDigit() || it == '_' || it == '-' || it == '.' }
    }
}
