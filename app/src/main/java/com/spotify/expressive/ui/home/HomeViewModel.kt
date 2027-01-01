package com.spotify.expressive.ui.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.data.mixes.SmartMix
import com.spotify.expressive.data.mixes.SmartMixGenerator
import com.spotify.expressive.data.settings.HomeSectionType
import com.spotify.expressive.data.settings.LocalPodcastProgress
import com.spotify.expressive.data.settings.SettingsRepository
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.UserProfile
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.NewReleasesRepository
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class HomeFilterTab {
    ALL,
    MUSIC,
    PODCASTS,
}

@Immutable
data class HomeUiState(
    val selectedTab: HomeFilterTab = HomeFilterTab.ALL,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val user: UserProfile? = null,
    val recentlyPlayed: List<Track> = emptyList(),
    val inProgressPodcasts: List<PodcastEpisode> = emptyList(),
    /** Aus „Weiterhören“ entfernte Folgen (URI oder ID). */
    val dismissedEpisodes: Set<String> = emptySet(),
    val topTracks: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val likedTrackIds: Set<String> = emptySet(),
    val resumeEpisodes: List<PodcastEpisode> = emptyList(),
    val newEpisodes: List<PodcastEpisode> = emptyList(),
    val followedShows: List<PodcastShow> = emptyList(),
    val suggestedShows: List<PodcastShow> = emptyList(),
    val savedEpisodeIds: Set<String> = emptySet(),
    val smartMixes: List<SmartMix> = emptyList(),
    val isSavingSmartMix: Boolean = false,
    val sectionOrder: List<HomeSectionType> = HomeSectionType.entries,
    val newReleases: List<Album> = emptyList(),
    val playlistLastPlayedTimestamps: Map<String, Long> = emptyMap(),
    val errorMessage: String? = null,
)

