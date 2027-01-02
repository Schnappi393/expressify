package com.spotify.expressive.domain.repository

import android.app.Activity
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.AlbumDetail
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.Page
import com.spotify.expressive.domain.model.PlayabilityCheck
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PlaylistArrangement
import com.spotify.expressive.domain.model.PlaylistOrderPlan
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.ProfileDetail
import com.spotify.expressive.domain.model.ProfileType
import com.spotify.expressive.domain.model.QueueState
import com.spotify.expressive.domain.model.RecentPlayEntry
import com.spotify.expressive.domain.model.RepeatMode
import com.spotify.expressive.domain.model.SearchResults
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.UserProfile
import com.spotify.expressive.domain.search.SearchKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/** Authentifizierungszustand der App. */
sealed interface AuthState {
    data object Loading : AuthState
    data object LoggedOut : AuthState
    data object LoggedIn : AuthState
}

interface AuthRepository {
    val authState: StateFlow<AuthState>
    /** Letzter Anmeldefehler. Bleibt bestehen, bis er erledigt ist, damit er auch nach einem Prozess-Neustart sichtbar wird. */
    val authError: StateFlow<AuthError?>
    val savedClientId: StateFlow<String>

    /** Startet den PKCE-Login im Custom Tab mit der gespeicherten oder übergebenen Client-ID. */
    suspend fun startLogin(activity: Activity, clientIdOverride: String? = null)

    /** Verarbeitet `spotifyexpressive://callback?code=…&state=…`. */
    suspend fun handleRedirect(uri: android.net.Uri): Result<Unit>

    fun clearAuthError()

    suspend fun logout()
}

/** Kennzeichnet Fehler, deren `message` schon verständlich und übersetzt ist und so angezeigt werden darf. */
interface HasUserMessage

class UserMessageException(message: String) : IllegalStateException(message), HasUserMessage

/** Die Playlist sieht bei Spotify anders aus als in der App: Plätze aus der Anzeige gelten nicht mehr. */
class PlaylistChangedException(message: String) : IllegalStateException(message), HasUserMessage

/**
 * Das Ersetzen blieb auf halbem Weg stehen, der alte Song ist noch da.
 * @param isInserted ob der neue Song sicher schon in der Liste steht; sonst kam auf das Einfügen keine Antwort.
 */
class ReplaceUnfinishedException(val isInserted: Boolean, cause: Throwable) : Exception(cause)

/** Signalisiert, dass Spotify die Track-Vorschau einer Playlist im Dev-Mode einschränkt (HTTP 403/404). */
class PlaylistRestrictedException(
    val playlistId: String,
    val httpCode: Int = 403,
) : Exception("Spotify schränkt die Track-Vorschau für diese Playlist in Drittanbieter-Apps ein (HTTP $httpCode).")

/** Ereignis für optimistische & sofortige Playlist-Updates (Hinzufügen / Entfernen). */
data class PlaylistTrackChangeEvent(
    val playlistId: String,
    val trackUri: String,
    val added: Boolean,
    val track: Track? = null,
    /** Stand der Playlist nach dieser Änderung, sofern Spotify ihn genannt hat. */
    val snapshotId: String? = null,
    /** Stand, den die App vor dieser Änderung zuletzt gesehen hat. */
    val previousSnapshotId: String? = null,
)

interface LibraryRepository {
    suspend fun currentUser(): Result<UserProfile>
    suspend fun playlists(offset: Int = 0, limit: Int = 50): Result<Page<Playlist>>
    suspend fun likedTracks(offset: Int = 0, limit: Int = 50): Result<Page<Track>>
    suspend fun topTracks(limit: Int = 20, timeRange: String = "short_term"): Result<List<Track>>
    suspend fun topArtists(limit: Int = 50, timeRange: String = "medium_term"): Result<List<FollowedProfile>>
    suspend fun recentlyPlayed(limit: Int = 20): Result<List<Track>>
    suspend fun recentlyPlayedEntries(limit: Int = 50): Result<List<RecentPlayEntry>>
    suspend fun playlist(id: String, forceRefresh: Boolean = false): Result<Playlist>
    suspend fun playlistTracks(
        id: String,
        offset: Int = 0,
        limit: Int = 100,
        forceRefresh: Boolean = false,
    ): Result<Page<Track>>

