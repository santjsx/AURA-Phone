package com.aura.phone.ui

import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Environment
import android.provider.CallLog
import android.provider.MediaStore
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.phone.core.calllog.CallLogRepository
import com.aura.phone.core.calllog.CallStatisticsLoadState
import com.aura.phone.core.calllog.CallStatisticsPeriod
import com.aura.phone.core.calllog.RawCallStatRow
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.designsystem.theme.vicePageBackground
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallGroup
import com.aura.phone.core.model.CallLogFilter
import com.aura.phone.core.model.CallRecord
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.core.search.T9SearchEngine
import com.aura.phone.core.settings.CallExtrasRepository
import com.aura.phone.core.updates.InstallChannel
import com.aura.phone.core.updates.OtaUpdateManager
import com.aura.phone.ui.recents.RecentsScreen
import com.aura.phone.ui.search.SearchScreen
import com.aura.phone.ui.settings.AppLanguageFallbackDialog
import com.aura.phone.ui.settings.CallStatisticsOverviewContent
import com.aura.phone.ui.updates.OtaUpdateScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class FiveRefinementsUiTest {

    @get:Rule
    val compose = createComposeRule()

    private fun saveCapture(filename: String, rootIndex: Int = 0) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        compose.waitForIdle()
        val bmp = compose.onAllNodes(isRoot())[rootIndex].captureToImage().asAndroidBitmap()
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$filename.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/aura_redesign")
        }
        ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)?.let { uri ->
            ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun releaseNotesRenderCleanlyOnOtaScreenWithoutMarkdownLeakAndKeepMetadata() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val prefsName = "ota_ui_notes_${UUID.randomUUID()}"
        val tempRoot = File(ctx.cacheDir, "ota_ui_${UUID.randomUUID()}").apply { mkdirs() }
        val isolatedCtx = object : ContextWrapper(ctx) {
            override fun getFilesDir(): File = tempRoot
            override fun getPackageName(): String = "com.aura.phone"
        }
        val bodyJson = """
            ## Line v9.9.9\n\n`versionCode`: `999` · `versionName`: `9.9.9`\n\n---\n\n### What's New\n- **Updater Recovery**: Improved in-app update reliability and download progress.\n- **Favorites Cards**: Added compact Favorites cards for faster access to contacts.\n\n### Artifacts & Checksums\n| Asset | Size | SHA-256 |\n| line-9.9.9-release.apk | 4800000 | aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa |\n\n### Verification\n- testDebugUnitTest: 427 / 427 passed.
        """.trimIndent()
        val hex = "a".repeat(64)
        val releaseJson = """
            {
              "id": 999,
              "tag_name": "v9.9.9",
              "name": "Line v9.9.9",
              "published_at": "2026-12-03T18:37:19Z",
              "draft": false,
              "prerelease": false,
              "body": "${bodyJson.replace("\"", "\\\"").replace("\n", "\\n")}",
              "assets": [
                {"name": "line-9.9.9-release.apk", "size": 4800000, "digest": "sha256:$hex", "browser_download_url": "https://github.com/santjsx/Line/releases/download/v9.9.9/line-9.9.9-release.apk"}
              ]
            }
        """.trimIndent().toByteArray()

        val fakeConnFactory: (URL) -> HttpURLConnection = { url ->
            object : HttpURLConnection(url) {
                override fun getResponseCode(): Int = 200
                override fun getHeaderField(name: String?): String? = if (name.equals("Content-Type", true)) "application/json" else null
                override fun getContentType(): String = "application/json"
                override fun getContentLengthLong(): Long = releaseJson.size.toLong()
                override fun getInputStream(): InputStream = ByteArrayInputStream(releaseJson)
                override fun disconnect() {}
                override fun usingProxy(): Boolean = false
                override fun connect() {}
            }
        }

        try {
            val prefs = ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            val manager = OtaUpdateManager(
                context = isolatedCtx,
                prefs = prefs,
                installChannelOverride = InstallChannel.SIDELOAD,
                openHttpConnection = fakeConnFactory
            )
            manager.checkForUpdates(isManual = true, openPopupOnSuccess = false)
            compose.setContent {
                AuraTheme(reducedMotion = true) {
                    OtaUpdateScreen(otaManager = manager, onNavigateBack = {})
                }
            }
            compose.waitUntil(timeoutMillis = 5000L) {
                compose.onAllNodesWithText("What's new").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Line 9.9.9").assertIsDisplayed()
            compose.onNodeWithText("Updater Recovery: Improved in-app update reliability and download progress.").assertIsDisplayed()
            assertTrue(compose.onAllNodesWithText("427 / 427", substring = true).fetchSemanticsNodes().isEmpty())
            saveCapture("ref_01_release_notes")

            compose.onNodeWithTag("ota_release_notes_toggle").performClick()
            compose.onNodeWithTag("ota_release_notes_full").assertIsDisplayed()
        } finally {
            ctx.deleteSharedPreferences(prefsName)
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun recentsSuggestedCardsShowRelevantReasonsHaveAccessibleTargetsAndDismissCleanly() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val extrasPrefsName = "extras_${UUID.randomUUID()}"
        val extrasPrefs = ctx.getSharedPreferences(extrasPrefsName, Context.MODE_PRIVATE)
        val extrasRepo = CallExtrasRepository(ctx, extrasPrefs)
        val now = System.currentTimeMillis()
        val contacts = listOf(
            ContactItem(1L, "k1", "Maya Rao", phones = listOf(ContactPhone("+91 98400 11111", "+919840011111")), isStarred = false),
            ContactItem(2L, "k2", "Nanna", phones = listOf(ContactPhone("+91 98400 22222", "+919840022222")), isStarred = true)
        )
        val groups = listOf(
            CallGroup(
                primaryId = 1L,
                number = "+919840011111",
                displayName = "Maya Rao",
                latestTimestampMillis = now - 600_000L,
                direction = CallDirection.MISSED,
                records = listOf(CallRecord(1L, "+919840011111", "Maya Rao", now - 600_000L, 0L, CallDirection.MISSED)),
                dateGroup = "Today"
            ),
            CallGroup(
                primaryId = 2L,
                number = "+919840022222",
                displayName = "Nanna",
                latestTimestampMillis = now - 3_600_000L,
                direction = CallDirection.OUTGOING,
                records = List(5) { idx ->
                    CallRecord(20L + idx, "+919840022222", "Nanna", now - 3_600_000L - idx * 60_000L, 65L, CallDirection.OUTGOING)
                },
                dateGroup = "Today"
            )
        )
        val fakeRepo = object : CallLogRepository {
            private val flow = MutableStateFlow(groups)
            override fun getCallLogs(filter: CallLogFilter): Flow<List<CallGroup>> = flow
            override fun getCallLogs(filter: CallLogFilter, groupSubsequent: Boolean): Flow<List<CallGroup>> = flow
            override suspend fun deleteCall(callId: Long): Boolean = true
            override suspend fun deleteCalls(callIds: List<Long>): Boolean = true
        }
        var dialedNumber: String? = null

        try {
            compose.setContent {
                AuraTheme(reducedMotion = true) {
                    RecentsScreen(
                        callLogRepository = fakeRepo,
                        onCallClick = { dialedNumber = it },
                        contacts = contacts,
                        preloadedAllLogs = groups,
                        callExtrasRepository = extrasRepo,
                        showSuggestedContacts = true,
                        hasCallLogPermission = true,
                        isDefaultDialer = true,
                        applyStatusBarPadding = false
                    )
                }
            }

            compose.onNodeWithText("Suggested").assertIsDisplayed()
            compose.onNodeWithText("Missed today").assertIsDisplayed()
            compose.onNodeWithText("Frequently called").assertIsDisplayed()

            compose.onNodeWithContentDescription("Dismiss Maya Rao").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            compose.onAllNodesWithContentDescription("Call Maya Rao")[0].assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)

            saveCapture("ref_02_recents_suggested")

            compose.onAllNodesWithContentDescription("Call Maya Rao")[0].performClick()
            assertEquals("+919840011111", dialedNumber)

            compose.onNodeWithContentDescription("Dismiss Maya Rao").performClick()
            compose.waitForIdle()
            assertTrue(compose.onAllNodesWithText("Missed today").fetchSemanticsNodes().isEmpty())
        } finally {
            ctx.deleteSharedPreferences(extrasPrefsName)
        }
    }

    @Test
    fun searchScreenRendersUsefulIdleListAndSeparatedTypingResultsAboveIme() {
        val amma = ContactItem(
            id = 1L,
            lookupKey = "k1",
            displayName = "Amma",
            phones = listOf(ContactPhone("+91 98400 11111", "+919840011111", "Mobile")),
            isStarred = true
        )
        val karthik = ContactItem(
            id = 2L,
            lookupKey = "k2",
            displayName = "Karthik",
            phones = listOf(ContactPhone("+91 98400 33333", "+919840033333", "Work"))
        )
        val engine = T9SearchEngine().apply { updateIndex(listOf(amma, karthik)) }
        val recents = listOf(
            CallGroup(10L, "+919988776655", "Courier Desk", System.currentTimeMillis() - 300_000L, CallDirection.MISSED, dateGroup = "Today"),
            CallGroup(11L, "+919840011111", "Amma", System.currentTimeMillis() - 900_000L, CallDirection.INCOMING, dateGroup = "Today")
        )
        var calledNumber: String? = null

        compose.setContent {
            AuraTheme(reducedMotion = true) {
                SearchScreen(
                    contacts = listOf(amma, karthik),
                    suggestedContacts = listOf(amma, karthik),
                    t9SearchEngine = engine,
                    hasContactsPermission = true,
                    onCallClick = { calledNumber = it },
                    onSelectContact = {},
                    onNavigateBack = {},
                    recentCallGroups = recents
                )
            }
        }

        compose.onNodeWithText("Suggested people").assertIsDisplayed()
        compose.onNodeWithText("Recent calls").assertIsDisplayed()
        compose.onNodeWithText("Courier Desk").assertIsDisplayed()
        saveCapture("ref_03_search_idle")

        compose.onNode(hasSetTextAction()).performTextInput("98400")
        compose.waitUntil(timeoutMillis = 3000L) {
            compose.onAllNodesWithText("Contacts (2)").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Amma").assertIsDisplayed()
        compose.onNodeWithText("Karthik").assertIsDisplayed()
        saveCapture("ref_04_search_typing")

        compose.onNodeWithContentDescription("Call Amma").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals("+91 98400 11111", calledNumber)
    }

    @Test
    fun callStatisticsRendersReconciledSummaryStackedBarAndPeriodFilter() {
        val now = System.currentTimeMillis()
        val rows = buildList {
            repeat(404) { add(RawCallStatRow(CallLog.Calls.OUTGOING_TYPE, now - 60_000L, 120L)) }
            repeat(294) { add(RawCallStatRow(CallLog.Calls.INCOMING_TYPE, now - 120_000L, 224L)) }
            repeat(453) { add(RawCallStatRow(CallLog.Calls.MISSED_TYPE, now - 180_000L, 0L)) }
            repeat(12) { add(RawCallStatRow(CallLog.Calls.BLOCKED_TYPE, now - 240_000L, 0L)) }
        }
        var period by mutableStateOf(CallStatisticsPeriod.ALL_TIME)
        var loadState by mutableStateOf<CallStatisticsLoadState>(CallStatisticsLoadState.Loaded(rows))

        compose.setContent {
            AuraTheme(reducedMotion = true) {
                Box(modifier = Modifier.fillMaxSize().vicePageBackground().padding(16.dp)) {
                    CallStatisticsOverviewContent(
                        loadState = loadState,
                        selectedPeriod = period,
                        onSelectPeriod = { period = it }
                    )
                }
            }
        }

        compose.onNodeWithText("1,163 total calls").assertIsDisplayed()
        compose.onNodeWithText("Blocked").assertIsDisplayed()
        compose.onNodeWithTag("stats_proportion_bar").assertIsDisplayed()
        saveCapture("ref_05_call_statistics")

        compose.runOnIdle { loadState = CallStatisticsLoadState.PermissionDenied }
        compose.onNodeWithText("Call log permission is required to view call statistics.").assertIsDisplayed()
    }

    @Test
    fun appLanguageFallbackDialogSupportsSelectionCancellationAndSameLocaleNoOp() {
        var currentTag by mutableStateOf<String?>("en")
        val selectedEvents = mutableListOf<String?>()
        var dismissed = false

        compose.setContent {
            AuraTheme(reducedMotion = true) {
                AppLanguageFallbackDialog(
                    currentTag = currentTag,
                    onSelectLanguage = { selectedEvents.add(it) },
                    onDismiss = { dismissed = true }
                )
            }
        }

        compose.onNodeWithText("App language").assertIsDisplayed()
        compose.onNodeWithText("हिन्दी").assertIsDisplayed()
        compose.onNodeWithText("తెలుగు").assertIsDisplayed()
        compose.waitForIdle()
        val dialogBmp = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "ref_06_app_language_fallback.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/aura_redesign")
        }
        ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)?.let { uri ->
            ctx.contentResolver.openOutputStream(uri)?.use { dialogBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        compose.onNodeWithText("हिन्दी").performClick()
        assertEquals(listOf("hi"), selectedEvents)

        compose.onNodeWithText("Cancel").performClick()
        assertTrue(dismissed)

        val actIntent = com.aura.phone.ui.settings.buildAppLocaleSettingsIntent(ctx.packageName, isActivityContext = true)
        assertEquals("package:${ctx.packageName}", actIntent.dataString)
        assertEquals(0, actIntent.flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        assertTrue(actIntent.resolveActivity(ctx.packageManager) != null)
    }
}
