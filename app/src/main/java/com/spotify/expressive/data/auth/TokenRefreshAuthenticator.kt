package com.spotify.expressive.data.auth

import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

/**
 * Reagiert auf HTTP 401: holt über den gespeicherten `refresh_token` ein neues Access Token und
 * wiederholt den Request genau einmal. Schlägt der Refresh fehl, wird `null` zurückgegeben
 * (OkHttp liefert dann die 401-Antwort an den Aufrufer).
 */
class TokenRefreshAuthenticator(
    private val authManager: SpotifyAuthManager,
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        if (responseCount(response) > MAX_ATTEMPTS) return null

        val staleToken = response.request.header(AuthInterceptor.HEADER_AUTHORIZATION)
            ?.removePrefix("Bearer ")
            ?.trim()

        val refreshed = runBlocking { authManager.refreshAccessToken(staleToken) } ?: return null
        if (refreshed.accessToken == staleToken) return null

        return response.request.newBuilder()
            .header(AuthInterceptor.HEADER_AUTHORIZATION, "Bearer ${refreshed.accessToken}")
            .build()
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }

    private companion object {
        const val MAX_ATTEMPTS = 2
    }
}