    /**
     * Sucht bei Spotify, je Art höchstens zehn Treffer ab [offset]. [SearchResults.nextOffsets] sagt, wo es weitergeht.
     * [query] versteht auch Spotifys Feldfilter wie `year:1980-1989` oder `genre:"rock"`.
     */
    suspend fun search(
        query: String,
        kinds: Set<SearchKind> = SearchKind.entries.toSet(),
        offset: Int = 0,
    ): Result<SearchResults>

    /** Sucht nur Songs, höchstens zehn auf einmal. [query] versteht auch Spotifys Feldfilter wie `track:"…" artist:"…"`. */
    suspend fun searchTracks(query: String, limit: Int = 10): Result<List<Track>>
    suspend fun isLiked(trackIds: List<String>): Result<List<Boolean>>

    /** Wie [isLiked], aber `null`, wenn es gerade nicht zu erfahren ist (dort dann `false`). */
    suspend fun isLikedOrUnknown(trackId: String): Boolean? = isLiked(listOf(trackId)).getOrNull()?.firstOrNull()
    suspend fun setLiked(trackId: String, liked: Boolean): Result<Unit>
    suspend fun devices(): Result<List<PlaybackDevice>>
    suspend fun transferPlayback(deviceId: String, play: Boolean): Result<Unit>
    suspend fun setDeviceVolume(volumePercent: Int, deviceId: String? = null): Result<Unit>
    suspend fun userQueue(): Result<QueueState>
    suspend fun followedProfiles(): Result<List<FollowedProfile>>
    suspend fun isFollowingArtist(artistId: String): Result<Boolean>
    suspend fun setArtistFollowed(profile: FollowedProfile, followed: Boolean): Result<Unit>
    suspend fun profileDetail(
        profileId: String,
        type: ProfileType,
        initialName: String = "",
        initialImageUrl: String? = null,
    ): Result<ProfileDetail>

    /** Lädt alle Releases (Alben, Singles, EPs, Compilations) eines Künstlers paginiert. */
    suspend fun artistAlbums(
        artistId: String,
        includeGroups: String = "album,single,compilation",
        offset: Int = 0,
        limit: Int = 50,
    ): Result<Page<Album>>

    /** Lädt Album-Metadaten inklusive vollständiger Trackliste und Künstler-Referenzen. */
    suspend fun albumDetail(
        albumId: String,
        forceRefresh: Boolean = false,
    ): Result<AlbumDetail>

    /** Lädt einzelne Track-Metadaten (inkl. Album-URI & Künstler-IDs). */
    suspend fun trackDetail(trackId: String): Result<Pair<Track, List<com.spotify.expressive.domain.model.PlayerArtistRef>>>

    /** Fügt einen Song anhand seiner Spotify-URI zu einer Playlist hinzu und synchronisiert mit Spotify. */
    suspend fun addTrackToPlaylist(
        playlistId: String,
        trackUri: String,
        track: Track? = null,
        position: Int? = null,
    ): Result<Unit>

    /** Entfernt einen Song anhand seiner Spotify-URI aus einer Playlist und synchronisiert mit Spotify. */
    suspend fun removeTrackFromPlaylist(
        playlistId: String,
        trackUri: String,
        snapshotId: String? = null,
    ): Result<Unit>

    /** Kopiert eine schreibgeschützte Fremd-Playlist als eigene Playlist und fügt den gewünschten Song hinzu. */
    suspend fun copyPlaylistAndAddTrack(
        sourcePlaylist: Playlist,
        trackUri: String,
        track: Track? = null,
    ): Result<Playlist>

