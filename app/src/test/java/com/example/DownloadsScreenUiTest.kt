package com.example

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.example.data.model.AppThemeState
import com.example.data.model.BatchDownloadProgress
import com.example.data.model.SongItem
import com.example.data.model.StudioThemePreset
import com.example.ui.screens.DownloadsTabScreenContent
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
class DownloadsScreenUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun emptyState_hidesDeadPlaybackButtonsAndShowsBrowseCta() {
        var discoverClicked = false
        composeRule.setContent {
            SomifyTheme {
                DownloadsTabScreenContent(
                    offlineSongs = emptyList(),
                    downloadingSongIds = emptySet(),
                    batchDownloadProgress = null,
                    currentTrackId = null,
                    isPlaying = false,
                    isResolvingStream = false,
                    innerPadding = PaddingValues(0.dp),
                    onPlaySong = { _, _ -> },
                    onToggleFavorite = {},
                    onAddToQueue = {},
                    onToggleDownload = {},
                    onCancelBatchDownload = {},
                    onClearAllDownloads = {},
                    onAddToPlaylist = {},
                    onOpenArtist = {},
                    onDiscoverMusicClick = { discoverClicked = true }
                )
            }
        }

        composeRule.onNodeWithText("Downloads").assertIsDisplayed()
        composeRule.onNodeWithText("No Downloads Yet").assertIsDisplayed()
        composeRule.onNodeWithTag("offline_play_all_button").assertDoesNotExist()
        composeRule.onNodeWithTag("offline_shuffle_button").assertDoesNotExist()
        composeRule.onNodeWithTag("offline_clear_all_button").assertDoesNotExist()

