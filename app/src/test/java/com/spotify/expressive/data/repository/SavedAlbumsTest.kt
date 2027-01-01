package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.Page
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SavedAlbumsTest {

    private var clock = 1_000_000L
    private var server = listOf<Album>()
    private var stored = SavedAlbumList()
    private val loads = mutableListOf<Int>()
    private var beforePage: (offset: Int) -> Unit = {}
    private val list by lazy { newInstance() }

    private fun newInstance() = SavedAlbums(
        loadPage = { offset ->
            loads += offset
            beforePage(offset)
            val items = server.drop(offset).take(50)
            Page(items = items, total = server.size, nextOffset = (offset + items.size).takeIf { it < server.size })
        },
        readCache = { stored },
        writeCache = { stored = it },
        now = { clock },
    )

    private fun album(id: String) = Album(
        id = id,
        uri = "spotify:album:$id",
        name = "Album $id",
        artists = listOf("Band"),
        imageUrl = null,
        releaseYear = "2024",
        totalTracks = 10,
    )

    private fun albumsOf(vararg ids: String) = ids.map(::album)

    private fun many(count: Int) = List(count) { album("$it") }

    private fun SavedAlbums.ids() = albums.value.map { it.id }

    @Test
    fun cachedAlbumsAppearWithoutAsking() = runBlocking<Unit> {
        stored = SavedAlbumList(albumsOf("a", "b"), total = 2)
        list.restore()
        assertEquals(listOf("a", "b"), list.ids())
        assertTrue(loads.isEmpty())
    }

    @Test
    fun unchangedLibraryCostsOnePageEvenAfterARestart() = runBlocking<Unit> {
        server = many(120)
        list.refresh(force = false)
        assertEquals(listOf(0, 50, 100), loads)
        assertEquals(SavedAlbumList(server, total = 120), stored)
        loads.clear()
        clock += 61_000L
        list.refresh(force = false)
        newInstance().refresh(force = false)
        assertEquals(listOf(0, 0), loads)
    }

    @Test
    fun recentListIsOnlyReloadedOnRequest() = runBlocking<Unit> {
        server = many(70)
        list.refresh(force = false)
        loads.clear()
        list.refresh(force = false)
        assertTrue(loads.isEmpty())
        list.refresh(force = true)
        assertEquals(listOf(0, 50), loads)
    }

    @Test
    fun albumRemovedElsewhereDisappears() = runBlocking<Unit> {
        server = many(120)
        list.refresh(force = false)
        server = server.filterNot { it.id == "80" }
        clock += 61_000L
        list.refresh(force = false)
        assertEquals(server.map { it.id }, list.ids())
    }

    @Test
    fun ownChangeOutlivesAnAnswerThatIsStillOld() = runBlocking<Unit> {
        server = albumsOf("a", "b")
        list.refresh(force = false)
        list.apply(album("c"), saved = true)
        list.apply(album("a"), saved = false)
        assertEquals(listOf("c", "b"), list.ids())
        list.refresh(force = true)
        assertEquals(listOf("c", "b"), list.ids())
        assertEquals(listOf("c", "b"), stored.albums.map { it.id })
        clock += 121_000L
        list.refresh(force = true)
        assertEquals("nach zwei Minuten gilt Spotifys Stand", listOf("a", "b"), list.ids())
    }

    @Test
    fun rejectedChangeRestoresTheOldPlace() = runBlocking<Unit> {
        server = albumsOf("a", "b", "c")
        list.refresh(force = false)
        val undoRemoval = list.apply(album("b"), saved = false)
        assertEquals(listOf("a", "c"), list.ids())
        undoRemoval()
        assertEquals(listOf("a", "b", "c"), list.ids())
        val undoSaving = list.apply(album("d"), saved = true)
        assertEquals(listOf("d", "a", "b", "c"), list.ids())
        undoSaving()
        assertEquals(listOf("a", "b", "c"), list.ids())
        assertEquals(listOf("a", "b", "c"), stored.albums.map { it.id })
    }

    @Test
    fun ownAlbumRemovedElsewhereDoesNotStayBehind() = runBlocking<Unit> {
        list.refresh(force = false)
        list.apply(album("x"), saved = true)
        clock += 200_000L
        list.refresh(force = false)
        assertTrue(list.ids().isEmpty())
    }

    @Test
    fun brokenConnectionKeepsTheKnownRest() = runBlocking<Unit> {
        server = many(120)
        list.refresh(force = false)
        server = albumsOf("neu") + server
        clock += 61_000L
        beforePage = { if (it == 50) throw IOException("offline") }
        assertTrue(runCatching { list.refresh(force = false) }.isFailure)
        assertEquals(121, list.ids().size)
        assertEquals("neu", list.ids().first())
        beforePage = {}
        loads.clear()
        list.refresh(force = false)
        assertEquals("beim nächsten Mal wieder vollständig", listOf(0, 50, 100), loads)
    }

    @Test
    fun brokenOffReloadIsNotTakenForComplete() = runBlocking<Unit> {
        server = many(120)
        list.refresh(force = false)
        // Anderswo ein Album entfernt und eins gespeichert: Die Anzahl bleibt gleich
        server = albumsOf("neu") + server.filterNot { it.id == "80" }
        beforePage = { if (it == 50) throw IOException("offline") }
        assertTrue(runCatching { list.refresh(force = true) }.isFailure)
        beforePage = {}
        assertTrue("auch gleich danach wird neu geladen", list.refresh(force = false))
        assertEquals(server.map { it.id }, list.ids())
    }

    @Test
    fun listCorrectsStatesFromThisSession() = runBlocking<Unit> {
        server = albumsOf("a", "b")
        assertTrue(list.refresh(force = false))
        assertTrue("gerade erst abgeglichen", !list.refresh(force = false))
        val states = mapOf("a" to true, "b" to false, "c" to true, "d" to false)
        assertEquals(mapOf("b" to true, "c" to false), list.corrected(states))
        list.apply(album("c"), saved = true)
        assertEquals("eigene Änderung gilt", mapOf("b" to true), list.corrected(states))
    }

    @Test
    fun albumMissingInACutOffListMayStillBeSaved() = runBlocking<Unit> {
        server = many(620)
        list.refresh(force = false)
        assertEquals(500, list.ids().size)
        assertEquals(mapOf("7" to true), list.corrected(mapOf("610" to true, "7" to false)))
    }

    @Test
    fun rejectedChangeDoesNotReturnAfterSigningOut() = runBlocking<Unit> {
        server = albumsOf("a", "b")
        list.refresh(force = false)
        val undo = list.apply(album("b"), saved = false)
        list.clear()
        undo()
        assertTrue(list.ids().isEmpty())
        assertEquals(SavedAlbumList(), stored)
    }

    @Test
    fun listDoesNotShrinkWhileReloading() = runBlocking<Unit> {
        server = many(120)
        list.refresh(force = false)
        val sizes = mutableListOf<Int>()
        beforePage = { sizes += list.ids().size }
        list.refresh(force = true)
        assertEquals(listOf(120, 120, 120), sizes)
    }

    @Test
    fun signingOutForgetsEverythingEvenWhileLoading() = runBlocking<Unit> {
        server = many(120)
        beforePage = { if (it == 50) list.clear() }
        list.refresh(force = false)
        assertTrue(list.ids().isEmpty())
        assertEquals(SavedAlbumList(), stored)
    }

    @Test
    fun changeBeforeTheCacheIsReadDoesNotOverwriteIt() = runBlocking<Unit> {
        stored = SavedAlbumList(albumsOf("a", "b"), total = 2)
        list.apply(album("c"), saved = true)
        assertEquals(2, stored.albums.size)
        list.restore()
        assertEquals(listOf("c", "a", "b"), list.ids())
    }
}
