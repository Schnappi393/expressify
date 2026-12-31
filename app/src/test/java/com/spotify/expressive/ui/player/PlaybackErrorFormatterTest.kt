package com.spotify.expressive.ui.player

import com.spotify.expressive.domain.repository.NoActivePlaybackDeviceException
import com.spotify.expressive.domain.repository.PlaybackAlertAction
import com.spotify.expressive.domain.repository.PlaybackRestrictionException
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.support
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class PlaybackErrorFormatterTest {

    @Before
    fun setUp() {
        currentAppStrings = AppStrings.de
    }

    @After
    fun tearDown() {
        currentAppStrings = AppStrings.en
    }

    private fun httpError(code: Int): HttpException = HttpException(
        Response.error<Unit>(code, "{}".toResponseBody("application/json".toMediaType())),
    )

    @Test
    fun noActiveDeviceMapsToOpenSpotifyAction() {
        val alert = PlaybackErrorFormatter.toAlert(NoActivePlaybackDeviceException("Kein Gerät aktiv"))
        assertEquals("Kein Gerät aktiv", alert.message)
        assertEquals("Spotify öffnen", alert.actionLabel)
        assertEquals(PlaybackAlertAction.OPEN_SPOTIFY_APP, alert.action)
    }

    @Test
    fun http404MapsToOpenSpotifyAction() {
        val alert = PlaybackErrorFormatter.toAlert(httpError(404))
        assertEquals("Kein aktives Spotify-Wiedergabegerät gefunden – kurz Spotify öffnen", alert.message)
        assertEquals("Spotify öffnen", alert.actionLabel)
        assertEquals(PlaybackAlertAction.OPEN_SPOTIFY_APP, alert.action)
    }

    @Test
    fun http403MapsToGermanPermissionMessage() {
        val alert = PlaybackErrorFormatter.toAlert(httpError(403))
        assertEquals("Spotify hat diese Wiedergabe-Aktion abgelehnt (Premium / Gerät prüfen).", alert.message)
        assertNull(alert.action)
    }

    @Test
    fun http429MapsToRateLimitMessage() {
        val alert = PlaybackErrorFormatter.toAlert(httpError(429))
        assertEquals("Spotify-Anfragelimit erreicht – bitte kurz warten.", alert.message)
        assertNull(alert.action)
    }

    @Test
    fun ownErrorTextsAreShownAsTheyAre() {
        val alert = PlaybackErrorFormatter.toAlert(UserMessageException("Verbindung abgebrochen"))
        assertEquals("Verbindung abgebrochen", alert.message)
        assertNull(alert.action)
    }

    @Test
    fun rawSystemMessagesAreNeverShown() {
        listOf(RuntimeException(""), IllegalStateException("closed"), NullPointerException()).forEach { error ->
            assertEquals(AppStrings.de.errGeneric, PlaybackErrorFormatter.toAlert(error).message)
        }
        val offline = PlaybackErrorFormatter.toAlert(UnknownHostException("Unable to resolve host \"api.spotify.com\""))
        assertEquals(AppStrings.de.support.errorNoConnection, offline.message)
    }

    @Test
    fun otherHttpErrorsNameTheCode() {
        assertEquals("Wiedergabe-Befehl konnte nicht ausgeführt werden (HTTP 502).", PlaybackErrorFormatter.toAlert(httpError(502)).message)
    }

    @Test
    fun isCancellationDetectsCoroutineJavaAndWrappedCancellations() {
        assertTrue(PlaybackErrorFormatter.isCancellation(CancellationException("k13 was cancelled")))
        assertTrue(PlaybackErrorFormatter.isCancellation(java.util.concurrent.CancellationException("cancelled")))
        assertTrue(
            PlaybackErrorFormatter.isCancellation(
                RuntimeException(CancellationException("StandaloneCoroutine was cancelled")),
            ),
        )
        assertFalse(PlaybackErrorFormatter.isCancellation(IllegalStateException("Network error")))
    }

    @Test
    fun englishLocaleProducesEnglishMessages() {
        currentAppStrings = AppStrings.en
        val alert404 = PlaybackErrorFormatter.toAlert(httpError(404))
        assertEquals(AppStrings.en.errNoActiveDevice, alert404.message)
        assertEquals(AppStrings.en.errOpenSpotify, alert404.actionLabel)

        val alert403 = PlaybackErrorFormatter.toAlert(httpError(403))
        assertEquals(AppStrings.en.errRejected, alert403.message)
    }

    @Test
    fun restrictionExceptionMapsToLocalizedAlertWithActionUnlessPremium() {
        val generic = PlaybackErrorFormatter.toAlert(PlaybackRestrictionException("Restriction violated", reason = "UNKNOWN"))
        assertEquals(AppStrings.de.errRejected, generic.message)
        assertEquals(AppStrings.de.errOpenSpotify, generic.actionLabel)
        assertEquals(PlaybackAlertAction.OPEN_SPOTIFY_APP, generic.action)

        val premium = PlaybackErrorFormatter.toAlert(
            PlaybackRestrictionException("Premium required", reason = "PREMIUM_REQUIRED", isPremiumRequired = true),
        )
        assertEquals(AppStrings.de.errRejected, premium.message)
        assertNull(premium.action)
    }
}
