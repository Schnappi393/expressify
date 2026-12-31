package com.spotify.expressive.ui.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.navigation.ArtistDiscographyRoute
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class DiscographyCategoryFilter {
    ALL,
    ALBUMS,
    SINGLES,
    COMPILATIONS,
}

@Immutable
data class ArtistDiscographyUiState(
    val artistId: String = "",
    val artistName: String = "",
    val artistImageUrl: String? = null,
    val selectedFilter: DiscographyCategoryFilter = DiscographyCategoryFilter.ALL,
    val allReleases: List<Album> = emptyList(),
    val filteredReleases: List<Album> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
) {
    fun countFor(filter: DiscographyCategoryFilter): Int = when (filter) {
        DiscographyCategoryFilter.ALL -> allReleases.size
        DiscographyCategoryFilter.ALBUMS -> allReleases.count { it.albumType == "album" }
        DiscographyCategoryFilter.SINGLES -> allReleases.count { it.albumType == "single" || it.albumType == "ep" }
        DiscographyCategoryFilter.COMPILATIONS -> allReleases.count { it.albumType == "compilation" }
    }
}

class ArtistDiscographyViewModel(
    private val route: ArtistDiscographyRoute,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ArtistDiscographyUiState(
            artistId = route.artistId,
            artistName = route.artistName,
            artistImageUrl = route.artistImageUrl,
        ),
    )
    val uiState: StateFlow<ArtistDiscographyUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        load(isUserRefresh = false)
    }

    fun selectFilter(filter: DiscographyCategoryFilter) {
        _uiState.update { current ->
            current.copy(
                selectedFilter = filter,
                filteredReleases = applyFilter(current.allReleases, filter),
            )
        }
    }

    fun refresh() = load(isUserRefresh = true)

    fun load(isUserRefresh: Boolean = false) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val hasData = _uiState.value.allReleases.isNotEmpty()
            _uiState.update {
                it.copy(
                    isLoading = !hasData && !isUserRefresh,
                    isRefreshing = isUserRefresh,
                    errorMessage = null,
                )
            }

            val accumulated = mutableListOf<Album>()
            var nextOffset: Int? = 0
            var lastError: Throwable? = null
            var pagesLoaded = 0

            while (nextOffset != null && pagesLoaded < MAX_PAGES && !QuotaManager.isQuotaExceeded) {
                val result = libraryRepository.artistAlbums(
                    artistId = route.artistId,
                    includeGroups = "album,single,compilation",
                    offset = nextOffset,
                    limit = 50,
                )
                val page = result.getOrNull()
                if (page == null) {
                    lastError = result.exceptionOrNull()
                    break
                }
                if (page.items.isEmpty()) break
                accumulated.addAll(page.items)
                pagesLoaded++

                val sortedSnapshot = deduplicateAndSort(accumulated)
                _uiState.update { current ->
                    current.copy(
                        isLoading = false,
                        allReleases = sortedSnapshot,
                        filteredReleases = applyFilter(sortedSnapshot, current.selectedFilter),
                        errorMessage = null,
                    )
                }
                nextOffset = page.nextOffset
            }

            val finalSorted = deduplicateAndSort(accumulated)
            _uiState.update { current ->
                val effectiveAll = if (finalSorted.isNotEmpty()) finalSorted else current.allReleases
                current.copy(
                    isLoading = false,
                    isRefreshing = false,
                    allReleases = effectiveAll,
                    filteredReleases = applyFilter(effectiveAll, current.selectedFilter),
                    errorMessage = if (effectiveAll.isEmpty()) {
                        currentAppStrings.errorText(lastError, currentAppStrings.browseTexts.discographyLoadFailed)
                    } else null,
                )
            }
        }
    }

    private fun deduplicateAndSort(items: List<Album>): List<Album> {
        if (items.isEmpty()) return emptyList()
        return items
            .distinctBy { "${it.name.trim().lowercase(Locale.ROOT)}_${it.albumType.lowercase(Locale.ROOT)}" }
            .sortedWith(
                compareByDescending<Album> { normalizeReleaseDate(it.releaseDate ?: it.releaseYear) }
                    .thenBy { it.name.trim().lowercase(Locale.ROOT) },
            )
            .toList()
    }

    private fun applyFilter(releases: List<Album>, filter: DiscographyCategoryFilter): List<Album> = when (filter) {
        DiscographyCategoryFilter.ALL -> releases.toList()
        DiscographyCategoryFilter.ALBUMS -> releases.filter { it.albumType == "album" }.toList()
        DiscographyCategoryFilter.SINGLES -> releases.filter { it.albumType == "single" || it.albumType == "ep" }.toList()
        DiscographyCategoryFilter.COMPILATIONS -> releases.filter { it.albumType == "compilation" }.toList()
    }

    private fun normalizeReleaseDate(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return "0000-00-00"
        return when {
            trimmed.length == 4 && trimmed.all { it.isDigit() } -> "$trimmed-01-01"
            trimmed.length == 7 && trimmed[4] == '-' -> "$trimmed-01"
            else -> trimmed
        }
    }

    companion object {
        private const val MAX_PAGES = 8

        fun factory(
            route: ArtistDiscographyRoute,
            libraryRepository: LibraryRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ArtistDiscographyViewModel(route, libraryRepository) as T
        }
    }
}
