package com.aura.phone.core.notification

import android.app.Notification
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class CallNotificationRegressionTest {
    @Test fun ongoingCallUsesAnActionableNotificationValidForABoundService() {
        val manager = CallNotificationManager(InstrumentationRegistry.getInstrumentation().targetContext)
        val notification = manager.ongoingNotification(CallSnapshot("test", "5550107", "Test caller", CallState.ACTIVE, false))
        assertNotEquals("android.app.Notification\$CallStyle", notification.extras.getString(Notification.EXTRA_TEMPLATE))
        assertEquals(Notification.CATEGORY_CALL, notification.category)
        assertEquals(CallNotificationManager.CHANNEL_ACTIVE_ID, notification.channelId)
        assertEquals(1, notification.actions.size)
        assertNotNull(notification.actions.single().actionIntent)
        assertNotNull(notification.contentIntent)
    }
}
