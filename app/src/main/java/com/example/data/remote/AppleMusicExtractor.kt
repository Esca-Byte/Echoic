package com.example.data.remote

import com.example.data.model.PlaylistItem
import com.example.data.model.SongItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 100% client-side Apple Music playlist, album, and song extractor.
 * - Albums & songs use Apple's official public iTunes Lookup JSON API (fast & reliable)
 * - Public playlists parse JSON-LD (`MusicPlaylist`) and `serialized-server-data` from music.apple.com HTML
 */
object AppleMusicExtractor {

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val applePlaylistIdRegex = Regex("""/playlist/(?:[^/?#]+/)?(pl\.[a-zA-Z0-9._-]+)""", RegexOption.IGNORE_CASE)
    private val appleAlbumIdRegex = Regex("""/album/(?:[^/?#]+/)?(\d{5,})""", RegexOption.IGNORE_CASE)
    private val appleSongIdRegex = Regex("""/song/(?:[^/?#]+/)?(\d{5,})""", RegexOption.IGNORE_CASE)
    private val appleTrackQueryParamRegex = Regex("""[?&]i=(\d{5,})""", RegexOption.IGNORE_CASE)
    private val jsonLdScriptRegex = Regex(
        """<script[^>]*type=["']application/ld\+json["'][^>]*>([\s\S]*?)</script>""",
        RegexOption.IGNORE_CASE
    )
    private val serializedDataScriptRegex = Regex(
        """<script[^>]*id=["']serialized-server-data["'][^>]*>([\s\S]*?)</script>""",
        RegexOption.IGNORE_CASE
    )
    private val ogTitleRegex = Regex(
        """<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val ogImageRegex = Regex(
        """<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val isoDurationRegex = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""", RegexOption.IGNORE_CASE)

    fun isAppleMusicUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("music.apple.com") || lower.contains("itunes.apple.com")
    }

    fun isAppleMusicTrackUrl(url: String): Boolean {
        val lower = url.lowercase()
        return isAppleMusicUrl(lower) && (
            lower.contains("/song/") ||
                appleTrackQueryParamRegex.containsMatchIn(url)
            )
    }

    fun isAppleMusicPlaylistOrAlbumUrl(url: String): Boolean {
        val lower = url.lowercase()
        return isAppleMusicUrl(lower) &&
            !isAppleMusicTrackUrl(url) &&
            (lower.contains("/playlist/") || lower.contains("/album/"))
    }

    fun extractTrackId(url: String): String? {
        return appleTrackQueryParamRegex.find(url)?.groupValues?.getOrNull(1)
            ?: appleSongIdRegex.find(url)?.groupValues?.getOrNull(1)
    }

    fun extractAlbumId(url: String): String? {
        return appleAlbumIdRegex.find(url)?.groupValues?.getOrNull(1)
    }

    fun extractPlaylistId(url: String): String? {
        return applePlaylistIdRegex.find(url)?.groupValues?.getOrNull(1)
    }

    fun extractSlugTitle(url: String): String {
        val path = url.substringBefore("?").trimEnd('/')
        val segments = path.split('/').filter { it.isNotBlank() }
        val markerIdx = segments.indexOfFirst {
            it.equals("playlist", ignoreCase = true) ||
                it.equals("album", ignoreCase = true) ||
                it.equals("song", ignoreCase = true)
        }
        val slug = if (markerIdx >= 0 && markerIdx + 1 < segments.size) {
            segments[markerIdx + 1]
        } else {
            ""
        }
        if (slug.isBlank() || slug.startsWith("pl.", ignoreCase = true) || slug.all(Char::isDigit)) {
            return ""
        }
        return slug.replace('-', ' ').replace('_', ' ').trim()
            .split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
    }

    /**
     * Resolves a single Apple Music song link (e.g. `music.apple.com/.../album/...?i=12345` or `/song/.../12345`).
     */
    fun fetchTrackFromUrl(url: String): SongItem? {
        val trackId = extractTrackId(url)
        if (!trackId.isNullOrBlank()) {
            val lookupJson = httpGet("https://itunes.apple.com/lookup?id=$trackId")
            val fromLookup = parseItunesLookupTracks(lookupJson).firstOrNull()
            if (fromLookup != null) return fromLookup
        }

        val html = httpGet(url)
        if (html.isNotBlank()) {
            val parsed = parseAppleMusicHtml(html, sourceUrl = url)
            if (parsed != null && parsed.preloadedTracks.isNotEmpty()) {
                return parsed.preloadedTracks.first()
            }
            val ogTitle = decodeHtml(ogTitleRegex.find(html)?.groupValues?.getOrNull(1).orEmpty())
                .removeSuffix(" on Apple Music")
                .removeSuffix(" - Apple Music")
                .trim()
            if (ogTitle.isNotBlank()) {
                val parts = ogTitle.split(" by ", limit = 2)
                val title = parts.first().trim()
                val artist = parts.getOrNull(1)?.substringBefore(" on ")?.trim().orEmpty().ifBlank { "Apple Music" }
                val art = normalizeAppleArtworkUrl(ogImageRegex.find(html)?.groupValues?.getOrNull(1).orEmpty())
                return SongItem(
                    id = "apple_trk_${trackId ?: title.hashCode().toUInt()}",
                    title = title,
                    artist = artist,
                    durationMs = 210_000L,
                    artworkUrl = art,
                    albumName = "Apple Music",
                    moodCategory = "Imported"
                )
            }
        }
        return null
    }

    /**
     * Extracts a public Apple Music playlist or album into a full [PlaylistItem] with track metadata.
     */
    fun fetchPlaylistOrAlbum(url: String, fallbackTitleHint: String = ""): PlaylistItem? {
        val cleanUrl = url.trim()
        val albumId = extractAlbumId(cleanUrl)
        val playlistId = extractPlaylistId(cleanUrl)

        // 1. Albums: Apple's official iTunes Lookup API returns complete tracklists cleanly
        if (playlistId == null && !albumId.isNullOrBlank()) {
            val lookupJson = httpGet("https://itunes.apple.com/lookup?id=$albumId&entity=song&limit=200")
            val albumPlaylist = parseItunesAlbumLookup(lookupJson, albumId, fallbackTitleHint)
            if (albumPlaylist != null && albumPlaylist.preloadedTracks.isNotEmpty()) {
                return albumPlaylist
            }
        }

        // 2. Public Playlists (or Album fallback): Parse music.apple.com HTML
        val html = httpGet(cleanUrl)
        if (html.isNotBlank()) {
            val parsed = parseAppleMusicHtml(html, sourceUrl = cleanUrl, fallbackTitleHint = fallbackTitleHint)
            if (parsed != null && parsed.preloadedTracks.isNotEmpty()) {
                return parsed
            }
        }
        return null
    }

    internal fun parseItunesLookupTracks(rawJson: String): List<SongItem> {
        if (rawJson.isBlank()) return emptyList()
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return emptyList()
        val results = root["results"]?.jsonArray ?: return emptyList()
        return results.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val wrapperType = obj["wrapperType"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val kind = obj["kind"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (wrapperType != "track" && kind != "song") return@mapNotNull null
            val title = obj["trackName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val artist = obj["artistName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isBlank()) return@mapNotNull null
            val trackId = obj["trackId"]?.jsonPrimitive?.contentOrNull.orEmpty()
                .ifBlank { "${title}_${artist}".hashCode().toUInt().toString() }
            val durationMs = obj["trackTimeMillis"]?.jsonPrimitive?.longOrNull
                ?.takeIf { it > 10_000L } ?: 210_000L
            val art = normalizeAppleArtworkUrl(
                obj["artworkUrl100"]?.jsonPrimitive?.contentOrNull
                    ?: obj["artworkUrl60"]?.jsonPrimitive?.contentOrNull
                    ?: ""
            )
            val album = obj["collectionName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                .ifBlank { "Single" }
            SongItem(
                id = "apple_trk_$trackId",
                title = title,
                artist = artist.ifBlank { "Unknown Artist" },
                durationMs = durationMs,
                artworkUrl = art,
                albumName = album,
                moodCategory = "Imported"
            )
        }
    }

    internal fun parseItunesAlbumLookup(
        rawJson: String,
        albumId: String,
        fallbackTitleHint: String = ""
    ): PlaylistItem? {
        if (rawJson.isBlank()) return null
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val results = root["results"]?.jsonArray ?: return null
        val collectionObj = results.firstOrNull { elem ->
            (elem as? JsonObject)?.get("wrapperType")?.jsonPrimitive?.contentOrNull == "collection"
        } as? JsonObject
        val tracks = parseItunesLookupTracks(rawJson)
        if (tracks.isEmpty()) return null

        val albumTitle = collectionObj?.get("collectionName")?.jsonPrimitive?.contentOrNull?.trim()
            .orEmpty()
            .ifBlank { fallbackTitleHint.ifBlank { tracks.first().albumName } }
        val artistName = collectionObj?.get("artistName")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val artwork = normalizeAppleArtworkUrl(
            collectionObj?.get("artworkUrl100")?.jsonPrimitive?.contentOrNull.orEmpty()
        ).ifBlank { tracks.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl.orEmpty() }

        val subtitle = if (artistName.isNotBlank()) {
            "$artistName • ${tracks.size} songs"
        } else {
            "Apple Music • ${tracks.size} songs"
        }

        return PlaylistItem(
            id = "imported_apple_album_$albumId",
            title = albumTitle,
            subtitle = subtitle,
            artworkUrl = artwork,
            category = "Imported",
            sourcePlatform = "Apple Music",
            remotePlaylistId = "https://music.apple.com/album/$albumId",
            searchFallbackQuery = albumTitle,
            trackCount = tracks.size,
            preloadedTracks = tracks
        )
    }

    internal fun parseAppleMusicHtml(
        html: String,
        sourceUrl: String,
        fallbackTitleHint: String = ""
    ): PlaylistItem? {
        val ogTitle = decodeHtml(ogTitleRegex.find(html)?.groupValues?.getOrNull(1).orEmpty())
            .removeSuffix(" on Apple Music")
            .removeSuffix(" - Apple Music")
            .trim()
        val ogImage = normalizeAppleArtworkUrl(
            decodeHtml(ogImageRegex.find(html)?.groupValues?.getOrNull(1).orEmpty())
        )

        var playlistTitle = ogTitle.ifBlank { fallbackTitleHint.ifBlank { extractSlugTitle(sourceUrl) } }
        var playlistArt = ogImage
        val collectedTracks = LinkedHashMap<String, SongItem>()

        // Strategy A: JSON-LD (MusicPlaylist / MusicAlbum)
        jsonLdScriptRegex.findAll(html).forEach { match ->
            val rawJson = match.groupValues[1].trim()
            val elem = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return@forEach
            val objects = when (elem) {
                is JsonObject -> listOf(elem)
                is JsonArray -> elem.mapNotNull { it as? JsonObject }
                else -> emptyList()
            }
            objects.forEach { obj ->
                val type = obj["@type"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (type.equals("MusicPlaylist", ignoreCase = true) ||
                    type.equals("MusicAlbum", ignoreCase = true)
                ) {
                    val ldName = decodeHtml(obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()).trim()
                    if (ldName.isNotBlank()) playlistTitle = ldName
                    val ldImg = obj["image"]?.let { imgEl ->
                        when (imgEl) {
                            is JsonObject -> imgEl["url"]?.jsonPrimitive?.contentOrNull
                            else -> imgEl.jsonPrimitive.contentOrNull
                        }
                    }.orEmpty()
                    if (ldImg.isNotBlank() && playlistArt.isBlank()) {
                        playlistArt = normalizeAppleArtworkUrl(ldImg)
                    }
                    val trackArr = obj["track"] as? JsonArray ?: return@forEach
                    trackArr.forEachIndexed { idx, trackEl ->
                        val trackObj = trackEl as? JsonObject ?: return@forEachIndexed
                        val title = decodeHtml(trackObj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()).trim()
                        if (title.isBlank()) return@forEachIndexed
                        val artist = extractArtistFromJsonLd(trackObj).ifBlank { "Unknown Artist" }
                        val durationMs = parseIso8601DurationMs(
                            trackObj["duration"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        )
                        val urlId = trackObj["url"]?.jsonPrimitive?.contentOrNull
                            ?.let { extractTrackId(it) }
                            ?: "${title}_${artist}_$idx".hashCode().toUInt().toString()
                        val album = (trackObj["inAlbum"] as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull
                            ?.let(::decodeHtml)?.trim().orEmpty().ifBlank { playlistTitle.ifBlank { "Apple Music" } }
                        val key = "${title.lowercase()}|${artist.lowercase()}"
                        collectedTracks.putIfAbsent(
                            key,
                            SongItem(
                                id = "apple_trk_$urlId",
                                title = title,
                                artist = artist,
                                durationMs = durationMs,
                                artworkUrl = playlistArt,
                                albumName = album,
                                moodCategory = "Imported"
                            )
                        )
                    }
                }
            }
        }

        // Strategy B: Apple Music `serialized-server-data` JSON (rich per-track artwork & artists)
        serializedDataScriptRegex.find(html)?.groupValues?.getOrNull(1)?.trim()?.let { rawServerData ->
            val root = runCatching { json.parseToJsonElement(rawServerData) }.getOrNull()
            if (root != null) {
                val extractedFromServer = mutableListOf<SongItem>()
                walkSerializedServerData(root, playlistArt, extractedFromServer)
                if (extractedFromServer.isNotEmpty()) {
                    extractedFromServer.forEach { song ->
                        val key = "${song.title.lowercase()}|${song.artist.lowercase()}"
                        val existing = collectedTracks[key]
                        if (existing == null || (existing.artworkUrl.isBlank() && song.artworkUrl.isNotBlank())) {
                            collectedTracks[key] = song
                        }
                    }
                }
            }
        }

        val tracks = collectedTracks.values.toList()
        if (tracks.isEmpty()) return null

        val remoteId = extractPlaylistId(sourceUrl)
            ?: extractAlbumId(sourceUrl)
            ?: sourceUrl.hashCode().toUInt().toString()
        val finalTitle = playlistTitle.ifBlank { "Apple Music Playlist" }
        val finalArt = playlistArt.ifBlank {
            tracks.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl.orEmpty()
        }

        return PlaylistItem(
            id = "imported_apple_${remoteId.replace('.', '_')}",
            title = finalTitle,
            subtitle = "Apple Music • ${tracks.size} songs",
            artworkUrl = finalArt,
            category = "Imported",
            sourcePlatform = "Apple Music",
            remotePlaylistId = sourceUrl,
            searchFallbackQuery = finalTitle,
            trackCount = tracks.size,
            preloadedTracks = tracks
        )
    }

    private fun walkSerializedServerData(
        element: JsonElement,
        fallbackArtwork: String,
        out: MutableList<SongItem>,
        depth: Int = 0
    ) {
        if (depth > 16 || out.size >= 200) return
        when (element) {
            is JsonArray -> {
                element.forEach { child ->
                    walkSerializedServerData(child, fallbackArtwork, out, depth + 1)
                }
            }
            is JsonObject -> {
                val title = element["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val artistName = element["artistName"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: (element["subtitleLinks"] as? JsonArray)
                        ?.mapNotNull { (it as? JsonObject)?.get("title")?.jsonPrimitive?.contentOrNull?.trim() }
                        ?.filter { it.isNotBlank() }
                        ?.joinToString(", ")
                    ?: ""
                val durationMs = element["duration"]?.jsonPrimitive?.longOrNull
                    ?: element["durationInMillis"]?.jsonPrimitive?.longOrNull
                val contentDescriptor = element["contentDescriptor"] as? JsonObject
                val kind = contentDescriptor?.get("kind")?.jsonPrimitive?.contentOrNull
                    ?: element["kind"]?.jsonPrimitive?.contentOrNull.orEmpty()

                val looksLikeSong = title.isNotBlank() &&
                    artistName.isNotBlank() &&
                    (kind.equals("song", ignoreCase = true) ||
                        (durationMs != null && durationMs in 20_000L..1_800_000L))

                if (looksLikeSong) {
                    val trackId = contentDescriptor?.get("identifiers")?.let { ids ->
                        (ids as? JsonObject)?.get("storeAdamID")?.jsonPrimitive?.contentOrNull
                    } ?: element["id"]?.jsonPrimitive?.contentOrNull
                        ?: "${title}_$artistName".hashCode().toUInt().toString()
                    val artTemplate = (element["artwork"] as? JsonObject)
                        ?.get("dictionary")?.let { dict ->
                            (dict as? JsonObject)?.get("url")?.jsonPrimitive?.contentOrNull
                        }
                        ?: (element["artwork"] as? JsonObject)?.get("url")?.jsonPrimitive?.contentOrNull
                        ?: fallbackArtwork
                    val album = element["tertiaryLinks"]?.let { links ->
                        (links as? JsonArray)?.firstOrNull()?.let {
                            (it as? JsonObject)?.get("title")?.jsonPrimitive?.contentOrNull
                        }
                    }.orEmpty().ifBlank { "Apple Music" }
                    out.add(
                        SongItem(
                            id = "apple_trk_$trackId",
                            title = decodeHtml(title),
                            artist = decodeHtml(artistName),
                            durationMs = (durationMs ?: 210_000L).coerceIn(30_000L, 1_800_000L),
                            artworkUrl = normalizeAppleArtworkUrl(artTemplate),
                            albumName = decodeHtml(album),
                            moodCategory = "Imported"
                        )
                    )
                    return
                }

                element.values.forEach { child ->
                    walkSerializedServerData(child, fallbackArtwork, out, depth + 1)
                }
            }
            else -> Unit
        }
    }

    private fun extractArtistFromJsonLd(trackObj: JsonObject): String {
        val byArtist = trackObj["byArtist"] ?: trackObj["author"] ?: return ""
        return when (byArtist) {
            is JsonObject -> decodeHtml(byArtist["name"]?.jsonPrimitive?.contentOrNull.orEmpty()).trim()
            is JsonArray -> byArtist.mapNotNull { item ->
                when (item) {
                    is JsonObject -> decodeHtml(item["name"]?.jsonPrimitive?.contentOrNull.orEmpty()).trim()
                    else -> decodeHtml(item.jsonPrimitive.contentOrNull.orEmpty()).trim()
                }.takeIf { it.isNotBlank() }
            }.joinToString(", ")
            else -> decodeHtml(byArtist.jsonPrimitive.contentOrNull.orEmpty()).trim()
        }
    }

    internal fun parseIso8601DurationMs(iso: String): Long {
        if (iso.isBlank()) return 210_000L
        val match = isoDurationRegex.find(iso) ?: return 210_000L
        val h = match.groupValues[1].toLongOrNull() ?: 0L
        val m = match.groupValues[2].toLongOrNull() ?: 0L
        val s = match.groupValues[3].toLongOrNull() ?: 0L
        val totalMs = ((h * 3600L) + (m * 60L) + s) * 1000L
        return if (totalMs > 10_000L) totalMs else 210_000L
    }

    internal fun normalizeAppleArtworkUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        return trimmed
            .replace("{w}", "600")
            .replace("{h}", "600")
            .replace("{f}", "jpg")
            .replace("100x100bb", "600x600bb")
            .replace("60x60bb", "600x600bb")
    }

    private fun decodeHtml(text: String): String {
        return text
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }

    private fun httpGet(url: String): String {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string().orEmpty() else ""
            }
        }.getOrDefault("")
    }
}
