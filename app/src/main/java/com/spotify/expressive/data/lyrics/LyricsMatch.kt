package com.spotify.expressive.data.lyrics

import java.text.Normalizer

/**
 * Prüft Suchtreffer der Fallback-Anbieter. Deren Suche liefert fast immer irgendetwas zurück; ohne diesen
 * Vergleich erschiene der Text eines fremden Songs, nur weil er ähnlich lang ist.
 */
internal object LyricsMatch {

    private val BRACKETS = Regex("""\([^)]*\)|\[[^]]*]|（[^）]*）|【[^】]*】""")
    private val VERSION_SUFFIX = Regex("""\s+[-–—]\s+.*$""")
    private val FEATURING = Regex("""\s(?:feat\.?|ft\.?|featuring)\s.*$""", RegexOption.IGNORE_CASE)
    private val DIACRITICS = Regex("""\p{Mn}+""")
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val ARTIST_SEPARATORS = Regex("""\s*(?:,|&|/|、|;|\sx\s|\sfeat\.?\s|\sft\.?\s)\s*""", RegexOption.IGNORE_CASE)

    /** Hinweise der Anbieter „reine Musik, viel Vergnügen“ – kein Songtext. */
    private val INSTRUMENTAL_NOTES = listOf("纯音乐", "純音樂", "没有填词", "沒有填詞")

    /** Hinweise „noch kein Text vorhanden“. */
    private val MISSING_NOTES = listOf("暂无歌词", "暫無歌詞")

    fun matches(wantedTitle: String, wantedArtist: String, title: String, artists: List<String>): Boolean {
        val wanted = titleKey(wantedTitle)
        if (wanted.isEmpty() || titleKey(title) != wanted) return false
        if (wantedArtist.isBlank()) return true
        val wantedNames = artistKeys(listOf(wantedArtist))
        val names = artistKeys(artists)
        return names.any { name -> wantedNames.any { it == name || containsName(it, name) || containsName(name, it) } }
    }

    fun isInstrumentalNote(lines: List<String>): Boolean = containsNote(lines, INSTRUMENTAL_NOTES)

    fun isMissingNote(lines: List<String>): Boolean = containsNote(lines, MISSING_NOTES)

    /** Solche Hinweise bestehen aus ein bis zwei Zeilen; in längeren Texten wäre es eine normale Liedzeile. */
    private fun containsNote(lines: List<String>, notes: List<String>): Boolean {
        val texts = lines.filter { it.isNotBlank() }
        return texts.size <= 2 && texts.any { line -> notes.any { it in line } }
    }

    private fun titleKey(raw: String): String {
        val plain = raw.replace(BRACKETS, " ").replace(VERSION_SUFFIX, "").replace(FEATURING, "")
        return key(plain).ifEmpty { key(raw) }
    }

    private fun artistKeys(raw: List<String>): Set<String> =
        raw.flatMap { it.split(ARTIST_SEPARATORS) + it }.map(::key).filterTo(HashSet()) { it.isNotEmpty() }

    /** Ganze Wörter vergleichen, damit „Sia“ nicht zu „Asia“ passt. */
    private fun containsName(longer: String, shorter: String): Boolean = " $longer ".contains(" $shorter ")

    private fun key(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFKD)
            .replace(DIACRITICS, "")
            .lowercase()
            .replace("'", "")
            .replace("’", "")
            .replace(NON_WORD, " ")
            .trim()
}
