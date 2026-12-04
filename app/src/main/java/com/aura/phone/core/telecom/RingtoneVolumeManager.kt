package com.aura.phone.core.telecom

import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.util.Log
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState

/**
 * Clean-room opt-in maximum ringtone volume controller for incoming calls.
 *
 * Guarantees:
 * - Default disabled unless user explicitly enables [maxRingtoneVolumeIncoming].
 * - Never alters volume in Silent, Vibrate, or Do Not Disturb (when restricted).
 * - Never adjusts unrelated media/call streams; operates solely on STREAM_RING.
 * - Detects if the user manually adjusted STREAM_RING volume during the ring and does
 *   not overwrite the user's manual change upon call end/answer.
 * - Persists prior volume in SharedPreferences to recover safely after process recreation.
 */
class RingtoneVolumeManager(
    private val context: Context,
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    private val audioGateway: AudioVolumeGateway = AndroidAudioVolumeGateway(context)
) {
    companion object {
        private const val TAG = "AuraRingVolume"
        private const val PREFS_NAME = "aura_ring_volume_state"
        private const val KEY_BOOSTED = "is_boosted"
        private const val KEY_PREV_VOLUME = "previous_ring_volume"
        private const val KEY_APPLIED_MAX_VOLUME = "applied_max_volume"
    }

    interface AudioVolumeGateway {
        fun getRingerMode(): Int
        fun isInterruptionFilterRestrictingRing(): Boolean
        fun getRingVolume(): Int
        fun getMaxRingVolume(): Int
        fun setRingVolume(volume: Int): Boolean
    }

    private class AndroidAudioVolumeGateway(private val context: Context) : AudioVolumeGateway {
        private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

        override fun getRingerMode(): Int =
            audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL

        override fun isInterruptionFilterRestrictingRing(): Boolean {
            val nm = notificationManager ?: return false
            return when (nm.currentInterruptionFilter) {
                NotificationManager.INTERRUPTION_FILTER_NONE,
                NotificationManager.INTERRUPTION_FILTER_ALARMS -> true
                else -> false
            }
        }

        override fun getRingVolume(): Int =
            audioManager?.getStreamVolume(AudioManager.STREAM_RING) ?: -1

        override fun getMaxRingVolume(): Int =
            audioManager?.getStreamMaxVolume(AudioManager.STREAM_RING) ?: -1

        override fun setRingVolume(volume: Int): Boolean {
            val am = audioManager ?: return false
            return try {
                am.setStreamVolume(AudioManager.STREAM_RING, volume, 0)
                true
            } catch (e: SecurityException) {
                Log.w(TAG, "Cannot modify STREAM_RING due to DND/policy", e)
                false
            } catch (e: Exception) {
                Log.w(TAG, "Failed modifying STREAM_RING", e)
                false
            }
        }
    }

    @Synchronized
    fun onCallsChanged(calls: List<CallSnapshot>, featureEnabled: Boolean) {
        val hasRingingIncoming = calls.any { it.isIncoming && it.state == CallState.RINGING_INCOMING }
        if (featureEnabled && hasRingingIncoming) {
            boostIfAllowed()
        } else {
            restoreIfBoosted()
        }
    }

    @Synchronized
    fun boostIfAllowed() {
        if (prefs.getBoolean(KEY_BOOSTED, false)) return
        if (audioGateway.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return
        if (audioGateway.isInterruptionFilterRestrictingRing()) return

        val current = audioGateway.getRingVolume()
        val max = audioGateway.getMaxRingVolume()
        if (current < 0 || max <= 0 || current >= max) return

        // Persist prior state before changing volume so crash/recreation can still restore
        prefs.edit()
            .putBoolean(KEY_BOOSTED, true)
            .putInt(KEY_PREV_VOLUME, current)
            .putInt(KEY_APPLIED_MAX_VOLUME, max)
            .apply()

        if (!audioGateway.setRingVolume(max)) {
            clearBoostState()
        }
    }

    @Synchronized
    fun restoreIfBoosted() {
        if (!prefs.getBoolean(KEY_BOOSTED, false)) return
        val prevVolume = prefs.getInt(KEY_PREV_VOLUME, -1)
        val appliedMax = prefs.getInt(KEY_APPLIED_MAX_VOLUME, -1)
        clearBoostState()

        val currentVolume = audioGateway.getRingVolume()
        // Respect manual volume changes made by the user during the incoming call
        if (appliedMax > 0 && currentVolume >= 0 && currentVolume != appliedMax) {
            Log.i(TAG, "User manually changed ring volume during call; preserving user setting")
            return
        }
        if (prevVolume >= 0 && audioGateway.getRingerMode() == AudioManager.RINGER_MODE_NORMAL) {
            audioGateway.setRingVolume(prevVolume)
        }
    }

    private fun clearBoostState() {
        prefs.edit()
            .putBoolean(KEY_BOOSTED, false)
            .remove(KEY_PREV_VOLUME)
            .remove(KEY_APPLIED_MAX_VOLUME)
            .apply()
    }
}
