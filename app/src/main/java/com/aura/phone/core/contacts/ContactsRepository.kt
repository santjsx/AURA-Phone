package com.aura.phone.core.contacts

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import android.util.Log
import androidx.core.content.ContextCompat
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.core.screening.PhoneNumberNormalizer
import com.aura.phone.core.telecom.PhoneNumberSanitizer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MyProfileCard(
    val displayName: String,
    val photoUri: String?,
    val phoneNumbers: List<String>
)

data class ContactGroupItem(
    val id: Long,
    val title: String,
    val accountType: String?
)

enum class ContactResolutionState {
    RESOLVING,
    SAVED_CONTACT,
    UNSAVED_NUMBER,
    PRIVATE_OR_UNAVAILABLE,
    PERMISSION_UNAVAILABLE,
    LOOKUP_FAILED
}

data class ResolvedContactIdentity(
    val displayName: String,
    val numberLabel: String?,
    val lookupKey: String?,
    val photoUri: String?,
    val contactId: Long? = null,
    val lookupUri: String? = null
)

sealed interface ContactLookupOutcome {
    data class SavedContact(val identity: ResolvedContactIdentity) : ContactLookupOutcome
    data object UnsavedNumber : ContactLookupOutcome
    data object PrivateOrUnavailable : ContactLookupOutcome
    data object PermissionUnavailable : ContactLookupOutcome
    data object LookupFailed : ContactLookupOutcome
}

interface ContactsFastCache {
    fun peekContactByNumber(number: String): ResolvedContactIdentity?
}

interface ContactsRepository {
    fun getContacts(): Flow<List<ContactItem>>
    fun getStarredContacts(): Flow<List<ContactItem>>
    suspend fun toggleStar(contactId: Long, isStarred: Boolean): Boolean
    suspend fun isContact(number: String): Boolean
    suspend fun findLookupKeyByNumber(number: String): String?
    suspend fun findContactNameByNumber(number: String): String? = null
    suspend fun findPhotoUriByNumber(number: String): String? = null
    suspend fun resolveContactIdentityByNumber(number: String): ResolvedContactIdentity? = null
    suspend fun lookupContactByNumber(number: String): ContactLookupOutcome {
        val norm = PhoneNumberNormalizer.normalize(number)
        if (norm.isPrivateOrWithheld || norm.originalDialString.isBlank()) {
            return ContactLookupOutcome.PrivateOrUnavailable
        }
        val resolved = resolveContactIdentityByNumber(number)
        return if (resolved != null) {
            ContactLookupOutcome.SavedContact(resolved)
        } else {
            ContactLookupOutcome.UnsavedNumber
        }
    }
    suspend fun getMyProfile(): MyProfileCard? = null
    suspend fun getContactGroups(): List<ContactGroupItem> = emptyList()
    suspend fun loadFullContactDetails(contactId: Long): ContactDetailsFull? = null
    suspend fun createContact(draft: EditableContactDraft): Long? = null
    suspend fun updateContact(draft: EditableContactDraft): Boolean = false
    suspend fun deleteContact(contactId: Long): Boolean = false
    suspend fun updateContactRingtone(contactId: Long, ringtoneUri: String?): Boolean = false
}

