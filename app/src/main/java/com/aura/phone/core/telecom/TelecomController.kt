package com.aura.phone.core.telecom

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.os.BundleCompat
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallSessionState
import com.aura.phone.core.model.SimAccount
import kotlinx.coroutines.flow.StateFlow

interface TelecomController {
    val sessionState: StateFlow<CallSessionState>

    fun placeCall(number: String, accountHandle: PhoneAccountHandle? = null): Boolean
    fun openSystemDialer(number: String): Boolean = false
    fun answerCall(callId: String): Boolean
    fun rejectCall(callId: String, rejectReason: String? = null): Boolean
    fun disconnectCall(callId: String): Boolean
    fun holdCall(callId: String): Boolean
    fun unholdCall(callId: String): Boolean
    fun setMuted(muted: Boolean): Boolean
    fun setAudioRoute(route: AudioRoute): Boolean
    fun selectAudioEndpoint(endpointId: String): Boolean = false
    fun requestAudioChange(
        route: AudioRoute,
        endpointId: String? = null,
        onPlatformResult: ((Boolean, String?) -> Unit)? = null
    ): Boolean = setAudioRoute(route)
    fun playDtmf(callId: String, digit: Char): Boolean
    fun stopDtmf(callId: String): Boolean
    fun getAvailablePhoneAccounts(): List<SimAccount>
    fun getVoicemailNumber(): String
    fun callVoicemail(accountHandle: PhoneAccountHandle? = null): Boolean
    fun selectAccount(callId: String, account: SimAccount, setAsDefault: Boolean = false): Boolean
    fun accountsForCall(callId: String): List<SimAccount>
    fun swapCalls(): Boolean = false
    fun mergeCalls(): Boolean = false
    fun separateCallFromConference(callId: String): Boolean = false
    fun disconnectConferenceChild(callId: String): Boolean = disconnectCall(callId)
    fun upgradeToVideo(callId: String): Boolean = false
    fun hasCallPhonePermission(): Boolean = true
    fun isTelecomAvailable(): Boolean = true
    fun isServiceBound(): Boolean = AuraInCallService.currentInstance != null || sessionState.value.isServiceBound
}

/**
 * Production implementation of [TelecomController] interacting with Android [TelecomManager]
 * and bound [AuraInCallService].
 */
