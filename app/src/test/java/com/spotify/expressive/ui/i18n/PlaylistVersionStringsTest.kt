package com.spotify.expressive.ui.i18n

import com.spotify.expressive.domain.model.PlaylistVersionComparison
import com.spotify.expressive.domain.model.PlaylistVersionComparison.Kind
import com.spotify.expressive.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class PlaylistVersionStringsTest {

    private val german = PlaylistVersionStrings.forResolved(ResolvedLanguage.DE)
    private val english = PlaylistVersionStrings.forResolved(ResolvedLanguage.EN)
    private val newYear = LocalDateTime.of(2027, 1, 1, 18, 5).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun different(missing: Int, new: Int) = PlaylistVersionComparison(
        kind = Kind.OTHER_SONGS,
        missing = List(missing) { Track("$it", "spotify:track:$it", "Song", emptyList(), "", null, null, 0L) },
        newCount = new,
    )

    private fun PlaylistVersionStrings.copyName(name: String, year: Int = 2027) =
        copyName(name, newYear, today = LocalDate.of(year, 2, 1), zone = ZoneOffset.UTC)

    @Test
    fun theDifferenceNamesOnlyWhatChanged() {
        assertEquals("3 Songs fehlen heute, 5 sind neu", german.difference(different(missing = 3, new = 5)))
        assertEquals("1 Song fehlt heute, 1 ist neu", german.difference(different(missing = 1, new = 1)))
        assertEquals("2 Songs fehlen heute", german.difference(different(missing = 2, new = 0)))
        assertEquals("1 Song ist heute neu", german.difference(different(missing = 0, new = 1)))
        assertEquals("Nur andere Reihenfolge", german.difference(PlaylistVersionComparison(Kind.OTHER_ORDER)))
        assertEquals("Aktueller Stand", german.difference(PlaylistVersionComparison(Kind.SAME)))
        assertEquals("3 songs are missing today, 5 are new", english.difference(different(missing = 3, new = 5)))
    }

    @Test
    fun theTimeIsWrittenInTheAppLanguage() {
        // Das Bindewort dazwischen unterscheidet sich je nach Android-Version
        val text = german.savedAt(newYear, ZoneOffset.UTC)
        assertTrue(text, text.startsWith("1. Januar 2027") && text.endsWith("18:05"))
        ResolvedLanguage.entries.forEach { language ->
            val translated = PlaylistVersionStrings.forResolved(language).savedAt(newYear, ZoneOffset.UTC)
            assertTrue("$language: $translated", "2027" in translated && "05" in translated)
        }
    }

    @Test
    fun theCopyIsNamedAfterTheDayOfTheVersion() {
        assertEquals("Sommer (Stand 1. Januar)", german.copyName("Sommer"))
        assertEquals("Sommer (Stand 1. Januar 2027)", german.copyName("Sommer", year = 2028))
        assertEquals("Summer (as of January 1)", english.copyName("Summer"))
    }

    @Test
    fun longNamesAreShortenedButTheDateStays() {
        ResolvedLanguage.entries.forEach { language ->
            val texts = PlaylistVersionStrings.forResolved(language)
            val date = texts.copyName("").trim()
            listOf("Ein sehr langer Name ".repeat(9), "🎧".repeat(80), "x" + "🎧".repeat(80)).forEach { name ->
                val copy = texts.copyName(name)
                assertTrue("$language: ${copy.length} Zeichen", copy.length in 95..100)
                assertTrue("$language: $copy", copy.endsWith("… $date"))
                assertFalse("$language: halbes Emoji in $copy", copy.replace("🎧", "").any(Char::isSurrogate))
            }
        }
    }
}
