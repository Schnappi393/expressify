package com.spotify.expressive.data.transfer

import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.domain.transfer.MatchQuality
import com.spotify.expressive.domain.transfer.SongReading
import com.spotify.expressive.domain.transfer.SongRequest
import com.spotify.expressive.domain.transfer.parseSongList
import com.spotify.expressive.ui.i18n.currentAppStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SongFinderTest {
    private val library = TransferLibrary()
    private val finder = SongFinder(library, pauseMs = 0L, retryMs = 0L)
    private val innuendo = song(1, "Innuendo", "Queen")
    private val waterloo = song(2, "Waterloo", "ABBA")

    private fun request(line: String) = parseSongList(line).songs.single()

    @After
    fun tearDown() = QuotaManager.clear()

    @Test
    fun `ein sicherer Treffer braucht nur eine Anfrage`() = runBlocking {
        library.onSearch = { Result.success(listOf(waterloo, innuendo)) }
        val match = finder.find(request("Queen - Innuendo")).getOrThrow()
        assertEquals(MatchQuality.SURE, match.quality)
        assertEquals(listOf(innuendo, waterloo), match.suggestions)
        assertEquals(listOf("track:\"innuendo\" artist:\"queen\""), library.queries)
    }

    @Test
    fun `zuerst die ISRC, dann Titel und Künstler, zuletzt einmal frei`() = runBlocking {
        val request = request("Queen - Innuendo").copy(isrc = "GBUM71029604")
        val match = finder.find(request).getOrThrow()
        assertEquals(SongMatch(MatchQuality.NONE, emptyList()), match)
        assertEquals(listOf("isrc:GBUM71029604", "track:\"innuendo\" artist:\"queen\"", "queen innuendo"), library.queries)
        library.queries.clear()
        library.onSearch = { query -> Result.success(listOf(innuendo).filter { query.startsWith("isrc") }) }
        assertEquals(MatchQuality.SURE, finder.find(request.copy(isrc = "GBUM71029605")).getOrThrow().quality)
        assertEquals(1, library.queries.size)
    }

    @Test
    fun `ohne Künstler nur die freie Suche mit der ganzen Zeile`() = runBlocking {
        finder.find(SongRequest(1, "Stand by Me", listOf(SongReading("Stand", "Me"), SongReading("Stand by Me", "")))).getOrThrow()
        assertEquals("stand by me", library.queries.last())
        library.queries.clear()
        finder.find(request("Waterloo")).getOrThrow()
        assertEquals(listOf("waterloo"), library.queries)
    }

    @Test
    fun `lernt, dass in dieser Liste der Titel vorn steht`() = runBlocking {
        library.onSearch = { query -> Result.success(listOf(innuendo, waterloo).filter { query.contains(it.name.lowercase()) }) }
        finder.find(request("Innuendo - Queen")).getOrThrow()
        library.queries.clear()
        assertEquals(MatchQuality.SURE, finder.find(request("Waterloo - ABBA")).getOrThrow().quality)
        assertEquals(listOf("track:\"waterloo\" artist:\"abba\""), library.queries)
    }

    @Test
    fun `gleiche Zeilen kosten nur eine Suche`() = runBlocking {
        library.onSearch = { Result.success(listOf(innuendo)) }
        repeat(3) { finder.find(request("Queen - Innuendo")).getOrThrow() }
        assertEquals(1, library.queries.size)
    }

    @Test
    fun `eine unverständliche Anfrage ist nur ein fehlender Treffer`() = runBlocking {
        library.onSearch = { Result.failure(httpError(400)) }
        assertEquals(MatchQuality.NONE, finder.find(request("Queen - Innuendo")).getOrThrow().quality)
    }

    @Test
    fun `ohne Netz nach einem zweiten Versuch anhalten`() = runBlocking {
        library.onSearch = { Result.failure(IOException("weg")) }
        assertTrue(finder.find(request("Queen - Innuendo")).exceptionOrNull() is IOException)
        assertEquals(2, library.queries.size)
        // Ein Fehler wird nicht als Ergebnis gemerkt
        library.onSearch = { Result.success(listOf(innuendo)) }
        assertEquals(MatchQuality.SURE, finder.find(request("Queen - Innuendo")).getOrThrow().quality)
    }

    @Test
    fun `ist das Kontingent aufgebraucht, folgt keine weitere Anfrage`() = runBlocking {
        QuotaManager.markQuotaExceeded(60L)
        assertEquals(currentAppStrings.errRateLimit, finder.find(request("Queen - Innuendo")).exceptionOrNull()?.message)
        assertTrue(library.queries.isEmpty())
    }

    @Test
    fun `abbrechen heißt abbrechen, eine fremde Zeitüberschreitung ist ein Fehler`() = runBlocking {
        library.onSearch = { awaitCancellation() }
        var hasResult = false
        val job = launch {
            finder.find(request("Queen - Innuendo"))
            hasResult = true
        }
        yield()
        job.cancel()
        job.join()
        assertFalse(hasResult)
        library.onSearch = { Result.failure(CancellationException("Zeit um")) }
        assertTrue(finder.find(request("Queen - Innuendo")).isFailure)
    }
}
