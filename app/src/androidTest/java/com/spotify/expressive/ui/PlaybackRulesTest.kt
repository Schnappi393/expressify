package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.di.PendingAppLaunchAction
import com.spotify.expressive.domain.playback.ShowRule
import com.spotify.expressive.domain.playback.SongRange
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playbackRuleTexts
import com.spotify.expressive.ui.i18n.playerTexts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** „Stelle im Song“ und die Einstellungen je Podcast in der ganzen Oberfläche mit Beispieldaten. */
@RunWith(AndroidJUnit4::class)
class PlaybackRulesTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app by lazy { DemoApp(compose) }
    private val texts get() = currentAppStrings.playbackRuleTexts

    private fun toggle(title: String) {
        app.waitForText(title)
        compose.onNode(hasText(title) and isToggleable()).performClick()
        app.advance(500L)
    }

    @Test
    fun sectionCanBeLoopedAndRemembered() {
        app.start()
        val uri = app.player.playerState.value.trackUri!!
        app.openPlayer()
        app.tapDescription(currentAppStrings.playerTexts.moreOptions)
        app.waitForText(texts.songSpot).performScrollTo()
        app.tapText(texts.songSpot)

        // Die Beispielwiedergabe steht pausiert bei 42 s
        app.waitForText(texts.useCurrentAsStart).performScrollTo().performClick()
        app.waitForDescription(texts.secondLater.fill("edge" to texts.start)).performScrollTo().performClick()
        app.waitForText("0:43")
        compose.onNode(hasText(texts.loop) and isToggleable()).performScrollTo()
        toggle(texts.loop)
        app.waitFor("Schleife") { app.rules.loop.value?.startMs == 43_000L }

        app.waitForText(texts.rememberSong).performScrollTo().performClick()
        app.waitFor("gemerkt") { app.rules.saved.value.songs[uri] == SongRange(43_000L) }
        app.waitForText(texts.remembered)
        app.waitForText(texts.reset).performScrollTo().performClick()
        app.waitFor("vergessen") { app.rules.saved.value.songs.isEmpty() }
        assertNotNull("Zurücksetzen beendet die Schleife nicht", app.rules.loop.value)

        app.backInFrontWindow()
        app.waitFor("Anzeige im Player") { app.isDescribed(texts.stopLoop) && !app.isShown(texts.useCurrentAsStart) }
        compose.onNode(hasText("0:43", substring = true) and hasContentDescription(texts.stopLoop)).assertHeightIsAtLeast(24.dp).performClick()
        app.waitFor("beendet") { app.rules.loop.value == null && !app.isDescribed(texts.stopLoop) }
    }

    @Test
    fun loopPlaysTheSectionAgain() {
        app.start()
        val uri = app.player.playerState.value.trackUri!!
        app.rules.startLoop(uri, 40_000L, 44_000L)
        runBlocking { app.player.resume() }
        app.waitFor("zurück an den Anfang") { app.player.playerState.value.playbackPosition == 40_000L }
        assertEquals(uri, app.player.playerState.value.trackUri)
    }

    @Test
    fun podcastKeepsItsSpeedAndIntro() {
        app.start()
        val episode = app.data.episodes.first()
        val showId = episode.showId!!
        app.launch(PendingAppLaunchAction.OpenPodcastEpisode(showId, episode.showName.orEmpty(), episode.uri))
        assertNull(app.rules.saved.value.shows[showId])
        toggle(texts.rememberShow)
        app.waitFor("gemerkt") { app.rules.saved.value.shows[showId] == ShowRule(1f, 0L) }
        app.waitForText(texts.skipIntro)
        app.tapText("1.5x")
        app.waitFor("Tempo") { app.rules.saved.value.shows[showId] == ShowRule(1.5f, 0L) }

        runBlocking {
            app.rules.saveShow(showId, ShowRule(1.5f, 20_000L))
            app.player.playUri(episode.uri)
        }
        app.waitFor("Tempo und Intro beim Start") {
            app.player.playerState.value.let { it.playbackSpeed == 1.5f && it.trackUri == episode.uri && it.playbackPosition >= 20_000L }
        }
        toggle(texts.rememberShow)
        app.waitFor("vergessen") { app.rules.saved.value.shows.isEmpty() }
    }

    @Test
    fun speedSheetChangesTheRememberedSpeed() {
        val episode = app.data.episodes.first()
        val showId = episode.showId!!
        runBlocking { app.player.playUri(episode.uri) }
        app.start()
        app.openPlayer()
        app.tapText("1.0x")
        toggle(texts.rememberShow)
        app.waitFor("gemerkt") { app.rules.saved.value.shows.containsKey(showId) }
        app.waitForText(texts.useCurrentAsIntro)
        app.tapLastText("1.2x")
        app.waitFor("Einstellung zieht mit") { app.rules.saved.value.shows[showId]?.speed == 1.2f }
    }
}
