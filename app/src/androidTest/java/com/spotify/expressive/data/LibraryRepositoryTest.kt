package com.spotify.expressive.data

import com.spotify.expressive.data.repository.LocalLibraryCache
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CompletableDeferred
import com.spotify.expressive.ui.navigation.PlaylistDetailRoute
import com.spotify.expressive.ui.library.PlaylistDetailViewModel
import com.spotify.expressive.domain.repository.PlaylistVersionRepository
import com.spotify.expressive.domain.repository.LibraryRepository
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelProvider
import com.spotify.expressive.SpotifyApplication
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.data.api.SpotifyApiService
import com.spotify.expressive.data.repository.CachedPlaylistIndexRepository
import com.spotify.expressive.data.repository.LocalPlaylistVersionRepository
import com.spotify.expressive.data.repository.SpotifyLibraryRepository
import com.spotify.expressive.data.repository.findPlaylistDuplicates
import com.spotify.expressive.demo.DemoData
import com.spotify.expressive.demo.DemoPlaybackController
import com.spotify.expressive.domain.model.LoadedPlaylist
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PlaylistVersion
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.TrackTransfer
import com.spotify.expressive.domain.model.PlaylistArrangement
import com.spotify.expressive.domain.model.PlaylistOrderPlan
import com.spotify.expressive.domain.model.UnplayableReason
import com.spotify.expressive.domain.model.planPlaylistOrder
import com.spotify.expressive.domain.repository.PlaylistChangedException
import com.spotify.expressive.domain.repository.ReplaceUnfinishedException
import com.spotify.expressive.domain.repository.UserMessageException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

/** Die echte Bibliothek gegen einen nachgebauten Spotify-Server, mit eigenem Zwischenspeicher neben dem der App. */
@RunWith(AndroidJUnit4::class)
class LibraryRepositoryTest {

    private val context = IsolatedContext(InstrumentationRegistry.getInstrumentation().targetContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = FakeSpotify()
    private val json = Json { ignoreUnknownKeys = true }
    private val directory = File(context.cacheDir, "test_playlist_index")
    private val pageStore = ViewModelStore()

    @Before
    fun setUp() {
        QuotaManager.clear()
        context.deleteAll()
        directory.deleteRecursively()
    }

    @After
    fun tearDown() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { pageStore.clear() }
        scope.cancel()
        context.deleteAll()
        directory.deleteRecursively()
        QuotaManager.clear()
    }

    private fun library() = SpotifyLibraryRepository(
        context = context,
        api = Retrofit.Builder()
            .baseUrl("https://api.spotify.com/v1/")
            .client(OkHttpClient.Builder().addInterceptor(server).build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(SpotifyApiService::class.java),
        playbackController = DemoPlaybackController(DemoData(context), scope),
        appScope = scope,
    )

    private fun indexOf(library: SpotifyLibraryRepository) =
        CachedPlaylistIndexRepository(library, directory, json, scope, searchPauseMs = 1L).also { Thread.sleep(200L) }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(30_000L) { block() } }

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

    private suspend fun SpotifyLibraryRepository.listed(id: String): Playlist =
        playlists(offset = 0, limit = 50).getOrThrow().items.first { it.id == id }

    private suspend fun CachedPlaylistIndexRepository.contains(playlist: Playlist, id: String) =
        findExisting(playlist, listOf(track(id))).getOrThrow().isNotEmpty()

    private suspend fun eventually(what: String, condition: suspend () -> Boolean) {
        repeat(300) {
            if (condition()) return
            delay(10L)
        }
        throw AssertionError(what)
    }

    @Test
    fun shortRequestFromHomeDoesNotHideTheOtherPlaylists() = test {
        repeat(70) { server.playlists["p$it"] = mutableListOf("x$it") }
        val library = library()
        library.playlists(limit = 20).getOrThrow()
        val first = library.playlists(offset = 0, limit = 50).getOrThrow()
        assertEquals(50, first.items.size)
        assertEquals(50, first.nextOffset)
        assertEquals("beide kommen mit einer Abfrage aus", 1, server.count("GET me/playlists"))
        assertNull(library.playlists(offset = 50, limit = 50).getOrThrow().nextOffset)

        val result = indexOf(library).searchPlaylistsWith(track("x65")).toList().last()
        assertEquals(listOf("p65"), result.matches.map { it.id })
        assertEquals(70, result.totalCount)
        assertNull(result.error)
    }

    /** Für das Widget: Es zeigt auch Playlists weit hinten in der Liste, fragt aber nie selbst nach. */
    @Test
    fun everyPlaylistOnceLoadedStaysKnownAfterARestart() = test {
        repeat(70) { server.playlists["p$it"] = mutableListOf() }
        val all = server.playlists.keys.toSet()
        fun SpotifyLibraryRepository.known() = knownPlaylists.value?.map { it.id }?.toSet()
        library().apply {
            eventually("leerer Anfang") { known() == emptySet<String>() }
            playlists().getOrThrow()
            assertEquals(50, known()?.size)
            playlists(offset = 50, limit = 50).getOrThrow()
            assertEquals(all, known())
        }
        eventually("gemerkt") { LocalLibraryCache(context).loadKnownPlaylists().size == 70 }
        val requests = server.count("GET me/playlists")
        val restarted = library()
        eventually("nach dem Neustart") { restarted.known() == all }
        assertEquals(requests, server.count("GET me/playlists"))

        server.playlists.remove("p65")
        restarted.playlists().getOrThrow()
        assertEquals("Ob sie fehlt, zeigt erst die ganze Liste", all, restarted.known())
        restarted.playlists(offset = 50, limit = 50).getOrThrow()
        assertEquals(all - "p65", restarted.known())
    }

