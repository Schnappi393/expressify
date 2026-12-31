package com.spotify.expressive.data.auth

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Hängt `Authorization: Bearer <access_token>` an jeden Web-API-Request. Ist das Token bereits
 * abgelaufen, wird es vor dem Request proaktiv erneuert (spart einen 401-Roundtrip).
 *
 * Läuft auf OkHttp-Dispatcher-Threads, daher ist `runBlocking` hier zulässig.
 */
class AuthInterceptor(
    private val tokenManager: TokenManager,
    private val authManager: SpotifyAuthManager,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (original.header(HEADER_AUTHORIZATION) != null) return chain.proceed(original)

        val cached = tokenManager.cachedTokens()
        val token = when {
            cached != null && !cached.isExpired() -> cached.accessToken
            else -> runBlocking { authManager.validAccessToken() }
        }

        val request = if (token != null) {
            original.newBuilder().header(HEADER_AUTHORIZATION, "Bearer $token").build()
        } else {
            original
        }
        return chain.proceed(request)
    }

    companion object {
        const val HEADER_AUTHORIZATION = "Authorization"
    }
}
