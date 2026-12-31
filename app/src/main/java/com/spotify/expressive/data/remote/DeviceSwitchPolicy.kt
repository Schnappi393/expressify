package com.spotify.expressive.data.remote

/** Entscheidet nach einem Gerätewechsel, ob abgewartet oder nachgeholfen wird. */
internal object DeviceSwitchPolicy {

    enum class Step {
        /** Das Zielgerät spielt. */
        DONE,
        WAIT,

        /** Gerät gewechselt, aber pausiert: nur fortsetzen, damit Position und Warteschlange bleiben. */
        RESUME,

        /** Spotify nennt weiter das alte Gerät: Wechsel erneut anstoßen. */
        RESEND,

        /** Kein Gerät spielt mehr: letzten Song an seiner Stelle starten. */
        START_TRACK,
    }

    /** Pausen vor den einzelnen Kontrollen; Lautsprecher und Fernseher brauchen oft mehrere Sekunden. */
    val CHECK_DELAYS_MS = longArrayOf(300L, 450L, 600L, 800L, 1_000L, 1_200L, 1_500L)

    /** Kontrollen nach einem Wechsel direkt über App Remote; danach übernimmt der Weg über die Web API. */
    const val LOCAL_CHECKS = 4

    private const val PAUSED_CHECKS_BEFORE_RESUME = 2
    private const val CHECKS_BEFORE_RESEND = 4
    private const val EMPTY_CHECKS_BEFORE_START = 3
    private const val SILENT_CHECKS_BEFORE_DONE = 2

    /** Fortschritt eines Wechsels. Jede Hilfe wird höchstens einmal geleistet. */
    class Progress {
        private var checks = 0
        private var pausedChecks = 0
        private var emptyChecks = 0
        private var silentChecks = 0
        private var resumed = false
        private var resent = false
        private var started = false

        fun next(onTarget: Boolean, isPlaying: Boolean, hasContent: Boolean): Step {
            checks++
            if (onTarget && isPlaying) return Step.DONE
            if (onTarget && !hasContent) {
                // Manche Player spielen, ohne Spotify den Song zu nennen. Ein Neustart
                // würde dort nur Playlist und Warteschlange durch einen einzelnen Song ersetzen.
                silentChecks++
                return if (silentChecks >= SILENT_CHECKS_BEFORE_DONE) Step.DONE else Step.WAIT
            }
            if (!hasContent) {
                emptyChecks++
                if (emptyChecks >= EMPTY_CHECKS_BEFORE_START && !started) {
                    started = true
                    return Step.START_TRACK
                }
                return Step.WAIT
            }
            if (onTarget) {
                pausedChecks++
                if (pausedChecks >= PAUSED_CHECKS_BEFORE_RESUME && !resumed) {
                    resumed = true
                    return Step.RESUME
                }
                return Step.WAIT
            }
            if (checks >= CHECKS_BEFORE_RESEND && !resent) {
                resent = true
                return Step.RESEND
            }
            return Step.WAIT
        }
    }

    /** Bei diesen Antworten hilft ein zweiter Versuch nicht: Anmeldung, Verbot oder Anfragelimit. */
    fun isFinalFailure(httpCode: Int): Boolean = httpCode == 401 || httpCode == 403 || httpCode == 429
}