    @Test
    fun offlineListSaysThatItIsOnlyTheOldState() = test {
        repeat(70) { server.playlists["p$it"] = mutableListOf() }
        library().apply {
            playlists().getOrThrow()
            currentUser().getOrThrow()
            server.isDown = true
            invalidatePlaylistCache("p0")
            val page = playlists().getOrThrow()
            assertEquals(50, page.nextOffset)
            assertTrue(page.fallbackReason is IOException)
        }
        // Nach einem Neustart ist auch die Folgeseite unbekannt
        val restarted = library()
        assertEquals(50, restarted.playlists().getOrThrow().items.size)
        val result = indexOf(restarted).searchPlaylistsWith(track("x")).toList().last()
        assertTrue("sonst stünde dort „in keiner“", result.error is IOException)
        assertNull(result.isLiked)
    }

    @Test
    fun lostAnswerWhileAddingIsNoticedOnTheNextTry() = test {
        server.playlists["p"] = mutableListOf("a")
        val library = library()
        val index = indexOf(library)
        val playlist = library.listed("p")
        assertFalse(index.contains(playlist, "b"))

        server.losesAnswerOf = { it == 1 }
        assertTrue(library.addTrackToPlaylist("p", track("b").uri, track("b")).isFailure)
        eventually("Song angekommen, aber nicht erkannt") { index.contains(playlist, "b") }
    }

    @Test
    fun partlyAddedSelectionIsNoticedOnTheNextTry() = test {
        server.playlists["p"] = mutableListOf("a")
        val library = library()
        val index = indexOf(library)
        val playlist = library.listed("p")
        assertFalse(index.contains(playlist, "n0"))

        server.rejects = { it == 2 }
        assertTrue(library.addTracksToPlaylistBatch("p", List(100) { track("n$it") }).isFailure)
        assertEquals(91, server.playlists.getValue("p").size)
        eventually("erster Teil nicht erkannt") { index.contains(playlist, "n0") }
        assertFalse(index.contains(playlist, "n95"))
    }

    @Test
    fun ownChangesNeedNoReloadingUntilSomeoneElseChangesThePlaylist() = test {
        server.playlists["p"] = mutableListOf("a", "b")
        val library = library()
        val index = indexOf(library)
        assertFalse(index.contains(library.listed("p"), "c"))

        library.addTrackToPlaylist("p", track("c").uri, track("c")).getOrThrow()
        eventually("eigener Song") { index.contains(library.listed("p"), "c") }
        library.removeTrackFromPlaylist("p", track("a").uri).getOrThrow()
        eventually("entfernter Song") { !index.contains(library.listed("p"), "a") }
        assertEquals("nur einmal geladen", 1, server.count("GET playlists/p/items"))

        // Am PC „b“ gegen „d“ getauscht; die App sieht den neuen Stand und ändert danach selbst
        server.change("p") { remove("b"); add("d") }
        library.invalidatePlaylistCache("p")
        library.listed("p")
        library.addTrackToPlaylist("p", track("e").uri, track("e")).getOrThrow()
        eventually("getauschter Song") { index.contains(library.listed("p"), "d") }
        assertFalse(index.contains(library.listed("p"), "b"))
    }

    @Test
    fun earlierVersionBringsBackEverySongThatStillExists() = test {
        val songs = List(230) { "x$it" }
        server.playlists["p"] = songs.toMutableList()
        val library = library()
        val versions = LocalPlaylistVersionRepository(library, directory, json, scope, pauseMs = 1L, settleMs = 1L)
        versions.remember(
            LoadedPlaylist(
                playlist = library.listed("p"),
                tracks = songs.map(::track),
                receivedCount = 230,
                reportedCount = 230,
                hasGaps = false,
                accountId = "ich",
                startedAt = System.currentTimeMillis(),
            ),
        )
        val version = versions.versions("p").first().single()

        val removed = songs.take(40) + songs.takeLast(90)
        library.removeTracksFromPlaylistBatch("p", removed.map { "spotify:track:$it" }, null).getOrThrow()
        server.unknownSongs += "x3"
        assertEquals(TrackTransfer(130, 129, rejectedCount = 1), versions.addMissingTracks("p", version).getOrThrow())
        val expected = songs - removed.toSet() + (removed - "x3")
        assertEquals(expected, server.playlists.getValue("p"))
        assertEquals(
            "Gerade entfernte und wieder hinzugefügte Songs sind sofort sichtbar",
            expected.takeLast(30),
            library.playlistTracks("p", offset = 199, limit = 100, forceRefresh = true).getOrThrow().items.map { it.id },
        )
        val secondAttempt = versions.addMissingTracks("p", version).getOrThrow()
        assertEquals("Nur der abgelehnte fehlt noch", TrackTransfer(1, 0, rejectedCount = 1), secondAttempt)
        assertEquals(expected, server.playlists.getValue("p"))

        val copy = versions.createPlaylistFrom(version, "Alt").getOrThrow()
        assertEquals(TrackTransfer(230, 229, rejectedCount = 1), copy.transfer)
        assertEquals(songs - "x3", server.playlists.getValue("neu"))
        assertEquals("Das Original bleibt unverändert", expected, server.playlists.getValue("p"))
    }

    @Test
    fun lostAnswerWhileRestoringDoublesNothing() = test {
        val songs = List(200) { "x$it" }
        server.playlists["p"] = songs.toMutableList()
        val library = library()
        val versions = LocalPlaylistVersionRepository(library, directory, json, scope, pauseMs = 1L, settleMs = 1L)
        val version = PlaylistVersion(1L, 0L, "p", null, songs.map(::track))
        server.change("p") { clear() }

        server.losesAnswerOf = { it == 2 }
        val interrupted = versions.addMissingTracks("p", version).getOrThrow()
        assertEquals(90, interrupted.addedCount)
        assertTrue(interrupted.error is IOException)
        versions.addMissingTracks("p", version).getOrThrow()
        assertEquals(songs, server.playlists.getValue("p"))
    }

