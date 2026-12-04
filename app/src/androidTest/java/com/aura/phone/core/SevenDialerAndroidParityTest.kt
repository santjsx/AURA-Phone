package com.aura.phone.core

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.phone.core.notification.CallNotificationManager
import com.aura.phone.core.settings.AppSettings
import com.aura.phone.core.settings.CallExtrasRepository
import com.aura.phone.core.settings.ContactClickAction
import com.aura.phone.core.settings.ContactNameFormat
import com.aura.phone.core.settings.DefaultStartTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SevenDialerAndroidParityTest {

    @Test
    fun callExtrasJsonRoundTripPreservesAllSettingsOnAndroid() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("test_call_extras_parity", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val repo = CallExtrasRepository(context, prefs)
        val full = AppSettings(
            simpleMode = true,
            vibrateOnConnect = false,
            vibrateOnDisconnect = false,
            maxRingtoneVolumeIncoming = true,
            floatingCallBubbleEnabled = true,
            openDialpadAtLaunch = true,
            groupSubsequentCalls = false,
            showFrequentContactsShortcuts = false,
            showCallConfirmation = true,
            hideDialpadLetters = true,
            formatPhoneNumbers = false,
            onContactClickAction = ContactClickAction.CALL,
            defaultStartTab = DefaultStartTab.CONTACTS,
            lastUsedTab = "CONTACTS",
            contactNameFormat = ContactNameFormat.SURNAME_COMMA_FIRST,
            defaultContactAccountName = "user@example.com",
            defaultContactAccountType = "com.google",
            hasDefaultContactAccountChoice = true
        )
        val json = repo.exportBackupJson(full)
        val restored = repo.importBackupJson(json, AppSettings())
        assertNotNull(restored)
        assertEquals(full, restored)
        prefs.edit().clear().commit()
    }

    @Test
    fun missedCallNotificationGuardsDialableActions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = CallNotificationManager(context)
        assertFalse(manager.isDialableMissedNumber("Private Number"))
        assertTrue(manager.isDialableMissedNumber("+15550101234"))
    }
}
