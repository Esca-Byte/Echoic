package com.example.jam

import android.content.Context
import android.os.Build
import com.example.data.model.SongItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

data class JamPlaybackSnapshot(
    val currentTrack: SongItem?,
    val queue: List<SongItem>,
    val isPlaying: Boolean,
    val isResolvingStream: Boolean,
    val positionMs: Long,
    val playbackSpeed: Float
)

interface JamPlaybackBridge {
    fun getPlaybackSnapshot(): JamPlaybackSnapshot
    fun applyRemoteTrackAndPlay(track: SongItem, queue: List<SongItem>, positionMs: Long, isPlaying: Boolean)
    fun applyRemotePlayPause(isPlaying: Boolean, positionMs: Long)
    fun applyRemoteSeek(positionMs: Long)
    fun applyRemoteDriftSpeed(speed: Float)
    fun applyRemoteQueueAdd(song: SongItem, addedBy: String)
    fun onJamToast(message: String)
}

/**
 * Dual-transport in-room speaker sync coordinator:
 * - Hosts listen simultaneously on BOTH Local Wi-Fi/Hotspot LAN P2P AND Bluetooth Direct RFCOMM
 *   (so Hostel/College Wi-Fi with AP Isolation works effortlessly via Bluetooth Direct!).
 * - Uses live ExoPlayer audio clock, 6-sample NTP burst, instant post-buffer beat snap,
 *   350ms proportional micro-PLL (<=25ms lock), +75ms seek pipeline lead, and manual speaker trim.
 */
