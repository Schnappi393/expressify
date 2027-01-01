package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.LoadedPlaylist
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class PlaylistVersionStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true }
    private val directory: File get() = folder.root.resolve("versions")

    private fun store(maxPlaylists: Int = 100, maxBytes: Long = 1_000_000L) =
        PlaylistVersionStore(directory, json, maxPlaylists, maxBytes).apply { openFor("me") }

    private fun track(id: String) = Track(
        id = id,
        uri = "spotify:track:$id",
        name = "Söng $id",
        artists = listOf("Band", "Gast"),
        albumName = "Album $id",
        albumUri = null,
        imageUrl = "https://i.scdn.co/image/$id",
        durationMs = 1_234L,
    )

    private fun loaded(ids: String, snapshotId: String? = null, name: String = "Sommer") = LoadedPlaylist(
        playlist = Playlist("p", "spotify:playlist:p", name, null, null, null, ids.length, snapshotId = snapshotId),
        tracks = ids.map { track(it.toString()) },
        receivedCount = ids.length,
        reportedCount = ids.length,
        hasGaps = false,
        accountId = "me",
        startedAt = 1L,
    )

    private fun StoredPlaylistVersions.with(ids: String, snapshotId: String? = null, savedAt: Long = 0L) =
        checkNotNull(withVersion(loaded(ids, snapshotId), savedAt))

    private val StoredPlaylistVersions.contents get() = toDomain().map { version -> version.tracks.joinToString("") { it.id } }

    private fun files() = directory.list().orEmpty().filter { it != "account" }.sorted()

    @Test
    fun everySongIsStoredOnceAndComesBackComplete() {
        val store = store()
        store.write("p", StoredPlaylistVersions().with("abca", snapshotId = "s1", savedAt = 5L).with("cab", snapshotId = "s2", savedAt = 9L))

        val stored = checkNotNull(store.read("p"))
        assertEquals(listOf("a", "b", "c"), stored.tracks.map { it.uri.substringAfterLast(':') })
        val (newest, oldest) = stored.toDomain()
        assertEquals(loaded("cab").tracks, newest.tracks)
        assertEquals(loaded("abca").tracks, oldest.tracks)
        assertEquals(listOf(9L, "s2", "Sommer"), listOf(newest.savedAt, newest.snapshotId, newest.name))
        assertTrue("Jeder Stand hat eine eigene Kennung", newest.id != oldest.id)
    }

    @Test
    fun onlyARealChangeBecomesAVersion() {
        val first = StoredPlaylistVersions().with("abc", snapshotId = "s1")
        assertNull("unverändert", first.withVersion(loaded("abc", snapshotId = "s1"), 1L))
        assertNull("nur umbenannt", first.withVersion(loaded("abc", snapshotId = "s2", name = "Winter"), 1L))
        assertEquals(listOf("acb", "abc"), first.with("acb", snapshotId = "s2").contents)
        assertEquals("zurückgeändert", listOf("abc", "ab", "abc"), first.with("ab", "s2").with("abc", "s3").contents)
    }

    @Test
    fun aDelayedAnswerDoesNotBecomeAVersion() {
        val changed = StoredPlaylistVersions().with("abc", snapshotId = "s1").with("ab", snapshotId = "s2")
        assertNull(changed.withVersion(loaded("abc", snapshotId = "s1"), 1L))
        assertNotNull("ohne Kennung lässt sich das nicht erkennen", changed.withVersion(loaded("abc"), 1L))
    }

    @Test
    fun theOldestVersionsAndTheirSongsAreDropped() {
        val all = ('a'..'y').fold(StoredPlaylistVersions()) { versions, song -> versions.with(song.toString()) }
        assertEquals(('y' downTo 'f').map { it.toString() }, all.contents)
        assertEquals(MAX_PLAYLIST_VERSIONS, all.tracks.size)
        assertEquals(MAX_PLAYLIST_VERSIONS, all.versions.map { it.id }.distinct().size)
    }

    @Test
    fun songDetailsFollowTheLatestAnswer() {
        val renamed = loaded("ab").let { it.copy(tracks = it.tracks.map { track -> track.copy(name = "Neu ${track.id}") }) }
        val versions = checkNotNull(StoredPlaylistVersions().with("abc").withVersion(renamed, 1L))
        assertEquals(listOf("Neu a", "Neu b", "Söng c"), versions.toDomain().last().tracks.map { it.name })
    }

    @Test
    fun aBrokenFileCountsAsEmpty() {
        val store = store()
        listOf("", "{", "[]", "{\"versions\": 7}", "\u0000\u0000").forEach { text ->
            directory.resolve("p.json").writeText(text)
            assertNull(text, store.read("p"))
        }
        store.write("p", StoredPlaylistVersions().with("a"))
        assertEquals(listOf("a"), store.read("p")?.contents)
    }

    @Test
    fun aFileThatIsOnlyUnreadableRightNowIsNotTakenForEmpty() {
        val store = store()
        store.write("p", StoredPlaylistVersions().with("a"))
        val file = directory.resolve("p.json")
        assumeTrue(file.setReadable(false) && !file.canRead())
        assertThrows(IOException::class.java) { store.read("p") }
        file.setReadable(true)
        assertEquals(listOf("a"), store.read("p")?.contents)
    }

    @Test
    fun aDamagedVersionDoesNotSpoilTheOthers() {
        val store = store()
        directory.resolve("p.json").writeText(
            """{"tracks":[{"uri":"spotify:track:a"}],"versions":[
                {"id":1,"savedAt":1,"order":[0,7]},{"id":2,"savedAt":2,"order":[0]}],"future":true}""",
        )
        assertEquals(listOf("a"), checkNotNull(store.read("p")).contents)
    }

    @Test
    fun aFailedWriteKeepsTheOldFile() {
        val store = store()
        store.write("p", StoredPlaylistVersions().with("a"))
        directory.resolve("p.json.tmp").mkdirs()
        assertThrows(IOException::class.java) { store.write("p", StoredPlaylistVersions().with("b")) }
        assertEquals(listOf("a"), store.read("p")?.contents)
    }

    @Test
    fun leftoverDraftsAreRemoved() {
        val store = store()
        directory.resolve("old.json.tmp").writeText("halb")
        store.write("p", StoredPlaylistVersions().with("a"))
        assertEquals(listOf("p.json"), files())
    }

    @Test
    fun onlyTheMostRecentlyUsedPlaylistsStay() {
        val store = store(maxPlaylists = 3)
        listOf("p1", "p2", "p3").forEachIndexed { index, id ->
            store.write(id, StoredPlaylistVersions().with("a"))
            store.markUsed(id, 1_000L * (index + 1))
        }
        store.markUsed("p1", 9_000L)
        store.write("p4", StoredPlaylistVersions().with("a"))
        assertEquals(listOf("p1.json", "p3.json", "p4.json"), files())
    }

    @Test
    fun theTotalSizeIsLimited() {
        val size = store().run {
            write("p1", StoredPlaylistVersions().with("a"))
            directory.resolve("p1.json").length()
        }
        val store = store(maxBytes = size * 2)
        store.markUsed("p1", 1_000L)
        store.write("p2", StoredPlaylistVersions().with("a"))
        store.markUsed("p2", 2_000L)
        assertEquals(listOf("p1.json", "p2.json"), files())
        store.write("p3", StoredPlaylistVersions().with("a"))
        assertEquals(listOf("p2.json", "p3.json"), files())

        val tiny = store(maxBytes = 1L)
        tiny.write("p4", StoredPlaylistVersions().with("a"))
        assertEquals("Die gerade geöffnete Playlist bleibt immer", listOf("p4.json"), files())
    }

    @Test
    fun anotherAccountStartsEmpty() {
        store().write("p", StoredPlaylistVersions().with("a"))
        assertEquals(listOf("a"), store().read("p")?.contents)
        val other = PlaylistVersionStore(directory, json).apply { openFor("you") }
        assertNull(other.read("p"))
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun strangeIdsNeverLeaveTheDirectory() {
        val store = store()
        listOf("../p", "a/b", "", "a.b").forEach { id ->
            store.write(id, StoredPlaylistVersions().with("a"))
            assertNull(store.read(id))
        }
        assertEquals(emptyList<String>(), files())
        assertEquals(listOf("versions"), folder.root.list().orEmpty().toList())
    }
}
