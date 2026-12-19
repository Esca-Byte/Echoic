package com.example.data.local

import com.example.BuildConfig
import com.example.data.model.PlaylistItem
import com.example.data.model.RelatedArtistItem
import com.example.data.model.SongItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class EchoicLibraryBackup(
    val schemaVersion: Int = 1,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val appVersion: String = BuildConfig.VERSION_NAME,
    val favoriteSongs: List<SongItem> = emptyList(),
    val playlists: List<PlaylistItem> = emptyList(),
    val followedArtists: List<RelatedArtistItem> = emptyList(),
    val audioSettings: PersistedAudioSettings = PersistedAudioSettings()
)

/**
 * Pure, 100% on-device backup & restore encoder/decoder for Echoic JSON backups
 * and standard M3U / M3U8 playlists.
 */
object LibraryBackupManager {

    private val prettyJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeBackupJson(backup: EchoicLibraryBackup): String {
        return prettyJson.encodeToString(backup)
    }

    fun decodeBackupJson(rawJson: String): Result<EchoicLibraryBackup> {
        return runCatching {
            val trimmed = rawJson.trim()
            require(trimmed.startsWith("{")) { "Not a valid Echoic JSON backup file" }
            prettyJson.decodeFromString<EchoicLibraryBackup>(trimmed)
        }
    }

    /**
     * Exports any song collection as a standard Extended M3U playlist file.
     */
    fun exportPlaylistM3u(playlistTitle: String, songs: List<SongItem>): String {
        val sb = StringBuilder()
        sb.appendLine("#EXTM3U")
        if (playlistTitle.isNotBlank()) {
            sb.appendLine("#PLAYLIST:${playlistTitle.trim()}")
        }
        songs.forEach { song ->
            val seconds = (song.durationMs / 1000L).coerceAtLeast(0L)
            val safeArtist = song.artist.replace('\n', ' ').trim().ifBlank { "Unknown Artist" }
            val safeTitle = song.title.replace('\n', ' ').trim().ifBlank { "Untitled" }
            sb.appendLine("#EXTINF:$seconds,$safeArtist - $safeTitle")
            val ref = song.streamUrl.ifBlank { "echoic://track/${song.id}" }
            sb.appendLine(ref)
        }
        return sb.toString()
    }

    /**
     * Parses a standard M3U / M3U8 file into an Echoic [PlaylistItem].
     * Supports `#PLAYLIST:` titles and `#EXTINF:<sec>,<Artist> - <Title>` lines.
     */
    fun parseM3uPlaylist(rawM3u: String, fallbackTitle: String = "Imported M3U"): PlaylistItem {
        var playlistTitle = fallbackTitle.trim().ifBlank { "Imported M3U" }
        val tracks = mutableListOf<SongItem>()
        var pendingDurationMs = 210_000L
        var pendingArtist = ""
        var pendingTitle = ""

        rawM3u.lines().forEachIndexed { idx, rawLine ->
            val line = rawLine.trim()
            if (line.isBlank()) return@forEachIndexed

            when {
                line.startsWith("#PLAYLIST:", ignoreCase = true) -> {
                    val headerTitle = line.substringAfter(':').trim()
                    if (headerTitle.isNotBlank()) playlistTitle = headerTitle
                }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val payload = line.substringAfter(':')
                    val secPart = payload.substringBefore(',').trim().toLongOrNull() ?: 210L
                    pendingDurationMs = if (secPart > 10L) secPart * 1000L else 210_000L
                    val meta = payload.substringAfter(',', "").trim()
                    if (meta.contains(" - ")) {
                        pendingArtist = meta.substringBefore(" - ").trim()
                        pendingTitle = meta.substringAfter(" - ").trim()
                    } else {
                        pendingArtist = "Unknown Artist"
                        pendingTitle = meta
                    }
                }
                !line.startsWith("#") -> {
                    val resolvedTitle = pendingTitle.ifBlank {
                        line.substringAfterLast('/')
                            .substringAfterLast('\\')
                            .substringBeforeLast('.')
                            .replace('_', ' ')
                            .replace('-', ' ')
                            .trim()
                    }
                    if (resolvedTitle.isNotBlank()) {
                        val safeArtist = pendingArtist.ifBlank { "Unknown Artist" }
                        val idSuffix = "${resolvedTitle}_${safeArtist}_$idx".hashCode().toUInt().toString()
                        val customId = if (line.startsWith("echoic://track/")) {
                            line.removePrefix("echoic://track/").trim().ifBlank { "m3u_trk_$idSuffix" }
                        } else {
                            "m3u_trk_$idSuffix"
                        }
                        tracks.add(
                            SongItem(
                                id = customId,
                                title = resolvedTitle,
                                artist = safeArtist,
                                durationMs = pendingDurationMs,
                                artworkUrl = "",
                                albumName = playlistTitle,
                                moodCategory = "Imported"
                            )
                        )
                    }
                    pendingDurationMs = 210_000L
                    pendingArtist = ""
                    pendingTitle = ""
                }
            }
        }

        val slug = playlistTitle.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "m3u" }
        return PlaylistItem(
            id = "custom_m3u_${slug}_${System.currentTimeMillis() % 100_000L}",
            title = playlistTitle,
            subtitle = "Imported M3U • ${tracks.size} songs",
            artworkUrl = "",
            category = "Imported",
            sourcePlatform = "Custom",
            remotePlaylistId = "",
            searchFallbackQuery = playlistTitle,
            trackCount = tracks.size,
            preloadedTracks = tracks
        )
    }

    fun isLikelyM3uContent(rawText: String): Boolean {
        val trimmed = rawText.trimStart()
        return trimmed.startsWith("#EXTM3U", ignoreCase = true) ||
            trimmed.contains("#EXTINF:", ignoreCase = true)
    }
}
