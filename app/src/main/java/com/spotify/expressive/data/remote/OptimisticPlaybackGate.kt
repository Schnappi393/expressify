package com.spotify.expressive.data.remote

import com.spotify.expressive.domain.model.PlayerUiState
import kotlin.math.abs

/**
 * Hält fest, welchen Zustand die UI nach einer Nutzeraktion bereits vorwegnimmt, und entscheidet,
 * ob eine eintreffende Rückmeldung (App-Remote-Event oder Web-API-Antwort) dazu passt oder noch den
 * Zustand *vor* der Aktion beschreibt.
 *
 * Ohne diese Schranke springt der Player nach einem Song-Wechsel kurz auf den alten Titel zurück, weil
 * Spotify noch ein oder zwei Meldungen zum bisherigen Song nachliefert.
 *
 * Reine Logik ohne Android-Abhängigkeiten; alle Zugriffe sind synchronisiert, da SDK-Callbacks (Main),
 * Polling (Default) und Befehle (IO) parallel darauf zugreifen.
 */
internal class OptimisticPlaybackGate(
    private val holdMs: Long,
    private val maxInFlightHoldMs: Long,
    private val settleMs: Long = DEFAULT_SETTLE_MS,
) {
    /** Wie mit einer App-Remote-Meldung umzugehen ist. */
    enum class RemoteVerdict {
        ACCEPT,

        /** Song und Status stimmen, die Position stammt aber noch von vor der Nutzeraktion. */
        ACCEPT_KEEP_POSITION,
        REJECT,
    }

    private var targetUri: String? = null
    private var startedAtMs: Long = 0L
    private var startPositionMs: Long = 0L
    private var expiresAtMs: Long = 0L
    private var commandsInFlight: Int = 0
    private var snapshot: PlayerUiState? = null

    /**
     * Spotify hat den Zielsong bestätigt. Direkt danach können trotzdem noch Meldungen zu überholten Songs
     * eintreffen (z. B. „Weiter“ und sofort „Zurück“), deshalb gilt die Schranke noch bis [settleUntilMs].
     */
    private var confirmed: Boolean = false
    private var settleUntilMs: Long = 0L

    /** Seit der letzten übernommenen Meldung wurde etwas verworfen – am Ende einmal bei Spotify nachfragen. */
    private var hasDiscardedReport: Boolean = false

    /** URIs, die durch die laufende Aktion bereits überholt sind (alter Song und übersprungene Ziele). */
    private val supersededUris = HashSet<String>()

    /** Dieselben Songs für die Web API, die auch nach der Bestätigung noch kurz den alten Song liefern kann. */
    private val staleForWebUris = HashSet<String>()
    private var staleForWebUntilMs: Long = 0L

    private var expectedPaused: Boolean? = null
    private var expectedPausedUntilMs: Long = 0L

    private var expectedSeekMs: Long = -1L
    private var expectedSeekUri: String? = null
    private var expectedSeekAtMs: Long = 0L
    private var expectedSeekUntilMs: Long = 0L

    /** Der vorweggenommene Song, solange Spotify ihn noch nicht bestätigt hat. */
    @get:Synchronized
    val target: String? get() = if (confirmed) null else targetUri

    /** Der zuletzt bestätigte Song vor der laufenden Vorwegnahme. */
    @get:Synchronized
    val uriBefore: String? get() = snapshot?.trackUri

    /**
     * Beginnt eine neue Vorwegnahme. [current] ist der Zustand, der bis eben sichtbar war,
     * [startPositionMs] die Stelle, an der der Song beginnen soll.
     */
    @Synchronized
    fun begin(uri: String, current: PlayerUiState, nowMs: Long, startPositionMs: Long = 0L) {
        retireIfSettled(nowMs)
        if (targetUri == null) supersededUris.clear()
        if (targetUri == null || confirmed) snapshot = current
        current.trackUri?.let { supersededUris += it }
        targetUri?.let { supersededUris += it }
        supersededUris -= uri
        staleForWebUris -= uri
        targetUri = uri
        confirmed = false
        settleUntilMs = 0L
        hasDiscardedReport = false
        startedAtMs = nowMs
        this.startPositionMs = startPositionMs.coerceAtLeast(0L)
        expiresAtMs = nowMs + holdMs
        // Ein gestarteter Song lädt kurz; „pausiert“ aus der Web API ist in dieser Zeit kein echter Stopp
        expectPaused(false, nowMs)
        expectedSeekMs = -1L
    }

    /** Solange ein Song-Wechsel noch unterwegs ist, läuft das Haltefenster nicht vorzeitig ab. */
    @Synchronized
    fun commandStarted(nowMs: Long) {
        // Eine längst abgeschlossene Vorwegnahme darf durch einen neuen Befehl nicht wieder aufleben
        retireIfSettled(nowMs)
        commandsInFlight++
    }

    @Synchronized
    fun commandFinished(nowMs: Long) {
        commandsInFlight = (commandsInFlight - 1).coerceAtLeast(0)
        if (targetUri != null && commandsInFlight == 0) {
            expiresAtMs = maxOf(expiresAtMs, nowMs + holdMs)
            if (confirmed) {
                settleUntilMs = maxOf(settleUntilMs, nowMs + settleMs)
                staleForWebUntilMs = maxOf(staleForWebUntilMs, expiresAtMs)
            }
        }
    }

    @Synchronized
    fun remainingHoldMs(nowMs: Long): Long {
        if (targetUri == null) return 0L
        val byTimer = (if (confirmed) settleUntilMs else expiresAtMs) - nowMs
        val byCommand = if (commandsInFlight > 0) startedAtMs + maxInFlightHoldMs - nowMs else 0L
        return maxOf(byTimer, byCommand).coerceAtLeast(0L)
    }

    fun isHolding(nowMs: Long): Boolean = remainingHoldMs(nowMs) > 0L

    /**
     * App-Remote-Meldungen kommen geordnet an: Alles, was nicht zum überholten Bestand gehört, ist
     * neuer als die Nutzeraktion und gilt – auch wenn Spotify einen anderen Song gewählt hat als erwartet.
     */
    @Synchronized
    fun evaluateRemoteState(
        uri: String?,
        positionMs: Long,
        isPaused: Boolean,
        nowMs: Long,
    ): RemoteVerdict {
        releaseIfExpired(nowMs)
        if (targetUri != null) {
            if (uri.isNullOrBlank() || uri in supersededUris) {
                hasDiscardedReport = true
                return RemoteVerdict.REJECT
            }
            confirm(nowMs)
            if (isBeyondPossibleStart(uri, positionMs, nowMs)) {
                hasDiscardedReport = true
                return RemoteVerdict.ACCEPT_KEEP_POSITION
            }
        }
        if (isBeforeSeek(uri, positionMs, isPaused, nowMs)) {
            hasDiscardedReport = true
            return RemoteVerdict.ACCEPT_KEEP_POSITION
        }
        hasDiscardedReport = false
        expectedPaused = null
        expectedSeekMs = -1L
        return RemoteVerdict.ACCEPT
    }

    /** Die Web API hinkt nach und liefert ungeordnet; im Haltefenster zählt deshalb nur der Zielsong. */
    @Synchronized
    fun shouldAcceptWebState(
        uri: String?,
        isPlaying: Boolean,
        progressMs: Long,
        nowMs: Long,
    ): Boolean {
        if (nowMs < staleForWebUntilMs && uri in staleForWebUris) return false
        if (!confirmed) {
            val acceptedByTarget = PlaybackOptimisticPolicy.shouldAcceptWebState(
                returnedUri = uri,
                optimisticTargetUri = targetUri,
                nowMs = nowMs,
                optimisticExpiresAtMs = nowMs + remainingHoldMs(nowMs),
            )
            if (!acceptedByTarget) return false
        }
        if (isHolding(nowMs) && isBeyondPossibleStart(uri, progressMs, nowMs)) return false

        val paused = expectedPaused
        if (paused != null && nowMs < expectedPausedUntilMs && isPlaying == paused) return false

        if (isSeekExpectedFor(uri) && nowMs < expectedSeekUntilMs) {
            val elapsed = if (isPlaying) nowMs - expectedSeekAtMs else 0L
            if (abs(progressMs - (expectedSeekMs + elapsed)) > SEEK_TOLERANCE_MS) return false
        }
        return true
    }

    /** Eine Web-API-Antwort wurde übernommen und bestätigt damit den angezeigten Stand. */
    @Synchronized
    fun webStateAccepted(nowMs: Long) {
        if (targetUri != null) confirm(nowMs)
        hasDiscardedReport = false
        expectedPaused = null
        expectedSeekMs = -1L
    }

    /** `true`, solange nach „Play“ noch keine Bestätigung da ist – ein leerer Player zählt dann nicht. */
    @Synchronized
    fun isExpectingPlayback(nowMs: Long): Boolean =
        isHolding(nowMs) || (expectedPaused == false && nowMs < expectedPausedUntilMs)

    @Synchronized
    fun expectPaused(paused: Boolean, nowMs: Long) {
        expectedPaused = paused
        expectedPausedUntilMs = nowMs + holdMs
    }

    /** [uri] ist der Song, in dem gespult wird; der nächste Song beginnt trotzdem ganz normal bei 0:00. */
    @Synchronized
    fun expectSeek(positionMs: Long, nowMs: Long, uri: String? = null) {
        expectedSeekMs = positionMs.coerceAtLeast(0L)
        expectedSeekUri = uri
        expectedSeekAtMs = nowMs
        expectedSeekUntilMs = nowMs + holdMs
        startPositionMs = expectedSeekMs
        startedAtMs = nowMs
    }

    /**
     * Beendet das Haltefenster. `true` bedeutet: Der Zielsong blieb unbestätigt oder zuletzt wurde etwas
     * verworfen – die Anzeige muss einmal mit Spotify abgeglichen werden.
     */
    @Synchronized
    fun finishHold(nowMs: Long): Boolean {
        val needsSync = hasDiscardedReport || (targetUri != null && !confirmed)
        hasDiscardedReport = false
        releaseIfExpired(nowMs)
        return needsSync
    }

    /** Ziel aufgegeben – ab jetzt gilt wieder jede Rückmeldung. */
    @Synchronized
    fun clear() {
        targetUri = null
        confirmed = false
        expiresAtMs = 0L
        settleUntilMs = 0L
        startedAtMs = 0L
        startPositionMs = 0L
        snapshot = null
        hasDiscardedReport = false
        supersededUris.clear()
        staleForWebUris.clear()
        staleForWebUntilMs = 0L
        expectedPaused = null
        expectedSeekMs = -1L
    }

    /** Liefert den Zustand vor der Vorwegnahme und beendet sie. */
    @Synchronized
    fun rollback(): PlayerUiState? {
        val previous = snapshot
        clear()
        return previous
    }

    private fun confirm(nowMs: Long) {
        if (confirmed) return
        confirmed = true
        snapshot = null
        settleUntilMs = nowMs + settleMs
        staleForWebUris.clear()
        staleForWebUris += supersededUris
        staleForWebUntilMs = expiresAtMs
    }

    private fun releaseIfExpired(nowMs: Long) {
        if (targetUri == null || isHolding(nowMs)) return
        if (confirmed) retireIfSettled(nowMs) else clear()
    }

    private fun retireIfSettled(nowMs: Long) {
        if (!confirmed || isHolding(nowMs)) return
        targetUri = null
        confirmed = false
        supersededUris.clear()
    }

    /**
     * Beim Songwechsel meldet Spotify kurz den neuen Song mit der Position des alten. Weiter als die seit dem
     * Start vergangene Zeit kann er aber nicht sein. Episoden setzt Spotify selbst an der gemerkten Stelle fort.
     */
    private fun isBeyondPossibleStart(uri: String?, positionMs: Long, nowMs: Long): Boolean =
        uri != null && uri == targetUri && !uri.startsWith("spotify:episode:") &&
            positionMs > startPositionMs + (nowMs - startedAtMs) + START_TOLERANCE_MS

    private fun isBeforeSeek(uri: String?, positionMs: Long, isPaused: Boolean, nowMs: Long): Boolean {
        if (!isSeekExpectedFor(uri) || nowMs >= expectedSeekAtMs + REMOTE_SEEK_HOLD_MS) return false
        val elapsed = if (isPaused) 0L else nowMs - expectedSeekAtMs
        return abs(positionMs - (expectedSeekMs + elapsed)) > REMOTE_SEEK_TOLERANCE_MS
    }

    private fun isSeekExpectedFor(uri: String?): Boolean =
        expectedSeekMs >= 0L && (expectedSeekUri == null || expectedSeekUri == uri)

    companion object {
        const val SEEK_TOLERANCE_MS = 3_000L
        const val DEFAULT_SETTLE_MS = 600L

        /** So lange kann nach dem Spulen noch eine App-Remote-Meldung mit der alten Position eintreffen. */
        const val REMOTE_SEEK_HOLD_MS = 1_200L
        private const val REMOTE_SEEK_TOLERANCE_MS = 1_500L
        private const val START_TOLERANCE_MS = 1_500L
    }
}

/**
 * Begrenzt automatische Wiederverbindungen: höchstens [maxAttempts] Verluste innerhalb von [windowMs]
 * werden sofort repariert, danach übernimmt die Web API bis zum nächsten Zeitfenster.
 */
internal class ReconnectBudget(
    private val maxAttempts: Int,
    private val windowMs: Long,
) {
    private val attempts = ArrayDeque<Long>()

    @Synchronized
    fun tryAcquire(nowMs: Long): Boolean {
        while (attempts.isNotEmpty() && nowMs - attempts.first() >= windowMs) {
            attempts.removeFirst()
        }
        if (attempts.size >= maxAttempts) return false
        attempts.addLast(nowMs)
        return true
    }

    @Synchronized
    fun reset() {
        attempts.clear()
    }
}
