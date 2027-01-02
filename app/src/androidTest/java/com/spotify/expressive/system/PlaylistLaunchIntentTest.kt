package com.spotify.expressive.system

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.spotify.expressive.MainActivity
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.di.PendingAppLaunchAction
import com.spotify.expressive.domain.repository.AuthState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Der Aufruf vom Startbildschirm an der echten MainActivity. Ohne Anmeldung bleibt die Playlist so lange vorgemerkt. */
@RunWith(AndroidJUnit4::class)
class PlaylistLaunchIntentTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val container = (context.applicationContext as SpotifyApplication).container
    private val id = "37i9dQZF1DXcBWIGoYBM5M"

    private val waiting get() = container.pendingLaunchAction.value as? PendingAppLaunchAction.OpenPlaylist

    @Before
    fun setUp() {
        compose.mainClock.autoAdvance = false
        container.consumeLaunchAction()
    }

    @After
    fun tearDown() {
        container.consumeLaunchAction()
        val open = resumedActivities()
        instrumentation.runOnMainSync { open.forEach { it.finish() } }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        repeat(600) {
            if (condition()) return
            Thread.sleep(16L)
            compose.mainClock.advanceTimeBy(16L)
        }
        throw AssertionError("Nicht eingetreten: $what, vorgemerkt: ${waiting?.playlistId}")
    }

    private fun resumedActivities(): List<MainActivity> {
        var activities = emptyList<MainActivity>()
        instrumentation.runOnMainSync {
            activities = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>()
        }
        return activities
    }

    @Test
    fun everyTapCountsOnceAndARestartNotAtAll() {
        waitFor("Anmeldestatus") { container.authRepository.authState.value != AuthState.Loading }
        assumeTrue("nur ohne Anmeldung", container.authRepository.authState.value == AuthState.LoggedOut)

        context.startActivity(playlistLaunchIntent(context, id, play = true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
        waitFor("kalter Start") { waiting?.playlistId == id && resumedActivities().isNotEmpty() }
        assertTrue(waiting?.play == true)
        container.consumeLaunchAction()

        // Nach dem Drehen oder einem Prozess-Ende kommt der Intent unverändert wieder, also auch mit seiner Aktion
        val first = resumedActivities().single()
        instrumentation.runOnMainSync {
            first.intent.action = ACTION_OPEN_PLAYLIST
            first.recreate()
        }
        waitFor("Neuaufbau") { resumedActivities().any { it !== first } }
        assertNull("schon gestartet, darf nicht wiederkommen", container.pendingLaunchAction.value)

        repeat(2) { tap ->
            context.startActivity(playlistLaunchIntent(context, id, play = true))
            waitFor("Tipp ${tap + 1} bei laufender App") { waiting?.playlistId == id }
            container.consumeLaunchAction()
        }
        context.startActivity(playlistLaunchIntent(context, id, play = false))
        waitFor("nur öffnen") { waiting?.play == false && resumedActivities().size == 1 }
    }

    @Test
    fun onlyARealPlaylistIdGetsThrough() {
        fun call(playlistId: String?) = Intent(ACTION_OPEN_PLAYLIST).putExtra("playlist_id", playlistId)
        listOf(null, "", " ".repeat(22), id.dropLast(1), id + "a", "spotify:playlist:$id", "__liked_songs__", "../${id.drop(3)}", "ä" + id.drop(1))
            .forEach { assertNull("„$it“", call(it).playlistLaunch()) }
        assertNull("keine Zeichenkette", Intent(ACTION_OPEN_PLAYLIST).putExtra("playlist_id", 5).playlistLaunch())
        assertNull("andere Aktion", playlistLaunchIntent(context, id, play = true).setAction(Intent.ACTION_MAIN).playlistLaunch())
        val fromRecents = playlistLaunchIntent(context, id, play = true).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull("aus „Zuletzt verwendet“", fromRecents.playlistLaunch())

        val withoutChoice = call(id).playlistLaunch()
        assertEquals(id, withoutChoice?.playlistId)
        assertEquals("startet nur auf ausdrücklichen Wunsch", false, withoutChoice?.play)
    }

    /** Sonst überschriebe die letzte Kachel im Widget alle anderen. */
    @Test
    fun androidKeepsTheCallsApart() {
        val call = playlistLaunchIntent(context, id, play = true)
        assertTrue(call.filterEquals(playlistLaunchIntent(context, id, play = true)))
        assertFalse(call.filterEquals(playlistLaunchIntent(context, id, play = false)))
        assertFalse(call.filterEquals(playlistLaunchIntent(context, id.reversed(), play = true)))
    }
}
