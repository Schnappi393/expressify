@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.spotify.expressive.ui.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.ProfileType
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.blocklist.ArtistBlockMenu
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.TrackListSkeleton
import com.spotify.expressive.ui.components.ExpressivePlayShuffleSplitButton
import com.spotify.expressive.ui.components.ExpressivePullToRefreshBox
import com.spotify.expressive.ui.components.SongMenuPage
import com.spotify.expressive.ui.components.TrackRowItem
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.theme.AlbumColors
import com.spotify.expressive.ui.theme.AlbumPaletteExtractor
import java.util.Locale

private val LEADING_AUDIENCE_NUMBER = Regex("""^\s*\d[\d.,\u00A0\u202F ]*(?:(?:Mio\.|Mln|mi\b|M\b|K\b))?""")

private enum class DiscographyFilter {
    ALL,
    ALBUMS,
    SINGLES,
}

/**
 * Vollständige Spotify-Künstler- & Profil-Ansicht (`ProfileDetailScreen`):
 * 1. **Expressiver Hero-Header** mit Avatar, Verifiziert-Badge, Popularitäts-Index, Follower-Zähler,
 *    Genre-Chips, Quick-Stats & `ExpressivePlayShuffleSplitButton`
 * 2. **"Gelikt von dir"**-Banner (falls Songs des Künstlers in deinen Lieblingssongs sind)
 * 3. **"Neueste Veröffentlichung"**-Highlight-Card
 * 4. **"Beliebte Songs"** (Top 5 mit "Alle anzeigen / Weniger anzeigen"-Toggle)
 * 5. **"Diskografie"** mit interaktiven Filter-Tabs (`Alle`, `Alben`, `Singles & EPs`)
 * 6. **"Erscheint auf & Features"** (Kollaborationen & Compilations)
 * 7. **"Auf Playlists zu finden"** (*This Is …*, Radio & Community-Playlists)
 * 8. **"Fans hören auch & Feature-Partner"** (direkt anklickbare Künstler-Profile)
 * 9. **"Über [Künstler]"**-Steckbrief-Karte am Seitenende
 */
