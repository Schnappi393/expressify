package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playlistCareTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Schwebender Knopf „Zum laufenden Song“ auf der Playlist-Seite. */
@RunWith(AndroidJUnit4::class)
class JumpToPlayingSongTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val up get() = currentAppStrings.playlistCareTexts.jumpUpToPlaying
    private val down get() = currentAppStrings.playlistCareTexts.jumpDownToPlaying

    /** Spielt Song [index] der Playlist 0 (160 Songs, danach die ersten drei noch einmal) und öffnet sie. */
    private fun DemoApp.openWhilePlaying(index: Int, isTablet: Boolean = false) = apply {
        runBlocking { player.playInContext("spotify:playlist:playlist0", trackUri = null, index = index, shuffle = false) }
        start(isTablet)
        share("https://spotify.link/playlist-playlist0")
        waitForDescription(currentAppStrings.playlistTexts.playlistOptions)
    }

    private fun DemoApp.waitUntilGone() = waitFor("Knopf verschwunden") { !isDescribed(up) && !isDescribed(down) }

    private fun DemoApp.scrollToIndex(index: Int) {
        compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(index)
        settle()
    }

    /** Oberkante der obersten Zeile mit dem laufenden Song, im Verhältnis zur Höhe der Liste. */
    private fun DemoApp.playingRowPosition(): Float {
        val list = compose.onAllNodes(hasScrollToIndexAction()).onFirst().fetchSemanticsNode().boundsInRoot
        val row = compose.onAllNodes(hasText(player.playerState.value.title)).onFirst().fetchSemanticsNode().boundsInRoot
        return (row.top - list.top) / list.height
    }

    @Test
    fun buttonAppearsJumpsAndDisappears() {
        val app = DemoApp(compose).openWhilePlaying(index = 100)
        app.tapDescription(down)
        app.waitUntilGone()
        assertTrue("${app.playingRowPosition()}", app.playingRowPosition() in 0.1f..0.45f)

        app.scrollToIndex(150)
        app.tapDescription(up)
        app.waitUntilGone()
        assertTrue("${app.playingRowPosition()}", app.playingRowPosition() in 0.1f..0.45f)
    }

    @Test
    fun nearestCopyIsTheTarget() {
        // Song 1 steht ganz vorn und noch einmal auf Platz 161
        val app = DemoApp(compose).openWhilePlaying(index = 1)
        app.scrollToIndex(40)
        app.waitForDescription(up)
        app.scrollToIndex(130)
        app.tapDescription(down)
        app.waitUntilGone()
    }

    @Test
    fun buttonStaysAwayWithoutPlayingRowAndWhileSelecting() {
        val app = DemoApp(compose).openWhilePlaying(index = 100)
        app.waitForDescription(down)
        val first = app.data.tracksOf("playlist0").first { app.count(it.name) == 1 }
        app.waitForText(first.name).performTouchInput { longClick() }
        app.waitUntilGone()
        app.back()

        app.share("https://spotify.link/playlist-playlist2")
        app.waitForText(app.data.tracksOf("playlist2").first().name)
        app.scrollToIndex(20)
        assertFalse(app.isDescribed(up) || app.isDescribed(down))
    }

    @Test
    fun tabletShowsTheButtonToo() {
        val app = DemoApp(compose).openWhilePlaying(index = 100, isTablet = true)
        app.tapDescription(down)
        app.waitUntilGone()
    }
}
