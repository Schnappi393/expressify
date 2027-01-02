package com.spotify.expressive.data.api

import com.spotify.expressive.data.api.model.AddTracksRequestDto
import com.spotify.expressive.data.api.model.AlbumDto
import com.spotify.expressive.data.api.model.ArtistDto
import com.spotify.expressive.data.api.model.CreatePlaylistRequest
import com.spotify.expressive.data.api.model.CursorPagingObject
import com.spotify.expressive.data.api.model.DevicesResponse
import com.spotify.expressive.data.api.model.EpisodeDto
import com.spotify.expressive.data.api.model.EpisodeSimplifiedDto
import com.spotify.expressive.data.api.model.FollowPlaylistRequest
import com.spotify.expressive.data.api.model.FollowedArtistsResponseDto
import com.spotify.expressive.data.api.model.PagingObject
import com.spotify.expressive.data.api.model.PlayHistoryDto
import com.spotify.expressive.data.api.model.PlayRequest
import com.spotify.expressive.data.api.model.PlaybackStateDto
import com.spotify.expressive.data.api.model.PlaylistDto
import com.spotify.expressive.data.api.model.PlaylistTrackDto
import com.spotify.expressive.data.api.model.RemovePlaylistItemsAtPositionsRequest
import com.spotify.expressive.data.api.model.RemovePlaylistItemsRequest
import com.spotify.expressive.data.api.model.RemoveTracksAtPositionsRequest
import com.spotify.expressive.data.api.model.RemoveTracksRequest
import com.spotify.expressive.data.api.model.ReorderPlaylistItemsRequest
import com.spotify.expressive.data.api.model.SavedAlbumDto
import com.spotify.expressive.data.api.model.SavedEpisodeDto
import com.spotify.expressive.data.api.model.SavedShowDto
import com.spotify.expressive.data.api.model.SavedTrackDto
import com.spotify.expressive.data.api.model.SearchResultDto
import com.spotify.expressive.data.api.model.ShowDto
import com.spotify.expressive.data.api.model.SnapshotResponseDto
import com.spotify.expressive.data.api.model.TrackDto
import com.spotify.expressive.data.api.model.TransferPlaybackRequest
import com.spotify.expressive.data.api.model.UpdatePlaylistDetailsRequest
import com.spotify.expressive.data.api.model.UserProfileDto
import com.spotify.expressive.data.api.model.UserQueueResponseDto
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/** Spotify Web API – `https://api.spotify.com/v1/` */
interface SpotifyApiService {

    // ---------------------------------------------------------------- Profil
    @GET("me")
    suspend fun getCurrentUser(): UserProfileDto

    // ---------------------------------------------------------------- Playlists
    @GET("me/playlists")
    suspend fun getMyPlaylists(
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0,
        @Header("Cache-Control") cacheControl: String? = null,
    ): PagingObject<PlaylistDto>

    @GET("playlists/{id}")
    suspend fun getPlaylist(
        @Path("id") playlistId: String,
        @Query("fields") fields: String? = null,
        @Header("Cache-Control") cacheControl: String? = null,
    ): PlaylistDto

    /** Neuer Endpunkt (ab Feb. 2026). */
    @GET("playlists/{id}/items")
    suspend fun getPlaylistItems(
        @Path("id") playlistId: String,
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int = 0,
        @Query("additional_types") additionalTypes: String = "track,episode",
        /** Nur mit einem Land sagt Spotify, ob sich ein Song abspielen lässt. */
        @Query("market") market: String? = null,
        @Header("Cache-Control") cacheControl: String? = null,
    ): PagingObject<PlaylistTrackDto>

    /** Legacy-Endpunkt `/playlists/{id}/tracks`. */
    @GET("playlists/{id}/tracks")
    suspend fun getPlaylistTracks(
        @Path("id") playlistId: String,
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int = 0,
        @Query("additional_types") additionalTypes: String = "track,episode",
        @Header("Cache-Control") cacheControl: String? = null,
    ): PagingObject<PlaylistTrackDto>

    @POST("playlists/{id}/tracks")
    suspend fun addTracksToPlaylist(
        @Path("id") playlistId: String,
        @Body body: AddTracksRequestDto,
    ): Response<SnapshotResponseDto>

