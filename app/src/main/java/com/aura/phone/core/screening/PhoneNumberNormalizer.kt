package com.aura.phone.core.screening

import android.telephony.PhoneNumberUtils
import com.aura.phone.core.telecom.PhoneNumberSanitizer
import java.util.Locale

data class NormalizedPhoneIdentity(
    val originalDialString: String,
    val displayNumber: String,
    val canonicalKey: String,
    val digitsOnly: String,
    val countryCode: String?,
    val isShortCode: Boolean,
    val isPrivateOrWithheld: Boolean,
    val isInvalid: Boolean
)

/**
 * Deterministic, provider-safe phone number normalization engine.
 *
 * Separates:
 * - [NormalizedPhoneIdentity.originalDialString] (never mutated for telecom dialing)
 * - [NormalizedPhoneIdentity.displayNumber] (user-facing locale formatting)
 * - [NormalizedPhoneIdentity.canonicalKey] (strict canonical key for reputation/block matching)
 *
 * Avoids broad 10-digit suffix matching across different country codes so unrelated numbers
 * (e.g., +44 vs +1 vs 7-digit local) never falsely collide.
 */
object PhoneNumberNormalizer {

    private val PRIVATE_TOKENS = setOf(
        "private",
        "unknown",
        "restricted",
        "withheld",
        "anonymous",
        "payphone",
        "unavailable",
        "-1",
        "-2",
        "-3"
    )

    private val DEFAULT_CALLING_CODE_BY_REGION = mapOf(
        "IN" to "91",
        "US" to "1",
        "CA" to "1",
        "GB" to "44",
        "AU" to "61",
        "DE" to "49",
        "FR" to "33",
        "JP" to "81",
        "SG" to "65",
        "AE" to "971"
    )

    fun normalize(
        rawInput: String?,
        defaultRegionIso: String = runCatching { Locale.getDefault().country.ifBlank { "US" } }.getOrDefault("US")
    ): NormalizedPhoneIdentity {
        val original = rawInput?.replace("\u0000", "")?.trim().orEmpty()
        if (original.isBlank() || original.lowercase(Locale.ROOT) in PRIVATE_TOKENS) {
            return NormalizedPhoneIdentity(
                originalDialString = original,
                displayNumber = if (original.equals("private", true) || original == "-1") "Private Number" else "Unknown Caller",
                canonicalKey = "",
                digitsOnly = "",
                countryCode = null,
                isShortCode = false,
                isPrivateOrWithheld = true,
                isInvalid = false
            )
        }

        // Convert non-ASCII Unicode digits (Devanagari, Arabic-Indic, Full-width, etc.) without changing dial symbols
        val sanitized = PhoneNumberSanitizer.sanitizePhoneNumber(original)
        // Strip DTMF pause/wait suffixes (e.g. ,1234 or ;567) only for canonical reputation lookup
        val baseDialPart = sanitized.substringBefore(',').substringBefore(';').trim()
        val hasPlus = baseDialPart.startsWith("+")
        val digits = baseDialPart.filter { it.isDigit() }

        if (digits.isEmpty() || baseDialPart.contains('*') || baseDialPart.contains('#')) {
            val isUssdOrService = baseDialPart.contains('*') || baseDialPart.contains('#')
            return NormalizedPhoneIdentity(
                originalDialString = original,
                displayNumber = original,
                canonicalKey = if (isUssdOrService) "svc:$baseDialPart" else "",
                digitsOnly = digits,
                countryCode = null,
                isShortCode = isUssdOrService,
                isPrivateOrWithheld = false,
                isInvalid = !isUssdOrService
            )
        }

        // Short codes (e.g. 1909, 56789, 100)
        if (!hasPlus && !baseDialPart.startsWith("00") && digits.length <= 6) {
            return NormalizedPhoneIdentity(
                originalDialString = original,
                displayNumber = original,
                canonicalKey = "short:$digits",
                digitsOnly = digits,
                countryCode = null,
                isShortCode = true,
                isPrivateOrWithheld = false,
                isInvalid = false
            )
        }

        if (digits.length < 3 || digits.length > 15) {
            return NormalizedPhoneIdentity(
                originalDialString = original,
                displayNumber = original,
                canonicalKey = "",
                digitsOnly = digits,
                countryCode = null,
                isShortCode = false,
                isPrivateOrWithheld = false,
                isInvalid = true
            )
        }

        val region = defaultRegionIso.uppercase(Locale.ROOT)
        val regionCallingCode = DEFAULT_CALLING_CODE_BY_REGION[region] ?: "1"

        // Try Android PhoneNumberUtils.formatNumberToE164 when available (real Android runtime)
        val platformE164 = try {
            PhoneNumberUtils.formatNumberToE164(baseDialPart, region)
        } catch (_: Throwable) {
            null
        }

        val (canonical, countryCode) = if (!platformE164.isNullOrBlank() && platformE164.startsWith("+")) {
            val e164Digits = platformE164.drop(1)
            platformE164 to inferCallingCode(e164Digits)
        } else {
            deriveCanonicalKey(baseDialPart, digits, hasPlus, region, regionCallingCode)
        }

        val display = PhoneNumberSanitizer.formatDisplayNumber(baseDialPart, region).ifBlank { original }

        return NormalizedPhoneIdentity(
            originalDialString = original,
            displayNumber = display,
            canonicalKey = canonical,
            digitsOnly = digits,
            countryCode = countryCode,
            isShortCode = false,
            isPrivateOrWithheld = false,
            isInvalid = canonical.isBlank()
        )
    }

