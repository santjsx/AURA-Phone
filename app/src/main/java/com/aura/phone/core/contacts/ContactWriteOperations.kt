package com.aura.phone.core.contacts

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.util.Log
import androidx.core.content.ContextCompat
import com.aura.phone.core.settings.ContactNameFormat

data class EditableContactPhone(
    val number: String,
    val type: Int = ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
    val label: String = ""
)

data class EditableContactEmail(
    val address: String,
    val type: Int = ContactsContract.CommonDataKinds.Email.TYPE_HOME,
    val label: String = ""
)

data class EditableContactDraft(
    val contactId: Long? = null,
    val rawContactId: Long? = null,
    val lookupKey: String? = null,
    val accountName: String = "",
    val accountType: String = "",
    val prefix: String = "",
    val firstName: String = "",
    val middleName: String = "",
    val surname: String = "",
    val suffix: String = "",
    val nickname: String = "",
    val phones: List<EditableContactPhone> = listOf(EditableContactPhone("")),
    val emails: List<EditableContactEmail> = emptyList(),
    val company: String = "",
    val jobTitle: String = "",
    val address: String = "",
    val notes: String = "",
    val photoUri: String? = null,
    val photoBytes: ByteArray? = null,
    val removePhoto: Boolean = false,
    val customRingtoneUri: String? = null,
    val starred: Boolean = false
)

data class ContactDetailsFull(
    val contactId: Long,
    val lookupKey: String,
    val rawContactId: Long?,
    val displayName: String,
    val draft: EditableContactDraft
)

/**
 * Clean-room ContactsContract read/write batch helper scoped strictly to the target raw contact.
 */
internal object ContactWriteOperations {
    private const val TAG = "AuraContactWriteOps"

    fun formatStructuredName(
        prefix: String = "",
        firstName: String = "",
        middleName: String = "",
        surname: String = "",
        suffix: String = "",
        nickname: String = "",
        company: String = "",
        format: ContactNameFormat = ContactNameFormat.FIRST_SURNAME
    ): String {
        val pre = prefix.trim()
        val first = firstName.trim()
        val middle = middleName.trim()
        val family = surname.trim()
        val suf = suffix.trim()

        val assembled = when (format) {
            ContactNameFormat.FIRST_SURNAME -> listOf(pre, first, family, suf)
                .filter { it.isNotEmpty() }.joinToString(" ")
            ContactNameFormat.FIRST_MIDDLE_SURNAME -> listOf(pre, first, middle, family, suf)
                .filter { it.isNotEmpty() }.joinToString(" ")
            ContactNameFormat.SURNAME_COMMA_FIRST -> {
                val given = listOf(pre, first, middle, suf).filter { it.isNotEmpty() }.joinToString(" ")
                when {
                    family.isNotEmpty() && given.isNotEmpty() -> "$family, $given"
                    family.isNotEmpty() -> family
                    else -> given
                }
            }
            ContactNameFormat.SURNAME_FIRST -> listOf(family, first, suf)
                .filter { it.isNotEmpty() }.joinToString(" ")
            ContactNameFormat.SURNAME_FIRST_MIDDLE -> listOf(family, first, middle, suf)
                .filter { it.isNotEmpty() }.joinToString(" ")
        }
        return assembled.ifBlank {
            nickname.trim().ifBlank { company.trim() }
        }
    }

