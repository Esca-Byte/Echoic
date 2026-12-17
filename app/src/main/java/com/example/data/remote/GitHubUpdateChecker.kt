package com.example.data.remote

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.data.model.AppUpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Lightweight, privacy-friendly GitHub Releases update checker for Echoic.
 * Checks https://api.github.com/repos/Esca-Byte/Echoic/releases/latest
 * and compares the tag against the installed app versionName.
 */
object GitHubUpdateChecker {

    private const val REPO_OWNER = "Esca-Byte"
    private const val REPO_NAME = "Echoic"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases"

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private val json = Json { ignoreUnknownKeys = true }

    fun getInstalledVersionName(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            pkgInfo.versionName?.trim().orEmpty().ifBlank { "1.0" }
        }.getOrDefault("1.0")
    }

    suspend fun checkLatestRelease(context: Context): AppUpdateInfo = withContext(Dispatchers.IO) {
        val currentVersion = getInstalledVersionName(context)
        runCatching {
            val request = Request.Builder()
                .url(LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Echoic-Android/$currentVersion")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    return@withContext AppUpdateInfo(
                        currentVersionName = currentVersion,
                        releaseUrl = RELEASES_PAGE_URL,
                        isUpdateAvailable = false,
                        isChecking = false,
                        hasChecked = true
                    )
                }
                if (!response.isSuccessful) {
                    return@withContext AppUpdateInfo(
                        currentVersionName = currentVersion,
                        releaseUrl = RELEASES_PAGE_URL,
                        isUpdateAvailable = false,
                        isChecking = false,
                        hasChecked = true,
                        errorMessage = "Could not reach GitHub (HTTP ${response.code})"
                    )
                }

                val body = response.body?.string().orEmpty()
                val obj = json.parseToJsonElement(body).jsonObject
                val tagName = obj["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val releaseName = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    .ifBlank { tagName }
                val releaseBody = obj["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    .lines()
                    .map { it.trim().trimStart('#', '*', '-', ' ') }
                    .filter { it.isNotBlank() }
                    .take(3)
                    .joinToString(" · ")
                    .take(220)
                val htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    .ifBlank { RELEASES_PAGE_URL }

                val isNewer = tagName.isNotBlank() && isVersionNewer(tagName, currentVersion)
                AppUpdateInfo(
                    currentVersionName = currentVersion,
                    latestVersionTag = tagName,
                    releaseTitle = releaseName,
                    releaseNotes = releaseBody,
                    releaseUrl = htmlUrl,
                    isUpdateAvailable = isNewer,
                    isChecking = false,
                    hasChecked = true
                )
            }
        }.getOrElse { err ->
            AppUpdateInfo(
                currentVersionName = currentVersion,
                releaseUrl = RELEASES_PAGE_URL,
                isUpdateAvailable = false,
                isChecking = false,
                hasChecked = true,
                errorMessage = err.localizedMessage ?: "Network unavailable"
            )
        }
    }

    /**
     * Semantic version comparator supporting tags like "v1.2.3", "1.2", "v2.0.0-beta.1".
     */
    internal fun isVersionNewer(remoteTag: String, currentVersion: String): Boolean {
        val remoteCore = remoteTag.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        val currentCore = currentVersion.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        val remoteParts = remoteCore.split('.').mapNotNull { it.filter(Char::isDigit).toIntOrNull() }
        val currentParts = currentCore.split('.').mapNotNull { it.filter(Char::isDigit).toIntOrNull() }
        if (remoteParts.isEmpty() || currentParts.isEmpty()) return false

        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }
}
