package com.spotify.expressive.ui.library

import com.spotify.expressive.data.repository.FakeLibraryRepository
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.PlaylistIndexRepository
import com.spotify.expressive.domain.repository.PlaylistMatch
import com.spotify.expressive.domain.repository.PlaylistScan
import com.spotify.expressive.domain.repository.PlaylistTrackChangeEvent
import com.spotify.expressive.domain.repository.SongPlaylistSearch
import com.spotify.expressive.domain.repository.SongSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class WithoutPlaylistViewModelTest {

    private fun track(id: String, name: String = "Song $id") = Track(
        id = id,
        uri = "spotify:track:$id",
        name = name,
        artists = listOf("Band"),
        albumName = "Album",
        albumUri = null,
        imageUrl = null,
        durationMs = 1_000L,
    )

    private fun tracks(vararg ids: String) = ids.map { track(it) }

    private fun liked(tracks: List<Track>) = PlaylistDetailUiState(
        isLikedSongs = true,
        isLoading = false,
        originalTracks = tracks,
        tracks = tracks.reversed(),
        totalTrackCount = tracks.size,
    )

    /** Enthält, was in [placed] steht; [answer] hält die Prüfung auf. */
    private class FakeIndex : PlaylistIndexRepository {
        var placed = setOf<String>()
        var error: Throwable? = null
        var uncheckedCount = 0
        var answer = CompletableDeferred(Unit)
        var scans = 0
        var cancelled = 0

        override suspend fun findExisting(playlist: Playlist, tracks: List<Track>): Result<Map<Int, PlaylistMatch>> = error("unbenutzt")
        override suspend fun knownPlaylistsWith(track: Track, playlists: List<Playlist>): Set<String> = error("unbenutzt")
        override fun searchPlaylistsWith(track: Track): Flow<SongPlaylistSearch> = error("unbenutzt")

        override fun scanAllPlaylists(): Flow<PlaylistScan> = flow {
            scans++
            emit(PlaylistScan(checkedCount = 1, totalCount = 3))
            try {
                answer.await()
            } catch (e: CancellationException) {
                cancelled++
                throw e
            }
            val found = placed
            emit(
                PlaylistScan(
                    checkedCount = 3 - uncheckedCount,
                    totalCount = 3,
                    isFinished = true,
                    songs = if (error is IOException) null else SongSet { it.id in found },
                    uncheckedCount = uncheckedCount,
                    error = error,
                ),
            )
        }
    }

    private class Setup(val scope: CoroutineScope) {
        val index = FakeIndex()
        val library = FakeLibraryRepository()
        val details = MutableStateFlow(PlaylistDetailUiState(isLikedSongs = true))
        var reloads = 0
        val viewModel = WithoutPlaylistViewModel(
            playlistIndex = index,
            libraryRepository = library,
            likedSongs = details,
            reloadLikedSongs = { reloads++ },
            recheckDelayMs = 20L,
            filterDispatcher = Dispatchers.Unconfined,
            scope = scope,
        )
        val state get() = viewModel.uiState.value

        /** IDs, die der Filter übrig lässt. */
        val remaining get() = state.remainingUris?.map { it.substringAfterLast(':') }?.sorted()

        suspend fun until(what: String, condition: () -> Boolean) {
            repeat(300) {
                if (condition()) return
                delay(5L)
            }
            throw AssertionError("$what: $state")
        }

        suspend fun settle() = delay(120L)
    }

    private fun test(block: suspend Setup.() -> Unit) = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            Setup(scope).run {
                delay(10L)
                block()
            }
        } finally {
            scope.cancel()
        }
    }

    private suspend fun Setup.startFiltered(songs: List<Track>, placed: Set<String>) {
        details.value = liked(songs)
        index.placed = placed
        viewModel.toggle()
        until("gefiltert") { state.phase == WithoutPlaylistPhase.FILTERED }
    }

    private fun added(track: Track) = PlaylistTrackChangeEvent("p", track.uri, added = true, track = track)
    private fun removed(track: Track) = PlaylistTrackChangeEvent("p", track.uri, added = false, track = track)

    @Test
    fun filtersOnlyAfterTheCheckAndWithAllLikedSongs() = test {
        details.value = liked(tracks("1", "2")).copy(isLoadingMoreTracks = true, totalTrackCount = 4)
        index.placed = setOf("1", "3")
        index.answer = CompletableDeferred()
        viewModel.toggle()
        until("prüft") { state.checkedCount == 1 && state.totalCount == 3 }
        assertEquals(WithoutPlaylistPhase.CHECKING_PLAYLISTS, state.phase)
        assertNull(state.remainingUris)

        index.answer.complete(Unit)
        until("lädt noch Songs") { state.phase == WithoutPlaylistPhase.LOADING_LIKED_SONGS }
        assertNull("Erst mit allen Lieblingssongs", state.remainingUris)

        details.value = liked(tracks("1", "2", "3", "4"))
        until("gefiltert") { state.phase == WithoutPlaylistPhase.FILTERED }
        assertEquals(listOf("2", "4"), remaining)
    }

    @Test
    fun shownPageHasExactlyTheRemainingSongs() {
        val page = liked(tracks("1", "2", "3"))
        val shown = page.keepOnly(setOf("spotify:track:1", "spotify:track:3"))
        assertEquals(listOf("3", "1"), shown.tracks.map { it.id })
        assertEquals(listOf("1", "3"), shown.originalTracks.map { it.id })
        assertEquals(2, shown.totalTrackCount)
        assertEquals(2_000L, shown.totalDurationMs)
        assertSame(page, page.keepOnly(null))
    }

    @Test
    fun addedSongsDisappearAtOnceWithOtherVersions() = test {
        startFiltered(tracks("1", "2", "3") + track("2b", name = "SONG (2)"), placed = emptySet())
        index.answer = CompletableDeferred()
        library.playlistTrackEvents.emit(added(track("2")))
        until("einzeln") { remaining == listOf("1", "3") }
        viewModel.onTracksAdded(tracks("3"))
        until("mehrere") { remaining == listOf("1") }
        settle()
        assertEquals("Dafür muss nichts neu geprüft werden", 1, index.scans)
    }

    @Test
    fun removedSongsComeBackAfterAnotherCheck() = test {
        startFiltered(tracks("1", "2", "3"), placed = setOf("3"))
        viewModel.onTracksAdded(tracks("1", "2"))
        until("leer") { remaining == emptyList<String>() }
        index.placed = setOf("2", "3")
        library.playlistTrackEvents.emit(removed(track("1")))
        until("wieder da") { remaining == listOf("1") }

        // Mehrere auf einmal: Welche es waren, sagt erst die Prüfung
        index.placed = setOf("3")
        library.playlistChanges.emit("p" to "batch_remove_2")
        until("beide wieder da") { remaining == listOf("1", "2") }
        assertEquals(WithoutPlaylistPhase.FILTERED, state.phase)
    }

    @Test
    fun changesInPlaylistsAreCheckedOnceAndQuietly() = test {
        startFiltered(tracks("1", "2"), placed = emptySet())
        index.placed = setOf("1")
        index.answer = CompletableDeferred()
        library.playlistChanges.emit("new" to "create")
        library.playlistChanges.emit("new" to "batch_add_1")
        library.playlistChanges.emit("p" to "reorder")
        library.playlistChanges.emit("p" to "edit")
        until("prüft nach") { index.scans == 2 }
        settle()
        assertEquals("Die Liste bleibt solange stehen", WithoutPlaylistPhase.FILTERED, state.phase)
        assertEquals(listOf("1", "2"), remaining)
        index.answer.complete(Unit)
        until("übernommen") { remaining == listOf("2") }
        assertEquals(2, index.scans)
    }

    @Test
    fun failedQuietCheckKeepsTheResult() = test {
        startFiltered(tracks("1", "2"), placed = setOf("1"))
        index.error = IOException("offline")
        viewModel.onRefresh()
        until("geprüft") { index.scans == 2 }
        settle()
        assertEquals(WithoutPlaylistPhase.FILTERED, state.phase)
        assertEquals(listOf("2"), remaining)
        assertNull(state.errorReason)
    }

    @Test
    fun abortedCheckDoesNotFilterAndCanBeRepeated() = test {
        details.value = liked(tracks("1", "2"))
        index.error = IOException("offline")
        index.uncheckedCount = 2
        viewModel.toggle()
        until("gescheitert") { state.phase == WithoutPlaylistPhase.FAILED }
        assertNull(state.remainingUris)
        assertEquals(2, state.uncheckedCount)
        assertNotNull(state.errorReason)

        index.error = null
        index.uncheckedCount = 0
        index.placed = setOf("2")
        viewModel.checkAgain()
        until("gefiltert") { state.phase == WithoutPlaylistPhase.FILTERED }
        assertEquals(listOf("1"), remaining)
        assertEquals(0, state.uncheckedCount)
    }

    @Test
    fun singleUnreadablePlaylistIsNamedButDoesNotBlock() = test {
        index.error = IllegalStateException("gesperrt")
        index.uncheckedCount = 1
        startFiltered(tracks("1", "2"), placed = setOf("1"))
        assertEquals(listOf("2"), remaining)
        assertEquals(1, state.uncheckedCount)

        // Ein sichtbarer zweiter Versuch lässt die gefilterte Liste stehen
        index.answer = CompletableDeferred()
        viewModel.checkAgain()
        until("prüft") { state.phase == WithoutPlaylistPhase.CHECKING_PLAYLISTS }
        assertEquals(listOf("2"), remaining)
    }

    @Test
    fun missingLikedSongsAreReloadedInsteadOfFiltered() = test {
        details.value = liked(tracks("1", "2")).copy(hasMissingLikedSongs = true)
        viewModel.toggle()
        assertEquals(1, reloads)
        until("unvollständig") { state.phase == WithoutPlaylistPhase.FAILED }
        assertTrue(state.hasMissingLikedSongs)
        assertNull(state.remainingUris)

        details.update { it.copy(isRefreshing = true) }
        until("lädt") { state.phase == WithoutPlaylistPhase.LOADING_LIKED_SONGS }
        details.value = liked(tracks("1", "2", "3"))
        until("gefiltert") { state.phase == WithoutPlaylistPhase.FILTERED }
        assertEquals(listOf("1", "2", "3"), remaining)
    }

    @Test
    fun reloadingKeepsTheFilterUntilAllSongsAreBack() = test {
        startFiltered(tracks("1", "2", "3"), placed = setOf("1"))
        details.value = liked(tracks("0", "1")).copy(isLoadingMoreTracks = true, totalTrackCount = 4)
        until("lädt") { state.phase == WithoutPlaylistPhase.LOADING_LIKED_SONGS }
        assertEquals("Neue Songs erst nach dem Abgleich", listOf("2", "3"), remaining)
        details.value = liked(tracks("0", "1", "2", "3"))
        until("neu abgeglichen") { remaining == listOf("0", "2", "3") }
    }

    @Test
    fun closingStopsTheCheckAndLeavesNothingBehind() = test {
        details.value = liked(tracks("1", "2"))
        index.answer = CompletableDeferred()
        viewModel.toggle()
        until("prüft") { index.scans == 1 && state.checkedCount == 1 }
        viewModel.toggle()
        until("aus") { state == WithoutPlaylistUiState() }
        until("abgebrochen") { index.cancelled == 1 }

        // Ohne Filter lösen Änderungen nichts aus
        library.playlistChanges.emit("p" to "batch_add_1")
        library.playlistTrackEvents.emit(added(track("1")))
        viewModel.onRefresh()
        settle()
        assertEquals(1, index.scans)
        index.answer = CompletableDeferred(Unit)
        viewModel.toggle()
        until("gefiltert") { state.phase == WithoutPlaylistPhase.FILTERED }
        assertEquals("Nichts von vorher ausgeblendet", listOf("1", "2"), remaining)
    }
}
