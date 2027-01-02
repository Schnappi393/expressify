package com.spotify.expressive.domain.playback

/** Was gerade läuft, auf das Nötige für die Regeln verkürzt. */
data class PlaybackMoment(
    val uri: String?,
    val positionMs: Long,
    val durationMs: Long,
    val isPlaying: Boolean,
    /** Wann Spotify diesen Stand gemeldet hat, nach derselben Uhr wie `now`. */
    val reportedAtMs: Long,
    val speed: Float = 1f,
    /** Spotify hat den Titel noch nicht bestätigt; [positionMs] ist die Stelle, an der er beginnen soll. */
    val isAnnounced: Boolean = false,
    /** Das Gerät wechselt, Meldungen können noch vom alten stammen. */
    val isSwitchingDevice: Boolean = false,
    /** Auf diesem Handy und direkt verbunden, also mit sofortigen Meldungen und ohne Kontingent. */
    val isOnPhone: Boolean = true,
    val isEpisode: Boolean = false,
    val repeatsSong: Boolean = false,
    /** Der Sleep-Timer hält am Ende dieses Titels an. */
    val stopsAtEnd: Boolean = false,
    val canSeek: Boolean = true,
    val canSkipNext: Boolean = true,
) {
    val isMoving: Boolean get() = isPlaying && speed > 0.1f
}

/** Gemerkter Ausschnitt des laufenden Songs; bei einer Podcast-Folge ist [startMs] das Ende des Intros. */
data class TitleRules(val startMs: Long = 0L, val endMs: Long? = null)

sealed interface RuleAction {
    /** Die Aktion gilt nur, solange dieser Titel läuft. */
    val uri: String

    data class JumpTo(override val uri: String, val positionMs: Long, val cause: JumpCause) : RuleAction
    data class PlayNext(override val uri: String) : RuleAction
}

enum class JumpCause { START, REPEAT, LOOP }

/** Warum eine Schleife aufhört. */
enum class LoopEnd { SONG_CHANGED, TOO_SHORT_FOR_DEVICE, SLEEP_TIMER, NO_EFFECT }

data class RuleStep(
    val action: RuleAction? = null,
    val loopEnd: LoopEnd? = null,
    /** Nach dieser Zeit erneut prüfen; `null`, wenn erst eine neue Meldung etwas ändern kann. */
    val checkInMs: Long? = null,
    /** Der bekannte Stand ist zu alt, um danach zu handeln. */
    val needsFreshState: Boolean = false,
)

/**
 * Entscheidet, wann gesprungen oder weitergeschaltet wird: Schleife, eigener Start und Schluss eines Songs, Intro eines
 * Podcasts. Reine Logik: [step] bekommt den aktuellen Stand und liefert höchstens eine Aktion.
 *
 * - Solange die Anzeige Spotify vorauseilt oder das Gerät wechselt, passiert nichts. Ein Sprung träfe den falschen Song.
 * - Jedes Ereignis (Beginn, Erreichen des Schlusses) löst höchstens eine Aktion aus, danach gilt eine Ruhezeit.
 * - Wer selbst spult, behält recht.
 */
class PlaybackRuleEngine {

    /** Ein Titel vom ersten bestätigten Erscheinen bis zum bestätigten Wechsel. */
    private class Title(val uri: String) {
        var beganAtMs = 0L
        /** Seit wann der Titel auf dem jetzigen Gerät läuft. */
        var arrivedAtMs = 0L
        /** Stelle, an der der Titel auf Wunsch beginnen sollte. */
        var wishMs = 0L

        // Letzter Blick; daraus ergibt sich, wo die Wiedergabe jetzt stehen müsste
        var seenPositionMs = 0L
        var seenAtMs = 0L
        var wasMoving = false
        var speed = 1f
        var isOnPhone = true

