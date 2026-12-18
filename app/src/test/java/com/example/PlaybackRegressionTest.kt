package com.example

import android.app.Application
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.EchoicLibraryBackup
import com.example.data.local.LibraryBackupManager
import com.example.data.local.MusicDatabase
import com.example.data.local.PersistedAudioSettings
import com.example.data.local.PlaybackSessionStore
import com.example.data.model.AudioQualitySettings
import com.example.data.model.EqualizerState
import com.example.data.model.PlayerRepeatMode
import com.example.data.model.PlaylistItem
import com.example.data.model.RelatedArtistItem
import com.example.data.model.SongItem
import com.example.data.model.StreamingQualityMode
import com.example.data.remote.AppleMusicExtractor
import com.example.data.remote.GitHubUpdateChecker
import com.example.data.remote.SponsorBlockClient
import com.example.data.repository.MusicRepository
import com.example.service.PlaybackService
import com.example.ui.viewmodel.PlayerViewModel
import com.example.widget.MiniPlayerWidgetProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackRegressionTest {

    @Test
    fun karaokeToggle_doesNotOverwriteSavedEqPresetOnDisk() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        PlaybackSessionStore.clearSession(app)
        val vm = PlayerViewModel(app)

        vm.applyEqualizerPreset("Desi Bass")
        assertEquals("Desi Bass", vm.equalizerState.value.activePreset)
        assertEquals("Desi Bass", PlaybackSessionStore.loadAudioSettings(app).activePreset)

        // Enabling Karaoke must apply vocal ducking in-memory without overwriting the disk preset
        vm.toggleKaraokeVocalDucking()
        assertTrue(vm.isKaraokeModeEnabled.value)
        assertEquals("Karaoke Vocal Duck", vm.equalizerState.value.activePreset)
        assertEquals("Desi Bass", PlaybackSessionStore.loadAudioSettings(app).activePreset)

        // Disabling Karaoke restores the user's saved preset
        vm.toggleKaraokeVocalDucking()
        assertFalse(vm.isKaraokeModeEnabled.value)
        assertEquals("Desi Bass", vm.equalizerState.value.activePreset)
        assertEquals("Desi Bass", PlaybackSessionStore.loadAudioSettings(app).activePreset)

        // Selecting a real preset while Karaoke is active cleanly exits Karaoke mode
        vm.toggleKaraokeVocalDucking()
        assertTrue(vm.isKaraokeModeEnabled.value)
        vm.applyEqualizerPreset("Vocal Clarity")
        assertFalse(vm.isKaraokeModeEnabled.value)
        assertEquals("Vocal Clarity", vm.equalizerState.value.activePreset)
        assertEquals("Vocal Clarity", PlaybackSessionStore.loadAudioSettings(app).activePreset)
    }

    @Test
    fun closeArtistHub_clearBackStack_closesAllNestedArtists() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = PlayerViewModel(app)

        vm.openArtistHub("Arijit Singh")
        vm.openArtistHub("Pritam", pushCurrentToBackStack = true)
        assertEquals("Pritam", vm.selectedArtistProfile.value?.name)

        // Single back step pops one artist
        vm.closeArtistHub(clearBackStack = false)
        assertEquals("Arijit Singh", vm.selectedArtistProfile.value?.name)

        // Re-push and clear full stack (bottom tab switch behavior)
        vm.openArtistHub("Atif Aslam", pushCurrentToBackStack = true)
        vm.closeArtistHub(clearBackStack = true)
        assertNull(vm.selectedArtistProfile.value)
    }

    @Test
    fun widgetFavoriteBroadcast_whenServiceInactive_updatesSessionWithoutStartingForegroundService() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        MusicDatabase.getInstance(app)
        PlaybackService.syncQueueFromUi(emptyList(), null)
        val song = SongItem(
            id = "widget_fav_1",
            title = "Kun Faya Kun",
            artist = "A.R. Rahman",
            durationMs = 470_000L,
            artworkUrl = "",
            isFavorite = false
        )
        PlaybackSessionStore.saveSession(
            context = app,
            currentTrack = song,
            queue = listOf(song),
            progressMs = 12_000L,
            repeatMode = PlayerRepeatMode.OFF,
            isShuffled = false,
            autoQueuedIds = emptySet()
        )

        val shadowApp = shadowOf(app)
        shadowApp.clearStartedServices()

        val receiver = MiniPlayerWidgetProvider()
        receiver.onReceive(app, Intent(MiniPlayerWidgetProvider.ACTION_WIDGET_FAVORITE))

        // Wait for widgetScope coroutine to complete Room toggle + session persistence
        val mainLooperShadow = shadowOf(Looper.getMainLooper())
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            mainLooperShadow.idle()
            if (PlaybackSessionStore.loadSession(app)?.currentTrack?.isFavorite == true) break
            Thread.sleep(25L)
        }
        mainLooperShadow.idle()

        assertNull(shadowApp.nextStartedService)
        assertEquals(true, PlaybackSessionStore.loadSession(app)?.currentTrack?.isFavorite)
    }

    @Test
    fun audioQualitySettings_registerAndPersistRoundTrip() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        MusicRepository.registerAppContext(app)
        val settings = AudioQualitySettings(
            wifiQuality = StreamingQualityMode.HIGH,
            cellularQuality = StreamingQualityMode.DATA_SAVER,
            dataSaverEnabled = true
        )
        PlaybackSessionStore.saveAudioQualitySettings(app, settings)
        val loaded = PlaybackSessionStore.loadAudioQualitySettings(app)
        MusicRepository.updateAudioQualitySettings(loaded, clearResolvedCache = false)
        assertEquals(settings, loaded)
    }

    @Test
    fun audioDynamicsCrossfadeAndSpeed_persistRoundTrip() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val eq = EqualizerState(
            isEnabled = true,
            bassBoostStrength = 620,
            activePreset = "Desi Bass",
            crossfadeSeconds = 6,
            gaplessPlayback = false,
            loudnessNormalizationEnabled = true,
            loudnessTargetGainMb = 500,
            playbackSpeed = 1.25f,
            playbackPitch = 1.05f
        )
        PlaybackSessionStore.saveAudioSettings(app, eq)
        val loaded = PlaybackSessionStore.loadAudioSettings(app)
        assertEquals(6, loaded.crossfadeSeconds)
        assertFalse(loaded.gaplessPlayback)
        assertTrue(loaded.loudnessNormalizationEnabled)
        assertEquals(500, loaded.loudnessTargetGainMb)
        assertEquals(1.25f, loaded.playbackSpeed, 0.001f)
        assertEquals(1.05f, loaded.playbackPitch, 0.001f)
    }

    @Test
    fun githubUpdateChecker_comparesSemanticVersionTagsAccurately() {
        assertTrue(GitHubUpdateChecker.isVersionNewer("v1.1.0", "1.0"))
        assertTrue(GitHubUpdateChecker.isVersionNewer("v2.0", "1.9.9"))
        assertTrue(GitHubUpdateChecker.isVersionNewer("1.0.1", "1.0"))
        assertFalse(GitHubUpdateChecker.isVersionNewer("v1.0.0", "1.0"))
        assertFalse(GitHubUpdateChecker.isVersionNewer("v0.9.5", "1.0"))
    }

    @Test
    fun appleMusicExtractor_parsesLinksItunesAlbumsAndJsonLdPlaylists() {
        val playlistUrl = "https://music.apple.com/in/playlist/today-s-hits/pl.f4d106fed2bd41149aaacabb233eb5eb"
        val songUrl = "https://music.apple.com/us/album/starboy/1440871397?i=1440871398"
        val albumUrl = "https://music.apple.com/us/album/after-hours/1499378108"

        assertTrue(AppleMusicExtractor.isAppleMusicUrl(playlistUrl))
        assertTrue(AppleMusicExtractor.isAppleMusicPlaylistOrAlbumUrl(playlistUrl))
        assertTrue(AppleMusicExtractor.isAppleMusicTrackUrl(songUrl))
        assertEquals("1440871398", AppleMusicExtractor.extractTrackId(songUrl))
        assertEquals("1499378108", AppleMusicExtractor.extractAlbumId(albumUrl))
        assertEquals(225_000L, AppleMusicExtractor.parseIso8601DurationMs("PT3M45S"))

        val sampleLookup = """
            {
              "resultCount": 2,
              "results": [
                {"wrapperType":"collection","collectionName":"After Hours","artistName":"The Weeknd","artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/100x100bb.jpg"},
                {"wrapperType":"track","kind":"song","trackId":1499378112,"trackName":"Blinding Lights","artistName":"The Weeknd","collectionName":"After Hours","trackTimeMillis":200040,"artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/100x100bb.jpg"}
              ]
            }
        """.trimIndent()
        val album = AppleMusicExtractor.parseItunesAlbumLookup(sampleLookup, "1499378108")
        assertEquals("After Hours", album?.title)
        assertEquals("Apple Music", album?.sourcePlatform)
        assertEquals(1, album?.preloadedTracks?.size)
        assertEquals("Blinding Lights", album?.preloadedTracks?.first()?.title)

        val sampleHtml = """
            <html><head>
            <meta property="og:title" content="Chill Mix on Apple Music" />
            <script type="application/ld+json">
            {
              "@type": "MusicPlaylist",
              "name": "Chill Mix",
              "track": [
                {"@type":"MusicRecording","name":"Kesariya","byArtist":{"name":"Arijit Singh"},"duration":"PT4M28S","url":"https://music.apple.com/in/song/kesariya/1634567890"}
              ]
            }
            </script>
            </head></html>
        """.trimIndent()
        val parsedPl = AppleMusicExtractor.parseAppleMusicHtml(sampleHtml, playlistUrl)
        assertEquals("Chill Mix", parsedPl?.title)
        assertEquals(1, parsedPl?.preloadedTracks?.size)
        assertEquals("Arijit Singh", parsedPl?.preloadedTracks?.first()?.artist)
    }

    @Test
    fun sponsorBlockClient_validatesYouTubeIdsAndParsesSegments() {
        assertTrue(SponsorBlockClient.isYouTubeVideoId("dQw4w9WgXcQ"))
        assertFalse(SponsorBlockClient.isYouTubeVideoId("saavn_99123"))
        assertFalse(SponsorBlockClient.isYouTubeVideoId("short"))

        val json = """
            [
              {"segment":[0.0, 14.5], "category":"intro"},
              {"segment":[20.0, 20.4], "category":"music_offtopic"},
              {"segment":[180.2, 210.0], "category":"outro"}
            ]
        """.trimIndent()
        val segments = SponsorBlockClient.parseSegmentsJson(json)
        assertEquals(2, segments.size) // drops < 1.5s segment
        assertEquals(0L, segments[0].startMs)
        assertEquals(14_500L, segments[0].endMs)
        assertEquals("non-music intro", segments[0].displayLabel)
        assertEquals("non-music outro", segments[1].displayLabel)
    }

    @Test
    fun libraryBackupManager_roundTripsJsonBackupAndM3uPlaylists() {
        val song = SongItem(
            id = "bk_1",
            title = "Kun Faya Kun",
            artist = "A.R. Rahman",
            durationMs = 470_000L,
            artworkUrl = "https://example.com/art.jpg",
            isFavorite = true
        )
        val playlist = PlaylistItem(
            id = "custom_sufi",
            title = "Sufi Nights",
            subtitle = "Custom",
            artworkUrl = "",
            category = "Custom",
            sourcePlatform = "Custom",
            trackCount = 1,
            preloadedTracks = listOf(song)
        )
        val backup = EchoicLibraryBackup(
            appVersion = "1.2.0",
            favoriteSongs = listOf(song),
            playlists = listOf(playlist),
            followedArtists = listOf(RelatedArtistItem(name = "A.R. Rahman")),
            audioSettings = PersistedAudioSettings(isEqEnabled = true, sponsorBlockEnabled = false)
        )
        val encoded = LibraryBackupManager.encodeBackupJson(backup)
        val decoded = LibraryBackupManager.decodeBackupJson(encoded).getOrThrow()
        assertEquals(1, decoded.favoriteSongs.size)
        assertEquals("Sufi Nights", decoded.playlists.first().title)
        assertEquals("A.R. Rahman", decoded.followedArtists.first().name)
        assertFalse(decoded.audioSettings.sponsorBlockEnabled)

        val m3u = LibraryBackupManager.exportPlaylistM3u("Sufi Nights", listOf(song))
        assertTrue(LibraryBackupManager.isLikelyM3uContent(m3u))
        val parsedM3u = LibraryBackupManager.parseM3uPlaylist(m3u)
        assertEquals("Sufi Nights", parsedM3u.title)
        assertEquals(1, parsedM3u.preloadedTracks.size)
        assertEquals("Kun Faya Kun", parsedM3u.preloadedTracks.first().title)
        assertEquals("A.R. Rahman", parsedM3u.preloadedTracks.first().artist)
    }
}
