package com.spotify.expressive.widget

import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.repository.AuthState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.min

/** Welche Playlists das Widget zeigt und wie es sie auf seine Größe verteilt. */
class PlaylistWidgetContentTest {

    private fun playlist(id: String, name: String = "Playlist $id", trackCount: Int = 0) = Playlist(
        id = id,
        uri = "spotify:playlist:$id",
        name = name,
        description = null,
        imageUrl = "https://i.scdn.co/$id",
        ownerName = null,
        trackCount = trackCount,
    )

    private fun tile(id: String, name: String = "Playlist $id") = PlaylistTile(id, name, "https://i.scdn.co/$id")

    @Test
    fun pinnedPlaylistsComeFirstInTheirOwnOrder() {
        val known = ('a'..'l').map { playlist(it.toString()) }
        val tiles = playlistTiles(pinnedIds = listOf("k", "gelöscht", "b"), known = known)
        assertEquals(listOf("k", "b", "a", "c", "d", "e", "f", "g", "h", "i"), tiles.map { it.id })
        assertEquals(tile("k"), tiles.first())
        assertEquals(listOf("a", "b"), playlistTiles(emptyList(), known.take(2)).map { it.id })
    }

    @Test
    fun reportsOnlyWhatCanBeSeen() = runBlocking {
        val auth = MutableStateFlow<AuthState>(AuthState.Loading)
        val pins = MutableStateFlow(emptyList<String>())
        val known = MutableStateFlow(emptyList<Playlist>())
        val reports = Channel<PlaylistWidgetContent>(Channel.UNLIMITED)
        val collecting = launch { playlistWidgetContents(auth, pins, known).collect { reports.send(it) } }
        suspend fun next() = withTimeout(2_000L) { reports.receive() }
        suspend fun assertSilent(reason: String) = assertNull(reason, withTimeoutOrNull(60L) { reports.receive() })

        assertSilent("Anmeldung noch nicht gelesen")
        auth.value = AuthState.LoggedIn
        assertEquals(PlaylistWidgetContent.Empty, next())
        known.value = listOf(playlist("a"), playlist("b"))
        assertEquals(PlaylistWidgetContent.Playlists(listOf(tile("a"), tile("b"))), next())
        pins.value = listOf("b")
        assertEquals(PlaylistWidgetContent.Playlists(listOf(tile("b"), tile("a"))), next())
        known.value = listOf(playlist("a", name = "Neu"), playlist("b"))
        assertEquals(PlaylistWidgetContent.Playlists(listOf(tile("b"), tile("a", name = "Neu"))), next())

        known.value = listOf(playlist("a", name = "Neu", trackCount = 9), playlist("b"))
        assertSilent("Die Zahl der Songs steht nicht im Widget")
        auth.value = AuthState.Loading
        assertSilent("Das Widget bleibt stehen, während die Anmeldung geprüft wird")
        auth.value = AuthState.LoggedOut
        assertEquals(PlaylistWidgetContent.LoggedOut, next())
        collecting.cancel()
    }

    private fun gridOf(width: Int, height: Int, count: Int = 10, name: Int = 20) = playlistWidgetGrid(width, height, count, name)

    private fun assertGrid(columns: Int, rows: Int, grid: PlaylistWidgetGrid) =
        assertEquals("$grid", columns to rows, grid.columns to grid.rows)

    @Test
    fun rowsAndColumnsFollowTheSize() {
        assertGrid(4, 2, gridOf(276, 220))
        assertGrid(5, 2, gridOf(349, 220))
        assertGrid(3, 2, gridOf(300, 338))
        assertGrid(3, 1, gridOf(203, 102))
        assertGrid(2, 1, gridOf(130, 102))
        assertGrid(5, 1, gridOf(380, 50))
        assertGrid(2, 1, gridOf(110, 50))
        assertTrue(gridOf(276, 220).showsNames)
        assertFalse("Ganz flach ist nur Platz für die Cover", gridOf(380, 50).showsNames)
    }

    @Test
    fun fewPlaylistsGetLargerTiles() {
        assertGrid(3, 2, gridOf(276, 220, count = 5))
        assertGrid(3, 1, gridOf(276, 220, count = 3))
        assertGrid(2, 1, gridOf(276, 220, count = 1))
        assertTrue(gridOf(276, 220, count = 3).coverDp > gridOf(276, 220, count = 8).coverDp)
    }

    @Test
    fun everyTileFitsAndIsEasyToHitInAnySize() {
        for (width in 110..700 step 7) for (height in 50..500 step 7) for (name in listOf(20, 26, 40)) {
            val full = gridOf(width, height, name = name)
            for (count in 1..10) {
                val grid = gridOf(width, height, count, name)
                val label = "$width x $height, $count Playlists, Namen $name: $grid"
                val tileWidth = (width - 2 * grid.paddingDp) / grid.columns
                val tileHeight = (height - 2 * grid.paddingDp) / grid.rows
                assertTrue(label, grid.columns in 2..5 && grid.rows in 1..2)
                assertTrue(label, tileWidth >= 48 && tileHeight >= 48)
                assertTrue(label, grid.coverDp >= 40 && grid.coverDp + 8 <= tileWidth)
                assertTrue(label, grid.coverDp + 8 + (if (grid.showsNames) name else 0) <= tileHeight)
                assertTrue(label, grid.tileCount >= min(count, full.tileCount))
            }
        }
    }
}
