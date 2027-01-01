package com.spotify.expressive.data.repository

import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.domain.model.LoadedPlaylist
import com.spotify.expressive.domain.model.Page
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PlaylistVersion
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.TrackTransfer
import com.spotify.expressive.domain.repository.UserMessageException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

class LocalPlaylistVersionRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val library = EditableLibrary()

    @Volatile
    private var now = 1_000_000L

    @Before
    fun setUp() = QuotaManager.clear()

    @After
    fun tearDown() {
        scope.cancel()
        QuotaManager.clear()
    }

    private suspend fun repository(settleMs: Long = 0L) = LocalPlaylistVersionRepository(
        libraryRepository = library,
        directory = folder.root.resolve("versions"),
        json = Json { ignoreUnknownKeys = true },
        scope = scope,
        clock = { now },
        pauseMs = 0L,
        settleMs = settleMs,
    ).also { library.playlistChanges.subscriptionCount.first { it > 0 } }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(20_000L) { block() } }

    private fun loaded(tracks: List<Track>, accountId: String? = "me", startedAt: Long = now, reported: Int = tracks.size) =
        LoadedPlaylist(
            playlist = library.playlistOf("p", tracks),
            tracks = tracks,
            receivedCount = tracks.size,
            reportedCount = reported,
            hasGaps = false,
            accountId = accountId,
            startedAt = startedAt,
        )

    private fun version(tracks: List<Track>) =
        PlaylistVersion(id = 1, savedAt = now, name = "Sommer", snapshotId = null, tracks = tracks)

    private suspend fun LocalPlaylistVersionRepository.contents() =
        versions("p").first().map { version -> version.tracks.map { it.id } }

    @Test
    fun aVersionIsRememberedOnlyWhenTheSongsChanged() = test {
        val repository = repository()
        val (a, b, c) = tracks(3)
        repository.remember(loaded(listOf(a, b, c)))
        repository.remember(loaded(listOf(a, b, c)))
        assertEquals(listOf(listOf("0", "1", "2")), repository.contents())

        now += 5_000
        repository.remember(loaded(listOf(a, c)))
        repository.remember(loaded(listOf(c, a)))
        assertEquals(listOf(listOf("2", "0"), listOf("0", "2"), listOf("0", "1", "2")), repository.contents())
        assertEquals(now, repository.versions("p").first().first().savedAt)
        assertEquals("nach einem Neustart", repository.contents(), repository().contents())
    }

    @Test
    fun partialEmptyOrAnonymousAnswersAreNeverRemembered() = test {
        val repository = repository()
        repository.remember(loaded(tracks(100), reported = 250))
        repository.remember(loaded(emptyList(), reported = 12))
        repository.remember(loaded(tracks(3)).copy(hasGaps = true))
        repository.remember(loaded(tracks(3), accountId = null))
        assertEquals(emptyList<List<String>>(), repository.contents())

        repository.remember(loaded(emptyList()))
        assertEquals("wirklich leer", listOf(emptyList<String>()), repository.contents())
    }

    @Test
    fun simultaneousLoadsAreRecordedOneAfterTheOther() = test {
        val repository = repository()
        val contents = List(12) { index -> tracks(index + 1) }
        contents.map { tracks -> async(Dispatchers.Default) { repository.remember(loaded(tracks)) } }.awaitAll()
        assertEquals((1..12).toSet(), repository.contents().map { it.size }.toSet())
        assertEquals(12, repository.contents().size)
    }

    @Test
    fun loggingOutDeletesEverythingAndIgnoresLateLoads() = test {
        val repository = repository()
        val before = loaded(tracks(3))
        repository.remember(before)
        now += 1_000
        repository.clear()
        assertEquals(emptyList<List<String>>(), repository.contents())
        repository.remember(before)
        assertEquals("Das Laden begann vor dem Abmelden", emptyList<List<String>>(), repository.contents())

        now += 1_000
        repository.remember(loaded(tracks(2)))
        assertEquals(listOf(listOf("0", "1")), repository.contents())
    }

    @Test
    fun anotherAccountNeverSeesTheVersions() = test {
        repository().remember(loaded(tracks(3)))
        val next = repository()
        next.remember(loaded(tracks(1), accountId = "you"))
        assertEquals(listOf(listOf("0")), next.contents())
    }

    @Test
    fun onlyTrulyMissingSongsAreAddedAtTheEnd() = test {
        val (a, b, c, d, e) = tracks(5)
        library.contents["p"] = listOf(e, c)
        val repository = repository()
        val transfer = repository.addMissingTracks("p", version(listOf(a, b, a, c, d))).getOrThrow()
        assertEquals(TrackTransfer(requestedCount = 3, addedCount = 3), transfer)
        assertEquals(listOf(e, c, a, b, d), library.contents["p"])
        assertEquals("Der Inhalt vor dem Ergänzen ist gemerkt", listOf(listOf("4", "2")), repository.contents())
    }

    @Test
    fun nothingIsAddedTwiceWhileSpotifyStillAnswersWithTheOldContent() = test {
        val (a, b, c) = tracks(3)
        library.contents["p"] = listOf(a)
        library.delayedContents["p"] = listOf(a)
        val repository = repository()
        val version = version(listOf(a, b, c))
        assertEquals(2, repository.addMissingTracks("p", version).getOrThrow().addedCount)
        assertEquals(TrackTransfer(0, 0), repository.addMissingTracks("p", version).getOrThrow())
        assertEquals(listOf(a, b, c), library.contents["p"])
    }

    @Test
    fun aSongRemovedAgainCanBeAddedAgain() = test {
        val (a, b) = tracks(2)
        library.contents["p"] = listOf(a)
        val repository = repository()
        val version = version(listOf(a, b))
        repository.addMissingTracks("p", version).getOrThrow()
        library.contents["p"] = listOf(a)
        library.playlistChanges.emit("p" to "-${b.uri}")
        repeat(200) {
            if (repository.addMissingTracks("p", version).getOrThrow().addedCount == 1) return@test
            kotlinx.coroutines.delay(5L)
        }
        throw AssertionError("Der entfernte Song gilt weiter als vorhanden")
    }

    @Test
    fun twoRestorationsAtTheSameTimeDoNotDoubleAnything() = test {
        val all = tracks(150)
        library.contents["p"] = all.take(10)
        val repository = repository()
        List(2) { async(Dispatchers.Default) { repository.addMissingTracks("p", version(all)).getOrThrow() } }.awaitAll()
        assertEquals(all, library.contents["p"])
    }

    @Test
    fun invalidSongsDoNotBlockTheOthers() = test {
        val all = tracks(200)
        library.contents["p"] = emptyList()
        library.invalidUris += setOf(all[3].uri, all[150].uri)
        val transfer = repository().addMissingTracks("p", version(all)).getOrThrow()
        assertEquals(TrackTransfer(requestedCount = 200, addedCount = 198, rejectedCount = 2), transfer)
        assertEquals(all - setOf(all[3], all[150]), library.contents["p"])
    }

    @Test
    fun aPlaylistThatRefusesEverythingStopsTheAttempt() = test {
        val all = tracks(500)
        library.contents["p"] = emptyList()
        library.invalidUris += all.map { it.uri }
        val transfer = repository().addMissingTracks("p", version(all)).getOrThrow()
        assertEquals(0, transfer.addedCount)
        assertEquals(400, (transfer.error as HttpException).code())
        assertTrue("${library.requests.size} Anfragen", library.requests.size <= 61)
    }

    @Test
    fun aLostConnectionStopsAndReportsWhatSpotifyConfirmed() = test {
        val all = tracks(250)
        library.contents["p"] = emptyList()
        library.failsAt = 2
        val repository = repository()
        val transfer = repository.addMissingTracks("p", version(all)).getOrThrow()
        assertEquals(listOf(250, 90, 0), listOf(transfer.requestedCount, transfer.addedCount, transfer.rejectedCount))
        assertTrue(transfer.error is IOException)
        assertEquals(all.take(90), library.contents["p"])

        library.failsAt = null
        assertEquals(160, repository.addMissingTracks("p", version(all)).getOrThrow().addedCount)
        assertEquals(all, library.contents["p"])
    }

    @Test
    fun songsArrivingAfterAnUnclearAnswerAreNotAddedAgain() = test {
        val both = tracks(2)
        listOf(IOException("timeout"), HttpException(Response.error<Any>(502, "".toResponseBody()))).forEach { failure ->
            library.contents["p"] = both.take(1)
            library.failure = failure
            library.failsAt = library.requests.size + 1
            val repository = repository(settleMs = 400L)
            assertEquals(failure, repository.addMissingTracks("p", version(both)).getOrThrow().error)
            launch {
                delay(50L)
                library.contents["p"] = both
            }
            assertEquals(TrackTransfer(0, 0), repository.addMissingTracks("p", version(both)).getOrThrow())
            assertEquals(both, library.contents["p"])
        }
    }

    @Test
    fun anIncompletePlaylistIsNeverChanged() = test {
        val all = tracks(250)
        library.contents["p"] = all.take(180)
        val repository = repository()
        library.pageError = IOException("offline")
        assertTrue(repository.addMissingTracks("p", version(all)).exceptionOrNull() is IOException)

        library.pageError = null
        library.isRestricted = true
        assertTrue(repository.addMissingTracks("p", version(all)).exceptionOrNull() is UserMessageException)
        assertEquals(emptyList<List<Track>>(), library.requests)
        assertEquals(emptyList<List<String>>(), repository.contents())
    }

    @Test
    fun theNewPlaylistGetsExactlyTheVersion() = test {
        val (a, b, c) = tracks(3)
        library.contents["p"] = listOf(c)
        val copy = repository().createPlaylistFrom(version(listOf(b, a, b, c)), "Sommer (Stand 1. Januar)").getOrThrow()
        assertEquals("Sommer (Stand 1. Januar)", copy.playlist.name)
        assertEquals(TrackTransfer(requestedCount = 4, addedCount = 4), copy.transfer)
        assertEquals(listOf(b, a, b, c), library.contents[copy.playlist.id])
        assertEquals("Das Original bleibt unverändert", listOf(c), library.contents["p"])
    }

    @Test
    fun aFailedCreationAddsNothing() = test {
        library.createError = IOException("offline")
        assertTrue(repository().createPlaylistFrom(version(tracks(3)), "Neu").isFailure)
        assertEquals(emptyList<List<Track>>(), library.requests)
    }
}

