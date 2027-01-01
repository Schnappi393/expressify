package com.spotify.expressive.domain.transfer

import com.spotify.expressive.domain.link.SpotifyLinkType
import com.spotify.expressive.domain.link.findSpotifyLink

/**
 * Liest [text] als Tabelle mit Komma, Semikolon oder Tabulator; `null`, wenn es keine ist. Spalten erkennt sie am Namen,
 * ohne Kopfzeile am Inhalt.
 */
internal fun parseSongTable(text: String): SongList? {
    val declared = SEPARATOR_LINE.find(text)?.groupValues?.get(1)?.single()
    val separators = declared?.let(::listOf) ?: SEPARATORS
    val header = separators
        .mapNotNull { separator -> findHeader(parseCsv(text, separator, MAX_HEADER_LINES), separator) }
        .maxByOrNull { it.columns.size }
    if (header != null) {
        return songsFrom(parseCsv(text, header.separator).filter { it.line > header.line }, header.columns, isOrderKnown = true)
    }
    val separator = declared ?: separators.firstOrNull { looksLikeTable(text, it) } ?: return null
    val rows = parseCsv(text, separator).filterNot { declared != null && it.line == 1 }
    return songsFrom(rows, guessColumns(rows), isOrderKnown = false)
}

private class TableHeader(val line: Int, val separator: Char, val columns: Map<SongColumn, List<Int>>)

/** Manche Programme schreiben erst noch eine Überschrift über die Kopfzeile. */
private fun findHeader(rows: List<CsvRow>, separator: Char): TableHeader? = rows.firstNotNullOfOrNull { row ->
    val keys = row.cells.map(::headerKey)
    val columns = SongColumn.entries.associateWith { it.findIn(keys) }.filterValues { it.isNotEmpty() }
    // Ein Song kann „Musica“ heißen: Ein einzelner Treffer genügt nur neben einer anderen üblichen Spalte
    val isHeader = when {
        keys.any { it in SongColumn.LINK.names } -> true
        SongColumn.TITLE in columns || SongColumn.ISRC in columns -> columns.size > 1 || keys.any { it in OTHER_COLUMNS }
        else -> false
    }
    if (isHeader) TableHeader(row.line, separator, columns) else null
}

private fun songsFrom(rows: List<CsvRow>, columns: Map<SongColumn, List<Int>>, isOrderKnown: Boolean): SongList {
    val songs = ArrayList<SongRequest>()
    val unreadable = ArrayList<UnreadableLine>()
    rows.forEach { row ->
        val song = songFrom(row, columns, isOrderKnown)
        if (song != null) songs += song else unreadable += UnreadableLine(row.line, shownText(row.cells.joinToString(" ")))
    }
    return SongList(songs, unreadable)
}

private fun songFrom(row: CsvRow, columns: Map<SongColumn, List<Int>>, isOrderKnown: Boolean): SongRequest? {
    fun values(column: SongColumn) = columns[column].orEmpty()
        .mapNotNull { row.cells.getOrNull(it)?.withFormulaRestored()?.withoutInvisible()?.ifEmpty { null } }

    val title = values(SongColumn.TITLE).firstOrNull().orEmpty().take(MAX_SONG_LENGTH)
    // Exportify schreibt Kommas in Künstlernamen als „\,“
    val artist = values(SongColumn.ARTIST).joinToString(", ").replace("\\,", ",").take(MAX_SONG_LENGTH)
    val uri = values(SongColumn.LINK).firstNotNullOfOrNull(::songUriIn)
    val isrc = values(SongColumn.ISRC).firstNotNullOfOrNull(::isrcIn)
    if (title.isEmpty() && uri == null && isrc == null) return null
    return SongRequest(
        line = row.line,
        text = shownText(listOf(artist, title).filter { it.isNotEmpty() }.joinToString(" - ").ifEmpty { uri ?: isrc.orEmpty() }),
        readings = when {
            title.isEmpty() -> emptyList()
            artist.isEmpty() -> readingsOf(title) + SongReading(title, "")
            isOrderKnown -> listOf(SongReading(title, artist))
            else -> listOf(SongReading(title, artist), SongReading(artist, title))
        },
        album = values(SongColumn.ALBUM).firstOrNull().orEmpty(),
        durationMs = values(SongColumn.DURATION).firstNotNullOfOrNull(::durationFrom),
        isrc = isrc,
        uri = uri,
    )
}

/**
 * In einer Tabelle hat fast jede Zeile gleich viele Spalten. Kommas kommen auch in gewöhnlichen Listen vor, etwa
 * zwischen zwei Künstlern; steht in den meisten Zeilen ein Gedankenstrich, ist es keine Tabelle.
 */
