package com.spotify.expressive.ui.transfer

import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.data.transfer.PlaylistFiller
import com.spotify.expressive.data.transfer.SongFinder
import com.spotify.expressive.data.transfer.SongListFile
import com.spotify.expressive.data.transfer.SongListFiles
import com.spotify.expressive.data.transfer.TransferLibrary
import com.spotify.expressive.data.transfer.httpError
import com.spotify.expressive.data.transfer.song
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.domain.transfer.ExportFormat
import com.spotify.expressive.domain.transfer.MatchQuality
import com.spotify.expressive.domain.transfer.decodeText
import com.spotify.expressive.domain.transfer.exportBytes
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playlistTransferTexts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.ContinuationInterceptor

internal class FakeSongListFiles : SongListFiles {
    var nextFile: Result<SongListFile> = Result.failure(UserMessageException("keine Datei"))
    val saved = HashMap<String, ByteArray>()
    val shared = ArrayList<String>()
    var copied: String? = null
    var error: Throwable? = null

    /** Hält das Speichern auf, bis der Test es weiterlaufen lässt. */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun read(uri: String) = nextFile
    override suspend fun save(uri: String, bytes: ByteArray): Result<Unit> {
        gate?.await()
        return answer { saved[uri] = bytes }
    }
    override suspend fun share(fileName: String, mimeType: String, bytes: ByteArray): Result<Unit> = answer { shared += fileName }
    override fun copy(label: String, text: String): Result<Unit> = answer { copied = text }
    private fun answer(action: () -> Unit) = error?.let { Result.failure(it) } ?: Result.success(action())
}

class PlaylistImportViewModelTest {
    private val library = TransferLibrary()
    private val files = FakeSongListFiles()
    private val catalog = (1..400).map { song(it, "Lied Nummer $it", "Band $it") }

    private fun list(range: IntRange) = range.joinToString("\n") { "Band $it - Lied Nummer $it" }

    private fun findInCatalog(query: String): List<Track> = catalog.filter { query.contains("\"${it.name.lowercase()}\"") }

    @After
    fun tearDown() = QuotaManager.clear()

    /** Die ViewModel-Coroutinen laufen wie in der App auf einem einzigen Thread. */
    private fun test(block: suspend (PlaylistImportViewModel) -> Unit) = runBlocking {
        val scope = CoroutineScope(coroutineContext[ContinuationInterceptor]!! + SupervisorJob())
        val viewModel = PlaylistImportViewModel(
            library = library,
            files = files,
            newFinder = { SongFinder(library, pauseMs = 0L, retryMs = 0L) },
            filler = PlaylistFiller(library, pauseMs = 0L, settleMs = 0L),
            typingPauseMs = 0L,
            scope = scope,
        )
        try {
            withTimeout(30_000L) { block(viewModel) }
        } finally {
            scope.cancel()
        }
    }

    private suspend fun PlaylistImportViewModel.await(condition: (PlaylistImportUiState) -> Boolean) = uiState.first(condition)

    private suspend fun waitForQuery(count: Int) {
        while (library.queries.size < count) delay(1L)
    }

    private suspend fun PlaylistImportViewModel.enter(text: String) {
        onTextChange(text)
        await { !it.isRecognizing }
        onStart()
    }

    @Test
    fun `eine exportierte Tabelle ergibt ohne eine einzige Suche dieselbe Playlist`() = test { viewModel ->
        val tracks = (1..230).map { song(it, "Titel \"$it\", =A$it", "Künstler $it") }
        files.nextFile = Result.success(SongListFile("Sommer 2024.csv", decodeText(exportBytes(tracks, ExportFormat.CSV))!!))
        viewModel.onFileChosen("content://datei")
        viewModel.await { it.songList.songs.size == 230 && !it.isRecognizing }
        viewModel.onStart()
        assertEquals("Sommer 2024", viewModel.uiState.value.name)
        viewModel.onCreate()
        val finished = viewModel.await { it.finished != null }.finished!!
        assertEquals(230, finished.addedCount)
        assertEquals(listOf("Sommer 2024"), library.createdNames)
        assertEquals(tracks.map { it.uri }, library.contents.getValue(finished.playlist.id).map { it.uri })
        assertTrue(library.queries.isEmpty())
    }

