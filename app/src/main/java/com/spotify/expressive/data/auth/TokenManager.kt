package com.spotify.expressive.data.auth

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.spotify.expressive.data.SpotifyConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private val Context.authDataStore: DataStore<Preferences> by preferencesDataStore(name = "spotify_auth")

/** Persistierte OAuth-Tokens. [expiresAt] ist Epoch-Millis. */
data class AuthTokens(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAt: Long,
) {
    /** Gilt 60 Sekunden vor Ablauf bereits als abgelaufen, um Race-Conditions zu vermeiden. */
    fun isExpired(now: Long = System.currentTimeMillis()): Boolean = now >= expiresAt - EXPIRY_SKEW_MS

    companion object {
        const val EXPIRY_SKEW_MS = 60_000L
    }
}

/**
 * Speichert `access_token`, `refresh_token` und `expires_at` im DataStore und hält zusätzlich einen
 * In-Memory-[StateFlow], damit OkHttp-Interceptors ohne Disk-I/O auf das Token zugreifen können.
 */
class TokenManager internal constructor(private val dataStore: DataStore<Preferences>, appScope: CoroutineScope) {

    constructor(context: Context, appScope: CoroutineScope) : this(context.applicationContext.authDataStore, appScope)

    /** `null` = noch nicht geladen; `Optional`-artige Unterscheidung über [TokenSnapshot]. */
    val tokens: StateFlow<TokenSnapshot> = dataStore.data
        .map { prefs ->
            TokenSnapshot.Loaded(
                tokens = prefs.toTokens(),
                clientId = SpotifyConfig.normalizeClientId(prefs[KEY_CLIENT_ID].orEmpty()),
                loggedInAt = prefs[KEY_LOGGED_IN_AT],
                isSessionExpired = prefs[KEY_SESSION_EXPIRED] == true,
            )
        }
        .stateIn(appScope, SharingStarted.Eagerly, TokenSnapshot.Loading)

    /** Dauerhaft gespeicherte eigene Spotify Client-ID (bleibt auch beim Abmelden erhalten). */
    val clientId: StateFlow<String> = dataStore.data
        .map { prefs -> SpotifyConfig.normalizeClientId(prefs[KEY_CLIENT_ID].orEmpty()) }
        .stateIn(appScope, SharingStarted.Eagerly, "")

    sealed interface TokenSnapshot {
        data object Loading : TokenSnapshot
        data class Loaded(
            val tokens: AuthTokens?,
            val clientId: String,
            /** Zeitpunkt der Anmeldung; bei Logins aus älteren Versionen unbekannt. */
            val loggedInAt: Long? = null,
            /** Spotify hat den letzten Login beendet, und seitdem hat sich niemand angemeldet oder abgemeldet. */
            val isSessionExpired: Boolean = false,
        ) : TokenSnapshot
    }

    data class PendingAuthorization(
        val verifier: String,
        val state: String,
        val clientId: String,
    )

    /** Aktuelle Tokens (wartet beim Kaltstart bis der DataStore gelesen wurde). */
    suspend fun current(): AuthTokens? {
        val snapshot = tokens.value
        if (snapshot is TokenSnapshot.Loaded) return snapshot.tokens
        return dataStore.data.first().toTokens()
    }

    suspend fun currentClientId(): String {
        val snapshot = tokens.value
        if (snapshot is TokenSnapshot.Loaded) return snapshot.clientId
        return SpotifyConfig.normalizeClientId(dataStore.data.first()[KEY_CLIENT_ID].orEmpty())
    }

    fun cachedClientId(): String = (tokens.value as? TokenSnapshot.Loaded)?.clientId ?: clientId.value

    suspend fun saveClientId(rawClientId: String) {
        val clean = SpotifyConfig.normalizeClientId(rawClientId)
        dataStore.edit { prefs ->
            prefs[KEY_CLIENT_ID] = clean
        }
    }

    /** Schneller, nicht-suspendierender Zugriff für Interceptors. */
    fun cachedTokens(): AuthTokens? = (tokens.value as? TokenSnapshot.Loaded)?.tokens