    /** Erstellt eine neue Playlist für den Nutzer in Spotify. */
    suspend fun createPlaylist(
        name: String,
        description: String = "",
        isPublic: Boolean = false,
    ): Result<Playlist>

    /** Aktualisiert Name und Beschreibung einer eigenen Playlist (`PUT v1/playlists/{playlist_id}`). */
    suspend fun updatePlaylistDetails(
        playlistId: String,
        name: String,
        description: String = "",
    ): Result<Unit>

    /** Lädt ein neues Cover-Bild als Base64-JPEG (`< 256 KB`) für eine eigene Playlist hoch. */
    suspend fun uploadPlaylistCover(
        playlistId: String,
        imageUri: android.net.Uri,
        oldCoverUrl: String? = null,
    ): Result<Unit>

    /** Invalidiert den Coil-Memory- & Disk-Cache für eine bestimmte Cover-URL. */
    fun invalidateCoverImageCache(imageUrl: String?)

    /** Prüft, ob eine Playlist aktuell in der eigenen Bibliothek gespeichert (gefolgt) ist. */
    suspend fun isPlaylistInLibrary(playlistId: String): Result<Boolean>

    /** Fügt eine Playlist zur eigenen Bibliothek hinzu oder entfernt sie daraus. */
    suspend fun setPlaylistInLibrary(
        playlistId: String,
        saved: Boolean,
        playlistSnapshot: Playlist? = null,
    ): Result<Unit>

    /** Invalidiert Memory- & OkHttp-Cache für eine Playlist. */
    fun invalidatePlaylistCache(playlistId: String)

    /** Verschiebt einen Track innerhalb einer bearbeitbaren Playlist (0-basiert). */
    suspend fun reorderPlaylistTrack(
        playlistId: String,
        fromIndex: Int,
        toIndex: Int,
        snapshotId: String? = null,
    ): Result<String?>

    /** Fügt mehrere Tracks in 90er-Blöcken zu einer Playlist hinzu. */
    suspend fun addTracksToPlaylistBatch(
        playlistId: String,
        tracks: List<Track>,
    ): Result<Unit>

    /** Entfernt mehrere Tracks (per URI, in 90er-Blöcken) aus einer bearbeitbaren Playlist. */
    suspend fun removeTracksFromPlaylistBatch(
        playlistId: String,
        trackUris: List<String>,
        snapshotId: String? = null,
    ): Result<String?>

    /** Entfernt exakte Duplikat-Positionen einer Playlist, ohne das jeweils erste Vorkommen zu löschen. */
    suspend fun removeDuplicateTrackPositions(
        playlistId: String,
        occurrences: List<com.spotify.expressive.data.repository.DuplicateTrackOccurrence>,
        snapshotId: String? = null,
    ): Result<String?>

    /** Alle Plätze einer Playlist in Spotifys Zählung, frisch geladen. Fehlt auch nur eine Seite, schlägt die Abfrage fehl. */
    suspend fun playlistArrangement(playlistId: String): Result<PlaylistArrangement>

    /**
     * Ordnet eine Playlist Schritt für Schritt nach [plan]; bis dahin sind andere Änderungen an ihr gesperrt.
     * Nach einem Fehler oder Abbruch ist nur ein Teil sortiert, es fehlt nie ein Song. Erst am Ende folgt je eine
     * Meldung in [arrangedPlaylists] und [playlistChanges].
     */
    suspend fun savePlaylistOrder(plan: PlaylistOrderPlan, onStep: (done: Int, total: Int) -> Unit): Result<Unit>

    /** IDs von Playlists nach [savePlaylistOrder] mit der neuen Anordnung; `null`, wenn nur ein Teil sortiert ist. */
    val arrangedPlaylists: Flow<Pair<String, PlaylistArrangement?>> get() = emptyFlow()

    /**
     * Alle Playlists der Bibliothek, die die App schon einmal geladen hat, in der Reihenfolge von Spotify. Löst keine
     * Abfrage aus. `null`, bis der gemerkte Stand vom Gerät gelesen ist.
     */
    val knownPlaylists: StateFlow<List<Playlist>?> get() = MutableStateFlow(null)

