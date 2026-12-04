package com.aura.phone.ui

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.aura.phone.core.designsystem.components.isolateBackgroundWhen
import com.aura.phone.core.designsystem.components.modalTouchBoundary
import com.aura.phone.core.designsystem.components.safeNavigationAndImePadding
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.poster.PosterRepository
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterPresets
import com.aura.phone.core.search.T9SearchEngine
import com.aura.phone.ui.keypad.DialpadBottomSheetOverlay
import com.aura.phone.ui.poster.PosterStudioScreen
import com.aura.phone.ui.search.SearchScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalFoundationApi::class)
class TouchIsolationRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakePosterRepo : PosterRepository {
        private val flow = MutableStateFlow(PosterPresets.VICE_CITY.poster)
        override fun getPosterForContact(lookupKey: String): Flow<ContactPoster?> = flowOf(null)
        override fun getGlobalPoster(): Flow<ContactPoster> = flow
        override fun resolvePoster(lookupKey: String?): Flow<ContactPoster> = flow
        override suspend fun savePoster(poster: ContactPoster): Boolean = true
        override suspend fun deletePoster(lookupKey: String): Boolean = true
        override suspend fun importPhotoAsset(sourceUri: Uri): String? = null
    }

    @Test
    fun posterStudioBlocksBackgroundClicksLongPressAndScrollUntilDismissed() {
        var showPoster by mutableStateOf(true)
        var bgClicks by mutableIntStateOf(0)
        var bgLongClicks by mutableIntStateOf(0)
        val bgListState = androidx.compose.foundation.lazy.LazyListState()

        composeRule.setContent {
            AuraTheme {
                Box(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .isolateBackgroundWhen(showPoster)
                    ) {
                        Button(
                            onClick = { bgClicks++ },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .testTag("bg_button")
                        ) { Text("Background Call") }

                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .testTag("bg_long_press")
                                .combinedClickable(
                                    onClick = { bgClicks++ },
                                    onLongClick = { bgLongClicks++ }
                                )
                        )

                        LazyColumn(
                            state = bgListState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .testTag("bg_list")
                        ) {
                            items(50) { idx ->
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(64.dp)
                                        .clickable { bgClicks++ }
                                ) { Text("Row $idx") }
                            }
                        }
                    }

                    if (showPoster) {
                        Box(Modifier.fillMaxSize().modalTouchBoundary()) {
                            PosterStudioScreen(
                                posterRepository = FakePosterRepo(),
                                contactLookupKey = null,
                                contactName = "Aria",
                                onDismiss = { showPoster = false },
                                onSaved = { showPoster = false }
                            )
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val initialFirstVisible = bgListState.firstVisibleItemIndex

        // Tap, long-press, and swipe directly over underlying background coordinates
        composeRule.onNodeWithTag("bg_button").performTouchInput { click(center) }
        composeRule.onNodeWithTag("bg_long_press").performTouchInput { longClick(center) }
        composeRule.onNodeWithTag("bg_list").performTouchInput { swipeUp() }
        composeRule.waitForIdle()

        assertEquals(0, bgClicks)
        assertEquals(0, bgLongClicks)
        assertEquals(initialFirstVisible, bgListState.firstVisibleItemIndex)

        // Foreground tool button remains responsive
        composeRule.onNodeWithText("Text").performClick()
        composeRule.waitForIdle()
        assertEquals(0, bgClicks)

        // Dismiss Poster Studio and confirm background button works cleanly (no ghost interceptor)
        composeRule.runOnUiThread { showPoster = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bg_button").performClick()
        assertEquals(1, bgClicks)
    }

    @Test
    fun dialpadOverlayAndSearchOverlayIsolateBackgroundControls() {
        var showDialpad by mutableStateOf(true)
        var showSearch by mutableStateOf(false)
        var bgClicks by mutableIntStateOf(0)

        composeRule.setContent {
            AuraTheme {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .isolateBackgroundWhen(showDialpad || showSearch)
                    ) {
                        Button(
                            onClick = { bgClicks++ },
                            modifier = Modifier
                                .align(Alignment.Center)
                                .testTag("isolated_bg_btn")
                        ) { Text("Trigger") }
                    }

                    DialpadBottomSheetOverlay(
                        visible = showDialpad,
                        dialedNumber = "",
                        onDialedNumberChange = {},
                        simAccounts = emptyList(),
                        t9SearchEngine = T9SearchEngine(),
                        onPlaceCall = { _, _ -> },
                        onDismiss = { showDialpad = false }
                    )

                    if (showSearch) {
                        SearchScreen(
                            contacts = emptyList(),
                            suggestedContacts = emptyList(),
                            t9SearchEngine = T9SearchEngine(),
                            onCallClick = {},
                            onSelectContact = {},
                            onNavigateBack = { showSearch = false }
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        // Tapping behind dialpad does not click background
        composeRule.onNodeWithTag("dialpad_number_region").performClick()
        assertEquals(0, bgClicks)

        // Switching to Search keeps background isolated
        composeRule.runOnUiThread {
            showDialpad = false
            showSearch = true
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("isolated_bg_btn").performTouchInput { click(center) }
        assertEquals(0, bgClicks)

        // Dismissing restores normal background clicks
        composeRule.runOnUiThread { showSearch = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("isolated_bg_btn").assertIsDisplayed().performClick()
        assertEquals(1, bgClicks)
    }

    @Test
    fun modalScrollableSurfaceScrollsOnCompactViewportWhileIsolatingBackground() {
        var bgClicks by mutableIntStateOf(0)
        var lastSelectedRow by mutableIntStateOf(-1)
        val fgListState = androidx.compose.foundation.lazy.LazyListState()

        composeRule.setContent {
            AuraTheme {
                Box(Modifier.size(width = 360.dp, height = 460.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .isolateBackgroundWhen(true)
                    ) {
                        Button(
                            onClick = { bgClicks++ },
                            modifier = Modifier
                                .align(Alignment.Center)
                                .testTag("settings_bg_btn")
                        ) { Text("Hidden Behind Settings") }
                    }

                    // Mirrors SettingsMainListContent: Column + modalTouchBoundary + header + weighted LazyColumn
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .modalTouchBoundary()
                    ) {
                        Text(
                            text = "Settings",
                            modifier = Modifier.padding(16.dp)
                        )
                        LazyColumn(
                            state = fgListState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .safeNavigationAndImePadding()
                                .testTag("settings_scroll_list")
                        ) {
                            items(20) { index ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(64.dp)
                                        .clickable { lastSelectedRow = index }
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text("Setting Item $index")
                                }
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertEquals(0, fgListState.firstVisibleItemIndex)

        // Scroll past compact viewport to bottom entry and tap it
        composeRule.onNodeWithText("Setting Item 19").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(19, lastSelectedRow)
        assertEquals(0, bgClicks)
    }
}
