package com.spotify.expressive.ui.link

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavController
import com.spotify.expressive.domain.link.SpotifyLink
import com.spotify.expressive.domain.link.SpotifyLinkType
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.ProfileType
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.components.EpisodeDetailSheet
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.isShowing
import com.spotify.expressive.ui.navigation.AlbumDetailRoute
import com.spotify.expressive.ui.navigation.PlaylistDetailRoute
import com.spotify.expressive.ui.navigation.PodcastShowRoute
import com.spotify.expressive.ui.navigation.ProfileDetailRoute
import com.spotify.expressive.ui.song.LoadingDialog

/** Ladeanzeige, Sheets und Seitenwechsel für das, was andere Apps an Expressify geteilt haben. */
@Composable
internal fun SharedLinkHost(
    uiState: SharedLinkUiState,
    playerState: PlayerUiState,
    onOpenPage: (SpotifyLink) -> Unit,
    onSearch: (String) -> Unit,
    onMessage: (SharedLinkUiState.Message) -> Unit,
    onPlayTrack: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onPlayEpisode: (PodcastEpisode) -> Unit,
    onSeekToMs: (Long) -> Unit,
    onToggleEpisodeSaved: (PodcastEpisode) -> Unit,
    onDismiss: () -> Unit,
) {
    LaunchedEffect(uiState) {
        when (uiState) {
            is SharedLinkUiState.Page -> {
                onDismiss()
                onOpenPage(uiState.link)
            }
            is SharedLinkUiState.Search -> {
                onDismiss()
                onSearch(uiState.query)
            }
            is SharedLinkUiState.Message -> {
                onDismiss()
                onMessage(uiState)
            }
            else -> Unit
        }
    }

    when (uiState) {
        SharedLinkUiState.Loading -> LoadingDialog(
            text = LocalAppStrings.current.featureTexts.openingLink,
            onCancel = onDismiss,
        )
        is SharedLinkUiState.Song -> SharedSongSheet(
            track = uiState.track,
            artists = uiState.artists,
            onPlay = { onPlayTrack(uiState.track) },
            onAddToQueue = { onAddToQueue(uiState.track) },
            onAddToPlaylist = { onAddToPlaylist(uiState.track) },
            onDismiss = onDismiss,
        )
        is SharedLinkUiState.Episode -> EpisodeDetailSheet(
            episode = uiState.episode,
            isPlaying = playerState.isPlaying,
            isCurrentPlaying = playerState.trackUri == uiState.episode.uri,
            isSaved = uiState.episode.isSaved,
            onPlayEpisode = onPlayEpisode,
            onSeekToMs = onSeekToMs,
            onToggleSave = onToggleEpisodeSaved,
            onOpenShow = { showId -> onOpenPage(SpotifyLink(SpotifyLinkType.SHOW, showId)) },
            onDismiss = onDismiss,
        )
        else -> Unit
    }
}

/** Öffnet die vorhandene Seite zu einem Link, außer sie liegt schon vorn. */
internal fun NavController.openSharedPage(link: SpotifyLink) {
    when (link.type) {
        SpotifyLinkType.ALBUM ->
            if (!isShowing<AlbumDetailRoute> { it.albumId == link.id }) navigate(AlbumDetailRoute(albumId = link.id))
        SpotifyLinkType.PLAYLIST ->
            if (!isShowing<PlaylistDetailRoute> { it.playlistId == link.id }) navigate(PlaylistDetailRoute(playlistId = link.id))
        SpotifyLinkType.ARTIST ->
            if (!isShowing<ProfileDetailRoute> { it.profileId == link.id }) {
                navigate(ProfileDetailRoute(profileId = link.id, profileType = ProfileType.ARTIST.name))
            }
        SpotifyLinkType.SHOW ->
            if (!isShowing<PodcastShowRoute> { it.showId == link.id }) navigate(PodcastShowRoute(showId = link.id))
        // Songs und Folgen haben keine eigene Seite, sie erscheinen als Sheet
        SpotifyLinkType.TRACK, SpotifyLinkType.EPISODE -> Unit
    }
}