    /**
     * Prüft, welche Songs Spotify nicht mehr abspielt; ohne [playlistId] in den Lieblingssongs.
     * Jede Meldung enthält alle bisherigen Treffer, Abbrechen beendet die Prüfung.
     */
    fun checkPlayability(playlistId: String?): Flow<PlayabilityCheck>

    /**
     * Setzt [replacement] an jede Stelle des Songs [uri] und entfernt diesen erst danach, damit nie etwas fehlt;
     * ohne [playlistId] in den Lieblingssongs.
     */
    suspend fun replaceTrack(playlistId: String?, uri: String, replacement: Track): Result<Unit>

    /** Erstellt eine eigenständige Kopie einer Playlist mit allen übergebenen Tracks. */
    suspend fun duplicatePlaylist(
        sourceName: String,
        sourceDescription: String?,
        tracks: List<Track>,
    ): Result<Playlist>

    /**
     * Führt eine andere Playlist mit den Basis-Tracks zusammen (ohne Duplikate).
     * Wenn [targetPlaylistId] != null und [newPlaylistName] == null, werden fehlende Tracks
     * in [targetPlaylistId] angehängt (Rückgabe `null`); sonst wird eine neue Playlist erstellt.
     */
    suspend fun mergePlaylists(
        targetPlaylistId: String?,
        newPlaylistName: String?,
        baseTracks: List<Track>,
        otherPlaylistId: String,
    ): Result<Playlist?>

    /** Ändert sich, sobald eine Playlist erstellt oder bearbeitet wurde (Name, Beschreibung, Cover). */
    val playlistMetadataUpdates: Flow<Playlist>

    /** Ändert sich, sobald ein Track zu einer Playlist hinzugefügt wurde. */
    val playlistChanges: Flow<Pair<String, String>>

    /** Detaillierte Playlist-Änderungsevents inklusive optionalem Track-Objekt für sofortige optimistische Anzeige. */
    val playlistTrackEvents: Flow<PlaylistTrackChangeEvent>

    /** Ändert sich, sobald ein Track ge-/entliked wurde – Screens können sich so synchronisieren. */
    val likedChanges: Flow<Pair<String, Boolean>>

    /** Ändert sich, sobald einem Künstler gefolgt / entfolgt wurde. */
    val followChanges: Flow<Pair<String, Boolean>>

    // ---------------------------------------------------------------- Gespeicherte Alben
    /** Alle gespeicherten Alben, zuletzt gespeicherte zuerst: sofort aus dem Zwischenspeicher, eigene Änderungen inbegriffen. */
    val savedAlbums: StateFlow<List<Album>>

    /** Gleicht [savedAlbums] mit Spotify ab; ohne [force] nur, wenn das nicht gerade erst geschehen ist. */
    suspend fun refreshSavedAlbums(force: Boolean = false): Result<Unit>

    suspend fun isAlbumSaved(albumId: String, forceRefresh: Boolean = false): Result<Boolean>

    /** Speichert ein Album in der Bibliothek oder entfernt es. Schlägt das fehl, gilt überall wieder der vorherige Stand. */
    suspend fun setAlbumSaved(album: Album, saved: Boolean): Result<Unit>

    /** Album-ID und ob es gespeichert ist. Kommt sofort und nach einem Fehler noch einmal mit dem vorherigen Stand. */
    val albumSavedChanges: Flow<Pair<String, Boolean>>

