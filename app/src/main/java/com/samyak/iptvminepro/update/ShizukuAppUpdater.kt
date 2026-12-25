package com.samyak.iptvminepro.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import rikka.shizuku.Shizuku

data class GitHubApkRelease(
    val tagName: String,
    val releaseName: String,
    val isPrerelease: Boolean,
    val htmlUrl: String,
    val apkDownloadUrl: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val publishedAt: String
)

enum class ShizukuStatus {
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    READY
}

/**
 * Fetches app releases from GitHub and optionally installs APK updates silently via Shizuku.
 * Non-Shizuku devices fall back cleanly to opening the release URL in the browser.
 */
object ShizukuAppUpdater {

    const val SHIZUKU_PERMISSION_REQUEST_CODE = 1001
    private const val RELEASES_API_URL =
        "https://api.github.com/repos/samyak2403/IPTVMine-Pro/releases?per_page=10"
    const val RELEASES_PAGE_URL =
        "https://github.com/samyak2403/IPTVMine-Pro/releases"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(com.samyak.player.dns.DnsPreferenceManager.appDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    fun getShizukuStatus(): ShizukuStatus {
        return try {
            if (!Shizuku.pingBinder() || Shizuku.isPreV11()) {
                ShizukuStatus.NOT_RUNNING
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                ShizukuStatus.READY
            } else {
                ShizukuStatus.PERMISSION_REQUIRED
            }
        } catch (_: Throwable) {
            ShizukuStatus.NOT_RUNNING
        }
    }

    fun requestPermission(): Boolean {
        return try {
            if (!Shizuku.pingBinder() || Shizuku.isPreV11()) {
                false
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                true
            } else {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun fetchLatestRelease(
        currentVersionName: String? = null
    ): Result<GitHubApkRelease?> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(RELEASES_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "IPTVMine-Pro-Updater")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("GitHub API error: HTTP ${response.code}")
                }
                val body = response.body.string()
                parseLatestApkRelease(body, currentVersionName)
            }
        }
    }

