package com.example.data.remote

import com.example.data.model.PlaylistItem
import com.example.data.model.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * 100% client-side SoundCloud search, stream resolution, and playlist/track import engine.
 * - Dynamically discovers SoundCloud's public web `client_id` from soundcloud.com JS assets (no hardcoded keys).
 * - Resolves progressive MP3/AAC streams directly on-device and filters out 30s Go+ preview snippets (`policy == "SNIP"`).
 * - Supports public track & playlist (`sets`) URLs as well as live search.
 */
object SoundCloudExtractor {

    const val TRACK_ID_PREFIX = "sc_trk_"
    const val PLAYLIST_ID_PREFIX = "imported_sc_"

    private const val API_V2_BASE = "https://api-v2.soundcloud.com"
    private const val CLIENT_ID_TTL_MS = 12L * 60L * 60L * 1000L
    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Volatile
    private var cachedClientId: String? = null

    @Volatile
    private var cachedClientIdFetchedAtMs: Long = 0L

    private val clientIdLock = Any()

    // songId ("sc_trk_<id>") -> progressive transcoding endpoint URL
    private val progressiveTranscodingCache = ConcurrentHashMap<String, String>()

    // songId ("sc_trk_<id>") -> true if SoundCloud only provides a 30s snippet (Go+)
    private val snippetOnlyTrackIds = ConcurrentHashMap.newKeySet<String>()

    private val scriptSrcRegex = Regex(
        """<script[^>]+src=["'](https://a-v2\.sndcdn\.com/assets/[^"']+\.js)["']""",
        RegexOption.IGNORE_CASE
    )
    private val clientIdPatterns = listOf(
        Regex("""client_id\s*:\s*["']([a-zA-Z0-9]{20,40})["']"""),
        Regex("""["']client_id["']\s*:\s*["']([a-zA-Z0-9]{20,40})["']"""),
        Regex("""client_id=([a-zA-Z0-9]{20,40})""")
    )

    private val reservedRootSegments = setOf(
        "discover", "stream", "search", "charts", "upload", "you", "feed",
        "messages", "notifications", "settings", "stations", "people", "tags", "pages"
    )

