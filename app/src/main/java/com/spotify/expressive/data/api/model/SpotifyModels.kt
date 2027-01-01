package com.spotify.expressive.data.api.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ---------------------------------------------------------------------------------------------
// Accounts / Token
// ---------------------------------------------------------------------------------------------

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("scope") val scope: String? = null,
    @SerialName("expires_in") val expiresIn: Long = 3600,
    @SerialName("refresh_token") val refreshToken: String? = null,
)

@Serializable
data class SpotifyErrorEnvelope(
    @SerialName("error") val error: SpotifyErrorBody? = null,
)

@Serializable
data class SpotifyErrorBody(
    @SerialName("status") val status: Int = 0,
    @SerialName("message") val message: String? = null,
)

// ---------------------------------------------------------------------------------------------
// Core objects
// ---------------------------------------------------------------------------------------------

@Serializable
data class ImageDto(
    @SerialName("url") val url: String,
    @SerialName("height") val height: Int? = null,
    @SerialName("width") val width: Int? = null,
)

@Immutable
@Serializable
data class ExternalUrlsDto(
    @SerialName("spotify") val spotify: String? = null,
)

@Immutable
@Serializable
data class ExternalIdsDto(
    @SerialName("isrc") val isrc: String? = null,
)

@Immutable
@Serializable
data class CopyrightDto(
    @SerialName("text") val text: String = "",
    @SerialName("type") val type: String? = null,
)

@Serializable
data class FollowersDto(
    @SerialName("total") val total: Int = 0,
)

@Serializable
data class UserProfileDto(
    @SerialName("id") val id: String,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("email") val email: String? = null,
    @SerialName("country") val country: String? = null,
    @SerialName("product") val product: String? = null,
    @SerialName("uri") val uri: String? = null,
    @SerialName("images") val images: List<ImageDto> = emptyList(),
    @SerialName("followers") val followers: FollowersDto? = null,
    @SerialName("external_urls") val externalUrls: ExternalUrlsDto? = null,
)

@Serializable
data class ArtistDto(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String = "",
    @SerialName("uri") val uri: String? = null,
    @SerialName("images") val images: List<ImageDto> = emptyList(),
    @SerialName("genres") val genres: List<String> = emptyList(),
    @SerialName("followers") val followers: FollowersDto? = null,
    @SerialName("popularity") val popularity: Int? = null,
    @SerialName("external_urls") val externalUrls: ExternalUrlsDto? = null,
)

@Serializable
data class FollowedArtistsResponseDto(
    @SerialName("artists") val artists: CursorPagingObject<ArtistDto>? = null,
)

@Serializable
data class AlbumDto(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String = "",
    @SerialName("uri") val uri: String? = null,
    @SerialName("album_type") val albumType: String? = null,
    @SerialName("album_group") val albumGroup: String? = null,
    @SerialName("total_tracks") val totalTracks: Int = 0,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("release_date_precision") val releaseDatePrecision: String? = null,
    @SerialName("images") val images: List<ImageDto> = emptyList(),
    @SerialName("artists") val artists: List<ArtistDto> = emptyList(),
    @SerialName("external_ids") val externalIds: ExternalIdsDto? = null,
    @SerialName("external_urls") val externalUrls: ExternalUrlsDto? = null,
    @SerialName("label") val label: String? = null,
    @SerialName("copyrights") val copyrights: List<CopyrightDto> = emptyList(),
    @SerialName("popularity") val popularity: Int? = null,
    @SerialName("tracks") val tracks: PagingObject<TrackDto>? = null,
)

@Immutable
@Serializable
data class ResumePointDto(
    @SerialName("fully_played") val fullyPlayed: Boolean = false,
    @SerialName("resume_position_ms") val resumePositionMs: Long? = 0L,
)

