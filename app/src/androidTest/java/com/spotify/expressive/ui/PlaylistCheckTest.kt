package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.PlaylistIndexRepository
import com.spotify.expressive.domain.repository.PlaylistMatch
import com.spotify.expressive.domain.repository.PlaylistScan
import com.spotify.expressive.domain.repository.SongPlaylistSearch
import com.spotify.expressive.ui.components.AddToPlaylistSheet
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.playlistActionTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.library.BatchAddTracksToPlaylistSheet
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/** Rückfrage bei schon vorhandenen Songs und „In welchen Playlists?“ mit Beispieldaten. */
@RunWith(AndroidJUnit4::class)
class PlaylistCheckTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val texts get() = currentAppStrings.featureTexts
    private val addedTo = mutableListOf<String>()
    private var isOpen by mutableStateOf(true)

    private fun songCount(app: DemoApp, playlistId: String): Int = runBlocking {
        app.library.playlistTracks(playlistId, offset = 0, limit = 1, forceRefresh = false).getOrThrow().total
    }

    private fun DemoApp.showAddSheet(track: Track, index: PlaylistIndexRepository = playlistIndex) = show {
        val scope = rememberCoroutineScope()
        if (isOpen) {
            AddToPlaylistSheet(
                track = track,
                libraryRepository = library,
                actionScope = scope,
                onDismiss = { isOpen = false },
                onTrackAdded = { addedTo += it },
                playlistIndex = index,
            )
        }
    }

    @Test
    fun songThatIsAlreadyThereIsAddedOnlyOnRequest() {
        val app = DemoApp(compose)
        val road = app.data.playlists[1]
        val before = songCount(app, road.id)
        val track = app.data.tracksOf(road.id).first()
        app.showAddSheet(track)

        app.tapText(road.name)
        app.waitForText(texts.alreadyIn.fill("song" to track.name, "playlist" to road.name))
        app.tapText(currentAppStrings.cancel)
        assertFalse(app.isShown(texts.alreadyInTitle))
        assertEquals(before, songCount(app, road.id))
        app.waitForText("${currentAppStrings.playlistTexts.songCount(road.trackCount)} • ${texts.alreadyInside}")

        app.tapText(road.name)
        app.tapText(texts.addAnyway)
        app.waitFor("hinzugefügt") { addedTo == listOf(road.name) && !isOpen }
        assertEquals(before + 1, songCount(app, road.id))
    }

    @Test
    fun newSongIsAddedWithoutAsking() {
        val app = DemoApp(compose)
        val road = app.data.playlists[1]
        app.showAddSheet(app.data.tracks[100])
        app.tapText(road.name)
        app.waitFor("hinzugefügt") { addedTo == listOf(road.name) && !isOpen }
        assertFalse(app.isShown(texts.alreadyInTitle))
    }

    @Test
    fun uncheckablePlaylistDoesNotBlockAdding() {
        val app = DemoApp(compose)
        val road = app.data.playlists[1]
        val uncheckable = object : PlaylistIndexRepository {
            override suspend fun findExisting(playlist: Playlist, tracks: List<Track>): Result<Map<Int, PlaylistMatch>> =
                Result.failure(IOException("offline"))
            override suspend fun knownPlaylistsWith(track: Track, playlists: List<Playlist>): Set<String> = emptySet()
            override fun searchPlaylistsWith(track: Track): Flow<SongPlaylistSearch> = emptyFlow()
            override fun scanAllPlaylists(): Flow<PlaylistScan> = emptyFlow()
        }
        app.showAddSheet(app.data.tracksOf(road.id).first(), uncheckable)
        app.tapText(road.name)
        app.waitFor("hinzugefügt") { addedTo == listOf(road.name) && !isOpen }
    }

    @Test
    fun selectionOffersOnlyTheNewSongs() {
        val app = DemoApp(compose)
        val road = app.data.playlists[1]
        val before = songCount(app, road.id)
        val known = app.data.tracksOf(road.id).take(2)
        val counts = mutableListOf<Int>()
        app.show {
            if (isOpen) {
                BatchAddTracksToPlaylistSheet(
                    tracks = known + app.data.tracks[100],
                    libraryRepository = app.library,
                    onAdded = { _, count -> counts += count },
                    onError = { throw AssertionError(it) },
                    onDismiss = { isOpen = false },
                    playlistIndex = app.playlistIndex,
                )
            }
        }
        app.tapText(road.name)
        app.waitForText(texts.someAlreadyIn(2, 3, road.name))
        assertTrue(app.isShown(texts.addAll.fill("count" to 3)))
        app.tapText(texts.addOnlyNew.fill("count" to 1))
        app.waitFor("hinzugefügt") { counts == listOf(1) && !isOpen }
        assertEquals(before + 1, songCount(app, road.id))
    }

    @Test
    fun sheetSwipedAwayDuringTheCheckDoesNotStayBehind() {
        val app = DemoApp(compose)
        val road = app.data.playlists[1]
        val before = songCount(app, road.id)
        val isReachable = CompletableDeferred<Unit>()
        val slowIndex = object : PlaylistIndexRepository by app.playlistIndex {
            override suspend fun findExisting(playlist: Playlist, tracks: List<Track>): Result<Map<Int, PlaylistMatch>> {
                isReachable.await()
                return app.playlistIndex.findExisting(playlist, tracks)
            }
        }
        app.show {
            if (isOpen) {
                BatchAddTracksToPlaylistSheet(
                    tracks = app.data.tracksOf(road.id).take(2),
                    libraryRepository = app.library,
                    onAdded = { _, _ -> throw AssertionError("nicht hinzufügen") },
                    onError = { throw AssertionError(it) },
                    onDismiss = { isOpen = false },
                    playlistIndex = slowIndex,
                )
            }
        }
        app.tapText(road.name)
        app.waitForText(currentAppStrings.playlistActionTexts.addSongsTo(2)).performTouchInput { swipeDown(endY = 2_500f) }
        app.settle()
        assertTrue("die Prüfung läuft noch", isOpen)

        isReachable.complete(Unit)
        app.waitForText(texts.alreadyInTitle)
        app.tapText(currentAppStrings.cancel)
        app.waitFor("geschlossenes Sheet") { !isOpen }
        assertEquals(before, songCount(app, road.id))
    }

    @Test
    fun menuListsThePlaylistsWithTheSongAndOpensThem() {
        val app = DemoApp(compose).apply { start() }
        app.openPlayer()
        app.tapDescription(currentAppStrings.playerTexts.moreOptions)
        // Der Name steht auch auf der Startseite hinter dem Player
        val bigMix = app.data.playlists.first()
        val elsewhere = app.count(bigMix.name)
        app.tapText(texts.findInPlaylists)
        app.waitFor("Treffer im Sheet") { app.count(bigMix.name) > elsewhere }

        app.tapLastText(bigMix.name)
        app.waitFor("Playlist-Seite") { app.isDescribed(currentAppStrings.back) }
        assertFalse("Player zugeklappt", app.isDescribed(currentAppStrings.playerTexts.moreOptions))
        assertFalse("Sheet geschlossen", app.isShown(texts.findInPlaylists))
    }
}
