package com.aura.phone.core.telecom

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Telephony.Sms.Intents.SECRET_CODE_ACTION
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log

enum class SpecialCodeType {
    SECRET_CODE,
    MMI,
    USSD,
    NORMAL
}

sealed interface SpecialCodeDispatchResult {
    data object NotSpecialCode : SpecialCodeDispatchResult
    data object HandledImmediately : SpecialCodeDispatchResult
    data object PendingUssdResponse : SpecialCodeDispatchResult
    data object RequiresDefaultDialer : SpecialCodeDispatchResult
    data class Failed(val userMessage: String) : SpecialCodeDispatchResult
}

/**
 * Clean-room 3GPP MMI, USSD, and Android dialer secret code classifier and dispatcher.
 */
object SpecialCodeDispatcher {
    private const val TAG = "AuraSpecialCode"
    private val STANDARD_MMI_REGEX = Regex(
        """^(?:(?:\*#|##|\*\*)\d{2,3}|[#*](?:21|30|31|43|61|62|67))(?:\*\S+)?#$"""
    )

    fun classify(rawInput: String): SpecialCodeType {
        val cleaned = extractDialCode(rawInput)
        if (cleaned.isEmpty()) return SpecialCodeType.NORMAL

        if (cleaned.startsWith("*#*#") && cleaned.endsWith("#*#*") && cleaned.length > 8) {
            return SpecialCodeType.SECRET_CODE
        }

        if (cleaned == "*#06#" || STANDARD_MMI_REGEX.matches(cleaned)) {
            return SpecialCodeType.MMI
        }

        if ((cleaned.startsWith("*") || cleaned.startsWith("#")) && cleaned.endsWith("#")) {
            return SpecialCodeType.USSD
        }

        return SpecialCodeType.NORMAL
    }

    fun extractDialCode(rawInput: String): String {
        val decoded = runCatching { Uri.decode(rawInput) }.getOrNull() ?: rawInput
        return decoded.removePrefix("tel:").trim()
    }

    @SuppressLint("MissingPermission")
    fun dispatch(
        context: Context,
        rawInput: String,
        accountHandle: PhoneAccountHandle?,
        isDefaultDialer: Boolean,
        onUssdResponse: (title: String, message: String, isError: Boolean) -> Unit = { _, _, _ -> }
    ): SpecialCodeDispatchResult {
        val code = extractDialCode(rawInput)
        return when (classify(code)) {
            SpecialCodeType.NORMAL -> SpecialCodeDispatchResult.NotSpecialCode
            SpecialCodeType.SECRET_CODE -> dispatchSecretCode(context, code, isDefaultDialer)
            SpecialCodeType.MMI -> dispatchMmi(context, code, accountHandle, onUssdResponse)
            SpecialCodeType.USSD -> dispatchUssd(context, code, accountHandle, onUssdResponse)
        }
    }