@Immutable
@Serializable
data class ShowSimplifiedDto(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String = "",
    @SerialName("publisher") val publisher: String? = null,
    @SerialName("description") val description: String? = null,
    @SerialName("html_description") val htmlDescription: String? = null,
    @SerialName("images") val images: List<ImageDto> = emptyList(),
    @SerialName("total_episodes") val totalEpisodes: Int? = 0,
    @SerialName("media_type") val mediaType: String? = null,
    @SerialName("uri") val uri: String? = null,
    @SerialName("explicit") val explicit: Boolean = false,
    @SerialName("external_urls") val externalUrls: ExternalUrlsDto? = null,
)

@Immutable
@Serializable
data class ShowDto(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String = "",
    @SerialName("publisher") val publisher: String? = null,
    @SerialName("description") val description: String? = null,
    @SerialName("html_description") val htmlDescription: String? = null,
    @SerialName("images") val images: List<ImageDto> = emptyList(),
    @SerialName("total_episodes") val totalEpisodes: Int = 0,
    @SerialName("media_type") val mediaType: String? = null,
    @SerialName("uri") val uri: String? = null,
    @SerialName("explicit") val explicit: Boolean = false,
    @SerialName("external_urls") val externalUrls: ExternalUrlsDto? = null,
    @SerialName("episodes") val episodes: PagingObject<EpisodeSimplifiedDto>? = null,
)

@Immutable
@Serializable
data class SavedAlbumDto(
    @SerialName("added_at") val addedAt: String? = null,
    @SerialName("album") val album: AlbumDto? = null,
    @SerialName("item") val item: AlbumDto? = null,
) {
    val resolved: AlbumDto? get() = album ?: item
}

@Immutable
@Serializable
data class SavedShowDto(
    @SerialName("added_at") val addedAt: String? = null,
    @SerialName("show") val show: ShowSimplifiedDto? = null,
    @SerialName("item") val item: ShowSimplifiedDto? = null,
) {
    val resolved: ShowSimplifiedDto? get() = show ?: item
}

@Immutable
@Serializable
data class EpisodeSimplifiedDto(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String = "",
    @SerialName("description") val description: String? = null,
    @SerialName("html_description") val htmlDescription: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = 0L,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("images") val images: List<ImageDto> = emptyList(),
    @SerialName("uri") val uri: String? = null,
    @SerialName("explicit") val explicit: Boolean = false,
    @SerialName("resume_point") val resumePoint: ResumePointDto? = null,
    @SerialName("external_urls") val externalUrls: ExternalUrlsDto? = null,
)

@Immutable
@Serializable
data class EpisodeDto(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String = "",
    @SerialName("description") val description: String? = null,
    @SerialName("html_description") val htmlDescription: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = 0L,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("images") val images: List<ImageDto> = emptyList(),
    @SerialName("uri") val uri: String? = null,
    @SerialName("explicit") val explicit: Boolean = false,
    @SerialName("resume_point") val resumePoint: ResumePointDto? = null,
    @SerialName("show") val show: ShowSimplifiedDto? = null,
    @SerialName("external_urls") val externalUrls: ExternalUrlsDto? = null,
)

@Immutable
@Serializable
data class SavedEpisodeDto(
    @SerialName("added_at") val addedAt: String? = null,
    @SerialName("episode") val episode: EpisodeDto? = null,
    @SerialName("item") val item: EpisodeDto? = null,
) {
    val resolved: EpisodeDto? get() = episode ?: item
}

@Immutable
@Serializable
data class TrackDto(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String = "",
    @SerialName("uri") val uri: String? = null,
    @SerialName("type") val type: String = "track",
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("explicit") val explicit: Boolean = false,
    @SerialName("is_local") val isLocal: Boolean = false,
    @SerialName("is_playable") val isPlayable: Boolean? = null,
    @SerialName("restrictions") val restrictions: RestrictionsDto? = null,
    /** Der Song, der wirklich in der Liste steht, wenn Spotify mit `market` ein anderes Exemplar liefert. */
    @SerialName("linked_from") val linkedFrom: LinkedTrackDto? = null,
    @SerialName("popularity") val popularity: Int? = null,
    @SerialName("track_number") val trackNumber: Int? = null,
    @SerialName("album") val album: AlbumDto? = null,
    @SerialName("artists") val artists: List<ArtistDto> = emptyList(),
    @SerialName("external_ids") val externalIds: ExternalIdsDto? = null,
    @SerialName("external_urls") val externalUrls: ExternalUrlsDto? = null,
    @SerialName("show") val show: ShowSimplifiedDto? = null,
    @SerialName("images") val images: List<ImageDto> = emptyList(),
    @SerialName("description") val description: String? = null,
    @SerialName("html_description") val htmlDescription: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("resume_point") val resumePoint: ResumePointDto? = null,
)

