package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.data.settings.LibraryViewMode
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.di.PendingAppLaunchAction
import com.spotify.expressive.ui.i18n.collectionTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.library.FolderPlayButtons
import com.spotify.expressive.ui.library.FolderPlaybackUiState
import com.spotify.expressive.ui.library.LibraryPlaylistSortOption
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Ganze Ordner abspielen und mischen, in der kompletten Oberfläche mit Beispieldaten. */
@RunWith(AndroidJUnit4::class)
class FolderPlaybackTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val settings by lazy { (compose.activity.application as SpotifyApplication).container.settingsRepository }
    private val texts get() = currentAppStrings.collectionTexts
    private val play get() = currentAppStrings.playerTexts.playVerb

    private fun removeFolders() = settings.libraryFolders.value.forEach { settings.deleteLibraryFolder(it.id) }

    @Before
    fun setUp() {
        removeFolders()
        settings.setLibraryPlaylistSortOption(LibraryPlaylistSortOption.DEFAULT.name)
        settings.setLibraryViewMode(LibraryViewMode.LIST)
    }

    @After
    fun tearDown() {
        removeFolders()
        settings.setLibraryViewMode(LibraryViewMode.LIST)
    }

    /** Startet die App mit dem Ordner „Training“ aus [playlistIds] und blättert in der Bibliothek zu ihm. */
    private fun startWithFolder(vararg playlistIds: String) = DemoApp(compose).apply {
        settings.createLibraryFolder(FOLDER, playlistIds.toList())
        start()
        waitFor("Ordner gespeichert") { settings.libraryFolders.value.any { it.name == FOLDER } }
        tapDescription(currentAppStrings.navLibrary)
        scrollTo(FOLDER)
    }

    private fun DemoApp.openFolder() {
        tapText(FOLDER)
        waitForText(texts.shuffle)
    }

    private fun DemoApp.songsOf(vararg playlistIds: String) =
        playlistIds.flatMap { data.tracksOf(it) }.map { it.uri }.distinct()

    private val DemoApp.startedSongs get() = player.rememberedSession?.second.orEmpty()

    @Test
    fun toolbarPlaysTheWholeFolderInOrder() {
        // Absichtlich nicht in Anzeigereihenfolge im Ordner abgelegt
        val app = startWithFolder("playlist3", "playlist1", "playlist2")
        app.openFolder()
        app.tapLastText(play)

        val expected = app.songsOf("playlist1", "playlist2", "playlist3")
        app.waitForText(texts.folderStarted(FOLDER, expected.size, shuffled = false))
        assertEquals(expected, app.startedSongs)
        app.waitFor("läuft") { app.player.playerState.value.trackUri == expected.first() && app.player.playerState.value.isPlaying }
    }

    @Test
    fun toolbarShufflesAndStartsAtMostEightySongs() {
        // „playlist0“ enthält alle 160 Songs und drei doppelte
        val app = startWithFolder("playlist0", "playlist1")
        app.openFolder()
        app.tapText(texts.shuffle)

        app.waitForText(texts.folderStarted(FOLDER, 80, shuffled = true))
        assertEquals(80, app.startedSongs.distinct().size)
        assertNotEquals(app.songsOf("playlist0").take(80), app.startedSongs)
        assertTrue("Auch Songs jenseits der ersten 100", app.startedSongs.any { it in app.songsOf("playlist0").drop(100) })
    }

    @Test
    fun cardMenuPlaysAndShufflesInListAndGrid() {
        val app = startWithFolder("playlist1", "playlist2")
        val expected = app.songsOf("playlist1", "playlist2")
        app.tapDescription(currentAppStrings.playlistTexts.folderOptions)
        app.tapLastText(play)
        app.waitForText(texts.folderStarted(FOLDER, expected.size, shuffled = false))
        assertEquals(expected, app.startedSongs)

        settings.setLibraryViewMode(LibraryViewMode.GRID)
        app.settle()
        app.scrollTo(FOLDER)
        app.tapDescription(currentAppStrings.playlistTexts.folderOptions)
        app.tapLastText(texts.shuffle)
        app.waitForText(texts.folderStarted(FOLDER, expected.size, shuffled = true))
        assertEquals(expected.toSet(), app.startedSongs.toSet())
        assertNotEquals(expected, app.startedSongs)
    }

    @Test
    fun secondTapCancelsAndAnotherStartWins() {
        val app = startWithFolder("playlist1", "playlist2")
        app.openFolder()
        var answer = CompletableDeferred<Unit>()
        app.library.onLoadPlaylistTracks = { answer.await() }

        app.tapText(texts.shuffle)
        app.tapLastText(currentAppStrings.cancel)
        app.waitForText(texts.shuffle)
        answer.complete(Unit)
        app.settle()
        assertNull("Abgebrochen heißt: nichts startet", app.player.rememberedSession)

        answer = CompletableDeferred()
        app.tapText(texts.shuffle)
        app.waitForText(currentAppStrings.cancel)
        app.launch(PendingAppLaunchAction.ShuffleLikedSongs)
        app.waitFor("Lieblingssongs laufen") { app.startedSongs.isNotEmpty() }
        val liked = app.startedSongs
        answer.complete(Unit)
        app.settle()
        assertEquals("Der Ordner funkt nicht dazwischen", liked, app.startedSongs)
        app.waitForText(texts.shuffle)
    }

    @Test
    fun emptyAndUnplayableFoldersAreExplained() {
        // „playlist4“ enthält keine Songs
        val app = startWithFolder("playlist4")
        app.openFolder()
        app.tapText(texts.shuffle)
        app.waitForText(texts.folderEmpty.replace("{folder}", FOLDER))
        assertNull(app.player.rememberedSession)
    }

    @Test
    fun folderWithoutPlaylistsOffersNothingToPlay() {
        val app = startWithFolder()
        app.tapDescription(currentAppStrings.playlistTexts.folderOptions)
        app.waitForText(currentAppStrings.managePlaylists)
        assertEquals(0, app.count(texts.shuffle))
    }

    @Test
    fun buttonsFitOnNarrowPhonesWithLargeText() {
        val app = DemoApp(compose)
        app.show {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(1.6f)) {
                FolderPlayButtons("f", FolderPlaybackUiState(), onPlay = {}, modifier = Modifier.width(256.dp))
            }
        }
        val first = compose.onNodeWithText(play).getUnclippedBoundsInRoot()
        val second = compose.onNodeWithText(texts.shuffle).getUnclippedBoundsInRoot()
        assertTrue("$first $second", first.right <= second.left && second.right <= 256.dp)
        assertTrue("$first $second", second.right - second.left >= 48.dp && first.bottom - first.top >= 40.dp)
    }

    private companion object {
        const val FOLDER = "Training"
    }
}
