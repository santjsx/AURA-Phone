package com.aura.phone.core.telecom

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpecialCodeAndVolumeTest {

    @Test
    fun specialCodeDispatcherClassifiesSecretMmiUssdAndNormal() {
        assertEquals(SpecialCodeType.SECRET_CODE, SpecialCodeDispatcher.classify("*#*#4636#*#*"))
        assertEquals(SpecialCodeType.MMI, SpecialCodeDispatcher.classify("*#06#"))
        assertEquals(SpecialCodeType.MMI, SpecialCodeDispatcher.classify("**21*+15551234567#"))
        assertEquals(SpecialCodeType.USSD, SpecialCodeDispatcher.classify("*123#"))
        assertEquals(SpecialCodeType.USSD, SpecialCodeDispatcher.classify("*121*2#"))
        assertEquals(SpecialCodeType.NORMAL, SpecialCodeDispatcher.classify("+15551234567"))
        assertEquals(SpecialCodeType.NORMAL, SpecialCodeDispatcher.classify("911"))
        assertEquals(SpecialCodeType.NORMAL, SpecialCodeDispatcher.classify("*100"))
    }

    @Test
    fun ringtoneVolumeManagerRespectsOptInSilentDndAndManualOverride() {
        val backing = mutableMapOf<String, Any?>()
        val prefs = createInMemoryPrefs(backing)
        val context = mockk<Context>(relaxed = true)

        var ringerMode = AudioManager.RINGER_MODE_NORMAL
        var dndRestricted = false
        var ringVolume = 4
        val maxRingVolume = 7
        val volumeHistory = mutableListOf<Int>()

        val gateway = object : RingtoneVolumeManager.AudioVolumeGateway {
            override fun getRingerMode(): Int = ringerMode
            override fun isInterruptionFilterRestrictingRing(): Boolean = dndRestricted
            override fun getRingVolume(): Int = ringVolume
            override fun getMaxRingVolume(): Int = maxRingVolume
            override fun setRingVolume(volume: Int): Boolean {
                ringVolume = volume
                volumeHistory.add(volume)
                return true
            }
        }

        val manager = RingtoneVolumeManager(context, prefs, gateway)
        val ringingCall = CallSnapshot("c1", "5550100", "Caller", CallState.RINGING_INCOMING, isIncoming = true)
        val activeCall = ringingCall.copy(state = CallState.ACTIVE)

        // 1. Disabled by default: never changes volume
        manager.onCallsChanged(listOf(ringingCall), featureEnabled = false)
        assertEquals(4, ringVolume)
        assertTrue(volumeHistory.isEmpty())

        // 2. Vibrate / Silent mode: never boosts
        ringerMode = AudioManager.RINGER_MODE_VIBRATE
        manager.onCallsChanged(listOf(ringingCall), featureEnabled = true)
        assertEquals(4, ringVolume)

        // 3. DND restricted: never boosts
        ringerMode = AudioManager.RINGER_MODE_NORMAL
        dndRestricted = true
        manager.onCallsChanged(listOf(ringingCall), featureEnabled = true)
        assertEquals(4, ringVolume)

        // 4. Enabled + normal mode + no DND: boosts to max and restores on answer
        dndRestricted = false
        manager.onCallsChanged(listOf(ringingCall), featureEnabled = true)
        assertEquals(7, ringVolume)
        manager.onCallsChanged(listOf(activeCall), featureEnabled = true)
        assertEquals(4, ringVolume)

        // 5. Manual user volume change during ring is preserved on disconnect
        manager.onCallsChanged(listOf(ringingCall), featureEnabled = true)
        assertEquals(7, ringVolume)
        ringVolume = 2 // user pressed volume down manually
        manager.onCallsChanged(emptyList(), featureEnabled = true)
        assertEquals(2, ringVolume)
    }

    private fun createInMemoryPrefs(backing: MutableMap<String, Any?>): SharedPreferences {
        val prefs = mockk<SharedPreferences>()
        val editor = mockk<SharedPreferences.Editor>()
        every { prefs.getBoolean(any(), any()) } answers {
            backing[firstArg()] as? Boolean ?: secondArg()
        }
        every { prefs.getInt(any(), any()) } answers {
            backing[firstArg()] as? Int ?: secondArg()
        }
        every { prefs.edit() } returns editor
        every { editor.putBoolean(any(), any()) } answers {
            backing[firstArg()] = secondArg<Boolean>()
            editor
        }
        every { editor.putInt(any(), any()) } answers {
            backing[firstArg()] = secondArg<Int>()
            editor
        }
        every { editor.remove(any()) } answers {
            backing.remove(firstArg())
            editor
        }
        every { editor.apply() } returns Unit
        return prefs
    }
}