    @Test
    fun albumPageFollowsTheComparedList() = test {
        server.albums += listOf("a", "b")
        val library = library()
        val changes = CopyOnWriteArrayList<Pair<String, Boolean>>()
        val collector = launch(Dispatchers.Default) { library.albumSavedChanges.collect { changes += it } }
        delay(100L)
        assertTrue(library.isAlbumSaved("a").getOrThrow())
        assertFalse(library.isAlbumSaved("c").getOrThrow())

        // Auf dem PC „a“ entfernt und „c“ gespeichert
        server.albums.apply { clear(); addAll(listOf("c", "b")) }
        library.refreshSavedAlbums(force = true).getOrThrow()
        assertEquals(listOf("c", "b"), library.savedAlbums.value.map { it.id })
        assertFalse(library.isAlbumSaved("a").getOrThrow())
        assertTrue(library.isAlbumSaved("c").getOrThrow())
        eventually("offene Albumseiten erfahren es") { changes.toSet() == setOf("a" to false, "c" to true) }
        assertEquals("ohne weitere Abfrage", 2, server.count("GET me/library/contains"))
        collector.cancel()
    }

    /** Die Seite der Playlist „p“ ohne Oberfläche, fertig geladen. Wer [pageStore] leert, verlässt sie. */
    private suspend fun openPage(library: LibraryRepository, versions: PlaylistVersionRepository? = null): PlaylistDetailViewModel {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SpotifyApplication
        val factory = PlaylistDetailViewModel.factory(
            route = PlaylistDetailRoute("p"),
            libraryRepository = library,
            settingsRepository = app.container.settingsRepository,
            playlistVersionRepository = versions,
        )
        val page = withContext(Dispatchers.Main) { ViewModelProvider(pageStore, factory)[PlaylistDetailViewModel::class.java] }
        eventually("geladen") { page.uiState.value.run { !isLoading && !isLoadingMoreTracks && tracks.isNotEmpty() } }
        return page
    }

    /** Entfernt Songs über die Mehrfachauswahl und liefert, was „Rückgängig“ dafür bekommt. */
    private suspend fun PlaylistDetailViewModel.removeSongs(vararg ids: String): List<Pair<Int, Track>> {
        val removed = CompletableDeferred<List<Pair<Int, Track>>>()
        withContext(Dispatchers.Main) {
            removeSelectedTracks(
                tracksToRemove = uiState.value.tracks.filter { it.id in ids },
                onDone = { removed.complete(it) },
                onError = { removed.completeExceptionally(AssertionError(it)) },
            )
        }
        return removed.await()
    }

    private fun versionsOf(library: LibraryRepository) = LocalPlaylistVersionRepository(library, directory, json, scope, pauseMs = 1L, settleMs = 1L)

    /** Öffnet die Playlist wie die App und liefert die IDs der angezeigten Songs. */
    private suspend fun SpotifyLibraryRepository.shown(id: String): List<String> {
        val shown = mutableListOf<String>()
        var offset: Int? = 0
        while (offset != null) {
            val page = playlistTracks(id, offset = offset, limit = 100, forceRefresh = true).getOrThrow()
            shown += page.items.map { it.id }
            offset = page.nextOffset
        }
        return shown
    }

    private suspend fun SpotifyLibraryRepository.planByName(id: String): PlaylistOrderPlan =
        planPlaylistOrder(id, playlistArrangement(id).getOrThrow()) { songs -> songs.indices.sortedBy { songs[it].name } }

    /** Zeichnet auf, was nach dem Ordnen gemeldet wird. */
    private fun CoroutineScope.recordOrderEvents(library: SpotifyLibraryRepository): Pair<MutableList<PlaylistArrangement?>, MutableList<String>> {
        val arranged = CopyOnWriteArrayList<PlaylistArrangement?>()
        val changes = CopyOnWriteArrayList<String>()
        launch(Dispatchers.Unconfined) { library.arrangedPlaylists.collect { arranged += it.second } }
        launch(Dispatchers.Unconfined) { library.playlistChanges.collect { changes += it.second } }
        return arranged to changes
    }

    @Test
    fun hiddenEntriesDoNotShiftTheMovedSong() = test {
        server.playlists["p"] = mutableListOf("a", "~datei", "b", EMPTY, "c", "d")
        val library = library()
        assertEquals(listOf("a", "b", "c", "d"), library.shown("p"))

        library.reorderPlaylistTrack("p", fromIndex = 3, toIndex = 1).getOrThrow()
        assertEquals(listOf("a", "~datei", "d", "b", EMPTY, "c"), server.playlists["p"])
        library.reorderPlaylistTrack("p", fromIndex = 0, toIndex = 2).getOrThrow()
        assertEquals(listOf("~datei", "d", "b", "a", EMPTY, "c"), server.playlists["p"])
        assertEquals("einmal anzeigen, einmal nachsehen", 2, server.count("GET playlists/p/items"))
        assertEquals(listOf("d", "b", "a", "c"), library.shown("p"))
    }

    @Test
    fun playlistWithoutHiddenEntriesNeedsNoExtraRequest() = test {
        server.playlists["p"] = mutableListOf("a", "b", "c")
        val library = library()
        library.shown("p")
        library.reorderPlaylistTrack("p", fromIndex = 0, toIndex = 2).getOrThrow()
        library.addTrackToPlaylist("p", track("d").uri, track("d"), position = 1).getOrThrow()
        assertEquals(listOf("b", "d", "c", "a"), server.playlists["p"])
        assertEquals(1, server.count("GET playlists/p"))
    }

    @Test
    fun songReturnsToItsPlaceNextToHiddenEntries() = test {
        server.playlists["p"] = mutableListOf("a", "~datei", "b", EMPTY)
        val library = library()
        library.shown("p")
        library.addTrackToPlaylist("p", track("c").uri, track("c"), position = 1).getOrThrow()
        assertEquals(listOf("a", "~datei", "c", "b", EMPTY), server.playlists["p"])
        // Gleich der nächste Song, ohne noch einmal zu laden
        library.addTrackToPlaylist("p", track("d").uri, track("d"), position = 2).getOrThrow()
        assertEquals(listOf("a", "~datei", "c", "d", "b", EMPTY), server.playlists["p"])
        assertEquals(2, server.count("GET playlists/p/items"))
    }

