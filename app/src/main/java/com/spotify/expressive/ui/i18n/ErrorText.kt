package com.spotify.expressive.ui.i18n

import com.spotify.expressive.domain.repository.HasUserMessage
import com.spotify.expressive.domain.repository.NoActivePlaybackDeviceException
import com.spotify.expressive.domain.repository.PlaylistRestrictedException
import java.io.IOException
import retrofit2.HttpException

/**
 * Verständlicher Fehlertext in der App-Sprache.
 * Rohe System- und Netzwerkmeldungen (immer Englisch) erscheinen nie auf dem Bildschirm, sie stehen im Diagnoseprotokoll.
 */
fun AppStrings.errorText(error: Throwable?, fallback: String): String =
    knownReason(error)
        ?: if (error is HttpException) "${fallback.trimEnd('.')} (HTTP ${error.code()})." else fallback

/** Kurze Ursache zum Einsetzen in Texte wie „Kopieren fehlgeschlagen: {error}“. */
fun AppStrings.errorReason(error: Throwable): String =
    knownReason(error)
        ?: if (error is HttpException) "HTTP ${error.code()}" else error.javaClass.simpleName

private fun AppStrings.knownReason(error: Throwable?): String? = when (error) {
    is HasUserMessage -> error.message
    is NoActivePlaybackDeviceException -> error.message?.takeIf { it.isNotBlank() } ?: errNoActiveDevice
    is PlaylistRestrictedException -> playlistTexts.restrictedBody
    is HttpException -> errRateLimit.takeIf { error.code() == 429 }
    is IOException -> support.errorNoConnection
    else -> null
}
