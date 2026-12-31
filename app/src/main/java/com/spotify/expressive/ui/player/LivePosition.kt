package com.spotify.expressive.ui.player

/**
 * Ab dieser Stelle startet „Zurück“ den laufenden Song neu, davor geht es zum vorherigen Song.
 *
 * Spotify zieht die Grenze selbst bei 3 s. Der Abstand sorgt dafür, dass unsere Entscheidung auch bei leicht
 * abweichender Anzeige zu dem passt, was Spotify tut.
 */
internal const val RESTART_INSTEAD_OF_PREVIOUS_MS = 2_500L

/** Bis hierhin ist ein Rückstand Messungenauigkeit oder Pufferzeit und kein echter Sprung. */
private const val MAX_BACKWARD_CORRECTION_MS = 1_500L

/**
 * Nächste anzuzeigende Position. Meldet Spotify beim selben Song eine etwas frühere Stelle als die angezeigte,
 * bleibt die Anzeige kurz stehen, bis die Wiedergabe sie eingeholt hat, statt sichtbar zurückzuspringen.
 */
internal fun nextLivePositionMs(displayedMs: Long, measuredMs: Long, isSameTrack: Boolean): Long {
    val behindMs = displayedMs - measuredMs
    return if (isSameTrack && behindMs in 1L..MAX_BACKWARD_CORRECTION_MS) displayedMs else measuredMs
}