        /** Ab wann der Sprung zum Start fällig ist; `null`, wenn keiner ansteht. */
        var startDueAtMs: Long? = null
        var endMs: Long? = null
        /** Der Schluss liegt noch vor der Wiedergabe und wurde nicht durch Spulen übergangen. */
        var isEndAhead = false
        var hasAskedBeforeEnd = false
        /** Am Schluss ging es zum nächsten Song; das kann noch einmal derselbe sein. */
        var hasLeftAtEnd = false

        var restUntilMs = 0L
        var restartQuietUntilMs = 0L
        var handsOffUntilMs = 0L

        var loopId: Long? = null
        var loopRestUntilMs = 0L
        var isLoopJumpOpen = false
        var idleJumps = 0
        var brokenJumps = 0

        fun expectedAt(now: Long, durationMs: Long): Long {
            val elapsed = if (wasMoving) ((now - seenAtMs) * speed).toLong() else 0L
            return (seenPositionMs + elapsed).coerceAtMost(durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE)
        }
    }

    private class Announcement(val uri: String, val positionMs: Long, val sinceMs: Long, val isPlaying: Boolean) {
        /** Ein fehlgeschlagener Start fällt auf den alten Stand zurück, der viel weiter sein kann. */
        fun fits(positionMs: Long, now: Long): Boolean =
            positionMs <= this.positionMs + (if (isPlaying) now - sinceMs else 0L) + START_SLACK_MS
    }

    private var title: Title? = null
    private var announcement: Announcement? = null
    private var hasMoved = false
    private val recentActions = ArrayDeque<Long>()

    @Synchronized
    fun reset() {
        title = null
        announcement = null
        hasMoved = false
    }

    /** [rules] ist `null`, solange noch unbekannt ist, zu welchem Podcast die Folge gehört. */
    @Synchronized
    fun step(now: Long, moment: PlaybackMoment, rules: TitleRules?, loop: SongLoop? = null): RuleStep {
        val uri = moment.uri ?: return RuleStep()
        if (moment.isAnnounced) announcement = announced(now, uri, moment)
        if (moment.isSwitchingDevice) hasMoved = true
        if (moment.isAnnounced || moment.isSwitchingDevice) {
            return RuleStep(checkInMs = UNCONFIRMED_CHECK_MS.takeIf { moment.isPlaying })
        }

        val timing = Timing.of(moment.isOnPhone)
        val current = observe(now, uri, moment, timing)
        val range = SongRange(rules?.startMs ?: 0L, rules?.endMs).fitting(moment.durationMs)
        if (range.endMs != current.endMs) {
            current.endMs = range.endMs
            // Wer den Schluss gerade auf die gehörte Stelle setzt, soll nicht sofort im nächsten Song landen
            current.isEndAhead = range.endMs != null && moment.positionMs < range.endMs - END_EDIT_MARGIN_MS
            current.hasAskedBeforeEnd = false
        }
        return if (loop == null) rangeStep(now, moment, current, rules, range, timing) else loopStep(now, moment, current, loop, timing)
    }

    /** Der Nutzer spult in der App nach [targetMs]. Vor dem eigentlichen Spulen aufrufen. */
    @Synchronized
    fun onUserSeek(now: Long, targetMs: Long) {
        val current = title ?: return
        val timing = Timing.of(current.isOnPhone)
        current.startDueAtMs = null
        current.handsOffUntilMs = now + timing.handsOffMs
        current.loopRestUntilMs = now + timing.restMs
        current.isLoopJumpOpen = false
        current.endMs?.let { current.isEndAhead = targetMs < it }
        current.hasAskedBeforeEnd = false
        current.seenPositionMs = targetMs
        current.seenAtMs = now
    }

    /** Nach jeder Aktion melden, ob sich der Befehl absetzen ließ. Die Ruhezeit beginnt damit von vorn. */
    @Synchronized
    fun onActionFinished(now: Long, action: RuleAction, succeeded: Boolean) {
        val current = title?.takeIf { it.uri == action.uri } ?: return
        if (action is RuleAction.JumpTo && action.cause == JumpCause.LOOP) {
            current.brokenJumps = if (succeeded) 0 else current.brokenJumps + 1
        }
        current.restUntilMs = maxOf(current.restUntilMs, now + Timing.of(current.isOnPhone).restMs)
    }

