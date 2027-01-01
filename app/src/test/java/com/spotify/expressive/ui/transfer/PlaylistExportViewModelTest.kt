package com.spotify.expressive.ui.transfer

import com.spotify.expressive.data.transfer.TransferLibrary
import com.spotify.expressive.data.transfer.WholePlaylistLoader
import com.spotify.expressive.data.transfer.song
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.domain.transfer.ExportFormat
import com.spotify.expressive.domain.transfer.exportBytes
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playlistTransferTexts
import com.spotify.expressive.ui.i18n.support
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.ContinuationInterceptor

class PlaylistExportViewModelTest {
    private val library = TransferLibrary()
    private val files = FakeSongListFiles()
    private val songs = (1..130).map { song(it) }
    private val texts = currentAppStrings.playlistTransferTexts

    private fun test(block: suspend (PlaylistExportViewModel) -> Unit) = runBlocking {
        library.contents["p"] = songs.toMutableList()
        val scope = CoroutineScope(coroutineContext[ContinuationInterceptor]!! + SupervisorJob())
        val viewModel = PlaylistExportViewModel(ExportSource("p", isLikedSongs = false), WholePlaylistLoader(library, 0L, 0L), files, scope)
        try {
            withTimeout(10_000L) { block(viewModel) }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `speichern, teilen und kopieren enthalten alle Songs`() = test { viewModel ->
        viewModel.onOpened()
        viewModel.uiState.first { it.canExport }
        viewModel.onTargetChosen("content://ziel", ExportFormat.CSV)
        assertEquals(texts.fileSaved, viewModel.uiState.first { it.message != null }.message)
        assertArrayEquals(exportBytes(songs, ExportFormat.CSV), files.saved.getValue("content://ziel"))
        viewModel.onShare("Party/Mix", ExportFormat.TEXT)
        viewModel.uiState.first { !it.isWorking }
        assertEquals(listOf("Party_Mix.txt"), files.shared)
        viewModel.onCopy("Party")
        assertEquals(texts.textCopied, viewModel.uiState.first { it.message != null }.message)
        assertEquals(130, files.copied!!.trim().lines().size)
    }

    @Test
    fun `nach einem Neustart hinter der Dateiauswahl lädt das Speichern selbst`() = test { viewModel ->
        viewModel.onTargetChosen("content://ziel", ExportFormat.TEXT)
        viewModel.uiState.first { it.message == texts.fileSaved }
        assertArrayEquals(exportBytes(songs, ExportFormat.TEXT), files.saved.getValue("content://ziel"))
    }

    @Test
    fun `fehler sind verständlich und ein neuer Versuch gelingt`() = test { viewModel ->
        library.onPage = { IOException("weg") }
        viewModel.onOpened()
        assertEquals(currentAppStrings.support.errorNoConnection, viewModel.uiState.first { it.loadError != null }.loadError)
        library.onPage = { null }
        viewModel.onRetry()
        assertNull(viewModel.uiState.first { it.canExport }.loadError)
        files.error = UserMessageException("voll")
        viewModel.onTargetChosen("content://ziel", ExportFormat.CSV)
        val failed = viewModel.uiState.first { it.message != null }
        assertEquals("voll", failed.message)
        assertTrue(failed.isProblem)
    }

    @Test
    fun `beim nächsten Öffnen werden die Songs neu geladen`() = test { viewModel ->
        viewModel.onOpened()
        viewModel.uiState.first { it.canExport }
        viewModel.onClosed()
        library.contents["p"] = songs.take(5).toMutableList()
        viewModel.onOpened()
        assertEquals(5, viewModel.uiState.first { it.canExport }.contents!!.tracks.size)
    }

    @Test
    fun `nach dem Schließen wird die Datei noch fertig, das nächste Blatt beginnt aber leer`() = test { viewModel ->
        viewModel.onTargetChosen("content://ziel", ExportFormat.TEXT)
        viewModel.onClosed()
        while ("content://ziel" !in files.saved) delay(1L)
        delay(20L)
        assertArrayEquals(exportBytes(songs, ExportFormat.TEXT), files.saved.getValue("content://ziel"))
        assertEquals(PlaylistExportUiState(), viewModel.uiState.value)
    }

    @Test
    fun `eine zweite Datei wartet auf die erste, statt leer zu bleiben`() = test { viewModel ->
        viewModel.onOpened()
        viewModel.uiState.first { it.canExport }
        val gate = CompletableDeferred<Unit>().also { files.gate = it }
        viewModel.onTargetChosen("content://eins", ExportFormat.CSV)
        viewModel.onClosed()
        viewModel.onOpened()
        viewModel.uiState.first { it.canExport }
        viewModel.onTargetChosen("content://zwei", ExportFormat.TEXT)
        delay(20L)
        assertTrue(files.saved.isEmpty())
        gate.complete(Unit)
        assertEquals(texts.fileSaved, viewModel.uiState.first { it.message != null }.message)
        assertEquals(setOf("content://eins", "content://zwei"), files.saved.keys)
    }
}