private fun tracks(count: Int) = List(count) { index ->
    Track(
        id = "$index",
        uri = "spotify:track:$index",
        name = "Song $index",
        artists = listOf("Band"),
        albumName = "Album",
        albumUri = null,
        imageUrl = null,
        durationMs = 1_000L,
    )
}

/** Playlists, denen sich Songs hinzufügen lassen; lehnt wie Spotify ein Paket mit einem ungültigen Song ganz ab. */
private class EditableLibrary(private val base: FakeLibraryRepository = FakeLibraryRepository()) : LibraryRepository by base {

    val contents get() = base.contents

    /** Was Spotify noch liefert, obwohl der Inhalt schon ein anderer ist. */
    val delayedContents = HashMap<String, List<Track>>()
    val invalidUris = HashSet<String>()
    val requests = CopyOnWriteArrayList<List<Track>>()

    /** Die Anfrage zum Hinzufügen mit dieser Nummer scheitert mit [failure]. */
    var failsAt: Int? = null
    var failure: Throwable = IOException("Connection reset")
    var pageError: Throwable? = null
    var isRestricted = false
    var createError: Throwable? = null

    override val playlistChanges get() = base.playlistChanges

    fun playlistOf(id: String, tracks: List<Track>, name: String = "Sommer") =
        Playlist(id, "spotify:playlist:$id", name, null, null, null, tracks.size, ownerId = "me")