    /** Wo [uri] für den Sleep-Timer endet. Wer hinter den Schluss gespult hat, hört bis zum echten Ende. */
    @Synchronized
    fun endOf(uri: String?, durationMs: Long): Long =
        title?.takeIf { it.uri == uri && it.isEndAhead }?.endMs ?: durationMs

    /** Ob die laufende Folge auf diesem Gerät zur Ruhe gekommen ist. Davor kann das gemeldete Tempo noch das alte sein. */
    @Synchronized
    fun settlesInMs(now: Long, uri: String?): Long? =
        title?.takeIf { it.uri == uri }?.let { (it.arrivedAtMs + EPISODE_SETTLE_MS - now).coerceAtLeast(0L) }

    private fun announced(now: Long, uri: String, moment: PlaybackMoment): Announcement {
        val previous = announcement?.takeIf { it.uri == uri }
        if (previous != null) {
            val latest = previous.positionMs + if (previous.isPlaying) now - previous.sinceMs else 0L
            if (moment.positionMs in previous.positionMs - ANNOUNCED_SLACK_MS..latest + ANNOUNCED_SLACK_MS) {
                // Pausiert vergeht keine Zeit, sonst passte nach einer Stunde jede Stelle zum gewünschten Beginn
                val since = if (previous.isPlaying) previous.sinceMs else now
                return Announcement(uri, previous.positionMs, since, moment.isPlaying)
            }
        }
        return Announcement(uri, moment.positionMs, now, moment.isPlaying)
    }

    private fun observe(now: Long, uri: String, moment: PlaybackMoment, timing: Timing): Title {
        val previous = title
        val wish = announcement?.takeIf { it.uri == uri }
        announcement = null
        val moved = hasMoved || (previous != null && previous.isOnPhone != moment.isOnPhone)
        hasMoved = false

        val isSameTitle = previous?.uri == uri
        val fitsWish = wish != null && (moment.isEpisode || wish.fits(moment.positionMs, now))
        val current = if (isSameTitle) previous!! else Title(uri)
        when {
            !isSameTitle || fitsWish -> {
                val isBeginning = when {
                    wish != null -> fitsWish
                    previous != null && !moved -> moment.positionMs <= timing.lateStartMs
                    // Beim ersten Blick oder auf einem neuen Gerät läuft der Titel vielleicht schon länger
                    else -> moment.positionMs <= FIRST_SIGHT_MS
                }
                current.wishMs = wish?.positionMs ?: 0L
                current.beganAtMs = now
                current.arrivedAtMs = now
                current.restUntilMs = 0L
                current.endMs = null
                current.startDueAtMs = when {
                    !isBeginning -> null
                    moment.isEpisode -> now + EPISODE_SETTLE_MS
                    current.wishMs > WISH_TOLERANCE_MS -> null
                    else -> now + timing.startSettleMs
                }
            }
            moved -> {
                current.arrivedAtMs = now
                current.startDueAtMs = null
                current.restUntilMs = now + timing.restMs
                current.rearmEnd(moment.positionMs, timing)
            }
            else -> current.follow(now, moment, timing)
        }
        current.seenPositionMs = moment.positionMs
        current.seenAtMs = now
        current.wasMoving = moment.isMoving
        current.speed = moment.speed
        current.isOnPhone = moment.isOnPhone
        title = current
        return current
    }

