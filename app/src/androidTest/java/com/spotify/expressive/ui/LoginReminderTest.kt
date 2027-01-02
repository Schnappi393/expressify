package com.spotify.expressive.ui

import android.Manifest
import android.app.NotificationManager
import android.app.job.JobScheduler
import android.content.Context
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.data.settings.AppSettings
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.domain.login.LOGIN_LIFETIME_MS
import com.spotify.expressive.domain.login.SavedLogin
import com.spotify.expressive.domain.repository.AuthState
import com.spotify.expressive.system.LoginCheckJobService
import com.spotify.expressive.system.LoginReminder
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.loginReminderTexts
import com.spotify.expressive.ui.i18n.loginReminderTitle
import com.spotify.expressive.ui.i18n.loginValidityText
import com.spotify.expressive.ui.settings.SettingsCategory
import com.spotify.expressive.ui.settings.SettingsCategoryScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/** Erinnerung vor dem Ende des Logins: Karte, Zeile in den Einstellungen und Benachrichtigungen, mit gestellter Uhr. */
@RunWith(AndroidJUnit4::class)
class LoginReminderTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container = (context.applicationContext as SpotifyApplication).container
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val jobs = context.getSystemService(JobScheduler::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val texts get() = currentAppStrings.loginReminderTexts

    private val start = Instant.parse("2027-02-01T12:00:00Z").toEpochMilli()
    private val expiry = start + LOGIN_LIFETIME_MS

    @Volatile
    private var now = start
    private val login = MutableStateFlow<SavedLogin?>(SavedLogin(start))

    private fun newReminder() = LoginReminder(context, login, scope) { now }

    @Before
    fun setUp() {
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        // Je nach Anmeldung auf dem Gerät räumt die App beim Start auf oder plant ihre Prüfung; erst danach beginnen
        runBlocking { withTimeout(10_000L) { container.authRepository.authState.first { it != AuthState.Loading } } }
        SystemClock.sleep(500L)
        runBlocking { newReminder().clear() }
    }

    @After
    fun tearDown() {
        runBlocking { newReminder().clear() }
        scope.cancel()
    }

    private val isNotified get() = notifications.activeNotifications.any { it.id == LoginReminder.NOTIFICATION_ID }
    private val isScheduled get() = jobs.allPendingJobs.any { it.service.className == LoginCheckJobService::class.java.name && it.isPersisted }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 5_000L
        while (!condition()) {
            assertTrue("Zeit abgelaufen: $what", SystemClock.elapsedRealtime() < end)
            SystemClock.sleep(50L)
        }
    }

    @Test
    fun everyReminderIsSentOnceEvenAfterARestart() {
        val reminder = newReminder()
        runBlocking { reminder.notifyIfDue() }
        SystemClock.sleep(300L)
        assertFalse("noch viel zu früh", isNotified)

        now = expiry - 14 * DAY
        runBlocking { reminder.notifyIfDue() }
        waitUntil("erste Erinnerung") { isNotified }
        notifications.cancel(LoginReminder.NOTIFICATION_ID)
        waitUntil("weggewischt") { !isNotified }

        val afterRestart = newReminder()
        runBlocking { afterRestart.notifyIfDue() }
        SystemClock.sleep(500L)
        assertFalse("kam schon", isNotified)

        now = expiry - DAY
        runBlocking { afterRestart.notifyIfDue() }
        waitUntil("letzte Erinnerung") { isNotified }

        login.value = SavedLogin(now)
        waitUntil("nach dem Erneuern erledigt") { !isNotified && !afterRestart.state.value.isCardShown }
    }

    @Test
    fun theCheckIsPlannedUntilLogout() {
        val reminder = newReminder()
        reminder.schedule()
        assertTrue(isScheduled)
        runBlocking { reminder.clear() }
        assertFalse(isScheduled)
    }

    @Test
    fun theHomeCardRenewsAndCanBeClosed() {
        now = expiry - 10 * DAY
        val reminder = newReminder()
        var renewals = 0
        val app = DemoApp(compose)
        app.loginReminder = reminder
        app.onReAuthenticate = { renewals++ }
        app.start()
        app.waitForText(currentAppStrings.loginReminderTitle(reminder.state.value))
        app.tapText(texts.renewNow)
        assertEquals(1, renewals)
        assertTrue("bleibt, bis die Anmeldung geklappt hat", app.isShown(texts.renewNow))

        app.tapDescription(texts.close)
        app.waitFor("Karte geschlossen") { !app.isShown(texts.renewNow) }

        now = expiry - 2 * DAY
        reminder.refresh()
        app.waitForText(texts.renewNow)
        login.value = SavedLogin(now)
        app.waitFor("Karte nach dem Erneuern weg") { !app.isShown(texts.renewNow) }
    }

    @Test
    fun theSettingsSayHowLongTheLoginLasts() {
        val reminder = newReminder()
        waitUntil("gelesen") { reminder.state.value.end != null }
        var renewals = 0
        val app = DemoApp(compose)
        app.show {
            val state by reminder.state.collectAsStateWithLifecycle()
            SettingsCategoryScreen(
                category = SettingsCategory.SYSTEM,
                settings = AppSettings(),
                settingsRepository = container.settingsRepository,
                isRemoteConnected = true,
                bottomContentPadding = 0.dp,
                onBack = {},
                onReconnectRemote = {},
                onOpenDiagnostics = {},
                onLogout = {},
                loginState = state,
                onRenewLogin = { renewals++ },
            )
        }
        app.scrollTo(currentAppStrings.loginValidityText(reminder.state.value))
        app.tapText(texts.renew)
        assertEquals(1, renewals)
    }

    private companion object {
        const val DAY = 24L * 60L * 60L * 1000L
    }
}
