package com.ptichka.client.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

sealed interface InstallLaunchResult {
    data object CommittedSession : InstallLaunchResult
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

    /**
     * Installs [apkFile] smoothly via Android's PackageInstaller Session API.
     *
     * On Android 12+ (API 31+), requests USER_ACTION_NOT_REQUIRED so once Ptichka is the
     * installer of record (after the first self-update), future updates install in-place
     * without repeated confirmation dialogs and automatically relaunch via MY_PACKAGE_REPLACED.
     */
    suspend fun installViaPackageSession(
        context: Context,
        apkFile: File
    ): InstallLaunchResult = withContext(Dispatchers.IO) {
        if (!apkFile.exists()) {
            return@withContext InstallLaunchResult.Failed("Downloaded APK not found")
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
            return@withContext runCatching {
                context.startActivity(settingsIntent)
                InstallLaunchResult.NeedsInstallPermission
            }.getOrElse {
                InstallLaunchResult.Failed("Please enable 'Install unknown apps' for Ptichka in system settings.")
            }
        }

        val sessionResult = runCatching {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL
            ).apply {
                setAppPackageName(context.packageName)
                setSize(apkFile.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    setRequestUpdateOwnership(true)
                }
            }

            val sessionId = installer.createSession(params)
            var session: PackageInstaller.Session? = null
            try {
                session = installer.openSession(sessionId)
                session.openWrite("ptichka_update.apk", 0, apkFile.length()).use { out ->
                    FileInputStream(apkFile).use { input ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                    }
                    session.fsync(out)
                }

                val callbackIntent = Intent(context, UpdateInstallReceiver::class.java).apply {
                    action = UpdateInstallReceiver.ACTION_INSTALL_SESSION_RESULT
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callbackIntent,
                    flags
                )
                session.commit(pendingIntent.intentSender)
                InstallLaunchResult.CommittedSession
            } catch (t: Throwable) {
                runCatching { session?.abandon() }
                throw t
            } finally {
                runCatching { session?.close() }
            }
        }

        if (sessionResult.isSuccess) {
            return@withContext sessionResult.getOrThrow()
        }

        // Graceful fallback to FileProvider ACTION_VIEW only if OEM PackageInstaller rejects session
        return@withContext runCatching {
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
            InstallLaunchResult.CommittedSession
        }.getOrElse { e ->
            InstallLaunchResult.Failed(e.localizedMessage ?: "Could not launch update installer")
        }
    }
}
