package com.spotify.expressive.domain.transfer

import com.spotify.expressive.domain.link.findSpotifyLink
import kotlin.math.abs

/** Liest einfachen Text mit einem Song je Zeile, etwa „Künstler - Titel“, „Titel von Künstler“ oder Spotify-Links. */
internal fun parseSongLines(text: String): SongList {
    val lines = text.lineSequence()
        .mapIndexed { index, line -> TextLine(index + 1, line.withoutInvisible()) }
        .filter { line -> line.text.any(Char::isLetterOrDigit) }
        .toList()
    val numbering = Numbering(lines.map { leadingNumberOf(it.text) })
    val candidates = lines.mapIndexedNotNull { index, line -> candidateFrom(line, numbering.numberOf(index)) }

    // Ohne Trennzeichen kann eine Zeile ein Songtitel oder eine Zwischenzeile sein. Den Ausschlag geben die übrigen Zeilen
    val hasUsualFormat = candidates.count { it.links.isNotEmpty() || it.readings.isNotEmpty() } >= candidates.size * 0.5

    val songs = ArrayList<SongRequest>()
    val unreadable = ArrayList<UnreadableLine>()
    candidates.forEach { line ->
        when {
            line.links.isNotEmpty() -> line.links.mapTo(songs) { line.song(uri = it) }
            !line.isReadable -> unreadable += line.unreadable()
            line.readings.isNotEmpty() || line.isNumbered -> songs += line.song()
            hasUsualFormat || numbering.isList -> unreadable += line.unreadable()
            else -> songs += line.song()
        }
    }
    return SongList(songs, unreadable)
}

private class TextLine(val line: Int, val text: String)

private class LineCandidate(
    val source: TextLine,
    val content: String,
    val links: List<String>,
    val isReadable: Boolean,
    val isNumbered: Boolean,
    val durationMs: Long?,
) {
    val readings: List<SongReading> = readingsOf(content)

    fun song(uri: String? = null) = SongRequest(
        line = source.line,
        text = shownText(content.ifEmpty { source.text }),
        readings = readings.ifEmpty { if (content.isEmpty()) emptyList() else listOf(SongReading(content, "")) },
        durationMs = durationMs,
        uri = uri,
    )

    fun unreadable() = UnreadableLine(source.line, shownText(source.text))
}

/** `null` bei eindeutigen Überschriften. */
private fun candidateFrom(line: TextLine, number: LeadingNumber?): LineCandidate? {
    val addresses = ADDRESS.findAll(line.text).map { it.value }.toList()
    val links = addresses.mapNotNull(::songUriIn).distinct()
    var content = (number?.rest ?: line.text).replace(ADDRESS, " ").withoutInvisible().replace(BULLET, "")
    // Ganze Absätze sind kein Song. Auf Adressen darin lohnt sich der Blick trotzdem
    if (content.length > MAX_SONG_LENGTH) {
        return LineCandidate(line, content = "", links = links, isReadable = false, isNumbered = false, durationMs = null)
    }
    if (number == null && addresses.isEmpty() && HEADING.matches(line.text) && readingsOf(content).isEmpty()) return null

    LEADING_TIME.matchAt(content, 0)?.let { time ->
        val rest = content.substring(time.range.last + 1)
        if (readingsOf(rest).isNotEmpty()) content = rest
    }
    var durationMs: Long? = null
    TRAILING_TIME.find(content)?.let { time ->
        // „JAY-Z - 4:44“ ist ein Titel, keine Länge
        val rest = content.substring(0, time.range.first)
        if (readingsOf(rest).isNotEmpty() || rest.isNotBlank() && readingsOf(content).isEmpty()) {
            content = rest
            durationMs = durationFrom(time.groupValues[1])
        }
    }
    content = content.trim(' ', ',', ';', '|')
    val leadsElsewhere = addresses.any { songUriIn(it) == null && findSpotifyLink(it) != null }
    return LineCandidate(
        source = line,
        content = content,
        links = links,
        // Eine Adresse, die zu keinem Song führt, zählt nur neben „Künstler - Titel“ nicht
        isReadable = !leadsElsewhere && (addresses.isEmpty() || readingsOf(content).isNotEmpty()),
        isNumbered = number != null,
        durationMs = durationMs,
    )
}

/**
 * Mögliche Aufteilungen in Titel und Künstler, die wahrscheinlichste zuerst. Leer, wenn nichts die beiden trennt.
 * „Künstler - Titel“ steht vorn, weil es die gebräuchlichste Schreibweise ist.
 */
internal fun readingsOf(text: String): List<SongReading> {
    val parts = text.split(SPACED_DASH).map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.size > 1) return dashReadings(parts)
    NARROW_DASHES.forEach { dash ->
        val narrow = text.split(dash).map { it.trim() }
        // „Hits 1990–1999“ oder „Hin- und Rückweg“: Der ganze Text bleibt als Titel möglich
        if (narrow.size == 2 && narrow.all { it.any(Char::isLetter) }) return dashReadings(narrow) + SongReading(text.trim(), "")
    }
    // Der Künstler steht hinter dem letzten „von“, außer er heißt selbst so: „Boléro von Herbert von Karajan“
    val splits = BY.findAll(text).toList().let { listOfNotNull(it.lastOrNull(), it.firstOrNull()) }.map { by ->
        SongReading(title = text.substring(0, by.range.first).trim(), artist = text.substring(by.range.last + 1).trim())
    }.filter { it.title.isNotEmpty() && it.artist.isNotEmpty() }.distinct()
    // „Stand by Me“ ist ganz ohne Künstler gemeint
    return if (splits.isEmpty()) emptyList() else splits + SongReading(text.trim(), "")
}

