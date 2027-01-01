package com.spotify.expressive.ui

import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.os.PatternMatcher
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.support
import com.spotify.expressive.ui.link.SharedLinkUiState
import com.spotify.expressive.ui.link.SharedLinkViewModel
import com.spotify.expressive.ui.settings.SpotifyLinksSettingsRow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Geteilte Links und Texte in der kompletten Oberfläche mit Beispieldaten. Die Kurzlinks dafür stehen in [DemoApp]. */
@RunWith(AndroidJUnit4::class)
class SharedLinkTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val texts get() = currentAppStrings.featureTexts
    private val playerMenu get() = currentAppStrings.playerTexts.moreOptions

    @Test
    fun albumLinkClosesThePlayerAndOpensItsPageOnlyOnce() {
        val app = DemoApp(compose).apply { start() }
        app.openPlayer()
        repeat(2) { app.share("Hör dir das an: https://spotify.link/album-album2") }
        app.waitForDescription(texts.removeAlbum)
        assertFalse("Player muss zugeklappt sein", app.isDescribed(playerMenu))

        app.back()
        app.waitFor("Startseite") { !app.isDescribed(texts.removeAlbum) }
        assertFalse(app.isDescribed(playerMenu))
    }

    @Test
    fun artistPlaylistAndPodcastOpenTheirPages() {
        val app = DemoApp(compose).apply { start() }
        app.share("https://spotify.link/artist-artist3")
        app.waitForText(currentAppStrings.browseTexts.popularSongs)
        app.share("https://spotify.link/playlist-playlist5")
        app.waitForText(app.data.tracksOf("playlist5").first().name)
        val show = app.data.shows.last()
        app.share("https://spotify.link/show-${show.id}")
        app.waitForText(show.name)
    }

    @Test
    fun songLinkOffersActionsAndStartsNothingByItself() {
        val app = DemoApp(compose).apply { start() }
        val song = app.data.tracks[12]
        val before = app.player.playerState.value.trackUri
        app.share("https://spotify.link/track-${song.id}")
        app.waitForText(texts.sharedSong)
        listOf(song.name, song.artistLine, currentAppStrings.addToQueue, texts.goToArtist, texts.goToAlbum, texts.findInPlaylists)
            .forEach { assertTrue(it, app.isShown(it)) }
        assertEquals(before, app.player.playerState.value.trackUri)

        app.tapLastText(currentAppStrings.addToPlaylist)
        app.waitForText(currentAppStrings.playlistTexts.createNewPlaylist)
        assertFalse(app.isShown(texts.sharedSong))

        app.share("https://spotify.link/track-${song.id}")
        app.waitForText(texts.sharedSong)
        app.tapLastText(currentAppStrings.browseTexts.playAction)
        app.waitFor("Wiedergabe") { app.player.playerState.value.trackUri == song.uri }
        app.waitFor("geschlossenes Sheet") { !app.isShown(texts.sharedSong) }
    }

    @Test
    fun episodeLinkShowsItsSheetAndSaves() {
        val app = DemoApp(compose).apply { start() }
        val episode = app.data.episodes.first { it.showId == app.data.shows.last().id }
        app.share("https://spotify.link/episode-${episode.id}")
        app.waitForText(currentAppStrings.browseTexts.episodeInfo)
        assertTrue(app.isShown(episode.name))

        app.tapLastText(currentAppStrings.browseTexts.keep)
        app.waitForText(currentAppStrings.browseTexts.saved)
        assertTrue(runBlocking { app.library.isEpisodeSaved(episode.id).getOrThrow() })
    }

    @Test
    fun textWithoutLinkStartsASearch() {
        val app = DemoApp(compose).apply { start() }
        listOf("Paper Boats\nzweite Zeile" to "Paper Boats", "Roadtrip" to "Roadtrip").forEach { (text, query) ->
            app.share(text)
            app.waitFor("Suchfeld") { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size == 1 }
            compose.onNode(hasSetTextAction()).assertTextContains(query)
        }
        app.waitForText(app.data.playlists[1].name)
        app.back()
        app.waitFor("Startseite") { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun everythingElseIsExplained() {
        val app = DemoApp(compose).apply { start() }
        listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ" to texts.unsupportedLink,
            "https://spotify.link/nirgends" to texts.unusableShortLink,
            "🎵" to texts.nothingToSearch,
        ).forEach { (text, message) ->
            app.share(text)
            app.waitForText(message)
        }
    }

    @Test
    fun otherSpotifyPagesCanBeOpenedInTheBrowser() {
        val app = DemoApp(compose).apply { start() }
        app.share("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        app.waitForText(texts.unsupportedLink)
        assertFalse("fremde Seiten nicht", app.isShown(texts.openInBrowser))

        app.share("https://open.spotify.com/user/spotify?si=1f2e3d4c")
        app.waitForText(texts.openInBrowser)
        assertTrue(app.isShown(texts.pageNotInExpressify))
        val page = IntentFilter(Intent.ACTION_VIEW).apply {
            addDataScheme("https")
            addDataAuthority("open.spotify.com", null)
            addDataPath("/user/spotify", PatternMatcher.PATTERN_LITERAL)
        }
        val monitor = Instrumentation.ActivityMonitor(page, null, true)
        instrumentation.addMonitor(monitor)
        try {
            app.tapText(texts.openInBrowser)
            assertEquals(1, monitor.hits)
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun offlineShowsAnUnderstandableReason() {
        val app = DemoApp(compose, offline = true)
        val viewModel = SharedLinkViewModel(app.library, shortLinkResolver = null)
        instrumentation.runOnMainSync { viewModel.open("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC") }
        assertEquals(SharedLinkUiState.Loading, viewModel.uiState.value)
        app.waitFor("Fehlermeldung") { viewModel.uiState.value != SharedLinkUiState.Loading }
        assertEquals(SharedLinkUiState.Message(currentAppStrings.support.errorNoConnection), viewModel.uiState.value)
    }

    @Test
    fun settingsRowOpensTheAndroidPageForLinks() {
        val app = DemoApp(compose)
        app.show { SpotifyLinksSettingsRow() }
        val page = IntentFilter(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS).apply { addDataScheme("package") }
        val monitor = Instrumentation.ActivityMonitor(page, null, true)
        instrumentation.addMonitor(monitor)
        try {
            app.tapText(texts.openLinksTitle)
            assertEquals(1, monitor.hits)
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }
}
