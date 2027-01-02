package com.spotify.expressive.ui.library

import com.spotify.expressive.data.repository.FolderTrackPicker
import com.spotify.expressive.data.settings.LibraryFolder
import com.spotify.expressive.domain.model.Page
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.i18n.blocklistTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderPlaybackViewModelTest {

    private val folder = LibraryFolder(id = "f", name = "Sport", playlistIds = listOf("a"))
    private val playlists = listOf(playlist("a"))

    private fun playlist(id: String) = Playlist(
        id = id,
        uri = "spotify:playlist:$id",
        name = id,
        description = null,
        imageUrl = null,
        ownerName = null,
        trackCount = 3,
    )

    private fun track(id: String) = Track(
        id = id,
        uri = "spotify:track:$id",
        name = id,
        artists = listOf("Band"),
        albumName = "Album",
        albumUri = null,
        imageUrl = null,
        durationMs = 1L,
    )

    private class Setup(val viewModel: FolderPlaybackViewModel, val starts: MutableStateFlow<Int>) {
        val started = mutableListOf<List<Track>>()
        val answers = mutableListOf<CompletableDeferred<Result<Page<Track>>>>()
        var nowMs = 10_000L
    }

    private fun test(
        withoutBlocked: (List<Track>) -> List<Track> = { it },
        block: suspend Setup.() -> Unit,
    ) = runBlocking {
        val starts = MutableStateFlow(0)
        val scope = CoroutineScope(coroutineContext + Job())
        lateinit var setup: Setup
        val viewModel = FolderPlaybackViewModel(
            picker = FolderTrackPicker(isQuotaExceeded = { false }) { _, _ ->
                CompletableDeferred<Result<Page<Track>>>().also { setup.answers += it }.await()
            },
            playbackStarts = starts,
            play = {
                setup.started += it
                starts.value++
            },
            nowMs = { setup.nowMs },
            scope = scope,
            withoutBlocked = withoutBlocked,
        )
        setup = Setup(viewModel, starts)
        try {
            setup.block()
        } finally {
            scope.cancel()
        }
    }

    private val songs = Result.success(Page(listOf(track("1"), track("2")), total = 2, nextOffset = null))

    private suspend fun settle() = repeat(10) { yield() }

    @Test
    fun startsTheFolderAndTellsWhatIsPlaying() = test {
        viewModel.toggle(folder, playlists, shuffle = false)
        settle()
        assertTrue(viewModel.uiState.value.isLoading("f", shuffle = false))
        assertFalse(viewModel.uiState.value.isLoading("f", shuffle = true))

        answers.single().complete(songs)
        settle()
        assertEquals(listOf(listOf(track("1"), track("2"))), started)
        assertNull(viewModel.uiState.value.loadingFolderId)
        val message = viewModel.uiState.value.message.orEmpty()
        assertTrue(message, "Sport" in message && "2" in message)

        viewModel.messageShown()
        assertNull(viewModel.uiState.value.message)
    }

    @Test
    fun blockedSongsAreLeftOutAndNotCounted() = test(withoutBlocked = { songs -> songs.filter { it.id != "1" } }) {
        viewModel.toggle(folder, playlists, shuffle = false)
        settle()
        answers.single().complete(songs)
        settle()
        assertEquals(listOf(listOf(track("2"))), started)
        val message = viewModel.uiState.value.message.orEmpty()
        assertTrue(message, "1" in message && "2" !in message)
    }

    @Test
    fun aCompletelyBlockedFolderSaysSoInsteadOfStarting() = test(withoutBlocked = { emptyList() }) {
        viewModel.toggle(folder, playlists, shuffle = false)
        settle()
        answers.single().complete(songs)
        settle()
        assertTrue(started.isEmpty())
        assertEquals(currentAppStrings.blocklistTexts.allBlocked, viewModel.uiState.value.message)
    }

    @Test
    fun doubleTapStartsOnlyOnce() = test {
        viewModel.toggle(folder, playlists, shuffle = false)
        nowMs += 150
        viewModel.toggle(folder, playlists, shuffle = false)
        settle()
        assertEquals(1, answers.size)
        answers.single().complete(songs)
        settle()
        // Auch wenn die Songs schon da sind, bevor der zweite Tipp eines Doppeltippens ankommt
        nowMs += 150
        viewModel.toggle(folder, playlists, shuffle = false)
        settle()
        assertEquals(1, started.size)
        assertEquals(1, answers.size)
    }

    @Test
    fun secondTapCancelsAndNothingStarts() = test {
        viewModel.toggle(folder, playlists, shuffle = true)
        settle()
        nowMs += 1_000
        viewModel.toggle(folder, playlists, shuffle = true)
        assertNull(viewModel.uiState.value.loadingFolderId)
        answers.single().complete(songs)
        settle()
        assertTrue(started.isEmpty())
        assertNull(viewModel.uiState.value.message)
    }

    @Test
    fun otherButtonReplacesTheRunningStart() = test {
        viewModel.toggle(folder, playlists, shuffle = false)
        settle()
        nowMs += 100
        viewModel.toggle(folder, playlists, shuffle = true)
        settle()
        assertTrue(viewModel.uiState.value.isLoading("f", shuffle = true))
        answers.forEach { it.complete(songs) }
        settle()
        assertEquals(1, started.size)
    }

    @Test
    fun whatTheUserStartsMeanwhileWins() = test {
        viewModel.toggle(folder, playlists, shuffle = false)
        settle()
        starts.value++
        settle()
        assertNull(viewModel.uiState.value.loadingFolderId)
        answers.single().complete(songs)
        settle()
        assertTrue(started.isEmpty())

        // Beides im selben Moment: Die Antwort ist schon da, der andere Start aber auch
        nowMs += 1_000
        viewModel.toggle(folder, playlists, shuffle = false)
        settle()
        answers.last().complete(songs)
        starts.value++
        settle()
        assertTrue(started.isEmpty())
        assertEquals(FolderPlaybackUiState(), viewModel.uiState.value)
    }

    @Test
    fun failureIsReportedAndNothingStarts() = test {
        viewModel.toggle(folder, playlists, shuffle = false)
        settle()
        answers.single().complete(Result.failure(IOException("offline")))
        settle()
        assertTrue(started.isEmpty())
        assertNull(viewModel.uiState.value.loadingFolderId)
        assertTrue(viewModel.uiState.value.message.orEmpty().isNotBlank())
    }

    @Test
    fun emptyFolderDoesNothingAndLogoutDropsEverything() = test {
        viewModel.toggle(folder, emptyList(), shuffle = false)
        settle()
        assertEquals(FolderPlaybackUiState(), viewModel.uiState.value)

        nowMs += 1_000
        viewModel.toggle(folder, playlists, shuffle = false)
        settle()
        viewModel.reset()
        answers.single().complete(songs)
        settle()
        assertTrue(started.isEmpty())
        assertEquals(FolderPlaybackUiState(), viewModel.uiState.value)
    }
}
