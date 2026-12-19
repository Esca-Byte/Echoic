package com.example.data.remote

import android.content.Context
import com.example.data.model.ScrobbleSettings
import com.example.data.model.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@Serializable
data class PendingScrobbleItem(
    val title: String,
    val artist: String,
    val album: String = "",
    val durationSec: Long = 0L,
    val listenedAtSec: Long,
    val sentListenBrainz: Boolean = false,
    val sentLastFm: Boolean = false
)

/**
 * 100% on-device ListenBrainz & Last.fm scrobbler with an offline retry queue.
 * - ListenBrainz: submits directly to https://api.listenbrainz.org/1/submit-listens
 * - Last.fm: submits signed requests directly to https://ws.audioscrobbler.com/2.0/
 */
object ScrobbleManager {

    private const val PREFS_NAME = "echoic_scrobble_prefs"
    private const val KEY_SETTINGS_JSON = "scrobble_settings_json"
    private const val KEY_PENDING_QUEUE_JSON = "scrobble_pending_queue_json"

    private const val LISTENBRAINZ_SUBMIT_URL = "https://api.listenbrainz.org/1/submit-listens"
    private const val LASTFM_API_URL = "https://ws.audioscrobbler.com/2.0/"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    fun loadSettings(context: Context): ScrobbleSettings {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SETTINGS_JSON, null)
            ?: return ScrobbleSettings()
        return runCatching {
            json.decodeFromString<ScrobbleSettings>(raw)
        }.getOrDefault(ScrobbleSettings())
    }

    fun saveSettings(context: Context, settings: ScrobbleSettings) {
        runCatching {
            val encoded = json.encodeToString(ScrobbleSettings.serializer(), settings)
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SETTINGS_JSON, encoded)
                .apply()
        }
    }

    fun getPendingScrobbleCount(context: Context): Int = loadPendingQueue(context).size

    @Synchronized
    private fun loadPendingQueue(context: Context): List<PendingScrobbleItem> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PENDING_QUEUE_JSON, null)
            ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(PendingScrobbleItem.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    @Synchronized
    private fun savePendingQueue(context: Context, items: List<PendingScrobbleItem>) {
        val capped = items.takeLast(100)
        runCatching {
            val encoded = json.encodeToString(ListSerializer(PendingScrobbleItem.serializer()), capped)
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PENDING_QUEUE_JSON, encoded)
                .apply()
        }
    }

    /**
     * Official Last.fm / ListenBrainz scrobble eligibility rule:
     * Track must be >= 30s, and user must listen to at least 50% of the track or 4 minutes.
     */
    internal fun isEligibleForScrobble(listenedMs: Long, totalDurationMs: Long): Boolean {
        if (totalDurationMs < 30_000L) return false
        val thresholdMs = minOf(totalDurationMs / 2L, 240_000L)
        return listenedMs >= thresholdMs
    }

    suspend fun submitNowPlaying(context: Context, song: SongItem) = withContext(Dispatchers.IO) {
        val settings = loadSettings(context)
        if (!settings.hasAnyActiveService) return@withContext
        val cleanTitle = song.title.trim()
        val cleanArtist = song.artist.trim()
        if (cleanTitle.isBlank() || cleanArtist.isBlank()) return@withContext
        val cleanAlbum = song.albumName.trim().takeUnless { it.equals("Single", ignoreCase = true) }.orEmpty()
        val durationSec = (song.durationMs / 1000L).coerceAtLeast(0L)

        if (settings.listenBrainzEnabled && settings.listenBrainzToken.isNotBlank()) {
            val body = buildListenBrainzPayload(
                listenType = "playing_now",
                title = cleanTitle,
                artist = cleanArtist,
                album = cleanAlbum,
                durationSec = durationSec,
                listenedAtSec = null
            )
            postListenBrainz(settings.listenBrainzToken.trim(), body)
        }

        if (settings.isLastFmConfigured) {
            val params = mutableMapOf(
                "method" to "track.updateNowPlaying",
                "api_key" to settings.lastFmApiKey.trim(),
                "sk" to settings.lastFmSessionKey.trim(),
                "artist" to cleanArtist,
                "track" to cleanTitle
            )
            if (cleanAlbum.isNotBlank()) params["album"] = cleanAlbum
            if (durationSec > 0L) params["duration"] = durationSec.toString()
            postLastFmSigned(params, settings.lastFmApiSecret.trim())
        }
    }

    suspend fun submitCompletedListen(
        context: Context,
        song: SongItem,
        listenedAtSec: Long = System.currentTimeMillis() / 1000L
    ) = withContext(Dispatchers.IO) {
        val settings = loadSettings(context)
        if (!settings.hasAnyActiveService) return@withContext
        val cleanTitle = song.title.trim()
        val cleanArtist = song.artist.trim()
        if (cleanTitle.isBlank() || cleanArtist.isBlank()) return@withContext
        val cleanAlbum = song.albumName.trim().takeUnless { it.equals("Single", ignoreCase = true) }.orEmpty()
        val durationSec = (song.durationMs / 1000L).coerceAtLeast(0L)

        val item = PendingScrobbleItem(
            title = cleanTitle,
            artist = cleanArtist,
            album = cleanAlbum,
            durationSec = durationSec,
            listenedAtSec = listenedAtSec,
            sentListenBrainz = !(settings.listenBrainzEnabled && settings.listenBrainzToken.isNotBlank()),
            sentLastFm = !settings.isLastFmConfigured
        )

        val queue = loadPendingQueue(context).toMutableList()
        queue.add(item)
        savePendingQueue(context, queue)
        flushPendingScrobbles(context)
    }

    suspend fun flushPendingScrobbles(context: Context): Int = withContext(Dispatchers.IO) {
        val settings = loadSettings(context)
        if (!settings.hasAnyActiveService) return@withContext 0
        val queue = loadPendingQueue(context)
        if (queue.isEmpty()) return@withContext 0

        val remaining = mutableListOf<PendingScrobbleItem>()
        var deliveredCount = 0

        for (entry in queue) {
            var lbDone = entry.sentListenBrainz || !(settings.listenBrainzEnabled && settings.listenBrainzToken.isNotBlank())
            var lfmDone = entry.sentLastFm || !settings.isLastFmConfigured

            if (!lbDone) {
                val payload = buildListenBrainzPayload(
                    listenType = "single",
                    title = entry.title,
                    artist = entry.artist,
                    album = entry.album,
                    durationSec = entry.durationSec,
                    listenedAtSec = entry.listenedAtSec
                )
                lbDone = postListenBrainz(settings.listenBrainzToken.trim(), payload)
            }

            if (!lfmDone) {
                val params = mutableMapOf(
                    "method" to "track.scrobble",
                    "api_key" to settings.lastFmApiKey.trim(),
                    "sk" to settings.lastFmSessionKey.trim(),
                    "artist" to entry.artist,
                    "track" to entry.title,
                    "timestamp" to entry.listenedAtSec.toString()
                )
                if (entry.album.isNotBlank()) params["album"] = entry.album
                if (entry.durationSec > 0L) params["duration"] = entry.durationSec.toString()
                lfmDone = postLastFmSigned(params, settings.lastFmApiSecret.trim())
            }

            if (lbDone && lfmDone) {
                deliveredCount++
            } else {
                remaining.add(entry.copy(sentListenBrainz = lbDone, sentLastFm = lfmDone))
            }
        }

        savePendingQueue(context, remaining)
        deliveredCount
    }

    /**
     * Authenticates with Last.fm `auth.getMobileSession` directly on-device and returns the session key.
     */
    suspend fun authenticateLastFmMobileSession(
        username: String,
        password: String,
        apiKey: String,
        apiSecret: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(username.isNotBlank() && password.isNotBlank()) { "Enter Last.fm username and password" }
            require(apiKey.isNotBlank() && apiSecret.isNotBlank()) { "Enter Last.fm API key and secret" }

            val params = mapOf(
                "method" to "auth.getMobileSession",
                "username" to username.trim(),
                "password" to password,
                "api_key" to apiKey.trim()
            )
            val sig = computeLastFmSignature(params, apiSecret.trim())
            val formBuilder = FormBody.Builder()
            params.forEach { (k, v) -> formBuilder.add(k, v) }
            formBuilder.add("api_sig", sig)
            formBuilder.add("format", "json")

            val request = Request.Builder()
                .url(LASTFM_API_URL)
                .post(formBuilder.build())
                .header("User-Agent", "Echoic-Android")
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val obj = json.parseToJsonElement(raw).jsonObject
                val key = obj["session"]?.jsonObject?.get("key")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (key.isNotBlank()) {
                    key
                } else {
                    val errMsg = obj["message"]?.jsonPrimitive?.contentOrNull ?: "Last.fm sign-in failed"
                    throw IllegalStateException(errMsg)
                }
            }
        }
    }

    internal fun buildListenBrainzPayload(
        listenType: String,
        title: String,
        artist: String,
        album: String,
        durationSec: Long,
        listenedAtSec: Long?
    ): String {
        val additionalInfo = buildMap<String, JsonPrimitive> {
            put("media_player", JsonPrimitive("Echoic"))
            put("submission_client", JsonPrimitive("Echoic Android"))
            if (durationSec > 0L) put("duration", JsonPrimitive(durationSec))
        }
        val trackMetadata = buildMap {
            put("artist_name", JsonPrimitive(artist))
            put("track_name", JsonPrimitive(title))
            if (album.isNotBlank()) put("release_name", JsonPrimitive(album))
            put("additional_info", JsonObject(additionalInfo))
        }
        val listenEntry = buildMap {
            if (listenedAtSec != null) put("listened_at", JsonPrimitive(listenedAtSec))
            put("track_metadata", JsonObject(trackMetadata))
        }
        val root = JsonObject(
            mapOf(
                "listen_type" to JsonPrimitive(listenType),
                "payload" to JsonArray(listOf(JsonObject(listenEntry)))
            )
        )
        return root.toString()
    }

    /**
     * Computes the official Last.fm API MD5 signature:
     * sort parameters alphabetically by key, concatenate key+value, append apiSecret, MD5 hex.
     */
    internal fun computeLastFmSignature(params: Map<String, String>, apiSecret: String): String {
        val canonical = buildString {
            params.toSortedMap().forEach { (k, v) ->
                if (k != "format" && k != "callback") {
                    append(k).append(v)
                }
            }
            append(apiSecret)
        }
        val digest = MessageDigest.getInstance("MD5").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun postListenBrainz(token: String, jsonPayload: String): Boolean {
        return runCatching {
            val request = Request.Builder()
                .url(LISTENBRAINZ_SUBMIT_URL)
                .header("Authorization", "Token $token")
                .header("User-Agent", "Echoic-Android")
                .post(jsonPayload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        }.getOrDefault(false)
    }

    private fun postLastFmSigned(params: Map<String, String>, apiSecret: String): Boolean {
        return runCatching {
            val sig = computeLastFmSignature(params, apiSecret)
            val formBuilder = FormBody.Builder()
            params.forEach { (k, v) -> formBuilder.add(k, v) }
            formBuilder.add("api_sig", sig)
            formBuilder.add("format", "json")

            val request = Request.Builder()
                .url(LASTFM_API_URL)
                .header("User-Agent", "Echoic-Android")
                .post(formBuilder.build())
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use false
                val body = response.body?.string().orEmpty()
                !body.contains("\"error\":")
            }
        }.getOrDefault(false)
    }
}
