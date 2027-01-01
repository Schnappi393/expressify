package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.i18n.collectionTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.playlistActionTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/** Der Filter „Nur Songs ohne Playlist“ auf der Seite der Lieblingssongs, mit Beispieldaten. */
@RunWith(AndroidJUnit4::class)
class WithoutPlaylistFilterTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val texts get() = currentAppStrings.collectionTexts
    private val playlistTexts get() = currentAppStrings.playlistTexts

    /** „playlist0“ enthält sonst jeden Song. */
    private fun demo(isTablet: Boolean = false) = DemoApp(compose).apply {
        runBlocking {
            library.removeTracksFromPlaylistBatch("playlist0", data.tracks.map { it.uri }, snapshotId = null).getOrThrow()
        }
        start(isTablet)
        tapDescription(currentAppStrings.navLibrary)
    }

    private fun DemoApp.openLikedSongs() {
        tapText(currentAppStrings.likedSongs)
        waitForDescription(playlistTexts.playlistOptions)
        // Alle 80 in zwei Seiten
        waitForHeader(80)
    }

    /** Im Kopf steht die Anzahl vor der Dauer. */
    private fun headerShows(count: Int): Boolean =
        compose.onAllNodes(hasText("${playlistTexts.songCount(count)} • ", substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun DemoApp.waitForHeader(count: Int) = waitFor("$count Songs im Kopf") { headerShows(count) }

    private fun DemoApp.chooseInMenu(entry: String) {
        tapDescription(playlistTexts.playlistOptions)
        tapText(entry)
    }

    private val DemoApp.likedSongs get() = data.tracks.filterIndexed { index, _ -> index % 2 == 0 }

    /** Unabhängig vom Code der App berechnet. */
    private fun DemoApp.songsWithoutPlaylist(): List<Track> {
        val placed = data.playlists.drop(1).filterIndexed { index, _ -> (index + 1) % 3 != 2 }.flatMap { data.tracksOf(it.id) }
        return likedSongs.filter { song ->
            placed.none { it.uri == song.uri || (it.name == song.name && it.artists.first() == song.artists.first()) }
        }
    }

    private fun DemoApp.waitForFiltered(count: Int) {
        waitForText(texts.songsWithoutPlaylist(count))
        waitForHeader(count)
    }

    private fun row(track: Track): SemanticsNodeInteraction = compose.onAllNodes(hasText(track.name)).onFirst()

    @Test
    fun onlySongsWithoutPlaylistAreShownAndPlayed() {
        val app = demo()
        val expected = app.songsWithoutPlaylist()
        val placed = app.likedSongs.first { it !in expected }
        assertTrue("Beispieldaten geben beides her", expected.size in 4..70)
        app.openLikedSongs()
        assertTrue(app.isShown(expected.first().name))

        val answer = CompletableDeferred<Unit>()
        app.library.onLoadPlaylistTracks = { answer.await() }
        app.chooseInMenu(texts.onlyWithoutPlaylist)
        app.waitFor("Fortschritt") { app.isShown(currentAppStrings.cancel) }
        assertTrue("Solange die Prüfung läuft, bleibt alles stehen", headerShows(80))
        answer.complete(Unit)

        app.waitForFiltered(expected.size)
        assertFalse(app.isShown(placed.name))
        app.tapText(playlistTexts.playAction)
        app.waitFor("gestartet") { app.player.rememberedSession != null }
        assertEquals(expected.map { it.uri }, app.player.rememberedSession?.second)

        app.tapText(texts.showAllLiked)
        app.waitForHeader(80)
        assertFalse(app.isShown(texts.songsWithoutPlaylist(expected.size)))
    }

    @Test
    fun addedSongsLeaveTheList() {
        val app = demo()
        val expected = app.songsWithoutPlaylist()
        val target = app.data.playlists[1].name
        app.openLikedSongs()
        app.chooseInMenu(texts.onlyWithoutPlaylist)
        app.waitForFiltered(expected.size)

        // Einzeln über das Menü des Songs; der Mini-Player zeigt denselben Titel
        val first = expected.first().name
        val shownBefore = app.count(first)
        app.tapDescription(currentAppStrings.playerTexts.songOptions)
        app.tapText(currentAppStrings.addToPlaylist)
        app.tapLastText(target)
        app.waitForFiltered(expected.size - 1)
        assertEquals(shownBefore - 1, app.count(first))

        // Zwei auf einmal
        row(expected[1]).performTouchInput { longClick() }
        app.settle()
        row(expected[2]).performClick()
        app.settle()
        app.waitForText(currentAppStrings.playlistActionTexts.selectedCount(2))
        app.tapLastText("Playlist")
        app.tapLastText(target)
        app.waitForFiltered(expected.size - 3)

        // Auch eine weitere Seite und der Weg zurück ändern nichts daran
        app.tapDescription(currentAppStrings.playerTexts.songOptions)
        app.tapText(currentAppStrings.featureTexts.goToAlbum)
        app.waitFor("Albumseite") { !app.isShown(texts.songsWithoutPlaylist(expected.size - 3)) }
        app.back()
        app.waitForFiltered(expected.size - 3)

        // Verlassen beendet den Filter
        app.back()
        app.openLikedSongs()
        assertFalse(app.isShown(texts.showAllLiked))
    }

    /** Beim Einsortieren folgt eine Auswahl auf die nächste. Die Meldung von eben darf die Knöpfe nicht verdecken. */
    private fun messageLeavesTheSelectionBarFree(isTablet: Boolean) {
        val app = demo(isTablet)
        val (firstTarget, secondTarget) = listOf(app.data.playlists[1].name, app.data.playlists[3].name)
        val selected = currentAppStrings.playlistActionTexts.selectedCount(1)
        app.openLikedSongs()
        row(app.likedSongs[1]).performTouchInput { longClick() }
        app.waitForText(selected)
        app.tapLastText("Playlist")
        app.tapLastText(firstTarget)
        val message = playlistTexts.addedTo(1, firstTarget)
        app.waitForText(message)

        row(app.likedSongs[2]).performTouchInput { longClick() }
        app.settle()
        val bar = app.waitForText(selected).getUnclippedBoundsInRoot()
        val shown = app.waitForText(message).getUnclippedBoundsInRoot()
        assertTrue("Meldung bis ${shown.bottom}, Leiste ab ${bar.top}", shown.bottom <= bar.top)
        app.tapLastText("Playlist")
        app.tapLastText(secondTarget)
        app.advance(5_000L)
        app.waitForText(playlistTexts.addedTo(1, secondTarget))
    }

    @Test
    fun messageLeavesTheSelectionBarFreeOnPhones() = messageLeavesTheSelectionBarFree(isTablet = false)

    @Test
    fun messageLeavesTheSelectionBarFreeOnTablets() = messageLeavesTheSelectionBarFree(isTablet = true)

    @Test
    fun filterSurvivesRotation() {
        val app = demo()
        val expected = app.songsWithoutPlaylist()
        app.openLikedSongs()
        app.chooseInMenu(texts.onlyWithoutPlaylist)
        app.waitForFiltered(expected.size)

        // Wie beim Drehen: eine neue Activity mit denselben ViewModels
        compose.activityRule.scenario.recreate()
        app.start()
        app.waitForFiltered(expected.size)
    }

    @Test
    fun failedCheckIsExplainedAndCanBeRepeated() {
        val app = demo()
        val expected = app.songsWithoutPlaylist()
        app.openLikedSongs()
        app.library.onLoadPlaylistTracks = { throw IOException("offline") }
        app.chooseInMenu(texts.onlyWithoutPlaylist)
        app.waitForText(texts.checkAgain)
        assertTrue("Ohne Ergebnis wird nicht gefiltert", headerShows(80))

        app.library.onLoadPlaylistTracks = {}
        app.tapText(texts.checkAgain)
        app.waitForFiltered(expected.size)
        assertFalse(app.isShown(texts.checkAgain))
    }

    @Test
    fun missingLikedSongsAreLoadedBeforeFiltering() {
        val app = demo()
        val expected = app.songsWithoutPlaylist()
        app.library.failsToLoadMoreLikedSongs = true
        app.tapText(currentAppStrings.likedSongs)
        app.waitForHeader(50)
        app.chooseInMenu(texts.onlyWithoutPlaylist)
        app.waitForText(texts.likedIncomplete)
        assertTrue("Ungefiltert, weil Songs fehlen", headerShows(50))

        app.library.failsToLoadMoreLikedSongs = false
        app.tapText(texts.checkAgain)
        app.waitForFiltered(expected.size)
    }

    @Test
    fun emptyResultIsGoodNews() {
        val app = demo()
        runBlocking { app.library.addTracksToPlaylistBatch("playlist0", app.likedSongs).getOrThrow() }
        app.openLikedSongs()
        app.chooseInMenu(texts.onlyWithoutPlaylist)
        app.waitForText(texts.allInPlaylists)
        assertFalse(app.isShown(playlistTexts.emptyLikedTitle))
        app.tapText(texts.showAllLiked)
        app.waitForHeader(80)
    }

    @Test
    fun anotherPlaylistBesideTheLibraryEndsTheFilter() {
        val app = demo(isTablet = true)
        val expected = app.songsWithoutPlaylist()
        // Daneben stehen schon die Lieblingssongs
        app.waitForHeader(80)
        app.chooseInMenu(texts.onlyWithoutPlaylist)
        app.waitForFiltered(expected.size)

        val other = app.data.playlists[1]
        app.scrollTo(other.name)
        app.tapText(other.name)
        app.waitFor("andere Playlist") { !app.isShown(texts.songsWithoutPlaylist(expected.size)) }
        app.scrollTo(currentAppStrings.likedSongs)
        app.tapText(currentAppStrings.likedSongs)
        app.waitForHeader(80)
        assertFalse(app.isShown(texts.showAllLiked))
    }
}
