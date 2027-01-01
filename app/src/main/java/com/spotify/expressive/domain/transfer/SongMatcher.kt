package com.spotify.expressive.domain.transfer

import com.spotify.expressive.domain.model.Track
import kotlin.math.abs

/** Wie gut ein Treffer zur Vorlage passt. */
enum class MatchQuality { SURE, UNSURE, NONE }

/** @param reading Deutung der Zeile, zu der der Treffer am besten passt. */
internal class RatedTrack(val track: Track, val reading: SongReading?, val quality: MatchQuality, val score: Double)

/**
 * Sortiert Suchtreffer danach, wie gut sie passen; bei Gleichstand zählt Spotifys Reihenfolge.
 *
 * @param isSameRecording Die Treffer stammen aus einer Suche nach der ISRC und sind damit genau diese Aufnahme.
 */
internal fun rankTracks(request: SongRequest, tracks: List<Track>, isSameRecording: Boolean = false): List<RatedTrack> {
    val readings = request.readings.map { it to WantedSong(it) }
    return tracks.distinctBy { it.uri }.map { track ->
        val found = FoundSong(track)
        val best = readings.map { (reading, wanted) -> rate(request, reading, wanted, found) }.maxByOrNull { it.quality.rank + it.score }
        when {
            best == null -> RatedTrack(track, null, if (isSameRecording) MatchQuality.SURE else MatchQuality.UNSURE, 0.5)
            // Eine falsch eingetragene ISRC fällt dadurch auf, dass gar nichts passt
            isSameRecording -> RatedTrack(track, best.reading, if (best.score >= 0.5) MatchQuality.SURE else MatchQuality.UNSURE, best.score)
            else -> best
        }
    }.sortedByDescending { it.quality.rank + it.score }
}

private val MatchQuality.rank: Int get() = MatchQuality.entries.size - ordinal

private class WantedSong(reading: SongReading) {
    val titles = titleVariants(reading.title)
    val artists = artistKeys(reading.artist).takeUnless { keys -> keys.all { it in UNKNOWN_ARTISTS } }
    val isKaraoke = mentionsKaraoke(reading.title) || mentionsKaraoke(reading.artist)
}

private class FoundSong(val track: Track) {
    val title = titleVariants(track.name).first()
    val artists = track.artists.flatMapTo(LinkedHashSet(), ::artistKeys) + title.guests

    /** Steht die Fassung nicht im Titel, verrät sie oft das Album, etwa „Live at Wembley“ oder „Karaoke Hits“. */
    val isLiveAlbum = LIVE_ALBUM.containsMatchIn(comparisonKey(track.albumName)) ||
        Version.LIVE in titleVariants(track.albumName).first().versions
    val isKaraoke = mentionsKaraoke(track.albumName) || track.artists.any(::mentionsKaraoke)
}

private fun rate(request: SongRequest, reading: SongReading, wanted: WantedSong, found: FoundSong): RatedTrack {
    val (wantedTitle, title) = wanted.titles.map { it to titleScore(it, found.title) }.maxBy { it.second }
    val artist = wanted.artists?.let { artistScore(it, found.artists) }

    val isSameAlbum = request.album.isNotEmpty() && compactKey(request.album) == compactKey(found.track.albumName)
    val hasSameTitle = wantedTitle.full == found.title.full
    val isOtherVersion = !hasSameTitle && wantedTitle.versions != found.title.versions ||
        !isSameAlbum && found.isLiveAlbum && Version.LIVE !in wantedTitle.versions && Version.LIVE !in found.title.versions ||
        !isSameAlbum && found.isKaraoke && !wanted.isKaraoke

    val difference = request.durationMs?.takeIf { found.track.durationMs > 0 }?.let { abs(it - found.track.durationMs) }
    val isSameLength = difference != null && difference <= SAME_LENGTH_MS
    val isOtherLength = difference != null && difference > OTHER_LENGTH_MS

    val score = title * 0.55 + (artist ?: 0.5) * 0.35 +
        (if (isSameAlbum) 0.05 else 0.0) + (if (isSameLength) 0.05 else 0.0) -
        (if (isOtherVersion) 0.25 else 0.0) - (if (isOtherLength) 0.1 else 0.0)
    val isSureArtist = if (artist == null) isSameAlbum && isSameLength else artist >= SURE_ARTIST
    val quality = when {
        title >= SURE_TITLE && isSureArtist && !isOtherVersion && !isOtherLength -> MatchQuality.SURE
        title >= 0.9 || title >= 0.6 && (artist ?: 1.0) >= 0.5 || title >= 0.45 && (artist ?: 0.0) >= SURE_ARTIST -> MatchQuality.UNSURE
        else -> MatchQuality.NONE
    }
    return RatedTrack(found.track, reading, quality, score)
}

