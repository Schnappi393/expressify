package com.spotify.expressive.ui.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.data.history.ListeningHistoryRepository
import com.spotify.expressive.data.settings.LibraryFolder
import com.spotify.expressive.data.settings.LibrarySectionType
import com.spotify.expressive.data.settings.LibraryViewMode
import com.spotify.expressive.data.settings.SettingsRepository
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistActionTexts
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException

enum class LibraryFilterTab {
    ALL,
    MUSIC,
    PODCASTS,
}

enum class LibraryPlaylistSortOption {
    RECENTLY_PLAYED,
    MOST_PLAYED,
    DEFAULT,
    NAME_ASC,
    NAME_DESC,
    TRACK_COUNT_DESC,
    OWNER_ASC,
}

@Immutable
data class LibraryUiState(
    val selectedTab: LibraryFilterTab = LibraryFilterTab.ALL,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val likedSongsPreview: List<Track> = emptyList(),
    val likedSongsTotal: Int = 0,
    val followedProfiles: List<FollowedProfile> = emptyList(),
    val originalPlaylists: List<Playlist> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val savedAlbums: List<Album> = emptyList(),
    val followedShows: List<PodcastShow> = emptyList(),
    val savedEpisodes: List<PodcastEpisode> = emptyList(),
    val savedEpisodesTotal: Int = 0,
    val sortOption: LibraryPlaylistSortOption = LibraryPlaylistSortOption.DEFAULT,
    val sectionOrder: List<LibrarySectionType> = LibrarySectionType.entries,
    val viewMode: LibraryViewMode = LibraryViewMode.LIST,
    val pinnedPlaylistIds: List<String> = emptyList(),
    val folders: List<LibraryFolder> = emptyList(),
    val activeFolderId: String? = null,
    val searchQuery: String = "",
    val isCreatingPlaylist: Boolean = false,
    val createPlaylistError: String? = null,
    val isCreatePermissionError: Boolean = false,
    val errorMessage: String? = null,
)

