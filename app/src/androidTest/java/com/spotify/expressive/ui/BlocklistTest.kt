package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.data.blocklist.artistRefs
import com.spotify.expressive.data.blocklist.toBlockedEntry
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.domain.model.BlockedEntry
import com.spotify.expressive.domain.model.BlockedKind
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.i18n.blocklistTexts
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.player.PlayerViewModel
import com.spotify.expressive.ui.settings.SettingsCategory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Songs und Künstler sperren, verwalten und wieder freigeben, in der kompletten Oberfläche mit Beispieldaten. */
@RunWith(AndroidJUnit4::class)
class BlocklistTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val texts get() = currentAppStrings.blocklistTexts
    private val undo get() = currentAppStrings.playerTexts.undo
    private val playerMenu get() = currentAppStrings.playerTexts.moreOptions

    private fun DemoApp.blocked(): List<String> = blocklist.blocklist.value.entries.map { it.name }

    private fun DemoApp.block(vararg songs: Track) = runBlocking<Unit> {
        songs.forEachIndexed { i, song -> blocklist.block(checkNotNull(song.toBlockedEntry(nowMs = i.toLong(), untilMs = null))).getOrThrow() }
    }

    private fun DemoApp.playerViewModel(): PlayerViewModel =
        ViewModelProvider(compose.activity, PlayerViewModel.factory(player, library))[PlayerViewModel::class.java]

    private fun <T> onMain(action: () -> T): T {
        var result: Result<T>? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { result = runCatching(action) }
        return checkNotNull(result).getOrThrow()
    }

    @Test
    fun blockingTheRunningSongSkipsItAndCanBeUndone() {
        val app = DemoApp(compose).apply { start() }
        val (song, next) = app.data.tracks
        runBlocking { app.player.resume() }
        app.openPlayer()
        app.tapDescription(playerMenu)
        app.tapText(texts.block)
        app.waitForText(texts.thisSong)
        song.artists.forEach { app.waitForText(texts.allBy.fill("name" to it)) }
        app.tapText(texts.days30)

        app.waitForText(texts.blockedForDays.fill("name" to song.name))
        app.waitFor("nächster Song") { app.player.current()?.uri == next.uri }
        assertEquals(listOf(song.name), app.blocked())
        assertEquals(30, app.blocklist.blocklist.value.entries.single().daysLeft(System.currentTimeMillis()))
        app.tapText(undo)
        app.waitFor("leere Sperrliste") { app.blocked().isEmpty() }
        app.settle()
        assertEquals("nur ein Sprung", next.uri, app.player.current()?.uri)
    }

    @Test
    fun anArtistIsBlockedAndAllowedAgainOnTheirPage() {
        val app = DemoApp(compose).apply { start() }
        val artist = app.data.tracks.first().artistRefs.first().name
        app.openPlayer()
        app.tapDescription(playerMenu)
        app.tapText(currentAppStrings.featureTexts.goToArtist)
        app.waitForText(currentAppStrings.browseTexts.popularSongs)

        app.tapDescription(texts.artistMenu)
        app.tapText(texts.block)
        assertFalse("nur der Künstler steht zur Wahl", app.isShown(texts.thisSong))
        app.tapText(texts.forever)
        app.waitForText(texts.blockedForever.fill("name" to artist))
        assertEquals(listOf(BlockedKind.ARTIST), app.blocklist.blocklist.value.entries.map { it.kind })

        // Der angehaltene Song dieses Künstlers wird beim Weiterspielen übersprungen
        runBlocking { app.player.resume() }
        app.waitFor("Song eines anderen Künstlers") { app.player.current()?.artists?.contains(artist) == false }

        app.tapDescription(texts.artistMenu)
        app.tapText(texts.playAgain)
        app.waitForText(texts.unblocked.fill("name" to artist))
        assertTrue(app.blocked().isEmpty())
    }

    @Test
    fun theListInTheSettingsLiftsBlocks() {
        val app = DemoApp(compose)
        val (first, second) = app.data.tracks
        app.block(first, second)
        app.start()
        app.tapDescription(currentAppStrings.settings)
        val category = currentAppStrings.settingsCategoryTitle(SettingsCategory.PLAYBACK)
        app.scrollTo(category)
        app.tapText(category)
        app.scrollTo(texts.button(2))
        app.tapText(texts.button(2))
        app.waitForText(texts.info)
        assertTrue(app.isShown(first.name) && app.isShown(second.name))

        app.tapDescription(texts.unblockDescription.fill("name" to first.name))
        app.waitForText(texts.unblocked.fill("name" to first.name))
        assertEquals(listOf(second.name), app.blocked())
        app.tapText(undo)
        app.waitFor("beide Sperren") { app.blocked().toSet() == setOf(first.name, second.name) }

        app.tapText(texts.unblockAll)
        app.waitForText(texts.unblockAllTitle)
        assertEquals("erst nach der Nachfrage", 2, app.blocked().size)
        app.tapLastText(texts.unblockAll)
        app.waitForText(texts.emptyTitle)
        assertFalse(app.isShown(texts.unblockAllTitle))
        assertTrue(app.blocked().isEmpty())
        app.tapText(undo)
        app.waitFor("beide Sperren") { app.blocked().size == 2 }
    }

    @Test
    fun listsLeaveBlockedSongsOutButATappedSongPlays() {
        val app = DemoApp(compose).apply { start() }
        val songs = app.data.tracks.distinctBy { it.name }.take(5)
        app.block(songs[0], songs[2])
        app.waitFor("Sperren") { app.blocked().size == 2 }
        val viewModel = app.playerViewModel()

        assertTrue(onMain { viewModel.playTracks(songs, startIndex = 0, isStartChosen = false) })
        app.waitFor("erster erlaubter Song") { app.player.current()?.uri == songs[1].uri }
        assertEquals(listOf(songs[3], songs[4]).map { it.uri }, app.player.upcoming().map { it.uri })

        assertTrue(onMain { viewModel.playTracks(songs, startIndex = 2) })
        app.waitFor("angetippter Song") { app.player.current()?.uri == songs[2].uri }
        repeat(4) { app.settle() }
        assertEquals("läuft trotz Sperre", songs[2].uri, app.player.current()?.uri)
        assertEquals(songs[3].uri, app.player.upcoming().first().uri)

        assertFalse(onMain { viewModel.playTracks(listOf(songs[0], songs[2]), startIndex = 0, shuffle = true) })
        app.waitForText(texts.allBlocked)
        assertEquals(songs[2].uri, app.player.current()?.uri)
    }

    @Test
    fun anExpiredBlockIsGoneAndTheEmptyListExplainsItself() {
        val app = DemoApp(compose)
        val song = app.data.tracks.first()
        runBlocking {
            app.blocklist.block(checkNotNull(song.toBlockedEntry(nowMs = 0L, untilMs = BlockedEntry.DAY_MS))).getOrThrow()
        }
        app.start()
        app.tapDescription(currentAppStrings.settings)
        val category = currentAppStrings.settingsCategoryTitle(SettingsCategory.PLAYBACK)
        app.scrollTo(category)
        app.tapText(category)
        app.scrollTo(texts.title)
        app.tapText(texts.title)
        app.waitForText(texts.emptyTitle)
        assertTrue(app.isShown(texts.emptyHint))
        assertTrue(app.blocked().isEmpty())
    }
}
