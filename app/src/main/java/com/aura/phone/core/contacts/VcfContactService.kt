package com.aura.phone.core.contacts

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.util.Log
import androidx.core.content.FileProvider
import com.aura.phone.core.model.ContactItem
import ezvcard.Ezvcard
import ezvcard.VCard
import ezvcard.VCardVersion
import ezvcard.parameter.EmailType
import ezvcard.parameter.ImageType
import ezvcard.parameter.TelephoneType
import ezvcard.property.Address
import ezvcard.property.Email
import ezvcard.property.FormattedName
import ezvcard.property.Nickname
import ezvcard.property.Note
import ezvcard.property.Organization
import ezvcard.property.Photo
import ezvcard.property.StructuredName
import ezvcard.property.Telephone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream

data class VcfImportResult(
    val imported: Int,
    val skippedDuplicates: Int,
    val failed: Int
)

/**
 * Clean-room vCard (.vcf) import, export, and sharing service backed by Apache/BSD ez-vcard.
 */
object VcfContactService {
    private const val TAG = "AuraVcfService"
    private const val MAX_VCF_BYTES = 16 * 1024 * 1024

    fun parseVcardText(vcfText: String): List<EditableContactDraft> {
        return parseVcards(ByteArrayInputStream(vcfText.toByteArray(Charsets.UTF_8)))
    }

    fun parseVcards(inputStream: InputStream): List<EditableContactDraft> {
        val boundedBytes = readBounded(inputStream, MAX_VCF_BYTES) ?: return emptyList()
        val cards = runCatching {
            Ezvcard.parse(ByteArrayInputStream(boundedBytes)).all()
        }.getOrElse {
            Log.w(TAG, "Failed parsing vCard stream", it)
            return emptyList()
        }

        return cards.mapNotNull { card -> vcardToDraft(card) }
    }

    fun encodeDraftsToVcf(drafts: List<EditableContactDraft>): String {
        val vcards = drafts.map { draftToVcard(it, includePhoto = true) }
        val out = ByteArrayOutputStream()
        Ezvcard.write(vcards)
            .version(VCardVersion.V4_0)
            .go(out)
        return out.toString(Charsets.UTF_8.name())
    }

    suspend fun importVcfStream(
        contactsRepository: ContactsRepository,
        existingContacts: List<ContactItem>,
        inputStream: InputStream,
        accountName: String = "",
        accountType: String = ""
    ): VcfImportResult = withContext(Dispatchers.IO) {
        val drafts = parseVcards(inputStream)
        if (drafts.isEmpty()) return@withContext VcfImportResult(0, 0, 0)

        val existingKeys = existingContacts.mapTo(HashSet()) { c ->
            duplicateSignature(
                c.displayName,
                c.phones.map { it.number }
            )
        }

        var imported = 0
        var skipped = 0
        var failed = 0

        for (draft in drafts) {
            val resolvedName = ContactWriteOperations.formatStructuredName(
                prefix = draft.prefix,
                firstName = draft.firstName,
                middleName = draft.middleName,
                surname = draft.surname,
                suffix = draft.suffix,
                nickname = draft.nickname,
                company = draft.company
            )
            val sig = duplicateSignature(resolvedName, draft.phones.map { it.number })
            if (sig.isNotBlank() && !existingKeys.add(sig)) {
                skipped++
                continue
            }
            val createdId = contactsRepository.createContact(
                draft.copy(accountName = accountName, accountType = accountType)
            )
            if (createdId != null) {
                imported++
            } else {
                failed++
            }
        }
        VcfImportResult(imported = imported, skippedDuplicates = skipped, failed = failed)
    }

    suspend fun exportContactsToStream(
        contacts: List<ContactItem>,
        contactsRepository: ContactsRepository,
        outputStream: OutputStream
    ): Int = withContext(Dispatchers.IO) {
        val vcards = mutableListOf<VCard>()
        for (contact in contacts) {
            val full = contactsRepository.loadFullContactDetails(contact.id)?.draft
                ?: contactItemToFallbackDraft(contact)
            vcards.add(draftToVcard(full, includePhoto = false))
        }
        Ezvcard.write(vcards)
            .version(VCardVersion.V4_0)
            .go(outputStream)
        vcards.size
    }

