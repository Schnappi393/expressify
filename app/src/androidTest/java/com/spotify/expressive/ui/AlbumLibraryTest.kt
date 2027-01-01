package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.support
import com.spotify.expressive.ui.search.SearchViewModel
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Alben speichern und der Bereich „Deine Alben“ in der kompletten Oberfläche mit Beispieldaten. */
@RunWith(AndroidJUnit4::class)
class AlbumLibraryTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val texts get() = currentAppStrings.featureTexts

    private fun DemoApp.openLibrary() = tapDescription(currentAppStrings.navLibrary)

    /** Öffnet die Seite des Albums, aus dem der Song mit dieser Nummer stammt. */
    private fun DemoApp.openAlbumOfTrack(index: Int) {
        player.applyOptimisticTrack(data.tracks[index])
        openPlayer()
        tapDescription(currentAppStrings.playerTexts.moreOptions)
        tapText(texts.goToAlbum)
    }

    @Test
    fun savedAlbumAppearsFirstInTheLibrary() {
        val app = DemoApp(compose).apply { start() }
        val album = app.data.albums[5]
        app.openAlbumOfTrack(5)
        app.tapDescription(texts.saveAlbum)
        app.waitForDescription(texts.removeAlbum)
        assertTrue(app.isShown(currentAppStrings.browseTexts.saved))
        assertEquals(album.id, app.library.savedAlbums.value.first().id)

        app.back()
        app.openLibrary()
        app.scrollTo("${texts.yourAlbums} (4)")
        assertTrue(app.isShown(album.name))
    }

    @Test
    fun albumOpensFromTheLibraryAndDisappearsAfterRemoving() {
        val app = DemoApp(compose).apply { start() }
        val album = app.data.albums.first()
        app.openLibrary()
        app.scrollTo("${texts.yourAlbums} (3)")
        app.tapText(album.name)
        app.tapDescription(texts.removeAlbum)
        app.waitForDescription(texts.saveAlbum)

        app.back()
        app.waitForText("${texts.yourAlbums} (2)")
        assertFalse(app.isShown(album.name))
    }

    @Test
    fun albumsAreAlsoInTheTabletLibrary() {
        val app = DemoApp(compose).apply { start(isTablet = true) }
        app.openLibrary()
        app.scrollTo("${texts.yourAlbums} (3)")
        app.tapText(app.data.albums.first().name)
        app.waitForDescription(texts.removeAlbum)
        app.back()
        app.waitForText("${texts.yourAlbums} (3)")
    }

    @Test
    fun rejectedSavingIsUndoneAndReported() {
        val app = DemoApp(compose).apply { start() }
        app.library.failsToSaveAlbums = true
        app.openAlbumOfTrack(5)
        app.tapDescription(texts.saveAlbum)
        app.waitForText(currentAppStrings.support.errorNoConnection)
        app.waitForDescription(texts.saveAlbum)
        assertEquals(3, app.library.savedAlbums.value.size)
    }

    @Test
    fun librarySearchDoesNotWaitForTheAlbums() {
        val app = DemoApp(compose)
        val allPagesLoaded = CompletableDeferred<Unit>()
        var refreshes = 0
        app.library.onRefreshAlbums = {
            refreshes++
            allPagesLoaded.await()
        }
        val late = app.data.albums[5]
        val viewModel = SearchViewModel(app.library)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            viewModel.toggleLibraryOnlyMode()
            viewModel.onQueryChange(late.name.dropLast(1))
        }
        app.waitFor("Ergebnis ohne die Alben") { viewModel.uiState.value.run { !isLoading && likedTrackIds.isNotEmpty() } }
        assertFalse(late in viewModel.uiState.value.results.albums)

        InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel.onQueryChange(late.name) }
        app.waitFor("zweites Ergebnis") { !viewModel.uiState.value.isLoading }
        assertEquals("Tippen startet keinen neuen Abgleich", 1, refreshes)
        assertFalse(allPagesLoaded.isCompleted)

        app.library.savedAlbums.value += late
        app.waitFor("nachgeladenes Album") { late in viewModel.uiState.value.results.albums }
    }

    @Test
    fun emptySectionIsHiddenButCanStillBeSorted() {
        val app = DemoApp(compose).apply { start() }
        app.library.savedAlbums.value = emptyList()
        app.openLibrary()
        app.tapText(currentAppStrings.view)
        app.waitForText(texts.savedAlbums)
        assertTrue(app.isShown(texts.yourAlbums))
        assertFalse(app.isShown("${texts.yourAlbums} (0)"))
    }
}