    /** @param loggedInAt nur bei einer neuen Anmeldung, denn beim Erneuern läuft Spotifys Frist einfach weiter. */
    suspend fun save(accessToken: String, refreshToken: String?, expiresInSeconds: Long, loggedInAt: Long? = null) {
        val expiresAt = System.currentTimeMillis() + expiresInSeconds * 1000L
        dataStore.edit { prefs ->
            prefs[KEY_ACCESS_TOKEN] = accessToken
            // Spotify liefert beim Refresh nicht immer einen neuen refresh_token -> alten behalten.
            if (!refreshToken.isNullOrBlank()) prefs[KEY_REFRESH_TOKEN] = refreshToken
            prefs[KEY_EXPIRES_AT] = expiresAt
            if (loggedInAt != null) {
                prefs[KEY_LOGGED_IN_AT] = loggedInAt
                prefs.remove(KEY_SESSION_EXPIRED)
            }
        }
    }

    /** @param isSessionExpired `true`, wenn Spotify den Login beendet hat und nicht der Nutzer. */
    suspend fun clear(isSessionExpired: Boolean = false) {
        dataStore.edit { prefs ->
            prefs.remove(KEY_ACCESS_TOKEN)
            prefs.remove(KEY_REFRESH_TOKEN)
            prefs.remove(KEY_EXPIRES_AT)
            prefs.remove(KEY_LOGGED_IN_AT)
            if (isSessionExpired) prefs[KEY_SESSION_EXPIRED] = true else prefs.remove(KEY_SESSION_EXPIRED)
            prefs.remove(KEY_PKCE_VERIFIER)
            prefs.remove(KEY_PKCE_STATE)
            prefs.remove(KEY_PKCE_CLIENT_ID)
        }
    }

    // --- PKCE-Zwischenspeicher (übersteht Process-Death während des Custom Tabs) ---

    suspend fun savePendingAuthorization(verifier: String, state: String, clientId: String) {
        val cleanClientId = SpotifyConfig.normalizeClientId(clientId)
        dataStore.edit { prefs ->
            prefs[KEY_PKCE_VERIFIER] = verifier
            prefs[KEY_PKCE_STATE] = state
            prefs[KEY_PKCE_CLIENT_ID] = cleanClientId
        }
    }

    suspend fun pendingAuthorization(): PendingAuthorization? {
        val prefs = dataStore.data.first()
        val verifier = prefs[KEY_PKCE_VERIFIER] ?: return null
        val state = prefs[KEY_PKCE_STATE] ?: return null
        val clientId = SpotifyConfig.normalizeClientId(
            prefs[KEY_PKCE_CLIENT_ID] ?: prefs[KEY_CLIENT_ID].orEmpty(),
        )
        return PendingAuthorization(
            verifier = verifier,
            state = state,
            clientId = clientId,
        )
    }

    suspend fun clearPendingAuthorization() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_PKCE_VERIFIER)
            prefs.remove(KEY_PKCE_STATE)
            prefs.remove(KEY_PKCE_CLIENT_ID)
        }
    }

    private fun Preferences.toTokens(): AuthTokens? {
        val access = this[KEY_ACCESS_TOKEN] ?: return null
        return AuthTokens(
            accessToken = access,
            refreshToken = this[KEY_REFRESH_TOKEN],
            expiresAt = this[KEY_EXPIRES_AT] ?: 0L,
        )
    }

    private companion object {
        val KEY_ACCESS_TOKEN = stringPreferencesKey("access_token")
        val KEY_REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val KEY_EXPIRES_AT = longPreferencesKey("expires_at")
        val KEY_LOGGED_IN_AT = longPreferencesKey("logged_in_at")
        val KEY_SESSION_EXPIRED = booleanPreferencesKey("session_expired")
        val KEY_PKCE_VERIFIER = stringPreferencesKey("pkce_code_verifier")
        val KEY_PKCE_STATE = stringPreferencesKey("pkce_state")
        val KEY_PKCE_CLIENT_ID = stringPreferencesKey("pkce_client_id")
        val KEY_CLIENT_ID = stringPreferencesKey("spotify_client_id")
    }
}