// ---------------------------------------------------------------- Titel

/** Fassungen, die sich anders anhören und deshalb nicht ungefragt als richtig gelten. */
private enum class Version { LIVE, KARAOKE, REMIX, ACOUSTIC, INSTRUMENTAL, DEMO, TEMPO, OTHER }

/**
 * @param full Der ganze Titel ohne Gäste.
 * @param base Der Titel ohne Zusätze in Klammern oder hinter einem Strich.
 * @param extras Zusätze, die weder belanglos noch eine bekannte Fassung sind, etwa „(Right Now)“.
 */
private class TitleKey(val full: String, val base: String, val versions: Set<Version>, val extras: String, val guests: List<String>)

/** Meist nur eine. „Bohemian Rhapsody live“ kann auch die Live-Fassung von „Bohemian Rhapsody“ meinen. */
private fun titleVariants(title: String): List<TitleKey> {
    val guests = GUESTS.findAll(title).flatMap { artistKeys(it.groupValues[1].ifEmpty { it.groupValues[2] }) }.toList()
    val plain = title.replace(GUESTS, " ")
    val additions = BRACKETS.findAll(plain).map { it.groupValues[1] }.toMutableList()
    val parts = plain.replace(BRACKETS, " ").split(DASH)
    val main = parts.firstOrNull { comparisonKey(it).isNotEmpty() } ?: plain
    additions += parts.drop(parts.indexOf(main) + 1)

    val versions = HashSet<Version>()
    val extras = ArrayList<String>()
    additions.map { comparisonKey(it).replace(HARMLESS_VERSIONS, " ").trim() }.forEach { addition ->
        val found = versionsIn(addition)
        if (found.isNotEmpty()) versions += found else if (!isHarmless(addition)) extras += addition
    }
    // Ein Titel wie „???“ hat keine Vergleichsform
    val key = TitleKey(
        full = compactKey(plain).ifEmpty { plain.trim() },
        base = comparisonKey(main).ifEmpty { main.trim() },
        versions = versions,
        extras = extras.joinToString(" "),
        guests = guests,
    )
    val words = key.base.split(' ')
    val lastVersion = if (words.size > 1) versionsIn(words.last()) else emptySet()
    if (lastVersion.isEmpty()) return listOf(key)
    return listOf(key, TitleKey(key.full, words.dropLast(1).joinToString(" "), versions + lastVersion, key.extras, guests))
}

private fun versionsIn(addition: String): Set<Version> = VERSION_WORDS.filterValues { it.containsMatchIn(addition) }.keys

private fun isHarmless(addition: String) =
    addition.split(' ').all { word -> word in HARMLESS_WORDS || word.all(Char::isDigit) } || FROM_MOVIE.containsMatchIn(addition)

private fun titleScore(wanted: TitleKey, found: TitleKey): Double {
    val wantedBase = wanted.base.replace(" ", "")
    val foundBase = found.base.replace(" ", "")
    return when {
        wanted.full == found.full -> 1.0
        wantedBase == foundBase && wanted.extras == found.extras -> 1.0
        // Den Untertitel lassen viele weg. Steht er dagegen in der Vorlage, sollte er auch im Treffer stehen
        wantedBase == foundBase && wanted.extras.isEmpty() -> 0.93
        wantedBase == foundBase -> 0.85
        wanted.full == foundBase || wantedBase == found.full -> 0.93
        isTypo(wanted.base, found.base) -> 0.92
        else -> maxOf(
            similarity(wanted.base, found.base),
            similarity(wanted.full, found.full),
            if (containsWords(wanted.base, found.base) || containsWords(found.base, wanted.base)) 0.75 else 0.0,
        ).coerceAtMost(if (numbersIn(wanted.base) == numbersIn(found.base)) 0.88 else 0.7)
    }
}

