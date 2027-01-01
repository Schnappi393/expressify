package com.spotify.expressive.system

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.demo.DemoData
import com.spotify.expressive.demo.DemoNewReleasesRepository
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NewReleaseMonitorTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val notifications = context.getSystemService(NotificationManager::class.java)

    private fun waitForCount(count: Int) {
        val end = SystemClock.elapsedRealtime() + 5_000L
        while (notifications.activeNotifications.size != count) {
            assertTrue("Erwartet: $count Meldungen", SystemClock.elapsedRealtime() < end)
            SystemClock.sleep(50L)
        }
    }

    /** So räumt das Abmelden auf, damit nichts vom alten Konto stehen bleibt. */
    @Test
    fun allReleasesAndTheirSummaryCanBeRemoved() {
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        notifications.cancelAll()
        waitForCount(0)
        val monitor = NewReleaseMonitor(context)
        monitor.notifyNewReleases(DemoNewReleasesRepository(DemoData(context)).releases.value.take(2))
        waitForCount(3)
        monitor.cancelNotifications()
        waitForCount(0)
    }
}
