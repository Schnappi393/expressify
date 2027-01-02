package com.spotify.expressive.domain.login

import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.loginReminderTitle
import com.spotify.expressive.ui.i18n.loginValidityText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class LoginValidityTest {

    private val login = SavedLogin(at("2027-01-10T12:00:00Z"))
    private val installedAt = at("2026-10-01T08:00:00Z")
    private val expiry = at("2027-07-09T12:00:00Z")

    private fun at(text: String) = Instant.parse(text).toEpochMilli()

    private fun stateAt(
        now: Long,
        login: SavedLogin? = this.login,
        installedAt: Long = this.installedAt,
        progress: LoginReminderProgress = LoginReminderProgress(),
    ) = loginReminderState(login, installedAt, progress, now)

    @Test
    fun aKnownLoginEndsExactly180DaysLater() {
        val state = stateAt(at("2027-02-01T00:00:00Z"))
        assertEquals(LoginReminderState(end = LoginEnd.ON_DATE, expiresAt = expiry), state)
    }

    @Test
    fun remindersStartExactly14And3And1DayBefore() {
        fun stageBefore(ms: Long) = stateAt(expiry - ms).stage
        assertNull(stageBefore(14 * DAY + 1))
        assertEquals(LoginReminderStage.TWO_WEEKS, stageBefore(14 * DAY))
        assertEquals(LoginReminderStage.TWO_WEEKS, stageBefore(3 * DAY + 1))
        assertEquals(LoginReminderStage.THREE_DAYS, stageBefore(3 * DAY))
        assertEquals(LoginReminderStage.THREE_DAYS, stageBefore(DAY + 1))
        assertEquals(LoginReminderStage.ONE_DAY, stageBefore(DAY))
        assertEquals(LoginReminderStage.ONE_DAY, stageBefore(0))
    }

    @Test
    fun afterTheEndNoDateIsPromisedAnyMore() {
        assertEquals(LoginEnd.ON_DATE, stateAt(expiry - 1).end)
        val state = stateAt(expiry + 40 * DAY)
        assertEquals(LoginEnd.ANY_TIME, state.end)
        assertTrue(state.isCardShown)
    }

    @Test
    fun anOlderLoginIsEstimatedFromTheInstallation() {
        val early = stateAt(at("2027-01-02T00:00:00Z"), login = SavedLogin(null))
        assertEquals(LoginEnd.NOT_BEFORE_DATE, early.end)
        assertEquals(at("2027-03-30T08:00:00Z"), early.expiresAt)
        assertFalse(early.isCardShown)

        val longInstalled = stateAt(at("2027-01-02T00:00:00Z"), login = SavedLogin(null), installedAt = at("2026-02-01T00:00:00Z"))
        assertEquals(LoginEnd.ANY_TIME, longInstalled.end)
        assertTrue(longInstalled.isCardShown)
    }

    @Test
    fun impossibleTimesCountAsUnknown() {
        val now = at("2027-02-01T00:00:00Z")
        // Die Uhr ging bei der Anmeldung weit vor oder stand noch auf 1970
        assertEquals(LoginEnd.NOT_BEFORE_DATE, stateAt(now, login = SavedLogin(now + 30 * DAY)).end)
        assertEquals(LoginEnd.NOT_BEFORE_DATE, stateAt(now, login = SavedLogin(5_000L)).end)
        // Ein paar Sekunden Abweichung gleich nach der Anmeldung schaden nicht
        assertEquals(LoginEnd.ON_DATE, stateAt(now, login = SavedLogin(now + 5_000L)).end)
        // Auch die Installation kann in der Zukunft liegen
        val future = stateAt(now, login = SavedLogin(null), installedAt = now + 400 * DAY)
        assertEquals(now + LOGIN_LIFETIME_MS, future.expiresAt)
        assertFalse(future.isCardShown)
    }

    @Test
    fun withoutALoginNothingIsShown() {
        assertEquals(LoginReminderState(), stateAt(expiry, login = null))
    }

    @Test
    fun aClosedCardReturnsWithTheNextReminderOnly() {
        val closed = LoginReminderProgress(login.loggedInAt, dismissed = LoginReminderStage.TWO_WEEKS)
        assertFalse(stateAt(expiry - 10 * DAY, progress = closed).isCardShown)
        assertTrue(stateAt(expiry - 2 * DAY, progress = closed).isCardShown)
        val closedForGood = closed.copy(dismissed = LoginReminderStage.ONE_DAY)
        assertFalse(stateAt(expiry + 90 * DAY, progress = closedForGood).isCardShown)
    }

    @Test
    fun everyNotificationComesOnceEvenAfterARestart() {
        var saved = LoginReminderProgress()
        val sent = mutableListOf<Pair<Long, LoginReminderStage>>()
        // Alle sechs Stunden eine Prüfung, wie im Hintergrund; gemerkt wird nur, was auch einen Neustart übersteht
        for (hoursLeft in 20 * 24 downTo -48 step 6) {
            val stage = dueLoginNotification(login, stateAt(expiry - hoursLeft * HOUR, progress = saved), saved) ?: continue
            sent += hoursLeft / 24L to stage
            saved = saved.forLogin(login).copy(notified = stage)
        }
        assertEquals(
            listOf(14L to LoginReminderStage.TWO_WEEKS, 3L to LoginReminderStage.THREE_DAYS, 1L to LoginReminderStage.ONE_DAY),
            sent,
        )
    }

    @Test
    fun missedNotificationsAreNotSentLater() {
        val none = LoginReminderProgress()
        assertEquals(LoginReminderStage.ONE_DAY, dueLoginNotification(login, stateAt(expiry - HOUR), none))
        val sent = LoginReminderProgress(login.loggedInAt, notified = LoginReminderStage.ONE_DAY)
        assertNull(dueLoginNotification(login, stateAt(expiry - HOUR), sent))
        // Nach dem Zurückstellen der Uhr kommt eine frühere nicht noch einmal
        assertNull(dueLoginNotification(login, stateAt(expiry - 10 * DAY), sent))
    }

    @Test
    fun aRenewedLoginStartsAgain() {
        val now = expiry - DAY
        val done = LoginReminderProgress(login.loggedInAt, LoginReminderStage.ONE_DAY, LoginReminderStage.ONE_DAY)
        val renewed = SavedLogin(now)
        assertNull(stateAt(now, login = renewed, progress = done).stage)
        val later = stateAt(now + LOGIN_LIFETIME_MS - DAY, login = renewed, progress = done)
        assertTrue(later.isCardShown)
        assertEquals(LoginReminderStage.ONE_DAY, dueLoginNotification(renewed, later, done))
    }

    @Test
    fun theDateFollowsTheTimeZone() {
        val state = stateAt(expiry - 5 * DAY)
        val strings = AppStrings.de
        // 12 Uhr Weltzeit ist in Auckland schon Mitternacht
        assertTrue(strings.loginReminderTitle(state, ZoneId.of("Pacific/Auckland")).contains("10."))
        assertTrue(strings.loginReminderTitle(state, ZoneId.of("America/Los_Angeles")).contains("9."))
        assertTrue(strings.loginValidityText(state, ZoneId.of("Europe/Berlin")).startsWith("Login gültig bis 9."))
        val unknown = state.copy(end = LoginEnd.ANY_TIME)
        assertEquals("Dein Spotify-Login könnte bald ablaufen", strings.loginReminderTitle(unknown))
    }

    private companion object {
        const val HOUR = 60L * 60L * 1000L
        const val DAY = 24L * HOUR
    }
}