    @Test
    fun onlyTheLaterCopiesAreRemoved() = test {
        server.playlists["p"] = mutableListOf("a", "~datei", "b", EMPTY, "a", "c", "b", "a")
        val library = library()
        val shown = library.shown("p").map(::track)
        library.removeDuplicateTrackPositions("p", findPlaylistDuplicates(shown)).getOrThrow()
        assertEquals(listOf("a", "~datei", "b", EMPTY, "c"), server.playlists["p"])
    }

    @Test
    fun manyCopiesNeedSeveralRequestsAndStillHitTheRightPlaces() = test {
        val songs = List(30) { "s$it" }
        server.playlists["p"] = (songs + List(200) { songs[it % 30] } + "ende").toMutableList()
        val library = library()
        val shown = library.shown("p").map(::track)
        library.removeDuplicateTrackPositions("p", findPlaylistDuplicates(shown).filter { it.track.id.startsWith("s") }).getOrThrow()
        assertEquals(songs + "ende", server.playlists["p"])
        assertEquals(3, server.count("DELETE playlists/p"))
    }

    @Test
    fun orderIsSavedByMovingOnly() = test {
        server.playlists["p"] = mutableListOf("d", "~datei", "a", "b", "a", EMPTY, "c")
        val library = library()
        val (arranged, changes) = recordOrderEvents(library)
        val plan = library.planByName("p")
        val steps = CopyOnWriteArrayList<Pair<Int, Int>>()
        library.savePlaylistOrder(plan) { done, total -> steps += done to total }.getOrThrow()

        val sorted = listOf("a", "a", "b", "c", "d", "~datei", EMPTY)
        assertEquals(sorted, server.playlists["p"])
        assertEquals(plan.moves.size, server.moveSnapshots.size)
        assertEquals("jeder Schritt baut auf der letzten Antwort auf", List(plan.moves.size) { "p-$it" }, server.moveSnapshots.toList())
        assertEquals(plan.moves.size to plan.moves.size, steps.last())
        assertEquals("nur einmal am Ende", listOf("arranged"), changes)
        assertEquals(listOf("a", "a", "b", "c", "d"), arranged.single()?.entries?.mapNotNull { it.track?.id })
        assertEquals("p-${plan.moves.size}", arranged.single()?.snapshotId)
        assertTrue("danach wieder frei", library.addTrackToPlaylist("p", track("z").uri, track("z")).isSuccess)
        coroutineContext.cancelChildren()
    }

    @Test
    fun lostAnswerWhileSortingIsNotRepeatedBlindly() = test {
        server.playlists["p"] = mutableListOf("e", "d", "c", "b", "a")
        val library = library()
        val plan = library.planByName("p")
        server.losesAnswerOfMove = { it == 2 }
        library.savePlaylistOrder(plan) { _, _ -> }.getOrThrow()
        assertEquals(listOf("a", "b", "c", "d", "e"), server.playlists["p"])
        assertEquals("kein Schritt doppelt", plan.moves.size, server.moveSnapshots.size)
    }

    @Test
    fun sortingThatFailsTwiceStopsAndCanBeFinishedLater() = test {
        server.playlists["p"] = mutableListOf("e", "~datei", "d", "c", "b", "a")
        val library = library()
        val (arranged, changes) = recordOrderEvents(library)
        val plan = library.planByName("p")
        server.losesAnswerOfMove = { it == 1 }
        server.losesMove = { it == 3 }
        assertTrue(library.savePlaylistOrder(plan) { _, _ -> }.exceptionOrNull() is IOException)
        assertEquals("es fehlt nichts", setOf("a", "b", "c", "d", "e", "~datei"), server.playlists["p"]?.toSet())
        assertEquals(6, server.playlists["p"]?.size)
        assertEquals(listOf<PlaylistArrangement?>(null), arranged)
        assertEquals(listOf("arranged"), changes)

        server.losesMove = { false }
        library.savePlaylistOrder(library.planByName("p")) { _, _ -> }.getOrThrow()
        assertEquals(listOf("a", "b", "c", "d", "e", "~datei"), server.playlists["p"])
        coroutineContext.cancelChildren()
    }

    @Test
    fun cancelledSortingLosesNothing() = test {
        server.playlists["p"] = MutableList(20) { "s${'t' - it}" }
        val before = server.playlists.getValue("p").sorted()
        val library = library()
        val (arranged, changes) = recordOrderEvents(library)
        val plan = library.planByName("p")
        val steps = CopyOnWriteArrayList<Int>()
        val run = launch(Dispatchers.Default) { library.savePlaylistOrder(plan) { done, _ -> steps += done } }
        eventually("erste Schritte") { steps.size >= 2 }
        assertTrue("währenddessen gesperrt", library.addTrackToPlaylist("p", track("z").uri, track("z")).exceptionOrNull() is UserMessageException)
        run.cancelAndJoin()
        assertEquals(before, server.playlists.getValue("p").sorted())
        assertTrue(server.moveSnapshots.size < plan.moves.size)
        assertEquals(listOf<PlaylistArrangement?>(null), arranged)
        assertEquals(listOf("arranged"), changes)
        library.addTrackToPlaylist("p", track("z").uri, track("z")).getOrThrow()
        coroutineContext.cancelChildren()
    }

