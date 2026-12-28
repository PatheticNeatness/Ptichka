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

    @Test
    fun parsesLastFiveNonDraftReleasesAndFormatsChangelog() {
        val releasesJson = """
            [
              { "tag_name": "v1.0.9-draft", "draft": true, "body": "WIP" },
              { "tag_name": "v1.0.8", "name": "Ptichka v1.0.8", "published_at": "2026-12-28T13:55:00Z", "body": "## What's New in Ptichka v1.0.8\n- **Changelog:** Last 5 versions\n- Fixed `Open X Web` button" },
              { "tag_name": "v1.0.7", "name": "Ptichka v1.0.7", "published_at": "2026-12-28T06:47:44Z", "body": "- Fixed repost 404" },
              { "tag_name": "v1.0.6", "name": "Ptichka v1.0.6", "published_at": "2026-12-27T18:00:00Z", "body": "- Share copy link" },
              { "tag_name": "v1.0.5", "name": "Ptichka v1.0.5", "published_at": "2026-12-26T18:00:00Z", "body": "- Retweet fix" },
              { "tag_name": "v1.0.4", "name": "Ptichka v1.0.4", "published_at": "2026-12-25T18:00:00Z", "body": "- Profiles & translation" },
              { "tag_name": "v1.0.3", "name": "Ptichka v1.0.3", "published_at": "2026-12-24T18:00:00Z", "body": "- Older release" }
            ]
        """.trimIndent()

        val releases = UpdateChecker.parseReleasesListJson(releasesJson, limit = 5)
        assertEquals(5, releases.size)
        assertEquals(listOf("v1.0.8", "v1.0.7", "v1.0.6", "v1.0.5", "v1.0.4"), releases.map { it.tagName })

        val lines = UpdateChecker.formatChangelogLines(releases.first().changelog)
        assertEquals(
            listOf("• Changelog: Last 5 versions", "• Fixed Open X Web button"),
            lines
        )
        assertEquals("Dec 28, 2026", UpdateChecker.formatReleaseDate(releases.first().publishedAt))
    }
}
