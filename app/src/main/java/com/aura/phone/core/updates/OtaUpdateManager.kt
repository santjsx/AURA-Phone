package com.aura.phone.core.updates

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicLong

enum class InstallChannel {
    SIDELOAD,
    PLAY_STORE
}

data class OtaReleaseManifest(
    val schemaVersion: Int,
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
    val minSdk: Int,
    val abi: String,
    val assetName: String,
    val sizeBytes: Long,
    val sha256: String
)

data class OtaReleaseInfo(
    val tagName: String,
    val versionName: String,
    val versionCode: Long?,
    val title: String,
    val changelog: String,
    val publishedAt: String?,
    val assetName: String,
    val downloadUrl: String,
    val apiAssetUrl: String?,
    val sizeBytes: Long,
    val expectedSha256: String?,
    val releaseId: Long? = null,
    val assetId: Long? = null,
    val minSdk: Int = 1,
    val abi: String = "universal",
    val manifestAssetUrl: String? = null,
    val manifestApiAssetUrl: String? = null
)

data class OtaVerificationResult(
    val isValid: Boolean,
    val packageName: String? = null,
    val versionName: String? = null,
    val versionCode: Long? = null,
    val sha256Hex: String? = null,
    val errorReason: String? = null
)

data class OtaReleaseNotesDisplay(
    val versionTitle: String,
    val dateLabel: String? = null,
    val bullets: List<String> = emptyList(),
    val fallbackParagraphs: List<String> = emptyList(),
    val technicalDetails: String? = null,
    val hasExpandableDetails: Boolean = false
)

sealed interface OtaPhase {
    data object Idle : OtaPhase
    data object Checking : OtaPhase
    data class UpToDate(val checkedAtMillis: Long) : OtaPhase
    data class UpdateAvailable(val release: OtaReleaseInfo) : OtaPhase
    data class Downloading(
        val release: OtaReleaseInfo,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val bytesPerSecond: Long
    ) : OtaPhase {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }
    data class Verifying(val release: OtaReleaseInfo) : OtaPhase
    data class ReadyToInstall(
        val release: OtaReleaseInfo,
        val apkFile: File,
        val verification: OtaVerificationResult
    ) : OtaPhase
    data class Installing(val release: OtaReleaseInfo, val message: String) : OtaPhase
    data class Installed(val release: OtaReleaseInfo) : OtaPhase
    data class Error(
        val title: String,
        val message: String,
        val release: OtaReleaseInfo? = null,
        val isAuthOrPrivateRepo: Boolean = false
    ) : OtaPhase
}

data class OtaSourceConfig(
    val feedUrl: String = OtaUpdateManager.DEFAULT_GITHUB_RELEASE_URL,
    val authToken: String = "",
    val autoCheckEnabled: Boolean = true
)

data class OtaUpdateState(
    val currentVersionName: String = "1.0",
    val currentVersionCode: Long = 33L,
    val currentPackageName: String = "com.aura.phone",
    val canInstallPackages: Boolean = true,
    val phase: OtaPhase = OtaPhase.Idle,
    val sourceConfig: OtaSourceConfig = OtaSourceConfig(),
    val lastCheckedMillis: Long? = null,
    val installChannel: InstallChannel = InstallChannel.SIDELOAD,
    val isPromptVisible: Boolean = false,
    val isPromptDeferred: Boolean = false,
    val pendingInstallerConfirmIntent: Intent? = null
)

object OtaVersionUtils {

    data class SemVer(
        val major: Int,
        val minor: Int,
        val patch: Int,
        val preRelease: String?
    ) : Comparable<SemVer> {
        override fun compareTo(other: SemVer): Int {
            if (major != other.major) return major.compareTo(other.major)
            if (minor != other.minor) return minor.compareTo(other.minor)
            if (patch != other.patch) return patch.compareTo(other.patch)
            if (preRelease == null && other.preRelease != null) return 1
            if (preRelease != null && other.preRelease == null) return -1
            if (preRelease != null && other.preRelease != null) return preRelease.compareTo(other.preRelease)
            return 0
        }
    }

    fun parseSemVer(raw: String): SemVer? {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        if (cleaned.isBlank()) return null
        val plusSplit = cleaned.split('+', limit = 2).first()
        val dashParts = plusSplit.split('-', limit = 2)
        val nums = dashParts[0].split('.')
        if (nums.isEmpty() || nums.any { it.isBlank() }) return null
        val major = nums.getOrNull(0)?.toIntOrNull() ?: return null
        val minor = nums.getOrNull(1)?.toIntOrNull() ?: 0
        val patch = nums.getOrNull(2)?.toIntOrNull() ?: 0
        val pre = dashParts.getOrNull(1)?.takeIf { it.isNotBlank() }
        return SemVer(major, minor, patch, pre)
    }

    fun compareVersions(remote: String, current: String): Int {
        val r = parseSemVer(remote)
        val c = parseSemVer(current)
        return if (r != null && c != null) r.compareTo(c)
        else remote.trim().removePrefix("v").compareTo(current.trim().removePrefix("v"), ignoreCase = true)
    }

    fun isUpdateNewer(
        currentVersionName: String,
        currentVersionCode: Long,
        remoteTagOrVersion: String,
        remoteVersionCode: Long?
    ): Boolean {
        if (remoteVersionCode != null && remoteVersionCode > 0L) {
            return remoteVersionCode > currentVersionCode
        }
        return compareVersions(remoteTagOrVersion, currentVersionName) > 0
    }

    fun releaseKey(release: OtaReleaseInfo): String {
        val idPart = release.releaseId?.toString() ?: release.tagName
        val codePart = release.versionCode?.toString() ?: release.versionName
        return "$idPart:$codePart"
    }

    fun extractSha256(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val candidate = raw.trim().removePrefix("sha256:").lowercase(Locale.ROOT)
        return if (candidate.length == 64 && candidate.all { it in '0'..'9' || it in 'a'..'f' }) candidate else null
    }