    suspend fun createShareVcfUri(
        context: Context,
        contact: ContactItem,
        contactsRepository: ContactsRepository
    ): Uri? = withContext(Dispatchers.IO) {
        runCatching {
            val full = contactsRepository.loadFullContactDetails(contact.id)?.draft
                ?: contactItemToFallbackDraft(contact)
            val dir = File(context.cacheDir, "shared_contacts").apply { mkdirs() }
            dir.listFiles()?.forEach { old ->
                if (System.currentTimeMillis() - old.lastModified() > 24 * 60 * 60 * 1000L) {
                    old.delete()
                }
            }
            val safeName = contact.displayName
                .replace(Regex("""[^\w\s-]"""), "")
                .trim()
                .replace(Regex("""\s+"""), "_")
                .ifBlank { "contact_${contact.id}" }
                .take(48)
            val file = File(dir, "$safeName.vcf")
            file.outputStream().use { out ->
                Ezvcard.write(listOf(draftToVcard(full, includePhoto = false)))
                    .version(VCardVersion.V4_0)
                    .go(out)
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
    }

    fun launchShareVcfIntent(context: Context, vcfUri: Uri, title: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/x-vcard"
            putExtra(Intent.EXTRA_STREAM, vcfUri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share $title").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(chooser) }
    }

    internal fun duplicateSignature(displayName: String, numbers: List<String>): String {
        val normName = displayName.trim().lowercase().replace(Regex("""\s+"""), " ")
        val normNums = numbers
            .map { num -> num.filter { it.isDigit() } }
            .filter { it.isNotEmpty() }
            .map { if (it.length >= 10) it.takeLast(10) else it }
            .distinct()
            .sorted()
            .joinToString(",")
        return if (normName.isBlank() && normNums.isBlank()) "" else "$normName|$normNums"
    }

    private fun vcardToDraft(card: VCard): EditableContactDraft? {
        val sn = card.structuredName
        val formatted = card.formattedName?.value?.trim().orEmpty()
        var first = sn?.given?.trim().orEmpty()
        var surname = sn?.family?.trim().orEmpty()
        val middle = sn?.additionalNames?.joinToString(" ")?.trim().orEmpty()
        val prefix = sn?.prefixes?.joinToString(" ")?.trim().orEmpty()
        val suffix = sn?.suffixes?.joinToString(" ")?.trim().orEmpty()
        if (first.isBlank() && surname.isBlank() && formatted.isNotBlank()) {
            val parts = formatted.split(" ").filter { it.isNotBlank() }
            first = parts.firstOrNull().orEmpty()
            if (parts.size > 1) {
                surname = parts.drop(1).joinToString(" ")
            }
        }
        val nickname = card.nickname?.values?.firstOrNull()?.trim().orEmpty()
        val phones = card.telephoneNumbers.mapNotNull { tel ->
            val raw = tel.text?.trim().orEmpty()
            if (raw.isEmpty()) return@mapNotNull null
            val type = when {
                TelephoneType.CELL in tel.types -> ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                TelephoneType.HOME in tel.types -> ContactsContract.CommonDataKinds.Phone.TYPE_HOME
                TelephoneType.WORK in tel.types -> ContactsContract.CommonDataKinds.Phone.TYPE_WORK
                else -> ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
            }
            EditableContactPhone(number = raw, type = type)
        }
        val emails = card.emails.mapNotNull { email ->
            val addr = email.value?.trim().orEmpty()
            if (addr.isEmpty()) return@mapNotNull null
            val type = when {
                EmailType.HOME in email.types -> ContactsContract.CommonDataKinds.Email.TYPE_HOME
                EmailType.WORK in email.types -> ContactsContract.CommonDataKinds.Email.TYPE_WORK
                else -> ContactsContract.CommonDataKinds.Email.TYPE_OTHER
            }
            EditableContactEmail(address = addr, type = type)
        }
        val org = card.organization?.values?.firstOrNull()?.trim().orEmpty()
        val title = card.titles.firstOrNull()?.value?.trim().orEmpty()
        val addr = card.addresses.firstOrNull()?.let { a ->
            listOfNotNull(
                a.streetAddress?.takeIf { it.isNotBlank() },
                a.locality?.takeIf { it.isNotBlank() },
                a.region?.takeIf { it.isNotBlank() },
                a.postalCode?.takeIf { it.isNotBlank() },
                a.country?.takeIf { it.isNotBlank() }
            ).joinToString(", ")
        }.orEmpty()
        val notes = card.notes.mapNotNull { it.value?.takeIf { s -> s.isNotBlank() } }.joinToString("\n")
        val photoBytes = card.photos.firstOrNull()?.data

        if (first.isBlank() && surname.isBlank() && phones.isEmpty() && emails.isEmpty() && org.isBlank()) {
            return null
        }

        return EditableContactDraft(
            prefix = prefix,
            firstName = first,
            middleName = middle,
            surname = surname,
            suffix = suffix,
            nickname = nickname,
            phones = phones.ifEmpty { listOf(EditableContactPhone("")) },
            emails = emails,
            company = org,
            jobTitle = title,
            address = addr,
            notes = notes,
            photoBytes = photoBytes
        )
    }

    private fun draftToVcard(draft: EditableContactDraft, includePhoto: Boolean): VCard {
        return VCard().apply {
            val full = ContactWriteOperations.formatStructuredName(
                prefix = draft.prefix,
                firstName = draft.firstName,
                middleName = draft.middleName,
                surname = draft.surname,
                suffix = draft.suffix,
                nickname = draft.nickname,
                company = draft.company
            )
            if (full.isNotBlank()) {
                formattedName = FormattedName(full)
            }
            if (draft.firstName.isNotBlank() || draft.surname.isNotBlank() || draft.middleName.isNotBlank()) {
                structuredName = StructuredName().apply {
                    if (draft.firstName.isNotBlank()) given = draft.firstName
                    if (draft.surname.isNotBlank()) family = draft.surname
                    if (draft.middleName.isNotBlank()) additionalNames.add(draft.middleName)
                    if (draft.prefix.isNotBlank()) prefixes.add(draft.prefix)
                    if (draft.suffix.isNotBlank()) suffixes.add(draft.suffix)
                }
            }
            if (draft.nickname.isNotBlank()) {
                nickname = Nickname().apply { values.add(draft.nickname) }
            }
            draft.phones.filter { it.number.isNotBlank() }.forEach { p ->
                val tel = Telephone(p.number)
                when (p.type) {
                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> tel.types.add(TelephoneType.CELL)
                    ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> tel.types.add(TelephoneType.HOME)
                    ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> tel.types.add(TelephoneType.WORK)
                    else -> tel.types.add(TelephoneType.VOICE)
                }
                addTelephoneNumber(tel)
            }
            draft.emails.filter { it.address.isNotBlank() }.forEach { e ->
                val em = Email(e.address)
                when (e.type) {
                    ContactsContract.CommonDataKinds.Email.TYPE_HOME -> em.types.add(EmailType.HOME)
                    ContactsContract.CommonDataKinds.Email.TYPE_WORK -> em.types.add(EmailType.WORK)
                }
                addEmail(em)
            }
            if (draft.company.isNotBlank()) {
                organization = Organization().apply { values.add(draft.company) }
            }
            if (draft.jobTitle.isNotBlank()) {
                addTitle(draft.jobTitle)
            }
            if (draft.address.isNotBlank()) {
                addAddress(Address().apply { streetAddress = draft.address })
            }
            if (draft.notes.isNotBlank()) {
                addNote(Note(draft.notes))
            }
            if (includePhoto && draft.photoBytes != null && draft.photoBytes.isNotEmpty()) {
                addPhoto(Photo(draft.photoBytes, ImageType.JPEG))
            }
        }
    }

    private fun contactItemToFallbackDraft(contact: ContactItem): EditableContactDraft {
        val parts = contact.displayName.trim().split(" ").filter { it.isNotBlank() }
        val first = parts.firstOrNull().orEmpty()
        val last = if (parts.size > 1) parts.drop(1).joinToString(" ") else ""
        return EditableContactDraft(
            contactId = contact.id,
            lookupKey = contact.lookupKey,
            firstName = first,
            surname = last,
            phones = contact.phones.map { EditableContactPhone(it.number, it.type, it.label) }
        )
    }

    private fun readBounded(stream: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }
}
