package com.aura.phone.core.screening

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.Connection
import android.util.Log
import com.aura.phone.AuraApplication
import com.aura.phone.core.screening.model.CallerVerificationStatus
import com.aura.phone.core.screening.model.ScreeningAction
import com.aura.phone.core.screening.model.ScreeningDecision
import com.aura.phone.core.screening.model.ScreeningOutcome
import com.aura.phone.core.screening.model.ScreeningLogEntry
import com.aura.phone.core.screening.model.ScreeningReason
import com.aura.phone.core.screening.model.ScreeningRequest
import com.aura.phone.core.screening.model.ScreeningSettings
import com.aura.phone.core.telecom.PhoneNumberSanitizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class AuraCallScreeningService : CallScreeningService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        private const val TAG = "AuraCallScreening"
        private const val SCREENING_DEADLINE_MS = 1800L
    }

    override fun onScreenCall(callDetails: Call.Details) {
        val responded = AtomicBoolean(false)
        fun respondOnce(response: CallResponse) {
            if (responded.compareAndSet(false, true)) {
                try {
                    respondToCall(callDetails, response)
                } catch (e: Exception) {
                    Log.e(TAG, "Error executing respondToCall in CallScreeningService", e)
                }
            }
        }

        try {
            val app = applicationContext as? AuraApplication
            if (app == null) {
                respondOnce(CallResponse.Builder().setDisallowCall(false).build())
                return
            }

            // Direction guard: outgoing calls must never be blocked by incoming screening
            val isOutgoing = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                callDetails.callDirection == Call.Details.DIRECTION_OUTGOING
            } else {
                false
            }
            if (isOutgoing) {
                respondOnce(CallResponse.Builder().setDisallowCall(false).build())
                return
            }

            val screeningEngine = app.callScreeningEngine
            val spamShieldRepo = app.spamShieldRepository
            val rawNumber = callDetails.handle?.schemeSpecificPart

            val isEmergency = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                callDetails.hasProperty(Call.Details.PROPERTY_EMERGENCY_CALLBACK_MODE)
            } else {
                false
            }

            val verificationStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                when (callDetails.callerNumberVerificationStatus) {
                    Connection.VERIFICATION_STATUS_PASSED -> CallerVerificationStatus.PASSED
                    Connection.VERIFICATION_STATUS_FAILED -> CallerVerificationStatus.FAILED
                    else -> CallerVerificationStatus.NOT_VERIFIED
                }
            } else {
                CallerVerificationStatus.NOT_VERIFIED
            }

            serviceScope.launch {
                val settings = runCatching { spamShieldRepo.getSettings().first() }
                    .getOrElse { ScreeningSettings() }

                val request = ScreeningRequest(
                    rawNumber = rawNumber,
                    isEmergency = isEmergency,
                    isOutgoing = false,
                    verificationStatus = verificationStatus,
                    supportsSilence = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
                    supportsReject = true
                )

                val decision = try {
                    withTimeout(SCREENING_DEADLINE_MS) {
                        screeningEngine.evaluate(request)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Screening evaluation failed or reached internal deadline; failing open.", e)
                    ScreeningDecision(
                        action = ScreeningAction.ALLOW,
                        reason = ScreeningReason.SCREENING_DEADLINE_REACHED,
                        details = "Internal deadline reached: safe fail-open",
                        outcome = ScreeningOutcome.ALLOW
                    )
                }

                val redactedNumber = PhoneNumberSanitizer.redactForLog(rawNumber)
                Log.i(TAG, "Screening $redactedNumber: ${decision.outcome}/${decision.action} (${decision.reason})")

                val response = buildPlatformCallResponse(decision, settings)
                respondOnce(response)

                // Publish non-blocking call classification to CallRegistry/Coordinator cache for active/ringing UI
                if (!rawNumber.isNullOrBlank()) {
                    app.callScreeningCache.recordLatestDecision(rawNumber, decision)
                }

                // Persist audit log for filtered/warned calls if history retention is enabled
                if (decision.action != ScreeningAction.ALLOW && settings.keepBlockedCallHistory) {
                    val norm = PhoneNumberNormalizer.normalize(rawNumber)
                    spamShieldRepo.addScreeningLog(
                        ScreeningLogEntry(
                            id = UUID.randomUUID().toString(),
                            number = rawNumber ?: "Private / Unknown",
                            timestamp = System.currentTimeMillis(),
                            action = decision.action,
                            reason = decision.reason,
                            details = decision.details,
                            outcome = decision.outcome,
                            classification = decision.classification,
                            canonicalKey = norm.canonicalKey
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected exception in onScreenCall, failing open", e)
            respondOnce(CallResponse.Builder().setDisallowCall(false).build())
        }
    }

    internal fun buildPlatformCallResponse(
        decision: ScreeningDecision,
        settings: ScreeningSettings
    ): CallResponse {
        return CallResponse.Builder().apply {
            when (decision.action) {
                ScreeningAction.REJECT -> {
                    setDisallowCall(true)
                    setRejectCall(true)
                    setSkipNotification(!settings.showBlockedCallNotifications)
                    setSkipCallLog(!settings.keepBlockedCallHistory)
                }
                ScreeningAction.SILENCE -> {
                    setDisallowCall(false)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setSilenceCall(true)
                    }
                    setSkipNotification(true)
                    setSkipCallLog(false)
                }
                ScreeningAction.ALLOW -> {
                    setDisallowCall(false)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setSilenceCall(false)
                    }
                    setSkipNotification(false)
                }
            }
        }.build()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
