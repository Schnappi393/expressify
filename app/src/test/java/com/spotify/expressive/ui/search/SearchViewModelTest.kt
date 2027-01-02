package com.spotify.expressive.ui.search

import com.spotify.expressive.data.repository.FakeLibraryRepository
import com.spotify.expressive.data.search.SearchFilterCategory
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.Page
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.SearchResults
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.SearchHistory
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.domain.search.SearchFilters
import com.spotify.expressive.domain.search.SearchKind
import com.spotify.expressive.domain.search.YearRange
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SearchViewModelTest {

    private val eighties = YearRange(1980, 1989)

    private class Request(val query: String, val kinds: Set<SearchKind>, val offset: Int) {
        val result = CompletableDeferred<Result<SearchResults>>()
        fun answer(results: SearchResults) = result.complete(Result.success(results))
        fun fail(error: Throwable = IOException()) = result.complete(Result.failure(error))
    }

    /** Antwortet erst, wenn der Test es will. Wie im echten Netz kann eine Antwort noch kommen, obwohl schon abgebrochen wurde. */
    private class Spotify : LibraryRepository by FakeLibraryRepository() {
        val requests = mutableListOf<Request>()
        var likedTracks = emptyList<Track>()
        val likedIds = mutableSetOf<String>()
        override val savedAlbums = MutableStateFlow(emptyList<Album>())
        override val likedChanges = MutableSharedFlow<Pair<String, Boolean>>()

        override suspend fun search(query: String, kinds: Set<SearchKind>, offset: Int): Result<SearchResults> {
            val request = Request(query, kinds, offset).also { requests += it }
            return withContext(NonCancellable) { request.result.await() }
        }

        override suspend fun likedTracks(offset: Int, limit: Int): Result<Page<Track>> =
            Result.success(Page(if (offset == 0) likedTracks else emptyList(), total = likedTracks.size, nextOffset = null))
        override suspend fun followedProfiles(): Result<List<FollowedProfile>> = Result.success(emptyList())
        override suspend fun savedShows(offset: Int, limit: Int): Result<Page<PodcastShow>> = Result.success(Page(emptyList(), total = 0, nextOffset = null))
        override suspend fun savedEpisodes(offset: Int, limit: Int): Result<Page<PodcastEpisode>> = Result.success(Page(emptyList(), total = 0, nextOffset = null))
        override suspend fun refreshSavedAlbums(force: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun isLiked(trackIds: List<String>): Result<List<Boolean>> = Result.success(trackIds.map { it in likedIds })
    }

    private class History : SearchHistory {
        override val history = MutableStateFlow(emptyList<String>())
        override suspend fun addQuery(query: String) { history.value = listOf(query) + (history.value - query) }
        override suspend fun removeQuery(query: String) { history.value -= query }
        override suspend fun clearHistory() { history.value = emptyList() }
    }

    private class Setup(val viewModel: SearchViewModel, val spotify: Spotify, val history: History) {
        val state get() = viewModel.uiState.value
        val requests get() = spotify.requests
        val trackIds get() = state.results.tracks.map { it.id }

        suspend fun waitFor(condition: () -> Boolean) = withTimeout(5_000L) { while (!condition()) delay(1L) }

        /** Lange genug, dass eine unerwünschte Abfrage schon unterwegs wäre. */
        suspend fun settle() = delay(TYPING_PAUSE_MS * 4)

        suspend fun search(text: String, results: SearchResults) {
            val before = requests.size
            viewModel.onQueryChange(text)
            waitFor { requests.size == before + 1 }
            requests.last().answer(results)
            waitFor { !state.isLoading }
        }

        suspend fun loadMoreTracks(): Request {
            val before = requests.size
            viewModel.loadMore()
            waitFor { requests.size == before + 1 }
            return requests.last()
        }
    }

    private fun test(block: suspend Setup.() -> Unit) = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        val spotify = Spotify()
        val history = History()
        val setup = Setup(SearchViewModel(spotify, history, TYPING_PAUSE_MS, scope), spotify, history)
        try {
            setup.block()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun fastTypingAsksOnlyOnce() = test {
        listOf("n", "ne", "nen", "nena").forEach {
            viewModel.onQueryChange(it)
            assertTrue("Platzhalter statt „keine Treffer“", state.isLoading)
        }
        waitFor { requests.isNotEmpty() }
        requests.single().answer(tracks("a"))
        waitFor { !state.isLoading }
        settle()

        assertEquals("nena", requests.single().query)
        assertEquals(SearchKind.entries.toSet(), requests.single().kinds)
        assertEquals(listOf("a"), trackIds)
        assertEquals(listOf("nena"), history.history.value)
    }

    @Test
    fun lateAnswerNeverReachesTheNextSearch() = test {
        viewModel.onQueryChange("alt")
        waitFor { requests.size == 1 }
        viewModel.onQueryChange("neu")
        waitFor { requests.size == 2 }
        requests[0].answer(tracks("alt"))
        settle()
        assertTrue(state.isLoading)
        assertTrue(state.results.isEmpty)

        requests[1].answer(tracks("neu"))
        waitFor { !state.isLoading }
        settle()
        assertEquals(listOf("neu"), trackIds)
        assertEquals("nur was wirklich gesucht wurde", listOf("neu"), history.history.value)
    }

    @Test
    fun spacesDoNotSearchAgainAndReturningShowsTheOldResults() = test {
        search("nena", tracks("a"))
        viewModel.onQueryChange("nena ")
        settle()
        assertEquals(1, requests.size)

        viewModel.onQueryChange("nenas")
        viewModel.onQueryChange("nena")
        settle()
        assertEquals(1, requests.size)
        assertFalse(state.isLoading)
        assertEquals(listOf("a"), trackIds)
    }

    @Test
    fun filterChangeWhileLoadingStartsOver() = test {
        viewModel.onQueryChange("nena")
        waitFor { requests.size == 1 }
        viewModel.setYears(eighties)
        waitFor { requests.size == 2 }
        requests[0].answer(tracks("ohne Filter"))
        settle()
        assertTrue(state.results.isEmpty)

        assertEquals("nena year:1980-1989", requests[1].query)
        assertEquals(setOf(SearchKind.TRACKS, SearchKind.ARTISTS, SearchKind.ALBUMS), requests[1].kinds)
        requests[1].answer(tracks("mit Filter"))
        waitFor { !state.isLoading }
        assertEquals(listOf("mit Filter"), trackIds)
    }

    @Test
    fun filterChangeWhileLoadingMoreDropsTheOldPage() = test {
        search("nena", tracks("a", next = 10))
        viewModel.setFilter(SearchFilterCategory.TRACKS)
        val oldPage = loadMoreTracks()
        viewModel.setGenre("rock")
        assertTrue(state.loadMore.isEmpty())
        waitFor { requests.size == 3 }
        oldPage.answer(tracks("alte Seite", next = 20))
        requests[2].answer(tracks("rock", next = 10))
        waitFor { !state.isLoading }
        settle()

        assertEquals(listOf("rock"), trackIds)
        assertEquals(mapOf(SearchKind.TRACKS to 10), state.results.nextOffsets)
        assertEquals("""nena genre:"rock"""", requests[2].query)
        assertEquals(3, requests.size)
    }

    @Test
    fun moreIsLoadedOnlyForTheChosenKind() = test {
        spotify.likedIds += "c"
        search("nena", tracks("a", "b", next = 10).copy(nextOffsets = mapOf(SearchKind.TRACKS to 10, SearchKind.ALBUMS to 10)))
        viewModel.loadMore()
        settle()
        assertEquals("in „Alle“ nichts", 1, requests.size)

        val top = state.topResult
        val order = state.orderedCategories
        viewModel.setFilter(SearchFilterCategory.TRACKS)
        settle()
        assertEquals("ohne Scrollen nichts", 1, requests.size)
        val page = loadMoreTracks()
        viewModel.loadMore()
        settle()
        assertEquals("nicht doppelt", 2, requests.size)
        assertEquals(setOf(SearchKind.TRACKS), page.kinds)
        assertEquals(10, page.offset)
        assertEquals(LoadMoreState.Loading, state.loadMore[SearchKind.TRACKS])

        page.answer(tracks("b", "c", next = 20))
        waitFor { state.loadMore.isEmpty() }
        assertEquals(listOf("a", "b", "c"), trackIds)
        assertEquals(setOf("c"), state.likedTrackIds)
        assertEquals(top, state.topResult)
        assertEquals(order, state.orderedCategories)
        assertEquals(mapOf(SearchKind.TRACKS to 20, SearchKind.ALBUMS to 10), state.results.nextOffsets)
    }

    @Test
    fun failedPageKeepsResultsUntilRetried() = test {
        search("nena", tracks("a", next = 10))
        viewModel.setFilter(SearchFilterCategory.TRACKS)
        loadMoreTracks().fail()
        waitFor { state.loadMore[SearchKind.TRACKS] is LoadMoreState.Failed }
        assertEquals(listOf("a"), trackIds)
        assertNull("nur die Zeile am Ende meldet es", state.errorMessage)

        viewModel.loadMore()
        settle()
        assertEquals("Scrollen versucht es nicht erneut", 2, requests.size)
        viewModel.retryLoadMore()
        waitFor { requests.size == 3 }
        assertEquals(10, requests[2].offset)
        requests[2].answer(tracks("b"))
        waitFor { state.loadMore.isEmpty() }
        assertEquals(listOf("a", "b"), trackIds)
    }

    @Test
    fun exhaustedQuotaIsSaidAndStops() = test {
        search("nena", tracks("a", next = 10))
        viewModel.setFilter(SearchFilterCategory.TRACKS)
        loadMoreTracks().fail(UserMessageException("Limit erreicht"))
        waitFor { state.loadMore.isNotEmpty() && state.loadMore[SearchKind.TRACKS] != LoadMoreState.Loading }
        assertEquals(LoadMoreState.Failed("Limit erreicht"), state.loadMore[SearchKind.TRACKS])
        viewModel.loadMore()
        settle()
        assertEquals(2, requests.size)
    }

    @Test
    fun endIsRecognized() = test {
        search("nena", tracks("a", next = 10))
        viewModel.setFilter(SearchFilterCategory.TRACKS)
        assertTrue(state.canLoadMore)
        loadMoreTracks().answer(tracks("b"))
        waitFor { state.loadMore.isEmpty() }
        assertFalse(state.canLoadMore)
        viewModel.loadMore()
        viewModel.retryLoadMore()
        settle()
        assertEquals(2, requests.size)
    }

    @Test
    fun pagesWithoutAnythingNewAreSkippedButNotForever() = test {
        search("nena", tracks("a", next = 10))
        viewModel.setFilter(SearchFilterCategory.TRACKS)
        viewModel.loadMore()
        (1..3).forEach { page ->
            waitFor { requests.size == page + 1 }
            assertEquals(page * 10, requests.last().offset)
            requests.last().answer(tracks("a", next = (page + 1) * 10))
        }
        waitFor { state.loadMore.isEmpty() }
        settle()
        assertEquals(4, requests.size)
        assertEquals(listOf("a"), trackIds)
        assertTrue("auf Wunsch geht es weiter", state.canLoadMore)
    }

    @Test
    fun filtersSearchWithoutTextAndStayOutOfTheHistory() = test {
        assertFalse(state.hasSearch)
        viewModel.setYears(eighties)
        waitFor { requests.size == 1 }
        assertEquals("year:1980-1989", requests[0].query)
        requests[0].answer(tracks("a"))
        waitFor { !state.isLoading }
        assertEquals(listOf("a"), trackIds)
        assertNull("ohne Suchtext kein bester Treffer", state.topResult)

        viewModel.setYears(null)
        assertFalse("zurück zur Startansicht", state.hasSearch)
        assertFalse(state.isLoading)
        assertTrue(state.results.isEmpty)
        settle()
        assertEquals(1, requests.size)
        assertTrue(history.history.value.isEmpty())
    }

    @Test
    fun kindsWithoutTheFilterDisappear() = test {
        search("nena", tracks("a"))
        viewModel.setFilter(SearchFilterCategory.PLAYLISTS)
        viewModel.setYears(eighties)
        assertEquals("Playlists haben kein Jahr", SearchFilterCategory.ALL, state.activeFilter)
        viewModel.setFilter(SearchFilterCategory.ALBUMS)
        viewModel.setGenre("rock")
        assertEquals(SearchFilterCategory.ALL, state.activeFilter)
        assertEquals(listOf(SearchFilterCategory.ALL, SearchFilterCategory.TRACKS, SearchFilterCategory.ARTISTS), state.availableCategories)
        viewModel.setFilter(SearchFilterCategory.SHOWS)
        assertEquals(SearchFilterCategory.ALL, state.activeFilter)
    }

    @Test
    fun ownLibraryIgnoresFiltersUntilSpotifyIsAskedAgain() = test {
        spotify.likedTracks = tracks("eigener Song").tracks
        viewModel.setGenre("rock")
        waitFor { requests.size == 1 }
        viewModel.toggleLibraryOnlyMode()
        assertFalse("ohne Suchtext gibt es hier nichts zu suchen", state.hasSearch)
        viewModel.onQueryChange("song")
        waitFor { !state.isLoading }
        assertEquals(listOf("eigener Song"), trackIds)
        assertEquals(SearchFilterCategory.entries, state.availableCategories)
        assertFalse(state.canLoadMore)
        assertEquals("keine Abfrage an Spotify", 1, requests.size)
        assertEquals(SearchFilters(genre = "rock"), state.filters)

        viewModel.setFilter(SearchFilterCategory.EPISODES)
        viewModel.toggleLibraryOnlyMode()
        waitFor { requests.size == 2 }
        assertEquals("""song genre:"rock"""", requests[1].query)
        assertEquals(SearchFilterCategory.ALL, state.activeFilter)
    }

    @Test
    fun failedRefreshKeepsResultsButAFailedSearchDoesNot() = test {
        search("nena", tracks("a"))
        viewModel.refresh()
        waitFor { requests.size == 2 }
        assertTrue(state.isRefreshing)
        requests[1].fail()
        waitFor { !state.isRefreshing }
        assertEquals(listOf("a"), trackIds)

        viewModel.onQueryChange("falco")
        waitFor { requests.size == 3 }
        requests[2].fail()
        waitFor { !state.isLoading }
        assertTrue("nie fremde Treffer unter der neuen Eingabe", state.results.isEmpty)
        assertTrue(state.errorMessage != null)

        viewModel.refresh()
        waitFor { requests.size == 4 }
        assertTrue(state.isLoading)
        requests[3].answer(tracks("b"))
        waitFor { !state.isLoading }
        assertEquals(listOf("b"), trackIds)
        assertNull(state.errorMessage)
    }

    @Test
    fun refreshStartsAgainWithTheFirstPage() = test {
        search("nena", tracks("a", next = 10))
        viewModel.setFilter(SearchFilterCategory.TRACKS)
        val page = loadMoreTracks()
        viewModel.refresh()
        waitFor { requests.size == 3 }
        page.answer(tracks("zu spät", next = 20))
        requests[2].answer(tracks("neu", next = 10))
        waitFor { !state.isRefreshing }
        settle()
        assertEquals(listOf("neu"), trackIds)
        assertEquals(0, requests[2].offset)
        assertEquals(mapOf(SearchKind.TRACKS to 10), state.results.nextOffsets)
    }

    private companion object {
        const val TYPING_PAUSE_MS = 15L

        fun tracks(vararg ids: String, next: Int? = null) = SearchResults(
            tracks = ids.map { id ->
                Track(
                    id = id,
                    uri = "spotify:track:$id",
                    name = id,
                    artists = listOf("Band"),
                    albumName = "Album",
                    albumUri = null,
                    imageUrl = null,
                    durationMs = 1_000L,
                    explicit = false,
                )
            },
            nextOffsets = if (next == null) emptyMap() else mapOf(SearchKind.TRACKS to next),
        )
    }
}
