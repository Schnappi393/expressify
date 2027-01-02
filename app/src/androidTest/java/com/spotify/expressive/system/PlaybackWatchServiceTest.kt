package com.spotify.expressive.system

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playbackRuleTexts
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Der echte Dienst mit Benachrichtigung. Wann er gebraucht wird, prüft `PlaybackWatchTest`. */
@RunWith(AndroidJUnit4::class)
class PlaybackWatchServiceTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val notifications = context.getSystemService(NotificationManager::class.java)

    private val shown get() = notifications.activeNotifications.firstOrNull { it.id == PlaybackWatchService.NOTIFICATION_ID }?.notification

    /** Ohne Anmeldung spielt nichts, deshalb wird der Bedarf direkt gesetzt. */
    @Suppress("UNCHECKED_CAST")
    private val held = PlaybackWatch::class.java.getDeclaredField("_isHeld").apply { isAccessible = true }
        .get((context.applicationContext as SpotifyApplication).container.playbackWatch) as MutableStateFlow<Boolean>

    private fun waitUntil(what: String, condition: () -> Boolean) {
        // Android zeigt Benachrichtigungen solcher Dienste erst nach etwa zehn Sekunden
        val end = SystemClock.elapsedRealtime() + 20_000L
        while (!condition()) {
            if (SystemClock.elapsedRealtime() > end) throw AssertionError("Nicht eingetreten: $what")
            SystemClock.sleep(50L)
        }
    }

    @Test
    fun serviceRunsExactlyAsLongAsItIsNeeded() {
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        ActivityScenario.launch(ComponentActivity::class.java).use {
            try {
                repeat(2) {
                    held.value = true
                    waitUntil("Benachrichtigung") { shown != null }
                    val title = shown?.extras?.getCharSequence("android.title")?.toString()
                    assertEquals(currentAppStrings.playbackRuleTexts.watchTitle, title)
                    val channel = notifications.getNotificationChannel(shown!!.channelId)
                    assertTrue("leise", channel.importance <= NotificationManager.IMPORTANCE_LOW)
                    held.value = false
                    waitUntil("beendet") { shown == null }
                }
            } finally {
                held.value = false
            }
        }
    }
}
