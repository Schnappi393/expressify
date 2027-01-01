package com.spotify.expressive.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.core.graphics.Insets
import androidx.core.net.toUri
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.SavedStateHandle
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotify.expressive.data.cover.CoverFiles
import com.spotify.expressive.data.repository.PlaylistCoverProcessor
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.domain.model.CoverBackground
import com.spotify.expressive.domain.model.CoverContent
import com.spotify.expressive.domain.model.CoverDesign
import com.spotify.expressive.domain.model.CoverPalette
import com.spotify.expressive.domain.model.CoverShape
import com.spotify.expressive.domain.model.CoverSymbol
import com.spotify.expressive.domain.model.CoverTextPosition
import com.spotify.expressive.ui.cover.CoverDesignerContent
import com.spotify.expressive.ui.cover.CoverDesignerUiState
import com.spotify.expressive.ui.cover.CoverDesignerViewModel
import com.spotify.expressive.ui.cover.CoverPainter
import com.spotify.expressive.ui.i18n.coverDesignerTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playlistActionTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.support
import com.spotify.expressive.ui.library.EditPlaylistBottomSheet
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Cover gestalten: von der Auswahl bis zur Bilddatei, die beim Hochladen ankommt. */
@RunWith(AndroidJUnit4::class)
class CoverDesignerTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val texts get() = currentAppStrings.coverDesignerTexts
    private val context get() = compose.activity.applicationContext
    private val files by lazy { CoverFiles(context) }
    private val picker = FakePicker()

    private class FakePicker : ActivityResultRegistry(), ActivityResultRegistryOwner {
        var answer: Uri? = null
        override val activityResultRegistry: ActivityResultRegistry get() = this
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            dispatchResult(requestCode, answer)
        }
    }

    @Before
    fun clear() = runBlocking { files.clear() }

    /** Auch für Regler außerhalb des sichtbaren Bereichs: `performScrollTo` wartet bei angehaltener Uhr endlos. */
    private fun DemoApp.choose(name: String) {
        compose.onAllNodes(hasContentDescription(name)).onLast().performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private fun DemoApp.chip(name: String) {
        compose.onAllNodes(hasText(name)).onLast().performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    /** Der Gestalter und seine Rückfrage haben eigene Fenster. */
    private fun DemoApp.systemBack() {
        Espresso.pressBackUnconditionally()
        settle()
    }

    private fun DemoApp.openEditSheet(covers: MutableList<Uri?> = mutableListOf()) = show { EditSheet(covers) }

    @Composable
    private fun EditSheet(covers: MutableList<Uri?>) {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
            EditPlaylistBottomSheet(
                initialName = "Sommer 2027",
                initialDescription = "",
                currentCoverUrl = null,
                currentLocalCoverUri = null,
                isSaving = false,
                savingStatusText = null,
                errorMessage = null,
                isCoverPermissionError = false,
                onDismiss = {},
                onSave = { _, _, cover -> covers += cover },
            )
        }
    }

    @Test
    fun theDesignedCoverIsUploadedOnlyAfterSaving() {
        val app = DemoApp(compose)
        val playlist = app.data.playlists[1]
        app.start()
        app.share("https://spotify.link/playlist-${playlist.id}")
        app.waitForText(app.data.tracksOf(playlist.id).first().name)
        app.tapDescription(currentAppStrings.playlistTexts.playlistOptions)
        app.tapText(currentAppStrings.playlistTexts.editPlaylist)
        app.waitForText(texts.choosePhoto)
        app.tapText(texts.title)
        app.waitForDescription(texts.preview)

        app.choose(texts.nameOf(CoverPalette.HONEY))
        app.choose(texts.nameOf(CoverBackground.RAYS))
        app.choose(texts.nameOf(CoverShape.HEART))
        app.choose(texts.nameOf(CoverSymbol.CAR))
        app.chip(texts.top)
        compose.onAllNodes(hasContentDescription(texts.honey)).onLast().assertIsSelected()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        app.tapText(texts.apply)
        app.waitForDescription(currentAppStrings.playlistActionTexts.newCover)
        assertFalse(app.isDescribed(texts.preview))
        assertEquals("Noch nichts hochgeladen", emptyList<Uri>(), app.library.uploadedCovers)

        app.tapText(currentAppStrings.playlistActionTexts.save)
        app.waitFor("hochgeladenes Cover") { app.library.uploadedCovers.size == 1 }
        val image = checkNotNull(BitmapFactory.decodeFile(app.library.uploadedCovers.single().path))
        assertTrue("${image.width}×${image.height}", image.width >= 640 && image.width == image.height)
        assertColor("Ecke", CoverPalette.HONEY, image.getPixel(3, 3))

        val encoded = runBlocking { PlaylistCoverProcessor.encodeToBase64Jpeg(context, app.library.uploadedCovers.single()) }
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        assertTrue("${encoded.length} Zeichen", encoded.length < 256_000)
        assertEquals("JPEG", listOf(0xFF, 0xD8), bytes.take(2).map { it.toInt() and 0xFF })
        assertEquals(640, BitmapFactory.decodeByteArray(bytes, 0, bytes.size).width)
    }

    private fun assertColor(what: String, palette: CoverPalette, actual: Int) {
        val candidates = listOf(palette.background, palette.pattern)
        assertTrue("$what: ${Integer.toHexString(actual)}", candidates.any { differenceOf(it, actual) < 12 })
    }

    private fun differenceOf(first: Int, second: Int): Int = maxOf(
        abs(Color.red(first) - Color.red(second)),
        abs(Color.green(first) - Color.green(second)),
        abs(Color.blue(first) - Color.blue(second)),
    )

    @Test
    fun leavingAsksOnlyWhenSomethingChanged() {
        val app = DemoApp(compose)
        app.openEditSheet()
        app.tapText(texts.title)
        app.waitForDescription(texts.preview)
        app.systemBack()
        assertFalse("Ohne Änderung schließt er sofort", app.isDescribed(texts.preview))
        assertTrue("Das Blatt bleibt offen", app.isShown(texts.choosePhoto))

        app.tapText(texts.title)
        app.waitForDescription(texts.preview)
        app.tapText(texts.shuffle)
        app.systemBack()
        app.waitForText(texts.discardTitle)
        app.tapText(currentAppStrings.cancel)
        assertTrue(app.isDescribed(texts.preview))
        app.tapDescription(currentAppStrings.support.close)
        app.tapText(texts.discard)
        assertFalse(app.isDescribed(texts.preview))
        assertFalse("Verworfen heißt: kein neues Cover", app.isDescribed(currentAppStrings.playlistActionTexts.newCover))

        // Danach beginnt er wieder mit dem unveränderten Entwurf
        app.tapText(texts.title)
        app.waitForDescription(texts.preview)
        app.systemBack()
        assertFalse(app.isShown(texts.discardTitle))
    }

    @Test
    fun ownPhotoAndTextEndUpOnTheCover() {
        val app = DemoApp(compose)
        val covers = mutableListOf<Uri?>()
        app.openEditSheet(covers)
        app.tapText(texts.title)
        app.waitForDescription(texts.preview)

        picker.answer = null
        app.chip(texts.photo)
        assertFalse("Abgebrochene Auswahl ändert nichts", app.isShown(texts.otherPhoto))
        picker.answer = File(context.cacheDir, "fehlt.jpg").toUri()
        app.chip(texts.photo)
        app.waitForText(texts.photoFailed)
        picker.answer = photo(width = 900, height = 600, Color.BLUE).toUri()
        app.chip(texts.photo)
        app.waitForText(texts.otherPhoto)
        app.choose(texts.noShape)
        compose.onAllNodes(hasText("Sommer 2027") and hasSetTextAction()).onLast().performTextReplacement("Meer")
        app.settle()
        Espresso.closeSoftKeyboard()
        app.settle()
        app.tapText(texts.apply)
        app.waitForDescription(currentAppStrings.playlistActionTexts.newCover)
        app.tapText(currentAppStrings.playlistActionTexts.save)
        app.waitFor("Cover") { covers.isNotEmpty() }
        val image = BitmapFactory.decodeFile(covers.single()!!.path)
        assertTrue("Das Foto füllt das Cover", differenceOf(Color.RED, image.getPixel(20, 20)) < 12)
        assertTrue("Das Foto füllt das Cover", differenceOf(Color.BLUE, image.getPixel(20, 600)) < 12)

        // Noch einmal geöffnet geht es mit dem übernommenen Entwurf weiter
        app.tapText(texts.title)
        app.waitForText("Meer")
    }

    @Test
    fun turningTheDeviceKeepsSheetAndDesign() {
        val app = DemoApp(compose)
        val tester = StateRestorationTester(
            object : ComposeContentTestRule by compose {
                override fun setContent(composable: @Composable () -> Unit) = app.show(composable)
            },
        )
        tester.setContent { EditSheet(mutableListOf()) }
        app.tapText(texts.title)
        app.waitForDescription(texts.preview)
        app.choose(texts.nameOf(CoverPalette.BERRY))
        tester.emulateSavedInstanceStateRestore()
        app.settle()
        app.waitForDescription(texts.preview)
        compose.onAllNodes(hasContentDescription(texts.berry)).onLast().assertIsSelected()
        app.tapText(texts.apply)
        app.waitForDescription(currentAppStrings.playlistActionTexts.newCover)
        tester.emulateSavedInstanceStateRestore()
        app.settle()
        app.waitForDescription(currentAppStrings.playlistActionTexts.newCover)
    }

    @Test
    fun theDesignSurvivesTheEndOfTheApp() {
        val savedState = SavedStateHandle()
        val photo = runBlocking { files.importPhoto(photo(300, 200, Color.BLUE).toUri()).getOrThrow() }
        compose.runOnUiThread {
            val before = CoverDesignerViewModel(files, savedState, "Sommer")
            assertFalse(before.uiState.value.hasChanges)
            before.onDesignChange { it.copy(palette = CoverPalette.HONEY, text = "Meer", content = CoverContent.PHOTO, photoFile = photo.name) }
        }
        fun restored(): CoverDesignerViewModel {
            lateinit var viewModel: CoverDesignerViewModel
            compose.runOnUiThread { viewModel = CoverDesignerViewModel(files, savedState, "Sommer") }
            val deadline = SystemClock.elapsedRealtime() + 5_000L
            while (viewModel.uiState.value.isLoadingPhoto && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(20L)
            return viewModel
        }
        with(restored().uiState.value) {
            assertEquals(listOf(CoverPalette.HONEY, "Meer", CoverContent.PHOTO), listOf(design.palette, design.text, design.content))
            assertEquals(200, this.photo?.width)
            assertTrue(hasChanges)
        }
        runBlocking { files.clear() }
        with(restored().uiState.value) {
            assertEquals("Ohne Foto geht es mit einem Symbol weiter", listOf(CoverContent.SYMBOL, null), listOf(design.content, design.photoFile))
            assertEquals("Meer", design.text)
        }
    }

    private fun photo(width: Int, height: Int, color: Int, orientation: Int? = null): File {
        val file = File(context.cacheDir, "foto_$width.jpg")
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        Canvas(bitmap).drawRect(0f, 0f, width.toFloat(), height / 4f, android.graphics.Paint().apply { this.color = Color.RED })
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        if (orientation != null) {
            ExifInterface(file.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
                saveAttributes()
            }
        }
        return file
    }

    @Test
    fun photosAreTurnedCroppedAndReduced() = runBlocking {
        // Im Hochformat aufgenommen: Der rote Streifen liegt in der Datei oben und gehört nach rechts
        val turned = files.importPhoto(photo(2400, 1600, Color.BLUE, ExifInterface.ORIENTATION_ROTATE_90).toUri()).getOrThrow()
        val photo = turned.bitmap
        assertEquals(listOf(1080, 1080), listOf(photo.width, photo.height))
        assertTrue("rechts rot", differenceOf(Color.RED, photo.getPixel(1040, 540)) < 30)
        assertTrue("links blau", differenceOf(Color.BLUE, photo.getPixel(40, 540)) < 30)
        assertEquals(1080, files.loadPhoto(turned.name).getOrThrow().bitmap.width)

        val small = files.importPhoto(photo(300, 200, Color.BLUE).toUri()).getOrThrow().bitmap
        assertEquals("Kleine Fotos werden nicht vergrößert", listOf(200, 200), listOf(small.width, small.height))
        assertTrue(files.loadPhoto("fehlt.webp").isFailure)
    }

    @Test
    fun onlyOutdatedFilesAreRemoved() = runBlocking {
        val bitmap = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888)
        val old = File(files.saveCover(bitmap).getOrThrow().path!!)
        val recent = File(files.saveCover(bitmap).getOrThrow().path!!)
        old.setLastModified(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(2))
        files.removeOutdated()
        assertEquals(listOf(false, true), listOf(old.exists(), recent.exists()))
        files.clear()
        assertFalse(recent.exists())
    }

    @Test
    fun previewAndImageFileAreDrawnTheSame() {
        val photo = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        val names = listOf("Sommer", "Songs, die ich seit Jahren sortieren wollte und nie dazu gekommen bin", "شمس وقمر 🌙", "")
        var index = 0
        for (palette in CoverPalette.entries) for (background in CoverBackground.entries) {
            val design = CoverDesign(
                palette = palette,
                background = background,
                shape = CoverShape.entries[index % CoverShape.entries.size],
                symbol = CoverSymbol.entries[index % CoverSymbol.entries.size],
                content = CoverContent.entries[index % 7 % 4],
                textPosition = CoverTextPosition.entries[index % 3],
                text = names[index % 4],
            )
            index++
            val small = draw(design, photo, 270)
            val large = draw(design, photo, 1080)
            val reduced = Bitmap.createScaledBitmap(large, 270, 270, true)
            var different = 0
            for (x in 1 until 270 step 3) for (y in 1 until 270 step 3) {
                if (differenceOf(small.getPixel(x, y), reduced.getPixel(x, y)) > 90) different++
            }
            assertTrue("$design: $different von 8100 Punkten weichen ab", different < 120)
            assertEquals("$design ist deckend", 255, Color.alpha(large.getPixel(0, 0)))
        }
    }

    private fun draw(design: CoverDesign, photo: Bitmap, size: Int): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { CoverPainter(design, photo).draw(Canvas(it), size.toFloat()) }

    /** Nur die Oberfläche, in einem Fenster der Größe [size] und mit einer Tastatur der Höhe [keyboard]. */
    private fun DemoApp.showContent(size: () -> DpSize, keyboard: Dp? = null) = show {
        val window = DeviceConfigurationOverride.WindowSize(size())
        val insets = keyboard?.let {
            val height = with(LocalDensity.current) { it.roundToPx() }
            DeviceConfigurationOverride.WindowInsets(
                WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height)).build(),
            )
        }
        DeviceConfigurationOverride(if (insets == null) window else window then insets) {
            CoverDesignerContent(
                state = state,
                onChange = { state = state.copy(design = it(state.design)) },
                onShuffle = {},
                onPickPhoto = {},
                onApply = {},
                onClose = {},
            )
        }
    }

    private var state by mutableStateOf(CoverDesignerUiState(CoverDesign(text = "Sommer"), CoverDesign(text = "Sommer")))

    private fun DemoApp.bounds(description: String) = waitForDescription(description).fetchSemanticsNode().boundsInRoot

    private fun DemoApp.isSideBySide() = bounds(texts.nameOf(CoverPalette.CORAL)).left >= bounds(texts.preview).right

    @Test
    fun theKeyboardLeavesRoomForTheTextField() {
        val app = DemoApp(compose)
        app.showContent({ DpSize(360.dp, 640.dp) }, keyboard = 260.dp)
        val field = compose.onAllNodes(hasText("Sommer") and hasSetTextAction()).onLast()
        field.performSemanticsAction(SemanticsActions.RequestFocus)
        app.settle()
        val preview = app.bounds(texts.preview)
        val node = field.fetchSemanticsNode()
        val visible = node.boundsInRoot
        assertFalse("Die Anordnung wechselt nicht", app.isSideBySide())
        assertFalse("Die Knöpfe machen Platz", app.isShown(texts.apply))
        assertTrue("Textfeld $visible, Vorschau $preview", visible.height > 40 * node.layoutInfo.density.density && visible.top >= preview.bottom)
        assertTrue("Vorschau $preview", preview.height > 40 * node.layoutInfo.density.density)
    }

    @Test
    fun onWideScreensPreviewAndControlsAreSideBySide() {
        val app = DemoApp(compose)
        var size by mutableStateOf(DpSize(1280.dp, 800.dp))
        app.showContent({ size })

        assertTrue("Tablet quer", app.isSideBySide())
        size = DpSize(800.dp, 1280.dp)
        app.settle()
        assertTrue("Tablet hoch", app.isSideBySide())
        size = DpSize(891.dp, 411.dp)
        app.settle()
        assertTrue("Handy quer", app.isSideBySide())
        assertEquals("quadratisch", app.bounds(texts.preview).width, app.bounds(texts.preview).height, 1f)
        size = DpSize(360.dp, 640.dp)
        app.settle()
        assertTrue("Handy hoch", app.bounds(texts.nameOf(CoverPalette.CORAL)).top >= app.bounds(texts.preview).bottom)
        assertNull(state.problem)

        app.choose(texts.nameOf(CoverPalette.MINT))
        assertEquals(CoverPalette.MINT, state.design.palette)
        app.chip(texts.emoji)
        compose.onAllNodes(hasText(state.design.emoji) and hasSetTextAction()).onFirst().performTextReplacement("🎧🎸")
        app.settle()
        assertEquals("🎸", state.design.emoji)
        app.chip(texts.showText)
        assertNotEquals(true, state.design.isTextShown)
    }
}
