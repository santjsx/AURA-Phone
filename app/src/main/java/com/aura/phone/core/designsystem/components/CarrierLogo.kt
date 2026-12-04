package com.aura.phone.core.designsystem.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.core.content.ContextCompat
import com.aura.phone.R
import com.aura.phone.core.model.SimAccount
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

internal const val CARRIER_SIM_ASPECT_RATIO = 83f / 123f

enum class SupportedCarrier(
    @DrawableRes val drawableRes: Int,
    val displayName: String,
    val testTagSuffix: String
) {
    JIO(R.drawable.ic_sim_jio, "Jio SIM", "jio"),
    AIRTEL(R.drawable.ic_sim_airtel, "Airtel SIM", "airtel"),
    VI(R.drawable.ic_sim_vi, "Vi SIM", "vi"),
    BSNL(R.drawable.ic_sim_bsnl, "BSNL SIM", "bsnl")
}

/**
 * Pure presentation-layer carrier logo resolver.
 * Never infers a carrier from SIM slot indices or dialed phone numbers, and never requests permissions.
 */
object CarrierLogoResolver {

    private data class CachedResolution(val carrier: SupportedCarrier?)

    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    private val NON_INDIAN_VODAFONE_REGIONS = setOf(
        "uk", "gb", "de", "es", "it", "pt", "nl", "nz", "au", "ie", "gr", "ro", "tr", "za", "al", "cz", "hu", "eg"
    )
    private val GENERIC_LABELS = setOf(
        "sim", "sim1", "sim2", "esim", "phone", "mobile", "cellular",
        "card", "card1", "card2", "slot", "slot1", "slot2",
        "personal", "work", "business", "primary", "secondary", "default", "unknown"
    )

    private val JIO_MCC_MNC = buildSet {
        add("405840")
        for (mnc in 854..874) add("405$mnc")
    }

    private val AIRTEL_MCC_MNC = setOf(
        "40402", "40403", "40410", "40416", "40431", "40440", "40445", "40449",
        "40470", "40490", "40492", "40493", "40494", "40495", "40496", "40497", "40498",
        "40551", "40552", "40553", "40554", "40555", "40556"
    )

    private val VI_MCC_MNC = setOf(
        "40401", "40404", "40405", "40407", "40411", "40412", "40413", "40414",
        "40415", "40419", "40420", "40422", "40424", "40427", "40430", "40443",
        "40444", "40446", "40456", "40460", "40478", "40482", "40484", "40486",
        "40487", "40488", "40489"
    )

    private val BSNL_MCC_MNC = setOf(
        "40434", "40438", "40451", "40453", "40454", "40455", "40457", "40458",
        "40459", "40462", "40464", "40466", "40471", "40472", "40473", "40474",
        "40475", "40476", "40477", "40480", "40481"
    )

    private val accountCache = ConcurrentHashMap<String, CachedResolution>()

    fun clearCache() {
        accountCache.clear()
    }

    fun resolve(vararg candidates: String?, mccMnc: String? = null): SupportedCarrier? {
        var sawSpecificUnknownName = false
        for (raw in candidates) {
            val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            matchCarrierText(clean)?.let { return it }
            if (!isGenericOrNumericLabel(clean)) {
                sawSpecificUnknownName = true
            }
        }
        val cleanMccMnc = mccMnc?.filter { it.isDigit() }?.takeIf { it.length in 5..6 }
        if (!sawSpecificUnknownName && cleanMccMnc != null) {
            return matchMccMnc(cleanMccMnc)
        }
        return null
    }

    fun resolveForAccount(context: Context, account: SimAccount?): SupportedCarrier? {
        if (account == null) return null

        val hasPhoneStatePerm = runCatching {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
                PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        val cacheKey = buildString {
            append(account.id).append('|')
            append(account.label).append('|')
            append(account.handle?.id.orEmpty()).append('|')
            append(account.handle?.componentName?.flattenToShortString().orEmpty()).append('|')
            append(hasPhoneStatePerm)
        }
        accountCache[cacheKey]?.let { return it.carrier }

        val resolved = resolveUncached(context, account, hasPhoneStatePerm)
        if (accountCache.size >= 64) {
            accountCache.clear()
        }
        accountCache[cacheKey] = CachedResolution(resolved)
        return resolved
    }

    @SuppressLint("MissingPermission")
    private fun resolveUncached(
        context: Context,
        account: SimAccount,
        hasPhoneStatePerm: Boolean
    ): SupportedCarrier? {
        // Fast path: match explicit carrier label if already known
        matchCarrierText(account.label)?.let { return it }

        val handle = account.handle
        if (handle != null && hasPhoneStatePerm) {
            var subCarrierName: String? = null
            var subDisplayName: String? = null
            var mccMnc: String? = null
            var phoneAccountLabel: String? = null
            var phoneAccountShortDesc: String? = null

            runCatching {
                val telecom = context.getSystemService(TelecomManager::class.java)
                val phoneAccount = telecom?.getPhoneAccount(handle)
                phoneAccountLabel = phoneAccount?.label?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                phoneAccountShortDesc = phoneAccount?.shortDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            }

            runCatching {
                val tm = context.getSystemService(TelephonyManager::class.java)
                val sm = context.getSystemService(SubscriptionManager::class.java)
                val subInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val subId = tm?.getSubscriptionId(handle) ?: SubscriptionManager.INVALID_SUBSCRIPTION_ID
                    if (subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                        sm?.getActiveSubscriptionInfo(subId)
                    } else null
                } else {
                    val rawHandleId = handle.id.orEmpty()
                    if (rawHandleId.isNotEmpty()) {
                        sm?.activeSubscriptionInfoList.orEmpty().firstOrNull { info ->
                            info.iccId == rawHandleId || info.subscriptionId.toString() == rawHandleId
                        }
                    } else null
                }
                if (subInfo != null) {
                    subCarrierName = subInfo.carrierName?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                    subDisplayName = subInfo.displayName?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                    val mcc = subInfo.mccString.orEmpty().trim()
                    val mnc = subInfo.mncString.orEmpty().trim()
                    if (mcc.isNotEmpty() && mnc.isNotEmpty()) {
                        mccMnc = "$mcc$mnc"
                    }
                }
            }

            return resolve(
                subCarrierName,
                phoneAccountLabel,
                phoneAccountShortDesc,
                subDisplayName,
                account.label,
                mccMnc = mccMnc
            )
        }

        return resolve(account.label)
    }

