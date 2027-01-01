package com.spotify.expressive.system

import android.Manifest
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.releaseTexts
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Der Sleep-Timer als laufende Anzeige mit echtem Dienst: Benachrichtigung, Aktionen und Medienlautstärke. */
@RunWith(AndroidJUnit4::class)
class SleepTimerServiceTest {

    private val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val timer = (context.applicationContext as SpotifyApplication).container.sleepTimerManager
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val volumeBefore = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    private lateinit var activity: ActivityScenario<ComponentActivity>

    private val shown: Notification?
        get() = notifications.activeNotifications.firstOrNull { it.id == SleepTimerService.NOTIFICATION_ID }?.notification

    private val volume: Int get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)

    @Before
    fun setUp() {
        uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, LOUD, 0)
        timer.setFadeOutEnabled(true)
        timer.setFadeOutDuration(15)
        activity = ActivityScenario.launch(ComponentActivity::class.java)
    }

    @After
    fun tearDown() {
        timer.cancel()
        timer.setFadeOutDuration(30)
        waitUntil("alles beendet") { shown == null && !isServiceRunning() && !keepsPhoneAwake() }
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, volumeBefore, 0)
        activity.close()
    }

    @Suppress("DEPRECATION") // Für die eigenen Dienste liefert die Abfrage weiterhin alles
    private fun isServiceRunning(): Boolean = context.getSystemService(ActivityManager::class.java)
        .getRunningServices(Int.MAX_VALUE)
        .any { it.service.className == SleepTimerService::class.java.name }

    /** Wartet, bis der Befehl fertig ist. */
    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(uiAutomation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    private fun keepsPhoneAwake(): Boolean =
        shell("dumpsys power").lines().any { "PARTIAL_WAKE_LOCK" in it && "'${context.packageName}:SleepTimer'" in it }

    private fun waitUntil(what: String, timeoutMs: Long = 10_000L, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (!condition()) {
            assertTrue("Zeit abgelaufen: $what", SystemClock.elapsedRealtime() < end)
            SystemClock.sleep(50L)
        }
    }

    private fun Notification.title(): String? = extras.getString(Notification.EXTRA_TITLE)
    private fun Notification.text(): String? = extras.getString(Notification.EXTRA_TEXT)
    private fun Notification.minutesLeft(): Long = Math.round((`when` - System.currentTimeMillis()) / 60_000.0)

    @Test
    fun countdownIsShownAndItsActionsWork() {
        timer.startMinutes(30, activeExternalDevice = null)
        waitUntil("Anzeige") { shown != null }

        val first = checkNotNull(shown)
        assertEquals(currentAppStrings.playerTexts.sleepTimer, first.title())
        assertEquals(30L, first.minutesLeft())
        assertTrue(first.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(first.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertTrue(first.flags and Notification.FLAG_FOREGROUND_SERVICE != 0)
        assertTrue(first.flags and Notification.FLAG_ONGOING_EVENT != 0)
        val texts = currentAppStrings.releaseTexts
        assertEquals(listOf(texts.timerExtend.fill("minutes" to 5), texts.timerEnd), first.actions.map { it.title.toString() })

        first.actions[0].actionIntent.send()
        waitUntil("verlängert") { shown?.minutesLeft() == 35L }
        assertEquals(35, Math.round(timer.state.value.remainingSeconds / 60.0))

        checkNotNull(shown).actions[1].actionIntent.send()
        waitUntil("beendet") { shown == null && !isServiceRunning() }
        assertFalse(timer.state.value.isActive)
    }

    @Test
    fun restartedTimerKeepsItsDisplay() {
        timer.startMinutes(30, activeExternalDevice = null)
        waitUntil("erster Timer") { shown?.minutesLeft() == 30L }
        timer.startMinutes(45, activeExternalDevice = null)
        waitUntil("zweiter Timer") { shown?.minutesLeft() == 45L }
        SystemClock.sleep(1_000L)
        assertEquals(45L, shown?.minutesLeft())
        assertTrue(isServiceRunning() && keepsPhoneAwake())
    }

    @Test
    fun extendingWhileFadingBringsTheVolumeBack() {
        timer.setFadeOutDuration(60)
        timer.startMinutes(1, activeExternalDevice = null)
        waitUntil("leiser", timeoutMs = 20_000L) { volume < LOUD && shown?.text() == currentAppStrings.playerTexts.fadingMusic }

        checkNotNull(shown).actions[0].actionIntent.send()
        waitUntil("wieder laut") { volume == LOUD && !timer.state.value.isFadingOut }
        waitUntil("Uhrzeit statt Ausblenden") { shown?.text() != currentAppStrings.playerTexts.fadingMusic }
        assertTrue(timer.state.value.isActive)
        assertEquals(6L, shown?.minutesLeft())
    }

    @Test
    fun cancellingWhileFadingLeavesNothingBehind() {
        timer.setFadeOutDuration(60)
        timer.startMinutes(1, activeExternalDevice = null)
        waitUntil("leiser", timeoutMs = 20_000L) { volume < LOUD }

        timer.cancel()
        assertEquals(LOUD, volume)
        waitUntil("beendet") { shown == null && !isServiceRunning() }
        SystemClock.sleep(600L)
        assertEquals(LOUD, volume)
        assertFalse(timer.state.value.isActive || timer.state.value.isFadingOut)
    }

    @Test
    fun timerRunsOutInTheBackground() {
        timer.startMinutes(1, activeExternalDevice = null)
        waitUntil("Anzeige") { shown != null }
        activity.moveToState(Lifecycle.State.CREATED)

        waitUntil("leiser", timeoutMs = 60_000L) { volume < LOUD }
        waitUntil("abgelaufen", timeoutMs = 30_000L) { !timer.state.value.isActive }
        assertEquals(LOUD, volume)
        waitUntil("alles beendet") { shown == null && !isServiceRunning() }
    }

    /** Wie bei eingeschränktem Akkuverbrauch: Das System übergeht den Vordergrunddienst dann ohne Fehler. */
    @Test
    fun timerRunsAloneWhenTheSystemRefusesTheService() {
        shell("cmd appops set ${context.packageName} START_FOREGROUND ignore")
        try {
            timer.startMinutes(30, activeExternalDevice = null)
            SystemClock.sleep(1_500L)
            assertFalse(isServiceRunning())

            // Auch eine spätere Änderung darf keine Benachrichtigung hinterlassen, die niemand mehr entfernt
            timer.extend(5)
            SystemClock.sleep(1_000L)
            assertNull(shown)
            assertEquals(35, Math.round(timer.state.value.remainingSeconds / 60.0))
        } finally {
            shell("cmd appops set ${context.packageName} START_FOREGROUND allow")
        }
    }

    @Test
    fun endOfSongShowsNoCountdown() {
        val notice = SleepTimerNotice(timerId = 1L, endRealtimeMs = null, isEpisode = false, isFading = false)
        val notification = SleepTimerService.buildNotification(context, notice)
        val texts = currentAppStrings.releaseTexts
        assertFalse(notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertEquals(texts.timerStopsAfterSong, notification.text())
        assertEquals(listOf(texts.timerEnd), notification.actions.map { it.title.toString() })
    }

    @Test
    fun displayMayBecomeALiveUpdate() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return
        listOf(600_000L, null).forEach { end ->
            val notice = SleepTimerNotice(timerId = 1L, endRealtimeMs = end, isEpisode = false, isFading = false)
            assertTrue(SleepTimerService.buildNotification(context, notice).hasPromotableCharacteristics())
        }
        assertNull(SleepTimerNotice(1L, 600_000L, isEpisode = false, isFading = false).chipText(currentAppStrings))
    }

    private companion object {
        const val LOUD = 10
    }
}
