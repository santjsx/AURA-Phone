package com.aura.phone.core.telecom

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.util.Log
import com.aura.phone.core.model.AudioRoute

/**
 * Manages proximity sensor screen lock during calls to prevent accidental ear touches
 * when using the physical EARPIECE route. Safely releases when using SPEAKER, BLUETOOTH or when call ends.
 */
class ProximityController(context: Context) {

    companion object {
        private const val TAG = "AuraProximityCtrl"
        private const val WAKE_LOCK_TAG = "aura:proximity_lock"
        const val WAIT_FOR_NO_PROXIMITY_FLAG = 1 // PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY
    }

    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private var wakeLock: PowerManager.WakeLock? = null

    val isSupported: Boolean
        get() = wakeLock != null

    val isHeld: Boolean
        get() = wakeLock?.isHeld == true

    init {
        try {
            if (powerManager != null && powerManager.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
                wakeLock = powerManager.newWakeLock(
                    PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                    WAKE_LOCK_TAG
                ).apply {
                    setReferenceCounted(false)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Proximity wake lock not supported on this hardware", e)
        }
    }

    @Synchronized
    fun onCallStateOrRouteChanged(isCallActive: Boolean, route: AudioRoute) {
        val shouldLock = isCallActive && route == AudioRoute.EARPIECE
        if (shouldLock) {
            acquire()
        } else {
            release(WAIT_FOR_NO_PROXIMITY_FLAG)
        }
    }

    @Synchronized
    fun releaseImmediately() {
        release(0)
    }

    @Synchronized
    fun acquire() {
        val lock = wakeLock ?: return
        if (!lock.isHeld) {
            try {
                lock.acquire()
                Log.d(TAG, "Proximity wake lock acquired")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to acquire proximity wake lock", e)
            }
        }
    }

    @Synchronized
    fun release(flags: Int = 0) {
        val lock = wakeLock ?: return
        if (lock.isHeld) {
            try {
                if (flags != 0) {
                    lock.release(flags)
                } else {
                    lock.release()
                }
                Log.d(TAG, "Proximity wake lock released with flags=$flags")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to release proximity wake lock", e)
            }
        }
    }
}