    /** Vergleicht die gemeldete Stelle mit der erwarteten und deutet größere Sprünge. */
    private fun Title.follow(now: Long, moment: PlaybackMoment, timing: Timing) {
        val expected = expectedAt(now, moment.durationMs)
        val drift = moment.positionMs - expected
        if (drift >= -timing.backToleranceMs && drift <= timing.forwardToleranceMs) return
        rearmEnd(moment.positionMs, timing)
        if (now < handsOffUntilMs) {
            startDueAtMs = null
            return
        }
        if (hasLeftAtEnd && drift < 0L && moment.positionMs <= timing.restartMs) {
            hasLeftAtEnd = false
            startDueAtMs = now + timing.startSettleMs
            return
        }
        // Kurz nach einer eigenen Aktion können Meldungen noch von davor stammen
        if (now < restUntilMs) return

        val isYoung = now - beganAtMs < YOUNG_MS
        val isRestart = drift < 0L && moment.positionMs <= timing.restartMs && !moment.isEpisode &&
            now >= restartQuietUntilMs && !(isYoung && wishMs > WISH_TOLERANCE_MS)
        if (isRestart) {
            val reachedEnd = moment.durationMs > 0L && expected >= moment.durationMs - END_ZONE_MS
            // „Zurück“ von außen: kurz warten, denn zweimal gedrückt führt es zum vorherigen Song
            startDueAtMs = now + if (reachedEnd || isYoung) timing.startSettleMs else RESTART_SETTLE_MS
        } else {
            startDueAtMs = null
            loopRestUntilMs = now + timing.restMs
        }
    }

    private fun Title.rearmEnd(positionMs: Long, timing: Timing) {
        val end = endMs ?: return
        if (positionMs >= end) {
            isEndAhead = false
        } else if (positionMs < end - timing.rearmMarginMs.coerceAtMost(end / 2)) {
            // Ein knapper Rückschritt ist nur eine verspätete Meldung und löst den Schluss nicht noch einmal aus
            isEndAhead = true
            hasAskedBeforeEnd = false
        }
    }

    private fun loopStep(now: Long, moment: PlaybackMoment, current: Title, loop: SongLoop, timing: Timing): RuleStep {
        val isNew = current.loopId != loop.id
        if (isNew) {
            current.loopId = loop.id
            current.isLoopJumpOpen = false
            current.idleJumps = 0
            current.brokenJumps = 0
        }
        val ended = when {
            loop.uri != moment.uri -> LoopEnd.SONG_CHANGED
            moment.stopsAtEnd -> LoopEnd.SLEEP_TIMER
            loop.lengthMs < minLoopMs(moment.isOnPhone) -> LoopEnd.TOO_SHORT_FOR_DEVICE
            current.brokenJumps >= MAX_FAILED_JUMPS -> LoopEnd.NO_EFFECT
            else -> null
        }
        if (ended != null) return RuleStep(loopEnd = ended)
        if (!moment.isMoving) return RuleStep()

        val position = moment.positionMs
        // Vor dem echten Ende, sonst beginnt schon der nächste Song
        val lastTurnMs = if (moment.durationMs > 0L) moment.durationMs - timing.loopTailMs else Long.MAX_VALUE
        val turnMs = minOf(loop.endMs, lastTurnMs) - timing.leadMs
        val quietUntil = if (isNew) 0L else maxOf(current.restUntilMs, current.loopRestUntilMs)
        if (now < quietUntil) return RuleStep(checkInMs = quietUntil - now)
        val isOutside = position >= turnMs || (isNew && position < loop.startMs - NEAR_MS)
        if (!isOutside) {
            if (current.isLoopJumpOpen) current.idleJumps = 0
            current.isLoopJumpOpen = false
            return waitForTurn(now, moment, current, turnMs)
        }
        if (current.isLoopJumpOpen) current.idleJumps++
        if (current.idleJumps >= MAX_FAILED_JUMPS || !moment.canSeek) return RuleStep(loopEnd = LoopEnd.NO_EFFECT)
        current.isLoopJumpOpen = true
        current.hasAskedBeforeEnd = false
        return act(now, current, timing, RuleAction.JumpTo(loop.uri, loop.startMs, JumpCause.LOOP))
    }