/** Ein vertippter Buchstabe in einem längeren Wort. „Part I“ und „Part II“ sind dagegen zwei verschiedene Songs. */
private fun isTypo(a: String, b: String): Boolean {
    val wordsA = a.split(' ')
    val wordsB = b.split(' ')
    if (wordsA.size != wordsB.size) return false
    val different = wordsA.zip(wordsB).filter { (first, second) -> first != second }
    return different.size == 1 && different.all { (first, second) ->
        minOf(first.length, second.length) >= MIN_TYPO_WORD && (first + second).none(Char::isDigit) && editDistance(first, second) == 1
    }
}

private fun containsWords(text: String, part: String) = part.length >= 4 && " $text ".contains(" $part ")

private fun numbersIn(key: String) = key.split(' ').filter { word -> word.any(Char::isDigit) || word in ROMAN_NUMBERS }

// ---------------------------------------------------------------- Künstler

/** Vergleichsformen aller genannten Künstler; die erste ist die ganze Angabe, denn „Simon & Garfunkel“ ist ein Name. */
private fun artistKeys(names: String): List<String> =
    (listOf(names) + names.split(ARTIST_SEPARATOR)).map { artistKey(it) }.filter { it.isNotEmpty() }.distinct()

private fun artistKey(name: String) = comparisonKey(name).removePrefix("the ").replace(" ", "")

private fun artistScore(wanted: List<String>, found: Set<String>): Double = when {
    found.isEmpty() -> 0.0
    wanted.any { it in found } -> 1.0
    else -> wanted.maxOf { name -> found.maxOf { artistSimilarity(name, it) } }
}

private fun artistSimilarity(a: String, b: String): Double {
    val shorter = minOf(a.length, b.length)
    // „Jon Bon Jovi“ statt „Bon Jovi“
    val isPart = shorter >= 4 && (a.contains(b) || b.contains(a))
    return maxOf(similarity(a, b), if (isPart) 0.8 else 0.0)
}

private fun mentionsKaraoke(text: String) = VERSION_WORDS.getValue(Version.KARAOKE).containsMatchIn(comparisonKey(text))

// ---------------------------------------------------------------- Suchanfragen

internal fun isrcQuery(isrc: String) = "isrc:$isrc"

/** Gezielte Suche nach Titel und Künstler; `null`, wenn eins von beiden fehlt. */
internal fun fieldQuery(reading: SongReading): String? {
    val title = searchWords(reading.title, MAX_TITLE_QUERY)
    val artist = searchWords(reading.artist.split(MAIN_ARTIST_END).first(), MAX_ARTIST_QUERY)
    return if (title.isEmpty() || artist.isEmpty()) null else "track:\"$title\" artist:\"$artist\""
}

/** Suche, wie man sie von Hand eintippen würde. */
internal fun freeQuery(reading: SongReading): String =
    searchWords("${reading.artist} ${reading.title}", MAX_TITLE_QUERY + MAX_ARTIST_QUERY)

/**
 * Ohne Gäste, Jahreszahlen vom Remastern und Zeichen, die in der Suche etwas bedeuten. Klein geschrieben, denn „NOT“ und
 * „OR“ sind Befehle.
 */
private fun searchWords(text: String, maxLength: Int): String {
    val words = text.replace(GUESTS, " ").replace(REMASTER_NOTE, " ").replace(SEARCH_SYNTAX, " ").withoutInvisible().lowercase()
    if (words.length <= maxLength) return words
    return words.take(maxLength + 1).substringBeforeLast(' ', missingDelimiterValue = words.take(maxLength))
}

private const val SURE_TITLE = 0.92
private const val SURE_ARTIST = 0.85
private const val SAME_LENGTH_MS = 3_000L
private const val OTHER_LENGTH_MS = 10_000L
private const val MIN_TYPO_WORD = 5

