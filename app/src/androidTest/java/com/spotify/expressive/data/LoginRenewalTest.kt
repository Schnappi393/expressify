package com.spotify.expressive.data

import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.data.api.SpotifyAccountsService
import com.spotify.expressive.data.api.model.TokenResponse
import com.spotify.expressive.data.auth.SpotifyAuthManager
import com.spotify.expressive.data.auth.TokenManager
import com.spotify.expressive.domain.repository.AuthError
import com.spotify.expressive.domain.repository.AuthState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Response
import java.io.File
import java.io.IOException

/** Zeitpunkt der Anmeldung: nur beim Einlösen des Codes, und nichts daran stört die Anmeldung. Mit eigenem Speicher und ohne Netz. */
@RunWith(AndroidJUnit4::class)
class LoginRenewalTest {

    private class Accounts : SpotifyAccountsService {
        var exchangeError: IOException? = null
        var refreshCode = 200
        var refreshGate: CompletableDeferred<Unit>? = null
        val refreshStarted = CompletableDeferred<Unit>()

        override suspend fun exchangeCode(
            grantType: String,
            code: String,
            redirectUri: String,
            clientId: String,
            codeVerifier: String,
        ): Response<TokenResponse> {
            exchangeError?.let { throw it }
            return Response.success(TokenResponse(accessToken = "access-$code", refreshToken = "refresh-$code"))
        }

        override suspend fun refreshToken(grantType: String, refreshToken: String, clientId: String): Response<TokenResponse> {
            refreshStarted.complete(Unit)
            refreshGate?.await()
            return if (refreshCode == 200) {
                Response.success(TokenResponse(accessToken = "erneuert", refreshToken = "gewechselt"))
            } else {
                Response.error(refreshCode, "{}".toResponseBody())
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val file = File(
        InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
        "login_test_${System.nanoTime()}.preferences_pb",
    )
    private val store = PreferenceDataStoreFactory.create(scope = scope) { file }
    private val accounts = Accounts()
    private var tokens = TokenManager(store, scope)
    private var auth = SpotifyAuthManager(tokens, accounts, scope)

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
    }

    private fun restart() {
        tokens = TokenManager(store, scope)
        auth = SpotifyAuthManager(tokens, accounts, scope)
    }

    private suspend fun waitFor(condition: (TokenManager.TokenSnapshot.Loaded) -> Boolean) = withTimeout(5_000L) {
        tokens.tokens.filterIsInstance<TokenManager.TokenSnapshot.Loaded>().first(condition)
    }

    private suspend fun redirect(answer: String): Result<Unit> {
        tokens.savePendingAuthorization("verifier", "state", CLIENT_ID)
        return auth.handleRedirect(Uri.parse("spotifyexpressive://callback?state=state&$answer"))
    }

    @Test
    fun onlyANewLoginStoresItsTime() = runBlocking {
        val before = System.currentTimeMillis()
        redirect("code=eins").getOrThrow()
        val loggedIn = waitFor { it.tokens?.accessToken == "access-eins" }
        assertTrue(loggedIn.loggedInAt!! in before..System.currentTimeMillis())

        delay(20L)
        auth.refreshAccessToken(staleAccessToken = "access-eins")
        val refreshed = waitFor { it.tokens?.accessToken == "erneuert" }
        assertEquals("gewechselt", refreshed.tokens?.refreshToken)
        assertEquals("Erneuern verlängert die Frist nicht", loggedIn.loggedInAt, refreshed.loggedInAt)

        redirect("code=zwei").getOrThrow()
        assertTrue(waitFor { it.tokens?.accessToken == "access-zwei" }.loggedInAt!! > loggedIn.loggedInAt!!)
    }

    @Test
    fun anExistingLoginSurvivesTheUpdateAndAnUnfinishedRenewal() = runBlocking {
        // Genau das steht nach 1.12.0 im Speicher
        store.edit {
            it[stringPreferencesKey("access_token")] = "alt"
            it[stringPreferencesKey("refresh_token")] = "alt-refresh"
            it[longPreferencesKey("expires_at")] = Long.MAX_VALUE
            it[stringPreferencesKey("spotify_client_id")] = CLIENT_ID
        }
        val existing = waitFor { it.tokens != null }
        assertNull(existing.loggedInAt)
        withTimeout(5_000L) { auth.authState.first { it == AuthState.LoggedIn } }

        assertTrue(redirect("error=access_denied").isFailure)
        accounts.exchangeError = IOException("kein Netz")
        assertTrue(redirect("code=zwei").isFailure)
        delay(200L)
        assertEquals(existing, waitFor { true })
        assertEquals(AuthState.LoggedIn, auth.authState.value)
    }

    @Test
    fun anExpiredLoginIsExplainedUntilSomeoneLogsOutOrIn() = runBlocking {
        redirect("code=eins").getOrThrow()
        waitFor { it.tokens != null }
        accounts.refreshCode = 400
        assertNull(auth.refreshAccessToken(staleAccessToken = "access-eins"))
        assertNull(waitFor { it.tokens == null }.loggedInAt)
        assertEquals(AuthError.SessionExpired, auth.authError.value)

        restart()
        assertEquals(AuthError.SessionExpired, withTimeout(5_000L) { auth.authError.first { it != null } })

        auth.logout()
        waitFor { !it.isSessionExpired }
        restart()
        waitFor { true }
        delay(200L)
        assertNull(auth.authError.value)
    }

    @Test
    fun aLateAnswerForTheOldLoginDoesNotUndoTheRenewal() = runBlocking {
        redirect("code=alt").getOrThrow()
        waitFor { it.tokens?.accessToken == "access-alt" }
        val gate = CompletableDeferred<Unit>()
        accounts.refreshGate = gate
        accounts.refreshCode = 400
        val refresh = async(Dispatchers.Default) { auth.refreshAccessToken(staleAccessToken = "access-alt") }
        accounts.refreshStarted.await()
        val renewal = async(Dispatchers.Default) { redirect("code=neu") }
        delay(300L)
        gate.complete(Unit)
        refresh.await()
        renewal.await().getOrThrow()

        waitFor { it.tokens?.accessToken == "access-neu" }
        delay(200L)
        assertEquals("refresh-neu", tokens.current()?.refreshToken)
        assertNull(auth.authError.value)
    }

    private companion object {
        const val CLIENT_ID = "0123456789abcdef0123456789abcdef"
    }
}