    private fun visible(id: String) = delayedContents[id] ?: contents[id].orEmpty()

    override suspend fun playlist(id: String, forceRefresh: Boolean): Result<Playlist> = Result.success(playlistOf(id, visible(id)))

    override suspend fun playlistTracks(id: String, offset: Int, limit: Int, forceRefresh: Boolean): Result<Page<Track>> {
        check(forceRefresh) { "Vor dem Hinzufügen zählt nur ein frischer Abruf" }
        pageError?.takeIf { offset > 0 }?.let { return Result.failure(it) }
        val items = visible(id).drop(offset).take(limit)
        return Result.success(
            Page(
                items = items,
                total = visible(id).size,
                nextOffset = (offset + items.size).takeIf { it < visible(id).size },
                fallbackReason = if (isRestricted) IOException("Ersatzquelle") else null,
            ),
        )
    }

    override suspend fun addTracksToPlaylistBatch(playlistId: String, tracks: List<Track>): Result<Unit> {
        requests += tracks
        if (requests.size == failsAt) return Result.failure(failure)
        if (tracks.any { it.uri in invalidUris }) {
            return Result.failure(HttpException(Response.error<Any>(400, "".toResponseBody())))
        }
        contents[playlistId] = contents[playlistId].orEmpty() + tracks
        return Result.success(Unit)
    }

    override suspend fun createPlaylist(name: String, description: String, isPublic: Boolean): Result<Playlist> {
        createError?.let { return Result.failure(it) }
        contents["new"] = emptyList()
        return Result.success(playlistOf("new", emptyList(), name))
    }
}
