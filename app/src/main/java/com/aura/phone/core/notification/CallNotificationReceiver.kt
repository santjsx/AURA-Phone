package com.aura.phone.core.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.aura.phone.AuraApplication
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.telecom.CallAction
import com.aura.phone.core.telecom.CallActionResult

class CallNotificationReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "AuraNotifReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val callId = intent.getStringExtra(CallNotificationManager.EXTRA_CALL_ID) ?: run {
            Log.w(TAG, "Notification action received without call ID")
            return
        }

        val app = context.applicationContext as? AuraApplication ?: return
        val dispatcher = app.callActionDispatcher
        val coordinator = app.callPresentationCoordinator
        if (!coordinator.validateActionTarget(callId)) {
            app.callingDiagnostics.record("STALE_EVENT_REJECTED", callId, "Notification action=$action targeted inactive call")
            app.callNotificationManager.cancelIncomingCallNotification(callId)
            return
        }
        app.callingDiagnostics.record("NOTIF_ACT", callId, "Notification action=$action")
        Log.i(TAG, "Notification action received: $action for call $callId")

        when (action) {
            CallNotificationManager.ACTION_ANSWER -> {
                val result = dispatcher.dispatch(CallAction.AnswerCall(callId))
                if (result is CallActionResult.Rejected) {
                    Log.w(TAG, "ACTION_ANSWER rejected for call $callId: ${result.error.diagnosticDetail}")
                }
            }
            CallNotificationManager.ACTION_REJECT -> {
                val result = dispatcher.dispatch(CallAction.RejectCall(callId))
                if (result is CallActionResult.Dispatched || result is CallActionResult.NoOpAlreadyInState) {
                    app.callNotificationManager.cancelIncomingCallNotification(callId)
                } else if (result is CallActionResult.Rejected) {
                    Log.w(TAG, "ACTION_REJECT rejected for call $callId: ${result.error.diagnosticDetail}")
                }
            }
            CallNotificationManager.ACTION_HANG_UP -> {
                dispatcher.dispatch(CallAction.DisconnectCall(callId))
            }
            CallNotificationManager.ACTION_TOGGLE_MUTE -> {
                val currentMuted = app.callRegistry.sessionState.value.isMuted
                dispatcher.dispatch(CallAction.SetMuted(!currentMuted))
            }
            CallNotificationManager.ACTION_TOGGLE_SPEAKER -> {
                val session = app.callRegistry.sessionState.value
                val nextRoute = if (session.audioRoute == AudioRoute.SPEAKER) {
                    when {
                        AudioRoute.BLUETOOTH in session.availableAudioRoutes -> AudioRoute.BLUETOOTH
                        AudioRoute.HEADSET in session.availableAudioRoutes -> AudioRoute.HEADSET
                        AudioRoute.EARPIECE in session.availableAudioRoutes -> AudioRoute.EARPIECE
                        else -> session.availableAudioRoutes.firstOrNull { it != AudioRoute.SPEAKER } ?: AudioRoute.EARPIECE
                    }
                } else {
                    AudioRoute.SPEAKER
                }
                dispatcher.dispatch(CallAction.SelectAudioRoute(nextRoute))
            }
            else -> Log.w(TAG, "Ignoring unknown notification action: $action")
        }
    }
}
