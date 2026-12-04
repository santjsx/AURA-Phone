package com.aura.phone.core.designsystem.components

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.aura.phone.core.model.SimAccount
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class CarrierLogoResolverTest {

    @Before
    fun setUp() {
        CarrierLogoResolver.clearCache()
        mockkStatic(ContextCompat::class)
    }

    @After
    fun tearDown() {
        CarrierLogoResolver.clearCache()
        unmockkStatic(ContextCompat::class)
    }

    @Test
    fun resolvesAllSupportedIndianCarriersAcrossAliasesCaseAndWhitespace() {
        // Jio
        assertEquals(SupportedCarrier.JIO, CarrierLogoResolver.resolve("Jio"))
        assertEquals(SupportedCarrier.JIO, CarrierLogoResolver.resolve("  jIo 4G  "))
        assertEquals(SupportedCarrier.JIO, CarrierLogoResolver.resolve("Jio True5G"))
        assertEquals(SupportedCarrier.JIO, CarrierLogoResolver.resolve("Reliance Jio"))
        assertEquals(SupportedCarrier.JIO, CarrierLogoResolver.resolve("IND-JIO"))

        // Airtel
        assertEquals(SupportedCarrier.AIRTEL, CarrierLogoResolver.resolve("airtel"))
        assertEquals(SupportedCarrier.AIRTEL, CarrierLogoResolver.resolve("Airtel"))
        assertEquals(SupportedCarrier.AIRTEL, CarrierLogoResolver.resolve("Bharti Airtel"))
        assertEquals(SupportedCarrier.AIRTEL, CarrierLogoResolver.resolve("IND airtel"))
        assertEquals(SupportedCarrier.AIRTEL, CarrierLogoResolver.resolve("Airtel 5G"))

        // Vi
        assertEquals(SupportedCarrier.VI, CarrierLogoResolver.resolve("Vi"))
        assertEquals(SupportedCarrier.VI, CarrierLogoResolver.resolve("Vi India"))
        assertEquals(SupportedCarrier.VI, CarrierLogoResolver.resolve("VI 5G"))
        assertEquals(SupportedCarrier.VI, CarrierLogoResolver.resolve("Vodafone Idea"))
        assertEquals(SupportedCarrier.VI, CarrierLogoResolver.resolve("Vodafone IN"))
        assertEquals(SupportedCarrier.VI, CarrierLogoResolver.resolve("Idea"))
        assertEquals(SupportedCarrier.VI, CarrierLogoResolver.resolve("VIL"))

        // BSNL
        assertEquals(SupportedCarrier.BSNL, CarrierLogoResolver.resolve("BSNL"))
        assertEquals(SupportedCarrier.BSNL, CarrierLogoResolver.resolve("bsnl mobile"))
        assertEquals(SupportedCarrier.BSNL, CarrierLogoResolver.resolve("BSNL 4G"))
        assertEquals(SupportedCarrier.BSNL, CarrierLogoResolver.resolve("CellOne"))
        assertEquals(SupportedCarrier.BSNL, CarrierLogoResolver.resolve("Bharat Sanchar Nigam Limited"))
    }

    @Test
    fun avoidsSubstringFalsePositivesAndUnsupportedCarriers() {
        assertNull(CarrierLogoResolver.resolve("Virgin Mobile"))
        assertNull(CarrierLogoResolver.resolve("Viber"))
        assertNull(CarrierLogoResolver.resolve("Ideal Cellular"))
        assertNull(CarrierLogoResolver.resolve("AT&T"))
        assertNull(CarrierLogoResolver.resolve("T-Mobile"))
        assertNull(CarrierLogoResolver.resolve("Verizon"))
        assertNull(CarrierLogoResolver.resolve(""))
        assertNull(CarrierLogoResolver.resolve("   "))
        assertNull(CarrierLogoResolver.resolve("SIM 1"))
        assertNull(CarrierLogoResolver.resolve("SIM 2"))
        assertNull(CarrierLogoResolver.resolve("Phone"))
        assertNull(CarrierLogoResolver.resolve("eSIM"))
    }

    @Test
    fun neverInfersCarrierFromSlotIndexOnly() {
        val context = mockk<Context>(relaxed = true)
        every {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE)
        } returns PackageManager.PERMISSION_DENIED

        assertNull(CarrierLogoResolver.resolveForAccount(context, SimAccount("id1", "SIM 1", slotIndex = 0)))
        assertNull(CarrierLogoResolver.resolveForAccount(context, SimAccount("id2", "SIM 2", slotIndex = 1)))
        assertNull(CarrierLogoResolver.resolveForAccount(context, SimAccount("id3", "", slotIndex = 0)))
        assertNull(CarrierLogoResolver.resolveForAccount(context, null))
    }

    @Test
    fun resolvesViaMccMncOnlyWhenNoKnownForeignBrandOverrides() {
        // Generic/customized SIM name + Indian MCC/MNC -> resolves accurately
        assertEquals(SupportedCarrier.JIO, CarrierLogoResolver.resolve("Personal", mccMnc = "405854"))
        assertEquals(SupportedCarrier.AIRTEL, CarrierLogoResolver.resolve("Work", mccMnc = "40410"))
        assertEquals(SupportedCarrier.VI, CarrierLogoResolver.resolve("SIM 2", mccMnc = "40420"))
        assertEquals(SupportedCarrier.BSNL, CarrierLogoResolver.resolve(null, mccMnc = "40438"))

        // Explicit foreign carrier label must not fall back to an Indian carrier
        assertNull(CarrierLogoResolver.resolve("AT&T", mccMnc = "405854"))
        // Unsupported international MCC/MNC returns null
        assertNull(CarrierLogoResolver.resolve("SIM 1", mccMnc = "310410"))
    }

    @Test
    fun resolvesCustomizedSimViaSubscriptionManagerAndInvalidatesPermissionChangeCache() {
        val context = mockk<Context>(relaxed = true)
        val telecom = mockk<TelecomManager>(relaxed = true)
        val telephony = mockk<TelephonyManager>(relaxed = true)
        val subMgr = mockk<SubscriptionManager>(relaxed = true)
        val subInfo = mockk<SubscriptionInfo>(relaxed = true)
        val handle = mockk<PhoneAccountHandle>(relaxed = true)
        val comp = ComponentName("com.android.phone", "Service")

        every { handle.id } returns "11"
        every { handle.componentName } returns comp
        every { context.getSystemService(TelecomManager::class.java) } returns telecom
        every { context.getSystemService(TelephonyManager::class.java) } returns telephony
        every { context.getSystemService(SubscriptionManager::class.java) } returns subMgr

        val phoneAccount = mockk<PhoneAccount>(relaxed = true)
        every { phoneAccount.label } returns "Personal"
        every { telecom.getPhoneAccount(handle) } returns phoneAccount
        every { telephony.getSubscriptionId(handle) } returns 11
        every { subMgr.getActiveSubscriptionInfo(11) } returns subInfo
        every { subMgr.activeSubscriptionInfoList } returns listOf(subInfo)
        every { subInfo.subscriptionId } returns 11
        every { subInfo.carrierName } returns "Reliance Jio"
        every { subInfo.mccString } returns "405"
        every { subInfo.mncString } returns "854"

        val customLabeledAccount = SimAccount(id = "11", label = "Personal", slotIndex = 0, handle = handle)

        // With permission denied, generic custom label cannot use Telephony IPC
        every {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE)
        } returns PackageManager.PERMISSION_DENIED
        assertNull(CarrierLogoResolver.resolveForAccount(context, customLabeledAccount))

        // Granting permission invalidates via cache key and resolves SubscriptionInfo accurately
        every {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE)
        } returns PackageManager.PERMISSION_GRANTED
        assertEquals(SupportedCarrier.JIO, CarrierLogoResolver.resolveForAccount(context, customLabeledAccount))
    }

    @Test
    fun dualSameCarrierPhysicalAndEsimResolveIndependently() {
        val context = mockk<Context>(relaxed = true)
        every {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE)
        } returns PackageManager.PERMISSION_DENIED

        val physicalJio = SimAccount("phy-1", "Jio 4G", slotIndex = 0)
        val esimJio = SimAccount("esim-2", "Reliance Jio eSIM", slotIndex = 1)
        val airtel = SimAccount("phy-2", "airtel", slotIndex = 1)
        val unknown = SimAccount("intl", "Vodafone UK", slotIndex = 0)

        assertEquals(SupportedCarrier.JIO, CarrierLogoResolver.resolveForAccount(context, physicalJio))
        assertEquals(SupportedCarrier.JIO, CarrierLogoResolver.resolveForAccount(context, esimJio))
        assertEquals(SupportedCarrier.AIRTEL, CarrierLogoResolver.resolveForAccount(context, airtel))
        assertNull(CarrierLogoResolver.resolveForAccount(context, unknown))
    }
}
