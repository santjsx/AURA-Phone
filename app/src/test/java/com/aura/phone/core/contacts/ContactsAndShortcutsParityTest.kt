package com.aura.phone.core.contacts

import android.provider.ContactsContract
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallRecord
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.core.settings.ContactNameFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactsAndShortcutsParityTest {

    @Test
    fun selectInitialAccountIndexRespectsSavedCloudDefaultAndFallback() {
        val accounts = listOf(
            ContactAccountOption("", "", "Device only"),
            ContactAccountOption("alice@gmail.com", "com.google", "alice@gmail.com (Google)")
        )

        // Saved choice wins if still present
        assertEquals(
            0,
            ContactAccountManager.selectInitialAccountIndex(
                accounts = accounts,
                savedName = "",
                savedType = "",
                hasSavedChoice = true,
                cloudDefaultName = "alice@gmail.com",
                cloudDefaultType = "com.google"
            )
        )

        // System cloud default wins when user has no saved choice
        assertEquals(
            1,
            ContactAccountManager.selectInitialAccountIndex(
                accounts = accounts,
                savedName = "",
                savedType = "",
                hasSavedChoice = false,
                cloudDefaultName = "alice@gmail.com",
                cloudDefaultType = "com.google"
            )
        )

        // Device/local account selected if neither saved nor cloud default matches
        assertEquals(
            0,
            ContactAccountManager.selectInitialAccountIndex(
                accounts = accounts,
                savedName = "missing@corp.com",
                savedType = "com.exchange",
                hasSavedChoice = true,
                cloudDefaultName = null,
                cloudDefaultType = null
            )
        )

        // Editing preserves read-only/existing account even if absent from writable list
        val merged = ContactAccountManager.withExistingAccount(accounts, "sim1", "com.android.sim")
        assertEquals(3, merged.size)
        assertEquals("com.android.sim", merged.last().type)
    }

    @Test
    fun formatStructuredNameSupportsAllFiveContactNameFormats() {
        assertEquals(
            "Dr. Jane Doe Jr.",
            ContactWriteOperations.formatStructuredName(
                prefix = "Dr.",
                firstName = "Jane",
                middleName = "Marie",
                surname = "Doe",
                suffix = "Jr.",
                format = ContactNameFormat.FIRST_SURNAME
            )
        )
        assertEquals(
            "Dr. Jane Marie Doe Jr.",
            ContactWriteOperations.formatStructuredName(
                prefix = "Dr.",
                firstName = "Jane",
                middleName = "Marie",
                surname = "Doe",
                suffix = "Jr.",
                format = ContactNameFormat.FIRST_MIDDLE_SURNAME
            )
        )
        assertEquals(
            "Doe, Dr. Jane Marie Jr.",
            ContactWriteOperations.formatStructuredName(
                prefix = "Dr.",
                firstName = "Jane",
                middleName = "Marie",
                surname = "Doe",
                suffix = "Jr.",
                format = ContactNameFormat.SURNAME_COMMA_FIRST
            )
        )
        assertEquals(
            "Doe Jane Jr.",
            ContactWriteOperations.formatStructuredName(
                prefix = "Dr.",
                firstName = "Jane",
                middleName = "Marie",
                surname = "Doe",
                suffix = "Jr.",
                format = ContactNameFormat.SURNAME_FIRST
            )
        )
        assertEquals(
            "Doe Jane Marie Jr.",
            ContactWriteOperations.formatStructuredName(
                prefix = "Dr.",
                firstName = "Jane",
                middleName = "Marie",
                surname = "Doe",
                suffix = "Jr.",
                format = ContactNameFormat.SURNAME_FIRST_MIDDLE
            )
        )
        assertEquals(
            "Acme Corp",
            ContactWriteOperations.formatStructuredName(
                company = "Acme Corp",
                format = ContactNameFormat.FIRST_SURNAME
            )
        )
    }

    @Test
    fun vcfRoundTripAndDuplicateSignaturesWork() {
        val original = EditableContactDraft(
            firstName = "Ada",
            surname = "Lovelace",
            phones = listOf(EditableContactPhone("+1 555 234 5678", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)),
            emails = listOf(EditableContactEmail("ada@example.com", ContactsContract.CommonDataKinds.Email.TYPE_WORK)),
            company = "Analytical Engines",
            notes = "First programmer"
        )
        val encoded = VcfContactService.encodeDraftsToVcf(listOf(original))
        assertTrue(encoded.contains("BEGIN:VCARD"))
        val parsed = VcfContactService.parseVcardText(encoded)
        assertEquals(1, parsed.size)
        val restored = parsed.first()
        assertEquals("Ada", restored.firstName)
        assertEquals("Lovelace", restored.surname)
        assertEquals("+1 555 234 5678", restored.phones.first().number)
        assertEquals("ada@example.com", restored.emails.first().address)
        assertEquals("Analytical Engines", restored.company)
        assertEquals("First programmer", restored.notes)

        val sigA = VcfContactService.duplicateSignature("Ada Lovelace", listOf("+1 (555) 234-5678"))
        val sigB = VcfContactService.duplicateSignature("  ada   lovelace ", listOf("5552345678"))
        assertEquals(sigA, sigB)
    }

    @Test
    fun frequentContactsRankerFiltersServiceCodesAndOldCallsAndRanksTop3() {
        val now = 1_700_000_000_000L
        val dayMs = 24L * 60L * 60L * 1000L
        val contacts = listOf(
            ContactItem(
                id = 1L,
                lookupKey = "k1",
                displayName = "Alice",
                photoUri = null,
                phones = listOf(ContactPhone("5551110001", "5551110001", "Mobile", 2)),
                isStarred = false
            )
        )

        val qrPayload = ContactQrGenerator.buildQrVcardPayload(contacts.first())
        assertTrue(qrPayload.contains("FN:Alice"))
        assertTrue(qrPayload.contains("TEL;TYPE=CELL:5551110001"))
        val records = listOf(
            // MMI / USSD service codes must be ignored even if frequent
            CallRecord(1L, "*#06#", "*#06#", now - 1000L, 0L, CallDirection.OUTGOING, null),
            CallRecord(2L, "*123#", "*123#", now - 2000L, 0L, CallDirection.OUTGOING, null),
            CallRecord(3L, "*123#", "*123#", now - 3000L, 0L, CallDirection.OUTGOING, null),
            // >90 days old must be excluded
            CallRecord(4L, "5559990009", "Old Friend", now - 120L * dayMs, 60L, CallDirection.INCOMING, null),
            CallRecord(5L, "5559990009", "Old Friend", now - 121L * dayMs, 60L, CallDirection.INCOMING, null),
            CallRecord(6L, "5559990009", "Old Friend", now - 122L * dayMs, 60L, CallDirection.INCOMING, null),
            // Valid frequent callers
            CallRecord(7L, "5551110001", "", now - 5000L, 10L, CallDirection.OUTGOING, null),
            CallRecord(8L, "+1 555-111-0001", "", now - 4000L, 12L, CallDirection.INCOMING, null),
            CallRecord(9L, "5551110001", "", now - 3000L, 15L, CallDirection.OUTGOING, null),
            CallRecord(10L, "5552220002", "Bob", now - 2000L, 20L, CallDirection.INCOMING, null),
            CallRecord(11L, "5552220002", "Bob", now - 1500L, 25L, CallDirection.OUTGOING, null),
            CallRecord(12L, "5553330003", "Carol", now - 500L, 30L, CallDirection.INCOMING, null),
            CallRecord(13L, "5554440004", "Dave", now - 8000L, 5L, CallDirection.MISSED, null)
        )

        val ranked = FrequentContactsRanker.rankTopContacts(records, contacts, nowMillis = now, limit = 3)
        assertEquals(3, ranked.size)
        assertEquals("Alice", ranked[0].displayName)
        assertEquals(3, ranked[0].callCount)
        assertEquals("Bob", ranked[1].displayName)
        assertEquals(2, ranked[1].callCount)
        assertEquals("Carol", ranked[2].displayName)
        assertEquals(1, ranked[2].callCount)
    }
}
