package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.LocalAudioScanner
import com.example.data.model.BatchDownloadProgress
import com.example.data.model.SongItem
import com.example.data.model.TrackSortOrder
import com.example.ui.theme.AlabasterWhite
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricMint
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalMotionConfig
import com.example.ui.theme.MotionTokens
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SunsetCoral
import com.example.ui.theme.ThemeOnPrimary
import com.example.ui.theme.tactileSquashPress
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val OfflineSortOrders = listOf(
    TrackSortOrder.DEFAULT,
    TrackSortOrder.TITLE_ASC,
    TrackSortOrder.ARTIST_ASC
)

private enum class DownloadsSourceTab(val label: String) {
    OFFLINE("Offline"),
    ON_DEVICE("On Device")
}

internal fun formatDownloadsDuration(songs: List<SongItem>): String {
    if (songs.isEmpty()) return "0m"
    val totalMs = songs.sumOf { it.durationMs.coerceAtLeast(0L) }
    if (totalMs <= 0L) return "0m"
    val totalMinutes = (totalMs / 60_000L).coerceAtLeast(1L)
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours > 0L && mins > 0L -> "${hours}h ${mins}m"
        hours > 0L -> "${hours}h"
        else -> "${totalMinutes}m"
    }
}

internal fun formatDownloadsStorage(actualBytes: Long?, trackCount: Int): String {
    if (trackCount <= 0) return "0.0 MB"
    val mb = if (actualBytes != null && actualBytes > 0L) {
        actualBytes.toDouble() / (1024.0 * 1024.0)
    } else {
        trackCount * 3.4
    }
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}

internal fun filterOfflineDownloads(
    songs: List<SongItem>,
    query: String,
    sortOrder: TrackSortOrder
): List<SongItem> {
    val trimmed = query.trim().lowercase()
    val filtered = if (trimmed.isEmpty()) {
        songs
    } else {
        songs.filter { song ->
            song.title.lowercase().contains(trimmed) ||
                song.artist.lowercase().contains(trimmed) ||
                song.albumName.lowercase().contains(trimmed)
        }
    }
    return sortTracksByOrder(
        tracks = filtered,
        sortOrder = sortOrder,
        downloadedSongIds = emptySet()
    )
}

