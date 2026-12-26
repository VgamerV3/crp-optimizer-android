package ro.cartierrp.optimizer.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun semverComparisonDetectsNewerVersions() {
        assertTrue(AppUpdater.isNewerVersion("1.0.3", "v1.0.4"))
        assertTrue(AppUpdater.isNewerVersion("1.0.3", "1.1.0"))
        assertTrue(AppUpdater.isNewerVersion("1.0.3", "v2.0.0-rc1"))
        assertFalse(AppUpdater.isNewerVersion("1.0.3", "v1.0.3"))
        assertFalse(AppUpdater.isNewerVersion("1.1.0", "v1.0.9"))
        assertFalse(AppUpdater.isNewerVersion("1.0.3", "invalid"))
    }

    @Test
    fun allowedHttpsUrlEnforcesStrictGithubAllowlist() {
        assertTrue(AppUpdater.isAllowedHttpsUrl("https://api.github.com/repos/VgamerV3/crp-optimizer-android/releases/latest"))
        assertTrue(AppUpdater.isAllowedHttpsUrl("https://github.com/VgamerV3/crp-optimizer-android/releases/download/v1.0.4/CRP-Optimizer-android.apk"))
        assertTrue(AppUpdater.isAllowedHttpsUrl("https://objects.githubusercontent.com/some/path"))
        assertTrue(AppUpdater.isAllowedHttpsUrl("https://release-assets.githubusercontent.com/asset"))

        assertFalse(AppUpdater.isAllowedHttpsUrl("http://api.github.com/repos/VgamerV3/crp-optimizer-android/releases/latest"))
        assertFalse(AppUpdater.isAllowedHttpsUrl("https://api.github.com:8443/repos/test"))
        assertFalse(AppUpdater.isAllowedHttpsUrl("https://user:pass@github.com/repos/test"))
        assertFalse(AppUpdater.isAllowedHttpsUrl("https://evil.example.com/CRP-Optimizer-android.apk"))
        assertFalse(AppUpdater.isAllowedHttpsUrl("https://github.com.evil.com/CRP-Optimizer-android.apk"))
    }

    @Test
    fun parseExpectedSha256HandlesStandardAndBareFormats() {
        val hash = "a".repeat(64)
        assertEquals(hash, AppUpdater.parseExpectedSha256("$hash  CRP-Optimizer-android.apk\n"))
        assertEquals(hash, AppUpdater.parseExpectedSha256("# comment\n$hash *CRP-Optimizer-android.apk\n"))
        assertEquals(hash, AppUpdater.parseExpectedSha256("$hash\n"))
        assertNull(AppUpdater.parseExpectedSha256("$hash  other-file.apk\n"))
        assertNull(AppUpdater.parseExpectedSha256("not-a-valid-hash  CRP-Optimizer-android.apk\n"))
    }

    @Test
    fun verifyApkIntegrityChecksMagicAndSha256() {
        val fakeApk = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x01, 0x02, 0x03)
        val goodHash = AppUpdater.sha256Hex(fakeApk)
        assertTrue(AppUpdater.verifyApkIntegrity(fakeApk, goodHash))
        assertTrue(AppUpdater.verifyApkIntegrity(fakeApk, goodHash.uppercase()))
        assertFalse(AppUpdater.verifyApkIntegrity(fakeApk, "0".repeat(64)))

        val nonZip = "not-an-apk".toByteArray()
        val nonZipHash = AppUpdater.sha256Hex(nonZip)
        assertFalse(AppUpdater.verifyApkIntegrity(nonZip, nonZipHash))
    }

    @Test
    fun parseReleaseJsonHandlesAvailableUpToDateAndErrors() {
        val validJson = """
            {
              "tag_name": "v1.0.4",
              "html_url": "https://github.com/VgamerV3/crp-optimizer-android/releases/tag/v1.0.4",
              "body": "Auto-updater release notes",
              "assets": [
                {
                  "name": "CRP-Optimizer-android.apk",
                  "browser_download_url": "https://github.com/VgamerV3/crp-optimizer-android/releases/download/v1.0.4/CRP-Optimizer-android.apk"
                },
                {
                  "name": "CRP-Optimizer-android.apk.sha256",
                  "browser_download_url": "https://github.com/VgamerV3/crp-optimizer-android/releases/download/v1.0.4/CRP-Optimizer-android.apk.sha256"
                }
              ]
            }
        """.trimIndent()

        val avail = AppUpdater.parseReleaseJson(validJson, "1.0.3")
        assertTrue(avail is UpdateCheckResult.UpdateAvailable)
        val info = (avail as UpdateCheckResult.UpdateAvailable).info
        assertEquals("v1.0.4", info.latestVersion)
        assertNotNull(info.apkDownloadUrl)

        val upToDate = AppUpdater.parseReleaseJson(validJson, "1.0.4")
        assertTrue(upToDate is UpdateCheckResult.UpToDate)

        val missingShaJson = """
            {
              "tag_name": "v1.0.4",
              "assets": [
                {
                  "name": "CRP-Optimizer-android.apk",
                  "browser_download_url": "https://github.com/VgamerV3/crp-optimizer-android/releases/download/v1.0.4/CRP-Optimizer-android.apk"
                }
              ]
            }
        """.trimIndent()
        assertTrue(AppUpdater.parseReleaseJson(missingShaJson, "1.0.3") is UpdateCheckResult.Error)

        val evilUrlJson = """
            {
              "tag_name": "v1.0.4",
              "assets": [
                {
                  "name": "CRP-Optimizer-android.apk",
                  "browser_download_url": "https://evil.example.com/CRP-Optimizer-android.apk"
                },
                {
                  "name": "CRP-Optimizer-android.apk.sha256",
                  "browser_download_url": "https://github.com/VgamerV3/crp-optimizer-android/releases/download/v1.0.4/CRP-Optimizer-android.apk.sha256"
                }
              ]
            }
        """.trimIndent()
        assertTrue(AppUpdater.parseReleaseJson(evilUrlJson, "1.0.3") is UpdateCheckResult.Error)
    }
}
