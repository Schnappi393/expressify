package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.components.LocalSongMenuHandler
import com.spotify.expressive.ui.components.SongMenuHandler
import com.spotify.expressive.ui.components.songMenuEntries
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.support
import com.spotify.expressive.ui.song.SongDestination
import com.spotify.expressive.ui.song.SongNavigationUiState
import com.spotify.expressive.ui.song.SongNavigationViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** „Zum Künstler“ und „Zum Album“ in der kompletten Oberfläche mit Beispieldaten. */
@RunWith(AndroidJUnit4::class)
class SongMenuTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val texts get() = currentAppStrings.featureTexts
    /** Der Speichern-Knopf; das Album des ersten Beispielsongs ist gespeichert. */
    private val albumPage get() = texts.removeAlbum
    private val playerMenu get() = currentAppStrings.playerTexts.moreOptions

    private fun openAlbumFromPlayer(app: DemoApp) {
        app.openPlayer()
        app.tapDescription(playerMenu)
        app.tapText(texts.goToAlbum)
        app.waitForDescription(albumPage)
    }

    @Test
    fun albumFromThePlayerClosesItAndBackReturnsToTheStart() {
        val app = DemoApp(compose).apply { start() }
        openAlbumFromPlayer(app)
        assertFalse("Player muss zugeklappt sein", app.isDescribed(playerMenu))

        app.back()
        app.waitFor("Startseite") { !app.isDescribed(albumPage) }
        assertFalse(app.isDescribed(playerMenu))
    }

    @Test
    fun albumFromThePlayerWorksTheSameOnTablets() {
        val app = DemoApp(compose).apply { start(isTablet = true) }
        openAlbumFromPlayer(app)
        assertFalse("Player muss zugeklappt sein", app.isDescribed(playerMenu))
        app.back()
        app.waitFor("Startseite") { !app.isDescribed(albumPage) }
    }

    @Test
    fun albumNameIsOnlyShownForAKnownAlbum() {
        val app = DemoApp(compose)
        val song = app.data.tracks.first()
        // So kommen Songs aus Playlists, die nur über die Vorschau laden
        val fromPreview = song.copy(albumName = "Name der Playlist", albumUri = null)
        val handler = SongMenuHandler(onOpenArtist = { _, _, _ -> }, onOpenAlbum = {})
        app.show {
            CompositionLocalProvider(LocalSongMenuHandler provides handler) {
                Column { listOf(song, fromPreview).forEach { track -> songMenuEntries(track).forEach { Text(it.hint) } } }
            }
        }
        app.waitForText(song.albumName)
        assertTrue(app.isShown(texts.goToAlbumHint))
        assertFalse(app.isShown(fromPreview.albumName))
    }

    @Test
    fun albumPageDoesNotOfferItself() {
        val app = DemoApp(compose).apply { start() }
        openAlbumFromPlayer(app)
        app.waitForDescription(currentAppStrings.playerTexts.songOptions).performClick()
        app.advance(600)
        assertTrue(app.isShown(texts.goToArtist))
        assertFalse("auf der Albumseite selbst", app.isShown(texts.goToAlbum))
    }

    @Test
    fun offlineShowsAnUnderstandableReason() {
        val app = DemoApp(compose, offline = true)
        val viewModel = SongNavigationViewModel(app.library)
        val track = app.data.tracks.first().copy(albumUri = null)
        listOf<(Track) -> Unit>({ viewModel.openArtist(it) }, { viewModel.openAlbum(it) }).forEach { open ->
            InstrumentationRegistry.getInstrumentation().runOnMainSync { open(track) }
            assertTrue(viewModel.uiState.value is SongNavigationUiState.Loading)
            app.waitFor("Fehlermeldung") { viewModel.uiState.value is SongNavigationUiState.Failed }
            assertEquals(
                currentAppStrings.support.errorNoConnection,
                (viewModel.uiState.value as SongNavigationUiState.Failed).message,
            )
        }
    }

    @Test
    fun missingAlbumAndArtistsAreLoadedOnDemand() {
        val app = DemoApp(compose)
        val viewModel = SongNavigationViewModel(app.library)
        val duet = app.data.tracks[1]
        InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel.openAlbum(duet.copy(albumUri = null)) }
        app.waitFor("Album") { viewModel.uiState.value is SongNavigationUiState.Open }
        val album = (viewModel.uiState.value as SongNavigationUiState.Open).destination as SongDestination.Album
        assertEquals("album1", album.id)

        InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel.openArtist(duet) }
        app.waitFor("Künstlerauswahl") { viewModel.uiState.value is SongNavigationUiState.ChooseArtist }
        assertEquals(duet.artists, (viewModel.uiState.value as SongNavigationUiState.ChooseArtist).artists.map { it.name })

        InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel.dismiss() }
        assertEquals(SongNavigationUiState.Idle, viewModel.uiState.value)
    }

    @Test
    fun artistChooserOpensTheChosenPage() {
        val app = DemoApp(compose).apply { start() }
        val duet = app.data.tracks[1]
        // Den Song mit zwei Künstlern abspielen und über den Player zu einem davon wechseln
        app.player.applyOptimisticTrack(duet)
        app.openPlayer()
        app.tapDescription(playerMenu)
        app.tapText(texts.goToArtist)
        app.waitForText(currentAppStrings.playerTexts.chooseArtist).assertIsDisplayed()
        app.tapLastText(duet.artists.last())
        app.waitForText(currentAppStrings.browseTexts.popularSongs)

        val solo = app.data.tracks.first { it.artists == listOf(duet.artists.last()) }
        app.scrollTo(solo.name)
        app.waitForDescription(currentAppStrings.playerTexts.songOptions).performClick()
        app.advance(600)
        assertTrue(app.isShown(texts.goToAlbum))
    }
}