    fun areCanonicalKeysEquivalent(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        return a == b
    }

    private fun deriveCanonicalKey(
        baseDialPart: String,
        digits: String,
        hasPlus: Boolean,
        region: String,
        regionCallingCode: String
    ): Pair<String, String?> {
        // Explicit international prefix (+ or 00)
        if (hasPlus) {
            val cc = inferCallingCode(digits)
            return "+$digits" to cc
        }
        if (baseDialPart.startsWith("00") && digits.length > 6) {
            val stripped = digits.drop(2)
            val cc = inferCallingCode(stripped)
            return "+$stripped" to cc
        }

        // Indian formats: 10-digit mobile/landline (6-9... or STD) or 0 + 10 digits or 91 + 10 digits
        if (region == "IN") {
            return when {
                digits.length == 10 && !digits.startsWith("0") -> "+91$digits" to "91"
                digits.length == 11 && digits.startsWith("0") -> "+91${digits.drop(1)}" to "91"
                digits.length == 12 && digits.startsWith("91") -> "+$digits" to "91"
                else -> "nat:$region:${digits.trimStart('0')}" to null
            }
        }

        // NANPA (US/CA): 10 digits or 1 + 10 digits
        if (region == "US" || region == "CA") {
            return when {
                digits.length == 10 && !digits.startsWith("0") -> "+1$digits" to "1"
                digits.length == 11 && digits.startsWith("1") -> "+$digits" to "1"
                else -> "nat:$region:${digits.trimStart('0')}" to null
            }
        }

        // Generic national handling for other regions:
        // If number already starts with default calling code and length >= 11, treat as E.164
        if (digits.startsWith(regionCallingCode) && digits.length >= regionCallingCode.length + 7) {
            return "+$digits" to regionCallingCode
        }
        if (digits.startsWith("0") && digits.length in 9..12) {
            return "+$regionCallingCode${digits.drop(1)}" to regionCallingCode
        }
        if (digits.length in 9..11) {
            return "+$regionCallingCode$digits" to regionCallingCode
        }
        return "nat:$region:$digits" to null
    }

    private fun inferCallingCode(e164Digits: String): String? {
        val threeDigit = listOf("971", "880", "977", "966", "353", "351")
        for (cc in threeDigit) if (e164Digits.startsWith(cc)) return cc
        val twoDigit = listOf("91", "44", "61", "49", "33", "81", "65", "86", "92", "55", "52", "34", "39")
        for (cc in twoDigit) if (e164Digits.startsWith(cc)) return cc
        if (e164Digits.startsWith("1") || e164Digits.startsWith("7")) return e164Digits.take(1)
        return null
    }
}
