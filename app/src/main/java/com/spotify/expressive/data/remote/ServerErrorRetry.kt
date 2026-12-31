package com.spotify.expressive.data.remote

import kotlinx.coroutines.delay
import retrofit2.Response

/**
 * Spotify antwortet auf Player-Befehle gelegentlich mit 502/503/504, wenn das Zielgerät den Befehl gerade nicht
 * annimmt. Ein weiterer Versuch kurz danach klappt meist.
 */
internal object ServerErrorRetry {

    private val TRANSIENT_CODES = setOf(502, 503, 504)
    val COMMAND_DELAYS_MS = longArrayOf(400L, 1_000L)
    val BACKGROUND_DELAYS_MS = longArrayOf(2_000L, 5_000L)

    fun isTransient(httpCode: Int): Boolean = httpCode in TRANSIENT_CODES

    /**
     * [isObsolete] beendet die Versuche, sobald ein neuerer Befehl gilt. [wasExecuted] prüft bei Befehlen, die
     * doppelt gesendet doppelt wirken („Weiter“, Einreihen), ob der erste trotz der Fehlermeldung ankam; `null`
     * heißt „nicht feststellbar“, dann wird nicht wiederholt.
     */
    suspend fun send(
        delaysMs: LongArray = COMMAND_DELAYS_MS,
        isObsolete: () -> Boolean = { false },
        wasExecuted: suspend () -> Boolean? = { false },
        block: suspend () -> Response<Unit>,
    ): Response<Unit> {
        var response = block()
        for (delayMs in delaysMs) {
            if (!isTransient(response.code())) return response
            delay(delayMs)
            if (isObsolete()) return response
            when (wasExecuted()) {
                true -> return Response.success(Unit)
                null -> return response
                false -> response = block()
            }
        }
        return response
    }
}
