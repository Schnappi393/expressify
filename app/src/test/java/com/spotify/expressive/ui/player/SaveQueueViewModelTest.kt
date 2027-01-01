package com.spotify.expressive.ui.player

import com.spotify.expressive.data.repository.FakeLibraryRepository
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.collectionTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playlistActionTexts
import com.spotify.expressive.ui.i18n.support
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

class SaveQueueViewModelTest {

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

    private fun queueOf(vararg ids: String) = SavableQueue(ids.map(::track), startsWithCurrent = true)

    /** Wie Spotify: Beim Hinzufügen kann ein Teil ankommen, bevor es abbricht. */
    private class Library(private val base: FakeLibraryRepository = FakeLibraryRepository()) : LibraryRepository by base {
        val created = mutableListOf<String>()
        val contents get() = base.contents
        val changes get() = base.playlistChanges
        var createError: Throwable? = null
        var addError: Throwable? = null
        var loadError: Throwable? = null
        var addsBeforeError = 0
        /** Bis dahin zeigt Spotify die Playlist noch ohne das, was gerade hinzukam. */
        var staleUntil = 0L
        var beforeCreate: suspend () -> Unit = {}
        var beforeAdd: suspend () -> Unit = {}

        override suspend fun createPlaylist(name: String, description: String, isPublic: Boolean): Result<Playlist> {
            beforeCreate()
            createError?.let { return Result.failure(it) }
            check(!isPublic)
            created += name
            val id = "p${created.size}"
            return Result.success(Playlist(id, "spotify:playlist:$id", name, null, null, "Ich", trackCount = 0))
        }

        override suspend fun addTracksToPlaylistBatch(playlistId: String, tracks: List<Track>): Result<Unit> {
            beforeAdd()
            val error = addError
            contents[playlistId] = contents[playlistId].orEmpty() + if (error != null) tracks.take(addsBeforeError) else tracks
            return if (error != null) Result.failure(error) else Result.success(Unit)
        }

        override suspend fun playlistTracks(id: String, offset: Int, limit: Int, forceRefresh: Boolean) =
            loadError?.let { Result.failure(it) } ?: base.playlistTracks(id, offset, limit, forceRefresh).also { check(forceRefresh) }
                .map { page -> if (System.nanoTime() < staleUntil) page.copy(items = emptyList(), total = 0) else page }

        fun ids(playlistId: String) = contents[playlistId].orEmpty().map { it.id }
    }

    private fun test(settleMs: Long = 0L, block: suspend CoroutineScope.(SaveQueueViewModel, Library) -> Unit) = runBlocking {
        val library = Library()
        val scope = CoroutineScope(coroutineContext + Job())
        val viewModel = SaveQueueViewModel(library, today = { LocalDate.of(2027, 1, 1) }, settleMs = settleMs, scope = scope)
        settle()
        try {
            block(viewModel, library)
        } finally {
            scope.cancel()
        }
    }

    private suspend fun settle() = repeat(20) { yield() }

    private val SaveQueueViewModel.state get() = uiState.value

    @Test
    fun savesTheQueueAsItWasWhenTheDialogOpened() = test { viewModel, library ->
        viewModel.open(queueOf("a", "b", "c"))
        assertEquals(currentAppStrings.collectionTexts.queueNameFor(LocalDate.of(2027, 1, 1)), viewModel.state.name)
        viewModel.save("  Abendrunde ")
        settle()
        assertEquals(listOf("Abendrunde"), library.created)
        assertEquals(listOf("a", "b", "c"), library.ids("p1"))
        assertFalse(viewModel.state.isOpen)
        assertFalse(viewModel.state.isSaving)
        assertEquals("Abendrunde", viewModel.state.saved?.playlist?.name)
        viewModel.savedShown()
        assertNull(viewModel.state.saved)
    }

    @Test
    fun doubleTapCreatesOnlyOnePlaylist() = test { viewModel, library ->
        val answer = CompletableDeferred<Unit>()
        library.beforeCreate = { answer.await() }
        viewModel.open(queueOf("a"))
        viewModel.save("Liste")
        viewModel.save("Liste")
        settle()
        viewModel.save("Liste")
        assertTrue(viewModel.state.isSaving)
        answer.complete(Unit)
        settle()
        assertEquals(1, library.created.size)
        assertEquals(listOf("a"), library.ids("p1"))
    }

    @Test
    fun emptyNamesAndQueuesAreNotSaved() = test { viewModel, library ->
        viewModel.open(queueOf("a"))
        viewModel.save("   ")
        viewModel.open(SavableQueue())
        viewModel.save("Liste")
        settle()
        assertTrue(library.created.isEmpty())
        assertFalse(viewModel.state.isSaving)
    }

    @Test
    fun failedCreationKeepsTheNameAndCanBeRepeated() = test { viewModel, library ->
        library.createError = IOException("offline")
        viewModel.open(queueOf("a", "b"))
        viewModel.save("Liste")
        settle()
        assertTrue(viewModel.state.isOpen)
        assertEquals("Liste", viewModel.state.name)
        assertNull("Nichts angelegt", viewModel.state.unfinished)
        assertEquals(currentAppStrings.support.errorNoConnection, viewModel.state.errorMessage)

        library.createError = null
        viewModel.save("Liste")
        settle()
        assertEquals(listOf("a", "b"), library.ids("p1"))
    }

