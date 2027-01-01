package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.playlistCareTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.support
import com.spotify.expressive.ui.library.MostPlayedIndex
import com.spotify.expressive.ui.library.PlaylistOrderDialogs
import com.spotify.expressive.ui.library.PlaylistOrderQuestion
import com.spotify.expressive.ui.library.PlaylistOrderUiState
import com.spotify.expressive.ui.library.PlaylistSortOption
import com.spotify.expressive.ui.library.PlaylistTrackSorter
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** „Reihenfolge in Spotify speichern“ mit Beispieldaten. */
@RunWith(AndroidJUnit4::class)
class PlaylistOrderTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val texts get() = currentAppStrings.playlistCareTexts
    private val settings =
        (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SpotifyApplication).container.settingsRepository

    @After
    fun resetSorting() = settings.setPlaylistSortOption(ID, PlaylistSortOption.DEFAULT.name)

    private fun DemoApp.openSorted(option: PlaylistSortOption) = apply {
        settings.setPlaylistSortOption(ID, option.name)
        start()
        share("https://spotify.link/playlist-$ID")
        waitForSorting(option)
    }

    private fun DemoApp.waitForSorting(option: PlaylistSortOption) =
        waitForDescription(currentAppStrings.playlistTexts.run { sortWith.fill("option" to sortShortLabel(option)) })

    private fun DemoApp.openMenu() = tapDescription(currentAppStrings.playlistTexts.playlistOptions)

    private fun DemoApp.askToSave() {
        openMenu()
        tapText(texts.saveOrder)
    }

    private fun DemoApp.songs(id: String = ID): List<Track> = runBlocking {
        library.playlistTracks(id, offset = 0, limit = 200, forceRefresh = true).getOrThrow().items
    }

    private fun assertNotShortened(text: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertFalse("„$text“ ist gekürzt", layouts.single().isLineEllipsized(0))
    }

    private fun sorted(tracks: List<Track>, option: PlaylistSortOption) =
        PlaylistTrackSorter.sort(tracks, option, isLikedSongs = false) { MostPlayedIndex() }

    private val DemoApp.name get() = data.playlists.first { it.id == ID }.name

    @Test
    fun orderIsSavedAfterTheQuestion() {
        val app = DemoApp(compose).apply { library.localFileCount = 2 }.openSorted(PlaylistSortOption.RELEASE_YEAR_ASC)
        val before = app.songs()
        val sorted = sorted(before, PlaylistSortOption.RELEASE_YEAR_ASC)
        assertNotEquals(before, sorted)

        app.askToSave()
        app.waitForText(texts.saveOrderTitle)
        assertTrue(app.isShown(texts.visibleToAll))
        assertTrue(app.isShown(texts.hiddenEntries(2)))
        assertEquals("vor der Antwort passiert nichts", before, app.songs())
        app.tapText(texts.saveHere)
        app.waitForText(texts.orderSaved.fill("name" to app.name))
        assertEquals(sorted, app.songs())
        app.waitForSorting(PlaylistSortOption.DEFAULT)
        app.waitFor("gespeicherte Sortierung") { settings.getPlaylistSortOption(ID) == PlaylistSortOption.DEFAULT.name }

        app.openMenu()
        assertFalse("nichts mehr zu speichern", app.isShown(texts.saveOrder))
    }

    @Test
    fun stoppedSavingCanBeContinuedFromAnotherPage() {
        val app = DemoApp(compose).apply { library.orderStepMs = 500L }.openSorted(PlaylistSortOption.TITLE_ASC)
        val before = app.songs()
        app.askToSave()
        app.tapText(texts.saveHere)
        app.waitForText(texts.savingOrder)
        assertNotShortened(texts.savingOrder)
        app.waitFor("erster Schritt") { (app.orderSaver.run.value?.doneSteps ?: 0) > 0 }
        app.openMenu()
        assertFalse("gesperrt", app.isShown(currentAppStrings.playlistTexts.editPlaylist))
        assertFalse("die Liste der Seite kann gerade lückenhaft sein", app.isShown(currentAppStrings.playlistTexts.duplicatePlaylist))
        assertFalse(app.isShown(texts.saveOrder))
        app.backInFrontWindow()

        app.tapText(currentAppStrings.cancel)
        app.waitForText(texts.orderStopped.fill("name" to app.name))
        assertTrue(app.isShown(texts.partlySorted))
        app.tapText(currentAppStrings.support.close)
        assertEquals("kein Song fehlt", before.sortedBy { it.id }, app.songs().sortedBy { it.id })
        assertNotEquals(before, app.songs())

        app.library.orderStepMs = 50L
        app.askToSave()
        app.tapText(texts.saveHere)
        app.back()
        app.waitForText(texts.orderSaved.fill("name" to app.name))
        assertEquals(sorted(before, PlaylistSortOption.TITLE_ASC), app.songs())
    }

    @Test
    fun failureTellsThatNoSongIsMissing() {
        val app = DemoApp(compose).apply { library.failingOrderStep = 3 }.openSorted(PlaylistSortOption.ARTIST_ASC)
        val before = app.songs()
        app.askToSave()
        app.tapText(texts.saveHere)
        app.waitForText(texts.orderFailed.fill("name" to app.name))
        assertEquals(before.sortedBy { it.id }, app.songs().sortedBy { it.id })
        app.tapText(currentAppStrings.support.close)
        app.waitForSorting(PlaylistSortOption.ARTIST_ASC)
        app.openMenu()
        app.waitForText(texts.saveOrder)
    }

    @Test
    fun changingTheSortingEndsMovingSongs() {
        val app = DemoApp(compose).openSorted(PlaylistSortOption.DEFAULT)
        app.openMenu()
        app.tapText(currentAppStrings.playlistTexts.reorderSongs)
        app.waitForDescription(currentAppStrings.playlistTexts.moveUp)
        settings.setPlaylistSortOption(ID, PlaylistSortOption.TITLE_ASC.name)
        app.waitForSorting(PlaylistSortOption.TITLE_ASC)
        app.settle()
        assertFalse("Die Pfeile träfen jetzt andere Songs", app.isDescribed(currentAppStrings.playlistTexts.moveUp))
    }

    @Test
    fun newPlaylistLeavesTheOldOneAlone() {
        val app = DemoApp(compose).openSorted(PlaylistSortOption.TITLE_ASC)
        val before = app.songs()
        app.askToSave()
        app.tapText(texts.saveAsNew)
        app.waitForText(currentAppStrings.playerTexts.createdName.fill("name" to app.name))
        assertEquals(before, app.songs())
        val known = app.data.playlists.map { it.id }
        val copy = runBlocking { app.library.playlists(0, 50).getOrThrow().items.single { it.id !in known } }
        assertEquals(sorted(before, PlaylistSortOption.TITLE_ASC), app.songs(copy.id))
        // Die neue Seite ist offen; dort gilt die Reihenfolge ohne Sortierung
        app.waitForSorting(PlaylistSortOption.DEFAULT)
    }

    @Test
    fun sortedPlaylistIsSaidToBeSorted() {
        // Die Beispielsongs stehen schon nach Datum
        val app = DemoApp(compose).openSorted(PlaylistSortOption.RECENTLY_ADDED)
        app.askToSave()
        app.waitForText(texts.alreadySorted)
        assertFalse(app.isShown(texts.saveOrderTitle))
    }

    @Test
    fun tooManyStepsLeaveOnlyTheNewPlaylist() {
        val app = DemoApp(compose)
        app.show {
            PlaylistOrderDialogs(
                uiState = PlaylistOrderUiState(question = PlaylistOrderQuestion(PlaylistSortOption.TITLE_ASC, stepCount = 412, hiddenCount = 0)),
                playlistName = "Mix",
                onSaveHere = {},
                onSaveAsNew = {},
                onDismiss = {},
            )
        }
        app.waitForText(texts.tooManySteps.fill("count" to 412))
        assertTrue(app.isShown(texts.saveAsNew))
        assertFalse(app.isShown(texts.saveHere))
    }

    private companion object {
        const val ID = "playlist1"
    }
}