    private fun dispatchSecretCode(
        context: Context,
        code: String,
        isDefaultDialer: Boolean
    ): SpecialCodeDispatchResult {
        val secretCode = code.substring(4, code.length - 4)
        if (secretCode.isBlank()) return SpecialCodeDispatchResult.NotSpecialCode
        if (!isDefaultDialer) {
            return SpecialCodeDispatchResult.RequiresDefaultDialer
        }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val tm = context.getSystemService(TelephonyManager::class.java)
                if (tm == null) {
                    SpecialCodeDispatchResult.Failed("Telephony service unavailable.")
                } else {
                    tm.sendDialerSpecialCode(secretCode)
                    SpecialCodeDispatchResult.HandledImmediately
                }
            } else {
                val intent = Intent(SECRET_CODE_ACTION, Uri.parse("android_secret_code://$secretCode"))
                context.sendBroadcast(intent)
                SpecialCodeDispatchResult.HandledImmediately
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Secret code denied (requires default dialer)", e)
            SpecialCodeDispatchResult.RequiresDefaultDialer
        } catch (e: Exception) {
            Log.w(TAG, "Failed dispatching secret code", e)
            SpecialCodeDispatchResult.Failed("Unable to run dialer code.")
        }
    }

    @SuppressLint("MissingPermission")
    private fun dispatchMmi(
        context: Context,
        code: String,
        accountHandle: PhoneAccountHandle?,
        onUssdResponse: (title: String, message: String, isError: Boolean) -> Unit
    ): SpecialCodeDispatchResult {
        val telecom = context.getSystemService(TelecomManager::class.java)
        val handled = try {
            if (telecom == null) {
                false
            } else if (accountHandle != null) {
                telecom.handleMmi(code, accountHandle)
            } else {
                telecom.handleMmi(code)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Telecom handleMmi threw for MMI code", e)
            false
        }
        if (handled) {
            return SpecialCodeDispatchResult.HandledImmediately
        }
        if (code.endsWith("#")) {
            return executeUssd(context, code, accountHandle, onUssdResponse)
        }
        return SpecialCodeDispatchResult.NotSpecialCode
    }

    @SuppressLint("MissingPermission")
    private fun dispatchUssd(
        context: Context,
        code: String,
        accountHandle: PhoneAccountHandle?,
        onUssdResponse: (title: String, message: String, isError: Boolean) -> Unit
    ): SpecialCodeDispatchResult {
        val telecom = context.getSystemService(TelecomManager::class.java)
        val handled = try {
            if (telecom == null) {
                false
            } else if (accountHandle != null) {
                telecom.handleMmi(code, accountHandle)
            } else {
                telecom.handleMmi(code)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Telecom handleMmi threw for USSD", e)
            false
        }
        if (handled) {
            return SpecialCodeDispatchResult.HandledImmediately
        }
        return executeUssd(context, code, accountHandle, onUssdResponse)
    }

    @SuppressLint("MissingPermission")
    private fun executeUssd(
        context: Context,
        code: String,
        accountHandle: PhoneAccountHandle?,
        onUssdResponse: (title: String, message: String, isError: Boolean) -> Unit
    ): SpecialCodeDispatchResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return SpecialCodeDispatchResult.Failed("USSD codes require Android 8.0 or newer.")
        }
        val baseTm = context.getSystemService(TelephonyManager::class.java)
            ?: return SpecialCodeDispatchResult.Failed("Telephony service unavailable.")
        val targetedTm = if (accountHandle != null) {
            runCatching { baseTm.createForPhoneAccountHandle(accountHandle) }.getOrNull() ?: baseTm
        } else {
            baseTm
        }
        return try {
            targetedTm.sendUssdRequest(
                code,
                object : TelephonyManager.UssdResponseCallback() {
                    override fun onReceiveUssdResponse(
                        telephonyManager: TelephonyManager?,
                        request: String?,
                        response: CharSequence?
                    ) {
                        val text = response?.toString()?.takeIf { it.isNotBlank() }
                            ?: "Carrier request completed."
                        onUssdResponse(code, text, false)
                    }

                    override fun onReceiveUssdResponseFailed(
                        telephonyManager: TelephonyManager?,
                        request: String?,
                        failureCode: Int
                    ) {
                        val errorText = when (failureCode) {
                            TelephonyManager.USSD_RETURN_FAILURE ->
                                "Carrier rejected or failed the USSD request."
                            TelephonyManager.USSD_ERROR_SERVICE_UNAVAIL ->
                                "Carrier USSD service is currently unavailable."
                            else -> "Connection problem or invalid MMI code."
                        }
                        onUssdResponse(code, errorText, true)
                    }
                },
                Handler(Looper.getMainLooper())
            )
            SpecialCodeDispatchResult.PendingUssdResponse
        } catch (e: SecurityException) {
            Log.w(TAG, "sendUssdRequest SecurityException", e)
            SpecialCodeDispatchResult.Failed("Phone permission is required for USSD codes.")
        } catch (e: Exception) {
            Log.w(TAG, "sendUssdRequest failed", e)
            SpecialCodeDispatchResult.Failed("Unable to send USSD code.")
        }
    }
}
