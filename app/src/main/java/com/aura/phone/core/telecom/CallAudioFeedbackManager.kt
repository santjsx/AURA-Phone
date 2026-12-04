package com.aura.phone.core.telecom

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Clean-room in-call audio and haptic feedback controller.
 * Manages repeating call-waiting tone bursts and connect/disconnect/swap/merge haptics
 * while respecting system ringer mode and user haptic preferences.
 */
class CallAudioFeedbackManager(private val context: Context) {

    companion object {
        private const val TONE_VOLUME = 75
        private const val BEEP_DURATION_MS = 280L
        private const val BEEP_GAP_MS = 110L
        private const val CALL_WAITING_REPEAT_MS = 5_000L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var toneGenerator: ToneGenerator? = null

    @Volatile
    private var isPlayingWaitingTone = false

    private val waitingLoopRunnable = object : Runnable {
        override fun run() {
            if (!isPlayingWaitingTone) return
            playCallWaitingBurst()
            mainHandler.postDelayed(this, CALL_WAITING_REPEAT_MS)
        }
    }

    fun startCallWaitingTone() {
        if (isPlayingWaitingTone) return
        isPlayingWaitingTone = true
        mainHandler.post(waitingLoopRunnable)
    }

    fun stopCallWaitingTone() {
        isPlayingWaitingTone = false
        mainHandler.removeCallbacks(waitingLoopRunnable)
        runCatching { toneGenerator?.stopTone() }
    }

    private fun playCallWaitingBurst() {
        val mode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        if (mode == AudioManager.RINGER_MODE_SILENT) return
        if (mode == AudioManager.RINGER_MODE_VIBRATE) {
            vibratePattern(longArrayOf(0L, 180L, 100L, 180L, 100L, 180L))
            return
        }

        val generator = getOrCreateToneGenerator() ?: return
        var offsetMs = 0L
        repeat(3) {
            mainHandler.postDelayed({
                if (isPlayingWaitingTone) {
                    runCatching {
                        generator.startTone(ToneGenerator.TONE_SUP_CALL_WAITING, BEEP_DURATION_MS.toInt())
                    }
                }
            }, offsetMs)
            offsetMs += BEEP_DURATION_MS + BEEP_GAP_MS
        }
    }

    private fun getOrCreateToneGenerator(): ToneGenerator? {
        if (toneGenerator == null) {
            toneGenerator = runCatching {
                ToneGenerator(AudioManager.STREAM_VOICE_CALL, TONE_VOLUME)
            }.getOrNull()
        }
        return toneGenerator
    }

    fun playConnectHaptic(enabled: Boolean) {
        if (!enabled || isSilentMode()) return
        vibrateOneShot(140L)
    }

    fun playDisconnectHaptic(enabled: Boolean) {
        if (!enabled || isSilentMode()) return
        vibratePattern(longArrayOf(0L, 120L, 80L, 160L))
    }

    fun playSwapHaptic(enabled: Boolean) {
        if (!enabled || isSilentMode()) return
        vibratePattern(longArrayOf(0L, 55L, 40L, 55L))
    }

    fun playMergeHaptic(enabled: Boolean) {
        if (!enabled || isSilentMode()) return
        vibratePattern(longArrayOf(0L, 70L, 35L, 70L, 35L, 70L))
    }

    private fun isSilentMode(): Boolean =
        audioManager?.ringerMode == AudioManager.RINGER_MODE_SILENT

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun vibrateOneShot(durationMs: Long) {
        val vibrator = getVibrator() ?: return
        if (!vibrator.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
                val attrs = AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
                    .build()
                vibrator.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        }
    }

    private fun vibratePattern(pattern: LongArray) {
        val vibrator = getVibrator() ?: return
        if (!vibrator.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = VibrationEffect.createWaveform(pattern, -1)
                val attrs = AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
                    .build()
                vibrator.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, -1)
            }
        }
    }

    fun release() {
        stopCallWaitingTone()
        runCatching { toneGenerator?.release() }
        toneGenerator = null
    }
}