/** Zusammen mit den Feldnamen bleibt jede Anfrage unter Spotifys Grenze von 250 Zeichen. */
private const val MAX_TITLE_QUERY = 120
private const val MAX_ARTIST_QUERY = 80

private val UNKNOWN_ARTISTS = setOf("variousartists", "verschiedeneinterpreten", "diverse", "unknownartist", "unknown", "va")
private val ROMAN_NUMBERS = setOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x")

private val GUESTS = Regex("""(?i)[(\[]\s*(?:feat\.?|ft\.?|featuring|with)\s+([^)\]]*)[)\]]|\s(?:feat\.|ft\.|feat|featuring)\s+([^()\[\]]*?)(?=\s+[\-–—]\s|\s*[(\[]|$)""")
private val BRACKETS = Regex("""[(\[]([^()\[\]]*)[)\]]""")
private val DASH = Regex("""\s+[\-–—]+\s+""")
private val ARTIST_SEPARATOR = Regex("""(?i)\s*[,;+&]\s*|\s+/\s+|\s+(?:feat\.?|ft\.?|featuring|and|und|et|with|mit|x|vs\.?)\s+""")
private val MAIN_ARTIST_END = Regex("""(?i)\s*[,;]\s*|\s+/\s+|\s+(?:feat\.?|ft\.?|featuring|x|vs\.?)\s+""")
private val REMASTER_NOTE = Regex("""(?i)[(\[]?\s*(?:[\-–—]\s+)?(?:\d{4}\s+)?(?:digital(?:ly)?\s+)?remaster(?:ed)?(?:\s+version)?(?:\s+\d{4})?\s*[)\]]?""")
private val SEARCH_SYNTAX = Regex("""["„“”«»:*()\[\]\{\}]|\s[\-–—]+\s""")

/** Auf die Vergleichsform angewendet, also klein und ohne Satzzeichen. */
private val VERSION_WORDS = mapOf(
    Version.LIVE to word("live|en vivo|ao vivo|dal vivo|en directo|en public|concert|unplugged|session|sessions|recorded at"),
    Version.KARAOKE to word("karaoke|tribute|cover|covers|covered|in the style of|originally performed|made famous|as made famous|sing along|singalong"),
    Version.REMIX to word("remix|remixed|mix|bootleg|mashup|rework|reworked|edit|dub|flip|vip"),
    Version.ACOUSTIC to word("acoustic|akustik|akustisch|acustico|acustica|acoustique|stripped|unplugged|piano|orchestral|orchestra|a cappella|acapella"),
    Version.INSTRUMENTAL to word("instrumental|instrumentale"),
    Version.DEMO to word("demo|rehearsal|outtake"),
    Version.TEMPO to word("sped|slowed|nightcore|speed up|8d|reverb"),
    Version.OTHER to word("version|versao|versione|rerecorded|re recorded|reprise|extended|alternate|alternative|commentary"),
)

/** Gewöhnliche Veröffentlichungen trotz „Version“, „Mix“ oder „Edit“. */
private val HARMLESS_VERSIONS = word(
    "(?:album|single|original|radio|remastered|remaster|stereo|mono|explicit|clean|lp|main|standard|full|digital)(?: \\d+)? (?:version|mix|edit)|" +
        "version (?:originale|original|album|single)|radio edit|deluxe version",
)
private val HARMLESS_WORDS = (
    "remaster remastered remasterd remasterizado remasterizada remasterise rimasterizzato neu gemastert digital digitally album single original " +
        "mono stereo explicit clean bonus track deluxe edition anniversary expanded official offizielles offizieller video audio music musik " +
        "musikvideo lyric lyrics hd hq 4k uhd visualizer clip officiel oficial ufficiale the in of"
    ).split(' ').toSet()
private val FROM_MOVIE = Regex("^(?:from|aus|theme from|music from|de la|du film|dal film|do filme) ")
private val LIVE_ALBUM = Regex("(?:^| )(?:live (?:at|in|from|on|aus|im|bei|auf|a|en|au|dal)|unplugged|in concert)(?: |$)")

private fun word(words: String) = Regex("(?:^| )(?:$words)(?: |$)")
