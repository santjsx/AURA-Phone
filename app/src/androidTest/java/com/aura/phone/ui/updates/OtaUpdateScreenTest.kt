package com.aura.phone.ui.updates

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.settings.AppSettings
import com.aura.phone.core.settings.CallExtrasRepository
import com.aura.phone.core.updates.InstallChannel
import com.aura.phone.core.updates.OtaPhase
import com.aura.phone.core.updates.OtaReleaseInfo
import com.aura.phone.core.updates.OtaUpdateManager
import com.aura.phone.core.updates.OtaUpdateState
import com.aura.phone.core.updates.OtaVersionUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

class OtaUpdateScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun parseGitHubAndCustomFeedsSelectMatchingSignedApk() {
        val hexRelease = "b3af3d8c926a648ad51e031275089387ed650c4725f0d2ff547ed25d748dd801"
        val hexDebug = "ebcfb9070a40e06e06d31dfdedc4f68bea0fafe996634608f87f6027d50547a5"
        val json = """
            {
              "tag_name": "v2.0.2",
              "name": "AURA Phone v2.0.2",
              "body": "OTA test\nversionCode: 5",
              "published_at": "2026-11-28T10:00:00Z",
              "assets": [
                {
                  "name": "app-release-unsigned.apk",
                  "size": 3000000,
                  "browser_download_url": "https://example.com/unsigned.apk",
                  "url": "https://api.github.com/repos/santjsx/AURA-Phone/releases/assets/1"
                },
                {
                  "name": "app-debug.apk",
                  "size": 63000000,
                  "digest": "sha256:$hexDebug",
                  "browser_download_url": "https://example.com/debug.apk",
                  "url": "https://api.github.com/repos/santjsx/AURA-Phone/releases/assets/2"
                },
                {
                  "name": "app-release.apk",
                  "size": 3831200,
                  "digest": "sha256:$hexRelease",
                  "browser_download_url": "https://example.com/release.apk",
                  "url": "https://api.github.com/repos/santjsx/AURA-Phone/releases/assets/3"
                }
              ]
            }
        """.trimIndent()

        val releaseParsed = OtaVersionUtils.parseGitHubReleaseJson(json, "com.aura.phone")
        assertNotNull(releaseParsed)
        assertEquals("app-release.apk", releaseParsed!!.assetName)
        assertEquals(5L, releaseParsed.versionCode)
        assertEquals(hexRelease, releaseParsed.expectedSha256)

        val debugParsed = OtaVersionUtils.parseGitHubReleaseJson(json, "com.aura.phone.debug")
        assertNotNull(debugParsed)
        assertEquals("app-debug.apk", debugParsed!!.assetName)
        assertEquals(hexDebug, debugParsed.expectedSha256)

        val customJson = """
            {
              "versionName": "2.1.0",
              "versionCode": 6,
              "apkUrl": "https://cdn.example.com/aura-2.1.0.apk",
              "sha256": "$hexRelease",
              "changelog": "Zero edge cases & OTA"
            }
        """.trimIndent()
        val customParsed = OtaVersionUtils.parseCustomFeedJson(customJson, "com.aura.phone")
        assertNotNull(customParsed)
        assertEquals("2.1.0", customParsed!!.versionName)
        assertEquals(6L, customParsed.versionCode)
        assertEquals("https://cdn.example.com/aura-2.1.0.apk", customParsed.downloadUrl)

