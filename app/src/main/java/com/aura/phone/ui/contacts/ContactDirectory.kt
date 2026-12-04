package com.aura.phone.ui.contacts

import com.aura.phone.core.model.ContactItem
import java.text.Collator
import java.util.Locale

/** Derived from one immutable provider emission and shared by both root destinations. */
class ContactDirectory internal constructor(internal val contacts: List<ContactItem>) {
    internal val sections = ContactsSectionIndex.build(contacts, starredCount = 0, favoritesItemCount = 2)
    internal val favorites = contacts.filter { it.isStarred }.distinctBy { it.id to it.lookupKey }
    internal val phoneIndex = indexContactPhones(contacts)

    internal companion object {
        val Empty = ContactDirectory(emptyList())
    }
}

internal fun indexContactPhones(contacts: List<ContactItem>): Map<String, ContactItem> {
    val map = HashMap<String, ContactItem>(contacts.size * 2)
    contacts.forEach { contact ->
        contact.phones.forEach { phone ->
            val digits = phone.normalizedNumber.ifBlank { phone.number }.filter { it.isDigit() }
            if (digits.length >= 10) map[digits.takeLast(10)] = contact
            else if (digits.isNotEmpty()) map[digits] = contact
            if (phone.number.isNotBlank()) map[phone.number.trim()] = contact
        }
    }
    return map
}

internal fun sortDirectoryContacts(contacts: List<ContactItem>): List<ContactItem> {
    val collator = Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY }
    return contacts.sortedWith { a, b ->
        when {
            a.displayName == "Unnamed" && b.displayName != "Unnamed" -> 1
            b.displayName == "Unnamed" && a.displayName != "Unnamed" -> -1
            else -> collator.compare(a.displayName, b.displayName)
        }
    }
}
