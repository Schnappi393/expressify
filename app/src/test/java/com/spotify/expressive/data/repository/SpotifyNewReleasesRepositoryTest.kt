package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.FollowedArtistReleases
import com.spotify.expressive.domain.model.NewReleasesState
import com.spotify.expressive.domain.repository.AuthState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.time.LocalDate

class SpotifyNewReleasesRepositoryTest {

    private val hour = 60L * 60L * 1000L
    private val today = LocalDate.of(2026, 12, 11)
    private var now = 1_000_000L * hour
    private var quotaExceeded = false

    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
    private val authState = MutableStateFlow<AuthState>(AuthState.LoggedIn)
    private val followChanges = MutableSharedFlow<Pair<String, Boolean>>()
    private val notificationsEnabled = MutableStateFlow(false)
    private val reported = mutableListOf<List<String>>()

    /** Speichert wie das Original als Text, damit die Umwandlung mitgeprüft wird. */
    private class MemoryStore(var raw: String? = null) : NewReleasesStore {
        var onSave: () -> Unit = {}

        override fun load() = decodeNewReleases(raw)
        override fun save(state: NewReleasesState) {
            raw = encodeNewReleases(state)
            onSave()
        }
    }

    private class FakeSource : NewReleasesSource {
        val requests = mutableListOf<String>()
        var pages = listOf(listOf("a", "b", "c"))
        val releases = mutableMapOf<String, List<Album>>()
        val errors = mutableMapOf<String, Exception>()
        var beforeFollowedResult: suspend () -> Unit = {}

        override suspend fun followedArtists(after: String?): Pair<List<String>, String?> {
            val index = after?.toInt() ?: 0
            requests += "follows$index"
            errors["follows$index"]?.let { throw it }
            beforeFollowedResult()
            return pages[index] to (index + 1).takeIf { it < pages.size }?.toString()
        }

        override suspend fun latestReleases(artistId: String, group: String): List<Album> {
            requests += "$artistId/$group"
            errors[artistId]?.let { throw it }
            return releases["$artistId/$group"].orEmpty()
        }
    }

    private val store = MemoryStore()
    private val source = FakeSource()

    private fun repository() = SpotifyNewReleasesRepository(
        source = source,
        store = store,
        authState = authState,
        followChanges = followChanges,
        notificationsEnabled = notificationsEnabled,
        scope = scope,
        onNewReleases = { albums -> reported += albums.map { it.id } },
        log = {},
        isQuotaExceeded = { quotaExceeded },
        now = { now },
        today = { today },
        requestGapMs = 0L,
        io = Dispatchers.Unconfined,
    )

    @After
    fun tearDown() = scope.cancel()

    private fun album(id: String, date: String = "2026-12-11", type: String = "single") = Album(
        id = id,
        uri = "spotify:album:$id",
        name = "Name $id",
        artists = listOf("Künstler mit \"Zeichen\" & 東京", "Zweiter"),
        imageUrl = "https://example.com/$id",
        releaseYear = date.take(4),
        totalTracks = 3,
        albumType = type,
        releaseDate = date,
    )

    private fun httpError(code: Int, retryAfter: Long? = null): HttpException {
        val raw = okhttp3.Response.Builder()
            .request(Request.Builder().url("https://example.com/").build())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("Fehler")
            .apply { retryAfter?.let { header("Retry-After", it.toString()) } }
            .build()
        return HttpException(Response.error<Any>("".toResponseBody("application/json".toMediaType()), raw))
    }

    @Test
    fun checksInSmallBundlesAndNotAgainOnTheSameDay() = runBlocking {
        source.releases["a/single"] = listOf(album("s", "2026-12-01"))
        source.releases["b/album"] = listOf(album("l", "2026-12-05", type = "album"))
        val repository = repository()

        assertEquals(true, repository.checkNext(2).getOrThrow())
        assertEquals(listOf("follows0", "a/single", "a/album", "b/single", "b/album"), source.requests)
        assertEquals(listOf("l", "s"), repository.releases.value.map { it.id })

        assertEquals(false, repository.checkNext(2).getOrThrow())
        assertEquals(listOf("c/single", "c/album"), source.requests.drop(5))

        now += 2 * hour
        assertEquals(false, repository.checkNext(2).getOrThrow())
        assertEquals(7, source.requests.size)
    }

    @Test
    fun savedReleasesAreThereWithoutAnyRequest() = runBlocking {
        val saved = album("x", "2026-12-01")
        store.save(NewReleasesState(artists = listOf(FollowedArtistReleases("a", now, listOf(saved)))))
        val repository = repository()
        assertEquals(listOf(saved), repository.releases.value)
        assertEquals(emptyList<String>(), source.requests)
    }

    @Test
    fun brokenOrMissingStorageStartsEmpty() {
        assertEquals(NewReleasesState(), decodeNewReleases(null))
        assertEquals(NewReleasesState(), decodeNewReleases("{kaputt"))
        assertEquals(listOf("a"), decodeNewReleases("""{"artists":[{"id":"a"}],"spaeter":1}""").artists.map { it.artistId })
    }

    @Test
    fun rateLimitStopsAtOnceAndLaterContinuesWithTheSameArtist() = runBlocking {
        source.errors["b"] = httpError(429, retryAfter = 7_200L)
        val repository = repository()
        assertTrue(repository.checkNext(3).isFailure)
        assertEquals(listOf("follows0", "a/single", "a/album", "b/single"), source.requests)

        // Die Sperre gilt auch nach einem Neustart der App
        now += hour
        assertEquals(false, repository().checkNext(3).getOrThrow())
        assertEquals(4, source.requests.size)

        source.errors.clear()
        now += hour
        assertEquals(false, repository().checkNext(3).getOrThrow())
        assertEquals(listOf("b/single", "b/album", "c/single", "c/album"), source.requests.drop(4))
    }

