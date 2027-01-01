package com.spotify.expressive.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import coil3.SingletonImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.memory.MemoryCache
import com.spotify.expressive.domain.repository.AuthState
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.data.api.RateLimitInterceptor
import com.spotify.expressive.data.api.SpotifyApiService
import com.spotify.expressive.data.api.model.AddTracksRequestDto
import com.spotify.expressive.data.api.model.CreatePlaylistRequest
import com.spotify.expressive.data.api.model.EmbedEntityDto
import com.spotify.expressive.data.api.model.EmbedNextDataDto
import com.spotify.expressive.data.api.model.FollowPlaylistRequest
import com.spotify.expressive.data.api.model.PagingObject
import com.spotify.expressive.data.api.model.PlaylistDto
import com.spotify.expressive.data.api.model.PlaylistTrackDto
import com.spotify.expressive.data.api.model.RemovePlaylistItemsAtPositionsRequest
import com.spotify.expressive.data.api.model.RemovePlaylistItemsRequest
import com.spotify.expressive.data.api.model.RemoveTracksAtPositionsRequest
import com.spotify.expressive.data.api.model.RemoveTracksRequest
import com.spotify.expressive.data.api.model.ReorderPlaylistItemsRequest
import com.spotify.expressive.data.api.model.TrackUriObject
import com.spotify.expressive.data.api.model.TrackUriPositionsObject
import com.spotify.expressive.data.api.model.TransferPlaybackRequest
import com.spotify.expressive.data.api.model.UpdatePlaylistDetailsRequest
import com.spotify.expressive.data.auth.SpotifyAuthManager
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.AlbumDetail
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.Page
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.ProfileDetail
import com.spotify.expressive.domain.model.ProfileType
import com.spotify.expressive.domain.model.QueueState
import com.spotify.expressive.domain.model.RecentPlayEntry
import com.spotify.expressive.domain.model.SearchResults
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.UserProfile
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaybackController
import com.spotify.expressive.domain.repository.PlaylistRestrictedException
import com.spotify.expressive.domain.repository.PlaylistTrackChangeEvent
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistActionTexts
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import retrofit2.Response

/**
 * Web-API- & App-Remote-basierte Implementierung von [LibraryRepository]. Berücksichtigt die Web-API-Änderungen
 * von Feb. 2026 (generische `/me/library`-Endpunkte, `/playlists/{id}/items`) sowie `SpotifyAppRemote.userApi`
 * für Echtzeit-Follow-Synchronisation mit der offiziellen Spotify-App.
 */