    // ---------------------------------------------------------------- Podcasts (Shows & Episoden)
    suspend fun savedShows(offset: Int = 0, limit: Int = 50): Result<Page<PodcastShow>>
    suspend fun savedEpisodes(offset: Int = 0, limit: Int = 50): Result<Page<PodcastEpisode>>
    suspend fun show(id: String): Result<PodcastShow>
    suspend fun showEpisodes(showId: String, offset: Int = 0, limit: Int = 50): Result<Page<PodcastEpisode>>
    suspend fun episode(id: String): Result<PodcastEpisode>
    suspend fun setShowFollowed(showId: String, followed: Boolean): Result<Unit>
    suspend fun setEpisodeSaved(episodeId: String, saved: Boolean): Result<Unit>
    suspend fun isShowFollowed(showId: String): Result<Boolean>
    suspend fun isEpisodeSaved(episodeId: String): Result<Boolean>
    val showFollowChanges: Flow<Pair<String, Boolean>>
    val episodeSavedChanges: Flow<Pair<String, Boolean>>
}

/** Signalisiert, dass aktuell kein entsperrtes Spotify-Connect-Gerät oder App Remote erreichbar ist. */
class NoActivePlaybackDeviceException(
    // Leer: Die Oberfläche zeigt dann ihren eigenen Text in der App-Sprache.
    message: String = "",
) : IllegalStateException(message)

/** Strukturierte Exception für Spotify Web-API HTTP 403 Restriktionen (z. B. `Restriction violated`). */
class PlaybackRestrictionException(
    message: String = "Restriction violated",
    val reason: String? = null,
    val isAlreadyInState: Boolean = false,
    val isPremiumRequired: Boolean = false,
) : IllegalStateException(message)

enum class PlaybackAlertAction {
    OPEN_SPOTIFY_APP,
    OPEN_CONNECT_HUB,
}

data class PlaybackAlert(
    val message: String,
    val actionLabel: String? = null,
    val action: PlaybackAlertAction? = null,
)

/** Dual-Engine-Playback: App Remote SDK bevorzugt, Web API als Fallback. */
interface PlaybackController {
    val playerState: StateFlow<PlayerUiState>
    val isRemoteConnected: StateFlow<Boolean>
    val isRemoteConnecting: StateFlow<Boolean>
    val needsRemoteAuthorization: StateFlow<Boolean>
    val remoteAlerts: SharedFlow<PlaybackAlert>

    fun connect(
        allowAuthView: Boolean = false,
        activity: Activity? = null,
        forceBypassCooldown: Boolean = false,
    )
    fun authorizeAppRemote(activity: Activity): Boolean
    fun markSpotifyAppLaunchedForWake()
    fun onAppReturnedToForeground()
    fun disconnect()
    fun setForeground(foreground: Boolean)
    fun syncActiveDevice(devices: List<PlaybackDevice>)
    suspend fun switchToLocalDevice(activity: Activity? = null)

    suspend fun playUri(uri: String)
    suspend fun playQueuedTrackNow(uri: String)
    suspend fun playUriWithPosition(uri: String, positionMs: Long)
    suspend fun playInContext(contextUri: String, trackUri: String?, index: Int?, shuffle: Boolean = false)
    suspend fun playTracks(trackUris: List<String>, startIndex: Int)

    /** Merkt sich Playlist und Songs der laufenden Wiedergabe, um sie nach einem Gerätewechsel wiederherzustellen. */
    fun rememberSession(contextUri: String?, trackUris: List<String>)
    fun applyOptimisticTrack(track: Track, startPositionMs: Long = 0L)
    fun applyOptimisticEpisode(episode: PodcastEpisode, startPositionMs: Long = 0L)
    fun revertOptimisticState()
    suspend fun transferToDevice(device: PlaybackDevice)
    suspend fun togglePlayPause()
    suspend fun resume()
    suspend fun pause()
    suspend fun skipNext()
    suspend fun skipPrevious()
    suspend fun seekTo(positionMs: Long)
    suspend fun seekToRelative(offsetMs: Long)
    suspend fun setPlaybackSpeed(speed: Float)
    suspend fun setShuffle(enabled: Boolean)
    suspend fun setRepeat(mode: RepeatMode)
    suspend fun addToQueue(uri: String)
    suspend fun setVolume(volumePercent: Int, deviceId: String? = null)
    suspend fun isUriInLibrary(uri: String): Boolean?
    suspend fun setUriInLibrary(uri: String, added: Boolean): Boolean
}
