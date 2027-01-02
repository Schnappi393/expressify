package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotify.expressive.data.search.SearchFilterCategory
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.domain.search.SearchKind
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.searchTexts
import com.spotify.expressive.ui.search.LoadMoreState
import com.spotify.expressive.ui.search.SearchScreen
import com.spotify.expressive.ui.search.SearchViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Nachladen beim Scrollen und Filter nach Jahr und Genre, mit Beispieldaten. */
@RunWith(AndroidJUnit4::class)
class SearchResultsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var viewModel: SearchViewModel
    private val state get() = viewModel.uiState.value
    private val texts get() = currentAppStrings.searchTexts

    private fun start() = DemoApp(compose).also { app ->
        viewModel = SearchViewModel(app.library)
        app.show {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            SearchScreen(
                uiState = uiState,
                currentPlayingTrackUri = null,
                isPlaying = false,
                bottomContentPadding = 0.dp,
                onQueryChange = viewModel::onQueryChange,
                onClearQuery = viewModel::clearQuery,
                onPlayTrack = { _, _ -> },
                onToggleLike = {},
                onPlayAlbum = {},
                onPlayPlaylist = {},
                onOpenPlaylist = {},
                onRefresh = viewModel::refresh,
                onSelectFilter = viewModel::setFilter,
                onSelectYears = viewModel::setYears,
                onSelectGenre = viewModel::setGenre,
                onLoadMore = viewModel::loadMore,
                onRetryLoadMore = viewModel::retryLoadMore,
            )
        }
    }

    private fun DemoApp.search(text: String) {
        compose.runOnUiThread { viewModel.onQueryChange(text) }
        waitFor("Treffer für „$text“") { !state.isLoading && !state.results.isEmpty }
        settle()
    }

    private fun DemoApp.scrollToIndex(index: Int) {
        compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(index)
        settle()
    }

    @Test
    fun scrollingLoadsMoreOfTheChosenKindAndErrorsCanBeRetried() {
        val app = start()
        app.search("a")
        app.tapDescription("${currentAppStrings.browseTexts.showAll}: ${currentAppStrings.songs}")
        assertEquals(SearchFilterCategory.TRACKS, state.activeFilter)
        app.settle()
        assertEquals("ohne Scrollen keine Abfrage", listOf("a" to 0), app.library.searches.toList())

        app.library.failsToLoadMoreResults = true
        app.scrollToIndex(10)
        app.waitFor("Fehlerzeile") { state.loadMore[SearchKind.TRACKS] is LoadMoreState.Failed }
        assertEquals(10, state.results.tracks.size)
        app.library.failsToLoadMoreResults = false
        app.tapText(currentAppStrings.retry)
        app.waitFor("zweite Seite") { state.results.tracks.size == 20 }

        app.settle()
        assertEquals(listOf("a" to 0, "a" to 10, "a" to 10), app.library.searches.toList())
        app.scrollToIndex(20)
        app.waitFor("dritte Seite") { state.results.tracks.size == 30 }
        assertEquals("a" to 20, app.library.searches.last())
        assertTrue(app.library.searches.size == 4)
    }

    @Test
    fun yearAndGenreFilterTheSearchAndCanBeRemoved() {
        val app = start()
        app.search("a")
        app.tapText(texts.filterYear)
        app.tapLastText(texts.decade.fill("year" to 2000))
        app.waitFor("Suche im Jahrzehnt") { app.library.searches.last().first == "a year:2000-2009" && !state.isLoading }
        assertTrue(state.results.tracks.all { it.releaseYear!!.toInt() in 2000..2009 })
        app.waitForText(texts.hintYear)
        assertTrue(SearchFilterCategory.PLAYLISTS !in state.availableCategories)

        app.tapText(texts.filterGenre)
        app.tapLastText(texts.genreName(com.spotify.expressive.domain.search.MusicGenre.POP))
        app.waitFor("Suche im Genre") { app.library.searches.last().first == "a year:2000-2009 genre:\"pop\"" }

        app.tapDescription(texts.removeYear)
        app.waitFor("Jahr entfernt") { app.library.searches.last().first == "a genre:\"pop\"" }
        app.tapDescription(texts.removeGenre)
        app.waitFor("beide entfernt") { app.library.searches.last().first == "a" && !state.isLoading }
        assertEquals(SearchKind.entries.size + 1, state.availableCategories.size)
    }
}
