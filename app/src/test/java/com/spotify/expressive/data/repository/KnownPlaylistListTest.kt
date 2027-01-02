package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.Playlist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Die ganze Playlist-Liste aus einzelnen Seiten, wie sie Startseite, Bibliothek und Suche nebenbei laden. */
class KnownPlaylistListTest {

    private val list = KnownPlaylistList()
    private val ids: List<String>? get() = list.playlists.value?.map { it.id }

    private fun nameOf(id: String) = list.playlists.value?.first { it.id == id }?.name

    private fun playlist(id: String, name: String = id) = Playlist(
        id = id,
        uri = "spotify:playlist:$id",
        name = name,
        description = null,
        imageUrl = null,
        ownerName = null,
        trackCount = 0,
    )

    private fun playlists(vararg ids: String) = ids.map { playlist(it) }

    @Test
    fun nothingIsReportedBeforeTheStoredListIsRead() {
        list.setFirstPage(playlists("a", "b"))
        assertNull(ids)
        list.restore(playlists("b", "x"))
        assertEquals(listOf("a", "b", "x"), ids)
    }

    @Test
    fun pagesAreJoinedInSpotifysOrder() {
        list.restore(playlists("e", "a"))
        list.addPage(0, playlists("a", "b"), nextOffset = 2)
        list.addPage(2, playlists("c", "d"), nextOffset = 4)
        list.addPage(4, playlists("e"), nextOffset = null)
        assertEquals(listOf("a", "b", "c", "d", "e"), ids)
    }

    @Test
    fun onlyACompletePassRemovesWhatIsGone() {
        list.restore(playlists("a", "b", "c", "d"))
        // „neu“ schiebt „b“ auf die zweite Seite, „d“ gibt es nicht mehr
        list.addPage(0, playlists("neu", "a"), nextOffset = 2)
        assertEquals(listOf("neu", "a", "b", "c", "d"), ids)
        list.addPage(2, playlists("b", "c"), nextOffset = null)
        assertEquals(listOf("neu", "a", "b", "c"), ids)
        list.addPage(0, playlists("neu"), nextOffset = null)
        assertEquals(listOf("neu"), ids)
    }

    @Test
    fun pageOutOfTurnOnlyAddsAndUpdates() {
        list.restore(playlists("a", "b", "c", "d"))
        list.addPage(4, listOf(playlist("e"), playlist("c", name = "C neu")), nextOffset = null)
        assertEquals(listOf("a", "b", "c", "d", "e"), ids)
        assertEquals("C neu", nameOf("c"))
    }

    @Test
    fun storedListDoesNotBringBackWhatSpotifyNoLongerHas() {
        list.addPage(0, playlists("a"), nextOffset = null)
        list.restore(playlists("a", "alt"))
        assertEquals(listOf("a"), ids)
    }

    @Test
    fun ownChangesShowAtOnceAndSurviveTheRestOfThePass() {
        list.restore(emptyList())
        list.addPage(0, playlists("a", "b"), nextOffset = 2)
        list.addPage(2, playlists("c", "d"), nextOffset = 4)
        list.setFirstPage(playlists("neu", "a", "b"))
        list.rename("c", "C neu")
        list.refresh(playlist("d", name = "D neu"))
        list.refresh(playlist("fremd"))
        list.remove("b")
        assertEquals(listOf("neu", "a", "c", "d"), ids)

        list.addPage(4, playlists("e"), nextOffset = 5)
        assertEquals(listOf("neu", "a", "c", "d", "e"), ids)
        assertEquals("C neu", nameOf("c"))
        assertEquals("D neu", nameOf("d"))
    }

    @Test
    fun newPlaylistStaysWhenThePassEnds() {
        list.restore(emptyList())
        list.addPage(0, playlists("a", "b"), nextOffset = 2)
        list.setFirstPage(playlists("neu", "a", "b"))
        list.addPage(2, playlists("b", "c"), nextOffset = null)
        assertEquals(listOf("neu", "a", "b", "c"), ids)
    }

    /** „c“ rückt auf die erste Seite vor und steht deshalb nicht auf der zweiten. */
    @Test
    fun removingDuringThePassLosesNoOther() {
        list.restore(playlists("a", "b", "c", "d"))
        list.addPage(0, playlists("a", "b"), nextOffset = 2)
        list.remove("a")
        list.addPage(2, playlists("d"), nextOffset = null)
        assertEquals(listOf("b", "c", "d"), ids)
    }

    @Test
    fun nothingRemainsAfterLoggingOut() {
        list.addPage(0, playlists("a"), nextOffset = 1)
        list.clear()
        list.restore(playlists("a"))
        assertEquals(emptyList<String>(), ids)
        list.addPage(0, playlists("z"), nextOffset = null)
        assertEquals("Das nächste Konto fängt von vorn an", listOf("z"), ids)
    }
}
