package com.aura.phone.core

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import com.aura.phone.core.updates.InstallChannel
import com.aura.phone.core.updates.OtaReleaseInfo
import com.aura.phone.core.updates.OtaReleaseManifest
import com.aura.phone.core.updates.OtaUpdateManager
import com.aura.phone.core.updates.OtaVersionUtils
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class OtaUpdateTest {

    @Test
    fun `semver comparison handles v prefixes multi-digit minors and pre-releases`() {
        assertTrue(OtaVersionUtils.compareVersions("v2.0.2", "2.0.1") > 0)
        assertTrue(OtaVersionUtils.compareVersions("2.1.0", "2.0.9") > 0)
        assertTrue(OtaVersionUtils.compareVersions("v2.10.0", "2.9.0") > 0)
        assertTrue(OtaVersionUtils.compareVersions("2.0.1", "2.0.1-rc.1") > 0)
        assertEquals(0, OtaVersionUtils.compareVersions("v2.0.1", "2.0.1"))
        assertEquals(0, OtaVersionUtils.compareVersions("v1.0", "1.0.0"))
        assertTrue(OtaVersionUtils.compareVersions("1.0.1", "1.0") > 0)
        assertTrue(OtaVersionUtils.compareVersions("1.1", "1.0") > 0)
        assertTrue(OtaVersionUtils.compareVersions("1.9.9", "2.0.0") < 0)
    }

    @Test
    fun `isUpdateNewer enforces strict integer versionCode precedence`() {
        assertTrue(OtaVersionUtils.isUpdateNewer("2.0.1", 4L, "v2.0.2", null))
        assertTrue(OtaVersionUtils.isUpdateNewer("2.0.1", 4L, "v2.0.1", 5L))
        assertTrue(OtaVersionUtils.isUpdateNewer("2.9.0", 20L, "v2.10.0", 21L))
        assertFalse(OtaVersionUtils.isUpdateNewer("2.0.1", 4L, "v2.0.1", 4L))
        assertFalse(OtaVersionUtils.isUpdateNewer("2.0.1", 4L, "v2.1.0", 4L))
        // Authoritative versionCode handles 2.x -> 1.0 transition and blocks stale 2.x cache against v1.0
        assertTrue(OtaVersionUtils.isUpdateNewer("2.17.0", 32L, "v1.0", 33L))
        assertFalse(OtaVersionUtils.isUpdateNewer("1.0", 33L, "v2.17.0", 32L))
        assertFalse(OtaVersionUtils.isUpdateNewer("1.0", 33L, "v1.0", 33L))
        assertFalse(OtaVersionUtils.isUpdateNewer("1.0", 33L, "v1.0.0", 33L))
        assertTrue(OtaVersionUtils.isUpdateNewer("1.0", 33L, "v1.0.1", 34L))
        assertTrue(OtaVersionUtils.isUpdateNewer("1.0", 33L, "v1.1", 34L))
    }

    @Test
    fun `extractSha256 validates 64 hex digest strings`() {
        val hex = "b3af3d8c926a648ad51e031275089387ed650c4725f0d2ff547ed25d748dd801"
        assertEquals(hex, OtaVersionUtils.extractSha256("sha256:$hex"))
        assertNull(OtaVersionUtils.extractSha256("sha256:short"))
        assertNull(OtaVersionUtils.extractSha256(null))
    }

    @Test
    fun `extractVersionCodeFromBody parses versionCode tags and markdown backticks cleanly`() {
        assertEquals(5L, OtaVersionUtils.extractVersionCodeFromBody("Release notes\nversionCode: 5"))
        assertEquals(12L, OtaVersionUtils.extractVersionCodeFromBody("versionCode=12"))
        assertEquals(26L, OtaVersionUtils.extractVersionCodeFromBody("`versionCode`: `26` · `versionName`: `2.11.1`"))
        assertNull(OtaVersionUtils.extractVersionCodeFromBody("No build number here"))
    }

    @Test
    fun `sanitizeChangelogSummary strips raw HTML tags and markdown tokens`() {
        val raw = "<script>alert(1)</script>## What's New\n`Sunset` **Grid** fixes"
        val clean = OtaVersionUtils.sanitizeChangelogSummary(raw)
        assertFalse(clean.contains("<"))
        assertFalse(clean.contains(">"))
        assertFalse(clean.contains("alert(1)"))
        assertTrue(clean.contains("Sunset"))
        assertTrue(clean.contains("Grid"))
    }

    @Test
    fun `formatReleaseNotesForDisplay renders clean bullets strips technical dumps and preserves raw metadata`() {
        val rawBody = """
            ## Line v2.12.0
            
            **Line** — **In-App Updater Recovery & Compact Quick-Call Favorites Cards**.
            
            `versionCode`: `27` · `versionName`: `2.12.0`
            
            ---
            
            ### What's New
            - **Updater Recovery**: Improved in-app update reliability and download progress.
            - **Favorites Cards**: Added compact Favorites cards for faster access to contacts.
            - **Fast Scrolling**: Improved navigation and scrolling around Favorites.
            
            ### Artifacts & Checksums
            | Asset | Size | SHA-256 |
            | line-2.12.0-release.apk | 4801853 | 63b8cdac7b4d476374f3f4f8e0d4950a1c9714a751479c8fb987d55d8ee3e0f5 |
            
            ### Verification
            - testDebugUnitTest: 427 / 427 passed.
        """.trimIndent()

        val release = OtaReleaseInfo(
            tagName = "v2.12.0",
            versionName = "2.12.0",
            versionCode = 27L,
            title = "Line v2.12.0",
            changelog = rawBody,
            publishedAt = "2026-12-03T18:37:19Z",
            assetName = "line-2.12.0-release.apk",
            downloadUrl = "https://github.com/santjsx/Line/releases/download/v2.12.0/line-2.12.0-release.apk",
            apiAssetUrl = null,
            sizeBytes = 4801853L,
            expectedSha256 = "63b8cdac7b4d476374f3f4f8e0d4950a1c9714a751479c8fb987d55d8ee3e0f5"
        )

        val display = OtaVersionUtils.formatReleaseNotesForDisplay(release, java.util.Locale.US)
        assertEquals("Line 2.12.0", display.versionTitle)
        assertNotNull(display.dateLabel)
        assertEquals(3, display.bullets.size)
        assertTrue(display.bullets.none { it.contains("**") || it.contains("`") || it.contains("versionCode") })
        assertTrue(display.bullets.none { it.contains("427 / 427") || it.contains("63b8cdac") })
        assertTrue(display.hasExpandableDetails)
        assertNotNull(display.technicalDetails)
        // Raw changelog remains completely untouched for metadata parser
        assertEquals(27L, OtaVersionUtils.extractVersionCodeFromBody(release.changelog))

        // Empty changelog degrades gracefully without crashing or inventing notes
        val emptyDisplay = OtaVersionUtils.formatReleaseNotesForDisplay(release.copy(changelog = "", publishedAt = null))
        assertTrue(emptyDisplay.bullets.isEmpty())
        assertTrue(emptyDisplay.fallbackParagraphs.isEmpty())
        assertNull(emptyDisplay.dateLabel)

        // Long plain notes with Unicode and punctuation bound on word boundaries
        val longPlain = "కొత్త ఫీచర్లు మరియు వేగవంతమైన కాల్ సెట్టింగ్స్ " + "Improve contact call stability cleanly. ".repeat(15)
        val plainDisplay = OtaVersionUtils.formatReleaseNotesForDisplay(release.copy(changelog = longPlain))
        assertTrue(plainDisplay.bullets.isEmpty())
        assertTrue(plainDisplay.fallbackParagraphs.isNotEmpty())
        assertTrue(plainDisplay.fallbackParagraphs.joinToString("").contains("కొత్త ఫీచర్లు"))
        assertTrue(plainDisplay.hasExpandableDetails)
    }

    @Test
    fun `isAllowedRedirectUrl enforces https and trusted github cdn or origin hosts`() {
        assertTrue(OtaVersionUtils.isAllowedRedirectUrl("https://objects.githubusercontent.com/pkg.apk", "api.github.com"))
        assertTrue(OtaVersionUtils.isAllowedRedirectUrl("https://release-assets.githubusercontent.com/pkg.apk", "github.com"))
        assertTrue(OtaVersionUtils.isAllowedRedirectUrl("https://updates.example.com/pkg.apk", "updates.example.com"))

        assertFalse(OtaVersionUtils.isAllowedRedirectUrl("http://objects.githubusercontent.com/pkg.apk", "api.github.com"))
        assertFalse(OtaVersionUtils.isAllowedRedirectUrl("https://evil.example.org/pkg.apk", "api.github.com"))
        assertFalse(OtaVersionUtils.isAllowedRedirectUrl("ftp://github.com/pkg.apk", "github.com"))
    }

    @Test
    fun `isAbiCompatible checks universal and explicit abi lists`() {
        assertTrue(OtaVersionUtils.isAbiCompatible("universal", arrayOf("arm64-v8a")))
        assertTrue(OtaVersionUtils.isAbiCompatible("arm64-v8a,armeabi-v7a", arrayOf("armeabi-v7a")))
        assertFalse(OtaVersionUtils.isAbiCompatible("x86_64", arrayOf("arm64-v8a", "armeabi-v7a")))
    }

    @Test
    fun `applyManifestToRelease rejects mismatched asset size or digest`() {
        val hex = "b3af3d8c926a648ad51e031275089387ed650c4725f0d2ff547ed25d748dd801"
        val base = OtaReleaseInfo(
            tagName = "v2.11.0",
            versionName = "2.11.0",
            versionCode = null,
            title = "Line v2.11.0",
            changelog = "Fixes",
            publishedAt = null,
            assetName = "line-2.11.0-release.apk",
            downloadUrl = "https://github.com/santjsx/Line/releases/download/v2.11.0/line-2.11.0-release.apk",
            apiAssetUrl = null,
            sizeBytes = 1024L,
            expectedSha256 = hex
        )
        val manifest = OtaReleaseManifest(
            schemaVersion = 1,
            packageName = "com.aura.phone",
            versionCode = 25L,
            versionName = "2.11.0",
            minSdk = 29,
            abi = "universal",
            assetName = "line-2.11.0-release.apk",
            sizeBytes = 1024L,
            sha256 = hex
        )
        val merged = OtaVersionUtils.applyManifestToRelease(base, manifest)
        assertNotNull(merged)
        assertEquals(25L, merged!!.versionCode)

        assertNull(OtaVersionUtils.applyManifestToRelease(base, manifest.copy(assetName = "other.apk")))
        assertNull(OtaVersionUtils.applyManifestToRelease(base, manifest.copy(sizeBytes = 999L)))
        assertNull(OtaVersionUtils.applyManifestToRelease(base, manifest.copy(sha256 = "0".repeat(64))))

        val v1Base = base.copy(
            tagName = "v1.0",
            versionName = "1.0",
            assetName = "Line-v1.0.apk",
            downloadUrl = "https://github.com/santjsx/Line/releases/download/v1.0/Line-v1.0.apk"
        )
        val v1Manifest = manifest.copy(
            versionCode = 33L,
            versionName = "1.0",
            assetName = "Line-v1.0.apk"
        )
        val v1Merged = OtaVersionUtils.applyManifestToRelease(v1Base, v1Manifest)
        assertNotNull(v1Merged)
        assertEquals(33L, v1Merged!!.versionCode)
        assertEquals("1.0", v1Merged.versionName)
        assertEquals("Line-v1.0.apk", v1Merged.assetName)
    }

    @Test
    fun `default feed uses santjsx Line and migrates legacy AURA-Phone url`() {
        assertEquals(
            "https://api.github.com/repos/santjsx/Line/releases/latest",
            OtaUpdateManager.DEFAULT_GITHUB_RELEASE_URL
        )
        val tempDir = Files.createTempDirectory("ota_migrate").toFile()
        try {
            val prefs = InMemoryPrefs().apply {
                edit().putString("ota_feed_url", "https://api.github.com/repos/santjsx/AURA-Phone/releases/latest").apply()
            }
            val manager = createTestManager(tempDir, prefs, currentCode = 24L)
            assertEquals(OtaUpdateManager.DEFAULT_GITHUB_RELEASE_URL, manager.state.value.sourceConfig.feedUrl)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun createTestManager(
        tempDir: File,
        prefs: SharedPreferences,
        currentCode: Long
    ): OtaUpdateManager {
        val pkgInfo = PackageInfo().apply {
            packageName = "com.aura.phone"
            versionName = "2.10.1"
            @Suppress("DEPRECATION")
            versionCode = currentCode.toInt()
            longVersionCode = currentCode
        }
        val pm = mockk<PackageManager>(relaxed = true)
        every { pm.getPackageInfo("com.aura.phone", any<PackageManager.PackageInfoFlags>()) } returns pkgInfo
        @Suppress("DEPRECATION")
        every { pm.getPackageInfo("com.aura.phone", any<Int>()) } returns pkgInfo
        val ctx = mockk<Context>(relaxed = true)
        every { ctx.packageName } returns "com.aura.phone"
        every { ctx.filesDir } returns tempDir
        every { ctx.packageManager } returns pm
        return OtaUpdateManager(
            context = ctx,
            prefs = prefs,
            installChannelOverride = InstallChannel.SIDELOAD
        )
    }

    private class InMemoryPrefs : SharedPreferences {
        private val map = linkedMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = map.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = (map[key] as? String) ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (map[key] as? MutableSet<String>) ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (map[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (map[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearAll = false
            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) map.clear()
                pending.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }
}
