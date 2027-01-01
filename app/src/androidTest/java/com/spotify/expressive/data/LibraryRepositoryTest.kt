package com.spotify.expressive.data

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.data.api.SpotifyApiService
import com.spotify.expressive.data.repository.CachedPlaylistIndexRepository
import com.spotify.expressive.data.repository.SpotifyLibraryRepository
import com.spotify.expressive.demo.DemoData
import com.spotify.expressive.demo.DemoPlaybackController
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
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

    @Before
    fun setUp() {
        QuotaManager.clear()
        context.deleteAll()
        directory.deleteRecursively()
    }

    @After
    fun tearDown() {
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

/** Gerade so viel Spotify, wie diese Tests brauchen. */
private class FakeSpotify : Interceptor {
    val playlists = LinkedHashMap<String, MutableList<String>>()
    val albums = CopyOnWriteArrayList<String>()
    val liked = HashSet<String>()

    @Volatile
    var isDown = false

    /** Beide bekommen die laufende Nummer des Hinzufügens: Annehmen und trotzdem abbrechen, oder gleich ablehnen. */
    var losesAnswerOf: (Int) -> Boolean = { false }
    var rejects: (Int) -> Boolean = { false }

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
            path == "me/playlists" -> request.answer(page(request, playlists.keys.map(::playlist)))
            path == "me/albums" -> request.answer(page(request, albums.map { """{"album":{"id":"$it","uri":"spotify:album:$it","name":"Album $it"}}""" }))
            path == "me/library/contains" -> request.answer(
                request.url.queryParameter("uris").orEmpty().split(',').map { it.substringAfterLast(':') }.map { it in liked || it in albums }.toString(),
            )
            path.startsWith("playlists/") && request.method == "GET" && path.endsWith("/items") ->
                request.answer(page(request, playlists.getValue(id).map(::item)))
            path.startsWith("playlists/") && request.method == "GET" -> request.answer(playlist(id))
            path.startsWith("playlists/") && request.method == "POST" -> {
                additions++
                if (rejects(additions)) return request.answer("{}", code = 500)
                change(id) { addAll(request.trackIds()) }
                if (losesAnswerOf(additions)) throw IOException("Antwort verloren")
                request.answer(snapshot(id))
            }
            path.startsWith("playlists/") && request.method == "DELETE" -> {
                change(id) { removeAll(request.trackIds()) }
                request.answer(snapshot(id))
            }
            else -> request.answer("{}", code = 404)
        }
    }

    private fun playlist(id: String) =
        """{"id":"$id","uri":"spotify:playlist:$id","name":"$id","owner":{"id":"ich"},"snapshot_id":"${stand(id)}","items":{"total":${playlists.getValue(id).size}}}"""

    private fun item(id: String) =
        """{"item":{"id":"$id","uri":"spotify:track:$id","type":"track","name":"Song $id","artists":[{"name":"Band"}],"duration_ms":1000}}"""

    private fun stand(id: String) = "$id-${versions[id] ?: 0}"
    private fun snapshot(id: String) = """{"snapshot_id":"${stand(id)}"}"""

    private fun page(request: Request, all: List<String>): String {
        val offset = request.url.queryParameter("offset")?.toInt() ?: 0
        val limit = request.url.queryParameter("limit")?.toInt() ?: 20
        return """{"items":${all.drop(offset).take(limit)},"limit":$limit,"offset":$offset,"total":${all.size}}"""
    }

    private fun Request.trackIds(): List<String> {
        val text = Buffer().also { body?.writeTo(it) }.readUtf8()
        return Regex("spotify:track:(\\w+)").findAll(text).map { it.groupValues[1] }.toList()
    }

    private fun Request.answer(json: String, code: Int = 200) = Response.Builder()
        .request(this)
        .protocol(Protocol.HTTP_2)
        .code(code)
        .message(if (code == 200) "OK" else "Fehler")
        .body(json.toResponseBody("application/json".toMediaType()))
        .build()
}