@Composable
internal fun DownloadsTabScreenContent(
    offlineSongs: List<SongItem>,
    downloadingSongIds: Set<String>,
    batchDownloadProgress: BatchDownloadProgress?,
    currentTrackId: String?,
    isPlaying: Boolean,
    isResolvingStream: Boolean,
    innerPadding: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
    onPlaySong: (SongItem, List<SongItem>) -> Unit,
    onToggleFavorite: (SongItem) -> Unit,
    onAddToQueue: (SongItem) -> Unit,
    onToggleDownload: (SongItem) -> Unit,
    onCancelBatchDownload: () -> Unit,
    onClearAllDownloads: () -> Unit,
    onAddToPlaylist: (SongItem) -> Unit,
    onOpenArtist: (String) -> Unit,
    onDiscoverMusicClick: () -> Unit,
    onClearFocus: () -> Unit = {},
    localDeviceSongs: List<SongItem> = emptyList(),
    hasLocalAudioPermission: Boolean = false,
    isScanningLocalAudio: Boolean = false,
    onRequestScanLocalAudio: () -> Unit = {}
) {
    val reduceMotion = LocalMotionConfig.current.reduceMotion
    var selectedTab by remember { mutableStateOf(DownloadsSourceTab.OFFLINE) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var filterQuery by remember { mutableStateOf("") }
    var sortOrder by remember { mutableStateOf(TrackSortOrder.DEFAULT) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onRequestScanLocalAudio()
    }

    val activeSourceSongs = if (selectedTab == DownloadsSourceTab.OFFLINE) offlineSongs else localDeviceSongs

    LaunchedEffect(activeSourceSongs.isEmpty(), selectedTab) {
        if (activeSourceSongs.isEmpty() && filterQuery.isNotEmpty()) {
            filterQuery = ""
        }
    }

    val totalDurationText = remember(activeSourceSongs) { formatDownloadsDuration(activeSourceSongs) }
    val actualStorageBytes by produceState<Long?>(initialValue = null, offlineSongs) {
        value = withContext(Dispatchers.IO) {
            offlineSongs.sumOf { song ->
                val path = song.localFilePath
                if (path.isNotBlank() && !path.startsWith("content://")) {
                    File(path).takeIf { it.exists() }?.length() ?: 0L
                } else {
                    0L
                }
            }
        }
    }
    val totalStorageText = remember(actualStorageBytes, offlineSongs.size) {
        formatDownloadsStorage(actualStorageBytes, offlineSongs.size)
    }

    val displayedSongs = remember(activeSourceSongs, filterQuery, sortOrder) {
        filterOfflineDownloads(activeSourceSongs, filterQuery, sortOrder)
    }

    val showFilterInput = activeSourceSongs.size >= 4 || filterQuery.isNotBlank()
    val activeBatch = batchDownloadProgress?.takeIf { it.isActive }
    val inFlightSingleCount = downloadingSongIds.size

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
                .testTag("offline_downloads_tab_lazy_column"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "offline_downloads_hero_card", contentType = "offline_hero_card") {
                DownloadsHeaderSection(
                    selectedTab = selectedTab,
                    offlineCount = offlineSongs.size,
                    localCount = localDeviceSongs.size,
                    hasLocalAudioPermission = hasLocalAudioPermission,
                    isScanningLocalAudio = isScanningLocalAudio,
                    trackCount = activeSourceSongs.size,
                    totalDurationText = totalDurationText,
                    totalStorageText = totalStorageText,
                    canPlay = displayedSongs.isNotEmpty(),
                    onSelectTab = { newTab ->
                        onClearFocus()
                        selectedTab = newTab
                        filterQuery = ""
                        if (newTab == DownloadsSourceTab.ON_DEVICE && hasLocalAudioPermission && localDeviceSongs.isEmpty()) {
                            onRequestScanLocalAudio()
                        }
                    },
                    onClearAllClick = {
                        onClearFocus()
                        showClearAllDialog = true
                    },
                    onRefreshLocalClick = {
                        onClearFocus()
                        onRequestScanLocalAudio()
                    },
                    onPlayAllClick = {
                        onClearFocus()
                        displayedSongs.firstOrNull()?.let { onPlaySong(it, displayedSongs) }
                    },
                    onShuffleClick = {
                        onClearFocus()
                        val shuffled = displayedSongs.shuffled()
                        shuffled.firstOrNull()?.let { onPlaySong(it, shuffled) }
                    }
                )
            }

            if (selectedTab == DownloadsSourceTab.OFFLINE) {
                if (activeBatch != null) {
                    item(key = "offline_active_batch_card", contentType = "active_batch_banner") {
                        BatchDownloadProgressCard(
                            progress = activeBatch,
                            reduceMotion = reduceMotion,
                            onCancel = onCancelBatchDownload
                        )
                    }
                } else if (inFlightSingleCount > 0) {
                    item(key = "offline_single_downloads_banner", contentType = "active_single_banner") {
                        ActiveSingleDownloadsCard(count = inFlightSingleCount)
                    }
                }
            }

            if (activeSourceSongs.isNotEmpty()) {
                item(key = "offline_filter_sort_controls", contentType = "filter_sort_controls") {
                    DownloadsFilterAndSortBar(
                        filterQuery = filterQuery,
                        onFilterQueryChange = { filterQuery = it },
                        showFilterInput = showFilterInput,
                        sortOrder = sortOrder,
                        onSelectSortOrder = { sortOrder = it },
                        reduceMotion = reduceMotion,
                        onClearFocus = onClearFocus
                    )
                }
            }

            if (selectedTab == DownloadsSourceTab.ON_DEVICE) {
                when {
                    !hasLocalAudioPermission -> {
                        item(key = "local_audio_permission_card", contentType = "empty_state") {
                            LocalAudioPermissionCard(
                                onRequestPermission = {
                                    audioPermissionLauncher.launch(LocalAudioScanner.requiredAudioPermission())
                                }
                            )
                        }
                    }
                    isScanningLocalAudio && localDeviceSongs.isEmpty() -> {
                        item(key = "local_audio_scanning_card", contentType = "active_single_banner") {
                            LocalAudioScanningCard()
                        }
                    }
                    localDeviceSongs.isEmpty() -> {
                        item(key = "local_audio_empty_card", contentType = "empty_state") {
                            LocalAudioEmptyCard(onRescanClick = onRequestScanLocalAudio)
                        }
                    }
                    displayedSongs.isEmpty() -> {
                        item(key = "local_filtered_empty_state", contentType = "empty_state") {
                            DownloadsNoMatchesCard(
                                query = filterQuery,
                                onClearFilter = { filterQuery = "" }
                            )
                        }
                    }
                    else -> {
                        item(key = "local_tracks_section_header", contentType = "section_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (filterQuery.isNotBlank()) "Matching Device Files" else "Device Audio",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = AlabasterWhite
                                )
                                Text(
                                    text = "${displayedSongs.size} files",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = CyberCyan
                                )
                            }
                        }

                        itemsIndexed(
                            items = displayedSongs,
                            key = { _, song -> "local_device_tab_${song.id}" },
                            contentType = { _, _ -> "song_track_row" }
                        ) { _, song ->
                            val isCurrentTrack = currentTrackId == song.id
                            SongTrackRowCard(
                                song = song,
                                isCurrentTrack = isCurrentTrack,
                                isPlaying = isCurrentTrack && isPlaying,
                                isResolving = isCurrentTrack && isResolvingStream,
                                isDownloaded = false,
                                isDownloading = false,
                                onPlayClick = {
                                    onClearFocus()
                                    onPlaySong(song, displayedSongs)
                                },
                                onAddToQueueClick = {
                                    onClearFocus()
                                    onAddToQueue(song)
                                },
                                onToggleFavoriteClick = { onToggleFavorite(song) },
                                onToggleDownloadClick = null,
                                onAddToPlaylistClick = {
                                    onClearFocus()
                                    onAddToPlaylist(song)
                                },
                                onOpenArtistClick = {
                                    onClearFocus()
                                    onOpenArtist(song.artist)
                                }
                            )
                        }
                    }
                }
            } else {
                when {
                    offlineSongs.isEmpty() -> {
                        item(key = "offline_empty_state", contentType = "empty_state") {
                            DownloadsEmptyStateCard(onBrowseClick = onDiscoverMusicClick)
                        }
                    }
                    displayedSongs.isEmpty() -> {
                        item(key = "offline_filtered_empty_state", contentType = "empty_state") {
                            DownloadsNoMatchesCard(
                                query = filterQuery,
                                onClearFilter = { filterQuery = "" }
                            )
                        }
                    }
                    else -> {
                        item(key = "offline_tracks_section_header", contentType = "section_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (filterQuery.isNotBlank()) "Matching Tracks" else "Saved Tracks",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = AlabasterWhite
                                )
                                Text(
                                    text = "${displayedSongs.size} ready",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = CyberCyan
                                )
                            }
                        }

                        itemsIndexed(
                            items = displayedSongs,
                            key = { _, song -> "offline_tab_${song.id}" },
                            contentType = { _, _ -> "song_track_row" }
                        ) { _, song ->
                            val isCurrentTrack = currentTrackId == song.id
                            SongTrackRowCard(
                                song = song,
                                isCurrentTrack = isCurrentTrack,
                                isPlaying = isCurrentTrack && isPlaying,
                                isResolving = isCurrentTrack && isResolvingStream,
                                isDownloaded = true,
                                isDownloading = downloadingSongIds.contains(song.id),
                                onPlayClick = {
                                    onClearFocus()
                                    onPlaySong(song, displayedSongs)
                                },
                                onAddToQueueClick = {
                                    onClearFocus()
                                    onAddToQueue(song)
                                },
                                onToggleFavoriteClick = { onToggleFavorite(song) },
                                onToggleDownloadClick = { onToggleDownload(song) },
                                onAddToPlaylistClick = {
                                    onClearFocus()
                                    onAddToPlaylist(song)
                                },
                                onOpenArtistClick = {
                                    onClearFocus()
                                    onOpenArtist(song.artist)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearAllDialog) {
        ClearAllDownloadsDialog(
            trackCount = offlineSongs.size,
            storageText = totalStorageText,
            onConfirm = {
                showClearAllDialog = false
                onClearAllDownloads()
            },
            onDismiss = { showClearAllDialog = false }
        )
    }
}

@Composable
private fun DownloadsHeaderSection(
    selectedTab: DownloadsSourceTab,
    offlineCount: Int,
    localCount: Int,
    hasLocalAudioPermission: Boolean,
    isScanningLocalAudio: Boolean,
    trackCount: Int,
    totalDurationText: String,
    totalStorageText: String,
    canPlay: Boolean,
    onSelectTab: (DownloadsSourceTab) -> Unit,
    onClearAllClick: () -> Unit,
    onRefreshLocalClick: () -> Unit,
    onPlayAllClick: () -> Unit,
    onShuffleClick: () -> Unit
) {
    val trackCountLabel = if (trackCount == 1) "1 track" else "$trackCount tracks"
    val isOfflineTab = selectedTab == DownloadsSourceTab.OFFLINE

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("offline_downloads_hero_card"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = if (isOfflineTab) "Downloads" else "On Device",
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontWeight = FontWeight.ExtraBold
                    ),
                    color = AlabasterWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isOfflineTab) {
                        if (trackCount > 0) {
                            "$trackCountLabel · $totalDurationText · $totalStorageText"
                        } else {
                            "Saved tracks stay available without internet"
                        }
                    } else {
                        if (trackCount > 0) {
                            "$trackCountLabel · $totalDurationText · MP3 / FLAC / M4A"
                        } else {
                            "Play audio files stored locally on your phone"
                        }
                    },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily
                    ),
                    color = MutedSlate,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isOfflineTab && trackCount > 0) {
                OutlinedButton(
                    onClick = onClearAllClick,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(0.75.dp, SunsetCoral.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = SunsetCoral.copy(alpha = 0.10f),
                        contentColor = SunsetCoral
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Clear all downloads" }
                        .testTag("offline_clear_all_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1
                    )
                }
            } else if (!isOfflineTab && hasLocalAudioPermission) {
                OutlinedButton(
                    onClick = onRefreshLocalClick,
                    enabled = !isScanningLocalAudio,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(0.75.dp, CyberCyan.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CyberCyan.copy(alpha = 0.10f),
                        contentColor = CyberCyan
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Scan device audio" }
                        .testTag("local_audio_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (isScanningLocalAudio) "Scanning" else "Scan",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1
                    )
                }
            }
        }

        // Source switcher: Offline Downloads vs Local Device Files
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CarbonSurface)
                .border(0.6.dp, SubtleBorder.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DownloadsSourceTab.entries.forEach { tab ->
                val isSelected = selectedTab == tab
                val countBadge = when (tab) {
                    DownloadsSourceTab.OFFLINE -> offlineCount
                    DownloadsSourceTab.ON_DEVICE -> localCount
                }
                val tabTag = if (tab == DownloadsSourceTab.OFFLINE) {
                    "downloads_tab_offline"
                } else {
                    "downloads_tab_on_device"
                }
                Surface(
                    onClick = { onSelectTab(tab) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) ElectricMint else CarbonSurface,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .testTag(tabTag)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (tab == DownloadsSourceTab.OFFLINE) {
                                Icons.Outlined.Download
                            } else {
                                Icons.Outlined.FolderOpen
                            },
                            contentDescription = null,
                            tint = if (isSelected) ThemeOnPrimary else MutedSlate,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (countBadge > 0) "${tab.label} ($countBadge)" else tab.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isSelected) ThemeOnPrimary else AlabasterWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (trackCount > 0) {
            val playInteraction = remember { MutableInteractionSource() }
            val shuffleInteraction = remember { MutableInteractionSource() }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onPlayAllClick,
                    enabled = canPlay,
                    interactionSource = playInteraction,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricMint,
                        contentColor = ThemeOnPrimary,
                        disabledContainerColor = CarbonElevated,
                        disabledContentColor = MutedSlate
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .tactileSquashPress(playInteraction, pressedScaleX = 0.97f, pressedScaleY = 0.95f)
                        .testTag("offline_play_all_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Play All",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.ExtraBold
                        ),
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onShuffleClick,
                    enabled = canPlay,
                    interactionSource = shuffleInteraction,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        width = 0.75.dp,
                        color = if (canPlay) SubtleBorder else SubtleBorder.copy(alpha = 0.45f)
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CarbonSurface,
                        contentColor = AlabasterWhite,
                        disabledContainerColor = CarbonElevated,
                        disabledContentColor = MutedSlate
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .tactileSquashPress(shuffleInteraction, pressedScaleX = 0.97f, pressedScaleY = 0.95f)
                        .testTag("offline_shuffle_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = null,
                        tint = if (canPlay) CyberCyan else MutedSlate,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Shuffle",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchDownloadProgressCard(
    progress: BatchDownloadProgress,
    reduceMotion: Boolean,
    onCancel: () -> Unit
) {
    val targetFraction = (
        progress.completedCount.toFloat() / progress.totalCount.coerceAtLeast(1).toFloat()
        ).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = MotionTokens.standardTween(reduceMotion),
        label = "offline_batch_progress"
    )

    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(0.75.dp, CyberCyan.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Downloading ${progress.collectionTitle}",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = AlabasterWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${progress.completedCount} / ${progress.totalCount} tracks saved",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        color = CyberCyan,
                        maxLines = 1
                    )
                }
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("offline_cancel_batch_button")
                ) {
                    Text(
                        text = "Cancel",
                        color = SunsetCoral,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }

            LinearProgressIndicator(
                progress = { animatedProgress },
                color = CyberCyan,
                trackColor = CarbonElevated,
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(50))
            )
        }
    }
}

