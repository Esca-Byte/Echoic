package com.example.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.MainActivity
import com.example.R
import com.example.data.local.MusicDao
import com.example.data.local.MusicDatabase
import com.example.data.local.PlaybackSessionStore
import com.example.data.model.PlayerRepeatMode
import com.example.data.model.SongItem
import com.example.data.remote.ScrobbleManager
import com.example.data.remote.SponsorBlockClient
import com.example.data.remote.SponsorSkipSegment
import com.example.data.repository.MusicRepository
import com.example.widget.MiniPlayerWidgetProvider
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    private var mediaSession: MediaLibrarySession? = null
    private lateinit var player: ExoPlayer
    private var crossfadePlayer: ExoPlayer? = null
    private lateinit var cacheDataSourceFactory: CacheDataSource.Factory
    private lateinit var loadControl: DefaultLoadControl
    private lateinit var audioAttributes: AudioAttributes
    private lateinit var forwardingPlayer: SpiralForwardingPlayer
    private lateinit var repository: MusicRepository
    private var musicDao: MusicDao? = null

    private var audioManager: AudioManager? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null
    private var audioDeviceCallbackReadyAtMs: Long = 0L

    // Android Auto browse cache (mediaId -> SongItem & parent queue)
    private val autoSongCache = ConcurrentHashMap<String, SongItem>()
    private val autoQueueBySongId = ConcurrentHashMap<String, List<SongItem>>()
    private val autoSearchCache = ConcurrentHashMap<String, List<SongItem>>()
    private val autoJson = Json { ignoreUnknownKeys = true }

    // Scrobble session tracking (ListenBrainz & Last.fm)
    private var scrobbleTrackId: String? = null
    private var scrobbleListenedMs: Long = 0L
    private var scrobbleSubmitted: Boolean = false
    private var scrobbleStartedAtSec: Long = 0L

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var isEqEnabled: Boolean = false
    private var isLoudnessNormEnabled: Boolean = false
    private var savedLoudnessGainMb: Int = 350
    private val savedBandLevelsMb = ShortArray(5) { idx ->
        when (idx) {
            0 -> 300
            1 -> 150
            2 -> 0
            3 -> 200
            else -> 350
        }
    }
    private var savedBassBoostStrength: Short = 250

    private var crossfadeSeconds: Int = 0
    private var gaplessPlaybackEnabled: Boolean = true
    private var sponsorBlockEnabled: Boolean = true
    private var currentSponsorTrackId: String? = null
    private var currentSponsorSegments: List<SponsorSkipSegment> = emptyList()
    private val skippedSponsorSegmentIndices = mutableSetOf<Int>()
    private var sponsorFetchJob: Job? = null
    private var isServiceShuffled: Boolean = false
    private var serviceRepeatMode: PlayerRepeatMode = PlayerRepeatMode.OFF

    private var transitionWakeLock: PowerManager.WakeLock? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var fadeOutJob: Job? = null
    private var backgroundSkipJob: Job? = null
    private var lookaheadPreResolveJob: Job? = null
    private var backgroundAutoQueueJob: Job? = null
    private var transitionMonitorJob: Job? = null
    private var activeCrossfadeJob: Job? = null
    private var preparedCrossfadeSongId: String? = null
    private var preparedCrossfadeUrl: String? = null
    private var crossfadeTriggeredTrackId: String? = null
    private var serviceConsecutiveFailures: Int = 0
    private val servicePlaySeq = java.util.concurrent.atomic.AtomicLong(0L)
    private val wakeLockSeq = java.util.concurrent.atomic.AtomicLong(0L)

    override fun onCreate() {
        super.onCreate()

        MusicRepository.registerAppContext(applicationContext)
        MusicRepository.updateAudioQualitySettings(
            PlaybackSessionStore.loadAudioQualitySettings(applicationContext),
            clearResolvedCache = false
        )

        val dao = runCatching {
            MusicDatabase.getInstance(applicationContext).musicDao()
        }.getOrNull()
        musicDao = dao
        repository = MusicRepository(dao)

        // Restore saved audio/EQ preferences immediately so cold-boot widget playback uses user profile
        val savedAudio = PlaybackSessionStore.loadAudioSettings(applicationContext)
        isEqEnabled = savedAudio.isEnabled
        savedAudio.bands.forEachIndexed { idx, band ->
            if (idx in savedBandLevelsMb.indices) {
                savedBandLevelsMb[idx] = band.currentLevelMb
            }
        }
        savedBassBoostStrength = savedAudio.bassBoostStrength.toShort()
        crossfadeSeconds = savedAudio.crossfadeSeconds.coerceIn(0, 12)
        gaplessPlaybackEnabled = savedAudio.gaplessPlayback
        sponsorBlockEnabled = savedAudio.sponsorBlockEnabled
        isLoudnessNormEnabled = savedAudio.loudnessNormalizationEnabled
        savedLoudnessGainMb = savedAudio.loudnessTargetGainMb.coerceIn(0, 800)

        // Restore persisted queue/session if service started fresh (e.g. from widget or notification)
        if (activeServiceSong == null && serviceQueue.isEmpty()) {
            PlaybackSessionStore.loadSession(applicationContext)?.let { session ->
                activeServiceSong = session.currentTrack
                serviceQueue = session.queue
                isServiceShuffled = session.isShuffled
                serviceRepeatMode = runCatching {
                    PlayerRepeatMode.valueOf(session.repeatModeName)
                }.getOrDefault(PlayerRepeatMode.OFF)
            }
        }

        // 1. Configure 500MB LRU Disk Cache wrapped in CacheDataSource.Factory
        // Use ResolvingDataSource so YouTube googlevideo.com streams (c=ANDROID_VR, c=IOS, etc.)
        // receive the exact matching client User-Agent header instead of getting HTTP 403 Forbidden.
        val simpleCache = getOrCreateCache(applicationContext)
        val upstreamHttpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(null)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(12_000)
            .setAllowCrossProtocolRedirects(true)
        val baseUpstreamFactory = DefaultDataSource.Factory(applicationContext, upstreamHttpFactory)
        val resolvingUpstreamFactory = ResolvingDataSource.Factory(baseUpstreamFactory) { dataSpec: DataSpec ->
            val scheme = dataSpec.uri.scheme?.lowercase()
            if (scheme == "content" || scheme == "file") {
                return@Factory dataSpec
            }
            val urlString = dataSpec.uri.toString()
            val dynamicUserAgent = MusicRepository.resolveStreamUserAgent(urlString)
            dataSpec.withAdditionalHeaders(mapOf("User-Agent" to dynamicUserAgent))
        }

        cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(resolvingUpstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        // 2. Configure DefaultLoadControl tuned for ultra-fast 500ms audio start
        loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 50_000,
                /* bufferForPlaybackMs = */ 500,
                /* bufferForPlaybackAfterRebufferMs = */ 1_500
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        // 3. Configure AudioAttributes with automatic audio focus & ducking
        audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(cacheDataSourceFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachHardwareAudioEffects(audioSessionId)
                attachLoudnessNormalization(audioSessionId)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isServiceCurrentlyPlaying = isPlaying
                val activeSong = activeServiceSong ?: extractSongFromMediaItem(player.currentMediaItem)
                MiniPlayerWidgetProvider.syncWidget(applicationContext, activeSong, isPlaying)
                EchoicQuickSettingsTileService.requestTileSync(applicationContext)
                broadcastCurrentTrackToSmartwatches(activeSong, isPlaying)
                if (isPlaying && activeSong != null) {
                    onTrackStartedForScrobble(activeSong)
                }
                if (!isPlaying && activeSong != null) {
                    persistServiceSessionSnapshot()
                }
            }

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                val activeSong = activeServiceSong ?: extractSongFromMediaItem(player.currentMediaItem)
                if (activeSong != null) {
                    broadcastCurrentTrackToSmartwatches(activeSong, player.isPlaying)
                }
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                val activeSong = activeServiceSong ?: extractSongFromMediaItem(player.currentMediaItem)
                updateNotificationActionButtons(
                    isFavorite = activeSong?.isFavorite == true,
                    isShuffled = isServiceShuffled || shuffleModeEnabled
                )
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val transitionedSong = extractSongFromMediaItem(mediaItem)
                if (transitionedSong != null) {
                    val prevId = activeServiceSong?.id
                    activeServiceSong = transitionedSong
                    crossfadeTriggeredTrackId = null
                    updateNotificationActionButtons(
                        isFavorite = transitionedSong.isFavorite,
                        isShuffled = isServiceShuffled
                    )
                    MiniPlayerWidgetProvider.syncWidget(applicationContext, transitionedSong, player.isPlaying)
                    EchoicQuickSettingsTileService.requestTileSync(applicationContext)
                    broadcastCurrentTrackToSmartwatches(transitionedSong, player.isPlaying)
                    persistServiceSessionSnapshot()
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && prevId != transitionedSong.id) {
                        serviceScope.launch {
                            _serviceEvents.emit(ServicePlaybackEvent.TrackTransitioned(transitionedSong))
                        }
                    }
                    onTrackStartedForScrobble(transitionedSong)
                    loadSponsorBlockSegmentsForTrack(transitionedSong)
                    scheduleLookaheadPreResolve(transitionedSong)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    serviceConsecutiveFailures = 0
                    val activeSong = activeServiceSong ?: extractSongFromMediaItem(player.currentMediaItem)
                    if (activeSong != null) {
                        MiniPlayerWidgetProvider.syncWidget(applicationContext, activeSong, player.isPlaying)
                        broadcastCurrentTrackToSmartwatches(activeSong, player.isPlaying)
                        loadSponsorBlockSegmentsForTrack(activeSong)
                        scheduleLookaheadPreResolve(activeSong)
                    }
                } else if (playbackState == Player.STATE_ENDED) {
                    if (stopAfterCurrentTrackFlag) {
                        cancelActiveCrossfade()
                        stopAfterCurrentTrackFlag = false
                        player.pause()
                        MiniPlayerWidgetProvider.syncWidget(
                            applicationContext,
                            activeServiceSong ?: extractSongFromMediaItem(player.currentMediaItem),
                            false
                        )
                        persistServiceSessionSnapshot()
                        serviceScope.launch {
                            _serviceEvents.emit(ServicePlaybackEvent.SleepTimerEndedTrack)
                        }
                        return
                    }
                    if (activeCrossfadeJob?.isActive == true || backgroundSkipJob?.isActive == true) {
                        // Track transition is already actively running
                        return
                    }
                    if (serviceRepeatMode == PlayerRepeatMode.ONE || player.repeatMode == Player.REPEAT_MODE_ONE) {
                        player.seekTo(0L)
                        player.playWhenReady = true
                        player.play()
                    } else {
                        // Autonomous background auto-advance (foreground, background, or screen-off)
                        handleBackgroundSkipNext(autoTriggered = true)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                cancelActiveCrossfade()
                val activeSong = activeServiceSong ?: extractSongFromMediaItem(player.currentMediaItem) ?: return
                val failedUrl = activeSong.streamUrl
                repository.invalidateStreamUrl(activeSong.id, failedUrl)
                replaceSongInServiceQueue(activeSong.copy(streamUrl = ""))
                val wakeToken = acquireTransitionWakeLock()

                val seq = servicePlaySeq.incrementAndGet()
                backgroundSkipJob?.cancel()
                backgroundSkipJob = serviceScope.launch {
                    try {
                        val alternateUrl = withContext(Dispatchers.IO) {
                            repository.getAlternateStreamUrl(activeSong, failedUrl)
                        }
                        if (seq != servicePlaySeq.get()) return@launch
                        if (!alternateUrl.isNullOrBlank()) {
                            serviceConsecutiveFailures = 0
                            val recoveredSong = activeSong.copy(streamUrl = alternateUrl)
                            activeServiceSong = recoveredSong
                            replaceSongInServiceQueue(recoveredSong)
                            playMediaItemAtomically(recoveredSong)
                            MiniPlayerWidgetProvider.syncWidget(applicationContext, recoveredSong, true)
                            persistServiceSessionSnapshot()
                            _serviceEvents.emit(ServicePlaybackEvent.TrackTransitioned(recoveredSong))
                            scheduleLookaheadPreResolve(recoveredSong)
                        } else {
                            serviceConsecutiveFailures++
                            if (serviceConsecutiveFailures < 5 && (serviceQueue.size > 1 || autoQueueEnabled)) {
                                handleBackgroundSkipNext(autoTriggered = true)
                            } else {
                                MiniPlayerWidgetProvider.syncWidget(applicationContext, activeSong, false)
                                _serviceEvents.emit(ServicePlaybackEvent.StreamUnavailable(activeSong))
                            }
                        }
                    } finally {
                        releaseTransitionWakeLock(wakeToken)
                    }
                }
            }
        })

        applyExoPlayerRepeatMode()

        if (savedAudio.playbackSpeed != 1.0f || savedAudio.playbackPitch != 1.0f) {
            player.playbackParameters = PlaybackParameters(
                savedAudio.playbackSpeed.coerceIn(0.5f, 2.0f),
                savedAudio.playbackPitch.coerceIn(0.75f, 1.5f)
            )
        }

        if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
            attachHardwareAudioEffects(player.audioSessionId)
            attachLoudnessNormalization(player.audioSessionId)
        }

        startTransitionMonitorLoop()

        // 4. Wrap ExoPlayer in SpiralForwardingPlayer so Lock Screen, Notification,
        // and Bluetooth headsets always show active Next & Previous buttons
        forwardingPlayer = SpiralForwardingPlayer(player)

        // 5. PendingIntent to open MainActivity from lock-screen / system notification
        val sessionIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            sessionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val sessionExtras = Bundle().apply {
            putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_PREV, true)
            putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_NEXT, true)
        }

        mediaSession = MediaLibrarySession.Builder(this, forwardingPlayer, SpiralSessionCallback())
            .setSessionActivity(pendingIntent)
            .setBitmapLoader(CacheBitmapLoader(CoilMediaBitmapLoader(applicationContext)))
            .setExtras(sessionExtras)
            .setCustomLayout(
                buildMediaActionCommandLayout(
                    isFavorite = activeServiceSong?.isFavorite == true,
                    isShuffled = isServiceShuffled
                )
            )
            .build()

        setMediaNotificationProvider(EchoicMediaNotificationProvider(this))
        registerBluetoothAudioDeviceCallback()
    }

    private fun registerBluetoothAudioDeviceCallback() {
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            audioManager = am
            audioDeviceCallbackReadyAtMs = System.currentTimeMillis() + 1_500L
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                    if (System.currentTimeMillis() < audioDeviceCallbackReadyAtMs) return
                    val btDevice = addedDevices.firstOrNull { dev ->
                        dev.isSink && isBluetoothOrCarAudioDevice(dev.type)
                    } ?: return
                    val deviceLabel = btDevice.productName?.toString()?.trim().orEmpty()
                        .ifBlank { "Bluetooth Audio" }
                    handleBluetoothOrCarAudioConnected(deviceLabel)
                }
            }
            audioDeviceCallback = cb
            am.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
        }
    }

    private fun isBluetoothOrCarAudioDevice(deviceType: Int): Boolean {
        val isBleHeadset = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (deviceType == AudioDeviceInfo.TYPE_BLE_HEADSET || deviceType == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        return deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            deviceType == AudioDeviceInfo.TYPE_BUS ||
            isBleHeadset
    }

    private fun handleBluetoothOrCarAudioConnected(deviceName: String) {
        val btSettings = PlaybackSessionStore.loadBluetoothBehaviorSettings(applicationContext)
        if (btSettings.autoResumeOnConnect && ::player.isInitialized && !player.isPlaying) {
            if (player.mediaItemCount > 0) {
                player.play()
            } else {
                ensureQueueLoadedFromStorage()
                val saved = PlaybackSessionStore.loadSession(applicationContext)
                val target = activeServiceSong ?: saved?.currentTrack
                val resumePos = saved?.takeIf { it.currentTrack?.id == target?.id }?.progressMs ?: 0L
                if (target != null) {
                    resolveAndPlayInService(target, startPositionMs = resumePos)
                }
            }
        }
        if (btSettings.autoDrivingModeOnConnect) {
            serviceScope.launch {
                _serviceEvents.emit(ServicePlaybackEvent.BluetoothAudioConnected(deviceName))
            }
        }
    }

    private fun onTrackStartedForScrobble(song: SongItem) {
        if (scrobbleTrackId == song.id) return
        scrobbleTrackId = song.id
        scrobbleListenedMs = 0L
        scrobbleSubmitted = false
        scrobbleStartedAtSec = System.currentTimeMillis() / 1000L
        serviceScope.launch {
            runCatching { ScrobbleManager.submitNowPlaying(applicationContext, song) }
        }
    }

    private fun broadcastCurrentTrackToSmartwatches(
        song: SongItem?,
        isPlaying: Boolean
    ) {
        val target = song ?: activeServiceSong ?: extractSongFromMediaItem(
            if (::player.isInitialized) player.currentMediaItem else null
        ) ?: return
        val queueSnapshot = serviceQueue
        val queueIdx = queueSnapshot.indexOfFirst { it.id == target.id }.coerceAtLeast(0)
        val posMs = if (::player.isInitialized) player.currentPosition.coerceAtLeast(0L) else 0L
        val durMs = if (::player.isInitialized && player.duration != C.TIME_UNSET && player.duration > 0L) {
            player.duration
        } else {
            target.durationMs
        }
        AvrcpMetadataBroadcaster.broadcastNowPlaying(
            context = applicationContext,
            song = target,
            isPlaying = isPlaying,
            positionMs = posMs,
            durationMs = durMs,
            queueSize = queueSnapshot.size.coerceAtLeast(1),
            queuePosition = queueIdx
        )
    }

    private fun isTrackTransitionInFlight(): Boolean {
        return backgroundSkipJob?.isActive == true || activeCrossfadeJob?.isActive == true
    }

    private fun acquireTransitionWakeLock(timeoutMs: Long = 25_000L): Long {
        val token = wakeLockSeq.incrementAndGet()
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return token
            val wl = transitionWakeLock ?: pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "Echoic:PlaybackTransitionWakeLock"
            ).apply {
                setReferenceCounted(false)
                transitionWakeLock = this
            }
            wl.acquire(timeoutMs)
        }
        return token
    }

    private fun releaseTransitionWakeLock(token: Long? = null) {
        if (token != null && wakeLockSeq.get() != token) return
        runCatching {
            transitionWakeLock?.let { if (it.isHeld) it.release() }
        }
    }

    /**
     * Atomically swaps the active MediaItem on ExoPlayer WITHOUT calling player.stop() or player.clearMediaItems().
     * This prevents MediaSessionService from seeing mediaItemCount == 0 and dismissing the notification panel.
     */
    private fun playMediaItemAtomically(song: SongItem, startPositionMs: Long = 0L) {
        if (!::player.isInitialized) return
        player.volume = 1.0f
        val item = buildMediaItemForSong(song)
        player.setMediaItem(item, startPositionMs.coerceAtLeast(0L))
        player.playWhenReady = true
        player.prepare()
        player.play()
        loadSponsorBlockSegmentsForTrack(song)
    }

    private fun loadSponsorBlockSegmentsForTrack(song: SongItem) {
        if (currentSponsorTrackId == song.id) return
        currentSponsorTrackId = song.id
        currentSponsorSegments = emptyList()
        skippedSponsorSegmentIndices.clear()
        sponsorFetchJob?.cancel()
        if (!sponsorBlockEnabled || !SponsorBlockClient.isYouTubeVideoId(song.id)) return
        sponsorFetchJob = serviceScope.launch {
            val segments = SponsorBlockClient.fetchSkipSegments(song.id)
            if (currentSponsorTrackId == song.id) {
                currentSponsorSegments = segments
            }
        }
    }

    private fun applyExoPlayerRepeatMode() {
        if (!::player.isInitialized) return
        // Only REPEAT_MODE_ONE is delegated to ExoPlayer natively; REPEAT_MODE_ALL is managed over the full
        // serviceQueue so a 1-2 item ExoPlayer timeline never loops on a single track.
        player.repeatMode = if (serviceRepeatMode == PlayerRepeatMode.ONE) {
            Player.REPEAT_MODE_ONE
        } else {
            Player.REPEAT_MODE_OFF
        }
    }

    private fun ensureQueueLoadedFromStorage() {
        if (serviceQueue.isEmpty() || activeServiceSong == null) {
            PlaybackSessionStore.loadSession(applicationContext)?.let { saved ->
                if (serviceQueue.isEmpty() && saved.queue.isNotEmpty()) {
                    serviceQueue = saved.queue
                }
                if (activeServiceSong == null && saved.currentTrack != null) {
                    activeServiceSong = saved.currentTrack
                }
                isServiceShuffled = saved.isShuffled
                serviceRepeatMode = runCatching {
                    PlayerRepeatMode.valueOf(saved.repeatModeName)
                }.getOrDefault(serviceRepeatMode)
            }
        }
    }

    private fun getOrCreateCrossfadePlayer(): ExoPlayer {
        crossfadePlayer?.let { return it }
        return ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(cacheDataSourceFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .also { cf ->
                cf.addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        val failedId = preparedCrossfadeSongId
                        val failedUrl = preparedCrossfadeUrl
                        if (!failedId.isNullOrBlank()) {
                            repository.invalidateStreamUrl(failedId, failedUrl.orEmpty())
                        }
                        preparedCrossfadeSongId = null
                        preparedCrossfadeUrl = null
                    }
                })
                crossfadePlayer = cf
            }
    }

    private fun cancelActiveCrossfade() {
        activeCrossfadeJob?.cancel()
        activeCrossfadeJob = null
        runCatching {
            crossfadePlayer?.let { cf ->
                cf.pause()
                cf.stop()
                cf.clearMediaItems()
                cf.volume = 0f
            }
        }
        if (::player.isInitialized && fadeOutJob?.isActive != true) {
            player.volume = 1.0f
        }
    }

    /**
     * Monitors playback progress inside PlaybackService to drive:
     * 1. Pre-buffering of the next song when Crossfade is enabled
     * 2. Equal-power dual-player audio crossfade overlap
     * 3. Watchdog recovery if ExoPlayer ever rests in STATE_ENDED without advancing
     * 4. Periodic session state checkpointing for "Resume Where You Left Off"
     */
    private fun startTransitionMonitorLoop() {
        transitionMonitorJob?.cancel()
        transitionMonitorJob = serviceScope.launch {
            var tickCounter = 0
            while (isActive) {
                delay(250L)
                if (!::player.isInitialized) continue
                val playing = player.isPlaying
                val activeSong = activeServiceSong ?: extractSongFromMediaItem(player.currentMediaItem)

                // Safety watchdog: never allow a finished track to sit stuck/paused in STATE_ENDED
                if (player.playbackState == Player.STATE_ENDED &&
                    !stopAfterCurrentTrackFlag &&
                    !isTrackTransitionInFlight() &&
                    activeSong != null
                ) {
                    if (serviceRepeatMode == PlayerRepeatMode.ONE) {
                        player.seekTo(0L)
                        player.playWhenReady = true
                        player.play()
                    } else {
                        handleBackgroundSkipNext(autoTriggered = true)
                    }
                    continue
                }

                if (playing && activeSong != null) {
                    tickCounter++
                    if (tickCounter % 16 == 0) { // ~every 4 seconds
                        persistServiceSessionSnapshot()
                    }

                    // Proactively replenish upcoming queue inside service so Crossfade & Gapless always have next tracks ready
                    val queueSnapshot = serviceQueue
                    val curIdx = queueSnapshot.indexOfFirst { it.id == activeSong.id }
                    val remainingAhead = if (curIdx >= 0) (queueSnapshot.lastIndex - curIdx) else queueSnapshot.lastIndex
                    if (autoQueueEnabled &&
                        serviceRepeatMode == PlayerRepeatMode.OFF &&
                        remainingAhead < 4 &&
                        backgroundAutoQueueJob?.isActive != true
                    ) {
                        val seed = queueSnapshot.lastOrNull() ?: activeSong
                        backgroundAutoQueueJob = serviceScope.launch {
                            fetchAndAppendServiceRadioBatch(seed, serviceQueue)
                        }
                    }

                    val cfSec = crossfadeSeconds
                    val totalDur = player.duration
                    val currentPos = player.currentPosition.coerceAtLeast(0L)

                    // Scrobble eligibility tracking (ListenBrainz & Last.fm)
                    if (scrobbleTrackId != activeSong.id) {
                        onTrackStartedForScrobble(activeSong)
                    } else if (!scrobbleSubmitted) {
                        scrobbleListenedMs += 250L
                        val effectiveDurMs = if (totalDur > 0L) totalDur else activeSong.durationMs
                        if (ScrobbleManager.isEligibleForScrobble(scrobbleListenedMs, effectiveDurMs)) {
                            scrobbleSubmitted = true
                            val startedAt = scrobbleStartedAtSec
                            serviceScope.launch {
                                runCatching {
                                    ScrobbleManager.submitCompletedListen(applicationContext, activeSong, startedAt)
                                }
                            }
                        }
                    }

                    // SponsorBlock auto-skip for YouTube non-music intros, outros & off-topic segments
                    if (sponsorBlockEnabled &&
                        currentSponsorTrackId == activeSong.id &&
                        currentSponsorSegments.isNotEmpty()
                    ) {
                        currentSponsorSegments.forEachIndexed { segIdx, seg ->
                            if (segIdx !in skippedSponsorSegmentIndices &&
                                currentPos in seg.startMs until (seg.endMs - 300L)
                            ) {
                                skippedSponsorSegmentIndices.add(segIdx)
                                if (totalDur > 0L && seg.endMs >= totalDur - 1_500L && serviceRepeatMode != PlayerRepeatMode.ONE) {
                                    handleBackgroundSkipNext(autoTriggered = true)
                                } else {
                                    player.seekTo(seg.endMs)
                                }
                                serviceScope.launch {
                                    _serviceEvents.emit(ServicePlaybackEvent.SponsorSegmentSkipped(seg.displayLabel))
                                }
                                return@forEachIndexed
                            }
                        }
                    }
                    if (cfSec > 0 &&
                        totalDur > 25_000L &&
                        serviceRepeatMode != PlayerRepeatMode.ONE &&
                        !stopAfterCurrentTrackFlag &&
                        activeCrossfadeJob?.isActive != true &&
                        backgroundSkipJob?.isActive != true &&
                        crossfadeTriggeredTrackId != activeSong.id
                    ) {
                        val remainingMs = totalDur - currentPos
                        val cfWindowMs = cfSec * 1_000L
                        val nextSong = peekNextQueueSong(activeSong.id)

                        // Warm up secondary player ~14s ahead of transition
                        if (nextSong != null &&
                            remainingMs in (cfWindowMs + 500L)..(cfWindowMs + 14_000L) &&
                            preparedCrossfadeSongId != nextSong.id
                        ) {
                            prepareCrossfadeNextTrack(nextSong)
                        }

                        // Launch smooth equal-power dual-player overlap fade inside crossfade window
                        if (nextSong != null && remainingMs in 350L..cfWindowMs) {
                            crossfadeTriggeredTrackId = activeSong.id
                            launchDualPlayerCrossfade(
                                incomingSong = nextSong,
                                fadeDurationMs = remainingMs.coerceIn(800L, cfWindowMs)
                            )
                        }
                    }
                }
            }
        }
    }

    private fun peekNextQueueSong(currentId: String): SongItem? {
        val queueSnapshot = serviceQueue
        if (queueSnapshot.size <= 1) return null
        val currentIdx = queueSnapshot.indexOfFirst { it.id == currentId }
        if (currentIdx < 0) return queueSnapshot.firstOrNull()
        if (currentIdx >= queueSnapshot.lastIndex && serviceRepeatMode == PlayerRepeatMode.OFF) {
            return null
        }
        val nextIdx = (currentIdx + 1) % queueSnapshot.size
        return queueSnapshot.getOrNull(nextIdx)?.takeIf { it.id != currentId }
    }

    private fun prepareCrossfadeNextTrack(nextSong: SongItem) {
        preparedCrossfadeSongId = nextSong.id
        serviceScope.launch {
            val resolvedUrl = withContext(Dispatchers.IO) {
                val localUri = repository.getOfflineLocalFileUri(nextSong.id)
                when {
                    !localUri.isNullOrBlank() -> localUri
                    repository.isFullLengthStreamUrl(nextSong.streamUrl) -> nextSong.streamUrl
                    else -> repository.getCachedValidStreamUrl(nextSong.id)
                        ?: repository.getStreamUrl(
                            videoId = nextSong.id,
                            trackTitle = nextSong.title,
                            artistName = nextSong.artist
                        ).getOrDefault("")
                }
            }
            if (resolvedUrl.isBlank() || preparedCrossfadeSongId != nextSong.id) {
                if (preparedCrossfadeSongId == nextSong.id) {
                    preparedCrossfadeSongId = null
                    preparedCrossfadeUrl = null
                }
                return@launch
            }
            val updatedNext = nextSong.copy(streamUrl = resolvedUrl)
            preparedCrossfadeUrl = resolvedUrl
            replaceSongInServiceQueue(updatedNext)

            val cfPlayer = getOrCreateCrossfadePlayer()
            cfPlayer.volume = 0f
            cfPlayer.playWhenReady = false
            cfPlayer.setMediaItem(buildMediaItemForSong(updatedNext), 0L)
            cfPlayer.prepare()
        }
    }

    private fun launchDualPlayerCrossfade(incomingSong: SongItem, fadeDurationMs: Long) {
        activeCrossfadeJob?.cancel()
        val wakeToken = acquireTransitionWakeLock()
        activeCrossfadeJob = serviceScope.launch {
            var handoffCompleted = false
            var userPausedDuringFade = false
            try {
                val resolvedUrl = if (preparedCrossfadeSongId == incomingSong.id &&
                    !preparedCrossfadeUrl.isNullOrBlank() &&
                    repository.isFullLengthStreamUrl(preparedCrossfadeUrl!!)
                ) {
                    preparedCrossfadeUrl!!
                } else {
                    withContext(Dispatchers.IO) {
                        val localUri = repository.getOfflineLocalFileUri(incomingSong.id)
                        when {
                            !localUri.isNullOrBlank() -> localUri
                            repository.isFullLengthStreamUrl(incomingSong.streamUrl) -> incomingSong.streamUrl
                            else -> repository.getCachedValidStreamUrl(incomingSong.id)
                                ?: repository.getStreamUrl(
                                    videoId = incomingSong.id,
                                    trackTitle = incomingSong.title,
                                    artistName = incomingSong.artist
                                ).getOrDefault("")
                        }
                    }
                }

                if (resolvedUrl.isBlank()) {
                    return@launch
                }

                val updatedNext = incomingSong.copy(streamUrl = resolvedUrl)
                replaceSongInServiceQueue(updatedNext)

                val cfPlayer = getOrCreateCrossfadePlayer()
                if (preparedCrossfadeSongId != updatedNext.id || cfPlayer.mediaItemCount == 0 || cfPlayer.playerError != null) {
                    cfPlayer.setMediaItem(buildMediaItemForSong(updatedNext), 0L)
                    cfPlayer.prepare()
                }

                // Wait briefly (up to 600ms) for cfPlayer to be buffered before fading outgoing track down
                var waitMs = 0L
                while (isActive &&
                    cfPlayer.playbackState == Player.STATE_BUFFERING &&
                    cfPlayer.playerError == null &&
                    waitMs < 600L &&
                    player.playbackState != Player.STATE_ENDED
                ) {
                    delay(40L)
                    waitMs += 40L
                }

                val canOverlapFade = cfPlayer.playbackState == Player.STATE_READY &&
                    cfPlayer.playerError == null &&
                    player.isPlaying

                if (canOverlapFade) {
                    cfPlayer.volume = 0.02f
                    cfPlayer.play()

                    val stepMs = 40L
                    val steps = (fadeDurationMs / stepMs).toInt().coerceIn(10, 240)
                    for (step in 1..steps) {
                        if (!isActive) return@launch
                        if (!player.playWhenReady || stopAfterCurrentTrackFlag) {
                            userPausedDuringFade = true
                            cfPlayer.pause()
                            player.volume = 1.0f
                            return@launch
                        }
                        if (player.playbackState == Player.STATE_ENDED ||
                            player.playbackState == Player.STATE_IDLE ||
                            !player.isPlaying ||
                            cfPlayer.playerError != null
                        ) {
                            break
                        }
                        val t = step.toFloat() / steps.toFloat()
                        // Equal-power fade curve avoids volume dip in the middle of overlap
                        val outgoingVol = cos(t * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
                        val incomingVol = sin(t * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
                        player.volume = outgoingVol
                        cfPlayer.volume = incomingVol
                        delay(stepMs)
                    }
                }

                val handoffPosMs = if (canOverlapFade && cfPlayer.playerError == null) {
                    cfPlayer.currentPosition.coerceAtLeast(0L)
                } else {
                    0L
                }
                cfPlayer.pause()
                cfPlayer.stop()
                cfPlayer.clearMediaItems()
                cfPlayer.volume = 0f
                preparedCrossfadeSongId = null
                preparedCrossfadeUrl = null

                // Atomically hand playback to primary MediaSession player WITHOUT clearing items
                serviceConsecutiveFailures = 0
                activeServiceSong = updatedNext
                playMediaItemAtomically(
                    song = updatedNext,
                    startPositionMs = if (handoffPosMs > 200L) handoffPosMs else 0L
                )
                handoffCompleted = true

                updateNotificationActionButtons(
                    isFavorite = updatedNext.isFavorite,
                    isShuffled = isServiceShuffled
                )
                MiniPlayerWidgetProvider.syncWidget(applicationContext, updatedNext, true)
                persistServiceSessionSnapshot()
                _serviceEvents.emit(ServicePlaybackEvent.TrackTransitioned(updatedNext))
                scheduleLookaheadPreResolve(updatedNext)
            } finally {
                releaseTransitionWakeLock(wakeToken)
                if (!handoffCompleted) {
                    if (::player.isInitialized && fadeOutJob?.isActive != true) {
                        player.volume = 1.0f
                    }
                    runCatching {
                        crossfadePlayer?.let { cf ->
                            cf.pause()
                            cf.stop()
                            cf.clearMediaItems()
                            cf.volume = 0f
                        }
                    }
                    // Guarantee playback never stalls at STATE_ENDED if crossfade failed mid-way
                    if (!userPausedDuringFade &&
                        !stopAfterCurrentTrackFlag &&
                        ::player.isInitialized &&
                        player.playbackState == Player.STATE_ENDED
                    ) {
                        serviceScope.launch {
                            handleBackgroundSkipNext(autoTriggered = true)
                        }
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            MiniPlayerWidgetProvider.ACTION_WIDGET_PLAY_PAUSE -> {
                if (::player.isInitialized) {
                    if (player.isPlaying) {
                        player.pause()
                        persistServiceSessionSnapshot()
                    } else if (player.mediaItemCount > 0) {
                        player.play()
                    } else {
                        val savedSession = PlaybackSessionStore.loadSession(applicationContext)
                        if (activeServiceSong == null && savedSession != null) {
                            serviceQueue = savedSession.queue
                            activeServiceSong = savedSession.currentTrack
                            isServiceShuffled = savedSession.isShuffled
                        }
                        val targetSong = activeServiceSong ?: savedSession?.currentTrack
                        val resumePos = savedSession?.takeIf { it.currentTrack?.id == targetSong?.id }?.progressMs ?: 0L
                        if (targetSong != null) {
                            resolveAndPlayInService(targetSong, startPositionMs = resumePos)
                        } else {
                            stopSelf()
                        }
                    }
                    MiniPlayerWidgetProvider.syncWidget(
                        applicationContext,
                        activeServiceSong ?: extractSongFromMediaItem(player.currentMediaItem),
                        player.isPlaying
                    )
                }
            }
            MiniPlayerWidgetProvider.ACTION_WIDGET_NEXT -> {
                if (::player.isInitialized) {
                    if (activeServiceSong == null && serviceQueue.isEmpty()) {
                        PlaybackSessionStore.loadSession(applicationContext)?.let { saved ->
                            serviceQueue = saved.queue
                            activeServiceSong = saved.currentTrack
                            isServiceShuffled = saved.isShuffled
                        }
                    }
                    if (activeServiceSong == null && serviceQueue.isEmpty() && player.mediaItemCount == 0) {
                        stopSelf()
                    } else {
                        handleBackgroundSkipNext(autoTriggered = false)
                    }
                }
            }
            MiniPlayerWidgetProvider.ACTION_WIDGET_PREVIOUS -> {
                if (::player.isInitialized) {
                    if (activeServiceSong == null && serviceQueue.isEmpty()) {
                        PlaybackSessionStore.loadSession(applicationContext)?.let { saved ->
                            serviceQueue = saved.queue
                            activeServiceSong = saved.currentTrack
                            isServiceShuffled = saved.isShuffled
                        }
                    }
                    if (activeServiceSong == null && serviceQueue.isEmpty() && player.mediaItemCount == 0) {
                        stopSelf()
                    } else {
                        handleBackgroundSkipPrevious()
                    }
                }
            }
            MiniPlayerWidgetProvider.ACTION_WIDGET_FAVORITE -> {
                if (::player.isInitialized) {
                    if (activeServiceSong == null) {
                        PlaybackSessionStore.loadSession(applicationContext)?.let { saved ->
                            serviceQueue = saved.queue
                            activeServiceSong = saved.currentTrack
                        }
                    }
                    if (player.mediaItemCount > 0) {
                        mediaSession?.let { runCatching { onUpdateNotification(it, true) } }
                    }
                    toggleCurrentTrackFavoriteFromNotification()
                }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    /**
     * ForwardingPlayer that enables Next and Previous skip actions on Lock Screen,
     * Notification Shade, Android Auto, and Bluetooth headsets even when ExoPlayer
     * holds a single dynamically resolved MediaItem.
     */
    private inner class SpiralForwardingPlayer(wrapped: ExoPlayer) : ForwardingPlayer(wrapped) {

        override fun getAvailableCommands(): Player.Commands {
            return super.getAvailableCommands()
                .buildUpon()
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_PREPARE)
                .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_GET_METADATA)
                .add(Player.COMMAND_GET_TIMELINE)
                .build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
            return when (command) {
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_GET_TIMELINE -> true
                else -> super.isCommandAvailable(command)
            }
        }

        /**
         * Shields Platform MediaSession, Lockscreen, and Bluetooth/Smartwatch AVRCP from
         * empty or container-overwritten M4A/MP4/WebM tags by merging Echoic's authoritative
         * song metadata on top of ExoPlayer's live metadata.
         */
        override fun getMediaMetadata(): MediaMetadata {
            val base = super.getMediaMetadata()
            val song = activeServiceSong ?: extractSongFromMediaItem(super.getCurrentMediaItem())
                ?: return base
            val cleanTitle = song.title.ifBlank { base.title?.toString().orEmpty() }.ifBlank { "Echoic Track" }
            val cleanArtist = song.artist.ifBlank { base.artist?.toString().orEmpty() }.ifBlank { "Unknown Artist" }
            val cleanAlbum = song.albumName.ifBlank { base.albumTitle?.toString().orEmpty() }.ifBlank { cleanArtist }
            val resolvedArtworkUri = song.artworkUrl.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                ?: base.artworkUri
            val resolvedDurationMs = super.getDuration().takeIf { it != C.TIME_UNSET && it > 0L }
                ?: song.durationMs.takeIf { it > 0L }

            val builder = base.buildUpon()
                .setTitle(cleanTitle)
                .setDisplayTitle(cleanTitle)
                .setArtist(cleanArtist)
                .setAlbumArtist(cleanArtist)
                .setSubtitle(cleanArtist)
                .setAlbumTitle(cleanAlbum)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setIsBrowsable(false)
                .setIsPlayable(true)
            if (resolvedArtworkUri != null) {
                builder.setArtworkUri(resolvedArtworkUri)
            }
            if (resolvedDurationMs != null && resolvedDurationMs > 0L) {
                builder.setDurationMs(resolvedDurationMs)
            }
            return builder.build()
        }

        override fun getDuration(): Long {
            val actual = super.getDuration()
            if (actual != C.TIME_UNSET && actual > 0L) return actual
            val fallbackMs = activeServiceSong?.durationMs
                ?: extractSongFromMediaItem(super.getCurrentMediaItem())?.durationMs
            return fallbackMs?.takeIf { it > 0L } ?: C.TIME_UNSET
        }

        override fun hasNextMediaItem(): Boolean = true

        override fun hasPreviousMediaItem(): Boolean = true

        override fun play() {
            val currentUri = super.getCurrentMediaItem()?.localConfiguration?.uri?.toString().orEmpty()
            if (mediaItemCount == 0 || currentUri.isBlank()) {
                ensureQueueLoadedFromStorage()
                val targetSong = activeServiceSong ?: serviceQueue.firstOrNull()
                if (targetSong != null) {
                    val savedSession = PlaybackSessionStore.loadSession(applicationContext)
                    val resumePos = savedSession?.takeIf { it.currentTrack?.id == targetSong.id }?.progressMs ?: 0L
                    resolveAndPlayInService(targetSong, startPositionMs = resumePos)
                    return
                }
            }
            super.play()
        }

        override fun seekToNext() {
            handleBackgroundSkipNext(autoTriggered = false)
        }

        override fun seekToNextMediaItem() {
            handleBackgroundSkipNext(autoTriggered = false)
        }

        override fun seekToPrevious() {
            if (currentPosition > 3_500L) {
                seekTo(0L)
            } else {
                handleBackgroundSkipPrevious()
            }
        }

        override fun seekToPreviousMediaItem() {
            if (currentPosition > 3_500L) {
                seekTo(0L)
            } else {
                handleBackgroundSkipPrevious()
            }
        }
    }

    /**
     * Resolves and plays the next song in [serviceQueue] directly inside [PlaybackService]
     * so background auto-advance and lock-screen/Bluetooth/Notification Next work reliably even when the app is closed or paused.
     */
    private fun handleBackgroundSkipNext(autoTriggered: Boolean) {
        cancelActiveCrossfade()
        if (!autoTriggered) {
            serviceConsecutiveFailures = 0
        }
        ensureQueueLoadedFromStorage()
        val queueSnapshot = serviceQueue.ifEmpty {
            listOfNotNull(activeServiceSong)
        }
        if (queueSnapshot.isEmpty()) return

        val currentId = activeServiceSong?.id ?: player.currentMediaItem?.mediaId
        val currentIndex = queueSnapshot.indexOfFirst { it.id == currentId }
        val remainingAhead = if (currentIndex >= 0) (queueSnapshot.lastIndex - currentIndex) else queueSnapshot.lastIndex

        if (serviceRepeatMode == PlayerRepeatMode.OFF &&
            (currentIndex >= queueSnapshot.lastIndex || queueSnapshot.size <= 1)
        ) {
            val seed = activeServiceSong ?: queueSnapshot.lastOrNull() ?: return
            val seq = servicePlaySeq.incrementAndGet()
            backgroundSkipJob?.cancel()
            val wakeToken = acquireTransitionWakeLock()

            // NEVER call player.stop() or player.clearMediaItems() here — doing so dismisses the
            // system media notification and causes Android to kill the background service!
            if (!autoTriggered && ::player.isInitialized) {
                if (player.isPlaying) {
                    player.volume = 0f
                } else {
                    mediaSession?.let { runCatching { onUpdateNotification(it, true) } }
                }
            }
            backgroundSkipJob = serviceScope.launch {
                try {
                    val added = fetchAndAppendServiceRadioBatch(seed, queueSnapshot)
                    if (seq != servicePlaySeq.get()) return@launch
                    if (added.isNotEmpty()) {
                        resolveAndPlayInService(added.first())
                    } else {
                        val otherTracks = queueSnapshot.filter { it.id != currentId }
                        val fallbackTrack = if (otherTracks.isNotEmpty()) {
                            if (isServiceShuffled) otherTracks.random() else otherTracks.first()
                        } else {
                            queueSnapshot.first()
                        }
                        resolveAndPlayInService(fallbackTrack)
                    }
                } finally {
                    releaseTransitionWakeLock(wakeToken)
                }
            }
            return
        }

        if (autoQueueEnabled &&
            serviceRepeatMode == PlayerRepeatMode.OFF &&
            remainingAhead < 5 &&
            backgroundAutoQueueJob?.isActive != true
        ) {
            val seed = queueSnapshot.lastOrNull() ?: activeServiceSong
            if (seed != null) {
                backgroundAutoQueueJob = serviceScope.launch {
                    fetchAndAppendServiceRadioBatch(seed, serviceQueue)
                }
            }
        }

        val nextIndex = if (currentIndex >= 0) {
            (currentIndex + 1) % queueSnapshot.size
        } else {
            0
        }
        val targetSong = queueSnapshot[nextIndex]
        resolveAndPlayInService(targetSong)
    }

    private suspend fun fetchAndAppendServiceRadioBatch(
        seed: SongItem,
        snapshot: List<SongItem>
    ): List<SongItem> {
        val excludeIds = snapshot.map { it.id }.toSet()
        val evolvingSeeds = snapshot.takeLast(3).reversed()
        val fetched = runCatching {
            repository.fetchSimilarRadioTracks(
                seedSong = seed,
                excludeIds = excludeIds,
                excludeSignatures = excludedSignaturesSnapshot,
                evolvingSeedSongs = evolvingSeeds,
                tasteGenres = tasteGenresSnapshot,
                tasteArtists = tasteArtistsSnapshot
            )
        }.getOrDefault(emptyList())

        val orderedFetched = if (isServiceShuffled) fetched.shuffled() else fetched
        if (orderedFetched.isNotEmpty()) {
            val merged = (serviceQueue + orderedFetched).distinctBy { it.id }
            syncQueueFromUi(merged, activeServiceSong)
            _serviceEvents.emit(ServicePlaybackEvent.AutoQueueReplenished(orderedFetched))
        }
        return orderedFetched
    }

    /**
     * Resolves and plays the previous song in [serviceQueue] directly inside [PlaybackService].
     */
    private fun handleBackgroundSkipPrevious() {
        cancelActiveCrossfade()
        serviceConsecutiveFailures = 0
        ensureQueueLoadedFromStorage()
        val queueSnapshot = serviceQueue
        if (queueSnapshot.isEmpty()) {
            player.seekTo(0L)
            return
        }

        val currentId = activeServiceSong?.id ?: player.currentMediaItem?.mediaId
        val currentIndex = queueSnapshot.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
        val prevIndex = if (currentIndex - 1 >= 0) currentIndex - 1 else queueSnapshot.lastIndex

        val targetSong = queueSnapshot[prevIndex]
        resolveAndPlayInService(targetSong)
    }

    private fun resolveAndPlayInService(targetSong: SongItem, startPositionMs: Long = 0L) {
        val seq = servicePlaySeq.incrementAndGet()
        backgroundSkipJob?.cancel()
        cancelActiveCrossfade()
        preparedCrossfadeSongId = null
        preparedCrossfadeUrl = null
        crossfadeTriggeredTrackId = null

        // 1. INSTANT SYNCHRONOUS FAST-PATH:
        // If this track's full-length stream (or offline file) is already cached or pre-resolved,
        // swap atomically on the main thread right inside the button click / STATE_ENDED callback!
        val fastStreamUrl = targetSong.streamUrl.takeIf { repository.isFullLengthStreamUrl(it) }
            ?: repository.getCachedValidStreamUrl(targetSong.id)

        if (!fastStreamUrl.isNullOrBlank()) {
            serviceConsecutiveFailures = 0
            val updatedSong = targetSong.copy(streamUrl = fastStreamUrl)
            activeServiceSong = updatedSong
            replaceSongInServiceQueue(updatedSong)

            playMediaItemAtomically(updatedSong, startPositionMs)
            updateNotificationActionButtons(
                isFavorite = updatedSong.isFavorite,
                isShuffled = isServiceShuffled
            )
            MiniPlayerWidgetProvider.syncWidget(applicationContext, updatedSong, true)
            persistServiceSessionSnapshot()
            serviceScope.launch {
                _serviceEvents.emit(ServicePlaybackEvent.TrackTransitioned(updatedSong))
            }
            scheduleLookaheadPreResolve(updatedSong)
            return
        }

        // 2. NOTIFICATION-SAFE ASYNC PATH (when the track needs live network resolution):
        // NEVER call player.stop() or player.clearMediaItems() — keep the current MediaItem intact so
        // MediaSessionService keeps the notification alive while we resolve in ~300-600ms!
        val wakeToken = acquireTransitionWakeLock()
        if (::player.isInitialized) {
            if (player.isPlaying) {
                player.volume = 0f
            } else {
                // Anchor foreground service immediately while the notification button PendingIntent exemption is active
                mediaSession?.let { runCatching { onUpdateNotification(it, true) } }
            }
        }

        backgroundSkipJob = serviceScope.launch {
            try {
                activeServiceSong = targetSong
                updateNotificationActionButtons(
                    isFavorite = targetSong.isFavorite,
                    isShuffled = isServiceShuffled
                )
                MiniPlayerWidgetProvider.syncWidget(applicationContext, targetSong, true)
                _serviceEvents.emit(ServicePlaybackEvent.TrackResolving(targetSong))

                val resolvedUrl = withContext(Dispatchers.IO) {
                    val localUri = repository.getOfflineLocalFileUri(targetSong.id)
                    when {
                        !localUri.isNullOrBlank() -> localUri
                        repository.isFullLengthStreamUrl(targetSong.streamUrl) -> targetSong.streamUrl
                        else -> repository.getStreamUrl(
                            videoId = targetSong.id,
                            trackTitle = targetSong.title,
                            artistName = targetSong.artist
                        ).getOrDefault("")
                    }
                }

                if (seq != servicePlaySeq.get()) {
                    return@launch
                }

                if (resolvedUrl.isBlank()) {
                    serviceConsecutiveFailures++
                    if (serviceConsecutiveFailures < 5 && (serviceQueue.size > 1 || autoQueueEnabled)) {
                        handleBackgroundSkipNext(autoTriggered = true)
                    } else {
                        if (::player.isInitialized) {
                            player.volume = 1.0f
                            player.pause()
                        }
                        MiniPlayerWidgetProvider.syncWidget(applicationContext, targetSong, false)
                        _serviceEvents.emit(ServicePlaybackEvent.StreamUnavailable(targetSong))
                    }
                    return@launch
                }

                serviceConsecutiveFailures = 0
                val updatedSong = targetSong.copy(streamUrl = resolvedUrl)
                activeServiceSong = updatedSong
                replaceSongInServiceQueue(updatedSong)

                playMediaItemAtomically(updatedSong, startPositionMs)

                updateNotificationActionButtons(
                    isFavorite = updatedSong.isFavorite,
                    isShuffled = isServiceShuffled
                )
                MiniPlayerWidgetProvider.syncWidget(applicationContext, updatedSong, true)
                persistServiceSessionSnapshot()
                _serviceEvents.emit(ServicePlaybackEvent.TrackTransitioned(updatedSong))
                scheduleLookaheadPreResolve(updatedSong)
            } finally {
                releaseTransitionWakeLock(wakeToken)
            }
        }
    }

    /**
     * Proactively pre-resolves the next 2 upcoming songs' full-length stream URLs in the background
     * so automatic track progression and notification/headset Next skips start instantaneously (0ms wait).
     * When Gapless Playback is enabled and Crossfade is off, attaches the next MediaItem natively onto ExoPlayer.
     */
    private fun scheduleLookaheadPreResolve(currentSong: SongItem) {
        lookaheadPreResolveJob?.cancel()
        lookaheadPreResolveJob = serviceScope.launch(Dispatchers.IO) {
            delay(350L)
            var queueSnapshot = serviceQueue
            if (queueSnapshot.isEmpty()) return@launch
            val currentIdx = queueSnapshot.indexOfFirst { it.id == currentSong.id }
            if (currentIdx < 0) return@launch

            // On Repeat OFF near the tail of the queue, proactively refill Auto-Queue Radio
            if (currentIdx >= queueSnapshot.lastIndex - 1 && serviceRepeatMode == PlayerRepeatMode.OFF) {
                if (autoQueueEnabled) {
                    val added = fetchAndAppendServiceRadioBatch(queueSnapshot.last(), queueSnapshot)
                    if (added.isNotEmpty()) {
                        queueSnapshot = serviceQueue
                    } else if (currentIdx >= queueSnapshot.lastIndex) {
                        return@launch
                    }
                } else if (currentIdx >= queueSnapshot.lastIndex) {
                    return@launch
                }
            }

            val updatedCurrentIdx = queueSnapshot.indexOfFirst { it.id == currentSong.id }
            if (updatedCurrentIdx < 0 || queueSnapshot.size <= 1) return@launch

            val lookaheadOffsets = if (queueSnapshot.size >= 3) listOf(1, 2) else listOf(1)
            for (offset in lookaheadOffsets) {
                if (!isActive) return@launch
                val targetIdx = if (serviceRepeatMode == PlayerRepeatMode.OFF) {
                    val candidateIdx = updatedCurrentIdx + offset
                    if (candidateIdx > queueSnapshot.lastIndex) continue
                    candidateIdx
                } else {
                    (updatedCurrentIdx + offset) % queueSnapshot.size
                }
                val upcomingSong = queueSnapshot[targetIdx]
                if (upcomingSong.id == currentSong.id) continue

                val localUri = repository.getOfflineLocalFileUri(upcomingSong.id)
                val resolvedUrl = when {
                    !localUri.isNullOrBlank() -> localUri
                    repository.isFullLengthStreamUrl(upcomingSong.streamUrl) -> upcomingSong.streamUrl
                    else -> repository.getCachedValidStreamUrl(upcomingSong.id)
                        ?: repository.getStreamUrl(
                            videoId = upcomingSong.id,
                            trackTitle = upcomingSong.title,
                            artistName = upcomingSong.artist
                        ).getOrDefault("")
                }
                if (resolvedUrl.isBlank()) continue

                val updatedUpcoming = upcomingSong.copy(streamUrl = resolvedUrl)
                replaceSongInServiceQueue(updatedUpcoming)

                // Queue the immediate next track natively into ExoPlayer for true 0ms gapless transition when Crossfade == 0
                if (offset == 1) {
                    withContext(Dispatchers.Main) {
                        if (!::player.isInitialized) return@withContext
                        val activeId = activeServiceSong?.id ?: player.currentMediaItem?.mediaId
                        if (activeId == currentSong.id &&
                            crossfadeSeconds == 0 &&
                            gaplessPlaybackEnabled &&
                            serviceRepeatMode != PlayerRepeatMode.ONE &&
                            !stopAfterCurrentTrackFlag
                        ) {
                            val curMediaIdx = player.currentMediaItemIndex
                            val nextMediaIdx = curMediaIdx + 1
                            val existingNextId = if (nextMediaIdx < player.mediaItemCount) {
                                player.getMediaItemAt(nextMediaIdx).mediaId
                            } else {
                                null
                            }
                            if (existingNextId != updatedUpcoming.id) {
                                if (nextMediaIdx < player.mediaItemCount) {
                                    player.removeMediaItems(nextMediaIdx, player.mediaItemCount)
                                }
                                player.addMediaItem(buildMediaItemForSong(updatedUpcoming))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun refreshGaplessMediaQueue() {
        if (!::player.isInitialized || player.mediaItemCount == 0) return
        val curIdx = player.currentMediaItemIndex
        val nextStart = curIdx + 1
        if (crossfadeSeconds > 0 || !gaplessPlaybackEnabled || serviceRepeatMode == PlayerRepeatMode.ONE) {
            if (nextStart < player.mediaItemCount) {
                player.removeMediaItems(nextStart, player.mediaItemCount)
            }
        } else {
            activeServiceSong?.let { scheduleLookaheadPreResolve(it) }
        }
    }

    private fun persistServiceSessionSnapshot() {
        val active = activeServiceSong ?: return
        val pos = if (::player.isInitialized) player.currentPosition.coerceAtLeast(0L) else 0L
        PlaybackSessionStore.saveSession(
            context = applicationContext,
            currentTrack = active,
            queue = serviceQueue,
            progressMs = pos,
            repeatMode = serviceRepeatMode,
            isShuffled = isServiceShuffled,
            autoQueuedIds = emptySet()
        )
    }

    private fun toggleCurrentTrackFavoriteFromNotification() {
        val currentSong = activeServiceSong ?: extractSongFromMediaItem(player.currentMediaItem) ?: return
        serviceScope.launch {
            val isNowFav = withContext(Dispatchers.IO) {
                repository.toggleFavorite(currentSong)
            }
            val updatedSong = currentSong.copy(isFavorite = isNowFav)
            activeServiceSong = updatedSong
            replaceSongInServiceQueue(updatedSong)
            updateNotificationActionButtons(
                isFavorite = isNowFav,
                isShuffled = isServiceShuffled
            )
            MiniPlayerWidgetProvider.syncWidget(applicationContext, updatedSong, player.isPlaying)
            _serviceEvents.emit(ServicePlaybackEvent.FavoriteToggled(updatedSong.id, isNowFav))
        }
    }

    private fun toggleShuffleFromNotification() {
        val nextShuffle = !isServiceShuffled
        isServiceShuffled = nextShuffle
        val activeSong = activeServiceSong ?: extractSongFromMediaItem(player.currentMediaItem)
        updateNotificationActionButtons(
            isFavorite = activeSong?.isFavorite == true,
            isShuffled = nextShuffle
        )
        serviceScope.launch {
            _serviceEvents.emit(ServicePlaybackEvent.ShuffleToggled(nextShuffle))
        }
    }

    private fun updateNotificationActionButtons(
        isFavorite: Boolean,
        isShuffled: Boolean = isServiceShuffled
    ) {
        val session = mediaSession ?: return
        session.setCustomLayout(buildMediaActionCommandLayout(isFavorite, isShuffled))
    }

    /**
     * Places Favorite in the left custom slot and Shuffle in the right custom slot
     * around Previous / Play-Pause / Next in Android lock-screen & notification media controls.
     */
    private fun buildMediaActionCommandLayout(
        isFavorite: Boolean,
        isShuffled: Boolean
    ): ImmutableList<CommandButton> {
        val secondarySlotExtras = Bundle().apply {
            putInt(DefaultMediaNotificationProvider.COMMAND_KEY_COMPACT_VIEW_INDEX, C.INDEX_UNSET)
        }

        val favButton = CommandButton.Builder()
            .setDisplayName(if (isFavorite) "Remove from Liked" else "Save to Liked")
            .setIconResId(
                if (isFavorite) R.drawable.ic_notif_heart_filled
                else R.drawable.ic_notif_heart_outline
            )
            .setSessionCommand(SessionCommand(CMD_TOGGLE_FAVORITE, Bundle.EMPTY))
            .setExtras(secondarySlotExtras)
            .build()

        val shuffleButton = CommandButton.Builder()
            .setDisplayName(if (isShuffled) "Shuffle On" else "Shuffle Off")
            .setIconResId(
                if (isShuffled) R.drawable.ic_notif_shuffle_on
                else R.drawable.ic_notif_shuffle_off
            )
            .setSessionCommand(SessionCommand(CMD_TOGGLE_SHUFFLE, Bundle.EMPTY))
            .setExtras(secondarySlotExtras)
            .build()

        return ImmutableList.of(favButton, shuffleButton)
    }

    private fun attachHardwareAudioEffects(audioSessionId: Int) {
        if (!isEqEnabled) {
            disableAndReleaseHardwareAudioEffects()
            return
        }
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) return
        runCatching {
            equalizer?.release()
            equalizer = Equalizer(0, audioSessionId).apply {
                val bandCount = numberOfBands.toInt().coerceAtMost(savedBandLevelsMb.size)
                for (i in 0 until bandCount) {
                    setBandLevel(i.toShort(), savedBandLevelsMb[i])
                }
                enabled = true
            }
        }
        runCatching {
            bassBoost?.release()
            bassBoost = BassBoost(0, audioSessionId).apply {
                if (strengthSupported) {
                    setStrength(savedBassBoostStrength)
                }
                enabled = true
            }
        }
    }

    private fun disableAndReleaseHardwareAudioEffects() {
        runCatching {
            equalizer?.let { eq ->
                val bandCount = eq.numberOfBands.toInt()
                for (i in 0 until bandCount) {
                    runCatching { eq.setBandLevel(i.toShort(), 0.toShort()) }
                }
                eq.enabled = false
                eq.release()
            }
            equalizer = null
        }
        runCatching {
            bassBoost?.let { bb ->
                if (bb.strengthSupported) {
                    runCatching { bb.setStrength(0.toShort()) }
                }
                bb.enabled = false
                bb.release()
            }
            bassBoost = null
        }
    }

    /**
     * Loudness Normalization (Audio Dynamics):
     * Uses Android 9+ DynamicsProcessing (single-band gentle MBC compressor + limiter + makeup gain)
     * to bring quiet acoustic tracks up while preventing loud masters from clipping.
     * Falls back cleanly to LoudnessEnhancer on API 26-27 or OEM devices where DynamicsProcessing fails.
     */
    private fun attachLoudnessNormalization(audioSessionId: Int) {
        if (!isLoudnessNormEnabled) {
            releaseLoudnessNormalization()
            return
        }
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) return
        releaseLoudnessNormalization()

        val gainDb = (savedLoudnessGainMb.coerceIn(0, 800) / 100f).coerceIn(0f, 8f)
        var attachedWithDynamics = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    false, 0,
                    true, 1,
                    false, 0,
                    true
                ).build()

                val dp = DynamicsProcessing(0, audioSessionId, config).apply {
                    setInputGainAllChannelsTo(gainDb * 0.65f)

                    val mbc = DynamicsProcessing.Mbc(true, true, 1)
                    val band = DynamicsProcessing.MbcBand(
                        /* enabled = */ true,
                        /* cutoffFrequency = */ 20_000f,
                        /* attackTime = */ 12f,
                        /* releaseTime = */ 180f,
                        /* ratio = */ 2.4f,
                        /* threshold = */ -18f,
                        /* kneeWidth = */ 6f,
                        /* noiseGateThreshold = */ -70f,
                        /* expanderRatio = */ 1.0f,
                        /* preGain = */ gainDb * 0.45f,
                        /* postGain = */ 0.5f
                    )
                    mbc.setBand(0, band)
                    setMbcAllChannelsTo(mbc)

                    val limiter = DynamicsProcessing.Limiter(
                        /* inUse = */ true,
                        /* enabled = */ true,
                        /* linkGroup = */ 0,
                        /* attackTime = */ 2f,
                        /* releaseTime = */ 60f,
                        /* ratio = */ 10f,
                        /* threshold = */ -1.5f,
                        /* postGain = */ 0f
                    )
                    setLimiterAllChannelsTo(limiter)
                    enabled = true
                }
                dynamicsProcessing = dp
                attachedWithDynamics = true
            }
        }

        if (!attachedWithDynamics) {
            runCatching {
                loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                    setTargetGain(savedLoudnessGainMb.coerceIn(0, 800))
                    enabled = true
                }
            }
        }
    }

    private fun releaseLoudnessNormalization() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                dynamicsProcessing?.let { dp ->
                    dp.enabled = false
                    dp.release()
                }
            }
            dynamicsProcessing = null
        }
        runCatching {
            loudnessEnhancer?.let { le ->
                le.setTargetGain(0)
                le.enabled = false
                le.release()
            }
            loudnessEnhancer = null
        }
    }

    private fun startSmoothSleepFadeOut() {
        fadeOutJob?.cancel()
        fadeOutJob = serviceScope.launch {
            val steps = 40
            val stepDelayMs = 250L // 10 seconds total
            val initialVolume = player.volume.coerceIn(0.1f, 1.0f)

            for (step in steps downTo 0) {
                if (!player.isPlaying) break
                val fraction = step.toFloat() / steps.toFloat()
                player.volume = (initialVolume * fraction * fraction).coerceIn(0f, 1f)
                delay(stepDelayMs)
            }
            player.pause()
            player.volume = 1.0f
            persistServiceSessionSnapshot()
        }
    }

    private fun cancelFadeOutAndRestoreVolume() {
        fadeOutJob?.cancel()
        fadeOutJob = null
        player.volume = 1.0f
    }

    private inner class SpiralSessionCallback : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = buildAutoFolderMediaItem(
                mediaId = AUTO_ROOT_ID,
                title = "Echoic",
                mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
            )
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            return serviceScope.future(Dispatchers.IO) {
                val items: List<MediaItem> = when {
                    parentId == AUTO_ROOT_ID -> listOf(
                        buildAutoFolderMediaItem(AUTO_RECENT_ID, "Recently Played", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                        buildAutoFolderMediaItem(AUTO_LIKED_ID, "Liked Songs", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                        buildAutoFolderMediaItem(AUTO_PLAYLISTS_ID, "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                        buildAutoFolderMediaItem(AUTO_DOWNLOADS_ID, "Downloads", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
                    )
                    parentId == AUTO_RECENT_ID -> {
                        val songs = runCatching {
                            musicDao?.getRecentlyPlayedSongs()?.first()?.map { it.toSongItem() }
                        }.getOrNull().orEmpty()
                        registerAutoBrowseQueue(songs)
                    }
                    parentId == AUTO_LIKED_ID -> {
                        val songs = runCatching {
                            musicDao?.getAllFavorites()?.first()?.map { it.toSongItem() }
                        }.getOrNull().orEmpty()
                        registerAutoBrowseQueue(songs)
                    }
                    parentId == AUTO_DOWNLOADS_ID -> {
                        val songs = runCatching {
                            musicDao?.getAllOfflineSongs()?.first()?.map { it.toSongItem() }
                        }.getOrNull().orEmpty()
                        registerAutoBrowseQueue(songs)
                    }
                    parentId == AUTO_PLAYLISTS_ID -> {
                        val playlists = runCatching {
                            musicDao?.getAllImportedPlaylists()?.first()
                        }.getOrNull().orEmpty()
                        playlists.map { pl ->
                            buildAutoFolderMediaItem(
                                mediaId = "$AUTO_PLAYLIST_PREFIX${pl.id}",
                                title = pl.title,
                                mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
                                subtitle = pl.subtitle,
                                artworkUrl = pl.artworkUrl
                            )
                        }
                    }
                    parentId.startsWith(AUTO_PLAYLIST_PREFIX) -> {
                        val plId = parentId.removePrefix(AUTO_PLAYLIST_PREFIX)
                        val entity = runCatching { musicDao?.getImportedPlaylistById(plId) }.getOrNull()
                        val songs = if (entity != null && entity.tracksJson.isNotBlank()) {
                            runCatching {
                                autoJson.decodeFromString(ListSerializer(SongItem.serializer()), entity.tracksJson)
                            }.getOrDefault(emptyList())
                        } else {
                            emptyList()
                        }
                        registerAutoBrowseQueue(songs)
                    }
                    else -> emptyList()
                }
                val startIdx = (page * pageSize).coerceAtLeast(0)
                val sliced = if (startIdx < items.size) {
                    items.subList(startIdx, minOf(startIdx + pageSize, items.size))
                } else {
                    emptyList()
                }
                LibraryResult.ofItemList(ImmutableList.copyOf(sliced), params)
            }
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val cached = autoSongCache[mediaId]
            if (cached != null) {
                return Futures.immediateFuture(LibraryResult.ofItem(buildMediaItemForSong(cached), null))
            }
            val folder = when (mediaId) {
                AUTO_ROOT_ID -> buildAutoFolderMediaItem(AUTO_ROOT_ID, "Echoic", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                AUTO_RECENT_ID -> buildAutoFolderMediaItem(AUTO_RECENT_ID, "Recently Played", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
                AUTO_LIKED_ID -> buildAutoFolderMediaItem(AUTO_LIKED_ID, "Liked Songs", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
                AUTO_PLAYLISTS_ID -> buildAutoFolderMediaItem(AUTO_PLAYLISTS_ID, "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
                AUTO_DOWNLOADS_ID -> buildAutoFolderMediaItem(AUTO_DOWNLOADS_ID, "Downloads", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
                else -> null
            }
            return if (folder != null) {
                Futures.immediateFuture(LibraryResult.ofItem(folder, null))
            } else {
                Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
            }
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            val trimmed = query.trim()
            if (trimmed.isBlank()) {
                return Futures.immediateFuture(LibraryResult.ofVoid(params))
            }
            serviceScope.launch(Dispatchers.IO) {
                val songs = runCatching {
                    repository.search(trimmed).firstOrNull { it.isNotEmpty() }.orEmpty().take(20)
                }.getOrDefault(emptyList())
                autoSearchCache[trimmed] = songs
                registerAutoBrowseQueue(songs)
                session.notifySearchResultChanged(browser, query, songs.size, params)
            }
            return Futures.immediateFuture(LibraryResult.ofVoid(params))
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val songs = autoSearchCache[query.trim()].orEmpty()
            val items = songs.map { buildMediaItemForSong(it) }
            val startIdx = (page * pageSize).coerceAtLeast(0)
            val sliced = if (startIdx < items.size) {
                items.subList(startIdx, minOf(startIdx + pageSize, items.size))
            } else {
                emptyList()
            }
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(sliced), params))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            val firstRequested = mediaItems.firstOrNull()
            if (firstRequested != null && firstRequested.localConfiguration?.uri == null) {
                val matchedSong = autoSongCache[firstRequested.mediaId]
                    ?: extractSongFromMediaItem(firstRequested)
                if (matchedSong != null) {
                    val parentQueue = autoQueueBySongId[matchedSong.id].orEmpty().ifEmpty { listOf(matchedSong) }
                    serviceQueue = parentQueue
                    activeServiceSong = matchedSong
                    resolveAndPlayInService(matchedSong, startPositionMs = 0L)
                    return Futures.immediateFuture(mutableListOf())
                }
            }
            return super.onAddMediaItems(mediaSession, controller, mediaItems)
        }

        private fun registerAutoBrowseQueue(songs: List<SongItem>): List<MediaItem> {
            songs.forEach { song ->
                autoSongCache[song.id] = song
                autoQueueBySongId[song.id] = songs
            }
            return songs.map { buildMediaItemForSong(it) }
        }

        private fun buildAutoFolderMediaItem(
            mediaId: String,
            title: String,
            mediaType: Int,
            subtitle: String = "",
            artworkUrl: String = ""
        ): MediaItem {
            val meta = MediaMetadata.Builder()
                .setTitle(title)
                .setDisplayTitle(title)
                .setSubtitle(subtitle)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(mediaType)
            if (artworkUrl.isNotBlank()) {
                meta.setArtworkUri(Uri.parse(artworkUrl))
            }
            return MediaItem.Builder()
                .setMediaId(mediaId)
                .setMediaMetadata(meta.build())
                .build()
        }

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(SessionCommand(CMD_START_FADE_OUT, Bundle.EMPTY))
                .add(SessionCommand(CMD_CANCEL_FADE_OUT, Bundle.EMPTY))
                .add(SessionCommand(CMD_SET_EQ_BAND, Bundle.EMPTY))
                .add(SessionCommand(CMD_SET_BASS_BOOST, Bundle.EMPTY))
                .add(SessionCommand(CMD_SET_EQ_ENABLED, Bundle.EMPTY))
                .add(SessionCommand(CMD_TOGGLE_FAVORITE, Bundle.EMPTY))
                .add(SessionCommand(CMD_REFRESH_FAVORITE_ICON, Bundle.EMPTY))
                .add(SessionCommand(CMD_TOGGLE_SHUFFLE, Bundle.EMPTY))
                .add(SessionCommand(CMD_REFRESH_SHUFFLE_ICON, Bundle.EMPTY))
                .add(SessionCommand(CMD_SET_STOP_AFTER_CURRENT, Bundle.EMPTY))
                .add(SessionCommand(CMD_SET_AUTO_QUEUE_RADIO, Bundle.EMPTY))
                .add(SessionCommand(CMD_CANCEL_PENDING_LOAD, Bundle.EMPTY))
                .add(SessionCommand(CMD_SET_REPEAT_MODE, Bundle.EMPTY))
                .add(SessionCommand(CMD_SET_CROSSFADE_SECONDS, Bundle.EMPTY))
                .add(SessionCommand(CMD_SET_GAPLESS_PLAYBACK, Bundle.EMPTY))
                .add(SessionCommand(CMD_SET_LOUDNESS_NORMALIZATION, Bundle.EMPTY))
                .add(SessionCommand(CMD_SET_SPONSORBLOCK_ENABLED, Bundle.EMPTY))
                .build()

            val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_PREPARE)
                .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_GET_METADATA)
                .add(Player.COMMAND_GET_TIMELINE)
                .build()

            val activeCustomLayout = buildMediaActionCommandLayout(
                isFavorite = activeServiceSong?.isFavorite == true,
                isShuffled = isServiceShuffled
            )

            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .setAvailablePlayerCommands(playerCommands)
                .setCustomLayout(activeCustomLayout)
                .build()
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            ensureQueueLoadedFromStorage()
            val savedSession = PlaybackSessionStore.loadSession(applicationContext)
            val resumeSong = activeServiceSong
                ?: savedSession?.currentTrack
                ?: serviceQueue.firstOrNull()
                ?: return Futures.immediateFailedFuture(IllegalStateException("No track available to resume"))
            val resumePosMs = savedSession?.takeIf { it.currentTrack?.id == resumeSong.id }?.progressMs ?: 0L
            val mediaItem = buildMediaItemForSong(resumeSong)
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    listOf(mediaItem),
                    0,
                    resumePosMs.coerceAtLeast(0L)
                )
            )
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                CMD_START_FADE_OUT -> startSmoothSleepFadeOut()
                CMD_CANCEL_FADE_OUT -> cancelFadeOutAndRestoreVolume()
                CMD_CANCEL_PENDING_LOAD -> {
                    servicePlaySeq.incrementAndGet()
                    backgroundSkipJob?.cancel()
                    backgroundSkipJob = null
                    cancelActiveCrossfade()
                    preparedCrossfadeSongId = null
                    preparedCrossfadeUrl = null
                    crossfadeTriggeredTrackId = null
                    // Never clearMediaItems() or stop() here so the system notification stays intact while resolving
                    if (args.getBoolean(ARG_STOP_PLAYER, false) && ::player.isInitialized && player.isPlaying) {
                        player.pause()
                    }
                }
                CMD_SET_REPEAT_MODE -> {
                    val modeName = args.getString(ARG_REPEAT_MODE).orEmpty()
                    serviceRepeatMode = runCatching {
                        PlayerRepeatMode.valueOf(modeName)
                    }.getOrDefault(PlayerRepeatMode.OFF)
                    applyExoPlayerRepeatMode()
                    refreshGaplessMediaQueue()
                }
                CMD_TOGGLE_FAVORITE -> toggleCurrentTrackFavoriteFromNotification()
                CMD_REFRESH_FAVORITE_ICON -> {
                    val isFav = args.getBoolean(ARG_IS_FAVORITE, activeServiceSong?.isFavorite == true)
                    activeServiceSong = activeServiceSong?.copy(isFavorite = isFav)
                    updateNotificationActionButtons(
                        isFavorite = isFav,
                        isShuffled = isServiceShuffled
                    )
                    MiniPlayerWidgetProvider.syncWidget(applicationContext, activeServiceSong, player.isPlaying)
                }
                CMD_TOGGLE_SHUFFLE -> toggleShuffleFromNotification()
                CMD_REFRESH_SHUFFLE_ICON -> {
                    val isShuffled = args.getBoolean(ARG_IS_SHUFFLED, isServiceShuffled)
                    isServiceShuffled = isShuffled
                    updateNotificationActionButtons(
                        isFavorite = activeServiceSong?.isFavorite == true,
                        isShuffled = isShuffled
                    )
                    refreshGaplessMediaQueue()
                }
                CMD_SET_STOP_AFTER_CURRENT -> {
                    stopAfterCurrentTrackFlag = args.getBoolean(ARG_STOP_AFTER_CURRENT, false)
                    refreshGaplessMediaQueue()
                }
                CMD_SET_AUTO_QUEUE_RADIO -> {
                    autoQueueEnabled = true
                }
                CMD_SET_EQ_BAND -> {
                    val bandIndex = args.getShort(ARG_BAND_INDEX, 0)
                    val levelMb = args.getShort(ARG_BAND_LEVEL, 0)
                    if (bandIndex in 0 until savedBandLevelsMb.size) {
                        savedBandLevelsMb[bandIndex.toInt()] = levelMb
                    }
                    if (isEqEnabled) {
                        runCatching {
                            equalizer?.let { eq ->
                                if (bandIndex in 0 until eq.numberOfBands) {
                                    eq.setBandLevel(bandIndex, levelMb)
                                }
                            }
                        }
                    }
                }
                CMD_SET_BASS_BOOST -> {
                    val strength = args.getInt(ARG_BASS_STRENGTH, 250).coerceIn(0, 1000).toShort()
                    savedBassBoostStrength = strength
                    if (isEqEnabled) {
                        runCatching {
                            bassBoost?.let { bb ->
                                if (bb.strengthSupported) {
                                    bb.setStrength(strength)
                                }
                            }
                        }
                    }
                }
                CMD_SET_EQ_ENABLED -> {
                    val enabled = args.getBoolean(ARG_EQ_ENABLED, false)
                    isEqEnabled = enabled
                    if (enabled) {
                        attachHardwareAudioEffects(player.audioSessionId)
                    } else {
                        disableAndReleaseHardwareAudioEffects()
                    }
                }
                CMD_SET_CROSSFADE_SECONDS -> {
                    crossfadeSeconds = args.getInt(ARG_CROSSFADE_SECONDS, 0).coerceIn(0, 12)
                    if (crossfadeSeconds == 0) {
                        cancelActiveCrossfade()
                    }
                    refreshGaplessMediaQueue()
                }
                CMD_SET_GAPLESS_PLAYBACK -> {
                    gaplessPlaybackEnabled = args.getBoolean(ARG_GAPLESS_ENABLED, true)
                    refreshGaplessMediaQueue()
                }
                CMD_SET_LOUDNESS_NORMALIZATION -> {
                    isLoudnessNormEnabled = args.getBoolean(ARG_LOUDNESS_ENABLED, false)
                    savedLoudnessGainMb = args.getInt(ARG_LOUDNESS_GAIN_MB, 350).coerceIn(0, 800)
                    attachLoudnessNormalization(player.audioSessionId)
                }
                CMD_SET_SPONSORBLOCK_ENABLED -> {
                    sponsorBlockEnabled = args.getBoolean(ARG_SPONSORBLOCK_ENABLED, true)
                    if (sponsorBlockEnabled) {
                        currentSponsorTrackId = null
                        activeServiceSong?.let { loadSponsorBlockSegmentsForTrack(it) }
                    } else {
                        sponsorFetchJob?.cancel()
                        currentSponsorSegments = emptyList()
                        skippedSponsorSegmentIndices.clear()
                    }
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaSession
    }

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        val keepForeground = startInForegroundRequired || isTrackTransitionInFlight()
        runCatching {
            super.onUpdateNotification(session, keepForeground)
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistServiceSessionSnapshot()
        if (isTrackTransitionInFlight()) return
        val sessionPlayer = mediaSession?.player
        if (sessionPlayer == null || !sessionPlayer.playWhenReady || sessionPlayer.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        isServiceCurrentlyPlaying = false
        EchoicQuickSettingsTileService.requestTileSync(applicationContext)
        runCatching {
            audioDeviceCallback?.let { cb -> audioManager?.unregisterAudioDeviceCallback(cb) }
        }
        audioDeviceCallback = null
        persistServiceSessionSnapshot()
        releaseTransitionWakeLock()
        fadeOutJob?.cancel()
        backgroundSkipJob?.cancel()
        lookaheadPreResolveJob?.cancel()
        backgroundAutoQueueJob?.cancel()
        transitionMonitorJob?.cancel()
        sponsorFetchJob?.cancel()
        cancelActiveCrossfade()
        runCatching { crossfadePlayer?.release() }
        crossfadePlayer = null
        serviceScope.cancel()
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        releaseLoudnessNormalization()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    sealed interface ServicePlaybackEvent {
        data class TrackResolving(val song: SongItem) : ServicePlaybackEvent
        data class TrackTransitioned(val song: SongItem) : ServicePlaybackEvent
        data class StreamUnavailable(val song: SongItem) : ServicePlaybackEvent
        data class FavoriteToggled(val songId: String, val isFavorite: Boolean) : ServicePlaybackEvent
        data class ShuffleToggled(val isShuffled: Boolean) : ServicePlaybackEvent
        data class AutoQueueReplenished(val songs: List<SongItem>) : ServicePlaybackEvent
        data class SponsorSegmentSkipped(val label: String) : ServicePlaybackEvent
        data class BluetoothAudioConnected(val deviceName: String) : ServicePlaybackEvent
        data object SleepTimerEndedTrack : ServicePlaybackEvent
    }

    companion object {
        const val CMD_START_FADE_OUT = "com.example.somify.CMD_START_FADE_OUT"
        const val CMD_CANCEL_FADE_OUT = "com.example.somify.CMD_CANCEL_FADE_OUT"
        const val CMD_SET_EQ_BAND = "com.example.somify.CMD_SET_EQ_BAND"
        const val CMD_SET_BASS_BOOST = "com.example.somify.CMD_SET_BASS_BOOST"
        const val CMD_SET_EQ_ENABLED = "com.example.somify.CMD_SET_EQ_ENABLED"
        const val CMD_TOGGLE_FAVORITE = "com.example.spiral.CMD_TOGGLE_FAVORITE"
        const val CMD_REFRESH_FAVORITE_ICON = "com.example.spiral.CMD_REFRESH_FAVORITE_ICON"
        const val CMD_TOGGLE_SHUFFLE = "com.example.spiral.CMD_TOGGLE_SHUFFLE"
        const val CMD_REFRESH_SHUFFLE_ICON = "com.example.spiral.CMD_REFRESH_SHUFFLE_ICON"
        const val CMD_SET_STOP_AFTER_CURRENT = "com.example.spiral.CMD_SET_STOP_AFTER_CURRENT"
        const val CMD_SET_AUTO_QUEUE_RADIO = "com.example.spiral.CMD_SET_AUTO_QUEUE_RADIO"
        const val CMD_CANCEL_PENDING_LOAD = "com.example.spiral.CMD_CANCEL_PENDING_LOAD"
        const val CMD_SET_REPEAT_MODE = "com.example.spiral.CMD_SET_REPEAT_MODE"
        const val CMD_SET_CROSSFADE_SECONDS = "com.example.echoic.CMD_SET_CROSSFADE_SECONDS"
        const val CMD_SET_GAPLESS_PLAYBACK = "com.example.echoic.CMD_SET_GAPLESS_PLAYBACK"
        const val CMD_SET_LOUDNESS_NORMALIZATION = "com.example.echoic.CMD_SET_LOUDNESS_NORMALIZATION"
        const val CMD_SET_SPONSORBLOCK_ENABLED = "com.example.echoic.CMD_SET_SPONSORBLOCK_ENABLED"

        const val ARG_BAND_INDEX = "arg_band_index"
        const val ARG_BAND_LEVEL = "arg_band_level"
        const val ARG_BASS_STRENGTH = "arg_bass_strength"
        const val ARG_EQ_ENABLED = "arg_eq_enabled"
        const val ARG_IS_FAVORITE = "arg_is_favorite"
        const val ARG_IS_SHUFFLED = "arg_is_shuffled"
        const val ARG_STOP_AFTER_CURRENT = "arg_stop_after_current"
        const val ARG_STOP_PLAYER = "arg_stop_player"
        const val ARG_REPEAT_MODE = "arg_repeat_mode"
        const val ARG_CROSSFADE_SECONDS = "arg_crossfade_seconds"
        const val ARG_GAPLESS_ENABLED = "arg_gapless_enabled"
        const val ARG_LOUDNESS_ENABLED = "arg_loudness_enabled"
        const val ARG_LOUDNESS_GAIN_MB = "arg_loudness_gain_mb"
        const val ARG_SPONSORBLOCK_ENABLED = "arg_sponsorblock_enabled"

        private const val EXTRA_SONG_ID = "extra_song_id"
        private const val EXTRA_SONG_TITLE = "extra_song_title"
        private const val EXTRA_SONG_ARTIST = "extra_song_artist"
        private const val EXTRA_SONG_ALBUM = "extra_song_album"
        private const val EXTRA_SONG_ARTWORK = "extra_song_artwork"
        private const val EXTRA_SONG_DURATION = "extra_song_duration"
        private const val EXTRA_SONG_STREAM_URL = "extra_song_stream_url"
        private const val EXTRA_SONG_MOOD = "extra_song_mood"
        private const val EXTRA_SONG_FAVORITE = "extra_song_favorite"

        private const val AUTO_ROOT_ID = "echoic_auto_root"
        private const val AUTO_RECENT_ID = "echoic_auto_recent"
        private const val AUTO_LIKED_ID = "echoic_auto_liked"
        private const val AUTO_PLAYLISTS_ID = "echoic_auto_playlists"
        private const val AUTO_DOWNLOADS_ID = "echoic_auto_downloads"
        private const val AUTO_PLAYLIST_PREFIX = "echoic_auto_pl:"

        private const val MAX_CACHE_BYTES = 500L * 1024L * 1024L // 500MB LRU Disk Cache

        @Volatile
        private var simpleCacheInstance: SimpleCache? = null

        @Volatile
        var isServiceCurrentlyPlaying: Boolean = false
            private set

        @Volatile
        var serviceQueue: List<SongItem> = emptyList()
            private set

        @Volatile
        var activeServiceSong: SongItem? = null
            private set

        @Volatile
        var stopAfterCurrentTrackFlag: Boolean = false

        @Volatile
        var autoQueueEnabled: Boolean = true

        @Volatile
        var tasteGenresSnapshot: List<String> = emptyList()

        @Volatile
        var tasteArtistsSnapshot: List<String> = emptyList()

        @Volatile
        var excludedSignaturesSnapshot: Set<String> = emptySet()

        private val _serviceEvents = MutableSharedFlow<ServicePlaybackEvent>(extraBufferCapacity = 16)
        val serviceEvents: SharedFlow<ServicePlaybackEvent> = _serviceEvents.asSharedFlow()

        @Synchronized
        fun syncQueueFromUi(queue: List<SongItem>, activeSong: SongItem? = null) {
            serviceQueue = queue
            if (activeSong != null) {
                activeServiceSong = activeSong
            }
        }

        fun syncTasteAndHistoryForAutoQueue(
            enabled: Boolean,
            tasteGenres: List<String>,
            tasteArtists: List<String>,
            excludedSignatures: Set<String>
        ) {
            autoQueueEnabled = true
            tasteGenresSnapshot = tasteGenres
            tasteArtistsSnapshot = tasteArtists
            excludedSignaturesSnapshot = excludedSignatures
        }

        @Synchronized
        private fun replaceSongInServiceQueue(updatedSong: SongItem) {
            serviceQueue = serviceQueue.map {
                if (it.id == updatedSong.id) updatedSong else it
            }
        }

        fun buildMediaItemForSong(song: SongItem): MediaItem {
            val cleanTitle = song.title.ifBlank { "Echoic Track" }
            val cleanArtist = song.artist.ifBlank { "Unknown Artist" }
            val cleanAlbum = song.albumName.ifBlank { cleanArtist }
            val extras = Bundle().apply {
                putString(EXTRA_SONG_ID, song.id)
                putString(EXTRA_SONG_TITLE, cleanTitle)
                putString(EXTRA_SONG_ARTIST, cleanArtist)
                putString(EXTRA_SONG_ALBUM, cleanAlbum)
                putString(EXTRA_SONG_ARTWORK, song.artworkUrl)
                putLong(EXTRA_SONG_DURATION, song.durationMs)
                putString(EXTRA_SONG_STREAM_URL, song.streamUrl)
                putString(EXTRA_SONG_MOOD, song.moodCategory)
                putBoolean(EXTRA_SONG_FAVORITE, song.isFavorite)
            }
            val metadataBuilder = MediaMetadata.Builder()
                .setTitle(cleanTitle)
                .setDisplayTitle(cleanTitle)
                .setArtist(cleanArtist)
                .setAlbumArtist(cleanArtist)
                .setSubtitle(cleanArtist)
                .setAlbumTitle(cleanAlbum)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setExtras(extras)
            if (song.durationMs > 0L) {
                metadataBuilder.setDurationMs(song.durationMs)
            }
            if (song.artworkUrl.isNotBlank()) {
                metadataBuilder.setArtworkUri(Uri.parse(song.artworkUrl))
            }

            val itemBuilder = MediaItem.Builder()
                .setMediaId(song.id)
                .setMediaMetadata(metadataBuilder.build())
            if (song.streamUrl.isNotBlank()) {
                itemBuilder.setUri(Uri.parse(song.streamUrl))
            }
            return itemBuilder.build()
        }

        fun extractSongFromMediaItem(mediaItem: MediaItem?): SongItem? {
            if (mediaItem == null) return null
            val extras = mediaItem.mediaMetadata.extras
            if (extras != null && extras.containsKey(EXTRA_SONG_ID)) {
                return SongItem(
                    id = extras.getString(EXTRA_SONG_ID).orEmpty(),
                    title = extras.getString(EXTRA_SONG_TITLE).orEmpty(),
                    artist = extras.getString(EXTRA_SONG_ARTIST).orEmpty(),
                    durationMs = extras.getLong(EXTRA_SONG_DURATION, 200_000L),
                    artworkUrl = extras.getString(EXTRA_SONG_ARTWORK).orEmpty(),
                    streamUrl = extras.getString(EXTRA_SONG_STREAM_URL).orEmpty(),
                    albumName = extras.getString(EXTRA_SONG_ALBUM, "Single"),
                    moodCategory = extras.getString(EXTRA_SONG_MOOD, "Trending"),
                    isFavorite = extras.getBoolean(EXTRA_SONG_FAVORITE, false)
                )
            }
            val meta = mediaItem.mediaMetadata
            val id = mediaItem.mediaId.ifBlank { return null }
            return SongItem(
                id = id,
                title = meta.title?.toString().orEmpty(),
                artist = meta.artist?.toString().orEmpty(),
                durationMs = 200_000L,
                artworkUrl = meta.artworkUri?.toString().orEmpty(),
                streamUrl = mediaItem.localConfiguration?.uri?.toString().orEmpty(),
                albumName = meta.albumTitle?.toString() ?: "Single"
            )
        }

        @Synchronized
        fun getOrCreateCache(context: Context): SimpleCache {
            simpleCacheInstance?.let { return it }
            val cacheFolder = File(context.cacheDir, "echoic_audio_lru_cache")
            val legacyFolder = File(context.cacheDir, "somify_audio_lru_cache")
            if (legacyFolder.exists() && !cacheFolder.exists()) {
                runCatching { legacyFolder.renameTo(cacheFolder) }
            }
            val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
            val databaseProvider = StandaloneDatabaseProvider(context.applicationContext)
            return SimpleCache(cacheFolder, evictor, databaseProvider).also {
                simpleCacheInstance = it
            }
        }

        @Synchronized
        fun getAudioCacheSizeBytes(context: Context): Long {
            val activeBytes = simpleCacheInstance?.cacheSpace
            if (activeBytes != null && activeBytes >= 0L) return activeBytes
            val folders = listOf(
                File(context.cacheDir, "echoic_audio_lru_cache"),
                File(context.cacheDir, "somify_audio_lru_cache")
            )
            return folders.sumOf { folder ->
                if (folder.exists()) {
                    folder.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                } else {
                    0L
                }
            }
        }

        @Synchronized
        fun clearAudioCache(context: Context) {
            val activeCache = simpleCacheInstance
            if (activeCache != null) {
                val keys = runCatching { activeCache.keys.toList() }.getOrDefault(emptyList())
                keys.forEach { key ->
                    runCatching { activeCache.removeResource(key) }
                }
            } else {
                listOf(
                    File(context.cacheDir, "echoic_audio_lru_cache"),
                    File(context.cacheDir, "somify_audio_lru_cache")
                ).forEach { folder ->
                    if (folder.exists()) {
                        runCatching { folder.deleteRecursively() }
                    }
                }
            }
        }
    }
}