    private fun rangeStep(
        now: Long,
        moment: PlaybackMoment,
        current: Title,
        rules: TitleRules?,
        range: SongRange,
        timing: Timing,
    ): RuleStep {
        if (!moment.isPlaying) return RuleStep()
        val position = moment.positionMs
        var checkIn: Long? = null
        val startDue = current.startDueAtMs
        if (startDue != null && rules != null) {
            when {
                range.startMs <= 0L -> current.startDueAtMs = null
                now < startDue -> checkIn = startDue - now
                else -> {
                    current.startDueAtMs = null
                    val isWishedLater = moment.isEpisode && current.wishMs >= range.startMs
                    if (position < range.startMs - NEAR_MS && moment.canSeek && !isWishedLater) {
                        current.restartQuietUntilMs = now + timing.restartQuietMs
                        return act(now, current, timing, RuleAction.JumpTo(current.uri, range.startMs, JumpCause.START))
                    }
                }
            }
        }

        val end = range.endMs
        if (end == null || !current.isEndAhead || !moment.isMoving) return RuleStep(checkInMs = checkIn)
        val turnMs = end - timing.leadMs
        if (position < turnMs) return waitForTurn(now, moment, current, turnMs, checkIn)
        // Hier hält gleich der Sleep-Timer an. Läuft es danach weiter, folgt der nächste Song.
        if (moment.stopsAtEnd) return RuleStep(checkInMs = checkIn)
        if (now < current.restUntilMs) return RuleStep(checkInMs = current.restUntilMs - now)

        current.isEndAhead = false
        val isOverdue = position > end + timing.overdueMs
        val isGuess = !moment.isOnPhone && now - moment.reportedAtMs > STALE_REPORT_MS &&
            moment.durationMs > 0L && moment.durationMs - end < SAFE_GUESS_MS
        return when {
            // Die App hat geschlafen oder niemand weiß, ob der Song überhaupt noch läuft: lieber nichts überspringen
            isOverdue || isGuess -> RuleStep(needsFreshState = true)
            moment.repeatsSong && moment.canSeek ->
                act(now, current, timing, RuleAction.JumpTo(current.uri, range.startMs, JumpCause.REPEAT))
            !moment.repeatsSong && moment.canSkipNext -> {
                current.hasLeftAtEnd = true
                act(now, current, timing, RuleAction.PlayNext(current.uri))
            }
            else -> RuleStep()
        }
    }

    /**
     * Bis [turnMs] ist nichts zu tun. Andere Geräte melden sich im Hintergrund nicht von selbst, und auch die Spotify-App
     * verschluckt mitunter einen Songwechsel. Dann kann längst ein anderer Song laufen: kurz vorher einmal nachfragen,
     * falls der Stand alt ist.
     */
    private fun waitForTurn(now: Long, moment: PlaybackMoment, current: Title, turnMs: Long, checkInMs: Long? = null): RuleStep {
        val toTurn = moment.timeTo(turnMs)
        val mayAsk = !current.hasAskedBeforeEnd
        val askNow = mayAsk && toTurn <= ASK_BEFORE_END_MS
        if (askNow) current.hasAskedBeforeEnd = true
        val next = if (mayAsk && !askNow) (toTurn - ASK_BEFORE_END_MS).coerceAtLeast(MIN_CHECK_MS) else toTurn
        return RuleStep(
            checkInMs = minOf(next, checkInMs ?: Long.MAX_VALUE),
            needsFreshState = askNow && now - moment.reportedAtMs > FRESH_REPORT_MS,
        )
    }

    private fun act(now: Long, current: Title, timing: Timing, action: RuleAction): RuleStep {
        current.restUntilMs = now + timing.restMs
        recentActions.removeAll { now - it > BURST_WINDOW_MS }
        // Letzte Sicherung, falls Spotify unerwartet reagiert: nie in schneller Folge springen
        if (recentActions.size >= MAX_BURST) return RuleStep(checkInMs = timing.restMs)
        recentActions.addLast(now)
        return RuleStep(action = action, checkInMs = timing.restMs)
    }

    private fun PlaybackMoment.timeTo(targetMs: Long): Long = ((targetMs - positionMs) / speed).toLong().coerceAtLeast(MIN_CHECK_MS)