@Composable
private fun ActiveSingleDownloadsCard(count: Int) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.6.dp, CyberCyan.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                color = CyberCyan,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Saving $count ${if (count == 1) "track" else "tracks"} for offline playback...",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.Medium
                ),
                color = AlabasterWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DownloadsFilterAndSortBar(
    filterQuery: String,
    onFilterQueryChange: (String) -> Unit,
    showFilterInput: Boolean,
    sortOrder: TrackSortOrder,
    onSelectSortOrder: (TrackSortOrder) -> Unit,
    reduceMotion: Boolean,
    onClearFocus: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AnimatedVisibility(
            visible = showFilterInput,
            enter = fadeIn(MotionTokens.standardTween(reduceMotion)) + expandVertically(),
            exit = fadeOut(MotionTokens.standardTween(reduceMotion)) + shrinkVertically()
        ) {
            OutlinedTextField(
                value = filterQuery,
                onValueChange = onFilterQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("offline_filter_input"),
                placeholder = {
                    Text(
                        text = "Filter downloaded tracks or artists",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedSlate.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MutedSlate,
                        modifier = Modifier.size(19.dp)
                    )
                },
                trailingIcon = {
                    if (filterQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onFilterQueryChange("") },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("offline_clear_filter_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Clear,
                                contentDescription = "Clear filter",
                                tint = MutedSlate,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = CarbonSurface,
                    unfocusedContainerColor = CarbonSurface,
                    focusedBorderColor = ElectricMint,
                    unfocusedBorderColor = SubtleBorder.copy(alpha = 0.75f),
                    focusedTextColor = AlabasterWhite,
                    unfocusedTextColor = AlabasterWhite,
                    cursorColor = ElectricMint
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onClearFocus() })
            )
        }

        TrackSortOrderChipsRow(
            selectedSortOrder = sortOrder,
            onSelectSortOrder = onSelectSortOrder,
            availableOrders = OfflineSortOrders
        )
    }
}