class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val listeningHistoryRepository: ListeningHistoryRepository? = null,
) : ViewModel() {

    private val initialSort: LibraryPlaylistSortOption = runCatching {
        LibraryPlaylistSortOption.valueOf(settingsRepository.libraryPlaylistSortOption.value)
    }.getOrDefault(LibraryPlaylistSortOption.DEFAULT)

    private val _uiState = MutableStateFlow(
        LibraryUiState(
            sortOption = initialSort,
            sectionOrder = settingsRepository.librarySectionOrder.value,
            viewMode = settingsRepository.libraryViewMode.value,
            pinnedPlaylistIds = settingsRepository.pinnedPlaylistIds.value,
            folders = settingsRepository.libraryFolders.value,
        ),
    )
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    @Volatile
    private var lastPlayedMap: Map<String, Long> = settingsRepository.playlistLastPlayedTimestamps.value

    @Volatile
    private var playCountsMap: Map<String, Long> = settingsRepository.playlistPlayCounts.value

    init {
        refresh(isUserRefresh = false)

        // Gespeicherte Bibliotheks-Reihenfolge dauerhaft synchron halten
        viewModelScope.launch {
            settingsRepository.librarySectionOrder.collect { order ->
                _uiState.update { it.copy(sectionOrder = order) }
            }
        }

        // Ansicht (Liste / Raster), angeheftete Playlists & lokale Ordner synchron halten
        viewModelScope.launch {
            settingsRepository.libraryViewMode.collect { mode ->
                _uiState.update { it.copy(viewMode = mode) }
            }
        }
        viewModelScope.launch {
            settingsRepository.pinnedPlaylistIds.collect { pinned ->
                _uiState.update { current ->
                    current.copy(
                        pinnedPlaylistIds = pinned,
                        playlists = sortPlaylists(current.originalPlaylists, current.sortOption, lastPlayedMap),
                    )
                }
            }
        }
        viewModelScope.launch {
            settingsRepository.libraryFolders.collect { folders ->
                _uiState.update { current ->
                    val validActiveFolderId = current.activeFolderId?.takeIf { id -> folders.any { it.id == id } }
                    current.copy(folders = folders, activeFolderId = validActiveFolderId)
                }
            }
        }

        // Gespeicherte Playlist-Sortierung aus DataStore nachziehen
        viewModelScope.launch {
            settingsRepository.libraryPlaylistSortOption.collect { savedName ->
                val option = runCatching { LibraryPlaylistSortOption.valueOf(savedName) }.getOrNull() ?: return@collect
                if (_uiState.value.sortOption != option) {
                    _uiState.update { current ->
                        current.copy(
                            sortOption = option,
                            playlists = sortPlaylists(current.originalPlaylists, option, lastPlayedMap),
                        )
                    }
                }
            }
        }

        // Lokale + Server-Zeitstempel für "Zuletzt gehört" / "Meist gehört" live beobachten
        viewModelScope.launch {
            settingsRepository.playlistLastPlayedTimestamps.collect { map ->
                lastPlayedMap = map
                val activeSort = _uiState.value.sortOption
                if (activeSort == LibraryPlaylistSortOption.RECENTLY_PLAYED ||
                    activeSort == LibraryPlaylistSortOption.MOST_PLAYED
                ) {
                    _uiState.update { current ->
                        current.copy(
                            playlists = sortPlaylists(current.originalPlaylists, current.sortOption, map, playCountsMap),
                        )
                    }
                }
            }
        }

        // Wiedergabezähler für "Meist gehört" live beobachten
        viewModelScope.launch {
            settingsRepository.playlistPlayCounts.collect { counts ->
                playCountsMap = counts
                if (_uiState.value.sortOption == LibraryPlaylistSortOption.MOST_PLAYED) {
                    _uiState.update { current ->
                        current.copy(
                            playlists = sortPlaylists(current.originalPlaylists, current.sortOption, lastPlayedMap, counts),
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            libraryRepository.likedChanges.collect {
                refreshLikedCount()
            }
        }
        viewModelScope.launch {
            libraryRepository.followChanges.collect {
                refreshFollows()
            }
        }
        viewModelScope.launch {
            libraryRepository.savedAlbums.collect { albums ->
                _uiState.update { it.copy(savedAlbums = albums) }
            }
        }
        viewModelScope.launch {
            libraryRepository.showFollowChanges.collect {
                refreshShows()
            }
        }
        viewModelScope.launch {
            libraryRepository.episodeSavedChanges.collect {
                refreshSavedEpisodes()
            }
        }
        viewModelScope.launch {
            libraryRepository.playlistChanges.collect {
                refreshPlaylistsOnly()
            }
        }
        viewModelScope.launch {
            libraryRepository.playlistMetadataUpdates.collect { updated ->
                _uiState.update { current ->
                    val exists = current.originalPlaylists.any { it.id == updated.id }
                    val nextOriginal = if (exists) {
                        current.originalPlaylists.map { existing ->
                            if (existing.id == updated.id) {
                                updated.copy(
                                    imageUrl = updated.imageUrl ?: existing.imageUrl,
                                    trackCount = maxOf(updated.trackCount, existing.trackCount.takeIf { updated.trackCount == 0 } ?: 0),
                                )
                            } else {
                                existing
                            }
                        }
                    } else {
                        listOf(updated) + current.originalPlaylists
                    }
                    current.copy(
                        originalPlaylists = nextOriginal,
                        playlists = sortPlaylists(nextOriginal, current.sortOption, lastPlayedMap),
                    )
                }
            }
        }
    }

    fun setSelectedTab(tab: LibraryFilterTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        if (tab == LibraryFilterTab.PODCASTS && _uiState.value.followedShows.isEmpty()) {
            refreshShows()
            refreshSavedEpisodes()
        }
    }

    fun moveSection(fromIndex: Int, toIndex: Int) {
        val current = _uiState.value.sectionOrder.toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val item = current.removeAt(fromIndex)
        current.add(toIndex, item)
        val updated = current.toList()
        _uiState.update { it.copy(sectionOrder = updated) }
        settingsRepository.setLibrarySectionOrder(updated)
    }

    fun resetSectionOrder() {
        val defaults = LibrarySectionType.entries
        _uiState.update { it.copy(sectionOrder = defaults) }
        settingsRepository.setLibrarySectionOrder(defaults)
    }

    fun recordPlaylistPlayed(playlistId: String) {
        settingsRepository.recordPlaylistPlayed(playlistId)
    }

    fun clearCreatePlaylistError() {
        _uiState.update { it.copy(createPlaylistError = null, isCreatePermissionError = false) }
    }

    fun createPlaylist(
        name: String,
        description: String,
        isPublic: Boolean,
        onCreated: (Playlist) -> Unit,
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || _uiState.value.isCreatingPlaylist) return
        _uiState.update {
            it.copy(
                isCreatingPlaylist = true,
                createPlaylistError = null,
                isCreatePermissionError = false,
            )
        }
        viewModelScope.launch {
            libraryRepository.createPlaylist(
                name = cleanName,
                description = description,
                isPublic = isPublic,
            ).onSuccess { created ->
                _uiState.update { current ->
                    val nextOriginal = listOf(created) + current.originalPlaylists.filterNot { it.id == created.id }
                    current.copy(
                        isCreatingPlaylist = false,
                        createPlaylistError = null,
                        isCreatePermissionError = false,
                        originalPlaylists = nextOriginal,
                        playlists = sortPlaylists(nextOriginal, current.sortOption, lastPlayedMap),
                    )
                }
                onCreated(created)
            }.onFailure { err ->
                val isPerm = err is HttpException && (err.code() == 401 || err.code() == 403)
                _uiState.update {
                    it.copy(
                        isCreatingPlaylist = false,
                        isCreatePermissionError = isPerm,
                        createPlaylistError = if (isPerm) {
                            currentAppStrings.playlistActionTexts.libraryCreatePermissionMissing.fill("code" to err.code())
                        } else {
                            currentAppStrings.errorText(err, currentAppStrings.playlistActionTexts.notCreated)
                        },
                    )
                }
            }
        }
    }

    private fun refreshPlaylistsOnly() {
        viewModelScope.launch {
            loadAllLibraryPlaylists()
        }
    }

    private suspend fun loadAllLibraryPlaylists() {
        val firstPage = libraryRepository.playlists(offset = 0, limit = 50).getOrElse { error ->
            _uiState.update {
                if (it.originalPlaylists.isNotEmpty()) {
                    it
                } else {
                    it.copy(errorMessage = currentAppStrings.errorText(error, currentAppStrings.browseTexts.homeLoadFailed))
                }
            }
            return
        }
        val accumulated = firstPage.items.toMutableList()
        _uiState.update { current ->
            val snapshot = accumulated.toList()
            current.copy(
                isLoading = false,
                originalPlaylists = snapshot,
                playlists = sortPlaylists(snapshot, current.sortOption, lastPlayedMap),
            )
        }
        val visitedOffsets = HashSet<Int>().apply { add(0) }
        var nextOff = firstPage.nextOffset
        while (nextOff != null && accumulated.size < 500) {
            if (!visitedOffsets.add(nextOff)) break
            val nextPage = libraryRepository.playlists(offset = nextOff, limit = 50).getOrNull() ?: break
            if (nextPage.rawPageSize <= 0 || nextPage.items.isEmpty()) break
            accumulated.addAll(nextPage.items)
            val snapshot = accumulated.distinctBy { it.id }.toList()
            _uiState.update { current ->
                current.copy(
                    originalPlaylists = snapshot,
                    playlists = sortPlaylists(snapshot, current.sortOption, lastPlayedMap),
                )
            }
            nextOff = nextPage.nextOffset
        }
    }

    private fun refreshFollows() {
        viewModelScope.launch {
            libraryRepository.followedProfiles()
                .onSuccess { follows ->
                    if (follows.isNotEmpty()) {
                        _uiState.update { it.copy(followedProfiles = follows) }
                    }
                }
        }
    }

    private fun refreshShows() {
        viewModelScope.launch {
            libraryRepository.savedShows(limit = 50)
                .onSuccess { page ->
                    if (page.items.isNotEmpty()) {
                        _uiState.update { it.copy(followedShows = page.items) }
                    }
                }
        }
    }

    private fun refreshSavedEpisodes() {
        viewModelScope.launch {
            libraryRepository.savedEpisodes(limit = 50)
                .onSuccess { page ->
                    val cleanItems = page.items.filter { it.name.isNotBlank() && it.id.isNotBlank() }
                    _uiState.update {
                        it.copy(
                            savedEpisodes = cleanItems,
                            savedEpisodesTotal = if (cleanItems.isEmpty()) 0 else page.total,
                        )
                    }
                }
        }
    }

    fun setSortOption(option: LibraryPlaylistSortOption) {
        settingsRepository.setLibraryPlaylistSortOption(option.name)
        _uiState.update { current ->
            current.copy(
                sortOption = option,
                playlists = sortPlaylists(current.originalPlaylists, option, lastPlayedMap),
            )
        }
    }

    fun toggleViewMode() {
        val next = if (_uiState.value.viewMode == LibraryViewMode.LIST) LibraryViewMode.GRID else LibraryViewMode.LIST
        _uiState.update { it.copy(viewMode = next) }
        settingsRepository.setLibraryViewMode(next)
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun togglePinPlaylist(playlistId: String) {
        settingsRepository.togglePinnedPlaylist(playlistId)
    }

    fun openFolder(folderId: String?) {
        _uiState.update { it.copy(activeFolderId = folderId) }
    }

    fun createFolder(name: String, initialPlaylistIds: List<String> = emptyList()) {
        settingsRepository.createLibraryFolder(name, initialPlaylistIds)
    }

    fun renameFolder(folderId: String, newName: String) {
        settingsRepository.renameLibraryFolder(folderId, newName)
    }

    fun deleteFolder(folderId: String) {
        if (_uiState.value.activeFolderId == folderId) {
            _uiState.update { it.copy(activeFolderId = null) }
        }
        settingsRepository.deleteLibraryFolder(folderId)
    }

    fun assignPlaylistToFolder(playlistId: String, folderId: String?) {
        settingsRepository.assignPlaylistToFolder(playlistId, folderId)
    }

    fun togglePlaylistInFolder(folderId: String, playlistId: String) {
        settingsRepository.togglePlaylistInFolder(folderId, playlistId)
    }

    fun refresh(isUserRefresh: Boolean = true) {
        viewModelScope.launch {
            val hasData = _uiState.value.playlists.isNotEmpty() || _uiState.value.likedSongsPreview.isNotEmpty()
            _uiState.update {
                it.copy(
                    isLoading = !hasData,
                    isRefreshing = isUserRefresh,
                    errorMessage = null,
                )
            }

            val jobs = listOf(
                // 1. Playlists (inkl. vollständiger Paginierung bei >50 Playlists)
                async {
                    loadAllLibraryPlaylists()
                },
                // 2. Lieblingssongs
                async {
                    val likedResult = libraryRepository.likedTracks(offset = 0, limit = 50)
                    likedResult.getOrNull()?.let { page ->
                        if (page.items.isNotEmpty()) {
                            _uiState.update { current ->
                                current.copy(
                                    isLoading = false,
                                    likedSongsPreview = page.items,
                                    likedSongsTotal = page.total,
                                )
                            }
                        }
                    }
                },
                // 3. Gefolgte Profile & Künstler
                async {
                    val followsResult = libraryRepository.followedProfiles()
                    followsResult.getOrNull()?.takeIf { it.isNotEmpty() }?.let { follows ->
                        _uiState.update { it.copy(followedProfiles = follows) }
                    }
                },
                // 4. Podcasts / Shows
                async {
                    val showsResult = libraryRepository.savedShows(offset = 0, limit = 50)
                    showsResult.getOrNull()?.items?.takeIf { it.isNotEmpty() }?.let { shows ->
                        _uiState.update { it.copy(followedShows = shows) }
                    }
                },
                // 5. Gespeicherte Episoden
                async {
                    val episodesResult = libraryRepository.savedEpisodes(offset = 0, limit = 50)
                    episodesResult.getOrNull()?.let { page ->
                        val clean = page.items.filter { it.name.isNotBlank() && it.id.isNotBlank() }
                        _uiState.update {
                            it.copy(
                                savedEpisodes = clean,
                                savedEpisodesTotal = if (clean.isEmpty()) 0 else page.total,
                            )
                        }
                    }
                },
                // 6. Gespeicherte Alben (kommen über savedAlbums an)
                async {
                    libraryRepository.refreshSavedAlbums(force = isUserRefresh)
                },
                // 7. Recently Played context.uri-Abgleich für "Zuletzt gehört" & "Meist gehört"
                async {
                    val recentEntries = libraryRepository.recentlyPlayedEntries(limit = 50).getOrDefault(emptyList())
                    listeningHistoryRepository?.mergeSpotifyRecentPlays(recentEntries)
                    val recentPlaylistPlays = mutableListOf<Pair<String, Long>>()
                    recentEntries.forEach { entry ->
                        val uri = entry.contextUri ?: return@forEach
                        if (uri.startsWith("spotify:playlist:")) {
                            val playlistId = uri.substringAfter("spotify:playlist:").substringBefore(':').trim()
                            if (playlistId.isNotBlank()) {
                                val ts = parseIsoTimestampMs(entry.playedAtIso)
                                if (ts > 0L) {
                                    recentPlaylistPlays.add(playlistId to ts)
                                }
                            }
                        }
                    }
                    if (recentPlaylistPlays.isNotEmpty()) {
                        settingsRepository.mergePlaylistRecentPlays(recentPlaylistPlays)
                    }
                },
            )

            jobs.awaitAll()
            _uiState.update { it.copy(isLoading = false, isRefreshing = false) }
        }
    }

    private fun parseIsoTimestampMs(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
        )
        for (pattern in patterns) {
            runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                sdf.parse(iso)?.time
            }.getOrNull()?.let { return it }
        }
        return 0L
    }

    private fun sortPlaylists(
        playlists: List<Playlist>,
        option: LibraryPlaylistSortOption,
        lastPlayedTimestamps: Map<String, Long>,
        playCounts: Map<String, Long> = playCountsMap,
    ): List<Playlist> = LibraryOrganizationHelper.sortPlaylists(
        playlists = playlists,
        option = option,
        lastPlayedTimestamps = lastPlayedTimestamps,
        playCounts = playCounts,
    )

    private fun refreshLikedCount() {
        viewModelScope.launch {
            libraryRepository.likedTracks(offset = 0, limit = 50)
                .onSuccess { page ->
                    if (page.items.isNotEmpty() || page.total == 0) {
                        _uiState.update {
                            it.copy(
                                likedSongsPreview = page.items,
                                likedSongsTotal = page.total,
                            )
                        }
                    }
                }
        }
    }

    fun toggleSaveEpisode(episode: PodcastEpisode) {
        val next = !episode.isSaved
        _uiState.update { current ->
            current.copy(
                savedEpisodes = current.savedEpisodes.map {
                    if (it.id == episode.id) it.copy(isSaved = next) else it
                }
            )
        }
        viewModelScope.launch {
            libraryRepository.setEpisodeSaved(episode.id, next).onFailure {
                _uiState.update { current ->
                    current.copy(
                        savedEpisodes = current.savedEpisodes.map {
                            if (it.id == episode.id) it.copy(isSaved = !next) else it
                        }
                    )
                }
            }
        }
    }

    companion object {
        fun factory(
            libraryRepository: LibraryRepository,
            settingsRepository: SettingsRepository,
            listeningHistoryRepository: ListeningHistoryRepository? = null,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    LibraryViewModel(
                        libraryRepository = libraryRepository,
                        settingsRepository = settingsRepository,
                        listeningHistoryRepository = listeningHistoryRepository,
                    ) as T
            }
    }
}