    @POST("playlists/{id}/items")
    suspend fun addItemsToPlaylist(
        @Path("id") playlistId: String,
        @Body body: AddTracksRequestDto,
    ): Response<SnapshotResponseDto>

    @POST("playlists/{id}/items")
    suspend fun addItemsToPlaylistQuery(
        @Path("id") playlistId: String,
        @Query("uris") uris: String,
    ): Response<SnapshotResponseDto>

    @POST("playlists/{id}/tracks")
    suspend fun addTracksToPlaylistQuery(
        @Path("id") playlistId: String,
        @Query("uris") uris: String,
    ): Response<SnapshotResponseDto>

    @HTTP(method = "DELETE", path = "/v1/playlists/{playlist_id}/tracks", hasBody = true)
    suspend fun removeTracksFromPlaylist(
        @Path("playlist_id") playlistId: String,
        @Body body: RemoveTracksRequest,
    ): Response<SnapshotResponseDto>

    @HTTP(method = "DELETE", path = "/v1/playlists/{playlist_id}/items", hasBody = true)
    suspend fun removeItemsFromPlaylist(
        @Path("playlist_id") playlistId: String,
        @Body body: RemovePlaylistItemsRequest,
    ): Response<SnapshotResponseDto>

    @HTTP(method = "DELETE", path = "/v1/playlists/{playlist_id}/items", hasBody = true)
    suspend fun removeItemsLegacyBodyFromPlaylist(
        @Path("playlist_id") playlistId: String,
        @Body body: RemoveTracksRequest,
    ): Response<SnapshotResponseDto>

    @PUT("playlists/{playlist_id}/items")
    suspend fun reorderPlaylistItems(
        @Path("playlist_id") playlistId: String,
        @Body body: ReorderPlaylistItemsRequest,
    ): Response<SnapshotResponseDto>

    /** Wie [reorderPlaylistItems] mit fertigem Body: So lässt sich verhindern, dass OkHttp ihn nach einem Abbruch noch einmal schickt. */
    @PUT("playlists/{playlist_id}/items")
    suspend fun movePlaylistItemsOnce(
        @Path("playlist_id") playlistId: String,
        @Body body: RequestBody,
    ): Response<SnapshotResponseDto>

    /** Wie [addItemsToPlaylist] mit fertigem Body, siehe [movePlaylistItemsOnce]. */
    @POST("playlists/{playlist_id}/items")
    suspend fun addPlaylistItemsOnce(
        @Path("playlist_id") playlistId: String,
        @Body body: RequestBody,
    ): Response<SnapshotResponseDto>

    @PUT("playlists/{playlist_id}/tracks")
    suspend fun reorderPlaylistTracks(
        @Path("playlist_id") playlistId: String,
        @Body body: ReorderPlaylistItemsRequest,
    ): Response<SnapshotResponseDto>

    @HTTP(method = "DELETE", path = "/v1/playlists/{playlist_id}/tracks", hasBody = true)
    suspend fun removeTracksAtPositions(
        @Path("playlist_id") playlistId: String,
        @Body body: RemoveTracksAtPositionsRequest,
    ): Response<SnapshotResponseDto>

    @HTTP(method = "DELETE", path = "/v1/playlists/{playlist_id}/items", hasBody = true)
    suspend fun removeItemsAtPositions(
        @Path("playlist_id") playlistId: String,
        @Body body: RemovePlaylistItemsAtPositionsRequest,
    ): Response<SnapshotResponseDto>

    @POST("users/{user_id}/playlists")
    suspend fun createPlaylist(
        @Path("user_id") userId: String,
        @Body body: CreatePlaylistRequest,
    ): PlaylistDto

    @POST("me/playlists")
    suspend fun createMyPlaylist(
        @Body body: CreatePlaylistRequest,
    ): PlaylistDto

    @PUT("playlists/{playlist_id}")
    suspend fun updatePlaylistDetails(
        @Path("playlist_id") playlistId: String,
        @Body body: UpdatePlaylistDetailsRequest,
    ): Response<Unit>

