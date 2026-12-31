package com.spotify.expressive.data.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class PodcastChapterParserTest {

    private fun parse(text: String) = PodcastChapterParser.parsePlainText(text).map { it.startMs / 1000L to it.title }

    @Test
    fun oneChapterPerLine() {
        assertEquals(
            listOf(0L to "Intro", 754L to "Interview (Teil 1)", 3920L to "Fazit"),
            parse("00:00 Intro\n[12:34] - Interview (Teil 1)\n(1:05:20) Fazit\nOhne Zeit"),
        )
    }

    @Test
    fun severalChaptersInOneLine() {
        assertEquals(
            listOf(0L to "Intro", 135L to "Das Thema", 3920L to "Fazit"),
            parse("Kapitel: 00:00 Intro • 02:15 Das Thema | [1:05:20] Fazit"),
        )
        assertEquals(listOf(0L to "Intro", 135L to "Thema"), parse("(00:00) Intro (02:15) Thema"))
    }

    @Test
    fun timeRangeUsesItsStart() {
        assertEquals(listOf(0L to "Intro", 300L to "Thema"), parse("00:00 - 05:00 Intro\n05:00 – 10:00 Thema"))
    }

    @Test
    fun clockTimeInTitleStaysInTitle() {
        assertEquals(listOf(754L to "Warum um 10:30 alles stoppt"), parse("12:34 Warum um 10:30 alles stoppt"))
    }

    @Test
    fun textWithoutTimestampsHasNoChapters() {
        assertEquals(emptyList<Pair<Long, String>>(), parse("Seitenverhältnis 16:9 und\nmehr Text"))
    }
}
