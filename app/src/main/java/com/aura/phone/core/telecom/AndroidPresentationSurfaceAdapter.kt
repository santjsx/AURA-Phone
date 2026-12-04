package com.aura.phone.core.telecom

import android.content.Context
import android.content.Intent
import android.util.Log
import com.aura.phone.core.model.CallSessionState
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.notification.CallNotificationManager
import com.aura.phone.core.notification.OngoingCallForegroundService
import com.aura.phone.ui.call.CallActivity
import java.lang.ref.WeakReference

/**
 * Production implementation of [PresentationSurfaceAdapter] coordinating Android's
 * CallStyle notifications, OngoingCallForegroundService, and CallActivity launches.
 */
class AndroidPresentationSurfaceAdapter(
    private val context: Context,
    private val notificationManager: CallNotificationManager,
    private val diagnostics: CallingDiagnostics? = null
) : PresentationSurfaceAdapter {

    companion object {
        private const val TAG = "AuraPresSurface"
    }

    @Volatile
    private var activeCallActivityRef: WeakReference<CallActivity>? = null

    fun attachCallActivity(activity: CallActivity) {
        activeCallActivityRef = WeakReference(activity)
    }

    fun detachCallActivity(activity: CallActivity) {
        val current = activeCallActivityRef?.get()
        if (current === activity) {
            activeCallActivityRef = null
        }
    }

    override fun canShowIncomingNotifications(): Boolean =
        notificationManager.canShowIncomingCalls()

    override fun showIncomingPopup(
        call: CallSnapshot,
        generation: Long,
        useFullScreenIntent: Boolean
    ): Boolean {
        return try {
            notificationManager.showIncomingPopupNotification(
                call = call,
                generation = generation,
                useFullScreenIntent = useFullScreenIntent
            )
            diagnostics?.record(
                "SURF_POPUP_SHOW",
                call.id,
                "gen=$generation fsi=$useFullScreenIntent state=${call.state}"
            )
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed posting incoming popup notification for call ${call.id}", t)
            diagnostics?.record(
                "SURF_POPUP_ERR",
                call.id,
                "gen=$generation err=${t.javaClass.simpleName}"
            )
            false
        }
    }

    override fun dismissIncomingPopup(expectedCallId: String?, reason: String): Boolean {
        return try {
            val cancelled = notificationManager.cancelIncomingCallNotification(expectedCallId)
            diagnostics?.record(
                "SURF_POPUP_HIDE",
                expectedCallId,
                "reason=$reason cancelled=$cancelled"
            )
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed dismissing incoming popup notification ($reason)", t)
            diagnostics?.record(
                "SURF_POPUP_HIDE_ERR",
                expectedCallId,
                "reason=$reason err=${t.javaClass.simpleName}"
            )
            false
        }
    }

    override fun launchFullScreenCall(
        callId: String,
        generation: Long,
        intentAction: String?
    ): Boolean {
        val intent = Intent(context, CallActivity::class.java).apply {
            if (!intentAction.isNullOrBlank()) {
                action = intentAction
            }
            putExtra(CallActivity.EXTRA_CALL_ID, callId)
            putExtra(CallActivity.EXTRA_GENERATION, generation)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
        }
        return runCatching {
            context.startActivity(intent)
            diagnostics?.record("SURF_FS_LAUNCH", callId, "gen=$generation action=$intentAction")
            true
        }.getOrElse { err ->
            Log.w(TAG, "Unable to launch CallActivity directly for call $callId", err)
            diagnostics?.record(
                "SURF_FS_FAIL",
                callId,
                "gen=$generation err=${err.javaClass.simpleName}"
            )
            false
        }
    }

    override fun minimizeFullScreenCall(callId: String, generation: Long): Boolean {
        val activity = activeCallActivityRef?.get() ?: return false
        return try {
            val moved = activity.moveTaskToBack(true)
            diagnostics?.record("SURF_FS_MIN", callId, "gen=$generation moved=$moved")
            moved
        } catch (t: Throwable) {
            Log.w(TAG, "Failed moving CallActivity to back", t)
            false
        }
    }

    override fun syncOngoingService(session: CallSessionState, hasOngoingCall: Boolean) {
        if (hasOngoingCall) {
            OngoingCallForegroundService.startOrUpdate(context)
        } else {
            OngoingCallForegroundService.stop(context)
        }
    }

    override fun stopAllCallNotifications(reason: String) {
        try {
            notificationManager.cancelAllCallNotifications()
            OngoingCallForegroundService.stop(context)
            diagnostics?.record("SURF_CLEAN_ALL", null, "reason=$reason")
        } catch (t: Throwable) {
            Log.w(TAG, "Failed cleaning up call notifications ($reason)", t)
        }
    }
}
