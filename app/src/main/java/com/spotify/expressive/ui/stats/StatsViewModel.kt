package com.spotify.expressive.ui.stats

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.data.history.ListeningHistoryAnalytics
import com.spotify.expressive.data.history.ListeningHistoryRepository
import com.spotify.expressive.data.history.WeeklyRecapSummary
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.RecentPlayEntry
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

enum class StatsTimeRange(val apiValue: String) {
    SHORT_TERM("short_term"),
    MEDIUM_TERM("medium_term"),
    LONG_TERM("long_term"),
}

enum class StatsRankingTab {
    TRACKS,
    ARTISTS,
}

/** Einordnung des Musikgeschmacks; die Texte dazu entstehen erst bei der Anzeige. */
enum class MusicVibe {
    BALANCED,
    UNDERGROUND,
    CURATED,
    MAINSTREAM,
}

@Immutable
data class GenreStat(
    val genreName: String,
    val count: Int,
    val percentage: Float,
)

@Immutable
data class AudioDnaMetrics(
    val averageDurationMs: Long = 0L,
    val mainstreamIndex: Int = 50,
    val vibe: MusicVibe = MusicVibe.BALANCED,
    val uniqueArtistsCount: Int = 0,
    val totalListeningMinutesTop50: Int = 0,
)

@Immutable
data class StatsUiState(
    val selectedRange: StatsTimeRange = StatsTimeRange.SHORT_TERM,
    val selectedTab: StatsRankingTab = StatsRankingTab.TRACKS,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val topTracks: List<Track> = emptyList(),
    val topArtists: List<FollowedProfile> = emptyList(),
    val topGenres: List<GenreStat> = emptyList(),
    val audioDna: AudioDnaMetrics = AudioDnaMetrics(),
    val recentPlays: List<RecentPlayEntry> = emptyList(),
    val weeklyRecap: WeeklyRecapSummary = WeeklyRecapSummary(),
)

