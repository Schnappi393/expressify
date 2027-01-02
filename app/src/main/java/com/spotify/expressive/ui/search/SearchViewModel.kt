package com.spotify.expressive.ui.search

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.data.search.SearchFilterCategory
import com.spotify.expressive.data.search.filterLibraryLocally
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.SearchResults
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.SearchHistory
import com.spotify.expressive.domain.search.SearchFilters
import com.spotify.expressive.domain.search.SearchKind
import com.spotify.expressive.domain.search.YearRange
import com.spotify.expressive.domain.search.buildSearchQuery
import com.spotify.expressive.domain.search.cleanGenre
import com.spotify.expressive.domain.search.count
import com.spotify.expressive.domain.search.withPage
import com.spotify.expressive.domain.search.withoutDuplicates
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.ui.i18n.searchTexts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.ln

enum class SearchSectionCategory {
    ARTISTS,
    TRACKS,
    SHOWS,
    EPISODES,
    ALBUMS,
    PLAYLISTS,
}

@Immutable
sealed interface TopSearchResult {
    val score: Float

    @Immutable
    data class ArtistResult(val artist: FollowedProfile, override val score: Float) : TopSearchResult

    @Immutable
    data class TrackResult(val track: Track, override val score: Float) : TopSearchResult

    @Immutable
    data class ShowResult(val show: PodcastShow, override val score: Float) : TopSearchResult

    @Immutable
    data class EpisodeResult(val episode: PodcastEpisode, override val score: Float) : TopSearchResult

    @Immutable
    data class AlbumResult(val album: Album, override val score: Float) : TopSearchResult

    @Immutable
    data class PlaylistResult(val playlist: Playlist, override val score: Float) : TopSearchResult
}

/** Nachladen einer Art. Ohne Stand wartet die Liste darauf, dass ans Ende gescrollt wird. */
@Immutable
sealed interface LoadMoreState {
    data object Loading : LoadMoreState

    /** Bleibt stehen, bis der Nutzer es erneut versucht. */
    data class Failed(val message: String) : LoadMoreState
}

@Immutable
data class SearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val results: SearchResults = SearchResults(),
    val topResult: TopSearchResult? = null,
    val orderedCategories: List<SearchSectionCategory> = DEFAULT_SEARCH_CATEGORY_ORDER,
    val likedTrackIds: Set<String> = emptySet(),
    val libraryOnlyMode: Boolean = false,
    val activeFilter: SearchFilterCategory = SearchFilterCategory.ALL,
    val errorMessage: String? = null,
    /** Gewählte Filter; in der eigenen Bibliothek ruhen sie, siehe [activeFilters]. */
    val filters: SearchFilters = SearchFilters(),
    val loadMore: Map<SearchKind, LoadMoreState> = emptyMap(),
) {
    val activeFilters: SearchFilters get() = if (libraryOnlyMode) SearchFilters() else filters

    val hasSearch: Boolean get() = query.isNotBlank() || activeFilters.isActive

    /** Reiter ohne die Arten, für die Spotify einen gewählten Filter nicht kennt. */
    val availableCategories: List<SearchFilterCategory>
        get() = SearchFilterCategory.entries.filter { it.kind == null || it.kind in activeFilters.kinds }

    /** Ob es von der gewählten Art noch mehr Treffer gibt. */
    val canLoadMore: Boolean get() = activeFilter.kind in results.nextOffsets
}

private val DEFAULT_SEARCH_CATEGORY_ORDER = listOf(
    SearchSectionCategory.ARTISTS,
    SearchSectionCategory.TRACKS,
    SearchSectionCategory.SHOWS,
    SearchSectionCategory.EPISODES,
    SearchSectionCategory.ALBUMS,
    SearchSectionCategory.PLAYLISTS,
)

/** Was gesucht wird. Treffer, weitere Seiten und laufende Abfragen gehören immer zu genau einem Schlüssel. */
private data class SearchKey(val text: String, val isLibraryOnly: Boolean, val filters: SearchFilters) {
    val isEmpty: Boolean get() = text.isEmpty() && !filters.isActive
}

private val SearchUiState.searchKey: SearchKey get() = SearchKey(query.trim(), libraryOnlyMode, activeFilters)

private fun SearchUiState.withoutResults(): SearchUiState = copy(
    results = SearchResults(),
    topResult = null,
    orderedCategories = DEFAULT_SEARCH_CATEGORY_ORDER,
)