private fun dashReadings(parts: List<String>): List<SongReading> {
    val afterFirst = parts.drop(1).joinToString(" - ")
    val beforeLast = parts.dropLast(1).joinToString(" - ")
    return listOf(
        SongReading(title = afterFirst, artist = parts.first()),
        SongReading(title = beforeLast, artist = parts.last()),
        SongReading(title = parts.last(), artist = beforeLast),
        SongReading(title = parts.first(), artist = afterFirst),
    ).distinct()
}

private class LeadingNumber(val value: Int, val hasMark: Boolean, val rest: String)

private fun leadingNumberOf(text: String): LeadingNumber? {
    val marked = MARKED_NUMBER.matchAt(text, 0)
    val match = marked ?: PLAIN_NUMBER.matchAt(text, 0) ?: return null
    val value = match.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.toIntOrNull() ?: return null
    val rest = text.substring(match.range.last + 1)
    return if (rest.any(Char::isLetterOrDigit)) LeadingNumber(value, marked != null, rest) else null
}

/** Trennt „1. Queen - …“ von „99 Luftballons“: Ohne Punkt oder Klammer müssen die Nummern durch die Liste laufen. */
private class Numbering(private val numbers: List<LeadingNumber?>) {
    private val running = numbers.indices.filter(::isRunning)
    private val isPlainList = isList(hasMark = false)
    private val isMarkedList = isList(hasMark = true)
    private val isOnlyNumber = numbers.count { it != null } == 1
    val isList = isPlainList || isMarkedList

    fun numberOf(index: Int): LeadingNumber? = numbers[index]?.takeIf { number ->
        when {
            !number.hasMark -> isPlainList && isRunning(index)
            else -> isMarkedList || isRunning(index) || isOnlyNumber && (number.value == 1 || numbers.size == 1)
        }
    }

    private fun isList(hasMark: Boolean): Boolean {
        val count = running.count { numbers[it]?.hasMark == hasMark }
        return count >= MIN_NUMBERED_LINES && count >= numbers.size * 0.6
    }

    /** Kleine Lücken sind erlaubt, falls jemand Zeilen gelöscht hat. */
    private fun isRunning(index: Int): Boolean {
        val number = numbers[index] ?: return false
        val before = (index - 1 downTo 0).firstNotNullOfOrNull { numbers[it] }
        val after = (index + 1..numbers.lastIndex).firstNotNullOfOrNull { numbers[it] }
        return listOfNotNull(before, after).any { abs(it.value - number.value) in 1..3 }
    }
}

/** Einzeilig und gekürzt, damit eine lange Zelle die Liste nicht sprengt. */
internal fun shownText(text: String): String {
    val line = text.withoutInvisible()
    return if (line.length <= MAX_SHOWN_LENGTH) line else line.take(MAX_SHOWN_LENGTH).trimEnd { it.isHighSurrogate() } + "…"
}

internal fun String.withoutInvisible(): String = replace(INVISIBLE, "").replace(WHITESPACE, " ").trim()

private const val MIN_NUMBERED_LINES = 3
internal const val MAX_SONG_LENGTH = 300
private const val MAX_SHOWN_LENGTH = 200

private val INVISIBLE = Regex("[\\u200B\\u200E\\u200F\\u202A-\\u202E\\u2060\\u2066-\\u2069\\uFEFF\\u00AD]")
private val WHITESPACE = Regex("""[\s\p{Z}]+""")
private val ADDRESS = Regex("""(?i)(?:https?://|www\.|open\.spotify\.com/|spotify\.link/|spoti\.fi/|spotify:[a-z]+:)[^\s<>",;]+""")

/** Bindestrich, Halbgeviert- oder Geviertstrich mit Abstand; auch doppelt getippt. */
private val SPACED_DASH = Regex("""\s+(?:-{1,3}|[‐‑‒–—―−])\s+""")

/** Ohne Abstand nur, wenn es eindeutig ist: „Queen–Bohemian Rhapsody“, „Queen- Bohemian Rhapsody“, aber nicht „JAY-Z“. */
private val NARROW_DASHES = listOf(Regex("[–—―]"), Regex("""-\s+"""), Regex("""\s+-"""))
private val BY = Regex("""(?i)\s(?:by|von)\s""")
private val BULLET = Regex("""^(?:[\-–—•*·▪▫◦‣►▶♪♫♬✓✔➤→>]+\s+)?(?:\[[ xX]?\]\s+)?""")
private val MARKED_NUMBER = Regex("""(?:\((\d{1,4})\)|\[(\d{1,4})\]|(\d{1,4})\s?[.):]{1,2}(?!\d))\s*""")
private val PLAIN_NUMBER = Regex("""#?\s?(\d{1,4})\s+(?:[\-–—]\s+)?""")
private val LEADING_TIME = Regex("""[(\[]?(?:\d{1,2}:)?\d{1,2}:\d{2}[)\]]?\s+(?:[\-–—]\s+)?""")
private val TRAILING_TIME = Regex("""\s*[\-–—]?\s*[(\[]?((?:\d{1,2}:)?\d{1,2}:\d{2})[)\]]?$""")

/** „# Sommer“, „Seite A:“, „[Seite A]“ oder „=== Seite A ===“. */
private val HEADING = Regex("""#{1,6}\s+.*|.*:|\[.*\]|[=*~_\-]{2}.*[=*~_\-]{2}""")
