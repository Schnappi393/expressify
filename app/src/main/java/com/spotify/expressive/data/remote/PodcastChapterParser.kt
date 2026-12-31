package com.spotify.expressive.data.remote

import androidx.core.text.HtmlCompat
import com.spotify.expressive.domain.model.PodcastChapter

/**
 * Leichtgewichtiger Regex-Parser für Podcast-Kapitelmarken aus Folgenbeschreibungen und Shownotes.
 * Erkennt Zeitstempel in den Formaten `00:00`, `12:34`, `01:05:20`, `[12:34] Name` etc.
 */
object PodcastChapterParser {

    private val TIMESTAMP_REGEX = Regex("""(?<![\d:])(?:(\d{1,2}):)?(\d{1,2}):(\d{2})(?![\d:])""")
    private val TITLE_TRIM = charArrayOf(' ', '\t', '\u00A0', '-', '–', '—', ':', '•', '·', '|', '/', ',', ';', '[', ']', '(')

    fun parseChapters(rawTextOrHtml: String?): List<PodcastChapter> {
        if (rawTextOrHtml.isNullOrBlank()) return emptyList()
        val plainText = runCatching {
            HtmlCompat.fromHtml(rawTextOrHtml, HtmlCompat.FROM_HTML_MODE_COMPACT).toString()
        }.getOrDefault(rawTextOrHtml)
        return parsePlainText(plainText)
    }

    internal fun parsePlainText(plainText: String): List<PodcastChapter> =
        plainText.lines()
            .flatMap(::parseLine)
            .distinctBy { it.startMs }
            .sortedBy { it.startMs }

    /**
     * Viele Shownotes schreiben alle Marken in eine Zeile (`00:00 Intro 02:15 Thema`). Aufgeteilt wird nur,
     * wenn die Zeiten ansteigen – sonst wäre eine Uhrzeit im Titel fälschlich ein eigenes Kapitel.
     */
    private fun parseLine(line: String): List<PodcastChapter> {
        val stamps = TIMESTAMP_REGEX.findAll(line).map { it to startMsOf(it) }.toList()
        if (stamps.isEmpty()) return emptyList()
        val ascending = stamps.zipWithNext().all { (a, b) -> a.second < b.second }
        val used = if (ascending) stamps else stamps.take(1)

        val chapters = mutableListOf<PodcastChapter>()
        var rangeStartMs: Long? = null
        used.forEachIndexed { index, (match, startMs) ->
            val end = used.getOrNull(index + 1)?.first?.range?.first ?: line.length
            val title = cleanTitle(line.substring(match.range.last + 1, end))
            if (title.isBlank()) {
                // Zeitspanne wie `00:00 - 05:00 Intro`: Der Titel gehört zum Beginn der Spanne
                if (rangeStartMs == null) rangeStartMs = startMs
            } else {
                chapters.add(PodcastChapter(title = title, startMs = rangeStartMs ?: startMs))
                rangeStartMs = null
            }
        }
        return chapters
    }

    private fun startMsOf(match: MatchResult): Long {
        val (hours, minutes, seconds) = match.destructured
        return ((hours.toLongOrNull() ?: 0L) * 3600L + minutes.toLong() * 60L + seconds.toLong()) * 1000L
    }

    private fun cleanTitle(raw: String): String {
        val title = raw.trimStart(')').trim(*TITLE_TRIM)
        // Schließende Klammer nur entfernen, wenn sie zur Zeitmarke und nicht zum Titel gehört
        return if (title.endsWith(')') && '(' !in title) title.trimEnd(')', ' ') else title
    }
}