@Composable
private fun DownloadsEmptyStateCard(onBrowseClick: () -> Unit) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(0.5.dp, SubtleBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(CyberCyan.copy(alpha = 0.14f))
                    .border(0.75.dp, CyberCyan.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = null,
                    tint = CyberCyan,
                    modifier = Modifier.size(26.dp)
                )
            }

            Text(
                text = "No Downloads Yet",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold
                ),
                color = AlabasterWhite,
                textAlign = TextAlign.Center
            )

            Text(
                text = "Save songs from Home, Search, or the Player to keep them ready offline.",
                style = MaterialTheme.typography.bodyMedium,
                color = MutedSlate,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 360.dp)
            )

            Spacer(modifier = Modifier.height(2.dp))

            Button(
                onClick = onBrowseClick,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricMint,
                    contentColor = ThemeOnPrimary
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("offline_discover_music_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Browse Songs",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }
    }
}

@Composable
private fun DownloadsNoMatchesCard(
    query: String,
    onClearFilter: () -> Unit
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(0.5.dp, SubtleBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "No matches in Downloads",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold
                ),
                color = AlabasterWhite,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Nothing saved offline matches \"$query\".",
                style = MaterialTheme.typography.bodySmall,
                color = MutedSlate,
                textAlign = TextAlign.Center
            )
            OutlinedButton(
                onClick = onClearFilter,
                shape = RoundedCornerShape(50),
                border = BorderStroke(0.75.dp, SubtleBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CarbonElevated,
                    contentColor = ElectricMint
                ),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = "Clear Filter",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }
    }
}

