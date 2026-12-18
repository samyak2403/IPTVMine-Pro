package com.samyak.iptvminepro

import com.google.gson.JsonParser
import com.samyak.iptvminepro.update.ShizukuAppUpdater
import com.samyak.iptvminepro.update.ShizukuStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuAppUpdaterTest {

    @Test
    fun parseLatestApkRelease_prefersNewerStableOverNightly() {
        val json = """
            [
              {
                "tag_name": "nightly-20261210-5",
                "name": "Nightly Build",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/samyak2403/IPTVMine-Pro/releases/tag/nightly-20261210-5",
                "published_at": "2026-12-10T10:00:00Z",
                "assets": [
                  {
                    "name": "IPTVMinePro-nightly-20261210-5.apk",
                    "size": 25000000,
                    "browser_download_url": "https://example.com/nightly.apk"
                  }
                ]
              },
              {
                "tag_name": "v1.1.5",
                "name": "v1.1.5",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/samyak2403/IPTVMine-Pro/releases/tag/v1.1.5",
                "published_at": "2026-12-09T10:00:00Z",
                "assets": [
                  {
                    "name": "IPTVMinePro-v1.1.5.apk",
                    "size": 24000000,
                    "browser_download_url": "https://example.com/v1.1.5.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val release = ShizukuAppUpdater.parseLatestApkRelease(json, currentVersionName = "1.1.4")
        assertNotNull(release)
        assertEquals("v1.1.5", release?.tagName)
        assertEquals("https://example.com/v1.1.5.apk", release?.apkDownloadUrl)
    }

    @Test
    fun parseLatestApkRelease_fallsBackToNightlyWhenStableNotNewer() {
        val json = """
            [
              {
                "tag_name": "nightly-20261210-5",
                "name": "Nightly",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/samyak2403/IPTVMine-Pro/releases/tag/nightly-20261210-5",
                "published_at": "2026-12-10T10:00:00Z",
                "assets": [
                  {
                    "name": "IPTVMinePro-nightly-20261210-5.apk",
                    "size": 25000000,
                    "browser_download_url": "https://example.com/nightly.apk"
                  }
                ]
              },
              {
                "tag_name": "v1.1.4",
                "name": "v1.1.4",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/samyak2403/IPTVMine-Pro/releases/tag/v1.1.4",
                "published_at": "2026-12-01T10:00:00Z",
                "assets": [
                  {
                    "name": "IPTVMinePro-v1.1.4.apk",
                    "size": 23000000,
                    "browser_download_url": "https://example.com/v1.1.4.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val release = ShizukuAppUpdater.parseLatestApkRelease(json, currentVersionName = "1.1.4")
        assertNotNull(release)
        assertEquals("nightly-20261210-5", release?.tagName)
        assertTrue(release?.isPrerelease == true)
    }

    @Test
    fun parseLatestApkRelease_skipsDraftsAndNonApkReleases() {
        val json = """
            [
              {
                "tag_name": "v1.2.0-draft",
                "draft": true,
                "prerelease": false,
                "assets": [
                  { "name": "draft.apk", "size": 100, "browser_download_url": "https://example.com/draft.apk" }
                ]
              },
              {
                "tag_name": "v1.1.9",
                "draft": false,
                "prerelease": false,
                "assets": [
                  { "name": "checksums.txt", "size": 50, "browser_download_url": "https://example.com/sums.txt" }
                ]
              }
            ]
        """.trimIndent()

        assertNull(ShizukuAppUpdater.parseLatestApkRelease(json))
    }

    @Test
    fun isUpdateAvailable_comparesSemverAndNightlyTags() {
        assertTrue(ShizukuAppUpdater.isUpdateAvailable("v1.1.5", "1.1.4"))
        assertTrue(ShizukuAppUpdater.isUpdateAvailable("1.2.0", "1.1.9"))
        assertFalse(ShizukuAppUpdater.isUpdateAvailable("v1.1.4", "1.1.4"))
        assertFalse(ShizukuAppUpdater.isUpdateAvailable("v1.1.4-beta1", "1.1.4"))
        assertFalse(ShizukuAppUpdater.isUpdateAvailable("1.1.3", "1.1.4"))
        assertTrue(ShizukuAppUpdater.isUpdateAvailable("nightly-20261210-5", "1.1.4"))
    }

    @Test
    fun getShizukuStatus_returnsNotRunningOutsideAndroidRuntime() {
        assertEquals(ShizukuStatus.NOT_RUNNING, ShizukuAppUpdater.getShizukuStatus())
    }

    @Test
    fun selectBestApkAsset_matchesDeviceAbiThenUniversalAndRequiresHttps() {
        val assetsJson = """
            [
              { "name": "IPTVMinePro-1.1.5-x86_64-release.apk", "browser_download_url": "https://example.com/x86_64.apk" },
              { "name": "IPTVMinePro-1.1.5-universal-release.apk", "browser_download_url": "https://example.com/universal.apk" },
              { "name": "IPTVMinePro-1.1.5-arm64-release.apk", "browser_download_url": "https://example.com/arm64.apk" }
            ]
        """.trimIndent()
        val assets = JsonParser.parseString(assetsJson).asJsonArray

        val arm64Pick = ShizukuAppUpdater.selectBestApkAsset(assets, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("IPTVMinePro-1.1.5-arm64-release.apk", arm64Pick?.get("name")?.asString)

        val fallbackPick = ShizukuAppUpdater.selectBestApkAsset(assets, listOf("armeabi-v7a"))
        assertEquals("IPTVMinePro-1.1.5-universal-release.apk", fallbackPick?.get("name")?.asString)

        val x86FallbackPick = ShizukuAppUpdater.selectBestApkAsset(assets, listOf("x86"))
        assertEquals("IPTVMinePro-1.1.5-universal-release.apk", x86FallbackPick?.get("name")?.asString)

        val insecureJson = """
            [
              { "name": "IPTVMinePro-1.1.5-arm64-release.apk", "browser_download_url": "http://example.com/arm64.apk" }
            ]
        """.trimIndent()
        assertNull(ShizukuAppUpdater.selectBestApkAsset(JsonParser.parseString(insecureJson).asJsonArray, listOf("arm64-v8a")))
    }
}