    @Test
    fun `text wird gesucht, geprüft und angelegt`() = test { viewModel ->
        library.onSearch = { query ->
            Result.success(if (query.contains("nummer 2\"")) listOf(song(900, "Lied Nummer 2 - Live", "Band 2")) else findInCatalog(query))
        }
        viewModel.enter(list(1..3) + "\nBand 1 - Lied Nummer 1\nNiemand - Gibt es nicht")
        val state = viewModel.await { it.isReviewing && !it.isSearching }
        assertEquals(
            listOf(MatchQuality.SURE, MatchQuality.UNSURE, MatchQuality.SURE, MatchQuality.SURE, MatchQuality.NONE),
            state.rows.map { it.quality },
        )
        assertEquals(ImportCounts(sure = 3, unsure = 1, notFound = 1, waiting = 0, duplicates = 1, included = 3), state.counts)
        assertEquals(currentAppStrings.playlistTransferTexts.defaultName, state.name)

        // Unsicheren Treffer tauschen, den nicht gefundenen von Hand suchen
        library.onSearch = { Result.success(listOf(catalog[1], catalog[9])) }
        viewModel.onSwapOpened(1)
        viewModel.onSwapSearch("nummer zwei")
        viewModel.await { it.swap?.results != null }
        viewModel.onSongChosen(catalog[1])
        viewModel.onSwapOpened(4)
        viewModel.onSongChosen(catalog[9])
        viewModel.onSwapOpened(2)
        viewModel.onLeaveOutToggled()
        assertNull(viewModel.uiState.value.swap)
        assertEquals(3, viewModel.uiState.value.counts.included)

        viewModel.onNameChange("  Meine Liste ")
        viewModel.onCreate()
        viewModel.onCreate()
        val finished = viewModel.await { it.finished != null }.finished!!
        assertEquals(listOf("Meine Liste"), library.createdNames)
        assertEquals(listOf(catalog[0], catalog[1], catalog[9]), library.contents.getValue(finished.playlist.id))
    }

    @Test
    fun `endet das Kontingent, bleibt alles Gefundene und die Suche geht später weiter`() = test { viewModel ->
        library.onSearch = { query ->
            if (library.queries.size == 4) {
                QuotaManager.markQuotaExceeded(60L)
                Result.failure(httpError(429))
            } else {
                Result.success(findInCatalog(query))
            }
        }
        viewModel.enter(list(1..6))
        val stopped = viewModel.await { it.searchError != null }
        assertFalse(stopped.isSearching)
        assertEquals(currentAppStrings.errRateLimit, stopped.searchError)
        assertEquals(3, stopped.counts.sure)
        assertEquals(3, stopped.counts.waiting)
        assertEquals(4, library.queries.size)

        QuotaManager.clear()
        viewModel.onSearch()
        val done = viewModel.await { !it.isSearching && it.counts.waiting == 0 }
        assertNull(done.searchError)
        assertEquals(6, done.counts.sure)
        // Schon Gefundenes wird nicht noch einmal gesucht
        assertEquals(7, library.queries.size)
    }

    @Test
    fun `anhalten, von Hand eingreifen und weiter suchen`() = test { viewModel ->
        library.onSearch = { query -> if (library.queries.size == 3) awaitCancellation() else Result.success(findInCatalog(query)) }
        viewModel.enter(list(1..5))
        waitForQuery(3)
        assertEquals(2, viewModel.uiState.value.counts.sure)
        viewModel.onPauseSearch()
        assertFalse(viewModel.uiState.value.isSearching)
        assertEquals(3, viewModel.uiState.value.counts.waiting)
        viewModel.onSwapOpened(2)
        viewModel.onSongChosen(catalog[99])
        viewModel.onSearch()
        val done = viewModel.await { !it.isSearching && it.counts.waiting == 0 }
        assertEquals(listOf(catalog[0], catalog[1], catalog[99], catalog[3], catalog[4]), done.rows.map { it.track })
    }

    @Test
    fun `eine späte Antwort überschreibt keine eigene Auswahl`() = test { viewModel ->
        val answer = CompletableDeferred<List<Track>>()
        library.onSearch = { Result.success(answer.await()) }
        viewModel.enter(list(1..1))
        waitForQuery(1)
        viewModel.onSwapOpened(0)
        viewModel.onSongChosen(catalog[7])
        answer.complete(listOf(catalog[0]))
        assertEquals(catalog[7], viewModel.await { !it.isSearching }.rows.single().track)
    }

