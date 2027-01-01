package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotify.expressive.data.repository.LocalPlaylistVersionRepository
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.demo.DemoData
import com.spotify.expressive.domain.model.LoadedPlaylist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.playlistVersionTexts
import com.spotify.expressive.ui.library.PlaylistDetailUiState
import com.spotify.expressive.ui.library.PlaylistVersionsOutcome
import com.spotify.expressive.ui.library.PlaylistVersionsSheet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/** „Frühere Stände“ einer Playlist mit Beispieldaten. */
@RunWith(AndroidJUnit4::class)
class PlaylistVersionsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val texts get() = currentAppStrings.playlistVersionTexts
    private val options get() = currentAppStrings.playlistTexts.playlistOptions

    private fun DemoApp.versionsOf(playlistId: String) = runBlocking { playlistVersions.versions(playlistId).first() }

    private fun DemoApp.songsOf(playlistId: String): List<String> = runBlocking {
        buildList {
            do {
                val page = library.playlistTracks(playlistId, size, 100, forceRefresh = true).getOrThrow()
                addAll(page.items.map(Track::uri))
            } while (page.nextOffset != null)
        }
    }

    private fun DemoApp.openPlaylist(id: String, firstSong: String) {
        start()
        share("https://spotify.link/playlist-$id")
        waitForText(firstSong)
    }

    /** Zurück im Fenster, das gerade vorn liegt: Das Blatt hat ein eigenes. */
    private fun DemoApp.systemBack() {
        Espresso.pressBackUnconditionally()
        settle()
    }

    @Test
    fun openingRemembersAndMissingSongsComeBackOnce() {
        val app = DemoApp(compose)
        val playlist = app.data.playlists[0]
        val before = app.data.tracksOf(playlist.id)
        app.openPlaylist(playlist.id, before.first().name)
        app.waitFor("gemerkter Stand mit allen Seiten") { app.versionsOf(playlist.id).singleOrNull()?.tracks?.size == before.size }
        assertEquals(before.map { it.uri }, app.versionsOf(playlist.id).single().tracks.map { it.uri })

        app.tapDescription(options)
        app.tapText(texts.title)
        app.waitForText(texts.emptyTitle)
        assertTrue(app.isShown(texts.emptyText))
        app.systemBack()
        assertFalse(app.isShown(texts.emptyTitle))

        // Song 0 steht doppelt in der Playlist, Song 20 einmal
        val removed = listOf(before[0], before[20])
        runBlocking { removed.forEach { app.library.removeTrackFromPlaylist(playlist.id, it.uri, null).getOrThrow() } }
        app.settle()
        app.tapDescription(options)
        app.tapText(texts.title)
        val songCount = currentAppStrings.playlistTexts.songCount(before.size)
        app.waitForText("$songCount · ${texts.missingMany.fill("count" to 2)}").assertHeightIsAtLeast(48.dp)
        app.tapText("$songCount · ${texts.missingMany.fill("count" to 2)}")
        app.waitForText(texts.missingHeading.fill("count" to 2))
        assertTrue(app.isDescribed(texts.missingToday))

        app.systemBack()
        app.waitForText(texts.storageHint.fill("count" to 20))
        app.tapText("$songCount · ${texts.missingMany.fill("count" to 2)}")
        app.tapText(texts.addMissing)
        app.waitForText(texts.addTitle(2))
        app.tapText(currentAppStrings.cancel)
        assertEquals("Abbrechen ändert nichts", before.size - 3, app.songsOf(playlist.id).size)
        app.tapText(texts.addMissing)
        app.tapLastText(texts.addConfirm)
        app.waitForText(texts.added(2))
        assertFalse("Das Blatt ist zu", app.isShown(texts.storageHint.fill("count" to 20)))
        val kept = before.map { it.uri } - removed.map { it.uri }.toSet()
        assertEquals(kept + removed.map { it.uri }, app.songsOf(playlist.id))
        app.waitFor("Stand vor und nach dem Ergänzen") { app.versionsOf(playlist.id).size == 3 }
    }

    @Test
    fun aVersionBecomesANewPlaylistAndTheOriginalStays() {
        val app = DemoApp(compose)
        val playlist = app.data.playlists[1]
        val before = app.data.tracksOf(playlist.id)
        app.openPlaylist(playlist.id, before.first().name)
        app.waitFor("gemerkter Stand") { app.versionsOf(playlist.id).size == 1 }
        runBlocking { app.library.removeTrackFromPlaylist(playlist.id, before[3].uri, null).getOrThrow() }
        app.settle()

        app.tapDescription(options)
        app.tapText(texts.title)
        app.tapText(texts.missingOne.let { "${currentAppStrings.playlistTexts.songCount(before.size)} · $it" })
        app.tapText(texts.create)
        val name = texts.copyName(playlist.name, app.versionsOf(playlist.id).last().savedAt)
        app.waitForText(texts.createText(before.size).fill("name" to name, "count" to before.size, "playlist" to playlist.name))
        app.tapText(texts.createConfirm)
        app.waitForText(texts.created(before.size).fill("name" to name))
        app.waitForText(name)
        val created = runBlocking { app.library.playlists(0, 50).getOrThrow() }.items.first { it.name == name }
        assertEquals(before.map { it.uri }, app.songsOf(created.id))
        assertEquals("Das Original bleibt unverändert", before.size - 1, app.songsOf(playlist.id).size)
    }

    @Test
    fun playlistsThatCannotBeEditedHaveNoVersions() {
        val app = DemoApp(compose)
        val foreign = app.data.playlists[2]
        app.openPlaylist(foreign.id, app.data.tracksOf(foreign.id).first().name)
        app.settle()
        app.tapDescription(options)
        assertFalse(app.isShown(texts.title))
        assertTrue(app.versionsOf(foreign.id).isEmpty())
    }

    @Test
    fun aFailedAttemptSaysWhatArrivedAndStaysOpen() {
        val app = DemoApp(compose)
        val playlist = app.data.playlists[1]
        val all = app.data.tracksOf(playlist.id)
        var isOffline = true
        val library = object : LibraryRepository by app.library {
            override suspend fun addTracksToPlaylistBatch(playlistId: String, tracks: List<Track>): Result<Unit> =
                if (isOffline) Result.failure(IOException("offline")) else app.library.addTracksToPlaylistBatch(playlistId, tracks)
        }
        val repository = LocalPlaylistVersionRepository(
            libraryRepository = library,
            directory = File(compose.activity.cacheDir, "versions_test").apply { deleteRecursively() },
            json = app.container.json,
            scope = app.container.appScope,
            settleMs = 0L,
        )
        runBlocking {
            repository.remember(LoadedPlaylist(playlist, all, all.size, all.size, hasGaps = false, accountId = DemoData.USER_ID, startedAt = 1L))
            app.library.removeTracksFromPlaylistBatch(playlist.id, all.take(5).map { it.uri }, null)
        }
        var today by mutableStateOf<List<Track>?>(null)
        var reloads = 0
        var outcome: PlaylistVersionsOutcome? = null
        app.show {
            PlaylistVersionsSheet(
                detailState = PlaylistDetailUiState(
                    playlistId = playlist.id,
                    title = playlist.name,
                    originalTracks = today ?: all.take(3),
                    isContentConfirmed = today != null,
                    isLoading = false,
                ),
                repository = repository,
                onReload = { reloads++ },
                onFinished = { outcome = it },
                onDismiss = {},
            )
        }
        app.waitForText(texts.notComparable)
        app.tapText(currentAppStrings.retry)
        assertEquals("Ohne vollständige Playlist gibt es keinen Vergleich", 1, reloads)
        assertFalse(app.isShown(texts.current))

        today = all.drop(5)
        app.settle()
        app.tapText("${currentAppStrings.playlistTexts.songCount(all.size)} · ${texts.missingMany.fill("count" to 5)}")
        app.tapText(texts.addMissing)
        app.tapLastText(texts.addConfirm)
        val confirmed = texts.confirmedSoFar.fill("added" to 0, "total" to 5)
        app.waitFor("Hinweis") { compose.onAllNodes(hasText(confirmed, substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertNull(outcome)
        assertEquals(all.size - 5, app.songsOf(playlist.id).size)

        isOffline = false
        app.tapText(texts.addMissing)
        app.tapLastText(texts.addConfirm)
        app.waitFor("Ergebnis") { outcome?.message == texts.added(5) }
        assertEquals(all.size, app.songsOf(playlist.id).size)
    }
}
