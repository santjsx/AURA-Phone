package com.aura.phone.core.contacts

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import com.aura.phone.R
import com.aura.phone.core.model.CallRecord
import com.aura.phone.core.model.ContactItem
import com.aura.phone.ui.MainActivity

data class RankedFrequentContact(
    val number: String,
    val displayName: String,
    val callCount: Int,
    val latestTimestampMillis: Long
)

/**
 * Clean-room frequent caller ranker over the trailing 90 days, strictly excluding
 * MMI/USSD service codes (* or #) and private/blank numbers.
 */
object FrequentContactsRanker {
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun rankTopContacts(
        records: List<CallRecord>,
        contacts: List<ContactItem>,
        nowMillis: Long = System.currentTimeMillis(),
        limit: Int = 3,
        windowDays: Int = 90
    ): List<RankedFrequentContact> {
        if (records.isEmpty() || limit <= 0) return emptyList()
        val cutoffMillis = nowMillis - windowDays.toLong() * DAY_MS

        val contactNameByKey = HashMap<String, String>(contacts.size * 2)
        for (c in contacts) {
            for (p in c.phones) {
                val digits = p.normalizedNumber.ifBlank { p.number }.filter { it.isDigit() }
                if (digits.length >= 10) {
                    contactNameByKey[digits.takeLast(10)] = c.displayName
                } else if (digits.isNotEmpty()) {
                    contactNameByKey[digits] = c.displayName
                }
            }
        }

        data class Bucket(
            var latestNumber: String,
            var displayName: String,
            var count: Int,
            var latestTs: Long
        )

        val buckets = LinkedHashMap<String, Bucket>()
        for (record in records) {
            if (record.timestampMillis < cutoffMillis) continue
            val raw = record.number.trim()
            if (raw.isEmpty() || raw.contains('*') || raw.contains('#')) continue
            val digits = raw.filter { it.isDigit() }
            if (digits.isEmpty()) continue
            val key = if (digits.length >= 10) digits.takeLast(10) else digits
            val resolvedName = contactNameByKey[key]
                ?: record.cachedName?.takeIf { it.isNotBlank() }
                ?: raw

            val existing = buckets[key]
            if (existing == null) {
                buckets[key] = Bucket(
                    latestNumber = raw,
                    displayName = resolvedName,
                    count = 1,
                    latestTs = record.timestampMillis
                )
            } else {
                existing.count += 1
                if (record.timestampMillis > existing.latestTs) {
                    existing.latestTs = record.timestampMillis
                    existing.latestNumber = raw
                    existing.displayName = resolvedName
                }
            }
        }

        return buckets.values
            .sortedWith(compareByDescending<Bucket> { it.count }.thenByDescending { it.latestTs })
            .take(limit)
            .map {
                RankedFrequentContact(
                    number = it.latestNumber,
                    displayName = it.displayName,
                    callCount = it.count,
                    latestTimestampMillis = it.latestTs
                )
            }
    }
}

/**
 * Manages OS launcher dynamic shortcuts (Dialpad + top 3 frequent contacts when permitted).
 */
object FrequentContactsShortcutManager {
    private const val TAG = "AuraShortcuts"

    fun syncShortcuts(
        context: Context,
        enabled: Boolean,
        records: List<CallRecord>,
        contacts: List<ContactItem>
    ) {
        val shortcutManager = context.getSystemService(ShortcutManager::class.java) ?: return
        val hasCallPhone = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val dialpadShortcut = ShortcutInfo.Builder(context, "aura_shortcut_dialpad")
            .setShortLabel("Dialpad")
            .setLongLabel("Open Dialpad")
            .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:"), context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
            .setRank(0)
            .build()

        val shortcuts = mutableListOf(dialpadShortcut)
        if (enabled && hasCallPhone) {
            val ranked = FrequentContactsRanker.rankTopContacts(records, contacts, limit = 3)
            ranked.forEachIndexed { idx, item ->
                val callIntent = Intent(Intent.ACTION_CALL, Uri.fromParts("tel", item.number, null)).apply {
                    setClass(context, MainActivity::class.java)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                shortcuts.add(
                    ShortcutInfo.Builder(context, "aura_shortcut_freq_$idx")
                        .setShortLabel(item.displayName.take(25))
                        .setLongLabel("Call ${item.displayName}")
                        .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
                        .setIntent(callIntent)
                        .setRank(idx + 1)
                        .build()
                )
            }
        }

        runCatching {
            shortcutManager.dynamicShortcuts = shortcuts
        }.onFailure {
            Log.w(TAG, "Failed syncing dynamic launcher shortcuts", it)
        }
    }
}
