package com.spotify.expressive.ui

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.di.PendingAppLaunchAction
import com.spotify.expressive.system.AndroidPlaylistShortcuts
import com.spotify.expressive.system.PlaylistIcon
import com.spotify.expressive.system.PlaylistShortcut
import com.spotify.expressive.system.PlaylistShortcutTarget
import com.spotify.expressive.system.PlaylistShortcuts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.homeScreenTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.playlistTransferTexts
import com.spotify.expressive.ui.navigation.PlaylistDetailRoute
import com.spotify.expressive.ui.shortcut.rememberPlaylistShortcutOpener
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.roundToInt

/** „Zum Startbildschirm hinzufügen“: wo es angeboten wird, das Blatt dazu und das gezeichnete Symbol. */
@RunWith(AndroidJUnit4::class)
class PlaylistShortcutTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val android = AndroidPlaylistShortcuts(context)
    private val texts get() = currentAppStrings.homeScreenTexts
    private val messages = mutableListOf<String>()

    private class FakeShortcuts(
        private val existing: PlaylistShortcut? = null,
        private val accepts: Boolean = true,
    ) : PlaylistShortcuts {
        val calls = mutableListOf<Pair<String, PlaylistShortcut>>()
        override suspend fun isSupported() = true
        override suspend fun find(playlistId: String) = existing?.takeIf { it.playlistId == playlistId }
        override suspend fun icon(coverUrl: String?) = createBitmap(8, 8).let { PlaylistIcon(it, it) }
        override suspend fun update(shortcut: PlaylistShortcut, icon: PlaylistIcon) = accepts.also { calls += "ändern" to shortcut }
        override suspend fun request(shortcut: PlaylistShortcut, icon: PlaylistIcon) = accepts.also { calls += "anlegen" to shortcut }
    }

    private fun openSheet(shortcuts: PlaylistShortcuts) = DemoApp(compose).apply {
        show {
            val open = rememberPlaylistShortcutOpener("test", onMessage = { messages += it }, shortcuts = shortcuts)
            if (open != null) Button(onClick = { open(PlaylistShortcutTarget("p1", "Paper Boats", null)) }) { Text("Blatt") }
        }
        tapText("Blatt")
        waitForDescription(texts.iconPreview)
    }

    private fun assumePinningWorks() = assumeTrue("Startbildschirm nimmt keine Symbole an", runBlocking { android.isSupported() })

    private fun nameInSheet() = compose.onNode(hasSetTextAction()).fetchSemanticsNode().config.toString()

    @Test
    fun newIconTakesNameAndChoiceFromTheSheet() {
        val shortcuts = FakeShortcuts()
        val app = openSheet(shortcuts)
        assertFalse(app.isShown(texts.alreadyAdded))
        compose.onNode(hasSetTextAction()).performTextReplacement("   ")
        app.settle()
        compose.onNode(hasText(texts.add)).assertIsNotEnabled()

        compose.onNode(hasSetTextAction()).performTextReplacement(" Morgens ")
        app.settle()
        app.tapText(texts.tapOpens)
        app.tapText(texts.add)
        app.waitFor("geschlossenes Blatt") { !app.isShown(texts.iconName) }
        assertEquals(listOf("anlegen" to PlaylistShortcut("p1", "Morgens", playsOnTap = false)), shortcuts.calls)
        assertTrue("Den Rest sagt der Dialog des Systems: $messages", messages.isEmpty())
    }

    @Test
    fun existingIconIsChangedInPlace() {
        val existing = PlaylistShortcut("p1", "Mein Name", playsOnTap = false)
        val shortcuts = FakeShortcuts(existing)
        val app = openSheet(shortcuts)
        assertTrue(app.isShown(texts.alreadyAdded))
        assertTrue(nameInSheet().contains("Mein Name"))
        app.tapText(texts.tapPlays)
        app.tapText(texts.updateIcon)
        app.waitFor("Meldung") { messages == listOf(texts.iconUpdated) }
        assertEquals(listOf("ändern" to existing.copy(playsOnTap = true)), shortcuts.calls)
    }

    @Test
    fun refusedIconIsReported() {
        val existing = PlaylistShortcut("p1", "Mein Name", playsOnTap = true)
        val shortcuts = FakeShortcuts(existing, accepts = false)
        val app = openSheet(shortcuts)
        app.tapText(texts.addAnother)
        app.waitFor("Meldung") { messages == listOf(texts.iconNotAccepted) }
        assertEquals(listOf("anlegen" to existing), shortcuts.calls)
    }

    @Test
    fun playlistPageOffersTheIconButLikedSongsDoNot() {
        assumePinningWorks()
        val app = DemoApp(compose).apply { start() }
        val playlist = app.data.playlists[5]
        app.launch(PendingAppLaunchAction.OpenPlaylist(playlist.id, play = false))
        app.tapDescription(currentAppStrings.playlistTexts.playlistOptions)
        app.tapText(texts.addToHomeScreen)
        app.waitForDescription(texts.iconPreview)
        assertTrue(nameInSheet().contains(playlist.name))
        app.backInFrontWindow()
        app.waitFor("geschlossenes Blatt") { !app.isShown(texts.iconName) }

        app.launch(PendingAppLaunchAction.OpenPlaylist(PlaylistDetailRoute.LIKED_SONGS_ID, play = false))
        app.waitForText(currentAppStrings.likedSongs)
        app.tapDescription(currentAppStrings.playlistTexts.playlistOptions)
        app.waitForText(currentAppStrings.playlistTransferTexts.export)
        assertFalse(app.isShown(texts.addToHomeScreen))
    }

    @Test
    fun libraryOffersTheIconOnLongPress() {
        assumePinningWorks()
        val app = DemoApp(compose).apply { start() }
        app.tapDescription(currentAppStrings.navLibrary)
        val playlist = app.data.playlists[0]
        app.scrollTo(playlist.name)
        app.waitForText(playlist.name).performTouchInput { longClick() }
        app.settle()
        app.tapText(texts.addToHomeScreen)
        app.waitForDescription(texts.iconPreview)
        assertTrue(nameInSheet().contains(playlist.name))
    }

    /** Ob Android das Symbol so annimmt, zeigt nur der echte Startbildschirm. Der Test bricht dessen Nachfrage ab. */
    @Test
    fun homeScreenAsksBeforeAddingTheIcon() {
        assumePinningWorks()
        val app = DemoApp(compose).apply { show { Text("Hier") } }
        val automation = instrumentation.uiAutomation
        fun frontPackage() = automation.rootInActiveWindow?.packageName?.toString()
        app.waitFor("Testseite") { frontPackage() == context.packageName }
        val accepted = runBlocking {
            android.request(PlaylistShortcut("37i9dQZF1DXcBWIGoYBM5M", "Paper Boats", playsOnTap = true), android.icon(null))
        }
        assertTrue(accepted)
        app.waitFor("Nachfrage des Startbildschirms", timeoutMs = 30_000L) { frontPackage().let { it != null && it != context.packageName } }
        automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        app.waitFor("zurück in der App", timeoutMs = 30_000L) { frontPackage() == context.packageName }
    }

    @Test
    fun iconShowsTheMiddleOfTheCoverUndistorted() {
        // Querformat: außen rot, in der quadratischen Mitte ein grüner Kreis auf Blau
        val cover = createBitmap(600, 300)
        Canvas(cover).run {
            drawColor(Color.RED)
            drawRect(150f, 0f, 450f, 300f, Paint().apply { color = Color.BLUE })
            drawCircle(300f, 150f, 100f, Paint().apply { color = Color.GREEN })
        }
        val file = File(context.cacheDir, "test_shortcut_cover.png")
        file.outputStream().use { cover.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val icon = runBlocking { android.icon(file.toUri().toString()) }
        file.delete()

        val density = context.resources.displayMetrics.density
        val size = (108 * density).roundToInt()
        assertEquals(size to size, icon.bitmap.width to icon.bitmap.height)
        assertEquals((72 * density).roundToInt(), icon.preview.width)
        /** Farbe im Abstand zur Mitte, in dp. */
        fun at(x: Int, y: Int) = icon.bitmap.getPixel(size / 2 + (x * density).roundToInt(), size / 2 + (y * density).roundToInt())
        for ((x, y) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
            at(22 * x, 22 * y).let { assertTrue("Kreis bei $x/$y: ${Integer.toHexString(it)}", Color.green(it) > 200 && Color.blue(it) < 60) }
            at(28 * x, 28 * y).let { assertTrue("daneben bei $x/$y: ${Integer.toHexString(it)}", Color.blue(it) > 200 && Color.green(it) < 60) }
        }
        at(35, 35).let { assertTrue("sichtbare Ecke: ${Integer.toHexString(it)}", Color.blue(it) > 200 && Color.red(it) < 60) }
        at(50, 50).let { assertTrue("Rand: ${Integer.toHexString(it)}", Color.alpha(it) == 255 && Color.blue(it) in 60..200 && Color.red(it) < 60) }
    }

    @Test
    fun withoutACoverThereIsAPlainIcon() {
        val plain = runBlocking { android.icon(null) }.bitmap
        val size = plain.width
        val symbol = (0 until size).flatMap { x -> (0 until size).map { y -> x to y } }.filter { (x, y) -> Color.green(plain.getPixel(x, y)) > 150 }
        assertTrue("Symbol fehlt", symbol.size > 100)
        val safeRadius = size * 33f / 108f
        assertTrue(
            "ragt aus dem sicheren Bereich",
            symbol.all { (x, y) -> (x - size / 2f).let { it * it } + (y - size / 2f).let { it * it } <= safeRadius * safeRadius },
        )
        assertEquals(255, Color.alpha(plain.getPixel(0, 0)))
        assertTrue("Cover nicht ladbar", runBlocking { android.icon("file:///gibt/es/nicht.png") }.bitmap.sameAs(plain))
    }
}
