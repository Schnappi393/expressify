package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.ui.i18n.collectionTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.settingsTexts
import com.spotify.expressive.ui.i18n.support
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Die Warteschlange als Playlist speichern, in der kompletten Oberfläche mit Beispieldaten. */
@RunWith(AndroidJUnit4::class)
class SaveQueueTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val texts get() = currentAppStrings.collectionTexts
    private val suggestion get() = texts.queueNameFor(LocalDate.now())

    private fun DemoApp.openSaveDialog() {
        openPlayer()
        // Der Mini-Player darunter trägt denselben Knopf
        compose.onAllNodes(hasContentDescription(currentAppStrings.playerTexts.openQueue)).onLast().performClick()
        settle()
        tapDescription(texts.saveQueue)
        waitForText(suggestion)
    }

    private fun DemoApp.newPlaylists(): List<Playlist> = runBlocking {
        library.playlists(offset = 0, limit = 50).getOrThrow().items.filter { it.id.startsWith("new") }
    }

    private fun DemoApp.songsIn(playlist: Playlist): List<String> = runBlocking {
        library.playlistTracks(playlist.id, offset = 0, limit = 100, forceRefresh = true).getOrThrow().items.map { it.uri }
    }

    /** Was die Warteschlange gerade zeigt: der laufende Song und die folgenden. */
    private fun DemoApp.shownQueue(): List<String> =
        (listOfNotNull(player.current()) + player.upcoming()).map { it.uri }.distinct()

    @Test
    fun queueBecomesAPlaylistAndOpens() {
        val app = DemoApp(compose).apply { start() }
        app.openSaveDialog()
        val expected = app.shownQueue()
        assertTrue(app.isShown(currentAppStrings.playerTexts.songCount(expected.size)))
        assertTrue(app.isShown(texts.currentSongFirst))

        // Ein Songwechsel bei offenem Dialog ändert nichts mehr, und der vorgeschlagene Name ist ausgewählt
        runBlocking { app.player.skipNext() }
        app.settle()
        compose.onNode(hasSetTextAction()).performTextInput("Abendrunde")
        app.settle()
        app.tapLastText(currentAppStrings.playlistTexts.save)

        app.waitForText(texts.queueSaved("Abendrunde", expected.size))
        assertFalse("Dialog und Warteschlange sind zu", app.isShown(currentAppStrings.playerTexts.queueTitle))
        val saved = app.newPlaylists().single()
        assertEquals("Abendrunde", saved.name)
        assertEquals(expected, app.songsIn(saved))

        app.tapText(currentAppStrings.settingsTexts.open)
        app.waitFor("Seite der neuen Playlist") { app.isShown("Abendrunde") && app.isShown(app.data.tracks.first().name) }
    }

    @Test
    fun openDialogSurvivesRotation() {
        val app = DemoApp(compose).apply { start() }
        app.openSaveDialog()
        val expected = app.shownQueue()
        compose.onNode(hasSetTextAction()).performTextInput("Abendrunde")
        app.settle()

        // Wie beim Drehen: eine neue Activity mit denselben ViewModels
        compose.activityRule.scenario.recreate()
        app.start()
        app.waitForText("Abendrunde")
        app.tapLastText(currentAppStrings.playlistTexts.save)
        app.waitForText(texts.queueSaved("Abendrunde", expected.size))
        assertEquals(expected, app.songsIn(app.newPlaylists().single()))
    }

    @Test
    fun brokenSaveContinuesInTheSamePlaylist() {
        val app = DemoApp(compose).apply { start() }
        app.library.failsToAddAfter = 5
        app.openSaveDialog()
        val expected = app.shownQueue()
        app.tapLastText(currentAppStrings.playlistTexts.save)

        app.waitForText(texts.queueUnfinished.fill("playlist" to suggestion))
        assertTrue(app.isShown(currentAppStrings.support.errorNoConnection))
        val started = app.newPlaylists().single()
        assertEquals(5, app.songsIn(started).size)

        // Schließen, wieder öffnen: Es geht mit der angefangenen Playlist weiter
        app.tapText(currentAppStrings.support.close)
        app.library.failsToAddAfter = null
        app.tapDescription(texts.saveQueue)
        app.waitForText(texts.queueUnfinished.fill("playlist" to suggestion))
        app.tapText(currentAppStrings.retry)
        app.waitForText(texts.queueSaved(suggestion, expected.size))
        assertEquals(listOf(started.id), app.newPlaylists().map { it.id })
        assertEquals(expected, app.songsIn(started))
    }
}
