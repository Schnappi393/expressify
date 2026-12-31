package com.spotify.expressive.ui.player

import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.domain.repository.NoActivePlaybackDeviceException
import com.spotify.expressive.domain.repository.PlaybackAlert
import com.spotify.expressive.domain.repository.PlaybackAlertAction
import com.spotify.expressive.domain.repository.PlaybackRestrictionException
import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.currentAppStrings
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException

object PlaybackErrorFormatter {
    fun isCancellation(throwable: Throwable): Boolean {
        var cur: Throwable? = throwable
        var depth = 0
        while (cur != null && depth < 10) {
            if (cur is CancellationException || cur is java.util.concurrent.CancellationException) {
                return true
            }
            cur = cur.cause
            depth++
        }
        return false
    }

    fun toAlert(
        throwable: Throwable,
        strings: AppStrings = currentAppStrings,
    ): PlaybackAlert = when (throwable) {
        is NoActivePlaybackDeviceException -> PlaybackAlert(
            message = throwable.message?.takeIf { it.isNotBlank() } ?: strings.errNoActiveDevice,
            actionLabel = strings.errOpenSpotify,
            action = PlaybackAlertAction.OPEN_SPOTIFY_APP,
        )

        is PlaybackRestrictionException -> if (throwable.isPremiumRequired) {
            PlaybackAlert(
                message = strings.errRejected,
            )
        } else {
            PlaybackAlert(
                message = strings.errRejected,
                actionLabel = strings.errOpenSpotify,
                action = PlaybackAlertAction.OPEN_SPOTIFY_APP,
            )
        }

        is HttpException -> when (throwable.code()) {
            404 -> PlaybackAlert(
                message = strings.errNoActiveDevice,
                actionLabel = strings.errOpenSpotify,
                action = PlaybackAlertAction.OPEN_SPOTIFY_APP,
            )

            403 -> PlaybackAlert(
                message = strings.errRejected,
            )

            429 -> PlaybackAlert(
                message = strings.errRateLimit,
            )

            else -> PlaybackAlert(message = strings.errorText(throwable, strings.errGeneric))
        }

        else -> PlaybackAlert(message = strings.errorText(throwable, strings.errGeneric))
    }
}