@Immutable
@Serializable
data class RestrictionsDto(
    /** `market`, `product`, `explicit` oder etwas Neues. */
    @SerialName("reason") val reason: String? = null,
)

@Immutable
@Serializable
data class LinkedTrackDto(
    @SerialName("uri") val uri: String? = null,
)

@Immutable
@Serializable
data class PlaylistOwnerDto(
    @SerialName("id") val id: String? = null,
    @SerialName("display_name") val displayName: String? = null,
)

@Immutable
@Serializable
data class PlaylistTracksRefDto(
    @SerialName("href") val href: String? = null,
    @SerialName("total") val total: Int = 0,
    @SerialName("next") val next: String? = null,
    @SerialName("items") val items: List<PlaylistTrackDto?> = emptyList(),
)

@Immutable
@Serializable
data class PlaylistDto(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String = "",
    @SerialName("uri") val uri: String = "",
    @SerialName("description") val description: String? = null,
    @SerialName("public") val isPublic: Boolean? = null,
    @SerialName("collaborative") val collaborative: Boolean = false,
    @SerialName("snapshot_id") val snapshotId: String? = null,
    @SerialName("images") val images: List<ImageDto>? = null,
    @SerialName("owner") val owner: PlaylistOwnerDto? = null,
    /** Legacy-Feld (vor Feb. 2026). */
    @SerialName("tracks") val tracks: PlaylistTracksRefDto? = null,
    /** Neues Feld (ab Feb. 2026). */
    @SerialName("items") val items: PlaylistTracksRefDto? = null,
) {
    val trackTotal: Int get() = items?.total ?: tracks?.total ?: 0
}

@Immutable
@Serializable
data class PlaylistTrackDto(
    @SerialName("added_at") val addedAt: String? = null,
    @SerialName("is_local") val isLocal: Boolean = false,
    /** Legacy-Feld. */
    @SerialName("track") val track: TrackDto? = null,
    /** Neues Feld (ab Feb. 2026). */
    @SerialName("item") val item: TrackDto? = null,
) {
    val resolved: TrackDto? get() = item ?: track
}

@Immutable
@Serializable
data class AddTracksRequestDto(
    @SerialName("uris") val uris: List<String>,
    @SerialName("position") val position: Int? = null,
)

@Immutable
@Serializable
data class TrackUriObject(
    @SerialName("uri") val uri: String,
)

@Immutable
@Serializable
data class RemoveTracksRequest(
    @SerialName("tracks") val tracks: List<TrackUriObject>,
    @SerialName("snapshot_id") val snapshot_id: String? = null,
)

@Immutable
@Serializable
data class RemovePlaylistItemsRequest(
    @SerialName("items") val items: List<TrackUriObject>,
    @SerialName("snapshot_id") val snapshot_id: String? = null,
)

@Immutable
@Serializable
data class ReorderPlaylistItemsRequest(
    @SerialName("range_start") val rangeStart: Int,
    @SerialName("insert_before") val insertBefore: Int,
    @SerialName("range_length") val rangeLength: Int = 1,
    @SerialName("snapshot_id") val snapshotId: String? = null,
)

@Immutable
@Serializable
data class TrackUriPositionsObject(
    @SerialName("uri") val uri: String,
    @SerialName("positions") val positions: List<Int>,
)

