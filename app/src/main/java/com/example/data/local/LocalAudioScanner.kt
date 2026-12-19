package com.example.data.local

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.example.data.model.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scans audio files stored locally on the user's device (MP3, FLAC, M4A, OGG, WAV, Opus)
 * via Android's Scoped Storage-compliant [MediaStore.Audio.Media] content provider.
 * Uses `content://` URIs directly so playback works natively in Media3 ExoPlayer without
 * legacy file path hacks.
 */
object LocalAudioScanner {

    const val LOCAL_AUDIO_ID_PREFIX = "local_audio_"
    private const val MIN_TRACK_DURATION_MS = 15_000L
    private val ALBUM_ART_CONTENT_URI: Uri = Uri.parse("content://media/external/audio/albumart")

    fun requiredAudioPermission(sdkInt: Int = Build.VERSION.SDK_INT): String {
        return if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    fun hasAudioPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            requiredAudioPermission()
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isLocalAudioSongId(songId: String): Boolean = songId.startsWith(LOCAL_AUDIO_ID_PREFIX)

    fun cleanMediaStoreLabel(raw: String?, fallback: String): String {
        val cleaned = raw?.trim().orEmpty()
        return if (cleaned.isBlank() ||
            cleaned.equals("<unknown>", ignoreCase = true) ||
            cleaned.equals("unknown", ignoreCase = true)
        ) {
            fallback
        } else {
            cleaned
        }
    }

    fun formatAudioExtensionBadge(mimeType: String?): String {
        val lower = mimeType?.lowercase().orEmpty()
        return when {
            lower.contains("flac") -> "FLAC"
            lower.contains("wav") || lower.contains("x-wav") -> "WAV"
            lower.contains("ogg") || lower.contains("opus") -> "OGG"
            lower.contains("mp4") || lower.contains("m4a") || lower.contains("aac") -> "M4A"
            lower.contains("mpeg") || lower.contains("mp3") -> "MP3"
            else -> "Local Audio"
        }
    }

    suspend fun scanDeviceAudio(context: Context): List<SongItem> = withContext(Dispatchers.IO) {
        if (!hasAudioPermission(context)) return@withContext emptyList()

        val results = mutableListOf<SongItem>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_ADDED
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ?"
        val selectionArgs = arrayOf(MIN_TRACK_DURATION_MS.toString())
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val title = cleanMediaStoreLabel(cursor.getString(titleCol), "Untitled Track")
                    val artist = cleanMediaStoreLabel(cursor.getString(artistCol), "Unknown Artist")
                    val album = cleanMediaStoreLabel(cursor.getString(albumCol), "")
                    val albumId = cursor.getLong(albumIdCol)
                    val durationMs = cursor.getLong(durationCol).coerceAtLeast(MIN_TRACK_DURATION_MS)
                    val mimeType = cursor.getString(mimeCol)

                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        mediaId
                    ).toString()

                    val albumArtUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(ALBUM_ART_CONTENT_URI, albumId).toString()
                    } else {
                        ""
                    }

                    val formatBadge = formatAudioExtensionBadge(mimeType)
                    val albumDisplay = if (album.isNotBlank()) album else formatBadge

                    results.add(
                        SongItem(
                            id = "$LOCAL_AUDIO_ID_PREFIX$mediaId",
                            title = title,
                            artist = artist,
                            durationMs = durationMs,
                            artworkUrl = albumArtUri,
                            streamUrl = contentUri,
                            albumName = albumDisplay,
                            moodCategory = "Local Device",
                            isDownloaded = true,
                            localFilePath = contentUri
                        )
                    )
                }
            }
        }
        results
    }
}
