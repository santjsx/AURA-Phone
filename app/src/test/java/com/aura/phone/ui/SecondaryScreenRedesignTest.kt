package com.aura.phone.ui

import com.aura.phone.core.model.ContactPhone
import com.aura.phone.ui.contacts.consolidateDisplayPhones
import com.aura.phone.ui.contacts.formatTimelineDayHeading
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class SecondaryScreenRedesignTest {

    @Test
    fun consolidateDisplayPhonesFoldsIdenticalCanonicalDuplicatesWithoutMergingDistinctNumbers() {
        val raw = listOf(
            ContactPhone(number = "9876543210", normalizedNumber = "+919876543210", label = "Mobile", type = 2),
            ContactPhone(number = "+91 98765 43210", normalizedNumber = "+919876543210", label = "Work", type = 3),
            ContactPhone(number = "+1 555 210 9900", normalizedNumber = "+15552109900", label = "Home", type = 1)
        )

        val consolidated = consolidateDisplayPhones(raw)
        assertEquals(2, consolidated.size)
        assertEquals("+91 98765 43210", consolidated[0].number)
        assertEquals("Mobile · Work", consolidated[0].label)
        assertEquals("+1 555 210 9900", consolidated[1].number)
    }

    @Test
    fun formatTimelineDayHeadingGroupsTodayYesterdayAndOlderDates() {
        val base = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 3, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayTs = (base.clone() as Calendar).apply { add(Calendar.HOUR_OF_DAY, -2) }.timeInMillis
        val yesterdayTs = (base.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }.timeInMillis
        val olderTs = (base.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -4) }.timeInMillis

        assertEquals("Today", formatTimelineDayHeading(todayTs, base.timeInMillis))
        assertEquals("Yesterday", formatTimelineDayHeading(yesterdayTs, base.timeInMillis))
        assertEquals(false, formatTimelineDayHeading(olderTs, base.timeInMillis).let { it == "Today" || it == "Yesterday" })
    }
}
