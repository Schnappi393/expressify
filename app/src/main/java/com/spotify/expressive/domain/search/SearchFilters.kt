package com.spotify.expressive.domain.search

import java.text.Normalizer
import java.util.Locale

/** Arten von Treffern; [apiName] ist ihr Name in der Web API. */
enum class SearchKind(val apiName: String) {
    TRACKS("track"),
    ARTISTS("artist"),
    ALBUMS("album"),
    PLAYLISTS("playlist"),
    SHOWS("show"),
    EPISODES("episode"),
}

/** Ein Jahr oder ein Zeitraum, nie verkehrt herum. Zum Erzeugen dienen [yearRange], [parseYearRange] und [searchDecades]. */
data class YearRange(val from: Int, val to: Int) {
    init {
        require(from <= to) { "Zeitraum verkehrt herum: $from–$to" }
    }
}

const val EARLIEST_SEARCH_YEAR = 1900

/** Dreht vertauschte Jahre um und holt zu frühe und künftige in den gültigen Bereich. */
fun yearRange(first: Int, second: Int, currentYear: Int): YearRange {
    val years = listOf(first, second).map { it.coerceIn(EARLIEST_SEARCH_YEAR, currentYear) }
    return YearRange(from = years.min(), to = years.max())
}

/**
 * Liest die Felder „von“ und „bis“. Ein leeres Feld lässt seine Seite offen.
 * `null`, solange beide leer sind oder ein Jahr noch nicht vollständig dasteht.
 */
fun parseYearRange(from: String, to: String, currentYear: Int): YearRange? {
    fun year(text: String, open: Int): Int? = when {
        text.isBlank() -> open
        else -> text.trim().takeIf { it.length == 4 && it.all(Char::isDigit) }?.toIntOrNull()
    }
    if (from.isBlank() && to.isBlank()) return null
    return yearRange(
        first = year(from, open = EARLIEST_SEARCH_YEAR) ?: return null,
        second = year(to, open = currentYear) ?: return null,
        currentYear = currentYear,
    )
}

/** Jahrzehnte zur Schnellwahl, das neueste zuerst; es reicht nur bis zum laufenden Jahr. */
fun searchDecades(currentYear: Int): List<YearRange> =
    (currentYear / 10 * 10 downTo 1950 step 10).map { yearRange(it, it + 9, currentYear) }

/** Erstes Jahr des Jahrzehnts, wenn der Zeitraum genau eines der [searchDecades] ist. */
fun YearRange.decadeOrNull(currentYear: Int): Int? = from.takeIf { this in searchDecades(currentYear) }

/** Filter der Suche bei Spotify. [genre] ist der englische Name oder eine eigene Eingabe aus [cleanGenre]. */
data class SearchFilters(val years: YearRange? = null, val genre: String? = null) {

    val isActive: Boolean get() = years != null || genre != null

    /** Arten, für die Spotify alle gewählten Filter kennt: Jahr bei Songs, Künstlern und Alben, Genre nur bei Songs und Künstlern. */
    val kinds: Set<SearchKind>
        get() = when {
            genre != null -> setOf(SearchKind.TRACKS, SearchKind.ARTISTS)
            years != null -> setOf(SearchKind.TRACKS, SearchKind.ARTISTS, SearchKind.ALBUMS)
            else -> SearchKind.entries.toSet()
        }
}

/** Gängige Genres; [spotifyName] geht an Spotify, angezeigt wird der Name in der App-Sprache. */
enum class MusicGenre(val spotifyName: String) {
    POP("pop"),
    ROCK("rock"),
    HIP_HOP("hip hop"),
    RAP("rap"),
    RNB("r&b"),
    SOUL("soul"),
    FUNK("funk"),
    DISCO("disco"),
    ELECTRONIC("electronic"),
    HOUSE("house"),
    TECHNO("techno"),
    TRANCE("trance"),
    DRUM_AND_BASS("drum and bass"),
    DUBSTEP("dubstep"),
    AMBIENT("ambient"),
    LO_FI("lo-fi"),
    INDIE("indie"),
    ALTERNATIVE("alternative"),
    PUNK("punk"),
    METAL("metal"),
    FOLK("folk"),
    COUNTRY("country"),
    SINGER_SONGWRITER("singer-songwriter"),
    BLUES("blues"),
    JAZZ("jazz"),
    CLASSICAL("classical"),
    SOUNDTRACK("soundtrack"),
    REGGAE("reggae"),
    REGGAETON("reggaeton"),
    LATIN("latin"),
    K_POP("k-pop"),
    AFROBEATS("afrobeats"),
    SCHLAGER("schlager"),
    CHILDREN("children's music"),
    ;

