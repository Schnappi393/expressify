package com.spotify.expressive.data.repository

import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistMatch
import com.spotify.expressive.domain.repository.PlaylistScan
import com.spotify.expressive.domain.repository.PlaylistTrackChangeEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class CachedPlaylistIndexRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val library = FakeLibraryRepository()
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() = QuotaManager.clear()

    @After
    fun tearDown() {
        scope.cancel()
        QuotaManager.clear()
    }

    private fun track(id: String) = Track(
        id = id,
        uri = "spotify:track:$id",
        name = "Song $id",
        artists = listOf("Band"),
        albumName = "Album",
        albumUri = null,
        imageUrl = null,
        durationMs = 1_000L,
    )

    private fun playlist(id: String, tracks: List<Track>, snapshotId: String = "s0", ownerId: String = "me"): Playlist {
        library.contents[id] = tracks
        return Playlist(
            id = id,
            uri = "spotify:playlist:$id",
            name = id,
            description = null,
            imageUrl = null,
            ownerName = null,
            trackCount = tracks.size,
            ownerId = ownerId,
            snapshotId = snapshotId,
        )
    }

    private suspend fun index(checkTimeoutMs: Long = 5_000L) = CachedPlaylistIndexRepository(
        libraryRepository = library,
        directory = folder.root.resolve("index"),
        json = json,
        scope = scope,
        checkTimeoutMs = checkTimeoutMs,
        searchPauseMs = 1L,
    ).also {
        library.playlistTrackEvents.subscriptionCount.first { it > 0 }
        library.playlistChanges.subscriptionCount.first { it > 0 }
    }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(20_000L) { block() } }

    private suspend fun CachedPlaylistIndexRepository.contains(playlist: Playlist, track: Track): Boolean =
        findExisting(playlist, listOf(track)).getOrThrow().isNotEmpty()

    private fun added(track: Track, from: String?, to: String?) =
        PlaylistTrackChangeEvent("p", track.uri, added = true, track = track, snapshotId = to, previousSnapshotId = from)

    /** Ereignisse kommen nebenläufig an; wartet, bis der Index sie verarbeitet hat. */
    private suspend fun eventually(what: String, condition: suspend () -> Boolean) {
        repeat(200) {
            if (condition()) return
            delay(10L)
        }
        throw AssertionError(what)
    }

    @Test
    fun playlistIsLoadedOnceAndKeptAcrossRestarts() = test {
        val long = playlist("lang", List(250) { track("$it") })
        val index = index()
        assertEquals(
            mapOf(1 to PlaylistMatch.SAME_SONG),
            index.findExisting(long, listOf(track("neu"), track("249"))).getOrThrow(),
        )
        assertEquals(List(3) { "lang" }, library.loads)
        assertTrue(index.contains(long, track("0")))
        assertTrue("neue Instanz liest die Datei", index().contains(long, track("0")))
        assertEquals(3, library.loads.size)
    }

    @Test
    fun onlyAChangedPlaylistIsLoadedAgain() = test {
        val before = playlist("p", listOf(track("1")))
        val index = index()
        assertTrue(!index.contains(before, track("2")))
        val after = playlist("p", listOf(track("1"), track("2")), snapshotId = "s1")
        assertTrue(index.contains(after, track("2")))
        assertEquals(2, library.loads.size)
    }

    @Test
    fun ownChangesAreKnownWithoutLoading() = test {
        val before = playlist("p", listOf(track("1")))
        val index = index()
        assertTrue(!index.contains(before, track("2")))

        library.playlistTrackEvents.emit(added(track("2"), from = "s0", to = "s1"))
        eventually("hinzugefügter Song") { index.contains(before, track("2")) }
        val added = before.copy(snapshotId = "s1", trackCount = 2)
        assertTrue(index.contains(added, track("2")))
        assertEquals(setOf("p"), index.knownPlaylistsWith(track("2"), listOf(added)))

        library.playlistTrackEvents.emit(PlaylistTrackChangeEvent("p", track("2").uri, added = false, snapshotId = "s2", previousSnapshotId = "s1"))
        eventually("entfernter Song") { index.knownPlaylistsWith(track("2"), listOf(before)).isEmpty() }
        assertTrue(!index.contains(before.copy(snapshotId = "s2"), track("2")))
        assertEquals("alles ohne neue Abfrage", 1, library.loads.size)
    }

    @Test
    fun foreignSwapBeforeTheOwnChangeForcesReloading() = test {
        val index = index()
        assertTrue(!index.contains(playlist("p", listOf(track("1"))), track("3")))

        // Am PC wurde „1“ gegen „3“ getauscht, die Anzahl blieb gleich
        library.playlistTrackEvents.emit(added(track("2"), from = "fremd", to = "s2"))
        val now = playlist("p", listOf(track("3"), track("2")), snapshotId = "s2")
        eventually("verworfener Inhalt") { index.contains(now, track("3")) }
        assertTrue(!index.contains(now, track("1")))
    }

    @Test
    fun contentLoadedDuringAForeignChangeIsNotKept() = test {
        val playlist = playlist("p", listOf(track("1")))
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        library.beforeLoad = {
            started.complete(Unit)
            release.await()
        }
        val index = index()
        val check = async { index.contains(playlist, track("1")) }
        started.await()
        library.playlistTrackEvents.emit(added(track("2"), from = "fremd", to = "s2"))
        delay(50L)
        release.complete(Unit)
        assertTrue(check.await())
        assertTrue(index.contains(playlist.copy(snapshotId = "s2", trackCount = 2), track("1")))
        assertEquals("zweimal geladen", 2, library.loads.size)
    }

    @Test
    fun failedAddingForcesReloading() = test {
        val playlist = playlist("p", listOf(track("1")))
        val index = index()
        assertTrue(!index.contains(playlist, track("2")))
        // Der Song kam an, nur die Antwort ging verloren
        library.contents["p"] = listOf(track("1"), track("2"))
        library.playlistChanges.emit("p" to "batch_add_failed")
        eventually("verworfener Inhalt") { index.contains(playlist, track("2")) }
    }

    @Test
    fun changingManySongsAtOnceForcesReloading() = test {
        val playlist = playlist("p", listOf(track("1")))
        val index = index()
        assertTrue(index.contains(playlist, track("1")))
        library.playlistChanges.emit("p" to "edit")
        library.playlistChanges.emit("p" to "batch_remove_1")
        library.contents["p"] = emptyList()
        eventually("verworfener Inhalt") { !index.contains(playlist.copy(trackCount = 0), track("1")) }
    }

    @Test
    fun changeDuringLoadingIsNotLost() = test {
        val playlist = playlist("p", listOf(track("1")))
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        library.beforeLoad = {
            started.complete(Unit)
            release.await()
        }
        val index = index()
        val check = async { index.contains(playlist, track("2")) }
        started.await()
        library.playlistTrackEvents.emit(added(track("2"), from = "s0", to = "s1"))
        // Erst weiterladen, wenn der Index das Ereignis sicher gesehen hat
        index.knownPlaylistsWith(track("2"), listOf(playlist))
        delay(50L)
        release.complete(Unit)
        assertTrue(check.await())
    }

    @Test
    fun failedOrSlowCheckIsReportedAndDoesNotBlockLaterOnes() = test {
        val playlist = playlist("p", listOf(track("1")))
        val index = index(checkTimeoutMs = 100L)
        library.beforeLoad = { throw IOException("offline") }
        assertTrue(index.findExisting(playlist, listOf(track("1"))).isFailure)

        val release = CompletableDeferred<Unit>()
        library.beforeLoad = { release.await() }
        assertTrue("Zeitlimit", index.findExisting(playlist, listOf(track("1"))).isFailure)
        release.complete(Unit)
        eventually("lädt im Hintergrund zu Ende") { index.knownPlaylistsWith(track("1"), listOf(playlist)) == setOf("p") }
    }

    @Test
    fun reachedLimitStopsQuerying() = test {
        val playlist = playlist("p", listOf(track("1")))
        QuotaManager.markQuotaExceeded(60L)
        assertTrue(index().findExisting(playlist, listOf(track("1"))).isFailure)
        assertTrue(library.loads.isEmpty())
    }

    @Test
    fun searchFindsEveryEditablePlaylistEvenBeyondTheFirstPage() = test {
        library.playlists = List(70) { i -> playlist("p$i", if (i % 10 == 0) listOf(track("x")) else listOf(track("$i"))) } +
            playlist("fremd", listOf(track("x")), ownerId = "jemand")
        library.likedIds += "x"
        val steps = index().searchPlaylistsWith(track("x")).toList()
        val result = steps.last()
        assertEquals(List(7) { "p${it * 10}" }, result.matches.map { it.id })
        assertEquals(70, result.checkedCount)
        assertEquals(70, result.totalCount)
        assertEquals(0, result.uncheckedCount)
        assertEquals(true, result.isLiked)
        assertTrue(result.isFinished)
        assertNull(result.error)
        assertTrue("Treffer erscheinen laufend", steps.any { !it.isFinished && it.matches.size in 1..6 })
        assertTrue("fremd" !in library.loads)
    }

    @Test
    fun secondSearchAsksSpotifyOnlyForChangedPlaylists() = test {
        library.playlists = List(6) { playlist("p$it", listOf(track("x"))) }
        val index = index()
        index.searchPlaylistsWith(track("x")).toList()
        library.loads.clear()
        library.playlists = library.playlists.map { if (it.id == "p3") playlist("p3", listOf(track("y")), snapshotId = "s1") else it }
        val result = index.searchPlaylistsWith(track("x")).toList().last()
        assertEquals(listOf("p3"), library.loads)
        assertEquals(5, result.matches.size)
    }

    @Test
    fun searchStopsWithoutConnectionAndSaysWhatIsMissing() = test {
        library.playlists = List(20) { playlist("p$it", listOf(track("x"))) }
        library.beforeLoad = { id -> if (id != "p0" && id != "p1") throw IOException("offline") }
        val result = index().searchPlaylistsWith(track("x")).toList().last()
        assertEquals(listOf("p0", "p1"), result.matches.map { it.id })
        assertEquals(18, result.uncheckedCount)
        assertTrue(result.error is IOException)
        assertEquals(4, library.loads.size)
    }

    @Test
    fun unknownHeartIsNotReportedAsNo() = test {
        library.playlists = listOf(playlist("p", listOf(track("x"))))
        val index = index()
        assertEquals(false, index.searchPlaylistsWith(track("x")).toList().last().isLiked)
        library.isLikedStateUnknown = true
        val result = index.searchPlaylistsWith(track("x")).toList().last()
        assertNull(result.isLiked)
        assertNull("alles andere war zu erfahren", result.error)
    }

    @Test
    fun outdatedListIsReportedEvenIfEveryKnownPlaylistWasChecked() = test {
        library.playlists = List(3) { playlist("p$it", listOf(track("y"))) }
        val index = index()
        index.searchPlaylistsWith(track("x")).toList()
        library.listError = IOException("offline")
        val result = index.searchPlaylistsWith(track("x")).toList().last()
        assertEquals(3, result.checkedCount)
        assertTrue("sonst stünde dort „in keiner“", result.error is IOException)
    }

    @Test
    fun missingLaterPageIsReported() = test {
        library.playlists = List(70) { playlist("p$it", listOf(track("y"))) }
        val index = index()
        index.searchPlaylistsWith(track("x")).toList()
        library.listError = IOException("offline")
        val result = index.searchPlaylistsWith(track("x")).toList().last()
        assertEquals(50, result.totalCount)
        assertTrue(result.error is IOException)
    }

    @Test
    fun playlistsBeyondTheLimitCountAsUnchecked() = test {
        library.playlists = List(530) { playlist("p$it", emptyList()) }
        val index = index()
        // Alle Inhalte vorab bekannt machen, damit die Suche selbst nicht warten muss
        library.playlists.take(500).forEach { index.findExisting(it, listOf(track("x"))) }
        val result = index.searchPlaylistsWith(track("x")).toList().last()
        assertEquals(500, result.checkedCount)
        assertEquals(30, result.uncheckedCount)
    }

    @Test
    fun oneUnreadablePlaylistDoesNotStopTheSearch() = test {
        library.playlists = List(6) { playlist("p$it", listOf(track("x"))) }
        library.beforeLoad = { id -> check(id != "p2") { "gesperrt" } }
        val result = index().searchPlaylistsWith(track("x")).toList().last()
        assertEquals(5, result.matches.size)
        assertEquals(1, result.uncheckedCount)
    }

    @Test
    fun closingEndsTheSearch() = test {
        library.playlists = List(40) { playlist("p$it", listOf(track("x"))) }
        library.beforeLoad = { delay(20L) }
        index().searchPlaylistsWith(track("x")).first { it.matches.size >= 4 }
        val loaded = library.loads.size
        delay(200L)
        assertTrue("danach höchstens das bereits laufende Paar", library.loads.size <= loaded + 2)
        assertTrue(library.loads.size < 40)
    }

    @Test
    fun scanCollectsTheSongsOfAllEditablePlaylists() = test {
        library.playlists = listOf(
            playlist("own", listOf(track("1"), track("2"))),
            playlist("shared", listOf(track("3")), ownerId = "friend").copy(collaborative = true),
            playlist("foreign", listOf(track("4")), ownerId = "friend"),
            playlist("empty", emptyList()),
        ) + List(50) { playlist("p$it", listOf(track("x$it"))) }
        val index = index()
        val states = index.scanAllPlaylists().toList()
        val songs = states.last().songs!!

        assertTrue(track("1") in songs && track("2") in songs && track("3") in songs && track("x49") in songs)
        assertFalse("Fremde Playlists zählen nicht", track("4") in songs)
        assertTrue("Andere Ausgabe derselben Aufnahme", track("neu").copy(name = "SONG (1)", albumName = "Best of") in songs)
        assertFalse("Gleicher Titel von jemand anderem", track("neu").copy(name = "Song 1", artists = listOf("Andere")) in songs)
        assertTrue("Erst am Ende", states.dropLast(1).all { it.songs == null && !it.isFinished })
        assertEquals(states.map { it.checkedCount }.sorted(), states.map { it.checkedCount })
        assertEquals(PlaylistScan(53, 53, isFinished = true, songs = songs), states.last())

        // Beim nächsten Mal fragt es nur noch nach geänderten Playlists
        library.loads.clear()
        library.playlists = library.playlists.map { if (it.id == "own") playlist("own", listOf(track("5")), snapshotId = "s1") else it }
        val newest = index.scanAllPlaylists().toList().last().songs!!
        assertEquals(listOf("own"), library.loads.toList())
        assertTrue(track("5") in newest && track("1") !in newest)
    }

    @Test
    fun scanGoesOnWithoutAnUnreadablePlaylist() = test {
        library.playlists = List(6) { playlist("p$it", listOf(track("$it"))) }
        library.beforeLoad = { id -> check(id != "p2") { "gesperrt" } }
        val index = index()
        val result = index.scanAllPlaylists().toList().last()
        assertEquals(1, result.uncheckedCount)
        assertEquals(5, result.checkedCount)
        assertTrue(result.error is IllegalStateException)
        assertTrue(track("5") in result.songs!!)
        assertFalse(track("2") in result.songs!!)

        library.beforeLoad = {}
        library.loads.clear()
        val repeated = index.scanAllPlaylists().toList().last()
        assertEquals("Nur die fehlende wird nachgeholt", listOf("p2"), library.loads.toList())
        assertEquals(0, repeated.uncheckedCount)
        assertTrue(track("2") in repeated.songs!!)
    }

    @Test
    fun scanWithoutConnectionGivesNoResult() = test {
        library.playlists = List(20) { playlist("p$it", listOf(track("x"))) }
        library.beforeLoad = { if (library.loads.size > 4) throw IOException("offline") }
        val index = index()
        val stopped = index.scanAllPlaylists().toList().last()
        assertTrue(stopped.isFinished)
        assertNull("Über die übrigen Playlists ist nichts bekannt", stopped.songs)
        assertEquals(20, stopped.checkedCount + stopped.uncheckedCount)
        assertTrue(library.loads.size < 20)

        library.beforeLoad = {}
        library.listError = IOException("offline")
        library.loads.clear()
        val outdated = index.scanAllPlaylists().toList().last()
        assertNull("Die Liste der Playlists ist nur der alte Stand", outdated.songs)
        assertTrue(outdated.error is IOException)
        assertTrue(library.loads.isEmpty())
    }

    @Test
    fun scanStopsAtTheLimit() = test {
        library.playlists = List(20) { playlist("p$it", listOf(track("x"))) }
        library.beforeLoad = { if (library.loads.size == 4) QuotaManager.markQuotaExceeded(60L) }
        val index = index()
        val result = index.scanAllPlaylists().toList().last()
        assertNull(result.songs)
        assertEquals(4, library.loads.size)
        assertEquals(16, result.uncheckedCount)
    }

    @Test
    fun scanOfKnownPlaylistsSurvivesTheLimit() = test {
        library.playlists = List(4) { playlist("p$it", listOf(track("x"))) }
        val index = index()
        index.scanAllPlaylists().toList()
        QuotaManager.markQuotaExceeded(60L)
        assertTrue(track("x") in index.scanAllPlaylists().toList().last().songs!!)
    }

    @Test
    fun partlyLoadedPlaylistCountsAsUnchecked() = test {
        library.playlists = listOf(playlist("p", List(150) { track("$it") }))
        val cut = object : LibraryRepository by library {
            override suspend fun playlistTracks(id: String, offset: Int, limit: Int, forceRefresh: Boolean) =
                library.playlistTracks(id, offset, limit, forceRefresh).map { it.copy(nextOffset = null) }
        }
        val index = CachedPlaylistIndexRepository(cut, folder.root.resolve("index"), json, scope, searchPauseMs = 1L)
        val result = index.scanAllPlaylists().toList().last()
        assertEquals(1, result.uncheckedCount)
        assertTrue(track("99") in result.songs!!)
    }

    @Test
    fun closingEndsTheScan() = test {
        library.playlists = List(40) { playlist("p$it", listOf(track("x"))) }
        library.beforeLoad = { delay(20L) }
        index().scanAllPlaylists().first { it.checkedCount >= 4 }
        val loaded = library.loads.size
        delay(200L)
        assertTrue("danach höchstens das bereits laufende Paar", library.loads.size <= loaded + 2)
        assertTrue(library.loads.size < 40)
    }

    @Test
    fun signingOutForgetsEverything() = test {
        val playlist = playlist("p", listOf(track("1")))
        val index = index()
        index.contains(playlist, track("1"))
        index.clear()
        assertTrue(index.knownPlaylistsWith(track("1"), listOf(playlist)).isEmpty())
        assertTrue(index().knownPlaylistsWith(track("1"), listOf(playlist)).isEmpty())
    }

    @Test
    fun brokenFileIsIgnored() = test {
        val playlist = playlist("p", listOf(track("1")))
        folder.root.resolve("index").apply { mkdirs() }.resolve("p.json").writeText("{kaputt")
        assertTrue(index().contains(playlist, track("1")))
    }
}