@Immutable
@Serializable
data class RemoveTracksAtPositionsRequest(
    @SerialName("tracks") val tracks: List<TrackUriPositionsObject>,
    @SerialName("snapshot_id") val snapshotId: String? = null,
)

@Immutable
@Serializable
data class RemovePlaylistItemsAtPositionsRequest(
    @SerialName("items") val items: List<TrackUriPositionsObject>,
    @SerialName("snapshot_id") val snapshotId: String? = null,
)

@Immutable
@Serializable
data class CreatePlaylistRequest(
    @SerialName("name") val name: String,
    @SerialName("description") val description: String = "",
    @SerialName("public") val public: Boolean = false,
)

@Immutable
@Serializable
data class UpdatePlaylistDetailsRequest(
    @SerialName("name") val name: String,
    @SerialName("description") val description: String = "",
)

@Immutable
@Serializable
data class FollowPlaylistRequest(
    @SerialName("public") val public: Boolean = false,
)

@Immutable
@Serializable
data class SnapshotResponseDto(
    @SerialName("snapshot_id") val snapshotId: String? = null,
)

@Serializable
data class SavedTrackDto(
    @SerialName("added_at") val addedAt: String? = null,
    @SerialName("track") val track: TrackDto? = null,
    @SerialName("item") val item: TrackDto? = null,
) {
    val resolved: TrackDto? get() = track ?: item
}

@Serializable
data class PlayHistoryDto(
    @SerialName("played_at") val playedAt: String? = null,
    @SerialName("track") val track: TrackDto? = null,
    @SerialName("context") val context: PlaybackContextDto? = null,
)

@Serializable
data class PagingObject<T>(
    @SerialName("href") val href: String? = null,
    @SerialName("items") val items: List<T?> = emptyList(),
    @SerialName("limit") val limit: Int = 0,
    @SerialName("offset") val offset: Int = 0,
    @SerialName("total") val total: Int = 0,
    @SerialName("next") val next: String? = null,
    @SerialName("previous") val previous: String? = null,
)

@Serializable
data class CursorsDto(
    @SerialName("after") val after: String? = null,
    @SerialName("before") val before: String? = null,
)

@Serializable
data class CursorPagingObject<T>(
    @SerialName("href") val href: String? = null,
    @SerialName("items") val items: List<T> = emptyList(),
    @SerialName("limit") val limit: Int = 0,
    @SerialName("next") val next: String? = null,
    @SerialName("cursors") val cursors: CursorsDto? = null,
)

@Serializable
data class SearchResultDto(
    @SerialName("tracks") val tracks: PagingObject<TrackDto>? = null,
    @SerialName("albums") val albums: PagingObject<AlbumDto>? = null,
    @SerialName("playlists") val playlists: PagingObject<PlaylistDto>? = null,
    @SerialName("artists") val artists: PagingObject<ArtistDto>? = null,
    @SerialName("shows") val shows: PagingObject<ShowSimplifiedDto>? = null,
    @SerialName("episodes") val episodes: PagingObject<EpisodeSimplifiedDto>? = null,
)

// ---------------------------------------------------------------------------------------------
// Player
// ---------------------------------------------------------------------------------------------

@Serializable
data class DeviceDto(
    @SerialName("id") val id: String? = null,
    @SerialName("is_active") val isActive: Boolean = false,
    @SerialName("is_private_session") val isPrivateSession: Boolean = false,
    @SerialName("is_restricted") val isRestricted: Boolean = false,
    @SerialName("name") val name: String = "",
    @SerialName("type") val type: String = "",
    @SerialName("volume_percent") val volumePercent: Int? = null,
    @SerialName("supports_volume") val supportsVolume: Boolean = false,
)

@Serializable
data class DevicesResponse(
    @SerialName("devices") val devices: List<DeviceDto> = emptyList(),
)

@Serializable
data class PlaybackContextDto(
    @SerialName("type") val type: String? = null,
    @SerialName("uri") val uri: String? = null,
)