private fun looksLikeTable(text: String, separator: Char): Boolean {
    val rows = parseCsv(text, separator, SAMPLE_ROWS)
    val usualWidth = rows.groupingBy { it.cells.size }.eachCount().maxByOrNull { it.value } ?: return false
    if (usualWidth.key < 2 || usualWidth.value < rows.size * 0.8) return false
    // Mehrere Links hintereinander sind eine Aufzählung
    if (rows.any { row -> row.cells.count { songUriIn(it) != null } > 1 }) return false
    if (separator != ',') return true
    return rows.count { readingsOf(shownText(it.cells.joinToString(","))).isNotEmpty() } < rows.size * 0.5
}

/** Spalten ohne Kopfzeile: Adressen, ISRC und Längen verrät ihr Aufbau, die ersten beiden Textspalten sind Titel und Künstler. */
private fun guessColumns(rows: List<CsvRow>): Map<SongColumn, List<Int>> {
    val sample = rows.take(SAMPLE_ROWS)
    val texts = ArrayList<Int>()
    val columns = HashMap<SongColumn, List<Int>>()
    for (index in 0 until (sample.maxOfOrNull { it.cells.size } ?: 0)) {
        val values = sample.mapNotNull { it.cells.getOrNull(index)?.withoutInvisible()?.ifEmpty { null } }
        fun mostly(matches: (String) -> Boolean) = values.isNotEmpty() && values.count(matches) >= values.size * 0.6
        when {
            mostly { songUriIn(it) != null } -> columns.putIfAbsent(SongColumn.LINK, listOf(index))
            mostly { isrcIn(it) != null } -> columns.putIfAbsent(SongColumn.ISRC, listOf(index))
            mostly { it.matches(CLOCK_TIME) } -> columns.putIfAbsent(SongColumn.DURATION, listOf(index))
            mostly { value -> value.any(Char::isLetter) && "://" !in value } -> texts += index
        }
    }
    // Ein Künstler kommt in einer Liste öfter vor als ein Titel
    fun variety(index: Int) = sample.mapNotNullTo(HashSet()) { row -> row.cells.getOrNull(index)?.let(::comparisonKey) }.size
    val isArtistFirst = texts.size > 1 && variety(texts[0]) < variety(texts[1])
    listOf(SongColumn.TITLE, SongColumn.ARTIST).let { if (isArtistFirst) it.reversed() else it }.plus(SongColumn.ALBUM)
        .zip(texts).forEach { (column, index) -> columns[column] = listOf(index) }
    return columns
}

/** Adresse eines Songs oder einer Folge, auch wenn nur die ID dasteht. */
internal fun songUriIn(text: String): String? {
    if (text.length > MAX_ADDRESS_LENGTH) return null
    val link = findSpotifyLink(text)
    return when {
        link?.type == SpotifyLinkType.TRACK -> "spotify:track:${link.id}"
        link?.type == SpotifyLinkType.EPISODE -> "spotify:episode:${link.id}"
        text.matches(SPOTIFY_ID) -> "spotify:track:$text"
        else -> null
    }
}

private fun isrcIn(text: String): String? = text.filterNot { it == '-' || it == ' ' }.uppercase().takeIf { it.matches(ISRC) }

/** Versteht „3:45“, „1:02:03“, „157s“, Sekunden und Millisekunden. */
internal fun durationFrom(text: String): Long? {
    CLOCK_TIME.matchEntire(text)?.let { time ->
        val (hours, minutes, seconds) = time.destructured
        return ((hours.toLongOrNull() ?: 0L) * 3_600L + minutes.toLong() * 60L + seconds.toLong()) * 1_000L
    }
    val (digits, unit) = PLAIN_LENGTH.matchEntire(text)?.destructured ?: return null
    val number = digits.toLongOrNull() ?: return null
    return when {
        unit.equals("ms", ignoreCase = true) || unit.isEmpty() && number >= SHORTEST_IN_MS -> number
        unit.isNotEmpty() || number >= SHORTEST_IN_SECONDS -> number * 1_000L
        else -> null
    }.takeIf { it in 1L..LONGEST_MS }
}