class SearchViewModel(
    private val libraryRepository: LibraryRepository,
    private val searchHistoryRepository: SearchHistory? = null,
    private val typingPauseMs: Long = 300L,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    val searchHistory: StateFlow<List<String>> = searchHistoryRepository?.history
        ?: MutableStateFlow(emptyList())

    private data class CachedLibrarySnapshot(
        val likedTracks: List<Track> = emptyList(),
        val playlists: List<Playlist> = emptyList(),
        val followedProfiles: List<FollowedProfile> = emptyList(),
        val savedShows: List<PodcastShow> = emptyList(),
        val savedEpisodes: List<PodcastEpisode> = emptyList(),
        val loaded: Boolean = false,
    )

    private var cachedLibrary = CachedLibrarySnapshot()
    private var albumRefresh: Job? = null

    /** Wartet beim Tippen kurz ab und sucht dann; jede neue Eingabe bricht beides ab. */
    private var searchJob: Job? = null
    private val pageJobs = HashMap<SearchKind, Job>()

    /** Suche, zu der die Treffer in [uiState] gehören. */
    private var shownKey: SearchKey? = null

    init {
        viewModelScope.launch {
            // Später eintreffende Alben noch in die angezeigten Treffer aufnehmen
            libraryRepository.savedAlbums.drop(1).collect {
                val state = _uiState.value
                val query = state.query.trim()
                if (state.libraryOnlyMode && cachedLibrary.loaded && query.isNotEmpty() && !state.isLoading) {
                    showLibraryResults(query, cachedLibrary)
                }
            }
        }

        viewModelScope.launch {
            libraryRepository.likedChanges.collect { (trackId, liked) ->
                _uiState.update { current ->
                    val updated = if (liked) current.likedTrackIds + trackId else current.likedTrackIds - trackId
                    current.copy(likedTrackIds = updated)
                }
            }
        }
    }

    /** Läuft neben der Suche her: Sie wartet nicht darauf, und weiteres Tippen bricht den Abgleich nicht ab. */
    private fun refreshAlbums(force: Boolean) {
        if (!force && albumRefresh?.isActive == true) return
        albumRefresh = viewModelScope.launch { libraryRepository.refreshSavedAlbums(force = force) }
    }

    fun onQueryChange(newQuery: String) = changeInput { it.copy(query = newQuery) }

    fun clearQuery() = changeInput { it.copy(query = "") }

    fun toggleLibraryOnlyMode() = changeInput { it.copy(libraryOnlyMode = !it.libraryOnlyMode) }

    fun setYears(years: YearRange?) = changeInput { it.copy(filters = it.filters.copy(years = years)) }

    fun setGenre(genre: String?) = changeInput { it.copy(filters = it.filters.copy(genre = genre?.let(::cleanGenre))) }

    fun setFilter(filter: SearchFilterCategory) {
        _uiState.update { if (filter in it.availableCategories) it.copy(activeFilter = filter) else it }
    }

    /** Bricht ab, was noch zur alten Eingabe unterwegs ist, damit deren Antworten nie in die neue Suche geraten. */
    private fun changeInput(change: (SearchUiState) -> SearchUiState) {
        val oldKey = _uiState.value.searchKey
        _uiState.update { old ->
            val new = change(old)
            if (new.activeFilter in new.availableCategories) new else new.copy(activeFilter = SearchFilterCategory.ALL)
        }
        val key = _uiState.value.searchKey
        // Nur ein Leerzeichen mehr oder weniger
        if (key == oldKey) return

        cancelRequests()
        if (key.isEmpty) {
            shownKey = null
            _uiState.update { it.withoutResults() }
        }
        // Wieder bei der vorigen Eingabe: Ihre Treffer sind noch da
        if (key.isEmpty || key == shownKey) {
            _uiState.update { it.copy(isLoading = false, isRefreshing = false, errorMessage = null) }
            return
        }
        _uiState.update { it.copy(isLoading = true, isRefreshing = false, errorMessage = null) }
        // Nur beim Tippen warten; Filter und „Nur Bibliothek“ wirken sofort
        val pauseMs = if (key.text == oldKey.text) 0L else typingPauseMs
        searchJob = viewModelScope.launch {
            delay(pauseMs)
            search(key, isUserRefresh = false)
        }
    }

    private fun cancelRequests() {
        searchJob?.cancel()
        pageJobs.values.forEach { it.cancel() }
        pageJobs.clear()
        _uiState.update { it.copy(loadMore = emptyMap()) }
    }

    fun refresh() {
        val key = _uiState.value.searchKey
        if (key.isEmpty) {
            _uiState.update { it.copy(isRefreshing = false) }
            return
        }
        cancelRequests()
        searchJob = viewModelScope.launch { search(key, isUserRefresh = true) }
    }

    /** Lädt die nächsten Treffer der gewählten Art. Läuft das schon oder ist es gescheitert, passiert nichts. */
    fun loadMore() {
        val kind = _uiState.value.activeFilter.kind ?: return
        if (kind !in _uiState.value.loadMore) loadNextPage(kind)
    }

    fun retryLoadMore() {
        val kind = _uiState.value.activeFilter.kind ?: return
        if (_uiState.value.loadMore[kind] is LoadMoreState.Failed) loadNextPage(kind)
    }

    private fun loadNextPage(kind: SearchKind) {
        val state = _uiState.value
        val key = state.searchKey
        if (key != shownKey || state.isLoading || state.isRefreshing || kind !in state.results.nextOffsets) return
        _uiState.update { it.copy(loadMore = it.loadMore + (kind to LoadMoreState.Loading)) }
        pageJobs[kind] = viewModelScope.launch {
            val error = appendNextPage(key, kind)
            _uiState.update {
                val failed = error?.let { LoadMoreState.Failed(currentAppStrings.errorText(error, currentAppStrings.searchTexts.loadMoreFailed)) }
                it.copy(loadMore = if (failed == null) it.loadMore - kind else it.loadMore + (kind to failed))
            }
        }
    }

    /** Bringt eine Seite nichts Neues, folgen gleich die nächsten, aber nur wenige. Liefert den Fehler, falls es nicht klappt. */
    private suspend fun appendNextPage(key: SearchKey, kind: SearchKind): Throwable? {
        val query = buildSearchQuery(key.text, key.filters)
        repeat(MAX_PAGES_WITHOUT_NEWS) {
            val before = _uiState.value.results
            val offset = before.nextOffsets[kind] ?: return null
            val page = libraryRepository.search(query, setOf(kind), offset)
            currentCoroutineContext().ensureActive()
            val found = page.getOrElse { return it }
            val liked = likedIds(found.tracks)
            currentCoroutineContext().ensureActive()
            _uiState.update { it.copy(results = it.results.withPage(kind, found), likedTrackIds = it.likedTrackIds + liked) }
            if (_uiState.value.results.count(kind) > before.count(kind)) return null
        }
        return null
    }

    private suspend fun likedIds(tracks: List<Track>): Set<String> {
        if (tracks.isEmpty()) return emptySet()
        val ids = tracks.map { it.id }
        val liked = libraryRepository.isLiked(ids).getOrDefault(emptyList())
        return ids.zip(liked).filter { (_, isLiked) -> isLiked }.mapTo(HashSet()) { (id, _) -> id }
    }

    private suspend fun ensureLibraryLoaded(force: Boolean = false): CachedLibrarySnapshot {
        if (cachedLibrary.loaded && !force) return cachedLibrary
        refreshAlbums(force)
        return coroutineScope {
            val liked1Def = async { libraryRepository.likedTracks(offset = 0, limit = 50).getOrNull()?.items.orEmpty() }
            val liked2Def = async { libraryRepository.likedTracks(offset = 50, limit = 50).getOrNull()?.items.orEmpty() }
            val playlistsDef = async { libraryRepository.playlists(offset = 0, limit = 50).getOrNull()?.items.orEmpty() }
            val followsDef = async { libraryRepository.followedProfiles().getOrDefault(emptyList()) }
            val showsDef = async { libraryRepository.savedShows(offset = 0, limit = 50).getOrNull()?.items.orEmpty() }
            val episodesDef = async { libraryRepository.savedEpisodes(offset = 0, limit = 50).getOrNull()?.items.orEmpty() }

            val snap = CachedLibrarySnapshot(
                likedTracks = (liked1Def.await() + liked2Def.await()).distinctBy { it.id },
                playlists = playlistsDef.await(),
                followedProfiles = followsDef.await(),
                savedShows = showsDef.await(),
                savedEpisodes = episodesDef.await(),
                loaded = true,
            )
            cachedLibrary = snap
            snap
        }
    }

    private suspend fun search(key: SearchKey, isUserRefresh: Boolean) {
        val keepsResults = key == shownKey && !_uiState.value.results.isEmpty
        _uiState.update { it.copy(isLoading = !keepsResults, isRefreshing = keepsResults, errorMessage = null) }

        if (key.isLibraryOnly) {
            val library = ensureLibraryLoaded(force = isUserRefresh)
            currentCoroutineContext().ensureActive()
            showLibraryResults(key.text, library)
            shownKey = key
            return
        }

        val answer = libraryRepository.search(buildSearchQuery(key.text, key.filters), key.filters.kinds)
        currentCoroutineContext().ensureActive()
        val searchResults = answer.getOrElse { error ->
            if (!keepsResults) shownKey = null
            _uiState.update {
                (if (keepsResults) it else it.withoutResults()).copy(
                    isLoading = false,
                    isRefreshing = false,
                    errorMessage = currentAppStrings.errorText(error, currentAppStrings.browseTexts.searchFailed),
                )
            }
            return
        }.withoutDuplicates()
        // Ohne Suchtext gibt es nichts, woran sich ein bester Treffer messen ließe
        val (topResult, orderedCategories) =
            if (key.text.isEmpty()) null to DEFAULT_SEARCH_CATEGORY_ORDER else rankSearchResults(key.text, searchResults)
        val liked = likedIds(searchResults.tracks)
        currentCoroutineContext().ensureActive()
        _uiState.update {
            it.copy(
                isLoading = false,
                isRefreshing = false,
                results = searchResults,
                topResult = topResult,
                orderedCategories = orderedCategories,
                likedTrackIds = liked,
                errorMessage = null,
            )
        }
        shownKey = key
        // Nur der eingetippte Text gehört in den Verlauf, die Filter nicht
        if (key.text.isNotEmpty()) addHistoryQuery(key.text)
    }

    private fun showLibraryResults(query: String, snap: CachedLibrarySnapshot) {
        val localResults = filterLibraryLocally(
            query = query,
            likedTracks = snap.likedTracks,
            playlists = snap.playlists,
            followedProfiles = snap.followedProfiles,
            savedShows = snap.savedShows,
            savedEpisodes = snap.savedEpisodes,
            savedAlbums = libraryRepository.savedAlbums.value,
        ).withoutDuplicates()
        val (topResult, orderedCategories) = rankSearchResults(query, localResults)
        val likedSet = snap.likedTracks.map { it.id }.toSet()
        _uiState.update {
            it.copy(
                isLoading = false,
                isRefreshing = false,
                results = localResults,
                topResult = topResult,
                orderedCategories = orderedCategories,
                likedTrackIds = likedSet,
                errorMessage = null,
            )
        }
    }

    /**
     * Dynamische Relevanz-Bewertung aller Kategorien (Musik & Podcasts):
     * - Ermittelt anhand von Exact-Match, Prefix-Match, Wort-Übereinstimmung, Sekundärtext (Künstler/Publisher),
     *   Popularität/Followern und Spotify-Rank das beste "Top-Ergebnis".
     * - Sortiert alle nachfolgenden Kategorien dynamisch nach Relevanz (bei Podcast-Suchen wandern Shows & Folgen
     *   automatisch ganz nach oben vor Songs & Alben).
     */
    private fun rankSearchResults(
        rawQuery: String,
        results: SearchResults,
    ): Pair<TopSearchResult?, List<SearchSectionCategory>> {
        val normQuery = normalizeForMatch(rawQuery)
        if (normQuery.isEmpty() || results.isEmpty) {
            return null to DEFAULT_SEARCH_CATEGORY_ORDER
        }
        val queryTokens = normQuery.split(' ').filter { it.length >= 2 }.ifEmpty { listOf(normQuery) }
        val isExplicitPodcastQuery = queryTokens.any {
            it == "podcast" || it == "podcasts" || it == "folge" || it == "episode" || it == "show"
        }

        val candidates = mutableListOf<Pair<SearchSectionCategory, TopSearchResult>>()
        val categoryBestScores = mutableMapOf<SearchSectionCategory, Float>()

        // 1. Künstler
        results.artists.take(5).forEachIndexed { idx, artist ->
            val popularityBoost = artist.followersCount?.takeIf { it > 0 }?.let {
                (ln(it.toDouble() + 1.0) * 1.4).toFloat().coerceAtMost(22f)
            } ?: 6f
            val score = scoreTextMatch(
                normQuery = normQuery,
                queryTokens = queryTokens,
                primaryText = artist.name,
                secondaryText = artist.genres.joinToString(" "),
                rankIndex = idx,
            ) + popularityBoost + if (idx == 0) 6f else 0f
            val res = TopSearchResult.ArtistResult(artist, score)
            candidates += SearchSectionCategory.ARTISTS to res
            categoryBestScores[SearchSectionCategory.ARTISTS] = maxOf(categoryBestScores[SearchSectionCategory.ARTISTS] ?: 0f, score)
        }

        // 2. Songs
        results.tracks.take(6).forEachIndexed { idx, track ->
            val popBoost = ((track.popularity ?: 45) / 100f) * 18f
            val score = scoreTextMatch(
                normQuery = normQuery,
                queryTokens = queryTokens,
                primaryText = track.name,
                secondaryText = "${track.artistLine} ${track.albumName}",
                rankIndex = idx,
            ) + popBoost
            val res = TopSearchResult.TrackResult(track, score)
            candidates += SearchSectionCategory.TRACKS to res
            categoryBestScores[SearchSectionCategory.TRACKS] = maxOf(categoryBestScores[SearchSectionCategory.TRACKS] ?: 0f, score)
        }

        // 3. Podcast-Shows
        results.shows.take(5).forEachIndexed { idx, show ->
            val podcastBonus = (if (isExplicitPodcastQuery) 28f else 0f) +
                (if (show.totalEpisodes >= 20) 10f else 4f)
            val score = scoreTextMatch(
                normQuery = normQuery,
                queryTokens = queryTokens,
                primaryText = show.name,
                secondaryText = show.publisher,
                rankIndex = idx,
            ) + podcastBonus
            val res = TopSearchResult.ShowResult(show, score)
            candidates += SearchSectionCategory.SHOWS to res
            categoryBestScores[SearchSectionCategory.SHOWS] = maxOf(categoryBestScores[SearchSectionCategory.SHOWS] ?: 0f, score)
        }

        // 4. Podcast-Folgen
        results.episodes.take(5).forEachIndexed { idx, episode ->
            val podcastBonus = if (isExplicitPodcastQuery) 22f else 2f
            val score = scoreTextMatch(
                normQuery = normQuery,
                queryTokens = queryTokens,
                primaryText = episode.name,
                secondaryText = episode.showName.orEmpty(),
                rankIndex = idx,
            ) + podcastBonus
            val res = TopSearchResult.EpisodeResult(episode, score)
            candidates += SearchSectionCategory.EPISODES to res
            categoryBestScores[SearchSectionCategory.EPISODES] = maxOf(categoryBestScores[SearchSectionCategory.EPISODES] ?: 0f, score)
        }

        // 5. Alben
        results.albums.take(4).forEachIndexed { idx, album ->
            val score = scoreTextMatch(
                normQuery = normQuery,
                queryTokens = queryTokens,
                primaryText = album.name,
                secondaryText = album.artistLine,
                rankIndex = idx,
            ) + 4f
            val res = TopSearchResult.AlbumResult(album, score)
            candidates += SearchSectionCategory.ALBUMS to res
            categoryBestScores[SearchSectionCategory.ALBUMS] = maxOf(categoryBestScores[SearchSectionCategory.ALBUMS] ?: 0f, score)
        }

        // 6. Playlists
        results.playlists.take(4).forEachIndexed { idx, playlist ->
            val score = scoreTextMatch(
                normQuery = normQuery,
                queryTokens = queryTokens,
                primaryText = playlist.name,
                secondaryText = playlist.ownerName.orEmpty(),
                rankIndex = idx,
            ) + 2f
            val res = TopSearchResult.PlaylistResult(playlist, score)
            candidates += SearchSectionCategory.PLAYLISTS to res
            categoryBestScores[SearchSectionCategory.PLAYLISTS] = maxOf(categoryBestScores[SearchSectionCategory.PLAYLISTS] ?: 0f, score)
        }

        val winner = candidates.maxByOrNull { it.second.score }
        val topResult = winner?.second

        // Wenn Podcast-Shows oder Folgen das Top-Ergebnis sind (oder stark dominieren), beide Podcast-Sektionen nach oben ziehen
        val podcastWinner = winner?.first == SearchSectionCategory.SHOWS || winner?.first == SearchSectionCategory.EPISODES
        val adjustedScores = categoryBestScores.toMutableMap()
        if (podcastWinner) {
            adjustedScores[SearchSectionCategory.SHOWS] = (adjustedScores[SearchSectionCategory.SHOWS] ?: 0f) + 40f
            adjustedScores[SearchSectionCategory.EPISODES] = (adjustedScores[SearchSectionCategory.EPISODES] ?: 0f) + 32f
        } else if (winner?.first == SearchSectionCategory.ARTISTS || winner?.first == SearchSectionCategory.TRACKS) {
            adjustedScores[SearchSectionCategory.ARTISTS] = (adjustedScores[SearchSectionCategory.ARTISTS] ?: 0f) + 12f
            adjustedScores[SearchSectionCategory.TRACKS] = (adjustedScores[SearchSectionCategory.TRACKS] ?: 0f) + 10f
        }

        val ordered = DEFAULT_SEARCH_CATEGORY_ORDER.sortedWith(
            compareByDescending<SearchSectionCategory> { adjustedScores[it] ?: -1f }
                .thenBy { DEFAULT_SEARCH_CATEGORY_ORDER.indexOf(it) },
        )

        return topResult to ordered
    }

    private fun scoreTextMatch(
        normQuery: String,
        queryTokens: List<String>,
        primaryText: String,
        secondaryText: String,
        rankIndex: Int,
    ): Float {
        val normPrimary = normalizeForMatch(primaryText)
        val normSecondary = normalizeForMatch(secondaryText)
        if (normPrimary.isEmpty()) return 0f

        var score = when (rankIndex) {
            0 -> 16f
            1 -> 9f
            2 -> 4f
            else -> 0f
        }

        when {
            normPrimary == normQuery -> score += 130f
            normPrimary.startsWith(normQuery) -> score += 82f
            normPrimary.contains(normQuery) -> score += 48f
        }

        val primaryWords = normPrimary.split(' ').filter { it.isNotEmpty() }
        val matchedPrimaryTokens = queryTokens.count { qToken ->
            primaryWords.any { pWord -> pWord == qToken || pWord.startsWith(qToken) }
        }
        if (queryTokens.isNotEmpty()) {
            val ratio = matchedPrimaryTokens.toFloat() / queryTokens.size.toFloat()
            score += ratio * 55f
            if (matchedPrimaryTokens == queryTokens.size) {
                score += 22f
            }
        }

        if (normSecondary.isNotEmpty()) {
            if (normSecondary == normQuery || normSecondary.startsWith(normQuery)) {
                score += 22f
            } else if (queryTokens.any { normSecondary.contains(it) }) {
                score += 12f
            }
        }

        return score
    }

    private fun normalizeForMatch(raw: String): String =
        raw.lowercase(Locale.ROOT)
            .replace(NON_ALNUM_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()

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
        val next = !episode.isSaved
        _uiState.update { current ->
            current.copy(
                results = current.results.copy(
                    episodes = current.results.episodes.map {
                        if (it.id == episode.id) it.copy(isSaved = next) else it
                    }
                )
            )
        }
        viewModelScope.launch {
            libraryRepository.setEpisodeSaved(episode.id, next).onFailure {
                _uiState.update { current ->
                    current.copy(
                        results = current.results.copy(
                            episodes = current.results.episodes.map {
                                if (it.id == episode.id) it.copy(isSaved = !next) else it
                            }
                        )
                    )
                }
            }
        }
    }

    fun addHistoryQuery(query: String) {
        viewModelScope.launch {
            searchHistoryRepository?.addQuery(query)
        }
    }

    fun removeHistoryQuery(query: String) {
        viewModelScope.launch {
            searchHistoryRepository?.removeQuery(query)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            searchHistoryRepository?.clearHistory()
        }
    }

    companion object {
        private const val MAX_PAGES_WITHOUT_NEWS = 3
        private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}\\s]")
        private val MULTI_SPACE_REGEX = Regex("\\s+")

        fun factory(
            libraryRepository: LibraryRepository,
            searchHistoryRepository: SearchHistory? = null,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    SearchViewModel(libraryRepository, searchHistoryRepository) as T
            }
    }
}