    suspend fun downloadApk(
        context: Context,
        release: GitHubApkRelease,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply {
                if (exists()) {
                    listFiles()?.forEach { it.delete() }
                } else {
                    mkdirs()
                }
            }
            val safeName = release.apkName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val targetFile = File(updatesDir, safeName.ifBlank { "IPTVMinePro-update.apk" })

            val request = Request.Builder()
                .url(release.apkDownloadUrl)
                .header("User-Agent", "IPTVMine-Pro-Updater")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("APK download failed: HTTP ${response.code}")
                }
                val body = response.body
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                var downloaded = 0L
                var lastReportedProgress = -1

                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastReportedProgress) {
                                    lastReportedProgress = pct
                                    withContext(Dispatchers.Main) { onProgress(pct) }
                                }
                            }
                        }
                    }
                }
            }
            targetFile
        }
    }

    /**
     * Streams the downloaded APK over stdin to `pm install -r -S <size>` via Shizuku's
     * privileged binder service, avoiding shared-storage or FileProvider URI restrictions.
     */
    suspend fun installApkSilentlyWithShizuku(apkFile: File): Result<String> {
        try {
            if (!apkFile.exists() || apkFile.length() <= 0L) {
                return Result.failure(IllegalArgumentException("Downloaded APK is missing or empty"))
            }
            val result = ShizukuShellHelper.runCommand(
                command = arrayOf("pm", "install", "-r", "-S", apkFile.length().toString()),
                stdinFile = apkFile
            ).getOrElse { return Result.failure(it) }

            val combined = result.combinedOutput
            return if (result.exitCode == 0 && (combined.isEmpty() || combined.contains("Success", ignoreCase = true))) {
                Result.success(combined.ifEmpty { "Success" })
            } else {
                Result.failure(
                    IllegalStateException(combined.ifEmpty { "pm install exited with code ${result.exitCode}" })
                )
            }
        } finally {
            apkFile.delete()
        }
    }

    fun openReleaseUrl(context: Context, url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
        }
    }

    internal fun selectBestApkAsset(
        assets: JsonArray,
        supportedAbis: List<String> = runCatching { Build.SUPPORTED_ABIS?.toList() }.getOrNull().orEmpty()
    ): JsonObject? {
        val apkAssets = assets.mapNotNull { el ->
            val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val name = obj.get("name")?.asString.orEmpty()
            val url = obj.get("browser_download_url")?.asString.orEmpty()
            if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("https://", ignoreCase = true)) {
                obj
            } else {
                null
            }
        }
        if (apkAssets.isEmpty()) return null

        for (abi in supportedAbis) {
            val tokens = when (abi.lowercase()) {
                "arm64-v8a" -> listOf("arm64-v8a", "arm64")
                "armeabi-v7a" -> listOf("armeabi-v7a", "armeabi", "arm32")
                else -> listOf(abi.lowercase())
            }
            val match = apkAssets.firstOrNull { obj ->
                val lower = obj.get("name")?.asString.orEmpty().lowercase()
                tokens.any { token ->
                    Regex("(?:^|[-.])${Regex.escape(token)}(?:[-.]|$)").containsMatchIn(lower)
                }
            }
            if (match != null) return match
        }

        return apkAssets.firstOrNull { obj ->
            obj.get("name")?.asString.orEmpty().contains("universal", ignoreCase = true)
        } ?: apkAssets.first()
    }

    /**
     * Parses the GitHub Releases JSON array and picks the best APK release:
     * highest semver stable release if available, otherwise the first newest non-draft APK release.
     */
    internal fun parseLatestApkRelease(
        json: String,
        currentVersionName: String? = null
    ): GitHubApkRelease? {
        val array = runCatching { JsonParser.parseString(json).asJsonArray }.getOrNull() ?: return null
        val candidates = mutableListOf<GitHubApkRelease>()

        for (element in array) {
            if (!element.isJsonObject) continue
            val obj = element.asJsonObject
            if (obj.get("draft")?.asBoolean == true) continue

            val assets = obj.getAsJsonArray("assets") ?: continue
            val apkAsset = selectBestApkAsset(assets) ?: continue

            val tagName = obj.get("tag_name")?.asString?.trim().orEmpty()
            val htmlUrl = obj.get("html_url")?.asString?.trim().orEmpty()
            val downloadUrl = apkAsset.get("browser_download_url")?.asString?.trim().orEmpty()
            if (tagName.isEmpty() || !downloadUrl.startsWith("https://", ignoreCase = true)) continue

            candidates += GitHubApkRelease(
                tagName = tagName,
                releaseName = obj.get("name")?.asString?.trim().orEmpty().ifEmpty { tagName },
                isPrerelease = obj.get("prerelease")?.asBoolean == true,
                htmlUrl = htmlUrl.ifEmpty { RELEASES_PAGE_URL },
                apkDownloadUrl = downloadUrl,
                apkName = apkAsset.get("name")?.asString?.trim().orEmpty(),
                apkSizeBytes = apkAsset.get("size")?.asLong ?: 0L,
                publishedAt = obj.get("published_at")?.asString?.trim().orEmpty()
            )
        }

        if (candidates.isEmpty()) return null
        val newerStable = candidates.firstOrNull { candidate ->
            !candidate.isPrerelease &&
                (currentVersionName == null || isUpdateAvailable(candidate.tagName, currentVersionName))
        }
        return newerStable ?: candidates.first()
    }

    /**
     * Returns true if [candidateTag] represents a newer semver than [currentVersionName],
     * or a distinct build tag (such as `nightly-...`) that does not match [currentVersionName].
     */
    internal fun isUpdateAvailable(candidateTag: String, currentVersionName: String): Boolean {
        val candidateSemver = parseSemverTuple(candidateTag)
        val currentSemver = parseSemverTuple(currentVersionName)
        if (candidateSemver != null && currentSemver != null) {
            for (i in 0 until maxOf(candidateSemver.size, currentSemver.size)) {
                val c = candidateSemver.getOrElse(i) { 0 }
                val cur = currentSemver.getOrElse(i) { 0 }
                if (c != cur) return c > cur
            }
            return false
        }
        return candidateTag.trim().removePrefix("v") != currentVersionName.trim().removePrefix("v")
    }

    private fun parseSemverTuple(raw: String): List<Int>? {
        val match = Regex("""^v?(\d+)\.(\d+)(?:\.(\d+))?""").find(raw.trim()) ?: return null
        return listOf(
            match.groupValues[1].toIntOrNull() ?: return null,
            match.groupValues[2].toIntOrNull() ?: return null,
            match.groupValues[3].toIntOrNull() ?: 0
        )
    }
}