    fun loadFullContactDetails(context: Context, contactId: Long): ContactDetailsFull? {
        if (contactId <= 0L) return null
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        val resolver = context.contentResolver
        var lookupKey = ""
        var displayName = ""
        var photoUri: String? = null
        var ringtoneUri: String? = null
        var starred = false

        try {
            val contactUri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            resolver.query(
                contactUri,
                arrayOf(
                    ContactsContract.Contacts.LOOKUP_KEY,
                    ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                    ContactsContract.Contacts.PHOTO_URI,
                    ContactsContract.Contacts.CUSTOM_RINGTONE,
                    ContactsContract.Contacts.STARRED
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                lookupKey = cursor.getString(0).orEmpty()
                displayName = cursor.getString(1).orEmpty()
                photoUri = cursor.getString(2)?.takeIf { it.isNotBlank() }
                ringtoneUri = cursor.getString(3)?.takeIf { it.isNotBlank() }
                starred = cursor.getInt(4) == 1
            } ?: return null
        } catch (e: Exception) {
            Log.w(TAG, "Failed reading contact header", e)
            return null
        }

        val rawContacts = mutableListOf<Triple<Long, String, String>>()
        try {
            resolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(
                    ContactsContract.RawContacts._ID,
                    ContactsContract.RawContacts.ACCOUNT_NAME,
                    ContactsContract.RawContacts.ACCOUNT_TYPE
                ),
                "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
                arrayOf(contactId.toString()),
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val rawId = cursor.getLong(0)
                    val accName = cursor.getString(1).orEmpty()
                    val accType = cursor.getString(2).orEmpty()
                    rawContacts.add(Triple(rawId, accName, accType))
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed querying raw contacts", e)
        }

        val primaryRaw = rawContacts.firstOrNull { !it.third.contains("whatsapp", ignoreCase = true) }
            ?: rawContacts.firstOrNull()
        val rawContactId = primaryRaw?.first
        val accountName = primaryRaw?.second.orEmpty()
        val accountType = primaryRaw?.third.orEmpty()

        var prefix = ""
        var firstName = ""
        var middleName = ""
        var surname = ""
        var suffix = ""
        var nickname = ""
        val phones = mutableListOf<EditableContactPhone>()
        val emails = mutableListOf<EditableContactEmail>()
        var company = ""
        var jobTitle = ""
        var address = ""
        var notes = ""

        val dataSelection = if (rawContactId != null) {
            "${ContactsContract.Data.RAW_CONTACT_ID} = ?"
        } else {
            "${ContactsContract.Data.CONTACT_ID} = ?"
        }
        val dataArgs = arrayOf((rawContactId ?: contactId).toString())

        try {
            resolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.Data.DATA1,
                    ContactsContract.Data.DATA2,
                    ContactsContract.Data.DATA3,
                    ContactsContract.Data.DATA4,
                    ContactsContract.Data.DATA5,
                    ContactsContract.Data.DATA6
                ),
                dataSelection,
                dataArgs,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val mime = cursor.getString(0) ?: continue
                    val d1 = cursor.getString(1).orEmpty()
                    val d2 = cursor.getString(2).orEmpty()
                    val d3 = cursor.getString(3).orEmpty()
                    val d4 = cursor.getString(4).orEmpty()
                    val d5 = cursor.getString(5).orEmpty()
                    val d6 = cursor.getString(6).orEmpty()
                    when (mime) {
                        ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE -> {
                            if (firstName.isBlank()) firstName = d2
                            if (surname.isBlank()) surname = d3
                            if (prefix.isBlank()) prefix = d4
                            if (middleName.isBlank()) middleName = d5
                            if (suffix.isBlank()) suffix = d6
                        }
                        ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE -> {
                            if (nickname.isBlank()) nickname = d1
                        }
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> {
                            if (d1.isNotBlank()) {
                                val type = d2.toIntOrNull() ?: ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                                phones.add(EditableContactPhone(number = d1, type = type, label = d3))
                            }
                        }
                        ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE -> {
                            if (d1.isNotBlank()) {
                                val type = d2.toIntOrNull() ?: ContactsContract.CommonDataKinds.Email.TYPE_HOME
                                emails.add(EditableContactEmail(address = d1, type = type, label = d3))
                            }
                        }
                        ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE -> {
                            if (company.isBlank()) company = d1
                            if (jobTitle.isBlank()) jobTitle = d4
                        }
                        ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE -> {
                            if (address.isBlank()) address = d1
                        }
                        ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE -> {
                            if (notes.isBlank()) notes = d1
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed reading contact data rows", e)
        }

        val draft = EditableContactDraft(
            contactId = contactId,
            rawContactId = rawContactId,
            lookupKey = lookupKey,
            accountName = accountName,
            accountType = accountType,
            prefix = prefix,
            firstName = firstName,
            middleName = middleName,
            surname = surname,
            suffix = suffix,
            nickname = nickname,
            phones = phones.ifEmpty { listOf(EditableContactPhone("")) },
            emails = emails,
            company = company,
            jobTitle = jobTitle,
            address = address,
            notes = notes,
            photoUri = photoUri,
            customRingtoneUri = ringtoneUri,
            starred = starred
        )
        return ContactDetailsFull(
            contactId = contactId,
            lookupKey = lookupKey,
            rawContactId = rawContactId,
            displayName = displayName.ifBlank {
                formatStructuredName(prefix, firstName, middleName, surname, suffix, nickname, company)
            }.ifBlank { phones.firstOrNull()?.number ?: "Unnamed" },
            draft = draft
        )
    }

    fun createContact(context: Context, draft: EditableContactDraft): Long? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        val ops = ArrayList<ContentProviderOperation>()
        val rawBuilder = ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
        if (draft.accountName.isNotBlank() && draft.accountType.isNotBlank()) {
            rawBuilder.withValue(ContactsContract.RawContacts.ACCOUNT_NAME, draft.accountName)
            rawBuilder.withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, draft.accountType)
        } else {
            rawBuilder.withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
            rawBuilder.withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
        }
        rawBuilder.withValue(ContactsContract.RawContacts.STARRED, if (draft.starred) 1 else 0)
        ops.add(rawBuilder.build())

        appendDataInsertOps(
            ops = ops,
            rawContactBackRefIndex = 0,
            rawContactId = null,
            draft = draft,
            includePhoto = draft.photoBytes != null
        )

        return try {
            val results = context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            val rawUri = results.firstOrNull()?.uri ?: return null
            val rawId = ContentUris.parseId(rawUri)
            val contactId = queryContactIdForRawContact(context, rawId)
            if (contactId != null && (!draft.customRingtoneUri.isNullOrBlank() || draft.starred)) {
                updateContactFlags(context, contactId, draft.customRingtoneUri, draft.starred)
            }
            contactId
        } catch (e: Exception) {
            Log.e(TAG, "Failed creating contact", e)
            null
        }
    }