@Composable
private fun ClearAllDownloadsDialog(
    trackCount: Int,
    storageText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val removeCountLabel = if (trackCount == 1) {
        "1 downloaded track"
    } else {
        "$trackCount downloaded tracks"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CarbonSurface,
        titleContentColor = AlabasterWhite,
        textContentColor = MutedSlate,
        title = {
            Text(
                text = "Remove All Downloads?",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Text(
                text = "This removes $removeCountLabel from local storage and frees $storageText.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SunsetCoral,
                    contentColor = ThemeOnPrimary
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_clear_downloads_button")
            ) {
                Text("Remove All", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel", color = MutedSlate)
            }
        }
    )
}

@Composable
private fun LocalAudioPermissionCard(
    onRequestPermission: () -> Unit
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(0.6.dp, SubtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("local_audio_permission_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(ElectricMint.copy(alpha = 0.14f))
                    .border(0.75.dp, ElectricMint.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    tint = ElectricMint,
                    modifier = Modifier.size(26.dp)
                )
            }

            Text(
                text = "Play Local Audio Files",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = AlabasterWhite,
                textAlign = TextAlign.Center
            )

            Text(
                text = "Scan MP3, FLAC, M4A, and OGG tracks already saved on your device. Everything stays local.",
                style = MaterialTheme.typography.bodyMedium,
                color = MutedSlate,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 360.dp)
            )

            Spacer(modifier = Modifier.height(2.dp))

            Button(
                onClick = onRequestPermission,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricMint,
                    contentColor = ThemeOnPrimary
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("local_audio_grant_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.LibraryMusic,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Allow Audio Access",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
private fun LocalAudioScanningCard() {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.6.dp, CyberCyan.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("local_audio_scanning_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                color = CyberCyan,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Scanning audio files on your device...",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = AlabasterWhite
            )
        }
    }
}

@Composable
private fun LocalAudioEmptyCard(
    onRescanClick: () -> Unit
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(0.6.dp, SubtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("local_audio_empty_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(CyberCyan.copy(alpha = 0.14f))
                    .border(0.75.dp, CyberCyan.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.LibraryMusic,
                    contentDescription = null,
                    tint = CyberCyan,
                    modifier = Modifier.size(26.dp)
                )
            }

            Text(
                text = "No Local Audio Found",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = AlabasterWhite,
                textAlign = TextAlign.Center
            )

            Text(
                text = "Add MP3, FLAC, M4A, or OGG files to your Music or Downloads folder, then scan again.",
                style = MaterialTheme.typography.bodyMedium,
                color = MutedSlate,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 360.dp)
            )

            OutlinedButton(
                onClick = onRescanClick,
                shape = RoundedCornerShape(50),
                border = BorderStroke(0.75.dp, CyberCyan.copy(alpha = 0.5f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CarbonElevated,
                    contentColor = CyberCyan
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("local_audio_rescan_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Scan Again",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}
