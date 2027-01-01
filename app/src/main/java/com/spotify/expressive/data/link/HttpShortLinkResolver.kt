package com.spotify.expressive.data.link

import com.spotify.expressive.domain.link.ShortLinkResolver
import com.spotify.expressive.domain.link.SpotifyLink
import com.spotify.expressive.domain.link.findSpotifyLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Folgt Kurzlinks Schritt für Schritt. Geladen werden nur Spotifys eigene Kurzlink-Server und nur über https;
 * das Ziel selbst wird nicht geladen, sondern nur als Adresse geprüft.
 *
 * @param client darf weder Anmeldedaten noch Cookies mitschicken.
 */
class HttpShortLinkResolver(client: OkHttpClient) : ShortLinkResolver {

    private val client = client.newBuilder().followRedirects(false).build()

    override suspend fun resolve(url: String): Result<SpotifyLink?> = withContext(Dispatchers.IO) {
        runCatching { follow(url.toHttpUrl()) }
    }

    private fun follow(start: HttpUrl): SpotifyLink? {
        var current = start
        repeat(MAX_REQUESTS) {
            if (!current.isHttps || current.host !in SHORT_LINK_SERVERS) return null
            val request = Request.Builder().url(current).header("User-Agent", USER_AGENT).build()
            client.newCall(request).execute().use { response ->
                val location = response.header("Location")
                if (location == null) {
                    check(response.isSuccessful) { "Kurzlink-Server antwortet mit HTTP ${response.code}" }
                    // Manche Antworten leiten erst per Skript weiter; das Ziel steht dann im Text der Seite
                    return findSpotifyLink(response.peekBody(MAX_PAGE_BYTES).string())
                }
                findSpotifyLink(location)?.let { return it }
                current = current.resolve(location) ?: return null
            }
        }
        return null
    }

    private companion object {
        /** `spotify.link` leitet selbst noch einmal an `spotify.app.link` weiter. */
        val SHORT_LINK_SERVERS = setOf("spotify.link", "spotify.app.link", "spoti.fi")
        const val MAX_REQUESTS = 5
        const val MAX_PAGE_BYTES = 256L * 1024

        /** Einem Handy schickt der Server einen Startbefehl für die Spotify-App statt der Adresse. */
        const val USER_AGENT = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
    }
}
