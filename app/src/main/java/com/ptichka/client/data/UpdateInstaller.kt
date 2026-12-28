package com.ptichka.client.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

sealed interface InstallLaunchResult {
    data object LaunchedInstaller : InstallLaunchResult
    data object NeedsInstallPermission : InstallLaunchResult
    data class Failed(val reason: String) : InstallLaunchResult
}

object UpdateInstaller {

    suspend fun downloadApk(
        context: Context,
        release: AppReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val urlString = release.apkDownloadUrl
            ?: return@withContext Result.failure(IllegalStateException("Release has no downloadable APK asset"))

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean previous cached APKs so cache stays small
        updatesDir.listFiles()?.forEach { old ->
            if (old.name.endsWith(".apk")) old.delete()
        }

        val safeName = (release.apkFileName ?: "Ptichka-${release.tagName}.apk")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val tempFile = File(updatesDir, "$safeName.part")
        val targetFile = File(updatesDir, safeName)

        try {
            var currentUrl = urlString
            var connection: HttpURLConnection? = null
            var redirects = 0

            // Follow GitHub -> objects.githubusercontent.com redirects manually to handle cross-host redirects reliably
            while (redirects < 6) {
                connection?.disconnect()
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "Ptichka-Android")
                    setRequestProperty("Accept", "application/octet-stream")
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (loc.isNullOrBlank()) {
                        return@withContext Result.failure(IllegalStateException("Empty redirect location"))
                    }
                    currentUrl = loc
                    redirects++
                } else {
                    connection = conn
                    break
                }
            }

            val finalConn = connection
                ?: return@withContext Result.failure(IllegalStateException("Too many redirects"))

            try {
                if (finalConn.responseCode !in 200..299) {
                    return@withContext Result.failure(
                        IllegalStateException("Download failed (HTTP ${finalConn.responseCode})")
                    )
                }

                val totalBytes = finalConn.contentLengthLong.takeIf { it > 0L }
                    ?: release.apkSizeBytes
                    ?: -1L

                finalConn.inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var downloaded = 0L
                        var lastEmitMs = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 100L || downloaded == totalBytes) {
                                lastEmitMs = now
                                onProgress(downloaded, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                Result.success(targetFile)
            } finally {
                finalConn.disconnect()
            }
        } catch (e: Exception) {
            tempFile.delete()
            Result.failure(e)
        }
    }

    fun launchApkInstall(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.exists()) {
            return InstallLaunchResult.Failed("Downloaded APK not found")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(settingsIntent)
                InstallLaunchResult.NeedsInstallPermission
            }.getOrElse {
                InstallLaunchResult.Failed("Please enable 'Install unknown apps' for Ptichka in system settings.")
            }
        }

        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            InstallLaunchResult.LaunchedInstaller
        }.getOrElse { e ->
            InstallLaunchResult.Failed(e.localizedMessage ?: "Could not launch package installer")
        }
    }
}