class SpotifyLibraryRepository(
    private val context: Context,
    private val api: SpotifyApiService,
    private val playbackController: PlaybackController,
    private val appScope: CoroutineScope,
    private val httpCache: Cache? = null,
    private val authManager: SpotifyAuthManager? = null,
) : LibraryRepository {

    private val localCache = LocalLibraryCache(context)

    private val _likedChanges = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 16)
    override val likedChanges: Flow<Pair<String, Boolean>> = _likedChanges.asSharedFlow()

    private val _followChanges = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 16)
    override val followChanges: Flow<Pair<String, Boolean>> = _followChanges.asSharedFlow()

    private val _playlistMetadataUpdates = MutableSharedFlow<Playlist>(extraBufferCapacity = 16)
    override val playlistMetadataUpdates: Flow<Playlist> = _playlistMetadataUpdates.asSharedFlow()

    private val _playlistChanges = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 16)
    override val playlistChanges: Flow<Pair<String, String>> = _playlistChanges.asSharedFlow()

    private val _playlistTrackEvents = MutableSharedFlow<PlaylistTrackChangeEvent>(extraBufferCapacity = 32)
    override val playlistTrackEvents: Flow<PlaylistTrackChangeEvent> = _playlistTrackEvents.asSharedFlow()

    private val dirtyPlaylistTimestamps = ConcurrentHashMap<String, Long>()
    private val inFlightPlaylistDtos = ConcurrentHashMap<String, Deferred<PlaylistDto>>()
    private val recentPlaylistDtos = ConcurrentHashMap<String, Pair<Long, PlaylistDto>>()
    private val recentlyAddedTracksByPlaylist = ConcurrentHashMap<String, MutableList<Pair<Long, Track>>>()
    private val recentlyRemovedUrisByPlaylist = ConcurrentHashMap<String, MutableList<Pair<Long, String>>>()
    private val sessionPlaylistLibraryStates = ConcurrentHashMap<String, Boolean>()
    private val recentlyFollowedPlaylists = ConcurrentHashMap<String, Pair<Long, Playlist>>()
    private val recentlyUnfollowedPlaylistIds = ConcurrentHashMap<String, Long>()

    private val _showFollowChanges = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 16)
    override val showFollowChanges: Flow<Pair<String, Boolean>> = _showFollowChanges.asSharedFlow()

    private val _episodeSavedChanges = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 16)
    override val episodeSavedChanges: Flow<Pair<String, Boolean>> = _episodeSavedChanges.asSharedFlow()

    private val _albumSavedChanges = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 16)
    override val albumSavedChanges: Flow<Pair<String, Boolean>> = _albumSavedChanges.asSharedFlow()

    private val savedAlbumList = SavedAlbums(
        loadPage = ::savedAlbumsPage,
        readCache = localCache::loadAlbums,
        writeCache = localCache::saveAlbums,
    )
    override val savedAlbums: StateFlow<List<Album>> = savedAlbumList.albums

    /** Abfragen und Ändern nacheinander: So überholt keine Antwort mit altem Stand eine neuere Änderung. */
    private val albumSavedState = Mutex()
    private val sessionAlbumSavedStates = ConcurrentHashMap<String, Boolean>()

    private val sessionFollowStates = ConcurrentHashMap<String, Boolean>()
    private val sessionFollowedProfiles = ConcurrentHashMap<String, FollowedProfile>()
    private val sessionShowFollowStates = ConcurrentHashMap<String, Boolean>()
    private val sessionEpisodeSavedStates = ConcurrentHashMap<String, Boolean>()
    private val sessionLikedStates = ConcurrentHashMap<String, Boolean>()

    @Volatile
    private var isFollowingScopeForbidden = false

    @Volatile
    private var cachedFollowedProfiles: List<FollowedProfile>? = null
    @Volatile
    private var cachedFollowedProfilesTime = 0L

    @Volatile
    private var cachedUser: UserProfile? = null
    @Volatile
    private var cachedUserTime = 0L

    @Volatile
    private var cachedPlaylists: List<Playlist> = emptyList()
    @Volatile
    private var cachedPlaylistsTime = 0L

    /** Wo die Liste hinter [cachedPlaylists] bei Spotify weitergeht; `null`, wenn sie dort endet. */
    @Volatile
    private var cachedPlaylistsNextOffset: Int? = null

    /** Stand jeder Playlist, wie ihn die App zuletzt gesehen hat: in einer Liste, auf ihrer Seite oder nach einer eigenen Änderung. */
    private val seenSnapshots = ConcurrentHashMap<String, String>()

    @Volatile
    private var cachedRecentlyPlayed: List<Track> = emptyList()
    @Volatile
    private var cachedRecentlyPlayedTime = 0L

    @Volatile
    private var cachedTopTracks: List<Track> = emptyList()
    @Volatile
    private var cachedTopTracksTime = 0L

    private val topTracksByRangeCache = ConcurrentHashMap<String, Pair<Long, List<Track>>>()
    private val topArtistsByRangeCache = ConcurrentHashMap<String, Pair<Long, List<FollowedProfile>>>()

    @Volatile
    private var cachedRecentEntries: List<RecentPlayEntry> = emptyList()
    @Volatile
    private var cachedRecentEntriesTime = 0L

    @Volatile
    private var cachedSavedShows: List<PodcastShow> = emptyList()
    @Volatile
    private var cachedSavedShowsTime = 0L

    @Volatile
    private var cachedSavedEpisodes: List<PodcastEpisode> = emptyList()
    @Volatile
    private var cachedSavedEpisodesTime = 0L

    /** Künstler und Album eines Songs ändern sich nicht; jeder Song wird daher höchstens einmal abgefragt. */
    private val trackDetails = object : LinkedHashMap<String, Pair<Track, List<PlayerArtistRef>>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Track, List<PlayerArtistRef>>>): Boolean =
            size > MAX_TRACK_DETAILS
    }

    @Volatile
    private var cachedLikedTracksPage: Page<Track>? = null
    @Volatile
    private var cachedLikedTracksTime = 0L

    init {
        cachedUser = loadUserFromPrefs()
        cachedRecentlyPlayed = loadTracksFromPrefs("cached_recent")
        cachedTopTracks = loadTracksFromPrefs("cached_top")
        cachedPlaylists = loadPlaylistsFromPrefs()
        cachedSavedShows = loadShowsFromPrefs()
        val likedFromPrefs = loadTracksFromPrefs("cached_liked")
        if (likedFromPrefs.isNotEmpty()) {
            cachedLikedTracksPage = Page(items = likedFromPrefs, total = likedFromPrefs.size, nextOffset = null)
        }
        // Der Verlauf wird aus früheren Abfragen aufgefüllt und darf nicht in ein anderes Konto übergehen
        authManager?.let { manager ->
            appScope.launch {
                manager.authState.collect {
                    if (it == AuthState.LoggedOut) {
                        forgetRecentTracks()
                        savedAlbumList.clear()
                        // Erst nach einer noch laufenden Änderung, sonst schreibt sie den Stand des alten Kontos zurück
                        albumSavedState.withLock { sessionAlbumSavedStates.clear() }
                    }
                }
            }
        }
        appScope.launch(Dispatchers.IO) { savedAlbumList.restore() }
    }

    private fun forgetRecentTracks() {
        cachedRecentlyPlayed = emptyList()
        cachedRecentlyPlayedTime = 0L
        cachedRecentEntries = emptyList()
        cachedRecentEntriesTime = 0L
        saveTracksToPrefs("cached_recent", emptyList())
    }

    private fun savePlaylistsToPrefs(playlists: List<Playlist>) = localCache.savePlaylists(playlists)

    private fun loadPlaylistsFromPrefs(): List<Playlist> = localCache.loadPlaylists()

    private fun saveShowsToPrefs(shows: List<PodcastShow>) = localCache.saveShows(shows)

    private fun loadShowsFromPrefs(): List<PodcastShow> = localCache.loadShows()

    private fun saveUserToPrefs(user: UserProfile) = localCache.saveUser(user)

    private fun loadUserFromPrefs(): UserProfile? = localCache.loadUser()

    private fun saveTracksToPrefs(key: String, tracks: List<Track>) = localCache.saveTracks(key, tracks)

    private fun loadTracksFromPrefs(key: String): List<Track> = localCache.loadTracks(key)

    override suspend fun currentUser(): Result<UserProfile> = io {
        val now = System.currentTimeMillis()
        if (cachedUser != null && (QuotaManager.isQuotaExceeded || now - cachedUserTime < USER_CACHE_TTL_MS)) {
            return@io cachedUser!!
        }
        if (!QuotaManager.isQuotaExceeded) {
            try {
                val user = api.getCurrentUser().toDomain()
                cachedUser = user
                cachedUserTime = System.currentTimeMillis()
                saveUserToPrefs(user)
                return@io user
            } catch (e: Exception) {
                if (e is HttpException && e.code() == 429) {
                    val retryAfter = e.response()?.headers()?.get("Retry-After")?.toLongOrNull() ?: 60L
                    QuotaManager.markQuotaExceeded(retryAfter)
                }
            }
        }
        val fallback = cachedUser ?: loadUserFromPrefs()
        if (fallback != null) {
            cachedUser = fallback
            return@io fallback
        }
        // Generischer Fallback ausschließlich aus vorhandenen eigenen Bibliotheks-Playlists (ohne hartkodierte Nutzerdaten)
        val ownerPlaylist = cachedPlaylists.firstOrNull { !it.ownerId.isNullOrBlank() }
        if (ownerPlaylist != null) {
            val fallbackUser = UserProfile(
                id = ownerPlaylist.ownerId.orEmpty(),
                displayName = ownerPlaylist.ownerName?.takeIf { it.isNotBlank() } ?: currentAppStrings.playlistActionTexts.spotifyUser,
                imageUrl = null,
                product = null,
                country = null,
            )
            cachedUser = fallbackUser
            return@io fallbackUser
        }
        throw UserMessageException(currentAppStrings.playlistActionTexts.profileLoadFailed)
    }

    override suspend fun playlists(offset: Int, limit: Int): Result<Page<Playlist>> = io {
        val safeLimit = limit.coerceIn(1, 50)
        val now = System.currentTimeMillis()
        if (
            offset == 0 &&
            cachedPlaylists.isNotEmpty() &&
            cachedPlaylists.any { !it.ownerId.isNullOrBlank() } &&
            now - cachedPlaylistsTime < CACHE_TTL_MS
        ) {
            return@io Page(
                items = cachedPlaylists,
                total = cachedPlaylists.size,
                nextOffset = cachedPlaylistsNextOffset,
            )
        }
        val fallback = if (cachedPlaylists.isNotEmpty()) cachedPlaylists else loadPlaylistsFromPrefs()
        val cacheHeader = if (cachedPlaylistsTime == 0L) NO_CACHE_HEADER else null
        try {
            // Die erste Seite immer ganz: Sie gilt danach eine Weile auch für Bereiche, die mehr brauchen als der erste
            val pageSize = if (offset == 0) PLAYLIST_PAGE_SIZE else safeLimit
            val page = api.getMyPlaylists(limit = pageSize, offset = offset, cacheControl = cacheHeader)
            val nextOffset = page.computeNextOffset(offset)
            val serverFiltered = page.items
                .filterNotNull()
                .map { it.toDomain() }
            serverFiltered.forEach { noteSnapshot(it.id, it.snapshotId) }
            val filtered = if (offset == 0) {
                mergePendingLibraryPlaylists(serverFiltered)
            } else {
                serverFiltered
            }
            if (offset == 0) {
                cachedPlaylists = filtered
                cachedPlaylistsNextOffset = nextOffset
                cachedPlaylistsTime = System.currentTimeMillis()
                savePlaylistsToPrefs(filtered)
            }
            Page(
                items = filtered,
                total = maxOf(page.total, filtered.size),
                nextOffset = nextOffset,
                rawPageSize = page.items.size,
            )
        } catch (e: Exception) {
            if (offset == 0 && fallback.isNotEmpty()) {
                val mergedFallback = mergePendingLibraryPlaylists(fallback)
                cachedPlaylists = mergedFallback
                Page(
                    items = mergedFallback,
                    total = mergedFallback.size,
                    nextOffset = cachedPlaylistsNextOffset,
                    fallbackReason = e,
                )
            } else {
                throw e
            }
        }
    }

    override suspend fun likedTracks(offset: Int, limit: Int): Result<Page<Track>> = io {
        val safeLimit = limit.coerceIn(1, 50)
        val now = System.currentTimeMillis()

        // 1. In-Memory Cache prüfen (falls frisch, sofort zurückgeben)
        if (offset == 0 && cachedLikedTracksPage != null && now - cachedLikedTracksTime < CACHE_TTL_MS) {
            return@io cachedLikedTracksPage!!
        }

        // 2. Persistenter Fallback aus SharedPreferences prüfen
        val prefsFallback = if (offset == 0) {
            cachedLikedTracksPage ?: loadTracksFromPrefs("cached_liked").takeIf { it.isNotEmpty() }?.let {
                Page(items = it, total = it.size, nextOffset = null)
            }
        } else null

        if (prefsFallback != null && (QuotaManager.isQuotaExceeded || now - cachedLikedTracksTime < CACHE_TTL_MS)) {
            cachedLikedTracksPage = prefsFallback
            return@io prefsFallback
        }

        // 3. Web-API nur anfragen, wenn Quota nicht überschritten ist
        if (!QuotaManager.isQuotaExceeded) {
            try {
                val page = api.getSavedTracks(limit = safeLimit, offset = offset)
                val domainPage = Page(
                    items = page.items.mapNotNull { it?.resolved?.toDomain(addedAt = it.addedAt) },
                    total = page.total,
                    nextOffset = page.computeNextOffset(offset),
                    rawPageSize = page.items.size,
                )
                if (offset == 0) {
                    cachedLikedTracksPage = domainPage
                    cachedLikedTracksTime = System.currentTimeMillis()
                    domainPage.items.forEach { sessionLikedStates[it.id] = true }
                    saveTracksToPrefs("cached_liked", domainPage.items)
                }
                return@io domainPage
            } catch (e: Exception) {
                if (e is HttpException && e.code() == 429) {
                    val retryAfter = e.response()?.headers()?.get("Retry-After")?.toLongOrNull() ?: 60L
                    QuotaManager.markQuotaExceeded(retryAfter)
                }
                DiagnosticsLogger.logWarn(LogCategory.HTTP, "Liked-Tracks Abruf über Web-API fehlgeschlagen: ${e.message}")
            }
        }

        // 4. Fallback 1: Disk-Cache aus SharedPreferences
        if (prefsFallback != null) {
            cachedLikedTracksPage = prefsFallback
            return@io prefsFallback
        }

        // 5. Fallback 2: Tracks aus Playlists des Nutzers laden (funktioniert immer mit HTTP 200)
        if (offset == 0) {
            val userPlaylists = if (cachedPlaylists.isNotEmpty()) cachedPlaylists else loadPlaylistsFromPrefs()
            val targetPlaylist = userPlaylists.firstOrNull { p ->
                val lower = p.name.lowercase()
                lower.contains("liebling") || lower.contains("liked") || lower.contains("favorit") || lower.contains("best")
            } ?: userPlaylists.firstOrNull()

            if (targetPlaylist != null) {
                val pTracks = runCatching {
                    playlistTracks(targetPlaylist.id, offset = 0, limit = 50).getOrNull()?.items.orEmpty()
                }.getOrDefault(emptyList())

                if (pTracks.isNotEmpty()) {
                    pTracks.forEach { sessionLikedStates[it.id] = true }
                    val syntheticPage = Page(items = pTracks, total = pTracks.size, nextOffset = null)
                    cachedLikedTracksPage = syntheticPage
                    cachedLikedTracksTime = System.currentTimeMillis()
                    saveTracksToPrefs("cached_liked", pTracks)
                    DiagnosticsLogger.logInfo(
                        LogCategory.HTTP,
                        "Lieblingssongs nahtlos aus Playlist '${targetPlaylist.name}' bereitgestellt (${pTracks.size} Titel)",
                    )
                    return@io syntheticPage
                }
            }

            // 6. Fallback 3: Bekannte gelikte Tracks aus kürzlich gehörten / Top-Tracks
            val localLiked = (cachedTopTracks + cachedRecentlyPlayed)
                .filter { sessionLikedStates[it.id] == true }
                .distinctBy { it.id }
            if (localLiked.isNotEmpty()) {
                val syntheticPage = Page(items = localLiked, total = localLiked.size, nextOffset = null)
                cachedLikedTracksPage = syntheticPage
                cachedLikedTracksTime = System.currentTimeMillis()
                saveTracksToPrefs("cached_liked", localLiked)
                return@io syntheticPage
            }
        }

        Page(items = emptyList(), total = 0, nextOffset = null)
    }

    override suspend fun topTracks(limit: Int, timeRange: String): Result<List<Track>> = io {
        val safeLimit = limit.coerceIn(1, 50)
        val now = System.currentTimeMillis()
        topTracksByRangeCache[timeRange]?.let { (cachedTime, cachedList) ->
            if (cachedList.isNotEmpty() && (QuotaManager.isQuotaExceeded || now - cachedTime < CACHE_TTL_MS)) {
                return@io cachedList.take(safeLimit)
            }
        }
        if (!QuotaManager.isQuotaExceeded) {
            try {
                val tracks = api.getTopTracks(limit = safeLimit, timeRange = timeRange).items.mapNotNull { it?.toDomain() }
                if (tracks.isNotEmpty()) {
                    val ts = System.currentTimeMillis()
                    topTracksByRangeCache[timeRange] = ts to tracks
                    cachedTopTracks = tracks
                    cachedTopTracksTime = ts
                    saveTracksToPrefs("cached_top_$timeRange", tracks)
                    saveTracksToPrefs("cached_top", tracks)
                    return@io tracks.take(safeLimit)
                }
            } catch (e: Exception) {
                if (e is HttpException && e.code() == 429) {
                    val retryAfter = e.response()?.headers()?.get("Retry-After")?.toLongOrNull() ?: 60L
                    QuotaManager.markQuotaExceeded(retryAfter)
                }
            }
        }

        topTracksByRangeCache[timeRange]?.second?.takeIf { it.isNotEmpty() }?.let {
            return@io it.take(safeLimit)
        }

        val fromRangePrefs = loadTracksFromPrefs("cached_top_$timeRange")
        if (fromRangePrefs.isNotEmpty()) {
            topTracksByRangeCache[timeRange] = System.currentTimeMillis() to fromRangePrefs
            return@io fromRangePrefs.take(safeLimit)
        }

        if (cachedTopTracks.isNotEmpty()) {
            return@io cachedTopTracks.take(safeLimit)
        }

        val fromPrefs = loadTracksFromPrefs("cached_top")
        if (fromPrefs.isNotEmpty()) {
            cachedTopTracks = fromPrefs
            return@io fromPrefs.take(safeLimit)
        }

        // Fallback aus eigener geladener Playlist (nur falls bereits Playlists vorhanden sind)
        val fallbackPlaylistId = cachedPlaylists.getOrNull(1)?.id ?: cachedPlaylists.firstOrNull()?.id
            ?: return@io emptyList()
        val playlistTracksResult = runCatching {
            playlistTracks(fallbackPlaylistId, offset = 0, limit = safeLimit.coerceAtLeast(10)).getOrNull()?.items.orEmpty()
        }.getOrDefault(emptyList())

        if (playlistTracksResult.isNotEmpty()) {
            val ts = System.currentTimeMillis()
            topTracksByRangeCache[timeRange] = ts to playlistTracksResult
            cachedTopTracks = playlistTracksResult
            cachedTopTracksTime = ts
            saveTracksToPrefs("cached_top_$timeRange", playlistTracksResult)
            saveTracksToPrefs("cached_top", playlistTracksResult)
            return@io playlistTracksResult.take(safeLimit)
        }

        emptyList()
    }

    override suspend fun topArtists(limit: Int, timeRange: String): Result<List<FollowedProfile>> = io {
        val safeLimit = limit.coerceIn(1, 50)
        val now = System.currentTimeMillis()
        topArtistsByRangeCache[timeRange]?.let { (cachedTime, cachedList) ->
            if (cachedList.isNotEmpty() && (QuotaManager.isQuotaExceeded || now - cachedTime < PROFILE_CACHE_TTL_MS)) {
                return@io cachedList.take(safeLimit)
            }
        }
        if (!QuotaManager.isQuotaExceeded) {
            try {
                val artists = api.getTopArtists(limit = safeLimit, timeRange = timeRange)
                    .items
                    .mapNotNull { it?.toFollowedProfile() }
                if (artists.isNotEmpty()) {
                    topArtistsByRangeCache[timeRange] = System.currentTimeMillis() to artists
                    return@io artists.take(safeLimit)
                }
            } catch (e: Exception) {
                if (e is HttpException && e.code() == 429) {
                    val retryAfter = e.response()?.headers()?.get("Retry-After")?.toLongOrNull() ?: 60L
                    QuotaManager.markQuotaExceeded(retryAfter)
                }
            }
        }

        topArtistsByRangeCache[timeRange]?.second?.takeIf { it.isNotEmpty() }?.let {
            return@io it.take(safeLimit)
        }

        // Fallback: Aus gefolgten Künstlern + Top-Tracks ableiten
        val followed = runCatching { followedProfiles().getOrDefault(emptyList()) }.getOrDefault(emptyList())
            .filter { it.type == ProfileType.ARTIST }
        val tracksForRange = topTracksByRangeCache[timeRange]?.second ?: cachedTopTracks
        val derivedFromTracks = tracksForRange
            .flatMap { track -> track.artists.map { artistName -> artistName to track } }
            .groupBy({ it.first }, { it.second })
            .entries
            .sortedByDescending { it.value.size }
            .mapIndexed { idx, (artistName, artistTracks) ->
                val firstTrack = artistTracks.first()
                FollowedProfile(
                    id = "artist_${artistName.lowercase().hashCode()}",
                    uri = "spotify:artist:${firstTrack.id}",
                    name = artistName,
                    subtitle = currentAppStrings.playlistActionTexts.topSongs(artistTracks.size),
                    imageUrl = firstTrack.imageUrl,
                    type = ProfileType.ARTIST,
                    popularity = firstTrack.popularity ?: (85 - idx * 2).coerceIn(40, 95),
                )
            }
        val combined = (followed + derivedFromTracks)
            .distinctBy { it.name.lowercase().trim() }
            .take(safeLimit)
        if (combined.isNotEmpty()) {
            topArtistsByRangeCache[timeRange] = System.currentTimeMillis() to combined
        }
        combined
    }

    override suspend fun recentlyPlayed(limit: Int): Result<List<Track>> = io {
        val now = System.currentTimeMillis()
        if (cachedRecentlyPlayed.isNotEmpty() && (QuotaManager.isQuotaExceeded || now - cachedRecentlyPlayedTime < CACHE_TTL_MS)) {
            return@io cachedRecentlyPlayed.take(limit)
        }
        if (!QuotaManager.isQuotaExceeded) {
            try {
                val played = api.getRecentlyPlayed(limit = RECENT_HISTORY_SIZE).items.mapNotNull { it.track?.toDomain() }
                if (played.isNotEmpty()) {
                    val tracks = mergeRecentTracks(played, cachedRecentlyPlayed)
                    cachedRecentlyPlayed = tracks
                    cachedRecentlyPlayedTime = System.currentTimeMillis()
                    saveTracksToPrefs("cached_recent", tracks)
                    return@io tracks.take(limit)
                }
            } catch (e: Exception) {
                if (e is HttpException && e.code() == 429) {
                    val retryAfter = e.response()?.headers()?.get("Retry-After")?.toLongOrNull() ?: 60L
                    QuotaManager.markQuotaExceeded(retryAfter)
                }
            }
        }

        if (cachedRecentlyPlayed.isNotEmpty()) {
            return@io cachedRecentlyPlayed.take(limit)
        }

        val fromPrefs = loadTracksFromPrefs("cached_recent")
        if (fromPrefs.isNotEmpty()) {
            cachedRecentlyPlayed = fromPrefs
            return@io fromPrefs.take(limit)
        }

        // Zuverlässiger Fallback aus der ersten Playlist des Nutzers (nur falls vorhanden)
        val firstPlaylistId = cachedPlaylists.firstOrNull()?.id
            ?: return@io emptyList()
        val playlistTracksResult = runCatching {
            playlistTracks(firstPlaylistId, offset = 0, limit = limit.coerceAtLeast(10)).getOrNull()?.items.orEmpty()
        }.getOrDefault(emptyList())

        // Nur als Lückenfüller zeigen und nicht als „gehört“ merken
        playlistTracksResult.take(limit)
    }

    override suspend fun recentlyPlayedEntries(limit: Int): Result<List<RecentPlayEntry>> = io {
        val safeLimit = limit.coerceIn(1, 50)
        val now = System.currentTimeMillis()
        if (cachedRecentEntries.isNotEmpty() && (QuotaManager.isQuotaExceeded || now - cachedRecentEntriesTime < CACHE_TTL_MS)) {
            return@io cachedRecentEntries.take(safeLimit)
        }
        if (!QuotaManager.isQuotaExceeded) {
            try {
                val items = api.getRecentlyPlayed(limit = RECENT_HISTORY_SIZE).items
                val entries = items.mapNotNull { history ->
                    val domainTrack = history.track?.toDomain(addedAt = history.playedAt) ?: return@mapNotNull null
                    RecentPlayEntry(
                        track = domainTrack,
                        playedAtIso = history.playedAt.orEmpty(),
                        contextUri = history.context?.uri,
                    )
                }
                if (entries.isNotEmpty()) {
                    cachedRecentEntries = entries
                    cachedRecentEntriesTime = System.currentTimeMillis()
                    val distinctTracks = mergeRecentTracks(entries.map { it.track }, cachedRecentlyPlayed)
                    cachedRecentlyPlayed = distinctTracks
                    cachedRecentlyPlayedTime = cachedRecentEntriesTime
                    saveTracksToPrefs("cached_recent", distinctTracks)
                    return@io entries.take(safeLimit)
                }
            } catch (e: Exception) {
                if (e is HttpException && e.code() == 429) {
                    val retryAfter = e.response()?.headers()?.get("Retry-After")?.toLongOrNull() ?: 60L
                    QuotaManager.markQuotaExceeded(retryAfter)
                }
            }
        }
        if (cachedRecentEntries.isNotEmpty()) {
            return@io cachedRecentEntries.take(safeLimit)
        }
        val fallbackTracks = recentlyPlayed(safeLimit).getOrDefault(emptyList())
        fallbackTracks.map { t ->
            RecentPlayEntry(track = t, playedAtIso = t.addedAt.orEmpty())
        }
    }

    private val embedHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val embedJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    override fun invalidatePlaylistCache(playlistId: String) {
        val now = System.currentTimeMillis()
        dirtyPlaylistTimestamps[playlistId] = now
        recentPlaylistDtos.remove(playlistId)
        cachedPlaylistsTime = 0L
        runCatching {
            val iterator = httpCache?.urls() ?: return@runCatching
            while (iterator.hasNext()) {
                val url = iterator.next()
                if (url.contains("/playlists/$playlistId") || url.contains("/me/playlists") || url.contains("/me/library")) {
                    iterator.remove()
                }
            }
        }
    }

    private fun noteSnapshot(playlistId: String, snapshotId: String?) {
        if (!snapshotId.isNullOrBlank()) seenSnapshots[playlistId] = snapshotId
    }

    private fun mergePendingLibraryPlaylists(serverItems: List<Playlist>): List<Playlist> {
        val now = System.currentTimeMillis()
        val serverIds = serverItems.mapTo(HashSet(serverItems.size)) { it.id }

        // Abgelaufene oder bereits vom Server bestätigte Unfollow-Marker aufräumen
        val removedIds = HashSet<String>()
        recentlyUnfollowedPlaylistIds.entries.removeIf { (id, ts) ->
            val expiredOrSynced = now - ts > PENDING_TRACK_WINDOW_MS || id !in serverIds
            if (!expiredOrSynced) removedIds.add(id)
            expiredOrSynced
        }

        // Noch nicht vom Server synchronisierte hinzugefügte Playlisten vorne einfügen
        val extraAdded = mutableListOf<Playlist>()
        recentlyFollowedPlaylists.entries.removeIf { (id, pair) ->
            val (ts, playlist) = pair
            val expiredOrSynced = now - ts > PENDING_TRACK_WINDOW_MS || id in serverIds
            if (!expiredOrSynced) extraAdded.add(playlist)
            expiredOrSynced
        }

        val cleanedServer = if (removedIds.isEmpty()) serverItems else serverItems.filterNot { it.id in removedIds }
        return if (extraAdded.isEmpty()) cleanedServer else extraAdded + cleanedServer
    }

    private fun isPlaylistDirty(playlistId: String): Boolean {
        val ts = dirtyPlaylistTimestamps[playlistId] ?: return false
        if (System.currentTimeMillis() - ts > DIRTY_PLAYLIST_WINDOW_MS) {
            dirtyPlaylistTimestamps.remove(playlistId)
            return false
        }
        return true
    }

    private fun currentIsoUtcTimestamp(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun mergePendingPlaylistMutations(playlistId: String, serverItems: List<Track>): List<Track> {
        val now = System.currentTimeMillis()
        var result = serverItems

        // 1. Kürzlich entfernte URIs gegen Spotify Read-Replica-Verzögerung herausfiltern
        recentlyRemovedUrisByPlaylist[playlistId]?.let { removedList ->
            synchronized(removedList) {
                val serverUris = result.mapTo(HashSet(result.size)) { it.uri }
                removedList.removeAll { (ts, uri) ->
                    now - ts > PENDING_TRACK_WINDOW_MS || uri !in serverUris
                }
                if (removedList.isEmpty()) {
                    recentlyRemovedUrisByPlaylist.remove(playlistId)
                } else {
                    val pendingRemovedUris = removedList.mapTo(HashSet()) { it.second }
                    result = result.filterNot { it.uri in pendingRemovedUris }
                }
            }
        }

        // 2. Kürzlich hinzugefügte Tracks ergänzen, falls Spotify-CDN noch nicht aktualisiert hat
        val pendingList = recentlyAddedTracksByPlaylist[playlistId] ?: return result
        synchronized(pendingList) {
            val serverUris = result.mapTo(HashSet(result.size)) { it.uri }
            pendingList.removeAll { (ts, track) ->
                now - ts > PENDING_TRACK_WINDOW_MS || track.uri in serverUris
            }
            if (pendingList.isEmpty()) {
                recentlyAddedTracksByPlaylist.remove(playlistId)
                return result
            }
            val missing = pendingList.map { it.second }
            return result + missing
        }
    }

    /**
     * Dedupliziert parallele oder unmittelbar aufeinanderfolgende `GET /v1/playlists/{id}`-Aufrufe
     * (z. B. beim Öffnen einer Playlist zwischen Metadaten-Load und Track-Fallback), sodass pro Öffnen
     * genau ein einzelner HTTP-Aufruf erfolgt und das Ergebnis für den Fallback wiederverwendet wird.
     */
    private suspend fun fetchPlaylistDtoDeduplicated(
        id: String,
        forceRefresh: Boolean,
        cacheHeader: String?,
    ): PlaylistDto {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            recentPlaylistDtos[id]?.let { (ts, cachedDto) ->
                if (now - ts < PLAYLIST_DTO_DEDUP_MS) {
                    return cachedDto
                }
            }
        }

        // Laufenden parallelen Request für dieselbe Playlist direkt mitbenutzen
        inFlightPlaylistDtos[id]?.let { existing ->
            if (existing.isActive) {
                return existing.await()
            }
        }

        val created = appScope.async(Dispatchers.IO) {
            try {
                val dto = api.getPlaylist(id, cacheControl = cacheHeader)
                recentPlaylistDtos[id] = System.currentTimeMillis() to dto
                noteSnapshot(id, dto.snapshotId)
                dto
            } finally {
                // In-flight Eintrag erst entfernen, nachdem das Ergebnis im recentPlaylistDtos-Cache liegt
                inFlightPlaylistDtos.entries.removeIf { it.key == id && !it.value.isActive }
            }
        }
        val raced = inFlightPlaylistDtos.putIfAbsent(id, created)
        if (raced != null && raced.isActive) {
            created.cancel()
            return raced.await()
        }
        if (raced != null) {
            inFlightPlaylistDtos[id] = created
        }
        return try {
            created.await()
        } finally {
            inFlightPlaylistDtos.remove(id, created)
        }
    }

    override suspend fun playlist(id: String, forceRefresh: Boolean): Result<Playlist> = io {
        val cachedMatch = cachedPlaylists.firstOrNull { it.id == id }
        val cacheHeader = if (forceRefresh || isPlaylistDirty(id)) NO_CACHE_HEADER else null
        try {
            val domain = fetchPlaylistDtoDeduplicated(
                id = id,
                forceRefresh = forceRefresh,
                cacheHeader = cacheHeader,
            ).toDomain()
            val resolved = if (domain.ownerId.isNullOrBlank() && cachedMatch != null) {
                domain.copy(
                    ownerId = cachedMatch.ownerId,
                    collaborative = domain.collaborative || cachedMatch.collaborative,
                )
            } else {
                domain
            }
            if (forceRefresh && cachedPlaylists.any { it.id == id }) {
                cachedPlaylists = cachedPlaylists.map { existing ->
                    if (existing.id == id) {
                        resolved.copy(
                            trackCount = maxOf(resolved.trackCount, existing.trackCount.takeIf { resolved.trackCount == 0 } ?: 0),
                        )
                    } else {
                        existing
                    }
                }
                savePlaylistsToPrefs(cachedPlaylists)
                _playlistMetadataUpdates.tryEmit(resolved)
            }
            resolved
        } catch (e: HttpException) {
            if (e.code() in FALLBACK_CODES) {
                val entity = fetchEmbedEntity(id) ?: return@io (cachedMatch ?: throw e)
                Playlist(
                    id = id,
                    name = entity.title ?: entity.name ?: cachedMatch?.name ?: "Playlist",
                    uri = entity.uri ?: "spotify:playlist:$id",
                    description = cachedMatch?.description,
                    imageUrl = entity.coverArt?.sources?.firstOrNull()?.url ?: cachedMatch?.imageUrl,
                    ownerName = entity.subtitle?.replace('\u00A0', ' ')?.trim() ?: cachedMatch?.ownerName,
                    trackCount = entity.trackList.size.takeIf { it > 0 } ?: (cachedMatch?.trackCount ?: 0),
                    ownerId = cachedMatch?.ownerId,
                    collaborative = cachedMatch?.collaborative ?: false,
                    isPublic = cachedMatch?.isPublic,
                    snapshotId = cachedMatch?.snapshotId,
                )
            } else {
                throw e
            }
        }
    }

    override suspend fun playlistTracks(
        id: String,
        offset: Int,
        limit: Int,
        forceRefresh: Boolean,
    ): Result<Page<Track>> = io {
        val safeLimit = limit.coerceIn(1, 100)
        val cacheHeader = if (forceRefresh || isPlaylistDirty(id)) NO_CACHE_HEADER else null
        var restrictedHttpCode: Int? = null

        val page: PagingObject<PlaylistTrackDto>? = try {
            api.getPlaylistItems(
                playlistId = id,
                limit = safeLimit,
                offset = offset,
                additionalTypes = "track,episode",
                cacheControl = cacheHeader,
            )
        } catch (e: HttpException) {
            if (e.code() in FALLBACK_CODES) {
                restrictedHttpCode = e.code()
                try {
                    api.getPlaylistTracks(
                        playlistId = id,
                        limit = safeLimit,
                        offset = offset,
                        additionalTypes = "track,episode",
                        cacheControl = cacheHeader,
                    )
                } catch (e2: HttpException) {
                    if (e2.code() in FALLBACK_CODES) {
                        restrictedHttpCode = e2.code()
                        null
                    } else {
                        throw e2
                    }
                }
            } else {
                throw e
            }
        }

        if (page != null) {
            val rawCount = page.items.size
            val nextOff = page.computeNextOffset(offset)
            val mappedItems = page.items.mapNotNull { item ->
                item?.resolved?.takeIf { (it.type == "track" || it.type == "episode") && !it.isLocal }?.toDomain(addedAt = item.addedAt)
            }
            val mergedItems = if (nextOff == null) {
                // Auf der finalen Seite (auch bei >100 Songs) ggf. noch nicht replizierte Hinzufügungen & Löschungen anwenden
                mergePendingPlaylistMutations(id, mappedItems)
            } else {
                val removedUris = recentlyRemovedUrisByPlaylist[id]?.let { list ->
                    synchronized(list) { list.mapTo(HashSet()) { it.second } }
                }.orEmpty()
                if (removedUris.isEmpty()) mappedItems else mappedItems.filterNot { it.uri in removedUris }
            }
            return@io Page(
                items = mergedItems,
                total = maxOf(page.total, offset + mergedItems.size),
                nextOffset = nextOff,
                rawPageSize = rawCount,
            )
        }

        // Fallback 1: Bereits geladene / deduplizierte GET /v1/playlists/{id}-Metadaten auf eingebettete Tracks prüfen
        if (offset == 0) {
            val embeddedPair = runCatching {
                val dto = fetchPlaylistDtoDeduplicated(
                    id = id,
                    forceRefresh = forceRefresh,
                    cacheHeader = cacheHeader,
                )
                val rawItems = dto.items?.items.orEmpty().ifEmpty { dto.tracks?.items.orEmpty() }
                val tracks = rawItems.mapNotNull { item ->
                    item?.resolved?.takeIf { (it.type == "track" || it.type == "episode") && !it.isLocal }?.toDomain(addedAt = item.addedAt)
                }
                Triple(tracks, rawItems.size, dto.trackTotal)
            }.getOrNull()
            if (embeddedPair != null && embeddedPair.first.isNotEmpty()) {
                val merged = mergePendingPlaylistMutations(id, embeddedPair.first)
                DiagnosticsLogger.logInfo(
                    category = LogCategory.HTTP,
                    message = "Playlist $id über eingebettete Metadaten-Tracks geladen (${merged.size} Titel, total=${embeddedPair.third})",
                )
                return@io Page(
                    items = merged,
                    total = maxOf(embeddedPair.third, merged.size),
                    nextOffset = null,
                    rawPageSize = embeddedPair.second,
                )
            }
        }

        // Fallback 2: Embed-Endpoint für öffentliche Playlists, sonst sauber typisiert als PlaylistRestrictedException
        fetchEmbedPlaylistTracks(playlistId = id, restrictedHttpCode = restrictedHttpCode ?: 403)
    }

    private suspend fun fetchEmbedPlaylistTracks(playlistId: String, restrictedHttpCode: Int = 403): Page<Track> {
        val entity = fetchEmbedEntity(playlistId, type = "playlist")
            ?: throw PlaylistRestrictedException(playlistId = playlistId, httpCode = restrictedHttpCode)
        val playlistTitle = entity.title ?: entity.name.orEmpty()
        val playlistCoverUrl = entity.coverArt?.sources?.firstOrNull()?.url
        val tracks = entity.trackList.mapNotNull { item ->
            val isTrack = item.uri.startsWith("spotify:track:")
            val isEpisode = item.uri.startsWith("spotify:episode:")
            if (!isTrack && !isEpisode) return@mapNotNull null
            val uri = item.uri
            val itemId = uri.substringAfterLast(':').takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val cleanArtists = item.subtitle.replace('\u00A0', ' ').trim()
            val artistList = cleanArtists.split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() }
            Track(
                id = itemId,
                uri = uri,
                name = item.title,
                artists = artistList,
                albumName = playlistTitle,
                albumUri = null,
                // Tracks erhalten Einzel-Cover über TrackCoverResolver; Podcast-Episoden das Playlist-/Show-Cover
                imageUrl = if (isTrack) "spotify:track:$itemId" else playlistCoverUrl,
                durationMs = item.duration,
                explicit = item.isExplicit,
            )
        }
        if (tracks.isEmpty()) {
            throw PlaylistRestrictedException(playlistId = playlistId, httpCode = restrictedHttpCode)
        }
        // Die ersten 12 sichtbaren Song-Cover parallel vorab auflösen, der Rest lädt beim Scrollen
        runCatching {
            val trackIds = tracks.filter { it.uri.startsWith("spotify:track:") }.take(12).map { it.id }
            if (trackIds.isNotEmpty()) {
                TrackCoverResolver.preloadBatch(trackIds)
            }
        }
        DiagnosticsLogger.logInfo(
            category = LogCategory.HTTP,
            message = "Fremde Playlist $playlistId erfolgreich über Embed-Fallback geladen (${tracks.size} Titel/Folgen)",
        )
        return Page(
            items = tracks,
            total = tracks.size,
            nextOffset = null,
        )
    }

    private fun fetchEmbedEntity(entityId: String, type: String = "playlist"): EmbedEntityDto? = runCatching {
        val request = Request.Builder()
            .url("https://open.spotify.com/embed/$type/$entityId")
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 17; Pixel 10 Pro XL) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36",
            )
            .get()
            .build()

        embedHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@runCatching null
            val html = response.body?.string() ?: return@runCatching null
            val match = NEXT_DATA_REGEX.find(html) ?: return@runCatching null
            val jsonStr = match.groupValues[1]
            val parsed = embedJson.decodeFromString<EmbedNextDataDto>(jsonStr)
            parsed.props?.pageProps?.state?.data?.entity
        }
    }.getOrNull()

    /**
     * Liest die echten monatlichen Hörer*innen direkt aus den OpenGraph-Meta-Tags von `open.spotify.com/artist/{id}`
     * (z. B. `<meta property="og:description" content="Artist · 1.4M monthly listeners."/>`), da die Feb-2026 Web-API
     * `followers` bei `GET /v1/artists/{id}` ausblendet.
     */
    private fun fetchArtistMonthlyListeners(artistId: String): Pair<Int?, String?> = runCatching {
        val request = Request.Builder()
            .url("https://open.spotify.com/artist/$artistId")
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 17; Pixel 10 Pro XL) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36",
            )
            .get()
            .build()

        embedHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@runCatching null to null
            val html = response.body?.string() ?: return@runCatching null to null
            val match = MONTHLY_LISTENERS_REGEX.find(html) ?: return@runCatching null to null
            val rawNum = match.groupValues[1].replace(",", "")
            val suffix = match.groupValues[2].uppercase()
            val value = rawNum.toDoubleOrNull() ?: return@runCatching null to null
            val count = when (suffix) {
                "M" -> (value * 1_000_000).toInt()
                "K" -> (value * 1_000).toInt()
                else -> value.toInt()
            }
            val texts = currentAppStrings.playlistActionTexts
            val formattedLabel = if (suffix == "M") {
                texts.monthlyListenersInMillions(rawNum)
            } else {
                texts.monthlyListeners.fill("value" to java.text.NumberFormat.getNumberInstance(texts.numberLocale).format(count))
            }
            count to formattedLabel
        }
    }.getOrDefault(null to null)

    override suspend fun search(query: String): Result<SearchResults> = io {
        if (query.isBlank()) return@io SearchResults()
        val result = api.search(
            query = query.trim(),
            type = "track,artist,album,playlist,show,episode",
            limit = SEARCH_LIMIT,
        )
        SearchResults(
            tracks = result.tracks?.items.orEmpty().mapNotNull { it?.toDomain() },
            artists = result.artists?.items.orEmpty()
                .mapNotNull { it?.toFollowedProfile() },
            albums = result.albums?.items.orEmpty().mapNotNull { it?.toDomain() },
            playlists = result.playlists?.items.orEmpty()
                .mapNotNull { it?.toDomain() },
            shows = result.shows?.items.orEmpty().mapNotNull { it?.toDomain() },
            episodes = result.episodes?.items.orEmpty().mapNotNull { it?.toDomain() },
        )
    }

    override suspend fun isFollowingArtist(artistId: String): Result<Boolean> = io {
        if (artistId.isBlank()) return@io false
        sessionFollowStates[artistId]?.let { return@io it }

        // 1. Echtzeit-Abfrage direkt in der offiziellen Spotify-App über SpotifyAppRemote.userApi
        val remoteState = playbackController.isUriInLibrary("spotify:artist:$artistId")
        if (remoteState != null) {
            sessionFollowStates[artistId] = remoteState
            return@io remoteState
        }

        // 2. Fallback: Web-API /me/following/contains oder /me/library/contains (nur falls Scope erlaubt)
        val webFollowed = if (!isFollowingScopeForbidden) {
            runCatching {
                api.checkFollowingArtists(type = "artist", ids = artistId).firstOrNull()
            }.getOrElse { error ->
                if (error is HttpException && error.code() == 403) {
                    isFollowingScopeForbidden = true
                }
                null
            }
        } else {
            null
        } ?: runCatching {
            api.checkLibrary("spotify:artist:$artistId").firstOrNull()
        }.getOrNull()

        if (webFollowed != null) {
            sessionFollowStates[artistId] = webFollowed
            webFollowed
        } else {
            // Unbekannt da getrennt oder offline – nicht die Map mit 'false' vergiften!
            false
        }
    }

    override suspend fun setArtistFollowed(profile: FollowedProfile, followed: Boolean): Result<Unit> = io {
        val artistId = profile.id
        val artistUri = "spotify:artist:$artistId"
        sessionFollowStates[artistId] = followed
        if (followed) {
            sessionFollowedProfiles[artistId] = profile
        } else {
            sessionFollowedProfiles.remove(artistId)
        }
        cachedFollowedProfiles = null
        cachedFollowedProfilesTime = 0L

        // 1. Direkt mit dem echten Spotify über SpotifyAppRemote.userApi synchronisieren
        val remoteSynced = playbackController.setUriInLibrary(artistUri, followed)

        // 2. Zusätzlich Web-API-Endpunkte (/me/following & /me/library) synchronisieren
        val webSynced = runCatching {
            val resp = if (followed) {
                api.followArtists(type = "artist", ids = artistId)
            } else {
                api.unfollowArtists(type = "artist", ids = artistId)
            }
            if (resp.isSuccessful) {
                true
            } else {
                val libResp = if (followed) api.saveToLibrary(artistUri) else api.removeFromLibrary(artistUri)
                libResp.isSuccessful
            }
        }.getOrDefault(false)

        DiagnosticsLogger.logInfo(
            category = LogCategory.HTTP,
            message = "Künstler-Follow synchronisiert: ${profile.name} ($artistId) -> followed=$followed (AppRemote=$remoteSynced, WebAPI=$webSynced)",
        )
        _followChanges.tryEmit(artistId to followed)
    }

    /** Prüft ohne Netzwerk-Blockade, ob aktuell eine aktive Internetverbindung besteht. */
    private fun isNetworkAvailable(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching true
        val active = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(active) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)

    override suspend fun isLiked(trackIds: List<String>): Result<List<Boolean>> = io {
        if (trackIds.isEmpty()) return@io emptyList()
        val uncachedIds = trackIds.filter { !sessionLikedStates.containsKey(it) }
        if (uncachedIds.isEmpty() || QuotaManager.isQuotaExceeded || !isNetworkAvailable()) {
            return@io trackIds.map { sessionLikedStates[it] ?: false }
        }
        uncachedIds.chunked(CHECK_CHUNK).forEach { chunk ->
            try {
                val results = api.checkLibrary(chunk.joinToString(",") { "spotify:track:$it" })
                chunk.zip(results).forEach { (id, liked) -> sessionLikedStates[id] = liked }
            } catch (e: HttpException) {
                if (e.code() == 429) {
                    val retryAfter = e.response()?.headers()?.get("Retry-After")?.toLongOrNull() ?: 60L
                    QuotaManager.markQuotaExceeded(retryAfter)
                }
                if (e.code() in FALLBACK_CODES) {
                    try {
                        val fallback = api.checkSavedTracks(chunk.joinToString(","))
                        chunk.zip(fallback).forEach { (id, liked) -> sessionLikedStates[id] = liked }
                    } catch (_: Exception) {
                        // Bei temporärem Fehler nicht dauerhaft als `false` cachen
                    }
                }
            } catch (_: Exception) {
                // Bei Offline/Timeout nicht dauerhaft als `false` im Cache festschreiben
            }
        }
        trackIds.map { sessionLikedStates[it] ?: false }
    }

    override suspend fun isLikedOrUnknown(trackId: String): Boolean? {
        isLiked(listOf(trackId))
        return sessionLikedStates[trackId]
    }

    override suspend fun setLiked(trackId: String, liked: Boolean): Result<Unit> = io {
        sessionLikedStates[trackId] = liked
        cachedLikedTracksTime = 0L // Cache invalidieren
        val uri = "spotify:track:$trackId"
        val primary = if (liked) api.saveToLibrary(uri) else api.removeFromLibrary(uri)
        if (!primary.isSuccessful) {
            if (primary.code() in FALLBACK_CODES) {
                val legacy = if (liked) api.saveTracks(trackId) else api.removeTracks(trackId)
                legacy.requireSuccess()
            } else {
                primary.requireSuccess()
            }
        }
        _likedChanges.tryEmit(trackId to liked)
    }

    override suspend fun devices(): Result<List<PlaybackDevice>> = io {
        if (!isNetworkAvailable()) return@io emptyList()
        api.getDevices().devices.mapNotNull { it.toDomain() }
    }

    override suspend fun transferPlayback(deviceId: String, play: Boolean): Result<Unit> = io {
        api.transferPlayback(TransferPlaybackRequest(deviceIds = listOf(deviceId), play = play)).requireSuccess()
    }

    override suspend fun setDeviceVolume(volumePercent: Int, deviceId: String?): Result<Unit> = io {
        api.setVolume(volumePercent = volumePercent.coerceIn(0, 100), deviceId = deviceId).requireSuccess()
    }

    override suspend fun userQueue(): Result<QueueState> = io {
        if (!isNetworkAvailable()) return@io QueueState()
        val dto = api.getQueue()
        val current = dto.currentlyPlaying?.toDomain()
        val upcoming = dto.queue.mapNotNull { it.toDomain() }
        QueueState(
            currentlyPlaying = current,
            queue = upcoming,
        )
    }

    override suspend fun followedProfiles(): Result<List<FollowedProfile>> = io {
        val now = System.currentTimeMillis()
        cachedFollowedProfiles?.let { cached ->
            if (QuotaManager.isQuotaExceeded || now - cachedFollowedProfilesTime < PROFILE_CACHE_TTL_MS) {
                val updated = (cached + sessionFollowedProfiles.values)
                    .distinctBy { it.id }
                    .filter { sessionFollowStates[it.id] != false }
                return@io updated
            }
        }
        if (QuotaManager.isQuotaExceeded) {
            val fallback = (cachedFollowedProfiles.orEmpty() + sessionFollowedProfiles.values)
                .distinctBy { it.id }
                .filter { sessionFollowStates[it.id] != false }
            return@io fallback
        }

        // 1. Primärer Versuch über GET /v1/me/following?type=artist (nur wenn Scope nicht 403 liefert)
        val directWebFollows = if (!isFollowingScopeForbidden && !QuotaManager.isQuotaExceeded) {
            try {
                api.getFollowedArtists(type = "artist", limit = 50).artists?.items
                    .orEmpty()
                    .filterNotNull()
                    .mapNotNull { it.toFollowedProfile() }
            } catch (error: Exception) {
                if (error is HttpException) {
                    if (error.code() == 403) {
                        isFollowingScopeForbidden = true
                        DiagnosticsLogger.logInfo(
                            category = LogCategory.HTTP,
                            message = "user-follow-read Scope fehlt (HTTP 403) – Web-Follow-Endpunkt deaktiviert, nutze App-Remote-Sync",
                        )
                    } else if (error.code() == 429) {
                        val retryAfter = error.response()?.headers()?.get("Retry-After")?.toLongOrNull() ?: 60L
                        QuotaManager.markQuotaExceeded(retryAfter)
                    }
                }
                null
            }
        } else {
            null
        }

        if (directWebFollows != null) {
            directWebFollows.forEach { artist ->
                sessionFollowStates[artist.id] = true
                sessionFollowedProfiles[artist.id] = artist
            }
            val merged = (directWebFollows + sessionFollowedProfiles.values)
                .distinctBy { it.id }
                .filter { sessionFollowStates[it.id] != false }
            DiagnosticsLogger.logInfo(
                category = LogCategory.HTTP,
                message = "Gefolgte Künstler über Web-API geladen: ${merged.size} (${merged.joinToString { it.name }})",
            )
            cachedFollowedProfiles = merged
            cachedFollowedProfilesTime = System.currentTimeMillis()
            return@io merged
        }

        // Fallback: Bei Rate-Limit oder Web-Fehler keinesfalls 6 API-Endpunkte bombardieren!
        if (QuotaManager.isQuotaExceeded || !isFollowingScopeForbidden) {
            val fallback = (cachedFollowedProfiles.orEmpty() + sessionFollowedProfiles.values)
                .distinctBy { it.id }
                .filter { sessionFollowStates[it.id] != false }
            cachedFollowedProfiles = fallback
            cachedFollowedProfilesTime = System.currentTimeMillis()
            return@io fallback
        }

        // 2. Nur wenn AppRemote verbunden ist und 403 vorlag: AppRemote prüfen für bekannte Künstler
        val candidates = (sessionFollowedProfiles.values + cachedTopTracks.mapNotNull { t ->
            val aName = t.artists.firstOrNull() ?: return@mapNotNull null
            val aId = t.id
            FollowedProfile(
                id = aId,
                uri = "spotify:artist:$aId",
                name = aName,
                subtitle = currentAppStrings.playlistActionTexts.artist,
                imageUrl = t.imageUrl,
                type = ProfileType.ARTIST,
            )
        }).distinctBy { it.id }

        val verifiedFollows = if (playbackController.isRemoteConnected.value) {
            candidates.filter { candidate ->
                playbackController.isUriInLibrary("spotify:artist:${candidate.id}") == true
            }
        } else {
            sessionFollowedProfiles.values.toList()
        }

        cachedFollowedProfiles = verifiedFollows
        cachedFollowedProfilesTime = System.currentTimeMillis()
        verifiedFollows
    }

    override suspend fun profileDetail(
        profileId: String,
        type: ProfileType,
        initialName: String,
        initialImageUrl: String?,
    ): Result<ProfileDetail> = io {
        if (type == ProfileType.ARTIST) {
            coroutineScope {
                val artistDeferred = async { runCatching { api.getArtist(profileId) } }
                // WICHTIG: Spotify Feb-2026 API erlaubt bei /artists/{id}/albums maximal limit=10!
                val mainAlbumsDeferred = async {
                    runCatching {
                        api.getArtistAlbums(
                            artistId = profileId,
                            includeGroups = "album,single",
                            limit = 10,
                        ).items.filterNotNull()
                    }.getOrDefault(emptyList())
                }
                val appearsOnDeferred = async {
                    runCatching {
                        api.getArtistAlbums(
                            artistId = profileId,
                            includeGroups = "appears_on",
                            limit = 10,
                        ).items.filterNotNull()
                    }.getOrDefault(emptyList())
                }
                val embedDeferred = async { fetchEmbedEntity(profileId, type = "artist") }
                val listenersDeferred = async { fetchArtistMonthlyListeners(profileId) }
                val isFollowingDeferred = async { isFollowingArtist(profileId).getOrDefault(false) }
                val savedTracksDeferred = async {
                    runCatching {
                        api.getSavedTracks(limit = 50, offset = 0).items.mapNotNull { it?.resolved }
                    }.getOrDefault(emptyList())
                }
                val initialSearchDeferred = async {
                    val q = initialName.trim()
                    if (q.isNotBlank()) {
                        runCatching { api.search(query = q, type = "track,album,playlist,artist", limit = 10) }.getOrNull()
                    } else {
                        null
                    }
                }

                val artistDto = artistDeferred.await().getOrNull()
                val mainAlbumDtos = mainAlbumsDeferred.await()
                val appearsOnAlbumDtos = appearsOnDeferred.await()
                val embed = embedDeferred.await()
                val (scrapedListenerCount, scrapedListenerLabel) = listenersDeferred.await()
                val savedTrackDtos = savedTracksDeferred.await()
                // Ein geteilter Link kennt keinen Namen: Kommt auch sonst nichts, hilft der Fehler mehr als eine leere Seite
                if (embed == null && initialName.isBlank()) artistDeferred.await().getOrThrow()

                val artistName = artistDto?.name?.takeIf { it.isNotBlank() }
                    ?: embed?.title
                    ?: initialName.ifBlank { currentAppStrings.playlistActionTexts.artist }
                val artistImage = artistDto?.images.bestUrl(640)
                    ?: embed?.coverArt?.sources?.firstOrNull()?.url
                    ?: initialImageUrl

                val searchResult = initialSearchDeferred.await() ?: runCatching {
                    api.search(query = artistName, type = "track,album,playlist,artist", limit = 10)
                }.getOrNull()

                val searchTracksByArtistDtos = searchResult?.tracks?.items.orEmpty()
                    .filterNotNull()
                    .filter { dto ->
                        dto.artists.any { a ->
                            a.id == profileId || a.name.equals(artistName, ignoreCase = true)
                        }
                    }

                val searchTracksByArtist = searchTracksByArtistDtos
                    .sortedByDescending { it.popularity ?: 0 }
                    .mapNotNull { it.toDomain() }

                val embedTracks = embed?.trackList.orEmpty().mapNotNull { item ->
                    val uri = item.uri.takeIf { it.startsWith("spotify:track:") } ?: return@mapNotNull null
                    val trackId = uri.substringAfterLast(':').takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val cleanArtists = item.subtitle.replace('\u00A0', ' ').trim().ifBlank { artistName }
                    Track(
                        id = trackId,
                        uri = uri,
                        name = item.title,
                        artists = cleanArtists.split(",").map { it.trim() }.filter { it.isNotBlank() },
                        albumName = artistName,
                        albumUri = null,
                        imageUrl = "spotify:track:$trackId",
                        durationMs = item.duration.coerceAtLeast(0L),
                        explicit = item.isExplicit,
                    ).completedFrom(searchTracksByArtist)
                }

                val topTracks = (embedTracks + searchTracksByArtist)
                    .distinctBy { it.id }
                    .take(15)

                val unresolvedTrackIds = topTracks
                    .filter { it.imageUrl?.startsWith("spotify:track:") == true }
                    .take(10)
                    .map { it.id }
                if (unresolvedTrackIds.isNotEmpty()) {
                    runCatching { TrackCoverResolver.preloadBatch(unresolvedTrackIds) }
                }

                // Alben aus /artists/{id}/albums + Search-Alben + Alben der Top-Tracks zusammenführen
                val searchAlbumsForArtist = searchResult?.albums?.items.orEmpty()
                    .filterNotNull()
                    .filter { alb ->
                        alb.artists.any { a -> a.id == profileId || a.name.equals(artistName, ignoreCase = true) }
                    }
                val albumsFromTracks = searchTracksByArtistDtos.mapNotNull { it.album }

                val primaryAlbums = (mainAlbumDtos + searchAlbumsForArtist + albumsFromTracks)
                    .mapNotNull { it.toDomain() }
                    .filter { it.albumType != "appears_on" }
                    .distinctBy { it.name.lowercase().trim() }
                    .sortedByDescending { it.releaseDate ?: it.releaseYear.orEmpty() }

                val appearsOnAlbums = appearsOnAlbumDtos
                    .mapNotNull { it.toDomain()?.copy(albumType = "appears_on") }
                    .distinctBy { it.name.lowercase().trim() }
                    .sortedByDescending { it.releaseDate ?: it.releaseYear.orEmpty() }

                val rawAlbumDtos = mainAlbumDtos + appearsOnAlbumDtos

                val artistPlaylists = searchResult?.playlists?.items.orEmpty()
                    .filterNotNull()
                    .map { it.toDomain() }
                    .distinctBy { it.id }
                    .take(10)

                val searchArtists = searchResult?.artists?.items.orEmpty()
                    .filterNotNull()
                    .mapNotNull { it.toFollowedProfile() }

                val collaboratorProfiles = (rawAlbumDtos.flatMap { it.artists } +
                    searchResult?.tracks?.items.orEmpty().filterNotNull().flatMap { it.artists })
                    .mapNotNull { dto ->
                        val cId = dto.id ?: dto.uri?.substringAfterLast(':') ?: return@mapNotNull null
                        if (cId == profileId || dto.name.isBlank() || dto.name.equals(artistName, ignoreCase = true)) {
                            return@mapNotNull null
                        }
                        val matchFromSearch = searchArtists.firstOrNull {
                            it.id == cId || it.name.equals(dto.name, ignoreCase = true)
                        }
                        matchFromSearch ?: FollowedProfile(
                            id = cId,
                            uri = dto.uri ?: "spotify:artist:$cId",
                            name = dto.name,
                            subtitle = currentAppStrings.playlistActionTexts.featuredArtist,
                            imageUrl = dto.images.bestUrl(300),
                            type = ProfileType.ARTIST,
                        )
                    }

                val relatedArtists = (searchArtists + collaboratorProfiles)
                    .filter { it.id != profileId && !it.name.equals(artistName, ignoreCase = true) }
                    .distinctBy { it.id }
                    .sortedByDescending { !it.imageUrl.isNullOrBlank() }
                    .take(12)

                val likedArtistTracks = savedTrackDtos
                    .filter { dto ->
                        dto.artists.any { a ->
                            a.id == profileId || a.name.equals(artistName, ignoreCase = true)
                        }
                    }
                    .mapNotNull { it.toDomain() }
                    .distinctBy { it.id }

                val effectiveListenersCount = artistDto?.followers?.total?.takeIf { it > 0 } ?: scrapedListenerCount
                val profile = FollowedProfile(
                    id = profileId,
                    uri = artistDto?.uri ?: "spotify:artist:$profileId",
                    name = artistName,
                    subtitle = artistDto?.genres?.take(3)?.joinToString(" • ")?.ifBlank { null } ?: currentAppStrings.playlistActionTexts.verifiedArtist,
                    imageUrl = artistImage,
                    type = ProfileType.ARTIST,
                    followersCount = effectiveListenersCount,
                    listenersLabel = scrapedListenerLabel,
                    genres = artistDto?.genres.orEmpty(),
                )
                ProfileDetail(
                    profile = profile,
                    isFollowing = isFollowingDeferred.await(),
                    topTracks = topTracks,
                    albums = primaryAlbums,
                    appearsOnAlbums = appearsOnAlbums,
                    playlists = artistPlaylists,
                    relatedArtists = relatedArtists,
                    likedArtistTracks = likedArtistTracks,
                )
            }
        } else {
            coroutineScope {
                val userDtoDeferred = async { runCatching { api.getUserProfile(profileId) }.getOrNull() }
                val myPlaylistsDeferred = async {
                    runCatching { api.getMyPlaylists(limit = 50, offset = 0).items.filterNotNull() }.getOrDefault(emptyList())
                }

                val userDto = userDtoDeferred.await()
                val allPlaylists = myPlaylistsDeferred.await()
                val userPlaylists = allPlaylists
                    .filter {
                        it.owner?.id == profileId ||
                            (initialName.isNotBlank() && it.owner?.displayName.equals(initialName, ignoreCase = true))
                    }
                    .map { it.toDomain() }

                val firstPlaylistId = userPlaylists.firstOrNull()?.id
                val topTracks = if (firstPlaylistId != null) {
                    playlistTracks(firstPlaylistId, offset = 0, limit = 25).getOrNull()?.items.orEmpty().take(15)
                } else {
                    emptyList()
                }

                val displayName = userDto?.displayName?.takeIf { it.isNotBlank() }
                    ?: initialName.ifBlank { profileId }
                val avatarUrl = userDto?.images.bestUrl(640)
                    ?: initialImageUrl
                    ?: userPlaylists.firstNotNullOfOrNull { it.imageUrl }

                val profile = FollowedProfile(
                    id = profileId,
                    uri = userDto?.uri ?: "spotify:user:$profileId",
                    name = displayName,
                    subtitle = currentAppStrings.playlistActionTexts.publicPlaylists(userPlaylists.size),
                    imageUrl = avatarUrl,
                    type = ProfileType.USER,
                    followersCount = userDto?.followers?.total,
                )
                ProfileDetail(
                    profile = profile,
                    topTracks = topTracks,
                    albums = emptyList(),
                    playlists = userPlaylists,
                )
            }
        }
    }

    override suspend fun artistAlbums(
        artistId: String,
        includeGroups: String,
        offset: Int,
        limit: Int,
    ): Result<Page<Album>> = io {
        val safeLimit = limit.coerceIn(1, 50)
        val page = try {
            api.getArtistAlbums(
                artistId = artistId,
                includeGroups = includeGroups,
                limit = safeLimit,
                offset = offset,
            )
        } catch (e: HttpException) {
            if (e.code() == 400 && safeLimit > 10) {
                api.getArtistAlbums(
                    artistId = artistId,
                    includeGroups = includeGroups,
                    limit = 10,
                    offset = offset,
                )
            } else {
                throw e
            }
        }
        val mapped = page.items.mapNotNull { it?.toDomain() }
        Page(
            items = mapped,
            total = page.total,
            nextOffset = page.nextOffset(),
        )
    }

    override suspend fun albumDetail(
        albumId: String,
        forceRefresh: Boolean,
    ): Result<AlbumDetail> = io {
        val cacheHeader = if (forceRefresh) NO_CACHE_HEADER else null
        try {
            val dto = api.getAlbum(albumId = albumId, cacheControl = cacheHeader)
            val album = dto.toDomain() ?: Album(
                id = albumId,
                uri = dto.uri ?: "spotify:album:$albumId",
                name = dto.name.ifBlank { "Album" },
                artists = dto.artists.map { it.name }.filter { it.isNotBlank() },
                imageUrl = dto.images.bestUrl(),
                releaseYear = dto.releaseDate?.take(4),
                totalTracks = dto.totalTracks,
                albumType = (dto.albumGroup ?: dto.albumType ?: "album").lowercase(),
                releaseDate = dto.releaseDate,
            )
            val artistRefs = dto.artists.mapNotNull { a ->
                val aName = a.name.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val aId = a.id?.takeIf { it.isNotBlank() }
                    ?: a.uri?.substringAfterLast(':')?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                PlayerArtistRef(id = aId, name = aName, uri = a.uri ?: "spotify:artist:$aId")
            }.distinctBy { it.id }

            val collectedTracks = mutableListOf<Track>()
            fun mapSimplifiedTrack(tDto: com.spotify.expressive.data.api.model.TrackDto): Track? {
                val base = tDto.toDomain() ?: return null
                return base.copy(
                    albumName = base.albumName.ifBlank { album.name },
                    albumUri = base.albumUri ?: album.uri,
                    imageUrl = base.imageUrl ?: album.imageUrl,
                    artists = base.artists.ifEmpty { album.artists },
                )
            }

            val embeddedPage = dto.tracks
            if (embeddedPage != null && embeddedPage.items.isNotEmpty()) {
                embeddedPage.items.mapNotNull { it?.let(::mapSimplifiedTrack) }.let { collectedTracks.addAll(it) }
                var nextOffset = embeddedPage.nextOffset()
                while (nextOffset != null && collectedTracks.size < 200 && !QuotaManager.isQuotaExceeded) {
                    val more = api.getAlbumTracks(
                        albumId = albumId,
                        limit = 50,
                        offset = nextOffset,
                        cacheControl = cacheHeader,
                    )
                    if (more.items.isEmpty()) break
                    collectedTracks.addAll(more.items.mapNotNull { it?.let(::mapSimplifiedTrack) })
                    nextOffset = more.nextOffset()
                }
            } else {
                var nextOffset: Int? = 0
                while (nextOffset != null && collectedTracks.size < 200 && !QuotaManager.isQuotaExceeded) {
                    val more = api.getAlbumTracks(
                        albumId = albumId,
                        limit = 50,
                        offset = nextOffset,
                        cacheControl = cacheHeader,
                    )
                    if (more.items.isEmpty()) break
                    collectedTracks.addAll(more.items.mapNotNull { it?.let(::mapSimplifiedTrack) })
                    nextOffset = more.nextOffset()
                }
            }

            AlbumDetail(
                album = album.copy(totalTracks = maxOf(album.totalTracks, collectedTracks.size)),
                artistRefs = artistRefs,
                tracks = collectedTracks.toList(),
                label = dto.label?.takeIf { it.isNotBlank() },
            )
        } catch (e: HttpException) {
            if (e.code() in FALLBACK_CODES) {
                val entity = fetchEmbedEntity(albumId, type = "album") ?: throw e
                val coverUrl = entity.coverArt?.sources?.firstOrNull()?.url
                val albumTitle = entity.title ?: entity.name ?: "Album"
                val subtitleArtist = entity.subtitle?.replace('\u00A0', ' ')?.trim().orEmpty()
                val tracks = entity.trackList.mapNotNull { item ->
                    val uri = item.uri.takeIf { it.startsWith("spotify:track:") } ?: return@mapNotNull null
                    val trackId = uri.substringAfterLast(':').takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val artists = item.subtitle.replace('\u00A0', ' ').split(",")
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .ifEmpty { listOfNotNull(subtitleArtist.ifBlank { null }) }
                    Track(
                        id = trackId,
                        uri = uri,
                        name = item.title,
                        artists = artists,
                        albumName = albumTitle,
                        albumUri = "spotify:album:$albumId",
                        imageUrl = coverUrl ?: "spotify:track:$trackId",
                        durationMs = item.duration,
                        explicit = item.isExplicit,
                    )
                }
                AlbumDetail(
                    album = Album(
                        id = albumId,
                        uri = entity.uri ?: "spotify:album:$albumId",
                        name = albumTitle,
                        artists = listOfNotNull(subtitleArtist.ifBlank { null }),
                        imageUrl = coverUrl,
                        releaseYear = null,
                        totalTracks = tracks.size,
                        albumType = "album",
                    ),
                    artistRefs = emptyList(),
                    tracks = tracks,
                    label = null,
                )
            } else {
                throw e
            }
        }
    }

    override suspend fun trackDetail(trackId: String): Result<Pair<Track, List<PlayerArtistRef>>> = io {
        synchronized(trackDetails) { trackDetails[trackId] }?.let { return@io it }
        if (QuotaManager.isQuotaExceeded) throw UserMessageException(currentAppStrings.errRateLimit)
        val dto = api.getTrack(trackId)
        val domain = dto.toDomain() ?: throw UserMessageException("${currentAppStrings.playlistActionTexts.trackNotFound} ($trackId)")
        val refs = dto.artists.mapNotNull { a ->
            val aName = a.name.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val aId = a.id?.takeIf { it.isNotBlank() }
                ?: a.uri?.substringAfterLast(':')?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            PlayerArtistRef(id = aId, name = aName, uri = a.uri ?: "spotify:artist:$aId")
        }.distinctBy { it.id }
        (domain to refs).also { detail -> synchronized(trackDetails) { trackDetails[trackId] = detail } }
    }

    private suspend fun executeAddTrackJson(
        playlistId: String,
        body: AddTracksRequestDto,
        safeUri: String,
    ): Response<com.spotify.expressive.data.api.model.SnapshotResponseDto> {
        suspend fun attemptOnce(): Response<com.spotify.expressive.data.api.model.SnapshotResponseDto> {
            // 1. Primär Feb-2026 Endpunkt (/playlists/{id}/items) mit JSON-Body
            var response = api.addItemsToPlaylist(
                playlistId = playlistId,
                body = body,
            )
            // 2. Standard-Endpunkt (/playlists/{id}/tracks) mit JSON-Body (AddTracksRequestDto)
            if (!response.isSuccessful && response.code() in FALLBACK_CODES) {
                val tracksResp = api.addTracksToPlaylist(
                    playlistId = playlistId,
                    body = body,
                )
                if (tracksResp.isSuccessful) response = tracksResp
            }
            // 3. Letzter Fallback: Query-Parameter (?uris=...) auf /items und /tracks
            if (!response.isSuccessful && response.code() in FALLBACK_CODES) {
                val queryItems = api.addItemsToPlaylistQuery(
                    playlistId = playlistId,
                    uris = safeUri,
                )
                if (queryItems.isSuccessful) {
                    response = queryItems
                } else {
                    val queryTracks = api.addTracksToPlaylistQuery(
                        playlistId = playlistId,
                        uris = safeUri,
                    )
                    if (queryTracks.isSuccessful) response = queryTracks
                }
            }
            return response
        }

        var response = attemptOnce()
        // Expliziter 401-Token-Refresh-Retry (zusätzlich zum OkHttp-Authenticator)
        if (response.code() == 401 && authManager != null) {
            DiagnosticsLogger.logWarn(LogCategory.PLAYBACK, "HTTP 401 beim Hinzufügen zu Playlist $playlistId – erneuere Access-Token und wiederhole")
            val refreshed = authManager.refreshAccessToken(null)
            if (refreshed != null) {
                response = attemptOnce()
            }
        }
        return response
    }

    override suspend fun addTrackToPlaylist(
        playlistId: String,
        trackUri: String,
        track: Track?,
        position: Int?,
    ): Result<Unit> {
        val deferred = appScope.async(Dispatchers.IO) {
            runCatching {
                val safeUri = when {
                    trackUri.startsWith("spotify:track:") || trackUri.startsWith("spotify:episode:") -> trackUri
                    else -> "spotify:track:$trackUri"
                }
                DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "Füge Track $safeUri zu Playlist $playlistId hinzu (position=$position)")
                val seenSnapshot = seenSnapshots[playlistId]
                val body = AddTracksRequestDto(uris = listOf(safeUri), position = position?.takeIf { it >= 0 })
                val response = executeAddTrackJson(playlistId = playlistId, body = body, safeUri = safeUri)

                if (!response.isSuccessful) {
                    val errorBody = response.errorBody()?.string()
                    DiagnosticsLogger.logError(
                        LogCategory.PLAYBACK,
                        "Fehler beim Hinzufügen des Tracks zu Playlist (HTTP ${response.code()}): $errorBody",
                    )
                    throw HttpException(response)
                }

                // Sofort Memory-Cache & OkHttp-Disk-Cache für diese Playlist invalidieren
                recentlyRemovedUrisByPlaylist[playlistId]?.let { removed ->
                    synchronized(removed) { removed.removeAll { it.second == safeUri } }
                }
                invalidatePlaylistCache(playlistId)
                cachedPlaylists = cachedPlaylists.map { p ->
                    if (p.id == playlistId) p.copy(trackCount = p.trackCount + 1) else p
                }
                savePlaylistsToPrefs(cachedPlaylists)

                val optimisticTrack = track?.let {
                    it.copy(
                        uri = safeUri,
                        addedAt = currentIsoUtcTimestamp(),
                    )
                }
                if (optimisticTrack != null) {
                    val list = recentlyAddedTracksByPlaylist.getOrPut(playlistId) { mutableListOf() }
                    synchronized(list) {
                        list.removeAll { it.second.uri == safeUri }
                        list.add(System.currentTimeMillis() to optimisticTrack)
                    }
                }

                _playlistChanges.emit(playlistId to safeUri)
                _playlistTrackEvents.emit(
                    PlaylistTrackChangeEvent(
                        playlistId = playlistId,
                        trackUri = safeUri,
                        added = true,
                        track = optimisticTrack,
                        snapshotId = response.body()?.snapshotId,
                        previousSnapshotId = seenSnapshot,
                    ),
                )
                noteSnapshot(playlistId, response.body()?.snapshotId)
                DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "Track erfolgreich zu Playlist $playlistId hinzugefügt")
            }.onFailure { forgetContentsAfterFailedAdd(playlistId) }
        }
        return deferred.await()
    }

    /** Die Antwort kann verloren gegangen oder nur ein Teil der Songs angekommen sein: Was über den Inhalt bekannt war, gilt nicht mehr. */
    private suspend fun forgetContentsAfterFailedAdd(playlistId: String) {
        invalidatePlaylistCache(playlistId)
        _playlistChanges.emit(playlistId to "batch_add_failed")
    }

    override suspend fun removeTrackFromPlaylist(
        playlistId: String,
        trackUri: String,
        snapshotId: String?,
    ): Result<Unit> {
        val deferred = appScope.async(Dispatchers.IO) {
            runCatching {
                val safeUri = if (trackUri.startsWith("spotify:track:") || trackUri.startsWith("spotify:episode:")) {
                    trackUri
                } else {
                    "spotify:track:$trackUri"
                }
                val prevSnapshotId = snapshotId?.takeIf { it.isNotBlank() }
                    ?: cachedPlaylists.firstOrNull { it.id == playlistId }?.snapshotId
                val seenSnapshot = seenSnapshots[playlistId]
                DiagnosticsLogger.logInfo(
                    LogCategory.PLAYBACK,
                    "Entferne Track $safeUri aus Playlist $playlistId (vorheriger snapshot=$prevSnapshotId)",
                )

                // snapshot_id bewusst weglassen, damit keine veraltete Snapshot-ID das Löschen blockiert
                val tracksBody = RemoveTracksRequest(
                    tracks = listOf(TrackUriObject(uri = safeUri)),
                    snapshot_id = null,
                )
                val itemsBody = RemovePlaylistItemsRequest(
                    items = listOf(TrackUriObject(uri = safeUri)),
                    snapshot_id = null,
                )

                fun didChangeSnapshot(resp: Response<com.spotify.expressive.data.api.model.SnapshotResponseDto>): Boolean {
                    if (!resp.isSuccessful) return false
                    val newSnap = resp.body()?.snapshotId
                    if (prevSnapshotId.isNullOrBlank()) return !newSnap.isNullOrBlank()
                    return !newSnap.isNullOrBlank() && newSnap != prevSnapshotId
                }

                suspend fun attemptRemove(): Response<com.spotify.expressive.data.api.model.SnapshotResponseDto> {
                    // 1. /playlists/{id}/items mit {"tracks": [...]} (Spotify akzeptiert tracks auch unter /items
                    //    und ändert dabei zuverlässig die snapshot_id; falls unverändert, direkt mit {"items": [...]} & /tracks nachsetzen!)
                    var response = api.removeItemsLegacyBodyFromPlaylist(
                        playlistId = playlistId,
                        body = tracksBody,
                    )
                    if (didChangeSnapshot(response)) return response

                    // 2. /playlists/{id}/items mit {"items": [...]} (Feb-2026 Schema)
                    val itemsResp = api.removeItemsFromPlaylist(
                        playlistId = playlistId,
                        body = itemsBody,
                    )
                    if (didChangeSnapshot(itemsResp)) return itemsResp
                    if (itemsResp.isSuccessful && !response.isSuccessful) response = itemsResp

                    // 3. Klassischer /playlists/{id}/tracks Endpunkt mit {"tracks": [...]}
                    val legacyTracksResp = api.removeTracksFromPlaylist(
                        playlistId = playlistId,
                        body = tracksBody,
                    )
                    if (didChangeSnapshot(legacyTracksResp)) return legacyTracksResp
                    if (legacyTracksResp.isSuccessful && !response.isSuccessful) response = legacyTracksResp

                    return response
                }

                var response = attemptRemove()
                if (response.code() == 401 && authManager != null) {
                    if (authManager.refreshAccessToken(null) != null) {
                        response = attemptRemove()
                    }
                }

                if (!response.isSuccessful) {
                    val errorBody = response.errorBody()?.string()
                    DiagnosticsLogger.logError(
                        LogCategory.PLAYBACK,
                        "Fehler beim Entfernen des Tracks aus Playlist (HTTP ${response.code()}): $errorBody",
                    )
                    throw HttpException(response)
                }

                val newSnapshot = response.body()?.snapshotId
                recentlyAddedTracksByPlaylist[playlistId]?.let { pending ->
                    synchronized(pending) { pending.removeAll { it.second.uri == safeUri } }
                }
                val removedList = recentlyRemovedUrisByPlaylist.getOrPut(playlistId) { mutableListOf() }
                synchronized(removedList) {
                    removedList.removeAll { it.second == safeUri }
                    removedList.add(System.currentTimeMillis() to safeUri)
                }
                invalidatePlaylistCache(playlistId)
                cachedPlaylists = cachedPlaylists.map { p ->
                    if (p.id == playlistId) {
                        p.copy(
                            trackCount = (p.trackCount - 1).coerceAtLeast(0),
                            snapshotId = newSnapshot ?: p.snapshotId,
                        )
                    } else p
                }
                savePlaylistsToPrefs(cachedPlaylists)
                _playlistChanges.emit(playlistId to "-$safeUri")
                _playlistTrackEvents.emit(
                    PlaylistTrackChangeEvent(
                        playlistId = playlistId,
                        trackUri = safeUri,
                        added = false,
                        track = null,
                        snapshotId = newSnapshot,
                        previousSnapshotId = seenSnapshot,
                    ),
                )
                noteSnapshot(playlistId, newSnapshot)
                DiagnosticsLogger.logInfo(
                    LogCategory.PLAYBACK,
                    "Track erfolgreich aus Playlist entfernt (snapshot: $prevSnapshotId -> $newSnapshot)",
                )
            }
        }
        return deferred.await()
    }

    override suspend fun copyPlaylistAndAddTrack(
        sourcePlaylist: Playlist,
        trackUri: String,
        track: Track?,
    ): Result<Playlist> {
        val deferred = appScope.async(Dispatchers.IO) {
            runCatching {
                val safeUri = if (trackUri.startsWith("spotify:track:")) trackUri else "spotify:track:$trackUri"
                val sourceTracks = mutableListOf<Track>()
                val visitedCopyOffsets = HashSet<Int>()
                var copyOffset: Int? = 0
                while (copyOffset != null && sourceTracks.size < 1_000) {
                    if (!visitedCopyOffsets.add(copyOffset)) break
                    val page = runCatching {
                        playlistTracks(sourcePlaylist.id, offset = copyOffset, limit = 100, forceRefresh = true).getOrNull()
                    }.getOrNull() ?: break
                    if (page.rawPageSize <= 0 || page.items.isEmpty()) break
                    sourceTracks.addAll(page.items)
                    copyOffset = page.nextOffset
                }
                val copyName = currentAppStrings.playlistActionTexts.myCopyName.fill("name" to sourcePlaylist.name)
                val created = createPlaylist(
                    name = copyName,
                    description = currentAppStrings.playlistActionTexts.myCopyDescription.fill("name" to sourcePlaylist.name),
                    isPublic = false,
                ).getOrThrow()

                val allUris = (sourceTracks.map { it.uri } + safeUri)
                    .filter { it.startsWith("spotify:track:") }
                    .distinct()

                allUris.chunked(90).forEach { chunk ->
                    val req = AddTracksRequestDto(uris = chunk)
                    val resp = api.addItemsToPlaylist(created.id, req)
                    if (!resp.isSuccessful && resp.code() in FALLBACK_CODES) {
                        api.addTracksToPlaylist(created.id, req).requireSuccess()
                    } else {
                        resp.requireSuccess()
                    }
                }
                invalidatePlaylistCache(created.id)
                val updatedCreated = created.copy(trackCount = allUris.size)
                cachedPlaylists = listOf(updatedCreated) + cachedPlaylists.filterNot { it.id == updatedCreated.id }
                savePlaylistsToPrefs(cachedPlaylists)
                _playlistChanges.emit(updatedCreated.id to safeUri)
                _playlistTrackEvents.emit(
                    PlaylistTrackChangeEvent(
                        playlistId = updatedCreated.id,
                        trackUri = safeUri,
                        added = true,
                        track = track?.copy(uri = safeUri, addedAt = currentIsoUtcTimestamp()),
                    ),
                )
                updatedCreated
            }
        }
        return deferred.await()
    }

    override suspend fun createPlaylist(
        name: String,
        description: String,
        isPublic: Boolean,
    ): Result<Playlist> {
        val deferred = appScope.async(Dispatchers.IO) {
            runCatching {
                val cleanName = name.trim()
                if (cleanName.isEmpty()) throw UserMessageException(currentAppStrings.playlistActionTexts.nameEmpty)
                val cleanDescription = description.sanitizePlaylistDescription()
                val user = currentUser().getOrNull() ?: api.getCurrentUser().toDomain()
                DiagnosticsLogger.logInfo(
                    LogCategory.PLAYBACK,
                    "Erstelle neue Playlist '$cleanName' (public=$isPublic) für User ${user.id}",
                )
                val reqBody = CreatePlaylistRequest(
                    name = cleanName,
                    description = cleanDescription,
                    public = isPublic,
                )
                suspend fun attemptCreate(): PlaylistDto = try {
                    api.createPlaylist(
                        userId = user.id,
                        body = reqBody,
                    )
                } catch (e: HttpException) {
                    if (e.code() in FALLBACK_CODES) {
                        api.createMyPlaylist(body = reqBody)
                    } else {
                        throw e
                    }
                }
                val playlistDto = try {
                    attemptCreate()
                } catch (e: HttpException) {
                    if (e.code() == 401 && authManager != null && authManager.refreshAccessToken(null) != null) {
                        attemptCreate()
                    } else {
                        throw e
                    }
                }
                val created = playlistDto.toDomain().let { p ->
                    p.copy(
                        description = p.description.sanitizePlaylistDescription().ifEmpty {
                            cleanDescription.ifEmpty { null }
                        },
                        ownerId = p.ownerId?.takeIf { it.isNotBlank() } ?: user.id,
                        ownerName = p.ownerName?.takeIf { it.isNotBlank() } ?: user.displayName,
                        isPublic = p.isPublic ?: isPublic,
                    )
                }
                sessionPlaylistLibraryStates[created.id] = true
                recentlyFollowedPlaylists[created.id] = System.currentTimeMillis() to created
                invalidatePlaylistCache(created.id)
                cachedPlaylists = listOf(created) + cachedPlaylists.filterNot { it.id == created.id }
                savePlaylistsToPrefs(cachedPlaylists)
                _playlistMetadataUpdates.emit(created)
                _playlistChanges.emit(created.id to "create")
                created
            }
        }
        return deferred.await()
    }

    override suspend fun reorderPlaylistTrack(
        playlistId: String,
        fromIndex: Int,
        toIndex: Int,
        snapshotId: String?,
    ): Result<String?> {
        if (fromIndex == toIndex) return Result.success(snapshotId)
        val deferred = appScope.async(Dispatchers.IO) {
            runCatching {
                val insertBefore = computeSpotifyInsertBefore(fromIndex, toIndex)
                val body = ReorderPlaylistItemsRequest(
                    rangeStart = fromIndex,
                    insertBefore = insertBefore,
                    rangeLength = 1,
                    snapshotId = snapshotId?.takeIf { it.isNotBlank() },
                )
                DiagnosticsLogger.logInfo(
                    LogCategory.PLAYBACK,
                    "Reorder Playlist $playlistId: $fromIndex -> $toIndex (insertBefore=$insertBefore)",
                )

                suspend fun attempt(): Response<com.spotify.expressive.data.api.model.SnapshotResponseDto> {
                    var resp = api.reorderPlaylistItems(playlistId = playlistId, body = body)
                    if (!resp.isSuccessful && resp.code() in FALLBACK_CODES) {
                        val legacy = api.reorderPlaylistTracks(playlistId = playlistId, body = body)
                        if (legacy.isSuccessful) resp = legacy
                    }
                    return resp
                }

                var response = attempt()
                if (response.code() == 401 && authManager != null && authManager.refreshAccessToken(null) != null) {
                    response = attempt()
                }
                if (!response.isSuccessful) {
                    throw HttpException(response)
                }
                val newSnapshot = response.body()?.snapshotId
                invalidatePlaylistCache(playlistId)
                if (!newSnapshot.isNullOrBlank()) {
                    cachedPlaylists = cachedPlaylists.map { p ->
                        if (p.id == playlistId) p.copy(snapshotId = newSnapshot) else p
                    }
                    savePlaylistsToPrefs(cachedPlaylists)
                }
                _playlistChanges.emit(playlistId to "reorder")
                newSnapshot
            }
        }
        return deferred.await()
    }

    override suspend fun addTracksToPlaylistBatch(
        playlistId: String,
        tracks: List<Track>,
    ): Result<Unit> {
        val deferred = appScope.async(Dispatchers.IO) {
            runCatching {
                val uris = tracks.map { t ->
                    when {
                        t.uri.startsWith("spotify:track:") || t.uri.startsWith("spotify:episode:") -> t.uri
                        else -> "spotify:track:${t.id}"
                    }
                }.filter { it.isNotBlank() }
                if (uris.isEmpty()) return@runCatching

                uris.chunked(90).forEach { chunk ->
                    val req = AddTracksRequestDto(uris = chunk)
                    suspend fun attempt(): Response<com.spotify.expressive.data.api.model.SnapshotResponseDto> {
                        var resp = api.addItemsToPlaylist(playlistId = playlistId, body = req)
                        if (!resp.isSuccessful && resp.code() in FALLBACK_CODES) {
                            val legacy = api.addTracksToPlaylist(playlistId = playlistId, body = req)
                            if (legacy.isSuccessful) resp = legacy
                        }
                        return resp
                    }
                    var response = attempt()
                    if (response.code() == 401 && authManager != null && authManager.refreshAccessToken(null) != null) {
                        response = attempt()
                    }
                    response.requireSuccess()
                }

                invalidatePlaylistCache(playlistId)
                cachedPlaylists = cachedPlaylists.map { p ->
                    if (p.id == playlistId) p.copy(trackCount = p.trackCount + uris.size) else p
                }
                savePlaylistsToPrefs(cachedPlaylists)
                _playlistChanges.emit(playlistId to "batch_add_${uris.size}")
            }.onFailure { forgetContentsAfterFailedAdd(playlistId) }
        }
        return deferred.await()
    }

    override suspend fun removeTracksFromPlaylistBatch(
        playlistId: String,
        trackUris: List<String>,
        snapshotId: String?,
    ): Result<String?> {
        val deferred = appScope.async(Dispatchers.IO) {
            runCatching {
                val safeUris = trackUris.map { raw ->
                    if (raw.startsWith("spotify:track:") || raw.startsWith("spotify:episode:")) raw else "spotify:track:$raw"
                }.distinct()
                if (safeUris.isEmpty()) return@runCatching snapshotId

                var latestSnapshot = snapshotId
                safeUris.chunked(90).forEach { chunk ->
                    val objects = chunk.map { TrackUriObject(uri = it) }
                    val tracksBody = RemoveTracksRequest(tracks = objects, snapshot_id = null)
                    val itemsBody = RemovePlaylistItemsRequest(items = objects, snapshot_id = null)

                    suspend fun attempt(): Response<com.spotify.expressive.data.api.model.SnapshotResponseDto> {
                        var resp = api.removeItemsLegacyBodyFromPlaylist(playlistId = playlistId, body = tracksBody)
                        if (!resp.isSuccessful) {
                            val itemsResp = api.removeItemsFromPlaylist(playlistId = playlistId, body = itemsBody)
                            if (itemsResp.isSuccessful) resp = itemsResp
                        }
                        if (!resp.isSuccessful) {
                            val legacyResp = api.removeTracksFromPlaylist(playlistId = playlistId, body = tracksBody)
                            if (legacyResp.isSuccessful) resp = legacyResp
                        }
                        return resp
                    }

                    var response = attempt()
                    if (response.code() == 401 && authManager != null && authManager.refreshAccessToken(null) != null) {
                        response = attempt()
                    }
                    if (!response.isSuccessful) {
                        throw HttpException(response)
                    }
                    latestSnapshot = response.body()?.snapshotId ?: latestSnapshot
                }

                // Markiere entfernte URIs als kürzlich gelöscht, damit stale Cache-Reads sie nicht zurückbringen
                val removedList = recentlyRemovedUrisByPlaylist.getOrPut(playlistId) { mutableListOf() }
                val now = System.currentTimeMillis()
                synchronized(removedList) {
                    safeUris.forEach { uri ->
                        removedList.removeAll { it.second == uri }
                        removedList.add(now to uri)
                    }
                }
                invalidatePlaylistCache(playlistId)
                cachedPlaylists = cachedPlaylists.map { p ->
                    if (p.id == playlistId) {
                        p.copy(
                            trackCount = (p.trackCount - safeUris.size).coerceAtLeast(0),
                            snapshotId = latestSnapshot ?: p.snapshotId,
                        )
                    } else p
                }
                savePlaylistsToPrefs(cachedPlaylists)
                _playlistChanges.emit(playlistId to "batch_remove_${safeUris.size}")
                latestSnapshot
            }
        }
        return deferred.await()
    }

    override suspend fun removeDuplicateTrackPositions(
        playlistId: String,
        occurrences: List<DuplicateTrackOccurrence>,
        snapshotId: String?,
    ): Result<String?> {
        val deferred = appScope.async(Dispatchers.IO) {
            runCatching {
                if (occurrences.isEmpty()) return@runCatching snapshotId
                // Gruppiere alle zu löschenden 0-basierten Positionen nach URI.
                // Wir nutzen Spotifys `positions`-Endpunkt, sodass das erste Vorkommen garantiert erhalten bleibt.
                val grouped = occurrences.groupBy(
                    keySelector = { occ ->
                        val raw = occ.track.uri
                        if (raw.startsWith("spotify:track:") || raw.startsWith("spotify:episode:")) raw else "spotify:track:${occ.track.id}"
                    },
                    valueTransform = { it.index },
                ).map { (uri, positions) ->
                    TrackUriPositionsObject(
                        uri = uri,
                        positions = positions.distinct().sorted(),
                    )
                }

                val effectiveSnapshot = snapshotId?.takeIf { it.isNotBlank() }
                    ?: runCatching { api.getPlaylist(playlistId = playlistId, cacheControl = "no-cache").snapshotId }.getOrNull()

                var latestSnapshot = effectiveSnapshot
                grouped.chunked(80).forEach { chunk ->
                    val tracksBody = RemoveTracksAtPositionsRequest(
                        tracks = chunk,
                        snapshotId = latestSnapshot?.takeIf { it.isNotBlank() },
                    )
                    val itemsBody = RemovePlaylistItemsAtPositionsRequest(
                        items = chunk,
                        snapshotId = latestSnapshot?.takeIf { it.isNotBlank() },
                    )

                    suspend fun attempt(): Response<com.spotify.expressive.data.api.model.SnapshotResponseDto> {
                        var resp = api.removeTracksAtPositions(playlistId = playlistId, body = tracksBody)
                        if (!resp.isSuccessful && resp.code() in FALLBACK_CODES) {
                            val itemsResp = api.removeItemsAtPositions(playlistId = playlistId, body = itemsBody)
                            if (itemsResp.isSuccessful) resp = itemsResp
                        }
                        return resp
                    }

                    var response = attempt()
                    if (response.code() == 401 && authManager != null && authManager.refreshAccessToken(null) != null) {
                        response = attempt()
                    }
                    if (!response.isSuccessful) {
                        throw HttpException(response)
                    }
                    latestSnapshot = response.body()?.snapshotId ?: latestSnapshot
                }

                invalidatePlaylistCache(playlistId)
                cachedPlaylists = cachedPlaylists.map { p ->
                    if (p.id == playlistId) {
                        p.copy(
                            trackCount = (p.trackCount - occurrences.size).coerceAtLeast(0),
                            snapshotId = latestSnapshot ?: p.snapshotId,
                        )
                    } else p
                }
                savePlaylistsToPrefs(cachedPlaylists)
                _playlistChanges.emit(playlistId to "dedupe_${occurrences.size}")
                latestSnapshot
            }
        }
        return deferred.await()
    }

    override suspend fun duplicatePlaylist(
        sourceName: String,
        sourceDescription: String?,
        tracks: List<Track>,
    ): Result<Playlist> {
        val deferred = appScope.async(Dispatchers.IO) {
            runCatching {
                val copyName = currentAppStrings.playlistActionTexts.copyName.fill("name" to sourceName.trim().ifBlank { "Playlist" })
                val cleanDesc = sourceDescription.sanitizePlaylistDescription()
                val created = createPlaylist(
                    name = copyName,
                    description = cleanDesc,
                    isPublic = false,
                ).getOrThrow()
                if (tracks.isNotEmpty()) {
                    addTracksToPlaylistBatch(created.id, tracks).getOrThrow()
                }
                val updated = created.copy(trackCount = tracks.size)
                cachedPlaylists = listOf(updated) + cachedPlaylists.filterNot { it.id == updated.id }
                savePlaylistsToPrefs(cachedPlaylists)
                _playlistMetadataUpdates.emit(updated)
                updated
            }
        }
        return deferred.await()
    }

    override suspend fun mergePlaylists(
        targetPlaylistId: String?,
        newPlaylistName: String?,
        baseTracks: List<Track>,
        otherPlaylistId: String,
    ): Result<Playlist?> {
        val deferred = appScope.async(Dispatchers.IO) {
            runCatching {
                val otherTracks = mutableListOf<Track>()
                val visited = HashSet<Int>()
                var offset: Int? = 0
                while (offset != null && otherTracks.size < 1_000) {
                    if (!visited.add(offset)) break
                    val page = playlistTracks(otherPlaylistId, offset = offset, limit = 100, forceRefresh = true).getOrNull() ?: break
                    if (page.rawPageSize <= 0 && page.items.isEmpty()) break
                    otherTracks.addAll(page.items)
                    offset = page.nextOffset
                }

                val existingUris = baseTracks.map { it.uri.lowercase(Locale.ROOT) }.toHashSet()
                val missingFromOther = otherTracks.filter { track ->
                    val key = track.uri.lowercase(Locale.ROOT)
                    key.isNotBlank() && existingUris.add(key)
                }

                if (!newPlaylistName.isNullOrBlank()) {
                    val created = createPlaylist(
                        name = newPlaylistName.trim(),
                        description = currentAppStrings.playlistActionTexts.mergedDescription,
                        isPublic = false,
                    ).getOrThrow()
                    val combined = baseTracks + missingFromOther
                    if (combined.isNotEmpty()) {
                        addTracksToPlaylistBatch(created.id, combined).getOrThrow()
                    }
                    val updated = created.copy(trackCount = combined.size)
                    cachedPlaylists = listOf(updated) + cachedPlaylists.filterNot { it.id == updated.id }
                    savePlaylistsToPrefs(cachedPlaylists)
                    _playlistMetadataUpdates.emit(updated)
                    updated
                } else {
                    val targetId = targetPlaylistId ?: throw UserMessageException(currentAppStrings.playlistActionTexts.targetMissing)
                    if (missingFromOther.isNotEmpty()) {
                        addTracksToPlaylistBatch(targetId, missingFromOther).getOrThrow()
                    }
                    null
                }
            }
        }
        return deferred.await()
    }

    override suspend fun updatePlaylistDetails(
        playlistId: String,
        name: String,
        description: String,
    ): Result<Unit> {
        val deferred = appScope.async(Dispatchers.IO) {
            runCatching {
                val cleanName = name.trim()
                if (cleanName.isEmpty()) throw UserMessageException(currentAppStrings.playlistActionTexts.nameEmpty)
                val cleanDescription = description.sanitizePlaylistDescription()
                val reqBody = UpdatePlaylistDetailsRequest(
                    name = cleanName,
                    description = cleanDescription,
                )
                DiagnosticsLogger.logInfo(
                    LogCategory.PLAYBACK,
                    "Aktualisiere Playlist-Details $playlistId (name='$cleanName', descLen=${cleanDescription.length})",
                )
                var response = api.updatePlaylistDetails(playlistId = playlistId, body = reqBody)
                if (response.code() == 401 && authManager != null) {
                    if (authManager.refreshAccessToken(null) != null) {
                        response = api.updatePlaylistDetails(playlistId = playlistId, body = reqBody)
                    }
                }
                if (!response.isSuccessful) {
                    val errorBody = response.errorBody()?.string()
                    DiagnosticsLogger.logError(
                        LogCategory.PLAYBACK,
                        "Fehler beim Bearbeiten der Playlist $playlistId (HTTP ${response.code()}): $errorBody",
                    )
                    throw HttpException(response)
                }
                invalidatePlaylistCache(playlistId)
                var updatedPlaylist: Playlist? = null
                cachedPlaylists = cachedPlaylists.map { p ->
                    if (p.id == playlistId) {
                        p.copy(
                            name = cleanName,
                            description = cleanDescription.ifEmpty { null },
                        ).also { updatedPlaylist = it }
                    } else {
                        p
                    }
                }
                savePlaylistsToPrefs(cachedPlaylists)
                updatedPlaylist?.let { _playlistMetadataUpdates.emit(it) }
                _playlistChanges.emit(playlistId to "edit")
            }
        }
        return deferred.await()
    }

    override suspend fun uploadPlaylistCover(
        playlistId: String,
        imageUri: Uri,
        oldCoverUrl: String?,
    ): Result<Unit> {
        val deferred = appScope.async(Dispatchers.IO) {
            runCatching {
                val base64Jpeg = PlaylistCoverProcessor.encodeToBase64Jpeg(context, imageUri)
                val asciiBytes = base64Jpeg.toByteArray(Charsets.US_ASCII)
                DiagnosticsLogger.logInfo(
                    LogCategory.PLAYBACK,
                    "Lade neues Playlist-Cover für $playlistId hoch (${asciiBytes.size} Bytes Base64)",
                )
                val body = asciiBytes.toRequestBody("image/jpeg".toMediaType())
                var response = api.uploadPlaylistCoverImage(
                    playlistId = playlistId,
                    base64JpegBody = body,
                )
                if (response.code() == 401 && authManager != null) {
                    if (authManager.refreshAccessToken(null) != null) {
                        val retryBody = asciiBytes.toRequestBody("image/jpeg".toMediaType())
                        response = api.uploadPlaylistCoverImage(
                            playlistId = playlistId,
                            base64JpegBody = retryBody,
                        )
                    }
                }
                if (!response.isSuccessful) {
                    val errorBody = response.errorBody()?.string()
                    DiagnosticsLogger.logError(
                        LogCategory.PLAYBACK,
                        "Cover-Upload für Playlist $playlistId fehlgeschlagen (HTTP ${response.code()}): $errorBody",
                    )
                    throw HttpException(response)
                }
                invalidateCoverImageCache(oldCoverUrl)
                invalidatePlaylistCache(playlistId)
                _playlistChanges.emit(playlistId to "cover")
                DiagnosticsLogger.logInfo(
                    LogCategory.PLAYBACK,
                    "Neues Playlist-Cover für $playlistId erfolgreich hochgeladen (HTTP ${response.code()})",
                )
            }
        }
        return deferred.await()
    }

    @OptIn(ExperimentalCoilApi::class)
    override fun invalidateCoverImageCache(imageUrl: String?) {
        val cleanUrl = imageUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return
        runCatching {
            val imageLoader = SingletonImageLoader.get(context)
            imageLoader.memoryCache?.remove(MemoryCache.Key(cleanUrl))
            imageLoader.diskCache?.remove(cleanUrl)
        }
        runCatching {
            val iterator = httpCache?.urls() ?: return@runCatching
            while (iterator.hasNext()) {
                val url = iterator.next()
                if (url == cleanUrl || url.startsWith(cleanUrl)) {
                    iterator.remove()
                }
            }
        }
    }

    override suspend fun isPlaylistInLibrary(playlistId: String): Result<Boolean> = io {
        if (playlistId.isBlank()) return@io false
        sessionPlaylistLibraryStates[playlistId]?.let { return@io it }

        // Direkt über den aktuellen Endpunkt GET /v1/me/library/contains prüfen (kein veraltetes /followers/contains mehr)
        val resolved = runCatching {
            if (!QuotaManager.isQuotaExceeded) {
                api.checkLibrary("spotify:playlist:$playlistId").firstOrNull()
            } else {
                null
            }
        }.getOrNull()
            ?: playbackController.isUriInLibrary("spotify:playlist:$playlistId")
            ?: (cachedPlaylists.ifEmpty { loadPlaylistsFromPrefs() }).any { it.id == playlistId }

        sessionPlaylistLibraryStates[playlistId] = resolved
        resolved
    }

    override suspend fun setPlaylistInLibrary(
        playlistId: String,
        saved: Boolean,
        playlistSnapshot: Playlist?,
    ): Result<Unit> {
        val deferred = appScope.async(Dispatchers.IO) {
            runCatching {
                val previousState = sessionPlaylistLibraryStates[playlistId]
                val playlistUri = "spotify:playlist:$playlistId"
                DiagnosticsLogger.logInfo(
                    LogCategory.PLAYBACK,
                    if (saved) "Speichere Playlist $playlistId in Bibliothek" else "Entferne Playlist $playlistId aus Bibliothek",
                )

                suspend fun attemptCall(): Response<Unit> {
                    val primary = if (saved) {
                        api.followPlaylist(
                            playlistId = playlistId,
                            body = FollowPlaylistRequest(public = false),
                        )
                    } else {
                        api.unfollowPlaylist(playlistId = playlistId)
                    }
                    if (primary.isSuccessful) return primary

                    // Fallback auf generischen /me/library-Endpunkt (Feb. 2026 API)
                    if (primary.code() in FALLBACK_CODES) {
                        val libResp = if (saved) {
                            api.saveToLibrary(uris = playlistUri)
                        } else {
                            api.removeFromLibrary(uris = playlistUri)
                        }
                        if (libResp.isSuccessful) return libResp
                    }
                    return primary
                }

                var response = attemptCall()
                if (response.code() == 401 && authManager != null) {
                    if (authManager.refreshAccessToken(null) != null) {
                        response = attemptCall()
                    }
                }

                if (!response.isSuccessful) {
                    val remoteFallback = playbackController.setUriInLibrary(playlistUri, saved)
                    if (!remoteFallback) {
                        if (previousState != null) {
                            sessionPlaylistLibraryStates[playlistId] = previousState
                        } else {
                            sessionPlaylistLibraryStates.remove(playlistId)
                        }
                        val errBody = response.errorBody()?.string()
                        DiagnosticsLogger.logError(
                            LogCategory.PLAYBACK,
                            "Playlist-Bibliotheksaktion fehlgeschlagen (HTTP ${response.code()}): $errBody",
                        )
                        throw HttpException(response)
                    }
                }

                val now = System.currentTimeMillis()
                sessionPlaylistLibraryStates[playlistId] = saved
                if (saved) {
                    recentlyUnfollowedPlaylistIds.remove(playlistId)
                    val snapshot = playlistSnapshot
                        ?: cachedPlaylists.firstOrNull { it.id == playlistId }
                        ?: runCatching {
                            fetchPlaylistDtoDeduplicated(
                                id = playlistId,
                                forceRefresh = false,
                                cacheHeader = null,
                            ).toDomain()
                        }.getOrNull()
                    if (snapshot != null) {
                        recentlyFollowedPlaylists[playlistId] = now to snapshot
                        cachedPlaylists = listOf(snapshot) + cachedPlaylists.filterNot { it.id == playlistId }
                    }
                } else {
                    recentlyFollowedPlaylists.remove(playlistId)
                    recentlyUnfollowedPlaylistIds[playlistId] = now
                    cachedPlaylists = cachedPlaylists.filterNot { it.id == playlistId }
                }

                invalidatePlaylistCache(playlistId)
                savePlaylistsToPrefs(cachedPlaylists)
                _playlistChanges.emit(playlistId to if (saved) "library:add" else "library:remove")
            }
        }
        return deferred.await()
    }

    /**
     * Berechnet den nächsten Paginierungs-Offset zuverlässig für beide Endpunkte (`/items` & `/tracks`):
     * Delegiert an die reine Kotlin-Hilfsfunktion [computeNextPagingOffset], damit sie direkt per
     * JVM-Unit-Test geprüft werden kann.
     */
    private fun PagingObject<*>.computeNextOffset(requestedOffset: Int): Int? =
        computeNextPagingOffset(
            requestedOffset = requestedOffset,
            responseOffset = offset,
            rawItemCount = items.size,
            total = total,
            nextUrl = next,
        )

    private fun PagingObject<*>.nextOffset(): Int? = computeNextOffset(offset)

    // ---------------------------------------------------------------- Gespeicherte Alben
    private suspend fun savedAlbumsPage(offset: Int): Page<Album> {
        if (QuotaManager.isQuotaExceeded) throw UserMessageException(currentAppStrings.errRateLimit)
        val page = api.getSavedAlbums(limit = 50, offset = offset)
        return Page(
            // Zurückgezogene Alben liefert Spotify ohne Namen
            items = page.items.mapNotNull { it?.resolved?.toDomain() }.filter { it.id.isNotBlank() && it.name.isNotBlank() },
            total = page.total,
            nextOffset = page.nextOffset(),
            rawPageSize = page.items.size,
        )
    }

    override suspend fun refreshSavedAlbums(force: Boolean): Result<Unit> = io {
        if (savedAlbumList.refresh(force)) {
            // Anderswo gespeicherte oder entfernte Alben auch dort berichtigen, wo ihr Stand aus dieser Sitzung bekannt war
            albumSavedState.withLock {
                savedAlbumList.corrected(sessionAlbumSavedStates).forEach { (albumId, saved) ->
                    sessionAlbumSavedStates[albumId] = saved
                    _albumSavedChanges.tryEmit(albumId to saved)
                }
            }
        }
    }

    override suspend fun isAlbumSaved(albumId: String, forceRefresh: Boolean): Result<Boolean> = io {
        if (albumId.isBlank()) return@io false
        albumSavedState.withLock {
            if (!forceRefresh) sessionAlbumSavedStates[albumId]?.let { return@withLock it }
            val uri = "spotify:album:$albumId"
            val confirmed = try {
                if (QuotaManager.isQuotaExceeded) null else api.checkLibrary(uri).firstOrNull()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } ?: playbackController.isUriInLibrary(uri)
            if (confirmed != null) {
                sessionAlbumSavedStates[albumId] = confirmed
                confirmed
            } else {
                sessionAlbumSavedStates[albumId] ?: savedAlbumList.albums.value.any { it.id == albumId }
            }
        }
    }

    /** Läuft auch dann zu Ende, wenn die Albumseite gleich nach dem Tippen wieder geschlossen wird. */
    override suspend fun setAlbumSaved(album: Album, saved: Boolean): Result<Unit> = appScope.async(Dispatchers.IO) {
        io { albumSavedState.withLock { changeAlbumSaved(album, saved) } }
    }.await()

    private suspend fun changeAlbumSaved(album: Album, saved: Boolean) {
        val uri = "spotify:album:${album.id}"
        val known = sessionAlbumSavedStates.put(album.id, saved)
        val before = known ?: savedAlbumList.albums.value.any { it.id == album.id }
        val undo = savedAlbumList.apply(album, saved)
        _albumSavedChanges.tryEmit(album.id to saved)
        try {
            (if (saved) api.saveToLibrary(uri) else api.removeFromLibrary(uri)).requireSuccess()
        } catch (e: Exception) {
            if (e !is CancellationException && playbackController.setUriInLibrary(uri, saved)) return
            if (known != null) sessionAlbumSavedStates[album.id] = known else sessionAlbumSavedStates.remove(album.id)
            undo()
            _albumSavedChanges.tryEmit(album.id to before)
            throw e
        }
    }

    // ---------------------------------------------------------------- Podcasts (Shows & Episoden)
    override suspend fun savedShows(offset: Int, limit: Int): Result<Page<PodcastShow>> = io {
        val safeLimit = limit.coerceIn(1, 50)
        val now = System.currentTimeMillis()
        if (offset == 0 && cachedSavedShows.isNotEmpty()) {
            if (QuotaManager.isQuotaExceeded || now - cachedSavedShowsTime < CACHE_TTL_MS) {
                return@io Page(items = cachedSavedShows, total = cachedSavedShows.size, nextOffset = null)
            }
        }
        if (QuotaManager.isQuotaExceeded) {
            return@io Page(items = cachedSavedShows, total = cachedSavedShows.size, nextOffset = null)
        }
        try {
            val page = api.getSavedShows(limit = safeLimit, offset = offset)
            val validItems = page.items
                .mapNotNull { it?.resolved }
                .filter { !it.id.isNullOrBlank() && !it.name.isNullOrBlank() }
                .map { it.toDomain(isFollowed = true) }
            val tombstoneCount = page.items.count { entry ->
                val resolved = entry?.resolved
                resolved == null || resolved.id.isNullOrBlank() || resolved.name.isBlank()
            }
            val adjustedTotal = if (page.items.isNotEmpty() && validItems.isEmpty()) 0 else (page.total - tombstoneCount).coerceAtLeast(0)
            if (offset == 0) {
                cachedSavedShows = validItems
                cachedSavedShowsTime = System.currentTimeMillis()
                saveShowsToPrefs(validItems)
            }
            Page(
                items = validItems,
                total = adjustedTotal,
                nextOffset = if (validItems.isEmpty()) null else page.nextOffset(),
            )
        } catch (e: Exception) {
            if (e is HttpException && e.code() == 429) {
                val retryAfter = e.response()?.headers()?.get("Retry-After")?.toLongOrNull() ?: 3600L
                QuotaManager.markQuotaExceeded(retryAfter)
            }
            if (offset == 0 && cachedSavedShows.isNotEmpty()) {
                Page(items = cachedSavedShows, total = cachedSavedShows.size, nextOffset = null)
            } else {
                Page(items = emptyList(), total = 0, nextOffset = null)
            }
        }
    }

    override suspend fun savedEpisodes(offset: Int, limit: Int): Result<Page<PodcastEpisode>> = io {
        val safeLimit = limit.coerceIn(1, 50)
        val now = System.currentTimeMillis()
        if (offset == 0 && cachedSavedEpisodes.isNotEmpty()) {
            if (QuotaManager.isQuotaExceeded || now - cachedSavedEpisodesTime < CACHE_TTL_MS) {
                return@io Page(items = cachedSavedEpisodes, total = cachedSavedEpisodes.size, nextOffset = null)
            }
        }
        if (QuotaManager.isQuotaExceeded) {
            return@io Page(items = cachedSavedEpisodes, total = cachedSavedEpisodes.size, nextOffset = null)
        }
        try {
            val page = api.getSavedEpisodes(limit = safeLimit, offset = offset)
            // Tombstone / gelöschte Folgen herausfiltern (Spotify liefert bei gelöschten Folgen id=null, name=null)
            val validItems = page.items
                .mapNotNull { it?.resolved }
                .filter { !it.id.isNullOrBlank() && !it.name.isNullOrBlank() }
                .map { it.toDomain(isSaved = true) }
            val tombstoneCount = page.items.count { entry ->
                val resolved = entry?.resolved
                resolved == null || resolved.id.isNullOrBlank() || resolved.name.isBlank()
            }
            val adjustedTotal = if (page.items.isNotEmpty() && validItems.isEmpty()) 0 else (page.total - tombstoneCount).coerceAtLeast(0)
            if (offset == 0) {
                cachedSavedEpisodes = validItems
                cachedSavedEpisodesTime = System.currentTimeMillis()
            }
            Page(
                items = validItems,
                total = adjustedTotal,
                nextOffset = if (validItems.isEmpty()) null else page.nextOffset(),
            )
        } catch (e: Exception) {
            if (e is HttpException && e.code() == 429) {
                val retryAfter = e.response()?.headers()?.get("Retry-After")?.toLongOrNull() ?: 3600L
                QuotaManager.markQuotaExceeded(retryAfter)
            }
            if (offset == 0 && cachedSavedEpisodes.isNotEmpty()) {
                Page(items = cachedSavedEpisodes, total = cachedSavedEpisodes.size, nextOffset = null)
            } else {
                Page(items = emptyList(), total = 0, nextOffset = null)
            }
        }
    }

    override suspend fun show(id: String): Result<PodcastShow> = io {
        val isFollowed = isShowFollowed(id).getOrDefault(false)
        api.getShow(id).toDomain(isFollowed = isFollowed)
    }

    override suspend fun showEpisodes(showId: String, offset: Int, limit: Int): Result<Page<PodcastEpisode>> = io {
        val safeLimit = limit.coerceIn(1, 50)
        val page = api.getShowEpisodes(showId = showId, limit = safeLimit, offset = offset)
        val validItems = page.items
            .filterNotNull()
            .filter { !it.id.isNullOrBlank() && !it.name.isNullOrBlank() }
            .map { it.toDomain(showId = showId) }
        Page(
            items = validItems,
            total = page.total,
            nextOffset = page.nextOffset(),
        )
    }

    override suspend fun episode(id: String): Result<PodcastEpisode> = io {
        val isSaved = isEpisodeSaved(id).getOrDefault(false)
        api.getEpisode(id).toDomain(isSaved = isSaved)
    }

    override suspend fun isShowFollowed(showId: String): Result<Boolean> = io {
        if (showId.isBlank()) return@io false
        sessionShowFollowStates[showId]?.let { return@io it }
        val remoteState = playbackController.isUriInLibrary("spotify:show:$showId")
        if (remoteState != null) {
            sessionShowFollowStates[showId] = remoteState
            return@io remoteState
        }
        if (QuotaManager.isQuotaExceeded) {
            return@io false
        }
        val checked = try {
            api.checkSavedShows(showId).firstOrNull() ?: false
        } catch (_: Exception) {
            false
        }
        sessionShowFollowStates[showId] = checked
        checked
    }

    override suspend fun setShowFollowed(showId: String, followed: Boolean): Result<Unit> = io {
        sessionShowFollowStates[showId] = followed
        cachedSavedShowsTime = 0L
        _showFollowChanges.tryEmit(showId to followed)
        val remoteSuccess = playbackController.setUriInLibrary("spotify:show:$showId", followed)
        if (!remoteSuccess) {
            if (followed) {
                api.saveShows(showId).requireSuccess()
            } else {
                api.removeShows(showId).requireSuccess()
            }
        }
    }

    override suspend fun isEpisodeSaved(episodeId: String): Result<Boolean> = io {
        if (episodeId.isBlank()) return@io false
        sessionEpisodeSavedStates[episodeId]?.let { return@io it }
        val remoteState = playbackController.isUriInLibrary("spotify:episode:$episodeId")
        if (remoteState != null) {
            sessionEpisodeSavedStates[episodeId] = remoteState
            return@io remoteState
        }

        // Analog zu Tracks & Playlists direkt über GET /v1/me/library/contains prüfen (kein HTTP-403 /me/episodes/contains)
        val fromLibraryApi = if (!QuotaManager.isQuotaExceeded) {
            runCatching {
                api.checkLibrary("spotify:episode:$episodeId").firstOrNull()
            }.getOrNull()
        } else {
            null
        }

        val checked = fromLibraryApi ?: run {
            if (cachedSavedEpisodes.isNotEmpty()) {
                cachedSavedEpisodes.any { it.id == episodeId }
            } else if (!QuotaManager.isQuotaExceeded) {
                savedEpisodes(offset = 0, limit = 50).getOrNull()?.items?.any { it.id == episodeId } ?: false
            } else {
                false
            }
        }
        sessionEpisodeSavedStates[episodeId] = checked
        checked
    }

    override suspend fun setEpisodeSaved(episodeId: String, saved: Boolean): Result<Unit> = io {
        sessionEpisodeSavedStates[episodeId] = saved
        cachedSavedEpisodesTime = 0L
        _episodeSavedChanges.tryEmit(episodeId to saved)
        val remoteSuccess = playbackController.setUriInLibrary("spotify:episode:$episodeId", saved)
        if (!remoteSuccess) {
            if (saved) {
                api.saveEpisodes(episodeId).requireSuccess()
            } else {
                api.removeEpisodes(episodeId).requireSuccess()
            }
        }
    }

    private suspend inline fun <T> io(crossinline block: suspend () -> T): Result<T> =
        withContext(Dispatchers.IO) {
            try {
                Result.success(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                if (e.code() == 429) {
                    DiagnosticsLogger.logWarn(
                        category = LogCategory.HTTP,
                        message = "Spotify Web API Rate-Limit (429) – Nutze Cache/Fallback",
                    )
                } else if (e.code() == 403) {
                    DiagnosticsLogger.logInfo(
                        category = LogCategory.HTTP,
                        message = "Web API HTTP 403 (Scope/Dev-Modus) – Fallback aktiv",
                    )
                } else {
                    DiagnosticsLogger.logWarn(
                        category = LogCategory.HTTP,
                        message = "HTTP ${e.code()} bei Web-API (${e.message()})",
                    )
                }
                Result.failure(e)
            } catch (e: PlaylistRestrictedException) {
                DiagnosticsLogger.logInfo(
                    category = LogCategory.HTTP,
                    message = "Playlist ${e.playlistId}: Track-Vorschau von Spotify eingeschränkt (HTTP ${e.httpCode})",
                )
                Result.failure(e)
            } catch (e: java.net.UnknownHostException) {
                // Bereits sauber über DiagnosticsNetworkInterceptor protokolliert (kein doppelter WARN-Eintrag)
                Result.failure(e)
            } catch (e: java.net.SocketTimeoutException) {
                Result.failure(e)
            } catch (e: java.net.ConnectException) {
                Result.failure(e)
            } catch (e: Exception) {
                DiagnosticsLogger.logWarn(
                    category = LogCategory.HTTP,
                    message = "Repository-Hinweis: ${e.javaClass.simpleName}: ${e.message}",
                )
                Result.failure(e)
            }
        }

    private companion object {
        const val NO_CACHE_HEADER = "no-cache, no-store"
        const val PLAYLIST_DTO_DEDUP_MS = 10_000L
        const val DIRTY_PLAYLIST_WINDOW_MS = 90_000L
        const val PENDING_TRACK_WINDOW_MS = 45_000L
        const val CACHE_TTL_MS = 60_000L // 60s Frischezeit für Playlists, Shows, Folgen & Likes
        const val PROFILE_CACHE_TTL_MS = 180_000L // 3 Min für gefolgte Profile
        const val USER_CACHE_TTL_MS = 300_000L // 5 Min für User-Profil
        const val SEARCH_LIMIT = 10
        const val CHECK_CHUNK = 40
        const val PLAYLIST_PAGE_SIZE = 50
        const val MAX_TRACK_DETAILS = 300
        val FALLBACK_CODES = setOf(400, 403, 404, 405, 410)
        val NEXT_DATA_REGEX = Regex("""<script id="__NEXT_DATA__" type="application/json">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
        val MONTHLY_LISTENERS_REGEX = Regex("""([\d.,]+)\s*([KMBkmb]?)\s+monthly\s+listeners""", RegexOption.IGNORE_CASE)
    }
}

private val NEXT_URL_OFFSET_REGEX = Regex("""(?:[?&])offset=(\d+)""")

/**
 * Reine Kotlin-Berechnung des nächsten Paginierungs-Offsets für Spotify-Paging-Antworten:
 * - Bevorzugt den exakten `offset`-Parameter aus `nextUrl`
 * - Fällt sonst auf `baseOffset + rawItemCount` zurück, sofern `total > baseOffset + rawItemCount`
 * - Schützt vor Endlosschleifen bei leeren Seiten oder nicht fortschreitendem Offset.
 */
internal fun computeNextPagingOffset(
    requestedOffset: Int,
    responseOffset: Int,
    rawItemCount: Int,
    total: Int,
    nextUrl: String?,
): Int? {
    if (rawItemCount <= 0) return null
    val fromNextUrl = nextUrl
        ?.takeIf { it.isNotBlank() }
        ?.let { NEXT_URL_OFFSET_REGEX.find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }
    val baseOffset = if (responseOffset > 0 || requestedOffset == 0) responseOffset else requestedOffset
    val candidate = fromNextUrl ?: (baseOffset + rawItemCount)
    if (candidate <= requestedOffset) return null
    val hasMore = !nextUrl.isNullOrBlank() || (total > baseOffset + rawItemCount)
    return if (hasMore) candidate else null
}

internal fun Response<*>.requireSuccess() {
    if (!isSuccessful) throw HttpException(this)
}
