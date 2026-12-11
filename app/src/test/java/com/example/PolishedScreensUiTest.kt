package com.example

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.data.model.AppThemeState
import com.example.data.model.AudioQualitySettings
import com.example.data.model.EqualizerState
import com.example.data.model.ListeningStatsData
import com.example.data.model.OnboardingArtistOption
import com.example.data.model.OnboardingGenreOption
import com.example.data.model.PlaylistItem
import com.example.ui.components.StudioEqualizerConsole
import com.example.ui.screens.LibraryTabScreenContent
import com.example.ui.screens.TasteOnboardingScreen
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
        composeRule.onNodeWithText("Themes, audio quality & studio EQ").assertIsDisplayed()
        composeRule.onNodeWithText("BYPASSED").assertIsDisplayed()

        composeRule.onNodeWithTag("studio_eq_master_switch").performClick()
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
}