    @Test
    fun cancellingDuringTheLastStepStillCountsAsSaved() = test {
        server.playlists["p"] = mutableListOf("c", "a", "b")
        val library = library()
        val (arranged, _) = recordOrderEvents(library)
        val plan = library.planByName("p")
        var result: Result<Unit>? = null
        val run = launch(Dispatchers.Default, CoroutineStart.LAZY) { result = library.savePlaylistOrder(plan) { _, _ -> } }
        server.losesMove = { number -> if (number == plan.moves.size) run.cancel(); false }
        run.join()
        assertTrue(run.isCancelled)
        assertEquals(Result.success(Unit), result)
        assertEquals(listOf("a", "b", "c"), server.playlists["p"])
        assertEquals(1, arranged.filterNotNull().size)
        coroutineContext.cancelChildren()
    }

    @Test
    fun playlistChangedAfterTheQuestionIsNotSorted() = test {
        server.playlists["p"] = mutableListOf("c", "b", "a")
        val library = library()
        val plan = library.planByName("p")
        server.change("p") { add("vom PC") }
        assertTrue(library.savePlaylistOrder(plan) { _, _ -> }.exceptionOrNull() is PlaylistChangedException)
        assertEquals(listOf("c", "b", "a", "vom PC"), server.playlists["p"])
        assertEquals(0, server.moveSnapshots.size)
    }

    @Test
    fun refusedQuotaStopsSortingAtOnce() = test {
        server.playlists["p"] = mutableListOf("d", "c", "b", "a")
        val library = library()
        val plan = library.planByName("p")
        server.refusesMoveWith = { if (it == 2) 429 else null }
        assertTrue(library.savePlaylistOrder(plan) { _, _ -> }.isFailure)
        assertEquals(2, server.moveSnapshots.size)
        assertEquals(setOf("a", "b", "c", "d"), server.playlists["p"]?.toSet())
    }

    @Test
    fun pagesLoadedWhileSortingAreNotTakenForTheWholePlaylist() = test {
        // Sechzehn Songs vom Anfang stehen am Ende: Jeder Schritt schiebt einen über die Seitengrenze
        val sorted = List(150) { "s${100 + it}" }
        val early = List(16) { sorted[it * 5] }
        server.playlists["p"] = (sorted - early.toSet() + early).toMutableList()
        val library = library()
        val versions = versionsOf(library)
        val plan = library.planByName("p")
        val steps = CopyOnWriteArrayList<Int>()
        val run = launch(Dispatchers.Default) { library.savePlaylistOrder(plan) { done, _ -> steps += done }.getOrThrow() }
        eventually("erster Schritt") { steps.isNotEmpty() }
        val page = openPage(library, versions)
        val first = library.playlistTracks("p", offset = 0, limit = 100, forceRefresh = true).getOrThrow()
        val seen = steps.size
        eventually("nächster Schritt") { steps.size > seen }
        val second = library.playlistTracks("p", offset = 100, limit = 100, forceRefresh = true).getOrThrow()

        val ids = (first.items + second.items).map { it.id }
        assertEquals("die Anzahl stimmt", 150, ids.size)
        assertTrue("trotzdem fehlt ein Song", ids.toSet().size < 150)
        assertTrue("und das ist zu erkennen", listOf(first, second).all { it.fallbackReason is UserMessageException })
        assertFalse(page.uiState.value.isContentConfirmed)

        run.join()
        eventually("sortiert und vollständig") { page.uiState.value.run { isContentConfirmed && originalTracks.map { it.id } == sorted } }
        assertEquals("kein halb sortierter Stand", emptyList<PlaylistVersion>(), versions.versions("p").first())
        assertNull(library.playlistTracks("p", offset = 0, limit = 100, forceRefresh = true).getOrThrow().fallbackReason)
    }

    @Test
    fun playlistBeingSortedIsNotMergedWithMissingSongs() = test {
        server.playlists["p"] = MutableList(150) { "s${249 - it}" }
        val library = library()
        val plan = library.planByName("p")
        val steps = CopyOnWriteArrayList<Int>()
        val run = launch(Dispatchers.Default) { library.savePlaylistOrder(plan) { done, _ -> steps += done } }
        eventually("erster Schritt") { steps.isNotEmpty() }
        val merged = library.mergePlaylists(targetPlaylistId = null, newPlaylistName = "Neu", baseTracks = emptyList(), otherPlaylistId = "p")
        assertTrue("$merged", merged.exceptionOrNull() is UserMessageException)
        assertNull("nichts angelegt", server.playlists["neu"])

        run.cancelAndJoin()
        library.mergePlaylists(targetPlaylistId = null, newPlaylistName = "Neu", baseTracks = emptyList(), otherPlaylistId = "p").getOrThrow()
        assertEquals(150, server.playlists.getValue("neu").toSet().size)
    }

    @Test
    fun hugePlaylistIsMergedAndCopiedWithEverySong() = test {
        val songs = List(1_250) { "s$it" }
        server.playlists["p"] = songs.toMutableList()
        val library = library()
        val shown = listOf(track("s3"), track("x"))
        library.mergePlaylists(targetPlaylistId = null, newPlaylistName = "Neu", baseTracks = shown, otherPlaylistId = "p").getOrThrow()
        assertEquals(listOf("s3", "x") + (songs - "s3"), server.playlists["neu"])

        val copy = library.copyPlaylistAndAddTrack(library.listed("p"), "spotify:track:y", null).getOrThrow()
        assertEquals(songs + "y", server.playlists["neu"])
        assertEquals(1_251, copy.trackCount)
    }

    @Test
    fun nothingIsCreatedFromAPlaylistThatCannotBeLoadedCompletely() = test {
        server.playlists["p"] = MutableList(150) { "s$it" }
        server.refusesSongsFrom = 100
        val library = library()
        val merged = library.mergePlaylists(targetPlaylistId = null, newPlaylistName = "Neu", baseTracks = emptyList(), otherPlaylistId = "p")
        assertTrue("$merged", merged.isFailure)
        val copied = library.copyPlaylistAndAddTrack(library.listed("p"), "spotify:track:y", null)
        assertTrue("$copied", copied.isFailure)
        assertNull("nichts angelegt", server.playlists["neu"])
    }