class JamSessionManager(
    context: Context,
    private val scope: CoroutineScope,
    private val bridge: JamPlaybackBridge
) {
    private val appContext = context.applicationContext
    private val lanTransport = LanJamTransport(appContext, scope)
    private val btTransport = BluetoothJamTransport(appContext, scope)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val localPeerId = "peer_${UUID.randomUUID().toString().take(8)}"
    private val messageSeq = AtomicLong(0L)
    private val applyingRemoteSync = AtomicBoolean(false)

    private val _uiState = MutableStateFlow(
        JamUiState(
            displayName = defaultDeviceNickname(),
            hasBluetoothPermission = BluetoothJamTransport.hasBluetoothPermission(appContext),
            isBluetoothEnabled = btTransport.isBluetoothEnabled(),
            pairedBluetoothDevices = btTransport.listPairedDevices()
        )
    )
    val uiState: StateFlow<JamUiState> = _uiState.asStateFlow()

    // Host peer registry & client transport mapping
    private val hostPeers = ConcurrentHashMap<String, JamPeer>()
    private val clientIdToPeerId = ConcurrentHashMap<String, String>()

    // Guest NTP clock calibration samples: Pair(offsetMs, rttMs)
    private val clockLock = Any()
    private val clockSamples = ArrayDeque<Pair<Long, Long>>()
    @Volatile
    private var bestClockOffsetMs: Long = 0L
    @Volatile
    private var bestRttMs: Long = 0L

    private data class RemoteSyncAnchor(
        val trackId: String,
        val anchorPositionMs: Long,
        val hostSentAtMs: Long,
        val isPlaying: Boolean,
        val basePlaybackSpeed: Float
    )

    @Volatile
    private var lastRemoteAnchor: RemoteSyncAnchor? = null

    @Volatile
    private var isSpeedNudgeActive: Boolean = false

    @Volatile
    private var pendingPostBufferSnapTrackId: String? = null

    private var heartbeatJob: Job? = null
    private var driftMonitorJob: Job? = null

    val isApplyingRemoteUpdate: Boolean get() = applyingRemoteSync.get()

    private fun defaultDeviceNickname(): String {
        val model = Build.MODEL?.trim().orEmpty()
        return if (model.isNotBlank()) model.take(18) else "Echoic Speaker"
    }

    fun refreshBluetoothState() {
        val hasPerm = BluetoothJamTransport.hasBluetoothPermission(appContext)
        val enabled = btTransport.isBluetoothEnabled()
        val paired = if (hasPerm && enabled) btTransport.listPairedDevices() else emptyList()
        _uiState.update {
            it.copy(
                hasBluetoothPermission = hasPerm,
                isBluetoothEnabled = enabled,
                pairedBluetoothDevices = paired
            )
        }
    }

    fun startNearbyDiscovery() {
        refreshBluetoothState()
        _uiState.update { it.copy(isDiscoveringNearby = true) }
        lanTransport.startNearbyDiscovery { rooms ->
            val myCode = _uiState.value.roomCode
            val filtered = rooms.filter { it.roomCode != myCode }
            _uiState.update { it.copy(nearbyRooms = filtered) }
        }
    }

    fun stopNearbyDiscovery() {
        lanTransport.stopNearbyDiscovery()
        _uiState.update { it.copy(isDiscoveringNearby = false) }
    }

    /**
     * Starts a Room Jam Host listening on Local Wi-Fi/Hotspot AND (when Bluetooth is permitted & on)
     * Bluetooth Direct RFCOMM simultaneously so friends on hostel Wi-Fi can join over Bluetooth
     * even when the Wi-Fi router blocks device-to-device packets.
     */
    fun startHosting(nickname: String = _uiState.value.displayName) {
        leaveOrEndJam(silent = true)
        refreshBluetoothState()
        val cleanName = nickname.trim().take(24).ifBlank { defaultDeviceNickname() }
        val roomCode = JamProtocolUtils.generateRoomCode()

        hostPeers.clear()
        clientIdToPeerId.clear()
        val hostPeer = JamPeer(
            id = localPeerId,
            displayName = cleanName,
            isHost = true,
            rttMs = 0L,
            lastSeenMs = System.currentTimeMillis()
        )
        hostPeers[localPeerId] = hostPeer

        _uiState.value = _uiState.value.copy(
            role = JamRole.HOST,
            activeLinkType = JamLinkType.WIFI_LAN,
            isBluetoothHostListening = false,
            connectionState = JamConnectionState.STARTING,
            roomCode = roomCode,
            displayName = cleanName,
            hostName = cleanName,
            allowGuestPlaybackControl = false,
            peers = listOf(hostPeer),
            estimatedDriftMs = 0L,
            estimatedRttMs = 0L,
            manualSyncTrimMs = 0L,
            errorMessage = null,
            statusText = "Starting Room Jam..."
        )

        scope.launch(Dispatchers.IO) {
            val boundLan = lanTransport.startHostServer(
                roomCode = roomCode,
                hostName = cleanName,
                onClientMessage = { clientId, raw ->
                    handleIncomingWireMessage(raw, clientId = clientId, viaBluetooth = false)
                },
                onClientDisconnected = { clientId ->
                    val peerId = clientIdToPeerId.remove(clientId)
                    if (peerId != null && hostPeers.remove(peerId) != null) {
                        publishHostStateSync()
                    }
                }
            )

            val btResult = btTransport.startHostServer(
                onClientMessage = { clientId, raw ->
                    handleIncomingWireMessage(raw, clientId = clientId, viaBluetooth = true)
                },
                onClientDisconnected = { clientId ->
                    val peerId = clientIdToPeerId.remove(clientId)
                    if (peerId != null && hostPeers.remove(peerId) != null) {
                        publishHostStateSync()
                    }
                }
            )
            val btListening = btResult.isSuccess

            if (boundLan == null && !btListening) {
                _uiState.update {
                    it.copy(
                        role = JamRole.NONE,
                        connectionState = JamConnectionState.ERROR,
                        errorMessage = "Turn on Wi-Fi/Hotspot or Bluetooth to host a Room Jam"
                    )
                }
                return@launch
            }

            val lanAddr = boundLan?.let { (ip, port) -> "$ip:$port" }.orEmpty()
            val invite = boundLan?.let { (ip, port) -> JamProtocolUtils.buildLanInviteUri(roomCode, ip, port) }.orEmpty()
            val linkSummary = when {
                boundLan != null && btListening -> "Live on Wi-Fi + Bluetooth Direct"
                btListening -> "Live on Bluetooth Direct"
                else -> "Live on Wi-Fi / Hotspot"
            }

            _uiState.update {
                it.copy(
                    connectionState = JamConnectionState.CONNECTED,
                    activeLinkType = if (boundLan != null) JamLinkType.WIFI_LAN else JamLinkType.BLUETOOTH,
                    isBluetoothHostListening = btListening,
                    lanHostAddress = lanAddr,
                    inviteUri = invite,
                    statusText = linkSummary
                )
            }
            startHostHeartbeat()
            scope.launch(Dispatchers.Main.immediate) {
                bridge.onJamToast("Room Jam live · ${JamProtocolUtils.formatRoomCodeForDisplay(roomCode)}")
            }
        }
    }

    fun joinNearbyRoom(room: NearbyJamRoom, nickname: String = _uiState.value.displayName) {
        connectToLanHost(
            roomCode = room.roomCode,
            hostIp = room.hostIp,
            port = room.port,
            nickname = nickname
        )
    }

    fun joinBluetoothHost(peer: PairedBluetoothPeer, nickname: String = _uiState.value.displayName) {
        leaveOrEndJam(silent = true)
        val cleanName = nickname.trim().take(24).ifBlank { defaultDeviceNickname() }
        resetGuestSyncState()

        _uiState.value = _uiState.value.copy(
            role = JamRole.GUEST,
            activeLinkType = JamLinkType.BLUETOOTH,
            connectionState = JamConnectionState.STARTING,
            roomCode = "BTJAM",
            displayName = cleanName,
            hostName = peer.name,
            lanHostAddress = peer.name,
            inviteUri = "",
            allowGuestPlaybackControl = false,
            peers = emptyList(),
            estimatedDriftMs = 0L,
            estimatedRttMs = 0L,
            manualSyncTrimMs = 0L,
            errorMessage = null,
            statusText = "Connecting to ${peer.name} via Bluetooth..."
        )

        btTransport.connectAsGuest(
            hostMacAddress = peer.address,
            onConnected = {
                _uiState.update {
                    it.copy(
                        connectionState = JamConnectionState.CONNECTED,
                        statusText = "Bluetooth linked · Locking clock..."
                    )
                }
                sendGuestHelloAndClockBurst()
                startGuestDriftMonitor()
            },
            onMessage = { raw ->
                handleIncomingWireMessage(raw, clientId = null, viaBluetooth = true)
            },
            onDisconnected = { reason ->
                if (_uiState.value.role == JamRole.GUEST) {
                    handleUnexpectedGuestDisconnect(reason)
                }
            }
        )
    }

    fun joinRoomByCodeOrLink(rawInput: String, nickname: String = _uiState.value.displayName): Boolean {
        val parsed = JamProtocolUtils.parseLanInviteOrCode(rawInput)
        if (parsed == null) {
            _uiState.update {
                it.copy(errorMessage = "Paste a Room Jam link, Host IP:port, or tap a phone below")
            }
            return false
        }

        if (parsed.lanHostIp.isNotBlank() && parsed.lanPort > 0) {
            connectToLanHost(
                roomCode = parsed.roomCode,
                hostIp = parsed.lanHostIp,
                port = parsed.lanPort,
                nickname = nickname
            )
            return true
        }

        val matchedRoom = _uiState.value.nearbyRooms.firstOrNull {
            it.roomCode.equals(parsed.roomCode, ignoreCase = true)
        }
        if (matchedRoom == null) {
            _uiState.update {
                it.copy(
                    errorMessage = "Room ${JamProtocolUtils.formatRoomCodeForDisplay(parsed.roomCode)} not found on Wi-Fi. If you are on hostel/public Wi-Fi, connect using Bluetooth Direct below!"
                )
            }
            return false
        }

        connectToLanHost(
            roomCode = matchedRoom.roomCode,
            hostIp = matchedRoom.hostIp,
            port = matchedRoom.port,
            nickname = nickname
        )
        return true
    }

    private fun connectToLanHost(roomCode: String, hostIp: String, port: Int, nickname: String) {
        leaveOrEndJam(silent = true)
        val cleanName = nickname.trim().take(24).ifBlank { defaultDeviceNickname() }
        resetGuestSyncState()

        val inviteUri = JamProtocolUtils.buildLanInviteUri(roomCode, hostIp, port)
        _uiState.value = _uiState.value.copy(
            role = JamRole.GUEST,
            activeLinkType = JamLinkType.WIFI_LAN,
            connectionState = JamConnectionState.STARTING,
            roomCode = roomCode,
            displayName = cleanName,
            hostName = "",
            lanHostAddress = "$hostIp:$port",
            inviteUri = inviteUri,
            allowGuestPlaybackControl = false,
            peers = emptyList(),
            estimatedDriftMs = 0L,
            estimatedRttMs = 0L,
            manualSyncTrimMs = 0L,
            errorMessage = null,
            statusText = "Connecting over Wi-Fi..."
        )

        lanTransport.connectAsGuest(
            hostIp = hostIp,
            port = port,
            onConnected = {
                _uiState.update {
                    it.copy(
                        connectionState = JamConnectionState.CONNECTED,
                        statusText = "Connected · Locking room clock..."
                    )
                }
                sendGuestHelloAndClockBurst()
                startGuestDriftMonitor()
            },
            onMessage = { raw ->
                handleIncomingWireMessage(raw, clientId = null, viaBluetooth = false)
            },
            onDisconnected = { reason ->
                if (_uiState.value.role == JamRole.GUEST) {
                    handleUnexpectedGuestDisconnect(reason)
                }
            }
        )
    }

    private fun resetGuestSyncState() {
        synchronized(clockLock) {
            clockSamples.clear()
            bestClockOffsetMs = 0L
            bestRttMs = 0L
        }
        lastRemoteAnchor = null
        pendingPostBufferSnapTrackId = null
    }

    fun setManualSyncTrimMs(trimMs: Long) {
        val clamped = trimMs.coerceIn(-250L, 250L)
        _uiState.update { it.copy(manualSyncTrimMs = clamped) }
    }

    fun setAllowGuestPlaybackControl(allowed: Boolean) {
        if (_uiState.value.role != JamRole.HOST) return
        _uiState.update { it.copy(allowGuestPlaybackControl = allowed) }
        publishHostStateSync()
        bridge.onJamToast(
            if (allowed) "Everyone in the room can now control playback"
            else "Only Host can control playback"
        )
    }

    fun leaveOrEndJam(silent: Boolean = false) {
        val prevRole = _uiState.value.role
        val prevRoom = _uiState.value.roomCode
        if (prevRole != JamRole.NONE && prevRoom.isNotBlank()) {
            sendRawWire(
                JamWireMessage(
                    type = "LEAVE",
                    roomCode = prevRoom,
                    senderId = localPeerId,
                    senderName = _uiState.value.displayName,
                    seq = messageSeq.incrementAndGet(),
                    sentAtMs = System.currentTimeMillis()
                )
            )
        }

        heartbeatJob?.cancel()
        heartbeatJob = null
        driftMonitorJob?.cancel()
        driftMonitorJob = null
        if (isSpeedNudgeActive) {
            isSpeedNudgeActive = false
            scope.launch(Dispatchers.Main.immediate) {
                bridge.applyRemoteDriftSpeed(1.0f)
            }
        }
        lanTransport.stopSession()
        btTransport.stopSession()
        hostPeers.clear()
        clientIdToPeerId.clear()
        resetGuestSyncState()

        _uiState.update {
            it.copy(
                role = JamRole.NONE,
                isBluetoothHostListening = false,
                connectionState = JamConnectionState.IDLE,
                roomCode = "",
                hostName = "",
                lanHostAddress = "",
                inviteUri = "",
                allowGuestPlaybackControl = false,
                peers = emptyList(),
                estimatedDriftMs = 0L,
                estimatedRttMs = 0L,
                manualSyncTrimMs = 0L,
                statusText = "",
                errorMessage = null
            )
        }

        if (!silent && prevRole != JamRole.NONE) {
            bridge.onJamToast(if (prevRole == JamRole.HOST) "Room Jam ended" else "Left Room Jam")
        }
    }

    // --- Playback event hooks called by PlayerViewModel ---

    fun onLocalPlaybackStateChanged() {
        if (applyingRemoteSync.get()) return
        val state = _uiState.value
        if (!state.isActive) return
        if (state.role == JamRole.HOST) {
            publishHostStateSync()
        } else if (state.role == JamRole.GUEST && state.allowGuestPlaybackControl) {
            val snap = bridge.getPlaybackSnapshot()
            sendRawWire(
                JamWireMessage(
                    type = "PLAYBACK_CMD",
                    roomCode = state.roomCode,
                    senderId = localPeerId,
                    senderName = state.displayName,
                    seq = messageSeq.incrementAndGet(),
                    sentAtMs = System.currentTimeMillis(),
                    cmdAction = "SYNC_ALL",
                    track = snap.currentTrack,
                    queue = snap.queue.take(25),
                    isPlaying = snap.isPlaying,
                    anchorPositionMs = snap.positionMs,
                    playbackSpeed = snap.playbackSpeed
                )
            )
        }
    }

    fun onLocalSeek(positionMs: Long) {
        if (applyingRemoteSync.get()) return
        val state = _uiState.value
        if (!state.isActive) return
        if (state.role == JamRole.HOST) {
            publishHostStateSync(overridePositionMs = positionMs)
        } else if (state.role == JamRole.GUEST && state.allowGuestPlaybackControl) {
            sendRawWire(
                JamWireMessage(
                    type = "PLAYBACK_CMD",
                    roomCode = state.roomCode,
                    senderId = localPeerId,
                    senderName = state.displayName,
                    seq = messageSeq.incrementAndGet(),
                    sentAtMs = System.currentTimeMillis(),
                    cmdAction = "SEEK",
                    seekPositionMs = positionMs
                )
            )
        }
    }

    fun onLocalQueueAdd(song: SongItem) {
        if (applyingRemoteSync.get()) return
        val state = _uiState.value
        if (!state.isActive) return
        if (state.role == JamRole.HOST) {
            publishHostStateSync()
        } else if (state.role == JamRole.GUEST) {
            sendRawWire(
                JamWireMessage(
                    type = "QUEUE_ADD",
                    roomCode = state.roomCode,
                    senderId = localPeerId,
                    senderName = state.displayName,
                    seq = messageSeq.incrementAndGet(),
                    sentAtMs = System.currentTimeMillis(),
                    addedSong = song
                )
            )
            bridge.onJamToast("Sent \"${song.title}\" to Room Jam queue")
        }
    }

    // --- Internal Protocol Handling ---

    private fun startHostHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch(Dispatchers.Main) {
            while (isActive && _uiState.value.role == JamRole.HOST) {
                delay(3_000L)
                publishHostStateSync()
            }
        }
    }

    private fun sendGuestHelloAndClockBurst() {
        val state = _uiState.value
        if (state.role != JamRole.GUEST || state.roomCode.isBlank()) return
        scope.launch(Dispatchers.IO) {
            sendRawWire(
                JamWireMessage(
                    type = "HELLO",
                    roomCode = state.roomCode,
                    senderId = localPeerId,
                    senderName = state.displayName,
                    seq = messageSeq.incrementAndGet(),
                    sentAtMs = System.currentTimeMillis()
                )
            )
            // 6 rapid NTP pings to lock clock offset within a few milliseconds
            repeat(6) { idx ->
                delay(if (idx == 0) 60L else 120L)
                if (_uiState.value.role != JamRole.GUEST) return@launch
                sendGuestClockPing()
            }
        }
    }

    private fun sendGuestClockPing() {
        val state = _uiState.value
        if (state.role != JamRole.GUEST || state.roomCode.isBlank()) return
        val now = System.currentTimeMillis()
        sendRawWire(
            JamWireMessage(
                type = "PING",
                roomCode = state.roomCode,
                senderId = localPeerId,
                senderName = state.displayName,
                seq = messageSeq.incrementAndGet(),
                sentAtMs = now,
                pingId = "p_${now.toString(36)}",
                clientT0Ms = now
            )
        )
    }

    private fun startGuestDriftMonitor() {
        driftMonitorJob?.cancel()
        driftMonitorJob = scope.launch(Dispatchers.Main) {
            var tick = 0
            while (isActive && _uiState.value.role == JamRole.GUEST) {
                delay(350L)
                tick++
                // Re-calibrate clock every ~10 seconds (28 ticks * 350ms)
                if (tick % 28 == 0) {
                    sendGuestClockPing()
                }
                val anchor = lastRemoteAnchor ?: continue
                if (!anchor.isPlaying) {
                    if (isSpeedNudgeActive) {
                        isSpeedNudgeActive = false
                        bridge.applyRemoteDriftSpeed(anchor.basePlaybackSpeed)
                    }
                    continue
                }
                val snap = bridge.getPlaybackSnapshot()
                if (snap.currentTrack?.id != anchor.trackId || !snap.isPlaying || snap.isResolvingStream) continue

                val expectedPos = JamProtocolUtils.computeExpectedPositionMs(
                    anchorPositionMs = anchor.anchorPositionMs,
                    isPlaying = true,
                    hostSentAtMs = anchor.hostSentAtMs,
                    localNowMs = System.currentTimeMillis(),
                    clockOffsetMs = bestClockOffsetMs,
                    playbackSpeed = anchor.basePlaybackSpeed,
                    manualSyncTrimMs = _uiState.value.manualSyncTrimMs
                )

                // Instant post-buffer snap: the first tick after a new track finishes buffering,
                // jump straight onto the live beat (with +75ms pipeline lead) instead of starting late!
                if (pendingPostBufferSnapTrackId == anchor.trackId) {
                    pendingPostBufferSnapTrackId = null
                    val initialDrift = abs(expectedPos - snap.positionMs)
                    if (initialDrift > 60L) {
                        runWithRemoteGuard {
                            bridge.applyRemoteSeek((expectedPos + JamProtocolUtils.SEEK_PIPELINE_LEAD_MS).coerceAtLeast(0L))
                        }
                        _uiState.update { it.copy(estimatedDriftMs = 0L) }
                        continue
                    }
                }

                val driftMs = expectedPos - snap.positionMs
                _uiState.update { it.copy(estimatedDriftMs = abs(driftMs)) }

                when (val action = JamProtocolUtils.decideDriftAction(snap.positionMs, expectedPos)) {
                    DriftCorrectionAction.None -> {
                        if (isSpeedNudgeActive) {
                            isSpeedNudgeActive = false
                            bridge.applyRemoteDriftSpeed(anchor.basePlaybackSpeed)
                        }
                    }
                    is DriftCorrectionAction.SpeedNudge -> {
                        isSpeedNudgeActive = true
                        bridge.applyRemoteDriftSpeed(
                            (anchor.basePlaybackSpeed * action.speedMultiplier).coerceIn(0.92f, 1.08f)
                        )
                    }
                    is DriftCorrectionAction.HardSeek -> {
                        if (isSpeedNudgeActive) {
                            isSpeedNudgeActive = false
                            bridge.applyRemoteDriftSpeed(anchor.basePlaybackSpeed)
                        }
                        runWithRemoteGuard {
                            bridge.applyRemoteSeek(action.targetPositionMs)
                        }
                    }
                }
            }
        }
    }

    private fun publishHostStateSync(overridePositionMs: Long? = null) {
        scope.launch(Dispatchers.Main.immediate) {
            val state = _uiState.value
            if (state.role != JamRole.HOST || state.roomCode.isBlank()) return@launch
            val snap = bridge.getPlaybackSnapshot()
            val peerList = hostPeers.values.sortedByDescending { it.isHost }
            _uiState.update { it.copy(peers = peerList) }

            // Keep direct CDN streamUrls (JioSaavn/SoundCloud) so guests skip redundant URL resolution,
            // while stripping IP-bound googlevideo or local file/content URIs so guests resolve cleanly.
            val shareableTrack = snap.currentTrack?.let { sanitizeTrackForShare(it) }
            val shareableQueue = snap.queue.take(25).map { sanitizeTrackForShare(it) }

            val msg = JamWireMessage(
                type = "STATE_SYNC",
                roomCode = state.roomCode,
                senderId = localPeerId,
                senderName = state.displayName,
                seq = messageSeq.incrementAndGet(),
                sentAtMs = System.currentTimeMillis(),
                track = shareableTrack,
                queue = shareableQueue,
                isPlaying = snap.isPlaying,
                anchorPositionMs = (overridePositionMs ?: snap.positionMs).coerceAtLeast(0L),
                playbackSpeed = snap.playbackSpeed,
                allowGuestPlaybackControl = state.allowGuestPlaybackControl,
                peers = peerList
            )
            sendRawWire(msg)
        }
    }

    private fun sanitizeTrackForShare(song: SongItem): SongItem {
        val url = song.streamUrl
        val isReusableCdnUrl = url.startsWith("http", ignoreCase = true) &&
            !url.contains("googlevideo.com", ignoreCase = true)
        return song.copy(
            streamUrl = if (isReusableCdnUrl) url else "",
            localFilePath = "",
            isDownloaded = false
        )
    }

    private fun handleIncomingWireMessage(rawJson: String, clientId: String?, viaBluetooth: Boolean) {
        val msg = runCatching { json.decodeFromString<JamWireMessage>(rawJson) }.getOrNull() ?: return
        if (msg.senderId == localPeerId) return

        val state = _uiState.value
        if (!state.isActive) return
        val acceptAnyRoom = state.roomCode == "LANJAM" || state.roomCode == "BTJAM" ||
            msg.roomCode == "LANJAM" || msg.roomCode == "BTJAM"
        if (!acceptAnyRoom && !msg.roomCode.equals(state.roomCode, ignoreCase = true)) return

        when (state.role) {
            JamRole.HOST -> handleHostReceivedMessage(msg, clientId, viaBluetooth)
            JamRole.GUEST -> handleGuestReceivedMessage(msg)
            JamRole.NONE -> Unit
        }
    }

    private fun handleHostReceivedMessage(msg: JamWireMessage, clientId: String?, viaBluetooth: Boolean) {
        val now = System.currentTimeMillis()
        if (clientId != null && msg.senderId.isNotBlank()) {
            clientIdToPeerId[clientId] = msg.senderId
        }
        if (msg.senderId.isNotBlank() && msg.type != "LEAVE") {
            hostPeers[msg.senderId] = JamPeer(
                id = msg.senderId,
                displayName = msg.senderName.ifBlank { "Guest" },
                isHost = false,
                rttMs = hostPeers[msg.senderId]?.rttMs ?: 0L,
                lastSeenMs = now
            )
        }

        when (msg.type) {
            "HELLO" -> {
                _uiState.update {
                    it.copy(
                        peers = hostPeers.values.sortedByDescending { p -> p.isHost },
                        statusText = "${hostPeers.size} speakers synced in room"
                    )
                }
                publishHostStateSync()
                val viaLabel = if (viaBluetooth) " via Bluetooth" else ""
                scope.launch(Dispatchers.Main.immediate) {
                    bridge.onJamToast("${msg.senderName.ifBlank { "A phone" }} joined Room Jam$viaLabel")
                }
            }

            "PING" -> {
                val pong = JamWireMessage(
                    type = "PONG",
                    roomCode = _uiState.value.roomCode,
                    senderId = localPeerId,
                    senderName = _uiState.value.displayName,
                    seq = messageSeq.incrementAndGet(),
                    sentAtMs = System.currentTimeMillis(),
                    pingId = msg.pingId,
                    clientT0Ms = msg.clientT0Ms,
                    hostT1Ms = now,
                    hostT2Ms = System.currentTimeMillis()
                )
                val encoded = json.encodeToString(pong)
                if (clientId != null) {
                    if (viaBluetooth) btTransport.sendToGuest(clientId, encoded)
                    else lanTransport.sendToGuest(clientId, encoded)
                } else {
                    sendRawWire(pong)
                }
            }

            "QUEUE_ADD" -> {
                val added = msg.addedSong ?: return
                scope.launch(Dispatchers.Main) {
                    runWithRemoteGuard {
                        bridge.applyRemoteQueueAdd(added, msg.senderName.ifBlank { "Guest" })
                    }
                    publishHostStateSync()
                }
            }

            "PLAYBACK_CMD" -> {
                if (!_uiState.value.allowGuestPlaybackControl) return
                scope.launch(Dispatchers.Main) {
                    runWithRemoteGuard {
                        when (msg.cmdAction) {
                            "SEEK" -> bridge.applyRemoteSeek(msg.seekPositionMs)
                            "SYNC_ALL" -> {
                                val targetTrack = msg.track
                                val currentSnap = bridge.getPlaybackSnapshot()
                                if (targetTrack != null && targetTrack.id != currentSnap.currentTrack?.id) {
                                    bridge.applyRemoteTrackAndPlay(
                                        track = targetTrack,
                                        queue = msg.queue.ifEmpty { listOf(targetTrack) },
                                        positionMs = msg.anchorPositionMs,
                                        isPlaying = msg.isPlaying
                                    )
                                } else {
                                    bridge.applyRemotePlayPause(msg.isPlaying, msg.anchorPositionMs)
                                }
                            }
                        }
                    }
                    publishHostStateSync()
                }
            }

            "LEAVE" -> {
                if (hostPeers.remove(msg.senderId) != null) {
                    publishHostStateSync()
                }
            }
        }
    }

    private fun handleGuestReceivedMessage(msg: JamWireMessage) {
        when (msg.type) {
            "PONG" -> {
                if (msg.clientT0Ms <= 0L) return
                val t3 = System.currentTimeMillis()
                val (offset, rtt) = JamProtocolUtils.computeClockOffsetAndRtt(
                    clientT0Ms = msg.clientT0Ms,
                    hostT1Ms = msg.hostT1Ms,
                    hostT2Ms = msg.hostT2Ms,
                    clientT3Ms = t3
                )
                val (bestOffset, bestRtt) = synchronized(clockLock) {
                    clockSamples.addLast(offset to rtt)
                    while (clockSamples.size > 8) clockSamples.removeFirst()
                    val best = clockSamples.minByOrNull { it.second } ?: (offset to rtt)
                    bestClockOffsetMs = best.first
                    bestRttMs = best.second
                    best
                }
                _uiState.update {
                    it.copy(
                        clockOffsetMs = bestOffset,
                        estimatedRttMs = bestRtt
                    )
                }
            }

            "STATE_SYNC" -> {
                val hostName = msg.senderName.ifBlank {
                    msg.peers.firstOrNull { it.isHost }?.displayName ?: "Host"
                }
                val resolvedRoomCode = msg.roomCode.takeIf { it.length >= 4 && it != "BTJAM" }
                    ?: _uiState.value.roomCode
                val linkPrefix = if (_uiState.value.activeLinkType == JamLinkType.BLUETOOTH) "Bluetooth" else "Wi-Fi"
                _uiState.update {
                    it.copy(
                        connectionState = JamConnectionState.CONNECTED,
                        roomCode = resolvedRoomCode,
                        hostName = hostName,
                        allowGuestPlaybackControl = msg.allowGuestPlaybackControl,
                        peers = msg.peers.ifEmpty { it.peers },
                        statusText = "$linkPrefix locked with $hostName (${bestRttMs} ms)"
                    )
                }

                val remoteTrack = msg.track ?: return
                val expectedPos = JamProtocolUtils.computeExpectedPositionMs(
                    anchorPositionMs = msg.anchorPositionMs,
                    isPlaying = msg.isPlaying,
                    hostSentAtMs = msg.sentAtMs,
                    localNowMs = System.currentTimeMillis(),
                    clockOffsetMs = bestClockOffsetMs,
                    playbackSpeed = msg.playbackSpeed,
                    manualSyncTrimMs = _uiState.value.manualSyncTrimMs
                )
                lastRemoteAnchor = RemoteSyncAnchor(
                    trackId = remoteTrack.id,
                    anchorPositionMs = msg.anchorPositionMs,
                    hostSentAtMs = msg.sentAtMs,
                    isPlaying = msg.isPlaying,
                    basePlaybackSpeed = msg.playbackSpeed
                )

                scope.launch(Dispatchers.Main) {
                    val localSnap = bridge.getPlaybackSnapshot()
                    val isDifferentTrack = localSnap.currentTrack?.id != remoteTrack.id
                    if (isDifferentTrack) {
                        pendingPostBufferSnapTrackId = remoteTrack.id
                        runWithRemoteGuard {
                            bridge.applyRemoteTrackAndPlay(
                                track = remoteTrack,
                                queue = msg.queue.ifEmpty { listOf(remoteTrack) },
                                positionMs = expectedPos + JamProtocolUtils.SEEK_PIPELINE_LEAD_MS,
                                isPlaying = msg.isPlaying
                            )
                        }
                    } else if (!localSnap.isResolvingStream) {
                        val drift = abs(expectedPos - localSnap.positionMs)
                        _uiState.update { it.copy(estimatedDriftMs = drift) }
                        if (localSnap.isPlaying != msg.isPlaying) {
                            runWithRemoteGuard {
                                bridge.applyRemotePlayPause(
                                    isPlaying = msg.isPlaying,
                                    positionMs = if (msg.isPlaying) expectedPos + JamProtocolUtils.SEEK_PIPELINE_LEAD_MS else expectedPos
                                )
                            }
                        } else if (drift > JamProtocolUtils.DRIFT_HARD_SEEK_THRESHOLD_MS) {
                            runWithRemoteGuard {
                                bridge.applyRemoteSeek(expectedPos + JamProtocolUtils.SEEK_PIPELINE_LEAD_MS)
                            }
                        }
                    }
                }
            }

            "LEAVE" -> {
                if (msg.senderName.equals(_uiState.value.hostName, ignoreCase = true) ||
                    _uiState.value.peers.any { it.id == msg.senderId && it.isHost }
                ) {
                    scope.launch(Dispatchers.Main) {
                        bridge.onJamToast("Host ended the Room Jam")
                        leaveOrEndJam(silent = true)
                    }
                }
            }
        }
    }

    private fun handleUnexpectedGuestDisconnect(reason: String?) {
        heartbeatJob?.cancel()
        heartbeatJob = null
        driftMonitorJob?.cancel()
        driftMonitorJob = null
        if (isSpeedNudgeActive) {
            isSpeedNudgeActive = false
            scope.launch(Dispatchers.Main.immediate) {
                bridge.applyRemoteDriftSpeed(1.0f)
            }
        }
        _uiState.update {
            it.copy(
                connectionState = JamConnectionState.ERROR,
                errorMessage = reason ?: "Disconnected from Room Jam host",
                statusText = "Connection lost"
            )
        }
    }

    private fun sendRawWire(msg: JamWireMessage) {
        val payload = json.encodeToString(msg)
        val state = _uiState.value
        scope.launch(Dispatchers.IO) {
            if (state.role == JamRole.HOST) {
                lanTransport.broadcastToGuests(payload)
                btTransport.broadcastToGuests(payload)
            } else if (state.role == JamRole.GUEST) {
                if (state.activeLinkType == JamLinkType.BLUETOOTH) {
                    btTransport.sendFromGuest(payload)
                } else {
                    lanTransport.sendFromGuest(payload)
                }
            }
        }
    }

    private inline fun runWithRemoteGuard(block: () -> Unit) {
        applyingRemoteSync.set(true)
        try {
            block()
        } finally {
            applyingRemoteSync.set(false)
        }
    }

    fun release() {
        stopNearbyDiscovery()
        leaveOrEndJam(silent = true)
    }
}
