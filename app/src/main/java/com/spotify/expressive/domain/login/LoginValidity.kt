package com.spotify.expressive.domain.login

import androidx.compose.runtime.Immutable

/** Ein bestehender Login. Bei älteren ist nicht gespeichert, seit wann es ihn gibt; dann ist [loggedInAt] `null`. */
data class SavedLogin(val loggedInAt: Long?)

/** Wann erinnert wird, von der ersten bis zur letzten Erinnerung. */
enum class LoginReminderStage(val daysBefore: Int) {
    TWO_WEEKS(14),
    THREE_DAYS(3),
    ONE_DAY(1),
}

/** Was sich über das Ende des Logins sagen lässt. */
enum class LoginEnd {
    ON_DATE,

    /** Die Anmeldung war irgendwann nach der Installation, früher kann der Login also nicht enden. */
    NOT_BEFORE_DATE,
    ANY_TIME,
}

/** Erledigte Erinnerungen; sie gelten nur für den Login, der um [loggedInAt] begann. */
data class LoginReminderProgress(
    val loggedInAt: Long? = null,
    val dismissed: LoginReminderStage? = null,
    val notified: LoginReminderStage? = null,
) {
    fun forLogin(login: SavedLogin): LoginReminderProgress =
        if (login.loggedInAt == loggedInAt) this else LoginReminderProgress(login.loggedInAt)
}

/** Ohne [end] ist niemand angemeldet oder noch nichts gelesen. */
@Immutable
data class LoginReminderState(
    val end: LoginEnd? = null,
    val expiresAt: Long = 0L,
    val stage: LoginReminderStage? = null,
    val isCardShown: Boolean = false,
)

private const val DAY_MS = 24L * 60L * 60L * 1000L

/** So lange nach der Anmeldung beendet Spotify jeden Login, auch wenn er zwischendurch erneuert wurde. */
const val LOGIN_LIFETIME_MS = 180L * DAY_MS

/** 1. Januar 2027: Vorher wurde der Zeitpunkt noch nicht gespeichert, ein früherer stammt also von einer falsch gehenden Uhr. */
private const val EARLIEST_SAVED_LOGIN = 1_798_761_600_000L

/** So weit darf die Uhr bei der Anmeldung vorgegangen sein, ohne dass der Zeitpunkt unbrauchbar wird. */
private const val CLOCK_TOLERANCE_MS = DAY_MS

/**
 * Stand der Erinnerung zum Zeitpunkt [now]. Ist der Beginn des Logins unbekannt oder unmöglich, zählt
 * [firstInstalledAt] als frühester möglicher.
 */
fun loginReminderState(
    login: SavedLogin?,
    firstInstalledAt: Long,
    progress: LoginReminderProgress,
    now: Long,
): LoginReminderState {
    if (login == null) return LoginReminderState()
    val loggedInAt = login.loggedInAt?.takeIf { it in EARLIEST_SAVED_LOGIN..now + CLOCK_TOLERANCE_MS }
    val expiresAt = (loggedInAt ?: minOf(firstInstalledAt, now)) + LOGIN_LIFETIME_MS
    val stage = LoginReminderStage.entries.lastOrNull { now >= expiresAt - it.daysBefore * DAY_MS }
    return LoginReminderState(
        end = when {
            now >= expiresAt -> LoginEnd.ANY_TIME
            loggedInAt == null -> LoginEnd.NOT_BEFORE_DATE
            else -> LoginEnd.ON_DATE
        },
        expiresAt = expiresAt,
        stage = stage,
        isCardShown = stage.isNewAfter(progress.forLogin(login).dismissed),
    )
}

/** Die fällige Benachrichtigung oder `null`. Verpasste frühere entfallen, jede kommt höchstens einmal. */
fun dueLoginNotification(
    login: SavedLogin,
    state: LoginReminderState,
    progress: LoginReminderProgress,
): LoginReminderStage? = state.stage?.takeIf { it.isNewAfter(progress.forLogin(login).notified) }

private fun LoginReminderStage?.isNewAfter(done: LoginReminderStage?): Boolean = this != null && (done == null || this > done)