        val v1Json = """
            {
              "id": 999,
              "tag_name": "v1.0",
              "name": "Line v1.0",
              "draft": false,
              "prerelease": false,
              "published_at": "2026-12-04T10:00:00Z",
              "body": "First public release of Line.\n\n`versionCode`: `33`",
              "assets": [
                {
                  "id": 10,
                  "name": "Line-v1.0.apk",
                  "size": 4900000,
                  "digest": "sha256:$hexRelease",
                  "browser_download_url": "https://github.com/santjsx/Line/releases/download/v1.0/Line-v1.0.apk",
                  "url": "https://api.github.com/repos/santjsx/Line/releases/assets/10"
                },
                {
                  "id": 11,
                  "name": "update-manifest.json",
                  "size": 280,
                  "browser_download_url": "https://github.com/santjsx/Line/releases/download/v1.0/update-manifest.json",
                  "url": "https://api.github.com/repos/santjsx/Line/releases/assets/11"
                }
              ]
            }
        """.trimIndent()
        val v1Parsed = com.aura.phone.core.updates.OtaVersionUtils.parseGitHubReleaseJson(v1Json, "com.aura.phone")
        assertNotNull(v1Parsed)
        assertEquals("Line-v1.0.apk", v1Parsed!!.assetName)
        assertEquals("1.0", v1Parsed.versionName)
        assertEquals(33L, v1Parsed.versionCode)
        assertEquals("https://github.com/santjsx/Line/releases/download/v1.0/update-manifest.json", v1Parsed.manifestAssetUrl)
    }

    @Test fun backupImportRejectsArbitraryUnrecognizedJson() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val prefsName = "backup_reject_${UUID.randomUUID()}"
        val extras = CallExtrasRepository(ctx, ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE))
        try {
            assertNull(extras.importBackupJson("{}", AppSettings()))
            assertNull(extras.importBackupJson("{\"unrelated\": 123}", AppSettings()))
            assertNull(extras.importBackupJson("not json", AppSettings()))
        } finally {
            ctx.deleteSharedPreferences(prefsName)
        }
    }

    @Test fun otaScreenRendersVersionOptionsAndSourceConfigDialog() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val prefsName = "ota_test_${UUID.randomUUID()}"
        val manager = OtaUpdateManager(ctx, ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE))
        try {
            compose.setContent {
                AuraTheme(reducedMotion = true) {
                    OtaUpdateScreen(
                        otaManager = manager,
                        onNavigateBack = {}
                    )
                }
            }

            compose.onNodeWithText("App updates").assertIsDisplayed()
            compose.onNodeWithText("Check for updates").assertIsDisplayed()
            compose.onNodeWithText("Install local APK file").assertIsDisplayed()
            compose.onNodeWithText("Install permission").assertIsDisplayed()
            compose.onNodeWithText("Clear cached update APKs").assertIsDisplayed()

            compose.onNodeWithText("Source").performClick()
            compose.onNodeWithText("Update source").assertIsDisplayed()
            compose.onNodeWithText("Cancel").performClick()
            compose.waitForIdle()
            compose.onNodeWithText("Update source").assertDoesNotExist()
        } finally {
            ctx.deleteSharedPreferences(prefsName)
        }
    }

    @Test fun updatePromptDialogTransitionsAndInvokesActions() {
        val release = OtaReleaseInfo(
            tagName = "v2.11.0",
            versionName = "2.11.0",
            versionCode = 25L,
            title = "Line v2.11.0",
            changelog = "Refined Sunset Grid keypad and native in-app updates.",
            publishedAt = null,
            assetName = "line-2.11.0-release.apk",
            downloadUrl = "https://github.com/santjsx/Line/releases/download/v2.11.0/line-2.11.0-release.apk",
            apiAssetUrl = null,
            sizeBytes = 14_680_064L,
            expectedSha256 = "a".repeat(64)
        )
        var state by mutableStateOf(
            OtaUpdateState(
                currentVersionName = "2.10.1",
                currentVersionCode = 24L,
                phase = OtaPhase.UpdateAvailable(release),
                isPromptVisible = true
            )
        )
        var downloadTapped = false
        var laterTapped = false
        var cancelTapped = false
        var installTapped = false

        compose.setContent {
            AuraTheme(reducedMotion = true) {
                UpdatePromptDialog(
                    state = state,
                    onDownload = { downloadTapped = true },
                    onLater = { laterTapped = true },
                    onCancelDownload = { cancelTapped = true },
                    onInstall = { _, _ -> installTapped = true },
                    onRequestInstallPermission = {},
                    onDismiss = {}
                )
            }
        }

        compose.onNodeWithTag("ota_prompt_dialog").assertIsDisplayed()
        compose.onNodeWithText("Update available").assertIsDisplayed()
        compose.onNodeWithTag("ota_prompt_later").performClick()
        assertTrue(laterTapped)
        compose.onNodeWithTag("ota_prompt_download").performClick()
        assertTrue(downloadTapped)

        compose.runOnIdle {
            state = state.copy(
                phase = OtaPhase.Downloading(
                    release = release,
                    bytesDownloaded = 7_340_032L,
                    totalBytes = 14_680_064L,
                    bytesPerSecond = 2_400_000L
                )
            )
        }
        compose.onNodeWithText("Downloading update").assertIsDisplayed()
        compose.onNodeWithTag("ota_prompt_progress").assertIsDisplayed()
        compose.onNodeWithTag("ota_prompt_cancel").performClick()
        assertTrue(cancelTapped)

        compose.runOnIdle { state = state.copy(phase = OtaPhase.Verifying(release)) }
        compose.onNodeWithText("Verifying update…").assertIsDisplayed()

        compose.runOnIdle {
            state = state.copy(
                phase = OtaPhase.ReadyToInstall(
                    release = release,
                    apkFile = File("/data/local/tmp/dummy.apk"),
                    verification = com.aura.phone.core.updates.OtaVerificationResult(isValid = true, versionCode = 25L)
                )
            )
        }
        compose.onNodeWithText("Ready to install").assertIsDisplayed()
        compose.onNodeWithTag("ota_prompt_install").performClick()
        assertTrue(installTapped)
    }

    @Test fun parseGitHubAndManifestValidateDraftsPrereleasesSdkAbiAndSize() {
        val hex = "b3af3d8c926a648ad51e031275089387ed650c4725f0d2ff547ed25d748dd801"
        val assets = """
            [
              {"name":"line-2.11.0-release.apk","size":12000000,"digest":"sha256:$hex","browser_download_url":"https://github.com/santjsx/Line/releases/download/v2.11.0/line-2.11.0-release.apk"},
              {"name":"update-manifest.json","size":300,"browser_download_url":"https://github.com/santjsx/Line/releases/download/v2.11.0/update-manifest.json"}
            ]
        """.trimIndent()
        assertNull(OtaVersionUtils.parseGitHubReleaseJson("""{"tag_name":"v2.11.0","draft":true,"prerelease":false,"assets":$assets}""", "com.aura.phone"))
        assertNull(OtaVersionUtils.parseGitHubReleaseJson("""{"tag_name":"v2.11.0","draft":false,"prerelease":true,"assets":$assets}""", "com.aura.phone"))
        assertNull(OtaVersionUtils.parseGitHubReleaseJson("""{"tag_name":"v2.11.0","draft":false,"prerelease":false,"assets":[{"name":"line-release.apk","size":1000,"browser_download_url":"http://example.com/a.apk"}]}""", "com.aura.phone"))

        val parsed = OtaVersionUtils.parseGitHubReleaseJson("""{"id":99,"tag_name":"v2.11.0","draft":false,"prerelease":false,"assets":$assets}""", "com.aura.phone")
        assertNotNull(parsed)
        assertEquals(99L, parsed!!.releaseId)
        assertEquals("https://github.com/santjsx/Line/releases/download/v2.11.0/update-manifest.json", parsed.manifestAssetUrl)

        val manifestJson = """
            {"schemaVersion":1,"packageName":"com.aura.phone","versionCode":25,"versionName":"2.11.0","minSdk":29,"abi":"universal","assetName":"line-2.11.0-release.apk","sizeBytes":12000000,"sha256":"$hex"}
        """.trimIndent()
        assertNotNull(OtaVersionUtils.parseReleaseManifestJson(manifestJson, "com.aura.phone", deviceSdk = 35, supportedAbis = arrayOf("arm64-v8a")))
        assertNull(OtaVersionUtils.parseReleaseManifestJson(manifestJson, "com.other.pkg", deviceSdk = 35))
        assertNull(OtaVersionUtils.parseReleaseManifestJson(manifestJson, "com.aura.phone", deviceSdk = 28))
        assertNull(OtaVersionUtils.parseReleaseManifestJson(manifestJson.replace("universal", "x86_64"), "com.aura.phone", deviceSdk = 35, supportedAbis = arrayOf("arm64-v8a")))
        assertNull(OtaVersionUtils.parseReleaseManifestJson(manifestJson.replace("12000000", "${OtaUpdateManager.MAX_APK_SIZE_BYTES + 1L}"), "com.aura.phone", deviceSdk = 35))
    }

    @Test fun autoCheckIntervalEtag304DeferralHtmlRejectAndLaunchReconcileWorkOnAndroid() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val prefsName = "ota_lifecycle_${UUID.randomUUID()}"
        val tempRoot = File(ctx.cacheDir, "ota_test_${UUID.randomUUID()}").apply { mkdirs() }
        val isolatedCtx = object : ContextWrapper(ctx) {
            override fun getFilesDir(): File = tempRoot
            override fun getPackageName(): String = "com.aura.phone"
        }
        var nowMillis = 10_000_000L
        val requests = AtomicInteger(0)
        val pkgInfo = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        val installedCode = if (android.os.Build.VERSION.SDK_INT >= 28) pkgInfo.longVersionCode else @Suppress("DEPRECATION") pkgInfo.versionCode.toLong()
        val nextCode = installedCode + 2L
        val dummyBytes = "invalid-binary".toByteArray()
        val dummySha = MessageDigest.getInstance("SHA-256").digest(dummyBytes).joinToString("") { "%02x".format(it) }

        val fakeConnFactory: (URL) -> HttpURLConnection = { url ->
            object : HttpURLConnection(url) {
                private var respCode = 200
                private var respContentType = "application/json"
                private var respEtag: String? = null
                private var respBody: ByteArray = ByteArray(0)

                override fun getResponseCode(): Int {
                    val path = url.path
                    when {
                        path.endsWith("/latest") -> {
                            requests.incrementAndGet()
                            val ifNone = getRequestProperty("If-None-Match")
                            if (ifNone == "\"etag-next\"") {
                                respCode = 304
                                respBody = ByteArray(0)
                            } else {
                                respCode = 200
                                respEtag = "\"etag-next\""
                                respBody = """
                                    {
                                      "id": 777,
                                      "tag_name": "v9.9.9",
                                      "draft": false,
                                      "prerelease": false,
                                      "assets": [
                                        {
                                          "name": "line-9.9.9-release.apk",
                                          "size": ${dummyBytes.size},
                                          "digest": "sha256:$dummySha",
                                          "browser_download_url": "https://github.com/santjsx/Line/releases/download/v9.9.9/line-9.9.9-release.apk"
                                        },
                                        {
                                          "name": "update-manifest.json",
                                          "size": 300,
                                          "browser_download_url": "https://github.com/santjsx/Line/releases/download/v9.9.9/update-manifest.json"
                                        }
                                      ]
                                    }
                                """.trimIndent().toByteArray()
                            }
                        }
                        path.endsWith("/update-manifest.json") -> {
                            respCode = 200
                            respBody = """
                                {"schemaVersion":1,"packageName":"com.aura.phone","versionCode":$nextCode,"versionName":"9.9.9","minSdk":29,"abi":"universal","assetName":"line-9.9.9-release.apk","sizeBytes":${dummyBytes.size},"sha256":"$dummySha"}
                            """.trimIndent().toByteArray()
                        }
                        path.endsWith(".apk") -> {
                            respCode = 200
                            respContentType = "text/html"
                            respBody = "<html>blocked</html>".toByteArray()
                        }
                        else -> respCode = 404
                    }
                    return respCode
                }

                override fun getHeaderField(name: String?): String? = when {
                    name.equals("ETag", ignoreCase = true) -> respEtag
                    name.equals("Content-Type", ignoreCase = true) -> respContentType
                    else -> null
                }

                override fun getContentType(): String = respContentType
                override fun getContentLengthLong(): Long = respBody.size.toLong()
                override fun getInputStream(): InputStream = ByteArrayInputStream(respBody)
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
                clockMillis = { nowMillis },
                installChannelOverride = InstallChannel.SIDELOAD,
                openHttpConnection = fakeConnFactory
            )

            manager.checkForUpdatesIfDue()
            val t0 = System.currentTimeMillis()
            while (manager.state.value.phase !is OtaPhase.UpdateAvailable && System.currentTimeMillis() - t0 < 3000L) {
                Thread.sleep(25)
            }
            assertTrue(manager.state.value.phase is OtaPhase.UpdateAvailable)
            assertEquals(1, requests.get())
            assertTrue(manager.state.value.isPromptVisible)

            val rel = (manager.state.value.phase as OtaPhase.UpdateAvailable).release
            // Interrupted by incoming call or modal clears prompt temporarily WITHOUT 24h deferral, then restores when safe
            manager.onForegroundSafetyChanged(isSafe = false, interruptedByCallOrLock = true)
            assertFalse(manager.state.value.isPromptVisible)
            assertFalse(manager.state.value.isPromptDeferred)
            manager.onForegroundSafetyChanged(isSafe = true)
            assertTrue(manager.state.value.isPromptVisible)

            manager.deferUpdate(rel)
            assertFalse(manager.state.value.isPromptVisible)

            nowMillis += 2L * 3600_000L
            manager.checkForUpdatesIfDue()
            Thread.sleep(150)
            assertEquals(1, requests.get())

            nowMillis += 11L * 3600_000L
            manager.checkForUpdatesIfDue()
            Thread.sleep(250)
            assertEquals(2, requests.get())
            assertFalse(manager.state.value.isPromptVisible)

            // Check triggered from Settings screen with openPopupOnSuccess = false updates phase without popping dialog
            manager.checkForUpdates(isManual = true, openPopupOnSuccess = false)
            Thread.sleep(200)
            assertFalse(manager.state.value.isPromptVisible)

            manager.checkForUpdates(isManual = true, openPopupOnSuccess = true)
            val t1 = System.currentTimeMillis()
            while (!manager.state.value.isPromptVisible && System.currentTimeMillis() - t1 < 3000L) {
                Thread.sleep(25)
            }
            assertTrue(manager.state.value.isPromptVisible)

            manager.downloadUpdate(rel)
            val t2 = System.currentTimeMillis()
            while (manager.state.value.phase !is OtaPhase.Error && System.currentTimeMillis() - t2 < 3000L) {
                Thread.sleep(25)
            }
            assertTrue(manager.state.value.phase is OtaPhase.Error)

            // Play Store channel suppresses auto-check
            val playMgr = OtaUpdateManager(
                context = isolatedCtx,
                prefs = ctx.getSharedPreferences("${prefsName}_play", Context.MODE_PRIVATE),
                installChannelOverride = InstallChannel.PLAY_STORE,
                openHttpConnection = fakeConnFactory
            )
            playMgr.checkForUpdatesIfDue()
            Thread.sleep(100)
            assertEquals(OtaPhase.Idle, playMgr.state.value.phase)

            // Launch reconciliation deletes stale staged files once installed version >= pending version
            val otaDir = File(tempRoot, "ota_updates").apply { mkdirs() }
            File(otaDir, "old_release.apk").writeText("apk")
            File(otaDir, "partial.part").writeText("part")
            prefs.edit().putLong("ota_pending_install_version_code", installedCode).apply()
            val reconcileCtx = object : ContextWrapper(ctx) {
                override fun getFilesDir(): File = tempRoot
            }
            OtaUpdateManager(reconcileCtx, prefs, installChannelOverride = InstallChannel.SIDELOAD)
            assertEquals(0, otaDir.listFiles()?.size ?: 0)
        } finally {
            ctx.deleteSharedPreferences(prefsName)
            ctx.deleteSharedPreferences("${prefsName}_play")
            tempRoot.deleteRecursively()
        }
    }

    @Test fun updatePromptDialogShowsIndeterminateProgressWhenTotalUnknownAndCapturesStates() {
        val release = OtaReleaseInfo(
            tagName = "v2.12.0",
            versionName = "2.12.0",
            versionCode = 27L,
            title = "Line v2.12.0",
            changelog = "<p>Faster call verification and refined Favorites.</p>",
            publishedAt = null,
            assetName = "line-2.12.0-release.apk",
            downloadUrl = "https://github.com/santjsx/Line/releases/download/v2.12.0/line-2.12.0-release.apk",
            apiAssetUrl = null,
            sizeBytes = 0L,
            expectedSha256 = "a".repeat(64)
        )
        var state by mutableStateOf(
            OtaUpdateState(
                currentVersionName = "2.11.1",
                currentVersionCode = 26L,
                phase = OtaPhase.Downloading(
                    release = release,
                    bytesDownloaded = 4_200_000L,
                    totalBytes = 0L,
                    bytesPerSecond = 1_500_000L
                ),
                isPromptVisible = true
            )
        )

        compose.setContent {
            AuraTheme(reducedMotion = true) {
                UpdatePromptDialog(
                    state = state,
                    onDownload = {},
                    onLater = {},
                    onCancelDownload = {},
                    onInstall = { _, _ -> },
                    onRequestInstallPermission = {},
                    onDismiss = {}
                )
            }
        }

        compose.onNodeWithTag("ota_prompt_progress_indeterminate").assertIsDisplayed()
        compose.onNodeWithText("4.0 MB downloaded").assertIsDisplayed()

        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        compose.waitForIdle()
        val bmpIndet = compose.onNodeWithTag("ota_prompt_dialog").captureToImage().asAndroidBitmap()
        val v1 = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "ota_01_indeterminate.png")
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "${android.os.Environment.DIRECTORY_PICTURES}/aura_redesign")
        }
        ctx.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v1)?.let { uri ->
            ctx.contentResolver.openOutputStream(uri)?.use { bmpIndet.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }

        compose.runOnIdle {
            state = state.copy(
                phase = OtaPhase.Error(
                    title = "Download failed",
                    message = "Connection reset while streaming package.",
                    release = release
                )
            )
        }
        compose.onNodeWithText("Download failed").assertIsDisplayed()
        compose.onNodeWithText("Retry").assertIsDisplayed()
        compose.waitForIdle()
        val bmpErr = compose.onNodeWithTag("ota_prompt_dialog").captureToImage().asAndroidBitmap()
        val v2 = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "ota_02_error_retry.png")
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "${android.os.Environment.DIRECTORY_PICTURES}/aura_redesign")
        }
        ctx.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v2)?.let { uri ->
            ctx.contentResolver.openOutputStream(uri)?.use { bmpErr.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