@Composable
fun ProfileDetailScreen(
    uiState: ProfileDetailUiState,
    currentPlayingTrackUri: String?,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onPlayAll: (shuffle: Boolean) -> Unit,
    onPlayTrackAtIndex: (Track, Int) -> Unit,
    onPlayCustomTracks: (List<Track>, Int) -> Unit = { _, _ -> },
    onPlayLikedTracks: (List<Track>) -> Unit = { onPlayCustomTracks(it, 0) },
    onToggleLike: (Track) -> Unit,
    onToggleFollow: () -> Unit = {},
    onOpenPlaylist: (Playlist) -> Unit,
    onPlayPlaylist: (Playlist) -> Unit,
    onPlayAlbum: (Album) -> Unit,
    onOpenAlbum: (Album) -> Unit = onPlayAlbum,
    onOpenDiscography: () -> Unit = {},
    onOpenProfile: (FollowedProfile) -> Unit = {},
    onRetry: () -> Unit,
    onAddToPlaylist: ((Track) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val texts = LocalAppStrings.current.browseTexts
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val settings = LocalAppSettings.current
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    // Dynamische Farb-Extraktion aus dem Künstler-Profilbild über die bestehende Palette-Pipeline (LruCache + 128px Downsampling)
    val artistPalette by produceState<AlbumColors?>(initialValue = null, key1 = uiState.imageUrl) {
        value = AlbumPaletteExtractor.extract(context, uiState.imageUrl)
    }

    val backgroundColor = MaterialTheme.colorScheme.background
    val fallbackContainer = MaterialTheme.colorScheme.primaryContainer

    val targetTopColor = remember(artistPalette, backgroundColor, fallbackContainer) {
        val rawAccent = artistPalette?.let { colors ->
            lerp(colors.darkVibrant, colors.vibrant, 0.42f)
        } ?: fallbackContainer
        // Kontrastsichere Mischung mit dem dunklen App-Hintergrund (Edge-to-Edge bis unter die Statusleiste)
        lerp(backgroundColor, rawAccent, 0.62f)
    }
    val targetMidColor = remember(artistPalette, backgroundColor, fallbackContainer) {
        val rawMid = artistPalette?.let { colors ->
            lerp(colors.darkMuted, colors.dominant, 0.35f)
        } ?: fallbackContainer
        lerp(backgroundColor, rawMid, 0.24f)
    }

    val animatedTopColor by animateColorAsState(
        targetValue = targetTopColor,
        animationSpec = tween(durationMillis = 550),
        label = "artistHeroTopColor",
    )
    val animatedMidColor by animateColorAsState(
        targetValue = targetMidColor,
        animationSpec = tween(durationMillis = 550),
        label = "artistHeroMidColor",
    )

    var showAllTopTracks by rememberSaveable(uiState.profileId) { mutableStateOf(false) }
    var showLikedTracksExpanded by rememberSaveable(uiState.profileId) { mutableStateOf(false) }
    var discographyFilter by rememberSaveable(uiState.profileId) { mutableStateOf(DiscographyFilter.ALL) }

    val menuPage = remember(uiState.profileId, uiState.profileType, uiState.name) {
        if (uiState.profileType == ProfileType.ARTIST) {
            SongMenuPage(artistId = uiState.profileId, artistName = uiState.name)
        } else {
            SongMenuPage()
        }
    }
    val latestRelease = remember(uiState.albums) { uiState.albums.firstOrNull() }
    val filteredAlbums = remember(uiState.albums, discographyFilter) {
        when (discographyFilter) {
            DiscographyFilter.ALL -> uiState.albums
            DiscographyFilter.ALBUMS -> uiState.albums.filter { it.albumType == "album" }
            DiscographyFilter.SINGLES -> uiState.albums.filter { it.albumType == "single" || it.albumType == "ep" }
        }.ifEmpty { uiState.albums }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor),
    ) {
        // Nahtloser, weich animierter Edge-to-Edge-Verlauf ohne harte Kanten oder abgeschnittene Boxen
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to animatedTopColor,
                        0.28f to animatedMidColor,
                        0.55f to backgroundColor.copy(alpha = 0.96f),
                        1.0f to backgroundColor,
                    ),
                ),
        )

        val hasProfileContent = uiState.topTracks.isNotEmpty() || uiState.albums.isNotEmpty() || uiState.playlists.isNotEmpty()
        ExpressivePullToRefreshBox(
            isRefreshing = uiState.isLoading && hasProfileContent,
            onRefresh = onRetry,
            modifier = Modifier.fillMaxSize(),
        ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = statusBarTopPadding + 10.dp,
                bottom = bottomContentPadding + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Hero-Header
            item(key = "header") {
                ProfileHeaderSection(
                    uiState = uiState,
                    expressiveShapes = settings.expressiveShapes,
                    onBack = {
                        if (settings.hapticFeedbackEnabled) {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        }
                        onBack()
                    },
                    onPlay = { onPlayAll(false) },
                    onShuffle = { onPlayAll(true) },
                    onToggleFollow = {
                        if (settings.hapticFeedbackEnabled) {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        }
                        onToggleFollow()
                    },
                )
            }

        if (uiState.isLoading && uiState.topTracks.isEmpty() && uiState.playlists.isEmpty() && uiState.albums.isEmpty()) {
            item(key = "loading") {
                TrackListSkeleton(
                    count = 5,
                    horizontalPadding = 16.dp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        if (uiState.errorMessage != null && uiState.topTracks.isEmpty() && uiState.playlists.isEmpty()) {
            item(key = "error") {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = uiState.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onRetry) {
                            Text(texts.reload)
                        }
                    }
                }
            }
        }

        // 2. "Gelikt von dir"-Sektion (wie auf Spotify direkt unter dem Künstler-Header)
        if (uiState.profileType == ProfileType.ARTIST && uiState.likedArtistTracks.isNotEmpty()) {
            item(key = "liked_by_artist") {
                ArtistLikedSongsBanner(
                    artistName = uiState.name,
                    artistImageUrl = uiState.imageUrl,
                    likedCount = uiState.likedArtistTracks.size,
                    isExpanded = showLikedTracksExpanded,
                    onToggleExpand = { showLikedTracksExpanded = !showLikedTracksExpanded },
                    onPlayLiked = { onPlayLikedTracks(uiState.likedArtistTracks) },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }

            if (showLikedTracksExpanded) {
                itemsIndexed(
                    items = uiState.likedArtistTracks,
                    key = { idx, track -> "liked_artist_track_${track.id}_$idx" },
                    contentType = { _, _ -> "liked_artist_track" },
                ) { index, track ->
                    TrackRowItem(
                        track = track,
                        isPlayingThisTrack = track.uri == currentPlayingTrackUri,
                        isLiked = track.id in uiState.likedTrackIds,
                        indexBadge = index + 1,
                        onClick = { onPlayCustomTracks(uiState.likedArtistTracks, index) },
                        onLikeToggle = { onToggleLike(track) },
                        onAddToPlaylist = onAddToPlaylist,
                        menuPage = menuPage,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }

        // 3. "Neueste Veröffentlichung" Highlight-Card (für Künstler)
        if (uiState.profileType == ProfileType.ARTIST && latestRelease != null) {
            item(key = "latest_release") {
                LatestReleaseHighlightCard(
                    album = latestRelease,
                    onOpen = { onOpenAlbum(latestRelease) },
                    onPlay = { onPlayAlbum(latestRelease) },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }

        // 4. Beliebte Songs / Top-Tracks (Top 5 mit "Alle anzeigen"-Toggle wie auf Spotify)
        if (uiState.topTracks.isNotEmpty()) {
            item(key = "top_tracks_title") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (uiState.profileType == ProfileType.ARTIST) {
                            texts.popularSongs
                        } else {
                            texts.topSongsFromPlaylists
                        },
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = texts.songCount(uiState.topTracks.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            val visibleTracks = if (showAllTopTracks) {
                uiState.topTracks
            } else {
                uiState.topTracks.take(5)
            }

            itemsIndexed(
                items = visibleTracks,
                key = { idx, track -> "profile_track_${track.id}_$idx" },
                contentType = { _, _ -> "profile_track" },
            ) { index, track ->
                TrackRowItem(
                    track = track,
                    isPlayingThisTrack = track.uri == currentPlayingTrackUri,
                    isLiked = track.id in uiState.likedTrackIds,
                    indexBadge = index + 1,
                    onClick = { onPlayTrackAtIndex(track, index) },
                    onLikeToggle = { onToggleLike(track) },
                    onAddToPlaylist = onAddToPlaylist,
                    menuPage = menuPage,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            if (uiState.topTracks.size > 5) {
                item(key = "top_tracks_expand_btn") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        FilledTonalButton(
                            onClick = {
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                }
                                showAllTopTracks = !showAllTopTracks
                            },
                        ) {
                            Icon(
                                imageVector = if (showAllTopTracks) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (showAllTopTracks) {
                                    texts.showLess
                                } else {
                                    texts.showAllPopular.fill("count" to uiState.topTracks.size)
                                },
                            )
                        }
                    }
                }
            }
        }

        // 5. Diskografie mit Filter-Tabs (Alben / Singles & EPs) & Navigation zur Vollständigen Diskografie
        if (uiState.albums.isNotEmpty()) {
            item(key = "discography_section") {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = uiState.profileType == ProfileType.ARTIST) {
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                }
                                onOpenDiscography()
                            }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = texts.discography,
                                style = MaterialTheme.typography.titleLargeEmphasized,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = texts.releaseCount(uiState.albums.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (uiState.profileType == ProfileType.ARTIST) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = texts.showAll,
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = texts.showAllReleases,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Filter-Chips: Alle | Alben | Singles & EPs
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DiscographyFilter.entries.forEach { filter ->
                            val selected = discographyFilter == filter
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                        }
                                        discographyFilter = filter
                                    },
                                shape = RoundedCornerShape(50),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                            ) {
                                Text(
                                    text = when (filter) {
                                        DiscographyFilter.ALL -> strings.all
                                        DiscographyFilter.ALBUMS -> texts.albumsFilter
                                        DiscographyFilter.SINGLES -> texts.filterSinglesEps
                                    },
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(
                            items = filteredAlbums,
                            key = { _, album -> "profile_album_${album.id}" },
                            contentType = { _, _ -> "profile_album" },
                        ) { _, album ->
                            ProfileAlbumCard(
                                album = album,
                                onOpen = { onOpenAlbum(album) },
                                onPlay = { onPlayAlbum(album) },
                            )
                        }
                    }
                }
            }
        }

        // 6. "Erscheint auf & Features" (Appears On)
        if (uiState.appearsOnAlbums.isNotEmpty()) {
            item(key = "appears_on_section") {
                Column {
                    Text(
                        text = texts.appearsOn,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Text(
                        text = texts.appearsOnSub.fill("name" to uiState.name),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.appearsOnAlbums,
                            key = { _, album -> "appears_on_${album.id}" },
                            contentType = { _, _ -> "appears_on_album" },
                        ) { _, album ->
                            ProfileAlbumCard(
                                album = album,
                                onOpen = { onOpenAlbum(album) },
                                onPlay = { onPlayAlbum(album) },
                            )
                        }
                    }
                }
            }
        }

        // 7. Öffentliche Playlists / "Auf Playlists zu finden"
        if (uiState.playlists.isNotEmpty()) {
            item(key = "playlists_title") {
                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    Text(
                        text = if (uiState.profileType == ProfileType.ARTIST) {
                            texts.foundOnPlaylists
                        } else {
                            texts.publicPlaylists.fill("count" to uiState.playlists.size)
                        },
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (uiState.profileType == ProfileType.ARTIST) {
                        Text(
                            text = texts.artistPlaylistsSub.fill("name" to uiState.name),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (uiState.profileType == ProfileType.ARTIST) {
                item(key = "artist_playlists_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.playlists,
                            key = { _, p -> "artist_playlist_${p.id}" },
                            contentType = { _, _ -> "artist_playlist" },
                        ) { _, playlist ->
                            ArtistFeaturedPlaylistCard(
                                playlist = playlist,
                                onOpen = { onOpenPlaylist(playlist) },
                                onPlay = { onPlayPlaylist(playlist) },
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = uiState.playlists,
                    key = { _, p -> "profile_playlist_${p.id}" },
                    contentType = { _, _ -> "profile_playlist" },
                ) { _, playlist ->
                    ProfilePlaylistCard(
                        playlist = playlist,
                        onOpen = { onOpenPlaylist(playlist) },
                        onPlay = { onPlayPlaylist(playlist) },
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
        }

        // 8. "Fans hören auch & Feature-Partner" (Ähnliche Künstler)
        if (uiState.relatedArtists.isNotEmpty()) {
            item(key = "related_artists_section") {
                Column {
                    Text(
                        text = texts.fansAlsoLike,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Text(
                        text = texts.relatedArtistsSub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.relatedArtists,
                            key = { _, artist -> "related_artist_${artist.id}" },
                            contentType = { _, _ -> "related_artist" },
                        ) { _, artist ->
                            RelatedArtistCard(
                                artist = artist,
                                expressiveShapes = settings.expressiveShapes,
                                onClick = { onOpenProfile(artist) },
                            )
                        }
                    }
                }
            }
        }

        // 9. "Über [Künstler]"-Steckbrief-Karte am Seitenende (wie auf Spotify)
        if (uiState.profileType == ProfileType.ARTIST) {
                item(key = "artist_about_card") {
                    ArtistAboutCard(
                        uiState = uiState,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun ProfileHeaderSection(
    uiState: ProfileDetailUiState,
    expressiveShapes: Boolean,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onToggleFollow: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val texts = LocalAppStrings.current.browseTexts
    val formattedFollowers = remember(uiState.followersCount, texts) {
        uiState.followersCount?.takeIf { it > 0 }?.let(texts::followerCount)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = onBack,
                shapes = IconButtonDefaults.shapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(12.dp),
                ),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = strings.back,
                )
            }

            if (uiState.profileType == ProfileType.ARTIST) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Button(
                        onClick = onToggleFollow,
                        colors = if (uiState.isFollowing) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        } else {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            )
                        },
                        shape = RoundedCornerShape(50),
                    ) {
                        Icon(
                            imageVector = if (uiState.isFollowing) Icons.Filled.Check else Icons.Filled.PersonAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = strings.followLabel(uiState.isFollowing),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                    ArtistBlockMenu(
                        artist = PlayerArtistRef(id = uiState.profileId, name = uiState.name),
                        imageUrl = uiState.imageUrl,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(144.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.42f),
                                    Color.Transparent,
                                ),
                            ),
                            shape = CircleShape,
                        ),
                )
                ArtworkImage(
                    imageUrl = uiState.imageUrl,
                    contentDescription = uiState.name,
                    shape = if (expressiveShapes) {
                        MaterialShapes.Cookie9Sided.toShape()
                    } else {
                        CircleShape
                    },
                    modifier = Modifier.size(132.dp),
                )
            }

            Spacer(Modifier.width(18.dp))

            Column(modifier = Modifier.weight(1f)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(50),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (uiState.profileType == ProfileType.ARTIST) {
                                Icon(
                                    imageVector = Icons.Filled.Verified,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(
                                text = if (uiState.profileType == ProfileType.ARTIST) texts.verified else texts.spotifyProfile,
                                style = MaterialTheme.typography.labelSmallEmphasized,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }

                    val totalReleases = uiState.albums.size
                    if (totalReleases > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(50),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Album,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(13.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = texts.releaseCount(totalReleases),
                                    style = MaterialTheme.typography.labelSmallEmphasized,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                Text(
                    text = uiState.name,
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                val primaryAudienceText = when {
                    !uiState.listenersLabel.isNullOrBlank() -> uiState.listenersLabel
                    formattedFollowers != null -> formattedFollowers
                    else -> null
                }
                if (primaryAudienceText != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = primaryAudienceText,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                val secondaryMetaParts = buildList {
                    val releaseCount = uiState.albums.size
                    if (releaseCount > 0) {
                        add(texts.releaseCount(releaseCount))
                    }
                    if (uiState.topTracks.isNotEmpty()) {
                        add(texts.topSongCount(uiState.topTracks.size))
                    }
                    if (isEmpty() && uiState.subtitle.isNotBlank() && uiState.subtitle != primaryAudienceText) {
                        add(uiState.subtitle)
                    }
                }
                if (secondaryMetaParts.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = secondaryMetaParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Genre-Pills für Künstler
        if (uiState.genres.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                uiState.genres.take(5).forEach { genre ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(
                            text = genre.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.GERMAN) else it.toString() },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        ExpressivePlayShuffleSplitButton(
            onPlayClick = onPlay,
            onShuffleClick = onShuffle,
            playLabel = if (uiState.profileType == ProfileType.ARTIST) {
                texts.playArtist
            } else {
                texts.playProfileMusic
            },
        )
    }
}

@Composable
private fun ArtistLikedSongsBanner(
    artistName: String,
    artistImageUrl: String?,
    likedCount: Int,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onPlayLiked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onToggleExpand()
            },
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(contentAlignment = Alignment.BottomEnd) {
                ArtworkImage(
                    imageUrl = artistImageUrl,
                    contentDescription = artistName,
                    shape = CircleShape,
                    modifier = Modifier.size(52.dp),
                )
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = CircleShape,
                    modifier = Modifier.size(22.dp),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = texts.likedByYou(likedCount),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = (if (isExpanded) texts.likedByTapHide else texts.likedByTapShow).fill("artist" to artistName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(8.dp))

            FilledIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onPlayLiked()
                },
                shapes = IconButtonDefaults.shapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(12.dp),
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = texts.playLikedByArtist,
                )
            }
        }
    }
}

@Composable
private fun LatestReleaseHighlightCard(
    album: Album,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    val typeLabel = when (album.albumType) {
        "single" -> texts.badgeSingle
        "ep" -> texts.badgeEp
        else -> texts.badgeAlbum
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onOpen()
            },
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                imageUrl = album.imageUrl,
                contentDescription = album.name,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.size(84.dp),
            )

            Spacer(Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = texts.latestRelease.fill("year" to (album.releaseYear ?: texts.yearNew)),
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = album.name,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "$typeLabel • ${texts.songCount(album.totalTracks)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.width(10.dp))

            FilledIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onPlay()
                },
                shapes = IconButtonDefaults.shapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(14.dp),
                ),
                modifier = Modifier.size(46.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = texts.playRelease,
                )
            }
        }
    }
}

@Composable
private fun ProfilePlaylistCard(
    playlist: Playlist,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onOpen()
            },
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                imageUrl = playlist.imageUrl,
                contentDescription = playlist.name,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.size(64.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = texts.playlistByOwner.fill(
                        "songs" to texts.songCount(playlist.trackCount),
                        "owner" to (playlist.ownerName ?: "Spotify"),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onPlay()
                },
                shapes = IconButtonDefaults.shapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(12.dp),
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
private fun ArtistFeaturedPlaylistCard(
    playlist: Playlist,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(26.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onOpen()
            },
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Box(contentAlignment = Alignment.BottomEnd) {
                ArtworkImage(
                    imageUrl = playlist.imageUrl,
                    contentDescription = playlist.name,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                )
                FilledIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onPlay()
                    },
                    modifier = Modifier
                        .padding(6.dp)
                        .size(36.dp),
                    shapes = IconButtonDefaults.shapes(
                        shape = CircleShape,
                        pressedShape = RoundedCornerShape(10.dp),
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = texts.playPlaylist,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleSmallEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = playlist.ownerName?.let { texts.byOwner.fill("owner" to it) } ?: texts.songCount(playlist.trackCount),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun ProfileAlbumCard(
    album: Album,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    subtitle: String? = null,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    val typeBadge = when (album.albumType) {
        "single" -> texts.typeSingle
        "compilation" -> texts.typeCompilation
        "appears_on" -> texts.typeFeature
        else -> texts.album
    }
    Surface(
        modifier = Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(26.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onOpen()
            },
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Box(contentAlignment = Alignment.BottomEnd) {
                ArtworkImage(
                    imageUrl = album.imageUrl,
                    contentDescription = album.name,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                )
                FilledIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onPlay()
                    },
                    modifier = Modifier
                        .padding(6.dp)
                        .size(36.dp),
                    shapes = IconButtonDefaults.shapes(
                        shape = CircleShape,
                        pressedShape = RoundedCornerShape(10.dp),
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = texts.playAlbum,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = album.name,
                style = MaterialTheme.typography.titleSmallEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle
                    ?: listOfNotNull(album.releaseYear, typeBadge, texts.songCount(album.totalTracks)).joinToString(" • "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RelatedArtistCard(
    artist: FollowedProfile,
    expressiveShapes: Boolean,
    onClick: () -> Unit,
) {
    val texts = LocalAppStrings.current.browseTexts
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
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ArtworkImage(
                imageUrl = artist.imageUrl,
                contentDescription = artist.name,
                shape = if (expressiveShapes) {
                    MaterialShapes.Cookie9Sided.toShape()
                } else {
                    CircleShape
                },
                modifier = Modifier.size(96.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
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
private fun ArtistAboutCard(
    uiState: ProfileDetailUiState,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val compactAudience = remember(uiState.followersCount, uiState.listenersLabel, texts) {
        val count = uiState.followersCount ?: 0
        when {
            count >= 1_000_000 -> texts.compactMillions(count)
            count >= 1_000 -> texts.formatNumber(count)
            !uiState.listenersLabel.isNullOrBlank() -> 
                // Nur die Zahl vom Anfang übernehmen, unabhängig von der Sprache des Begleittexts
                LEADING_AUDIENCE_NUMBER.find(uiState.listenersLabel)?.value?.trim() ?: uiState.listenersLabel
            else -> "—"
        }
    }
    val audienceLabel = if (!uiState.listenersLabel.isNullOrBlank()) {
        texts.monthlyListeners
    } else {
        texts.followersLabel
    }
    val totalReleases = uiState.albums.size

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Verified,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = texts.aboutArtist.fill("name" to uiState.name),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Icon(
                    imageVector = Icons.Filled.Album,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AboutStatBox(
                    value = compactAudience,
                    label = audienceLabel,
                    modifier = Modifier.weight(1f),
                )
                AboutStatBox(
                    value = "$totalReleases",
                    label = texts.releasesLabel,
                    modifier = Modifier.weight(1f),
                )
                AboutStatBox(
                    value = "${uiState.topTracks.size}",
                    label = texts.topSongsLabel,
                    modifier = Modifier.weight(1f),
                )
            }

            if (uiState.genres.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = texts.genresLine.fill(
                        "genres" to uiState.genres.joinToString(", ") {
                            it.replaceFirstChar { c -> c.titlecase(texts.locale) }
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AboutStatBox(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}
