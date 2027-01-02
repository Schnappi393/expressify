@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
)

package com.spotify.expressive.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.components.ExpressiveDropdownMenu
import com.spotify.expressive.ui.components.ExpressiveMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.spotify.expressive.data.mixes.SmartMix
import com.spotify.expressive.data.settings.HomeSectionType
import com.spotify.expressive.domain.login.LoginReminderState
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.UserProfile
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.EpisodeDetailSheet
import com.spotify.expressive.ui.components.ExpressiveLikeButton
import com.spotify.expressive.ui.components.ExpressivePlayShuffleSplitButton
import com.spotify.expressive.ui.components.FittingLabel
import com.spotify.expressive.ui.components.ErrorBanner
import com.spotify.expressive.ui.components.ExpressivePullToRefreshBox
import com.spotify.expressive.ui.components.HomeScreenSkeleton
import com.spotify.expressive.ui.components.PodcastContinueQueueSheet
import com.spotify.expressive.ui.components.SongMenuItems
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.hoursAndMinutes
import com.spotify.expressive.ui.i18n.releaseDateText
import com.spotify.expressive.ui.i18n.releaseTexts
import kotlinx.coroutines.delay
import java.util.Calendar

/**
 * HomeScreen im Material 3 Expressive Stil:
 * - Begrüßung mit Profilbild und Schnellaktionen
 * - Asymmetrisches Bento-/Expressive-Grid für "Zuletzt gehört"
 * - Horizontales Karussell für "Deine Top-Tracks" mit expressiven Radien
 * - Horizontales Karussell für "Deine Playlists" mit expressiven Card-Radien
 */
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    currentPlayingTrackUri: String?,
    isPlaying: Boolean,
    bottomContentPadding: Dp,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onShuffleRecent: (List<Track>) -> Unit = { songs -> onPlayTrack(songs.random(), songs.shuffled()) },
    onToggleLike: (Track) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onPlayPlaylist: (Playlist) -> Unit,
    onOpenLikedSongs: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onLogout: () -> Unit,
    onAddToPlaylist: ((Track) -> Unit)? = null,
    onPlayEpisode: (PodcastEpisode) -> Unit = {},
    onOpenShow: (PodcastShow) -> Unit = {},
    onSelectFilterTab: (HomeFilterTab) -> Unit = {},
    onToggleSaveEpisode: (PodcastEpisode) -> Unit = {},
    onSeekToMs: (Long) -> Unit = {},
    onToggleFollowShow: (PodcastShow) -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    isUpdateAvailable: Boolean = false,
    needsRemoteAuthorization: Boolean = false,
    isRemoteConnecting: Boolean = false,
    onAuthorizeRemote: () -> Unit = {},
    onOpenOfficialSpotify: () -> Unit = {},
    onAddToQueue: (Track) -> Unit = {},
    onPlaySmartMix: (SmartMix, Boolean) -> Unit = { _, _ -> },
    onPlaySmartMixTrack: (SmartMix, Track, Int) -> Unit = { _, _, _ -> },
    onSaveSmartMixAsPlaylist: (SmartMix, () -> Unit) -> Unit = { _, _ -> },
    onPlayPodcastQueue: (List<PodcastEpisode>) -> Unit = {},
    onRemovePodcastFromQueue: (PodcastEpisode) -> Unit = {},
    onMoveSection: (Int, Int) -> Unit = { _, _ -> },
    onResetSectionOrder: () -> Unit = {},
    onOpenAlbum: (Album) -> Unit = {},
    loginReminder: LoginReminderState = LoginReminderState(),
    onRenewLogin: () -> Unit = {},
    onDismissLoginReminder: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    val strings = LocalAppStrings.current
    var currentHour by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        }
    }
    val greetingInfo = remember(currentHour, strings) { computeTimeOfDayGreeting(currentHour, strings) }
    var selectedEpisodeForSheet by remember { mutableStateOf<PodcastEpisode?>(null) }
    var selectedSmartMix by remember { mutableStateOf<SmartMix?>(null) }
    var showPodcastContinueSheet by remember { mutableStateOf(false) }
    var showCustomizeHomeSheet by remember { mutableStateOf(false) }

    val inProgressPodcasts = remember(uiState.inProgressPodcasts, uiState.dismissedEpisodes) {
        uiState.inProgressPodcasts.filter { it.uri !in uiState.dismissedEpisodes && it.id !in uiState.dismissedEpisodes }
    }
    val continuePodcastQueue = remember(inProgressPodcasts, uiState.resumeEpisodes, uiState.dismissedEpisodes) {
        (inProgressPodcasts + uiState.resumeEpisodes.filter { !it.fullyPlayed })
            .filter { it.uri !in uiState.dismissedEpisodes && it.id !in uiState.dismissedEpisodes }
            .distinctBy { it.uri.ifBlank { it.id } }
    }
    val followedShowIds = remember(uiState.followedShows) { uiState.followedShows.mapTo(HashSet()) { it.id } }
    val continueListeningItems = remember(
        uiState.playlists,
        uiState.playlistLastPlayedTimestamps,
        continuePodcastQueue,
        uiState.selectedTab,
    ) {
        buildContinueListeningItems(
            recentPlaylists = uiState.playlists,
            playlistTimestamps = uiState.playlistLastPlayedTimestamps,
            podcastEpisodes = continuePodcastQueue,
            selectedTab = uiState.selectedTab,
        )
    }

    if (uiState.isLoading && uiState.recentlyPlayed.isEmpty() && uiState.topTracks.isEmpty()) {
        HomeScreenSkeleton(
            bottomContentPadding = bottomContentPadding,
            modifier = modifier,
        )
        return
    }

    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    ExpressivePullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = statusBarTopPadding + 16.dp,
            bottom = bottomContentPadding + 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        item(key = "greeting_header", contentType = "header") {
            GreetingHeader(
                greetingInfo = greetingInfo,
                user = uiState.user,
                isUpdateAvailable = isUpdateAvailable,
                onOpenLikedSongs = onOpenLikedSongs,
                onOpenSettings = onOpenSettings,
                onRefresh = onRefresh,
                onOpenDiagnostics = onOpenDiagnostics,
                onLogout = onLogout,
                onCheckForUpdates = onCheckForUpdates,
            )
        }

        if (loginReminder.isCardShown) {
            item(key = "login_reminder", contentType = "login_reminder") {
                LoginReminderCard(
                    state = loginReminder,
                    onRenew = onRenewLogin,
                    onDismiss = onDismissLoginReminder,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }

        // Filter-Chips: Alle, Musik, Podcasts + "Ansicht"-Chip für frei sortierbare Bereiche
        item(key = "home_filter_chips", contentType = "filter_chips") {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    items = HomeFilterTab.entries,
                    key = { it.name },
                ) { tab ->
                    val selected = tab == uiState.selectedTab
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectFilterTab(tab) },
                        label = { Text(strings.homeFilterLabel(tab)) },
                        shape = RoundedCornerShape(14.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }

                item(key = "customize_home_chip") {
                    FilterChip(
                        selected = showCustomizeHomeSheet,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            showCustomizeHomeSheet = true
                        },
                        label = { Text(strings.view) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = strings.customizeHome,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                    )
                }
            }
        }

        if (uiState.errorMessage != null && uiState.recentlyPlayed.isEmpty() && uiState.resumeEpisodes.isEmpty()) {
            item(key = "error_banner", contentType = "error") {
                ErrorBanner(
                    message = uiState.errorMessage,
                    onRetry = onRefresh,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }

        // Frei sortierbare Home-Bereiche (gespeichert in DataStore)
        val showMusicSections = uiState.selectedTab == HomeFilterTab.ALL || uiState.selectedTab == HomeFilterTab.MUSIC
        val showInProgressPodcastsInRecent =
            (uiState.selectedTab == HomeFilterTab.ALL || uiState.selectedTab == HomeFilterTab.PODCASTS) &&
                inProgressPodcasts.isNotEmpty()
        val hasRecentMusic = showMusicSections && uiState.recentlyPlayed.isNotEmpty()
        val showFollowedShows = (uiState.selectedTab == HomeFilterTab.ALL || uiState.selectedTab == HomeFilterTab.PODCASTS) && uiState.followedShows.isNotEmpty()
        val showSuggestedShows = (uiState.selectedTab == HomeFilterTab.PODCASTS && uiState.suggestedShows.isNotEmpty()) ||
            (uiState.selectedTab == HomeFilterTab.ALL && uiState.followedShows.isEmpty() && uiState.suggestedShows.isNotEmpty())

        uiState.sectionOrder.forEach { section ->
            when (section) {
                HomeSectionType.CONTINUE_LISTENING -> {
                    if (continueListeningItems.isNotEmpty()) {
                        item(key = "resume_episodes_section", contentType = "carousel_section") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    SectionHeader(
                                        title = strings.continueListening,
                                        subtitle = strings.continueListeningSub,
                                    )
                                }
                                if (continuePodcastQueue.isNotEmpty()) {
                                    FilledTonalButton(
                                        onClick = { showPodcastContinueSheet = true },
                                        shape = RoundedCornerShape(50),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.padding(end = 20.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(strings.queueCount(continuePodcastQueue.size), style = MaterialTheme.typography.labelMediumEmphasized)
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                itemsIndexed(
                                    items = continueListeningItems,
                                    key = { _, item -> item.stableKey },
                                    contentType = { _, item ->
                                        if (item is ContinueListeningItem.PlaylistItem) "continue_playlist_card" else "resume_episode_card"
                                    },
                                ) { _, item ->
                                    when (item) {
                                        is ContinueListeningItem.PlaylistItem -> {
                                            ContinuePlaylistCard(
                                                playlist = item.playlist,
                                                onOpen = { onOpenPlaylist(item.playlist) },
                                                onPlay = { onPlayPlaylist(item.playlist) },
                                            )
                                        }

                                        is ContinueListeningItem.EpisodeItem -> {
                                            val episode = item.episode
                                            PodcastResumeCard(
                                                episode = episode,
                                                isPlaying = isPlaying && episode.uri == currentPlayingTrackUri,
                                                onPlay = { onPlayEpisode(episode) },
                                                onClick = { selectedEpisodeForSheet = episode },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HomeSectionType.RECENTLY_PLAYED -> {
                    if (hasRecentMusic || showInProgressPodcastsInRecent) {
                        item(key = "recently_played_section", contentType = "bento_section") {
                            SectionHeader(
                                title = strings.recentlyPlayed,
                                subtitle = strings.recentlyPlayedSub,
                            )
                            Spacer(Modifier.height(12.dp))
                            if (hasRecentMusic) {
                                RecentlyPlayedBentoGrid(
                                    tracks = uiState.recentlyPlayed.take(5),
                                    currentPlayingTrackUri = currentPlayingTrackUri,
                                    isPlaying = isPlaying,
                                    likedTrackIds = uiState.likedTrackIds,
                                    onPlayTrack = { track -> onPlayTrack(track, uiState.recentlyPlayed) },
                                    onShuffleAll = { onShuffleRecent(uiState.recentlyPlayed) },
                                    onToggleLike = onToggleLike,
                                    onAddToQueue = onAddToQueue,
                                    onAddToPlaylist = onAddToPlaylist,
                                )
                            }
                            if (showInProgressPodcastsInRecent) {
                                if (hasRecentMusic) {
                                    Spacer(Modifier.height(14.dp))
                                }
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 20.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    itemsIndexed(
                                        items = inProgressPodcasts,
                                        key = { index, episode ->
                                            if (episode.id.isNotBlank()) "recent_podcast_${episode.id}_$index" else "recent_podcast_$index"
                                        },
                                        contentType = { _, _ -> "recent_podcast_card" },
                                    ) { _, episode ->
                                        val isThisPlaying = isPlaying && episode.uri == currentPlayingTrackUri
                                        PodcastResumeCard(
                                            episode = episode,
                                            isPlaying = isThisPlaying,
                                            onPlay = { onPlayEpisode(episode) },
                                            onClick = { selectedEpisodeForSheet = episode },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HomeSectionType.NEW_RELEASES -> {
                    if (showMusicSections && uiState.newReleases.isNotEmpty()) {
                        item(key = "new_releases_section", contentType = "carousel_section") {
                            SectionHeader(
                                title = strings.releaseTexts.sectionTitle,
                                subtitle = strings.releaseTexts.sectionSubtitle,
                            )
                            Spacer(Modifier.height(12.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                items(
                                    items = uiState.newReleases,
                                    key = { it.id },
                                    contentType = { "new_release_card" },
                                ) { album ->
                                    NewReleaseCard(album = album, onOpen = { onOpenAlbum(album) })
                                }
                            }
                        }
                    }
                }

                HomeSectionType.TOP_TRACKS -> {
                    if (showMusicSections && uiState.topTracks.isNotEmpty()) {
                        item(key = "top_tracks_section", contentType = "carousel_section") {
                            SectionHeader(
                                title = strings.yourTopTracks,
                                subtitle = strings.yourTopTracksSub,
                            )
                            Spacer(Modifier.height(12.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                itemsIndexed(
                                    items = uiState.topTracks,
                                    key = { _, track -> track.id },
                                    contentType = { _, _ -> "top_track_card" },
                                ) { index, track ->
                                    TopTrackExpressiveCard(
                                        rank = index + 1,
                                        track = track,
                                        isPlaying = track.uri == currentPlayingTrackUri,
                                        isLiked = track.id in uiState.likedTrackIds,
                                        onClick = { onPlayTrack(track, uiState.topTracks) },
                                        onToggleLike = { onToggleLike(track) },
                                        onAddToQueue = { onAddToQueue(track) },
                                        onAddToPlaylist = onAddToPlaylist,
                                    )
                                }
                            }
                        }
                    }
                }

                HomeSectionType.PODCASTS -> {
                    if (showFollowedShows) {
                        item(key = "followed_shows_section", contentType = "carousel_section") {
                            SectionHeader(
                                title = strings.podcasts,
                                subtitle = strings.followedShowsSub,
                            )
                            Spacer(Modifier.height(12.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                itemsIndexed(
                                    items = uiState.followedShows,
                                    key = { index, show -> if (show.id.isNotBlank()) "show_${show.id}_$index" else "show_$index" },
                                    contentType = { _, _ -> "followed_show_card" },
                                ) { _, show ->
                                    FollowedShowCard(
                                        show = show,
                                        onClick = { onOpenShow(show) },
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.selectedTab == HomeFilterTab.PODCASTS && uiState.followedShows.isEmpty()) {
                        item(key = "podcasts_empty_hint", contentType = "empty_banner") {
                            Spacer(Modifier.height(4.dp))
                            PodcastEmptyNoticeCard(
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }

                    if (showSuggestedShows) {
                        item(key = "suggested_shows_section", contentType = "carousel_section") {
                            SectionHeader(
                                title = strings.podcasts,
                                subtitle = strings.suggestedShowsSub,
                            )
                            Spacer(Modifier.height(12.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                itemsIndexed(
                                    items = uiState.suggestedShows,
                                    key = { index, show -> if (show.id.isNotBlank()) "sugg_show_${show.id}_$index" else "sugg_show_$index" },
                                    contentType = { _, _ -> "suggested_show_card" },
                                ) { _, show ->
                                    SuggestedShowCard(
                                        show = show,
                                        isFollowed = show.isFollowed || show.id in followedShowIds,
                                        onOpen = { onOpenShow(show) },
                                        onToggleFollow = { onToggleFollowShow(show) },
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.selectedTab == HomeFilterTab.PODCASTS && uiState.newEpisodes.isNotEmpty()) {
                        item(key = "new_episodes_header", contentType = "section_header") {
                            SectionHeader(
                                title = strings.newEpisodes,
                                subtitle = strings.newEpisodesSub,
                            )
                        }

                        itemsIndexed(
                            items = uiState.newEpisodes,
                            key = { index, episode -> if (episode.id.isNotBlank()) "new_ep_${episode.id}_$index" else "new_ep_$index" },
                            contentType = { _, _ -> "new_episode_row" },
                        ) { _, episode ->
                            val isThisPlaying = isPlaying && episode.uri == currentPlayingTrackUri
                            val isSaved = episode.id in uiState.savedEpisodeIds
                            NewEpisodeRow(
                                episode = episode,
                                isPlaying = isThisPlaying,
                                isSaved = isSaved,
                                onPlay = { onPlayEpisode(episode) },
                                onToggleSave = { onToggleSaveEpisode(episode) },
                                onClick = { selectedEpisodeForSheet = episode },
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }
                }

                HomeSectionType.SMART_MIXES -> {
                    if (showMusicSections && uiState.smartMixes.isNotEmpty()) {
                        item(key = "smart_mixes_section", contentType = "carousel_section") {
                            SectionHeader(
                                title = strings.smartMixesTitle,
                                subtitle = strings.smartMixesSub,
                            )
                            Spacer(Modifier.height(12.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                itemsIndexed(
                                    items = uiState.smartMixes,
                                    key = { _, mix -> mix.id },
                                    contentType = { _, _ -> "smart_mix_card" },
                                ) { _, mix ->
                                    SmartMixCarouselCard(
                                        mix = mix,
                                        onOpen = { selectedSmartMix = mix },
                                        onQuickPlay = { onPlaySmartMix(mix, false) },
                                    )
                                }
                            }
                        }
                    }
                }

                HomeSectionType.PLAYLISTS -> {
                    if (showMusicSections && uiState.playlists.isNotEmpty()) {
                        item(key = "playlists_section", contentType = "carousel_section") {
                            SectionHeader(
                                title = strings.yourPlaylists,
                                subtitle = strings.yourPlaylistsSub,
                            )
                            Spacer(Modifier.height(12.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                itemsIndexed(
                                    items = uiState.playlists,
                                    key = { _, playlist -> playlist.id },
                                    contentType = { _, _ -> "playlist_card" },
                                ) { index, playlist ->
                                    PlaylistCarouselCard(
                                        playlist = playlist,
                                        alternateShape = index % 2 == 1,
                                        onClick = { onOpenPlaylist(playlist) },
                                        onQuickPlay = { onPlayPlaylist(playlist) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }

    // Episode Detail Sheet
    selectedEpisodeForSheet?.let { episode ->
        val isCurrentPlaying = episode.uri == currentPlayingTrackUri
        val isSaved = episode.id in uiState.savedEpisodeIds
        EpisodeDetailSheet(
            episode = episode,
            isPlaying = isPlaying,
            isCurrentPlaying = isCurrentPlaying,
            isSaved = isSaved,
            onPlayEpisode = onPlayEpisode,
            onSeekToMs = onSeekToMs,
            onToggleSave = onToggleSaveEpisode,
            onOpenShow = { showId ->
                val show = uiState.followedShows.firstOrNull { it.id == showId }
                    ?: PodcastShow(id = showId, uri = "spotify:show:$showId", name = episode.showName.orEmpty(), publisher = "", description = null, htmlDescription = null, imageUrl = episode.imageUrl)
                onOpenShow(show)
            },
            onDismiss = { selectedEpisodeForSheet = null },
        )
    }

    selectedSmartMix?.let { mix ->
        SmartMixDetailSheet(
            mix = mix,
            currentPlayingTrackUri = currentPlayingTrackUri,
            isSavingPlaylist = uiState.isSavingSmartMix,
            onPlayAll = { shuffle ->
                onPlaySmartMix(mix, shuffle)
                selectedSmartMix = null
            },
            onPlayTrack = { track, index ->
                onPlaySmartMixTrack(mix, track, index)
                selectedSmartMix = null
            },
            onSaveAsPlaylist = {
                onSaveSmartMixAsPlaylist(mix) {
                    selectedSmartMix = null
                }
            },
            onDismiss = { selectedSmartMix = null },
        )
    }

    if (showPodcastContinueSheet) {
        PodcastContinueQueueSheet(
            initialEpisodes = continuePodcastQueue,
            onPlayQueue = onPlayPodcastQueue,
            onPlaySingle = onPlayEpisode,
            onRemoveEpisode = onRemovePodcastFromQueue,
            onDismiss = { showPodcastContinueSheet = false },
        )
    }

    if (showCustomizeHomeSheet) {
        val sheetState = rememberExpandedModalSheetState()
        ModalBottomSheet(
            properties = expressiveSheetProperties(),
            onDismissRequest = { showCustomizeHomeSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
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
                            text = strings.customizeHome,
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                        )
                        Text(
                            text = strings.customizeHomeSub,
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
                                    text = texts.sectionLabel(sectionType, strings),
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                )
                                Text(
                                    text = texts.sectionSubtitle(sectionType, strings),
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
}

@Composable
private fun ContinuePlaylistCard(
    playlist: Playlist,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    val strings = LocalAppStrings.current
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onOpen()
        },
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.58f),
        modifier = modifier.width(236.dp),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkImage(
                imageUrl = playlist.imageUrl,
                contentDescription = playlist.name,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(64.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.lastPlaylistBadge,
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = texts.songCount(playlist.trackCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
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
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = texts.playPlaylist,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun GreetingHeader(
    greetingInfo: TimeOfDayGreetingInfo,
    user: UserProfile?,
    isUpdateAvailable: Boolean = false,
    onOpenLikedSongs: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onLogout: () -> Unit,
    onCheckForUpdates: () -> Unit = {},
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val installedVersion = remember(context) {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "1.0.0"
    }
    val periodIcon = when (greetingInfo.period) {
        DayPeriod.MORNING -> Icons.Filled.WbSunny
        DayPeriod.MIDDAY -> Icons.Filled.LightMode
        DayPeriod.AFTERNOON -> Icons.Filled.WbTwilight
        DayPeriod.EVENING -> Icons.Filled.NightsStay
        DayPeriod.NIGHT -> Icons.Filled.Bedtime
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(20.dp))
                .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onOpenSettings()
                }
                // Abstand, sonst schneidet die runde Ecke den letzten Buchstaben des Grußes an
                .padding(top = 4.dp, end = 6.dp, bottom = 4.dp),
        ) {
            Surface(
                modifier = Modifier.size(56.dp),
                shape = MaterialShapes.Cookie9Sided.toShape(),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                if (!user?.imageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = user.imageUrl,
                        contentDescription = user.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.Filled.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            Spacer(Modifier.width(14.dp))

            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = periodIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    FittingLabel(
                        text = greetingInfo.greeting.uppercase(),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = user?.displayName ?: "Expressify",
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    color = MaterialTheme.colorScheme.onBackground,
                    // Neben den Knöpfen ist wenig Platz: Der Name wird kleiner, bevor er abgeschnitten wird
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 16.sp,
                        maxFontSize = MaterialTheme.typography.headlineMediumEmphasized.fontSize,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${greetingInfo.subtitle} • v$installedVersion",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (isUpdateAvailable) {
                FilledTonalIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onCheckForUpdates()
                    },
                    shapes = IconButtonDefaults.shapes(
                        shape = CircleShape,
                        pressedShape = RoundedCornerShape(12.dp),
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = texts.updateAvailable.fill("version" to installedVersion),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            FilledTonalIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onOpenSettings()
                },
                shapes = IconButtonDefaults.shapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(12.dp),
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = strings.settings,
                )
            }

            FilledTonalIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onOpenDiagnostics()
                },
                shapes = IconButtonDefaults.shapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(12.dp),
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.BugReport,
                    contentDescription = strings.diagnostics,
                )
            }

            FilledTonalIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onLogout()
                },
                shapes = IconButtonDefaults.shapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(12.dp),
                ),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Logout,
                    contentDescription = strings.logout,
                )
            }
        }
    }
}

/**
 * Asymmetrisches Bento-Grid:
 * - Links eine große Hero-Kachel (236.dp hoch) mit expressivem `SplitButton`
 * - Rechts zwei gestapelte Kompakt-Kacheln mit kontrastierenden Eck-Radien
 * - Darunter eine zweispaltige Expressive-Pill-Zeile für Track 4 & 5
 */
@Composable
private fun RecentlyPlayedBentoGrid(
    tracks: List<Track>,
    currentPlayingTrackUri: String?,
    isPlaying: Boolean,
    likedTrackIds: Set<String>,
    onPlayTrack: (Track) -> Unit,
    onShuffleAll: () -> Unit,
    onToggleLike: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit = {},
    onAddToPlaylist: ((Track) -> Unit)? = null,
) {
    val hero = tracks.first()
    val sidePair = tracks.drop(1).take(2)
    val bottomPair = tracks.drop(3).take(2)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(236.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Hero Bento-Card (links)
            BentoHeroTrackCard(
                track = hero,
                isPlaying = isPlaying && hero.uri == currentPlayingTrackUri,
                isLiked = hero.id in likedTrackIds,
                onPlay = { onPlayTrack(hero) },
                onShuffle = onShuffleAll,
                onToggleLike = { onToggleLike(hero) },
                onAddToQueue = { onAddToQueue(hero) },
                onAddToPlaylist = onAddToPlaylist,
                modifier = Modifier
                    .weight(1.18f)
                    .fillMaxHeight(),
            )

            // Gestapelte Seiten-Kacheln (rechts)
            if (sidePair.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    sidePair.forEachIndexed { idx, track ->
                        BentoCompactTrackCard(
                            track = track,
                            isPlaying = track.uri == currentPlayingTrackUri,
                            isLiked = track.id in likedTrackIds,
                            shape = if (idx == 0) {
                                RoundedCornerShape(
                                    topStart = 28.dp,
                                    topEnd = 32.dp,
                                    bottomStart = 16.dp,
                                    bottomEnd = 28.dp,
                                )
                            } else {
                                RoundedCornerShape(
                                    topStart = 16.dp,
                                    topEnd = 28.dp,
                                    bottomStart = 28.dp,
                                    bottomEnd = 32.dp,
                                )
                            },
                            onClick = { onPlayTrack(track) },
                            onToggleLike = { onToggleLike(track) },
                            onAddToQueue = { onAddToQueue(track) },
                            onAddToPlaylist = onAddToPlaylist,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }
                }
            }
        }

        if (bottomPair.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                bottomPair.forEach { track ->
                    BentoPillTrackCard(
                        track = track,
                        isPlaying = track.uri == currentPlayingTrackUri,
                        isLiked = track.id in likedTrackIds,
                        onClick = { onPlayTrack(track) },
                        onToggleLike = { onToggleLike(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        onAddToPlaylist = onAddToPlaylist,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeTrackLongPressMenu(
    expanded: Boolean,
    track: Track,
    isLiked: Boolean,
    onDismiss: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: ((Track) -> Unit)?,
    onToggleLike: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val strings = LocalAppStrings.current
    ExpressiveDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        ExpressiveMenuItem(
            text = strings.addToQueue,
            icon = Icons.AutoMirrored.Rounded.QueueMusic,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onDismiss()
                onAddToQueue()
            },
        )
        if (onAddToPlaylist != null) {
            ExpressiveMenuItem(
                text = strings.addToPlaylist,
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onDismiss()
                    onAddToPlaylist(track)
                },
            )
        }
        SongMenuItems(track = track, onClose = onDismiss)
        ExpressiveMenuItem(
            text = if (isLiked) strings.playlistTexts.removeFromLiked else strings.playlistTexts.addToLiked,
            icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            highlighted = isLiked,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                onDismiss()
                onToggleLike()
            },
        )
    }
}

@Composable
private fun BentoHeroTrackCard(
    track: Track,
    isPlaying: Boolean,
    isLiked: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToQueue: () -> Unit = {},
    onAddToPlaylist: ((Track) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    var showMenu by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(34.dp))
                .combinedClickable(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onPlay()
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        showMenu = true
                    },
                ),
            shape = RoundedCornerShape(34.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            shadowElevation = 8.dp,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                ArtworkImage(
                    imageUrl = track.imageUrl,
                    contentDescription = track.name,
                    shape = RoundedCornerShape(34.dp),
                    modifier = Modifier.fillMaxSize(),
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.25f),
                                    Color.Black.copy(alpha = 0.84f),
                                ),
                            ),
                        ),
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = if (isPlaying) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)
                            },
                            shape = RoundedCornerShape(50),
                        ) {
                            Text(
                                text = if (isPlaying) LocalAppStrings.current.nowPlayingBadge else LocalAppStrings.current.recentBadge,
                                style = MaterialTheme.typography.labelSmallEmphasized,
                                color = if (isPlaying) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }

                        ExpressiveLikeButton(
                            isLiked = isLiked,
                            onToggle = onToggleLike,
                            tintUnliked = Color.White,
                        )
                    }

                    Column {
                        Text(
                            text = track.name,
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = track.artistLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(10.dp))
                        ExpressivePlayShuffleSplitButton(
                            onPlayClick = onPlay,
                            onShuffleClick = onShuffle,
                            playLabel = LocalAppStrings.current.play,
                        )
                    }
                }
            }
        }

        HomeTrackLongPressMenu(
            expanded = showMenu,
            track = track,
            isLiked = isLiked,
            onDismiss = { showMenu = false },
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onToggleLike = onToggleLike,
        )
    }
}

@Composable
private fun BentoCompactTrackCard(
    track: Track,
    isPlaying: Boolean,
    isLiked: Boolean = false,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    onToggleLike: () -> Unit = {},
    onAddToQueue: () -> Unit = {},
    onAddToPlaylist: ((Track) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    var showMenu by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .combinedClickable(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onClick()
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        showMenu = true
                    },
                ),
            shape = shape,
            color = if (isPlaying) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    imageUrl = track.imageUrl,
                    contentDescription = track.name,
                    shape = MaterialShapes.Cookie7Sided.toShape(),
                    modifier = Modifier.size(58.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.name,
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = track.artistLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        HomeTrackLongPressMenu(
            expanded = showMenu,
            track = track,
            isLiked = isLiked,
            onDismiss = { showMenu = false },
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onToggleLike = onToggleLike,
        )
    }
}

@Composable
private fun BentoPillTrackCard(
    track: Track,
    isPlaying: Boolean,
    isLiked: Boolean = false,
    onClick: () -> Unit,
    onToggleLike: () -> Unit = {},
    onAddToQueue: () -> Unit = {},
    onAddToPlaylist: ((Track) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    var showMenu by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .combinedClickable(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onClick()
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        showMenu = true
                    },
                ),
            shape = RoundedCornerShape(24.dp),
            color = if (isPlaying) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
        ) {
            Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    imageUrl = track.imageUrl,
                    contentDescription = track.name,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(44.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.name,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.artistLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        HomeTrackLongPressMenu(
            expanded = showMenu,
            track = track,
            isLiked = isLiked,
            onDismiss = { showMenu = false },
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onToggleLike = onToggleLike,
        )
    }
}

@Composable
private fun TopTrackExpressiveCard(
    rank: Int,
    track: Track,
    isPlaying: Boolean,
    isLiked: Boolean,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToQueue: () -> Unit = {},
    onAddToPlaylist: ((Track) -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    var showMenu by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(
        topStart = 32.dp,
        topEnd = 20.dp,
        bottomStart = 20.dp,
        bottomEnd = 32.dp,
    )

    Box {
        Surface(
            modifier = Modifier
                .width(184.dp)
                .clip(cardShape)
                .combinedClickable(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onClick()
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        showMenu = true
                    },
                ),
            shape = cardShape,
            color = if (isPlaying) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    ArtworkImage(
                        imageUrl = track.imageUrl,
                        contentDescription = track.name,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(152.dp),
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = MaterialShapes.Sunny.toShape(),
                        modifier = Modifier
                            .padding(8.dp)
                            .size(34.dp)
                            .align(Alignment.TopStart),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text(
                                text = "#$rank",
                                style = MaterialTheme.typography.labelSmallEmphasized,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(36.dp),
                    ) {
                        ExpressiveLikeButton(
                            isLiked = isLiked,
                            onToggle = onToggleLike,
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Text(
                    text = track.name,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artistLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        HomeTrackLongPressMenu(
            expanded = showMenu,
            track = track,
            isLiked = isLiked,
            onDismiss = { showMenu = false },
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onToggleLike = onToggleLike,
        )
    }
}

@Composable
private fun PlaylistCarouselCard(
    playlist: Playlist,
    alternateShape: Boolean,
    onClick: () -> Unit,
    onQuickPlay: () -> Unit,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    val shape = if (alternateShape) {
        RoundedCornerShape(topStart = 22.dp, topEnd = 36.dp, bottomStart = 36.dp, bottomEnd = 22.dp)
    } else {
        RoundedCornerShape(topStart = 36.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 36.dp)
    }

    Surface(
        modifier = Modifier
            .width(196.dp)
            .clip(shape)
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Box(modifier = Modifier.fillMaxWidth()) {
                ArtworkImage(
                    imageUrl = playlist.imageUrl,
                    contentDescription = playlist.name,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(164.dp),
                )

                FilledIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onQuickPlay()
                    },
                    shapes = IconButtonDefaults.shapes(
                        shape = MaterialShapes.Cookie9Sided.toShape(),
                        pressedShape = CircleShape,
                    ),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .size(44.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = texts.playPlaylist,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = texts.songCount(playlist.trackCount) +
                    (playlist.ownerName?.let { " • $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String,
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PodcastResumeCard(
    episode: PodcastEpisode,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    val strings = LocalAppStrings.current
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
        },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.width(260.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ArtworkImage(
                    imageUrl = episode.imageUrl,
                    contentDescription = episode.name,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(54.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = episode.name,
                        style = MaterialTheme.typography.titleSmall,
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
            }

            Spacer(Modifier.height(10.dp))

            if (episode.progress > 0.02f) {
                LinearProgressIndicator(
                    progress = { episode.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val durText = if (episode.resumePositionMs > 10_000L && !episode.fullyPlayed) {
                    strings.formatRemaining(strings.hoursAndMinutes(episode.remainingMs))
                } else {
                    strings.hoursAndMinutes(episode.durationMs)
                }
                Text(
                    text = durText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onPlay()
                    },
                    shape = CircleShape,
                    color = if (isPlaying) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) texts.pauseAction else texts.resumeAction,
                            tint = if (isPlaying) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FollowedShowCard(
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
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.width(148.dp),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            ArtworkImage(
                imageUrl = show.imageUrl,
                contentDescription = show.name,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .size(128.dp)
                    .clip(RoundedCornerShape(16.dp)),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = show.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (show.publisher.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = show.publisher,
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
private fun NewEpisodeRow(
    episode: PodcastEpisode,
    isPlaying: Boolean,
    isSaved: Boolean,
    onPlay: () -> Unit,
    onToggleSave: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
        },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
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
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(54.dp),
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
                Spacer(Modifier.height(2.dp))
                val date = LocalAppStrings.current.releaseDateText(episode.releaseDate)
                val dur = LocalAppStrings.current.hoursAndMinutes(episode.durationMs)
                Text(
                    text = listOf(date, dur).filter { it.isNotBlank() }.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                        onToggleSave()
                    },
                    shape = CircleShape,
                    color = Color.Transparent,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            contentDescription = if (isSaved) texts.saved else texts.save,
                            tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onPlay()
                    },
                    shape = CircleShape,
                    color = if (isPlaying) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) texts.pauseAction else texts.playAction,
                            tint = if (isPlaying) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PodcastEmptyNoticeCard(
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = MaterialShapes.Cookie9Sided.toShape(),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(52.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Filled.Podcasts,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.noPodcastsYet,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = strings.noPodcastsHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SuggestedShowCard(
    show: PodcastShow,
    isFollowed: Boolean,
    onOpen: () -> Unit,
    onToggleFollow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = modifier
            .width(184.dp)
            .clip(RoundedCornerShape(26.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onOpen()
            },
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            ArtworkImage(
                imageUrl = show.imageUrl,
                contentDescription = show.name,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp),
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
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                    onToggleFollow()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp),
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (isFollowed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = if (isFollowed) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Icon(
                    imageVector = if (isFollowed) Icons.Filled.Check else Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = LocalAppStrings.current.followLabel(isFollowed),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}
