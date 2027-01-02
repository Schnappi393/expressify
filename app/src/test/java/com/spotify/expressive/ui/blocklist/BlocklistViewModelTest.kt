package com.spotify.expressive.ui.blocklist

import com.spotify.expressive.data.blocklist.LocalBlocklistRepository
import com.spotify.expressive.data.blocklist.MemoryPreferences
import com.spotify.expressive.data.blocklist.song
import com.spotify.expressive.data.repository.FakeLibraryRepository
import com.spotify.expressive.domain.model.BlockedEntry
import com.spotify.expressive.domain.model.BlockedKind
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.blocklistTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class BlocklistViewModelTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val store = MemoryPreferences()
    private val repository = LocalBlocklistRepository(store, scope) { NOW }
    private val duo = listOf(PlayerArtistRef("1", "Nova"), PlayerArtistRef("2", "Lumen"))
    private var loadedArtists: Result<List<PlayerArtistRef>> = Result.success(duo)
    private val library = object : LibraryRepository by FakeLibraryRepository() {
        override suspend fun trackDetail(trackId: String) = loadedArtists.map { song(trackId) to it }
    }
    private val viewModel = BlocklistViewModel(repository, library, nowMs = { NOW }, scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
    private val state get() = viewModel.uiState.value
    private val entries get() = state.blocklist.entries

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `Song für 30 Tage sperren und zurücknehmen`() {
        viewModel.toggleSong(song("a"), knownArtists = duo)
        assertEquals(duo, state.request?.artists)
        viewModel.block(artist = null, days = 30)
        assertNull(state.request)
        val entry = entries.single()
        assertEquals(BlockedKind.SONG to "a", entry.kind to entry.id)
        assertEquals(NOW + 30 * BlockedEntry.DAY_MS, entry.untilMs)
        assertEquals(listOf("Nova", "Lumen"), entry.artists)

        viewModel.undo(checkNotNull(state.message))
        assertTrue(entries.isEmpty())
        assertNull(state.message)
    }

    @Test
    fun `fehlende Künstler werden nachgeladen`() {
        viewModel.toggleSong(song("a", artistId = null), knownArtists = emptyList())
        assertEquals(duo, state.request?.artists)
        assertEquals(false, state.request?.isLoadingArtists)
        viewModel.block(artist = duo[1], days = null)
        assertEquals(listOf("ARTIST:2"), entries.map { it.key })
        assertNull(entries.single().untilMs)
    }

    @Test
    fun `ohne Netz bleibt der Song wählbar`() {
        loadedArtists = Result.failure(IOException("offline"))
        viewModel.toggleSong(song("a", artistId = null), knownArtists = emptyList())
        assertEquals(true, state.request?.hasArtistError)
        viewModel.block(artist = null, days = null)
        assertEquals(listOf("SONG:a"), entries.map { it.key })
    }

    @Test
    fun `wieder spielen hebt auf, was den Song sperrt`() {
        viewModel.toggleArtist(duo[0], imageUrl = null)
        viewModel.block(artist = duo[0], days = null)
        viewModel.toggleSong(song("a"), knownArtists = duo)
        assertNull("keine Nachfrage", state.request)
        assertTrue(entries.isEmpty())
        viewModel.undo(checkNotNull(state.message))
        assertEquals(listOf("ARTIST:1"), entries.map { it.key })
        viewModel.toggleArtist(duo[0], imageUrl = null)
        assertTrue(entries.isEmpty())
    }

    @Test
    fun `alles aufheben lässt sich zurücknehmen`() {
        listOf("a", "b").forEach {
            viewModel.toggleSong(song(it), duo)
            viewModel.block(artist = null, days = null)
        }
        viewModel.unblockAll()
        assertTrue(entries.isEmpty())
        viewModel.undo(checkNotNull(state.message))
        assertEquals(setOf("a", "b"), entries.map { it.id }.toSet())
    }

    @Test
    fun `Speichern scheitert verständlich`() {
        store.isFull = true
        viewModel.toggleSong(song("a"), duo)
        viewModel.block(artist = null, days = null)
        assertEquals(currentAppStrings.blocklistTexts.notSaved, state.message?.text)
        assertNull(state.message?.change)
        assertTrue(entries.isEmpty())
    }

    @Test
    fun `Folgen und lokale Dateien fragen nicht nach`() {
        viewModel.toggleSong(song("a").copy(uri = "spotify:episode:a"), duo)
        assertNull(state.request)
        viewModel.toggleSong(song("a"), duo)
        assertNotNull(state.request)
    }

    private companion object {
        const val NOW = 1_000_000L
    }
}