    @Test
    fun `höchstens 300 Suchen je Import, Adressen zählen nicht mit`() = test { viewModel ->
        library.onSearch = { Result.success(findInCatalog(it)) }
        viewModel.enter(list(1..310) + "\n" + catalog.takeLast(50).joinToString("\n") { it.uri })
        val state = viewModel.await { it.isReviewing && !it.isSearching }
        assertEquals(10, state.beyondLimitCount)
        assertEquals(300, library.queries.size)
        assertEquals((1..300).toList() + (351..400), state.rows.map { it.track!!.id.toInt() })
    }

    @Test
    fun `scheitert das Hinzufügen, füllt der nächste Versuch dieselbe Playlist weiter`() = test { viewModel ->
        var isBroken = true
        library.onAdd = { if (isBroken && library.batches.size == 2) IOException("weg") else null }
        viewModel.enter(catalog.take(200).joinToString("\n") { it.uri })
        viewModel.onCreate()
        val failed = viewModel.await { it.createError != null }
        assertNull(failed.progress)
        assertEquals(90, failed.unfinished!!.addedCount)
        assertTrue(failed.isLocked)
        viewModel.onSwapOpened(0)
        assertNull(viewModel.uiState.value.swap)

        isBroken = false
        viewModel.onCreate()
        val finished = viewModel.await { it.finished != null }.finished!!
        assertEquals(1, library.createdNames.size)
        assertEquals(catalog.take(200).map { it.uri }, library.contents.getValue(finished.playlist.id).map { it.uri })
    }

    @Test
    fun `fehlt die Berechtigung, entsteht nichts und es geht ein neuer Versuch`() = test { viewModel ->
        library.createError = httpError(403)
        viewModel.enter(catalog.first().uri)
        viewModel.onCreate()
        val failed = viewModel.await { it.createError != null }
        assertTrue(failed.isPermissionError)
        assertFalse(failed.isLocked)
        library.createError = null
        viewModel.onCreate()
        assertEquals(1, viewModel.await { it.finished != null }.finished!!.addedCount)
    }

    @Test
    fun `ungültige Adressen werden gemeldet, der Rest kommt an`() = test { viewModel ->
        library.onAdd = { songs -> httpError(400).takeIf { catalog[4].uri in songs.map(Track::uri) } }
        viewModel.enter(catalog.take(20).joinToString("\n") { it.uri })
        viewModel.onCreate()
        val finished = viewModel.await { it.finished != null }.finished!!
        assertEquals(19, finished.addedCount)
        assertEquals(1, finished.rejectedCount)
    }

    @Test
    fun `verwerfen behält die Vorlage, abmelden vergisst alles`() = test { viewModel ->
        library.onSearch = { awaitCancellation() }
        viewModel.enter(list(1..3))
        viewModel.await { it.isSearching }
        viewModel.onDiscard()
        val input = viewModel.uiState.value
        assertFalse(input.isReviewing || input.isSearching)
        assertEquals(list(1..3), input.text)
        assertEquals(3, input.songList.songs.size)
        viewModel.onReset()
        assertEquals("", viewModel.uiState.value.text)
        assertTrue(viewModel.uiState.value.textVersion > input.textVersion)
    }

    @Test
    fun `eine leere Datei wird nicht verschwiegen`() = test { viewModel ->
        assertFalse(viewModel.uiState.value.isNothingRecognized)
        viewModel.onTextChange(list(1..3))
        viewModel.await { it.songList.songs.size == 3 }
        files.nextFile = Result.success(SongListFile(name = "leer.txt", text = ""))
        viewModel.onFileChosen("content://leer")
        val empty = viewModel.await { it.fileName != null && !it.isRecognizing && it.songList.songs.isEmpty() }
        assertTrue(empty.isNothingRecognized)
    }

    @Test
    fun `unlesbare Dateien und lange Texte`() = test { viewModel ->
        files.nextFile = Result.failure(UserMessageException("zu groß"))
        viewModel.onFileChosen("content://datei")
        assertEquals("zu groß", viewModel.await { it.inputError != null }.inputError)
        viewModel.onTextChange(list(1..2_000))
        val held = viewModel.await { !it.isRecognizing && it.songList.songs.isNotEmpty() }
        assertTrue(held.isHeldText)
        assertNull(held.inputError)
        assertNotNull(held.songList)
        viewModel.onTextRemoved()
        assertFalse(viewModel.uiState.value.isHeldText)
        assertEquals(0, viewModel.uiState.value.songList.songs.size)
    }
}
