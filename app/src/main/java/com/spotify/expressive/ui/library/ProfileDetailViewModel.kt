package com.spotify.expressive.ui.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.ProfileType
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.navigation.ProfileDetailRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class ProfileDetailUiState(
    val profileId: String = "",
    val profileType: ProfileType = ProfileType.ARTIST,
    val name: String = "",
    val subtitle: String = "",
    val imageUrl: String? = null,
    val uri: String = "",
    val isFollowing: Boolean = false,
    val followersCount: Int? = null,
    val listenersLabel: String? = null,
    val genres: List<String> = emptyList(),
    val isLoading: Boolean = true,
    val topTracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val appearsOnAlbums: List<Album> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val relatedArtists: List<FollowedProfile> = emptyList(),
    val likedArtistTracks: List<Track> = emptyList(),
    val likedTrackIds: Set<String> = emptySet(),
    val errorMessage: String? = null,
)

class ProfileDetailViewModel(
    private val route: ProfileDetailRoute,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    private val type = runCatching { ProfileType.valueOf(route.profileType) }.getOrDefault(ProfileType.ARTIST)

    private val _uiState = MutableStateFlow(
        ProfileDetailUiState(
            profileId = route.profileId,
            profileType = type,
            name = route.initialName,
            subtitle = route.initialSubtitle,
            imageUrl = route.initialImageUrl,
            uri = if (type == ProfileType.ARTIST) {
                "spotify:artist:${route.profileId}"
            } else {
                "spotify:user:${route.profileId}"
            },
        ),
    )
    val uiState: StateFlow<ProfileDetailUiState> = _uiState.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            libraryRepository.likedChanges.collect { (trackId, liked) ->
                _uiState.update { current ->
                    val nextLiked = if (liked) current.likedTrackIds + trackId else current.likedTrackIds - trackId
                    current.copy(likedTrackIds = nextLiked)
                }
            }
        }
        viewModelScope.launch {
            libraryRepository.followChanges.collect { (artistId, followed) ->
                if (artistId == route.profileId) {
                    _uiState.update { it.copy(isFollowing = followed) }
                }
            }
        }
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            libraryRepository.profileDetail(
                profileId = route.profileId,
                type = type,
                initialName = route.initialName,
                initialImageUrl = route.initialImageUrl,
            ).onSuccess { detail ->
                val p: FollowedProfile = detail.profile
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        name = p.name.ifBlank { route.initialName },
                        subtitle = p.subtitle.ifBlank { route.initialSubtitle },
                        imageUrl = p.imageUrl ?: route.initialImageUrl,
                        uri = p.uri,
                        isFollowing = detail.isFollowing,
                        followersCount = p.followersCount,
                        listenersLabel = p.listenersLabel,
                        genres = p.genres,
                        topTracks = detail.topTracks,
                        albums = detail.albums,
                        appearsOnAlbums = detail.appearsOnAlbums,
                        playlists = detail.playlists,
                        relatedArtists = detail.relatedArtists,
                        likedArtistTracks = detail.likedArtistTracks,
                        likedTrackIds = detail.likedArtistTracks.map { t -> t.id }.toSet(),
                    )
                }

                val trackIds = detail.topTracks.map { it.id }
                if (trackIds.isNotEmpty()) {
                    val liked = libraryRepository.isLiked(trackIds)
                        .getOrDefault(emptyList())
                        .zip(trackIds)
                        .filter { (isLiked, _) -> isLiked }
                        .map { (_, id) -> id }
                        .toSet()
                    val likedTopTracks = detail.topTracks.filter { it.id in liked }
                    val mergedLikedTracks = (detail.likedArtistTracks + likedTopTracks).distinctBy { it.id }
                    _uiState.update {
                        it.copy(
                            likedTrackIds = it.likedTrackIds + liked,
                            likedArtistTracks = mergedLikedTracks,
                        )
                    }
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = currentAppStrings.errorText(error, currentAppStrings.browseTexts.profileLoadFailed),
                    )
                }
            }
        }
    }

    fun toggleFollow() {
        val current = _uiState.value
        if (current.profileType != ProfileType.ARTIST) return
        val targetFollow = !current.isFollowing
        _uiState.update { it.copy(isFollowing = targetFollow) }
        val profile = FollowedProfile(
            id = current.profileId,
            uri = current.uri,
            name = current.name,
            subtitle = current.subtitle,
            imageUrl = current.imageUrl,
            type = ProfileType.ARTIST,
            followersCount = current.followersCount,
            listenersLabel = current.listenersLabel,
            genres = current.genres,
        )
        viewModelScope.launch {
            libraryRepository.setArtistFollowed(profile, targetFollow).onFailure {
                _uiState.update { it.copy(isFollowing = !targetFollow) }
            }
        }
    }

    fun toggleLike(track: Track) {
        val currentlyLiked = track.id in _uiState.value.likedTrackIds
        val target = !currentlyLiked
        _uiState.update { current ->
            val updated = if (target) current.likedTrackIds + track.id else current.likedTrackIds - track.id
            current.copy(likedTrackIds = updated)
        }
        viewModelScope.launch {
            libraryRepository.setLiked(track.id, target).onFailure {
                _uiState.update { current ->
                    val reverted = if (currentlyLiked) current.likedTrackIds + track.id else current.likedTrackIds - track.id
                    current.copy(likedTrackIds = reverted)
                }
            }
        }
    }

    companion object {
        fun factory(
            route: ProfileDetailRoute,
            libraryRepository: LibraryRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ProfileDetailViewModel(route, libraryRepository) as T
        }
    }
}