    @Test
    fun undoBringsEverySongBackEvenAfterThePageIsClosed() = test {
        server.playlists["p"] = mutableListOf("a", "~datei", "b", EMPTY, "c", "d")
        val page = openPage(library())
        val removed = page.removeSongs("a", "c", "d")
        assertEquals(listOf("~datei", "b", EMPTY), server.playlists["p"])

        // Die Meldung mit „Rückgängig“ steht noch, wenn die Seite schon zu ist
        withContext(Dispatchers.Main) { pageStore.clear() }
        val undo = launch(Dispatchers.Main) { page.undoRemoveTracks(removed) { throw AssertionError(it) } }
        eventually("erster Song") { server.playlists.getValue("p").size > 3 }
        undo.cancelAndJoin()
        assertEquals(listOf("~datei", "a", "b", EMPTY, "c", "d"), server.playlists["p"])
    }

    @Test
    fun undoThatFailsSaysSoAndShowsTheTruth() = test {
        server.playlists["p"] = mutableListOf("a", "b", "c")
        val page = openPage(library())
        val removed = page.removeSongs("b")
        server.rejects = { true }
        var message: String? = null
        withContext(Dispatchers.Main) { page.undoRemoveTracks(removed) { message = it } }
        assertFalse(message.isNullOrBlank())
        assertEquals(listOf("a", "c"), page.uiState.value.tracks.map { it.id })
    }

    @Test
    fun undoLeavesNoHalfRestoredVersions() = test {
        server.playlists["p"] = mutableListOf("a", "b", "c", "d", "e")
        val library = library()
        // So langsam, dass die Seite nach jedem Song einmal fertig lädt
        val slow = object : LibraryRepository by library {
            override suspend fun addTrackToPlaylist(playlistId: String, trackUri: String, track: Track?, position: Int?): Result<Unit> {
                delay(500L)
                return library.addTrackToPlaylist(playlistId, trackUri, track, position)
            }
        }
        val versions = versionsOf(library)
        val page = openPage(slow, versions)
        eventually("gemerkt") { versions.versions("p").first().size == 1 }
        val removed = page.removeSongs("b", "c", "d")
        withContext(Dispatchers.Main) { page.undoRemoveTracks(removed) { throw AssertionError(it) } }
        delay(500L)
        eventually("wieder geladen") { page.uiState.value.run { isContentConfirmed && tracks.size == 5 } }
        assertEquals(listOf("a", "b", "c", "d", "e"), server.playlists["p"])
        assertEquals("nur der Stand vom Öffnen", 1, versions.versions("p").first().size)
    }

    @Test
    fun songsCanStillBeMovedAfterManyRemovals() = test {
        server.playlists["p"] = MutableList(30) { "s$it" }
        val page = openPage(library())
        repeat(25) { done ->
            withContext(Dispatchers.Main) { page.removeTrackFromPlaylist(page.uiState.value.tracks.first()) { _, _ -> } }
            eventually("Song entfernt") { server.playlists.getValue("p").size == 29 - done }
        }
        var problem: String? = null
        withContext(Dispatchers.Main) { page.reorderTrack(fromIndex = 0, toIndex = 1) { problem = it } }
        eventually("Antwort") { problem != null || server.playlists.getValue("p").first() == "s26" }
        assertNull(problem)
        assertEquals(listOf("s26", "s25", "s27", "s28", "s29"), server.playlists["p"])
    }

    @Test
    fun unplayableSongsAreFoundUnderTheirOwnAddress() = test {
        server.playlists["p"] = mutableListOf("a", "weg", "~datei", EMPTY, "ersetzt", "b")
        server.unplayable = mapOf("weg" to "market", "ersetzt" to "explicit")
        server.linkedAs = mapOf("ersetzt" to "anderes")
        val library = library()
        val check = library.checkPlayability("p").toList().last()
        assertEquals(
            listOf("spotify:track:weg" to UnplayableReason.MARKET, "spotify:track:ersetzt" to UnplayableReason.EXPLICIT),
            check.unplayable.map { it.track.uri to it.reason },
        )
        assertEquals(4, check.songCount)
        assertEquals(1, check.emptyCount)
        assertEquals(0, check.unknownCount)
        assertTrue(server.markets.single()?.length == 2)

        library.shown("p")
        assertNull("normales Laden bleibt ohne Land", server.markets.last())
    }

    @Test
    fun rejectedCountryDoesNotStopTheCheck() = test {
        server.liked += List(60) { "s$it" }
        server.rejectsMarket = true
        val check = library().checkPlayability(null).toList().last()
        assertNull(check.error)
        assertEquals(60, check.songCount)
        assertEquals("ohne Land keine Angaben", 60, check.unknownCount)
        assertEquals(1, server.markets.count { it != null })
    }

    @Test
    fun songIsReplacedAtEveryPlaceItHad() = test {
        server.playlists["p"] = mutableListOf("a", "~datei", "alt", "b", EMPTY, "alt")
        val library = library()
        val (_, changes) = recordOrderEvents(library)
        library.replaceTrack("p", "spotify:track:alt", track("neu")).getOrThrow()
        assertEquals(listOf("a", "~datei", "neu", "b", EMPTY, "neu"), server.playlists["p"])
        assertEquals(listOf("batch_replace"), changes)
        coroutineContext.cancelChildren()
    }

