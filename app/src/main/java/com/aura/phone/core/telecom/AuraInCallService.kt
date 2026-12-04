package com.aura.phone.core.telecom

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import android.os.OutcomeReceiver
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.InCallService
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.aura.phone.AuraApplication
import com.aura.phone.core.model.AudioEndpointInfo
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.notification.CallNotificationManager
import com.aura.phone.core.notification.FloatingCallBubbleService
import com.aura.phone.core.notification.OngoingCallForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

internal enum class IncomingPresentationMode {
    FULL_SCREEN,
    HEADS_UP_POPUP
}

internal fun resolveIncomingPresentationMode(
    isDeviceLockedOrScreenOff: Boolean,
    isCallActivityVisible: Boolean,
    canShowIncomingNotifications: Boolean
): IncomingPresentationMode =
    if (isDeviceLockedOrScreenOff || isCallActivityVisible || !canShowIncomingNotifications) {
        IncomingPresentationMode.FULL_SCREEN
    } else {
        IncomingPresentationMode.HEADS_UP_POPUP
    }

internal object IncomingUiVisibility {
    private val _isCallActivityVisible = MutableStateFlow(false)
    val isCallActivityVisible: StateFlow<Boolean> = _isCallActivityVisible.asStateFlow()

    fun setCallActivityVisible(visible: Boolean) {
        _isCallActivityVisible.value = visible
    }
}

/**
 * Tracks incoming ringing calls so answering via notification, Bluetooth, or accessory
 * reliably promotes [CallActivity] once the call enters CONNECTING/ACTIVE.
 */
internal class CallPresentationTracker {
    private val ringingCallIds = HashSet<String>()
    private val launchedActiveCallIds = HashSet<String>()

    fun retainActive(activeIds: Set<String>) {
        ringingCallIds.retainAll(activeIds)
        launchedActiveCallIds.retainAll(activeIds)
    }

    fun shouldLaunchOnAnswered(callId: String, state: CallState): Boolean {
        if (state.isRinging) {
            ringingCallIds.add(callId)
            return false
        }
        if (state.isTerminated) {
            ringingCallIds.remove(callId)
            launchedActiveCallIds.remove(callId)
            return false
        }
        if (ringingCallIds.contains(callId) && launchedActiveCallIds.add(callId)) {
            return true
        }
        return false
    }

    fun clear() {
        ringingCallIds.clear()
        launchedActiveCallIds.clear()
    }
}

/**
 * Authoritative Android [InCallService] bound by TelecomManager when AURA is the active dialer.
 * Dispatches live call events to [CallRegistry], supports API 34+ [CallEndpoint] audio routing
 * with [CallAudioState] compatibility, resolves saved contacts off-thread, manages proximity
 * wake locks across minimize/call-waiting, posts CallStyle notifications, and launches [CallActivity].
 */
class AuraInCallService : InCallService() {

    companion object {
        private const val TAG = "AuraInCallService"

        @Volatile
        var currentInstance: AuraInCallService? = null
            private set
    }

    private val app: AuraApplication
        get() = application as AuraApplication

    private val callRegistry: CallRegistry
        get() = app.callRegistry

    private val notificationManager: CallNotificationManager
        get() = app.callNotificationManager

    private val contactsRepository
        get() = app.contactsRepository

    private val proximityController
        get() = app.proximityController

    private val callAudioFeedbackManager
        get() = app.callAudioFeedbackManager

    private val ringtoneVolumeManager
        get() = app.ringtoneVolumeManager

    private val settingsRepository
        get() = app.settingsRepository

    private val diagnostics
        get() = app.callingDiagnostics

    private val presentationCoordinator
        get() = app.callPresentationCoordinator

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val resolvedNumbersByCallId = HashMap<String, String>()
    private val previousCallStates = HashMap<String, CallState>()
    private val endpointsById = ConcurrentHashMap<String, CallEndpoint>()
    @Volatile
    private var currentCallEndpointId: String? = null
    private var screenStateReceiver: BroadcastReceiver? = null