class SystemContactsRepository(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ContactsRepository, ContactsFastCache {

    companion object {
        private const val TAG = "AuraContactsRepo"
        private const val OBSERVER_COALESCE_MS = 80L
        private val BIDI_CONTROL_REGEX = "[\u200B-\u200F\uFEFF\u0000\u202A-\u202E\u2066-\u2069]".toRegex()
        private val WHITESPACE_REGEX = "[\u00A0\u2000-\u200A\u3000 ]+".toRegex()

        private val PROJECTION = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.LABEL,
            ContactsContract.CommonDataKinds.Phone.STARRED,
            ContactsContract.CommonDataKinds.Phone.LAST_TIME_CONTACTED
        )
    }

    private val repoScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val stateLock = Any()
    private val allContactsFlow = MutableStateFlow<List<ContactItem>>(emptyList())
    private val starredContactsFlow = MutableStateFlow<List<ContactItem>>(emptyList())
    private val typeLabelCache = HashMap<Int, String>(16)
    @Volatile private var phoneIndex: Map<String, ResolvedContactIdentity> = emptyMap()
    @Volatile private var phoneIndexDirty = false
    @Volatile private var allContactsInitialized = false
    @Volatile private var starredInitialized = false
    @Volatile private var observerRegistered = false
    private var allRefreshJob: Job? = null
    private var starredRefreshJob: Job? = null
    private var observerDebounceJob: Job? = null

    private val contactsObserver = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean) {
            phoneIndexDirty = true
            synchronized(stateLock) {
                observerDebounceJob?.cancel()
                observerDebounceJob = repoScope.launch {
                    delay(OBSERVER_COALESCE_MS)
                    refreshContacts()
                }
            }
        }
    }

    private fun hasReadContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

    private fun ensureObserverRegistered() {
        if (!hasReadContactsPermission()) {
            clearCachesOnPermissionRevoked()
            return
        }
        if (observerRegistered) return
        synchronized(stateLock) {
            if (observerRegistered) return
            val ok = try {
                context.contentResolver?.registerContentObserver(ContactsContract.AUTHORITY_URI, true, contactsObserver)
                true
            } catch (_: SecurityException) {
                false
            } catch (_: Exception) {
                false
            }
            observerRegistered = ok
        }
    }

    private fun clearCachesOnPermissionRevoked() {
        synchronized(stateLock) {
            if (observerRegistered) {
                runCatching { context.contentResolver?.unregisterContentObserver(contactsObserver) }
                observerRegistered = false
            }
            allRefreshJob?.cancel()
            starredRefreshJob?.cancel()
            observerDebounceJob?.cancel()
            allContactsInitialized = false
            starredInitialized = false
            allContactsFlow.value = emptyList()
            starredContactsFlow.value = emptyList()
            phoneIndex = emptyMap()
        }
    }

    fun peekContacts(): List<ContactItem> {
        if (!hasReadContactsPermission()) {
            clearCachesOnPermissionRevoked()
            return emptyList()
        }
        return allContactsFlow.value
    }

    fun warmCache() {
        if (!hasReadContactsPermission()) {
            clearCachesOnPermissionRevoked()
            return
        }
        ensureObserverRegistered()
        if (!allContactsInitialized) {
            allContactsInitialized = true
            launchRefreshAll()
        }
    }

    fun refreshContacts() {
        if (!hasReadContactsPermission()) {
            clearCachesOnPermissionRevoked()
            return
        }
        ensureObserverRegistered()
        if (allContactsInitialized || allContactsFlow.subscriptionCount.value > 0) {
            launchRefreshAll()
        }
        if (starredInitialized || starredContactsFlow.subscriptionCount.value > 0) {
            launchRefreshStarred()
        }
    }

    private fun launchRefreshAll() {
        synchronized(stateLock) {
            allRefreshJob?.cancel()
            allRefreshJob = repoScope.launch {
                val list = queryContacts(starredOnly = false)
                allContactsFlow.value = list
                rebuildPhoneIndex(list)
                if (starredInitialized || starredContactsFlow.subscriptionCount.value > 0) {
                    starredContactsFlow.value = list.filter { it.isStarred }
                }
            }
        }
    }

    private fun launchRefreshStarred() {
        synchronized(stateLock) {
            starredRefreshJob?.cancel()
            starredRefreshJob = repoScope.launch {
                starredContactsFlow.value = queryContacts(starredOnly = true)
            }
        }
    }

    override fun peekContactByNumber(number: String): ResolvedContactIdentity? {
        if (!hasReadContactsPermission()) return null
        val norm = PhoneNumberNormalizer.normalize(number)
        if (norm.isPrivateOrWithheld || norm.originalDialString.isBlank()) return null
        val index = phoneIndex
        if (index.isEmpty()) return null
        if (norm.canonicalKey.isNotBlank()) {
            index[norm.canonicalKey]?.let { return it }
        }
        if (norm.digitsOnly.length >= 10) {
            index[norm.digitsOnly.takeLast(10)]?.let { return it }
        } else if (norm.digitsOnly.isNotEmpty()) {
            index[norm.digitsOnly]?.let { return it }
        }
        return index[norm.originalDialString.trim()]
    }

    private fun rebuildPhoneIndex(contacts: List<ContactItem>) {
        if (contacts.isEmpty()) {
            phoneIndex = emptyMap()
            phoneIndexDirty = false
            return
        }
        val map = HashMap<String, ResolvedContactIdentity>(contacts.size * 2)
        for (contact in contacts) {
            val lookupUri = if (contact.lookupKey.isNotBlank()) {
                "content://com.android.contacts/contacts/lookup/${Uri.encode(contact.lookupKey)}/${contact.id}"
            } else null
            for (phone in contact.phones) {
                val identity = ResolvedContactIdentity(
                    displayName = contact.displayName,
                    numberLabel = phone.label.takeIf { it.isNotBlank() },
                    lookupKey = contact.lookupKey.takeIf { it.isNotBlank() },
                    photoUri = contact.photoUri,
                    contactId = contact.id,
                    lookupUri = lookupUri
                )
                val norm = PhoneNumberNormalizer.normalize(phone.normalizedNumber.ifBlank { phone.number })
                if (norm.canonicalKey.isNotBlank()) map.putIfAbsent(norm.canonicalKey, identity)
                if (norm.digitsOnly.length >= 10) {
                    map.putIfAbsent(norm.digitsOnly.takeLast(10), identity)
                } else if (norm.digitsOnly.isNotEmpty()) {
                    map.putIfAbsent(norm.digitsOnly, identity)
                }
                val rawTrim = phone.number.trim()
                if (rawTrim.isNotEmpty()) map.putIfAbsent(rawTrim, identity)
            }
        }
        phoneIndex = map
    }

    override suspend fun loadFullContactDetails(contactId: Long): ContactDetailsFull? =
        withContext(Dispatchers.IO) {
            ContactWriteOperations.loadFullContactDetails(context, contactId)
        }

    override suspend fun createContact(draft: EditableContactDraft): Long? =
        withContext(Dispatchers.IO) {
            ContactWriteOperations.createContact(context, draft)
        }

    override suspend fun updateContact(draft: EditableContactDraft): Boolean =
        withContext(Dispatchers.IO) {
            ContactWriteOperations.updateContact(context, draft)
        }

    override suspend fun deleteContact(contactId: Long): Boolean =
        withContext(Dispatchers.IO) {
            ContactWriteOperations.deleteContact(context, contactId)
        }

    override suspend fun updateContactRingtone(contactId: Long, ringtoneUri: String?): Boolean =
        withContext(Dispatchers.IO) {
            ContactWriteOperations.updateContactRingtone(context, contactId, ringtoneUri)
        }

    override fun getContacts(): Flow<List<ContactItem>> = observeContacts(false)

    override fun getStarredContacts(): Flow<List<ContactItem>> = observeContacts(true)

    private fun observeContacts(starredOnly: Boolean): Flow<List<ContactItem>> {
        ensureObserverRegistered()
        if (!starredOnly) {
            if (!allContactsInitialized && hasReadContactsPermission()) {
                allContactsInitialized = true
                launchRefreshAll()
            }
            return allContactsFlow.asStateFlow()
        } else {
            if (!starredInitialized && hasReadContactsPermission()) {
                starredInitialized = true
                if (allContactsInitialized && allContactsFlow.value.isNotEmpty()) {
                    starredContactsFlow.value = allContactsFlow.value.filter { it.isStarred }
                } else {
                    launchRefreshStarred()
                }
            }
            return starredContactsFlow.asStateFlow()
        }
    }

    private fun resolvePhoneTypeLabel(phoneType: Int, customLabel: String?): String {
        if (!customLabel.isNullOrBlank()) {
            return ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                context.resources,
                phoneType,
                customLabel
            ).toString()
        }
        return synchronized(typeLabelCache) {
            typeLabelCache.getOrPut(phoneType) {
                ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                    context.resources,
                    phoneType,
                    null
                ).toString()
            }
        }
    }

    private fun queryContacts(starredOnly: Boolean): List<ContactItem> {
        val hasPermission = hasReadContactsPermission()

        if (!hasPermission) {
            Log.w(TAG, "READ_CONTACTS permission not granted")
            return emptyList()
        }

        val contactsMap = linkedMapOf<Long, ContactBuilder>()
        val selection = if (starredOnly) "${ContactsContract.CommonDataKinds.Phone.STARRED} = 1" else null
        val sortOrder = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC"

        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                PROJECTION,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val lookupIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                val photoIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)
                val numberIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val normNumIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)
                val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                val labelIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)
                val starredIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED)
                val lastContactedIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LAST_TIME_CONTACTED)

                while (cursor.moveToNext()) {
                    val contactId = if (idIdx != -1) cursor.getLong(idIdx) else 0L
                    if (contactId <= 0L) continue
                    val number = if (numberIdx != -1) cursor.getString(numberIdx) ?: "" else ""
                    val rawNorm = if (normNumIdx != -1) cursor.getString(normNumIdx) else null
                    val normNumber = if (!rawNorm.isNullOrBlank()) {
                        PhoneNumberSanitizer.sanitizePhoneNumber(rawNorm)
                    } else {
                        PhoneNumberSanitizer.sanitizePhoneNumber(number)
                    }
                    val phoneType = if (typeIdx != -1) cursor.getInt(typeIdx) else ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
                    val customLabel = if (labelIdx != -1) cursor.getString(labelIdx) else null
                    val typeLabel = resolvePhoneTypeLabel(phoneType, customLabel)

                    val builder = contactsMap.getOrPut(contactId) {
                        val lookupKey = if (lookupIdx != -1) cursor.getString(lookupIdx) ?: "" else ""
                        val rawName = if (nameIdx != -1) cursor.getString(nameIdx) else null
                        val displayName = if (rawName.isNullOrBlank()) {
                            "Unnamed"
                        } else {
                            rawName
                                .replace(BIDI_CONTROL_REGEX, "")
                                .replace(WHITESPACE_REGEX, " ")
                                .trim()
                                .ifBlank { "Unnamed" }
                        }
                        val photoUri = if (photoIdx != -1) cursor.getString(photoIdx) else null
                        val isStarred = starredIdx != -1 && cursor.getInt(starredIdx) == 1
                        val lastContacted = if (lastContactedIdx != -1) cursor.getLong(lastContactedIdx) else 0L
                        ContactBuilder(
                            id = contactId,
                            lookupKey = lookupKey,
                            displayName = displayName,
                            photoUri = photoUri,
                            isStarred = isStarred,
                            lastContacted = lastContacted
                        )
                    }

                    val phone = ContactPhone(
                        number = number,
                        normalizedNumber = normNumber,
                        label = typeLabel,
                        type = phoneType
                    )
                    builder.phones.add(phone)
                }
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException querying contacts", e)
            return emptyList()
        } catch (e: Exception) {
            Log.e(TAG, "Error querying contacts", e)
            return emptyList()
        }

        val collator = java.text.Collator.getInstance(java.util.Locale.getDefault()).apply {
            strength = java.text.Collator.PRIMARY
        }
        return contactsMap.values.map { it.build() }.sortedWith { a, b ->
            val aUnnamed = a.displayName == "Unnamed"
            val bUnnamed = b.displayName == "Unnamed"
            when {
                aUnnamed && !bUnnamed -> 1
                !aUnnamed && bUnnamed -> -1
                else -> collator.compare(a.displayName, b.displayName)
            }
        }
    }

    override suspend fun isContact(number: String): Boolean = withContext(Dispatchers.IO) {
        if (number.isBlank()) return@withContext false
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) return@withContext false

        try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(number)
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup._ID),
                null,
                null,
                null
            )?.use { cursor ->
                return@withContext cursor.moveToFirst()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error looking up contact for screening", e)
        }
        false
    }

    override suspend fun findLookupKeyByNumber(number: String): String? =
        lookupPhoneColumn(number, ContactsContract.PhoneLookup.LOOKUP_KEY)

    override suspend fun findContactNameByNumber(number: String): String? =
        lookupPhoneColumn(number, ContactsContract.PhoneLookup.DISPLAY_NAME)

    override suspend fun findPhotoUriByNumber(number: String): String? =
        lookupPhoneColumn(number, ContactsContract.PhoneLookup.PHOTO_URI)
            ?: lookupPhoneColumn(number, ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI)

    override suspend fun resolveContactIdentityByNumber(number: String): ResolvedContactIdentity? =
        (lookupContactByNumber(number) as? ContactLookupOutcome.SavedContact)?.identity

    override suspend fun lookupContactByNumber(number: String): ContactLookupOutcome =
        withContext(Dispatchers.IO) {
            val normalized = PhoneNumberNormalizer.normalize(number)
            if (normalized.isPrivateOrWithheld || normalized.originalDialString.isBlank()) {
                return@withContext ContactLookupOutcome.PrivateOrUnavailable
            }
            if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                return@withContext ContactLookupOutcome.PermissionUnavailable
            }

            if (allContactsInitialized && !phoneIndexDirty && phoneIndex.isNotEmpty()) {
                peekContactByNumber(number)?.let { cached ->
                    return@withContext ContactLookupOutcome.SavedContact(cached)
                }
            }

            val candidates = buildList {
                val baseDial = normalized.originalDialString.substringBefore(',').substringBefore(';').trim()
                if (baseDial.isNotBlank()) add(baseDial)
                if (normalized.canonicalKey.isNotBlank() && normalized.canonicalKey.startsWith("+")) {
                    add(normalized.canonicalKey)
                }
                if (normalized.digitsOnly.isNotBlank()) add(normalized.digitsOnly)
            }.distinct()

            var encounteredFailure = false
            for (candidate in candidates) {
                when (val result = queryPhoneLookup(candidate, normalized.displayNumber)) {
                    is ContactLookupOutcome.SavedContact -> return@withContext result
                    ContactLookupOutcome.LookupFailed -> encounteredFailure = true
                    ContactLookupOutcome.PermissionUnavailable -> return@withContext ContactLookupOutcome.PermissionUnavailable
                    else -> Unit
                }
            }

            // Fallback canonical comparison across ContactsContract Phone table (handles formatting,
            // +91 / leading-zero national equivalents, and multiple numbers per contact safely).
            if (normalized.canonicalKey.isNotBlank()) {
                when (val canonicalFallback = queryCanonicalPhoneMatch(normalized)) {
                    is ContactLookupOutcome.SavedContact -> return@withContext canonicalFallback
                    ContactLookupOutcome.LookupFailed -> encounteredFailure = true
                    ContactLookupOutcome.PermissionUnavailable -> return@withContext ContactLookupOutcome.PermissionUnavailable
                    else -> Unit
                }
            }

            if (encounteredFailure) ContactLookupOutcome.LookupFailed else ContactLookupOutcome.UnsavedNumber
        }

    private fun queryPhoneLookup(
        candidateNumber: String,
        fallbackDisplayNumber: String
    ): ContactLookupOutcome {
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(candidateNumber))
        val projection = arrayOf(
            ContactsContract.PhoneLookup.CONTACT_ID,
            ContactsContract.PhoneLookup.DISPLAY_NAME,
            ContactsContract.PhoneLookup.TYPE,
            ContactsContract.PhoneLookup.LABEL,
            ContactsContract.PhoneLookup.LOOKUP_KEY,
            ContactsContract.PhoneLookup.PHOTO_URI,
            ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI
        )
        return try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return ContactLookupOutcome.UnsavedNumber
                val contactId = if (!cursor.isNull(0)) cursor.getLong(0).takeIf { it > 0L } else null
                val rawName = cursor.getString(1)?.trim()?.takeIf { it.isNotBlank() }
                val phoneType = if (!cursor.isNull(2)) cursor.getInt(2) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                val customLabel = cursor.getString(3)?.trim()?.takeIf { it.isNotBlank() }
                val label = runCatching {
                    ContactsContract.CommonDataKinds.Phone.getTypeLabel(context.resources, phoneType, customLabel)?.toString()
                }.getOrNull()?.takeIf { it.isNotBlank() }
                val lookupKey = cursor.getString(4)?.takeIf { it.isNotBlank() }
                val photoUri = cursor.getString(5)?.takeIf { it.isNotBlank() }
                    ?: cursor.getString(6)?.takeIf { it.isNotBlank() }
                val lookupUri = if (contactId != null && !lookupKey.isNullOrBlank()) {
                    ContactsContract.Contacts.getLookupUri(contactId, lookupKey)?.toString()
                } else null
                if (rawName == null && contactId == null && lookupKey == null) {
                    return ContactLookupOutcome.UnsavedNumber
                }
                ContactLookupOutcome.SavedContact(
                    ResolvedContactIdentity(
                        displayName = rawName ?: fallbackDisplayNumber.ifBlank { candidateNumber },
                        numberLabel = label,
                        lookupKey = lookupKey,
                        photoUri = photoUri,
                        contactId = contactId,
                        lookupUri = lookupUri
                    )
                )
            } ?: ContactLookupOutcome.LookupFailed
        } catch (se: SecurityException) {
            Log.w(TAG, "Permission revoked during PhoneLookup", se)
            ContactLookupOutcome.PermissionUnavailable
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed resolving full contact identity", e)
            ContactLookupOutcome.LookupFailed
        }
    }

    private fun queryCanonicalPhoneMatch(target: com.aura.phone.core.screening.NormalizedPhoneIdentity): ContactLookupOutcome {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.LABEL
        )
        return try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val contactId = cursor.getLong(0).takeIf { it > 0L } ?: continue
                    val lookupKey = cursor.getString(1)?.takeIf { it.isNotBlank() }
                    val rawName = cursor.getString(2)?.trim()?.takeIf { it.isNotBlank() }
                    val photoUri = cursor.getString(3)?.takeIf { it.isNotBlank() }
                    val number = cursor.getString(4).orEmpty()
                    val e164 = cursor.getString(5)?.takeIf { it.isNotBlank() }
                    val normA = PhoneNumberNormalizer.normalize(e164 ?: number)
                    val normB = PhoneNumberNormalizer.normalize(number)
                    if (PhoneNumberNormalizer.areCanonicalKeysEquivalent(target.canonicalKey, normA.canonicalKey) ||
                        PhoneNumberNormalizer.areCanonicalKeysEquivalent(target.canonicalKey, normB.canonicalKey)
                    ) {
                        val phoneType = if (!cursor.isNull(6)) cursor.getInt(6) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                        val customLabel = cursor.getString(7)?.trim()?.takeIf { it.isNotBlank() }
                        val label = runCatching {
                            ContactsContract.CommonDataKinds.Phone.getTypeLabel(context.resources, phoneType, customLabel)?.toString()
                        }.getOrNull()?.takeIf { it.isNotBlank() }
                        val lookupUri = if (!lookupKey.isNullOrBlank()) {
                            ContactsContract.Contacts.getLookupUri(contactId, lookupKey)?.toString()
                        } else null
                        return ContactLookupOutcome.SavedContact(
                            ResolvedContactIdentity(
                                displayName = rawName ?: target.displayNumber,
                                numberLabel = label,
                                lookupKey = lookupKey,
                                photoUri = photoUri,
                                contactId = contactId,
                                lookupUri = lookupUri
                            )
                        )
                    }
                }
                ContactLookupOutcome.UnsavedNumber
            } ?: ContactLookupOutcome.LookupFailed
        } catch (se: SecurityException) {
            ContactLookupOutcome.PermissionUnavailable
        } catch (e: RuntimeException) {
            Log.w(TAG, "Canonical contact lookup fallback failed", e)
            ContactLookupOutcome.LookupFailed
        }
    }

    override suspend fun getMyProfile(): MyProfileCard? = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED) return@withContext null
        try {
            var name: String? = null
            var photo: String? = null
            context.contentResolver.query(
                ContactsContract.Profile.CONTENT_URI,
                arrayOf(
                    ContactsContract.Profile.DISPLAY_NAME_PRIMARY,
                    ContactsContract.Profile.PHOTO_URI
                ),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)?.takeIf { it.isNotBlank() }
                    photo = c.getString(1)?.takeIf { it.isNotBlank() }
                }
            }
            val phones = mutableListOf<String>()
            val dataUri = Uri.withAppendedPath(ContactsContract.Profile.CONTENT_URI, ContactsContract.Contacts.Data.CONTENT_DIRECTORY)
            context.contentResolver.query(
                dataUri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE),
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    c.getString(0)?.takeIf { it.isNotBlank() }?.let { phones.add(it) }
                }
            }
            if (name != null || phones.isNotEmpty()) {
                MyProfileCard(displayName = name ?: "Me", photoUri = photo, phoneNumbers = phones.distinct())
            } else null
        } catch (e: Exception) {
            Log.w(TAG, "Profile query unavailable", e)
            null
        }
    }

    override suspend fun getContactGroups(): List<ContactGroupItem> = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED) return@withContext emptyList()
        val groups = mutableListOf<ContactGroupItem>()
        try {
            context.contentResolver.query(
                ContactsContract.Groups.CONTENT_URI,
                arrayOf(
                    ContactsContract.Groups._ID,
                    ContactsContract.Groups.TITLE,
                    ContactsContract.Groups.ACCOUNT_TYPE
                ),
                "${ContactsContract.Groups.DELETED} = 0",
                null,
                "${ContactsContract.Groups.TITLE} COLLATE NOCASE ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val title = c.getString(1)?.trim().orEmpty()
                    val accType = c.getString(2)
                    if (title.isNotBlank()) {
                        groups.add(ContactGroupItem(id, title, accType))
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Contact groups query failed", e)
        }
        groups.distinctBy { it.title.lowercase() }
    }

    private suspend fun lookupPhoneColumn(number: String, column: String): String? = withContext(Dispatchers.IO) {
        if (number.isBlank() || ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED) return@withContext null
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        try {
            context.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Phone lookup unavailable", e)
            null
        }
    }

    override suspend fun toggleStar(contactId: Long, isStarred: Boolean): Boolean = withContext(Dispatchers.IO) {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.WRITE_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) return@withContext false

        try {
            val values = ContentValues().apply {
                put(ContactsContract.Contacts.STARRED, if (isStarred) 1 else 0)
            }
            val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, contactId.toString())
            val updated = context.contentResolver.update(uri, values, null, null)
            updated > 0
        } catch (e: Exception) {
            Log.e(TAG, "Error toggling star status for contact $contactId", e)
            false
        }
    }

    private class ContactBuilder(
        val id: Long,
        val lookupKey: String,
        val displayName: String,
        val photoUri: String?,
        val isStarred: Boolean,
        val lastContacted: Long
    ) {
        val phones = mutableListOf<ContactPhone>()

        fun build(): ContactItem {
            return ContactItem(
                id = id,
                lookupKey = lookupKey,
                displayName = displayName,
                photoUri = photoUri,
                phones = phones.toList(),
                isStarred = isStarred,
                lastContacted = lastContacted
            )
        }
    }
}
