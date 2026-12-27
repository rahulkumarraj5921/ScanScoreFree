package com.freeomr.scanscore.data.update

import android.content.Context
import android.os.Build
import com.freeomr.scanscore.BuildConfig
import com.freeomr.scanscore.data.security.ClientRateLimiter
import com.freeomr.scanscore.data.security.NetworkSecurityGuard
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

data class AppUpdateInfo(
    val latestVersionName: String,
    val tagName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?
)

/**
 * Play Store-safe GitHub Release update checker.
 * Uses NO REQUEST_INSTALL_PACKAGES permission: alerts users with an in-app popup
 * and opens the official release page / APK link in the browser so updates preserve
 * all local Room database records and backups without risking Play Store rejection.
 */
object AppUpdateChecker {

    private const val PREFS_NAME = "scanscore_update_prefs"
    private const val KEY_LAST_CHECK_MS = "last_check_ms"
    private const val KEY_SKIPPED_TAG = "skipped_tag"
    private const val AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L
    private const val MAX_JSON_BYTES = 256 * 1024
    private const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/rahulkumarraj5921/ScanScoreFree/releases/latest"
    const val RELEASES_PAGE_URL =
        "https://github.com/rahulkumarraj5921/ScanScoreFree/releases/latest"
    const val PLAY_STORE_PACKAGE = "com.android.vending"
    private val manualCheckLimiter = ClientRateLimiter(
        minIntervalMs = 10_000L,
        maxCallsPerWindow = 5,
        windowMs = 60_000L
    )

