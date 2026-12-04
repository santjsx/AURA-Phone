package com.aura.phone.core.contacts

import android.accounts.Account
import android.accounts.AccountManager
import android.content.ContentResolver
import android.content.Context
import android.os.Build
import android.provider.ContactsContract

data class ContactAccountOption(
    val name: String,
    val type: String,
    val label: String
) {
    val isLocalOrSim: Boolean
        get() = ContactAccountManager.isDeviceStorageType(type) || type.contains("sim", ignoreCase = true)
}

/**
 * Clean-room contact account resolver.
 * Filters upload-capable sync adapters (excluding read-only social/messaging adapters),
 * recognizes OEM phone-local account types, and respects Android 16+ system cloud defaults.
 */
object ContactAccountManager {

    private val DEVICE_STORAGE_TYPES = setOf("vnd.sec.contact.phone")

    fun isDeviceStorageType(accountType: String?): Boolean =
        accountType.isNullOrBlank() || accountType in DEVICE_STORAGE_TYPES

    fun formatAccountLabel(accountName: String?, accountType: String?): String {
        if (accountName.isNullOrBlank() || isDeviceStorageType(accountType)) {
            return "Device storage (Local)"
        }
        val type = accountType.orEmpty()
        return when {
            type == "com.google" -> "Google ($accountName)"
            type.contains("sim", ignoreCase = true) -> "SIM Card ($accountName)"
            else -> "$accountName ($type)"
        }
    }

    fun getAvailableAccounts(context: Context): List<ContactAccountOption> {
        val result = mutableListOf(
            ContactAccountOption(name = "", type = "", label = "Device storage (Local)")
        )
        runCatching {
            val allAccounts = AccountManager.get(context).accounts.toList()
            val uploadableTypes = ContentResolver.getSyncAdapterTypes()
                .filter { it.authority == ContactsContract.AUTHORITY && it.supportsUploading() }
                .map { it.accountType }
                .toSet()

            for (account in allAccounts) {
                if (account.type in uploadableTypes || account.type == "com.google") {
                    if (result.none { it.name == account.name && it.type == account.type }) {
                        result.add(
                            ContactAccountOption(
                                name = account.name,
                                type = account.type,
                                label = formatAccountLabel(account.name, account.type)
                            )
                        )
                    }
                }
            }
        }
        return result
    }

    /**
     * Queries Android 16+ system cloud default account via reflection/API guard so builds stay compatible
     * across SDK versions while preventing IllegalArgumentException on local/SIM writes when cloud default is enforced.
     */
    fun getSystemCloudDefaultAccount(context: Context): Account? {
        if (Build.VERSION.SDK_INT < 36) return null
        return runCatching {
            val defaultAccountClass = Class.forName("android.provider.ContactsContract\$RawContacts\$DefaultAccount")
            val method = defaultAccountClass.getMethod(
                "getDefaultAccountForNewContacts",
                ContentResolver::class.java
            )
            val stateObj = method.invoke(null, context.contentResolver) ?: return null
            val stateMethod = stateObj.javaClass.getMethod("getState")
            val stateValue = stateMethod.invoke(stateObj) as? Int ?: return null
            val cloudConst = Class.forName("android.provider.ContactsContract\$RawContacts\$DefaultAccount\$DefaultAccountAndState")
                .getField("DEFAULT_ACCOUNT_STATE_CLOUD")
                .getInt(null)
            if (stateValue == cloudConst) {
                stateObj.javaClass.getMethod("getAccount").invoke(stateObj) as? Account
            } else {
                null
            }
        }.getOrNull()
    }

    fun selectInitialAccountIndex(
        accounts: List<ContactAccountOption>,
        savedName: String,
        savedType: String,
        hasSavedChoice: Boolean,
        cloudDefaultName: String?,
        cloudDefaultType: String?
    ): Int {
        if (!hasSavedChoice && !cloudDefaultName.isNullOrBlank()) {
            val cloudIdx = accounts.indexOfFirst { it.name == cloudDefaultName && it.type == cloudDefaultType }
            if (cloudIdx >= 0) return cloudIdx
        }
        val savedIdx = accounts.indexOfFirst { it.name == savedName && it.type == savedType }
        return if (savedIdx >= 0) savedIdx else 0
    }

    fun withExistingAccount(
        accounts: List<ContactAccountOption>,
        name: String,
        type: String
    ): List<ContactAccountOption> {
        if (accounts.any { it.name == name && it.type == type }) return accounts
        return accounts + ContactAccountOption(name, type, formatAccountLabel(name, type))
    }
}
