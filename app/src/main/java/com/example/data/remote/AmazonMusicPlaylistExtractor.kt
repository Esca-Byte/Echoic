package com.example.data.remote

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.model.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.net.URLDecoder
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.absoluteValue

internal data class AmazonExtractedTrack(
    val title: String,
    val artist: String,
    val albumName: String = "",
    val durationMs: Long = 210_000L,
    val artworkUrl: String = ""
)

internal data class AmazonPlaylistExtractionResult(
    val playlistId: String,
    val canonicalUrl: String,
    val title: String,
    val description: String,
    val artworkUrl: String,
    val tracks: List<AmazonExtractedTrack>,
    val featuredArtists: List<String> = emptyList(),
    val isUserPlaylist: Boolean = false
)

/**
 * Extracts exact public Amazon Music playlist metadata and tracklists using a 3-tier pipeline:
 * 1. Direct Amazon Music Skyfire/MESK API (`POST /config.json?skipToken=false&clientApplication=skyfire`
 *    -> `POST https://<region>.mesk.skill.music.a2z.com/api/showHome` + `onEndOfWidget` pagination).
 *    Returns exact tracks, artists, albums, durations, and artwork in ~300ms with no WebView overhead.
 * 2. Social-preview & static HTML metadata/JSON-LD extraction (`facebookexternalhit` / desktop HTML).
 * 3. Offscreen Android WebView fallback with Fetch/XHR interception and Shadow/slotted DOM scraping.
 */
internal object AmazonMusicPlaylistExtractor {

    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private const val SOCIAL_PREVIEW_USER_AGENT =
        "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"

    private val TRACKING_QUERY_PARAMS = setOf(
        "ref", "ref_", "utm_source", "utm_medium", "utm_campaign",
        "utm_term", "utm_content", "fbclid", "gclid", "tag",
        "linkCode", "camp", "creative", "creativeASIN", "dclid", "si"
    )