    @Headers("Content-Type: image/jpeg")
    @PUT("playlists/{playlist_id}/images")
    suspend fun uploadPlaylistCoverImage(
        @Path("playlist_id") playlistId: String,
        @Body base64JpegBody: RequestBody,
    ): Response<Unit>

    @PUT("playlists/{playlist_id}/followers")
    suspend fun followPlaylist(
        @Path("playlist_id") playlistId: String,
        @Body body: FollowPlaylistRequest = FollowPlaylistRequest(public = false),
    ): Response<Unit>

    @DELETE("playlists/{playlist_id}/followers")
    suspend fun unfollowPlaylist(
        @Path("playlist_id") playlistId: String,
    ): Response<Unit>

    // ---------------------------------------------------------------- Lieblingssongs
    @GET("me/tracks")
    suspend fun getSavedTracks(
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0,
        @Query("market") market: String? = null,
        @Header("Cache-Control") cacheControl: String? = null,
    ): PagingObject<SavedTrackDto>

    @GET("me/tracks/contains")
    suspend fun checkSavedTracks(@Query("ids") ids: String): List<Boolean>

    @PUT("me/tracks")
    suspend fun saveTracks(@Query("ids") ids: String): Response<Unit>

    @DELETE("me/tracks")
    suspend fun removeTracks(@Query("ids") ids: String): Response<Unit>

    /** Generische Bibliotheks-Endpunkte (ab Feb. 2026) – arbeiten mit Spotify-URIs. */
    @GET("me/library/contains")
    suspend fun checkLibrary(@Query("uris") uris: String): List<Boolean>

    @PUT("me/library")
    suspend fun saveToLibrary(@Query("uris") uris: String): Response<Unit>

    @DELETE("me/library")
    suspend fun removeFromLibrary(@Query("uris") uris: String): Response<Unit>

    // ---------------------------------------------------------------- Personalisierung & Follows
    @GET("me/top/tracks")
    suspend fun getTopTracks(
        @Query("limit") limit: Int = 20,
        @Query("time_range") timeRange: String = "short_term",
    ): PagingObject<TrackDto>

    @GET("me/top/artists")
    suspend fun getTopArtists(
        @Query("limit") limit: Int = 20,
        @Query("time_range") timeRange: String = "medium_term",
    ): PagingObject<ArtistDto>

    @GET("me/following")
    suspend fun getFollowedArtists(
        @Query("type") type: String = "artist",
        @Query("limit") limit: Int = 50,
        @Query("after") after: String? = null,
    ): FollowedArtistsResponseDto

    @GET("me/following/contains")
    suspend fun checkFollowingArtists(
        @Query("type") type: String = "artist",
        @Query("ids") ids: String,
    ): List<Boolean>

    @PUT("me/following")
    suspend fun followArtists(
        @Query("type") type: String = "artist",
        @Query("ids") ids: String,
    ): Response<Unit>

    @DELETE("me/following")
    suspend fun unfollowArtists(
        @Query("type") type: String = "artist",
        @Query("ids") ids: String,
    ): Response<Unit>

    @GET("artists/{id}")
    suspend fun getArtist(@Path("id") artistId: String): ArtistDto

    @GET("artists/{id}/albums")
    suspend fun getArtistAlbums(
        @Path("id") artistId: String,
        @Query("include_groups") includeGroups: String = "album,single",
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0,
    ): PagingObject<AlbumDto>

    @GET("users/{user_id}")
    suspend fun getUserProfile(@Path("user_id") userId: String): UserProfileDto

    @GET("me/player/recently-played")
    suspend fun getRecentlyPlayed(
        @Query("limit") limit: Int = 20,
    ): CursorPagingObject<PlayHistoryDto>

    // ---------------------------------------------------------------- Gespeicherte Alben
    @GET("me/albums")
    suspend fun getSavedAlbums(
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0,
    ): PagingObject<SavedAlbumDto>

    // ---------------------------------------------------------------- Podcasts (Shows & Episodes)
    @GET("me/shows")
    suspend fun getSavedShows(
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0,
    ): PagingObject<SavedShowDto>

