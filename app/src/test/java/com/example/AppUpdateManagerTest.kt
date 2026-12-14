package com.example

import com.example.update.AppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    @Test
    fun normalizeRepoSlug_acceptsSlugAndGithubUrls_rejectsInvalid() {
        assertEquals(
            "phucluong132-blip/b-o-m-t",
            AppUpdateManager.normalizeRepoSlug("phucluong132-blip/b-o-m-t")
        )
        assertEquals(
            "phucluong132-blip/b-o-m-t",
            AppUpdateManager.normalizeRepoSlug("  https://github.com/phucluong132-blip/b-o-m-t/  ")
        )
        assertEquals(
            "phucluong132-blip/b-o-m-t",
            AppUpdateManager.normalizeRepoSlug("github.com/phucluong132-blip/b-o-m-t.git")
        )
        assertNull(AppUpdateManager.normalizeRepoSlug(""))
        assertNull(AppUpdateManager.normalizeRepoSlug("only-owner"))
        assertNull(AppUpdateManager.normalizeRepoSlug("owner/repo/extra"))
    }

    @Test
    fun isNewerVersion_comparesNumericSegmentsAccurately() {
        assertTrue(AppUpdateManager.isNewerVersion("v1.0.2", "1.0"))
        assertTrue(AppUpdateManager.isNewerVersion("v1.0.12", "1.0.2"))
        assertTrue(AppUpdateManager.isNewerVersion("2.0.0", "1.9.99"))
        assertFalse(AppUpdateManager.isNewerVersion("v1.0.2", "1.0.2"))
        assertFalse(AppUpdateManager.isNewerVersion("v1.0.1", "1.0.2"))
        assertFalse(AppUpdateManager.isNewerVersion("1.0.0", "1.0"))
    }

    @Test
    fun parseReleaseJson_extractsFirstHttpsApkAssetAndIgnoresDrafts() {
        val validJson = """
            {
              "tag_name": "v1.0.14",
              "name": "AegisGuard v1.0.14",
              "body": "- Auto IP rotation polish",
              "draft": false,
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v1.0.14/checksums.txt",
                  "size": 128
                },
                {
                  "name": "app-debug.apk",
                  "browser_download_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v1.0.14/app-debug.apk",
                  "size": 24500000
                }
              ]
            }
        """.trimIndent()

        val info = AppUpdateManager.parseReleaseJson(validJson)
        assertNotNull(info)
        assertEquals("v1.0.14", info!!.tagName)
        assertEquals("1.0.14", info.versionName)
        assertEquals("app-debug.apk", info.apkName)
        assertEquals(
            "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v1.0.14/app-debug.apk",
            info.apkDownloadUrl
        )
        assertEquals(24500000L, info.apkSizeBytes)

        val draftJson = """
            {
              "tag_name": "v1.0.15",
              "draft": true,
              "assets": [
                {
                  "name": "app-debug.apk",
                  "browser_download_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v1.0.15/app-debug.apk",
                  "size": 100
                }
              ]
            }
        """.trimIndent()
        assertNull(AppUpdateManager.parseReleaseJson(draftJson))
    }

    @Test
    fun parseReleasesListJson_picksHighestVersionWithApkAndSkipsDraftsOrEmpty() {
        val listJson = """
            [
              {
                "tag_name": "v1.0.20",
                "draft": true,
                "assets": [
                  {
                    "name": "app-debug.apk",
                    "browser_download_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v1.0.20/app-debug.apk",
                    "size": 100
                  }
                ]
              },
              {
                "tag_name": "v1.0.19",
                "draft": false,
                "prerelease": true,
                "assets": []
              },
              {
                "tag_name": "v1.0.18",
                "draft": false,
                "prerelease": true,
                "assets": [
                  {
                    "name": "app-debug.apk",
                    "browser_download_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v1.0.18/app-debug.apk",
                    "size": 12345678
                  }
                ]
              }
            ]
        """.trimIndent()

        val parsed = AppUpdateManager.parseReleasesListJson(listJson)
        assertTrue(parsed.hadNonDraftRelease)
        val best = parsed.bestRelease ?: error("Expected release")
        assertEquals("v1.0.18", best.tagName)
        assertEquals("1.0.18", best.versionName)
    }
}