@Serializable
data class PlaybackDisallowsDto(
    @SerialName("pausing") val pausing: Boolean = false,
    @SerialName("resuming") val resuming: Boolean = false,
    @SerialName("seeking") val seeking: Boolean = false,
    @SerialName("skipping_next") val skippingNext: Boolean = false,
    @SerialName("skipping_prev") val skippingPrev: Boolean = false,
    @SerialName("toggling_shuffle") val togglingShuffle: Boolean = false,
    @SerialName("toggling_repeat_context") val togglingRepeatContext: Boolean = false,
    @SerialName("toggling_repeat_track") val togglingRepeatTrack: Boolean = false,
)

@Serializable
data class PlaybackActionsDto(
    @SerialName("disallows") val disallows: PlaybackDisallowsDto? = null,
)

@Serializable
data class PlaybackStateDto(
    @SerialName("device") val device: DeviceDto? = null,
    @SerialName("repeat_state") val repeatState: String = "off",
    @SerialName("shuffle_state") val shuffleState: Boolean = false,
    @SerialName("context") val context: PlaybackContextDto? = null,
    @SerialName("timestamp") val timestamp: Long = 0,
    @SerialName("progress_ms") val progressMs: Long? = null,
    @SerialName("is_playing") val isPlaying: Boolean = false,
    @SerialName("item") val item: TrackDto? = null,
    @SerialName("currently_playing_type") val currentlyPlayingType: String? = null,
    @SerialName("actions") val actions: PlaybackActionsDto? = null,
)

@Serializable
data class PlayOffset(
    @SerialName("position") val position: Int? = null,
    @SerialName("uri") val uri: String? = null,
)

@Serializable
data class PlayRequest(
    @SerialName("context_uri") val contextUri: String? = null,
    @SerialName("uris") val uris: List<String>? = null,
    @SerialName("offset") val offset: PlayOffset? = null,
    @SerialName("position_ms") val positionMs: Long? = null,
)

@Serializable
data class TransferPlaybackRequest(
    @SerialName("device_ids") val deviceIds: List<String>,
    @SerialName("play") val play: Boolean = false,
)

@Serializable
data class UserQueueResponseDto(
    @SerialName("currently_playing") val currentlyPlaying: TrackDto? = null,
    @SerialName("queue") val queue: List<TrackDto> = emptyList(),
)

// ---------------------------------------------------------------------------------------------
// Embed-Fallback (für Drittanbieter-Playlists, die im Dev-Mode HTTP 403 auf /items liefern)
// ---------------------------------------------------------------------------------------------

@Serializable
data class EmbedNextDataDto(
    @SerialName("props") val props: EmbedPropsDto? = null,
)

@Serializable
data class EmbedPropsDto(
    @SerialName("pageProps") val pageProps: EmbedPagePropsDto? = null,
)

@Serializable
data class EmbedPagePropsDto(
    @SerialName("state") val state: EmbedStateDto? = null,
)

@Serializable
data class EmbedStateDto(
    @SerialName("data") val data: EmbedDataDto? = null,
)

@Serializable
data class EmbedDataDto(
    @SerialName("entity") val entity: EmbedEntityDto? = null,
)

@Serializable
data class EmbedEntityDto(
    @SerialName("id") val id: String? = null,
    @SerialName("uri") val uri: String? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("subtitle") val subtitle: String? = null,
    @SerialName("coverArt") val coverArt: EmbedCoverArtDto? = null,
    @SerialName("trackList") val trackList: List<EmbedTrackDto> = emptyList(),
)

@Serializable
data class EmbedCoverArtDto(
    @SerialName("sources") val sources: List<ImageDto> = emptyList(),
)

@Serializable
data class EmbedTrackDto(
    @SerialName("uri") val uri: String = "",
    @SerialName("title") val title: String = "",
    @SerialName("subtitle") val subtitle: String = "",
    @SerialName("duration") val duration: Long = 0L,
    @SerialName("isExplicit") val isExplicit: Boolean = false,
)