    @GET("me/shows/contains")
    suspend fun checkSavedShows(@Query("ids") ids: String): List<Boolean>

    @PUT("me/shows")
    suspend fun saveShows(@Query("ids") ids: String): Response<Unit>

    @DELETE("me/shows")
    suspend fun removeShows(@Query("ids") ids: String): Response<Unit>

    @GET("me/episodes")
    suspend fun getSavedEpisodes(
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0,
    ): PagingObject<SavedEpisodeDto>

    @PUT("me/episodes")
    suspend fun saveEpisodes(@Query("ids") ids: String): Response<Unit>

    @DELETE("me/episodes")
    suspend fun removeEpisodes(@Query("ids") ids: String): Response<Unit>

    @GET("shows/{id}")
    suspend fun getShow(
        @Path("id") showId: String,
        @Query("market") market: String? = null,
    ): ShowDto

    @GET("shows/{id}/episodes")
    suspend fun getShowEpisodes(
        @Path("id") showId: String,
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0,
        @Query("market") market: String? = null,
    ): PagingObject<EpisodeSimplifiedDto>

    @GET("episodes/{id}")
    suspend fun getEpisode(
        @Path("id") episodeId: String,
        @Query("market") market: String? = null,
    ): EpisodeDto

    // ---------------------------------------------------------------- Suche
    @GET("search")
    suspend fun search(
        @Query("q") query: String,
        @Query("type") type: String = "track,artist,album,playlist,show,episode",
        @Query("limit") limit: Int = 10,
        @Query("offset") offset: Int? = null,
    ): SearchResultDto

    @GET("albums/{id}")
    suspend fun getAlbum(
        @Path("id") albumId: String,
        @Header("Cache-Control") cacheControl: String? = null,
    ): AlbumDto

    @GET("albums/{id}/tracks")
    suspend fun getAlbumTracks(
        @Path("id") albumId: String,
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0,
        @Header("Cache-Control") cacheControl: String? = null,
    ): PagingObject<TrackDto>

    @GET("tracks/{id}")
    suspend fun getTrack(@Path("id") trackId: String): TrackDto

    // ---------------------------------------------------------------- Player (Web-Fallback & Connect)
    @GET("me/player")
    suspend fun getPlaybackState(
        @Query("additional_types") additionalTypes: String = "track,episode",
    ): Response<PlaybackStateDto>

    @GET("me/player/devices")
    suspend fun getDevices(): DevicesResponse

    @PUT("me/player")
    suspend fun transferPlayback(@Body body: TransferPlaybackRequest): Response<Unit>

    @PUT("me/player/play")
    suspend fun play(
        @Body body: PlayRequest = PlayRequest(),
        @Query("device_id") deviceId: String? = null,
    ): Response<Unit>

    @PUT("me/player/pause")
    suspend fun pause(@Query("device_id") deviceId: String? = null): Response<Unit>

    @POST("me/player/next")
    suspend fun next(@Query("device_id") deviceId: String? = null): Response<Unit>

    @POST("me/player/previous")
    suspend fun previous(@Query("device_id") deviceId: String? = null): Response<Unit>

    @PUT("me/player/seek")
    suspend fun seek(
        @Query("position_ms") positionMs: Long,
        @Query("device_id") deviceId: String? = null,
    ): Response<Unit>

    @PUT("me/player/shuffle")
    suspend fun setShuffle(
        @Query("state") state: Boolean,
        @Query("device_id") deviceId: String? = null,
    ): Response<Unit>

    /** `state` = `track` | `context` | `off` */
    @PUT("me/player/repeat")
    suspend fun setRepeat(
        @Query("state") state: String,
        @Query("device_id") deviceId: String? = null,
    ): Response<Unit>

    @PUT("me/player/volume")
    suspend fun setVolume(
        @Query("volume_percent") volumePercent: Int,
        @Query("device_id") deviceId: String? = null,
    ): Response<Unit>

    @GET("me/player/queue")
    suspend fun getQueue(): UserQueueResponseDto

    @POST("me/player/queue")
    suspend fun addToQueue(
        @Query("uri") uri: String,
        @Query("device_id") deviceId: String? = null,
    ): Response<Unit>
}
