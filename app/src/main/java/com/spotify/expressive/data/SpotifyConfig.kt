package com.spotify.expressive.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest
import java.util.Locale

/** Zentrale, nicht geheime Spotify-Konfiguration. Jeder Nutzer gibt seine eigene Client-ID ein (kein Client Secret). */
object SpotifyConfig {
    const val REDIRECT_URI = "spotifyexpressive://callback"
    const val REDIRECT_SCHEME = "spotifyexpressive"
    const val REDIRECT_HOST = "callback"
    const val PACKAGE_NAME = "com.spotify.expressive"
    const val DEVELOPER_DASHBOARD_URL = "https://developer.spotify.com/dashboard"
    const val RELEASE_SIGNING_SHA1 = "71:43:12:29:8D:36:66:91:ED:F3:BF:A8:F6:8D:AD:D3:C9:5D:E8:12"

    const val ACCOUNTS_BASE_URL = "https://accounts.spotify.com/"
    const val AUTHORIZE_URL = "https://accounts.spotify.com/authorize"
    const val API_BASE_URL = "https://api.spotify.com/v1/"

    const val SPOTIFY_PACKAGE = "com.spotify.music"

    val SCOPES = listOf(
        "app-remote-control",
        "user-read-private",
        "user-read-email",
        "user-read-playback-state",
        "user-modify-playback-state",
        "user-read-currently-playing",
        "user-read-playback-position",
        "user-library-read",
        "user-library-modify",
        "playlist-read-private",
        "playlist-read-collaborative",
        "playlist-modify-public",
        "playlist-modify-private",
        "ugc-image-upload",
        "user-top-read",
        "user-read-recently-played",
        "user-follow-read",
        "user-follow-modify",
    )

    /** Spotify-Bild-URIs (`spotify:image:<id>`) lassen sich direkt über das CDN auflösen. */
    fun imageUriToUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        if (raw.startsWith("http")) return raw
        val id = raw.substringAfterLast(':', missingDelimiterValue = "")
        return if (id.isNotBlank()) "https://i.scdn.co/image/$id" else null
    }

    /** `spotify:track:<id>` → `<id>` */
    fun idFromUri(uri: String?): String? = uri?.split(':')?.takeIf { it.size >= 3 }?.last()

    fun normalizeClientId(raw: String): String = raw.trim().lowercase(Locale.ROOT)

    fun isValidClientId(raw: String): Boolean {
        val clean = normalizeClientId(raw)
        return clean.length == 32 && clean.all { it in '0'..'9' || it in 'a'..'f' }
    }

    /** Liest den SHA-1-Fingerprint des aktiven App-Zertifikats (Fallback: Release-SHA-1). */
    fun currentAppSigningSha1(context: Context): String = runCatching {
        val pm = context.packageManager
        val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo
            val sig = if (signingInfo?.hasMultipleSigners() == true) {
                signingInfo.apkContentsSigners.firstOrNull()
            } else {
                signingInfo?.signingCertificateHistory?.firstOrNull()
            }
            sig?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            info.signatures?.firstOrNull()?.toByteArray()
        } ?: return@runCatching RELEASE_SIGNING_SHA1

        val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
        digest.joinToString(":") { byte -> "%02X".format(Locale.ROOT, byte) }
    }.getOrDefault(RELEASE_SIGNING_SHA1)
}