    fun updateContact(context: Context, draft: EditableContactDraft): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        val targetContactId = draft.contactId
        val targetRawId = draft.rawContactId
            ?: targetContactId?.let { queryWritableRawContactId(context, it) }
            ?: return false

        val ops = ArrayList<ContentProviderOperation>()
        val replaceableMimes = buildList {
            add(ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
            add(ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE)
            add(ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
            add(ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
            add(ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE)
            add(ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE)
            add(ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE)
            if (draft.removePhoto || draft.photoBytes != null) {
                add(ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE)
            }
        }
        val placeholders = replaceableMimes.joinToString(",") { "?" }
        ops.add(
            ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
                .withSelection(
                    "${ContactsContract.Data.RAW_CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} IN ($placeholders)",
                    arrayOf(targetRawId.toString()) + replaceableMimes.toTypedArray()
                )
                .build()
        )

        appendDataInsertOps(
            ops = ops,
            rawContactBackRefIndex = null,
            rawContactId = targetRawId,
            draft = draft,
            includePhoto = draft.photoBytes != null && !draft.removePhoto
        )

        return try {
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            if (targetContactId != null) {
                updateContactFlags(context, targetContactId, draft.customRingtoneUri, draft.starred)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed updating contact $targetContactId", e)
            false
        }
    }

    fun deleteContact(context: Context, contactId: Long): Boolean {
        if (contactId <= 0L) return false
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        return try {
            val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            context.contentResolver.delete(uri, null, null) > 0
        } catch (e: Exception) {
            Log.e(TAG, "Failed deleting contact $contactId", e)
            false
        }
    }

    fun updateContactRingtone(context: Context, contactId: Long, ringtoneUri: String?): Boolean {
        if (contactId <= 0L) return false
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        return try {
            val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            val values = ContentValues().apply {
                put(ContactsContract.Contacts.CUSTOM_RINGTONE, ringtoneUri?.takeIf { it.isNotBlank() })
            }
            context.contentResolver.update(uri, values, null, null) > 0
        } catch (e: Exception) {
            Log.e(TAG, "Failed updating ringtone for contact $contactId", e)
            false
        }
    }

    private fun updateContactFlags(
        context: Context,
        contactId: Long,
        ringtoneUri: String?,
        starred: Boolean
    ) {
        runCatching {
            val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            val values = ContentValues().apply {
                put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0)
                put(ContactsContract.Contacts.CUSTOM_RINGTONE, ringtoneUri?.takeIf { it.isNotBlank() })
            }
            context.contentResolver.update(uri, values, null, null)
        }
    }

    private fun queryContactIdForRawContact(context: Context, rawId: Long): Long? {
        return try {
            context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts.CONTACT_ID),
                "${ContactsContract.RawContacts._ID} = ?",
                arrayOf(rawId.toString()),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0).takeIf { it > 0L } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryWritableRawContactId(context: Context, contactId: Long): Long? {
        return try {
            context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.ACCOUNT_TYPE),
                "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
                arrayOf(contactId.toString()),
                null
            )?.use { cursor ->
                var fallbackId: Long? = null
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val type = cursor.getString(1).orEmpty()
                    if (fallbackId == null) fallbackId = id
                    if (!type.contains("whatsapp", ignoreCase = true)) {
                        return id
                    }
                }
                fallbackId
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun appendDataInsertOps(
        ops: MutableList<ContentProviderOperation>,
        rawContactBackRefIndex: Int?,
        rawContactId: Long?,
        draft: EditableContactDraft,
        includePhoto: Boolean
    ) {
        fun newDataInsert(mimeType: String): ContentProviderOperation.Builder {
            return ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).apply {
                if (rawContactBackRefIndex != null) {
                    withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactBackRefIndex)
                } else if (rawContactId != null) {
                    withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                }
                withValue(ContactsContract.Data.MIMETYPE, mimeType)
            }
        }

        val hasAnyName = draft.prefix.isNotBlank() ||
            draft.firstName.isNotBlank() ||
            draft.middleName.isNotBlank() ||
            draft.surname.isNotBlank() ||
            draft.suffix.isNotBlank()
        if (hasAnyName) {
            val fullName = formatStructuredName(
                prefix = draft.prefix,
                firstName = draft.firstName,
                middleName = draft.middleName,
                surname = draft.surname,
                suffix = draft.suffix
            )
            ops.add(
                newDataInsert(ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, fullName)
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.PREFIX, draft.prefix.trim())
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, draft.firstName.trim())
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.MIDDLE_NAME, draft.middleName.trim())
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME, draft.surname.trim())
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.SUFFIX, draft.suffix.trim())
                    .build()
            )
        }

        if (draft.nickname.isNotBlank()) {
            ops.add(
                newDataInsert(ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Nickname.NAME, draft.nickname.trim())
                    .build()
            )
        }

        draft.phones
            .mapNotNull { phone -> phone.number.trim().takeIf { it.isNotEmpty() }?.let { phone.copy(number = it) } }
            .distinctBy { it.number }
            .forEach { phone ->
                val builder = newDataInsert(ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone.number)
                    .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, phone.type)
                if (phone.type == ContactsContract.CommonDataKinds.Phone.TYPE_CUSTOM && phone.label.isNotBlank()) {
                    builder.withValue(ContactsContract.CommonDataKinds.Phone.LABEL, phone.label.trim())
                }
                ops.add(builder.build())
            }

        draft.emails
            .mapNotNull { email -> email.address.trim().takeIf { it.isNotEmpty() }?.let { email.copy(address = it) } }
            .distinctBy { it.address }
            .forEach { email ->
                val builder = newDataInsert(ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email.address)
                    .withValue(ContactsContract.CommonDataKinds.Email.TYPE, email.type)
                if (email.type == ContactsContract.CommonDataKinds.Email.TYPE_CUSTOM && email.label.isNotBlank()) {
                    builder.withValue(ContactsContract.CommonDataKinds.Email.LABEL, email.label.trim())
                }
                ops.add(builder.build())
            }

        if (draft.company.isNotBlank() || draft.jobTitle.isNotBlank()) {
            ops.add(
                newDataInsert(ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Organization.COMPANY, draft.company.trim())
                    .withValue(ContactsContract.CommonDataKinds.Organization.TITLE, draft.jobTitle.trim())
                    .withValue(ContactsContract.CommonDataKinds.Organization.TYPE, ContactsContract.CommonDataKinds.Organization.TYPE_WORK)
                    .build()
            )
        }

        if (draft.address.isNotBlank()) {
            ops.add(
                newDataInsert(ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS, draft.address.trim())
                    .withValue(ContactsContract.CommonDataKinds.StructuredPostal.TYPE, ContactsContract.CommonDataKinds.StructuredPostal.TYPE_HOME)
                    .build()
            )
        }

        if (draft.notes.isNotBlank()) {
            ops.add(
                newDataInsert(ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Note.NOTE, draft.notes.trim())
                    .build()
            )
        }

        val photoBytes = draft.photoBytes
        if (includePhoto && photoBytes != null && photoBytes.isNotEmpty()) {
            ops.add(
                newDataInsert(ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Photo.PHOTO, photoBytes)
                    .build()
            )
        }
    }
}