    @Test
    fun oldSongStaysUntilTheNewOneIsIn() = test {
        server.playlists["p"] = mutableListOf("a", "alt", "b")
        val library = library()
        server.refusesRemoval = true
        val error = library.replaceTrack("p", "spotify:track:alt", track("neu")).exceptionOrNull() as ReplaceUnfinishedException
        assertTrue(error.isInserted)
        assertEquals(listOf("a", "neu", "alt", "b"), server.playlists["p"])

        server.playlists["q"] = mutableListOf("a", "alt", "b")
        server.losesAnswerOf = { true }
        val unclear = library.replaceTrack("q", "spotify:track:alt", track("neu")).exceptionOrNull() as ReplaceUnfinishedException
        assertFalse(unclear.isInserted)
        assertTrue("der alte ist noch da", "alt" in server.playlists.getValue("q"))

        server.playlists["r"] = mutableListOf("a", "alt")
        server.losesAnswerOf = { false }
        server.rejects = { true }
        server.rejectionCode = 403
        val refused = library.replaceTrack("r", "spotify:track:alt", track("neu")).exceptionOrNull()
        assertTrue("$refused", refused is HttpException)
        assertEquals(listOf("a", "alt"), server.playlists["r"])
    }

    @Test
    fun likedSongIsReplacedOnlyAfterTheNewOneIsSaved() = test {
        server.liked += listOf("alt", "b")
        val library = library()
        server.refusesRemoval = true
        val error = library.replaceTrack(null, "spotify:track:alt", track("neu")).exceptionOrNull()
        assertTrue((error as ReplaceUnfinishedException).isInserted)
        assertEquals(setOf("alt", "b", "neu"), server.liked)
        server.refusesRemoval = false
        library.replaceTrack(null, "spotify:track:alt", track("neu")).getOrThrow()
        assertEquals(setOf("b", "neu"), server.liked)
    }

    @Test
    fun unknownHeartStaysUnknown() = test {
        val library = library()
        server.isDown = true
        assertNull(library.isLikedOrUnknown("x"))
        assertEquals("für alle anderen wie bisher", listOf(false), library.isLiked(listOf("x")).getOrThrow())
        server.isDown = false
        assertEquals(false, library.isLikedOrUnknown("x"))
        server.liked += "y"
        assertEquals(true, library.isLikedOrUnknown("y"))
    }
}

/** Legt alle Einstellungen unter eigenem Namen ab, damit der Test die Daten der App nicht berührt. */
private class IsolatedContext(base: Context) : ContextWrapper(base) {
    private val names = HashSet<String>()

    override fun getApplicationContext(): Context = this

    /** Ohne Auskunft über das Netz fragt die Bibliothek immer den Server, auch wenn der Emulator gerade offline ist. */
    override fun getSystemService(name: String): Any? = if (name == CONNECTIVITY_SERVICE) null else super.getSystemService(name)
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
        super.getSharedPreferences("test_$name".also(names::add), mode)

    fun deleteAll() = names.forEach { baseContext.deleteSharedPreferences(it) }
}

/** Ein Eintrag, den Spotify selbst nicht mehr kennt. */
private const val EMPTY = "-"

/** Gerade so viel Spotify, wie diese Tests brauchen. In den Playlists stehen Song-IDs, mit „~“ davor lokale Dateien. */
private class FakeSpotify : Interceptor {
    val playlists = LinkedHashMap<String, MutableList<String>>()
    val albums = CopyOnWriteArrayList<String>()
    val liked = LinkedHashSet<String>()

    /** Nicht abspielbare Songs mit Grund; die Auskunft gibt es nur mit Land. */
    var unplayable = emptyMap<String, String>()

    /** Songs, für die Spotify mit Land ein anderes Exemplar liefert. */
    var linkedAs = emptyMap<String, String>()
    var rejectsMarket = false
    val markets = CopyOnWriteArrayList<String?>()

    /** Verschiebungen nach laufender Nummer: gar nicht erst ankommen, ohne Antwort bleiben oder abgelehnt werden. */
    var losesMove: (Int) -> Boolean = { false }
    var losesAnswerOfMove: (Int) -> Boolean = { false }
    var refusesMoveWith: (Int) -> Int? = { null }
    val moveSnapshots = CopyOnWriteArrayList<String?>()
    var refusesRemoval = false

    /** Ab diesem Platz gibt es keine Songs mehr, sondern nur noch einen Fehler. */
    var refusesSongsFrom = Int.MAX_VALUE

    @Volatile
    var isDown = false

    /** Beide bekommen die laufende Nummer des Hinzufügens: Annehmen und trotzdem abbrechen, oder gleich ablehnen. */
    var losesAnswerOf: (Int) -> Boolean = { false }
    var rejects: (Int) -> Boolean = { false }
    var rejectionCode = 500

    /** Gibt es bei Spotify nicht mehr; ein einziger davon lässt das ganze Paket scheitern. */
    val unknownSongs = HashSet<String>()

    private val versions = HashMap<String, Int>()
    private val requests = CopyOnWriteArrayList<String>()
    private var additions = 0

    fun count(start: String) = requests.count { it.startsWith(start) }

    fun change(id: String, change: MutableList<String>.() -> Unit) {
        playlists.getValue(id).change()
        versions[id] = (versions[id] ?: 0) + 1
    }

