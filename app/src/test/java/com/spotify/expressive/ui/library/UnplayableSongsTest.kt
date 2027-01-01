package com.spotify.expressive.ui.library

import com.spotify.expressive.domain.model.PlayabilityCheck
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.UnplayableReason
import com.spotify.expressive.domain.model.UnplayableSong
import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.ResolvedLanguage
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistCareTexts
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class UnplayableSongsTest {

    private val strings = AppStrings.forResolved(ResolvedLanguage.DE)
    private val texts = strings.playlistCareTexts

    private fun song(id: String, name: String = "Lied", artist: String = "Band", durationMs: Long = 200_000L) = Track(
        id = id,
        uri = "spotify:track:$id",
        name = name,
        artists = listOf(artist),
        albumName = "Album",
        albumUri = null,
        imageUrl = null,
        durationMs = durationMs,
    )

    private fun finished(songs: Int, unplayable: Int = 0, unknown: Int = 0, empty: Int = 0, total: Int = songs + empty) = PlayabilityCheck(
        checkedCount = songs + empty,
        totalCount = total,
        songCount = songs,
        unplayable = List(unplayable) { UnplayableSong(song("$it"), UnplayableReason.OTHER) },
        unknownCount = unknown,
        emptyCount = empty,
        isFinished = true,
    )

    private fun lines(check: PlayabilityCheck, remaining: Int = check.unplayable.size) = resultLines(check, remaining, strings)

    @Test
    fun everythingPlayableIsSaidPlainly() {
        assertEquals(listOf("Alle 214 Songs lassen sich abspielen."), lines(finished(songs = 214)))
        assertEquals(
            listOf("Alle 10 Songs lassen sich abspielen.", "2 Einträge kennt Spotify gar nicht mehr."),
            lines(finished(songs = 10, empty = 2)),
        )
    }

    @Test
    fun missingInformationIsNeverGoodNews() {
        assertEquals(listOf(texts.noPlayabilityInfo), lines(finished(songs = 5, unknown = 5)))
        assertEquals(listOf(texts.unknown(2), texts.othersPlayable), lines(finished(songs = 5, unknown = 2)))
        assertEquals(listOf(texts.unplayable(1), texts.unknown(2)), lines(finished(songs = 5, unplayable = 1, unknown = 2)))
    }

    @Test
    fun interruptedCheckDoesNotClaimAnythingAboutTheRest() {
        val check = finished(songs = 100, total = 300).copy(error = IOException("weg"))
        val lines = lines(check)
        assertEquals(texts.checkedPartly.fill("done" to 100, "total" to 300), lines.first())
        assertEquals(2, lines.size)
        assertEquals(listOf(texts.nothingToCheck), lines(finished(songs = 0)))
    }

    @Test
    fun resultFollowsWhatIsLeft() {
        val check = finished(songs = 20, unplayable = 3)
        assertEquals(listOf(texts.unplayable(3)), lines(check))
        assertEquals(listOf(texts.unplayable(1)), lines(check, remaining = 1))
        assertEquals(emptyList<String>(), lines(check, remaining = 0))
    }

    @Test
    fun replacementsAreOtherVersionsOfTheSameSong() {
        val gone = song("alt")
        val found = listOf(
            gone,
            song("live", name = "Lied (Live)"),
            song("fremd", artist = "Andere"),
            song("weit", durationMs = 260_000L),
            song("nah", durationMs = 201_000L),
            song("nah", durationMs = 201_000L),
        ) + List(6) { song("x$it", durationMs = 220_000L + it) }
        assertEquals(listOf("nah", "x0", "x1", "x2", "x3"), matchingReplacements(gone, found).map { it.id })
        assertEquals(emptyList<Track>(), matchingReplacements(song("ohne", name = ""), found))
    }
}
