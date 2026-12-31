package com.spotify.expressive.diagnostics

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * OkHttp-Interceptor, der alle Spotify-HTTP-Aufrufe (Accounts & Web API) inklusive Antwortzeit,
 * HTTP-Statuscode und bei Fehlern (`>= 400`) den genauen Fehler-Body von Spotify in den
 * [DiagnosticsLogger] schreibt.
 */
class DiagnosticsNetworkInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val startNs = System.nanoTime()
        val sanitizedUrl = sanitizeUrl(request.url.toString())

        val response: Response = try {
            chain.proceed(request)
        } catch (e: IOException) {
            val durationMs = (System.nanoTime() - startNs) / 1_000_000
            val isCanceled = chain.call().isCanceled() ||
                e.message?.contains("Canceled", ignoreCase = true) == true
            val path = request.url.encodedPath
            val isBackgroundSyncPoll = request.method == "GET" && (
                path.endsWith("/me/player") ||
                    path.endsWith("/me/player/devices") ||
                    path.endsWith("/me/player/queue") ||
                    path.endsWith("/me/library/contains")
                )
            val isTransientOffline = e is java.net.UnknownHostException ||
                e is java.net.SocketTimeoutException ||
                e is java.net.ConnectException
            if (isCanceled) {
                throw e
            } else if (isBackgroundSyncPoll && isTransientOffline) {
                DiagnosticsLogger.logInfo(
                    category = LogCategory.HTTP,
                    message = "Offline / Netzwechsel – Hintergrund-Sync übersprungen: ${request.method} $sanitizedUrl (${durationMs}ms)",
                )
            } else if (isTransientOffline) {
                DiagnosticsLogger.logWarn(
                    category = LogCategory.HTTP,
                    message = "Netzwerk vorübergehend nicht erreichbar: ${request.method} $sanitizedUrl (${durationMs}ms)",
                    throwable = e,
                )
            } else {
                DiagnosticsLogger.logError(
                    category = LogCategory.HTTP,
                    message = "NETZWERKFEHLER ${request.method} $sanitizedUrl (${durationMs}ms)",
                    throwable = e,
                )
            }
            throw e
        }

        val durationMs = (System.nanoTime() - startNs) / 1_000_000
        val code = response.code

        if (code >= 400) {
            val errorBodyPreview = runCatching {
                response.peekBody(4096).string()
            }.getOrNull()?.takeIf { it.isNotBlank() }

            val path = request.url.encodedPath
            val isExpectedDevMode403 = code == 403 && request.method == "GET" && (
                (path.contains("/playlists/") && (path.endsWith("/items") || path.endsWith("/tracks"))) ||
                    path.contains("/me/following") ||
                    path.contains("/users/")
                )
            val isExpectedPlayerRestriction403 = code == 403 &&
                path.contains("/me/player/") &&
                !path.endsWith("/me/player/play") &&
                errorBodyPreview?.contains("Restriction violated", ignoreCase = true) == true

            val isLocalThrottled = response.header("X-Local-Throttled") == "true"
            val isRateLimit429 = code == 429
            if (isLocalThrottled) {
                // Lokaler Schutzmechanismus während Spotify-Abkühlphase – kein echter Serverfehler
                DiagnosticsLogger.logInfo(
                    category = LogCategory.HTTP,
                    message = "Lokaler Quota-Schutz (${durationMs}ms): ${request.method} $sanitizedUrl – nutze Cache/Fallback",
                )
            } else if (isRateLimit429) {
                val retryAfterSec = response.header("Retry-After")?.toLongOrNull() ?: 60L
                com.spotify.expressive.data.api.QuotaManager.markQuotaExceeded(retryAfterSec)
                DiagnosticsLogger.logWarn(
                    category = LogCategory.HTTP,
                    message = "HTTP 429 ${request.method} $sanitizedUrl (${durationMs}ms) – Spotify Rate-Limit aktiv (${retryAfterSec}s)",
                    details = errorBodyPreview?.let { "Response Body:\n$it" },
                )
            } else if (isExpectedDevMode403) {
                DiagnosticsLogger.logInfo(
                    category = LogCategory.HTTP,
                    message = "HTTP 403 ${request.method} $sanitizedUrl (${durationMs}ms) – Fallback-Quelle aktiv",
                )
            } else if (isExpectedPlayerRestriction403) {
                DiagnosticsLogger.logInfo(
                    category = LogCategory.HTTP,
                    message = "Spotify Player-Restriktion (${durationMs}ms): ${request.method} $sanitizedUrl – sauber abgefangen",
                )
            } else {
                // Player-Befehle werden nach einem Aussetzer wiederholt; scheitern sie endgültig, folgt ein eigener Fehler
                val isRetriedCommand = code in 502..504 && request.method != "GET" && path.contains("/me/player")
                val level = if ((code >= 500 && !isRetriedCommand) || code == 401) {
                    LogLevel.ERROR
                } else {
                    LogLevel.WARN
                }

                if (level == LogLevel.ERROR) {
                    DiagnosticsLogger.logError(
                        category = LogCategory.HTTP,
                        message = "HTTP $code ${request.method} $sanitizedUrl (${durationMs}ms)",
                        details = errorBodyPreview?.let { "Response Body:\n$it" },
                    )
                } else {
                    DiagnosticsLogger.logWarn(
                        category = LogCategory.HTTP,
                        message = "HTTP $code ${request.method} $sanitizedUrl (${durationMs}ms)",
                        details = errorBodyPreview?.let { "Response Body:\n$it" },
                    )
                }
            }
        } else {
            DiagnosticsLogger.logInfo(
                category = LogCategory.HTTP,
                message = "HTTP $code ${request.method} $sanitizedUrl (${durationMs}ms)",
            )
        }

        return response
    }

    private fun sanitizeUrl(url: String): String =
        url.replace(SENSITIVE_QUERY_PARAMS, "$1=***")

    private companion object {
        val SENSITIVE_QUERY_PARAMS = Regex("(code|refresh_token|code_verifier)=([^&]+)")
    }
}
