package com.example.jam

import android.net.Uri
import androidx.compose.runtime.Immutable
import com.example.data.model.SongItem
import kotlinx.serialization.Serializable
import java.security.SecureRandom
import kotlin.math.abs

enum class JamRole {
    NONE,
    HOST,
    GUEST
}

enum class JamConnectionState {
    IDLE,
    STARTING,
    CONNECTED,
    ERROR
}

enum class JamLinkType(val label: String) {
    WIFI_LAN("Wi-Fi / Hotspot"),
    BLUETOOTH("Bluetooth Direct")
}

@Immutable
@Serializable
data class JamPeer(
    val id: String,
    val displayName: String,
    val isHost: Boolean = false,
    val rttMs: Long = 0L,
    val lastSeenMs: Long = 0L
)

@Immutable
data class NearbyJamRoom(
    val roomCode: String,
    val hostName: String,
    val hostIp: String,
    val port: Int,
    val serviceName: String
)

@Immutable
data class JamUiState(
    val role: JamRole = JamRole.NONE,
    val activeLinkType: JamLinkType = JamLinkType.WIFI_LAN,
    val isBluetoothHostListening: Boolean = false,
    val hasBluetoothPermission: Boolean = false,
    val isBluetoothEnabled: Boolean = false,
    val pairedBluetoothDevices: List<PairedBluetoothPeer> = emptyList(),
    val connectionState: JamConnectionState = JamConnectionState.IDLE,
    val roomCode: String = "",
    val displayName: String = "",
    val hostName: String = "",
    val lanHostAddress: String = "",
    val inviteUri: String = "",
    val allowGuestPlaybackControl: Boolean = false,
    val peers: List<JamPeer> = emptyList(),
    val nearbyRooms: List<NearbyJamRoom> = emptyList(),
    val isDiscoveringNearby: Boolean = false,
    val estimatedDriftMs: Long = 0L,
    val estimatedRttMs: Long = 0L,
    val clockOffsetMs: Long = 0L,
    val manualSyncTrimMs: Long = 0L,
    val statusText: String = "",
    val errorMessage: String? = null
) {
    val isActive: Boolean get() = role != JamRole.NONE
    val isHost: Boolean get() = role == JamRole.HOST
    val isGuest: Boolean get() = role == JamRole.GUEST
    val listenerCount: Int get() = peers.size.coerceAtLeast(if (isActive) 1 else 0)
    val canControlPlayback: Boolean get() = role != JamRole.GUEST || allowGuestPlaybackControl
}

@Serializable
data class JamWireMessage(
    val type: String,
    val roomCode: String,
    val senderId: String,
    val senderName: String = "",
    val seq: Long = 0L,
    val sentAtMs: Long = 0L,
    val track: SongItem? = null,
    val queue: List<SongItem> = emptyList(),
    val isPlaying: Boolean = false,
    val anchorPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val allowGuestPlaybackControl: Boolean = false,
    val peers: List<JamPeer> = emptyList(),
    val cmdAction: String = "",
    val seekPositionMs: Long = 0L,
    val addedSong: SongItem? = null,
    val pingId: String = "",
    val clientT0Ms: Long = 0L,
    val hostT1Ms: Long = 0L,
    val hostT2Ms: Long = 0L
)

data class ParsedLanJamInvite(
    val roomCode: String,
    val lanHostIp: String = "",
    val lanPort: Int = 0
)

sealed interface DriftCorrectionAction {
    data object None : DriftCorrectionAction
    data class SpeedNudge(val speedMultiplier: Float, val driftMs: Long) : DriftCorrectionAction
    data class HardSeek(val targetPositionMs: Long, val driftMs: Long) : DriftCorrectionAction
}

object JamProtocolUtils {

    private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    // Ultra-tight multi-speaker room sync thresholds (ears hear echo above ~30ms)
    const val DRIFT_IGNORE_THRESHOLD_MS = 25L
    const val DRIFT_HARD_SEEK_THRESHOLD_MS = 350L
    const val SEEK_PIPELINE_LEAD_MS = 75L

    private val secureRandom = SecureRandom()

    fun generateRoomCode(): String {
        return buildString(6) {
            repeat(6) {
                append(CODE_ALPHABET[secureRandom.nextInt(CODE_ALPHABET.length)])
            }
        }
    }

    fun normalizeRoomCode(raw: String): String {
        return raw.uppercase().filter { it.isLetterOrDigit() }.take(8)
    }

    fun formatRoomCodeForDisplay(code: String): String {
        val norm = normalizeRoomCode(code)
        return if (norm.length == 6) "${norm.substring(0, 3)}-${norm.substring(3)}" else norm
    }

