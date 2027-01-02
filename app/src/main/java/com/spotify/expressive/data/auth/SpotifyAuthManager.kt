package com.spotify.expressive.data.auth

import android.app.Activity
import android.content.ActivityNotFoundException
import android.net.Uri
import android.util.Log
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import com.spotify.expressive.data.SpotifyConfig
import com.spotify.expressive.data.api.SpotifyAccountsService
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.domain.repository.AuthError
import com.spotify.expressive.domain.repository.AuthRepository
import com.spotify.expressive.domain.repository.AuthState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * OAuth 2.0 Authorization Code Flow mit PKCE über Android Custom Tabs.
 *
 * 1. [startLogin] erzeugt Verifier/Challenge/State, persistiert Verifier+State und öffnet die
 *    Authorize-URL im Custom Tab.
 * 2. Spotify leitet auf `spotifyexpressive://callback?code=…&state=…` um → `MainActivity` ruft
 *    [handleRedirect] auf.
 * 3. Der `code` wird gegen Tokens getauscht und im [TokenManager] gespeichert.
 */
class SpotifyAuthManager(
    private val tokenManager: TokenManager,
    private val accountsService: SpotifyAccountsService,
    appScope: CoroutineScope,
) : AuthRepository {

    private val refreshMutex = Mutex()
    private val _authError = MutableStateFlow<AuthError?>(null)

    override val authError: StateFlow<AuthError?> = _authError.asStateFlow()

    override val savedClientId: StateFlow<String> = tokenManager.clientId

    override val authState: StateFlow<AuthState> = tokenManager.tokens
        .map { snapshot ->
            when (snapshot) {
                TokenManager.TokenSnapshot.Loading -> AuthState.Loading
                is TokenManager.TokenSnapshot.Loaded ->
                    if (snapshot.tokens != null && SpotifyConfig.isValidClientId(snapshot.clientId)) {
                        AuthState.LoggedIn
                    } else {
                        AuthState.LoggedOut
                    }
            }
        }
        .stateIn(appScope, SharingStarted.Eagerly, AuthState.Loading)

    init {
        // Endet der Login, während die App im Hintergrund läuft, soll die Login-Seite das auch nach einem Neustart erklären
        appScope.launch {
            val saved = tokenManager.tokens.filterIsInstance<TokenManager.TokenSnapshot.Loaded>().first()
            if (saved.isSessionExpired) _authError.compareAndSet(null, AuthError.SessionExpired)
        }
    }

    fun buildAuthorizeUri(
        clientId: String,
        pkce: PkcePair,
        state: String,
        forceConsentDialog: Boolean = true,
    ): Uri =
        SpotifyConfig.AUTHORIZE_URL.toUri().buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", SpotifyConfig.REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", pkce.method)
            .appendQueryParameter("code_challenge", pkce.codeChallenge)
            .appendQueryParameter("state", state)
            .appendQueryParameter("scope", SpotifyConfig.SCOPES.joinToString(" "))
            .apply {
                if (forceConsentDialog) {
                    appendQueryParameter("show_dialog", "true")
                }
            }
            .build()

    override suspend fun startLogin(activity: Activity, clientIdOverride: String?) {
        val activeClientId = SpotifyConfig.normalizeClientId(clientIdOverride ?: tokenManager.currentClientId())
        if (!SpotifyConfig.isValidClientId(activeClientId)) {
            _authError.value = AuthError.InvalidClientId
            return
        }
        _authError.value = null
        tokenManager.saveClientId(activeClientId)
        val pkce = PkceGenerator.generate()
        val state = PkceGenerator.generateState()
        tokenManager.savePendingAuthorization(pkce.codeVerifier, state, activeClientId)
        val authorizeUri = buildAuthorizeUri(activeClientId, pkce, state)

        val darkParams = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(0xFF0B0B0B.toInt())
            .setNavigationBarColor(0xFF0B0B0B.toInt())
            .build()
        val customTabsIntent = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setUrlBarHidingEnabled(true)
            .setColorScheme(CustomTabsIntent.COLOR_SCHEME_DARK)
            .setColorSchemeParams(CustomTabsIntent.COLOR_SCHEME_DARK, darkParams)
            .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
            .build()
        try {
            DiagnosticsLogger.logInfo(
                category = LogCategory.AUTH,
                message = "Starte PKCE-Login im Custom Tab (Redirect: ${SpotifyConfig.REDIRECT_URI})",
            )
            customTabsIntent.launchUrl(activity, authorizeUri)
        } catch (e: ActivityNotFoundException) {
            Log.e(TAG, "Kein Browser für Custom Tabs gefunden", e)
            DiagnosticsLogger.logError(
                category = LogCategory.AUTH,
                message = "Kein Browser für Custom Tabs gefunden",
                throwable = e,
            )
            _authError.value = AuthError.BrowserMissing
        }
    }

    override suspend fun handleRedirect(uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            DiagnosticsLogger.logInfo(
                category = LogCategory.AUTH,
                message = "OAuth-Redirect empfangen: ${uri.scheme}://${uri.host}",
            )
            require(uri.scheme == SpotifyConfig.REDIRECT_SCHEME && uri.host == SpotifyConfig.REDIRECT_HOST) {
                "Unerwartete Redirect-URI: $uri"
            }
            val pending = tokenManager.pendingAuthorization()
            if (pending == null && tokenManager.current() != null) {
                // Android stellt nach einem Prozess-Neustart den alten Redirect erneut zu; die Anmeldung ist längst erledigt
                DiagnosticsLogger.logInfo(LogCategory.AUTH, "Bereits verarbeiteten OAuth-Redirect ignoriert")
                return@runCatching
            }
            uri.getQueryParameter("error")?.let { error ->
                tokenManager.clearPendingAuthorization()
                throw if (error == "access_denied") {
                    AuthFailure(AuthError.LoginCancelled, "Login wurde abgebrochen.")
                } else {
                    AuthFailure(AuthError.RejectedBySpotify(error), "Spotify-Fehler: $error")
                }
            }
            val code = uri.getQueryParameter("code")
                ?: throw AuthFailure(AuthError.LoginExpired, "Kein Autorisierungscode erhalten.")
            if (pending == null) throw AuthFailure(AuthError.LoginExpired, "Keine ausstehende Anmeldung gefunden.")
            if (uri.getQueryParameter("state") != pending.state) {
                throw AuthFailure(AuthError.LoginExpired, "Ungültiger state-Parameter (möglicher CSRF-Versuch).")
            }
            if (!SpotifyConfig.isValidClientId(pending.clientId)) {
                throw AuthFailure(AuthError.InvalidClientId, "Keine gültige Spotify Client-ID für diese Anmeldung gespeichert.")
            }

            val response = accountsService.exchangeCode(
                code = code,
                redirectUri = SpotifyConfig.REDIRECT_URI,
                clientId = pending.clientId,
                codeVerifier = pending.verifier,
            )
            val body = response.body()
            if (!response.isSuccessful || body == null) {
                val errorText = response.errorBody()?.string().orEmpty()
                throw AuthFailure(
                    AuthError.RejectedBySpotify("HTTP ${response.code()}"),
                    "Token-Austausch fehlgeschlagen (${response.code()}): $errorText",
                )
            }
            tokenManager.saveClientId(pending.clientId)
            // Läuft gerade noch ein Erneuern des alten Logins, dürfte dessen Antwort den neuen sonst überschreiben oder löschen
            refreshMutex.withLock {
                tokenManager.save(body.accessToken, body.refreshToken, body.expiresIn, loggedInAt = System.currentTimeMillis())
            }
            tokenManager.clearPendingAuthorization()
            _authError.value = null
            DiagnosticsLogger.logInfo(
                category = LogCategory.AUTH,
                message = "PKCE-Token-Austausch erfolgreich (gültig für ${body.expiresIn}s)",
            )
        }.onFailure { error ->
            if (error is CancellationException) throw error
            Log.e(TAG, "Redirect-Verarbeitung fehlgeschlagen", error)
            DiagnosticsLogger.logError(
                category = LogCategory.AUTH,
                message = "PKCE-Redirect / Token-Austausch fehlgeschlagen",
                throwable = error,
            )
            _authError.value = when (error) {
                is AuthFailure -> error.reason
                is IOException -> AuthError.NoConnection
                else -> AuthError.Unknown
            }
        }
    }

    override fun clearAuthError() {
        _authError.value = null
    }

    /**
     * Liefert ein gültiges Access Token – erneuert es bei Bedarf proaktiv.
     */
    suspend fun validAccessToken(): String? {
        val tokens = tokenManager.current() ?: return null
        if (!tokens.isExpired()) return tokens.accessToken
        return refreshAccessToken(staleAccessToken = tokens.accessToken)?.accessToken
    }

    /**
     * Erneuert das Access Token über den gespeicherten `refresh_token`. Synchronisiert über einen
     * [Mutex]: Haben parallele Requests bereits refresht, wird das neue Token direkt zurückgegeben.
     *
     * @param staleAccessToken das Token, mit dem der fehlgeschlagene Request gesendet wurde.
     */
    suspend fun refreshAccessToken(staleAccessToken: String?): AuthTokens? = refreshMutex.withLock {
        val current = tokenManager.current() ?: return@withLock null
        if (staleAccessToken != null && current.accessToken != staleAccessToken && !current.isExpired()) {
            return@withLock current
        }
        val refreshToken = current.refreshToken ?: run {
            tokenManager.clear()
            return@withLock null
        }
        val activeClientId = tokenManager.currentClientId()
        if (!SpotifyConfig.isValidClientId(activeClientId)) {
            tokenManager.clear()
            _authError.value = AuthError.InvalidClientId
            return@withLock null
        }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                accountsService.refreshToken(refreshToken = refreshToken, clientId = activeClientId)
            }
        }
        val response = result.getOrElse { error ->
            // Netzwerkfehler: Tokens behalten, damit ein späterer Versuch klappen kann.
            Log.w(TAG, "Token-Refresh: Netzwerkfehler", error)
            return@withLock null
        }
        val body = response.body()
        if (response.isSuccessful && body != null) {
            tokenManager.save(body.accessToken, body.refreshToken, body.expiresIn)
            tokenManager.current()
        } else {
            Log.w(TAG, "Token-Refresh abgelehnt (${response.code()}) – Abmeldung")
            if (response.code() == 400 || response.code() == 401) {
                tokenManager.clear(isSessionExpired = true)
                _authError.value = AuthError.SessionExpired
            }
            null
        }
    }

    override suspend fun logout() {
        _authError.value = null
        tokenManager.clear()
    }

    /** Fehlschlag mit Grund für die Oberfläche; [message] landet nur im Diagnose-Protokoll. */
    private class AuthFailure(val reason: AuthError, message: String) : IllegalStateException(message)

    private companion object {
        const val TAG = "SpotifyAuthManager"
    }
}