    @Synchronized
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val path = request.url.encodedPath.removePrefix("/v1/")
        requests += "${request.method} $path"
        if (isDown) throw IOException("offline")
        val id = path.split('/').getOrNull(1).orEmpty()
        return when {
            path == "me" -> request.answer("""{"id":"ich","display_name":"Ich"}""")
            path == "me/playlists" && request.method == "POST" -> {
                playlists["neu"] = mutableListOf()
                request.answer(playlist("neu"))
            }
            path == "me/playlists" -> request.answer(page(request, playlists.keys.map(::playlist)))
            path == "me/albums" -> request.answer(page(request, albums.map { """{"album":{"id":"$it","uri":"spotify:album:$it","name":"Album $it"}}""" }))
            path == "me/library/contains" -> request.answer(
                request.url.queryParameter("uris").orEmpty().split(',').map { it.substringAfterLast(':') }.map { it in liked || it in albums }.toString(),
            )
            path == "me/tracks" -> listOfSongs(request, liked)
            path == "me/library" -> {
                val song = request.url.queryParameter("uris").orEmpty().substringAfterLast(':')
                if (request.method == "DELETE" && refusesRemoval) return request.answer("{}", code = 500)
                if (request.method == "PUT") liked += song else liked -= song
                request.answer("{}")
            }
            path.startsWith("playlists/") && request.method == "GET" && path.endsWith("/items") ->
                listOfSongs(request, playlists.getValue(id))
            path.startsWith("playlists/") && request.method == "GET" -> request.answer(playlist(id))
            path.startsWith("playlists/") && request.method == "POST" -> {
                additions++
                if (rejects(additions)) return request.answer("{}", code = rejectionCode)
                val body = request.json()
                val added = body.getValue("uris").jsonArray.map { it.jsonPrimitive.content.substringAfterLast(':') }
                if (added.any { it in unknownSongs }) return request.answer("{}", code = 400)
                change(id) { addAll(body["position"]?.jsonPrimitive?.intOrNull ?: size, added) }
                if (losesAnswerOf(additions)) throw IOException("Antwort verloren")
                request.answer(snapshot(id))
            }
            path.startsWith("playlists/") && request.method == "PUT" -> move(request, id)
            path.startsWith("playlists/") && request.method == "DELETE" -> remove(request, id)
            else -> request.answer("{}", code = 404)
        }
    }

    private fun move(request: Request, id: String): Response {
        val body = request.json()
        check("uris" !in body) { "Ersetzen löscht alles, was nicht in der Anfrage steht" }
        moveSnapshots += body["snapshot_id"]?.jsonPrimitive?.contentOrNull
        val number = moveSnapshots.size
        refusesMoveWith(number)?.let { return request.answer("{}", code = it) }
        // Wie bei Spotify: Ein Stand, der mehr als 20 Änderungen alt ist, gilt nicht mehr
        val base = moveSnapshots.last()?.substringAfterLast('-')?.toIntOrNull()
        if (base != null && (versions[id] ?: 0) - base > 20) return request.answer("{}", code = 400)
        if (losesMove(number)) throw IOException("nie angekommen")
        val start = body.getValue("range_start").jsonPrimitive.int
        val length = body["range_length"]?.jsonPrimitive?.int ?: 1
        val insertBefore = body.getValue("insert_before").jsonPrimitive.int
        change(id) {
            val block = List(length) { removeAt(start) }
            addAll(if (insertBefore > start) insertBefore - length else insertBefore, block)
        }
        if (losesAnswerOfMove(number)) throw IOException("Antwort verloren")
        return request.answer(snapshot(id))
    }

    private fun remove(request: Request, id: String): Response {
        if (refusesRemoval) return request.answer("{}", code = 500)
        val body = request.json()
        val songs = (body["tracks"] ?: body.getValue("items")).jsonArray.map { it.jsonObject }
        val ids = songs.map { it.getValue("uri").jsonPrimitive.content.substringAfterLast(':') }
        val places = songs.flatMapIndexed { index, song ->
            song["positions"]?.jsonArray?.map { it.jsonPrimitive.int to ids[index] }.orEmpty()
        }
        if (places.any { (place, song) -> playlists.getValue(id).getOrNull(place) != song }) return request.answer("{}", code = 400)
        change(id) {
            if (places.isEmpty()) removeAll(ids) else places.map { it.first }.sortedDescending().forEach { removeAt(it) }
        }
        return request.answer(snapshot(id))
    }

    private fun listOfSongs(request: Request, songs: Collection<String>): Response {
        val market = request.url.queryParameter("market")
        markets += market
        if (market != null && rejectsMarket) return request.answer("{}", code = 400)
        if ((request.url.queryParameter("offset")?.toInt() ?: 0) >= refusesSongsFrom) return request.answer("{}", code = 500)
        return request.answer(page(request, songs.map { item(it, isForMarket = market != null) }))
    }

    private fun playlist(id: String) =
        """{"id":"$id","uri":"spotify:playlist:$id","name":"$id","owner":{"id":"ich"},"snapshot_id":"${stand(id)}","items":{"total":${playlists.getValue(id).size}}}"""

    private fun item(id: String, isForMarket: Boolean): String {
        if (id == EMPTY) return """{"item":null}"""
        if (id.startsWith("~")) {
            return """{"is_local":true,"item":{"id":null,"uri":"spotify:local:::$id:1","type":"track","name":"$id","is_local":true}}"""
        }
        val shownId = linkedAs[id]?.takeIf { isForMarket } ?: id
        val info = buildString {
            if (!isForMarket) return@buildString
            append(""","is_playable":${id !in unplayable}""")
            unplayable[id]?.let { append(""","restrictions":{"reason":"$it"}""") }
            if (shownId != id) append(""","linked_from":{"id":"$id","uri":"spotify:track:$id","type":"track"}""")
        }
        return """{"item":{"id":"$shownId","uri":"spotify:track:$shownId","type":"track","name":"Song $id","artists":[{"name":"Band"}],"duration_ms":1000$info}}"""
    }

    private fun stand(id: String) = "$id-${versions[id] ?: 0}"
    private fun snapshot(id: String) = """{"snapshot_id":"${stand(id)}"}"""

    private fun page(request: Request, all: List<String>): String {
        val offset = request.url.queryParameter("offset")?.toInt() ?: 0
        val limit = request.url.queryParameter("limit")?.toInt() ?: 20
        return """{"items":${all.drop(offset).take(limit)},"limit":$limit,"offset":$offset,"total":${all.size}}"""
    }

    private fun Request.json(): JsonObject =
        Json.parseToJsonElement(Buffer().also { body?.writeTo(it) }.readUtf8()).jsonObject

    private fun Request.answer(json: String, code: Int = 200) = Response.Builder()
        .request(this)
        .protocol(Protocol.HTTP_2)
        .code(code)
        .message(if (code == 200) "OK" else "Fehler")
        .body(json.toResponseBody("application/json".toMediaType()))
        .build()
}
