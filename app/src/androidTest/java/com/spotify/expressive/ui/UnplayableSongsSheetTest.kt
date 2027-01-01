package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.domain.model.UnplayableReason
import com.spotify.expressive.ui.components.formatDuration
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistCareTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** „Nicht mehr abspielbare Songs“ mit Beispieldaten. */
@RunWith(AndroidJUnit4::class)
class UnplayableSongsSheetTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val texts get() = currentAppStrings.playlistCareTexts
    private val remove get() = currentAppStrings.playlistTexts.remove

    private fun DemoApp.songIds(id: String = ID): List<String> = runBlocking {
        library.playlistTracks(id, offset = 0, limit = 200, forceRefresh = true).getOrThrow().items.map { it.id }
    }

    private fun DemoApp.openCheck() = apply {
        start()
        share("https://spotify.link/playlist-$ID")
        waitForText(data.tracksOf(ID).first().name)
        check()
    }

    private fun DemoApp.check() {
        tapDescription(currentAppStrings.playlistTexts.playlistOptions)
        tapText(texts.unplayableSongs)
    }

    @Test
    fun playablePlaylistIsSaidToBeFine() {
        val app = DemoApp(compose).openCheck()
        app.waitForText(texts.allPlayable(app.songIds().size))
        assertFalse(app.isShown(texts.removeAll))
    }

    @Test
    fun goneSongIsReplacedAtItsPlace() {
        val app = DemoApp(compose)
        val gone = app.data.tracksOf(ID)[3]
        val other = gone.copy(id = "neu", uri = "spotify:track:neu", albumName = "Die größten Erfolge", releaseYear = "2020")
        app.library.unplayable[gone.uri] = UnplayableReason.MARKET
        app.library.otherVersions += other
        app.openCheck()
        val before = app.songIds()
        app.waitForText(texts.unplayable(1))
        app.waitForText(texts.reason(UnplayableReason.MARKET))

        app.tapText(texts.findReplacement)
        app.waitForText("Die größten Erfolge • 2020 • ${formatDuration(other.durationMs)}")
        app.tapText(texts.replace)
        app.waitForText(texts.replaceTitle)
        assertEquals("erst nach der Rückfrage", before, app.songIds())
        app.tapLastText(texts.replace)
        app.waitForText(texts.replaced.fill("name" to gone.name))
        assertEquals(before.map { if (it == gone.id) "neu" else it }, app.songIds())
        assertFalse(app.isShown(texts.findReplacement))
    }

    @Test
    fun goneSongsAreRemovedOneByOneOrAllAtOnce() {
        val app = DemoApp(compose)
        val gone = app.data.tracksOf(ID).slice(listOf(2, 5, 9))
        gone.zip(listOf(UnplayableReason.PRODUCT, UnplayableReason.EXPLICIT, UnplayableReason.OTHER)) { song, reason ->
            app.library.unplayable[song.uri] = reason
        }
        app.openCheck()
        val before = app.songIds()
        app.waitForText(texts.unplayable(3))

        app.tapText(remove)
        app.waitForText(texts.removeMessage.fill("name" to gone[0].name))
        app.tapText(currentAppStrings.cancel)
        assertEquals(before, app.songIds())
        app.tapText(remove)
        app.tapLastText(remove)
        app.waitForText(texts.removed(1))
        assertEquals(before - gone[0].id, app.songIds())
        app.waitForText(texts.unplayable(2))

        app.tapText(texts.removeAll)
        app.waitForText(texts.removeAllTitle.fill("count" to 2))
        app.tapLastText(remove)
        app.waitForText(texts.removed(2))
        assertEquals(before - gone.map { it.id }.toSet(), app.songIds())
        assertFalse(app.isShown(texts.removeAll))

        // Die Seite dahinter zeigt sie ebenfalls nicht mehr
        app.backInFrontWindow()
        assertFalse("Sheet geschlossen", app.isShown(texts.unplayableSongs))
        app.waitForText(app.data.tracksOf(ID).first().name)
        assertFalse(app.isShown(gone[0].name))
    }

    @Test
    fun likedSongsAreCheckedToo() {
        val app = DemoApp(compose)
        val liked = runBlocking { app.library.likedTracks(0, 200).getOrThrow().items }
        val gone = liked[4]
        app.library.unplayable[gone.uri] = UnplayableReason.MARKET
        app.start()
        app.tapDescription(currentAppStrings.navLibrary)
        app.tapText(currentAppStrings.likedSongs)
        app.waitForText(liked.first().name)
        app.check()
        app.waitForText(texts.unplayable(1))
        app.tapText(remove)
        app.waitForText(texts.removeLikedMessage.fill("name" to gone.name))
        app.tapLastText(remove)
        app.waitForText(texts.removed(1))
        assertEquals(false, runBlocking { app.library.isLiked(listOf(gone.id)).getOrThrow().single() })
        assertTrue(runBlocking { app.library.isLiked(listOf(liked[5].id)).getOrThrow().single() })
    }

    private companion object {
        const val ID = "playlist1"
    }
}