    companion object {
        fun of(spotifyName: String): MusicGenre? = entries.firstOrNull { it.spotifyName.equals(spotifyName, ignoreCase = true) }
    }
}

/** Genres, deren Name in der App-Sprache oder bei Spotify zur Eingabe passt; ohne Eingabe alle. */
fun findGenres(input: String, nameOf: (MusicGenre) -> String): List<MusicGenre> {
    val wanted = input.searchable()
    return MusicGenre.entries.filter { wanted in nameOf(it).searchable() || wanted in it.spotifyName.searchable() }
}

/** Das gemeinte Genre: bei genauem oder einzigem Treffer das aus der Liste, sonst die eigene Eingabe. */
fun resolveGenre(input: String, nameOf: (MusicGenre) -> String): String? {
    val wanted = input.searchable()
    if (wanted.isEmpty()) return null
    val found = findGenres(input, nameOf)
    val match = found.firstOrNull { nameOf(it).searchable() == wanted || it.spotifyName.searchable() == wanted } ?: found.singleOrNull()
    return match?.spotifyName ?: cleanGenre(input)
}

/** Nimmt einer eigenen Eingabe alles, was die Abfrage zerlegen würde, z. B. Anführungszeichen; `null`, wenn nichts übrig bleibt. */
fun cleanGenre(input: String): String? {
    val text = input.map { if (it.isISOControl() || it in GENRE_BREAKERS) ' ' else it }.joinToString("")
        .collapseSpaces()
        .takeWhole(MAX_GENRE_LENGTH)
        .trim()
    return MusicGenre.of(text)?.spotifyName ?: text.takeIf { it.any(Char::isLetterOrDigit) }
}

/** Länger darf eine Abfrage bei Spotify nicht sein. */
const val MAX_SEARCH_QUERY_LENGTH = 250

/**
 * Baut die Abfrage für Spotify aus Suchtext und Filtern; leer heißt, dass es nichts zu suchen gibt.
 * Gekürzt wird nur der Text, und ein einzelnes Anführungszeichen darin darf die Filter nicht verschlucken.
 */
fun buildSearchQuery(text: String, filters: SearchFilters = SearchFilters()): String {
    val fields = listOfNotNull(
        filters.years?.let { if (it.from == it.to) "year:${it.from}" else "year:${it.from}-${it.to}" },
        filters.genre?.let { "genre:\"$it\"" },
    ).joinToString(" ")
    var words = text
    // Selbst getippte Feldfilter würden dem gewählten widersprechen
    if (filters.years != null) words = words.replace(TYPED_YEAR, " ")
    if (filters.genre != null) words = words.replace(TYPED_GENRE, " ")
    val room = MAX_SEARCH_QUERY_LENGTH - if (fields.isEmpty()) 0 else fields.length + 1
    words = words.collapseSpaces().takeWhole(room).withPairedQuotes().collapseSpaces()
    return listOf(words, fields).filter { it.isNotEmpty() }.joinToString(" ")
}

private fun String.withPairedQuotes(): String {
    if (count { it == '"' } % 2 == 0) return this
    val single = lastIndexOf('"')
    return replaceRange(single, single + 1, " ")
}

private fun String.collapseSpaces(): String = replace(SPACES, " ").trim()

/** Wie `take`, zerschneidet aber kein Emoji. */
private fun String.takeWhole(length: Int): String =
    if (this.length > length && length > 0 && this[length - 1].isHighSurrogate()) take(length - 1) else take(length)

private fun String.searchable(): String =
    Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFD).filter(Char::isLetterOrDigit)

private const val MAX_GENRE_LENGTH = 40
private const val GENRE_BREAKERS = "\"“”„«»:*\\"
private val SPACES = Regex("""[\s\p{Cntrl}]+""")
private val TYPED_YEAR = Regex("""\byear:\S*""", RegexOption.IGNORE_CASE)
private val TYPED_GENRE = Regex("""\bgenre:(?:"[^"]*"?|\S*)""", RegexOption.IGNORE_CASE)
