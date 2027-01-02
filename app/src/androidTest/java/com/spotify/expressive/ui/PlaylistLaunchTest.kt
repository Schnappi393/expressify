package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.di.PendingAppLaunchAction
import com.spotify.expressive.ui.player.PlaybackErrorFormatter
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import kotlinx.coroutines.runBlocking
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Eine Playlist vom Startbildschirm, angetippt als Symbol oder im Widget. */
@RunWith(AndroidJUnit4::class)
class PlaylistLaunchTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val pageMenu get() = currentAppStrings.playlistTexts.playlistOptions

    @Test
    fun everyTapPlaysTheWholePlaylist() {
        val app = DemoApp(compose).apply { start() }
        val playlist = app.data.playlists[5]
        val songs = app.data.tracksOf(playlist.id).map { it.uri }
        repeat(2) {
            app.launch(PendingAppLaunchAction.OpenPlaylist(playlist.id, play = true))
            app.waitFor("Song aus ${playlist.name}") { app.player.playerState.value.run { isPlaying && trackUri in songs } }
            assertEquals(playlist.uri, app.player.rememberedSession?.first)
            app.waitForDescription(pageMenu)
            runBlocking { app.player.pause() }
            app.waitFor("Pause") { !app.player.playerState.value.isPlaying }
        }
        app.back()
        app.waitFor("Startseite, die Seite ist nur einmal offen") { !app.isDescribed(pageMenu) }
    }

    /** Beim kalten Start und nach der Anmeldung wartet der Aufruf schon, bevor es die Oberfläche gibt. */
    @Test
    fun tapBeforeTheAppIsReadyPlaysExactlyOnce() {
        val app = DemoApp(compose)
        val playlist = app.data.playlists[5]
        app.launch(PendingAppLaunchAction.OpenPlaylist(playlist.id, play = true))
        app.start()
        app.waitForDescription(pageMenu)
        app.waitForText(playlist.name)
        app.waitFor("laufende Playlist") { app.player.playerState.value.isPlaying }
        app.advance(1_500L)
        assertEquals(1, app.player.contextStarts)
        assertEquals(playlist.uri, app.player.rememberedSession?.first)
        app.back()
        app.waitFor("Startseite, die Seite ist nur einmal offen") { !app.isDescribed(pageMenu) }
    }

    @Test
    fun onlyOpeningLeavesThePlaybackAlone() {
        val app = DemoApp(compose).apply { start() }
        val playlist = app.data.playlists[5]
        val song = app.player.playerState.value.trackUri
        app.openPlayer()
        app.launch(PendingAppLaunchAction.OpenPlaylist(playlist.id, play = false))
        app.waitForDescription(pageMenu)
        app.waitForText(playlist.name)
        app.waitFor("geschlossener Player") { !app.isDescribed(currentAppStrings.playerTexts.moreOptions) }
        assertNull(app.player.rememberedSession)
        assertEquals(song, app.player.playerState.value.trackUri)
        assertFalse(app.player.playerState.value.isPlaying)
    }

    @Test
    fun knownPlaylistOpensOfflineAndSaysWhyItDoesNotPlay() {
        val app = DemoApp(compose, offline = true).apply { start() }
        val failure = UnknownHostException("kein Netz")
        app.player.contextFailure = failure
        val playlist = app.data.playlists[5]
        app.launch(PendingAppLaunchAction.OpenPlaylist(playlist.id, play = true))
        app.waitForText(playlist.name)
        app.waitForText(PlaybackErrorFormatter.toAlert(failure).message)
        assertFalse(app.player.playerState.value.isPlaying)
        app.back()
        app.waitForDescription(currentAppStrings.navLibrary)
    }
}
