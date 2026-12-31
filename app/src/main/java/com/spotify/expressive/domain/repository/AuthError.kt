package com.spotify.expressive.domain.repository

/** Gründe, aus denen eine Anmeldung scheitert oder endet. Den Text dazu wählt die Oberfläche in der App-Sprache. */
sealed interface AuthError {
    /** Der Nutzer hat die Freigabe im Browser abgelehnt. */
    data object LoginCancelled : AuthError
    data object InvalidClientId : AuthError
    data object BrowserMissing : AuthError

    /** Die Antwort von Spotify gehört nicht (mehr) zu einer in dieser App gestarteten Anmeldung. */
    data object LoginExpired : AuthError
    data object NoConnection : AuthError
    data object SessionExpired : AuthError

    /** Spotify hat die Anmeldung abgelehnt; [detail] ist der technische Grund für die Fehlersuche. */
    data class RejectedBySpotify(val detail: String) : AuthError
    data object Unknown : AuthError
}