class AndroidTelecomController(
    private val context: Context,
    private val callRegistry: CallRegistry,
    private val diagnostics: CallingDiagnostics? = null
) : TelecomController {

    companion object {
        private const val TAG = "AuraTelecomCtrl"
    }

    private val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager

    override val sessionState: StateFlow<CallSessionState>
        get() = callRegistry.sessionState

    override fun hasCallPhonePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED

    override fun isTelecomAvailable(): Boolean = telecomManager != null

    override fun placeCall(number: String, accountHandle: PhoneAccountHandle?): Boolean {
        val rawTrimmed = number.trim()
        val looksLikeSip = rawTrimmed.contains('@') &&
            !rawTrimmed.any { it.isWhitespace() } &&
            rawTrimmed.substringAfter('@').isNotBlank() &&
            rawTrimmed.substringBefore('@').isNotBlank()

        if (looksLikeSip) {
            if (telecomManager == null) return false
            return placeTelecomCall(Uri.fromParts(PhoneAccount.SCHEME_SIP, rawTrimmed, null), accountHandle)
        }

        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(number)

        if (sanitized.isBlank()) {
            Log.w(TAG, "placeCall rejected: number is empty or blank (EC-012)")
            diagnostics?.record("CMD_PLACE", null, "Rejected blank number")
            return false
        }

        if (telecomManager == null) {
            Log.e(TAG, "TelecomManager unavailable on this device")
            diagnostics?.record("CMD_PLACE", null, "TelecomManager unavailable")
            return false
        }

        val placed = placeTelecomCall(PhoneNumberSanitizer.buildTelUri(sanitized), accountHandle)
        if (!placed && PhoneNumberSanitizer.isEmergencyNumber(context, sanitized)) {
            Log.i(TAG, "Falling back to system emergency dialer")
            diagnostics?.record("CMD_PLACE", null, "Emergency dialer fallback invoked")
            return openSystemDialer(sanitized)
        }
        return placed
    }

    override fun openSystemDialer(number: String): Boolean {
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(number)
        if (sanitized.isBlank()) return false
        return runCatching {
            val dialIntent = Intent(Intent.ACTION_DIAL, PhoneNumberSanitizer.buildTelUri(sanitized)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(dialIntent)
            true
        }.getOrElse { err ->
            Log.w(TAG, "Unable to launch system dialer fallback", err)
            false
        }
    }

    private fun placeTelecomCall(uri: Uri, accountHandle: PhoneAccountHandle?): Boolean {
        val manager = telecomManager ?: return false
        if (!hasCallPhonePermission()) {
            diagnostics?.record("CMD_PLACE", null, "Missing CALL_PHONE permission")
            return false
        }

        return try {
            val extras = Bundle()
            if (accountHandle != null) {
                extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, accountHandle)
            }
            manager.placeCall(uri, extras)
            diagnostics?.record(
                "CMD_PLACE",
                null,
                "TelecomManager.placeCall dispatched num=${PhoneNumberSanitizer.redactForLog(uri.schemeSpecificPart)} hasAccount=${accountHandle != null}"
            )
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Telecom denied placeCall permission", e)
            diagnostics?.record("CMD_PLACE", null, "TelecomManager.placeCall SecurityException")
            false
        } catch (e: RuntimeException) {
            Log.w(TAG, "Telecom could not place the call", e)
            diagnostics?.record("CMD_PLACE", null, "TelecomManager.placeCall failed: ${e.javaClass.simpleName}")
            false
        }
    }

    override fun getVoicemailNumber(): String = try {
        telecomManager?.getVoiceMailNumber(null).orEmpty()
    } catch (_: SecurityException) {
        ""
    }

    override fun callVoicemail(accountHandle: PhoneAccountHandle?): Boolean =
        placeTelecomCall(Uri.fromParts("voicemail", "", null), accountHandle)

    override fun answerCall(callId: String): Boolean {
        val call = callRegistry.getCall(callId) ?: run {
            Log.w(TAG, "Cannot answer: call $callId not found")
            diagnostics?.record("CMD_ANSWER", callId, "Rejected: call not found")
            return false
        }
        val callState = CallRegistry.readCallState(call)
        return try {
            call.answer(VideoProfile.STATE_AUDIO_ONLY)
            Log.i(TAG, "call.answer(STATE_AUDIO_ONLY) issued for $callId (state=$callState)")
            diagnostics?.record("CMD_ANSWER", callId, "call.answer(AUDIO_ONLY) issued state=$callState")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error answering call $callId (state=$callState)", e)
            diagnostics?.record("CMD_ANSWER", callId, "call.answer threw ${e.javaClass.simpleName}")
            false
        }
    }

    override fun rejectCall(callId: String, rejectReason: String?): Boolean {
        val call = callRegistry.getCall(callId) ?: run {
            Log.w(TAG, "Cannot reject: call $callId not found")
            diagnostics?.record("CMD_REJECT", callId, "Rejected: call not found")
            return false
        }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && rejectReason == null) {
                call.reject(Call.REJECT_REASON_DECLINED)
            } else {
                call.reject(rejectReason != null, rejectReason)
            }
            Log.i(TAG, "call.reject() issued for $callId")
            diagnostics?.record("CMD_REJECT", callId, "call.reject(hasMsg=${rejectReason != null}) issued")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error rejecting call $callId", e)
            diagnostics?.record("CMD_REJECT", callId, "call.reject threw ${e.javaClass.simpleName}")
            false
        }
    }

    override fun disconnectCall(callId: String): Boolean {
        val call = callRegistry.getCall(callId) ?: run {
            Log.w(TAG, "Cannot disconnect: call $callId not found")
            diagnostics?.record("CMD_DISCONNECT", callId, "Rejected: call not found")
            return false
        }
        val callState = CallRegistry.readCallState(call)
        return try {
            call.disconnect()
            Log.i(TAG, "call.disconnect() issued for $callId")
            diagnostics?.record("CMD_DISCONNECT", callId, "call.disconnect() issued state=$callState")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error disconnecting call $callId", e)
            diagnostics?.record("CMD_DISCONNECT", callId, "call.disconnect threw ${e.javaClass.simpleName}")
            false
        }
    }

    override fun holdCall(callId: String): Boolean {
        val call = callRegistry.getCall(callId) ?: return false
        return try {
            call.hold()
            Log.i(TAG, "call.hold() issued for $callId")
            diagnostics?.record("CMD_HOLD", callId, "call.hold() issued")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error holding call $callId", e)
            diagnostics?.record("CMD_HOLD", callId, "call.hold threw ${e.javaClass.simpleName}")
            false
        }
    }

    override fun unholdCall(callId: String): Boolean {
        val call = callRegistry.getCall(callId) ?: return false
        return try {
            call.unhold()
            Log.i(TAG, "call.unhold() issued for $callId")
            diagnostics?.record("CMD_UNHOLD", callId, "call.unhold() issued")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error unholding call $callId", e)
            diagnostics?.record("CMD_UNHOLD", callId, "call.unhold threw ${e.javaClass.simpleName}")
            false
        }
    }

    override fun setMuted(muted: Boolean): Boolean {
        val service = AuraInCallService.currentInstance ?: run {
            Log.w(TAG, "AuraInCallService instance not currently bound")
            diagnostics?.record("CMD_MUTE", null, "setMuted($muted) failed: service unbound")
            return false
        }
        return try {
            service.setMuted(muted)
            Log.i(TAG, "service.setMuted($muted) called")
            diagnostics?.record("CMD_MUTE", null, "service.setMuted($muted) issued")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error setting mute state", e)
            diagnostics?.record("CMD_MUTE", null, "service.setMuted threw ${e.javaClass.simpleName}")
            false
        }
    }

    override fun setAudioRoute(route: AudioRoute): Boolean =
        requestAudioChange(route = route, endpointId = null, onPlatformResult = null)

    override fun selectAudioEndpoint(endpointId: String): Boolean {
        val endpoint = callRegistry.sessionState.value.availableEndpoints.firstOrNull { it.id == endpointId }
            ?: return false
        return requestAudioChange(route = endpoint.route, endpointId = endpointId, onPlatformResult = null)
    }

    override fun requestAudioChange(
        route: AudioRoute,
        endpointId: String?,
        onPlatformResult: ((Boolean, String?) -> Unit)?
    ): Boolean {
        val service = AuraInCallService.currentInstance ?: run {
            Log.w(TAG, "AuraInCallService instance not currently bound")
            diagnostics?.record("CMD_AUDIO", null, "Audio route $route failed: service unbound")
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && service.hasCallEndpoints()) {
            val handledByEndpoint = service.requestRouteViaCallEndpoint(
                route = route,
                endpointId = endpointId,
                onResult = { ok, err ->
                    diagnostics?.record("CB_ENDPOINT_REQ", null, "Endpoint change $route ok=$ok err=${err.orEmpty()}")
                    onPlatformResult?.invoke(ok, err)
                }
            )
            if (handledByEndpoint) {
                diagnostics?.record("CMD_AUDIO", null, "requestCallEndpointChange($route, $endpointId) issued")
                return true
            }
        }

        val targetRoute = when (route) {
            AudioRoute.SPEAKER -> CallAudioState.ROUTE_SPEAKER
            AudioRoute.BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
            AudioRoute.HEADSET -> CallAudioState.ROUTE_WIRED_HEADSET
            AudioRoute.EARPIECE -> CallAudioState.ROUTE_EARPIECE
            AudioRoute.STREAMING -> 0x00000010
        }
        return try {
            @Suppress("DEPRECATION")
            service.setAudioRoute(targetRoute)
            Log.i(TAG, "service.setAudioRoute($route) called")
            diagnostics?.record("CMD_AUDIO", null, "service.setAudioRoute($route) issued")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error setting audio route to $route", e)
            diagnostics?.record("CMD_AUDIO", null, "service.setAudioRoute threw ${e.javaClass.simpleName}")
            false
        }
    }

    override fun playDtmf(callId: String, digit: Char): Boolean {
        if (digit !in '0'..'9' && digit != '*' && digit != '#' && digit !in 'A'..'D' && digit !in 'a'..'d') {
            Log.w(TAG, "Invalid DTMF character rejected")
            return false
        }
        val call = callRegistry.getCall(callId) ?: return false
        return try {
            call.playDtmfTone(digit)
            diagnostics?.record("CMD_DTMF", callId, "playDtmfTone issued")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error playing DTMF tone for $callId", e)
            false
        }
    }

    override fun stopDtmf(callId: String): Boolean {
        val call = callRegistry.getCall(callId) ?: return false
        return try {
            call.stopDtmfTone()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping DTMF tone for $callId", e)
            false
        }
    }

    override fun getAvailablePhoneAccounts(): List<SimAccount> {
        val accounts = mutableListOf<SimAccount>()
        if (telecomManager == null) return accounts

        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_PHONE_STATE)
            == PackageManager.PERMISSION_GRANTED
        ) {
            try {
                val subscriptionManager = context.getSystemService(SubscriptionManager::class.java)
                val telephonyManager = context.getSystemService(TelephonyManager::class.java)
                val callCapable = telecomManager.callCapablePhoneAccounts
                callCapable?.forEachIndexed { index, handle ->
                    val phoneAccount = try { telecomManager.getPhoneAccount(handle) } catch (_: Exception) { null }
                    val subInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && telephonyManager != null && subscriptionManager != null) {
                        runCatching {
                            val subId = telephonyManager.getSubscriptionId(handle)
                            if (subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                                subscriptionManager.getActiveSubscriptionInfo(subId)
                            } else null
                        }.getOrNull()
                    } else null
                    val resolvedSlot = subInfo?.simSlotIndex?.takeIf { it >= 0 } ?: index
                    val resolvedColor = subInfo?.iconTint?.takeIf { it != 0 }?.let { tint ->
                        String.format("#%06X", 0xFFFFFF and tint)
                    } ?: if (resolvedSlot == 0) "#5BD4F5" else "#2679EB"
                    val accountLabel = phoneAccount?.label?.toString()?.trim()?.ifBlank { null }
                        ?: subInfo?.displayName?.toString()?.trim()?.ifBlank { null }
                        ?: "SIM ${resolvedSlot + 1}"
                    accounts.add(
                        SimAccount(
                            id = handle.id ?: index.toString(),
                            label = accountLabel,
                            slotIndex = resolvedSlot,
                            colorHex = resolvedColor,
                            handle = handle
                        )
                    )
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Permission denied querying phone accounts", e)
            }
        }
        return accounts
    }

    override fun accountsForCall(callId: String): List<SimAccount> {
        val call = callRegistry.getCall(callId) ?: return getAvailablePhoneAccounts()
        val extras = call.details?.intentExtras
        @Suppress("DEPRECATION")
        val offered = extras?.let {
            runCatching {
                BundleCompat.getParcelableArrayList(it, Call.AVAILABLE_PHONE_ACCOUNTS, PhoneAccountHandle::class.java)
            }.getOrNull()
        }.orEmpty()
        if (offered.isEmpty()) return getAvailablePhoneAccounts()
        val accounts = getAvailablePhoneAccounts().associateBy { it.handle }
        return offered.mapIndexed { index, handle ->
            accounts[handle] ?: SimAccount(handle.id.orEmpty().ifBlank { index.toString() }, "Account ${index + 1}", index, handle = handle)
        }
    }

    override fun selectAccount(callId: String, account: SimAccount, setAsDefault: Boolean): Boolean {
        val call = callRegistry.getCall(callId) ?: return false
        if (CallRegistry.readCallState(call) != Call.STATE_SELECT_PHONE_ACCOUNT || account.handle == null) return false
        return try {
            call.phoneAccountSelected(account.handle, setAsDefault)
            diagnostics?.record("CMD_SIM", callId, "phoneAccountSelected default=$setAsDefault")
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Phone account selection failed", e)
            false
        }
    }

    override fun swapCalls(): Boolean {
        val calls = callRegistry.sessionState.value.calls
        val activeCallSnapshot = calls.firstOrNull { it.state == com.aura.phone.core.model.CallState.ACTIVE }
        val heldCallSnapshot = calls.firstOrNull { it.state == com.aura.phone.core.model.CallState.ON_HOLD }
        if (activeCallSnapshot != null && heldCallSnapshot != null) {
            val heldCall = callRegistry.getCall(heldCallSnapshot.id) ?: return false
            return try {
                // In Android Telecom, unhold() on a held call automatically holds the active call atomically.
                heldCall.unhold()
                diagnostics?.record("CMD_SWAP", heldCallSnapshot.id, "Swap via heldCall.unhold()")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Error swapping calls", e)
                false
            }
        }
        val conferenceSnapshot = calls.firstOrNull { it.isConference && it.capabilities.canSwap }
        if (conferenceSnapshot != null) {
            val confCall = callRegistry.getCall(conferenceSnapshot.id) ?: return false
            return try {
                confCall.swapConference()
                diagnostics?.record("CMD_SWAP", conferenceSnapshot.id, "swapConference() issued")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Error swapping conference call", e)
                false
            }
        }
        return false
    }

    override fun mergeCalls(): Boolean {
        val calls = callRegistry.sessionState.value.calls
        val activeCallSnapshot = calls.firstOrNull { it.state == com.aura.phone.core.model.CallState.ACTIVE } ?: calls.firstOrNull()
        if (activeCallSnapshot != null) {
            val activeCall = callRegistry.getCall(activeCallSnapshot.id) ?: return false
            return try {
                if (activeCall.conferenceableCalls.isNotEmpty()) {
                    activeCall.conference(activeCall.conferenceableCalls[0])
                    diagnostics?.record("CMD_MERGE", activeCallSnapshot.id, "call.conference() issued")
                    true
                } else {
                    activeCall.mergeConference()
                    diagnostics?.record("CMD_MERGE", activeCallSnapshot.id, "call.mergeConference() issued")
                    true
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error merging conference calls", e)
                false
            }
        }
        return false
    }

    override fun upgradeToVideo(callId: String): Boolean {
        val call = callRegistry.getCall(callId) ?: return false
        val videoCall = call.videoCall ?: return false
        return try {
            val profile = VideoProfile(VideoProfile.STATE_BIDIRECTIONAL)
            videoCall.sendSessionModifyRequest(profile)
            diagnostics?.record("CMD_VIDEO", callId, "sendSessionModifyRequest(BIDIRECTIONAL) issued")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error upgrading call $callId to video", e)
            false
        }
    }

    override fun separateCallFromConference(callId: String): Boolean {
        val call = callRegistry.getCall(callId) ?: return false
        return try {
            call.splitFromConference()
            diagnostics?.record("CMD_SPLIT_CONF", callId, "splitFromConference() issued")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error separating call $callId from conference", e)
            false
        }
    }

    override fun disconnectConferenceChild(callId: String): Boolean = disconnectCall(callId)
}
