package com.spotify.expressive.data.api

import okhttp3.Interceptor
import okhttp3.Response
import java.util.concurrent.atomic.AtomicLong

/**
 * Verwaltet den Spotify API Quota-Status zentral.
 * Wenn Spotify ein langes Rate-Limit meldet (z. B. QUOTA_EXCEEDED mit 14h Cooldown),
 * greift die App sofort und nahtlos auf lokale Caches und Playlist-Endpunkte zurück,
 * ohne das Netzwerk mit aussichtslosen Anfragen zu belasten.
 */
object QuotaManager {
    private val quotaExceededUntil = AtomicLong(0L)

    val isQuotaExceeded: Boolean
        get() = System.currentTimeMillis() < quotaExceededUntil.get()

    fun markQuotaExceeded(seconds: Long) {
        val clamped = seconds.coerceIn(30L, 86400L)
        quotaExceededUntil.set(System.currentTimeMillis() + (clamped * 1000L))
    }

    fun clear() {
        quotaExceededUntil.set(0L)
    }
}

/**
 * Resilienz-Interceptor für Spotify Web API:
 * - Führt bei transienten Server-Aussetzern (`HTTP 502 / 503 / 504`) auf idempotenten `GET`-Aufrufen
 *   automatisch einen kurzen Retry nach 350ms durch, damit einzelne Spotify-Backend-Spikes spurlos abgefangen werden.
 */
class RateLimitInterceptor : Interceptor {
    companion object {
        private val TRANSIENT_SERVER_CODES = setOf(502, 503, 504)
        private const val RETRY_DELAY_MS = 350L

        fun isRateLimited(): Boolean = QuotaManager.isQuotaExceeded
        fun remainingCooldownMs(): Long = 0L
        fun setRateLimitSeconds(seconds: Long) {
            QuotaManager.markQuotaExceeded(seconds)
        }
        fun clearRateLimit() {
            QuotaManager.clear()
        }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (request.method.equals("GET", ignoreCase = true) && response.code in TRANSIENT_SERVER_CODES) {
            response.close()
            try {
                Thread.sleep(RETRY_DELAY_MS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            return chain.proceed(request)
        }
        return response
    }
}
