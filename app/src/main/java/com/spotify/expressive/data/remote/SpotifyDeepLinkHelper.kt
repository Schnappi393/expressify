package com.spotify.expressive.data.remote

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playerTexts

private const val SPOTIFY_PACKAGE_NAME = "com.spotify.music"
private const val SPOTIFY_WEB_ADDRESS = "https://open.spotify.com/"

/**
 * Extrahiert die Spotify-Episoden-ID sauber aus einer URI (`spotify:episode:{id}`),
 * einer Web-URL (`https://open.spotify.com/episode/{id}`) oder einer reinen ID.
 */
fun extractEpisodeId(episodeUri: String): String? {
    val trimmed = episodeUri.trim()
    if (trimmed.isBlank()) return null
    return when {
        trimmed.startsWith("spotify:episode:", ignoreCase = true) ->
            trimmed.substringAfter("spotify:episode:")
                .substringBefore('?')
                .substringBefore('/')
                .trim()
                .takeIf { it.isNotBlank() }

        trimmed.contains("open.spotify.com/episode/", ignoreCase = true) ->
            trimmed.substringAfter("open.spotify.com/episode/")
                .substringBefore('?')
                .substringBefore('/')
                .trim()
                .takeIf { it.isNotBlank() }

        !trimmed.contains(':') && !trimmed.contains('/') -> trimmed
        else -> null
    }
}

/**
 * Öffnet eine Podcast-Folge an der exakten aktuellen Zeitmarke direkt als Video in der offiziellen
 * Spotify-App (`com.spotify.music`) über `https://open.spotify.com/episode/{id}?t={seconds}`.
 *
 * Ist die offizielle Spotify-App nicht installiert, wird sauber in den Standard-Browser ausgewichen
 * oder über [onFallbackMessage] ein kurzer Hinweis angezeigt.
 */
fun openEpisodeVideoInSpotify(
    context: Context,
    episodeUri: String,
    positionMs: Long = 0L,
    onFallbackMessage: ((String) -> Unit)? = null,
): Boolean {
    val episodeId = extractEpisodeId(episodeUri)
    if (episodeId == null) {
        DiagnosticsLogger.logWarn(
            category = LogCategory.PLAYBACK,
            message = "Video-Deep-Link abgebrochen: Ungültige Episoden-URI ($episodeUri)",
        )
        onFallbackMessage?.invoke(currentAppStrings.playerTexts.episodeOpenFailed)
        return false
    }

    val positionSeconds = (positionMs / 1000L).coerceAtLeast(0L)
    val url = if (positionSeconds > 0L) {
        "https://open.spotify.com/episode/$episodeId?t=$positionSeconds"
    } else {
        "https://open.spotify.com/episode/$episodeId"
    }
    val targetUri = Uri.parse(url)

    val spotifyIntent = Intent(Intent.ACTION_VIEW, targetUri).apply {
        setPackage(SPOTIFY_PACKAGE_NAME)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    return try {
        context.startActivity(spotifyIntent)
        DiagnosticsLogger.logInfo(
            category = LogCategory.PLAYBACK,
            message = "Podcast-Video direkt in Spotify geöffnet: $url",
        )
        true
    } catch (_: ActivityNotFoundException) {
        DiagnosticsLogger.logWarn(
            category = LogCategory.PLAYBACK,
            message = "Offizielle Spotify-App ($SPOTIFY_PACKAGE_NAME) nicht installiert – öffne Browser-Fallback für $url",
        )
        try {
            context.startActivity(browserIntent(targetUri))
            onFallbackMessage?.invoke(currentAppStrings.playerTexts.openedInBrowser)
            true
        } catch (_: ActivityNotFoundException) {
            onFallbackMessage?.invoke(currentAppStrings.playerTexts.spotifyNotInstalled)
            false
        }
    }
}

/** Ausdrücklich ein Browser: Öffnet Expressify selbst Spotify-Links, käme der Aufruf sonst hierher zurück. */
private fun browserIntent(uri: Uri) = Intent(Intent.ACTION_VIEW, uri).apply {
    selector = Intent(Intent.ACTION_VIEW, Uri.fromParts("https", "", null)).addCategory(Intent.CATEGORY_BROWSABLE)
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** Öffnet eine Seite von `https://open.spotify.com/` im Browser; `false` bei anderen Adressen und ohne Browser. */
fun openSpotifyPageInBrowser(context: Context, url: String): Boolean {
    if (!url.startsWith(SPOTIFY_WEB_ADDRESS)) return false
    return try {
        context.startActivity(browserIntent(Uri.parse(url)))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

/**
 * Öffnet die offizielle Spotify-App (`com.spotify.music`), z. B. um das lokale Gerät
 * im Spotify-Connect-System aufzuwecken oder die App-Remote-Autorisierung abzuschließen.
 */
fun openOfficialSpotifyApp(
    context: Context,
    onNotInstalled: (() -> Unit)? = null,
): Boolean {
    val launchIntent = context.packageManager
        .getLaunchIntentForPackage(SPOTIFY_PACKAGE_NAME)
        ?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    if (launchIntent == null) {
        DiagnosticsLogger.logWarn(
            category = LogCategory.APP_REMOTE,
            message = "Offizielle Spotify-App ($SPOTIFY_PACKAGE_NAME) nicht installiert – Start nicht möglich",
        )
        onNotInstalled?.invoke()
        return false
    }
    return try {
        context.startActivity(launchIntent)
        DiagnosticsLogger.logInfo(
            category = LogCategory.APP_REMOTE,
            message = "Offizielle Spotify-App ($SPOTIFY_PACKAGE_NAME) gestartet",
        )
        true
    } catch (_: ActivityNotFoundException) {
        DiagnosticsLogger.logWarn(
            category = LogCategory.APP_REMOTE,
            message = "Offizielle Spotify-App ($SPOTIFY_PACKAGE_NAME) konnte nicht gestartet werden",
        )
        onNotInstalled?.invoke()
        false
    }
}
