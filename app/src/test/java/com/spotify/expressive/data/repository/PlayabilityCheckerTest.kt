package com.spotify.expressive.data.repository

import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.data.api.model.ArtistDto
import com.spotify.expressive.data.api.model.LinkedTrackDto
import com.spotify.expressive.data.api.model.RestrictionsDto
import com.spotify.expressive.data.api.model.TrackDto
import com.spotify.expressive.domain.model.PlayabilityCheck
import com.spotify.expressive.domain.model.UnplayableReason
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class PlayabilityCheckerTest {

    private fun song(id: String, isPlayable: Boolean? = true, reason: String? = null, listedAs: String? = null) = TrackDto(
        id = id,
        uri = "spotify:track:$id",
        name = "Song $id",
        artists = listOf(ArtistDto(name = "Band")),
        isPlayable = isPlayable,
        restrictions = reason?.let { RestrictionsDto(it) },
        linkedFrom = listedAs?.let { LinkedTrackDto(uri = "spotify:track:$it") },
    )

    private fun check(items: List<TrackDto?>) = PlayabilityCheck().with(PlayabilityPage(items, total = items.size, nextOffset = null))

    private fun rejection(code: Int) = HttpException(Response.error<Any>(code, "{}".toResponseBody()))

    @Before
    @After
    fun clearQuota() = QuotaManager.clear()

    @Test
    fun everyReasonIsRecognised() {
        val check = check(
            listOf(
                song("a"),
                song("b", isPlayable = false, reason = "market"),
                song("c", isPlayable = false, reason = "product"),
                song("d", isPlayable = false, reason = "explicit"),
                song("e", isPlayable = false, reason = "etwas Neues"),
                song("f", isPlayable = false),
                song("g", isPlayable = null, reason = "market"),
            ),
        )
        assertEquals(
            listOf(
                "b" to UnplayableReason.MARKET,
                "c" to UnplayableReason.PRODUCT,
                "d" to UnplayableReason.EXPLICIT,
                "e" to UnplayableReason.OTHER,
                "f" to UnplayableReason.OTHER,
                "g" to UnplayableReason.MARKET,
            ),
            check.unplayable.map { it.track.id to it.reason },
        )
        assertEquals(7, check.songCount)
        assertEquals(0, check.unknownCount)
    }

    @Test
    fun replacedSongIsListedUnderItsOwnAddress() {
        val check = check(
            listOf(
                song("neu1", isPlayable = false, reason = "market", listedAs = "alt1"),
                song("neu2", listedAs = "alt2"), // dank Ersatz abspielbar
            ),
        )
        val found = check.unplayable.single().track
        assertEquals("alt1", found.id)
        assertEquals("spotify:track:alt1", found.uri)
        assertEquals("Song neu1", found.name)
    }

    @Test
    fun localFilesAndEmptyEntriesAreNotSongs() {
        val check = check(
            listOf(
                song("a"),
                null,
                null,
                TrackDto(uri = "spotify:local:band:album:datei:10", name = "Datei", isLocal = true, isPlayable = false),
                TrackDto(uri = "spotify:local:band:album:datei2:10", name = "Datei 2", isPlayable = false),
            ),
        )
        assertEquals(5, check.checkedCount)
        assertEquals(1, check.songCount)
        assertEquals(2, check.emptyCount)
        assertTrue(check.unplayable.isEmpty())
    }

    @Test
    fun deletedSongsWithoutTitleAreFound() {
        val result = check(listOf(song("a"), TrackDto(id = "weg", uri = "spotify:track:weg")))
        assertEquals(listOf("spotify:track:weg"), result.unplayable.map { it.track.uri })
        assertEquals(UnplayableReason.OTHER, result.unplayable.single().reason)
        assertEquals(0, result.unknownCount)
        // Sagt Spotify ausdrücklich, dass es ihn abspielt, gilt das
        assertTrue(check(listOf(TrackDto(id = "b", uri = "spotify:track:b", isPlayable = true))).unplayable.isEmpty())
    }

    @Test
    fun entriesWithoutAnyAddressCountAsEmpty() {
        val result = check(listOf(song("a"), TrackDto(name = "Ohne Kennung", isPlayable = false)))
        assertEquals(1, result.songCount)
        assertEquals(1, result.emptyCount)
        assertTrue(result.unplayable.isEmpty())
    }

    @Test
    fun copiesOfASongAreListedOnce() {
        val page = PlayabilityPage(listOf(song("a", isPlayable = false), song("a", isPlayable = false)), total = 4, nextOffset = 2)
        val check = PlayabilityCheck().with(page).with(page)
        assertEquals(1, check.unplayable.size)
        assertEquals(4, check.songCount)
    }

    @Test
    fun songsWithoutInformationAreCounted() {
        val check = check(listOf(song("a", isPlayable = null), song("b"), song("c", isPlayable = null)))
        assertEquals(2, check.unknownCount)
        assertTrue(check.unplayable.isEmpty())
    }

    @Test
    fun rejectedCountryIsDroppedOnceForAllPages() = runBlocking {
        val requests = mutableListOf<Pair<Int, String?>>()
        val checks = playabilityChecks(market = "XX", pauseMs = 0L) { offset, market ->
            requests += offset to market
            if (market != null) throw rejection(400)
            PlayabilityPage(listOf(song("s$offset", isPlayable = null)), total = 2, nextOffset = if (offset == 0) 1 else null)
        }.toList()
        assertEquals(listOf(0 to "XX", 0 to null, 1 to null), requests)
        val result = checks.last()
        assertTrue(result.isFinished)
        assertNull(result.error)
        assertEquals("keine Angaben heißt nicht, dass alles in Ordnung ist", 2, result.unknownCount)
        assertEquals("Zwischenstände", listOf(0, 1, 2), checks.map { it.checkedCount })
    }

    @Test
    fun rejectionWithoutCountryIsNotRepeated() = runBlocking {
        var requests = 0
        val result = playabilityChecks(market = null, pauseMs = 0L) { _, _ ->
            requests++
            throw rejection(400)
        }.toList().last()
        assertEquals(1, requests)
        assertTrue(result.error is HttpException)
    }

    @Test
    fun failureKeepsWhatWasAlreadyFound() = runBlocking {
        val error = IOException("offline")
        val result = playabilityChecks(market = "DE", pauseMs = 0L) { offset, _ ->
            if (offset > 0) throw error
            PlayabilityPage(listOf(song("a", isPlayable = false), song("b")), total = 200, nextOffset = 100)
        }.toList().last()
        assertTrue(result.isFinished)
        assertSame(error, result.error)
        assertEquals(1, result.unplayable.size)
        assertEquals(2 to 200, result.checkedCount to result.totalCount)
    }

    @Test
    fun exhaustedQuotaEndsTheCheck() = runBlocking {
        QuotaManager.markQuotaExceeded(60)
        val result = playabilityChecks(market = "DE") { _, _ -> throw AssertionError("keine Anfrage mehr") }.toList().last()
        assertTrue(result.isFinished)
        assertFalse(result.error == null)
    }

    @Test
    fun firstUsableCountryWins() {
        assertEquals("DE", marketCode("", null, "de", "AT"))
        assertEquals("CH", marketCode("419", " ch "))
        assertNull(marketCode(null, "", "deu", "1"))
    }
}
