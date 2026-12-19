package com.example.data.remote

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.BuildConfig
import com.example.data.model.AppUpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Lightweight, privacy-friendly GitHub Releases update checker for Echoic.
 * - Uses `BuildConfig.VERSION_NAME` / PackageInfo as the single version source of truth.
 * - Normalizes `@1.4`, `v1.4.0`, and plain `1.4.0` tags consistently.
 * - Falls back from `/releases/latest` to `/releases?per_page=5` if no release is marked latest.
 * - Resolves the direct `.apk` asset URL and file size for one-tap APK downloads.
 */
object GitHubUpdateChecker {

    private const val REPO_OWNER = "Esca-Byte"
    private const val REPO_NAME = "Echoic"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    private const val RELEASES_LIST_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=5"
    const val RELEASES_PAGE_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases"

    private val semverRegex = Regex("""(\d+(?:\.\d+){1,2})""")

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private val json = Json { ignoreUnknownKeys = true }

    fun getInstalledVersionName(context: Context): String {
        val raw = runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            pkgInfo.versionName?.trim().orEmpty()
        }.getOrDefault("")
        return cleanVersionCore(raw.ifBlank { BuildConfig.VERSION_NAME })
            .ifBlank { BuildConfig.VERSION_NAME }
    }

    suspend fun checkLatestRelease(context: Context): AppUpdateInfo = withContext(Dispatchers.IO) {
        val currentVersion = getInstalledVersionName(context)
        runCatching {
            val latestResponse = executeGet(LATEST_RELEASE_API, currentVersion)
            if (latestResponse.isSuccessful && !latestResponse.body.isNullOrBlank()) {
                val parsed = parseReleaseJson(latestResponse.body, currentVersion)
                if (parsed != null) return@withContext parsed
            }

            // Fallback to /releases?per_page=5 if /releases/latest returned 404 or empty
            if (latestResponse.code == 404 || !latestResponse.isSuccessful) {
                val listResponse = executeGet(RELEASES_LIST_API, currentVersion)
                if (listResponse.isSuccessful && !listResponse.body.isNullOrBlank()) {
                    val parsedFromList = parseReleasesListJson(listResponse.body, currentVersion)
                    if (parsedFromList != null) return@withContext parsedFromList
                    return@withContext AppUpdateInfo(
                        currentVersionName = currentVersion,
                        releaseUrl = RELEASES_PAGE_URL,
                        isUpdateAvailable = false,
                        isChecking = false,
                        hasChecked = true
                    )
                }
                val code = if (listResponse.code > 0) listResponse.code else latestResponse.code
                val msg = if (code == 403) "GitHub rate limit reached — try again shortly"
                else "Could not reach GitHub (HTTP $code)"
                return@withContext AppUpdateInfo(
                    currentVersionName = currentVersion,
                    releaseUrl = RELEASES_PAGE_URL,
                    isUpdateAvailable = false,
                    isChecking = false,
                    hasChecked = true,
                    errorMessage = msg
                )
            }

            AppUpdateInfo(
                currentVersionName = currentVersion,
                releaseUrl = RELEASES_PAGE_URL,
                isUpdateAvailable = false,
                isChecking = false,
                hasChecked = true
            )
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

    internal fun parseReleaseJson(rawJson: String, currentVersion: String): AppUpdateInfo? {
        val obj = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        return parseReleaseObject(obj, currentVersion)
    }

    internal fun parseReleasesListJson(rawJson: String, currentVersion: String): AppUpdateInfo? {
        val array = runCatching { json.parseToJsonElement(rawJson).jsonArray }.getOrNull() ?: return null
        val candidate = array
            .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            .firstOrNull { obj -> obj["draft"]?.jsonPrimitive?.booleanOrNull != true }
            ?: return null
        return parseReleaseObject(candidate, currentVersion)
    }

    private fun parseReleaseObject(obj: JsonObject, currentVersion: String): AppUpdateInfo {
        val rawTag = obj["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val rawName = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val releaseNotes = obj["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            .lines()
            .map { it.trim().trimStart('#', '*', '-', ' ') }
            .filter { it.isNotBlank() }
            .take(3)
            .joinToString(" · ")
            .take(220)
        val htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            .ifBlank { RELEASES_PAGE_URL }

        // Resolve direct APK asset URL + size if an APK is attached to the release
        val apkAssets = runCatching { obj["assets"]?.jsonArray }.getOrNull().orEmpty()
            .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            .filter { asset ->
                val name = asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                name.endsWith(".apk", ignoreCase = true)
            }
        val preferredApk = apkAssets.firstOrNull { asset ->
            val name = asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
            !name.contains("debug")
        } ?: apkAssets.firstOrNull()

        val apkUrl = preferredApk?.get("browser_download_url")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val apkSize = preferredApk?.get("size")?.jsonPrimitive?.longOrNull ?: 0L

        val normalizedVersion = resolveCanonicalRemoteVersion(rawTag, rawName)
        val formattedTag = if (normalizedVersion.isNotBlank()) "v$normalizedVersion" else rawTag
        val isNewer = normalizedVersion.isNotBlank() && isVersionNewer(normalizedVersion, currentVersion)

        return AppUpdateInfo(
            currentVersionName = cleanVersionCore(currentVersion),
            latestVersionTag = formattedTag,
            releaseTitle = rawName.ifBlank { formattedTag },
            releaseNotes = releaseNotes,
            releaseUrl = htmlUrl,
            apkDownloadUrl = apkUrl,
            apkSizeBytes = apkSize,
            isUpdateAvailable = isNewer,
            isChecking = false,
            hasChecked = true
        )
    }

    /**
     * Resolves a clean semantic version string from GitHub release tag and title.
     * Example: tag="@1.4", name="Echoic 1.4.0" -> "1.4.0"; tag="@1.5", name="Echoic" -> "1.5".
     */
    internal fun resolveCanonicalRemoteVersion(rawTag: String, releaseName: String = ""): String {
        val tagCore = cleanVersionCore(rawTag)
        val nameCore = semverRegex.find(releaseName)?.groupValues?.getOrNull(1).orEmpty()
        if (tagCore.isBlank()) return nameCore
        if (nameCore.isBlank()) return tagCore

        // Prefer the more specific 3-part version from releaseName when it has the same major.minor as tagCore
        val tagParts = parseNumericParts(tagCore)
        val nameParts = parseNumericParts(nameCore)
        val sameMajorMinor = tagParts.size >= 2 && nameParts.size >= 2 &&
            tagParts[0] == nameParts[0] && tagParts[1] == nameParts[1]
        return if (sameMajorMinor && nameParts.size > tagParts.size) nameCore else tagCore
    }

    internal fun cleanVersionCore(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val stripped = trimmed
            .removePrefix("@")
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .trim()
        return semverRegex.find(stripped)?.groupValues?.getOrNull(1) ?: stripped
    }

    /**
     * Semantic version comparator supporting tags like "v1.2.3", "@1.4", "1.4.0", "v2.0.0-beta.1".
     */
    internal fun isVersionNewer(remoteTag: String, currentVersion: String): Boolean {
        val remoteParts = parseNumericParts(cleanVersionCore(remoteTag))
        val currentParts = parseNumericParts(cleanVersionCore(currentVersion))
        if (remoteParts.isEmpty() || currentParts.isEmpty()) return false

        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    private fun parseNumericParts(version: String): List<Int> =
        version.split('.').mapNotNull { it.filter(Char::isDigit).toIntOrNull() }

    private data class HttpResponseSnapshot(val code: Int, val body: String?) {
        val isSuccessful: Boolean get() = code in 200..299
    }

    private fun executeGet(url: String, currentVersion: String): HttpResponseSnapshot {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Echoic-Android/$currentVersion")
            .build()
        return client.newCall(request).execute().use { response ->
            HttpResponseSnapshot(response.code, response.body?.string())
        }
    }
}
