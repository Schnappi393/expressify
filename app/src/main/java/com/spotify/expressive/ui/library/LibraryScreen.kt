@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.spotify.expressive.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spotify.expressive.ui.components.ErrorBanner
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.data.repository.sanitizePlaylistDescription
import com.spotify.expressive.data.settings.LibraryFolder
import com.spotify.expressive.data.settings.LibrarySectionType
import com.spotify.expressive.data.settings.LibraryViewMode
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.ProfileType
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.components.AlphabetFastScroller
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.EpisodeDetailSheet
import com.spotify.expressive.ui.components.ExpressiveDropdownMenu
import com.spotify.expressive.ui.components.ExpressiveMenuItem
import com.spotify.expressive.ui.components.ExpressivePlayShuffleSplitButton
import com.spotify.expressive.ui.components.ExpressivePullToRefreshBox
import com.spotify.expressive.ui.components.LibraryScreenSkeleton
import com.spotify.expressive.ui.components.LikedSongsCoverArtwork
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import java.util.Locale

private val UnifiedLibraryCoverShape = RoundedCornerShape(12.dp)

/**
 * LibraryScreen ("Bibliothek"):
 * - Aufgeräumter Header ohne doppelte Refresh-/Settings-Buttons (stattdessen natives Pull-to-Refresh)
 * - Frei anpassbare Sektions-Reihenfolge (dauerhaft in DataStore gespeichert)
 * - Einheitliche Cover-Form (`RoundedCornerShape(12.dp)`) für alle Playlisten, Alben & Podcasts;
 *   nur Künstler-/Profilbilder sind rund (`CircleShape`)
 * - Sortieroption "Zuletzt gehört" für Playlisten
 */
