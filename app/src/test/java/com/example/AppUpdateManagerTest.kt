package com.example

import com.example.update.AppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppUpdateManagerTest {

    @Test
    fun extractBuildCode_fromTagAndApkFallback() {
        assertEquals(12, AppUpdateManager.extractBuildCode("v3.1.0-b12", "app.apk"))
        assertEquals(7, AppUpdateManager.extractBuildCode("v3.1.0", "LDPVPN-v3.1.0-b7-signed.apk"))
        assertEquals(null, AppUpdateManager.extractBuildCode("v3.1.0", "app-release.apk"))
    }

    @Test
    fun parseBestRelease_prioritizesSignedApk_and_comparesBuildCode() {
        val json = """
            [
              {
                "tag_name": "v3.0.v3.1-b5",
                "name": "Build 5",
                "draft": false,
                "html_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/tag/v3.0.v3.1-b5",
                "assets": [
                  {
                    "name": "LDPVPN-debug.apk",
                    "browser_download_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v3.0.v3.1-b5/LDPVPN-debug.apk",
                    "size": 1000
                  },
                  {
                    "name": "LDPVPN-v3.0.v3.1-b5-signed.apk",
                    "browser_download_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v3.0.v3.1-b5/LDPVPN-v3.0.v3.1-b5-signed.apk",
                    "size": 2000
                  }
                ]
              },
              {
                "tag_name": "v3.0.v3.1-b4",
                "draft": false,
                "assets": [
                  {
                    "name": "LDPVPN-b4-signed.apk",
                    "browser_download_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v3.0.v3.1-b4/LDPVPN-b4-signed.apk",
                    "size": 1500
                  }
                ]
              }
            ]
        """.trimIndent()

        val best = AppUpdateManager.parseBestReleaseFromJsonArray(json)
        assertNotNull(best)
        assertEquals("LDPVPN-v3.0.v3.1-b5-signed.apk", best!!.apkName)
        assertEquals(5, best.buildCode)
        assertTrue(AppUpdateManager.isReleaseNewer(best, currentVersionCode = 4, currentVersionName = "3.0.v3.1"))
        assertFalse(AppUpdateManager.isReleaseNewer(best, currentVersionCode = 5, currentVersionName = "3.0.v3.1"))
    }
}
