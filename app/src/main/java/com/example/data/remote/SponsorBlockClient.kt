package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class SponsorSkipSegment(
    val startMs: Long,
    val endMs: Long,
    val category: String
) {
    val displayLabel: String
        get() = when (category) {
            "intro" -> "non-music intro"
            "outro" -> "non-music outro"
            "music_offtopic" -> "non-music section"
            else -> "non-music segment"
        }
}

/**
 * 100% client-side SponsorBlock client for skipping non-music sections
 * (music_offtopic, intro, outro) on YouTube-backed audio streams.
 */
object SponsorBlockClient {

    private const val API_BASE = "https://sponsor.ajay.app/api/skipSegments"
    private const val CATEGORIES_QUERY = "%5B%22music_offtopic%22%2C%22intro%22%2C%22outro%22%5D"
    private val youtubeVideoIdRegex = Regex("""^[A-Za-z0-9_-]{11}$""")

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, List<SponsorSkipSegment>>()

    private val nonYouTubePrefixes = listOf(
        "saavn_", "deezer_", "apple_", "spotify_", "amazon_", "m3u_", "local_", "sc_", "custom_"
    )

    fun isYouTubeVideoId(id: String): Boolean {
        val clean = id.trim()
        if (!youtubeVideoIdRegex.matches(clean)) return false
        val lower = clean.lowercase()
        return nonYouTubePrefixes.none { lower.startsWith(it) }
    }

    suspend fun fetchSkipSegments(videoId: String): List<SponsorSkipSegment> {
        val cleanId = videoId.trim()
        if (!isYouTubeVideoId(cleanId)) return emptyList()
        cache[cleanId]?.let { return it }

        return withContext(Dispatchers.IO) {
            val fetched = runCatching {
                val request = Request.Builder()
                    .url("$API_BASE?videoID=$cleanId&categories=$CATEGORIES_QUERY")
                    .header("User-Agent", "Echoic-Android")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        emptyList()
                    } else {
                        parseSegmentsJson(response.body?.string().orEmpty())
                    }
                }
            }.getOrDefault(emptyList())

            if (cache.size > 200) {
                cache.clear()
            }
            cache[cleanId] = fetched
            fetched
        }
    }

    internal fun parseSegmentsJson(rawJson: String): List<SponsorSkipSegment> {
        if (rawJson.isBlank()) return emptyList()
        val array = runCatching { json.parseToJsonElement(rawJson).jsonArray }.getOrNull()
            ?: return emptyList()
        return array.mapNotNull { elem ->
            val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
            val seg = obj["segment"]?.jsonArray ?: return@mapNotNull null
            if (seg.size < 2) return@mapNotNull null
            val startSec = seg[0].jsonPrimitive.doubleOrNull ?: return@mapNotNull null
            val endSec = seg[1].jsonPrimitive.doubleOrNull ?: return@mapNotNull null
            val startMs = (startSec * 1000.0).toLong().coerceAtLeast(0L)
            val endMs = (endSec * 1000.0).toLong()
            if (endMs - startMs < 1_500L) return@mapNotNull null
            val category = obj["category"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                .ifBlank { "music_offtopic" }
            SponsorSkipSegment(
                startMs = startMs,
                endMs = endMs,
                category = category
            )
        }.sortedBy { it.startMs }
    }
}
