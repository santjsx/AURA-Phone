package com.aura.phone.core.telecom

import android.content.Context
import android.net.Uri
import android.os.Build
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager

/**
 * High-performance, authoritative phone number sanitization and formatting engine.
 *
 * Enforces:
 * - Stripping zero-width characters (\u200B-\u200F, \uFEFF, \u0000)
 * - Stripping bidirectional control marks (\u202A-\u202E, \u2066-\u2069)
 * - Normalizing Unicode whitespace (\u00A0, \u2000-\u200A) to single spaces
 * - Converting full-width digits (\uFF10-\uFF19) to ASCII 0-9
 * - Converting Eastern Arabic-Indic digits (\u0660-\u0669) to ASCII 0-9
 * - Converting Perso-Arabic/Urdu digits (\u06F0-\u06F9) to ASCII 0-9
 * - Converting Devanagari digits (\u0966-\u096F) to ASCII 0-9
 * - Converting Bengali digits (\u09E6-\u09EF) to ASCII 0-9
 * - Mapping ITU E.161 vanity letters (A-Z) to dialpad digits (2-9)
 * - Preserving telephony control characters: +, *, #, ,, ;
 * - Bounding input length to 64 characters to prevent buffer exploits (EC-351..EC-375)
 */
object PhoneNumberSanitizer {

    private val BIDI_CONTROL_REGEX = "[\u200B-\u200F\uFEFF\u0000\u202A-\u202E\u2066-\u2069]".toRegex()
    private val LINE_WHITESPACE_REGEX = "[\r\n\t]".toRegex()
    private val UNICODE_SPACE_REGEX = "[\u00A0\u2000-\u200A\u3000 ]+".toRegex()

    fun sanitizePhoneNumber(input: String): String {
        if (input.isBlank()) return ""

        val stripped = input
            .replace(BIDI_CONTROL_REGEX, "")
            .replace(LINE_WHITESPACE_REGEX, "")
            .replace(UNICODE_SPACE_REGEX, " ")
            .trim()

        val sb = StringBuilder(stripped.length)
        for (ch in stripped) {
            when (ch) {
                // Full-width ASCII digits (０-９)
                in '\uFF10'..'\uFF19' -> sb.append((ch.code - 0xFF10 + '0'.code).toChar())
                // Full-width symbols (＋, －, ＃, ＊, （, ）)
                '\uFF0B' -> sb.append('+')
                '\uFF0D' -> sb.append('-')
                '\uFF03' -> sb.append('#')
                '\uFF0A' -> sb.append('*')
                '\uFF08' -> sb.append('(')
                '\uFF09' -> sb.append(')')
                // Eastern Arabic-Indic digits (٠-٩)
                in '\u0660'..'\u0669' -> sb.append((ch.code - 0x0660 + '0'.code).toChar())
                // Perso-Arabic / Urdu digits (۰-۹)
                in '\u06F0'..'\u06F9' -> sb.append((ch.code - 0x06F0 + '0'.code).toChar())
                // Devanagari digits (०-९)
                in '\u0966'..'\u096F' -> sb.append((ch.code - 0x0966 + '0'.code).toChar())
                // Bengali digits (০-৯)
                in '\u09E6'..'\u09EF' -> sb.append((ch.code - 0x09E6 + '0'.code).toChar())
                else -> {
                    val upper = ch.uppercaseChar()
                    when (upper) {
                        in 'A'..'C' -> sb.append('2')
                        in 'D'..'F' -> sb.append('3')
                        in 'G'..'I' -> sb.append('4')
                        in 'J'..'L' -> sb.append('5')
                        in 'M'..'O' -> sb.append('6')
                        in 'P'..'S' -> sb.append('7')
                        in 'T'..'V' -> sb.append('8')
                        in 'W'..'Z' -> sb.append('9')
                        else -> sb.append(ch)
                    }
                }
            }
        }
        return sb.toString().take(64)
    }

    fun formatDisplayNumber(dialedNumber: String, countryIso: String = "US"): String {
        if (dialedNumber.isBlank()) return ""
        // Preserve USSD codes (*#06#, *123#) and DTMF pause/wait (, and ;) verbatim
        if (dialedNumber.contains('*') || dialedNumber.contains('#') ||
            dialedNumber.contains(',') || dialedNumber.contains(';')) {
            return dialedNumber
        }
        return try {
            val formattedWithLocale = PhoneNumberUtils.formatNumber(dialedNumber, countryIso)
            if (formattedWithLocale != null && formattedWithLocale.filter { it.isDigit() } == dialedNumber.filter { it.isDigit() }) {
                formattedWithLocale
            } else {
                dialedNumber
            }
        } catch (_: Throwable) {
            dialedNumber
        }
    }

    /**
     * Checks whether [number] is recognized as a system emergency number using TelephonyManager on API 29+.
     */
    fun isEmergencyNumber(context: Context, number: String): Boolean {
        val sanitized = sanitizePhoneNumber(number)
        if (sanitized.isBlank()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            if (tm != null) {
                val detected = runCatching { tm.isEmergencyNumber(sanitized) }.getOrNull()
                if (detected != null) return detected
            }
        }
        return try {
            @Suppress("DEPRECATION")
            PhoneNumberUtils.isEmergencyNumber(sanitized)
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Builds an SMS Intent URI safely without interpreting '#' or '?' as URI fragment/query delimiters.
     */
    fun buildSmsUri(number: String): Uri = Uri.fromParts("sms", number.trim(), null)

    /**
     * Builds a tel: Intent URI safely preserving dialable characters and DTMF/USSD symbols.
     */
    fun buildTelUri(number: String): Uri = Uri.fromParts("tel", number.trim(), null)

    /**
     * Redacts phone numbers for diagnostics so PII never enters system logs.
     */
    fun redactForLog(number: String?): String {
        if (number.isNullOrBlank()) return "<empty>"
        val digits = number.filter { it.isDigit() }
        return if (digits.length <= 4) "***" else "***${digits.takeLast(4)}"
    }
}
