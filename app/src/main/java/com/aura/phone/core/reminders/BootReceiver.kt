package com.aura.phone.core.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.aura.phone.AuraApplication

class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "AuraBootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            Log.i(TAG, "Device boot completed, rescheduling active callback reminders")
            val app = context.applicationContext as? AuraApplication ?: return
            app.reminderRepository.rescheduleAllPending()
        }
    }
}