    fun isInstalledFromPlayStore(context: Context): Boolean {
        return runCatching {
            val pm = context.applicationContext.packageManager
            val pkg = context.applicationContext.packageName
            val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(pkg).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(pkg)
            }
            installer == PLAY_STORE_PACKAGE
        }.getOrDefault(false)
    }

    /**
     * Returns true when the user is 2 or more releases behind (e.g. 1.9.33 -> 1.9.36 or 1.9.33 -> 2.0.0)
     * so the dialog highlights jumping straight to the newest version without step-by-step updates.
     */
    internal fun isMultiVersionJump(currentVersion: String, remoteTagOrVersion: String): Boolean {
        val cur = parseVersionParts(currentVersion)
        val rem = parseVersionParts(remoteTagOrVersion)
        if (cur.isEmpty() || rem.isEmpty()) return false
        val cMajor = cur.getOrElse(0) { 0 }
        val rMajor = rem.getOrElse(0) { 0 }
        val cMinor = cur.getOrElse(1) { 0 }
        val rMinor = rem.getOrElse(1) { 0 }
        val cPatch = cur.getOrElse(2) { 0 }
        val rPatch = rem.getOrElse(2) { 0 }
        if (rMajor > cMajor) return true
        if (rMajor == cMajor && rMinor > cMinor) return true
        return rMajor == cMajor && rMinor == cMinor && (rPatch - cPatch) >= 2
    }

    /**
     * A skipped tag only suppresses that exact tag. Any newer release supersedes it
     * immediately so skipped users always see the latest available version.
     */
    internal fun shouldNotifySkippedTag(skippedTag: String?, remoteTag: String): Boolean {
        if (skippedTag.isNullOrBlank()) return true
        if (skippedTag == remoteTag) return false
        return isRemoteVersionNewer(skippedTag, remoteTag)
    }

    internal fun parseVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        if (cleaned.isEmpty()) return emptyList()
        return cleaned.split('.').mapNotNull { it.trim().toIntOrNull() }
    }

    internal fun isRemoteVersionNewer(currentVersion: String, remoteTagOrVersion: String): Boolean {
        val cur = parseVersionParts(currentVersion)
        val rem = parseVersionParts(remoteTagOrVersion)
        if (rem.isEmpty()) return false
        if (cur.isEmpty()) return true
        val maxLen = maxOf(cur.size, rem.size)
        for (i in 0 until maxLen) {
            val c = cur.getOrElse(i) { 0 }
            val r = rem.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    internal fun parseGitHubReleaseJson(jsonText: String): AppUpdateInfo? {
        return runCatching {
            val root = JsonParser.parseString(jsonText)
            if (!root.isJsonObject) return@runCatching null
            val obj = root.asJsonObject
            val isDraft = obj.get("draft")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
            val isPrerelease = obj.get("prerelease")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
            if (isDraft || isPrerelease) return@runCatching null
            val tag = obj.get("tag_name")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
            if (tag.isEmpty()) return@runCatching null
            val title = obj.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                ?.takeIf { it.isNotEmpty() } ?: "ScanScore Free $tag"
            val body = obj.get("body")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
            val htmlUrl = obj.get("html_url")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                ?.takeIf { it.isNotEmpty() } ?: RELEASES_PAGE_URL
            var apkUrl: String? = null
            val assets = obj.get("assets")?.takeIf { it.isJsonArray }?.asJsonArray
            if (assets != null) {
                for (elem in assets) {
                    if (!elem.isJsonObject) continue
                    val asset = elem.asJsonObject
                    val name = asset.get("name")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                    val dlUrl = asset.get("browser_download_url")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
                    if (name.endsWith(".apk", ignoreCase = true) && NetworkSecurityGuard.isAllowedUpdateUrl(dlUrl)) {
                        apkUrl = dlUrl
                        break
                    }
                }
            }
            AppUpdateInfo(
                latestVersionName = tag.removePrefix("v").removePrefix("V"),
                tagName = tag,
                releaseTitle = title,
                releaseNotes = summarizeNotes(body),
                htmlUrl = if (NetworkSecurityGuard.isAllowedUpdateUrl(htmlUrl)) htmlUrl else RELEASES_PAGE_URL,
                apkDownloadUrl = apkUrl
            )
        }.getOrNull()
    }

    private fun summarizeNotes(rawBody: String): String {
        if (rawBody.isBlank()) return "Bug fixes, performance improvements, and latest updates."
        val lines = rawBody.lineSequence()
            .map { it.trim() }
            .filter {
                it.isNotEmpty() &&
                    !it.startsWith("## ") &&
                    !it.startsWith("### Checksums") &&
                    !it.startsWith("### Verification") &&
                    !it.contains("sha256", ignoreCase = true)
            }
            .take(6)
            .toList()
        return lines.joinToString("\n").take(420).ifBlank {
            "Bug fixes, performance improvements, and latest updates."
        }
    }

    fun shouldRunAutoCheck(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_CHECK_MS, 0L)
        return (System.currentTimeMillis() - last) >= AUTO_CHECK_INTERVAL_MS
    }

    fun isTagSkipped(context: Context, tagName: String): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val skipped = prefs.getString(KEY_SKIPPED_TAG, null)
        val shouldNotify = shouldNotifySkippedTag(skipped, tagName)
        if (shouldNotify && !skipped.isNullOrBlank() && skipped != tagName) {
            prefs.edit().remove(KEY_SKIPPED_TAG).apply()
        }
        return !shouldNotify
    }

    fun skipTag(context: Context, tagName: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_SKIPPED_TAG, tagName).apply()
    }

    suspend fun checkForUpdate(
        context: Context,
        ignoreSkip: Boolean = false
    ): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        if (ignoreSkip && !manualCheckLimiter.tryAcquire()) {
            return@withContext Result.failure(
                IllegalStateException("Please wait a few seconds before checking for updates again.")
            )
        }
        if (!NetworkSecurityGuard.isAllowedUpdateUrl(LATEST_RELEASE_API_URL)) {
            return@withContext Result.failure(SecurityException("Blocked disallowed update server URL."))
        }

        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis()).apply()

        var conn: HttpsURLConnection? = null
        try {
            val rawConn = URL(LATEST_RELEASE_API_URL).openConnection()
            conn = (rawConn as? HttpsURLConnection
                ?: throw SecurityException("Update check requires strict HTTPS transport.")).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 5000
                readTimeout = 6000
                useCaches = false
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "ScanScoreFree/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Update server returned HTTP $code"))
            }
            val bytes = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_JSON_BYTES) {
                        throw IllegalStateException("Update response exceeded safe limit")
                    }
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
            val info = parseGitHubReleaseJson(bytes.toString(Charsets.UTF_8))
                ?: return@withContext Result.success(null)
            if (!isRemoteVersionNewer(BuildConfig.VERSION_NAME, info.tagName)) {
                return@withContext Result.success(null)
            }
            if (!ignoreSkip && isTagSkipped(context, info.tagName)) {
                return@withContext Result.success(null)
            }
            Result.success(info)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            conn?.disconnect()
        }
    }
}
