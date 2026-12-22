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
    fun releaseBuildCode_detectsTagOrApkBuildAndComparesWithInstalledVersionCode() {
        assertEquals(48, AppUpdateManager.parseBuildCode("v3.0.v3.1-b48"))
        assertEquals(
            48,
            AppUpdateManager.parseBuildCode(
                "release-without-build-tag",
                "LDP-VPN-v3.0.v3.1-b48-signed.apk"
            )
        )

        val release = AppUpdateManager.parseReleaseJson(
            """
            {
              "tag_name": "v3.0.v3.1-b48",
              "draft": false,
              "assets": [
                {
                  "name": "app-debug.apk",
                  "browser_download_url": "https://github.com/example/repo/releases/download/v3.0.v3.1-b48/app-debug.apk",
                  "size": 100
                },
                {
                  "name": "LDP-VPN-v3.0.v3.1-b48-signed.apk",
                  "browser_download_url": "https://github.com/example/repo/releases/download/v3.0.v3.1-b48/LDP-VPN-v3.0.v3.1-b48-signed.apk",
                  "size": 200
                }
              ]
            }
            """.trimIndent()
        )!!

        assertEquals("LDP-VPN-v3.0.v3.1-b48-signed.apk", release.apkName)
        assertEquals(48, release.versionCode)
        assertTrue(AppUpdateManager.isNewerRelease(release, "3.0.v3.1", 47))
        assertFalse(AppUpdateManager.isNewerRelease(release, "3.0.v3.1", 48))
        assertTrue(
            AppUpdateManager.isNewerRelease(
                release.copy(tagName = "v3.0.v3.1", versionCode = null),
                "3.0.v3.1",
                47
            )
        )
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

    @Test
    fun parseReleasesListJson_sortsAllPublishedReleasesNewestToOldestForRollback() {
        val listJson = """
            [
              {
                "tag_name": "v1.0.8",
                "published_at": "2026-12-15T11:30:02Z",
                "draft": false,
                "assets": [
                  {
                    "name": "app-debug.apk",
                    "browser_download_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v1.0.8/app-debug.apk",
                    "size": 95000000
                  }
                ]
              },
              {
                "tag_name": "v1.0.10",
                "published_at": "2026-12-15T12:16:49Z",
                "draft": false,
                "assets": [
                  {
                    "name": "app-debug.apk",
                    "browser_download_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v1.0.10/app-debug.apk",
                    "size": 95937886
                  }
                ]
              },
              {
                "tag_name": "v1.0.9",
                "published_at": "2026-12-15T11:59:01Z",
                "draft": false,
                "assets": [
                  {
                    "name": "app-debug.apk",
                    "browser_download_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v1.0.9/app-debug.apk",
                    "size": 95500000
                  }
                ]
              }
            ]
        """.trimIndent()

        val parsed = AppUpdateManager.parseReleasesListJson(listJson)
        assertEquals(listOf("v1.0.10", "v1.0.9", "v1.0.8"), parsed.releases.map { it.tagName })
        assertEquals("2026-12-15T11:30:02Z", parsed.releases.last().publishedAt)
        assertTrue(AppUpdateManager.isNewerVersion("v1.0.10", "1.0.8"))
        assertTrue(AppUpdateManager.compareVersions("1.0.7", "1.0.8") < 0)
    }

    @Test
    fun parseReleasesListJson_ordersSameVersionNameByBuildCode() {
        val listJson = """
            [
              {
                "tag_name": "v3.0.v3.1-b47",
                "draft": false,
                "assets": [{
                  "name": "LDP-VPN-v3.0.v3.1-b47-signed.apk",
                  "browser_download_url": "https://github.com/example/repo/releases/download/v3.0.v3.1-b47/LDP-VPN-v3.0.v3.1-b47-signed.apk"
                }]
              },
              {
                "tag_name": "v3.0.v3.1-b48",
                "draft": false,
                "assets": [{
                  "name": "LDP-VPN-v3.0.v3.1-b48-signed.apk",
                  "browser_download_url": "https://github.com/example/repo/releases/download/v3.0.v3.1-b48/LDP-VPN-v3.0.v3.1-b48-signed.apk"
                }]
              }
            ]
        """.trimIndent()

        val parsed = AppUpdateManager.parseReleasesListJson(listJson)
        assertEquals(listOf("v3.0.v3.1-b48", "v3.0.v3.1-b47"), parsed.releases.map { it.tagName })
    }

    @Test
    fun parseReleasesAtomEntriesAndExpandedAssets_parsesFallbackWithoutApi() {
        val atom = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <updated>2026-12-15T12:16:49Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/phucluong132-blip/b-o-m-t/releases/tag/v1.0.10"/>
                <title>AegisGuard v1.0.10</title>
              </entry>
              <entry>
                <updated>2026-12-15T11:30:02Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/phucluong132-blip/b-o-m-t/releases/tag/v1.0.8"/>
                <title>AegisGuard v1.0.8</title>
              </entry>
            </feed>
        """.trimIndent()

        val entries = AppUpdateManager.parseReleasesAtomEntries(atom)
        assertEquals(2, entries.size)
        assertEquals("v1.0.10", entries[0].tagName)
        assertEquals("AegisGuard v1.0.10", entries[0].title)
        assertEquals("v1.0.8", entries[1].tagName)

        val expandedHtml = """
            <li>
              <a href="/phucluong132-blip/b-o-m-t/releases/download/v1.0.10/app-debug.apk" rel="nofollow">app-debug.apk</a>
              <span>90.0 MB</span>
              <a href="/phucluong132-blip/b-o-m-t/releases/download/v1.0.10/LDP-VPN-v1.0.10-b48-signed.apk" rel="nofollow">signed APK</a>
              <span>91.5 MB</span>
            </li>
        """.trimIndent()
        val match = AppUpdateManager.parseExpandedAssetsApk(
            html = expandedHtml,
            repoSlug = "phucluong132-blip/b-o-m-t",
            tagName = "v1.0.10"
        )
        assertNotNull(match)
        assertEquals("LDP-VPN-v1.0.10-b48-signed.apk", match!!.apkName)
        assertEquals(
            "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v1.0.10/LDP-VPN-v1.0.10-b48-signed.apk",
            match.apkDownloadUrl
        )
        assertTrue(match.estimatedSizeBytes > 90L * 1024L * 1024L)
    }

    @Test
    fun sanitizeErrorReason_hidesRepositorySlugAndUrls_andBuildsVersionedApkName() {
        val raw = "Failed to connect to https://api.github.com/repos/phucluong132-blip/b-o-m-t/releases"
        val sanitized = AppUpdateManager.sanitizeErrorReason(raw)
        assertFalse(sanitized.contains("phucluong132-blip", ignoreCase = true))
        assertFalse(sanitized.contains("b-o-m-t", ignoreCase = true))
        assertFalse(sanitized.contains("https://"))

        val release = AppUpdateManager.parseReleaseJson(
            """
            {
              "tag_name": "v1.0.8",
              "draft": false,
              "assets": [
                {
                  "name": "app-debug.apk",
                  "browser_download_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v1.0.8/app-debug.apk",
                  "size": 100
                }
              ]
            }
            """.trimIndent()
        )!!
        assertEquals("LDPVPN-v1.0.8.apk", AppUpdateManager.buildVersionedApkName(release))
    }

    @Test
    fun releaseNotesFormatter_stripsMarkdownAndExtractsClickableLinks() {
        val raw = """
            ### What's Changed
            - **Game HUD**: Compact pill bar with `FPS`, Temp, RAM, Ping, Battery
            * See [Release Notes](https://github.com/phucluong132-blip/b-o-m-t/releases/tag/v1.0.10)
            **Full Changelog**: https://github.com/phucluong132-blip/b-o-m-t/compare/v1.0.9...v1.0.10
        """.trimIndent()

        val formatted = com.example.update.ReleaseNotesFormatter.format(raw)
        assertFalse(formatted.cleanText.contains("###"))
        assertFalse(formatted.cleanText.contains("**"))
        assertFalse(formatted.cleanText.contains("`"))
        assertFalse(formatted.cleanText.contains("https://"))
        assertTrue(formatted.cleanText.contains("• Game HUD: Compact pill bar with FPS, Temp, RAM, Ping, Battery"))
        assertTrue(formatted.cleanText.contains("What's Changed"))

        assertEquals(2, formatted.links.size)
        val compareLink = formatted.links.first { it.isFullChangelog }
        assertEquals("v1.0.9 → v1.0.10", compareLink.label)
        assertEquals(
            "https://github.com/phucluong132-blip/b-o-m-t/compare/v1.0.9...v1.0.10",
            compareLink.url
        )
    }

    @Test
    fun resolveBrowserDownloadUrl_prefersHttpsAssetAndFallsBackToReleaseTag() {
        val httpsRelease = com.example.update.AppReleaseInfo(
            tagName = "v1.0.14",
            versionName = "1.0.14",
            releaseName = "v1.0.14",
            releaseNotes = "",
            apkName = "app-release.apk",
            apkDownloadUrl = "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v1.0.14/app-release.apk",
            apkSizeBytes = 1024L
        )
        assertEquals(
            "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v1.0.14/app-release.apk",
            AppUpdateManager.resolveBrowserDownloadUrl(httpsRelease)
        )

        val insecureUrlRelease = httpsRelease.copy(apkDownloadUrl = "http://example.com/app.apk")
        assertEquals(
            "https://github.com/phucluong132-blip/b-o-m-t/releases/tag/v1.0.14",
            AppUpdateManager.resolveBrowserDownloadUrl(insecureUrlRelease)
        )

        val emptyRelease = httpsRelease.copy(tagName = "", apkDownloadUrl = "")
        assertNull(AppUpdateManager.resolveBrowserDownloadUrl(emptyRelease))
    }

    @Test
    fun canEnqueueDirectApkDownload_validatesHttpsApkUrlsOnly() {
        val base = com.example.update.AppReleaseInfo(
            tagName = "v1.0.15",
            versionName = "1.0.15",
            releaseName = "v1.0.15",
            releaseNotes = "",
            apkName = "LDPVPN-v1.0.15.apk",
            apkDownloadUrl = "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v1.0.15/app-release.apk",
            apkSizeBytes = 2048L
        )
        assertTrue(AppUpdateManager.canEnqueueDirectApkDownload(base))
        assertTrue(
            AppUpdateManager.canEnqueueDirectApkDownload(
                base.copy(apkDownloadUrl = "https://objects.githubusercontent.com/file.apk?token=abc")
            )
        )
        assertFalse(
            AppUpdateManager.canEnqueueDirectApkDownload(
                base.copy(apkDownloadUrl = "http://github.com/a/b/releases/download/v1/app.apk")
            )
        )
        assertFalse(
            AppUpdateManager.canEnqueueDirectApkDownload(
                base.copy(apkDownloadUrl = "https://github.com/phucluong132-blip/b-o-m-t/releases/tag/v1.0.15")
            )
        )
        assertFalse(AppUpdateManager.canEnqueueDirectApkDownload(base.copy(apkDownloadUrl = "")))
    }

    @Test
    fun computeDownloadPercent_handlesEdgeCasesSafely() {
        assertEquals(0, AppUpdateManager.computeDownloadPercent(0L, 100L))
        assertEquals(0, AppUpdateManager.computeDownloadPercent(50L, 0L))
        assertEquals(0, AppUpdateManager.computeDownloadPercent(50L, -1L))
        assertEquals(50, AppUpdateManager.computeDownloadPercent(500L, 1000L))
        assertEquals(100, AppUpdateManager.computeDownloadPercent(1200L, 1000L))
    }

    @Test
    fun shouldNotifyForRelease_deduplicatesMatchingTagsAndVersions() {
        assertTrue(com.example.update.UpdateCheckWorker.shouldNotifyForRelease("v1.0.15", "1.0.15", ""))
        assertFalse(com.example.update.UpdateCheckWorker.shouldNotifyForRelease("v1.0.15", "1.0.15", "v1.0.15"))
        assertFalse(com.example.update.UpdateCheckWorker.shouldNotifyForRelease("v1.0.15", "1.0.15", "1.0.15"))
        assertFalse(com.example.update.UpdateCheckWorker.shouldNotifyForRelease("V1.0.15", "1.0.15", "v1.0.15"))
        assertTrue(com.example.update.UpdateCheckWorker.shouldNotifyForRelease("v1.0.16", "1.0.16", "v1.0.15"))
        assertFalse(com.example.update.UpdateCheckWorker.shouldNotifyForRelease("", "", "v1.0.15"))
    }
}
