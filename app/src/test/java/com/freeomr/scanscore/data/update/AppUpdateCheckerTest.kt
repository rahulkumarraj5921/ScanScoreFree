package com.freeomr.scanscore.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `parses valid GitHub release JSON payload safely`() {
        val sample = """
            {
              "tag_name": "v1.9.34",
              "name": "ScanScore Free v1.9.34",
              "draft": false,
              "html_url": "https://github.com/rahulkumarraj5921/ScanScoreFree/releases/tag/v1.9.34",
              "body": "## ScanScore Free v1.9.34\n- Improved messaging\n- Fixed layout\n### Checksums\nsha256: abc",
              "assets": [
                {"name": "ScanScoreFree-v1.9.34.apk", "browser_download_url": "https://github.com/rahulkumarraj5921/ScanScoreFree/releases/download/v1.9.34/ScanScoreFree-v1.9.34.apk"}
              ]
            }
        """.trimIndent()
        val info = AppUpdateChecker.parseGitHubReleaseJson(sample)
        assertEquals("1.9.34", info?.latestVersionName)
        assertEquals("v1.9.34", info?.tagName)
        assertTrue(info?.apkDownloadUrl?.endsWith(".apk") == true)
        assertTrue(info?.releaseNotes?.contains("Improved messaging") == true)
        assertFalse(info?.releaseNotes?.contains("sha256") == true)
    }
}