    @Test
    fun retryFillsTheSamePlaylistWithoutDuplicates() = test { viewModel, library ->
        library.addError = IOException("Abbruch")
        library.addsBeforeError = 2
        viewModel.open(queueOf("a", "b", "c", "d"))
        viewModel.save("Liste")
        settle()
        assertTrue(viewModel.state.isOpen)
        assertEquals("p1", viewModel.state.unfinished?.playlist?.id)
        assertNotNull(viewModel.state.errorMessage)
        viewModel.save("Zweite")
        settle()
        assertEquals("Erst die angefangene Playlist klären", 1, library.created.size)

        // Auch nach dem Schließen und mit einer anderen Warteschlange geht es mit der angefangenen weiter
        viewModel.dismiss()
        viewModel.open(queueOf("x"))
        library.addError = null
        viewModel.retry()
        viewModel.retry()
        settle()
        assertEquals(1, library.created.size)
        assertEquals(listOf("a", "b", "c", "d"), library.ids("p1"))
        assertEquals(4, viewModel.state.saved?.tracks?.size)
        assertNull(viewModel.state.unfinished)
    }

    @Test
    fun retryWaitsUntilSpotifyShowsWhatAlreadyArrived() = test(settleMs = 60L) { viewModel, library ->
        library.addError = IOException("Abbruch")
        library.addsBeforeError = 2
        viewModel.open(queueOf("a", "b", "c"))
        viewModel.save("Liste")
        settle()
        library.addError = null
        library.staleUntil = System.nanoTime() + 30_000_000L
        viewModel.retry()
        delay(200L)

        assertEquals(listOf("a", "b", "c"), library.ids("p1"))
        assertNotNull(viewModel.state.saved)
    }

    @Test
    fun retryAddsNothingWhileTheContentIsUnknown() = test { viewModel, library ->
        library.addError = IOException("Abbruch")
        library.addsBeforeError = 1
        viewModel.open(queueOf("a", "b"))
        viewModel.save("Liste")
        settle()
        library.addError = null
        library.loadError = IllegalStateException("gesperrt")
        viewModel.retry()
        settle()
        assertEquals(listOf("a"), library.ids("p1"))
        assertEquals(currentAppStrings.playlistActionTexts.songsNotAdded, viewModel.state.errorMessage)
        assertNotNull(viewModel.state.unfinished)

        // Die Antwort ging verloren, angekommen war trotzdem alles
        library.loadError = null
        library.contents["p1"] = listOf(track("a"), track("b"))
        viewModel.retry()
        settle()
        assertEquals(listOf("a", "b"), library.ids("p1"))
        assertNotNull(viewModel.state.saved)
    }

    @Test
    fun unfinishedPlaylistCanBeLeftOrRemoved() = test { viewModel, library ->
        library.addError = IOException("Abbruch")
        viewModel.open(queueOf("a"))
        viewModel.save("Liste")
        settle()
        viewModel.startOver()
        assertNull(viewModel.state.unfinished)
        assertNull(viewModel.state.errorMessage)
        viewModel.save("Andere")
        settle()
        assertEquals(listOf("Liste", "Andere"), library.created)

        library.changes.emit("p1" to "library:remove")
        settle()
        assertEquals("p2", viewModel.state.unfinished?.playlist?.id)
        library.changes.emit("p2" to "library:remove")
        settle()
        assertNull("Gelöschte Playlists werden nicht weiter befüllt", viewModel.state.unfinished)
    }

    @Test
    fun closingWhileSavingDoesNotStopIt() = test { viewModel, library ->
        var answer = CompletableDeferred<Unit>()
        library.beforeAdd = { answer.await() }
        viewModel.open(queueOf("a", "b"))
        viewModel.save("Liste")
        settle()
        viewModel.dismiss()
        viewModel.open(queueOf("x"))
        assertEquals("Der laufende Vorgang bleibt zu sehen", 2, viewModel.state.queue.tracks.size)
        viewModel.dismiss()
        answer.complete(Unit)
        settle()
        assertEquals(listOf("a", "b"), library.ids("p1"))
        assertNotNull(viewModel.state.saved)

        answer = CompletableDeferred()
        library.addError = IOException("Abbruch")
        viewModel.open(queueOf("c"))
        viewModel.save("Zweite")
        viewModel.dismiss()
        answer.complete(Unit)
        settle()
        assertTrue("Ein Fehlschlag bringt den Dialog zurück", viewModel.state.isOpen)
    }

    @Test
    fun savingFinishesEvenIfTheAppIsClosed() = runBlocking {
        val library = Library()
        val answer = CompletableDeferred<Unit>()
        library.beforeCreate = { answer.await() }
        val scope = CoroutineScope(coroutineContext + Job())
        val viewModel = SaveQueueViewModel(library, scope = scope)
        viewModel.open(queueOf("a", "b"))
        viewModel.save("Liste")
        settle()
        scope.cancel()
        answer.complete(Unit)
        settle()
        assertEquals(listOf("a", "b"), library.ids("p1"))
    }

    @Test
    fun nothingIsReportedAfterSigningOut() = test { viewModel, library ->
        val answer = CompletableDeferred<Unit>()
        library.beforeAdd = { answer.await() }
        library.addError = IOException("abgemeldet")
        viewModel.open(queueOf("a"))
        viewModel.save("Liste")
        settle()
        viewModel.reset()
        answer.complete(Unit)
        settle()
        assertEquals(SaveQueueUiState(), viewModel.state)
    }
}
