package com.spotify.expressive.ui.library

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.ui.i18n.errorReason
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.data.history.ListeningHistoryRepository
import com.spotify.expressive.data.history.ListeningSessionRecord
import com.spotify.expressive.data.repository.DuplicateReason
import com.spotify.expressive.data.repository.DuplicateTrackOccurrence
import com.spotify.expressive.data.repository.entriesToRestore
import com.spotify.expressive.data.repository.playlistPositionsOf
import com.spotify.expressive.data.repository.sanitizePlaylistDescription
import com.spotify.expressive.data.settings.SettingsRepository
import com.spotify.expressive.domain.model.LoadedPlaylist
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PlaylistArrangement
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistChangedException
import com.spotify.expressive.domain.repository.PlaylistRestrictedException
import com.spotify.expressive.domain.repository.PlaylistVersionRepository
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistActionTexts
import com.spotify.expressive.ui.navigation.PlaylistDetailRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException

enum class PlaylistSortOption {
    DEFAULT,
    MOST_PLAYED,
    RECENTLY_ADDED,
    OLDEST_ADDED,
    TITLE_ASC,
    TITLE_DESC,
    ARTIST_ASC,
    ALBUM_ASC,
    DURATION_DESC,
    DURATION_ASC,
    RELEASE_YEAR_DESC,
    RELEASE_YEAR_ASC,
}

@Immutable
sealed interface PlaylistLoadState {
    data object Loading : PlaylistLoadState
    data object Loaded : PlaylistLoadState
    data class Restricted(val playlist: Playlist) : PlaylistLoadState
    data class Error(val message: String, val isPermissionError: Boolean = false) : PlaylistLoadState
}

@Immutable
data class PlaylistDetailUiState(
    val isLikedSongs: Boolean = false,
    val playlistId: String = "",
    val title: String = "",
    /** Bereinigte Playlist-Beschreibung (leer = keine Beschreibung, niemals `"null"`). */
    val description: String = "",
    val subtitle: String? = null,
    val coverUrl: String? = null,
    /** Sofortige lokale Cover-Vorschau unmittelbar nach erfolgreichem Cover-Upload, bis das Spotify-CDN die neue URL ausliefert. */
    val localCoverPreviewUri: Uri? = null,
    val contextUri: String? = null,
    val isLoading: Boolean = true,
    val isLoadingMoreTracks: Boolean = false,
    val isRefreshing: Boolean = false,
    val loadState: PlaylistLoadState = PlaylistLoadState.Loading,
    val originalTracks: List<Track> = emptyList(),
    val tracks: List<Track> = emptyList(),
    val totalTrackCount: Int = 0,
    val sortOption: PlaylistSortOption = PlaylistSortOption.DEFAULT,
    val likedTrackIds: Set<String> = emptySet(),
    val canModifyPlaylist: Boolean = false,
    val isCollaborative: Boolean = false,
    val isOwnPlaylist: Boolean = false,
    val isInLibrary: Boolean = false,
    val isLibraryToggleBusy: Boolean = false,
    val isEditingPlaylist: Boolean = false,
    val editSavingStatus: String? = null,
    val editErrorMessage: String? = null,
    val isEditCoverPermissionError: Boolean = false,
    val isBusyManagementAction: Boolean = false,
    val managementStatusText: String? = null,
    val ownerId: String? = null,
    val ownerName: String? = null,
    val snapshotId: String? = null,
    val errorMessage: String? = null,
    val isPermissionError: Boolean = false,
    /** Spotify hat wirklich jede Seite geliefert. Nur dann lässt sich [originalTracks] mit einem früheren Stand vergleichen. */
    val isContentConfirmed: Boolean = false,
    /** Spotify hat nicht alle Lieblingssongs geliefert, zum Beispiel ohne Netz. */
    val hasMissingLikedSongs: Boolean = false,
) {
    /** Gesamtlaufzeit aller geladenen Tracks/Episoden in Millisekunden. */
    val totalDurationMs: Long
        get() = originalTracks.sumOf { it.durationMs.coerceAtLeast(0L) }

    /** Alle Songs der Playlist sind geladen – keine Seite fehlt und keine wurde wegen eines Fehlers ausgelassen. */
    val isTrackListComplete: Boolean
        get() = !isLoading && !isLoadingMoreTracks && originalTracks.size >= totalTrackCount
}

