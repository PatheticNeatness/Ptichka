package com.ptichka.client.data

import androidx.compose.runtime.Immutable
import com.ptichka.client.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.net.HttpURLConnection
import java.net.URL

@Immutable
data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val changelog: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long?,
    val publishedAt: String
)

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(
        val currentVersion: String,
        val latestVersion: String,
        val releaseUrl: String
    ) : UpdateCheckState

    data class UpdateAvailable(
        val currentVersion: String,
        val release: AppReleaseInfo
    ) : UpdateCheckState

    data class Downloading(
        val release: AppReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateCheckState {
        val progress: Float?
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else null
    }

    data class Installing(
        val release: AppReleaseInfo
    ) : UpdateCheckState

    data class ReadyToInstall(
        val release: AppReleaseInfo,
        val apkPath: String,
        val needsPermissionHint: Boolean = false
    ) : UpdateCheckState

    data class Error(val message: String) : UpdateCheckState
}

object UpdateChecker {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun checkForUpdates(
        currentVersion: String = BuildConfig.VERSION_NAME,
        apiUrl: String = BuildConfig.GITHUB_RELEASES_API_URL
    ): UpdateCheckState = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Ptichka-Android/$currentVersion")
            }

            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return@withContext UpdateCheckState.UpToDate(
                    currentVersion = currentVersion,
                    latestVersion = currentVersion,
                    releaseUrl = BuildConfig.GITHUB_REPO_URL + "/releases"
                )
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckState.Error("GitHub returned HTTP $code")
            }

            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val release = parseLatestReleaseJson(body)
                ?: return@withContext UpdateCheckState.Error("Invalid release response from GitHub")

            if (isNewerVersion(release.tagName, currentVersion)) {
                UpdateCheckState.UpdateAvailable(
                    currentVersion = currentVersion,
                    release = release
                )
            } else {
                UpdateCheckState.UpToDate(
                    currentVersion = currentVersion,
                    latestVersion = release.versionName,
                    releaseUrl = release.htmlUrl
                )
            }
        } catch (e: Exception) {
            UpdateCheckState.Error(e.localizedMessage ?: "Network error while checking updates")
        } finally {
            connection?.disconnect()
        }
    }

    fun parseLatestReleaseJson(rawJson: String): AppReleaseInfo? {
        val obj = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull()
            ?: return null

        val tagName = obj.str("tag_name")?.trim().orEmpty()
        if (tagName.isBlank()) return null

        val versionName = tagName.removePrefix("v").removePrefix("V")
        val title = obj.str("name").orEmpty().ifBlank { "Ptichka $tagName" }
        val changelog = obj.str("body").orEmpty().trim()
        val htmlUrl = obj.str("html_url").orEmpty().ifBlank { "${BuildConfig.GITHUB_REPO_URL}/releases" }
        val publishedAt = obj.str("published_at").orEmpty()

        val assets = obj["assets"] as? JsonArray ?: JsonArray(emptyList())
        val apkAssets = assets.mapNotNull { it as? JsonObject }.filter {
            it.str("name").orEmpty().endsWith(".apk", ignoreCase = true)
        }

        // Prefer a release APK over a debug APK if both are attached
        val preferredApk = apkAssets.firstOrNull {
            val n = it.str("name").orEmpty().lowercase()
            n.contains("release") && !n.contains("unsigned")
        } ?: apkAssets.firstOrNull {
            !it.str("name").orEmpty().lowercase().contains("debug")
        } ?: apkAssets.firstOrNull()

        return AppReleaseInfo(
            tagName = tagName,
            versionName = versionName,
            title = title,
            changelog = changelog,
            htmlUrl = htmlUrl,
            apkDownloadUrl = preferredApk?.str("browser_download_url"),
            apkFileName = preferredApk?.str("name"),
            apkSizeBytes = preferredApk?.long("size"),
            publishedAt = publishedAt
        )
    }

    /**
     * Returns true if [latestTag] represents a strictly newer semantic version than [currentVersion].
     */
    fun isNewerVersion(latestTag: String, currentVersion: String): Boolean {
        val latest = parseVersionParts(latestTag)
        val current = parseVersionParts(currentVersion)
        val maxLen = maxOf(latest.numbers.size, current.numbers.size)
        for (i in 0 until maxLen) {
            val l = latest.numbers.getOrElse(i) { 0 }
            val c = current.numbers.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        // Same numeric parts: stable release is newer than a pre-release (e.g., 1.0.0 > 1.0.0-beta1)
        if (latest.preRelease == null && current.preRelease != null) return true
        if (latest.preRelease != null && current.preRelease == null) return false
        if (latest.preRelease != null && current.preRelease != null) {
            return latest.preRelease > current.preRelease
        }
        return false
    }

    private data class VersionParts(
        val numbers: List<Int>,
        val preRelease: String?
    )

    private fun parseVersionParts(raw: String): VersionParts {
        val trimmed = raw.trim().removePrefix("v").removePrefix("V")
        val split = trimmed.split("-", limit = 2)
        val nums = split[0]
            .split(".")
            .map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        val pre = split.getOrNull(1)?.takeIf { it.isNotBlank() }
        return VersionParts(numbers = nums, preRelease = pre)
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
}
