package com.freeomr.scanscore.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun `compares semantic version strings accurately across multi-digit components`() {
        assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.9.9", "v1.9.10"))
        assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.9.32", "v1.9.33"))
        assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.9.32", "2.0.0"))
        assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.9.33", "v1.9.33"))
        assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.9.33", "v1.9.32"))
        assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.9.33", ""))
    }

    @Test
    fun `detects multi-version jumps and notifies when newer release supersedes skipped tag`() {
        assertFalse(AppUpdateChecker.isMultiVersionJump("1.9.33", "v1.9.34"))
        assertTrue(AppUpdateChecker.isMultiVersionJump("1.9.33", "v1.9.35"))
        assertTrue(AppUpdateChecker.isMultiVersionJump("1.9.33", "v1.9.36"))
        assertTrue(AppUpdateChecker.isMultiVersionJump("1.9.33", "v2.0.0"))

        assertTrue(AppUpdateChecker.shouldNotifySkippedTag(null, "v1.9.35"))
        assertFalse(AppUpdateChecker.shouldNotifySkippedTag("v1.9.34", "v1.9.34"))
        assertTrue(AppUpdateChecker.shouldNotifySkippedTag("v1.9.34", "v1.9.35"))
        assertTrue(AppUpdateChecker.shouldNotifySkippedTag("v1.9.34", "v1.9.37"))
        assertFalse(AppUpdateChecker.shouldNotifySkippedTag("v1.9.36", "v1.9.35"))
    }

    @Test
    fun `parses valid GitHub release JSON payload safely and ignores prereleases`() {
        val sample = """
            {
              "tag_name": "v1.9.36",
              "name": "ScanScore Free v1.9.36",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/rahulkumarraj5921/ScanScoreFree/releases/tag/v1.9.36",
              "body": "## ScanScore Free v1.9.36\n- Improved messaging\n- Fixed layout\n### Checksums\nsha256: abc",
              "assets": [
                {"name": "ScanScoreFree-v1.9.36.apk", "browser_download_url": "https://github.com/rahulkumarraj5921/ScanScoreFree/releases/download/v1.9.36/ScanScoreFree-v1.9.36.apk"}
              ]
            }
        """.trimIndent()
        val info = AppUpdateChecker.parseGitHubReleaseJson(sample)
        assertEquals("1.9.36", info?.latestVersionName)
        assertEquals("v1.9.36", info?.tagName)
        assertTrue(info?.apkDownloadUrl?.endsWith(".apk") == true)
        assertTrue(info?.releaseNotes?.contains("Improved messaging") == true)
        assertFalse(info?.releaseNotes?.contains("sha256") == true)

        val prerelease = sample.replace("\"prerelease\": false", "\"prerelease\": true")
        assertNull(AppUpdateChecker.parseGitHubReleaseJson(prerelease))

        val evilPayload = """
            {
              "tag_name": "v1.9.36",
              "name": "Evil",
              "draft": false,
              "prerelease": false,
              "html_url": "https://evil.example.com/phish",
              "body": "Notes",
              "assets": [
                {"name": "fake.apk", "browser_download_url": "https://evil.example.com/fake.apk"}
              ]
            }
        """.trimIndent()
        val sanitized = AppUpdateChecker.parseGitHubReleaseJson(evilPayload)
        assertEquals(AppUpdateChecker.RELEASES_PAGE_URL, sanitized?.htmlUrl)
        assertNull(sanitized?.apkDownloadUrl)
    }
}
