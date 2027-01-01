package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.di.PendingAppLaunchAction
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** App-Kurzbefehle (lange auf das App-Symbol drücken). Die Beispieldaten laden wie im Netz mit Verzögerung. */
@RunWith(AndroidJUnit4::class)
class AppShortcutsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun likedSongsStartAfterLoading() {
        val app = DemoApp(compose).apply { start() }
        val liked = runBlocking { app.library.likedTracks(limit = 50).getOrThrow().items.map { it.uri } }
        app.launch(PendingAppLaunchAction.ShuffleLikedSongs)
        app.waitForText(currentAppStrings.playerTexts.shufflingLiked)
        app.waitFor("laufender Lieblingssong") { app.player.playerState.value.isPlaying }
        assertTrue(app.player.playerState.value.trackUri in liked)
        assertEquals(liked.toSet(), app.player.rememberedSession?.second?.toSet())
    }

    @Test
    fun lastPlaylistStartsAndOnlyTheLatestShortcutCounts() {
        val app = DemoApp(compose).apply { start() }
        val playlist = app.data.playlists[5]
        app.container.settingsRepository.recordPlaylistPlayed(playlist.id)
        app.waitFor("gemerkte Playlist") {
            runBlocking { app.container.settingsRepository.lastPlayedPlaylistId() } == playlist.id
        }
        app.launch(PendingAppLaunchAction.ShuffleLikedSongs)
        app.launch(PendingAppLaunchAction.PlayLastPlaylist)
        app.waitForText(currentAppStrings.playerTexts.playingName.fill("name" to playlist.name))
        val songs = app.data.tracksOf(playlist.id).map { it.uri }
        app.waitFor("Song aus ${playlist.name}") { app.player.playerState.value.run { isPlaying && trackUri in songs } }
        assertEquals(playlist.uri, app.player.rememberedSession?.first)
    }
}