    fun isSoundCloudUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("soundcloud.com") || lower.contains("snd.sc")
    }

    fun isSoundCloudPlaylistUrl(url: String): Boolean {
        val lower = url.lowercase()
        return isSoundCloudUrl(lower) && lower.contains("/sets/")
    }

    fun isSoundCloudTrackUrl(url: String): Boolean {
        val lower = url.lowercase()
        if (!isSoundCloudUrl(lower)) return false
        if (lower.contains("/sets/") || lower.contains("on.soundcloud.com") || lower.contains("snd.sc")) {
            return false
        }
        val path = lower
            .substringAfter("soundcloud.com", "")
            .substringBefore("?")
            .substringBefore("#")
            .trim('/')
        val segments = path.split('/').filter { it.isNotBlank() }
        if (segments.size < 2) return false
        if (segments.first() in reservedRootSegments) return false
        return segments[1] !in setOf("tracks", "albums", "sets", "reposts", "likes", "popular-tracks")
    }

    fun isSoundCloudTrackId(songId: String): Boolean = songId.startsWith(TRACK_ID_PREFIX)

    fun extractNumericTrackId(songId: String): String? =
        songId.removePrefix(TRACK_ID_PREFIX).takeIf { it.isNotBlank() && it.all(Char::isDigit) }

    fun normalizeArtworkUrl(rawUrl: String?): String {
        val clean = rawUrl?.trim().orEmpty()
        if (clean.isBlank()) return ""
        return clean
            .replace("-large.", "-t500x500.")
            .replace("-t200x200.", "-t500x500.")
            .replace("-t300x300.", "-t500x500.")
            .replace("-badge.", "-t500x500.")
            .replace("-small.", "-t500x500.")
            .replace("-tiny.", "-t500x500.")
            .replace("-mini.", "-t500x500.")
    }

    fun extractClientIdFromScript(jsContent: String): String? {
        if (jsContent.isBlank()) return null
        for (pattern in clientIdPatterns) {
            val match = pattern.find(jsContent)?.groupValues?.getOrNull(1)
            if (!match.isNullOrBlank()) {
                return match
            }
        }
        return null
    }

    fun invalidateClientId() {
        synchronized(clientIdLock) {
            cachedClientId = null
            cachedClientIdFetchedAtMs = 0L
        }
    }

    suspend fun discoverClientId(forceRefresh: Boolean = false): String? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            cachedClientId?.let { existing ->
                if (now - cachedClientIdFetchedAtMs < CLIENT_ID_TTL_MS) {
                    return@withContext existing
                }
            }
        }

        val discovered = runCatching {
            val homeHtml = httpGet("https://soundcloud.com") ?: return@runCatching null
            extractClientIdFromScript(homeHtml)?.let { return@runCatching it }

            val scriptUrls = scriptSrcRegex.findAll(homeHtml)
                .map { it.groupValues[1] }
                .toList()
                .reversed()
                .take(8)

            for (scriptUrl in scriptUrls) {
                val jsBody = httpGet(scriptUrl) ?: continue
                val found = extractClientIdFromScript(jsBody)
                if (!found.isNullOrBlank()) {
                    return@runCatching found
                }
            }
            null
        }.getOrNull()

        if (!discovered.isNullOrBlank()) {
            synchronized(clientIdLock) {
                cachedClientId = discovered
                cachedClientIdFetchedAtMs = System.currentTimeMillis()
            }
        }
        discovered
    }

    suspend fun searchTracks(query: String, limit: Int = 15): List<SongItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val body = apiGetWithClientId(
            "$API_V2_BASE/search/tracks?q=${urlEncode(trimmed)}&limit=${limit.coerceIn(1, 30)}&offset=0"
        ) ?: return@withContext emptyList()
        parseSearchTracksJson(body)
    }

    suspend fun searchPlaylists(query: String, limit: Int = 8): List<PlaylistItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val body = apiGetWithClientId(
            "$API_V2_BASE/search/playlists_without_albums?q=${urlEncode(trimmed)}&limit=${limit.coerceIn(1, 20)}&offset=0"
        ) ?: return@withContext emptyList()
        parseSearchPlaylistsJson(body)
    }

    /**
     * Resolves a direct progressive audio stream URL (MP3/AAC) for a SoundCloud track ID.
     * Returns `null` if the track is Go+ preview-only (`SNIP`) or unavailable so the caller can fall back cleanly.
     */
    suspend fun resolveStreamUrl(songId: String): String? = withContext(Dispatchers.IO) {
        if (!isSoundCloudTrackId(songId)) return@withContext null
        if (songId in snippetOnlyTrackIds) return@withContext null

        var transcodingUrl = progressiveTranscodingCache[songId]
        if (transcodingUrl.isNullOrBlank()) {
            val numericId = extractNumericTrackId(songId) ?: return@withContext null
            val trackJson = apiGetWithClientId("$API_V2_BASE/tracks/$numericId") ?: return@withContext null
            val trackObj = runCatching { json.parseToJsonElement(trackJson).objOrNull() }.getOrNull()
                ?: return@withContext null
            parseTrackObject(trackObj)
            if (songId in snippetOnlyTrackIds) return@withContext null
            transcodingUrl = progressiveTranscodingCache[songId]
        }

        if (transcodingUrl.isNullOrBlank()) return@withContext null
        val streamJson = apiGetWithClientId(transcodingUrl) ?: return@withContext null
        val streamObj = runCatching { json.parseToJsonElement(streamJson).objOrNull() }.getOrNull()
            ?: return@withContext null
        streamObj["url"].strOrNull()?.takeIf { it.startsWith("http", ignoreCase = true) }
    }

    suspend fun fetchTrack(url: String): SongItem? = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return@withContext null
        val resolveBody = apiGetWithClientId(
            "$API_V2_BASE/resolve?url=${urlEncode(cleanUrl)}"
        ) ?: return@withContext null
        val obj = runCatching { json.parseToJsonElement(resolveBody).objOrNull() }.getOrNull()
            ?: return@withContext null
        if (!obj["kind"].strOrNull().equals("track", ignoreCase = true)) {
            return@withContext null
        }
        parseTrackObject(obj)
    }

    suspend fun fetchPlaylist(url: String, fallbackTitleHint: String = ""): PlaylistItem? = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return@withContext null
        val resolveBody = apiGetWithClientId(
            "$API_V2_BASE/resolve?url=${urlEncode(cleanUrl)}"
        ) ?: return@withContext null
        val rootObj = runCatching { json.parseToJsonElement(resolveBody).objOrNull() }.getOrNull()
            ?: return@withContext null
        val kind = rootObj["kind"].strOrNull().orEmpty()

        if (kind.equals("track", ignoreCase = true)) {
            val single = parseTrackObject(rootObj) ?: return@withContext null
            return@withContext PlaylistItem(
                id = "${PLAYLIST_ID_PREFIX}track_${extractNumericTrackId(single.id) ?: single.id.hashCode()}",
                title = single.title,
                subtitle = "SoundCloud • 1 song",
                artworkUrl = single.artworkUrl,
                category = "Imported",
                sourcePlatform = "SoundCloud",
                remotePlaylistId = cleanUrl,
                searchFallbackQuery = "${single.title} ${single.artist}".trim(),
                trackCount = 1,
                preloadedTracks = listOf(single)
            )
        }

        val parsed = parsePlaylistResolveJson(resolveBody, cleanUrl, fallbackTitleHint)
            ?: return@withContext null

        // Hydrate any stub track IDs that SoundCloud omitted full metadata for
        val rawTrackEntries = rootObj["tracks"].arrOrNull().orEmpty()
        val stubIds = rawTrackEntries.mapNotNull { el ->
            val obj = el.objOrNull() ?: return@mapNotNull null
            val hasTitle = !obj["title"].strOrNull().isNullOrBlank()
            if (hasTitle) null else obj["id"].longValOrNull()?.toString()
        }

        if (stubIds.isEmpty()) {
            return@withContext parsed
        }

        val hydratedTracks = mutableListOf<SongItem>()
        hydratedTracks.addAll(parsed.preloadedTracks)
        val seenIds = hydratedTracks.map { it.id }.toMutableSet()

        for (chunk in stubIds.chunked(40)) {
            val batchJson = apiGetWithClientId(
                "$API_V2_BASE/tracks?ids=${chunk.joinToString(",")}"
            ) ?: continue
            val batchArray = runCatching { json.parseToJsonElement(batchJson).arrOrNull() }.getOrNull().orEmpty()
            for (el in batchArray) {
                val track = el.objOrNull()?.let { parseTrackObject(it) } ?: continue
                if (seenIds.add(track.id)) {
                    hydratedTracks.add(track)
                }
            }
        }

        val finalArt = parsed.artworkUrl.ifBlank {
            hydratedTracks.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl.orEmpty()
        }

        parsed.copy(
            artworkUrl = finalArt,
            subtitle = "SoundCloud • ${hydratedTracks.size} songs",
            trackCount = hydratedTracks.size,
            preloadedTracks = hydratedTracks
        )
    }

    internal fun parseSearchTracksJson(rawJson: String): List<SongItem> {
        val root = runCatching { json.parseToJsonElement(rawJson).objOrNull() }.getOrNull()
            ?: return emptyList()
        val collection = root["collection"].arrOrNull().orEmpty()
        return collection.mapNotNull { el ->
            el.objOrNull()?.let { parseTrackObject(it) }
        }
    }

    internal fun parseSearchPlaylistsJson(rawJson: String): List<PlaylistItem> {
        val root = runCatching { json.parseToJsonElement(rawJson).objOrNull() }.getOrNull()
            ?: return emptyList()
        val collection = root["collection"].arrOrNull().orEmpty()
        return collection.mapNotNull { el ->
            val obj = el.objOrNull() ?: return@mapNotNull null
            val id = obj["id"].longValOrNull()?.toString() ?: return@mapNotNull null
            val title = obj["title"].strOrNull()?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val permalink = obj["permalink_url"].strOrNull().orEmpty()
            val trackCount = obj["track_count"].longValOrNull()?.toInt() ?: 0
            val tracks = obj["tracks"].arrOrNull().orEmpty().mapNotNull { t ->
                t.objOrNull()?.let { parseTrackObject(it) }
            }
            val artwork = normalizeArtworkUrl(
                obj["artwork_url"].strOrNull()
                    ?: tracks.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl
                    ?: obj["user"].objOrNull()?.get("avatar_url").strOrNull()
            )
            PlaylistItem(
                id = "${PLAYLIST_ID_PREFIX}$id",
                title = title,
                subtitle = "SoundCloud • ${trackCount.coerceAtLeast(tracks.size)} songs",
                artworkUrl = artwork,
                category = "SoundCloud",
                sourcePlatform = "SoundCloud",
                remotePlaylistId = permalink.ifBlank { id },
                searchFallbackQuery = title,
                trackCount = trackCount.coerceAtLeast(tracks.size),
                preloadedTracks = tracks
            )
        }
    }

    internal fun parsePlaylistResolveJson(
        rawJson: String,
        sourceUrl: String,
        fallbackTitleHint: String = ""
    ): PlaylistItem? {
        val root = runCatching { json.parseToJsonElement(rawJson).objOrNull() }.getOrNull()
            ?: return null
        val playlistId = root["id"].longValOrNull()?.toString()
            ?: sourceUrl.hashCode().toUInt().toString()
        val title = root["title"].strOrNull()?.trim()?.takeIf { it.isNotBlank() }
            ?: fallbackTitleHint.ifBlank { "SoundCloud Playlist" }
        val creator = root["user"].objOrNull()?.get("username").strOrNull().orEmpty()
        val tracks = root["tracks"].arrOrNull().orEmpty().mapNotNull { el ->
            el.objOrNull()?.let { parseTrackObject(it) }
        }
        val totalCount = root["track_count"].longValOrNull()?.toInt() ?: tracks.size
        val artwork = normalizeArtworkUrl(
            root["artwork_url"].strOrNull()
                ?: tracks.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl
                ?: root["user"].objOrNull()?.get("avatar_url").strOrNull()
        )
        val subtitle = buildString {
            append("SoundCloud")
            if (creator.isNotBlank()) append(" • $creator")
            val displayCount = totalCount.coerceAtLeast(tracks.size)
            if (displayCount > 0) append(" • $displayCount songs")
        }

        return PlaylistItem(
            id = "${PLAYLIST_ID_PREFIX}$playlistId",
            title = title,
            subtitle = subtitle,
            artworkUrl = artwork,
            category = "Imported",
            sourcePlatform = "SoundCloud",
            remotePlaylistId = root["permalink_url"].strOrNull()?.takeIf { it.isNotBlank() } ?: sourceUrl,
            searchFallbackQuery = title,
            trackCount = totalCount.coerceAtLeast(tracks.size),
            preloadedTracks = tracks
        )
    }

    private fun parseTrackObject(obj: JsonObject): SongItem? {
        val numericId = obj["id"].longValOrNull() ?: return null
        val title = obj["title"].strOrNull()?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val userObj = obj["user"].objOrNull()
        val artist = obj["publisher_metadata"].objOrNull()?.get("artist").strOrNull()
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: userObj?.get("username").strOrNull()?.trim()?.takeIf { it.isNotBlank() }
            ?: "SoundCloud Artist"
        val durationMs = obj["full_duration"].longValOrNull()
            ?: obj["duration"].longValOrNull()
            ?: 180_000L
        val playbackDurationMs = obj["duration"].longValOrNull() ?: durationMs
        val artworkUrl = normalizeArtworkUrl(
            obj["artwork_url"].strOrNull()
                ?: userObj?.get("avatar_url").strOrNull()
        )
        val songId = "$TRACK_ID_PREFIX$numericId"

        val policy = obj["policy"].strOrNull().orEmpty()
        val transcodings = obj["media"].objOrNull()?.get("transcodings").arrOrNull().orEmpty()

        val progressiveTranscoding = transcodings
            .mapNotNull { it.objOrNull() }
            .filter { t ->
                val formatObj = t["format"].objOrNull()
                val protocol = formatObj?.get("protocol").strOrNull().orEmpty()
                val snipped = t["snipped"].boolOrNull() == true
                protocol.equals("progressive", ignoreCase = true) && !snipped
            }
            .sortedByDescending { t ->
                val mime = t["format"].objOrNull()?.get("mime_type").strOrNull().orEmpty().lowercase()
                when {
                    mime.contains("mpeg") -> 3
                    mime.contains("mp4") || mime.contains("aac") -> 2
                    else -> 1
                }
            }
            .firstOrNull()

        val isSnippetOnly = policy.equals("SNIP", ignoreCase = true) ||
            (durationMs > 60_000L && playbackDurationMs in 1L..35_000L && progressiveTranscoding == null)

        val progressiveUrl = progressiveTranscoding?.get("url").strOrNull()
        if (isSnippetOnly) {
            snippetOnlyTrackIds.add(songId)
            progressiveTranscodingCache.remove(songId)
        } else if (!progressiveUrl.isNullOrBlank()) {
            snippetOnlyTrackIds.remove(songId)
            progressiveTranscodingCache[songId] = progressiveUrl
        }

        val genre = obj["genre"].strOrNull()?.trim().orEmpty()

        return SongItem(
            id = songId,
            title = title,
            artist = artist,
            durationMs = durationMs.coerceAtLeast(1_000L),
            artworkUrl = artworkUrl,
            streamUrl = "",
            albumName = genre.ifBlank { "SoundCloud" },
            moodCategory = "SoundCloud"
        )
    }

    private suspend fun apiGetWithClientId(urlWithoutClientId: String): String? {
        var clientId = discoverClientId(forceRefresh = false) ?: return null
        val firstResult = executeGetWithStatus(appendClientId(urlWithoutClientId, clientId))
        if (firstResult.code == 401 || firstResult.code == 403) {
            invalidateClientId()
            clientId = discoverClientId(forceRefresh = true) ?: return null
            val retryResult = executeGetWithStatus(appendClientId(urlWithoutClientId, clientId))
            return if (retryResult.isSuccessful) retryResult.body else null
        }
        return if (firstResult.isSuccessful) firstResult.body else null
    }

    private fun appendClientId(url: String, clientId: String): String {
        val sep = if (url.contains('?')) '&' else '?'
        return "$url${sep}client_id=$clientId"
    }

    private data class HttpResult(val code: Int, val body: String?) {
        val isSuccessful: Boolean get() = code in 200..299 && !body.isNullOrBlank()
    }

    private fun executeGetWithStatus(url: String): HttpResult {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Accept", "application/json, text/plain, */*")
                .header("Origin", "https://soundcloud.com")
                .header("Referer", "https://soundcloud.com/")
                .build()
            client.newCall(request).execute().use { response ->
                HttpResult(response.code, response.body?.string())
            }
        }.getOrDefault(HttpResult(-1, null))
    }

    private fun httpGet(url: String): String? {
        val res = executeGetWithStatus(url)
        return if (res.isSuccessful) res.body else null
    }

    private fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun JsonElement?.objOrNull(): JsonObject? = runCatching { this?.jsonObject }.getOrNull()
    private fun JsonElement?.arrOrNull(): JsonArray? = runCatching { this?.jsonArray }.getOrNull()
    private fun JsonElement?.strOrNull(): String? = runCatching { this?.jsonPrimitive?.contentOrNull }.getOrNull()
    private fun JsonElement?.longValOrNull(): Long? = runCatching { this?.jsonPrimitive?.longOrNull }.getOrNull()
    private fun JsonElement?.boolOrNull(): Boolean? = runCatching { this?.jsonPrimitive?.booleanOrNull }.getOrNull()
}