    @Test
    fun otherPartsOfTheAppHittingTheLimitAlsoPauseTheChecks() = runBlocking {
        quotaExceeded = true
        assertEquals(false, repository().checkNext(3).getOrThrow())
        assertEquals(emptyList<String>(), source.requests)
    }

    @Test
    fun offlineChangesNothing() = runBlocking {
        val repository = repository()
        source.errors["a"] = IOException("offline")
        assertTrue(repository.checkNext(3).isFailure)
        source.errors.clear()
        repository.checkNext(1)
        assertEquals(listOf("a/single", "a/album"), source.requests.takeLast(2))
    }

    @Test
    fun oneBrokenArtistDoesNotHoldUpTheOthers() = runBlocking {
        source.errors["a"] = httpError(404)
        val repository = repository()
        assertEquals(false, repository.checkNext(3).getOrThrow())
        assertEquals(listOf("a/single", "b/single", "b/album", "c/single", "c/album"), source.requests.drop(1))

        // Ein Serverfehler beendet das Bündel, beim nächsten Mal ist aber der Nächste dran
        now += 24 * hour
        source.errors["a"] = httpError(503)
        source.requests.clear()
        assertTrue(repository.checkNext(3).isFailure)
        assertEquals(true, repository.checkNext(1).getOrThrow())
        assertEquals(listOf("follows0", "a/single", "b/single", "b/album"), source.requests)
    }

    @Test
    fun allPagesOfFollowedArtistsCountAndAFailedPageKeepsTheOldList() = runBlocking {
        source.pages = listOf(listOf("a", "b"), listOf("c"), listOf("d"))
        val repository = repository()
        repository.checkNext(10)
        assertEquals(listOf("a", "b", "c", "d"), store.load().artists.map { it.artistId })

        now += 24 * hour
        source.pages = listOf(listOf("a"), listOf("d"))
        source.errors["follows1"] = IOException("offline")
        assertTrue(repository.checkNext(10).isFailure)
        assertEquals(listOf("a", "b", "c", "d"), store.load().artists.map { it.artistId })

        source.errors.clear()
        repository.checkNext(10)
        assertEquals(listOf("a", "d"), store.load().artists.map { it.artistId })
    }

    @Test
    fun unfollowingRemovesReleasesImmediatelyEvenIfSpotifyStillListsTheArtist() = runBlocking {
        source.releases["a/single"] = listOf(album("x"))
        val repository = repository()
        repository.checkNext(3)
        assertEquals(1, repository.releases.value.size)

        now += 13 * hour
        source.beforeFollowedResult = { followChanges.emit("a" to false) }
        repository.checkNext(3)
        assertEquals(emptyList<Album>(), repository.releases.value)
        assertEquals(listOf("b", "c"), store.load().artists.map { it.artistId })
    }

    @Test
    fun newlyFollowedArtistIsCheckedNextButNotReported() = runBlocking {
        notificationsEnabled.value = true
        val repository = repository()
        repository.checkNext(3)
        source.releases["neu/single"] = listOf(album("x"))
        followChanges.emit("neu" to true)
        assertEquals(false, repository.checkNext(3).getOrThrow())
        assertEquals(listOf("x"), repository.releases.value.map { it.id })
        assertEquals(emptyList<List<String>>(), reported)
    }

    @Test
    fun nothingIsReportedForAnAccountThatJustLoggedOut() = runBlocking {
        notificationsEnabled.value = true
        val repository = repository()
        repository.checkNext(3)
        now += 24 * hour
        source.releases["a/single"] = listOf(album("neu"))
        // Abgemeldet genau zwischen Speichern und Melden
        store.onSave = { if ("album:neu" in store.raw.orEmpty()) authState.value = AuthState.LoggedOut }
        repository.checkNext(3)
        assertEquals(emptyList<List<String>>(), reported)
        assertEquals(emptyList<Album>(), repository.releases.value)
    }

    @Test
    fun reportsOnlyWhatAppearsAfterTheFirstRun() = runBlocking {
        notificationsEnabled.value = true
        source.releases["a/single"] = listOf(album("schon da"))
        val repository = repository()
        repository.checkNext(3)
        assertEquals(emptyList<List<String>>(), reported)

        now += 24 * hour
        source.releases["a/single"] = listOf(album("neu"), album("schon da"))
        repository.checkNext(3)
        now += 24 * hour
        repository.checkNext(3)
        assertEquals(listOf(listOf("neu")), reported)
    }

    @Test
    fun nothingHappensWithoutLoginAndLogoutDeletesEverything() = runBlocking {
        source.releases["a/single"] = listOf(album("x"))
        notificationsEnabled.value = true
        val repository = repository()
        repository.checkNext(3)
        authState.value = AuthState.LoggedOut

        assertEquals(emptyList<Album>(), repository.releases.value)
        assertEquals(emptyList<FollowedArtistReleases>(), store.load().artists)
        source.requests.clear()
        assertEquals(false, repository.checkNext(3).getOrThrow())
        assertEquals(emptyList<String>(), source.requests)

        // Der Schalter bleibt an und gilt auch für das nächste Konto
        assertEquals(today, store.load().notifySince)
    }

    @Test
    fun logoutWhileLoadingDoesNotKeepTheOldArtists() = runBlocking {
        source.beforeFollowedResult = { authState.value = AuthState.LoggedOut }
        val repository = repository()
        assertFalse(repository.checkNext(3).getOrThrow())
        assertEquals(emptyList<FollowedArtistReleases>(), store.load().artists)
    }
}
