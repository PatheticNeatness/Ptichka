package com.ptichka.client

import com.ptichka.client.data.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun comparesSemanticVersionsAccurately() {
        assertTrue(UpdateChecker.isNewerVersion("v1.0.1", "1.0.0"))
        assertTrue(UpdateChecker.isNewerVersion("1.1.0", "1.0.9"))
        assertTrue(UpdateChecker.isNewerVersion("v2.0.0", "1.9.9"))
        assertTrue(UpdateChecker.isNewerVersion("v1.0.0", "1.0.0-beta1"))
        assertFalse(UpdateChecker.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(UpdateChecker.isNewerVersion("v0.9.5", "1.0.0"))
        assertFalse(UpdateChecker.isNewerVersion("v1.0.0-rc1", "1.0.0"))
    }

    @Test
    fun parsesGitHubReleaseAndPrefersReleaseApk() {
        val sampleJson = """
            {
              "tag_name": "v1.1.0",
              "name": "Ptichka v1.1.0",
              "body": "- Faster timeline sync\n- Smoother video playback",
              "html_url": "https://github.com/PatheticNeatness/Ptichka/releases/tag/v1.1.0",
              "published_at": "2026-12-28T12:00:00Z",
              "assets": [
                {
                  "name": "Ptichka-v1.1.0-debug.apk",
                  "size": 24000000,
                  "browser_download_url": "https://github.com/PatheticNeatness/Ptichka/releases/download/v1.1.0/Ptichka-v1.1.0-debug.apk"
                },
                {
                  "name": "Ptichka-v1.1.0-release.apk",
                  "size": 18500000,
                  "browser_download_url": "https://github.com/PatheticNeatness/Ptichka/releases/download/v1.1.0/Ptichka-v1.1.0-release.apk"
                }
              ]
            }
        """.trimIndent()

        val release = UpdateChecker.parseLatestReleaseJson(sampleJson)
        assertNotNull(release)
        assertEquals("v1.1.0", release!!.tagName)
        assertEquals("1.1.0", release.versionName)
        assertEquals("Ptichka-v1.1.0-release.apk", release.apkFileName)
        assertEquals(
            "https://github.com/PatheticNeatness/Ptichka/releases/download/v1.1.0/Ptichka-v1.1.0-release.apk",
            release.apkDownloadUrl
        )
        assertEquals(18500000L, release.apkSizeBytes)
    }
}
