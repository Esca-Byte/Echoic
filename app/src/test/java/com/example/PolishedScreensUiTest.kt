package com.example

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.example.data.model.AppThemeState
import com.example.data.model.AppUpdateInfo
import com.example.data.model.AudioQualitySettings
import com.example.data.model.EqualizerState
import com.example.data.model.ListeningStatsData
import com.example.data.model.OnboardingArtistOption
import com.example.data.model.OnboardingGenreOption
import com.example.data.model.PlaylistItem
import com.example.data.model.SongItem
import com.example.data.model.StorageBreakdownData
import com.example.jam.JamConnectionState
import com.example.jam.JamPeer
import com.example.jam.JamRole
import com.example.jam.JamUiState
import com.example.jam.NearbyJamRoom
import com.example.jam.PairedBluetoothPeer
import com.example.ui.components.DrivingModeOverlay
import com.example.ui.components.JamPermissionDialog
import com.example.ui.components.JamSessionSheetContent
import com.example.ui.components.StudioEqualizerConsole
import com.example.ui.screens.LibraryTabScreenContent
import com.example.ui.screens.TasteOnboardingScreen
import com.example.ui.theme.EchoicTheme
import com.example.ui.theme.SomifyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp")
class PolishedScreensUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun settingsTab_rendersEditorialHeaderAndBypassedEqState() {
        var eqEnabled by mutableStateOf(false)
        composeRule.setContent {
            SomifyTheme {
                StudioEqualizerConsole(
                    equalizerState = EqualizerState(isEnabled = eqEnabled, activePreset = "Studio Warmth"),
                    themeState = AppThemeState(),
                    audioQualitySettings = AudioQualitySettings(),
                    selectedTasteGenres = listOf("Indie", "Lo-Fi"),
                    innerPadding = PaddingValues(0.dp),
                    onSetEqEnabled = { eqEnabled = it },
                    onSetBandLevel = { _, _ -> },
                    onSetBassBoost = {},
                    onApplyPreset = {},
                    onSetSpeed = {},
                    onSetPitch = {},
                    onSelectThemePreset = {},
                    onSetAmoledPureBlack = {},
                    onSetDynamicArtworkTint = {},
                    onSelectStreamingQualityMode = {},
                    onOpenTasteEditor = {}
                )
            }
        }

        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_category_appearance").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_category_equalizer").performClick()

        composeRule.onNodeWithTag("settings_subscreen_lazy_column").performScrollToNode(hasText("BYPASSED"))
        composeRule.onNodeWithText("BYPASSED").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_subscreen_lazy_column")
            .performScrollToNode(hasTestTag("studio_eq_master_switch"))
        composeRule.onNodeWithTag("studio_eq_master_switch").performClick()
        composeRule.onNodeWithTag("settings_subscreen_lazy_column").performScrollToNode(hasText("STUDIO WARMTH"))
        composeRule.onNodeWithText("STUDIO WARMTH").assertIsDisplayed()
    }

    @Test
    fun onboarding_stepsCopyFixAndArtistNoMatchRecovery() {
        val genres = listOf(
            OnboardingGenreOption("g1", "Indie", "Fresh picks", "indie"),
            OnboardingGenreOption("g2", "Lo-Fi", "Chill beats", "lofi"),
            OnboardingGenreOption("g3", "Bollywood", "Hindi hits", "bollywood")
        )
        val artists = listOf(
            OnboardingArtistOption("Arijit Singh", "India"),
            OnboardingArtistOption("Prateek Kuhad", "India"),
            OnboardingArtistOption("The Weeknd", "Global")
        )
        var artistQuery by mutableStateOf("zzz")

        composeRule.setContent {
            SomifyTheme {
                TasteOnboardingScreen(
                    genres = genres,
                    artists = artists,
                    artistSearchQuery = artistQuery,
                    artistSearchResults = emptyList(),
                    isSearchingArtists = false,
                    onArtistSearchQueryChange = { artistQuery = it },
                    onCompleteOnboarding = { _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("onboarding_continue_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("onboarding_genre_g1").performClick()
        composeRule.onNodeWithTag("onboarding_genre_g2").performClick()
        composeRule.onNodeWithTag("onboarding_genre_g3").performClick()
        composeRule.onNodeWithTag("onboarding_continue_button").assertIsEnabled().performClick()

        composeRule.onNodeWithText("We'll auto-follow your picks and build your personalized Taste Mix.")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_clear_artist_search_button").performClick()
        assertEquals("", artistQuery)
    }

    @Test
    fun libraryPlaylistRow_showsTrackUnitAndOverflowMenuActions() {
        var syncedId = ""
        val playlist = PlaylistItem(
            id = "imported_sp_1",
            title = "Late Night Acoustic",
            subtitle = "Curated",
            artworkUrl = "",
            category = "Chill",
            sourcePlatform = "Spotify",
            remotePlaylistId = "sp1",
            trackCount = 1
        )

        composeRule.setContent {
            SomifyTheme {
                LibraryTabScreenContent(
                    listState = androidx.compose.foundation.lazy.rememberLazyListState(),
                    favoriteSongs = emptyList(),
                    listeningStats = ListeningStatsData(),
                    followedArtists = emptyList(),
                    smartAutoPlaylists = emptyList(),
                    pinnedPlaylistIds = emptyList(),
                    downloadedSongIds = emptySet(),
                    downloadingSongIds = emptySet(),
                    batchDownloadProgress = null,
                    importedPlaylists = listOf(playlist),
                    isImportingPlaylist = false,
                    syncingPlaylistIds = emptySet(),
                    currentTrackId = null,
                    isPlaying = false,
                    isResolvingStream = false,
                    innerPadding = PaddingValues(0.dp),
                    onPlaySong = { _, _ -> },
                    onToggleFavorite = {},
                    onAddToQueue = {},
                    onToggleDownload = {},
                    onDownloadAllLiked = {},
                    onAddToPlaylist = {},
                    onOpenArtist = {},
                    onOpenCreatePlaylistDialog = {},
                    onImportPlaylistUrl = { _, _ -> },
                    onOpenPlaylist = {},
                    onPlayPlaylist = {},
                    onTogglePinPlaylist = {},
                    onSyncPlaylist = { syncedId = it.id },
                    onRemoveImportedPlaylist = {},
                    onOpenEchoicReplay = {},
                    onDiscoverMusicClick = {}
                )
            }
        }

        composeRule.onNodeWithText("Spotify • 1 track").assertIsDisplayed()
        composeRule.onNodeWithTag("library_more_playlist_button_imported_sp_1").performClick()
        composeRule.onNodeWithTag("library_sync_playlist_button_imported_sp_1").performClick()
        assertTrue(syncedId == "imported_sp_1")
    }

    @Test
    fun settingsTab_exposesLoudnessNormUpdateBannerAndRepoLinksWithoutStorageCard() {
        var loudnessEnabled by mutableStateOf(false)
        var sponsorBlockEnabled by mutableStateOf(true)
        var updateChecked = false
        var drivingLaunched = false

        composeRule.setContent {
            EchoicTheme {
                StudioEqualizerConsole(
                    equalizerState = EqualizerState(
                        isEnabled = true,
                        loudnessNormalizationEnabled = loudnessEnabled,
                        sponsorBlockEnabled = sponsorBlockEnabled,
                        crossfadeSeconds = 4
                    ),
                    appUpdateInfo = AppUpdateInfo(
                        currentVersionName = "1.0",
                        latestVersionTag = "v1.2.0",
                        releaseTitle = "Echoic 1.2.0",
                        releaseNotes = "Audio dynamics & driving mode",
                        isUpdateAvailable = true,
                        hasChecked = true
                    ),
                    innerPadding = PaddingValues(0.dp),
                    onSetEqEnabled = {},
                    onSetBandLevel = { _, _ -> },
                    onSetBassBoost = {},
                    onApplyPreset = {},
                    onSetSpeed = {},
                    onSetPitch = {},
                    onSetLoudnessNormalizationEnabled = { loudnessEnabled = it },
                    onSetSponsorBlockEnabled = { sponsorBlockEnabled = it },
                    onCheckForUpdates = { updateChecked = true },
                    onOpenDrivingMode = { drivingLaunched = true }
                )
            }
        }

        // Update banner appears at top of the Spotify-style Settings Hub
        composeRule.onNodeWithText("Update Available").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_open_release_button").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_open_repo_button").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_check_updates_button").performClick()
        assertTrue(updateChecked)

        // Storage & Cache card is intentionally removed from Settings
        composeRule.onNodeWithTag("settings_storage_cache_card").assertDoesNotExist()

        // Navigate into Playback sub-screen -> Loudness & SponsorBlock toggles work
        composeRule.onNodeWithTag("settings_category_playback").performClick()
        composeRule.onNodeWithTag("settings_subscreen_lazy_column")
            .performScrollToNode(hasTestTag("settings_loudness_norm_switch"))
        composeRule.onNodeWithTag("settings_loudness_norm_switch").performClick()
        assertTrue(loudnessEnabled)

        composeRule.onNodeWithTag("settings_subscreen_lazy_column")
            .performScrollToNode(hasTestTag("settings_sponsorblock_switch"))
        composeRule.onNodeWithTag("settings_sponsorblock_switch").performClick()
        assertTrue(!sponsorBlockEnabled)

        // Navigate back to Hub -> open Car and Bluetooth sub-screen
        composeRule.onNodeWithTag("settings_subscreen_back_button").performClick()
        composeRule.onNodeWithTag("settings_eq_lazy_column")
            .performScrollToNode(hasTestTag("settings_category_car_bluetooth"))
        composeRule.onNodeWithTag("settings_category_car_bluetooth").performClick()
        composeRule.onNodeWithTag("settings_launch_driving_mode_button").performClick()
        assertTrue(drivingLaunched)
        composeRule.onNodeWithTag("settings_bt_auto_resume_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_bt_auto_drive_switch").assertIsDisplayed()

        // Navigate back -> open Jam and scrobbling sub-screen
        composeRule.onNodeWithTag("settings_subscreen_back_button").performClick()
        composeRule.onNodeWithTag("settings_eq_lazy_column")
            .performScrollToNode(hasTestTag("settings_category_jam_scrobbling"))
        composeRule.onNodeWithTag("settings_category_jam_scrobbling").performClick()
        composeRule.onNodeWithTag("settings_open_jam_button").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_subscreen_lazy_column")
            .performScrollToNode(hasTestTag("settings_scrobbling_card"))
        composeRule.onNodeWithTag("settings_configure_scrobble_button").assertIsDisplayed()

        // Navigate back -> open Backup and about sub-screen
        composeRule.onNodeWithTag("settings_subscreen_back_button").performClick()
        composeRule.onNodeWithTag("settings_eq_lazy_column")
            .performScrollToNode(hasTestTag("settings_category_backup_updates"))
        composeRule.onNodeWithTag("settings_category_backup_updates").performClick()
        composeRule.onNodeWithTag("settings_export_backup_button").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_import_backup_button").assertIsDisplayed()
    }

    @Test
    fun jamSessionSheet_rendersNearbyRoomsHostQrAndGuestControlToggle() {
        var startedHostName = ""
        var joinedNearbyCode = ""
        var joinedBtMac = ""

        composeRule.setContent {
            EchoicTheme {
                JamSessionSheetContent(
                    jamState = JamUiState(
                        displayName = "Alex",
                        hasBluetoothPermission = true,
                        isBluetoothEnabled = true,
                        pairedBluetoothDevices = listOf(
                            PairedBluetoothPeer(name = "Pixel 9 Host", address = "AA:BB:CC:DD:EE:FF")
                        ),
                        nearbyRooms = listOf(
                            NearbyJamRoom(
                                roomCode = "EC74K9",
                                hostName = "Sam",
                                hostIp = "192.168.1.24",
                                port = 8765,
                                serviceName = "Echoic_EC74K9_Sam"
                            )
                        ),
                        isDiscoveringNearby = true
                    ),
                    onStartHost = { name -> startedHostName = name },
                    onJoinByCodeOrLink = { _, _ -> },
                    onJoinNearbyRoom = { room, _ -> joinedNearbyCode = room.roomCode },
                    onJoinBluetoothHost = { peer, _ -> joinedBtMac = peer.address },
                    onSetAllowGuestControl = {},
                    onLeaveOrEndJam = {},
                    onCopyCodeFeedback = {}
                )
            }
        }

        composeRule.onNodeWithTag("jam_start_host_button").performClick()
        assertEquals("Alex", startedHostName)

        composeRule.onNodeWithTag("jam_bt_peer_AA:BB:CC:DD:EE:FF").performClick()
        assertEquals("AA:BB:CC:DD:EE:FF", joinedBtMac)

        composeRule.onNodeWithTag("jam_nearby_room_EC74K9").performClick()
        assertEquals("EC74K9", joinedNearbyCode)
    }

    @Test
    fun jamSessionSheet_activeHostShowsRoomCodeQrAndGuestControlToggle() {
        var guestControlAllowed = false
        var endedJam = false

        composeRule.setContent {
            EchoicTheme {
                JamSessionSheetContent(
                    jamState = JamUiState(
                        role = JamRole.HOST,
                        connectionState = JamConnectionState.CONNECTED,
                        roomCode = "EC74K9",
                        displayName = "Alex",
                        hostName = "Alex",
                        lanHostAddress = "192.168.1.24:8765",
                        inviteUri = "echoic://jam/EC74K9?host=192.168.1.24&port=8765",
                        allowGuestPlaybackControl = guestControlAllowed,
                        peers = listOf(
                            JamPeer(id = "p1", displayName = "Alex", isHost = true),
                            JamPeer(id = "p2", displayName = "Maya", isHost = false)
                        ),
                        statusText = "2 speakers synced in room"
                    ),
                    onStartHost = {},
                    onJoinByCodeOrLink = { _, _ -> },
                    onJoinNearbyRoom = { _, _ -> },
                    onSetAllowGuestControl = { guestControlAllowed = it },
                    onLeaveOrEndJam = { endedJam = true },
                    onCopyCodeFeedback = {}
                )
            }
        }

        composeRule.onNodeWithText("EC7-4K9").assertIsDisplayed()
        composeRule.onNodeWithTag("jam_qr_code_box").assertIsDisplayed()
        composeRule.onNodeWithTag("jam_guest_control_switch").performClick()
        assertTrue(guestControlAllowed)
        composeRule.onNodeWithTag("jam_leave_end_button").performClick()
        assertTrue(endedJam)
    }

    @Test
    fun jamPermissionDialog_triggersAllowAndDismissCallbacks() {
        var allowed = false
        var dismissed = false

        composeRule.setContent {
            EchoicTheme {
                JamPermissionDialog(
                    onAllow = { allowed = true },
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.onNodeWithText("Allow Nearby Devices?").assertIsDisplayed()
        composeRule.onNodeWithTag("jam_permission_dialog_allow").performClick()
        assertTrue(allowed)
        composeRule.onNodeWithTag("jam_permission_dialog_dismiss").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun drivingModeOverlay_rendersHighContrastControlsUpNextAndCallbacks() {
        var playToggled = false
        var skippedNext = false
        var skippedPrev = false
        var exited = false
        val sampleTrack = SongItem(
            id = "drv_1",
            title = "Midnight City",
            artist = "M83",
            durationMs = 243_000L,
            artworkUrl = ""
        )
        val nextTrack = SongItem(
            id = "drv_2",
            title = "Nightcall",
            artist = "Kavinsky",
            durationMs = 258_000L,
            artworkUrl = ""
        )

        composeRule.setContent {
            EchoicTheme {
                DrivingModeOverlay(
                    currentTrack = sampleTrack,
                    isPlaying = true,
                    progressProvider = { 60_000L },
                    durationProvider = { 243_000L },
                    nextTrack = nextTrack,
                    onTogglePlayPause = { playToggled = true },
                    onSkipPrevious = { skippedPrev = true },
                    onSkipNext = { skippedNext = true },
                    onToggleFavorite = {},
                    onVoiceSearchQuery = {},
                    onExitDrivingMode = { exited = true }
                )
            }
        }

        composeRule.onNodeWithText("DRIVING MODE").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight City").assertIsDisplayed()
        composeRule.onNodeWithText("Nightcall · Kavinsky").assertIsDisplayed()
        composeRule.onNodeWithTag("driving_mode_play_pause_button").performClick()
        composeRule.onNodeWithTag("driving_mode_prev_button").performClick()
        composeRule.onNodeWithTag("driving_mode_next_button").performClick()
        composeRule.onNodeWithTag("driving_mode_exit_button").performClick()

        assertTrue(playToggled)
        assertTrue(skippedPrev)
        assertTrue(skippedNext)
        assertTrue(exited)
    }
}