    /** Andere Geräte melden ihre Stelle nur alle paar Sekunden und ungenauer, deshalb gelten dort größere Spielräume. */
    private class Timing(
        /** Nach jeder Aktion bleibt es so lange ruhig. */
        val restMs: Long,
        /** Bis dahin ist eine abweichende Stelle nur eine ungenaue Meldung. */
        val backToleranceMs: Long,
        val forwardToleranceMs: Long,
        /** So viel früher geht ein Befehl los, damit er rechtzeitig wirkt. */
        val leadMs: Long,
        /** So weit vor dem echten Ende springt eine Schleife spätestens. */
        val loopTailMs: Long,
        /** Wartezeit nach dem Songwechsel; die erste Meldung nennt manchmal noch die alte Stelle. */
        val startSettleMs: Long,
        /** Bis zu dieser Stelle gilt ein eben erst entdeckter Song als gerade begonnen. */
        val lateStartMs: Long,
        /** Bis zu dieser Stelle gilt ein Rücksprung als Neubeginn. */
        val restartMs: Long,
        /** Nach einem Sprung zum Start zählt so lange kein Neubeginn, sonst käme er bei verspäteten Meldungen doppelt. */
        val restartQuietMs: Long,
        /** So lange gehören Sprünge noch zum Spulen des Nutzers. */
        val handsOffMs: Long,
        /** So weit hinter dem Schluss ist er verpasst. */
        val overdueMs: Long,
        /** Erst so weit vor dem Schluss wird er nach einem Rücksprung wieder scharf. */
        val rearmMarginMs: Long,
    ) {
        companion object {
            private val PHONE = Timing(
                restMs = 2_000L,
                backToleranceMs = 1_500L,
                forwardToleranceMs = 3_000L,
                leadMs = 120L,
                loopTailMs = 700L,
                startSettleMs = 200L,
                lateStartMs = 5_000L,
                restartMs = 2_500L,
                restartQuietMs = 5_000L,
                handsOffMs = 3_000L,
                overdueMs = 4_000L,
                rearmMarginMs = 2_000L,
            )
            private val ELSEWHERE = Timing(
                restMs = 5_000L,
                backToleranceMs = 3_000L,
                forwardToleranceMs = 5_000L,
                leadMs = 500L,
                loopTailMs = 2_500L,
                startSettleMs = 200L,
                lateStartMs = 15_000L,
                restartMs = 4_000L,
                restartQuietMs = 12_000L,
                handsOffMs = 6_000L,
                overdueMs = 6_000L,
                rearmMarginMs = 5_000L,
            )

            fun of(isOnPhone: Boolean) = if (isOnPhone) PHONE else ELSEWHERE
        }
    }

    private companion object {
        const val UNCONFIRMED_CHECK_MS = 500L
        const val MIN_CHECK_MS = 15L

        /** Näher am Ziel lohnt sich kein Sprung. */
        const val NEAR_MS = 500L
        const val FIRST_SIGHT_MS = 3_000L
        const val WISH_TOLERANCE_MS = 1_000L
        const val START_SLACK_MS = 3_000L
        const val ANNOUNCED_SLACK_MS = 500L
        const val EPISODE_SETTLE_MS = 1_500L
        const val RESTART_SETTLE_MS = 1_000L
        const val YOUNG_MS = 3_000L
        const val END_ZONE_MS = 4_000L
        const val END_EDIT_MARGIN_MS = 1_000L

        const val ASK_BEFORE_END_MS = 4_000L
        const val FRESH_REPORT_MS = 6_000L
        const val STALE_REPORT_MS = 10_000L
        /** Bleibt so viel Song übrig, trifft auch eine geschätzte Stelle noch den richtigen. */
        const val SAFE_GUESS_MS = 15_000L

        const val MAX_FAILED_JUMPS = 2
        const val BURST_WINDOW_MS = 6_000L
        const val MAX_BURST = 5
    }
}