    internal fun matchCarrierText(raw: String): SupportedCarrier? {
        val lower = raw.lowercase(Locale.ROOT).trim()
        if (lower.isEmpty()) return null

        val tokens = NON_ALNUM_REGEX.split(lower).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        val compact = tokens.joinToString("")

        // Reliance Jio
        if (
            tokens.any { it == "jio" || it == "jio4g" || it == "jio5g" || it == "jiotrue5g" || it == "reliancejio" } ||
            containsAdjacent(tokens, "reliance", "jio") ||
            compact.startsWith("jio") && tokens.firstOrNull()?.startsWith("jio") == true
        ) {
            return SupportedCarrier.JIO
        }

        // Bharti Airtel
        if (
            tokens.any { it == "airtel" || it.startsWith("airtel") || it == "bhartiairtel" } ||
            containsAdjacent(tokens, "bharti", "airtel")
        ) {
            return SupportedCarrier.AIRTEL
        }

        // BSNL (Bharat Sanchar Nigam Limited / CellOne)
        if (
            tokens.any { it == "bsnl" || it.startsWith("bsnl") || it == "cellone" } ||
            containsAdjacent(tokens, "bharat", "sanchar")
        ) {
            return SupportedCarrier.BSNL
        }

        // Vi (Vodafone Idea) — word-boundary safe so "virgin", "viber", "ideal", "Vodafone UK" never false-match
        val hasForeignVodafoneRegion = tokens.any { it in NON_INDIAN_VODAFONE_REGIONS } &&
            tokens.none { it == "india" || it == "in" || it == "idea" || it == "vi" }
        if (
            tokens.any {
                it == "vi" || it == "vi4g" || it == "vi5g" ||
                    it == "vil" || it == "vodafoneidea" || it == "idea" ||
                    (it == "vodafone" && !hasForeignVodafoneRegion)
            } ||
            containsAdjacent(tokens, "vodafone", "idea") ||
            containsAdjacent(tokens, "vi", "india")
        ) {
            return SupportedCarrier.VI
        }

        return null
    }

    internal fun matchMccMnc(digits: String): SupportedCarrier? = when (digits) {
        in JIO_MCC_MNC -> SupportedCarrier.JIO
        in AIRTEL_MCC_MNC -> SupportedCarrier.AIRTEL
        in VI_MCC_MNC -> SupportedCarrier.VI
        in BSNL_MCC_MNC -> SupportedCarrier.BSNL
        else -> null
    }

    private fun containsAdjacent(tokens: List<String>, first: String, second: String): Boolean {
        for (i in 0 until tokens.size - 1) {
            if (tokens[i] == first && tokens[i + 1] == second) return true
        }
        return false
    }

    private fun isGenericOrNumericLabel(label: String): Boolean {
        val tokens = NON_ALNUM_REGEX.split(label.lowercase(Locale.ROOT)).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return true
        if (tokens.all { it.all { ch -> ch.isDigit() } }) return true
        val compact = tokens.joinToString("")
        if (compact in GENERIC_LABELS) return true
        return tokens.all { token -> token in GENERIC_LABELS || token.all { it.isDigit() } }
    }
}

@Composable
fun SimOrCarrierIcon(
    account: SimAccount?,
    height: Dp,
    fallbackTint: Color,
    modifier: Modifier = Modifier,
    contentDescription: String? = null
) {
    val context = LocalContext.current
    val carrier = remember(account?.id, account?.label, account?.handle) {
        CarrierLogoResolver.resolveForAccount(context, account)
    }
    Box(
        modifier = modifier
            .width(height * 0.82f)
            .height(height),
        contentAlignment = Alignment.Center
    ) {
        if (carrier != null) {
            Image(
                painter = painterResource(id = carrier.drawableRes),
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(height)
                    .aspectRatio(CARRIER_SIM_ASPECT_RATIO)
                    .testTag("carrier_logo_${carrier.testTagSuffix}")
            )
        } else {
            LineIcon(
                iconRes = R.drawable.ic_line_sim,
                contentDescription = contentDescription,
                tint = fallbackTint,
                modifier = Modifier
                    .size(height * 0.85f)
                    .testTag("carrier_logo_fallback")
            )
        }
    }
}
