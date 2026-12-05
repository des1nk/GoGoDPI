package com.gogodpi.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class GitHubReleaseInfo(
    val tagName: String,
    val normalizedVersion: String,
    val title: String,
    val releaseNotes: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val htmlUrl: String
)

sealed class UpdateCheckResult {
    data class UpToDate(val currentVersion: String, val latestVersion: String) : UpdateCheckResult()
    data class UpdateAvailable(val currentVersion: String, val release: GitHubReleaseInfo) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

/**
 * Strictly on-demand GitHub Releases updater for GoGoDPI.
 * Never polls or runs in the background — only executes when the user explicitly clicks
 * "Проверить наличие обновлений" in Settings.
 */
object AppUpdateManager {

    const val GITHUB_OWNER = "des1nk"
    const val GITHUB_REPO = "GoGoDPI"
    const val LATEST_RELEASE_API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"

    fun getCurrentVersionName(context: Context): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
                ?.trim()
                ?.removePrefix("v")
                ?.removePrefix("V")
                ?: "0.0.0"
        } catch (_: Exception) {
            "0.0.0"
        }
    }

    fun normalizeVersion(raw: String): String {
        return raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .trim()
    }

    /**
     * Compares two semantic version strings (e.g. "2.4.10" vs "2.4.4").
     * Returns > 0 if [remote] is newer than [current], 0 if equal, < 0 if older.
     */
    fun compareVersions(remote: String, current: String): Int {
        val rParts = normalizeVersion(remote).split('.').map { it.toIntOrNull() ?: 0 }
        val cParts = normalizeVersion(current).split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val cv = cParts.getOrElse(i) { 0 }
            if (rv != cv) return rv.compareTo(cv)
        }
        return 0
    }

    fun parseReleaseJson(jsonText: String): GitHubReleaseInfo? {
        val obj = JSONObject(jsonText)
        val tagName = obj.optString("tag_name", "").trim()
        if (tagName.isBlank()) return null

        val normalized = normalizeVersion(tagName)
        val title = obj.optString("name", "").trim().ifBlank { "GoGoDPI $tagName" }
        val notes = obj.optString("body", "").trim()
        val htmlUrl = obj.optString("html_url", "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases")

        val assets = obj.optJSONArray("assets")
        var preferredApk: Triple<String, String, Long>? = null
        var fallbackApk: Triple<String, String, Long>? = null

        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "").trim()
                val downloadUrl = asset.optString("browser_download_url", "").trim()
                val size = asset.optLong("size", 0L)
                if (name.endsWith(".apk", ignoreCase = true) && downloadUrl.startsWith("https://")) {
                    if (name.equals("GoGoDPI.apk", ignoreCase = true)) {
                        preferredApk = Triple(name, downloadUrl, size)
                        break
                    } else if (fallbackApk == null) {
                        fallbackApk = Triple(name, downloadUrl, size)
                    }
                }
            }
        }

        val chosen = preferredApk ?: fallbackApk ?: return null
        return GitHubReleaseInfo(
            tagName = tagName,
            normalizedVersion = normalized,
            title = title,
            releaseNotes = notes,
            apkName = chosen.first,
            apkDownloadUrl = chosen.second,
            apkSizeBytes = chosen.third,
            htmlUrl = htmlUrl
        )
    }

    suspend fun checkForUpdates(
        context: Context,
        apiUrl: String = LATEST_RELEASE_API_URL
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val currentVersion = getCurrentVersionName(context)
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "GoGoDPI/$currentVersion")
            }

            val code = conn.responseCode
            when (code) {
                200 -> {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val release = parseReleaseJson(body)
                        ?: return@withContext UpdateCheckResult.Error(
                            "В последнем релизе на GitHub не найден APK-файл."
                        )
                    if (compareVersions(release.normalizedVersion, currentVersion) > 0) {
                        UpdateCheckResult.UpdateAvailable(currentVersion, release)
                    } else {
                        UpdateCheckResult.UpToDate(currentVersion, release.normalizedVersion)
                    }
                }
                404 -> UpdateCheckResult.Error(
                    "Релизы на GitHub недоступны (репозиторий приватный или релиз ещё не опубликован)."
                )
                403, 429 -> UpdateCheckResult.Error(
                    "Превышен лимит запросов к GitHub API. Попробуйте чуть позже."
                )
                else -> UpdateCheckResult.Error(
                    "GitHub вернул ошибку HTTP $code. Попробуйте повторить позже."
                )
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error("Не удалось подключиться к GitHub: ${e.localizedMessage ?: "нет сети"}")
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Downloads the release APK from GitHub into cacheDir/updates/ with live progress updates.
     */
    suspend fun downloadUpdateApk(
        context: Context,
        release: GitHubReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        updatesDir.listFiles()?.forEach { runCatching { it.delete() } }

        val targetFile = File(updatesDir, "GoGoDPI-${release.normalizedVersion}.apk")
        val tmpFile = File(updatesDir, "GoGoDPI-download.tmp")
        try {
            var currentUrl = release.apkDownloadUrl
            var redirects = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                conn?.disconnect()
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12000
                    readTimeout = 20000
                    instanceFollowRedirects = false
                    setRequestProperty("Accept", "application/octet-stream")
                    setRequestProperty("User-Agent", "GoGoDPI/${getCurrentVersionName(context)}")
                }
                val code = conn.responseCode
                if (code in 301..308 && redirects < 6) {
                    val loc = conn.getHeaderField("Location")
                    if (loc.isNullOrBlank()) break
                    currentUrl = loc
                    redirects++
                    continue
                }
                if (code != 200) {
                    return@withContext Result.failure(IllegalStateException("Ошибка загрузки APK (HTTP $code)"))
                }
                break
            }

            val activeConn = conn ?: return@withContext Result.failure(IllegalStateException("Нет ответа от GitHub"))
            val totalBytes = activeConn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
            var downloaded = 0L
            var lastEmit = 0L

            activeConn.inputStream.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buf = ByteArray(32768)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        downloaded += n
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L || (totalBytes > 0 && downloaded >= totalBytes)) {
                            lastEmit = now
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            if (downloaded < 100_000L) {
                tmpFile.delete()
                return@withContext Result.failure(IllegalStateException("Скачанный файл повреждён или слишком мал"))
            }

            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            onProgress(downloaded, if (totalBytes > 0) totalBytes else downloaded)
            Result.success(targetFile)
        } catch (e: Exception) {
            runCatching { tmpFile.delete() }
            runCatching { targetFile.delete() }
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