/** Bedeutung einer Spalte. [vagueNames] zählen nur, wenn es keine Spalte mit eindeutigem Namen gibt. */
private enum class SongColumn(names: String, vagueNames: String = "") {
    TITLE(
        names = "track name|track title|title|song|song name|song title|recording|" +
            "Titel|Titelname|Track-Titel|Lied|Liedname|Liedtitel|Songtitel|Songname|Musiktitel|Name des Titels|Name des Songs|" +
            "titre|nom du titre|titre de la chanson|titre du morceau|nom de la chanson|nom du morceau|nom de la piste|chanson|morceau|" +
            "título|canción|nombre de la canción|título de la canción|nombre de la pista|nombre del tema|tema|" +
            "música|nome da música|título da música|nome da faixa|título da faixa|canção|nome da canção|" +
            "titolo|brano|nome del brano|titolo del brano|nome brano|titolo brano|canzone|nome della canzone|titolo della canzone|" +
            "nome della traccia|nome traccia|titolo della traccia",
        vagueNames = "name|track|Stück|nom|piste|nombre|pista|nome|faixa|traccia",
    ),
    ARTIST(
        names = "artist|artists|artist name|artist names|track artist|track artists|song artist|performer|singer|band|" +
            "Künstler|Künstlername|Künstlernamen|Künstler:in|Künstler:innen|Künstlerinnen|Interpret|Interpreten|Interpret:in|Interpret:innen|" +
            "Name des Künstlers|Name des Interpreten|" +
            "artiste|artistes|nom de l'artiste|nom des artistes|interprète|interprètes|" +
            "artista|artistas|nombre del artista|nombre de los artistas|nombre de artista|intérprete|intérpretes|cantante|" +
            "nome do artista|nome dos artistas|cantor|" +
            "artisti|nome dell'artista|nome degli artisti|nome artista|interprete|interpreti",
    ),
    ALBUM(
        names = "album|album name|album title|release title|" +
            "Albumname|Albumtitel|Name des Albums|" +
            "nom de l'album|titre de l'album|nombre del álbum|título del álbum|nome do álbum|título do álbum|" +
            "nome dell'album|titolo dell'album|nome album|titolo album",
    ),
    DURATION(
        names = "duration|track duration|song duration|length|track length|song length|time|total time|" +
            "Dauer|Track-Dauer|Titeldauer|Länge|Spieldauer|Spielzeit|Laufzeit|" +
            "durée|durée du titre|durée de la chanson|duración|duración de la canción|duração|duração da faixa|duração da música|" +
            "durata|durata della traccia|durata del brano",
    ),
    ISRC(names = "isrc|isrc code|isrc number|track isrc|isrc-nummer|code isrc|código isrc|codice isrc"),
    LINK(
        names = "track uri|spotify uri|spotify track uri|song uri|spotify id|spotify track id|spotify url|spotify link|spotify track url|" +
            "Titel-URI|uri du titre|uri de la canción|uri da faixa|uri della traccia",
        vagueNames = "uri|url|link|id|track id|trackid|track url|track link|song url|song link|lien|enlace|spotify",
    ),
    ;

    val names: Set<String> = names.split('|').mapTo(HashSet(), ::headerKey)
    private val vagueNames: Set<String> = vagueNames.split('|').filter { it.isNotEmpty() }.mapTo(HashSet(), ::headerKey)

    /** Mehrere Treffer gibt es bei Adressen und bei „Artist Name 1“, „Artist Name 2“. */
    fun findIn(keys: List<String>): List<Int> {
        val clear = keys.indices.filter { keys[it] in names }
        val numbered = if (this == ARTIST) keys.indices.filter { keys[it].trimEnd { char -> char.isDigit() || char == ' ' } in names } else clear
        val vague = keys.indices.filter { keys[it] in vagueNames }
        return if (this == LINK) clear + vague else numbered.ifEmpty { vague }
    }
}

/** „Künstlername(n)“ und „Artist Name(s)“ ohne die Mehrzahl, „Duration (ms)“ ohne die Einheit. */
private fun headerKey(name: String): String =
    if (name.length > MAX_HEADER_LENGTH) "" else comparisonKey(name.replace(PLURAL_ENDING, "").replace(UNIT, ""))

private val SEPARATORS = listOf('\t', ';', ',')
private val SEPARATOR_LINE = Regex("""\A(?i:sep)=([;,\t|])[;,\t|]*(?:\r\n?|\n)""")
private val PLURAL_ENDING = Regex("""(?i)\((?:s|n|e|en|es|i)\)""")
private val UNIT = Regex("""(?i)[\s(\[]+(?:in\s+)?(?:ms|milliseconds|millisekunden|sec|seconds|sekunden|min|minutes|minuten)[)\]]*\s*$""")

/** Spalten, die für die Suche nichts bringen, aber eine Kopfzeile verraten. */
private val OTHER_COLUMNS = (
    "nr|no|number|nummer|numero|position|pos|index|rank|platz|year|jahr|año|année|ano|anno|date|datum|genre|playlist|playlist name|" +
        "type|added at|plays|popularity|bpm|label"
    ).split('|').mapTo(HashSet(), ::headerKey)

private val SPOTIFY_ID = Regex("[0-9A-Za-z]{22}")
private val ISRC = Regex("[A-Z]{2}[A-Z0-9]{3}[0-9]{7}")
private val CLOCK_TIME = Regex("""(?:(\d{1,2}):)?(\d{1,3}):(\d{2})(?:[.,]\d+)?""")
private val PLAIN_LENGTH = Regex("""(\d{1,9})(?:[.,]\d+)?\s*(?i:(ms|s|sec|secs|sek|seconds)\.?)?""")
private const val MAX_HEADER_LINES = 10
private const val MAX_HEADER_LENGTH = 60
private const val MAX_ADDRESS_LENGTH = 500
private const val SAMPLE_ROWS = 200

/** Kürzer als zehn Sekunden ist kein Song, länger als 10.000 Sekunden auch kaum einer. */
private const val SHORTEST_IN_MS = 10_000L
private const val SHORTEST_IN_SECONDS = 20L
private const val LONGEST_MS = 24L * 3_600_000L
