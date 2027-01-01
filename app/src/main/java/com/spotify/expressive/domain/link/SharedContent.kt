package com.spotify.expressive.domain.link

import java.util.Locale

/** Seiten bei Spotify, die Expressify öffnen kann. */
enum class SpotifyLinkType { TRACK, ALBUM, PLAYLIST, ARTIST, SHOW, EPISODE }

data class SpotifyLink(val type: SpotifyLinkType, val id: String)

/** Was in einem geteilten oder markierten Text steckt. */
sealed interface SharedContent {
    data class Link(val link: SpotifyLink) : SharedContent

    /** Kurzlink von Spotify. Wohin er führt, weiß nur der Server. */
    data class ShortLink(val url: String) : SharedContent

    /**
     * Es gibt einen Link, aber keinen, den Expressify öffnen kann.
     *
     * @param webAddress `https://open.spotify.com/…`, falls er zu Spotifys Webseite gehört, sonst `null`.
     */
    data class UnsupportedLink(val webAddress: String? = null) : SharedContent

    /** Text ohne Link. */
    data class SearchText(val query: String) : SharedContent

    data object Empty : SharedContent
}

/** Löst Kurzlinks wie `https://spotify.link/…` auf; `null`, wenn sie zu nichts führen, was Expressify öffnen kann. */
fun interface ShortLinkResolver {
    suspend fun resolve(url: String): Result<SpotifyLink?>
}

/** Ein unterstützter Link gewinnt vor einem Kurzlink, dieser vor allen anderen. Ganz ohne Link gilt der Text als Suche. */
fun parseSharedText(text: String): SharedContent {
    val candidates = LINK_CANDIDATE.findAll(text.take(MAX_TEXT_LENGTH)).map { it.value }.toList()
    candidates.firstNotNullOfOrNull(::parseLink)?.let { return SharedContent.Link(it) }
    candidates.firstNotNullOfOrNull(::parseShortLink)?.let { return SharedContent.ShortLink(it) }
    if (candidates.isNotEmpty()) return SharedContent.UnsupportedLink(candidates.firstNotNullOfOrNull(::parseWebAddress))
    return searchQueryFrom(text)?.let { SharedContent.SearchText(it) } ?: SharedContent.Empty
}

/** Erster Spotify-Link in [text], auch mitten im Satz oder im Quelltext einer Webseite. */
fun findSpotifyLink(text: String): SpotifyLink? =
    LINK_CANDIDATE.findAll(text).firstNotNullOfOrNull { parseLink(it.value) }

private fun parseLink(candidate: String): SpotifyLink? {
    val address = candidate.withoutQuery()
    if (address.startsWith("spotify:")) return linkFrom(address.split(':').drop(1))
    val (host, path) = splitUrl(address)
    return if (host == SPOTIFY_HOST) linkFrom(path.split('/').filter { it.isNotEmpty() }) else null
}

private fun parseShortLink(candidate: String): String? {
    val (host, path) = splitUrl(candidate.withoutQuery())
    if (host !in SHORT_LINK_HOSTS) return null
    val code = path.takeWhile { it.isAsciiLetterOrDigit() || it in "-_/" }.trim('/')
    return if (code.isEmpty()) null else "https://$host/$code"
}

/** Der Servername wird geprüft und dann fest eingesetzt; aus dem Text kommt nur, was dahinter steht. */
private fun parseWebAddress(candidate: String): String? {
    if (splitUrl(candidate.withoutQuery()).first != SPOTIFY_HOST) return null
    val rest = candidate.replaceFirst(SCHEME, "").drop(SPOTIFY_HOST.length).trimStart('/').trimEnd { it in PUNCTUATION }
    return "https://$SPOTIFY_HOST/$rest"
}

private fun String.withoutQuery() = substringBefore('?').substringBefore('#')

/**
 * Der Servername muss genau stimmen: Ein Anmeldename davor (`open.spotify.com@fremd.tld`), eine Verlängerung
 * (`open.spotify.com.fremd.tld`) oder ein anderer Port bleiben Teil des Namens und passen dadurch nicht.
 */
private fun splitUrl(url: String): Pair<String, String> {
    val address = url.substringAfter("://")
    return address.substringBefore('/').lowercase(Locale.ROOT) to address.substringAfter('/', missingDelimiterValue = "")
}

/** [parts] ist z. B. `[intl-de, track, <ID>]` oder `[user, <Name>, playlist, <ID>]`. */
private fun linkFrom(parts: List<String>): SpotifyLink? {
    var rest = parts.dropWhile { it.startsWith("intl-", ignoreCase = true) || it.equals("embed", ignoreCase = true) }
    if (rest.firstOrNull().equals("user", ignoreCase = true)) rest = rest.drop(2)
    if (rest.size < 2) return null
    val type = SpotifyLinkType.entries.firstOrNull { it.name.equals(rest[0], ignoreCase = true) } ?: return null
    // Dahinter darf noch ein Satzzeichen hängen, z. B. bei „(https://…)“ oder am Satzende
    val id = rest[1].takeWhile { it.isAsciiLetterOrDigit() }
    return if (id.length == ID_LENGTH) SpotifyLink(type, id) else null
}

/** Erste Zeile mit Inhalt, an einer Wortgrenze gekürzt. */
private fun searchQueryFrom(text: String): String? {
    val line = text.lineSequence()
        .map { it.replace(SPACES, " ").trim() }
        .firstOrNull { line -> line.any(Char::isLetterOrDigit) }
        ?: return null
    if (line.length <= MAX_QUERY_LENGTH) return line
    return line.take(MAX_QUERY_LENGTH + 1).substringBeforeLast(' ', missingDelimiterValue = line.take(MAX_QUERY_LENGTH))
}

private fun Char.isAsciiLetterOrDigit() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

private const val SPOTIFY_HOST = "open.spotify.com"
private val SHORT_LINK_HOSTS = setOf("spotify.link", "spoti.fi")
private const val ID_LENGTH = 22
private const val MAX_TEXT_LENGTH = 10_000
private const val MAX_QUERY_LENGTH = 100

/** Webadressen, Spotify-Adressen ohne `https://` und `spotify:`-URIs. Ein `spotify:` innerhalb einer Webadresse zählt nicht. */
private val LINK_CANDIDATE = Regex(
    """(?i:https?)://[^\s<>"'\\]+""" +
        """|(?<![\w@.:/%=&-])(?i:open\.spotify\.com|spotify\.link|spoti\.fi)/[^\s<>"'\\]+""" +
        """|(?<![\w@.:/%=&-])spotify:[a-z]+:[^\s<>"'\\]+""",
)
private val SCHEME = Regex("(?i)^https?://")
private const val PUNCTUATION = ".,;:!?)]}*…“”»"
private val SPACES = Regex("""[\s\p{Z}]+""")