        composeRule.onNodeWithTag("offline_discover_music_button").performClick()
        assertTrue(discoverClicked)
    }

    @Test
    fun populatedState_supportsFilterSortPlayAndClearConfirmationInLightTheme() {
        val sampleTracks = listOf(
            SongItem(id = "t1", title = "Kesariya", artist = "Arijit Singh", durationMs = 240_000L, artworkUrl = "", isDownloaded = true),
            SongItem(id = "t2", title = "Starboy", artist = "The Weeknd", durationMs = 230_000L, artworkUrl = "", isDownloaded = true),
            SongItem(id = "t3", title = "Blinding Lights", artist = "The Weeknd", durationMs = 200_000L, artworkUrl = "", isDownloaded = true),
            SongItem(id = "t4", title = "Apna Bana Le", artist = "Arijit Singh", durationMs = 260_000L, artworkUrl = "", isDownloaded = true)
        )
        var playedQueueIds: List<String> = emptyList()
        var clearedAll = false
        var batchCanceled = false

        composeRule.setContent {
            SomifyTheme(themeState = AppThemeState(selectedTheme = StudioThemePreset.PAPER_DAYLIGHT)) {
                DownloadsTabScreenContent(
                    offlineSongs = sampleTracks,
                    downloadingSongIds = emptySet(),
                    batchDownloadProgress = BatchDownloadProgress(
                        collectionTitle = "Midnight Drive",
                        completedCount = 2,
                        totalCount = 5,
                        isActive = true
                    ),
                    currentTrackId = "t1",
                    isPlaying = true,
                    isResolvingStream = false,
                    innerPadding = PaddingValues(0.dp),
                    onPlaySong = { _, list -> playedQueueIds = list.map { it.id } },
                    onToggleFavorite = {},
                    onAddToQueue = {},
                    onToggleDownload = {},
                    onCancelBatchDownload = { batchCanceled = true },
                    onClearAllDownloads = { clearedAll = true },
                    onAddToPlaylist = {},
                    onOpenArtist = {},
                    onDiscoverMusicClick = {}
                )
            }
        }

        // Batch banner renders determinate progress & cancel action
        composeRule.onNodeWithText("Downloading Midnight Drive").assertIsDisplayed()
        composeRule.onNodeWithText("2 / 5 tracks saved").assertIsDisplayed()
        composeRule.onNodeWithTag("offline_cancel_batch_button").performClick()
        assertTrue(batchCanceled)

        // Sort by Title A-Z and trigger Play All so queue honors sorted order
        composeRule.onNodeWithTag("sort_chip_title_asc").performClick()
        composeRule.onNodeWithTag("offline_play_all_button").performClick()
        assertEquals(listOf("t4", "t3", "t1", "t2"), playedQueueIds)

        // Filter to unmatched query -> shows filtered empty state & Clear Filter recovery
        composeRule.onNodeWithTag("offline_filter_input").performTextInput("zzzz")
        composeRule.onNodeWithText("No matches in Downloads").assertIsDisplayed()
        composeRule.onNodeWithText("Clear Filter").performClick()
        composeRule.onNodeWithText("Saved Tracks").performScrollTo().assertIsDisplayed()

        // Clear all opens confirmation modal & confirms action
        composeRule.onNodeWithTag("offline_clear_all_button").performScrollTo().performClick()
        composeRule.onNodeWithText("Remove All Downloads?").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_clear_downloads_button").performClick()
        assertTrue(clearedAll)
    }

    @Test
    fun onDeviceTab_showsPermissionCardWhenDeniedAndListsLocalTracksWhenGranted() {
        val localTracks = listOf(
            SongItem(
                id = "local_audio_101",
                title = "Studio Master",
                artist = "Local Artist",
                durationMs = 240_000L,
                artworkUrl = "",
                streamUrl = "content://media/external/audio/media/101",
                localFilePath = "content://media/external/audio/media/101",
                albumName = "FLAC",
                moodCategory = "Local Device",
                isDownloaded = true
            )
        )
        var playedLocalId = ""
        var permissionGranted = false

        composeRule.setContent {
            SomifyTheme {
                DownloadsTabScreenContent(
                    offlineSongs = emptyList(),
                    downloadingSongIds = emptySet(),
                    batchDownloadProgress = null,
                    currentTrackId = null,
                    isPlaying = false,
                    isResolvingStream = false,
                    innerPadding = PaddingValues(0.dp),
                    onPlaySong = { song, _ -> playedLocalId = song.id },
                    onToggleFavorite = {},
                    onAddToQueue = {},
                    onToggleDownload = {},
                    onCancelBatchDownload = {},
                    onClearAllDownloads = {},
                    onAddToPlaylist = {},
                    onOpenArtist = {},
                    onDiscoverMusicClick = {},
                    localDeviceSongs = if (permissionGranted) localTracks else emptyList(),
                    hasLocalAudioPermission = permissionGranted,
                    isScanningLocalAudio = false,
                    onRequestScanLocalAudio = {}
                )
            }
        }

        // Switch to On Device tab -> permission card appears when permission is missing
        composeRule.onNodeWithTag("downloads_tab_on_device").performClick()
        composeRule.onNodeWithTag("local_audio_permission_card").assertIsDisplayed()
        composeRule.onNodeWithText("Allow Audio Access").assertIsDisplayed()
        assertEquals("", playedLocalId)
    }

    @Test
    fun onDeviceTab_playsLocalDeviceTrackWhenPermissionGranted() {
        val localTracks = listOf(
            SongItem(
                id = "local_audio_202",
                title = "Midnight Acoustic",
                artist = "Home Recording",
                durationMs = 195_000L,
                artworkUrl = "",
                streamUrl = "content://media/external/audio/media/202",
                localFilePath = "content://media/external/audio/media/202",
                albumName = "FLAC",
                moodCategory = "Local Device",
                isDownloaded = true
            )
        )
        var playedLocalId = ""

        composeRule.setContent {
            SomifyTheme {
                DownloadsTabScreenContent(
                    offlineSongs = emptyList(),
                    downloadingSongIds = emptySet(),
                    batchDownloadProgress = null,
                    currentTrackId = null,
                    isPlaying = false,
                    isResolvingStream = false,
                    innerPadding = PaddingValues(0.dp),
                    onPlaySong = { song, _ -> playedLocalId = song.id },
                    onToggleFavorite = {},
                    onAddToQueue = {},
                    onToggleDownload = {},
                    onCancelBatchDownload = {},
                    onClearAllDownloads = {},
                    onAddToPlaylist = {},
                    onOpenArtist = {},
                    onDiscoverMusicClick = {},
                    localDeviceSongs = localTracks,
                    hasLocalAudioPermission = true,
                    isScanningLocalAudio = false,
                    onRequestScanLocalAudio = {}
                )
            }
        }

        composeRule.onNodeWithTag("downloads_tab_on_device").performClick()
        composeRule.onNodeWithText("Device Audio").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight Acoustic").assertIsDisplayed()
        composeRule.onNodeWithTag("offline_play_all_button").performClick()
        assertEquals("local_audio_202", playedLocalId)
    }
}
