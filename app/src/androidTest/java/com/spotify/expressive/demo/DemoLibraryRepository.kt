package com.spotify.expressive.demo

import android.net.Uri
import com.spotify.expressive.data.repository.DuplicateTrackOccurrence
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.AlbumDetail
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.Page
import com.spotify.expressive.domain.model.PlayabilityCheck
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PlaylistArrangement
import com.spotify.expressive.domain.model.PlaylistEntry
import com.spotify.expressive.domain.model.PlaylistOrderPlan
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.ProfileDetail
import com.spotify.expressive.domain.model.ProfileType
import com.spotify.expressive.domain.model.QueueState
import com.spotify.expressive.domain.model.RecentPlayEntry
import com.spotify.expressive.domain.model.SearchResults
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.UnplayableReason
import com.spotify.expressive.domain.model.UnplayableSong
import com.spotify.expressive.domain.model.UserProfile
import com.spotify.expressive.domain.model.moved
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistTrackChangeEvent
import com.spotify.expressive.domain.search.SEARCH_PAGE_SIZE
import com.spotify.expressive.domain.search.SearchKind
import com.spotify.expressive.domain.search.nextSearchOffset
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

/** Bibliothek im Arbeitsspeicher. Mit [offline] schlagen alle Abrufe wie bei fehlendem Netz fehl. */
class DemoLibraryRepository(
    private val data: DemoData,
    private val player: DemoPlaybackController,
    private val offline: Boolean = false,
) : LibraryRepository {

    private val playlists = data.playlists.toMutableList()
    private val contents = data.playlists.associate { it.id to data.tracksOf(it.id) }.toMutableMap()
    private val liked = data.tracks.filterIndexed { i, _ -> i % 2 == 0 }.map { it.id }.toMutableSet()
    private val savedPlaylists = data.playlists.map { it.id }.toMutableSet()
    private val followed = data.artists.take(6).map { it.id }.toMutableSet()
    private val followedShows = data.shows.filter { it.isFollowed }.map { it.id }.toMutableSet()
    private val savedEpisodes = data.episodes.filter { it.isSaved }.map { it.id }.toMutableSet()

    /** Lässt nur das Speichern und Entfernen von Alben scheitern, alles andere geht weiter. */
    var failsToSaveAlbums = false

    /** So viele lokale Dateien stehen am Ende jeder Playlist; die App zeigt sie nicht. */
    var localFileCount = 0

    /** Dauer eines Schritts beim Ordnen und die Nummer des Schritts, der scheitert. */
    var orderStepMs = 20L
    var failingOrderStep: Int? = null

    /** Songs, die Spotify nicht mehr abspielt, nach URI. */
    val unplayable = HashMap<String, UnplayableReason>()

    /** Weitere Fassungen von Songs, die nur die Suche kennt. */
    val otherVersions = mutableListOf<Track>()

    /** Ersetzt den Abgleich der Alben, z. B. durch einen langsamen. */
    var onRefreshAlbums: suspend () -> Unit = {}

    /** Hält das Laden von Playlist-Songs auf, solange ein Test das braucht. */
    var onLoadPlaylistTracks: suspend () -> Unit = {}

    /** Nach der ersten Seite kommen wie bei einem Netzfehler keine Lieblingssongs mehr. */
    var failsToLoadMoreLikedSongs = false

    /** So viele Songs kommen noch in der Playlist an, dann bricht das Hinzufügen mehrerer Songs ab; `null` = es klappt. */
    var failsToAddAfter: Int? = null
    override val savedAlbums = MutableStateFlow(data.albums.take(3))
    override val albumSavedChanges = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 8)

    override val knownPlaylists = MutableStateFlow<List<Playlist>?>(data.playlists)
    override val playlistMetadataUpdates = MutableSharedFlow<Playlist>(extraBufferCapacity = 8)
    override val playlistChanges = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 8)
    override val playlistTrackEvents = MutableSharedFlow<PlaylistTrackChangeEvent>(extraBufferCapacity = 8)
    override val likedChanges = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 8)
    override val followChanges = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 8)
    override val showFollowChanges = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 8)
    override val episodeSavedChanges: Flow<Pair<String, Boolean>> get() = episodeChanges
    private val episodeChanges = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 8)

    override val arrangedPlaylists = MutableSharedFlow<Pair<String, PlaylistArrangement?>>(extraBufferCapacity = 8)

    private suspend fun <T> load(block: () -> T): Result<T> {
        delay(NETWORK_DELAY_MS)
        if (offline) return Result.failure(IOException("Unable to resolve host \"api.spotify.com\""))
        return runCatching(block)
    }

    private fun <T> page(all: List<T>, offset: Int, limit: Int): Page<T> {
        val items = all.drop(offset).take(limit)
        return Page(items = items, total = all.size, nextOffset = (offset + items.size).takeIf { it < all.size })
    }

    private fun MutableSet<String>.set(id: String, present: Boolean) {
        if (present) add(id) else remove(id)
    }

    private fun setContent(playlistId: String, tracks: List<Track>) {
        contents[playlistId] = tracks
        val position = playlists.indexOfFirst { it.id == playlistId }
        if (position >= 0) playlists[position] = playlists[position].copy(trackCount = tracks.size)
    }

    private fun snapshotOf(playlistId: String) = playlists.firstOrNull { it.id == playlistId }?.snapshotId

    override suspend fun currentUser(): Result<UserProfile> = load { data.user }
    override suspend fun playlists(offset: Int, limit: Int) = load { page(playlists.filter { it.id in savedPlaylists }, offset, limit) }
    override suspend fun likedTracks(offset: Int, limit: Int): Result<Page<Track>> = load {
        if (failsToLoadMoreLikedSongs && offset > 0) return@load Page(emptyList(), total = 0, nextOffset = null)
        page(data.tracks.filter { it.id in liked }, offset, limit)
    }
    override suspend fun topTracks(limit: Int, timeRange: String) = load { data.tracks.drop(timeRange.length).take(limit) }
    override suspend fun topArtists(limit: Int, timeRange: String) = load { data.artists.take(limit) }
    override suspend fun recentlyPlayed(limit: Int) = load { data.recentPlays.map { it.track }.take(limit) }
    override suspend fun recentlyPlayedEntries(limit: Int): Result<List<RecentPlayEntry>> = load { data.recentPlays.take(limit) }
    override suspend fun playlist(id: String, forceRefresh: Boolean) = load { playlists.first { it.id == id } }
    override suspend fun playlistTracks(id: String, offset: Int, limit: Int, forceRefresh: Boolean): Result<Page<Track>> {
        onLoadPlaylistTracks()
        return load { page(contents[id].orEmpty(), offset, limit) }
    }

    /** Abfragen an die Suche mit ihrem Platz, damit ein Test sieht, was wann nachgeladen wird. */
    val searches = CopyOnWriteArrayList<Pair<String, Int>>()
    var failsToLoadMoreResults = false

    /** Wie Spotify: je Art zehn Treffer ab [offset]; `year:` und `genre:` filtern mit. */
    override suspend fun search(query: String, kinds: Set<SearchKind>, offset: Int): Result<SearchResults> {
        searches += query to offset
        return load {
            if (failsToLoadMoreResults && offset > 0) throw IOException("Keine Antwort")
            val years = YEAR_FILTER.find(query)?.destructured?.let { (from, to) -> from.toInt()..to.ifEmpty { from }.toInt() }
            val genre = GENRE_FILTER.find(query)?.groupValues?.get(1)
            val q = query.replace(YEAR_FILTER, "").replace(GENRE_FILTER, "").trim()
            fun String.matches() = q.equals("podcast", ignoreCase = true) || contains(q, ignoreCase = true)
            fun isFrom(year: String?) = years == null || year?.toIntOrNull() in years
            fun isGenre(artists: List<String>) =
                genre == null || data.artists.any { artist -> artist.name in artists && artist.genres.any { genre in it } }
            val next = HashMap<SearchKind, Int>()
            fun <T> List<T>.pageOf(kind: SearchKind): List<T> {
                if (kind !in kinds) return emptyList()
                nextSearchOffset(offset, rawCount = drop(offset).size, hasNext = size > offset + SEARCH_PAGE_SIZE)?.let { next[kind] = it }
                return drop(offset).take(SEARCH_PAGE_SIZE)
            }
            SearchResults(
                tracks = data.tracks.filter { (it.name.matches() || it.artistLine.matches()) && isFrom(it.releaseYear) && isGenre(it.artists) }
                    .pageOf(SearchKind.TRACKS),
                artists = data.artists.filter { it.name.matches() && isGenre(listOf(it.name)) }.pageOf(SearchKind.ARTISTS),
                albums = data.albums.filter { (it.name.matches() || it.artistLine.matches()) && isFrom(it.releaseYear) }.pageOf(SearchKind.ALBUMS),
                playlists = playlists.filter { it.name.matches() }.pageOf(SearchKind.PLAYLISTS),
                shows = data.shows.filter { it.name.matches() }.pageOf(SearchKind.SHOWS),
                episodes = data.episodes.filter { it.name.matches() }.pageOf(SearchKind.EPISODES),
                nextOffsets = next,
            )
        }
    }

    /** Findet einen Song, wenn sein Titel in der Abfrage vorkommt; der Künstler entscheidet bei gleichen Titeln. */
    override suspend fun searchTracks(query: String, limit: Int) = load {
        (otherVersions + data.tracks)
            .filter { query.contains(it.name, ignoreCase = true) }
            .sortedByDescending { track -> track.artists.any { query.contains(it, ignoreCase = true) } }
            .take(limit)
    }

    override suspend fun isLiked(trackIds: List<String>) = load { trackIds.map { it in liked } }
    override suspend fun setLiked(trackId: String, liked: Boolean) = load {
        this.liked.set(trackId, liked)
        likedChanges.tryEmit(trackId to liked)
        Unit
    }

    override suspend fun devices(): Result<List<PlaybackDevice>> = load {
        // Wie Spotify: bei jeder Abfrage andere Reihenfolge
        data.devices.map { it.copy(isActive = it.id == data.reportedDeviceId) }.shuffled()
    }
    override suspend fun transferPlayback(deviceId: String, play: Boolean) = load { }
    override suspend fun setDeviceVolume(volumePercent: Int, deviceId: String?) = load { }
    override suspend fun userQueue() = load { QueueState(currentlyPlaying = player.current(), queue = player.upcoming()) }
    override suspend fun followedProfiles() = load { data.artists.filter { it.id in followed } }
    override suspend fun isFollowingArtist(artistId: String) = load { artistId in followed }
    override suspend fun setArtistFollowed(profile: FollowedProfile, followed: Boolean) = load {
        this.followed.set(profile.id, followed)
        followChanges.tryEmit(profile.id to followed)
        Unit
    }

    override suspend fun profileDetail(profileId: String, type: ProfileType, initialName: String, initialImageUrl: String?) = load {
        val profile = data.artists.firstOrNull { it.id == profileId } ?: data.artists.first()
        val own = data.tracks.filter { profile.name in it.artists }
        ProfileDetail(
            profile = profile,
            isFollowing = profile.id in followed,
            topTracks = own.take(10),
            albums = data.albums,
            appearsOnAlbums = data.albums.takeLast(3),
            playlists = playlists.take(4),
            relatedArtists = data.artists.filter { it.id != profile.id },
            likedArtistTracks = own.filter { it.id in liked },
        )
    }

    override suspend fun artistAlbums(artistId: String, includeGroups: String, offset: Int, limit: Int): Result<Page<Album>> =
        load { page(data.albums, offset, limit) }

    override suspend fun albumDetail(albumId: String, forceRefresh: Boolean) = load {
        val album = data.albums.first { it.id == albumId }
        val refs = album.artists.map { name -> PlayerArtistRef(id = data.artists.first { it.name == name }.id, name = name) }
        AlbumDetail(album = album, artistRefs = refs, tracks = data.tracks.filter { it.albumUri == album.uri }.take(12), label = "Beispiel Records")
    }

    override suspend fun trackDetail(trackId: String) = load {
        val track = data.tracks.first { it.id == trackId }
        track to track.artists.map { name -> PlayerArtistRef(id = data.artists.first { it.name == name }.id, name = name) }
    }

    override suspend fun addTrackToPlaylist(playlistId: String, trackUri: String, track: Track?, position: Int?) = load {
        val added = track ?: data.tracks.first { it.uri == trackUri }
        setContent(playlistId, contents[playlistId].orEmpty() + added)
        playlistChanges.tryEmit(playlistId to trackUri)
        playlistTrackEvents.tryEmit(PlaylistTrackChangeEvent(playlistId, trackUri, added = true, track = added, previousSnapshotId = snapshotOf(playlistId)))
        Unit
    }

    override suspend fun removeTrackFromPlaylist(playlistId: String, trackUri: String, snapshotId: String?) = load {
        setContent(playlistId, contents[playlistId].orEmpty().filterNot { it.uri == trackUri })
        playlistTrackEvents.tryEmit(PlaylistTrackChangeEvent(playlistId, trackUri, added = false, previousSnapshotId = snapshotOf(playlistId)))
        Unit
    }

    private fun create(name: String, description: String, tracks: List<Track>): Playlist {
        val created = Playlist(
            id = "new${playlists.size}",
            uri = "spotify:playlist:new${playlists.size}",
            name = name,
            description = description,
            imageUrl = tracks.firstOrNull()?.imageUrl,
            ownerName = data.user.displayName,
            trackCount = tracks.size,
            ownerId = DemoData.USER_ID,
        )
        playlists.add(0, created)
        savedPlaylists += created.id
        contents[created.id] = tracks
        playlistMetadataUpdates.tryEmit(created)
        return created
    }

    override suspend fun copyPlaylistAndAddTrack(sourcePlaylist: Playlist, trackUri: String, track: Track?) = load {
        create(sourcePlaylist.name, sourcePlaylist.description.orEmpty(), contents[sourcePlaylist.id].orEmpty() + listOfNotNull(track))
    }

    override suspend fun createPlaylist(name: String, description: String, isPublic: Boolean) = load { create(name, description, emptyList()) }

    override suspend fun updatePlaylistDetails(playlistId: String, name: String, description: String) = load {
        val position = playlists.indexOfFirst { it.id == playlistId }
        playlists[position] = playlists[position].copy(name = name, description = description)
        playlistMetadataUpdates.tryEmit(playlists[position])
        Unit
    }

    /** Bilder, die als neues Cover angekommen sind. */
    val uploadedCovers = CopyOnWriteArrayList<Uri>()

    override suspend fun uploadPlaylistCover(playlistId: String, imageUri: Uri, oldCoverUrl: String?) =
        load { uploadedCovers += imageUri }
    override fun invalidateCoverImageCache(imageUrl: String?) = Unit
    override suspend fun isPlaylistInLibrary(playlistId: String) = load { playlistId in savedPlaylists }
    override suspend fun setPlaylistInLibrary(playlistId: String, saved: Boolean, playlistSnapshot: Playlist?) = load {
        savedPlaylists.set(playlistId, saved)
    }

    override fun invalidatePlaylistCache(playlistId: String) = Unit
    override suspend fun reorderPlaylistTrack(playlistId: String, fromIndex: Int, toIndex: Int, snapshotId: String?): Result<String?> = load {
        val tracks = contents[playlistId].orEmpty().toMutableList()
        tracks.add(toIndex.coerceIn(0, tracks.size - 1), tracks.removeAt(fromIndex))
        setContent(playlistId, tracks)
        snapshotId
    }

    override suspend fun addTracksToPlaylistBatch(playlistId: String, tracks: List<Track>) = load {
        setContent(playlistId, contents[playlistId].orEmpty() + tracks.take(failsToAddAfter ?: tracks.size))
        if (failsToAddAfter != null) {
            playlistChanges.tryEmit(playlistId to "batch_add_failed")
            throw IOException("Connection reset")
        }
        playlistChanges.tryEmit(playlistId to "batch_add_${tracks.size}")
        Unit
    }

    override suspend fun removeTracksFromPlaylistBatch(playlistId: String, trackUris: List<String>, snapshotId: String?): Result<String?> = load {
        setContent(playlistId, contents[playlistId].orEmpty().filterNot { it.uri in trackUris })
        playlistChanges.tryEmit(playlistId to "batch_remove_${trackUris.size}")
        snapshotId
    }

    override suspend fun removeDuplicateTrackPositions(
        playlistId: String,
        occurrences: List<DuplicateTrackOccurrence>,
        snapshotId: String?,
    ): Result<String?> = load {
        val positions = occurrences.map { it.index }.toSet()
        setContent(playlistId, contents[playlistId].orEmpty().filterIndexed { index, _ -> index !in positions })
        playlistChanges.tryEmit(playlistId to "dedupe_${occurrences.size}")
        snapshotId
    }

    private fun arrangementOf(playlistId: String) = PlaylistArrangement(
        entries = contents[playlistId].orEmpty().map { PlaylistEntry(uri = it.uri, track = it) } +
            List(localFileCount) { PlaylistEntry(uri = "spotify:local:::datei$it:1", isLocal = true) },
        snapshotId = snapshotOf(playlistId),
    )

    override suspend fun playlistArrangement(playlistId: String) = load { arrangementOf(playlistId) }

    override suspend fun savePlaylistOrder(plan: PlaylistOrderPlan, onStep: (done: Int, total: Int) -> Unit): Result<Unit> {
        var saved: PlaylistArrangement? = null
        try {
            plan.moves.forEachIndexed { step, move ->
                delay(orderStepMs)
                if (step + 1 == failingOrderStep) return Result.failure(IOException("Connection reset"))
                setContent(plan.playlistId, arrangementOf(plan.playlistId).entries.moved(move).mapNotNull { it.track })
                onStep(step + 1, plan.moves.size)
            }
            saved = arrangementOf(plan.playlistId)
            return Result.success(Unit)
        } finally {
            arrangedPlaylists.tryEmit(plan.playlistId to saved)
            playlistChanges.tryEmit(plan.playlistId to "arranged")
        }
    }

    override fun checkPlayability(playlistId: String?): Flow<PlayabilityCheck> = flow {
        val tracks = if (playlistId == null) data.tracks.filter { it.id in liked } else contents[playlistId].orEmpty()
        var check = PlayabilityCheck(totalCount = tracks.size)
        emit(check)
        tracks.chunked(50).forEach { part ->
            delay(NETWORK_DELAY_MS)
            val found = part.mapNotNull { track -> unplayable[track.uri]?.let { UnplayableSong(track, it) } }
            check = check.copy(
                checkedCount = check.checkedCount + part.size,
                songCount = check.songCount + part.size,
                unplayable = (check.unplayable + found).distinctBy { it.track.uri },
            )
            emit(check)
        }
        emit(check.copy(isFinished = true))
    }

    override suspend fun replaceTrack(playlistId: String?, uri: String, replacement: Track) = load {
        if (playlistId == null) {
            liked += replacement.id
            liked -= uri.substringAfterLast(':')
            likedChanges.tryEmit(uri.substringAfterLast(':') to false)
        } else {
            setContent(playlistId, contents[playlistId].orEmpty().map { if (it.uri == uri) replacement else it })
            playlistChanges.tryEmit(playlistId to "batch_replace")
        }
        Unit
    }

    override suspend fun duplicatePlaylist(sourceName: String, sourceDescription: String?, tracks: List<Track>) =
        load { create(sourceName, sourceDescription.orEmpty(), tracks) }

    override suspend fun mergePlaylists(
        targetPlaylistId: String?,
        newPlaylistName: String?,
        baseTracks: List<Track>,
        otherPlaylistId: String,
    ): Result<Playlist?> = load {
        val merged = (baseTracks + contents[otherPlaylistId].orEmpty()).distinctBy { it.uri }
        if (targetPlaylistId != null && newPlaylistName == null) {
            setContent(targetPlaylistId, merged)
            null
        } else {
            create(newPlaylistName.orEmpty(), "", merged)
        }
    }

    override suspend fun refreshSavedAlbums(force: Boolean) = load { }.onSuccess { onRefreshAlbums() }
    override suspend fun isAlbumSaved(albumId: String, forceRefresh: Boolean) =
        load { savedAlbums.value.any { it.id == albumId } }

    override suspend fun setAlbumSaved(album: Album, saved: Boolean): Result<Unit> {
        val before = savedAlbums.value
        savedAlbums.value = before.filter { it.id != album.id }.let { if (saved) listOf(album) + it else it }
        albumSavedChanges.tryEmit(album.id to saved)
        return load { if (failsToSaveAlbums) throw IOException("Connection reset") }.onFailure {
            savedAlbums.value = before
            albumSavedChanges.tryEmit(album.id to before.any { it.id == album.id })
        }
    }

    override suspend fun savedShows(offset: Int, limit: Int): Result<Page<PodcastShow>> =
        load { page(data.shows.filter { it.id in followedShows }, offset, limit) }

    override suspend fun savedEpisodes(offset: Int, limit: Int): Result<Page<PodcastEpisode>> =
        load { page(data.episodes.filter { it.id in savedEpisodes }.map { it.copy(isSaved = true) }, offset, limit) }

    override suspend fun show(id: String) = load { data.shows.first { it.id == id } }
    override suspend fun showEpisodes(showId: String, offset: Int, limit: Int) =
        load { page(data.episodes.filter { it.showId == showId }, offset, limit) }

    override suspend fun episode(id: String) = load { data.episodes.first { it.id == id } }
    override suspend fun setShowFollowed(showId: String, followed: Boolean) = load {
        followedShows.set(showId, followed)
        showFollowChanges.tryEmit(showId to followed)
        Unit
    }

    override suspend fun setEpisodeSaved(episodeId: String, saved: Boolean) = load {
        savedEpisodes.set(episodeId, saved)
        episodeChanges.tryEmit(episodeId to saved)
        Unit
    }

    override suspend fun isShowFollowed(showId: String) = load { showId in followedShows }
    override suspend fun isEpisodeSaved(episodeId: String) = load { episodeId in savedEpisodes }

    private companion object {
        const val NETWORK_DELAY_MS = 250L
    }
}

private val YEAR_FILTER = Regex("""year:(\d{4})(?:-(\d{4}))?""")
private val GENRE_FILTER = Regex("genre:\"([^\"]*)\"")