    private val GENERIC_BLOCKED_TITLES = setOf(
        "amazon music",
        "amazon music unlimited",
        "amazon music free",
        "amazon music prime",
        "amazon.com",
        "amazon.in",
        "amazon.co.uk",
        "sign-in",
        "sign in",
        "amazon sign-in",
        "robot check",
        "just a moment",
        "just a moment...",
        "page not found",
        "we're sorry",
        "sorry! something went wrong!",
        "something went wrong"
    )

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun isAmazonMusicUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("music.amazon.") ||
            lower.contains("amzn.to/") ||
            lower.contains("a.co/") ||
            lower.contains("amzn.eu/") ||
            lower.contains("amzn.in/") ||
            lower.contains("amzn.asia/") ||
            (lower.contains("amazon.") && (
                lower.contains("/music/") ||
                    lower.contains("/playlists/") ||
                    lower.contains("/user-playlists/") ||
                    lower.contains("/my/playlists/")
                ))
    }

    fun isUserPlaylistUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("/user-playlists/") || lower.contains("/my/playlists/")
    }

    fun extractPlaylistId(url: String): String {
        val clean = url.substringBefore("?").substringBefore("#").trimEnd('/')
        val match = Regex(
            """/(?:user-playlists|my/playlists|playlists|playlist|albums|album)/([A-Za-z0-9_.-]+)""",
            RegexOption.IGNORE_CASE
        ).find(clean)
        if (match != null) {
            return match.groupValues[1]
        }
        val queryId = Regex("""[?&](?:id|playlistId)=([^&#]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
        if (queryId != null) return queryId

        val lastSeg = clean.substringAfterLast("/").takeIf { it.isNotBlank() }.orEmpty()
        return if (lastSeg.isNotBlank()) lastSeg else "amz_${url.hashCode().absoluteValue}"
    }

    /**
     * Produces a clean path-only canonical URL used as a stable playlist identity & sync target.
     */
    fun canonicalizePlaylistUrl(url: String): String {
        val normalized = normalizeAmazonDomainPath(url.trim())
        val noFragment = normalized.substringBefore("#")
        val base = noFragment.substringBefore("?").trimEnd('/')
        return base.ifBlank { normalized }
    }

    /**
     * Preserves essential Amazon marketplace parameters (`marketplaceId`, `musicTerritory`)
     * while stripping noisy tracking parameters (`utm_*`, `fbclid`) for clean fetches.
     */
    internal fun buildFetchUrl(url: String): String {
        val normalized = normalizeAmazonDomainPath(url.trim()).substringBefore("#")
        val queryPart = normalized.substringAfter("?", "")
        if (queryPart.isBlank()) return normalized.trimEnd('/')
        val base = normalized.substringBefore("?")
        val keptPairs = queryPart.split("&").filter { pair ->
            val key = pair.substringBefore("=").trim()
            key.isNotBlank() && key !in TRACKING_QUERY_PARAMS
        }
        return if (keptPairs.isEmpty()) base.trimEnd('/') else "$base?${keptPairs.joinToString("&")}"
    }

    private fun normalizeAmazonDomainPath(url: String): String {
        val withScheme = if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
            url
        } else {
            "https://$url"
        }
        return withScheme.replace(
            Regex("""^(https?://)(?:www\.)?amazon\.([a-z.]+)/music/(?:player/)?""", RegexOption.IGNORE_CASE),
            "$1music.amazon.$2/"
        )
    }

    fun extractReadableSlugTitle(url: String): String {
        val clean = url.substringBefore("?").substringBefore("#").trimEnd('/')
        val seg = clean.substringAfterLast("/")
            .replace("-", " ")
            .replace("_", " ")
            .trim()
        if (seg.equals("playlists", ignoreCase = true) || seg.equals("user playlists", ignoreCase = true)) {
            return ""
        }
        val looksOpaqueId = seg.matches(Regex("""B0[A-Z0-9]{6,}""", RegexOption.IGNORE_CASE)) ||
            seg.matches(Regex("""[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}""", RegexOption.IGNORE_CASE)) ||
            seg.matches(Regex("""[a-z0-9]{16,}""", RegexOption.IGNORE_CASE)) ||
            (seg.length <= 12 && !seg.contains(" ") && seg.any { it.isDigit() })
        return if (looksOpaqueId) "" else seg
    }

    internal fun extractFeaturedArtistsFromDescription(description: String): List<String> {
        if (description.isBlank()) return emptyList()
        val match = Regex(
            """(?:Featuring\s+songs\s+by|Featuring|Songs\s+by|Artists?\s*:\s*)\s*([^.!\n]+)""",
            RegexOption.IGNORE_CASE
        ).find(description) ?: return emptyList()

        return match.groupValues[1]
            .replace(Regex("""\s+and\s+more\b.*$""", RegexOption.IGNORE_CASE), "")
            .split(Regex(""",|\s+and\s+|\s*&\s*""", RegexOption.IGNORE_CASE))
            .map { it.trim().trimEnd('.', ',', ';') }
            .filter { it.length >= 2 && !it.equals("more", ignoreCase = true) && !it.equals("others", ignoreCase = true) }
            .distinct()
            .take(8)
    }

    suspend fun extractPlaylist(
        rawUrl: String,
        okHttpClient: OkHttpClient,
        appContext: Context?
    ): AmazonPlaylistExtractionResult {
        val normalizedRaw = normalizeAmazonDomainPath(rawUrl.trim()).substringBefore("#")
        var canonicalUrl = canonicalizePlaylistUrl(normalizedRaw)
        var playlistId = extractPlaylistId(canonicalUrl)
        val userPlaylist = isUserPlaylistUrl(canonicalUrl)

        // Tier 1: Direct Amazon Music Skyfire/MESK API (exact tracks, artists, albums, durations, artwork in ~300ms)
        val meskResult = fetchViaMeskApi(
            rawUrl = normalizedRaw,
            baseOkHttpClient = okHttpClient
        )
        if (meskResult != null && meskResult.tracks.isNotEmpty()) {
            val resolvedCanonical = meskResult.canonicalUrl.ifBlank { canonicalUrl }
            val resolvedTitle = cleanAmazonTitle(meskResult.title)
                .ifBlank { extractReadableSlugTitle(resolvedCanonical) }
                .ifBlank { "Amazon Music Playlist" }
            val resolvedArt = cleanAmazonArtworkUrl(meskResult.artworkUrl)
            return AmazonPlaylistExtractionResult(
                playlistId = extractPlaylistId(resolvedCanonical),
                canonicalUrl = resolvedCanonical,
                title = resolvedTitle,
                description = meskResult.description,
                artworkUrl = resolvedArt,
                tracks = deduplicateTracks(meskResult.tracks),
                featuredArtists = extractFeaturedArtistsFromDescription(meskResult.description),
                isUserPlaylist = isUserPlaylistUrl(resolvedCanonical) || userPlaylist
            )
        }

        // Tier 2: Social-preview & direct HTTP metadata/JSON-LD inspection
        val fetchUrl = buildFetchUrl(normalizedRaw)
        val socialResponse = fetchHtmlWithRedirects(normalizedRaw, okHttpClient, SOCIAL_PREVIEW_USER_AGENT)
        if (socialResponse.finalUrl.isNotBlank() && isAmazonMusicUrl(socialResponse.finalUrl)) {
            canonicalUrl = canonicalizePlaylistUrl(socialResponse.finalUrl)
            playlistId = extractPlaylistId(canonicalUrl)
        }

        var ogTitle = cleanAmazonTitle(meskResult?.title.orEmpty())
            .ifBlank { extractBestTitleFromHtml(socialResponse.html) }
        var ogDesc = meskResult?.description.orEmpty()
            .ifBlank { extractBestDescriptionFromHtml(socialResponse.html) }
        var ogImage = cleanAmazonArtworkUrl(meskResult?.artworkUrl.orEmpty())
            .ifBlank { extractBestArtworkFromHtml(socialResponse.html) }
        val staticTracks = parseStaticHtmlTracks(socialResponse.html).toMutableList()

        if (staticTracks.isEmpty() && (ogTitle.isBlank() || ogImage.isBlank())) {
            val desktopResp = fetchHtmlWithRedirects(fetchUrl, okHttpClient, DESKTOP_USER_AGENT)
            if (desktopResp.html.isNotBlank()) {
                if (ogTitle.isBlank()) ogTitle = extractBestTitleFromHtml(desktopResp.html)
                if (ogDesc.isBlank()) ogDesc = extractBestDescriptionFromHtml(desktopResp.html)
                if (ogImage.isBlank()) ogImage = extractBestArtworkFromHtml(desktopResp.html)
                staticTracks.addAll(parseStaticHtmlTracks(desktopResp.html))
            }
        }

        val featuredArtistsFromDesc = extractFeaturedArtistsFromDescription(ogDesc)

        if (staticTracks.isNotEmpty()) {
            return AmazonPlaylistExtractionResult(
                playlistId = playlistId,
                canonicalUrl = canonicalUrl,
                title = ogTitle.ifBlank { extractReadableSlugTitle(canonicalUrl) }.ifBlank { "Amazon Music Playlist" },
                description = ogDesc,
                artworkUrl = ogImage,
                tracks = deduplicateTracks(staticTracks),
                featuredArtists = featuredArtistsFromDesc,
                isUserPlaylist = isUserPlaylistUrl(canonicalUrl) || userPlaylist
            )
        }

        // Tier 3: Offscreen WebView fallback (handles edge cases where JS challenge or extra cookies are needed)
        val domResult = if (appContext != null) {
            extractTracksViaOffscreenWebView(
                context = appContext,
                targetUrl = normalizedRaw
            )
        } else {
            null
        }

        val redirectedUrl = domResult?.finalUrl.orEmpty()
        if (redirectedUrl.isNotBlank() && isAmazonMusicUrl(redirectedUrl) &&
            !redirectedUrl.contains("/ap/signin", ignoreCase = true)
        ) {
            canonicalUrl = canonicalizePlaylistUrl(redirectedUrl)
            playlistId = extractPlaylistId(canonicalUrl)
        }

        val finalTitle = cleanAmazonTitle(domResult?.title.orEmpty())
            .ifBlank { ogTitle }
            .ifBlank { extractReadableSlugTitle(canonicalUrl) }
            .ifBlank { "Amazon Music Playlist" }

        val finalArtwork = cleanAmazonArtworkUrl(domResult?.artworkUrl.orEmpty())
            .ifBlank { ogImage }

        val finalDescription = domResult?.description.orEmpty().ifBlank { ogDesc }
        val combinedTracks = deduplicateTracks(domResult?.tracks.orEmpty())
        val combinedFeaturedArtists = (featuredArtistsFromDesc + extractFeaturedArtistsFromDescription(finalDescription))
            .distinct()

        return AmazonPlaylistExtractionResult(
            playlistId = playlistId,
            canonicalUrl = canonicalUrl,
            title = finalTitle,
            description = finalDescription,
            artworkUrl = finalArtwork,
            tracks = combinedTracks,
            featuredArtists = combinedFeaturedArtists,
            isUserPlaylist = isUserPlaylistUrl(canonicalUrl) || userPlaylist
        )
    }

    internal data class MeskApiResult(
        val canonicalUrl: String,
        val title: String,
        val description: String,
        val artworkUrl: String,
        val tracks: List<AmazonExtractedTrack>
    )

    /**
     * Calls Amazon Music's public Skyfire bootstrap (`POST /config.json?skipToken=false&clientApplication=skyfire`)
     * to obtain an anonymous CSRF token & session config, then queries `https://<region>.mesk.skill.music.a2z.com/api/showHome`
     * with the playlist's deeplink and follows `onEndOfWidget` pagination if the playlist has multiple pages.
     */
    internal suspend fun fetchViaMeskApi(
        rawUrl: String,
        baseOkHttpClient: OkHttpClient
    ): MeskApiResult? = withContext(Dispatchers.IO) {
        runCatching {
            val memCookies = mutableListOf<Cookie>()
            val sessionClient = baseOkHttpClient.newBuilder()
                .cookieJar(object : CookieJar {
                    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                        synchronized(memCookies) {
                            memCookies.removeAll { old -> cookies.any { it.name == old.name } }
                            memCookies.addAll(cookies)
                        }
                    }

                    override fun loadForRequest(url: HttpUrl): List<Cookie> {
                        return synchronized(memCookies) { memCookies.toList() }
                    }
                })
                .build()

            // 1. Prime session cookies on the playlist URL (also follows any regional redirects)
            val pageReq = Request.Builder()
                .url(rawUrl)
                .get()
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()

            val effectivePageUrl = sessionClient.newCall(pageReq).execute().use { resp ->
                resp.body?.string()
                resp.request.url.toString()
            }

            val parsedUri = runCatching { URI(effectivePageUrl) }.getOrNull() ?: return@runCatching null
            val host = parsedUri.host?.takeIf { it.isNotBlank() } ?: return@runCatching null
            val scheme = parsedUri.scheme?.takeIf { it.isNotBlank() } ?: "https"
            val origin = "$scheme://$host"
            val deeplinkPath = parsedUri.rawPath?.takeIf { it.isNotBlank() && it != "/" } ?: return@runCatching null
            val canonicalUrl = "$origin${deeplinkPath.trimEnd('/')}"

            // 2. POST /config.json?skipToken=false&clientApplication=skyfire (matches Amazon's web bootstrap)
            val refParam = Regex("""[?&]ref=([^&#]+)""").find(effectivePageUrl)?.groupValues?.getOrNull(1)
            val configUrl = buildString {
                append(origin)
                append("/config.json?")
                if (!refParam.isNullOrBlank()) {
                    append("ref=").append(refParam).append("&")
                }
                append("skipToken=false&clientApplication=skyfire")
            }

            val configReq = Request.Builder()
                .url(configUrl)
                .post("".toRequestBody("text/plain;charset=UTF-8".toMediaType()))
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Origin", origin)
                .header("Referer", effectivePageUrl)
                .header("Accept", "application/json, text/plain, */*")
                .build()

            val configText = sessionClient.newCall(configReq).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
            }
            if (configText.isBlank()) return@runCatching null

            val cfg = runCatching { json.parseToJsonElement(configText) as? JsonObject }.getOrNull()
                ?: return@runCatching null
            val csrfObj = cfg["csrf"] as? JsonObject ?: return@runCatching null
            val csrfToken = csrfObj["token"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val csrfTs = csrfObj["ts"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val csrfRnd = csrfObj["rnd"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (csrfToken.isBlank()) return@runCatching null

            val deviceId = cfg["deviceId"]?.jsonPrimitive?.contentOrNull.orEmpty()
                .ifBlank { "13580682033287541" }
            val sessionId = cfg["sessionId"]?.jsonPrimitive?.contentOrNull.orEmpty()
                .ifBlank { "142-4001091-4160417" }
            val accessToken = cfg["accessToken"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val appVersion = cfg["version"]?.jsonPrimitive?.contentOrNull.orEmpty()
                .ifBlank { "1.0.12043.0" }
            val displayLang = cfg["displayLanguage"]?.jsonPrimitive?.contentOrNull.orEmpty()
                .ifBlank { "en_US" }
            val siteRegion = cfg["siteRegion"]?.jsonPrimitive?.contentOrNull.orEmpty()
                .ifBlank { inferRegionFromHost(host) }
                .lowercase()
            val currency = inferCurrencyFromHost(host)
            val timeZone = inferTimeZoneFromHost(host)

            val csrfHeader =
                """{"interface":"CSRFInterface.v1_0.CSRFHeaderElement","token":"${escapeJson(csrfToken)}","timestamp":"${escapeJson(csrfTs)}","rndNonce":"${escapeJson(csrfRnd)}"}"""
            val authHeader =
                """{"interface":"ClientAuthenticationInterface.v1_0.ClientTokenElement","accessToken":"${escapeJson(accessToken)}"}"""

            fun buildInnerHeadersJson(): String {
                val headersMap = linkedMapOf(
                    "x-amzn-authentication" to authHeader,
                    "x-amzn-device-model" to "WEBPLAYER",
                    "x-amzn-device-width" to "1920",
                    "x-amzn-device-family" to "WebPlayer",
                    "x-amzn-device-id" to deviceId,
                    "x-amzn-user-agent" to DESKTOP_USER_AGENT,
                    "x-amzn-session-id" to sessionId,
                    "x-amzn-device-height" to "1080",
                    "x-amzn-request-id" to UUID.randomUUID().toString(),
                    "x-amzn-device-language" to displayLang,
                    "x-amzn-currency-of-preference" to currency,
                    "x-amzn-os-version" to "1.0",
                    "x-amzn-application-version" to appVersion,
                    "x-amzn-device-time-zone" to timeZone,
                    "x-amzn-timestamp" to System.currentTimeMillis().toString(),
                    "x-amzn-csrf" to csrfHeader,
                    "x-amzn-music-domain" to host,
                    "x-amzn-referer" to "",
                    "x-amzn-affiliate-tags" to "",
                    "x-amzn-ref-marker" to refParam.orEmpty(),
                    "x-amzn-page-url" to effectivePageUrl,
                    "x-amzn-weblab-id-overrides" to "",
                    "x-amzn-video-player-token" to "",
                    "x-amzn-feature-flags" to "hd-supported,uhd-supported",
                    "x-amzn-has-profile-id" to "",
                    "x-amzn-age-band" to ""
                )
                return headersMap.entries.joinToString(",", "{", "}") { (k, v) ->
                    "\"${escapeJson(k)}\":\"${escapeJson(v)}\""
                }
            }

            // 3. POST https://<region>.mesk.skill.music.a2z.com/api/showHome
            val deeplinkJson =
                """{"interface":"DeeplinkInterface.v1_0.DeeplinkClientInformation","deeplink":"${escapeJson(deeplinkPath)}"}"""
            val showHomeBody =
                """{"deeplink":"${escapeJson(deeplinkJson)}","headers":"${escapeJson(buildInnerHeadersJson())}"}"""

            val showHomeUrl = "https://$siteRegion.mesk.skill.music.a2z.com/api/showHome"
            val showHomeReq = Request.Builder()
                .url(showHomeUrl)
                .post(showHomeBody.toRequestBody("text/plain;charset=UTF-8".toMediaType()))
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Origin", origin)
                .header("Referer", "$origin/")
                .build()

            val showHomeText = sessionClient.newCall(showHomeReq).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
            }
            if (showHomeText.isBlank()) return@runCatching null

            val initial = parseAmazonApiPayloadJson(showHomeText)
            val allTracks = initial.tracks.toMutableList()
            val visitedPaginationUrls = mutableSetOf<String>()
            var pendingNextUrls = initial.nextPageUrls

            // 4. Follow `onEndOfWidget` pagination for large playlists (> 50 tracks), capped at 6 pages
            var pageCount = 0
            while (pendingNextUrls.isNotEmpty() && pageCount < 6) {
                pageCount++
                val nextUrl = pendingNextUrls.firstOrNull { it !in visitedPaginationUrls } ?: break
                visitedPaginationUrls.add(nextUrl)

                val nextBody = """{"headers":"${escapeJson(buildInnerHeadersJson())}"}"""
                val pageRespText = runCatching {
                    val nextReq = Request.Builder()
                        .url(nextUrl)
                        .post(nextBody.toRequestBody("text/plain;charset=UTF-8".toMediaType()))
                        .header("User-Agent", DESKTOP_USER_AGENT)
                        .header("Origin", origin)
                        .header("Referer", "$origin/")
                        .build()
                    sessionClient.newCall(nextReq).execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
                    }
                }.getOrDefault("")

                if (pageRespText.isBlank()) break
                val pageParsed = parseAmazonApiPayloadJson(pageRespText)
                val beforeSize = deduplicateTracks(allTracks).size
                allTracks.addAll(pageParsed.tracks)
                val afterSize = deduplicateTracks(allTracks).size
                if (afterSize <= beforeSize) break
                pendingNextUrls = pageParsed.nextPageUrls.filterNot { it in visitedPaginationUrls }
            }

            MeskApiResult(
                canonicalUrl = canonicalUrl,
                title = initial.title,
                description = initial.description,
                artworkUrl = initial.artworkUrl,
                tracks = deduplicateTracks(allTracks)
            )
        }.getOrNull()
    }

    private fun inferRegionFromHost(host: String): String {
        val lower = host.lowercase()
        return when {
            lower.endsWith(".co.jp") || lower.endsWith(".com.au") -> "fe"
            lower.endsWith(".com") || lower.endsWith(".ca") ||
                lower.endsWith(".com.mx") || lower.endsWith(".com.br") -> "na"
            else -> "eu"
        }
    }

    private fun inferCurrencyFromHost(host: String): String {
        val lower = host.lowercase()
        return when {
            lower.endsWith(".in") -> "INR"
            lower.endsWith(".co.uk") -> "GBP"
            lower.endsWith(".co.jp") -> "JPY"
            lower.endsWith(".com.au") -> "AUD"
            lower.endsWith(".ca") -> "CAD"
            lower.endsWith(".de") || lower.endsWith(".fr") ||
                lower.endsWith(".it") || lower.endsWith(".es") -> "EUR"
            else -> "USD"
        }
    }

    private fun inferTimeZoneFromHost(host: String): String {
        val lower = host.lowercase()
        return when {
            lower.endsWith(".in") -> "Asia/Kolkata"
            lower.endsWith(".co.uk") -> "Europe/London"
            lower.endsWith(".co.jp") -> "Asia/Tokyo"
            lower.endsWith(".com.au") -> "Australia/Sydney"
            lower.endsWith(".de") || lower.endsWith(".fr") ||
                lower.endsWith(".it") || lower.endsWith(".es") -> "Europe/Berlin"
            else -> "America/Los_Angeles"
        }
    }

    private fun escapeJson(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
    }

    suspend fun extractSingleTrackMetadata(
        rawUrl: String,
        okHttpClient: OkHttpClient,
        appContext: Context?
    ): Pair<String, String>? {
        val normalized = normalizeAmazonDomainPath(rawUrl.trim()).substringBefore("#")
        val mesk = fetchViaMeskApi(normalized, okHttpClient)
        val firstMesk = mesk?.tracks?.firstOrNull()
        if (firstMesk != null) {
            return firstMesk.title to firstMesk.artist
        }
        val social = fetchHtmlWithRedirects(normalized, okHttpClient, SOCIAL_PREVIEW_USER_AGENT)
        var rawOgTitle = extractMetaContent(social.html, "og:title")
            .ifBlank { extractHtmlTitle(social.html) }
        var cleaned = cleanAmazonTitle(rawOgTitle)
        if (cleaned.isBlank()) {
            val primary = fetchHtmlWithRedirects(buildFetchUrl(normalized), okHttpClient, DESKTOP_USER_AGENT)
            rawOgTitle = extractMetaContent(primary.html, "og:title")
                .ifBlank { extractHtmlTitle(primary.html) }
            cleaned = cleanAmazonTitle(rawOgTitle)
        }
        if (cleaned.isNotBlank()) {
            val parts = cleaned.split(Regex("""\s+by\s+|\s+-\s+|\s+\|\s+""", RegexOption.IGNORE_CASE))
                .map { it.trim() }
                .filter { it.isNotBlank() }
            if (parts.size >= 2) {
                return parts[0] to parts[1]
            }
            return cleaned to ""
        }
        if (appContext != null) {
            val dom = extractTracksViaOffscreenWebView(appContext, normalized)
            val first = dom?.tracks?.firstOrNull()
            if (first != null) return first.title to first.artist
            val domTitle = cleanAmazonTitle(dom?.title.orEmpty())
            if (domTitle.isNotBlank()) return domTitle to ""
        }
        return null
    }

    private data class HttpHtmlResponse(
        val finalUrl: String,
        val html: String
    )

    private suspend fun fetchHtmlWithRedirects(
        url: String,
        okHttpClient: OkHttpClient,
        userAgent: String
    ): HttpHtmlResponse = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", userAgent)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            okHttpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val reqUrl = resp.request.url.toString()
                val metaRedirect = extractHtmlRedirectTarget(body)
                if (metaRedirect != null && metaRedirect != reqUrl) {
                    val followReq = Request.Builder()
                        .url(metaRedirect)
                        .get()
                        .header("User-Agent", userAgent)
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", "en-US,en;q=0.9")
                        .build()
                    runCatching {
                        okHttpClient.newCall(followReq).execute().use { followResp ->
                            HttpHtmlResponse(
                                finalUrl = followResp.request.url.toString(),
                                html = followResp.body?.string().orEmpty()
                            )
                        }
                    }.getOrElse {
                        HttpHtmlResponse(finalUrl = metaRedirect, html = body)
                    }
                } else {
                    HttpHtmlResponse(finalUrl = reqUrl, html = body)
                }
            }
        }.getOrDefault(HttpHtmlResponse(finalUrl = url, html = ""))
    }

    internal fun extractHtmlRedirectTarget(html: String): String? {
        if (html.isBlank()) return null
        val metaRefresh = Regex(
            """<meta[^>]+http-equiv=["']refresh["'][^>]+content=["'][^"']*url=([^"'>\s]+)""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)?.let { decodeHtmlEntities(it).trim() }
        if (!metaRefresh.isNullOrBlank() && metaRefresh.startsWith("http", ignoreCase = true)) {
            return metaRefresh
        }
        val intentFallback = Regex("""S\.browser_fallback_url=([^;'"\s>]+)""")
            .find(html)?.groupValues?.getOrNull(1)
        if (!intentFallback.isNullOrBlank()) {
            val decoded = runCatching { URLDecoder.decode(intentFallback, "UTF-8") }.getOrDefault(intentFallback)
            if (decoded.startsWith("http", ignoreCase = true)) return decoded
        }
        return null
    }

    private fun extractBestTitleFromHtml(html: String): String {
        return cleanAmazonTitle(
            extractMetaContent(html, "og:title")
                .ifBlank { extractMetaContent(html, "twitter:title") }
                .ifBlank { extractMetaContent(html, "title") }
                .ifBlank { extractHtmlTitle(html) }
        )
    }

    private fun extractBestDescriptionFromHtml(html: String): String {
        return decodeHtmlEntities(
            extractMetaContent(html, "og:description")
                .ifBlank { extractMetaContent(html, "twitter:description") }
                .ifBlank { extractMetaContent(html, "description") }
        )
    }

    private fun extractBestArtworkFromHtml(html: String): String {
        return cleanAmazonArtworkUrl(
            extractMetaContent(html, "og:image")
                .ifBlank { extractMetaContent(html, "twitter:image") }
                .ifBlank { extractMetaContent(html, "og:image:secure_url") }
        )
    }

    internal fun parseStaticHtmlTracks(html: String): List<AmazonExtractedTrack> {
        if (html.isBlank()) return emptyList()
        val tracks = mutableListOf<AmazonExtractedTrack>()

        val ldRegex = Regex(
            """<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        for (match in ldRegex.findAll(html)) {
            val rawJson = match.groupValues[1].trim()
            val element = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: continue
            collectJsonLdTracks(element, tracks)
        }

        if (tracks.isEmpty()) {
            val widgetPairRegex = Regex(
                """"primaryText"\s*:\s*(?:\{\s*"text"\s*:\s*)?"([^"\\]{2,120})"(?:\s*\})?[^}]{0,260}?"secondaryText1"\s*:\s*(?:\{\s*"text"\s*:\s*)?"([^"\\]{2,100})""""
            )
            for (m in widgetPairRegex.findAll(html)) {
                val title = decodeJsonEscapes(m.groupValues[1]).trim()
                val artist = decodeJsonEscapes(m.groupValues[2]).trim()
                if (isLikelyTrackTitleAndArtist(title, artist)) {
                    tracks.add(AmazonExtractedTrack(title = title, artist = artist))
                }
            }
        }

        return tracks
    }

    private fun isLikelyTrackTitleAndArtist(title: String, artist: String): Boolean {
        if (title.isBlank() || artist.isBlank()) return false
        val lowerTitle = title.lowercase()
        if (lowerTitle in GENERIC_BLOCKED_TITLES) return false
        if (lowerTitle in setOf("home", "podcasts", "library", "search", "explore", "settings", "title", "song")) {
            return false
        }
        return true
    }

    private fun collectJsonLdTracks(element: JsonElement, out: MutableList<AmazonExtractedTrack>) {
        when (element) {
            is JsonArray -> element.forEach { collectJsonLdTracks(it, out) }
            is JsonObject -> {
                val typeStr = element["@type"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (typeStr.equals("MusicRecording", ignoreCase = true)) {
                    val title = element["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val artist = extractArtistFromJsonLd(element["byArtist"])
                        .ifBlank { extractArtistFromJsonLd(element["creator"]) }
                    val durationMs = parseIso8601DurationMs(
                        element["duration"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    )
                    val art = extractImageFromJsonLd(element["image"])
                    if (title.isNotBlank()) {
                        out.add(
                            AmazonExtractedTrack(
                                title = decodeHtmlEntities(title),
                                artist = decodeHtmlEntities(artist.ifBlank { "Amazon Music" }),
                                durationMs = durationMs,
                                artworkUrl = cleanAmazonArtworkUrl(art)
                            )
                        )
                    }
                    return
                }

                element["track"]?.let { collectJsonLdTracks(it, out) }
                element["itemListElement"]?.let { elem ->
                    if (elem is JsonArray) {
                        elem.forEach { item ->
                            val itemObj = (item as? JsonObject)?.get("item") ?: item
                            collectJsonLdTracks(itemObj, out)
                        }
                    }
                }
                element.values.forEach { child ->
                    if (child is JsonArray || child is JsonObject) {
                        collectJsonLdTracks(child, out)
                    }
                }
            }
            else -> Unit
        }
    }

    private fun extractImageFromJsonLd(element: JsonElement?): String {
        return when (element) {
            is JsonPrimitive -> element.contentOrNull.orEmpty()
            is JsonObject -> element["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            is JsonArray -> element.firstOrNull()?.let { extractImageFromJsonLd(it) }.orEmpty()
            else -> ""
        }
    }

    private fun extractArtistFromJsonLd(element: JsonElement?): String {
        return when (element) {
            is JsonObject -> element["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            is JsonArray -> element.mapNotNull { item ->
                (item as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.trim()
            }.joinToString(", ")
            else -> element?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        }
    }

    private data class WebViewDomResult(
        val finalUrl: String,
        val title: String,
        val description: String,
        val artworkUrl: String,
        val tracks: List<AmazonExtractedTrack>
    )

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun extractTracksViaOffscreenWebView(
        context: Context,
        targetUrl: String
    ): WebViewDomResult? = withTimeoutOrNull(18_000L) {
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                var webView: WebView? = null
                var finished = false
                var settleScheduled = false

                fun completeOnce(result: WebViewDomResult?) {
                    if (!finished) {
                        finished = true
                        runCatching {
                            webView?.stopLoading()
                            webView?.destroy()
                        }
                        webView = null
                        if (cont.isActive) {
                            cont.resume(result)
                        }
                    }
                }

                cont.invokeOnCancellation {
                    runCatching {
                        webView?.stopLoading()
                        webView?.destroy()
                    }
                    webView = null
                }

                val created = runCatching {
                    WebView(context.applicationContext).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.loadsImagesAutomatically = false
                        settings.blockNetworkImage = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.userAgentString = DESKTOP_USER_AGENT
                        measure(
                            View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
                        )
                        layout(0, 0, 1280, 2400)
                    }
                }.getOrNull()

                if (created == null) {
                    completeOnce(null)
                    return@suspendCancellableCoroutine
                }

                runCatching {
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(created, true)
                }

                webView = created
                var pageLoaded = false
                var signInWalled = false

                created.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val nextUrl = request?.url?.toString().orEmpty()
                        if (nextUrl.isBlank()) return false

                        if (!nextUrl.startsWith("http://", ignoreCase = true) &&
                            !nextUrl.startsWith("https://", ignoreCase = true)
                        ) {
                            val fallback = Regex("""S\.browser_fallback_url=([^;]+)""")
                                .find(nextUrl)?.groupValues?.getOrNull(1)
                            if (!fallback.isNullOrBlank()) {
                                val decoded = runCatching { URLDecoder.decode(fallback, "UTF-8") }.getOrNull()
                                if (!decoded.isNullOrBlank() && decoded.startsWith("http", ignoreCase = true)) {
                                    view?.loadUrl(decoded)
                                }
                            }
                            return true
                        }

                        if (request?.isForMainFrame == true &&
                            (nextUrl.contains("/ap/signin", ignoreCase = true) ||
                                nextUrl.contains("/ap/cvf", ignoreCase = true) ||
                                nextUrl.contains("/ap/register", ignoreCase = true))
                        ) {
                            signInWalled = true
                            return true
                        }
                        return false
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        view?.evaluateJavascript(API_SPY_SCRIPT, null)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        pageLoaded = true
                        view?.evaluateJavascript(API_SPY_SCRIPT, null)
                    }
                }

                created.loadUrl(targetUrl)

                created.post(object : Runnable {
                    var loadWaitTicks = 0
                    var hydrationPolls = 0

                    override fun run() {
                        if (finished || webView == null) return
                        val currentWv = webView ?: return

                        if (!pageLoaded && loadWaitTicks < 24) {
                            loadWaitTicks++
                            if (loadWaitTicks < 10) {
                                currentWv.postDelayed(this, 350L)
                                return
                            }
                        }

                        if (signInWalled) {
                            currentWv.evaluateJavascript(DOM_EXTRACTION_SCRIPT) { rawResult ->
                                completeOnce(parseDomScriptPayload(rawResult, currentWv.url.orEmpty()))
                            }
                            return
                        }

                        hydrationPolls++
                        val scriptToRun = if (hydrationPolls in setOf(3, 6, 9, 12)) {
                            SCROLL_AND_EXTRACT_SCRIPT
                        } else {
                            DOM_EXTRACTION_SCRIPT
                        }

                        currentWv.evaluateJavascript(scriptToRun) { rawResult ->
                            if (finished) return@evaluateJavascript
                            val parsed = parseDomScriptPayload(rawResult, currentWv.url.orEmpty())
                            val hasTracks = parsed != null && parsed.tracks.isNotEmpty()

                            if (hasTracks && !settleScheduled) {
                                settleScheduled = true
                                currentWv.postDelayed({
                                    if (finished || webView == null) return@postDelayed
                                    currentWv.evaluateJavascript(SCROLL_AND_EXTRACT_SCRIPT) { settledRaw ->
                                        val settled = parseDomScriptPayload(settledRaw, currentWv.url.orEmpty())
                                        val best = if (settled != null && settled.tracks.size >= (parsed?.tracks?.size ?: 0)) {
                                            settled
                                        } else {
                                            parsed
                                        }
                                        completeOnce(best)
                                    }
                                }, 650L)
                            } else if (hydrationPolls >= 20) {
                                completeOnce(parsed)
                            } else {
                                currentWv.postDelayed(this, 450L)
                            }
                        }
                    }
                })
            }
        }
    }

    private fun parseDomScriptPayload(
        rawEvaluateResult: String?,
        currentWebViewUrl: String
    ): WebViewDomResult? {
        if (rawEvaluateResult.isNullOrBlank() || rawEvaluateResult == "null") return null
        val unwrapped = runCatching {
            json.parseToJsonElement(rawEvaluateResult).jsonPrimitive.contentOrNull
        }.getOrNull() ?: rawEvaluateResult
        val root = runCatching { json.parseToJsonElement(unwrapped) as? JsonObject }.getOrNull()
            ?: return null

        var title = root["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        var artwork = root["artwork"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val description = root["description"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val jsLocationHref = root["href"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val tracksArr = root["tracks"] as? JsonArray ?: JsonArray(emptyList())

        val combinedTracks = mutableListOf<AmazonExtractedTrack>()

        for (elem in tracksArr) {
            val obj = elem as? JsonObject ?: continue
            val t = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val a = obj["artist"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val durStr = obj["duration"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val art = obj["artwork"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (t.isNotBlank() && isLikelyTrackTitleAndArtist(t, a.ifBlank { "Amazon Music" })) {
                combinedTracks.add(
                    AmazonExtractedTrack(
                        title = decodeHtmlEntities(t),
                        artist = decodeHtmlEntities(a.ifBlank { "Amazon Music" }),
                        durationMs = parseClockDurationMs(durStr),
                        artworkUrl = cleanAmazonArtworkUrl(art)
                    )
                )
            }
        }

        val ldBlocks = root["ldJson"] as? JsonArray
        ldBlocks?.forEach { blockElem ->
            val rawLd = blockElem.jsonPrimitive.contentOrNull.orEmpty()
            if (rawLd.isNotBlank()) {
                runCatching { json.parseToJsonElement(rawLd) }.getOrNull()?.let { parsedLd ->
                    collectJsonLdTracks(parsedLd, combinedTracks)
                }
            }
        }

        val apiPayloads = root["apiPayloads"] as? JsonArray
        apiPayloads?.forEach { payloadElem ->
            val rawPayload = payloadElem.jsonPrimitive.contentOrNull.orEmpty()
            if (rawPayload.isNotBlank()) {
                val apiParsed = parseAmazonApiPayloadJson(rawPayload)
                if (title.isBlank() || cleanAmazonTitle(title).isBlank()) {
                    if (apiParsed.title.isNotBlank()) title = apiParsed.title
                }
                if (artwork.isBlank() && apiParsed.artworkUrl.isNotBlank()) {
                    artwork = apiParsed.artworkUrl
                }
                combinedTracks.addAll(apiParsed.tracks)
            }
        }

        val resolvedFinalUrl = jsLocationHref
            .takeIf { it.startsWith("http", ignoreCase = true) }
            ?: currentWebViewUrl

        return WebViewDomResult(
            finalUrl = resolvedFinalUrl,
            title = decodeHtmlEntities(title),
            description = decodeHtmlEntities(description),
            artworkUrl = cleanAmazonArtworkUrl(artwork),
            tracks = deduplicateTracks(combinedTracks)
        )
    }

    internal data class ApiJsonExtraction(
        val title: String,
        val description: String,
        val artworkUrl: String,
        val tracks: List<AmazonExtractedTrack>,
        val nextPageUrls: List<String> = emptyList()
    )

    internal fun parseAmazonApiPayloadJson(rawJson: String): ApiJsonExtraction {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull()
            ?: return ApiJsonExtraction("", "", "", emptyList())
        var foundTitle = ""
        var foundDescription = ""
        var foundArtwork = ""
        val tracks = mutableListOf<AmazonExtractedTrack>()
        val nextPageUrls = mutableListOf<String>()

        fun extractTextField(elem: JsonElement?): String {
            return when (elem) {
                is JsonPrimitive -> elem.contentOrNull?.trim().orEmpty()
                is JsonObject -> elem["text"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: elem["label"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: elem["title"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: (elem["defaultValue"] as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull?.trim()
                    ?: ""
                else -> ""
            }
        }

        fun collectPaginationUrls(elem: JsonElement?) {
            when (elem) {
                is JsonArray -> elem.forEach { collectPaginationUrls(it) }
                is JsonObject -> {
                    val u = elem["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (u.startsWith("https://", ignoreCase = true) && u.contains("skill.music.a2z.com")) {
                        if (u !in nextPageUrls) nextPageUrls.add(u)
                    }
                    elem["onSuccess"]?.let { collectPaginationUrls(it) }
                }
                else -> Unit
            }
        }

        fun walk(node: JsonElement, insideSkippedWidget: Boolean = false) {
            when (node) {
                is JsonArray -> node.forEach { walk(it, insideSkippedWidget) }
                is JsonObject -> {
                    val iface = node["interface"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val isNonTrackWidget = iface.contains("Shoveler", ignoreCase = true) ||
                        iface.contains("Carousel", ignoreCase = true) ||
                        iface.contains("Navigation", ignoreCase = true) ||
                        iface.contains("Banner", ignoreCase = true) ||
                        iface.contains("Upsell", ignoreCase = true) ||
                        iface.contains("Footer", ignoreCase = true) ||
                        iface.contains("Prompt", ignoreCase = true) ||
                        iface.contains("ChromeTemplate", ignoreCase = true) ||
                        iface.contains("MessageTemplate", ignoreCase = true)

                    val skipChildren = insideSkippedWidget || isNonTrackWidget

                    // Extract playlist header metadata from DetailTemplate
                    if (iface.contains("DetailTemplate", ignoreCase = true)) {
                        val headerCandidate = extractTextField(node["headerText"])
                            .ifBlank { extractTextField(node["headerPrimaryText"]) }
                            .ifBlank { (node["templateData"] as? JsonObject)?.get("title")?.let { extractTextField(it) }.orEmpty() }
                        if (cleanAmazonTitle(headerCandidate).isNotBlank()) {
                            foundTitle = headerCandidate
                        }
                        val descCandidate = extractTextField(node["headerSecondaryText"])
                            .ifBlank { (node["templateData"] as? JsonObject)?.get("description")?.let { extractTextField(it) }.orEmpty() }
                        if (descCandidate.isNotBlank() && foundDescription.isBlank()) {
                            foundDescription = descCandidate
                        }
                        val artCandidate = extractTextField(node["headerImage"])
                            .ifBlank { extractTextField(node["backgroundImage"]) }
                        if (artCandidate.startsWith("http", ignoreCase = true) && foundArtwork.isBlank()) {
                            foundArtwork = artCandidate
                        }
                    }

                    // Collect pagination endpoints from track table widgets
                    if (!skipChildren && (iface.contains("TableWidget", ignoreCase = true) || iface.contains("ListWidget", ignoreCase = true))) {
                        collectPaginationUrls(node["onEndOfWidget"])
                    }

                    if (!skipChildren) {
                        val isRowOrTrack = iface.contains("VisualRowItemElement", ignoreCase = true) ||
                            iface.contains("DescriptiveRowItemElement", ignoreCase = true) ||
                            iface.contains("TextRowItemElement", ignoreCase = true) ||
                            iface.contains("TrackRow", ignoreCase = true) ||
                            iface.contains("SongRow", ignoreCase = true)

                        val primaryLinkDeeplink = (node["primaryLink"] as? JsonObject)
                            ?.get("deeplink")?.jsonPrimitive?.contentOrNull.orEmpty()
                        val isCollectionLink = primaryLinkDeeplink.contains("/playlists/", ignoreCase = true) ||
                            primaryLinkDeeplink.contains("/user-playlists/", ignoreCase = true) ||
                            primaryLinkDeeplink.contains("/artists/", ignoreCase = true) ||
                            primaryLinkDeeplink.contains("/genres/", ignoreCase = true)

                        val primary = extractTextField(node["primaryText"])
                        val secondary1 = extractTextField(node["secondaryText1"])
                            .ifBlank { extractTextField(node["secondaryText"]) }
                            .ifBlank { extractTextField(node["artistName"]) }
                        val secondary2 = extractTextField(node["secondaryText2"])
                        val secondary3 = extractTextField(node["secondaryText3"])
                            .ifBlank { extractTextField(node["duration"]) }
                        val itemArt = extractTextField(node["image"])
                            .ifBlank { extractTextField(node["icon"]) }

                        val looksLikeTrackLink = primaryLinkDeeplink.contains("trackAsin", ignoreCase = true) ||
                            primaryLinkDeeplink.contains("/tracks/", ignoreCase = true) ||
                            secondary3.contains(":")

                        if (primary.isNotBlank() &&
                            !isCollectionLink &&
                            (isRowOrTrack || (secondary1.isNotBlank() && looksLikeTrackLink)) &&
                            isLikelyTrackTitleAndArtist(primary, secondary1.ifBlank { "Amazon Music" })
                        ) {
                            tracks.add(
                                AmazonExtractedTrack(
                                    title = decodeHtmlEntities(primary),
                                    artist = decodeHtmlEntities(secondary1.ifBlank { "Amazon Music" }),
                                    albumName = decodeHtmlEntities(secondary2),
                                    durationMs = parseClockDurationMs(secondary3),
                                    artworkUrl = cleanAmazonArtworkUrl(itemArt)
                                )
                            )
                            return
                        }
                    }

                    node.values.forEach { child ->
                        if (child is JsonObject || child is JsonArray) {
                            walk(child, skipChildren)
                        }
                    }
                }
                else -> Unit
            }
        }

        walk(root)
        return ApiJsonExtraction(
            title = decodeHtmlEntities(foundTitle),
            description = decodeHtmlEntities(foundDescription),
            artworkUrl = cleanAmazonArtworkUrl(foundArtwork),
            tracks = deduplicateTracks(tracks),
            nextPageUrls = nextPageUrls
        )
    }

    fun toSongItems(
        tracks: List<AmazonExtractedTrack>,
        playlistTitle: String,
        fallbackArtwork: String
    ): List<SongItem> {
        val defaultArt = fallbackArtwork.ifBlank {
            "https://c.saavncdn.com/editorial/Top50India_20231012110000_500x500.jpg"
        }
        return tracks.mapIndexed { idx, track ->
            val keyHash = "${track.title.lowercase()}|${track.artist.lowercase()}|$idx".hashCode().absoluteValue
            SongItem(
                id = "amazon_trk_$keyHash",
                title = track.title,
                artist = track.artist,
                durationMs = track.durationMs,
                artworkUrl = track.artworkUrl.ifBlank { defaultArt },
                streamUrl = "",
                albumName = track.albumName.ifBlank { playlistTitle.ifBlank { "Amazon Music" } },
                moodCategory = "Imported"
            )
        }
    }

    private fun deduplicateTracks(tracks: List<AmazonExtractedTrack>): List<AmazonExtractedTrack> {
        return tracks.distinctBy { "${it.title.lowercase().trim()}|${it.artist.lowercase().trim()}" }
    }

    internal fun cleanAmazonTitle(raw: String): String {
        val cleaned = decodeHtmlEntities(raw)
            .replace(Regex("""^Check\s+out\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^Listen\s+to\s+(?:the\s+)?""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*[-|•:]\s*Amazon\s+(?:Prime\s+)?Music.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+on\s+Amazon\s+(?:Prime\s+)?Music.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^Amazon\s+(?:Prime\s+)?Music\s*[-:|]\s*""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^Playlist\s*[-:|]\s*""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+playlist$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .trim('"', '\'')
            .trim()

        if (cleaned.isBlank()) return ""
        val lower = cleaned.lowercase()
        if (lower in GENERIC_BLOCKED_TITLES ||
            lower.startsWith("amazon music") ||
            lower.startsWith("amazon prime music") ||
            lower.startsWith("sign in") ||
            lower.startsWith("sign-in")
        ) {
            return ""
        }
        return cleaned
    }

    internal fun cleanAmazonArtworkUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank() || trimmed.startsWith("data:", ignoreCase = true)) return ""
        return trimmed.replace("http://", "https://")
    }

    private fun extractMetaContent(html: String, key: String): String {
        if (html.isBlank()) return ""
        val patterns = listOf(
            Regex("""<meta[^>]+(?:property|name)=["']${Regex.escape(key)}["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']${Regex.escape(key)}["']""", RegexOption.IGNORE_CASE)
        )
        for (pattern in patterns) {
            val hit = pattern.find(html)?.groupValues?.getOrNull(1)?.trim()
            if (!hit.isNullOrBlank()) return decodeHtmlEntities(hit)
        }
        return ""
    }

    private fun extractHtmlTitle(html: String): String {
        if (html.isBlank()) return ""
        return Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    private fun parseIso8601DurationMs(iso: String): Long {
        if (iso.isBlank()) return 210_000L
        val match = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""", RegexOption.IGNORE_CASE).find(iso)
            ?: return 210_000L
        val h = match.groupValues[1].toLongOrNull() ?: 0L
        val m = match.groupValues[2].toLongOrNull() ?: 0L
        val s = match.groupValues[3].toLongOrNull() ?: 0L
        val totalMs = ((h * 3600L) + (m * 60L) + s) * 1000L
        return if (totalMs > 15_000L) totalMs else 210_000L
    }

    private fun parseClockDurationMs(clock: String): Long {
        if (clock.isBlank() || !clock.contains(":")) return 210_000L
        val match = Regex("""(\d{1,2}):(\d{2})(?::(\d{2}))?""").find(clock) ?: return 210_000L
        val p1 = match.groupValues[1].toLongOrNull() ?: return 210_000L
        val p2 = match.groupValues[2].toLongOrNull() ?: return 210_000L
        val p3 = match.groupValues[3].toLongOrNull()
        val totalSec = if (p3 != null) (p1 * 3600L + p2 * 60L + p3) else (p1 * 60L + p2)
        return if (totalSec > 15L) totalSec * 1000L else 210_000L
    }

    private fun decodeJsonEscapes(text: String): String {
        return text
            .replace("\\u0026", "&")
            .replace("\\u0027", "'")
            .replace("\\/", "/")
            .replace("\\\"", "\"")
    }

    private fun decodeHtmlEntities(text: String): String {
        return text
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&#x3D;", "=")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .trim()
    }

    private val API_SPY_SCRIPT = """
        (function() {
          try {
            if (window.__echoicSpyInstalled) return;
            window.__echoicSpyInstalled = true;
            window.__echoicApiPayloads = window.__echoicApiPayloads || [];
            window.__echoicAccumTracks = window.__echoicAccumTracks || [];
            window.__echoicSeenTrackKeys = window.__echoicSeenTrackKeys || {};

            var origFetch = window.fetch;
            if (origFetch) {
              window.fetch = function() {
                var arg0 = arguments[0];
                var url = (arg0 && arg0.url) ? String(arg0.url) : String(arg0 || '');
                return origFetch.apply(this, arguments).then(function(resp) {
                  try {
                    if (url.indexOf('a2z.com') !== -1 || url.indexOf('music.amazon') !== -1) {
                      resp.clone().text().then(function(txt) {
                        if (txt && txt.length > 80 && txt.length < 2500000 && window.__echoicApiPayloads.length < 18) {
                          window.__echoicApiPayloads.push(txt);
                        }
                      }).catch(function() {});
                    }
                  } catch (e) {}
                  return resp;
                });
              };
            }

            var origOpen = XMLHttpRequest.prototype.open;
            var origSend = XMLHttpRequest.prototype.send;
            XMLHttpRequest.prototype.open = function(method, url) {
              this.__echoicUrl = String(url || '');
              return origOpen.apply(this, arguments);
            };
            XMLHttpRequest.prototype.send = function() {
              this.addEventListener('load', function() {
                try {
                  var u = this.__echoicUrl || '';
                  if ((u.indexOf('a2z.com') !== -1 || u.indexOf('music.amazon') !== -1) &&
                      typeof this.responseText === 'string' &&
                      this.responseText.length > 80 &&
                      this.responseText.length < 2500000 &&
                      window.__echoicApiPayloads.length < 18) {
                    window.__echoicApiPayloads.push(this.responseText);
                  }
                } catch (e) {}
              });
              return origSend.apply(this, arguments);
            };
          } catch (e) {}
        })();
    """.trimIndent()

    private val DOM_EXTRACTION_SCRIPT_BODY = """
          try {
            window.__echoicAccumTracks = window.__echoicAccumTracks || [];
            window.__echoicSeenTrackKeys = window.__echoicSeenTrackKeys || {};

            function queryAllDeep(root, selector) {
              var out = [];
              if (!root) return out;
              try {
                if (root.querySelectorAll) {
                  var direct = root.querySelectorAll(selector);
                  for (var i = 0; i < direct.length; i++) out.push(direct[i]);
                }
              } catch (e) {}
              var children = root.querySelectorAll ? root.querySelectorAll('*') : [];
              for (var j = 0; j < children.length; j++) {
                if (children[j].shadowRoot) {
                  out = out.concat(queryAllDeep(children[j].shadowRoot, selector));
                }
              }
              return out;
            }

            function deepText(el) {
              if (!el) return '';
              var attrTitle = el.getAttribute ? (el.getAttribute('title') || el.getAttribute('primary-text') || el.getAttribute('aria-label') || '') : '';
              var directText = (el.textContent || '').trim();
              if (directText) return directText;
              if (attrTitle && attrTitle.trim()) return attrTitle.trim();
              if (el.shadowRoot) {
                var srNodes = el.shadowRoot.querySelectorAll('a, span, div, music-link');
                for (var k = 0; k < srNodes.length; k++) {
                  var nested = deepText(srNodes[k]);
                  if (nested) return nested;
                }
              }
              return '';
            }

            var ogTitleEl = document.querySelector('meta[property="og:title"]');
            var ogDescEl = document.querySelector('meta[property="og:description"]') || document.querySelector('meta[name="description"]');
            var ogImgEl = document.querySelector('meta[property="og:image"]');

            var header = queryAllDeep(document, 'music-detail-header, music-playlist-header, music-hero-header')[0];
            var h1El = '';
            if (header) {
              h1El = header.getAttribute('headline') || header.getAttribute('primary-text') || '';
              if (!h1El && header.shadowRoot) {
                var srH1 = header.shadowRoot.querySelector('h1, [class*="headline"], [part="headline"]');
                if (srH1) h1El = deepText(srH1);
              }
              if (!h1El) {
                var slotH1 = header.querySelector('h1, [slot="headline"]');
                if (slotH1) h1El = deepText(slotH1);
              }
            }
            if (!h1El) {
              var deepH1s = queryAllDeep(document, 'h1');
              for (var h = 0; h < deepH1s.length; h++) {
                var candidateH1 = deepText(deepH1s[h]);
                if (candidateH1 && candidateH1.toLowerCase().indexOf('amazon music') === -1) {
                  h1El = candidateH1;
                  break;
                }
              }
            }

            var title = (h1El || (ogTitleEl ? ogTitleEl.getAttribute('content') : '') || document.title || '').trim();
            var description = (ogDescEl ? ogDescEl.getAttribute('content') : '') || '';
            var artwork = (header && (header.getAttribute('image-src') || header.getAttribute('src'))) || '';
            if (!artwork && header && header.shadowRoot) {
              var hdrImg = header.shadowRoot.querySelector('music-image, img');
              if (hdrImg) artwork = hdrImg.getAttribute('src') || hdrImg.getAttribute('image-src') || '';
            }
            if (!artwork && ogImgEl) artwork = ogImgEl.getAttribute('content') || '';

            var rows = queryAllDeep(
              document,
              'music-image-row, music-text-row, [data-testid*="track"], [data-testid*="row"], [role="row"]'
            );

            for (var r = 0; r < rows.length; r++) {
              var row = rows[r];
              var t = row.getAttribute('primary-text') || '';
              var a = row.getAttribute('secondary-text-1') || row.getAttribute('secondary-text') || '';
              var dur = row.getAttribute('secondary-text-3') || '';
              var art = row.getAttribute('image-src') || '';

              if (!t) {
                var lightTitle = row.querySelector('[slot="col1"] music-link, [slot="col1"] a, [slot="col1"] span, .col1 music-link, .col1 a, [data-testid*="title"], a[href*="/tracks/"], a[href*="trackAsin"]');
                if (lightTitle) t = deepText(lightTitle);
              }
              if (!a) {
                var lightArtist = row.querySelector('[slot="col2"] music-link, [slot="col2"] a, [slot="col2"] span, .col2 music-link, .col2 a, [data-testid*="artist"], a[href*="/artists/"]');
                if (lightArtist) a = deepText(lightArtist);
              }
              if (!dur) {
                var lightDur = row.querySelector('[slot="col4"], .col4, [data-testid*="duration"]');
                if (lightDur) dur = deepText(lightDur);
              }
              if (!art) {
                var lightImg = row.querySelector('music-image, img');
                if (lightImg) art = lightImg.getAttribute('src') || lightImg.getAttribute('image-src') || '';
              }

              if ((!t || !a) && row.shadowRoot) {
                if (!t) {
                  var srTitle = row.shadowRoot.querySelector('.col1 music-link, .col1 a, .col1 span, [part*="primary"], [class*="title"]');
                  if (srTitle) t = deepText(srTitle);
                }
                if (!a) {
                  var srArtist = row.shadowRoot.querySelector('.col2 music-link, .col2 a, .col2 span, [part*="secondary"], [class*="artist"]');
                  if (srArtist) a = deepText(srArtist);
                }
                if (!dur) {
                  var srDur = row.shadowRoot.querySelector('.col4, .duration, [class*="duration"]');
                  if (srDur) dur = deepText(srDur);
                }
                if (!art) {
                  var srImg = row.shadowRoot.querySelector('music-image, img');
                  if (srImg) art = srImg.getAttribute('src') || srImg.getAttribute('image-src') || '';
                }
              }

              if (!t) {
                var links = row.querySelectorAll('music-link, a');
                if (links.length > 0) t = deepText(links[0]);
                if (!a && links.length > 1) a = deepText(links[1]);
              }

              var lowerT = (t || '').trim().toLowerCase();
              if (t && lowerT !== 'title' && lowerT !== 'song' && lowerT !== '#' && lowerT !== 'track' && lowerT !== 'album') {
                var key = lowerT + '|' + (a || '').trim().toLowerCase();
                if (!window.__echoicSeenTrackKeys[key]) {
                  window.__echoicSeenTrackKeys[key] = true;
                  window.__echoicAccumTracks.push({
                    title: t.trim(),
                    artist: (a || '').trim(),
                    duration: (dur || '').trim(),
                    artwork: (art || '').trim()
                  });
                }
              }
            }

            var ldJson = [];
            var ldEls = document.querySelectorAll('script[type="application/ld+json"]');
            for (var l = 0; l < ldEls.length; l++) {
              if (ldEls[l].textContent) ldJson.push(ldEls[l].textContent);
            }

            return JSON.stringify({
              href: window.location ? String(window.location.href || '') : '',
              title: title,
              description: description,
              artwork: artwork,
              tracks: window.__echoicAccumTracks,
              ldJson: ldJson,
              apiPayloads: window.__echoicApiPayloads || []
            });
          } catch (err) {
            return JSON.stringify({
              href: '',
              title: '',
              description: '',
              artwork: '',
              tracks: window.__echoicAccumTracks || [],
              ldJson: [],
              apiPayloads: window.__echoicApiPayloads || []
            });
          }
    """.trimIndent()

    private val DOM_EXTRACTION_SCRIPT = """
        (function() {
        $DOM_EXTRACTION_SCRIPT_BODY
        })();
    """.trimIndent()

    private val SCROLL_AND_EXTRACT_SCRIPT = """
        (function() {
          try {
            window.scrollBy(0, 950);
            var scrollers = document.querySelectorAll('main, [role="main"], .hydrated, music-container, [style*="overflow"]');
            for (var s = 0; s < scrollers.length; s++) {
              if (scrollers[s] && scrollers[s].scrollHeight > scrollers[s].clientHeight) {
                scrollers[s].scrollTop += 950;
              }
            }
          } catch (e) {}
        $DOM_EXTRACTION_SCRIPT_BODY
        })();
    """.trimIndent()
}
