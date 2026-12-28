package com.ptichka.client.data

import androidx.compose.runtime.Immutable
import com.ptichka.client.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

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

data class UpdateCheckResult(
    val state: UpdateCheckState,
    val recentReleases: List<AppReleaseInfo> = emptyList()
)

object UpdateChecker {
    private const val RECENT_RELEASES_LIMIT = 5

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private fun releasesListApiUrl(perPage: Int = 8): String =
        "https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases?per_page=$perPage"

    suspend fun checkForUpdates(
        currentVersion: String = BuildConfig.VERSION_NAME,
        apiUrl: String = releasesListApiUrl()
    ): UpdateCheckState = checkForUpdatesWithHistory(
        currentVersion = currentVersion,
        apiUrl = apiUrl
    ).state

    suspend fun checkForUpdatesWithHistory(
        currentVersion: String = BuildConfig.VERSION_NAME,
        limit: Int = RECENT_RELEASES_LIMIT,
        apiUrl: String = releasesListApiUrl()
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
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
                return@withContext UpdateCheckResult(
                    state = UpdateCheckState.UpToDate(
                        currentVersion = currentVersion,
                        latestVersion = currentVersion,
                        releaseUrl = BuildConfig.GITHUB_REPO_URL + "/releases"
                    )
                )
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckResult(
                    state = UpdateCheckState.Error("GitHub returned HTTP $code")
                )
            }

            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val recentReleases = parseReleasesListJson(body, limit = limit)
            val latest = recentReleases.firstOrNull()
                ?: return@withContext UpdateCheckResult(
                    state = UpdateCheckState.UpToDate(
                        currentVersion = currentVersion,
                        latestVersion = currentVersion,
                        releaseUrl = BuildConfig.GITHUB_REPO_URL + "/releases"
                    )
                )

            val state = if (isNewerVersion(latest.tagName, currentVersion)) {
                UpdateCheckState.UpdateAvailable(
                    currentVersion = currentVersion,
                    release = latest
                )
            } else {
                UpdateCheckState.UpToDate(
                    currentVersion = currentVersion,
                    latestVersion = latest.versionName,
                    releaseUrl = latest.htmlUrl
                )
            }
            UpdateCheckResult(state = state, recentReleases = recentReleases)
        } catch (e: Exception) {
            UpdateCheckResult(
                state = UpdateCheckState.Error(e.localizedMessage ?: "Network error while checking updates")
            )
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun fetchRecentReleases(
        limit: Int = RECENT_RELEASES_LIMIT,
        currentVersion: String = BuildConfig.VERSION_NAME,
        apiUrl: String = releasesListApiUrl()
    ): Result<List<AppReleaseInfo>> = withContext(Dispatchers.IO) {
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
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("GitHub returned HTTP $code"))
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            Result.success(parseReleasesListJson(body, limit = limit))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    fun parseReleasesListJson(rawJson: String, limit: Int = RECENT_RELEASES_LIMIT): List<AppReleaseInfo> {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return emptyList()
        return when (root) {
            is JsonArray -> root.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                if (obj.bool("draft") == true) return@mapNotNull null
                parseReleaseObject(obj)
            }.take(limit)

            is JsonObject -> listOfNotNull(parseReleaseObject(root)).take(limit)
            else -> emptyList()
        }
    }

    fun parseLatestReleaseJson(rawJson: String): AppReleaseInfo? {
        val obj = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull()
            ?: return null
        return parseReleaseObject(obj)
    }

    private fun parseReleaseObject(obj: JsonObject): AppReleaseInfo? {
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
     * Converts raw GitHub release markdown notes into clean, readable lines for the in-app changelog.
     */
    fun formatChangelogLines(rawChangelog: String): List<String> {
        if (rawChangelog.isBlank()) return emptyList()
        val formatted = rawChangelog
            .replace("\r\n", "\n")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filterNot { line ->
                // Skip redundant top-level "What's New in Ptichka vX.Y.Z" headings
                line.startsWith("#") && (
                    line.contains("what's new", ignoreCase = true) ||
                        line.contains("ptichka", ignoreCase = true)
                    )
            }
            .map { line ->
                val isBullet = line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ")
                val withoutPrefix = when {
                    line.startsWith("### ") -> line.removePrefix("### ").trim()
                    line.startsWith("## ") -> line.removePrefix("## ").trim()
                    line.startsWith("# ") -> line.removePrefix("# ").trim()
                    line.startsWith("- ") -> line.removePrefix("- ").trim()
                    line.startsWith("* ") -> line.removePrefix("* ").trim()
                    line.startsWith("• ") -> line.removePrefix("• ").trim()
                    else -> line
                }
                val cleaned = withoutPrefix
                    .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
                    .replace(Regex("__([^_]+)__"), "$1")
                    .replace(Regex("`([^`]+)`"), "$1")
                    .replace(Regex("\\*([^*]+)\\*"), "$1")
                    .trim()
                if (isBullet && cleaned.isNotEmpty()) "• $cleaned" else cleaned
            }
            .filter { it.isNotBlank() }
            .toList()
        return formatted.ifEmpty {
            listOf(rawChangelog.trim().removePrefix("###").removePrefix("##").removePrefix("#").trim())
                .filter { it.isNotBlank() }
        }
    }

    fun formatReleaseDate(isoDate: String): String {
        if (isoDate.isBlank()) return ""
        return runCatching {
            val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed: Date = parser.parse(isoDate) ?: return ""
            SimpleDateFormat("MMM d, yyyy", Locale.ENGLISH).format(parsed)
        }.getOrElse { "" }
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
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
}
