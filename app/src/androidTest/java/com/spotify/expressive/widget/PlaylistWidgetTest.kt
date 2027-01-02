package com.spotify.expressive.widget

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.SizeF
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.graphics.createBitmap
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.spotify.expressive.MainActivity
import com.spotify.expressive.R
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.data.settings.AppLanguage
import com.spotify.expressive.di.PendingAppLaunchAction
import com.spotify.expressive.domain.repository.AuthState
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.homeScreenTexts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import kotlin.math.roundToInt

/** Widget mit Lieblings-Playlists: die Ansichten selbst und der ganze Weg über Androids Widget-Dienst. */
@RunWith(AndroidJUnit4::class)
class PlaylistWidgetTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val container = (context.applicationContext as SpotifyApplication).container
    private val density = context.resources.displayMetrics.density
    private val texts get() = currentAppStrings.homeScreenTexts

    private val tiles = List(10) { PlaylistTile("0123456789abcdefghijk$it", "Playlist $it", "bild$it") }
    private val content = PlaylistWidgetContent.Playlists(tiles)
    private val fourByTwo = SizeF(276f, 220f)

    private fun cover(size: Int = 40) = createBitmap(size, size).apply { eraseColor(Color.MAGENTA) }

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun waitFor(what: String, condition: () -> Boolean) {
        repeat(300) {
            var isMet = false
            onMain { isMet = condition() }
            if (isMet) return
            Thread.sleep(50L)
        }
        throw AssertionError("Nicht eingetreten: $what")
    }

    private fun assumeLoggedOut() {
        waitFor("Anmeldestatus") { container.authRepository.authState.value != AuthState.Loading }
        assumeTrue("nur ohne Anmeldung", container.authRepository.authState.value == AuthState.LoggedOut)
    }

    private fun View.layOut(size: SizeF) {
        val width = (size.width * density).roundToInt()
        val height = (size.height * density).roundToInt()
        measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        layout(0, 0, width, height)
    }

    private val View.all: List<View> get() = listOf(this) + ((this as? ViewGroup)?.descendants?.toList().orEmpty())
    private val View.tiles: List<View> get() = all.filter { it.id == R.id.widget_playlist_tile }
    private val View.covers: List<Bitmap> get() = all.filterIsInstance<ImageView>().mapNotNull { (it.drawable as? BitmapDrawable)?.bitmap }
    private val View.shownTexts: List<String>
        get() = all.filterIsInstance<TextView>().filter { it.isShownInside() }.map { it.text.toString() }

    /** `isShown` gilt nur in einem Fenster. */
    private fun View.isShownInside(): Boolean = isVisible && ((parent as? View)?.isShownInside() ?: true)

    private fun views(content: PlaylistWidgetContent, size: SizeF, covers: Map<String, Bitmap> = emptyMap()): RemoteViews =
        playlistWidgetViews(context, content, listOf(size), covers)

    private fun show(views: RemoteViews, size: SizeF): View {
        lateinit var root: View
        onMain { root = views.apply(context, FrameLayout(context)).apply { layOut(size) } }
        return root
    }

    private fun assertOnlyHint(hint: String, root: View) {
        assertEquals(listOf(hint), root.shownTexts)
        assertEquals(hint, root.all.first { it.id == android.R.id.background }.contentDescription)
        assertTrue(root.tiles.isEmpty() && root.covers.isEmpty())
    }

    @Test
    fun everyTileShowsItsPlaylistAndCanBeTapped() {
        val loaded = tiles.associate { it.id to cover() } - tiles[3].id
        for (size in listOf(fourByTwo, SizeF(380f, 220f), SizeF(203f, 102f), SizeF(110f, 50f))) {
            val grid = playlistWidgetGrid(context, size, tiles.size)
            val root = show(views(content, size, loaded), size)
            assertEquals("$size", grid.tileCount, root.tiles.size)
            root.tiles.forEachIndexed { index, tile ->
                val label = "$size, Kachel $index"
                assertEquals(label, texts.playName.fill("name" to tiles[index].name), tile.contentDescription)
                assertTrue(label, tile.hasOnClickListeners() && tile.width >= 48 * density - 1 && tile.height >= 48 * density - 1)
                val picture = tile.findViewById<ImageView>(R.id.widget_playlist_cover)
                assertEquals(label, (grid.coverDp * density).roundToInt(), picture.width)
                assertEquals(label, picture.width, picture.height)
                assertTrue(label, picture.top >= 0 && picture.left >= 0 && picture.right <= tile.width && picture.bottom <= tile.height)
                assertNotNull(label, picture.drawable)
                assertEquals("$label, sonst der Platzhalter", index != 3, picture.drawable is BitmapDrawable)
            }
            assertEquals("$size", if (grid.showsNames) tiles.take(grid.tileCount).map { it.name } else emptyList(), root.shownTexts)
        }
    }

    @Test
    fun hintReplacesEverythingFromBefore() {
        val root = show(views(content, fourByTwo, tiles.associate { it.id to cover() }), fourByTwo)
        onMain { views(PlaylistWidgetContent.Playlists(tiles.take(5)), fourByTwo).reapply(context, root) }
        assertEquals(tiles.take(5).map { it.name }, root.shownTexts)

        onMain { views(PlaylistWidgetContent.LoggedOut, fourByTwo).reapply(context, root) }
        assertOnlyHint(texts.widgetLoggedOut, root)
        val small = SizeF(110f, 50f)
        assertOnlyHint(texts.widgetEmpty, show(views(PlaylistWidgetContent.Empty, small), small))
    }

    @Test
    fun tappingATilePlaysItsPlaylist() {
        assumeLoggedOut()
        container.consumeLaunchAction()
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val root = views(content, fourByTwo).apply(activity, FrameLayout(activity))
                activity.setContentView(root)
                root.tiles[2].performClick()
            }
            waitFor("Playlist vorgemerkt") {
                (container.pendingLaunchAction.value as? PendingAppLaunchAction.OpenPlaylist)?.run { playlistId == tiles[2].id && play } == true
            }
            container.consumeLaunchAction()
            onMain {
                val monitor = ActivityLifecycleMonitorRegistry.getInstance()
                listOf(Stage.CREATED, Stage.STARTED, Stage.RESUMED, Stage.PAUSED, Stage.STOPPED)
                    .flatMap { monitor.getActivitiesInStage(it) }
                    .filterIsInstance<MainActivity>()
                    .forEach { it.finish() }
            }
        }
    }

    @Test
    fun pickerShowsNameAndPreviewNextToTheOtherWidgets() {
        val providers = AppWidgetManager.getInstance(context).getInstalledProvidersForPackage(context.packageName, null)
        assertEquals(5, providers.size)
        val info = providers.single { it.provider.className == PlaylistWidgetProvider::class.java.name }
        assertEquals(context.getString(R.string.widget_playlists_name), info.loadLabel(context.packageManager))
        assertEquals(context.getString(R.string.widget_playlists_desc), info.loadDescription(context)?.toString())
        assertEquals(R.layout.widget_playlists_preview, info.previewLayout)
        assertNull("braucht keine Einrichtung", info.configure)
        val samples = listOf("en", "de", "es", "fr", "pt", "it").associateWith { language ->
            val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
            lateinit var preview: View
            onMain { preview = LayoutInflater.from(context.createConfigurationContext(config)).inflate(R.layout.widget_playlists_preview, null) }
            preview.shownTexts
        }
        assertTrue("$samples", samples.values.all { names -> names.size == 8 && names.none { it.isBlank() } })
        assertEquals("$samples", 6, samples.values.toSet().size)
    }

    @Test
    fun sizesComeFromTheHomeScreen() {
        val range = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 200)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 400)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 100)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 300)
        }
        assertEquals(listOf(SizeF(200f, 300f), SizeF(400f, 100f)), widgetSizes(range))
        range.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(210f, 290f), SizeF(0f, 0f)))
        assertEquals(listOf(SizeF(210f, 290f)), widgetSizes(range))
        assertEquals("ohne Angabe ein brauchbarer Ersatz", 1, widgetSizes(Bundle.EMPTY).size)
    }

    private fun shell(command: String) =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }

    /** Echter Widget-Dienst, echter Provider. Nur was das Widget nach der Anmeldung zeigen soll, kommt aus dem Test. */
    @Test
    fun widgetOnTheHomeScreenFollowsTheAccount() {
        waitFor("Anmeldestatus") { container.authRepository.authState.value != AuthState.Loading }
        val isLoggedOut = container.authRepository.authState.value == AuthState.LoggedOut
        val user = Process.myUid() / 100_000
        val manager = AppWidgetManager.getInstance(context)
        val host = AppWidgetHost(context, 4711)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        shell("appwidget grantbind --package ${context.packageName} --user $user")
        try {
            val id = host.allocateAppWidgetId()
            val size = SizeF(380f, 220f)
            val options = Bundle().apply {
                putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(size, SizeF(640f, 110f)))
            }
            assertTrue(manager.bindAppWidgetIdIfAllowed(id, ComponentName(context, PlaylistWidgetProvider::class.java), options))
            lateinit var view: AppWidgetHostView
            onMain {
                view = host.createView(context, id, manager.getAppWidgetInfo(id))
                // Die gemeldeten Größen gelten wie auf echten Startbildschirmen ohne den Rand, den Android hier vorgibt
                view.setPadding(0, 0, 0, 0)
                host.startListening()
            }
            fun waitForWidget(what: String, condition: () -> Boolean) = waitFor(what) {
                view.layOut(size)
                condition()
            }
            waitForWidget("Anfang, angemeldet: ${!isLoggedOut}") {
                if (isLoggedOut) view.shownTexts == listOf(texts.widgetLoggedOut) else view.shownTexts.isNotEmpty()
            }

            // Zehn verschiedene Cover in voller Größe: Android muss das Widget noch annehmen
            val shown = MutableStateFlow<PlaylistWidgetContent>(content)
            val isSlow = MutableStateFlow(false)
            val updater = PlaylistWidgetUpdater(context, shown, flowOf(AppLanguage.SYSTEM), scope) { url, _ ->
                if (isSlow.value) delay(1_500L)
                if (url == "bild3") null else cover(320)
            }
            waitForWidget("zehn Kacheln") { view.tiles.size == 10 }
            onMain {
                assertEquals(tiles.map { it.name }, view.shownTexts)
                assertEquals("eines ließ sich nicht laden", 9, view.covers.size)
            }
            shown.value = PlaylistWidgetContent.Playlists(tiles.reversed())
            waitForWidget("neue Reihenfolge") { view.shownTexts == tiles.reversed().map { it.name } }

            // Abmelden, während das Widget noch Cover lädt: Danach darf nichts davon wieder auftauchen
            isSlow.value = true
            scope.launch { updater.update(intArrayOf(id)) }
            Thread.sleep(800L)
            shown.value = PlaylistWidgetContent.LoggedOut
            waitForWidget("Hinweis nach dem Abmelden") { view.shownTexts == listOf(texts.widgetLoggedOut) }
            Thread.sleep(2_500L)
            onMain { assertOnlyHint(texts.widgetLoggedOut, view) }
        } finally {
            scope.cancel()
            onMain { host.stopListening() }
            host.deleteHost()
            shell("appwidget revokebind --package ${context.packageName} --user $user")
        }
    }
}
