package com.spotify.expressive.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.core.net.toUri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.spotify.expressive.MainActivity
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.data.SpotifyConfig
import com.spotify.expressive.di.PendingAppLaunchAction
import com.spotify.expressive.domain.repository.AuthState
import com.spotify.expressive.system.NewReleaseMonitor
import com.spotify.expressive.system.forwardedSharedTextIntent
import com.spotify.expressive.system.isForwardedSharedText
import com.spotify.expressive.system.sharedText
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Teilen, markierter Text und Links an der echten MainActivity. Ohne Anmeldung bleibt der Inhalt so lange vorgemerkt. */
@RunWith(AndroidJUnit4::class)
class SharedTextIntentTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val container = (context.applicationContext as SpotifyApplication).container
    private val link = "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"

    private val waiting: String? get() = (container.pendingLaunchAction.value as? PendingAppLaunchAction.OpenSharedText)?.text

    @Before
    fun setUp() {
        compose.mainClock.autoAdvance = false
        container.consumeLaunchAction()
    }

    @After
    fun tearDown() {
        container.consumeLaunchAction()
    }

    /** Mit Anmeldung öffnet die Hauptansicht den Inhalt sofort, dann bleibt nichts vorgemerkt. */
    private fun assumeLoggedOut() {
        waitFor("Anmeldestatus") { container.authRepository.authState.value != AuthState.Loading }
        assumeTrue("nur ohne Anmeldung", container.authRepository.authState.value == AuthState.LoggedOut)
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        repeat(600) {
            if (condition()) return
            Thread.sleep(16L)
            compose.mainClock.advanceTimeBy(16L)
        }
        throw AssertionError("Nicht eingetreten: $what, vorgemerkt: $waiting")
    }

    private fun intentTo(action: String) = Intent(action).setClass(context, MainActivity::class.java)

    private fun resumedActivities(): List<Activity> {
        var activities = emptyList<Activity>()
        instrumentation.runOnMainSync {
            activities = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).toList()
        }
        return activities
    }

    private fun resumedMainActivities(): List<MainActivity> = resumedActivities().filterIsInstance<MainActivity>()

    @Test
    fun linkWaitsForTheLoginAndIsHandledOnlyOnce() {
        assumeLoggedOut()
        ActivityScenario.launch<MainActivity>(intentTo(Intent.ACTION_VIEW).setData(link.toUri())).use { scenario ->
            assertEquals(link, waiting)
            waitFor("Hinweis auf der Anmeldeseite") {
                compose.onAllNodes(hasText(currentAppStrings.featureTexts.connectToOpenShared)).fetchSemanticsNodes().isNotEmpty()
            }
            scenario.recreate()
            assertEquals("noch nicht geöffnet, also weiter vorgemerkt", link, waiting)

            container.consumeLaunchAction()
            scenario.recreate()
            assertNull("schon geöffnet, darf nicht wiederkommen", waiting)

            val message = "Hör mal: $link"
            context.startActivity(
                intentTo(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            waitFor("zweiter Link in der laufenden App") { waiting == message }
            // ActivityScenario erkennt seine Activity am Intent wieder, sonst wartet es beim Schließen vergeblich
            scenario.onActivity { it.intent = intentTo(Intent.ACTION_VIEW).setData(link.toUri()) }
        }
    }

    /** Ohne ActivityScenario: Die App leert die Aktion ihres Intents, und daran würde es die Activity wiedererkennen. */
    @Test
    fun albumFromANotificationIsNotOpenedAgainAfterARestart() {
        assumeLoggedOut()
        fun openNotification(flags: Int) = context.startActivity(
            intentTo(NewReleaseMonitor.ACTION_OPEN_ALBUM)
                .putExtra(NewReleaseMonitor.EXTRA_ALBUM_ID, "album1")
                .putExtra(NewReleaseMonitor.EXTRA_ALBUM_NAME, "Paper Boats")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or flags),
        )
        fun isAlbumWaiting() = (container.pendingLaunchAction.value as? PendingAppLaunchAction.OpenAlbum)?.albumId == "album1"

        openNotification(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        waitFor("Album vorgemerkt") { isAlbumWaiting() && resumedMainActivities().isNotEmpty() }
        container.consumeLaunchAction()

        // Nach einem Prozess-Ende kommt der Intent unverändert wieder, also auch mit seiner Aktion
        val first = resumedMainActivities().single()
        instrumentation.runOnMainSync {
            first.intent.action = NewReleaseMonitor.ACTION_OPEN_ALBUM
            first.recreate()
        }
        waitFor("Neuaufbau") { resumedMainActivities().any { it !== first } }
        assertNull("schon geöffnet, darf nicht wiederkommen", container.pendingLaunchAction.value)

        openNotification(0)
        waitFor("neue Benachrichtigung in der laufenden App") { isAlbumWaiting() }
        val last = resumedMainActivities()
        instrumentation.runOnMainSync { last.forEach { it.finish() } }
    }

    /**
     * Die Test-Activity gehört zum selben Paket und damit zur selben Aufgabe. Dass sich die eigene Aufgabe öffnet, zeigt
     * deshalb nur eine echte andere App; hier zählt, dass der Text ankommt und die zweite MainActivity sich schließt.
     */
    @Test
    fun markedTextIsPassedOnAndTheSecondActivityCloses() {
        assumeLoggedOut()
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            @Suppress("DEPRECATION")
            scenario.onActivity { other ->
                other.startActivityForResult(
                    intentTo(Intent.ACTION_PROCESS_TEXT).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT, "Paper Boats"),
                    1,
                )
            }
            waitFor("weitergereichter Text") { waiting == "Paper Boats" }
            waitFor("zurück in der anderen App") { resumedActivities().singleOrNull()?.javaClass == ComponentActivity::class.java }
        }
        val forwarded = forwardedSharedTextIntent(context, "Paper Boats")
        assertTrue(forwarded.isForwardedSharedText)
        assertEquals("Paper Boats", forwarded.sharedText())
        assertTrue(forwarded.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun otherCallsAreNotTakenForSharedText() {
        listOf(
            intentTo(Intent.ACTION_MAIN),
            intentTo(MainActivity.ACTION_SHUFFLE_LIKED),
            intentTo(Intent.ACTION_VIEW).setData("${SpotifyConfig.REDIRECT_URI}?code=abc&state=xyz".toUri()),
            intentTo(Intent.ACTION_VIEW).setData("http://open.spotify.com/track/1".toUri()),
        ).forEach { assertNull(it.toString(), it.sharedText()) }
        assertEquals("nur eine Datei geteilt", "", intentTo(Intent.ACTION_SEND).setType("text/plain").sharedText())
        assertEquals(10_000, intentTo(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "a".repeat(50_000)).sharedText()?.length)
    }

    @Test
    fun androidOffersTheAppOnlyForWhatItOpens() {
        fun isOffered(intent: Intent) = context.packageManager
            .queryIntentActivities(intent.setPackage(context.packageName), PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.name } == listOf(MainActivity::class.java.name)

        fun browse(url: String) = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)

        assertTrue(isOffered(Intent(Intent.ACTION_SEND).setType("text/plain")))
        assertTrue(isOffered(Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")))
        assertTrue(isOffered(browse("${SpotifyConfig.REDIRECT_URI}?code=abc")))
        listOf("spotify:track:1", "https://spotify.link/abc", "https://open.spotify.com.evil.tld/track/1").forEach {
            assertTrue(it, context.packageManager.queryIntentActivities(browse(it).setPackage(context.packageName), PackageManager.MATCH_ALL).isEmpty())
        }
        assertTrue(Intent(Intent.ACTION_SEND).setType("image/png").let { !isOffered(it) })
        val label = context.packageManager
            .queryIntentActivities(Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").setPackage(context.packageName), 0)
            .single().loadLabel(context.packageManager).toString()
        assertTrue(label, label.endsWith("Expressify") && label != "Expressify")
    }
}
