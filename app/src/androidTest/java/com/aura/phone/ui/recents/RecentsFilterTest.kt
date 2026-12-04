package com.aura.phone.ui.recents

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.aura.phone.core.calllog.CallLogRepository
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallGroup
import com.aura.phone.core.model.CallLogFilter
import com.aura.phone.core.model.CallRecord
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class RecentsFilterTest {
    @get:Rule val compose = createComposeRule()

    @Test fun eachSegmentRequestsTheMatchingProviderFilter() {
        var requested: CallLogFilter? = null
        val repository = object : CallLogRepository {
            override fun getCallLogs(filter: CallLogFilter) = flowOf(emptyList<CallGroup>()).also { requested = filter }
            override suspend fun deleteCall(callId: Long) = false
            override suspend fun deleteCalls(callIds: List<Long>) = false
        }
        compose.setContent { RecentsScreen(repository, onCallClick = {}) }
        for ((filter, label) in CallLogFilter.entries.zip(listOf("All", "Missed", "Incoming", "Outgoing"))) {
            compose.onNodeWithText(label).performClick().assertIsSelected()
            compose.runOnIdle { assertEquals(filter, requested) }
        }
    }

    @Test fun filterBarRemainsStickyWhileScrollingRecentsList() {
        val sampleGroups = (1..25).map { idx ->
            CallGroup(
                primaryId = idx.toLong(),
                number = "+155500010$idx",
                displayName = "Caller $idx",
                direction = CallDirection.INCOMING,
                latestTimestampMillis = System.currentTimeMillis() - idx * 60_000L,
                records = listOf(CallRecord(idx.toLong(), "+155500010$idx", "Caller $idx", System.currentTimeMillis(), 30L, CallDirection.INCOMING)),
                dateGroup = "Today"
            )
        }
        val repository = object : CallLogRepository {
            override fun getCallLogs(filter: CallLogFilter) = flowOf(sampleGroups)
            override suspend fun deleteCall(callId: Long) = false
            override suspend fun deleteCalls(callIds: List<Long>) = false
        }
        compose.setContent { RecentsScreen(repository, onCallClick = {}) }
        compose.onRoot().performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithText("All").assertIsDisplayed()
        compose.onNodeWithText("Missed").assertIsDisplayed()
        compose.onNodeWithText("Incoming").assertIsDisplayed()
        compose.onNodeWithText("Outgoing").assertIsDisplayed()
    }
}