class HomeViewModel(
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository? = null,
    private val newReleasesRepository: NewReleasesRepository? = null,
) : ViewModel() {

    private val curatedFallbackShows = listOf(
        PodcastShow(
            id = "7B4g7drJkIijsp5g77Yj8D",
            uri = "spotify:show:7B4g7drJkIijsp5g77Yj8D",
            name = "Gemischtes Hack",
            publisher = "Felix Lobrecht & Tommi Schmitt",
            description = "Der erfolgreichste Podcast Europas von Felix Lobrecht und Tommi Schmitt.",
            htmlDescription = null,
            imageUrl = "https://i.scdn.co/image/ab6765630000ba8a74ec44eb8efd824dd1eeae52",
            totalEpisodes = 250,
        ),
        PodcastShow(
            id = "1OLcQdw2PFDPFgPZZ3HQrh",
            uri = "spotify:show:1OLcQdw2PFDPFgPZZ3HQrh",
            name = "Fest & Flauschig",
            publisher = "Jan Böhmermann & Olli Schulz",
            description = "Der wöchentliche Podcast mit Jan Böhmermann und Olli Schulz.",
            htmlDescription = null,
            imageUrl = "https://i.scdn.co/image/ab6765630000ba8a75e3c150c2ceecb819f0ffbe",
            totalEpisodes = 600,
        ),
        PodcastShow(
            id = "3mNlqX2ZpGgJ48e367h6b5",
            uri = "spotify:show:3mNlqX2ZpGgJ48e367h6b5",
            name = "ZEIT Verbrechen",
            publisher = "ZEIT ONLINE",
            description = "Wo das Verbrechen zu Hause ist. Sabine Rückert und Andreas Sentker über Kriminalfälle.",
            htmlDescription = null,
            imageUrl = "https://i.scdn.co/image/ab6765630000ba8a45e99039dd3f124614ff7d63",
            totalEpisodes = 190,
        ),
        PodcastShow(
            id = "4sL1lS9t868bOQ0V1lGgH7",
            uri = "spotify:show:4sL1lS9t868bOQ0V1lGgH7",
            name = "Hobbylos",
            publisher = "Rezo & Julien Bam",
            description = "Der Podcast von Rezo und Julien Bam.",
            htmlDescription = null,
            imageUrl = "https://i.scdn.co/image/ab6765630000ba8af159cb02bc505f1dfcfca86b",
            totalEpisodes = 180,
        ),
        PodcastShow(
            id = "2Y0j3Bf4s4h6sJ3w8x3k9c",
            uri = "spotify:show:2Y0j3Bf4s4h6sJ3w8x3k9c",
            name = "Lanz & Precht",
            publisher = "ZDF",
            description = "Richard David Precht und Markus Lanz sprechen über gesellschaftliche Themen.",
            htmlDescription = null,
            imageUrl = "https://i.scdn.co/image/ab6765630000ba8ab0e6e22649a29633e680a6b5",
            totalEpisodes = 150,
        ),
    )

    private val _uiState = MutableStateFlow(
        HomeUiState(
            sectionOrder = settingsRepository?.homeSectionOrder?.value ?: HomeSectionType.entries,
            newReleases = newReleasesRepository?.releases?.value.orEmpty(),
            playlistLastPlayedTimestamps = settingsRepository?.playlistLastPlayedTimestamps?.value.orEmpty(),
        ),
    )
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        refresh(isUserRefresh = false)
        viewModelScope.launch {
            settingsRepository?.homeSectionOrder?.collect { order ->
                _uiState.update { it.copy(sectionOrder = order) }
            }
        }
        viewModelScope.launch {
            settingsRepository?.playlistLastPlayedTimestamps?.collect { map ->
                _uiState.update { it.copy(playlistLastPlayedTimestamps = map) }
            }
        }
        viewModelScope.launch {
            val settings = settingsRepository ?: return@launch
            combine(settings.localPodcastProgress, settings.dismissedEpisodes) { localItems, dismissed ->
                localItems to dismissed
            }.collect { (localItems, dismissed) ->
                _uiState.update { current ->
                    current.copy(
                        inProgressPodcasts = mergeInProgressPodcasts(
                            showEpisodes = current.newEpisodes,
                            savedEpisodes = current.resumeEpisodes,
                            localItems = localItems,
                        ),
                        dismissedEpisodes = dismissed,
                    )
                }
            }
        }
        viewModelScope.launch {
            libraryRepository.likedChanges.collect { (trackId, isLiked) ->
                _uiState.update { current ->
                    val nextLiked = if (isLiked) current.likedTrackIds + trackId else current.likedTrackIds - trackId
                    current.copy(likedTrackIds = nextLiked)
                }
            }
        }
        viewModelScope.launch {
            libraryRepository.episodeSavedChanges.collect { (episodeId, isSaved) ->
                _uiState.update { current ->
                    val next = if (isSaved) current.savedEpisodeIds + episodeId else current.savedEpisodeIds - episodeId
                    current.copy(savedEpisodeIds = next)
                }
            }
        }
        viewModelScope.launch {
            libraryRepository.showFollowChanges.collect {
                refreshPodcasts()
            }
        }
        viewModelScope.launch {
            libraryRepository.playlistChanges.collect {
                libraryRepository.playlists(limit = 20).onSuccess { page ->
                    _uiState.update { it.copy(playlists = page.items) }
                }
            }
        }
        newReleasesRepository?.let(::followNewReleases)
    }

    private fun followNewReleases(repository: NewReleasesRepository) {
        viewModelScope.launch {
            repository.releases.collect { releases -> _uiState.update { it.copy(newReleases = releases) } }
        }
        // Nur solange die Startseite zu sehen ist, in kleinen Bündeln und erst nach dem Laden der übrigen Bereiche
        viewModelScope.launch {
            _uiState.subscriptionCount.map { it > 0 }.distinctUntilChanged().collectLatest { isVisible ->
                if (!isVisible) return@collectLatest
                delay(NEW_RELEASES_DELAY_MS)
                while (repository.checkNext(NEW_RELEASES_PER_ROUND).getOrDefault(false)) delay(NEW_RELEASES_PAUSE_MS)
            }
        }
    }

    fun setSelectedTab(tab: HomeFilterTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        if (tab == HomeFilterTab.PODCASTS && _uiState.value.followedShows.isEmpty()) {
            refreshPodcasts()
        }
    }

    fun moveSection(fromIndex: Int, toIndex: Int) {
        val current = _uiState.value.sectionOrder.toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val item = current.removeAt(fromIndex)
        current.add(toIndex, item)
        val updated = current.toList()
        _uiState.update { it.copy(sectionOrder = updated) }
        settingsRepository?.setHomeSectionOrder(updated)
    }

    fun resetSectionOrder() {
        val defaults = HomeSectionType.entries
        _uiState.update { it.copy(sectionOrder = defaults) }
        settingsRepository?.setHomeSectionOrder(defaults)
    }

    fun refresh(isUserRefresh: Boolean = true) {
        viewModelScope.launch {
            val hasData = _uiState.value.recentlyPlayed.isNotEmpty() || _uiState.value.topTracks.isNotEmpty()
            _uiState.update {
                it.copy(
                    isLoading = !hasData,
                    isRefreshing = isUserRefresh,
                    errorMessage = null,
                )
            }

            val userDeferred = async { libraryRepository.currentUser() }
            val recentDeferred = async { libraryRepository.recentlyPlayed(limit = 12) }
            val topDeferred = async { libraryRepository.topTracks(limit = 30) }
            val likedDeferred = async { libraryRepository.likedTracks(offset = 0, limit = 50) }
            val playlistsDeferred = async { libraryRepository.playlists(limit = 20) }
            val showsDeferred = async { libraryRepository.savedShows(limit = 20) }
            val savedEpisodesDeferred = async { libraryRepository.savedEpisodes(limit = 20) }
            val currentSuggested = _uiState.value.suggestedShows
            val suggestionsDeferred = if (currentSuggested.isEmpty()) {
                async {
                    runCatching {
                        libraryRepository.search("podcast").getOrNull()?.shows.orEmpty()
                    }.getOrDefault(emptyList())
                }
            } else null

            val userResult = userDeferred.await()
            val recentResult = recentDeferred.await()
            val topResult = topDeferred.await()
            val likedResult = likedDeferred.await()
            val playlistsResult = playlistsDeferred.await()
            val showsResult = showsDeferred.await()
            val savedEpisodesResult = savedEpisodesDeferred.await()
            val dynamicSuggestions = suggestionsDeferred?.await() ?: currentSuggested

            val rawRecent = recentResult.getOrDefault(emptyList())
            val rawTop = topResult.getOrDefault(emptyList())
            val likedSample = likedResult.getOrNull()?.items.orEmpty()
            val playlists = playlistsResult.getOrNull()?.items.orEmpty()
            val shows = showsResult.getOrNull()?.items.orEmpty()
            val savedEpisodes = savedEpisodesResult.getOrNull()?.items.orEmpty()

            // Falls kürzlich gehört noch leer ist (z. B. Rate-Limit oder neue Installation), Tracks aus Playlists als Fallback nutzen
            val recent = if (rawRecent.isNotEmpty()) {
                rawRecent
            } else if (playlists.isNotEmpty()) {
                val pId = playlists.first().id
                libraryRepository.playlistTracks(pId, offset = 0, limit = 10).getOrNull()?.items.orEmpty()
            } else {
                emptyList()
            }

            // Top Tracks Fallback
            val top = if (rawTop.isNotEmpty()) {
                rawTop
            } else if (playlists.isNotEmpty()) {
                val pId = playlists.getOrNull(1)?.id ?: playlists.first().id
                libraryRepository.playlistTracks(pId, offset = 0, limit = 15).getOrNull()?.items.orEmpty()
            } else {
                emptyList()
            }

            val followedIds = shows.map { it.id }.toSet()
            // Ganz ohne Verbindung wären die festen Vorschläge nur leere Kacheln
            val nothingLoaded = showsResult.isFailure && playlistsResult.isFailure && recent.isEmpty()
            val mergedSuggestions = (dynamicSuggestions + if (nothingLoaded) emptyList() else curatedFallbackShows)
                .filter { it.name.isNotBlank() }
                .distinctBy { it.id }
                .map { show -> show.copy(isFollowed = show.id in followedIds) }

            // Weiterhören: Episoden mit Fortschritt oder gespeicherte Folgen
            val resumeEpisodes = savedEpisodes.filter { it.name.isNotBlank() }
                .distinctBy { it.uri.ifBlank { it.id } }
                .sortedByDescending { it.resumePositionMs }

            // Neue & angefangene Folgen aus den ersten vier abonnierten Shows laden
            val showEpisodesList = if (shows.isNotEmpty()) {
                shows.take(4).map { show ->
                    async { libraryRepository.showEpisodes(show.id, limit = 6).getOrNull()?.items.orEmpty() }
                }.awaitAll().flatten()
                    .filter { it.name.isNotBlank() }
                    .distinctBy { it.uri.ifBlank { it.id } }
            } else emptyList()

            val newEpisodes = showEpisodesList.sortedByDescending { it.releaseDate.orEmpty() }

            // Angefangene, noch nicht fertig gehörte Podcast-Folgen für "Zuletzt gehört"
            // (aus abonnierten Shows, gespeicherten Episoden & lokal gestarteten Folgen)
            val inProgressPodcasts = mergeInProgressPodcasts(
                showEpisodes = showEpisodesList,
                savedEpisodes = savedEpisodes,
                localItems = settingsRepository?.localPodcastProgress?.value.orEmpty(),
            )

            val allTrackIds = (recent.map { it.id } + top.map { it.id }).distinct()
            val likedIds = if (allTrackIds.isNotEmpty()) {
                libraryRepository.isLiked(allTrackIds)
                    .getOrDefault(emptyList())
                    .zip(allTrackIds)
                    .filter { (liked, _) -> liked }
                    .map { (_, id) -> id }
                    .toSet()
            } else {
                emptySet()
            }

            val savedEpIds = savedEpisodes.map { it.id }.toSet()

            val rawError = listOfNotNull(
                userResult.exceptionOrNull(),
                recentResult.exceptionOrNull(),
                topResult.exceptionOrNull(),
                playlistsResult.exceptionOrNull(),
            ).firstOrNull()?.takeIf { recent.isEmpty() && top.isEmpty() && playlists.isEmpty() }

            val friendlyError = rawError?.let { err ->
                val msg = err.message.orEmpty()
                if (msg.contains("429") || msg.contains("QUOTA") || msg.contains("Too many")) {
                    currentAppStrings.browseTexts.homeRateLimited
                } else {
                    currentAppStrings.browseTexts.homeLoadFailed
                }
            }

            val resolvedUser = userResult.getOrNull() ?: _uiState.value.user ?: playlists
                .firstOrNull { !it.ownerId.isNullOrBlank() }
                ?.let { p ->
                    UserProfile(
                        id = p.ownerId.orEmpty(),
                        displayName = p.ownerName?.takeIf { it.isNotBlank() } ?: currentAppStrings.browseTexts.spotifyUser,
                        imageUrl = null,
                        product = null,
                        country = null,
                    )
                }

            val smartMixes = SmartMixGenerator.generateMixes(
                likedTracks = likedSample,
                topTracks = rawTop.ifEmpty { top },
                recentTracks = rawRecent.ifEmpty { recent },
            )

            _uiState.update {
                it.copy(
                    isLoading = false,
                    isRefreshing = false,
                    user = resolvedUser,
                    recentlyPlayed = recent,
                    inProgressPodcasts = inProgressPodcasts,
                    topTracks = top,
                    playlists = playlists,
                    likedTrackIds = likedIds,
                    followedShows = shows,
                    suggestedShows = mergedSuggestions,
                    resumeEpisodes = resumeEpisodes,
                    newEpisodes = newEpisodes,
                    savedEpisodeIds = savedEpIds,
                    smartMixes = smartMixes,
                    errorMessage = friendlyError,
                )
            }
        }
    }

    private fun refreshPodcasts() {
        viewModelScope.launch {
            val showsResult = libraryRepository.savedShows(limit = 20)
            val savedEpisodesResult = libraryRepository.savedEpisodes(limit = 20)
            val suggestionsResult = runCatching {
                libraryRepository.search("podcast").getOrNull()?.shows.orEmpty()
            }.getOrDefault(emptyList())

            val shows = showsResult.getOrNull()?.items.orEmpty()
            val savedEpisodes = savedEpisodesResult.getOrNull()?.items.orEmpty()

            val followedIds = shows.map { it.id }.toSet()
            val mergedSuggestions = (suggestionsResult + curatedFallbackShows)
                .filter { it.name.isNotBlank() }
                .distinctBy { it.id }
                .map { show -> show.copy(isFollowed = show.id in followedIds) }

            val newEpisodes = shows.take(4).map { show ->
                async { libraryRepository.showEpisodes(show.id, limit = 4).getOrNull()?.items.orEmpty() }
            }.awaitAll().flatten()
                .filter { it.name.isNotBlank() }
                .distinctBy { it.uri.ifBlank { it.id } }
                .sortedByDescending { it.releaseDate.orEmpty() }

            val cleanResume = savedEpisodes.filter { it.name.isNotBlank() }
                .distinctBy { it.uri.ifBlank { it.id } }

            _uiState.update { current ->
                current.copy(
                    followedShows = shows,
                    resumeEpisodes = cleanResume,
                    newEpisodes = newEpisodes,
                    suggestedShows = mergedSuggestions,
                    savedEpisodeIds = cleanResume.map { it.id }.toSet(),
                )
            }
        }
    }

    fun toggleFollowShow(show: PodcastShow) {
        val currentlyFollowed = show.id in _uiState.value.followedShows.map { it.id }
        val target = !currentlyFollowed
        _uiState.update { current ->
            val updatedShows = if (target) {
                current.followedShows + show.copy(isFollowed = true)
            } else {
                current.followedShows.filterNot { it.id == show.id }
            }
            val updatedSuggestions = current.suggestedShows.map {
                if (it.id == show.id) it.copy(isFollowed = target) else it
            }
            current.copy(
                followedShows = updatedShows,
                suggestedShows = updatedSuggestions,
            )
        }
        viewModelScope.launch {
            libraryRepository.setShowFollowed(show.id, target).onFailure {
                refreshPodcasts()
            }
        }
    }

    fun saveSmartMixAsPlaylist(
        mix: SmartMix,
        onSaved: (Playlist) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (_uiState.value.isSavingSmartMix) return
        _uiState.update { it.copy(isSavingSmartMix = true) }
        viewModelScope.launch {
            val texts = currentAppStrings.browseTexts
            runCatching {
                val created = libraryRepository.createPlaylist(
                    name = texts.smartMixTitle(mix),
                    description = texts.smartMixSubtitle(mix),
                    isPublic = false,
                ).getOrThrow()
                if (mix.tracks.isNotEmpty()) {
                    libraryRepository.addTracksToPlaylistBatch(created.id, mix.tracks).getOrThrow()
                }
                created.copy(trackCount = mix.tracks.size)
            }.onSuccess { created ->
                _uiState.update { it.copy(isSavingSmartMix = false) }
                onSaved(created)
            }.onFailure { err ->
                _uiState.update { it.copy(isSavingSmartMix = false) }
                onError(currentAppStrings.errorText(err, texts.smartMixSaveFailed))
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

    fun toggleSaveEpisode(episode: PodcastEpisode) {
        val currentlySaved = episode.id in _uiState.value.savedEpisodeIds
        val next = !currentlySaved
        _uiState.update { current ->
            val set = if (next) current.savedEpisodeIds + episode.id else current.savedEpisodeIds - episode.id
            current.copy(savedEpisodeIds = set)
        }
        viewModelScope.launch {
            libraryRepository.setEpisodeSaved(episode.id, next)
                .onFailure {
                    _uiState.update { current ->
                        val set = if (currentlySaved) current.savedEpisodeIds + episode.id else current.savedEpisodeIds - episode.id
                        current.copy(savedEpisodeIds = set)
                    }
                }
        }
    }

    private fun mergeInProgressPodcasts(
        showEpisodes: List<PodcastEpisode>,
        savedEpisodes: List<PodcastEpisode>,
        localItems: List<LocalPodcastProgress>,
    ): List<PodcastEpisode> {
        val byKey = LinkedHashMap<String, PodcastEpisode>()

        fun addIfInProgress(ep: PodcastEpisode) {
            if (ep.name.isBlank()) return
            if (ep.fullyPlayed) return
            if (ep.resumePositionMs <= 0L) return
            if (ep.durationMs > 10_000L && ep.resumePositionMs >= ep.durationMs - 5_000L) return
            val key = ep.uri.ifBlank { ep.id }
            val existing = byKey[key]
            if (existing == null || ep.resumePositionMs > existing.resumePositionMs) {
                byKey[key] = ep
            }
        }

        // Lokal gestartete Episoden zuerst (aktuellste zuerst)
        localItems.forEach { local ->
            addIfInProgress(
                PodcastEpisode(
                    id = local.id,
                    uri = local.uri,
                    name = local.name,
                    description = null,
                    htmlDescription = null,
                    durationMs = local.durationMs,
                    releaseDate = null,
                    imageUrl = local.imageUrl,
                    resumePositionMs = local.resumePositionMs,
                    fullyPlayed = false,
                    showId = local.showId,
                    showName = local.showName,
                ),
            )
        }
        savedEpisodes.forEach(::addIfInProgress)
        showEpisodes.forEach(::addIfInProgress)

        return byKey.values.take(8).toList()
    }

    companion object {
        fun factory(
            libraryRepository: LibraryRepository,
            settingsRepository: SettingsRepository? = null,
            newReleasesRepository: NewReleasesRepository? = null,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    HomeViewModel(libraryRepository, settingsRepository, newReleasesRepository) as T
            }

        private const val NEW_RELEASES_DELAY_MS = 4_000L
        private const val NEW_RELEASES_PAUSE_MS = 20_000L
        private const val NEW_RELEASES_PER_ROUND = 4
    }
}
