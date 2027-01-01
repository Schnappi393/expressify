package com.spotify.expressive.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.playlistTransferTexts
import com.spotify.expressive.ui.i18n.support
import com.spotify.expressive.ui.transfer.PlaylistImportScreen
import com.spotify.expressive.ui.transfer.rememberPlaylistImportViewModel
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.HttpException
import retrofit2.Response

/** Playlists aus Text anlegen und eigene Playlists mitnehmen, mit Beispieldaten durch die ganze App. */
@RunWith(AndroidJUnit4::class)
class PlaylistTransferTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val texts get() = currentAppStrings.playlistTransferTexts
    private val kanal = "Mitternacht am Kanal"

    private fun DemoApp.openLibrary() = tapDescription(currentAppStrings.navLibrary)

    private fun DemoApp.openImport() {
        openLibrary()
        tapDescription(currentAppStrings.playlistTexts.createNewPlaylist)
        waitForText(texts.fromTextOrFile).assertHeightIsAtLeast(48.dp)
        tapText(texts.fromTextOrFile)
        waitForText(texts.importIntro)
    }

    private fun DemoApp.enter(text: String) {
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement(text)
        settle()
    }

    /** Der Knopf liegt über dem Mini-Player, auch wenn die Navigationsleiste höher ist als üblich. */
    private fun DemoApp.assertAboveMiniPlayer(text: String) {
        val button = waitForText(text).fetchSemanticsNode().boundsInRoot
        val miniPlayer = waitForDescription(currentAppStrings.playerTexts.nextSong).fetchSemanticsNode().boundsInRoot
        assertTrue("$button liegt nicht über $miniPlayer", button.bottom < miniPlayer.top)
    }

    private fun DemoApp.playlistsNamed(name: String): List<Playlist> =
        runBlocking { library.playlists(offset = 0, limit = 50).getOrThrow().items.filter { it.name == name } }

    private fun DemoApp.songsOf(playlist: Playlist): List<Track> =
        runBlocking { library.playlistTracks(playlist.id, offset = 0, limit = 100, forceRefresh = true).getOrThrow().items }

    @Test
    fun textBecomesAPlaylist() {
        val app = DemoApp(compose)
        app.start()
        app.openImport()
        app.enter("1. Nordlicht Kollektiv - $kanal\n2. Jemand Anders - Static Bloom\n3. Mira Sol - Paper Boats\n4. Mira Sol - Paper Boats\n5. Niemand - Qwertz")
        app.waitForText(texts.recognized(5))
        app.tapText(texts.search(5))

        // Der doppelte Song zählt einmal, der unsichere ist zunächst dabei
        app.assertAboveMiniPlayer(texts.create(3))
        app.waitForText("${texts.sure} · 3")
        app.waitForText("${texts.unsure} · 1")
        app.waitForText("${texts.notFound} · 1")
        app.waitForText(texts.duplicates(1))

        // Unsicheren Treffer gegen einen anderen Song tauschen
        app.tapText("${texts.unsure} · 1")
        app.tapText("Static Bloom")
        app.waitForText(texts.changeSong)
        compose.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("fernweh")
        app.tapDescription(texts.searchAgain)
        app.waitFor("Suchergebnis") { app.count("Fernweh") > 0 }
        app.tapLastText("Fernweh")
        app.waitFor("Blatt geschlossen") { !app.isShown(texts.changeSong) }
        app.waitForText("${texts.unsure} · 0")

        app.tapText("${texts.all} · 5")
        app.tapText(texts.create(3))
        app.waitFor("neue Playlist") { app.playlistsNamed(texts.defaultName).isNotEmpty() && !app.isShown(texts.importTitle) }
        val created = app.playlistsNamed(texts.defaultName).single()
        assertEquals(listOf(kanal, "Fernweh", "Paper Boats"), app.songsOf(created).map { it.name })
        // Die Seite der neuen Playlist ist offen; zurück geht es in die Bibliothek, nicht zum Import
        app.waitForText(kanal)
        app.waitForText(texts.imported(3))
        app.back()
        assertFalse(app.isShown(texts.importTitle))

        // Der nächste Import beginnt wieder leer
        app.openImport()
        app.waitForText(texts.examplesTitle)
    }

    @Test
    fun backAsksBeforeResultsAreLost() {
        val app = DemoApp(compose)
        app.start()
        app.openImport()
        app.enter("Nordlicht Kollektiv - $kanal")
        app.tapText(texts.search(1))
        app.waitForText(texts.create(1))

        app.back()
        app.waitForText(texts.discardTitle)
        app.tapLastText(currentAppStrings.cancel)
        assertTrue(app.isShown(texts.create(1)))

        // Auch ein Wechsel zu einem anderen Tab verliert nichts
        app.tapDescription(currentAppStrings.navSearch)
        app.reopenImport()
        assertTrue(app.isShown(texts.create(1)))

        app.tapDescription(currentAppStrings.back)
        app.tapLastText(texts.discard)
        app.waitForText(texts.importIntro)
        assertEquals(1, compose.onAllNodes(hasSetTextAction() and hasText("Nordlicht Kollektiv - $kanal")).fetchSemanticsNodes().size)
        app.back()
        app.waitFor("Bibliothek") { !app.isShown(texts.importTitle) }
        assertTrue(app.playlistsNamed(texts.defaultName).isEmpty())
    }

    /** Ohne auf die Eingabeseite zu warten: Der Import ist noch mitten in der Prüfung. */
    private fun DemoApp.reopenImport() {
        openLibrary()
        tapDescription(currentAppStrings.playlistTexts.createNewPlaylist)
        tapText(texts.fromTextOrFile)
        waitForText(texts.importTitle)
    }

    @Test
    fun offlineTheSearchStopsAndKeepsTheList() {
        val app = DemoApp(compose, offline = true)
        app.start()
        app.openImport()
        app.enter("Nordlicht Kollektiv - $kanal\nspotify:track:0000000000000000000001")
        app.tapText(texts.search(1))
        app.waitForText("${currentAppStrings.support.errorNoConnection} ${texts.openSongs(1)}")
        app.waitForText(texts.continueSearch)
        // Der Song mit Adresse braucht keine Suche, zum Anlegen fehlt aber ebenfalls das Netz
        app.tapText(texts.create(1))
        app.waitForText(currentAppStrings.support.errorNoConnection)
        assertTrue(app.isShown(texts.create(1)))
    }

    @Test
    fun worksOnTabletsToo() {
        val app = DemoApp(compose)
        app.start(isTablet = true)
        app.openImport()
        app.enter("Nordlicht Kollektiv - $kanal")
        // Die Tastatur des Handys ist höher als das darauf verkleinerte Tablet und ließe von der Seite nichts übrig
        compose.runOnUiThread {
            val window = compose.activity.window
            WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
        }
        app.scrollTo(texts.search(1))
        app.tapText(texts.search(1))
        app.assertAboveMiniPlayer(texts.create(1))
        app.tapText(texts.create(1))
        app.waitFor("neue Playlist") { app.playlistsNamed(texts.defaultName).isNotEmpty() && !app.isShown(texts.importTitle) }
        app.waitForText(kanal)
    }

    private fun DemoApp.openMenuOf(playlistName: String) {
        openLibrary()
        scrollTo(playlistName)
        tapText(playlistName)
        tapDescription(currentAppStrings.playlistTexts.playlistOptions)
    }

    @Test
    fun ownPlaylistsCanBeExported() {
        val app = DemoApp(compose)
        app.start()
        val playlist = app.data.playlists[1]
        app.openMenuOf(playlist.name)
        app.tapLastText(texts.export)
        val songs = app.songsOf(playlist)
        app.waitForText("${playlist.name} · ${currentAppStrings.playlistTexts.songCount(songs.size)}")
        assertFalse(app.isShown(texts.copyText))
        app.tapText(texts.formatText)
        app.tapText(texts.copyText)
        app.waitForText(texts.textCopied)
        val clipboard = compose.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        var copied = ""
        compose.runOnUiThread { copied = clipboard.primaryClip?.getItemAt(0)?.text.toString() }
        assertEquals(songs.map { "${it.artistLine} - ${it.name}" }, copied.trim().lines())
    }

    @Test
    fun playlistsOfOthersCannotBeExported() {
        val app = DemoApp(compose)
        app.start()
        app.openMenuOf(app.data.playlists[2].name)
        assertFalse(app.isShown(texts.export))
    }

    @Test
    fun likedSongsCanBeExported() {
        val app = DemoApp(compose)
        app.start()
        app.openMenuOf(currentAppStrings.likedSongs)
        app.tapLastText(texts.export)
        val count = runBlocking { app.library.likedTracks(offset = 0, limit = 1).getOrThrow().total }
        app.waitForText("${currentAppStrings.likedSongs} · ${currentAppStrings.playlistTexts.songCount(count)}")
        compose.onAllNodes(hasText(texts.saveFile)).onLast().assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun aHalfFilledPlaylistCanBeContinued() {
        val app = DemoApp(compose)
        var isBroken = true
        val library = object : LibraryRepository by app.library {
            override suspend fun addTracksToPlaylistBatch(playlistId: String, tracks: List<Track>): Result<Unit> =
                if (isBroken) Result.failure(HttpException(Response.error<Unit>(500, "".toResponseBody(null)))) else app.library.addTracksToPlaylistBatch(playlistId, tracks)
        }
        var imported: Playlist? = null
        app.show {
            PlaylistImportScreen(
                viewModel = rememberPlaylistImportViewModel(library),
                bottomContentPadding = 0.dp,
                onBack = {},
                onImported = { playlist, _ -> imported = playlist },
                onReAuthenticate = {},
            )
        }
        app.enter("Nordlicht Kollektiv - $kanal\nMira Sol - Paper Boats")
        app.tapText(texts.search(2))
        app.tapText(texts.create(2))
        app.waitForText(texts.partlyFilled.fill("name" to texts.defaultName, "done" to 0, "total" to 2))

        // Wer jetzt geht, erfährt, was mit der angefangenen Playlist ist
        app.back()
        app.waitForText(texts.discardPartlyText.fill("name" to texts.defaultName))
        app.tapLastText(currentAppStrings.cancel)

        isBroken = false
        app.tapText(texts.continueFilling)
        app.waitFor("fertig") { imported != null }
        assertEquals(listOf(imported), app.playlistsNamed(texts.defaultName).map { it.copy(trackCount = imported!!.trackCount) })
        assertEquals(listOf(kanal, "Paper Boats"), app.songsOf(imported!!).map { it.name })
    }
}