@Composable
fun LibraryScreen(
    uiState: LibraryUiState,
    bottomContentPadding: Dp,
    onOpenLikedSongs: () -> Unit,
    onPlayLikedSongs: (List<Track>, Boolean) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onPlayPlaylist: (Playlist) -> Unit,
    onOpenProfile: (FollowedProfile) -> Unit,
    onSortOptionChange: (LibraryPlaylistSortOption) -> Unit,
    onRefresh: () -> Unit,
    onMoveSection: (Int, Int) -> Unit = { _, _ -> },
    onResetSectionOrder: () -> Unit = {},
    onOpenSavedEpisodes: () -> Unit = {},
    onSelectFilterTab: (LibraryFilterTab) -> Unit = {},
    onOpenPodcastShow: (PodcastShow) -> Unit = {},
    onPlayEpisode: (PodcastEpisode) -> Unit = {},
    onSeekToMs: (Long) -> Unit = {},
    onToggleSaveEpisode: (PodcastEpisode) -> Unit = {},
    onCreatePlaylist: (name: String, description: String, isPublic: Boolean, onDone: () -> Unit) -> Unit = { _, _, _, _ -> },
    onClearCreatePlaylistError: () -> Unit = {},
    onReAuthenticate: (() -> Unit)? = null,
    onImportPlaylist: (() -> Unit)? = null,
    onToggleViewMode: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onTogglePinPlaylist: (String) -> Unit = {},
    onOpenFolder: (String?) -> Unit = {},
    onCreateFolder: (String, List<String>) -> Unit = { _, _ -> },
    onRenameFolder: (String, String) -> Unit = { _, _ -> },
    onDeleteFolder: (String) -> Unit = {},
    onAssignPlaylistToFolder: (playlistId: String, folderId: String?) -> Unit = { _, _ -> },
    onTogglePlaylistInFolder: (folderId: String, playlistId: String) -> Unit = { _, _ -> },
    onOpenAlbum: (Album) -> Unit = {},
    onPlayAlbum: (Album) -> Unit = {},
    folderPlayback: FolderPlaybackUiState = FolderPlaybackUiState(),
    onPlayFolder: (folder: LibraryFolder, playlists: List<Playlist>, shuffle: Boolean) -> Unit = { _, _, _ -> },
    onAddToHomeScreen: ((Playlist) -> Unit)? = null,
    selectedDetailId: String? = null,
    gridColumns: Int = 2,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val strings = LocalAppStrings.current
    val texts = strings.playlistTexts
    val listState = rememberLazyListState()
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showCustomizeOrderSheet by remember { mutableStateOf(false) }
    var showCreatePlaylistSheet by remember { mutableStateOf(false) }
    var selectedEpisodeForSheet by remember { mutableStateOf<PodcastEpisode?>(null) }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var actionPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var folderAssignPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var pendingFolderForPlaylistId by remember { mutableStateOf<String?>(null) }
    var folderToRename by remember { mutableStateOf<LibraryFolder?>(null) }
    var folderToDelete by remember { mutableStateOf<LibraryFolder?>(null) }
    var folderToManage by remember { mutableStateOf<LibraryFolder?>(null) }

    if (uiState.isLoading && uiState.playlists.isEmpty() && uiState.likedSongsPreview.isEmpty()) {
        LibraryScreenSkeleton(
            bottomContentPadding = bottomContentPadding,
            modifier = modifier,
        )
        return
    }

    val activeFolder = remember(uiState.folders, uiState.activeFolderId) {
        uiState.activeFolderId?.let { id -> uiState.folders.firstOrNull { it.id == id } }
    }
    BackHandler(enabled = activeFolder != null) {
        onOpenFolder(null)
    }

    val organized = remember(
        uiState.originalPlaylists,
        uiState.sortOption,
        uiState.pinnedPlaylistIds,
        uiState.folders,
        uiState.activeFolderId,
        uiState.searchQuery,
    ) {
        LibraryOrganizationHelper.organizePlaylists(
            allPlaylists = uiState.originalPlaylists,
            sortOption = uiState.sortOption,
            lastPlayedTimestamps = emptyMap(),
            pinnedIds = uiState.pinnedPlaylistIds,
            folders = uiState.folders,
            activeFolderId = uiState.activeFolderId,
            query = uiState.searchQuery,
        )
    }

    // Bei RECENTLY_PLAYED Reihenfolge aus uiState.playlists beibehalten
    val orderedPlaylistsFromState = remember(
        uiState.playlists,
        uiState.sortOption,
        uiState.pinnedPlaylistIds,
        uiState.folders,
        uiState.activeFolderId,
        uiState.searchQuery,
    ) {
        val allowedIds = organized.orderedPlaylists.map { it.id }.toSet()
        val pinnedIndexMap = uiState.pinnedPlaylistIds.withIndex().associate { it.value to it.index }
        val filtered = uiState.playlists.filter { it.id in allowedIds }
        val (pinned, regular) = filtered.partition { it.id in pinnedIndexMap }
        pinned.sortedBy { pinnedIndexMap[it.id] ?: Int.MAX_VALUE } to regular
    }
    val playFolder: (LibraryFolder, Boolean) -> Unit = { folder, shuffle ->
        val members = LibraryOrganizationHelper.folderPlaylists(folder, uiState.playlists, uiState.pinnedPlaylistIds)
        onPlayFolder(folder, members, shuffle)
    }
    val pinnedPlaylists = orderedPlaylistsFromState.first
    val regularPlaylists = orderedPlaylistsFromState.second
    val allDisplayedPlaylists = pinnedPlaylists + regularPlaylists
    val pinnedSet = remember(uiState.pinnedPlaylistIds) { uiState.pinnedPlaylistIds.toSet() }
    val normalizedQuery = remember(uiState.searchQuery) { uiState.searchQuery.trim().lowercase(Locale.ROOT) }
    val filteredFollows = remember(uiState.followedProfiles, normalizedQuery) {
        if (normalizedQuery.isEmpty()) uiState.followedProfiles
        else uiState.followedProfiles.filter { it.name.lowercase(Locale.ROOT).contains(normalizedQuery) }
    }
    val filteredAlbums = remember(uiState.savedAlbums, normalizedQuery) {
        if (normalizedQuery.isEmpty()) uiState.savedAlbums
        else uiState.savedAlbums.filter {
            it.name.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                it.artistLine.lowercase(Locale.ROOT).contains(normalizedQuery)
        }
    }
    val filteredShows = remember(uiState.followedShows, normalizedQuery) {
        if (normalizedQuery.isEmpty()) uiState.followedShows
        else uiState.followedShows.filter {
            it.name.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                it.publisher.lowercase(Locale.ROOT).contains(normalizedQuery)
        }
    }
    val filteredEpisodes = remember(uiState.savedEpisodes, normalizedQuery) {
        if (normalizedQuery.isEmpty()) uiState.savedEpisodes
        else uiState.savedEpisodes.filter {
            it.name.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                it.showName.orEmpty().lowercase(Locale.ROOT).contains(normalizedQuery)
        }
    }

    val safeColumns = gridColumns.coerceIn(2, 4)
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val showMusic = uiState.selectedTab == LibraryFilterTab.ALL || uiState.selectedTab == LibraryFilterTab.MUSIC
    val showPodcasts = uiState.selectedTab == LibraryFilterTab.ALL || uiState.selectedTab == LibraryFilterTab.PODCASTS
    val isListScrollable by remember(listState) {
        derivedStateOf { listState.canScrollForward || listState.canScrollBackward }
    }
    val showFastScroller = showMusic && allDisplayedPlaylists.isNotEmpty() && activeFolder == null && isListScrollable
    val estimatedPlaylistOffset = remember(isSearchExpanded, uiState.errorMessage, uiState.sectionOrder, showMusic, showPodcasts, uiState.likedSongsTotal, uiState.savedEpisodesTotal, filteredAlbums.size, filteredFollows.size, filteredShows.size, organized.visibleFolders.size) {
        var idx = 2 + (if (isSearchExpanded) 1 else 0) + (if (uiState.errorMessage != null) 1 else 0) // Header + Chips (+ Suche, Fehler)
        for (section in uiState.sectionOrder) {
            if (section == LibrarySectionType.PLAYLISTS) break
            when (section) {
                LibrarySectionType.LIKED_AND_EPISODES -> {
                    if (showMusic) idx += 1
                    if (showPodcasts && (uiState.savedEpisodesTotal > 0 || uiState.savedEpisodes.isNotEmpty())) idx += 1
                }
                LibrarySectionType.ALBUMS -> if (showMusic && filteredAlbums.isNotEmpty()) idx += 1
                LibrarySectionType.FOLLOWS -> if (showMusic && filteredFollows.isNotEmpty()) idx += 1
                LibrarySectionType.PODCASTS -> {
                    if (showPodcasts && filteredShows.isNotEmpty()) idx += 1 + filteredShows.size
                }
                LibrarySectionType.PLAYLISTS -> Unit
            }
        }
        idx + 1 + (if (organized.visibleFolders.isNotEmpty()) organized.visibleFolders.size.coerceAtMost(4) else 0)
    }

    Box(modifier = modifier.fillMaxSize()) {
    ExpressivePullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = if (showFastScroller) 34.dp else 20.dp,
                top = statusBarTopPadding + 14.dp,
                bottom = bottomContentPadding + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "library_header", contentType = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.libraryTitle,
                            style = MaterialTheme.typography.displaySmallEmphasized,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = strings.librarySubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                isSearchExpanded = !isSearchExpanded
                                if (!isSearchExpanded) onSearchQueryChange("")
                            },
                            shapes = IconButtonDefaults.shapes(
                                shape = if (isSearchExpanded) RoundedCornerShape(14.dp) else CircleShape,
                                pressedShape = RoundedCornerShape(12.dp),
                            ),
                            colors = if (isSearchExpanded) {
                                IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                IconButtonDefaults.filledTonalIconButtonColors()
                            },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                imageVector = if (isSearchExpanded) Icons.Filled.Clear else Icons.Filled.Search,
                                contentDescription = if (isSearchExpanded) texts.closeSearch else texts.searchLibrary,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        FilledTonalIconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                onClearCreatePlaylistError()
                                showCreatePlaylistSheet = true
                            },
                            shapes = IconButtonDefaults.shapes(
                                shape = CircleShape,
                                pressedShape = RoundedCornerShape(12.dp),
                            ),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = texts.createNewPlaylist,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }

            uiState.errorMessage?.let { message ->
                item(key = "library_error", contentType = "error") {
                    ErrorBanner(message = message, onRetry = onRefresh)
                }
            }

            if (isSearchExpanded) {
                item(key = "library_quick_search", contentType = "search") {
                    val focusRequester = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = uiState.searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text(strings.searchLibraryPlaceholder) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            },
                            trailingIcon = {
                                if (uiState.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(imageVector = Icons.Filled.Clear, contentDescription = texts.clearSearch)
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(22.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = Color.Transparent,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                        )
                        if (normalizedQuery.isNotEmpty()) {
                            val totalHits = allDisplayedPlaylists.size + organized.visibleFolders.size + filteredAlbums.size + filteredFollows.size + filteredShows.size
                            Text(
                                text = strings.libraryHits(totalHits),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            }

            // Filter-Chips: Alle, Musik, Podcasts + dezenter "Ansicht anpassen"-Chip
            item(key = "library_filter_chips", contentType = "filter_chips") {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    itemsIndexed(
                        items = LibraryFilterTab.entries,
                        key = { _, tab -> tab.name },
                    ) { _, tab ->
                        val selected = tab == uiState.selectedTab
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                onSelectFilterTab(tab)
                            },
                            label = { Text(strings.libraryFilterLabel(tab)) },
                            shape = RoundedCornerShape(14.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }

                    item(key = "customize_layout_chip") {
                        FilterChip(
                            selected = showCustomizeOrderSheet,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                showCustomizeOrderSheet = true
                            },
                            label = { Text(strings.view) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Tune,
                                    contentDescription = strings.customizeView,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                        )
                    }
                }
            }

            // Sektionen in der vom Nutzer gespeicherten Reihenfolge rendern
            uiState.sectionOrder.forEach { section ->
                when (section) {
                    LibrarySectionType.LIKED_AND_EPISODES -> {
                        if (showMusic) {
                            item(key = "liked_songs_hero", contentType = "hero_card") {
                                LikedSongsHeroCard(
                                    totalSongs = uiState.likedSongsTotal.takeIf { it > 0 } ?: uiState.likedSongsPreview.size,
                                    previewTracks = uiState.likedSongsPreview,
                                    onOpen = onOpenLikedSongs,
                                    onPlay = {
                                        if (uiState.likedSongsPreview.isNotEmpty()) {
                                            onPlayLikedSongs(uiState.likedSongsPreview, false)
                                        } else {
                                            onOpenLikedSongs()
                                        }
                                    },
                                    onShuffle = {
                                        if (uiState.likedSongsPreview.isNotEmpty()) {
                                            onPlayLikedSongs(uiState.likedSongsPreview, true)
                                        } else {
                                            onOpenLikedSongs()
                                        }
                                    },
                                )
                            }
                        }

                        if (showPodcasts && (uiState.savedEpisodesTotal > 0 || uiState.savedEpisodes.isNotEmpty())) {
                            item(key = "saved_episodes_hero", contentType = "hero_card") {
                                SavedEpisodesHeroCard(
                                    totalEpisodes = uiState.savedEpisodesTotal.takeIf { it > 0 } ?: uiState.savedEpisodes.size,
                                    previewEpisodes = uiState.savedEpisodes,
                                    onOpen = onOpenSavedEpisodes,
                                    onPlay = {
                                        val first = uiState.savedEpisodes.firstOrNull()
                                        if (first != null) {
                                            onPlayEpisode(first)
                                        } else {
                                            onOpenSavedEpisodes()
                                        }
                                    },
                                )
                            }
                        }
                    }

                    LibrarySectionType.ALBUMS -> {
                        if (showMusic && filteredAlbums.isNotEmpty()) {
                            item(key = "albums_section", contentType = "albums_section") {
                                Spacer(Modifier.height(4.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Column {
                                        Text(
                                            text = "${strings.featureTexts.yourAlbums} (${filteredAlbums.size})",
                                            style = MaterialTheme.typography.titleLargeEmphasized,
                                            color = MaterialTheme.colorScheme.onBackground,
                                        )
                                        Text(
                                            text = strings.featureTexts.latestSavedFirst,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        items(
                                            items = filteredAlbums,
                                            key = { it.id },
                                            contentType = { "album_card" },
                                        ) { album ->
                                            ProfileAlbumCard(
                                                album = album,
                                                onOpen = { onOpenAlbum(album) },
                                                onPlay = { onPlayAlbum(album) },
                                                subtitle = album.artistLine,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LibrarySectionType.FOLLOWS -> {
                        if (showMusic && filteredFollows.isNotEmpty()) {
                            item(key = "follows_section", contentType = "follows_section") {
                                Spacer(Modifier.height(4.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Column {
                                        Text(
                                            text = strings.followsCount(filteredFollows.size),
                                            style = MaterialTheme.typography.titleLargeEmphasized,
                                            color = MaterialTheme.colorScheme.onBackground,
                                        )
                                        Text(
                                            text = strings.followsSubtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        itemsIndexed(
                                            items = filteredFollows,
                                            key = { _, profile -> "${profile.type}_${profile.id}" },
                                            contentType = { _, _ -> "profile_card" },
                                        ) { _, profile ->
                                            FollowedProfileCard(
                                                profile = profile,
                                                onClick = { onOpenProfile(profile) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LibrarySectionType.PODCASTS -> {
                        if (showPodcasts && filteredShows.isNotEmpty()) {
                            item(key = "shows_header", contentType = "section_header") {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = strings.podcastsCount(filteredShows.size),
                                    style = MaterialTheme.typography.titleLargeEmphasized,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                            }

                            itemsIndexed(
                                items = filteredShows,
                                key = { index, show -> if (show.id.isNotBlank()) "lib_show_${show.id}_$index" else "lib_show_$index" },
                                contentType = { _, _ -> "show_row" },
                            ) { _, show ->
                                ShowRowItem(
                                    show = show,
                                    onClick = { onOpenPodcastShow(show) },
                                )
                            }
                        }

                        if (uiState.selectedTab == LibraryFilterTab.PODCASTS && filteredEpisodes.isNotEmpty()) {
                            item(key = "saved_episodes_list_header", contentType = "section_header") {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = strings.savedEpisodesHeaderCount(filteredEpisodes.size),
                                    style = MaterialTheme.typography.titleLargeEmphasized,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                            }

                            itemsIndexed(
                                items = filteredEpisodes,
                                key = { index, episode -> if (episode.id.isNotBlank()) "lib_ep_${episode.id}_$index" else "lib_ep_$index" },
                                contentType = { _, _ -> "saved_episode_row" },
                            ) { _, episode ->
                                SavedEpisodeRowItem(
                                    episode = episode,
                                    onPlay = { onPlayEpisode(episode) },
                                    onClick = { selectedEpisodeForSheet = episode },
                                )
                            }
                        }

                        if (uiState.selectedTab == LibraryFilterTab.PODCASTS && uiState.followedShows.isEmpty() && uiState.savedEpisodes.isEmpty()) {
                            item(key = "podcasts_empty_library", contentType = "empty_state") {
                                LibraryPodcastsEmptyCard(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                )
                            }
                        }
                    }

                    LibrarySectionType.PLAYLISTS -> {
                        if (showMusic) {
                            item(key = "playlists_header", contentType = "playlists_header") {
                                Spacer(Modifier.height(4.dp))
                                // Passt beides nicht nebeneinander, rutschen die Knöpfe unter den Titel statt ihn abzuschneiden
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (activeFolder != null) {
                                            IconButton(
                                                onClick = {
                                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                    onOpenFolder(null)
                                                },
                                                modifier = Modifier.size(36.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                                    contentDescription = texts.backToLibrary,
                                                )
                                            }
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        Text(
                                            text = if (activeFolder != null) {
                                                "${activeFolder.name} (${allDisplayedPlaylists.size})"
                                            } else {
                                                strings.playlistsCount(allDisplayedPlaylists.size)
                                            },
                                            style = MaterialTheme.typography.titleLargeEmphasized,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (activeFolder == null) {
                                            IconButton(
                                                onClick = {
                                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                    pendingFolderForPlaylistId = null
                                                    showCreateFolderDialog = true
                                                },
                                                modifier = Modifier.size(38.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.CreateNewFolder,
                                                    contentDescription = texts.createNewFolder,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }

                                        // Umschalter zwischen Raster und Liste
                                        IconButton(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                onToggleViewMode()
                                            },
                                            modifier = Modifier.size(38.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (uiState.viewMode == LibraryViewMode.LIST) {
                                                    Icons.Filled.GridView
                                                } else {
                                                    Icons.AutoMirrored.Filled.ViewList
                                                },
                                                contentDescription = if (uiState.viewMode == LibraryViewMode.LIST) {
                                                    texts.showGrid
                                                } else {
                                                    texts.showList
                                                },
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }

                                        if (allDisplayedPlaylists.size > 1) {
                                            Box {
                                                FilledTonalButton(
                                                    onClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                        sortMenuExpanded = true
                                                    },
                                                    shape = RoundedCornerShape(50),
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                                                        contentDescription = texts.sortPlaylists,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(
                                                        text = strings.sortLabel(uiState.sortOption),
                                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }

                                                ExpressiveDropdownMenu(
                                                    expanded = sortMenuExpanded,
                                                    onDismissRequest = { sortMenuExpanded = false },
                                                ) {
                                                    LibraryPlaylistSortOption.entries.forEach { option ->
                                                        val selected = option == uiState.sortOption
                                                        ExpressiveMenuItem(
                                                            text = strings.sortLabel(option),
                                                            selected = selected,
                                                            showTrailingCheck = true,
                                                            onClick = {
                                                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                                                sortMenuExpanded = false
                                                                onSortOptionChange(option)
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Aktiver Ordner-Kopf (Abspielen, Mischen, Playlists verwalten, Umbenennen, Löschen)
                            if (activeFolder != null) {
                                item(key = "active_folder_toolbar", contentType = "folder_toolbar") {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column {
                                            if (uiState.originalPlaylists.any { it.id in activeFolder.playlistIds }) {
                                                FolderPlayButtons(
                                                    folderId = activeFolder.id,
                                                    playback = folderPlayback,
                                                    onPlay = { shuffle -> playFolder(activeFolder, shuffle) },
                                                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp),
                                                )
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                FilledTonalButton(
                                                    onClick = { folderToManage = activeFolder },
                                                    shape = RoundedCornerShape(50),
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(strings.playlists, style = MaterialTheme.typography.labelMediumEmphasized)
                                                }
                                                IconButton(
                                                    onClick = { folderToRename = activeFolder },
                                                    modifier = Modifier.size(36.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Edit,
                                                        contentDescription = strings.renameFolder,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                                Spacer(Modifier.weight(1f))
                                                IconButton(
                                                    onClick = { folderToDelete = activeFolder },
                                                    modifier = Modifier.size(36.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Delete,
                                                        contentDescription = strings.deleteFolder,
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Lokale Ordner auf Hauptebene
                            if (organized.visibleFolders.isNotEmpty()) {
                                if (uiState.viewMode == LibraryViewMode.GRID) {
                                    val folderRows = organized.visibleFolders.chunked(safeColumns)
                                    itemsIndexed(
                                        items = folderRows,
                                        key = { rowIdx, _ -> "folder_grid_row_$rowIdx" },
                                        contentType = { _, _ -> "folder_grid_row" },
                                    ) { _, rowFolders ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            rowFolders.forEach { folder ->
                                                val memberPlaylists = remember(uiState.originalPlaylists, folder.playlistIds) {
                                                    uiState.originalPlaylists.filter { it.id in folder.playlistIds }
                                                }
                                                LibraryFolderGridCard(
                                                    folder = folder,
                                                    memberPlaylists = memberPlaylists,
                                                    playback = folderPlayback,
                                                    onPlay = { shuffle -> playFolder(folder, shuffle) },
                                                    onOpen = { onOpenFolder(folder.id) },
                                                    onRename = { folderToRename = folder },
                                                    onManage = { folderToManage = folder },
                                                    onDelete = { folderToDelete = folder },
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                            repeat(safeColumns - rowFolders.size) {
                                                Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                } else {
                                    itemsIndexed(
                                        items = organized.visibleFolders,
                                        key = { _, folder -> "folder_${folder.id}" },
                                        contentType = { _, _ -> "folder_row" },
                                    ) { _, folder ->
                                        val memberPlaylists = remember(uiState.originalPlaylists, folder.playlistIds) {
                                            uiState.originalPlaylists.filter { it.id in folder.playlistIds }
                                        }
                                        LibraryFolderRowCard(
                                            folder = folder,
                                            memberPlaylists = memberPlaylists,
                                            playback = folderPlayback,
                                            onPlay = { shuffle -> playFolder(folder, shuffle) },
                                            onOpen = { onOpenFolder(folder.id) },
                                            onRename = { folderToRename = folder },
                                            onManage = { folderToManage = folder },
                                            onDelete = { folderToDelete = folder },
                                        )
                                    }
                                }
                            }

                            // Angeheftete Playlists Label
                            if (pinnedPlaylists.isNotEmpty()) {
                                item(key = "pinned_playlists_label", contentType = "pinned_label") {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PushPin,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = strings.pinnedBadge,
                                            style = MaterialTheme.typography.labelMediumEmphasized,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }

                            // Playlists (Raster oder Liste)
                            if (uiState.viewMode == LibraryViewMode.GRID) {
                                val rows = allDisplayedPlaylists.chunked(safeColumns)
                                itemsIndexed(
                                    items = rows,
                                    key = { rowIdx, row -> "pl_grid_row_${rowIdx}_${row.firstOrNull()?.id.orEmpty()}" },
                                    contentType = { _, _ -> "playlist_grid_row" },
                                ) { _, rowPlaylists ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        rowPlaylists.forEach { playlist ->
                                            val folderBadge = if (normalizedQuery.isNotEmpty() && activeFolder == null) {
                                                organized.playlistFolderMap[playlist.id]?.name
                                            } else null
                                            LibraryPlaylistGridCard(
                                                playlist = playlist,
                                                isPinned = playlist.id in pinnedSet,
                                                isSelected = playlist.id == selectedDetailId,
                                                folderBadge = folderBadge,
                                                onOpen = { onOpenPlaylist(playlist) },
                                                onPlay = { onPlayPlaylist(playlist) },
                                                onOpenActions = { actionPlaylist = playlist },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        repeat(safeColumns - rowPlaylists.size) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            } else {
                                itemsIndexed(
                                    items = allDisplayedPlaylists,
                                    key = { _, playlist -> playlist.id },
                                    contentType = { _, _ -> "playlist_row" },
                                ) { _, playlist ->
                                    val folderBadge = if (normalizedQuery.isNotEmpty() && activeFolder == null) {
                                        organized.playlistFolderMap[playlist.id]?.name
                                    } else null
                                    LibraryPlaylistRowCard(
                                        playlist = playlist,
                                        isPinned = playlist.id in pinnedSet,
                                        isSelected = playlist.id == selectedDetailId,
                                        folderBadge = folderBadge,
                                        onOpen = { onOpenPlaylist(playlist) },
                                        onPlay = { onPlayPlaylist(playlist) },
                                        onOpenActions = { actionPlaylist = playlist },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFastScroller) {
        AlphabetFastScroller(
            listState = listState,
            itemLabels = emptyList(),
            indexOffset = estimatedPlaylistOffset,
            alphabetMode = false,
            totalItemCount = allDisplayedPlaylists.size,
            gridColumns = if (uiState.viewMode == LibraryViewMode.GRID) safeColumns else 1,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(
                    top = statusBarTopPadding + 112.dp,
                    bottom = bottomContentPadding + 4.dp,
                ),
        )
    }
    }

    actionPlaylist?.let { playlist ->
        LibraryPlaylistActionSheet(
            playlist = playlist,
            isPinned = playlist.id in pinnedSet,
            currentFolder = organized.playlistFolderMap[playlist.id],
            onPlay = { onPlayPlaylist(playlist) },
            onOpen = { onOpenPlaylist(playlist) },
            onTogglePin = { onTogglePinPlaylist(playlist.id) },
            onMoveToFolder = { folderAssignPlaylist = playlist },
            onAddToHomeScreen = onAddToHomeScreen?.let { add -> { add(playlist) } },
            onDismiss = { actionPlaylist = null },
        )
    }

    folderAssignPlaylist?.let { playlist ->
        AssignPlaylistToFolderSheet(
            playlist = playlist,
            folders = uiState.folders,
            currentFolderId = organized.playlistFolderMap[playlist.id]?.id,
            onSelectFolder = { targetFolderId ->
                onAssignPlaylistToFolder(playlist.id, targetFolderId)
            },
            onCreateNewFolder = {
                pendingFolderForPlaylistId = playlist.id
                showCreateFolderDialog = true
            },
            onDismiss = { folderAssignPlaylist = null },
        )
    }

    if (showCreateFolderDialog) {
        CreateOrRenameFolderDialog(
            title = strings.newPlaylistFolder,
            confirmLabel = strings.createLabel,
            onConfirm = { name ->
                val initial = pendingFolderForPlaylistId?.let { listOf(it) }.orEmpty()
                onCreateFolder(name, initial)
                pendingFolderForPlaylistId = null
                showCreateFolderDialog = false
            },
            onDismiss = {
                pendingFolderForPlaylistId = null
                showCreateFolderDialog = false
            },
        )
    }

    folderToRename?.let { folder ->
        CreateOrRenameFolderDialog(
            title = strings.renameFolder,
            initialName = folder.name,
            confirmLabel = strings.rename,
            onConfirm = { newName ->
                onRenameFolder(folder.id, newName)
                folderToRename = null
            },
            onDismiss = { folderToRename = null },
        )
    }

    folderToManage?.let { folder ->
        val freshFolder = uiState.folders.firstOrNull { it.id == folder.id } ?: folder
        ManageFolderPlaylistsSheet(
            folder = freshFolder,
            allPlaylists = uiState.originalPlaylists,
            onTogglePlaylist = { playlistId ->
                onTogglePlaylistInFolder(freshFolder.id, playlistId)
            },
            onDismiss = { folderToManage = null },
        )
    }

    folderToDelete?.let { folder ->
        AlertDialog(
            onDismissRequest = { folderToDelete = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(strings.deleteFolderTitle(folder.name)) },
            text = {
                Text(
                    text = strings.deleteFolderMessage,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteFolder(folder.id)
                        folderToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    shape = RoundedCornerShape(50),
                ) {
                    Text(strings.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { folderToDelete = null }) {
                    Text(strings.cancel)
                }
            },
        )
    }

    // "Ansicht anpassen"-BottomSheet zum freien Umsortieren der Bibliotheks-Sektionen
    if (showCustomizeOrderSheet) {
        val sheetState = rememberExpandedModalSheetState()
        ModalBottomSheet(
            properties = expressiveSheetProperties(),
            onDismissRequest = { showCustomizeOrderSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.customizeView,
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = strings.customizeViewSub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            onResetSectionOrder()
                        },
                    ) {
                        Text(strings.resetDefault)
                    }
                }

                Spacer(Modifier.height(4.dp))

                uiState.sectionOrder.forEachIndexed { index, sectionType ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(30.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = texts.sectionTitle(sectionType),
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = texts.sectionSubtitle(sectionType),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    onMoveSection(index, index - 1)
                                },
                                enabled = index > 0,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowUp,
                                    contentDescription = texts.moveUp,
                                )
                            }
                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    onMoveSection(index, index + 1)
                                },
                                enabled = index < uiState.sectionOrder.lastIndex,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = texts.moveDown,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePlaylistSheet) {
        CreatePlaylistBottomSheet(
            isSubmitting = uiState.isCreatingPlaylist,
            errorMessage = uiState.createPlaylistError,
            isPermissionError = uiState.isCreatePermissionError,
            onDismiss = {
                showCreatePlaylistSheet = false
                onClearCreatePlaylistError()
            },
            onCreate = { name, description, isPublic ->
                onCreatePlaylist(name, description, isPublic) {
                    showCreatePlaylistSheet = false
                }
            },
            onReAuthenticate = onReAuthenticate?.let { reAuth ->
                {
                    showCreatePlaylistSheet = false
                    onClearCreatePlaylistError()
                    reAuth()
                }
            },
            onImport = onImportPlaylist?.let { openImport ->
                {
                    showCreatePlaylistSheet = false
                    onClearCreatePlaylistError()
                    openImport()
                }
            },
        )
    }

    selectedEpisodeForSheet?.let { episode ->
        EpisodeDetailSheet(
            episode = episode,
            isSaved = true,
            onPlayEpisode = onPlayEpisode,
            onSeekToMs = onSeekToMs,
            onToggleSave = onToggleSaveEpisode,
            onOpenShow = { showId ->
                val show = uiState.followedShows.firstOrNull { it.id == showId }
                    ?: PodcastShow(
                        id = showId,
                        uri = "spotify:show:$showId",
                        name = episode.showName.orEmpty(),
                        publisher = "",
                        description = null,
                        htmlDescription = null,
                        imageUrl = episode.imageUrl,
                    )
                onOpenPodcastShow(show)
            },
            onDismiss = { selectedEpisodeForSheet = null },
        )
    }
}

@Composable
private fun LikedSongsHeroCard(
    totalSongs: Int,
    previewTracks: List<Track>,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val strings = LocalAppStrings.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onOpen()
            },
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        shadowElevation = 8.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                        ),
                    ),
                )
                .padding(22.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LikedSongsCoverArtwork(
                        shape = UnifiedLibraryCoverShape,
                        iconSize = 28.dp,
                        modifier = Modifier.size(56.dp),
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(
                            text = strings.songsBadge(totalSongs),
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }

                Column {
                    Text(
                        text = strings.likedSongs,
                        style = MaterialTheme.typography.headlineMediumEmphasized,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    val previewText = previewTracks.take(3).joinToString(" • ") { it.name }
                    Text(
                        text = previewText.ifBlank { strings.likedSongs },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                ExpressivePlayShuffleSplitButton(
                    onPlayClick = onPlay,
                    onShuffleClick = onShuffle,
                    playLabel = strings.playLikedSongs,
                )
            }
        }
    }
}

@Composable
private fun LibraryPlaylistRowCard(
    playlist: Playlist,
    isPinned: Boolean = false,
    isSelected: Boolean = false,
    folderBadge: String? = null,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onOpenActions: () -> Unit = {},
) {
    val texts = LocalAppStrings.current.playlistTexts
    val haptics = LocalHapticFeedback.current
    val cardShape = RoundedCornerShape(20.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .combinedClickable(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onOpen()
                },
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onOpenActions()
                },
            ),
        shape = cardShape,
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Einheitliche Cover-Form (RoundedCornerShape(12.dp)) und feste quadratische Größe für alle Playlisten
            ArtworkImage(
                imageUrl = playlist.imageUrl,
                contentDescription = playlist.name,
                shape = UnifiedLibraryCoverShape,
                modifier = Modifier.size(64.dp),
            )

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isPinned) {
                        Icon(
                            imageVector = Icons.Filled.PushPin,
                            contentDescription = texts.pinned,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append(LocalAppStrings.current.playlistTexts.songCount(playlist.trackCount))
                        if (!playlist.ownerName.isNullOrBlank()) {
                            append(" • ")
                            append(playlist.ownerName)
                        }
                        if (!folderBadge.isNullOrBlank()) {
                            append(" • ${LocalAppStrings.current.playlistTexts.inFolder.fill("name" to folderBadge)}")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val cleanDescription = remember(playlist.description) {
                    playlist.description.sanitizePlaylistDescription()
                }
                if (cleanDescription.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = cleanDescription,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.width(4.dp))

            IconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onOpenActions()
                },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = texts.options,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            FilledIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onPlay()
                },
                shapes = IconButtonDefaults.shapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(12.dp),
                ),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = texts.playPlaylist,
                )
            }
        }
    }
}

@Composable
private fun LibraryPlaylistGridCard(
    playlist: Playlist,
    isPinned: Boolean,
    isSelected: Boolean,
    folderBadge: String?,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onOpenActions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.playlistTexts
    val haptics = LocalHapticFeedback.current
    val cardShape = RoundedCornerShape(22.dp)

    Surface(
        modifier = modifier
            .clip(cardShape)
            .combinedClickable(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onOpen()
                },
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onOpenActions()
                },
            ),
        shape = cardShape,
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            ) {
                ArtworkImage(
                    imageUrl = playlist.imageUrl,
                    contentDescription = playlist.name,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxSize(),
                )
                if (isPinned) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(26.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.PushPin,
                                contentDescription = texts.pinned,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
                FilledIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onPlay()
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = texts.playAction,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onOpenActions()
                    },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = texts.options,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                text = buildString {
                    append(LocalAppStrings.current.playlistTexts.songCount(playlist.trackCount))
                    if (!folderBadge.isNullOrBlank()) append(" • $folderBadge")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FolderCoverCollage(
    memberPlaylists: List<Playlist>,
    modifier: Modifier = Modifier,
) {
    val covers = remember(memberPlaylists) { memberPlaylists.mapNotNull { it.imageUrl }.take(4) }
    Surface(
        shape = UnifiedLibraryCoverShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier,
    ) {
        if (covers.isEmpty()) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = Icons.Filled.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(28.dp),
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    ArtworkImage(
                        imageUrl = covers.getOrNull(0),
                        contentDescription = null,
                        shape = RoundedCornerShape(0.dp),
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                    ArtworkImage(
                        imageUrl = covers.getOrNull(1),
                        contentDescription = null,
                        shape = RoundedCornerShape(0.dp),
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                }
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    ArtworkImage(
                        imageUrl = covers.getOrNull(2),
                        contentDescription = null,
                        shape = RoundedCornerShape(0.dp),
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                    ArtworkImage(
                        imageUrl = covers.getOrNull(3),
                        contentDescription = null,
                        shape = RoundedCornerShape(0.dp),
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryFolderRowCard(
    folder: LibraryFolder,
    memberPlaylists: List<Playlist>,
    playback: FolderPlaybackUiState,
    onPlay: (shuffle: Boolean) -> Unit,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onManage: () -> Unit,
    onDelete: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onOpen()
        },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FolderCoverCollage(
                memberPlaylists = memberPlaylists,
                modifier = Modifier.size(60.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = LocalAppStrings.current.folderWithCount(memberPlaylists.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    FolderOptionsIcon(isLoading = playback.isLoading(folder.id), size = 24.dp)
                }
                ExpressiveDropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    if (memberPlaylists.isNotEmpty()) {
                        FolderPlayMenuItems(
                            folderId = folder.id,
                            playback = playback,
                            onPlay = { shuffle ->
                                menuExpanded = false
                                onPlay(shuffle)
                            },
                        )
                    }
                    ExpressiveMenuItem(
                        text = LocalAppStrings.current.managePlaylists,
                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        onClick = {
                            menuExpanded = false
                            onManage()
                        },
                    )
                    ExpressiveMenuItem(
                        text = LocalAppStrings.current.rename,
                        icon = Icons.Rounded.Edit,
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                    )
                    ExpressiveMenuItem(
                        text = LocalAppStrings.current.deleteFolder,
                        icon = Icons.Rounded.DeleteOutline,
                        destructive = true,
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryFolderGridCard(
    folder: LibraryFolder,
    memberPlaylists: List<Playlist>,
    playback: FolderPlaybackUiState,
    onPlay: (shuffle: Boolean) -> Unit,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onManage: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onOpen()
        },
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            FolderCoverCollage(
                memberPlaylists = memberPlaylists,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(28.dp),
                    ) {
                        FolderOptionsIcon(isLoading = playback.isLoading(folder.id), size = 16.dp)
                    }
                    ExpressiveDropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        if (memberPlaylists.isNotEmpty()) {
                            FolderPlayMenuItems(
                                folderId = folder.id,
                                playback = playback,
                                onPlay = { shuffle ->
                                    menuExpanded = false
                                    onPlay(shuffle)
                                },
                            )
                        }
                        ExpressiveMenuItem(
                            text = LocalAppStrings.current.managePlaylists,
                            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            onClick = {
                                menuExpanded = false
                                onManage()
                            },
                        )
                        ExpressiveMenuItem(
                            text = LocalAppStrings.current.rename,
                            icon = Icons.Rounded.Edit,
                            onClick = {
                                menuExpanded = false
                                onRename()
                            },
                        )
                        ExpressiveMenuItem(
                            text = LocalAppStrings.current.deleteFolder,
                            icon = Icons.Rounded.DeleteOutline,
                            destructive = true,
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                        )
                    }
                }
            }
            Text(
                text = LocalAppStrings.current.folderCompact(memberPlaylists.size),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FollowedProfileCard(
    profile: FollowedProfile,
    onClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current

    Surface(
        modifier = Modifier
            .width(136.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Nur Künstler-/Profilbilder sind rund (CircleShape)
            ArtworkImage(
                imageUrl = profile.imageUrl,
                contentDescription = profile.name,
                shape = CircleShape,
                modifier = Modifier.size(84.dp),
            )

            Spacer(Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (profile.type == ProfileType.ARTIST) {
                    Icon(
                        imageVector = Icons.Filled.Verified,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(2.dp))

            Text(
                text = profile.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SavedEpisodesHeroCard(
    totalEpisodes: Int,
    previewEpisodes: List<PodcastEpisode>,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.playlistTexts
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onOpen()
            },
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        shadowElevation = 8.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f),
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f),
                        ),
                    ),
                )
                .padding(22.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        modifier = Modifier.size(60.dp),
                        shape = UnifiedLibraryCoverShape,
                        color = MaterialTheme.colorScheme.secondary,
                        shadowElevation = 6.dp,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Bookmark,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondary,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }

                    if (totalEpisodes > 0) {
                        FilledIconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                onPlay()
                            },
                            shapes = IconButtonDefaults.shapes(shape = CircleShape),
                            modifier = Modifier.size(54.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = texts.playEpisodes,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }

                Column {
                    Text(
                        text = LocalAppStrings.current.yourEpisodes,
                        style = MaterialTheme.typography.headlineMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = LocalAppStrings.current.savedEpisodesCount(totalEpisodes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ShowRowItem(
    show: PodcastShow,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
        },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                imageUrl = show.imageUrl,
                contentDescription = show.name,
                shape = UnifiedLibraryCoverShape,
                modifier = Modifier.size(64.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = show.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (show.publisher.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = show.publisher,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (show.totalEpisodes > 0) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = LocalAppStrings.current.episodesCount(show.totalEpisodes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedEpisodeRowItem(
    episode: PodcastEpisode,
    onPlay: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.playlistTexts
    val haptics = LocalHapticFeedback.current
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
        },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                imageUrl = episode.imageUrl,
                contentDescription = episode.name,
                shape = UnifiedLibraryCoverShape,
                modifier = Modifier.size(56.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = episode.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!episode.showName.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = episode.showName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onPlay()
                },
                shapes = IconButtonDefaults.shapes(shape = CircleShape),
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = texts.playAction,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun LibraryPodcastsEmptyCard(
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Filled.Podcasts,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = LocalAppStrings.current.noPodcastsSubscribed,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = LocalAppStrings.current.noPodcastsSubscribedHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
