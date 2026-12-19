package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.BatchDownloadProgress
import com.example.data.model.LibraryFilterCategory
import com.example.data.model.ListeningStatsData
import com.example.data.model.PlaylistItem
import com.example.data.model.RelatedArtistItem
import com.example.data.model.SongItem
import com.example.data.model.TrackSortOrder
import com.example.ui.components.ListeningSnapshotCard
import com.example.ui.components.OptimizedArtworkImage
import com.example.ui.components.PlatformBadgePill
import com.example.ui.components.SoftTonalCircleIconButton
import com.example.ui.theme.AlabasterWhite
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricMint
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SunsetCoral
import com.example.ui.theme.ThemeOnPrimary

/**
 * Revamped Editorial Showcase Library Screen:
 * - Clean editorial header with compact + New & Import Link triggers
 * - Quick filter pills (All, Playlists, Liked, Artists, Mixes)
 * - 2x2 Pinned Quick-Access Showcase Grid (Liked Songs hero + up to 3 pinned playlists/mixes)
 * - Compact editorial Listening Snapshot + Echoic Replay card
 * - Sleek circular Followed Artists, Smart Mixes, Saved Playlists (with Pin & Sync), and Liked Tracks
 * - Optimized for smooth 60-120Hz scrolling with preserved LazyListState across bottom tab switches
 */