    fun extractVersionCodeFromBody(body: String?): Long? {
        if (body.isNullOrBlank()) return null
        val regex = Regex("""`?versionCode`?\s*[:=]\s*`?(\d+)`?""", RegexOption.IGNORE_CASE)
        return regex.find(body)?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    fun sanitizeChangelogSummary(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val display = formatReleaseNotesForDisplay(
            release = OtaReleaseInfo(
                tagName = "",
                versionName = "",
                versionCode = null,
                title = "",
                changelog = raw,
                publishedAt = null,
                assetName = "",
                downloadUrl = "",
                apiAssetUrl = null,
                sizeBytes = 0L,
                expectedSha256 = null
            )
        )
        return when {
            display.bullets.isNotEmpty() -> display.bullets.take(3).joinToString("\n") { "• $it" }
            display.fallbackParagraphs.isNotEmpty() -> display.fallbackParagraphs.take(2).joinToString("\n\n")
            else -> ""
        }
    }

    fun formatPublishedDateLabel(publishedAt: String?, locale: Locale = Locale.getDefault()): String? {
        val raw = publishedAt?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssX",
            "yyyy-MM-dd"
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    if (pattern.endsWith("'Z'")) timeZone = TimeZone.getTimeZone("UTC")
                }.parse(raw)
            }.getOrNull()
            if (parsed != null) {
                return SimpleDateFormat("d MMM yyyy", locale).format(parsed)
            }
        }
        return null
    }

    fun formatReleaseNotesForDisplay(
        release: OtaReleaseInfo,
        locale: Locale = Locale.getDefault()
    ): OtaReleaseNotesDisplay {
        val cleanVersion = release.versionName.ifBlank { release.tagName.removePrefix("v").removePrefix("V") }.trim()
        val versionTitle = if (cleanVersion.isNotBlank()) "Line $cleanVersion" else release.title.ifBlank { "Update" }
        val dateLabel = formatPublishedDateLabel(release.publishedAt, locale)
        val raw = release.changelog.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (raw.isEmpty()) {
            return OtaReleaseNotesDisplay(versionTitle = versionTitle, dateLabel = dateLabel)
        }

        val normalizedLines = normalizeReleaseMarkdownLines(raw)
        val bullets = ArrayList<String>(5)
        val paragraphs = ArrayList<String>(4)
        var inTechnicalSection = false
        var sawSkippedTechnicalContent = false
        var seenWhatNewOrBody = false

        for (rawLine in normalizedLines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            if (isHorizontalRuleLine(trimmed) || isMarkdownTableLine(trimmed)) {
                sawSkippedTechnicalContent = true
                continue
            }

            val headingMatch = ATX_HEADING_REGEX.matchEntire(trimmed)
            if (headingMatch != null) {
                val headingText = cleanInlineMarkdown(headingMatch.groupValues[1]).trim()
                val lowerHeading = headingText.lowercase(Locale.ROOT)
                inTechnicalSection = isTechnicalHeading(lowerHeading)
                if (inTechnicalSection) {
                    sawSkippedTechnicalContent = true
                    continue
                }
                if (isVersionBannerLine(headingText, cleanVersion) || lowerHeading == "what's new" || lowerHeading == "whats new" || lowerHeading == "release notes" || lowerHeading == "changelog") {
                    seenWhatNewOrBody = true
                    continue
                }
                // Subheading inside user-facing notes (e.g., "Important security fix")
                if (headingText.isNotBlank() && isImportantNoticeHeading(lowerHeading)) {
                    paragraphs.add(headingText)
                }
                continue
            }

            if (inTechnicalSection) {
                sawSkippedTechnicalContent = true
                continue
            }

            val strippedLine = cleanInlineMarkdown(trimmed)
            if (strippedLine.isBlank()) continue
            val lowerLine = strippedLine.lowercase(Locale.ROOT)

            if (isVersionBannerLine(strippedLine, cleanVersion) || isInternalMetadataLine(lowerLine)) {
                if (isInternalMetadataLine(lowerLine)) sawSkippedTechnicalContent = true
                continue
            }

            val bulletMatch = BULLET_LINE_REGEX.matchEntire(trimmed)
            if (bulletMatch != null) {
                val cleanBullet = cleanInlineMarkdown(bulletMatch.groupValues[1]).trim()
                if (cleanBullet.isNotBlank() && !isInternalMetadataLine(cleanBullet.lowercase(Locale.ROOT))) {
                    bullets.add(cleanBullet)
                    seenWhatNewOrBody = true
                } else if (cleanBullet.isNotBlank()) {
                    sawSkippedTechnicalContent = true
                }
            } else {
                // Skip deck subtitle lines like "Line — Subtitle." immediately above What's New
                if (!seenWhatNewOrBody && cleanVersion.isNotBlank() &&
                    (strippedLine.startsWith("Line —") || strippedLine.startsWith("Line - "))
                ) {
                    continue
                }
                paragraphs.add(strippedLine)
                seenWhatNewOrBody = true
            }
        }

        val cappedBullets = bullets.take(5)
        val boundedParagraphs = if (cappedBullets.isEmpty()) {
            boundParagraphsToWords(paragraphs, maxTotalChars = 360)
        } else {
            // Keep critical non-bullet security/breaking paragraphs if present alongside bullets
            paragraphs.filter { isCriticalUserNotice(it) }.take(2)
        }

        val wasTruncated = bullets.size > cappedBullets.size ||
            (cappedBullets.isEmpty() && paragraphs.joinToString("\n\n").length > 360)
        val readableFullNotes = if (sawSkippedTechnicalContent || wasTruncated) {
            buildPlainFullNotes(normalizedLines)
        } else {
            null
        }

        return OtaReleaseNotesDisplay(
            versionTitle = versionTitle,
            dateLabel = dateLabel,
            bullets = cappedBullets,
            fallbackParagraphs = boundedParagraphs,
            technicalDetails = readableFullNotes,
            hasExpandableDetails = !readableFullNotes.isNullOrBlank()
        )
    }

    private val ATX_HEADING_REGEX = Regex("""^#{1,6}\s+(.+)$""")
    private val BULLET_LINE_REGEX = Regex("""^(?:[-*•]+|\d+[.)])\s+(.+)$""")

    private fun normalizeReleaseMarkdownLines(raw: String): List<String> {
        val noScripts = raw
            .replace(Regex("""(?is)<(script|style)[^>]*>.*?</\1>"""), " ")
            .replace(Regex("""(?i)<br\s*/?>"""), "\n")
            .replace(Regex("""(?i)</(p|div|li|h[1-6]|tr)>"""), "\n")
            .replace(Regex("""(?i)<li[^>]*>"""), "- ")
            .replace(Regex("""<[^>]*>"""), " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
        return noScripts.lines().map { it.trimEnd() }
    }

    private fun cleanInlineMarkdown(text: String): String {
        var s = text
            .replace(Regex("""!\[([^\]]*)\]\([^)]+\)"""), "$1")
            .replace(Regex("""\[([^\]]+)\]\((https?://[^)\s]+)\)""", RegexOption.IGNORE_CASE), "$1")
            .replace(Regex("""\[([^\]]+)\]\([^)]*\)"""), "$1")
        // Unescape backslash-escaped markdown punctuation
        s = s.replace(Regex("""\\([\\`*_{}\[\]()#+\-.!|>~])"""), "$1")
        // Paired inline code & bold/italic tokens (preserve internal punctuation/math/URLs)
        s = s.replace(Regex("""`([^`\n]+)`"""), "$1")
        s = s.replace(Regex("""\*\*([^*\n]+)\*\*"""), "$1")
        s = s.replace(Regex("""__([^_\n]+)__"""), "$1")
        s = s.replace(Regex("""(?<!\S)\*([^*\n]+)\*(?!\S)"""), "$1")
        s = s.replace(Regex("""(?<!\S)_([^_\n]+)_(?!\S)"""), "$1")
        return s.replace(Regex("""[ \t]{2,}"""), " ").trim()
    }

    private fun isHorizontalRuleLine(line: String): Boolean {
        return line.matches(Regex("""^[-*_]{3,}$"""))
    }

    private fun isMarkdownTableLine(line: String): Boolean {
        return line.startsWith("|") && line.indexOf('|', startIndex = 1) > 0
    }

    private fun isTechnicalHeading(lowerHeading: String): Boolean {
        val keywords = listOf(
            "artifacts", "checksums", "verification", "build", "technical", "sha-256", "sha256", "ci"
        )
        return keywords.any { lowerHeading.contains(it) }
    }

    private fun isImportantNoticeHeading(lowerHeading: String): Boolean {
        return lowerHeading.contains("security") ||
            lowerHeading.contains("breaking") ||
            lowerHeading.contains("important") ||
            lowerHeading.contains("migration") ||
            lowerHeading.contains("notice")
    }

    private fun isCriticalUserNotice(line: String): Boolean {
        val lower = line.lowercase(Locale.ROOT)
        return lower.contains("security") ||
            lower.contains("breaking") ||
            lower.contains("important") ||
            lower.contains("backup") ||
            lower.contains("permission")
    }

    private fun isVersionBannerLine(cleanLine: String, cleanVersion: String): Boolean {
        val lower = cleanLine.lowercase(Locale.ROOT).trim()
        if (lower == "line") return true
        if (cleanVersion.isBlank()) return false
        val verLower = cleanVersion.lowercase(Locale.ROOT)
        return lower == "line v$verLower" ||
            lower == "line $verLower" ||
            lower == "v$verLower" ||
            lower == verLower
    }

    private fun isInternalMetadataLine(lowerLine: String): Boolean {
        if (lowerLine.contains("versioncode") || lowerLine.contains("schemaversion")) return true
        if (lowerLine.startsWith("testdebugunittest") || lowerLine.startsWith("assembledebug")) return true
        if (lowerLine.startsWith("emulator instrumentation")) return true
        if (Regex("""[a-f0-9]{64}""").containsMatchIn(lowerLine)) return true
        return false
    }

    private fun boundParagraphsToWords(paragraphs: List<String>, maxTotalChars: Int): List<String> {
        val out = ArrayList<String>(paragraphs.size.coerceAtMost(3))
        var remaining = maxTotalChars
        for (p in paragraphs) {
            if (p.isBlank() || remaining <= 0) break
            if (p.length <= remaining) {
                out.add(p)
                remaining -= p.length
            } else {
                val slice = p.take(remaining)
                val lastSpace = slice.lastIndexOf(' ')
                val clipped = if (lastSpace > 20) slice.substring(0, lastSpace).trimEnd(',', ';', ':') else slice
                if (clipped.isNotBlank()) out.add("$clipped…")
                break
            }
            if (out.size >= 3) break
        }
        return out
    }

    private fun buildPlainFullNotes(lines: List<String>): String {
        val cleaned = lines.mapNotNull { line ->
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() || isHorizontalRuleLine(trimmed) -> null
                ATX_HEADING_REGEX.matches(trimmed) ->
                    cleanInlineMarkdown(ATX_HEADING_REGEX.matchEntire(trimmed)!!.groupValues[1])
                BULLET_LINE_REGEX.matches(trimmed) ->
                    "• " + cleanInlineMarkdown(BULLET_LINE_REGEX.matchEntire(trimmed)!!.groupValues[1])
                isMarkdownTableLine(trimmed) -> {
                    val cells = trimmed.split('|').map { cleanInlineMarkdown(it).trim() }.filter { it.isNotBlank() && !it.all { c -> c == '-' || c == ':' } }
                    cells.takeIf { it.isNotEmpty() }?.joinToString(" · ")
                }
                else -> cleanInlineMarkdown(trimmed)
            }
        }.filter { it.isNotBlank() }
        val joined = cleaned.joinToString("\n")
        if (joined.length <= 2400) return joined
        val clipped = joined.take(2400)
        val cut = clipped.lastIndexOf('\n').takeIf { it > 400 } ?: clipped.lastIndexOf(' ').takeIf { it > 400 } ?: 2400
        return "${clipped.substring(0, cut).trimEnd()}…"
    }

    fun isValidHttpsUrl(urlString: String?, allowInsecureHttp: Boolean = false): Boolean {
        if (urlString.isNullOrBlank()) return false
        val parsed = runCatching { URL(urlString.trim()) }.getOrNull() ?: return false
        val proto = parsed.protocol.lowercase(Locale.ROOT)
        val protoOk = proto == "https" || (allowInsecureHttp && proto == "http")
        return protoOk && parsed.host.isNotBlank()
    }

    fun isAllowedRedirectUrl(
        urlString: String?,
        originHost: String?,
        allowInsecureHttp: Boolean = false
    ): Boolean {
        if (!isValidHttpsUrl(urlString, allowInsecureHttp)) return false
        val parsed = runCatching { URL(urlString!!.trim()) }.getOrNull() ?: return false
        val host = parsed.host.lowercase(Locale.ROOT)
        if (!originHost.isNullOrBlank() && host == originHost.lowercase(Locale.ROOT)) return true
        return host == "github.com" ||
            host == "api.github.com" ||
            host.endsWith(".github.com") ||
            host.endsWith(".githubusercontent.com")
    }

    fun isAbiCompatible(
        manifestAbi: String?,
        supportedAbis: Array<String> = Build.SUPPORTED_ABIS
    ): Boolean {
        val normalized = manifestAbi?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (normalized.isBlank() || normalized == "universal" || normalized == "all" || normalized == "noarch") {
            return true
        }
        val tokens = normalized.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return true
        return supportedAbis.any { deviceAbi ->
            tokens.any { it.equals(deviceAbi, ignoreCase = true) }
        }
    }

    fun parseReleaseManifestJson(
        json: String,
        expectedPackageName: String,
        deviceSdk: Int = Build.VERSION.SDK_INT,
        supportedAbis: Array<String> = Build.SUPPORTED_ABIS,
        maxApkSizeBytes: Long = OtaUpdateManager.MAX_APK_SIZE_BYTES
    ): OtaReleaseManifest? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val schemaVersion = root.optInt("schemaVersion", -1)
        if (schemaVersion != 1) return null
        val packageName = root.optString("packageName").trim()
        if (packageName != expectedPackageName) return null
        val versionCode = root.optLong("versionCode", -1L)
        if (versionCode <= 0L) return null
        val versionName = root.optString("versionName").trim().removePrefix("v").removePrefix("V")
        if (versionName.isBlank()) return null
        val minSdk = root.optInt("minSdk", 1)
        if (minSdk > deviceSdk) return null
        val abi = root.optString("abi").ifBlank { "universal" }
        if (!isAbiCompatible(abi, supportedAbis)) return null
        val assetName = root.optString("assetName").trim()
        if (assetName.isBlank() || !assetName.endsWith(".apk", ignoreCase = true)) return null
        val sizeBytes = root.optLong("sizeBytes", -1L)
        if (sizeBytes <= 0L || sizeBytes > maxApkSizeBytes) return null
        val sha256 = extractSha256(root.optString("sha256")) ?: return null
        return OtaReleaseManifest(
            schemaVersion = schemaVersion,
            packageName = packageName,
            versionCode = versionCode,
            versionName = versionName,
            minSdk = minSdk,
            abi = abi,
            assetName = assetName,
            sizeBytes = sizeBytes,
            sha256 = sha256
        )
    }

    fun applyManifestToRelease(base: OtaReleaseInfo, manifest: OtaReleaseManifest): OtaReleaseInfo? {
        if (!base.assetName.equals(manifest.assetName, ignoreCase = true)) return null
        if (base.sizeBytes > 0L && base.sizeBytes != manifest.sizeBytes) return null
        if (!base.expectedSha256.isNullOrBlank() && !base.expectedSha256.equals(manifest.sha256, ignoreCase = true)) {
            return null
        }
        return base.copy(
            versionName = manifest.versionName,
            versionCode = manifest.versionCode,
            sizeBytes = manifest.sizeBytes,
            expectedSha256 = manifest.sha256,
            minSdk = manifest.minSdk,
            abi = manifest.abi
        )
    }

    fun parseGitHubReleaseJson(
        json: String,
        currentPackageName: String,
        allowInsecureHttp: Boolean = false
    ): OtaReleaseInfo? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) return null
        val tagName = root.optString("tag_name").takeIf { it.isNotBlank() } ?: return null
        val releaseId = root.optLong("id", 0L).takeIf { it > 0L }
        val body = root.optString("body").orEmpty()
        val title = root.optString("name").takeIf { it.isNotBlank() } ?: tagName
        val publishedAt = root.optString("published_at").takeIf { it.isNotBlank() }
        val assets = root.optJSONArray("assets") ?: JSONArray()

        var manifestBrowserUrl: String? = null
        var manifestApiUrl: String? = null
        val candidates = (0 until assets.length()).mapNotNull { idx ->
            val obj = assets.optJSONObject(idx) ?: return@mapNotNull null
            val name = obj.optString("name")
            val browserUrl = obj.optString("browser_download_url")
            val apiUrl = obj.optString("url").takeIf { it.isNotBlank() }
            if (name.equals("update-manifest.json", ignoreCase = true) && !currentPackageName.endsWith(".debug")) {
                if (isValidHttpsUrl(browserUrl, allowInsecureHttp)) manifestBrowserUrl = browserUrl
                if (isValidHttpsUrl(apiUrl, allowInsecureHttp)) manifestApiUrl = apiUrl
                return@mapNotNull null
            }
            if (!name.endsWith(".apk", ignoreCase = true)) return@mapNotNull null
            if (!isValidHttpsUrl(browserUrl, allowInsecureHttp) && !isValidHttpsUrl(apiUrl, allowInsecureHttp)) {
                return@mapNotNull null
            }
            val size = obj.optLong("size", 0L)
            if (size < 0L || size > OtaUpdateManager.MAX_APK_SIZE_BYTES) return@mapNotNull null
            val digest = extractSha256(obj.optString("digest"))
            val assetId = obj.optLong("id", 0L).takeIf { it > 0L }
            Triple(obj, name, size) to Triple(browserUrl, apiUrl, digest to assetId)
        }

        val isDebugApp = currentPackageName.endsWith(".debug")
        val picked = if (isDebugApp) {
            candidates.firstOrNull { it.first.second.contains("debug", ignoreCase = true) }
                ?: candidates.firstOrNull { !it.first.second.contains("unsigned", ignoreCase = true) }
        } else {
            candidates.firstOrNull {
                val n = it.first.second
                n.contains("release", ignoreCase = true) && !n.contains("unsigned", ignoreCase = true)
            } ?: candidates.firstOrNull {
                val n = it.first.second
                !n.contains("debug", ignoreCase = true) && !n.contains("unsigned", ignoreCase = true)
            } ?: candidates.firstOrNull { !it.first.second.contains("unsigned", ignoreCase = true) }
        } ?: return null

        val (_, assetName, sizeBytes) = picked.first
        val (browserUrl, apiUrl, digestAndAsset) = picked.second
        val (digest, assetId) = digestAndAsset

        return OtaReleaseInfo(
            tagName = tagName,
            versionName = tagName.removePrefix("v").removePrefix("V"),
            versionCode = extractVersionCodeFromBody(body),
            title = title,
            changelog = body.ifBlank { "Bug fixes and stability improvements." },
            publishedAt = publishedAt,
            assetName = assetName,
            downloadUrl = browserUrl.takeIf { isValidHttpsUrl(it, allowInsecureHttp) } ?: apiUrl.orEmpty(),
            apiAssetUrl = apiUrl?.takeIf { isValidHttpsUrl(it, allowInsecureHttp) },
            sizeBytes = sizeBytes,
            expectedSha256 = digest,
            releaseId = releaseId,
            assetId = assetId,
            manifestAssetUrl = manifestBrowserUrl,
            manifestApiAssetUrl = manifestApiUrl
        )
    }

    fun canAttachAuthHeader(urlString: String): Boolean {
        val parsed = runCatching { URL(urlString) }.getOrNull() ?: return false
        if (!parsed.protocol.equals("https", ignoreCase = true)) return false
        val host = parsed.host.lowercase(Locale.ROOT)
        return host == "github.com" ||
            host == "api.github.com" ||
            host.endsWith(".github.com") ||
            host.endsWith(".githubusercontent.com")
    }

    fun parseCustomFeedJson(
        json: String,
        currentPackageName: String,
        deviceSdk: Int = Build.VERSION.SDK_INT,
        supportedAbis: Array<String> = Build.SUPPORTED_ABIS,
        allowInsecureHttp: Boolean = false
    ): OtaReleaseInfo? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) return null
        val declaredPackage = root.optString("packageName").trim()
        if (declaredPackage.isNotBlank() && declaredPackage != currentPackageName) return null
        val minSdk = root.optInt("minSdk", 1)
        if (minSdk > deviceSdk) return null
        val abi = root.optString("abi").ifBlank { "universal" }
        if (!isAbiCompatible(abi, supportedAbis)) return null
        val versionName = root.optString("versionName").takeIf { it.isNotBlank() }
            ?: root.optString("version").takeIf { it.isNotBlank() }
            ?: return null
        val apkUrl = root.optString("apkUrl").takeIf { it.isNotBlank() }
            ?: root.optString("url").takeIf { it.isNotBlank() }
            ?: return null
        val versionCode = if (root.has("versionCode")) root.optLong("versionCode").takeIf { it > 0L } else null
        val isDebugApp = currentPackageName.endsWith(".debug")
        val debugUrl = root.optString("debugApkUrl").takeIf { it.isNotBlank() && isDebugApp }
        val resolvedUrl = debugUrl ?: apkUrl
        if (!isValidHttpsUrl(resolvedUrl, allowInsecureHttp)) return null
        val sizeBytes = root.optLong("sizeBytes", 0L)
        if (sizeBytes < 0L || sizeBytes > OtaUpdateManager.MAX_APK_SIZE_BYTES) return null
        return OtaReleaseInfo(
            tagName = "v${versionName.removePrefix("v").removePrefix("V")}",
            versionName = versionName.removePrefix("v").removePrefix("V"),
            versionCode = versionCode,
            title = root.optString("title").ifBlank { "Line v$versionName" },
            changelog = root.optString("changelog").ifBlank { "Updates and improvements." },
            publishedAt = root.optString("publishedAt").takeIf { it.isNotBlank() },
            assetName = root.optString("assetName").ifBlank { if (isDebugApp) "app-debug.apk" else "app-release.apk" },
            downloadUrl = resolvedUrl,
            apiAssetUrl = null,
            sizeBytes = sizeBytes,
            expectedSha256 = extractSha256(root.optString("sha256")),
            minSdk = minSdk,
            abi = abi
        )
    }
}

