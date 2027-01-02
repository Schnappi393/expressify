@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.search

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.search.YearRange
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.ErrorBanner
import com.spotify.expressive.ui.components.TrackListSkeleton
import com.spotify.expressive.ui.components.EpisodeDetailSheet
import com.spotify.expressive.ui.components.ExpressivePullToRefreshBox
import com.spotify.expressive.ui.components.TrackRowItem
import com.spotify.expressive.ui.components.formatDuration
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material3.FilterChip
import com.spotify.expressive.data.search.SearchFilterCategory
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.releaseDateText
import com.spotify.expressive.ui.i18n.searchTexts

private val QUICK_SEARCH_VIBES = listOf(
    "Synthwave",
    "Techno Bunker",
    "Lo-Fi Beats",
    "Indie Pop",
    "Deep House",
    "Deutschrap",
    "Neo Classical",
    "90s Rock",
    "Ambient Focus",
    "Hyperpop",
)

/**
 * SearchScreen mit expressiver SearchBar (300ms Live-Debounce):
 * - Songs, Alben und Playlists werden live gesucht und können per Klick sofort abgespielt werden.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    uiState: SearchUiState,
    currentPlayingTrackUri: String?,
    isPlaying: Boolean,
    bottomContentPadding: Dp,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onPlayAlbum: (Album) -> Unit,
    onPlayPlaylist: (Playlist) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenArtist: (FollowedProfile) -> Unit = {},
    onAddToPlaylist: ((Track) -> Unit)? = null,
    onPlayEpisode: (PodcastEpisode) -> Unit = {},
    onOpenPodcastShow: (PodcastShow) -> Unit = {},
    onSeekToMs: (Long) -> Unit = {},
    onToggleSaveEpisode: (PodcastEpisode) -> Unit = {},
    searchHistory: List<String> = emptyList(),
    onSelectHistoryQuery: (String) -> Unit = {},
    onRemoveHistoryQuery: (String) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onSelectFilter: (SearchFilterCategory) -> Unit = {},
    onToggleLibraryOnly: () -> Unit = {},
    onSelectYears: (YearRange?) -> Unit = {},
    onSelectGenre: (String?) -> Unit = {},
    onLoadMore: () -> Unit = {},
    onRetryLoadMore: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val searchTexts = LocalAppStrings.current.searchTexts
    val haptics = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val settings = LocalAppSettings.current
    val strings = LocalAppStrings.current
    val activeFilter = uiState.activeFilter
    var selectedEpisodeForSheet by remember { mutableStateOf<PodcastEpisode?>(null) }

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                onQueryChange(spoken)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Text(
                text = strings.searchTitle,
                style = MaterialTheme.typography.displaySmallEmphasized,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(12.dp))

            // Expressive SearchBar
            OutlinedTextField(
                value = uiState.query,
                onValueChange = onQueryChange,
                placeholder = {
                    Text(
                        text = strings.searchPlaceholder,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (uiState.query.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    onClearQuery()
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Clear,
                                    contentDescription = texts.clearSearch,
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(
                                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                                    )
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, texts.voicePrompt)
                                }
                                try {
                                    voiceSearchLauncher.launch(intent)
                                } catch (_: ActivityNotFoundException) {
                                    onShowMessage(texts.voiceUnavailable)
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Mic,
                                contentDescription = texts.voiceSearch,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleMedium,
                shape = RoundedCornerShape(28.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))

            val chipsScroll = rememberScrollState()
            LaunchedEffect(uiState.filters) {
                if (!uiState.filters.isActive) return@LaunchedEffect
                // Erst mit dem nächsten Bild steht fest, wie breit der neue Filter ist; dann ganz ins Bild holen
                withFrameNanos { }
                chipsScroll.animateScrollTo(chipsScroll.maxValue)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(chipsScroll),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = uiState.libraryOnlyMode,
                    onClick = {
                        if (settings.hapticFeedbackEnabled) {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        }
                        onToggleLibraryOnly()
                    },
                    label = { Text(texts.libraryOnly) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (uiState.libraryOnlyMode) Icons.Filled.Check else Icons.Filled.LibraryMusic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    shape = RoundedCornerShape(50),
                )
                // In der eigenen Bibliothek gelten die Filter nicht
                if (!uiState.libraryOnlyMode) {
                    SearchFilterButtons(filters = uiState.filters, onSetYears = onSelectYears, onSetGenre = onSelectGenre)
                }
            }
            if (uiState.filters.isActive) {
                Text(
                    text = when {
                        uiState.libraryOnlyMode -> searchTexts.hintLibrary
                        uiState.filters.genre != null -> searchTexts.hintGenre
                        else -> searchTexts.hintYear
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        when {
            uiState.isLoading -> {
                TrackListSkeleton(
                    count = 7,
                    horizontalPadding = 20.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 8.dp),
                )
            }

            !uiState.hasSearch -> {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 8.dp,
                        bottom = bottomContentPadding + 28.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (searchHistory.isNotEmpty()) {
                        item(key = "search_history_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = strings.recentSearches,
                                    style = MaterialTheme.typography.titleLargeEmphasized,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                TextButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        onClearHistory()
                                    },
                                ) {
                                    Text(
                                        text = strings.clearHistory,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }

                        item(key = "search_history_chips") {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                maxLines = 2,
                            ) {
                                searchHistory.take(10).forEach { queryItem ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        shape = RoundedCornerShape(20.dp),
                                        modifier = Modifier.clip(RoundedCornerShape(20.dp)),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .clickable {
                                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                        onSelectHistoryQuery(queryItem)
                                                    }
                                                    .padding(end = 4.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.History,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = queryItem,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                    onRemoveHistoryQuery(queryItem)
                                                },
                                                modifier = Modifier.size(24.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Close,
                                                    contentDescription = texts.removeFromHistory,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "vibes_header") {
                        Text(
                            text = strings.discoverVibes,
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.discoverVibesSub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    item(key = "vibes_grid") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            QUICK_SEARCH_VIBES.forEachIndexed { idx, vibe ->
                                val shape = if (idx % 2 == 0) {
                                    RoundedCornerShape(24.dp)
                                } else {
                                    RoundedCornerShape(topStart = 28.dp, topEnd = 14.dp, bottomStart = 14.dp, bottomEnd = 28.dp)
                                }
                                Surface(
                                    color = if (idx % 3 == 0) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    shape = shape,
                                    modifier = Modifier
                                        .clip(shape)
                                        .clickable {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            onQueryChange(vibe)
                                        },
                                ) {
                                    Text(
                                        text = vibe,
                                        style = MaterialTheme.typography.titleSmallEmphasized,
                                        color = if (idx % 3 == 0) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            uiState.results.isEmpty -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (uiState.errorMessage != null) {
                        ErrorBanner(message = uiState.errorMessage, onRetry = onRefresh)
                    } else {
                        Text(
                            text = when {
                                !uiState.activeFilters.isActive -> texts.noResults.fill("query" to uiState.query)
                                uiState.query.isBlank() -> searchTexts.noResultsWithFilters
                                else -> searchTexts.noResultsForWithFilters.fill("query" to uiState.query.trim())
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            else -> {
                // Jede Art beginnt oben, auch wenn „Alle anzeigen“ weiter unten angetippt wurde
                val listState = key(activeFilter) { rememberLazyListState() }
                if (uiState.canLoadMore) LoadMoreOnScroll(listState = listState, onLoadMore = onLoadMore)
                val tabsState = rememberLazyListState()
                LaunchedEffect(activeFilter) { tabsState.showTab(uiState.availableCategories.indexOf(activeFilter)) }
                ExpressivePullToRefreshBox(
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = onRefresh,
                    indicatorTopPadding = 4.dp,
                    modifier = Modifier.fillMaxSize(),
                ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = 6.dp,
                        bottom = bottomContentPadding + 28.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "search_filter_tabs") {
                        LazyRow(
                            state = tabsState,
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(
                                items = uiState.availableCategories,
                                key = { it.name },
                                contentType = { "filter_chip" },
                            ) { tab ->
                                val selected = activeFilter == tab
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            if (settings.hapticFeedbackEnabled) {
                                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            }
                                            onSelectFilter(tab)
                                        },
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                ) {
                                    Text(
                                        text = texts.filterLabel(tab, strings),
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Prominente "Top-Ergebnis"-Card wie beim originalen Spotify (Best Match über Musik & Podcasts)
                    val bestMatch = uiState.topResult
                    if (activeFilter == SearchFilterCategory.ALL && bestMatch != null) {
                        item(key = "search_top_result_header", contentType = "header") {
                            Text(
                                text = strings.topResult,
                                style = MaterialTheme.typography.titleLargeEmphasized,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                            )
                        }
                        item(key = "search_top_result_card", contentType = "top_result") {
                            TopSearchResultCard(
                                topResult = bestMatch,
                                onPlayTrack = { track -> onPlayTrack(track, uiState.results.tracks) },
                                onOpenArtist = onOpenArtist,
                                onPlayAlbum = onPlayAlbum,
                                onOpenPlaylist = onOpenPlaylist,
                                onPlayPlaylist = onPlayPlaylist,
                                onOpenShow = onOpenPodcastShow,
                                onPlayEpisode = onPlayEpisode,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }

                    val showArtists = (activeFilter == SearchFilterCategory.ALL || activeFilter == SearchFilterCategory.ARTISTS) &&
                        uiState.results.artists.isNotEmpty()
                    val showTracks = (activeFilter == SearchFilterCategory.ALL || activeFilter == SearchFilterCategory.TRACKS) &&
                        uiState.results.tracks.isNotEmpty()
                    val showAlbums = (activeFilter == SearchFilterCategory.ALL || activeFilter == SearchFilterCategory.ALBUMS) &&
                        uiState.results.albums.isNotEmpty()
                    val showPlaylists = (activeFilter == SearchFilterCategory.ALL || activeFilter == SearchFilterCategory.PLAYLISTS) &&
                        uiState.results.playlists.isNotEmpty()
                    val showShows = (activeFilter == SearchFilterCategory.ALL || activeFilter == SearchFilterCategory.SHOWS) &&
                        uiState.results.shows.isNotEmpty()
                    val showEpisodes = (activeFilter == SearchFilterCategory.ALL || activeFilter == SearchFilterCategory.EPISODES) &&
                        uiState.results.episodes.isNotEmpty()

                    // In „Alle“ führt jeder Abschnitt zu seinem Reiter; nur dort lädt die Liste weiter
                    fun showAll(category: SearchFilterCategory): (() -> Unit)? =
                        { onSelectFilter(category) }.takeIf { activeFilter == SearchFilterCategory.ALL }

                    val anyVisibleSection = showArtists || showTracks || showAlbums || showPlaylists || showShows || showEpisodes
                    if (!anyVisibleSection && activeFilter != SearchFilterCategory.ALL && !uiState.canLoadMore) {
                        item(key = "empty_category_hint") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp, horizontal = 24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = strings.noResultsFor(texts.filterLabel(activeFilter, strings), uiState.query),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }

                    // Kategorien dynamisch nach Relevanz-Score anordnen (z. B. Podcasts ganz oben bei Podcast-Suchen)
                    uiState.orderedCategories.forEach { category ->
                        when (category) {
                            SearchSectionCategory.ARTISTS -> if (showArtists) {
                                item(key = "artists_header", contentType = "header") {
                                    SearchSectionHeader(
                                        title = strings.artists,
                                        detail = strings.profilesCount(uiState.results.artists.size),
                                        onShowAll = showAll(SearchFilterCategory.ARTISTS),
                                    )
                                }

                                if (activeFilter == SearchFilterCategory.ARTISTS) {
                                    items(
                                        items = uiState.results.artists,
                                        key = { "artist_row_${it.id}" },
                                        contentType = { "artist_row" },
                                    ) { artist ->
                                        SearchArtistRowItem(
                                            artist = artist,
                                            expressiveShapes = settings.expressiveShapes,
                                            onClick = { onOpenArtist(artist) },
                                            modifier = Modifier.padding(horizontal = 20.dp),
                                        )
                                    }
                                } else {
                                    item(key = "artists_carousel", contentType = "artists_carousel") {
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 20.dp),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            items(
                                                items = uiState.results.artists,
                                                key = { "artist_card_${it.id}" },
                                                contentType = { "artist_card" },
                                            ) { artist ->
                                                SearchArtistCard(
                                                    artist = artist,
                                                    expressiveShapes = settings.expressiveShapes,
                                                    onClick = { onOpenArtist(artist) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            SearchSectionCategory.TRACKS -> if (showTracks) {
                                item(key = "tracks_header", contentType = "header") {
                                    SearchSectionHeader(title = strings.songs, onShowAll = showAll(SearchFilterCategory.TRACKS))
                                }
                                items(
                                    items = uiState.results.tracks,
                                    key = { it.id },
                                    contentType = { "track_row" },
                                ) { track ->
                                    TrackRowItem(
                                        track = track,
                                        isPlayingThisTrack = track.uri == currentPlayingTrackUri,
                                        isLiked = track.id in uiState.likedTrackIds,
                                        onClick = { onPlayTrack(track, uiState.results.tracks) },
                                        onLikeToggle = { onToggleLike(track) },
                                        onAddToPlaylist = onAddToPlaylist,
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    )
                                }
                            }

                            SearchSectionCategory.ALBUMS -> if (showAlbums) {
                                item(key = "albums_header", contentType = "header") {
                                    SearchSectionHeader(
                                        title = strings.albumsTapToPlay,
                                        onShowAll = showAll(SearchFilterCategory.ALBUMS),
                                        modifier = Modifier.padding(top = 10.dp),
                                    )
                                }
                                if (activeFilter == SearchFilterCategory.ALBUMS) {
                                    items(
                                        items = uiState.results.albums,
                                        key = { "album_row_${it.id}" },
                                        contentType = { "collection_row" },
                                    ) { album ->
                                        SearchCollectionRow(
                                            imageUrl = album.imageUrl,
                                            title = album.name,
                                            subtitle = listOfNotNull(album.artistLine.takeIf { it.isNotBlank() }, album.releaseYear).joinToString(" • "),
                                            onClick = { onPlayAlbum(album) },
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                        )
                                    }
                                } else {
                                    item(key = "albums_carousel", contentType = "albums_carousel") {
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 20.dp),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            items(
                                                items = uiState.results.albums,
                                                key = { it.id },
                                                contentType = { "album_card" },
                                            ) { album ->
                                                SearchAlbumCard(
                                                    album = album,
                                                    onPlay = { onPlayAlbum(album) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            SearchSectionCategory.PLAYLISTS -> if (showPlaylists) {
                                item(key = "playlists_header", contentType = "header") {
                                    SearchSectionHeader(
                                        title = strings.playlists,
                                        onShowAll = showAll(SearchFilterCategory.PLAYLISTS),
                                        modifier = Modifier.padding(top = 10.dp),
                                    )
                                }
                                if (activeFilter == SearchFilterCategory.PLAYLISTS) {
                                    items(
                                        items = uiState.results.playlists,
                                        key = { "playlist_row_${it.id}" },
                                        contentType = { "collection_row" },
                                    ) { playlist ->
                                        SearchCollectionRow(
                                            imageUrl = playlist.imageUrl,
                                            title = playlist.name,
                                            subtitle = texts.songCount(playlist.trackCount),
                                            onClick = { onOpenPlaylist(playlist) },
                                            onPlay = { onPlayPlaylist(playlist) },
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                        )
                                    }
                                } else {
                                    item(key = "playlists_carousel", contentType = "playlists_carousel") {
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 20.dp),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            items(
                                                items = uiState.results.playlists,
                                                key = { it.id },
                                                contentType = { "playlist_card" },
                                            ) { playlist ->
                                                SearchPlaylistCard(
                                                    playlist = playlist,
                                                    onPlay = { onPlayPlaylist(playlist) },
                                                    onOpen = { onOpenPlaylist(playlist) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            SearchSectionCategory.SHOWS -> if (showShows) {
                                item(key = "shows_header", contentType = "header") {
                                    SearchSectionHeader(
                                        title = strings.podcastsAndShows,
                                        onShowAll = showAll(SearchFilterCategory.SHOWS),
                                        modifier = Modifier.padding(top = 10.dp),
                                    )
                                }
                                if (activeFilter == SearchFilterCategory.SHOWS) {
                                    items(
                                        items = uiState.results.shows,
                                        key = { "show_row_${it.id}" },
                                        contentType = { "collection_row" },
                                    ) { show ->
                                        SearchCollectionRow(
                                            imageUrl = show.imageUrl,
                                            title = show.name,
                                            subtitle = show.publisher.ifBlank { texts.podcast },
                                            onClick = { onOpenPodcastShow(show) },
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                        )
                                    }
                                } else {
                                    item(key = "shows_carousel", contentType = "shows_carousel") {
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 20.dp),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            itemsIndexed(
                                                items = uiState.results.shows,
                                                key = { index, show -> if (show.id.isNotBlank()) "search_show_${show.id}_$index" else "search_show_$index" },
                                                contentType = { _, _ -> "show_card" },
                                            ) { _, show ->
                                                SearchShowCard(
                                                    show = show,
                                                    onClick = { onOpenPodcastShow(show) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            SearchSectionCategory.EPISODES -> if (showEpisodes) {
                                item(key = "episodes_header", contentType = "header") {
                                    SearchSectionHeader(
                                        title = strings.episodes,
                                        onShowAll = showAll(SearchFilterCategory.EPISODES),
                                        modifier = Modifier.padding(top = 10.dp),
                                    )
                                }
                                itemsIndexed(
                                    items = uiState.results.episodes,
                                    key = { index, episode -> if (episode.id.isNotBlank()) "search_ep_${episode.id}_$index" else "search_ep_$index" },
                                    contentType = { _, _ -> "episode_row" },
                                ) { _, episode ->
                                    SearchEpisodeRowItem(
                                        episode = episode,
                                        isPlayingThis = episode.uri == currentPlayingTrackUri,
                                        onClick = { onPlayEpisode(episode) },
                                        onShowSheet = { selectedEpisodeForSheet = episode },
                                        onToggleSave = { onToggleSaveEpisode(episode) },
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.canLoadMore) {
                        item(key = "load_more", contentType = "load_more") {
                            LoadMoreFooter(
                                state = uiState.loadMore[activeFilter.kind],
                                onLoadMore = onLoadMore,
                                onRetry = onRetryLoadMore,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }
                }
            }
        }
    }

    selectedEpisodeForSheet?.let { ep ->
        EpisodeDetailSheet(
            episode = ep,
            isPlaying = isPlaying,
            isCurrentPlaying = ep.uri == currentPlayingTrackUri,
            onDismiss = { selectedEpisodeForSheet = null },
            onPlayEpisode = { episode ->
                onPlayEpisode(episode)
                selectedEpisodeForSheet = null
            },
            onSeekToMs = { ms ->
                onSeekToMs(ms)
            },
            onToggleSave = {
                onToggleSaveEpisode(ep)
            },
            onOpenShow = { showId ->
                selectedEpisodeForSheet = null
                onOpenPodcastShow(
                    PodcastShow(
                        id = showId,
                        name = ep.showName.orEmpty(),
                        publisher = "",
                        description = "",
                        htmlDescription = null,
                        imageUrl = ep.imageUrl,
                        totalEpisodes = 0,
                        uri = "spotify:show:$showId",
                    )
                )
            },
        )
    }
}

@Composable
private fun SearchArtistCard(
    artist: FollowedProfile,
    expressiveShapes: Boolean,
    onClick: () -> Unit,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = Modifier
            .width(142.dp)
            .clip(RoundedCornerShape(26.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ArtworkImage(
                imageUrl = artist.imageUrl,
                contentDescription = artist.name,
                shape = if (expressiveShapes) MaterialShapes.Cookie9Sided.toShape() else CircleShape,
                modifier = Modifier.size(104.dp),
            )
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Verified,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = artist.subtitle.ifBlank { texts.artist },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SearchArtistRowItem(
    artist: FollowedProfile,
    expressiveShapes: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                imageUrl = artist.imageUrl,
                contentDescription = artist.name,
                shape = if (expressiveShapes) MaterialShapes.Cookie9Sided.toShape() else CircleShape,
                modifier = Modifier.size(56.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Verified,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = artist.name,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = artist.subtitle.ifBlank { texts.verifiedArtist },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SearchAlbumCard(
    album: Album,
    onPlay: () -> Unit,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = Modifier
            .width(172.dp)
            .clip(RoundedCornerShape(28.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onPlay()
            },
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Box {
                ArtworkImage(
                    imageUrl = album.imageUrl,
                    contentDescription = album.name,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(144.dp),
                )
                FilledIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onPlay()
                    },
                    shapes = IconButtonDefaults.shapes(
                        shape = MaterialShapes.Cookie9Sided.toShape(),
                        pressedShape = CircleShape,
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = texts.playAlbum,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = album.name,
                style = MaterialTheme.typography.titleSmallEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(album.artistLine.takeIf { it.isNotBlank() }, album.releaseYear)
                    .joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SearchPlaylistCard(
    playlist: Playlist,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = Modifier
            .width(172.dp)
            .clip(RoundedCornerShape(28.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onOpen()
            },
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Box {
                ArtworkImage(
                    imageUrl = playlist.imageUrl,
                    contentDescription = playlist.name,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(144.dp),
                )
                FilledIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onPlay()
                    },
                    shapes = IconButtonDefaults.shapes(
                        shape = MaterialShapes.Cookie9Sided.toShape(),
                        pressedShape = CircleShape,
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = texts.playPlaylistNow,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleSmallEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = texts.songCount(playlist.trackCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SearchShowCard(
    show: PodcastShow,
    onClick: () -> Unit,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = Modifier
            .width(172.dp)
            .clip(RoundedCornerShape(28.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            ArtworkImage(
                imageUrl = show.imageUrl,
                contentDescription = show.name,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = show.name,
                style = MaterialTheme.typography.titleSmallEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = show.publisher.ifBlank { texts.podcast },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SearchEpisodeRowItem(
    episode: PodcastEpisode,
    isPlayingThis: Boolean,
    onClick: () -> Unit,
    onShowSheet: () -> Unit,
    onToggleSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
        shape = RoundedCornerShape(16.dp),
        color = if (isPlayingThis) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                imageUrl = episode.imageUrl,
                contentDescription = episode.name,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(56.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = episode.name,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = if (isPlayingThis) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val formattedDur = formatDuration(episode.durationMs)
                episode.showName?.takeIf { it.isNotBlank() }?.let { showName ->
                    Text(
                        text = showName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val subtitleParts = listOfNotNull(
                    formattedDur.takeIf { it.isNotBlank() },
                    LocalAppStrings.current.releaseDateText(episode.releaseDate).takeIf { it.isNotBlank() },
                )
                Text(
                    text = subtitleParts.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (episode.resumePositionMs > 0 && !episode.fullyPlayed) {
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = {
                            (episode.resumePositionMs.toFloat() / episode.durationMs.coerceAtLeast(1L))
                                .coerceIn(0f, 1f)
                        },
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                }
            }
            IconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleSave()
                },
            ) {
                Icon(
                    imageVector = if (episode.isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    contentDescription = if (episode.isSaved) texts.saved else texts.save,
                    tint = if (episode.isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onShowSheet()
                },
            ) {
                Icon(
                    imageVector = Icons.Filled.Podcasts,
                    contentDescription = texts.details,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TopSearchResultCard(
    topResult: TopSearchResult,
    onPlayTrack: (Track) -> Unit,
    onOpenArtist: (FollowedProfile) -> Unit,
    onPlayAlbum: (Album) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onPlayPlaylist: (Playlist) -> Unit,
    onOpenShow: (PodcastShow) -> Unit,
    onPlayEpisode: (PodcastEpisode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current

    val badgeLabel: String
    val title: String
    val subtitle: String
    val imageUrl: String?
    val isCircularAvatar: Boolean
    val onCardClick: () -> Unit
    val onPrimaryActionClick: () -> Unit

    when (topResult) {
        is TopSearchResult.ArtistResult -> {
            badgeLabel = texts.badgeArtist
            title = topResult.artist.name
            subtitle = topResult.artist.subtitle.ifBlank { texts.verifiedArtist }
            imageUrl = topResult.artist.imageUrl
            isCircularAvatar = true
            onCardClick = { onOpenArtist(topResult.artist) }
            onPrimaryActionClick = { onOpenArtist(topResult.artist) }
        }
        is TopSearchResult.TrackResult -> {
            badgeLabel = texts.badgeSong
            title = topResult.track.name
            subtitle = buildString {
                append(topResult.track.artistLine)
                if (topResult.track.albumName.isNotBlank()) {
                    append(" • ")
                    append(topResult.track.albumName)
                }
            }
            imageUrl = topResult.track.imageUrl
            isCircularAvatar = false
            onCardClick = { onPlayTrack(topResult.track) }
            onPrimaryActionClick = { onPlayTrack(topResult.track) }
        }
        is TopSearchResult.ShowResult -> {
            badgeLabel = texts.badgePodcast
            title = topResult.show.name
            subtitle = topResult.show.publisher.ifBlank { texts.podcastShow }
            imageUrl = topResult.show.imageUrl
            isCircularAvatar = false
            onCardClick = { onOpenShow(topResult.show) }
            onPrimaryActionClick = { onOpenShow(topResult.show) }
        }
        is TopSearchResult.EpisodeResult -> {
            badgeLabel = texts.badgeEpisode
            title = topResult.episode.name
            subtitle = buildString {
                if (!topResult.episode.showName.isNullOrBlank()) {
                    append(topResult.episode.showName)
                    append(" • ")
                }
                append(formatDuration(topResult.episode.durationMs))
            }
            imageUrl = topResult.episode.imageUrl
            isCircularAvatar = false
            onCardClick = { onPlayEpisode(topResult.episode) }
            onPrimaryActionClick = { onPlayEpisode(topResult.episode) }
        }
        is TopSearchResult.AlbumResult -> {
            badgeLabel = texts.badgeAlbum
            title = topResult.album.name
            subtitle = topResult.album.artistLine.ifBlank { texts.album }
            imageUrl = topResult.album.imageUrl
            isCircularAvatar = false
            onCardClick = { onPlayAlbum(topResult.album) }
            onPrimaryActionClick = { onPlayAlbum(topResult.album) }
        }
        is TopSearchResult.PlaylistResult -> {
            badgeLabel = texts.badgePlaylist
            title = topResult.playlist.name
            subtitle = buildString {
                append(texts.songCount(topResult.playlist.trackCount))
                if (!topResult.playlist.ownerName.isNullOrBlank()) {
                    append(" • ")
                    append(topResult.playlist.ownerName)
                }
            }
            imageUrl = topResult.playlist.imageUrl
            isCircularAvatar = false
            onCardClick = { onOpenPlaylist(topResult.playlist) }
            onPrimaryActionClick = { onPlayPlaylist(topResult.playlist) }
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onCardClick()
            },
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        tonalElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                imageUrl = imageUrl,
                contentDescription = title,
                shape = if (isCircularAvatar) CircleShape else RoundedCornerShape(16.dp),
                modifier = Modifier.size(82.dp),
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.80f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            FilledIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onPrimaryActionClick()
                },
                shapes = IconButtonDefaults.shapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(14.dp),
                ),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier.size(52.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = texts.playAction,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}