@Composable
internal fun LibraryTabScreenContent(
    listState: LazyListState,
    favoriteSongs: List<SongItem>,
    listeningStats: ListeningStatsData,
    followedArtists: List<RelatedArtistItem>,
    smartAutoPlaylists: List<PlaylistItem>,
    pinnedPlaylistIds: List<String>,
    downloadedSongIds: Set<String>,
    downloadingSongIds: Set<String>,
    batchDownloadProgress: BatchDownloadProgress?,
    importedPlaylists: List<PlaylistItem>,
    isImportingPlaylist: Boolean,
    syncingPlaylistIds: Set<String>,
    currentTrackId: String?,
    isPlaying: Boolean,
    isResolvingStream: Boolean,
    innerPadding: PaddingValues,
    onPlaySong: (SongItem, List<SongItem>) -> Unit,
    onToggleFavorite: (SongItem) -> Unit,
    onAddToQueue: (SongItem) -> Unit,
    onToggleDownload: (SongItem) -> Unit,
    onDownloadAllLiked: () -> Unit,
    onAddToPlaylist: (SongItem) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenCreatePlaylistDialog: () -> Unit,
    onImportPlaylistUrl: (String, () -> Unit) -> Unit,
    onOpenPlaylist: (PlaylistItem) -> Unit,
    onPlayPlaylist: (PlaylistItem) -> Unit,
    onTogglePinPlaylist: (PlaylistItem) -> Unit,
    onSyncPlaylist: (PlaylistItem) -> Unit,
    onRemoveImportedPlaylist: (String) -> Unit,
    onOpenEchoicReplay: () -> Unit,
    onDiscoverMusicClick: () -> Unit
) {
    var playlistLinkInput by remember { mutableStateOf("") }
    var showImportSheet by remember { mutableStateOf(false) }
    var librarySearchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(LibraryFilterCategory.ALL) }
    var likedSortOrder by remember { mutableStateOf(TrackSortOrder.DEFAULT) }
    val normalizedQuery = remember(librarySearchQuery) { librarySearchQuery.trim().lowercase() }
    val filteredPlaylists = remember(importedPlaylists, normalizedQuery) {
        if (normalizedQuery.isEmpty()) importedPlaylists else importedPlaylists.filter {
            it.title.lowercase().contains(normalizedQuery) ||
                it.sourcePlatform.lowercase().contains(normalizedQuery)
        }
    }
    val filteredArtists = remember(followedArtists, normalizedQuery) {
        if (normalizedQuery.isEmpty()) followedArtists else followedArtists.filter {
            it.name.lowercase().contains(normalizedQuery)
        }
    }
    val sortedFavoriteSongs = remember(favoriteSongs, likedSortOrder, downloadedSongIds, normalizedQuery) {
        val base = sortTracksByOrder(favoriteSongs, likedSortOrder, downloadedSongIds)
        if (normalizedQuery.isEmpty()) base else base.filter {
            it.title.lowercase().contains(normalizedQuery) ||
                it.artist.lowercase().contains(normalizedQuery)
        }
    }
    val showLibrarySearch = (importedPlaylists.size + favoriteSongs.size) >= 5 || librarySearchQuery.isNotBlank()
    val clipboardManager = LocalClipboardManager.current

    val pinnedSet = remember(pinnedPlaylistIds) { pinnedPlaylistIds.toSet() }
    val showcasePlaylists = remember(pinnedPlaylistIds, importedPlaylists, smartAutoPlaylists) {
        val candidatePool = (importedPlaylists + smartAutoPlaylists).distinctBy { it.id }
        val byId = candidatePool.associateBy { it.id }
        val explicitPins = pinnedPlaylistIds.mapNotNull { byId[it] }
        val remainingFill = candidatePool.filterNot { it.id in pinnedSet }
        (explicitPins + remainingFill).take(3)
    }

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
                .testTag("library_tab_lazy_column"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
        // 1. Clean Library Header + Compact Action Triggers (Import opens a ModalBottomSheet right in view)
        item(key = "library_editorial_header", contentType = "library_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_import_playlist_card"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Library",
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.ExtraBold
                            ),
                            color = AlabasterWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${importedPlaylists.size} playlists · ${favoriteSongs.size} liked",
                            style = MaterialTheme.typography.labelMedium,
                            color = MutedSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SoftTonalCircleIconButton(
                            icon = Icons.Outlined.Link,
                            contentDescription = "Import playlist link",
                            onClick = { showImportSheet = true },
                            size = 40.dp,
                            iconSize = 19.dp,
                            isActive = isImportingPlaylist,
                            activeTint = ElectricMint,
                            inactiveTint = AlabasterWhite,
                            containerColor = CarbonSurface,
                            modifier = Modifier.testTag("library_toggle_import_bar_button")
                        )

                        Surface(
                            color = ElectricMint,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable { onOpenCreatePlaylistDialog() }
                                .testTag("library_create_custom_playlist_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = "New playlist",
                                    tint = ThemeOnPrimary,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = "New",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = ThemeOnPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                if (showLibrarySearch) {
                    OutlinedTextField(
                        value = librarySearchQuery,
                        onValueChange = { librarySearchQuery = it },
                        placeholder = {
                            Text(
                                text = "Filter playlists, artists or liked songs",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MutedSlate.copy(alpha = 0.75f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                tint = MutedSlate,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = {
                            if (librarySearchQuery.isNotEmpty()) {
                                SoftTonalCircleIconButton(
                                    icon = Icons.Outlined.Clear,
                                    contentDescription = "Clear filter",
                                    onClick = { librarySearchQuery = "" },
                                    size = 32.dp,
                                    iconSize = 16.dp,
                                    containerColor = Color.Transparent
                                )
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = CarbonSurface,
                            unfocusedContainerColor = CarbonSurface,
                            focusedBorderColor = ElectricMint,
                            unfocusedBorderColor = SubtleBorder.copy(alpha = 0.65f),
                            focusedTextColor = AlabasterWhite,
                            unfocusedTextColor = AlabasterWhite,
                            cursorColor = ElectricMint
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_quick_search_input")
                    )
                }
            }
        }

        // 2. Quick Filter Pills Row (All, Playlists, Liked Songs, Artists, Smart Mixes)
        item(key = "library_quick_filter_pills", contentType = "library_filter_pills") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_quick_filter_pills")
            ) {
                items(
                    items = LibraryFilterCategory.entries,
                    key = { "lib_filter_${it.name}" }
                ) { category ->
                    val isSelected = selectedFilter == category
                    val countSuffix = when (category) {
                        LibraryFilterCategory.ALL -> ""
                        LibraryFilterCategory.PLAYLISTS -> if (importedPlaylists.isNotEmpty()) " · ${importedPlaylists.size}" else ""
                        LibraryFilterCategory.LIKED -> if (favoriteSongs.isNotEmpty()) " · ${favoriteSongs.size}" else ""
                        LibraryFilterCategory.ARTISTS -> if (followedArtists.isNotEmpty()) " · ${followedArtists.size}" else ""
                        LibraryFilterCategory.MIXES -> if (smartAutoPlaylists.isNotEmpty()) " · ${smartAutoPlaylists.size}" else ""
                    }
                    Surface(
                        color = if (isSelected) ElectricMint else CarbonSurface,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable { selectedFilter = category }
                            .testTag("library_filter_${category.name.lowercase()}")
                    ) {
                        Text(
                            text = "${category.label}$countSuffix",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium
                            ),
                            color = if (isSelected) ThemeOnPrimary else AlabasterWhite.copy(alpha = 0.85f),
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // 3. Pinned 2x2 Quick-Access Showcase Grid (Liked Songs Hero + up to 3 Pinned/Recent Playlists)
        val hasShowcaseContent = favoriteSongs.isNotEmpty() || showcasePlaylists.isNotEmpty()
        if ((selectedFilter == LibraryFilterCategory.ALL || selectedFilter == LibraryFilterCategory.PLAYLISTS) && hasShowcaseContent) {
            item(key = "library_pinned_showcase_grid", contentType = "pinned_showcase_grid") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("library_pinned_showcase_grid"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PushPin,
                                contentDescription = null,
                                tint = ElectricMint,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Quick Access",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = AlabasterWhite
                            )
                        }
                        Text(
                            text = if (pinnedSet.isNotEmpty()) "${pinnedSet.size}/3 pinned" else "Tap pin to customize",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MutedSlate
                        )
                    }

                    val tile1 = showcasePlaylists.getOrNull(0)
                    val tile2 = showcasePlaylists.getOrNull(1)
                    val tile3 = showcasePlaylists.getOrNull(2)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PinnedLikedSongsHeroTile(
                            trackCount = favoriteSongs.size,
                            onOpenLiked = { selectedFilter = LibraryFilterCategory.LIKED },
                            onPlayLiked = {
                                sortedFavoriteSongs.firstOrNull()?.let { first ->
                                    onPlaySong(first, sortedFavoriteSongs)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )

                        if (tile1 != null) {
                            PinnedPlaylistShowcaseTile(
                                playlist = tile1,
                                isExplicitlyPinned = tile1.id in pinnedSet,
                                onOpen = { onOpenPlaylist(tile1) },
                                onPlay = { onPlayPlaylist(tile1) },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            PinnedCreatePlaylistTile(
                                onClick = onOpenCreatePlaylistDialog,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (tile2 != null || tile3 != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (tile2 != null) {
                                PinnedPlaylistShowcaseTile(
                                    playlist = tile2,
                                    isExplicitlyPinned = tile2.id in pinnedSet,
                                    onOpen = { onOpenPlaylist(tile2) },
                                    onPlay = { onPlayPlaylist(tile2) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (tile3 != null) {
                                PinnedPlaylistShowcaseTile(
                                    playlist = tile3,
                                    isExplicitlyPinned = tile3.id in pinnedSet,
                                    onOpen = { onOpenPlaylist(tile3) },
                                    onPlay = { onPlayPlaylist(tile3) },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // 4. Modular Editorial Listening Snapshot + Shareable Echoic Replay Entry Card
        if (selectedFilter == LibraryFilterCategory.ALL) {
            item(key = "library_listening_stats_recap", contentType = "listening_stats_card") {
                ListeningSnapshotCard(
                    listeningStats = listeningStats,
                    onOpenArtist = onOpenArtist,
                    onPlayTopSong = { top -> onPlaySong(top, listOf(top)) },
                    onOpenEchoicReplay = onOpenEchoicReplay
                )
            }
        }

        // 5. Favorite Artists Section
        val showArtistsSection = (selectedFilter == LibraryFilterCategory.ALL && followedArtists.isNotEmpty()) ||
            selectedFilter == LibraryFilterCategory.ARTISTS
        if (showArtistsSection) {
            item(key = "library_artists_header", contentType = "section_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Favorite Artists",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.ExtraBold
                        ),
                        color = AlabasterWhite
                    )
                    if (followedArtists.isNotEmpty()) {
                        Text(
                            text = "${followedArtists.size} followed",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = ElectricMint
                        )
                    }
                }
            }

            if (followedArtists.isEmpty()) {
                item(key = "library_empty_artists", contentType = "empty_state") {
                    LibraryEmptyStateCard(
                        icon = Icons.Outlined.Person,
                        accentColor = ElectricMint,
                        title = "No Followed Artists Yet",
                        subtitle = "Follow artists from Search or Artist Hubs to build your circle here.",
                        primaryActionLabel = "Explore Artists",
                        onPrimaryAction = onDiscoverMusicClick,
                        testTag = "library_empty_artists_card"
                    )
                }
            } else if (selectedFilter == LibraryFilterCategory.ALL) {
                item(key = "library_followed_artists_row", contentType = "followed_artists_section") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.testTag("library_favorite_artists_row")
                    ) {
                        items(
                            items = filteredArtists,
                            key = { "fav_artist_${it.name}" }
                        ) { artist ->
                            Column(
                                modifier = Modifier
                                    .width(76.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onOpenArtist(artist.name) }
                                    .padding(vertical = 4.dp)
                                    .testTag("library_favorite_artist_${artist.name}"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(66.dp)
                                        .clip(CircleShape)
                                        .background(CarbonSurface)
                                        .border(1.dp, ElectricMint.copy(alpha = 0.55f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (artist.artworkUrl.isNotBlank()) {
                                        OptimizedArtworkImage(
                                            artworkUrl = artist.artworkUrl,
                                            contentDescription = artist.name,
                                            targetSizeDp = 66.dp,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(CircleShape)
                                        )
                                    } else {
                                        Text(
                                            text = artist.name.take(2).uppercase(),
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = ElectricMint
                                        )
                                    }
                                }
                                Text(
                                    text = artist.name,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = AlabasterWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            } else {
                items(
                    items = filteredArtists,
                    key = { "fav_artist_list_${it.name}" },
                    contentType = { "library_artist_row" }
                ) { artist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenArtist(artist.name) }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag("library_favorite_artist_${artist.name}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(CarbonSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            if (artist.artworkUrl.isNotBlank()) {
                                OptimizedArtworkImage(
                                    artworkUrl = artist.artworkUrl,
                                    contentDescription = artist.name,
                                    targetSizeDp = 50.dp,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                )
                            } else {
                                Text(
                                    text = artist.name.take(2).uppercase(),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = ElectricMint
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = artist.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = AlabasterWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Followed Artist",
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedSlate
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = "Open ${artist.name}",
                            tint = MutedSlate
                        )
                    }
                }
            }
        }

        // 6. Smart Auto-Mixes Section
        val showMixesSection = (selectedFilter == LibraryFilterCategory.ALL && smartAutoPlaylists.isNotEmpty()) ||
            selectedFilter == LibraryFilterCategory.MIXES
        if (showMixesSection) {
            item(key = "library_smart_mixes_header", contentType = "section_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Smart Mixes",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.ExtraBold
                        ),
                        color = AlabasterWhite
                    )
                    Text(
                        text = "Auto-Curated",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        color = CyberCyan
                    )
                }
            }

            if (smartAutoPlaylists.isEmpty()) {
                item(key = "library_empty_mixes", contentType = "empty_state") {
                    LibraryEmptyStateCard(
                        icon = Icons.Outlined.AutoAwesome,
                        accentColor = CyberCyan,
                        title = "Smart Mixes Are Warming Up",
                        subtitle = "Listen to a few tracks and your personalized Smart Mixes will appear automatically.",
                        primaryActionLabel = "Discover Tracks",
                        onPrimaryAction = onDiscoverMusicClick,
                        testTag = "library_empty_mixes_card"
                    )
                }
            } else if (selectedFilter == LibraryFilterCategory.ALL) {
                item(key = "library_smart_mixes_row", contentType = "smart_mixes_section") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.testTag("library_smart_mixes_row")
                    ) {
                        items(
                            items = smartAutoPlaylists,
                            key = { "smart_mix_${it.id}" }
                        ) { mix ->
                            val trackUnit = if (mix.trackCount == 1) "track" else "tracks"
                            val mixCoverUrl = resolvePlaylistCoverUrl(mix)
                            val isPinned = mix.id in pinnedSet
                            Row(
                                modifier = Modifier
                                    .width(268.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(CarbonSurface)
                                    .border(
                                        width = if (isPinned) 0.85.dp else 0.5.dp,
                                        color = if (isPinned) ElectricMint.copy(alpha = 0.55f) else SubtleBorder.copy(alpha = 0.5f),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clickable { onOpenPlaylist(mix) }
                                    .padding(10.dp)
                                    .testTag("library_smart_mix_card_${mix.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(CarbonElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (mixCoverUrl.isNotBlank()) {
                                        OptimizedArtworkImage(
                                            artworkUrl = mixCoverUrl,
                                            contentDescription = mix.title,
                                            targetSizeDp = 50.dp,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.AutoAwesome,
                                            contentDescription = null,
                                            tint = CyberCyan,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = mix.title,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = AlabasterWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${mix.trackCount} $trackUnit",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily
                                        ),
                                        color = CyberCyan,
                                        maxLines = 1
                                    )
                                }

                                SoftTonalCircleIconButton(
                                    icon = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                    contentDescription = if (isPinned) "Unpin ${mix.title}" else "Pin ${mix.title}",
                                    onClick = { onTogglePinPlaylist(mix) },
                                    size = 32.dp,
                                    iconSize = 15.dp,
                                    isActive = isPinned,
                                    activeTint = ElectricMint,
                                    inactiveTint = MutedSlate,
                                    containerColor = Color.Transparent,
                                    modifier = Modifier.testTag("library_pin_mix_button_${mix.id}")
                                )

                                SoftTonalCircleIconButton(
                                    icon = Icons.Filled.PlayArrow,
                                    contentDescription = "Play ${mix.title}",
                                    onClick = { onPlayPlaylist(mix) },
                                    size = 36.dp,
                                    iconSize = 18.dp,
                                    isActive = false,
                                    inactiveTint = ThemeOnPrimary,
                                    containerColor = ElectricMint
                                )
                            }
                        }
                    }
                }
            } else {
                items(
                    items = smartAutoPlaylists,
                    key = { "smart_mix_vert_${it.id}" },
                    contentType = { "library_smart_mix_row" }
                ) { mix ->
                    val trackUnit = if (mix.trackCount == 1) "track" else "tracks"
                    val mixCoverUrl = resolvePlaylistCoverUrl(mix)
                    val isPinned = mix.id in pinnedSet
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenPlaylist(mix) }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag("library_smart_mix_card_${mix.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CarbonElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            if (mixCoverUrl.isNotBlank()) {
                                OptimizedArtworkImage(
                                    artworkUrl = mixCoverUrl,
                                    contentDescription = mix.title,
                                    targetSizeDp = 52.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = CyberCyan,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mix.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = AlabasterWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${mix.trackCount} $trackUnit",
                                style = MaterialTheme.typography.bodySmall,
                                color = CyberCyan
                            )
                        }
                        SoftTonalCircleIconButton(
                            icon = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (isPinned) "Unpin ${mix.title}" else "Pin ${mix.title}",
                            onClick = { onTogglePinPlaylist(mix) },
                            size = 34.dp,
                            iconSize = 16.dp,
                            isActive = isPinned,
                            activeTint = ElectricMint,
                            inactiveTint = MutedSlate,
                            containerColor = Color.Transparent,
                            modifier = Modifier.testTag("library_pin_mix_button_${mix.id}")
                        )
                        SoftTonalCircleIconButton(
                            icon = Icons.Filled.PlayArrow,
                            contentDescription = "Play ${mix.title}",
                            onClick = { onPlayPlaylist(mix) },
                            size = 36.dp,
                            iconSize = 18.dp,
                            isActive = false,
                            inactiveTint = ThemeOnPrimary,
                            containerColor = ElectricMint
                        )
                    }
                }
            }
        }

        // 7. Playlists Section (Editorial borderless list)
        if (selectedFilter == LibraryFilterCategory.ALL || selectedFilter == LibraryFilterCategory.PLAYLISTS) {
            item(key = "library_playlists_header", contentType = "section_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Playlists",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.ExtraBold
                        ),
                        color = AlabasterWhite
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Import link",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = ElectricMint,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { showImportSheet = true }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("library_section_import_link_button")
                        )
                        Text(
                            text = "${filteredPlaylists.size} saved",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MutedSlate
                        )
                    }
                }
            }

            if (filteredPlaylists.isEmpty()) {
                item(key = "library_empty_playlists", contentType = "empty_state") {
                    LibraryEmptyStateCard(
                        icon = Icons.Outlined.LibraryMusic,
                        accentColor = ElectricMint,
                        title = if (normalizedQuery.isNotEmpty()) "No Matching Playlists" else "Build Your Collection",
                        subtitle = if (normalizedQuery.isNotEmpty()) {
                            "No saved playlists match \"$librarySearchQuery\"."
                        } else {
                            "Create a playlist or import one from Amazon Music, Spotify, YouTube Music, JioSaavn, or Deezer."
                        },
                        primaryActionLabel = if (normalizedQuery.isNotEmpty()) "Clear Filter" else "Import Link",
                        primaryActionIcon = if (normalizedQuery.isNotEmpty()) Icons.Outlined.Clear else Icons.Outlined.Link,
                        onPrimaryAction = {
                            if (normalizedQuery.isNotEmpty()) {
                                librarySearchQuery = ""
                            } else {
                                showImportSheet = true
                            }
                        },
                        secondaryActionLabel = if (normalizedQuery.isNotEmpty()) null else "+ New Playlist",
                        onSecondaryAction = if (normalizedQuery.isNotEmpty()) null else onOpenCreatePlaylistDialog,
                        testTag = "library_empty_playlists_card"
                    )
                }
            } else {
                items(
                    items = filteredPlaylists,
                    key = { pl -> "lib_imported_pl_${pl.id}" },
                    contentType = { "library_playlist_row" }
                ) { playlist ->
                    val coverUrl = resolvePlaylistCoverUrl(playlist)
                    val isPinned = playlist.id in pinnedSet
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenPlaylist(playlist) }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag("library_imported_playlist_row_${playlist.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CarbonSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            if (coverUrl.isNotBlank()) {
                                OptimizedArtworkImage(
                                    artworkUrl = coverUrl,
                                    contentDescription = playlist.title,
                                    targetSizeDp = 54.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.LibraryMusic,
                                    contentDescription = null,
                                    tint = ElectricMint,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                PlatformBadgePill(
                                    platform = playlist.sourcePlatform
                                )
                                Text(
                                    text = playlist.title,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = AlabasterWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            val trackWord = if (playlist.trackCount == 1) "track" else "tracks"
                            Text(
                                text = "${playlist.sourcePlatform.ifBlank { "Echoic" }} • ${playlist.trackCount} $trackWord",
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedSlate,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val isRowSyncing = syncingPlaylistIds.contains(playlist.id)
                        var showPlaylistMenu by remember { mutableStateOf(false) }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isRowSyncing) {
                                CircularProgressIndicator(
                                    color = CyberCyan,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier
                                        .padding(end = 4.dp)
                                        .size(16.dp)
                                )
                            }

                            SoftTonalCircleIconButton(
                                icon = Icons.Filled.PlayArrow,
                                contentDescription = "Play ${playlist.title}",
                                onClick = { onPlayPlaylist(playlist) },
                                size = 38.dp,
                                iconSize = 19.dp,
                                isActive = false,
                                inactiveTint = ThemeOnPrimary,
                                containerColor = ElectricMint
                            )

                            Box {
                                SoftTonalCircleIconButton(
                                    icon = Icons.Outlined.MoreVert,
                                    contentDescription = "More options for ${playlist.title}",
                                    onClick = { showPlaylistMenu = true },
                                    size = 38.dp,
                                    iconSize = 19.dp,
                                    isActive = isPinned,
                                    activeTint = ElectricMint,
                                    inactiveTint = MutedSlate,
                                    containerColor = Color.Transparent,
                                    modifier = Modifier.testTag("library_more_playlist_button_${playlist.id}")
                                )

                                DropdownMenu(
                                    expanded = showPlaylistMenu,
                                    onDismissRequest = { showPlaylistMenu = false },
                                    containerColor = CarbonElevated
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (isPinned) "Unpin from Quick Access" else "Pin to Quick Access",
                                                color = AlabasterWhite
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                                contentDescription = null,
                                                tint = if (isPinned) ElectricMint else MutedSlate
                                            )
                                        },
                                        onClick = {
                                            showPlaylistMenu = false
                                            onTogglePinPlaylist(playlist)
                                        },
                                        modifier = Modifier.testTag("library_pin_playlist_button_${playlist.id}")
                                    )

                                    if (!playlist.id.startsWith("custom_")) {
                                        DropdownMenuItem(
                                            text = { Text("Sync playlist", color = AlabasterWhite) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Outlined.Refresh,
                                                    contentDescription = null,
                                                    tint = CyberCyan
                                                )
                                            },
                                            onClick = {
                                                showPlaylistMenu = false
                                                onSyncPlaylist(playlist)
                                            },
                                            modifier = Modifier.testTag("library_sync_playlist_button_${playlist.id}")
                                        )
                                    }

                                    DropdownMenuItem(
                                        text = { Text("Remove playlist", color = SunsetCoral) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = null,
                                                tint = SunsetCoral
                                            )
                                        },
                                        onClick = {
                                            showPlaylistMenu = false
                                            onRemoveImportedPlaylist(playlist.id)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 8. Liked Songs Section
        if (selectedFilter == LibraryFilterCategory.ALL || selectedFilter == LibraryFilterCategory.LIKED) {
            item(key = "library_liked_section_header", contentType = "section_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = SunsetCoral,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Liked Songs",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.ExtraBold
                            ),
                            color = AlabasterWhite
                        )
                    }

                    val favTrackUnit = if (favoriteSongs.size == 1) "track" else "tracks"
                    Text(
                        text = "${favoriteSongs.size} $favTrackUnit",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        color = SunsetCoral
                    )
                }
            }

            if (favoriteSongs.isEmpty()) {
                item(key = "library_empty_favorites", contentType = "empty_state") {
                    LibraryEmptyStateCard(
                        icon = Icons.Outlined.FavoriteBorder,
                        accentColor = SunsetCoral,
                        title = "No Liked Songs Yet",
                        subtitle = "Tap the heart icon on any track to keep your favorites right here.",
                        primaryActionLabel = "Discover Songs",
                        onPrimaryAction = onDiscoverMusicClick,
                        testTag = "library_empty_favorites_card"
                    )
                }
            } else {
                val allLikedDownloaded = favoriteSongs.isNotEmpty() &&
                    favoriteSongs.all { downloadedSongIds.contains(it.id) }
                val isLikedBatchDownloading = batchDownloadProgress?.isActive == true &&
                    batchDownloadProgress.collectionTitle == "Liked Songs"

                item(key = "library_liked_quick_actions", contentType = "liked_actions_row") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = ElectricMint,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        sortedFavoriteSongs.firstOrNull()?.let { first ->
                                            onPlaySong(first, sortedFavoriteSongs)
                                        }
                                    }
                                    .testTag("library_liked_play_all_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = ThemeOnPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Play All",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                        color = ThemeOnPrimary
                                    )
                                }
                            }

                            Surface(
                                color = CarbonSurface,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        val shuffled = sortedFavoriteSongs.shuffled()
                                        shuffled.firstOrNull()?.let { first ->
                                            onPlaySong(first, shuffled)
                                        }
                                    }
                                    .testTag("library_liked_shuffle_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Shuffle,
                                        contentDescription = null,
                                        tint = ElectricMint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Shuffle",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = AlabasterWhite
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.weight(1f))

                            if (isLikedBatchDownloading) {
                                Surface(
                                    color = CyberCyan.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.testTag("library_liked_download_all_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = CyberCyan,
                                            strokeWidth = 1.8.dp,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "${batchDownloadProgress?.completedCount ?: 0}/${batchDownloadProgress?.totalCount ?: favoriteSongs.size}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = CyberCyan
                                        )
                                    }
                                }
                            } else {
                                SoftTonalCircleIconButton(
                                    icon = if (allLikedDownloaded) Icons.Filled.DownloadDone else Icons.Outlined.Download,
                                    contentDescription = if (allLikedDownloaded) "All liked songs downloaded" else "Download all liked songs",
                                    onClick = onDownloadAllLiked,
                                    size = 38.dp,
                                    iconSize = 18.dp,
                                    isActive = allLikedDownloaded,
                                    activeTint = CyberCyan,
                                    inactiveTint = AlabasterWhite,
                                    containerColor = CarbonSurface,
                                    modifier = Modifier.testTag("library_liked_download_all_button")
                                )
                            }
                        }

                        if (favoriteSongs.size > 1) {
                            TrackSortOrderChipsRow(
                                selectedSortOrder = likedSortOrder,
                                onSelectSortOrder = { likedSortOrder = it }
                            )
                        }
                    }
                }

                itemsIndexed(
                    items = sortedFavoriteSongs,
                    key = { _, song -> "lib_fav_${song.id}" },
                    contentType = { _, _ -> "song_track_row" }
                ) { _, song ->
                    val isCurrentTrack = currentTrackId == song.id
                    SongTrackRowCard(
                        song = song,
                        isCurrentTrack = isCurrentTrack,
                        isPlaying = isCurrentTrack && isPlaying,
                        isResolving = isCurrentTrack && isResolvingStream,
                        isDownloaded = downloadedSongIds.contains(song.id),
                        isDownloading = downloadingSongIds.contains(song.id),
                        isContainerless = true,
                        onPlayClick = { onPlaySong(song, sortedFavoriteSongs) },
                        onAddToQueueClick = { onAddToQueue(song) },
                        onToggleFavoriteClick = { onToggleFavorite(song) },
                        onToggleDownloadClick = { onToggleDownload(song) },
                        onAddToPlaylistClick = { onAddToPlaylist(song) },
                        onOpenArtistClick = { onOpenArtist(song.artist) }
                    )
                }
            }
        }
        }

        if (showImportSheet || isImportingPlaylist) {
            ImportPlaylistBottomSheet(
                playlistLinkInput = playlistLinkInput,
                onPlaylistLinkChange = { playlistLinkInput = it },
                isImporting = isImportingPlaylist,
                onPasteFromClipboard = {
                    val clipText = clipboardManager.getText()?.text?.trim().orEmpty()
                    if (clipText.isNotBlank()) {
                        playlistLinkInput = clipText
                    }
                },
                onImport = {
                    if (playlistLinkInput.isNotBlank() && !isImportingPlaylist) {
                        onImportPlaylistUrl(playlistLinkInput) {
                            playlistLinkInput = ""
                            showImportSheet = false
                        }
                    }
                },
                onDismiss = {
                    if (!isImportingPlaylist) {
                        showImportSheet = false
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportPlaylistBottomSheet(
    playlistLinkInput: String,
    onPlaylistLinkChange: (String) -> Unit,
    isImporting: Boolean,
    onPasteFromClipboard: () -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit
) {
    val supportedPlatforms = remember {
        listOf("Apple Music", "Spotify", "SoundCloud", "YouTube Music", "Amazon Music", "JioSaavn", "Deezer")
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CarbonSurface,
        contentColor = AlabasterWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("library_import_playlist_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Import Playlist",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = AlabasterWhite
                )
                Text(
                    text = "Paste a public playlist link from any supported app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedSlate
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                supportedPlatforms.forEach { platform ->
                    PlatformBadgePill(platform = platform)
                }
            }

            OutlinedTextField(
                value = playlistLinkInput,
                onValueChange = onPlaylistLinkChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_playlist_link_input"),
                placeholder = {
                    Text(
                        text = "https://open.spotify.com/playlist/...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedSlate.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = CarbonElevated,
                    unfocusedContainerColor = CarbonElevated,
                    focusedBorderColor = ElectricMint,
                    unfocusedBorderColor = SubtleBorder,
                    focusedTextColor = AlabasterWhite,
                    unfocusedTextColor = AlabasterWhite,
                    cursorColor = ElectricMint
                ),
                trailingIcon = {
                    if (playlistLinkInput.isNotBlank()) {
                        SoftTonalCircleIconButton(
                            icon = Icons.Outlined.Clear,
                            contentDescription = "Clear link",
                            onClick = { onPlaylistLinkChange("") },
                            size = 32.dp,
                            iconSize = 16.dp,
                            containerColor = Color.Transparent
                        )
                    } else {
                        SoftTonalCircleIconButton(
                            icon = Icons.Outlined.ContentPaste,
                            contentDescription = "Paste link from clipboard",
                            onClick = onPasteFromClipboard,
                            size = 34.dp,
                            iconSize = 17.dp,
                            inactiveTint = ElectricMint,
                            containerColor = CarbonElevated,
                            modifier = Modifier.testTag("library_paste_link_button")
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onImport() })
            )

            Button(
                onClick = onImport,
                enabled = playlistLinkInput.isNotBlank() && !isImporting,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricMint,
                    contentColor = ThemeOnPrimary,
                    disabledContainerColor = CarbonElevated,
                    disabledContentColor = MutedSlate
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("library_import_playlist_button")
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        color = ThemeOnPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Importing Playlist...",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.PlaylistAdd,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Import to Library",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

private fun resolvePlaylistCoverUrl(playlist: PlaylistItem): String {
    if (playlist.artworkUrl.isNotBlank()) return playlist.artworkUrl
    return playlist.preloadedTracks.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl.orEmpty()
}

@Composable
private fun PinnedLikedSongsHeroTile(
    trackCount: Int,
    onOpenLiked: () -> Unit,
    onPlayLiked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val trackUnit = if (trackCount == 1) "track" else "tracks"
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.75.dp, SunsetCoral.copy(alpha = 0.42f)),
        modifier = modifier
            .height(68.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenLiked)
            .testTag("library_pinned_liked_tile")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            SunsetCoral.copy(alpha = 0.16f),
                            NeonViolet.copy(alpha = 0.10f),
                            CarbonSurface
                        )
                    )
                )
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(SunsetCoral, NeonViolet)
                        )
                    )
                    .clickable(enabled = trackCount > 0, onClick = onPlayLiked)
                    .testTag("library_pinned_liked_play_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = null,
                    tint = AlabasterWhite,
                    modifier = Modifier.size(21.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Liked Songs",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = AlabasterWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$trackCount $trackUnit",
                    style = MaterialTheme.typography.labelSmall,
                    color = SunsetCoral,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PinnedPlaylistShowcaseTile(
    playlist: PlaylistItem,
    isExplicitlyPinned: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coverUrl = resolvePlaylistCoverUrl(playlist)
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (isExplicitlyPinned) 0.85.dp else 0.6.dp,
            color = if (isExplicitlyPinned) ElectricMint.copy(alpha = 0.45f) else SubtleBorder.copy(alpha = 0.65f)
        ),
        modifier = modifier
            .height(68.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
            .testTag("library_pinned_tile_${playlist.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CarbonElevated)
                    .clickable(onClick = onPlay)
                    .testTag("library_pinned_tile_play_${playlist.id}"),
                contentAlignment = Alignment.Center
            ) {
                if (coverUrl.isNotBlank()) {
                    OptimizedArtworkImage(
                        artworkUrl = coverUrl,
                        contentDescription = playlist.title,
                        targetSizeDp = 46.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.LibraryMusic,
                        contentDescription = null,
                        tint = ElectricMint,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(ElectricMint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Play ${playlist.title}",
                        tint = ThemeOnPrimary,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = playlist.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = AlabasterWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${playlist.trackCount} songs",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isExplicitlyPinned) ElectricMint else MutedSlate,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PinnedCreatePlaylistTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.75.dp, SubtleBorder),
        modifier = modifier
            .height(68.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("library_pinned_create_tile")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ElectricMint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    tint = ElectricMint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Create Playlist",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = AlabasterWhite,
                    maxLines = 1
                )
                Text(
                    text = "Pin favorites here",
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedSlate,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun LibraryEmptyStateCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    title: String,
    subtitle: String,
    primaryActionLabel: String? = null,
    primaryActionIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Outlined.Search,
    onPrimaryAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    testTag: String
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(0.75.dp, SubtleBorder.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(23.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.ExtraBold
                ),
                color = AlabasterWhite,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MutedSlate,
                textAlign = TextAlign.Center
            )
            if (primaryActionLabel != null && onPrimaryAction != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Surface(
                        color = accentColor,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onPrimaryAction)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = primaryActionIcon,
                                contentDescription = null,
                                tint = ThemeOnPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = primaryActionLabel,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                color = ThemeOnPrimary
                            )
                        }
                    }

                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        Surface(
                            color = CarbonElevated,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.75.dp, SubtleBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = onSecondaryAction)
                        ) {
                            Text(
                                text = secondaryActionLabel,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = AlabasterWhite,
                                modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