class PlaylistDetailViewModel(
    private val route: PlaylistDetailRoute,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val listeningHistoryRepository: ListeningHistoryRepository? = null,
    private val playlistVersionRepository: PlaylistVersionRepository? = null,
) : ViewModel() {

    private val sortStorageKey: String = if (route.isLikedSongs) LIKED_SONGS_SORT_KEY else route.playlistId

    private val initialSortOption: PlaylistSortOption = settingsRepository
        .getPlaylistSortOption(sortStorageKey)
        ?.let { savedName -> runCatching { PlaylistSortOption.valueOf(savedName) }.getOrNull() }
        ?: PlaylistSortOption.DEFAULT

    private val _uiState = MutableStateFlow(
        PlaylistDetailUiState(
            isLikedSongs = route.isLikedSongs,
            playlistId = route.playlistId,
            title = if (route.isLikedSongs) currentAppStrings.likedSongs else route.initialName,
            coverUrl = route.initialCoverUrl,
            contextUri = if (route.isLikedSongs) null else "spotify:playlist:${route.playlistId}",
            sortOption = initialSortOption,
            canModifyPlaylist = route.isLikedSongs,
        ),
    )
    val uiState: StateFlow<PlaylistDetailUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var mostPlayedLoadJob: Job? = null

    @Volatile
    private var mostPlayedSessions: List<ListeningSessionRecord> = listeningHistoryRepository?.sessions?.value.orEmpty()

    @Volatile
    private var spotifyTopLong: List<Track> = emptyList()

    @Volatile
    private var spotifyTopMedium: List<Track> = emptyList()

    @Volatile
    private var spotifyTopShort: List<Track> = emptyList()

    private val mostPlayedIndexLock = Any()

    /** Erst bei Bedarf aufgebaut: Nur die Sortierung „Meistgehört“ braucht den Index über den ganzen Hörverlauf. */
    private var cachedMostPlayedIndex: MostPlayedIndex? = null

    @Volatile
    private var hasLoadedMostPlayedTopTracks: Boolean = false

    init {
        load(forceRefresh = false)
        if (initialSortOption == PlaylistSortOption.MOST_PLAYED) {
            ensureMostPlayedDataLoaded()
        }

        if (listeningHistoryRepository != null) {
            viewModelScope.launch {
                listeningHistoryRepository.sessions.collect { records ->
                    mostPlayedSessions = records
                    rebuildMostPlayedIndexAndResortIfActive()
                }
            }
        }

        // Gespeicherte Sortierung aus DataStore nachziehen, falls DataStore beim App-Start verzögert eintrifft
        viewModelScope.launch {
            settingsRepository.playlistSortOptions.collect { map ->
                val savedName = map[sortStorageKey] ?: return@collect
                val savedOption = runCatching { PlaylistSortOption.valueOf(savedName) }.getOrNull() ?: return@collect
                if (savedOption == PlaylistSortOption.MOST_PLAYED) {
                    ensureMostPlayedDataLoaded()
                }
                if (_uiState.value.sortOption != savedOption) {
                    _uiState.update { current ->
                        current.copy(
                            sortOption = savedOption,
                            tracks = sortTracks(current.originalTracks, savedOption),
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            libraryRepository.likedChanges.collect { (trackId, liked) ->
                _uiState.update { current ->
                    val wasPresent = current.originalTracks.any { it.id == trackId }
                    val nextLiked = if (liked) current.likedTrackIds + trackId else current.likedTrackIds - trackId
                    val nextOriginal = if (current.isLikedSongs && !liked) {
                        current.originalTracks.filterNot { it.id == trackId }.toList()
                    } else {
                        current.originalTracks
                    }
                    current.copy(
                        likedTrackIds = nextLiked,
                        originalTracks = nextOriginal,
                        tracks = if (nextOriginal === current.originalTracks) {
                            current.tracks
                        } else {
                            sortTracks(nextOriginal, current.sortOption)
                        },
                        totalTrackCount = if (current.isLikedSongs && !liked && wasPresent) {
                            (current.totalTrackCount - 1).coerceAtLeast(nextOriginal.size)
                        } else {
                            current.totalTrackCount
                        },
                    )
                }
            }
        }

        if (!route.isLikedSongs) {
            viewModelScope.launch {
                libraryRepository.arrangedPlaylists.collect { (playlistId, arrangement) ->
                    if (playlistId != route.playlistId) return@collect
                    if (arrangement != null) showSavedOrder(arrangement)
                    // Ein Ladevorgang von vorher brächte sonst die alte Reihenfolge zurück
                    if (arrangement == null || loadJob?.isActive == true) {
                        load(forceRefresh = true, showLoadingIndicator = false)
                    }
                }
            }
        }

        // Sofortige optimistische Aktualisierung + Cache-freier Reload bei Änderungen an dieser Playlist
        if (!route.isLikedSongs) {
            viewModelScope.launch {
                libraryRepository.playlistTrackEvents.collect { event ->
                    if (event.playlistId != route.playlistId) return@collect
                    if (event.added) {
                        val addedTrack = event.track
                        if (addedTrack != null) {
                            _uiState.update { current ->
                                val alreadyPresent = current.originalTracks.any { it.uri == addedTrack.uri }
                                val nextOriginal = if (alreadyPresent) {
                                    current.originalTracks.toList()
                                } else {
                                    (current.originalTracks + addedTrack).toList()
                                }
                                current.copy(
                                    originalTracks = nextOriginal,
                                    tracks = sortTracks(nextOriginal, current.sortOption),
                                    totalTrackCount = maxOf(current.totalTrackCount, nextOriginal.size),
                                )
                            }
                        }
                        load(forceRefresh = true, showLoadingIndicator = false)
                    } else {
                        _uiState.update { current ->
                            val nextOriginal = current.originalTracks
                                .filterNot { it.uri == event.trackUri }
                                .toList()
                            current.copy(
                                originalTracks = nextOriginal,
                                tracks = sortTracks(nextOriginal, current.sortOption),
                                totalTrackCount = nextOriginal.size,
                                // Spotify lehnt Verschiebungen ab, deren Stand mehr als 20 Änderungen alt ist
                                snapshotId = event.snapshotId ?: current.snapshotId,
                            )
                        }
                    }
                }
            }
        }
    }

    fun setSortOption(option: PlaylistSortOption) {
        settingsRepository.setPlaylistSortOption(sortStorageKey, option.name)
        if (option == PlaylistSortOption.MOST_PLAYED) {
            ensureMostPlayedDataLoaded()
        }
        _uiState.update { current ->
            current.copy(
                sortOption = option,
                tracks = sortTracks(current.originalTracks, option),
            )
        }
    }

    private fun currentMostPlayedIndex(): MostPlayedIndex = synchronized(mostPlayedIndexLock) {
        cachedMostPlayedIndex ?: PlaylistMostPlayedHelper.buildIndex(
            sessions = mostPlayedSessions,
            longTermTop = spotifyTopLong,
            mediumTermTop = spotifyTopMedium,
            shortTermTop = spotifyTopShort,
        ).also { cachedMostPlayedIndex = it }
    }

    private suspend fun rebuildMostPlayedIndexAndResortIfActive() = withContext(Dispatchers.Default) {
        synchronized(mostPlayedIndexLock) { cachedMostPlayedIndex = null }
        if (_uiState.value.sortOption == PlaylistSortOption.MOST_PLAYED) {
            _uiState.update { current ->
                current.copy(
                    tracks = sortTracks(current.originalTracks, PlaylistSortOption.MOST_PLAYED),
                )
            }
        }
    }

    private fun ensureMostPlayedDataLoaded() {
        if (hasLoadedMostPlayedTopTracks || mostPlayedLoadJob?.isActive == true) return
        mostPlayedLoadJob = viewModelScope.launch {
            val longJob = async { libraryRepository.topTracks(limit = 50, timeRange = "long_term").getOrDefault(emptyList()) }
            val mediumJob = async { libraryRepository.topTracks(limit = 50, timeRange = "medium_term").getOrDefault(emptyList()) }
            val shortJob = async { libraryRepository.topTracks(limit = 50, timeRange = "short_term").getOrDefault(emptyList()) }
            val recentJob = if (mostPlayedSessions.isEmpty()) {
                async { libraryRepository.recentlyPlayedEntries(limit = 50).getOrDefault(emptyList()) }
            } else {
                null
            }

            spotifyTopLong = longJob.await()
            spotifyTopMedium = mediumJob.await()
            spotifyTopShort = shortJob.await()
            val recentEntries = recentJob?.await().orEmpty()
            if (recentEntries.isNotEmpty()) {
                listeningHistoryRepository?.mergeSpotifyRecentPlays(recentEntries)
            }
            hasLoadedMostPlayedTopTracks = true
            rebuildMostPlayedIndexAndResortIfActive()
        }
    }

    fun dismissPermissionError() {
        _uiState.update { it.copy(isPermissionError = false, errorMessage = null) }
    }

    fun clearEditError() {
        _uiState.update {
            it.copy(
                editErrorMessage = null,
                isEditCoverPermissionError = false,
                editSavingStatus = null,
            )
        }
    }

    /**
     * Speichert geänderten Namen, bereinigte Beschreibung (`PUT v1/playlists/{id}`) und/oder
     * ein neu ausgewähltes Cover (`PUT v1/playlists/{id}/images`, komprimiert < 245 KB Base64 JPEG).
     */
    fun savePlaylistEdits(
        name: String,
        description: String,
        newCoverUri: Uri?,
        onSuccess: () -> Unit,
    ) {
        if (route.isLikedSongs || _uiState.value.isEditingPlaylist) return
        val current = _uiState.value
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        val cleanDesc = description.sanitizePlaylistDescription()
        val detailsChanged = cleanName != current.title.trim() ||
            cleanDesc != current.description.sanitizePlaylistDescription()
        val coverChanged = newCoverUri != null
        if (!detailsChanged && !coverChanged) {
            onSuccess()
            return
        }

        _uiState.update {
            it.copy(
                isEditingPlaylist = true,
                editSavingStatus = if (detailsChanged) currentAppStrings.playlistActionTexts.savingDetails else currentAppStrings.playlistActionTexts.uploadingCover,
                editErrorMessage = null,
                isEditCoverPermissionError = false,
            )
        }

        viewModelScope.launch {
            // 1. Name & Beschreibung aktualisieren (nur wenn geändert)
            if (detailsChanged) {
                val detailsResult = libraryRepository.updatePlaylistDetails(
                    playlistId = route.playlistId,
                    name = cleanName,
                    description = cleanDesc,
                )
                if (detailsResult.isFailure) {
                    val err = detailsResult.exceptionOrNull()
                    val isPerm = err is HttpException && (err.code() == 401 || err.code() == 403)
                    _uiState.update {
                        it.copy(
                            isEditingPlaylist = false,
                            editSavingStatus = null,
                            isEditCoverPermissionError = isPerm,
                            editErrorMessage = if (isPerm) {
                                currentAppStrings.playlistActionTexts.editPermissionMissing.fill("code" to err.code())
                            } else {
                                currentAppStrings.errorText(err, currentAppStrings.playlistActionTexts.changesNotSaved)
                            },
                        )
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        title = cleanName,
                        description = cleanDesc,
                        subtitle = cleanDesc.ifEmpty { null },
                    )
                }
            }

            // 2. Neues Cover hochladen (falls ausgewählt)
            val oldCoverUrl = current.coverUrl
            if (newCoverUri != null) {
                _uiState.update { it.copy(editSavingStatus = currentAppStrings.playlistActionTexts.uploadingCover) }
                val coverResult = libraryRepository.uploadPlaylistCover(
                    playlistId = route.playlistId,
                    imageUri = newCoverUri,
                    oldCoverUrl = oldCoverUrl,
                )
                if (coverResult.isFailure) {
                    val err = coverResult.exceptionOrNull()
                    val isPerm = err is HttpException && (err.code() == 401 || err.code() == 403)
                    _uiState.update {
                        it.copy(
                            isEditingPlaylist = false,
                            editSavingStatus = null,
                            isEditCoverPermissionError = isPerm,
                            editErrorMessage = if (isPerm) {
                                currentAppStrings.playlistActionTexts.coverPermissionMissing.fill("code" to err.code())
                            } else {
                                currentAppStrings.errorText(err, currentAppStrings.playlistActionTexts.coverNotUploaded)
                            },
                        )
                    }
                    return@launch
                }
            }

            // 3. Caches invalidieren und sofort mit Cache-Control: no-cache nachladen
            libraryRepository.invalidateCoverImageCache(oldCoverUrl)
            libraryRepository.invalidatePlaylistCache(route.playlistId)

            val refreshedMeta = libraryRepository.playlist(route.playlistId, forceRefresh = true).getOrNull()
            val refreshedCover = refreshedMeta?.imageUrl
            val coverAlreadyUpdatedOnCdn = !coverChanged || (!refreshedCover.isNullOrBlank() && refreshedCover != oldCoverUrl)

            _uiState.update { state ->
                val resolvedDesc = refreshedMeta?.description.sanitizePlaylistDescription().ifEmpty { cleanDesc }
                state.copy(
                    isEditingPlaylist = false,
                    editSavingStatus = null,
                    editErrorMessage = null,
                    isEditCoverPermissionError = false,
                    title = refreshedMeta?.name?.takeIf { it.isNotBlank() } ?: cleanName,
                    description = resolvedDesc,
                    subtitle = resolvedDesc.ifEmpty { null },
                    coverUrl = if (coverAlreadyUpdatedOnCdn) (refreshedCover ?: state.coverUrl) else state.coverUrl,
                    localCoverPreviewUri = if (coverChanged && !coverAlreadyUpdatedOnCdn) newCoverUri else null,
                    snapshotId = refreshedMeta?.snapshotId ?: state.snapshotId,
                )
            }

            onSuccess()

            // Falls Spotify-CDN das neue Cover kurz verzögert publiziert, einmal sanft nachziehen
            if (coverChanged && !coverAlreadyUpdatedOnCdn) {
                viewModelScope.launch {
                    delay(1_200L)
                    libraryRepository.invalidateCoverImageCache(oldCoverUrl)
                    libraryRepository.invalidatePlaylistCache(route.playlistId)
                    val lateMeta = libraryRepository.playlist(route.playlistId, forceRefresh = true).getOrNull()
                    val lateCover = lateMeta?.imageUrl
                    if (!lateCover.isNullOrBlank()) {
                        libraryRepository.invalidateCoverImageCache(lateCover)
                        _uiState.update { state ->
                            state.copy(
                                coverUrl = lateCover,
                                localCoverPreviewUri = if (lateCover != oldCoverUrl) null else state.localCoverPreviewUri,
                                snapshotId = lateMeta.snapshotId ?: state.snapshotId,
                            )
                        }
                    }
                }
            }
        }
    }

    fun load() = load(forceRefresh = true, showLoadingIndicator = true)

    fun refresh() = load(forceRefresh = true, showLoadingIndicator = false, isUserRefresh = true)

    private fun load(
        forceRefresh: Boolean,
        showLoadingIndicator: Boolean = true,
        isUserRefresh: Boolean = false,
    ) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (showLoadingIndicator || isUserRefresh) {
                _uiState.update {
                    it.copy(
                        isLoading = showLoadingIndicator && it.tracks.isEmpty(),
                        isRefreshing = isUserRefresh,
                        errorMessage = null,
                        isPermissionError = false,
                    )
                }
            }
            if (route.isLikedSongs) {
                libraryRepository.likedTracks(offset = 0, limit = 50)
                    .onSuccess { firstPage ->
                        val accumulated = firstPage.items.toMutableList()
                        val ids = accumulated.map { it.id }.toMutableSet()
                        var expectedTotal = maxOf(firstPage.total, accumulated.size)
                        var loadedRaw = firstPage.rawPageSize
                        var nextOffset: Int? = firstPage.nextOffset ?: if (loadedRaw > 0 && loadedRaw < expectedTotal) loadedRaw else null
                        val hasMoreInitially = nextOffset != null && accumulated.size < MAX_PAGINATED_TRACKS

                        _uiState.update { current ->
                            val immutable = accumulated.toList()
                            current.copy(
                                isLoading = false,
                                isLoadingMoreTracks = hasMoreInitially,
                                isRefreshing = false,
                                loadState = PlaylistLoadState.Loaded,
                                title = currentAppStrings.likedSongs,
                                description = "",
                                subtitle = null,
                                coverUrl = null,
                                contextUri = null,
                                originalTracks = immutable,
                                tracks = sortTracks(immutable, current.sortOption),
                                totalTrackCount = expectedTotal,
                                likedTrackIds = ids.toSet(),
                                canModifyPlaylist = true,
                                errorMessage = null,
                                hasMissingLikedSongs = firstPage.fallbackReason != null,
                            )
                        }

                        // Alle weiteren paginierten Seiten sauber im Hintergrund nachladen
                        val visitedOffsets = HashSet<Int>().apply { add(0) }
                        try {
                            while (nextOffset != null && accumulated.size < MAX_PAGINATED_TRACKS && !QuotaManager.isQuotaExceeded) {
                                val currentOffset = nextOffset
                                if (!visitedOffsets.add(currentOffset)) break
                                val nextPage = fetchLikedPageWithRetry(offset = currentOffset, limit = 50) ?: break
                                if (nextPage.rawPageSize <= 0 && nextPage.items.isEmpty()) {
                                    // Ohne Gesamtzahl kam keine Antwort; mit ihr ist das Ende nur früher erreicht als erwartet
                                    if (nextPage.total > 0) nextOffset = null
                                    break
                                }
                                if (nextPage.items.isNotEmpty()) {
                                    accumulated.addAll(nextPage.items)
                                    nextPage.items.forEach { ids.add(it.id) }
                                }
                                loadedRaw = currentOffset + nextPage.rawPageSize
                                expectedTotal = maxOf(expectedTotal, nextPage.total, accumulated.size)
                                nextOffset = nextPage.nextOffset ?: if (nextPage.rawPageSize > 0 && loadedRaw < expectedTotal) loadedRaw else null
                                val snapshot = accumulated.toList()
                                val total = expectedTotal
                                val likedIds = ids.toSet()
                                val hasMore = nextOffset != null && snapshot.size < MAX_PAGINATED_TRACKS
                                publishLoadedTracks(snapshot) { current ->
                                    current.copy(
                                        totalTrackCount = total,
                                        likedTrackIds = likedIds,
                                        isLoadingMoreTracks = hasMore,
                                    )
                                }
                            }
                            if (nextOffset != null && accumulated.size < MAX_PAGINATED_TRACKS) {
                                _uiState.update { it.copy(hasMissingLikedSongs = true) }
                            }
                        } finally {
                            _uiState.update { it.copy(isLoadingMoreTracks = false) }
                        }
                    }
                    .onFailure { error ->
                        _uiState.update { current ->
                            if (current.tracks.isNotEmpty()) {
                                current.copy(isLoading = false, isLoadingMoreTracks = false, isRefreshing = false, errorMessage = null)
                            } else {
                                val friendlyMessage = if (error is HttpException && error.code() == 429) {
                                    currentAppStrings.playlistActionTexts.quotaExhausted
                                } else {
                                    currentAppStrings.errorText(error, currentAppStrings.playlistActionTexts.likedLoadFailed)
                                }
                                current.copy(
                                    isLoading = false,
                                    isLoadingMoreTracks = false,
                                    isRefreshing = false,
                                    loadState = PlaylistLoadState.Error(friendlyMessage),
                                    errorMessage = friendlyMessage,
                                )
                            }
                        }
                    }
            } else {
                val startedAt = System.currentTimeMillis()
                val userDeferred = async { libraryRepository.currentUser().getOrNull() }
                val metaDeferred = async { libraryRepository.playlist(route.playlistId, forceRefresh = forceRefresh) }
                val inLibraryDeferred = async { libraryRepository.isPlaylistInLibrary(route.playlistId) }
                val tracksDeferred = async {
                    libraryRepository.playlistTracks(
                        id = route.playlistId,
                        offset = 0,
                        limit = 100,
                        forceRefresh = forceRefresh,
                    )
                }

                val currentUser = userDeferred.await()
                val metaResult = metaDeferred.await()
                val inLibraryResult = inLibraryDeferred.await()
                val tracksResult = tracksDeferred.await()

                val playlist: Playlist? = metaResult.getOrNull()
                val firstPage = tracksResult.getOrNull()
                val firstTracks = firstPage?.items.orEmpty()
                val currentUserId = currentUser?.id
                val canModify = playlist?.isEditableBy(currentUserId, currentUser?.displayName) == true
                val isOwn = !currentUserId.isNullOrBlank() &&
                    playlist?.ownerId?.equals(currentUserId, ignoreCase = true) == true
                val isInLib = inLibraryResult.getOrDefault(isOwn)

                val accumulated = firstTracks.toMutableList()
                val tracksError = tracksResult.exceptionOrNull()
                val isRestricted = accumulated.isEmpty() && (
                    tracksError is PlaylistRestrictedException ||
                        (tracksError is HttpException && (tracksError.code() == 403 || tracksError.code() == 404))
                    )
                val resolvedTitle = playlist?.name?.ifBlank { route.initialName } ?: route.initialName.ifBlank { "Playlist" }
                val resolvedDescription = playlist?.description.sanitizePlaylistDescription()
                val resolvedCover = playlist?.imageUrl ?: route.initialCoverUrl ?: accumulated.firstOrNull()?.imageUrl
                val resolvedContextUri = playlist?.uri ?: "spotify:playlist:${route.playlistId}"
                val resolvedPlaylistMeta = playlist ?: Playlist(
                    id = route.playlistId,
                    uri = resolvedContextUri,
                    name = resolvedTitle,
                    description = resolvedDescription.ifEmpty { null },
                    imageUrl = resolvedCover,
                    ownerName = null,
                    trackCount = 0,
                )
                val nextLoadState = when {
                    isRestricted -> PlaylistLoadState.Restricted(resolvedPlaylistMeta)
                    tracksError != null && accumulated.isEmpty() -> PlaylistLoadState.Error(
                        message = currentAppStrings.errorText(tracksError, currentAppStrings.playlistActionTexts.playlistLoadFailed),
                        isPermissionError = tracksError is HttpException && tracksError.code() == 401,
                    )
                    else -> PlaylistLoadState.Loaded
                }

                var expectedTotal = maxOf(firstPage?.total ?: 0, playlist?.trackCount ?: 0, accumulated.size)
                var loadedRaw = firstPage?.rawPageSize ?: accumulated.size
                var nextOffset: Int? = firstPage?.nextOffset ?: if (firstPage != null && loadedRaw > 0 && loadedRaw < expectedTotal) {
                    loadedRaw
                } else {
                    null
                }
                val hasMoreInitially = nextOffset != null && accumulated.size < MAX_PAGINATED_TRACKS
                var hasFallbackPage = firstPage?.fallbackReason != null

                // Seite 1 (erste 100 Songs) sofort anzeigen, damit die Playlist ohne Wartezeit öffnet
                _uiState.update { current ->
                    val immutable = accumulated.toList()
                    val clearLocalPreview = resolvedCover != null && resolvedCover != current.coverUrl
                    current.copy(
                        isLoading = false,
                        isLoadingMoreTracks = hasMoreInitially,
                        isRefreshing = false,
                        loadState = nextLoadState,
                        title = resolvedTitle,
                        description = resolvedDescription,
                        subtitle = resolvedDescription.ifEmpty { null },
                        coverUrl = resolvedCover,
                        localCoverPreviewUri = if (clearLocalPreview) null else current.localCoverPreviewUri,
                        contextUri = resolvedContextUri,
                        originalTracks = immutable,
                        tracks = sortTracks(immutable, current.sortOption),
                        totalTrackCount = expectedTotal,
                        canModifyPlaylist = canModify,
                        isCollaborative = playlist?.collaborative == true,
                        isOwnPlaylist = isOwn,
                        isInLibrary = isInLib,
                        ownerId = playlist?.ownerId,
                        ownerName = playlist?.ownerName,
                        snapshotId = playlist?.snapshotId,
                        errorMessage = if (isRestricted) {
                            null
                        } else {
                            tracksError?.takeIf { immutable.isEmpty() }
                                ?.let { currentAppStrings.errorText(it, currentAppStrings.playlistActionTexts.playlistLoadFailed) }
                        },
                        isContentConfirmed = false,
                    )
                }

                // Like-Status der ersten Seite direkt parallel ermitteln
                val firstPageIds = accumulated.map { it.id }.distinct()
                val initialLikedJob = if (firstPageIds.isNotEmpty()) {
                    viewModelScope.launch {
                        fetchAndMergeLikedIds(firstPageIds)
                    }
                } else null

                // Alle weiteren Seiten (offset = 100, 200, 300, …) automatisch im Hintergrund nachladen
                val visitedOffsets = HashSet<Int>().apply { add(0) }
                try {
                    while (nextOffset != null && accumulated.size < MAX_PAGINATED_TRACKS && !QuotaManager.isQuotaExceeded) {
                        val currentOffset = nextOffset
                        if (!visitedOffsets.add(currentOffset)) break
                        val nextPage = fetchPlaylistPageWithRetry(
                            playlistId = route.playlistId,
                            offset = currentOffset,
                            limit = 100,
                            forceRefresh = forceRefresh,
                        ) ?: break
                        hasFallbackPage = hasFallbackPage || nextPage.fallbackReason != null
                        // Schutz gegen Endlosschleifen bei leeren Seiten
                        if (nextPage.rawPageSize <= 0 && nextPage.items.isEmpty()) break
                        if (nextPage.items.isNotEmpty()) {
                            accumulated.addAll(nextPage.items)
                        }
                        loadedRaw = currentOffset + nextPage.rawPageSize
                        expectedTotal = maxOf(expectedTotal, nextPage.total, accumulated.size)
                        nextOffset = nextPage.nextOffset ?: if (nextPage.rawPageSize > 0 && loadedRaw < expectedTotal) {
                            loadedRaw
                        } else {
                            null
                        }
                        val snapshot = accumulated.toList()
                        val total = expectedTotal
                        val hasMore = nextOffset != null && snapshot.size < MAX_PAGINATED_TRACKS
                        publishLoadedTracks(snapshot) { current ->
                            current.copy(
                                totalTrackCount = total,
                                isLoadingMoreTracks = hasMore,
                            )
                        }
                        val newIds = nextPage.items.map { it.id }.distinct()
                        if (newIds.isNotEmpty()) {
                            fetchAndMergeLikedIds(newIds)
                        }
                    }
                } finally {
                    _uiState.update { current ->
                        current.copy(
                            isLoadingMoreTracks = false,
                            totalTrackCount = maxOf(current.originalTracks.size, current.totalTrackCount.takeIf { current.originalTracks.isEmpty() } ?: current.originalTracks.size),
                        )
                    }
                }
                val loaded = playlist?.let {
                    LoadedPlaylist(
                        playlist = it,
                        tracks = accumulated.toList(),
                        receivedCount = loadedRaw,
                        reportedCount = expectedTotal,
                        hasGaps = firstPage == null || nextOffset != null || hasFallbackPage,
                        accountId = currentUserId,
                        startedAt = startedAt,
                    )
                }
                if (loaded?.isComplete == true) {
                    _uiState.update { it.copy(isContentConfirmed = true) }
                    if (canModify && !isRestoring) playlistVersionRepository?.remember(loaded)
                }
                initialLikedJob?.join()
            }
        }
    }

    private suspend fun fetchPlaylistPageWithRetry(
        playlistId: String,
        offset: Int,
        limit: Int,
        forceRefresh: Boolean,
    ): com.spotify.expressive.domain.model.Page<Track>? {
        val firstAttempt = libraryRepository.playlistTracks(
            id = playlistId,
            offset = offset,
            limit = limit,
            forceRefresh = forceRefresh,
        )
        firstAttempt.getOrNull()?.let { return it }
        val err = firstAttempt.exceptionOrNull()
        if (err is CancellationException) throw err
        if (err is PlaylistRestrictedException || (err is HttpException && err.code() in setOf(401, 403, 404))) {
            return null
        }
        delay(350L)
        val retryAttempt = libraryRepository.playlistTracks(
            id = playlistId,
            offset = offset,
            limit = limit,
            forceRefresh = forceRefresh,
        )
        if (retryAttempt.exceptionOrNull() is CancellationException) {
            throw retryAttempt.exceptionOrNull() as CancellationException
        }
        return retryAttempt.getOrNull()
    }

    private suspend fun fetchLikedPageWithRetry(
        offset: Int,
        limit: Int,
    ): com.spotify.expressive.domain.model.Page<Track>? {
        val firstAttempt = libraryRepository.likedTracks(offset = offset, limit = limit)
        firstAttempt.getOrNull()?.let { return it }
        val err = firstAttempt.exceptionOrNull()
        if (err is CancellationException) throw err
        delay(350L)
        val retryAttempt = libraryRepository.likedTracks(offset = offset, limit = limit)
        if (retryAttempt.exceptionOrNull() is CancellationException) {
            throw retryAttempt.exceptionOrNull() as CancellationException
        }
        return retryAttempt.getOrNull()
    }

    private suspend fun fetchAndMergeLikedIds(trackIds: List<String>) {
        if (trackIds.isEmpty()) return
        val likedIds = libraryRepository.isLiked(trackIds)
            .getOrDefault(emptyList())
            .zip(trackIds)
            .filter { (liked, _) -> liked }
            .map { (_, id) -> id }
            .toSet()
        if (likedIds.isNotEmpty()) {
            _uiState.update { current -> current.copy(likedTrackIds = current.likedTrackIds + likedIds) }
        }
    }

    /**
     * Entfernt einen Song per Optimistic UI sofort aus der Playlist (oder den Lieblingssongs)
     * und synchronisiert im Hintergrund mit der Spotify Web API.
     */
    fun removeTrackFromPlaylist(
        track: Track,
        onOptimisticRemoved: (removedTrack: Track, originalIndex: Int) -> Unit,
    ) {
        val current = _uiState.value
        val position = playlistPositionsOf(current.originalTracks, listOf(track)).firstOrNull()
        val originalIdx = position ?: 0
        val previousOriginal = current.originalTracks.toList()
        val nextOriginal = previousOriginal.filterIndexed { index, _ -> index != position }
        copiesAfterRemoval = nextOriginal.groupingBy { it.id }.eachCount()
        val hasOtherCopies = nextOriginal.any { it.id == track.id }
        val nextLiked = if (current.isLikedSongs) current.likedTrackIds - track.id else current.likedTrackIds

        _uiState.update { state ->
            state.copy(
                originalTracks = nextOriginal,
                tracks = sortTracks(nextOriginal, state.sortOption),
                totalTrackCount = (state.totalTrackCount - 1).coerceAtLeast(nextOriginal.size),
                likedTrackIds = nextLiked,
                isPermissionError = false,
            )
        }

        onOptimisticRemoved(track, originalIdx)

        viewModelScope.launch {
            val apiResult = when {
                current.isLikedSongs -> libraryRepository.setLiked(track.id, false)
                // Nur per URI entfernt Spotify alle Kopien des Songs, nicht bloß die ausgewählte
                hasOtherCopies -> removePositions(previousOriginal, listOf(originalIdx), current.snapshotId)
                    .map { newSnapshot -> _uiState.update { it.copy(snapshotId = newSnapshot ?: it.snapshotId) } }
                else -> libraryRepository.removeTrackFromPlaylist(
                    playlistId = route.playlistId,
                    trackUri = track.uri,
                    snapshotId = current.snapshotId,
                )
            }

            apiResult.onFailure { err ->
                reloadIfChanged(err)
                val isPerm = err is HttpException && (err.code() == 403 || err.code() == 401)
                _uiState.update { state ->
                    state.copy(
                        originalTracks = previousOriginal,
                        tracks = sortTracks(previousOriginal, state.sortOption),
                        totalTrackCount = maxOf(state.totalTrackCount + 1, previousOriginal.size),
                        likedTrackIds = if (current.isLikedSongs) state.likedTrackIds + track.id else state.likedTrackIds,
                        isPermissionError = isPerm,
                        errorMessage = if (isPerm) {
                            currentAppStrings.playlistActionTexts.removePermissionMissing
                        } else {
                            currentAppStrings.playlistActionTexts.songNotRemoved.fill("error" to currentAppStrings.errorReason(err))
                        },
                    )
                }
            }
        }
    }

    /** Wie oft jeder Song nach dem letzten Entfernen noch in der Playlist steht, für [entriesToRestore]. */
    private var copiesAfterRemoval: Map<String, Int> = emptyMap()

    /** Entfernt genau diese Positionen; weitere Kopien derselben Songs bleiben stehen. */
    private suspend fun removePositions(
        tracks: List<Track>,
        positions: List<Int>,
        snapshotId: String?,
    ): Result<String?> = libraryRepository.removeDuplicateTrackPositions(
        playlistId = route.playlistId,
        occurrences = positions.map { index ->
            DuplicateTrackOccurrence(
                index = index,
                track = tracks[index],
                firstOccurrenceIndex = tracks.indexOfFirst { it.id == tracks[index].id },
                reason = DuplicateReason.EXACT_URI,
            )
        },
        snapshotId = snapshotId,
    )

    /**
     * Stellt einen zuvor entfernten Song an seiner ursprünglichen Position wieder her ("Rückgängig").
     */
    suspend fun undoRemoveTrack(track: Track, originalIndex: Int, onError: (String) -> Unit) =
        undoRemoveTracks(listOf(originalIndex to track), onError)

    /** Solange „Rückgängig“ Songs einzeln zurückholt, ist jeder geladene Inhalt nur ein Zwischenstand. */
    private var isRestoring = false

    /** In Spotify steht jetzt genau das, was die Sortierung zeigte: Beim Zurückstellen auf die Standard-Reihenfolge springt nichts. */
    private fun showSavedOrder(arrangement: PlaylistArrangement) {
        val tracks = arrangement.entries.mapNotNull { it.track }
        _uiState.update {
            it.copy(
                originalTracks = tracks,
                tracks = tracks,
                totalTrackCount = tracks.size,
                sortOption = PlaylistSortOption.DEFAULT,
                snapshotId = arrangement.snapshotId ?: it.snapshotId,
                isContentConfirmed = true,
            )
        }
    }

    /** Die Liste passt nicht mehr zu Spotify: neu laden, sonst scheitert jeder weitere Versuch genauso. */
    private fun reloadIfChanged(error: Throwable) {
        if (error is PlaylistChangedException) load(forceRefresh = true, showLoadingIndicator = false)
    }

    /** Ordnet [tracks] so, wie die Seite sie mit der gewählten Sortierung zeigt, und nennt die bisherigen Plätze. */
    fun displayOrderOf(tracks: List<Track>): List<Int> = PlaylistTrackSorter.sortedIndices(
        tracks = tracks,
        option = _uiState.value.sortOption,
        isLikedSongs = route.isLikedSongs,
        mostPlayedIndex = ::currentMostPlayedIndex,
    )

    private fun sortTracks(tracks: List<Track>, option: PlaylistSortOption): List<Track> =
        PlaylistTrackSorter.sort(
            tracks = tracks,
            option = option,
            isLikedSongs = route.isLikedSongs,
            mostPlayedIndex = ::currentMostPlayedIndex,
        )

    /** Sortiert eine nachgeladene Seite abseits des Main-Threads, damit Scrollen währenddessen flüssig bleibt. */
    private suspend fun publishLoadedTracks(
        tracks: List<Track>,
        transform: (PlaylistDetailUiState) -> PlaylistDetailUiState,
    ) {
        val option = _uiState.value.sortOption
        val sorted = withContext(Dispatchers.Default) { sortTracks(tracks, option) }
        _uiState.update { current ->
            transform(current).copy(
                originalTracks = tracks,
                tracks = if (current.sortOption == option) sorted else sortTracks(tracks, current.sortOption),
            )
        }
    }

    fun togglePlaylistInLibrary(onSuccess: (saved: Boolean) -> Unit) {
        if (route.isLikedSongs || _uiState.value.isLibraryToggleBusy) return
        val current = _uiState.value
        val previous = current.isInLibrary
        val target = !previous

        // Optimistic UI: Status sofort aktualisieren
        _uiState.update {
            it.copy(
                isInLibrary = target,
                isLibraryToggleBusy = true,
                isPermissionError = false,
            )
        }

        val snapshot = Playlist(
            id = route.playlistId,
            uri = current.contextUri ?: "spotify:playlist:${route.playlistId}",
            name = current.title.ifBlank { route.initialName.ifBlank { "Playlist" } },
            description = current.description.sanitizePlaylistDescription().ifEmpty { null },
            imageUrl = current.coverUrl,
            ownerName = current.ownerName,
            trackCount = current.originalTracks.size,
            ownerId = current.ownerId,
            collaborative = current.isCollaborative,
            snapshotId = current.snapshotId,
        )

        viewModelScope.launch {
            libraryRepository.setPlaylistInLibrary(
                playlistId = route.playlistId,
                saved = target,
                playlistSnapshot = snapshot,
            ).onSuccess {
                _uiState.update { it.copy(isInLibrary = target, isLibraryToggleBusy = false) }
                onSuccess(target)
            }.onFailure { err ->
                val isPerm = err is HttpException && (err.code() == 403 || err.code() == 401)
                _uiState.update {
                    it.copy(
                        isInLibrary = previous,
                        isLibraryToggleBusy = false,
                        isPermissionError = isPerm,
                        errorMessage = if (isPerm) {
                            currentAppStrings.playlistActionTexts.libraryPermissionMissing
                        } else {
                            currentAppStrings.playlistActionTexts.libraryStatusFailed.fill("error" to currentAppStrings.errorReason(err))
                        },
                    )
                }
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

    fun reorderTrack(
        fromIndex: Int,
        toIndex: Int,
        onError: (String) -> Unit,
    ) {
        val current = _uiState.value
        if (current.isLikedSongs || !current.canModifyPlaylist) return
        val previous = current.originalTracks.toList()
        if (fromIndex !in previous.indices || toIndex !in previous.indices || fromIndex == toIndex) return

        val reordered = previous.toMutableList().apply {
            val moved = removeAt(fromIndex)
            add(toIndex, moved)
        }.toList()

        _uiState.update { state ->
            state.copy(
                originalTracks = reordered,
                tracks = sortTracks(reordered, state.sortOption),
            )
        }

        viewModelScope.launch {
            libraryRepository.reorderPlaylistTrack(
                playlistId = route.playlistId,
                fromIndex = fromIndex,
                toIndex = toIndex,
                snapshotId = current.snapshotId,
            ).onSuccess { newSnap ->
                if (!newSnap.isNullOrBlank()) {
                    _uiState.update { it.copy(snapshotId = newSnap) }
                }
            }.onFailure { err ->
                _uiState.update { state ->
                    state.copy(
                        originalTracks = previous,
                        tracks = sortTracks(previous, state.sortOption),
                    )
                }
                reloadIfChanged(err)
                onError(currentAppStrings.errorText(err, currentAppStrings.playlistActionTexts.orderNotSaved))
            }
        }
    }

    fun removeDuplicateTracks(
        duplicates: List<DuplicateTrackOccurrence>,
        onDone: (Int) -> Unit,
        onError: (String) -> Unit,
    ) {
        val current = _uiState.value
        if (current.isLikedSongs || !current.canModifyPlaylist || duplicates.isEmpty()) return
        if (current.isBusyManagementAction) return

        _uiState.update {
            it.copy(
                isBusyManagementAction = true,
                managementStatusText = currentAppStrings.playlistActionTexts.removingDuplicates(duplicates.size),
            )
        }

        viewModelScope.launch {
            libraryRepository.removeDuplicateTrackPositions(
                playlistId = route.playlistId,
                occurrences = duplicates,
                snapshotId = current.snapshotId,
            ).onSuccess { newSnap ->
                val indicesToRemove = duplicates.map { it.index }.toSet()
                val nextOriginal = current.originalTracks.filterIndexed { idx, _ -> idx !in indicesToRemove }.toList()
                _uiState.update { state ->
                    state.copy(
                        isBusyManagementAction = false,
                        managementStatusText = null,
                        originalTracks = nextOriginal,
                        tracks = sortTracks(nextOriginal, state.sortOption),
                        totalTrackCount = nextOriginal.size,
                        snapshotId = newSnap ?: state.snapshotId,
                    )
                }
                onDone(duplicates.size)
            }.onFailure { err ->
                _uiState.update { it.copy(isBusyManagementAction = false, managementStatusText = null) }
                reloadIfChanged(err)
                onError(currentAppStrings.errorText(err, currentAppStrings.playlistActionTexts.duplicatesNotRemoved))
            }
        }
    }

    fun removeSelectedTracks(
        tracksToRemove: List<Track>,
        onDone: (List<Pair<Int, Track>>) -> Unit,
        onError: (String) -> Unit,
    ) {
        val current = _uiState.value
        if (!current.canModifyPlaylist || tracksToRemove.isEmpty() || current.isBusyManagementAction) return

        val previousOriginal = current.originalTracks.toList()
        val removeIds = tracksToRemove.map { it.id }.toSet()
        val removedPositions = playlistPositionsOf(previousOriginal, tracksToRemove).toSet()
        val removedEntries = removedPositions.sorted().map { it to previousOriginal[it] }
        val nextOriginal = previousOriginal.filterIndexed { index, _ -> index !in removedPositions }
        val remainingCopies = nextOriginal.groupingBy { it.id }.eachCount()
        copiesAfterRemoval = remainingCopies
        // Bleibt eine Kopie stehen, muss Spotify die genaue Position kennen; sonst genügt die URI
        val removedCompletely = removeIds.filterTo(HashSet()) { it !in remainingCopies }
        var savedTracks = previousOriginal

        _uiState.update { state ->
            state.copy(
                isBusyManagementAction = true,
                managementStatusText = currentAppStrings.playlistActionTexts.removingSongs(tracksToRemove.size),
                originalTracks = nextOriginal,
                tracks = sortTracks(nextOriginal, state.sortOption),
                totalTrackCount = nextOriginal.size,
                likedTrackIds = if (state.isLikedSongs) state.likedTrackIds - removeIds else state.likedTrackIds,
            )
        }

        viewModelScope.launch {
            val result: Result<String?> = if (current.isLikedSongs) {
                runCatching {
                    tracksToRemove.forEach { t ->
                        libraryRepository.setLiked(t.id, false).getOrThrow()
                    }
                    null
                }
            } else {
                runCatching {
                    var snapshot = current.snapshotId
                    if (removedCompletely.isNotEmpty()) {
                        snapshot = libraryRepository.removeTracksFromPlaylistBatch(
                            playlistId = route.playlistId,
                            trackUris = previousOriginal.filter { it.id in removedCompletely }.map { it.uri }.distinct(),
                            snapshotId = snapshot,
                        ).getOrThrow() ?: snapshot
                        savedTracks = previousOriginal.filterNot { it.id in removedCompletely }
                    }
                    val partial = removedEntries.map { it.second }.filter { it.id !in removedCompletely }
                    if (partial.isNotEmpty()) {
                        snapshot = removePositions(savedTracks, playlistPositionsOf(savedTracks, partial), snapshot)
                            .getOrThrow() ?: snapshot
                    }
                    snapshot
                }
            }

            result.onSuccess { newSnap ->
                _uiState.update { state ->
                    state.copy(
                        isBusyManagementAction = false,
                        managementStatusText = null,
                        snapshotId = newSnap ?: state.snapshotId,
                    )
                }
                onDone(removedEntries)
            }.onFailure { err ->
                _uiState.update { state ->
                    state.copy(
                        isBusyManagementAction = false,
                        managementStatusText = null,
                        originalTracks = savedTracks,
                        tracks = sortTracks(savedTracks, state.sortOption),
                        totalTrackCount = savedTracks.size,
                        likedTrackIds = if (state.isLikedSongs) state.likedTrackIds + removeIds else state.likedTrackIds,
                    )
                }
                reloadIfChanged(err)
                onError(currentAppStrings.errorText(err, currentAppStrings.playlistActionTexts.songsNotRemoved))
            }
        }
    }

    /**
     * Stellt mehrere per Mehrfachauswahl entfernte Songs an ihren ursprünglichen Positionen wieder her ("Rückgängig").
     * Das Angebot dazu bleibt nach dem Verlassen der Seite noch stehen; auch dann muss jeder Song zurückkommen.
     */
    suspend fun undoRemoveTracks(removedEntries: List<Pair<Int, Track>>, onError: (String) -> Unit) {
        if (removedEntries.isEmpty()) return
        val current = _uiState.value
        val toRestore = entriesToRestore(current.originalTracks, removedEntries, copiesAfterRemoval)
        if (toRestore.isEmpty()) {
            if (current.isLikedSongs) {
                val likedIds = removedEntries.map { it.second.id }
                _uiState.update { state -> state.copy(likedTrackIds = state.likedTrackIds + likedIds) }
            }
            return
        }

        val restoredOriginal = current.originalTracks.toMutableList().apply {
            for ((idx, track) in toRestore) {
                add(idx.coerceIn(0, size), track)
            }
        }.toList()
        val restoredIds = toRestore.map { it.second.id }.toSet()

        _uiState.update { state ->
            state.copy(
                originalTracks = restoredOriginal,
                tracks = sortTracks(restoredOriginal, state.sortOption),
                totalTrackCount = maxOf(state.totalTrackCount + toRestore.size, restoredOriginal.size),
                likedTrackIds = if (state.isLikedSongs) state.likedTrackIds + restoredIds else state.likedTrackIds,
            )
        }

        isRestoring = true
        val failures = try {
            withContext(NonCancellable) {
                toRestore.mapNotNull { (idx, track) ->
                    val result = if (current.isLikedSongs) {
                        libraryRepository.setLiked(track.id, true)
                    } else {
                        libraryRepository.addTrackToPlaylist(
                            playlistId = route.playlistId,
                            trackUri = track.uri,
                            track = track,
                            position = idx.coerceAtLeast(0),
                        )
                    }
                    result.exceptionOrNull()?.let { track to it }
                }
            }
        } finally {
            isRestoring = false
        }
        if (failures.isEmpty()) return

        // Was nicht zurückkam, darf auch nicht so aussehen
        _uiState.update { state ->
            val kept = state.originalTracks.filterNot { track -> failures.any { it.first === track } }
            val failedIds = failures.map { it.first.id }.toSet()
            state.copy(
                originalTracks = kept,
                tracks = sortTracks(kept, state.sortOption),
                totalTrackCount = (state.totalTrackCount - (state.originalTracks.size - kept.size)).coerceAtLeast(kept.size),
                likedTrackIds = if (state.isLikedSongs) state.likedTrackIds - failedIds else state.likedTrackIds,
            )
        }
        onError(currentAppStrings.errorText(failures.first().second, currentAppStrings.playlistActionTexts.songsNotAdded))
    }

    fun duplicateCurrentPlaylist(
        onCreated: (Playlist) -> Unit,
        onError: (String) -> Unit,
    ) {
        val current = _uiState.value
        if (current.isLikedSongs || current.isBusyManagementAction) return
        _uiState.update {
            it.copy(
                isBusyManagementAction = true,
                managementStatusText = currentAppStrings.playlistActionTexts.creatingCopy,
            )
        }
        viewModelScope.launch {
            libraryRepository.duplicatePlaylist(
                sourceName = current.title,
                sourceDescription = current.description,
                tracks = current.originalTracks,
            ).onSuccess { created ->
                _uiState.update { it.copy(isBusyManagementAction = false, managementStatusText = null) }
                onCreated(created)
            }.onFailure { err ->
                _uiState.update { it.copy(isBusyManagementAction = false, managementStatusText = null) }
                onError(currentAppStrings.errorText(err, currentAppStrings.playlistActionTexts.notDuplicated))
            }
        }
    }

    fun mergeWithPlaylist(
        otherPlaylist: Playlist,
        createNewMerged: Boolean,
        newName: String,
        onDone: (created: Playlist?, addedCount: Int) -> Unit,
        onError: (String) -> Unit,
    ) {
        val current = _uiState.value
        if (current.isBusyManagementAction) return
        _uiState.update {
            it.copy(
                isBusyManagementAction = true,
                managementStatusText = if (createNewMerged) currentAppStrings.playlistActionTexts.mergingIntoNew else currentAppStrings.playlistActionTexts.addingMissing,
            )
        }
        viewModelScope.launch {
            libraryRepository.mergePlaylists(
                targetPlaylistId = if (createNewMerged) null else route.playlistId,
                newPlaylistName = if (createNewMerged) newName.ifBlank { "${current.title} + ${otherPlaylist.name}" } else null,
                baseTracks = current.originalTracks,
                otherPlaylistId = otherPlaylist.id,
            ).onSuccess { created ->
                _uiState.update { it.copy(isBusyManagementAction = false, managementStatusText = null) }
                if (created == null) {
                    load(forceRefresh = true, showLoadingIndicator = false)
                }
                onDone(created, otherPlaylist.trackCount)
            }.onFailure { err ->
                _uiState.update { it.copy(isBusyManagementAction = false, managementStatusText = null) }
                onError(currentAppStrings.errorText(err, currentAppStrings.playlistActionTexts.notMerged))
            }
        }
    }

    companion object {
        private const val LIKED_SONGS_SORT_KEY = "__liked_songs__"
        private const val MAX_PAGINATED_TRACKS = 10_000

        fun factory(
            route: PlaylistDetailRoute,
            libraryRepository: LibraryRepository,
            settingsRepository: SettingsRepository,
            listeningHistoryRepository: ListeningHistoryRepository? = null,
            playlistVersionRepository: PlaylistVersionRepository? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                PlaylistDetailViewModel(
                    route = route,
                    libraryRepository = libraryRepository,
                    settingsRepository = settingsRepository,
                    listeningHistoryRepository = listeningHistoryRepository,
                    playlistVersionRepository = playlistVersionRepository,
                ) as T
        }
    }
}