class OtaUpdateManager(
    private val context: Context,
    private val prefs: SharedPreferences = context.getSharedPreferences("aura_ota_updates", Context.MODE_PRIVATE),
    private val allowInsecureHttpForTest: Boolean = false,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    installChannelOverride: InstallChannel? = null,
    private val openHttpConnection: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }
) {
    companion object {
        private const val TAG = "AuraOtaUpdate"
        private const val LEGACY_GITHUB_RELEASE_URL = "https://api.github.com/repos/santjsx/AURA-Phone/releases/latest"
        const val DEFAULT_GITHUB_RELEASE_URL = "https://api.github.com/repos/santjsx/Line/releases/latest"
        private const val ACTION_OTA_INSTALL_STATUS = "com.aura.phone.ACTION_OTA_INSTALL_STATUS"
        private const val KEY_FEED_URL = "ota_feed_url"
        private const val KEY_AUTH_TOKEN = "ota_auth_token"
        private const val KEY_AUTO_CHECK = "ota_auto_check"
        private const val KEY_LAST_CHECK = "ota_last_check_millis"
        private const val KEY_ETAG = "ota_last_etag"
        private const val KEY_CACHED_RELEASE_JSON = "ota_cached_release_json"
        private const val KEY_CACHED_MANIFEST_JSON = "ota_cached_manifest_json"
        private const val KEY_RETRY_AFTER_UNTIL = "ota_retry_after_until_millis"
        private const val KEY_DEFERRED_RELEASE_KEY = "ota_deferred_release_key"
        private const val KEY_DEFERRED_UNTIL = "ota_deferred_until_millis"
        private const val KEY_PENDING_INSTALL_VERSION_CODE = "ota_pending_install_version_code"
        private const val KEY_PENDING_INSTALL_APK_NAME = "ota_pending_install_apk_name"
        private const val HTTP_TIMEOUT_MS = 15_000
        const val CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
        const val LATER_DEFER_MS = 24L * 60L * 60L * 1000L
        const val MAX_APK_SIZE_BYTES = 150L * 1024L * 1024L
        private const val MIN_FREE_STORAGE_HEADROOM_BYTES = 32L * 1024L * 1024L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private val requestGeneration = AtomicLong(0L)
    @Volatile
    private var promptInterruptedByBlock = false

    private val packageMetadata = readInstalledPackageInfo()
    private val resolvedInstallChannel = installChannelOverride ?: detectInstallChannel()
    private val _state = MutableStateFlow(
        OtaUpdateState(
            currentVersionName = packageMetadata.first,
            currentVersionCode = packageMetadata.second,
            currentPackageName = context.packageName,
            canInstallPackages = canRequestPackageInstalls(),
            sourceConfig = readSourceConfig(),
            lastCheckedMillis = prefs.getLong(KEY_LAST_CHECK, 0L).takeIf { it > 0L },
            installChannel = resolvedInstallChannel
        )
    )
    val state: StateFlow<OtaUpdateState> = _state.asStateFlow()

    private val installReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != ACTION_OTA_INSTALL_STATUS) return
            val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
            val currentPhase = _state.value.phase
            val release = when (currentPhase) {
                is OtaPhase.Installing -> currentPhase.release
                is OtaPhase.ReadyToInstall -> currentPhase.release
                else -> null
            }

            when (status) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val confirmIntent = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    if (confirmIntent != null) {
                        _state.update { it.copy(pendingInstallerConfirmIntent = confirmIntent) }
                    }
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    if (release != null) {
                        _state.update { it.copy(phase = OtaPhase.Installed(release), pendingInstallerConfirmIntent = null) }
                    } else {
                        _state.update { it.copy(phase = OtaPhase.Idle, pendingInstallerConfirmIntent = null) }
                    }
                }
                PackageInstaller.STATUS_FAILURE_ABORTED -> {
                    if (currentPhase is OtaPhase.Installing && release != null) {
                        val file = stagedApkFile(release)
                        if (file.exists()) {
                            val check = verifyApkFile(
                                apkFile = file,
                                expectedSha256 = release.expectedSha256,
                                expectedSizeBytes = release.sizeBytes,
                                requireRemoteStrict = release.assetName != "local_update.apk"
                            )
                            if (check.isValid) {
                                _state.update {
                                    it.copy(
                                        phase = OtaPhase.ReadyToInstall(release, file, check),
                                        pendingInstallerConfirmIntent = null
                                    )
                                }
                                return
                            }
                        }
                    }
                    _state.update {
                        it.copy(
                            phase = OtaPhase.Error("Installation cancelled", "The system installer prompt was dismissed.", release),
                            pendingInstallerConfirmIntent = null
                        )
                    }
                }
                PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                    _state.update {
                        it.copy(
                            phase = OtaPhase.Error(
                                "Signature mismatch",
                                "The downloaded APK was signed with a different key than the installed app. Uninstall the existing build first or switch release source.",
                                release
                            )
                        )
                    }
                }
                PackageInstaller.STATUS_FAILURE_STORAGE -> {
                    _state.update {
                        it.copy(phase = OtaPhase.Error("Insufficient storage", "Free up device storage space and retry installation.", release))
                    }
                }
                else -> {
                    _state.update {
                        it.copy(
                            phase = OtaPhase.Error(
                                "Installation failed",
                                statusMessage.ifBlank { "PackageInstaller returned error code $status." },
                                release
                            )
                        )
                    }
                }
            }
        }
    }

    init {
        reconcileStagedUpdatesOnLaunch()
        val filter = IntentFilter(ACTION_OTA_INSTALL_STATUS)
        runCatching {
            ContextCompat.registerReceiver(context, installReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }.onFailure {
            Log.w(TAG, "Unable to register OTA install receiver", it)
        }
    }

    fun refreshPermissionState() {
        _state.update { it.copy(canInstallPackages = canRequestPackageInstalls()) }
    }

    fun canRequestPackageInstalls(): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.packageManager.canRequestPackageInstalls()
            } else true
        }.getOrDefault(false)
    }

    fun createManageInstallPermissionIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun updateSourceConfig(feedUrl: String, authToken: String, autoCheckEnabled: Boolean) {
        val trimmed = feedUrl.trim()
        val cleanUrl = if (trimmed.isBlank() || trimmed == LEGACY_GITHUB_RELEASE_URL) {
            DEFAULT_GITHUB_RELEASE_URL
        } else trimmed
        val cleanToken = authToken.trim()
        prefs.edit()
            .putString(KEY_FEED_URL, cleanUrl)
            .putString(KEY_AUTH_TOKEN, cleanToken)
            .putBoolean(KEY_AUTO_CHECK, autoCheckEnabled)
            .remove(KEY_ETAG)
            .remove(KEY_CACHED_RELEASE_JSON)
            .remove(KEY_CACHED_MANIFEST_JSON)
            .remove(KEY_RETRY_AFTER_UNTIL)
            .apply()
        _state.update {
            it.copy(sourceConfig = OtaSourceConfig(cleanUrl, cleanToken, autoCheckEnabled))
        }
    }

    fun deferUpdate(release: OtaReleaseInfo) {
        promptInterruptedByBlock = false
        val until = clockMillis() + LATER_DEFER_MS
        val key = OtaVersionUtils.releaseKey(release)
        prefs.edit()
            .putString(KEY_DEFERRED_RELEASE_KEY, key)
            .putLong(KEY_DEFERRED_UNTIL, until)
            .apply()
        _state.update { it.copy(isPromptVisible = false, isPromptDeferred = true) }
    }

    fun dismissPromptTemporarily(interruptedByBlock: Boolean = false) {
        if (interruptedByBlock && (_state.value.isPromptVisible || promptInterruptedByBlock)) {
            promptInterruptedByBlock = true
        } else if (!interruptedByBlock) {
            promptInterruptedByBlock = false
        }
        _state.update { it.copy(isPromptVisible = false) }
    }

    fun consumeInstallerConfirmIntent(): Intent? {
        val intent = _state.value.pendingInstallerConfirmIntent ?: return null
        _state.update { it.copy(pendingInstallerConfirmIntent = null) }
        return intent
    }

    fun onInstallerLaunchFailed(message: String) {
        val currentPhase = _state.value.phase
        val release = when (currentPhase) {
            is OtaPhase.Installing -> currentPhase.release
            is OtaPhase.ReadyToInstall -> currentPhase.release
            else -> null
        }
        _state.update {
            it.copy(
                phase = OtaPhase.Error("Install blocked", message, release),
                pendingInstallerConfirmIntent = null
            )
        }
    }

    fun onForegroundSafetyChanged(isSafe: Boolean, interruptedByCallOrLock: Boolean = !isSafe) {
        if (!isSafe) {
            if (_state.value.isPromptVisible || interruptedByCallOrLock) {
                dismissPromptTemporarily(interruptedByBlock = _state.value.isPromptVisible || promptInterruptedByBlock)
            }
            return
        }
        if (promptInterruptedByBlock) {
            promptInterruptedByBlock = false
            val phase = _state.value.phase
            val release = when (phase) {
                is OtaPhase.UpdateAvailable -> phase.release
                is OtaPhase.Downloading -> phase.release
                is OtaPhase.Verifying -> phase.release
                is OtaPhase.ReadyToInstall -> phase.release
                is OtaPhase.Installing -> phase.release
                is OtaPhase.Error -> phase.release
                else -> null
            }
            if (release != null && !isReleaseDeferred(release, clockMillis())) {
                _state.update { it.copy(isPromptVisible = true, isPromptDeferred = false) }
            }
        }
        checkForUpdatesIfDue()
    }

    fun showPromptIfUpdateReady() {
        val phase = _state.value.phase
        val canPrompt = phase is OtaPhase.UpdateAvailable ||
            phase is OtaPhase.Downloading ||
            phase is OtaPhase.Verifying ||
            phase is OtaPhase.ReadyToInstall ||
            phase is OtaPhase.Installing ||
            (phase is OtaPhase.Error && phase.release != null)
        if (canPrompt) {
            promptInterruptedByBlock = false
            _state.update { it.copy(isPromptVisible = true, isPromptDeferred = false) }
        }
    }

    fun isReleaseDeferred(release: OtaReleaseInfo, nowMillis: Long = clockMillis()): Boolean {
        val storedKey = prefs.getString(KEY_DEFERRED_RELEASE_KEY, null) ?: return false
        val deferredUntil = prefs.getLong(KEY_DEFERRED_UNTIL, 0L)
        if (nowMillis >= deferredUntil) return false
        return storedKey == OtaVersionUtils.releaseKey(release)
    }

    fun checkForUpdatesIfDue() {
        checkForUpdates(isManual = false, openPopupOnSuccess = true)
    }

    fun checkForUpdates(isManual: Boolean = true, openPopupOnSuccess: Boolean = true) {
        val current = _state.value
        if (current.installChannel == InstallChannel.PLAY_STORE) {
            if (isManual) {
                _state.update {
                    it.copy(
                        phase = OtaPhase.UpToDate(clockMillis()),
                        isPromptVisible = false
                    )
                }
            }
            return
        }

        if (current.phase is OtaPhase.Checking ||
            current.phase is OtaPhase.Downloading ||
            current.phase is OtaPhase.Verifying ||
            current.phase is OtaPhase.Installing ||
            downloadJob?.isActive == true ||
            checkJob?.isActive == true
        ) {
            if (isManual && openPopupOnSuccess) showPromptIfUpdateReady()
            return
        }

        val now = clockMillis()
        if (!isManual) {
            if (!current.sourceConfig.autoCheckEnabled) return
            val retryAfterUntil = prefs.getLong(KEY_RETRY_AFTER_UNTIL, 0L)
            if (now < retryAfterUntil) return
            val lastCheck = prefs.getLong(KEY_LAST_CHECK, 0L)
            if (lastCheck > 0L && (now - lastCheck) < CHECK_INTERVAL_MS) return
        }

        val generation = requestGeneration.incrementAndGet()
        checkJob = scope.launch {
            if (isManual) {
                _state.update {
                    it.copy(phase = OtaPhase.Checking, canInstallPackages = canRequestPackageInstalls())
                }
            }
            val cfg = _state.value.sourceConfig
            val result = fetchLatestRelease(cfg)
            val checkedAt = clockMillis()
            if (generation != requestGeneration.get()) return@launch

            result.onSuccess { release ->
                prefs.edit().putLong(KEY_LAST_CHECK, checkedAt).apply()
                if (release == null) {
                    if (isManual || _state.value.phase !is OtaPhase.ReadyToInstall) {
                        _state.update {
                            it.copy(
                                phase = OtaPhase.UpToDate(checkedAt),
                                lastCheckedMillis = checkedAt,
                                isPromptVisible = false
                            )
                        }
                    }
                    return@onSuccess
                }

                val newer = OtaVersionUtils.isUpdateNewer(
                    currentVersionName = _state.value.currentVersionName,
                    currentVersionCode = _state.value.currentVersionCode,
                    remoteTagOrVersion = release.versionName,
                    remoteVersionCode = release.versionCode
                )
                if (newer) {
                    val staged = stagedApkFile(release)
                    val preVerified = if (staged.exists() && staged.length() > 0L) {
                        verifyApkFile(
                            apkFile = staged,
                            expectedSha256 = release.expectedSha256,
                            expectedSizeBytes = release.sizeBytes,
                            requireRemoteStrict = true
                        )
                    } else null
                    val nextPhase = if (preVerified?.isValid == true) {
                        OtaPhase.ReadyToInstall(release, staged, preVerified)
                    } else {
                        if (staged.exists()) staged.delete()
                        OtaPhase.UpdateAvailable(release)
                    }
                    val deferred = !isManual && isReleaseDeferred(release, checkedAt)
                    _state.update {
                        it.copy(
                            phase = nextPhase,
                            lastCheckedMillis = checkedAt,
                            isPromptDeferred = deferred,
                            isPromptVisible = openPopupOnSuccess && (isManual || !deferred)
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            phase = OtaPhase.UpToDate(checkedAt),
                            lastCheckedMillis = checkedAt,
                            isPromptVisible = false
                        )
                    }
                }
            }.onFailure { err ->
                if (!isManual) {
                    Log.w(TAG, "Background update check skipped cleanly: ${err.message}")
                    return@onFailure
                }
                val otaErr = err as? OtaException
                _state.update {
                    it.copy(
                        phase = OtaPhase.Error(
                            title = otaErr?.title ?: "Update check failed",
                            message = err.message ?: "Unable to contact update server.",
                            isAuthOrPrivateRepo = otaErr?.isAuthOrPrivateRepo == true
                        ),
                        isPromptVisible = openPopupOnSuccess
                    )
                }
            }
        }
    }

    fun downloadUpdate(release: OtaReleaseInfo) {
        if (downloadJob?.isActive == true) return
        val cfg = _state.value.sourceConfig
        val preferApiStream = cfg.authToken.isNotBlank() && !release.apiAssetUrl.isNullOrBlank()
        val primaryUrl = if (preferApiStream) release.apiAssetUrl!! else release.downloadUrl
        if (!OtaVersionUtils.isValidHttpsUrl(primaryUrl, allowInsecureHttpForTest)) {
            _state.update {
                it.copy(
                    phase = OtaPhase.Error(
                        title = "Insecure download blocked",
                        message = "Release download URL must use HTTPS.",
                        release = release
                    ),
                    isPromptVisible = true
                )
            }
            return
        }
        if (release.sizeBytes > MAX_APK_SIZE_BYTES) {
            _state.update {
                it.copy(
                    phase = OtaPhase.Error(
                        title = "Update too large",
                        message = "Release package exceeds the 150 MB safety limit.",
                        release = release
                    ),
                    isPromptVisible = true
                )
            }
            return
        }

        val generation = requestGeneration.incrementAndGet()
        downloadJob = scope.launch {
            val dir = otaUpdatesDir()
            cleanupOldApks(dir, keepName = release.assetName)

            val requiredBytes = (if (release.sizeBytes > 0L) release.sizeBytes else 20L * 1024L * 1024L) + MIN_FREE_STORAGE_HEADROOM_BYTES
            val availableBytes = availableStorageBytes(dir)
            if (availableBytes in 0L until requiredBytes) {
                _state.update {
                    it.copy(
                        phase = OtaPhase.Error(
                            title = "Insufficient storage",
                            message = "Free up device storage space before downloading this update.",
                            release = release
                        ),
                        isPromptVisible = true
                    )
                }
                return@launch
            }

            val targetFile = stagedApkFile(release)
            val partFile = File(dir, "${targetFile.name}.part")
            if (partFile.exists()) partFile.delete()

            _state.update {
                it.copy(
                    phase = OtaPhase.Downloading(release, 0L, release.sizeBytes, 0L),
                    isPromptVisible = true,
                    isPromptDeferred = false
                )
            }

            try {
                streamDownloadToFile(
                    url = primaryUrl,
                    acceptHeader = if (preferApiStream) "application/octet-stream" else "*/*",
                    authToken = if (preferApiStream || (cfg.authToken.isNotBlank() && OtaVersionUtils.canAttachAuthHeader(primaryUrl))) cfg.authToken else null,
                    expectedSizeBytes = release.sizeBytes,
                    destPart = partFile
                ) { downloaded, total, speed ->
                    if (generation != requestGeneration.get()) return@streamDownloadToFile
                    val resolvedTotal = if (total > 0L) total else release.sizeBytes
                    _state.update {
                        it.copy(phase = OtaPhase.Downloading(release, downloaded, resolvedTotal, speed))
                    }
                }

                if (generation != requestGeneration.get()) {
                    partFile.delete()
                    return@launch
                }

                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }

                _state.update { it.copy(phase = OtaPhase.Verifying(release)) }

                val verification = verifyApkFile(
                    apkFile = targetFile,
                    expectedSha256 = release.expectedSha256,
                    expectedSizeBytes = release.sizeBytes,
                    requireRemoteStrict = true
                )
                if (!verification.isValid) {
                    targetFile.delete()
                    _state.update {
                        it.copy(
                            phase = OtaPhase.Error(
                                title = "Verification failed",
                                message = verification.errorReason ?: "Downloaded APK failed integrity check.",
                                release = release
                            )
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            phase = OtaPhase.ReadyToInstall(release, targetFile, verification),
                            isPromptVisible = true
                        )
                    }
                }
            } catch (_: CancellationException) {
                partFile.delete()
                _state.update { it.copy(phase = OtaPhase.UpdateAvailable(release)) }
            } catch (e: Exception) {
                partFile.delete()
                val otaErr = e as? OtaException
                _state.update {
                    it.copy(
                        phase = OtaPhase.Error(
                            title = otaErr?.title ?: "Download failed",
                            message = e.message ?: "Could not download the update package.",
                            release = release,
                            isAuthOrPrivateRepo = otaErr?.isAuthOrPrivateRepo == true
                        )
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        requestGeneration.incrementAndGet()
        downloadJob?.cancel()
        downloadJob = null
    }

    fun importAndStageLocalApk(uri: Uri) {
        scope.launch {
            _state.update { it.copy(phase = OtaPhase.Checking) }
            try {
                val dir = otaUpdatesDir()
                cleanupOldApks(dir, keepName = null)
                val dest = File(dir, "local_update.apk")
                val part = File(dir, "local_update.apk.part")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(part).use { out ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                        }
                        out.flush()
                    }
                } ?: throw OtaException("File unreadable", "Could not open the selected APK file.")

                if (dest.exists()) dest.delete()
                if (!part.renameTo(dest)) {
                    part.copyTo(dest, overwrite = true)
                    part.delete()
                }

                val verification = verifyApkFile(dest, expectedSha256 = null)
                if (!verification.isValid) {
                    dest.delete()
                    _state.update {
                        it.copy(phase = OtaPhase.Error("Invalid APK package", verification.errorReason ?: "Selected file cannot be installed."))
                    }
                    return@launch
                }

                val release = OtaReleaseInfo(
                    tagName = "v${verification.versionName ?: "local"}",
                    versionName = verification.versionName ?: "local",
                    versionCode = verification.versionCode,
                    title = "Local APK (${verification.versionName ?: "verified"})",
                    changelog = "Verified from local storage.\nSHA-256: ${verification.sha256Hex?.take(16).orEmpty()}...",
                    publishedAt = null,
                    assetName = dest.name,
                    downloadUrl = uri.toString(),
                    apiAssetUrl = null,
                    sizeBytes = dest.length(),
                    expectedSha256 = verification.sha256Hex
                )
                _state.update { it.copy(phase = OtaPhase.ReadyToInstall(release, dest, verification)) }
            } catch (e: Exception) {
                val otaErr = e as? OtaException
                _state.update {
                    it.copy(phase = OtaPhase.Error(otaErr?.title ?: "Local APK error", e.message ?: "Unable to stage APK."))
                }
            }
        }
    }

    /**
     * In-App Installation Option 1 (Primary): PackageInstaller.Session streaming with real status callbacks.
     */
    fun installWithPackageInstaller(release: OtaReleaseInfo, apkFile: File) {
        if (!canRequestPackageInstalls()) {
            refreshPermissionState()
            runCatching { context.startActivity(createManageInstallPermissionIntent()) }
            return
        }
        val recheck = verifyApkFile(
            apkFile = apkFile,
            expectedSha256 = release.expectedSha256,
            expectedSizeBytes = release.sizeBytes,
            requireRemoteStrict = release.assetName != "local_update.apk"
        )
        if (!recheck.isValid) {
            apkFile.delete()
            _state.update {
                it.copy(
                    phase = OtaPhase.Error(
                        title = "Verification failed",
                        message = recheck.errorReason ?: "Update package is missing or corrupted. Download again.",
                        release = release
                    )
                )
            }
            return
        }

        prefs.edit()
            .putLong(KEY_PENDING_INSTALL_VERSION_CODE, recheck.versionCode ?: release.versionCode ?: 0L)
            .putString(KEY_PENDING_INSTALL_APK_NAME, apkFile.name)
            .apply()

        _state.update { it.copy(phase = OtaPhase.Installing(release, "Preparing in-app package installer...")) }

        scope.launch {
            var session: PackageInstaller.Session? = null
            var sessionId = -1
            try {
                val installer = context.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(context.packageName)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                    }
                }
                sessionId = installer.createSession(params)
                session = installer.openSession(sessionId)

                session.openWrite("aura_ota_package", 0, apkFile.length()).use { out ->
                    FileInputStream(apkFile).use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n <= 0) break
                            out.write(buffer, 0, n)
                        }
                        session.fsync(out)
                    }
                }

                val callbackIntent = Intent(ACTION_OTA_INSTALL_STATUS).apply {
                    setPackage(context.packageName)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_MUTABLE
                } else 0
                val statusPendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)

                _state.update { it.copy(phase = OtaPhase.Installing(release, "Installing update...")) }
                session.commit(statusPendingIntent.intentSender)
                session.close()
                session = null
            } catch (e: Exception) {
                runCatching { session?.abandon() }
                if (sessionId >= 0) {
                    runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }
                }
                _state.update {
                    it.copy(
                        phase = OtaPhase.Error(
                            title = "Installer error",
                            message = e.localizedMessage ?: "Failed to stage in-app installation. Try System Installer fallback.",
                            release = release
                        )
                    )
                }
            }
        }
    }

    /**
     * In-App Installation Option 2 (Fallback): Standard Android FileProvider package installer Intent.
     */
    fun installViaSystemInstallerIntent(release: OtaReleaseInfo, apkFile: File): Boolean {
        if (!canRequestPackageInstalls()) {
            refreshPermissionState()
            runCatching { context.startActivity(createManageInstallPermissionIntent()) }
            return false
        }
        val recheck = verifyApkFile(
            apkFile = apkFile,
            expectedSha256 = release.expectedSha256,
            expectedSizeBytes = release.sizeBytes,
            requireRemoteStrict = release.assetName != "local_update.apk"
        )
        if (!recheck.isValid) {
            apkFile.delete()
            _state.update {
                it.copy(phase = OtaPhase.Error("Verification failed", recheck.errorReason ?: "Package invalid.", release))
            }
            return false
        }
        prefs.edit()
            .putLong(KEY_PENDING_INSTALL_VERSION_CODE, recheck.versionCode ?: release.versionCode ?: 0L)
            .putString(KEY_PENDING_INSTALL_APK_NAME, apkFile.name)
            .apply()
        return runCatching {
            val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        }.getOrElse { e ->
            _state.update {
                it.copy(phase = OtaPhase.Error("Installer unavailable", e.localizedMessage ?: "No package installer found.", release))
            }
            false
        }
    }

    fun clearCachedDownloads() {
        requestGeneration.incrementAndGet()
        downloadJob?.cancel()
        downloadJob = null
        otaUpdatesDir().listFiles()?.forEach { it.delete() }
        prefs.edit()
            .remove(KEY_PENDING_INSTALL_VERSION_CODE)
            .remove(KEY_PENDING_INSTALL_APK_NAME)
            .apply()
        _state.update { it.copy(phase = OtaPhase.Idle, isPromptVisible = false) }
    }

    private suspend fun fetchLatestRelease(config: OtaSourceConfig): Result<OtaReleaseInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val urlStr = config.feedUrl.ifBlank { DEFAULT_GITHUB_RELEASE_URL }
            if (!OtaVersionUtils.isValidHttpsUrl(urlStr, allowInsecureHttpForTest)) {
                throw OtaException("Insecure feed URL", "Update feed URL must use HTTPS.")
            }
            val originHost = runCatching { URL(urlStr).host }.getOrNull()
            val storedEtag = prefs.getString(KEY_ETAG, null)
            var attempt = 0
            while (true) {
                val conn = openHttpConnection(URL(urlStr)).apply {
                    requestMethod = "GET"
                    connectTimeout = HTTP_TIMEOUT_MS
                    readTimeout = HTTP_TIMEOUT_MS
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "Line/${_state.value.currentVersionName}")
                    setRequestProperty("Accept", "application/vnd.github+json, application/json")
                    if (!storedEtag.isNullOrBlank()) {
                        setRequestProperty("If-None-Match", storedEtag)
                    }
                    if (config.authToken.isNotBlank() && OtaVersionUtils.canAttachAuthHeader(urlStr)) {
                        setRequestProperty("Authorization", "Bearer ${config.authToken}")
                    }
                }

                try {
                    val code = conn.responseCode
                    if (code in 500..599 && attempt == 0) {
                        attempt++
                        kotlinx.coroutines.delay(350L)
                        continue
                    }
                    if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                        val cachedRelease = prefs.getString(KEY_CACHED_RELEASE_JSON, null)
                        val cachedManifest = prefs.getString(KEY_CACHED_MANIFEST_JSON, null)
                        if (!cachedRelease.isNullOrBlank()) {
                            return@runCatching resolveReleaseWithOptionalManifest(
                                body = cachedRelease,
                                cachedManifestJson = cachedManifest,
                                config = config,
                                originHost = originHost
                            )
                        }
                        return@runCatching null
                    }
                    if (code == 401 || code == 404) {
                        throw OtaException(
                            title = if (code == 401) "Authentication required" else "Release feed unavailable (404)",
                            message = "Release feed returned HTTP $code. Check your connection or release source settings.",
                            isAuthOrPrivateRepo = true
                        )
                    }
                    if (code == 403 || code == 429) {
                        val retryAfterSec = conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
                        if (retryAfterSec != null && retryAfterSec > 0L) {
                            val backoffMs = retryAfterSec.coerceAtMost(24L * 3600L) * 1000L
                            prefs.edit().putLong(KEY_RETRY_AFTER_UNTIL, clockMillis() + backoffMs).apply()
                        }
                        throw OtaException(
                            title = "Rate limit or access denied ($code)",
                            message = "Update server rate-limited this request. Try again shortly.",
                            isAuthOrPrivateRepo = code == 403
                        )
                    }
                    if (code !in 200..299) {
                        throw OtaException("Server error ($code)", "Update check returned HTTP $code.")
                    }

                    val contentType = conn.contentType.orEmpty().lowercase(Locale.ROOT)
                    if (contentType.contains("text/html")) {
                        throw OtaException("Unexpected response", "Update server returned HTML instead of release JSON.")
                    }

                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val responseEtag = conn.getHeaderField("ETag")?.takeIf { it.isNotBlank() }
                    prefs.edit().apply {
                        if (responseEtag != null) putString(KEY_ETAG, responseEtag) else remove(KEY_ETAG)
                        putString(KEY_CACHED_RELEASE_JSON, body)
                        remove(KEY_CACHED_MANIFEST_JSON)
                        remove(KEY_RETRY_AFTER_UNTIL)
                    }.apply()

                    return@runCatching resolveReleaseWithOptionalManifest(
                        body = body,
                        cachedManifestJson = null,
                        config = config,
                        originHost = originHost
                    ) ?: throw OtaException(
                        "No compatible APK found",
                        "Release metadata did not include a signed stable APK matching ${context.packageName}."
                    )
                } finally {
                    conn.disconnect()
                }
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }.recoverCatching { err ->
            when (err) {
                is OtaException -> throw err
                is UnknownHostException -> throw OtaException("Offline", "No internet connection or DNS lookup failed.")
                is SocketTimeoutException -> throw OtaException("Timed out", "Update server did not respond within 15 seconds.")
                else -> throw OtaException("Network error", err.localizedMessage ?: "Failed to fetch release info.")
            }
        }
    }

    private fun resolveReleaseWithOptionalManifest(
        body: String,
        cachedManifestJson: String?,
        config: OtaSourceConfig,
        originHost: String?
    ): OtaReleaseInfo? {
        val parsedGitHub = OtaVersionUtils.parseGitHubReleaseJson(
            json = body,
            currentPackageName = context.packageName,
            allowInsecureHttp = allowInsecureHttpForTest
        )
        if (parsedGitHub != null) {
            val manifestUrl = (if (config.authToken.isNotBlank() && !parsedGitHub.manifestApiAssetUrl.isNullOrBlank()) {
                parsedGitHub.manifestApiAssetUrl
            } else {
                parsedGitHub.manifestAssetUrl
            })
            if (manifestUrl != null) {
                val manifestRaw = cachedManifestJson ?: fetchSmallJson(
                    url = manifestUrl,
                    acceptHeader = if (manifestUrl == parsedGitHub.manifestApiAssetUrl) "application/octet-stream" else "application/json",
                    authToken = if (config.authToken.isNotBlank() && OtaVersionUtils.canAttachAuthHeader(manifestUrl)) config.authToken else null,
                    originHost = originHost
                )?.also { prefs.edit().putString(KEY_CACHED_MANIFEST_JSON, it).apply() }
                    ?: throw OtaException("Manifest unreadable", "Could not download update-manifest.json to verify this release.")
                val manifest = OtaVersionUtils.parseReleaseManifestJson(
                    json = manifestRaw,
                    expectedPackageName = context.packageName
                ) ?: throw OtaException(
                    "Incompatible update manifest",
                    "Release manifest failed device SDK, ABI, package ID, or integrity checks."
                )
                return OtaVersionUtils.applyManifestToRelease(parsedGitHub, manifest)
                    ?: throw OtaException(
                        "Manifest mismatch",
                        "Release APK asset metadata did not match update-manifest.json."
                    )
            }
            return parsedGitHub
        }
        return OtaVersionUtils.parseCustomFeedJson(
            json = body,
            currentPackageName = context.packageName,
            allowInsecureHttp = allowInsecureHttpForTest
        )
    }

    private fun fetchSmallJson(
        url: String,
        acceptHeader: String,
        authToken: String?,
        originHost: String?
    ): String? {
        return runCatching {
            val conn = openValidatedConnection(url, acceptHeader, authToken, originHost)
            try {
                val code = conn.responseCode
                if (code !in 200..299) return@runCatching null
                val contentType = conn.contentType.orEmpty().lowercase(Locale.ROOT)
                if (contentType.contains("text/html")) return@runCatching null
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun openValidatedConnection(
        url: String,
        acceptHeader: String,
        authToken: String?,
        originHost: String?
    ): HttpURLConnection {
        var currentUrl = url
        var redirects = 0
        var sendAuth = authToken

        while (redirects < 6) {
            if (!OtaVersionUtils.isAllowedRedirectUrl(currentUrl, originHost, allowInsecureHttpForTest)) {
                throw OtaException("Blocked redirect", "Update server redirected to an untrusted or non-HTTPS host.")
            }
            val conn = openHttpConnection(URL(currentUrl)).apply {
                requestMethod = "GET"
                connectTimeout = HTTP_TIMEOUT_MS
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "Line/${_state.value.currentVersionName}")
                setRequestProperty("Accept", acceptHeader)
                if (!sendAuth.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $sendAuth")
                }
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw OtaException("Redirect failed", "Empty redirect URL.")
                val nextUrl = URL(URL(currentUrl), location)
                if (!OtaVersionUtils.isAllowedRedirectUrl(nextUrl.toString(), originHost, allowInsecureHttpForTest)) {
                    throw OtaException("Blocked redirect", "Update download attempted to redirect outside allowed HTTPS hosts.")
                }
                if (nextUrl.host != URL(currentUrl).host) {
                    sendAuth = null
                }
                currentUrl = nextUrl.toString()
                redirects++
            } else {
                return conn
            }
        }
        throw OtaException("Too many redirects", "Could not follow download link.")
    }

    private suspend fun streamDownloadToFile(
        url: String,
        acceptHeader: String,
        authToken: String?,
        expectedSizeBytes: Long,
        destPart: File,
        onProgress: (downloaded: Long, total: Long, bytesPerSec: Long) -> Unit
    ) = withContext(Dispatchers.IO) {
        val originHost = runCatching { URL(url).host }.getOrNull()
        val conn = openValidatedConnection(url, acceptHeader, authToken, originHost)
        try {
            val code = conn.responseCode
            if (code == 401 || code == 404 || code == 403) {
                throw OtaException(
                    title = "Download blocked ($code)",
                    message = "Unable to download release asset ($code).",
                    isAuthOrPrivateRepo = true
                )
            }
            if (code !in 200..299) {
                throw OtaException("Download failed ($code)", "HTTP error $code while downloading APK.")
            }

            val contentType = conn.contentType.orEmpty().lowercase(Locale.ROOT)
            if (contentType.contains("text/html") || contentType.startsWith("text/plain")) {
                throw OtaException("Invalid payload", "Download endpoint returned text/HTML instead of an APK package.")
            }

            val totalBytes = conn.contentLengthLong
            if (totalBytes > MAX_APK_SIZE_BYTES) {
                throw OtaException("Update too large", "Server reported file larger than the 150 MB safety cap.")
            }
            if (expectedSizeBytes > 0L && totalBytes > 0L && totalBytes != expectedSizeBytes) {
                throw OtaException("Size mismatch", "Download size ($totalBytes) does not match manifest ($expectedSizeBytes).")
            }

            val startedAt = System.currentTimeMillis()
            var downloaded = 0L
            var lastEmit = 0L

            conn.inputStream.use { input ->
                FileOutputStream(destPart).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buffer)
                        if (n <= 0) break
                        downloaded += n
                        if (downloaded > MAX_APK_SIZE_BYTES) {
                            throw OtaException("Update too large", "Download exceeded the 150 MB safety limit.")
                        }
                        output.write(buffer, 0, n)
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L || (totalBytes > 0L && downloaded >= totalBytes)) {
                            val elapsedSec = ((now - startedAt).coerceAtLeast(1L)) / 1000.0
                            val speed = (downloaded / elapsedSec).toLong()
                            onProgress(downloaded, totalBytes, speed)
                            lastEmit = now
                        }
                    }
                    output.flush()
                }
            }
            if (downloaded <= 0L) {
                throw OtaException("Empty download", "Downloaded APK file is empty.")
            }
            if (totalBytes > 0L && downloaded != totalBytes) {
                throw OtaException("Incomplete download", "Connection closed early ($downloaded of $totalBytes bytes).")
            }
            if (expectedSizeBytes > 0L && downloaded != expectedSizeBytes) {
                throw OtaException("Size mismatch", "Downloaded $downloaded bytes, expected $expectedSizeBytes bytes.")
            }
        } finally {
            conn.disconnect()
        }
    }

    internal fun verifyApkFile(
        apkFile: File,
        expectedSha256: String?,
        expectedSizeBytes: Long = 0L,
        requireRemoteStrict: Boolean = false
    ): OtaVerificationResult {
        if (!apkFile.exists() || apkFile.length() == 0L) {
            return OtaVerificationResult(isValid = false, errorReason = "APK file is missing or empty.")
        }
        val fileLen = apkFile.length()
        if (fileLen > MAX_APK_SIZE_BYTES) {
            return OtaVerificationResult(isValid = false, errorReason = "APK exceeds maximum allowed size.")
        }
        if (expectedSizeBytes > 0L && fileLen != expectedSizeBytes) {
            return OtaVerificationResult(isValid = false, errorReason = "APK file size ($fileLen) does not match expected size ($expectedSizeBytes).")
        }

        val actualSha = runCatching { computeSha256(apkFile) }.getOrNull()
            ?: return OtaVerificationResult(isValid = false, errorReason = "Could not hash APK file.")

        if (!expectedSha256.isNullOrBlank() && !actualSha.equals(expectedSha256, ignoreCase = true)) {
            return OtaVerificationResult(
                isValid = false,
                sha256Hex = actualSha,
                errorReason = "SHA-256 mismatch. The download may be corrupted."
            )
        }

        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val info: PackageInfo? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            }
        }.getOrNull()

        if (info == null) {
            return OtaVerificationResult(
                isValid = false,
                sha256Hex = actualSha,
                errorReason = "File is not a valid Android APK package."
            )
        }

        val apkCertDigests = extractCertDigests(info)
        if (apkCertDigests.isEmpty()) {
            return OtaVerificationResult(
                isValid = false,
                packageName = info.packageName,
                sha256Hex = actualSha,
                errorReason = "APK is unsigned and would be rejected by Android."
            )
        }

        if (info.packageName != context.packageName) {
            return OtaVerificationResult(
                isValid = false,
                packageName = info.packageName,
                versionName = info.versionName,
                sha256Hex = actualSha,
                errorReason = "Package ID mismatch (${info.packageName} != ${context.packageName})."
            )
        }

        val apkMinSdk = info.applicationInfo?.minSdkVersion ?: 1
        if (apkMinSdk > Build.VERSION.SDK_INT) {
            return OtaVerificationResult(
                isValid = false,
                packageName = info.packageName,
                versionName = info.versionName,
                sha256Hex = actualSha,
                errorReason = "Requires Android API $apkMinSdk (device is ${Build.VERSION.SDK_INT})."
            )
        }

        val installedCertDigests = readInstalledSigningDigests()
        if (installedCertDigests.isNotEmpty() && apkCertDigests.none { it in installedCertDigests }) {
            return OtaVerificationResult(
                isValid = false,
                packageName = info.packageName,
                versionName = info.versionName,
                sha256Hex = actualSha,
                errorReason = "Signing certificate does not match the installed app."
            )
        }

        val remoteCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        val isTooOld = if (requireRemoteStrict) {
            remoteCode <= _state.value.currentVersionCode
        } else {
            remoteCode < _state.value.currentVersionCode
        }
        if (isTooOld) {
            return OtaVerificationResult(
                isValid = false,
                packageName = info.packageName,
                versionName = info.versionName,
                versionCode = remoteCode,
                sha256Hex = actualSha,
                errorReason = "Version code $remoteCode is not newer than installed build ${_state.value.currentVersionCode}."
            )
        }

        return OtaVerificationResult(
            isValid = true,
            packageName = info.packageName,
            versionName = info.versionName,
            versionCode = remoteCode,
            sha256Hex = actualSha
        )
    }

    private fun readInstalledSigningDigests(): Set<String> {
        return runCatching {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, flags)
            }
            extractCertDigests(installed)
        }.getOrDefault(emptySet())
    }

    private fun extractCertDigests(info: PackageInfo): Set<String> {
        val signatures: Array<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo: SigningInfo = info.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory ?: signingInfo.apkContentsSigners
            }
        } else {
            @Suppress("DEPRECATION")
            info.signatures ?: emptyArray()
        }
        return signatures.mapNotNull { sig ->
            runCatching {
                MessageDigest.getInstance("SHA-256")
                    .digest(sig.toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }.getOrNull()
        }.toSet()
    }

    private fun availableStorageBytes(dir: File): Long {
        return runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(-1L)
    }

    private fun detectInstallChannel(): InstallChannel {
        val installerPkg = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getInstallerPackageName(context.packageName)
            }
        }.getOrNull()
        return if (installerPkg == "com.android.vending") InstallChannel.PLAY_STORE else InstallChannel.SIDELOAD
    }

    private fun reconcileStagedUpdatesOnLaunch() {
        runCatching {
            val dir = otaUpdatesDir()
            dir.listFiles()?.forEach { f ->
                if (f.name.endsWith(".part") || f.name == "local_update.apk") {
                    f.delete()
                }
            }
            val pendingVersionCode = prefs.getLong(KEY_PENDING_INSTALL_VERSION_CODE, 0L)
            if (pendingVersionCode > 0L) {
                val installedCode = packageMetadata.second
                if (installedCode >= pendingVersionCode) {
                    dir.listFiles()?.forEach { it.delete() }
                }
                prefs.edit()
                    .remove(KEY_PENDING_INSTALL_VERSION_CODE)
                    .remove(KEY_PENDING_INSTALL_APK_NAME)
                    .apply()
            }
        }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun otaUpdatesDir(): File = File(context.filesDir, "ota_updates").apply { mkdirs() }

    private fun stagedApkFile(release: OtaReleaseInfo): File {
        val safeName = release.assetName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(otaUpdatesDir(), "${release.versionName}_$safeName")
    }

    private fun cleanupOldApks(dir: File, keepName: String?) {
        dir.listFiles()?.forEach { f ->
            if (keepName == null || !f.name.endsWith(keepName)) {
                f.delete()
            }
        }
    }

    private fun readInstalledPackageInfo(): Pair<String, Long> {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            val verName = info.versionName ?: "1.0"
            val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
            verName to verCode
        }.getOrDefault("1.0" to 33L)
    }

    private fun readSourceConfig(): OtaSourceConfig {
        val rawUrl = prefs.getString(KEY_FEED_URL, DEFAULT_GITHUB_RELEASE_URL).orEmpty().trim()
        val migratedUrl = when {
            rawUrl.isBlank() || rawUrl == LEGACY_GITHUB_RELEASE_URL -> {
                prefs.edit().putString(KEY_FEED_URL, DEFAULT_GITHUB_RELEASE_URL).apply()
                DEFAULT_GITHUB_RELEASE_URL
            }
            else -> rawUrl
        }
        return OtaSourceConfig(
            feedUrl = migratedUrl,
            authToken = prefs.getString(KEY_AUTH_TOKEN, "").orEmpty(),
            autoCheckEnabled = prefs.getBoolean(KEY_AUTO_CHECK, true)
        )
    }

    private class OtaException(
        val title: String,
        override val message: String,
        val isAuthOrPrivateRepo: Boolean = false
    ) : Exception(message)
}