    override fun onCreate() {
        super.onCreate()
        currentInstance = this
        callRegistry.setServiceBound(true)
        diagnostics.record("SERVICE", null, "AuraInCallService.onCreate")
        registerScreenStateReceiver()
        presentationCoordinator.onDeviceStateChanged(
            isLocked = isDeviceLockedOrScreenOff(),
            isScreenInteractive = isScreenInteractive()
        )

        serviceScope.launch {
            combine(
                callRegistry.sessionState,
                settingsRepository.settings,
                IncomingUiVisibility.isCallActivityVisible
            ) { session, settings, activityVisible ->
                Triple(session, settings, activityVisible)
            }.distinctUntilChanged().collect { (session, settings, activityVisible) ->
                val activeIds = session.calls.mapTo(HashSet()) { it.id }
                resolvedNumbersByCallId.keys.retainAll(activeIds)

                // 1. Resolve authoritative saved contact identity asynchronously whenever a call number appears/changes
                session.calls.forEach { snapshot ->
                    if (!snapshot.state.isTerminated && snapshot.number.isNotBlank()) {
                        val lastNumber = resolvedNumbersByCallId[snapshot.id]
                        if (lastNumber != snapshot.number) {
                            resolvedNumbersByCallId[snapshot.id] = snapshot.number
                            resolveAndApplyContactIdentity(snapshot.id, snapshot.number)
                        }
                    }

                    val prevState = previousCallStates[snapshot.id]
                    if (prevState != snapshot.state) {
                        previousCallStates[snapshot.id] = snapshot.state
                        if (snapshot.state == CallState.ACTIVE &&
                            (prevState == CallState.DIALING || prevState == CallState.CONNECTING || prevState == CallState.RINGING_INCOMING)
                        ) {
                            callAudioFeedbackManager.playConnectHaptic(settings.hapticFeedback && settings.vibrateOnConnect)
                        } else if (snapshot.state == CallState.DISCONNECTED && prevState != null && !prevState.isTerminated) {
                            callAudioFeedbackManager.playDisconnectHaptic(settings.hapticFeedback && settings.vibrateOnDisconnect)
                        }
                    }
                }
                previousCallStates.keys.retainAll(activeIds)

                // 2. Call-waiting 3-beep tone when an incoming call rings alongside an existing live call
                val hasRinging = session.calls.any { it.state == CallState.RINGING_INCOMING }
                val hasOtherLive = session.calls.any { !it.state.isTerminated && it.state != CallState.RINGING_INCOMING }
                if (hasRinging && hasOtherLive) {
                    callAudioFeedbackManager.startCallWaitingTone()
                } else {
                    callAudioFeedbackManager.stopCallWaitingTone()
                }

                // 3. Opt-in maximum ringtone volume during ringing incoming calls
                ringtoneVolumeManager.onCallsChanged(session.calls, settings.maxRingtoneVolumeIncoming)

                // 4. Optional floating bubble overlay (never during ringing or visible CallActivity)
                FloatingCallBubbleService.sync(
                    context = this@AuraInCallService,
                    enabled = settings.floatingCallBubbleEnabled,
                    session = session,
                    isCallActivityVisible = activityVisible
                )

                // 5. Service-owned proximity sensor management (survives minimizing CallActivity and call-waiting)
                val hasSpeechCall = session.calls.any {
                    it.state == CallState.ACTIVE || it.state == CallState.DIALING || it.state == CallState.CONNECTING
                }
                if (settings.proximitySensorEnabled) {
                    proximityController.onCallStateOrRouteChanged(hasSpeechCall, session.audioRoute)
                } else {
                    proximityController.releaseImmediately()
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? {
        currentInstance = this
        callRegistry.setServiceBound(true)
        diagnostics.record("SERVICE", null, "AuraInCallService.onBind")
        presentationCoordinator.onDeviceStateChanged(
            isLocked = isDeviceLockedOrScreenOff(),
            isScreenInteractive = isScreenInteractive()
        )
        val existingCalls = runCatching { calls }.getOrNull().orEmpty()
        if (existingCalls.isNotEmpty()) {
            callRegistry.reconcileCalls(existingCalls)
        }
        presentationCoordinator.reconcileNow("onBind")
        return super.onBind(intent)
    }

    private fun registerScreenStateReceiver() {
        if (screenStateReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                presentationCoordinator.onDeviceStateChanged(
                    isLocked = isDeviceLockedOrScreenOff(),
                    isScreenInteractive = isScreenInteractive()
                )
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        screenStateReceiver = receiver
    }

    private fun unregisterScreenStateReceiver() {
        val receiver = screenStateReceiver ?: return
        runCatching { unregisterReceiver(receiver) }
        screenStateReceiver = null
    }

    private fun resolveAndApplyContactIdentity(callId: String, rawNumber: String) {
        serviceScope.launch {
            when (val outcome = contactsRepository.lookupContactByNumber(rawNumber)) {
                is com.aura.phone.core.contacts.ContactLookupOutcome.SavedContact -> {
                    val identity = outcome.identity
                    callRegistry.updateCallerIdentity(
                        callId = callId,
                        number = rawNumber,
                        savedContactName = identity.displayName,
                        isSavedContact = true,
                        numberLabel = identity.numberLabel,
                        contactId = identity.contactId,
                        lookupKey = identity.lookupKey,
                        lookupUri = identity.lookupUri
                    )
                }
                com.aura.phone.core.contacts.ContactLookupOutcome.UnsavedNumber,
                com.aura.phone.core.contacts.ContactLookupOutcome.PrivateOrUnavailable -> {
                    callRegistry.updateCallerIdentity(
                        callId = callId,
                        number = rawNumber,
                        savedContactName = null,
                        isSavedContact = false,
                        numberLabel = null,
                        contactId = null,
                        lookupKey = null,
                        lookupUri = null
                    )
                }
                com.aura.phone.core.contacts.ContactLookupOutcome.PermissionUnavailable,
                com.aura.phone.core.contacts.ContactLookupOutcome.LookupFailed -> {
                    // Do not prematurely override Telecom's own contactDisplayName as unsaved on permission/provider failure
                }
            }
        }
    }

    private fun isDeviceLockedOrScreenOff(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val locked = km?.isKeyguardLocked == true || km?.isDeviceLocked == true
        val screenOff = pm?.isInteractive == false
        return locked || screenOff
    }

    private fun isScreenInteractive(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isInteractive != false
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        val initialTelecomState = CallRegistry.readCallState(call)
        Log.i(TAG, "onCallAdded: state=$initialTelecomState")
        diagnostics.record("SVC_CALL_ADD", null, "onCallAdded telecomState=$initialTelecomState")
        presentationCoordinator.onDeviceStateChanged(
            isLocked = isDeviceLockedOrScreenOff(),
            isScreenInteractive = isScreenInteractive()
        )
        val callId = callRegistry.registerCall(call)
        presentationCoordinator.onCallAdded(callId)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        val removedTelecomState = CallRegistry.readCallState(call)
        Log.i(TAG, "onCallRemoved: state=$removedTelecomState")
        val existingId = callRegistry.getCallId(call)
        diagnostics.record("SVC_CALL_REM", existingId, "onCallRemoved telecomState=$removedTelecomState")

        val existingSnapshot = callRegistry.sessionState.value.calls.firstOrNull {
            callRegistry.getCall(it.id) === call
        }
        val disconnectCode = call.details?.disconnectCause?.code
        if (disconnectCode == android.telecom.DisconnectCause.MISSED) {
            val isAllowed = call.details?.handlePresentation == android.telecom.TelecomManager.PRESENTATION_ALLOWED
            val number = if (isAllowed) call.details?.handle?.schemeSpecificPart.orEmpty() else ""
            if (number.isNotBlank()) {
                val fallbackName = existingSnapshot?.let { snap ->
                    if (snap.isSavedContact) snap.displayName else snap.networkCallerId ?: snap.displayName
                } ?: if (Build.VERSION.SDK_INT >= 30) {
                    call.details?.contactDisplayName ?: number
                } else {
                    number
                }
                serviceScope.launch {
                    val savedName = contactsRepository.findContactNameByNumber(number)
                    notificationManager.showMissedCallNotification(number, savedName ?: fallbackName)
                }
            } else if (!isAllowed) {
                notificationManager.showMissedCallNotification("", "Private Number")
            }
        }

        callRegistry.unregisterCall(call)
        presentationCoordinator.onCallRemoved(existingId)
    }

    @Deprecated("Deprecated in Android 14; kept for API < 34 compatibility")
    @Suppress("DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        super.onCallAudioStateChanged(audioState)
        Log.d(TAG, "onCallAudioStateChanged: route=${audioState.route}, muted=${audioState.isMuted}")
        callRegistry.updateAudioState(audioState)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        super.onCallEndpointChanged(callEndpoint)
        val id = callEndpoint.identifier.toString()
        endpointsById[id] = callEndpoint
        currentCallEndpointId = id
        callRegistry.updateCallEndpoint(callEndpoint.toEndpointInfo(isActive = true))
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) {
        super.onAvailableCallEndpointsChanged(availableEndpoints)
        endpointsById.clear()
        val mapped = availableEndpoints.map { endpoint ->
            val id = endpoint.identifier.toString()
            endpointsById[id] = endpoint
            endpoint.toEndpointInfo(isActive = id == currentCallEndpointId)
        }
        callRegistry.updateAvailableEndpoints(mapped)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onMuteStateChanged(isMuted: Boolean) {
        super.onMuteStateChanged(isMuted)
        callRegistry.updateMuteState(isMuted)
    }

    internal fun hasCallEndpoints(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && endpointsById.isNotEmpty()

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    internal fun requestRouteViaCallEndpoint(
        route: AudioRoute,
        endpointId: String?,
        onResult: (Boolean, String?) -> Unit
    ): Boolean {
        val target = if (!endpointId.isNullOrBlank()) {
            endpointsById[endpointId]
        } else {
            endpointsById.values.firstOrNull { mapEndpointTypeToRoute(it.endpointType) == route }
        } ?: return false

        return try {
            requestCallEndpointChange(
                target,
                mainExecutor,
                object : OutcomeReceiver<Void, CallEndpointException> {
                    override fun onResult(result: Void?) {
                        onResult(true, null)
                    }

                    override fun onError(error: CallEndpointException) {
                        Log.w(TAG, "CallEndpoint change rejected: ${error.message}")
                        onResult(false, error.message)
                    }
                }
            )
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed requesting CallEndpoint change", e)
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun CallEndpoint.toEndpointInfo(isActive: Boolean): AudioEndpointInfo =
        AudioEndpointInfo(
            id = identifier.toString(),
            name = endpointName.toString().ifBlank { mapEndpointTypeToRoute(endpointType).displayName },
            route = mapEndpointTypeToRoute(endpointType),
            isActive = isActive
        )

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun mapEndpointTypeToRoute(type: Int): AudioRoute = when (type) {
        CallEndpoint.TYPE_SPEAKER -> AudioRoute.SPEAKER
        CallEndpoint.TYPE_BLUETOOTH -> AudioRoute.BLUETOOTH
        CallEndpoint.TYPE_WIRED_HEADSET -> AudioRoute.HEADSET
        CallEndpoint.TYPE_STREAMING -> AudioRoute.STREAMING
        else -> AudioRoute.EARPIECE
    }

    override fun onCanAddCallChanged(canAddCall: Boolean) {
        super.onCanAddCallChanged(canAddCall)
        diagnostics.record("CAN_ADD_CALL", null, "canAddCall=$canAddCall")
        callRegistry.setCanAddCall(canAddCall)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Log.i(TAG, "AuraInCallService unbind requested")
        diagnostics.record("SERVICE", null, "AuraInCallService.onUnbind")
        if (currentInstance === this) {
            currentInstance = null
        }
        callRegistry.setServiceBound(false)
        resolvedNumbersByCallId.clear()
        previousCallStates.clear()
        endpointsById.clear()
        currentCallEndpointId = null
        callAudioFeedbackManager.stopCallWaitingTone()
        ringtoneVolumeManager.restoreIfBoosted()
        FloatingCallBubbleService.sync(
            context = this,
            enabled = false,
            session = com.aura.phone.core.model.CallSessionState(),
            isCallActivityVisible = false
        )
        proximityController.releaseImmediately()
        OngoingCallForegroundService.stop(this)
        callRegistry.clearAll()
        presentationCoordinator.reconcileNow("onUnbind")
        notificationManager.cancelAllCallNotifications()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        diagnostics.record("SERVICE", null, "AuraInCallService.onDestroy")
        unregisterScreenStateReceiver()
        serviceScope.cancel()
        callAudioFeedbackManager.release()
        ringtoneVolumeManager.restoreIfBoosted()
        FloatingCallBubbleService.sync(
            context = this,
            enabled = false,
            session = com.aura.phone.core.model.CallSessionState(),
            isCallActivityVisible = false
        )
        proximityController.releaseImmediately()
        OngoingCallForegroundService.stop(this)
        super.onDestroy()
        if (currentInstance === this) {
            currentInstance = null
        }
        callRegistry.setServiceBound(false)
        Log.i(TAG, "AuraInCallService destroyed")
    }

    override fun onBringToForeground(showDialpad: Boolean) {
        diagnostics.record("SERVICE", null, "onBringToForeground showDialpad=$showDialpad")
        val existingCalls = runCatching { calls }.getOrNull().orEmpty()
        if (existingCalls.isNotEmpty()) {
            callRegistry.reconcileCalls(existingCalls)
        }
        presentationCoordinator.onBringToForegroundRequested(callRegistry.sessionState.value.foregroundCall?.id)
    }
}