class StatsViewModel(
    private val libraryRepository: LibraryRepository,
    private val listeningHistoryRepository: ListeningHistoryRepository? = null,
) : ViewModel() {

    private data class CachedRangeSnapshot(
        val tracks: List<Track>,
        val artists: List<FollowedProfile>,
        val genres: List<GenreStat>,
        val dna: AudioDnaMetrics,
    )

    private val rangeCache = mutableMapOf<StatsTimeRange, CachedRangeSnapshot>()
    private var cachedRecentPlays: List<RecentPlayEntry> = emptyList()

    private val _uiState = MutableStateFlow(StatsUiState())
    val uiState: StateFlow<StatsUiState> = _uiState.asStateFlow()

    init {
        loadStats(StatsTimeRange.SHORT_TERM, forceRefresh = false)
        if (listeningHistoryRepository != null) {
            viewModelScope.launch {
                listeningHistoryRepository.sessions.collect { records ->
                    val recap = ListeningHistoryAnalytics.computeWeeklyRecap(records)
                    _uiState.update { it.copy(weeklyRecap = recap) }
                }
            }
        }
    }

    fun selectTimeRange(range: StatsTimeRange) {
        if (_uiState.value.selectedRange == range && _uiState.value.topTracks.isNotEmpty()) return
        _uiState.update { it.copy(selectedRange = range, errorMessage = null) }
        loadStats(range, forceRefresh = false)
    }

    fun selectRankingTab(tab: StatsRankingTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun refresh() {
        loadStats(_uiState.value.selectedRange, forceRefresh = true)
    }

    private fun loadStats(range: StatsTimeRange, forceRefresh: Boolean) {
        if (!forceRefresh) {
            val cached = rangeCache[range]
            if (cached != null) {
                _uiState.update {
                    it.copy(
                        selectedRange = range,
                        isLoading = false,
                        errorMessage = null,
                        topTracks = cached.tracks,
                        topArtists = cached.artists,
                        topGenres = cached.genres,
                        audioDna = cached.dna,
                        recentPlays = cachedRecentPlays,
                    )
                }
                return
            }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }

            val tracksDeferred = async { libraryRepository.topTracks(limit = 50, timeRange = range.apiValue) }
            val artistsDeferred = async { libraryRepository.topArtists(limit = 50, timeRange = range.apiValue) }
            val recentDeferred = async {
                if (cachedRecentPlays.isEmpty() || forceRefresh) {
                    libraryRepository.recentlyPlayedEntries(limit = 30)
                } else {
                    Result.success(cachedRecentPlays)
                }
            }

            val tracksResult = tracksDeferred.await()
            val artistsResult = artistsDeferred.await()
            val recentResult = recentDeferred.await()

            val tracks = tracksResult.getOrDefault(emptyList())
            val artists = artistsResult.getOrDefault(emptyList())
            val recents = recentResult.getOrDefault(cachedRecentPlays)
            if (recents.isNotEmpty()) {
                cachedRecentPlays = recents
                listeningHistoryRepository?.mergeSpotifyRecentPlays(recents)
            }

            if (tracks.isEmpty() && artists.isEmpty() && tracksResult.isFailure) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = currentAppStrings.errorText(tracksResult.exceptionOrNull(), currentAppStrings.browseTexts.statsLoadFailed)
                    )
                }
                return@launch
            }

            val genres = computeGenreDistribution(artists)
            val dna = computeAudioDna(tracks, artists)
            val snapshot = CachedRangeSnapshot(
                tracks = tracks,
                artists = artists,
                genres = genres,
                dna = dna,
            )
            rangeCache[range] = snapshot

            _uiState.update {
                it.copy(
                    selectedRange = range,
                    isLoading = false,
                    errorMessage = null,
                    topTracks = tracks,
                    topArtists = artists,
                    topGenres = genres,
                    audioDna = dna,
                    recentPlays = cachedRecentPlays,
                )
            }
        }
    }

    private fun computeGenreDistribution(artists: List<FollowedProfile>): List<GenreStat> {
        val counts = mutableMapOf<String, Int>()
        var totalMentions = 0
        for (artist in artists) {
            for (rawGenre in artist.genres) {
                val normalized = rawGenre.trim().lowercase(Locale.ROOT)
                if (normalized.isNotBlank()) {
                    counts[normalized] = (counts[normalized] ?: 0) + 1
                    totalMentions++
                }
            }
        }
        if (counts.isEmpty() || totalMentions == 0) return emptyList()
        val topEntries = counts.entries
            .sortedByDescending { it.value }
            .take(6)
        val topSum = topEntries.sumOf { it.value }.coerceAtLeast(1)
        return topEntries.map { (genre, count) ->
            val displayTitle = genre.split(" ", "-").joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
            }
            GenreStat(
                genreName = displayTitle,
                count = count,
                percentage = (count.toFloat() / topSum.toFloat()).coerceIn(0.04f, 1f),
            )
        }
    }

    private fun computeAudioDna(
        tracks: List<Track>,
        artists: List<FollowedProfile>,
    ): AudioDnaMetrics {
        val avgDuration = if (tracks.isNotEmpty()) {
            tracks.sumOf { it.durationMs } / tracks.size
        } else 0L

        val totalMinutes = (tracks.sumOf { it.durationMs } / 60_000L).toInt()
        val uniqueArtists = tracks.flatMap { it.artists }.map { it.lowercase(Locale.ROOT) }.distinct().size

        val trackPops = tracks.mapNotNull { it.popularity }
        val artistPops = artists.mapNotNull { it.popularity }
        val combinedPops = trackPops + artistPops
        val mainstream = if (combinedPops.isNotEmpty()) {
            combinedPops.average().roundToInt().coerceIn(1, 100)
        } else 64

        val vibe = when {
            mainstream < 42 -> MusicVibe.UNDERGROUND
            mainstream <= 72 -> MusicVibe.CURATED
            else -> MusicVibe.MAINSTREAM
        }

        return AudioDnaMetrics(
            averageDurationMs = avgDuration,
            mainstreamIndex = mainstream,
            vibe = vibe,
            uniqueArtistsCount = uniqueArtists,
            totalListeningMinutesTop50 = totalMinutes,
        )
    }

    companion object {
        fun factory(
            libraryRepository: LibraryRepository,
            listeningHistoryRepository: ListeningHistoryRepository? = null,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    StatsViewModel(libraryRepository, listeningHistoryRepository) as T
            }
    }
}