    fun buildLanInviteUri(
        roomCode: String,
        lanIp: String,
        lanPort: Int
    ): String {
        val norm = normalizeRoomCode(roomCode)
        return "echoic://jam/$norm?host=$lanIp&port=$lanPort"
    }

    fun parseLanInviteOrCode(rawInput: String): ParsedLanJamInvite? {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return null

        val uriMatch = Regex("""echoic://jam/[^\s]+""", RegexOption.IGNORE_CASE).find(trimmed)?.value
        if (uriMatch != null) {
            val parsed = runCatching { Uri.parse(uriMatch) }.getOrNull()
            val codeFromPath = parsed?.lastPathSegment?.let(::normalizeRoomCode).orEmpty()
            val hostIp = parsed?.getQueryParameter("host").orEmpty().trim()
            val port = parsed?.getQueryParameter("port")?.toIntOrNull() ?: 0
            if (codeFromPath.length >= 4) {
                return ParsedLanJamInvite(
                    roomCode = codeFromPath,
                    lanHostIp = hostIp,
                    lanPort = port
                )
            }
        }

        val lanRegex = Regex("""^(\d{1,3}(?:\.\d{1,3}){3}):(\d{2,5})(?:/([A-Za-z0-9-]{4,9}))?$""")
        lanRegex.matchEntire(trimmed)?.let { m ->
            val ip = m.groupValues[1]
            val port = m.groupValues[2].toIntOrNull() ?: return null
            val code = normalizeRoomCode(m.groupValues[3]).ifBlank { "LANJAM" }
            return ParsedLanJamInvite(
                roomCode = code,
                lanHostIp = ip,
                lanPort = port
            )
        }

        val cleanCode = normalizeRoomCode(trimmed)
        if (cleanCode.length in 4..8) {
            return ParsedLanJamInvite(roomCode = cleanCode)
        }
        return null
    }

    /**
     * Standard NTP 4-timestamp clock synchronization.
     * Returns Pair(clockOffsetMs, rttMs) where `hostTime ≈ localTime + clockOffsetMs`.
     */
    fun computeClockOffsetAndRtt(
        clientT0Ms: Long,
        hostT1Ms: Long,
        hostT2Ms: Long,
        clientT3Ms: Long
    ): Pair<Long, Long> {
        val rtt = ((clientT3Ms - clientT0Ms) - (hostT2Ms - hostT1Ms)).coerceAtLeast(0L)
        val offset = ((hostT1Ms - clientT0Ms) + (hostT2Ms - clientT3Ms)) / 2L
        return offset to rtt
    }

    fun computeExpectedPositionMs(
        anchorPositionMs: Long,
        isPlaying: Boolean,
        hostSentAtMs: Long,
        localNowMs: Long,
        clockOffsetMs: Long,
        playbackSpeed: Float = 1.0f,
        manualSyncTrimMs: Long = 0L
    ): Long {
        if (!isPlaying) return anchorPositionMs.coerceAtLeast(0L)
        val estimatedHostNow = localNowMs + clockOffsetMs
        val elapsedMs = (estimatedHostNow - hostSentAtMs).coerceIn(0L, 120_000L)
        val scaledElapsed = (elapsedMs * playbackSpeed.coerceIn(0.5f, 2.0f)).toLong()
        return (anchorPositionMs + scaledElapsed + manualSyncTrimMs).coerceAtLeast(0L)
    }

    /**
     * Sub-25ms proportional phase-locked loop (PLL) drift policy for in-room speakers:
     * - <= 25ms: locked (zero audible echo)
     * - 26..350ms: proportional smooth micro-speed nudge (up to ±6%, zero audio cuts)
     * - > 350ms: immediate silent seek with +75ms audio pipeline lead compensation
     */
    fun decideDriftAction(currentPosMs: Long, expectedPosMs: Long): DriftCorrectionAction {
        val drift = expectedPosMs - currentPosMs // positive = guest is behind host
        val absDrift = abs(drift)
        return when {
            absDrift <= DRIFT_IGNORE_THRESHOLD_MS -> DriftCorrectionAction.None
            absDrift <= DRIFT_HARD_SEEK_THRESHOLD_MS -> {
                val delta = (drift.toFloat() / 1600f).coerceIn(-0.06f, 0.06f)
                val minStep = if (drift > 0L) 0.015f else -0.015f
                val effectiveDelta = if (abs(delta) < 0.015f) minStep else delta
                DriftCorrectionAction.SpeedNudge(
                    speedMultiplier = 1.0f + effectiveDelta,
                    driftMs = drift
                )
            }
            else -> DriftCorrectionAction.HardSeek(
                targetPositionMs = (expectedPosMs + SEEK_PIPELINE_LEAD_MS).coerceAtLeast(0L),
                driftMs = drift
            )
        }
    }
}
