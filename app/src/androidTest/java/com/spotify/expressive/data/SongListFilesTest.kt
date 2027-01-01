package com.spotify.expressive.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.data.transfer.AndroidSongListFiles
import com.spotify.expressive.demo.DemoApp
import com.spotify.expressive.domain.transfer.ExportFormat
import com.spotify.expressive.domain.transfer.exportBytes
import com.spotify.expressive.domain.transfer.parseSongList
import com.spotify.expressive.ui.i18n.backupTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.playlistTransferTexts
import com.spotify.expressive.ui.transfer.ExportSource
import com.spotify.expressive.ui.transfer.PlaylistExportSheet
import com.spotify.expressive.ui.transfer.PlaylistImportScreen
import com.spotify.expressive.ui.transfer.PlaylistImportViewModel
import com.spotify.expressive.ui.transfer.rememberPlaylistImportViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Dateien für Import und Export mit echten Dateien in einem Testordner. Nur die Android-Dateiauswahl ist nachgestellt. */
@RunWith(AndroidJUnit4::class)
class SongListFilesTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "song-list-files-test")
    private val files = AndroidSongListFiles(context)
    private val texts get() = currentAppStrings.playlistTransferTexts
    private val png = intArrayOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52).map { it.toByte() }.toByteArray()

    @Before
    fun setUp() {
        folder.deleteRecursively()
        folder.mkdirs()
    }

    @After
    fun tearDown() {
        folder.deleteRecursively()
    }

    private fun file(name: String, bytes: ByteArray = ByteArray(0)) = File(folder, name).apply { writeBytes(bytes) }
    private fun address(file: File) = Uri.fromFile(file).toString()

    @Test
    fun aSavedFileComesBackUnchanged() = runBlocking {
        val tracks = DemoApp(compose).data.tracks.mapIndexed { index, track ->
            track.copy(uri = "spotify:track:" + index.toString().padStart(22, '0'))
        }
        val target = file("Sommer.csv")
        files.save(address(target), exportBytes(tracks, ExportFormat.CSV)).getOrThrow()
        val read = files.read(address(target)).getOrThrow()
        assertEquals("Sommer.csv", read.name)
        val list = parseSongList(read.text)
        assertEquals(tracks.map { it.uri }, list.songs.map { it.uri })
        assertEquals(tracks.map { it.name }, list.songs.map { it.readings.first().title })
        assertEquals(0, list.searchCount)

        // Eine kürzere Fassung lässt vom alten Inhalt nichts übrig
        files.save(address(target), "kurz".toByteArray()).getOrThrow()
        assertEquals("kurz", target.readText())
    }

    @Test
    fun unusableFilesAreExplained() = runBlocking {
        fun problem(file: File) = runBlocking { files.read(address(file)).exceptionOrNull()?.message }
        assertEquals(texts.fileTooLarge, problem(file("gross.txt", ByteArray(2 * 1024 * 1024 + 1) { 'a'.code.toByte() })))
        assertEquals(texts.notAText, problem(file("bild.png", png)))
        assertEquals(texts.fileNotReadable, problem(File(folder, "fehlt.txt")))
        assertEquals(2 * 1024 * 1024, files.read(address(file("grenze.txt", ByteArray(2 * 1024 * 1024) { 'a'.code.toByte() }))).getOrThrow().text.length)
        assertEquals(texts.fileNotSaved, files.save(Uri.fromFile(folder).toString(), ByteArray(3)).exceptionOrNull()?.message)
    }

    /** Fängt die Teilen-Auswahl ab, statt sie zu öffnen. */
    private inner class ShareCatcher : ContextWrapper(context) {
        var caught: Intent? = null
        override fun getApplicationContext(): Context = this
        override fun startActivity(intent: Intent?) {
            caught = intent
        }

        override fun startActivity(intent: Intent?, options: Bundle?) {
            caught = intent
        }
    }

    @Test
    fun sharedFilesAreReadableForOthersAndDisappearLater() = runBlocking {
        val shared = File(context.cacheDir, "playlist_exports")
        val old = File(shared, "alt").apply { mkdirs() }
        File(old, "Alt.csv").writeText("alt")
        old.setLastModified(System.currentTimeMillis() - 48L * 3_600_000L)

        val catcher = ShareCatcher()
        val bytes = "Künstler - Titel\r\n".toByteArray()
        AndroidSongListFiles(catcher).share("Sommer.txt", "text/plain", bytes).getOrThrow()
        val send = IntentCompat.getParcelableExtra(catcher.caught!!, Intent.EXTRA_INTENT, Intent::class.java)!!
        val address = IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals("content", address.scheme)
        assertEquals("text/plain", send.type)
        assertTrue(address.toString().endsWith("Sommer.txt"))
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertArrayEquals(bytes, context.contentResolver.openInputStream(address)!!.use { it.readBytes() })
        assertFalse(old.exists())
        // Expressify selbst steht nicht in der Auswahl
        assertTrue(catcher.caught!!.hasExtra(Intent.EXTRA_EXCLUDE_COMPONENTS))

        files.deleteSharedFiles()
        assertFalse(shared.exists())
    }

    private class FakePicker : ActivityResultRegistry(), ActivityResultRegistryOwner {
        val inputs = mutableListOf<Any?>()
        var answer: Uri? = null
        var isMissing = false
        override val activityResultRegistry: ActivityResultRegistry get() = this

        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            if (isMissing) throw ActivityNotFoundException("Keine Dateiauswahl")
            inputs += input
            dispatchResult(requestCode, answer)
        }
    }

    private val picker = FakePicker()

    private fun DemoApp.showWithPicker(content: @Composable () -> Unit) = show {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker, content = content)
    }

    @Test
    fun theExportSheetWritesTheChosenFormat() {
        val app = DemoApp(compose)
        val playlist = app.data.playlists[0]
        app.showWithPicker {
            PlaylistExportSheet(ExportSource(playlist.id, isLikedSongs = false), "Party: Sommer/24", app.library, onDismiss = {})
        }
        app.waitFor("Songs geladen") { app.isShown("Party: Sommer/24 · ${songCount(app, playlist.id)}") }

        picker.answer = Uri.fromFile(file("ziel.csv"))
        app.tapText(texts.saveFile)
        app.waitForText(texts.fileSaved)
        assertTrue(File(folder, "ziel.csv").readText().startsWith("\uFEFFTrack URI,Track Name"))

        picker.answer = Uri.fromFile(file("ziel.txt"))
        app.tapText(texts.formatText)
        app.tapText(texts.saveFile)
        app.waitFor("Textdatei") { File(folder, "ziel.txt").length() > 0L }
        assertEquals(listOf<Any?>("Party_ Sommer_24.csv", "Party_ Sommer_24.txt"), picker.inputs)

        // Abgebrochen: keine Meldung, kein Fehler
        picker.answer = null
        app.tapText(texts.saveFile)
        assertFalse(app.isShown(texts.fileNotSaved) || app.isShown(texts.fileSaved))
        picker.isMissing = true
        app.tapText(texts.saveFile)
        app.waitForText(currentAppStrings.backupTexts.problemNoFilePicker)
    }

    private fun songCount(app: DemoApp, playlistId: String): String = runBlocking {
        val total = app.library.playlistTracks(playlistId, offset = 0, limit = 1, forceRefresh = true).getOrThrow().total
        currentAppStrings.playlistTexts.songCount(total)
    }

    @Test
    fun aChosenFileIsRecognizedAndNamesThePlaylist() {
        val app = DemoApp(compose)
        app.showWithPicker {
            PlaylistImportScreen(
                viewModel = rememberPlaylistImportViewModel(app.library),
                bottomContentPadding = 0.dp,
                onBack = {},
                onImported = { _, _ -> },
                onReAuthenticate = {},
            )
        }
        picker.answer = Uri.fromFile(file("bild.png", png))
        app.tapText(texts.chooseFile)
        app.waitForText(texts.notAText)

        val list = "Name\tInterpret\r\nPaper Boats\tMira Sol\r\nFernweh\tNordlicht Kollektiv\r\n"
        picker.answer = Uri.fromFile(file("Meine_Liste.csv", byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + list.toByteArray(Charsets.UTF_16LE)))
        app.tapText(texts.chooseFile)
        app.waitForText("Meine_Liste.csv")
        app.waitForText(texts.recognized(2))
        assertFalse(app.isShown(texts.notAText))
        app.tapText(texts.search(2))
        app.waitForText(texts.create(2))
        compose.waitForIdle()
        app.waitForText("Meine Liste")
    }

    @Test
    fun recreatingTheActivityKeepsTheImport() {
        // Ein Wechsel von Design oder Sprache baut die Activity neu auf
        val app = DemoApp(compose)
        compose.mainClock.autoAdvance = false
        lateinit var model: PlaylistImportViewModel
        val content: @Composable () -> Unit = { model = rememberPlaylistImportViewModel(app.library) }
        compose.activityRule.scenario.onActivity { it.setContent(content = content) }
        compose.activityRule.scenario.onActivity { model.onTextChange("Mira Sol - Paper Boats") }
        app.waitFor("erkannt") { model.uiState.value.songList.songs.size == 1 && !model.uiState.value.isRecognizing }
        compose.activityRule.scenario.onActivity { model.onStart() }
        val before = model
        compose.activityRule.scenario.recreate()
        compose.activityRule.scenario.onActivity { it.setContent(content = content) }
        app.waitFor("Ergebnis") { model.uiState.value.counts.sure == 1 }
        assertTrue(before === model)
        assertTrue(model.uiState.value.isReviewing)

        // Verschwindet die Oberfläche dagegen beim Abmelden, endet der Import
        compose.activityRule.scenario.onActivity { it.setContent {} }
        app.waitFor("vergessen") { model.uiState.value.text.isEmpty() && !model.uiState.value.isReviewing }
    }
}
