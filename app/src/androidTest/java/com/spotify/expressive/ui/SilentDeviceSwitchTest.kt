package com.spotify.expressive.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.content.Context
import com.spotify.expressive.data.api.SpotifyApiService
import com.spotify.expressive.data.remote.SpotifyRemoteManager
import com.spotify.expressive.data.settings.AppSettings
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.repository.AuthState
import com.spotify.expressive.domain.repository.UserMessageException
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * Wechsel zwischen dem Handy und einem Drittanbieter-Player am PC: Der spielt, nennt Spotify aber keinen Song, übernimmt
 * aus einer Songliste nur den ersten und gibt beim Wechsel zurück nur den laufenden Song weiter. Ohne Netzwerk.
 */
@RunWith(AndroidJUnit4::class)
class SilentDeviceSwitchTest {

    private val spotify = FakeSpotify()
    private val authState = MutableStateFlow<AuthState>(AuthState.LoggedIn)
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var manager: SpotifyRemoteManager

    @Before
    fun setUp() = runBlocking {
        InstrumentationRegistry.getInstrumentation().targetContext
            .run { listOf("playback_source", "last_song").forEach { getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() } }
        startApp()
        awaitState { it.trackUri == SONG_A && !it.isPaused }
        withContext(Dispatchers.Main) { manager.rememberSession(null, SONGS) }
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun songStaysVisibleAndStartsOnlyOnce() = runBlocking {
        switchTo(PC)
        repeat(8) {
            assertEquals(SONG_A, manager.playerState.value.trackUri)
            assertFalse(manager.playerState.value.isPaused)
            delay(1_000L)
        }
        assertEquals(1, spotify.playRequests.size)
        assertEquals("pc", spotify.active)
    }

    /** Aus einer Songliste kennt der PC nur den ersten Song; der Rest muss nachkommen. */
    @Test
    fun pcKeepsPlayingTheListOnItsOwn() = runBlocking {
        switchTo(PC)
        awaitFake { spotify.pcQueue == SONGS }
        spotify.pcIndex = 1
        val shown = awaitState { it.trackUri == SONG_B }
        assertEquals("Titel b", shown.title)
        assertFalse(shown.isPaused)
    }

    @Test
    fun skippingWorksOnThePc() = runBlocking {
        switchTo(PC)
        skipTo(SONG_B) { manager.skipNext() }
        assertEquals(SONG_B, spotify.playing)
        skipTo(SONG_C) { manager.skipNext() }
        assertEquals(SONG_C, spotify.playing)
        skipTo(SONG_B) { manager.skipPrevious() }
        assertEquals(SONG_B, spotify.playing)
        assertEquals("pc", spotify.active)
    }

    @Test
    fun skippingWorksOnThePcInsideAPlaylist() = runBlocking {
        withContext(Dispatchers.Main) { manager.rememberSession(PLAYLIST, SONGS) }
        switchTo(PC)
        assertEquals(SONGS, spotify.pcQueue)
        skipTo(SONG_B) { manager.skipNext() }
        assertEquals(SONG_B, spotify.playing)
        assertTrue(spotify.playRequests.all { PLAYLIST in it })
    }

    @Test
    fun skippingWorksAfterSwitchingBackToThePhone() = runBlocking {
        switchTo(PC)
        switchTo(PHONE)
        assertEquals(SONGS, spotify.phoneQueue)
        skipTo(SONG_B) { manager.skipNext() }
        skipTo(SONG_A) { manager.skipPrevious() }
        assertEquals("phone", spotify.active)
    }

    @Test
    fun rapidSwitchingBackAndForthKeepsTheList() = runBlocking {
        repeat(3) {
            switchTo(PC)
            switchTo(PHONE)
        }
        assertEquals("phone", spotify.active)
        assertEquals(SONGS, spotify.phoneQueue)
        skipTo(SONG_B) { manager.skipNext() }
        switchTo(PC)
        assertEquals(SONG_B, spotify.playing)
    }

    /** Während des Wechsels gedrückt, darf „Weiter“ weder verloren gehen noch den Wechsel stören. */
    @Test
    fun skippingDuringASwitchArrivesOnTheNewDevice() = runBlocking {
        val switching = launch { switchTo(PC) }
        delay(150L)
        skipTo(SONG_B) { manager.skipNext() }
        switching.join()
        assertEquals("pc", spotify.active)
        assertEquals(SONG_B, spotify.playing)
    }

    @Test
    fun listSurvivesAnAppRestart() = runBlocking {
        switchTo(PC)
        delay(500L)
        scope.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        startApp()
        awaitState { it.trackUri == SONG_A && !it.isPaused }
        switchTo(PHONE)
        assertEquals(SONGS, spotify.phoneQueue)
        skipTo(SONG_B) { manager.skipNext() }
    }

    /** Hat die Spotify-App auf dem Handy nur noch einen Song, stellt „Weiter“ die Liste wieder her. */
    @Test
    fun skipOnThePhoneRepairsALostQueue() = runBlocking {
        spotify.loseQueueOnPhone()
        skipTo(SONG_B) { manager.skipNext() }
        assertEquals(SONGS, spotify.phoneQueue)
        assertEquals(1, spotify.playRequests.size)
    }

    @Test
    fun workingSkipOnThePhoneIsLeftAlone() = runBlocking {
        skipTo(SONG_B) { manager.skipNext() }
        delay(3_000L)
        assertEquals(0, spotify.playRequests.size)
        assertEquals(SONG_B, spotify.playing)
    }

    /** Mitten im Song startet „Zurück“ aus dem Widget nur den laufenden Song neu – das ist kein Fehler. */
    @Test
    fun previousInTheMiddleOfASongIsNotRepaired() = runBlocking {
        skipTo(SONG_B) { manager.skipNext() }
        awaitState { it.trackUri == SONG_B && it.playbackPosition >= 28_000L }
        spotify.previousRestarts = true
        withContext(Dispatchers.Main) { manager.skipPrevious() }
        delay(3_000L)
        assertEquals(SONG_B, spotify.playing)
        assertEquals(0, spotify.playRequests.size)
    }

    /** Ein Gerät, das seinen Song nennt, bekommt Spotifys eigene Übergabe; eine verlorene Liste wird ergänzt. */
    @Test
    fun officialPlayerIsHandedOverBySpotify() = runBlocking {
        spotify.pcReports = true
        switchTo(PC)
        awaitState { it.trackUri == SONG_A && !it.isPaused }
        delay(3_000L)
        val before = spotify.playRequests.size
        assertEquals(SONGS, spotify.pcQueue)
        switchTo(PHONE)
        assertEquals(SONGS, spotify.phoneQueue)
        assertEquals(before + 1, spotify.playRequests.size)
        switchTo(PC)
        assertEquals("Ein bekanntes Gerät braucht keinen Neustart", before + 1, spotify.playRequests.size)
    }

    @Test
    fun manuallyQueuedSongSurvivesTheSwitch() = runBlocking {
        withContext(Dispatchers.Main) { manager.addToQueue(SONG_X) }
        switchTo(PC)
        awaitFake { spotify.pcQueue == listOf(SONG_A, SONG_X, SONG_B, SONG_C) }
    }

    /** Der PC lehnt Befehle kurz ab: Der Sprung kommt trotzdem an, und zwar genau einmal. */
    @Test
    fun skipOnThePcSurvivesBadGateway() = runBlocking {
        switchTo(PC)
        spotify.badGateways = 2
        skipTo(SONG_B) { manager.skipNext() }
        delay(3_000L)
        assertEquals(SONG_B, spotify.playing)
    }

    /** Spotify meldet einen Fehler, obwohl der PC den Song gestartet hat. */
    @Test
    fun executedSkipIsNotRepeatedAfterBadGateway() = runBlocking {
        switchTo(PC)
        spotify.badGateways = 3
        spotify.executesDespiteError = true
        skipTo(SONG_B) { manager.skipNext() }
        delay(2_000L)
        assertEquals(SONG_B, spotify.playing)
    }

    @Test
    fun skipOnThePhoneSkipsExactlyOnceDespiteBadGateway() = runBlocking {
        spotify.badGateways = 1
        skipTo(SONG_B) { manager.skipNext() }
        assertEquals(SONG_B, spotify.playing)
        spotify.badGateways = 1
        spotify.executesDespiteError = true
        skipTo(SONG_C) { manager.skipNext() }
        assertEquals(SONG_C, spotify.playing)
    }

    @Test
    fun listReachesThePcDespiteBadGateways() = runBlocking {
        switchTo(PC)
        spotify.badGateways = 2
        awaitFake { spotify.pcQueue == SONGS }
    }

    /** Nimmt der PC dauerhaft nichts an, nennt die Meldung das Gerät statt „HTTP 502“; danach geht es weiter. */
    @Test
    fun unreachablePcIsNamedAndRecovers() = runBlocking {
        switchTo(PC)
        spotify.badGateways = Int.MAX_VALUE
        val error = runCatching { withContext(Dispatchers.Main) { manager.skipNext() } }.exceptionOrNull()
        assertTrue("$error", error is UserMessageException && "pc" in error.message.orEmpty())
        assertEquals(SONG_A, spotify.playing)
        spotify.badGateways = 0
        skipTo(SONG_B) { manager.skipNext() }
        assertEquals("pc", spotify.active)
    }

    // ------------------------------------------------------------------ Letzter Song beim Öffnen

    @Test
    fun lastSongIsThereBeforeSpotifyAnswers() = runBlocking {
        skipTo(SONG_B) { manager.skipNext() }
        spotify.isOffline = true
        restartApp()
        val first = manager.playerState.value
        assertEquals(SONG_B, first.trackUri)
        assertEquals("Titel b", first.title)
        assertEquals("https://example.com/b", first.coverUrl)
        assertTrue(first.isPaused && first.isRemembered)
        delay(2_000L)
        assertEquals(SONG_B, manager.playerState.value.trackUri)
        spotify.isOffline = false
        assertTrue(awaitState { !it.isPaused }.trackUri == SONG_B)
        assertFalse(manager.playerState.value.isRemembered)
    }

    /** Inzwischen lief etwas anderes: Der gemerkte Song weicht dem echten. */
    @Test
    fun rememberedSongGivesWayToTheRealOne() = runBlocking {
        delay(500L)
        spotify.phoneIndex = 2
        restartApp()
        assertEquals(SONG_A, manager.playerState.value.trackUri)
        awaitState { it.trackUri == SONG_C && !it.isPaused }
        assertTrue(spotify.playRequests.isEmpty())
    }

    /** Nach langer Pause hat Spotify nichts mehr geladen. „Play“ startet trotzdem den angezeigten Song mit Liste. */
    @Test
    fun rememberedSongPlaysWhenSpotifyHasNothingLoaded() = runBlocking {
        skipTo(SONG_B) { manager.skipNext() }
        withContext(Dispatchers.Main) { manager.setForeground(false) }
        delay(500L)
        spotify.nothingLoaded = true
        restartApp()
        delay(4_000L)
        val shown = manager.playerState.value
        assertTrue("$shown", shown.trackUri == SONG_B && shown.isPaused && shown.isRemembered)
        withContext(Dispatchers.Main) { manager.togglePlayPause() }
        awaitState { it.trackUri == SONG_B && !it.isPaused && !it.isRemembered }
        assertEquals(1, spotify.playRequests.size)
        assertTrue("position_ms" in spotify.playRequests.single())
        assertEquals(SONGS, spotify.phoneQueue)
    }

    /** „Play“ unmittelbar nach dem Öffnen setzt fort, was wirklich geladen ist, nicht den alten Song. */
    @Test
    fun playRightAfterOpeningDoesNotRestartTheOldSong() = runBlocking {
        delay(500L)
        spotify.phoneIndex = 2
        restartApp()
        withContext(Dispatchers.Main) { manager.resume() }
        awaitState { it.trackUri == SONG_C && !it.isPaused }
        assertTrue(spotify.playRequests.isEmpty())
    }

    @Test
    fun logoutForgetsTheSong() = runBlocking {
        delay(500L)
        authState.value = AuthState.LoggedOut
        awaitState { !it.hasTrack }
        delay(500L)
        restartApp()
        assertFalse(manager.playerState.value.hasTrack)
    }

    private suspend fun restartApp() {
        scope.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        startApp()
    }

    private suspend fun startApp() {
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
        val api = Retrofit.Builder()
            .baseUrl("https://api.spotify.com/v1/")
            .client(OkHttpClient.Builder().addInterceptor(spotify).build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(SpotifyApiService::class.java)
        withContext(Dispatchers.Main) {
            manager = SpotifyRemoteManager(
                context = InstrumentationRegistry.getInstrumentation().targetContext,
                api = api,
                authState = authState,
                settingsFlow = MutableStateFlow(AppSettings()),
                scope = scope,
                clientIdProvider = { "" },
            )
            manager.setForeground(true)
        }
    }

    private suspend fun switchTo(device: PlaybackDevice) = withContext(Dispatchers.Main) { manager.transferToDevice(device) }

    private suspend fun skipTo(uri: String, skip: suspend () -> Unit) {
        withContext(Dispatchers.Main) { skip() }
        awaitFake { spotify.playing == uri }
        awaitState { it.trackUri == uri }
    }

    private suspend fun awaitFake(condition: () -> Boolean) = withTimeout(25_000L) { while (!condition()) delay(50L) }

    private suspend fun awaitState(condition: (PlayerUiState) -> Boolean): PlayerUiState =
        withTimeout(25_000L) { manager.playerState.first(condition) }

    /** Jedes Gerät spielt nur, was wirklich in seiner Warteschlange steht. */
    private class FakeSpotify : Interceptor {
        val playRequests = CopyOnWriteArrayList<String>()

        @Volatile var phoneQueue = SONGS
            private set

        @Volatile var phoneIndex = 0

        @Volatile var pcQueue = emptyList<String>()
            private set

        @Volatile var pcIndex = 0

        @Volatile var active = "phone"
            private set

        /** `true`: verhält sich wie die offizielle Spotify-App statt wie ein Drittanbieter-Player. */
        @Volatile var pcReports = false

        @Volatile var previousRestarts = false
        @Volatile var isOffline = false

        /** `true`: Spotify kennt weder ein aktives Gerät noch einen Song. */
        @Volatile var nothingLoaded = false

        /** So viele Player-Befehle beantwortet Spotify noch mit 502. */
        @Volatile var badGateways = 0
        @Volatile var executesDespiteError = false

        val playing: String? get() = if (active == "pc") pcQueue.getOrNull(pcIndex) else phoneQueue.getOrNull(phoneIndex)

        fun loseQueueOnPhone() {
            phoneQueue = listOf(SONG_A)
            phoneIndex = 0
        }

        @Synchronized
        override fun intercept(chain: Interceptor.Chain): Response {
            if (isOffline) throw java.io.IOException("offline")
            val request = chain.request()
            val path = request.url.encodedPath.removePrefix("/v1/")
            val sent = request.body?.let { body -> Buffer().also(body::writeTo).readUtf8() }.orEmpty()
            val fails = request.method != "GET" && badGateways > 0
            if (fails) badGateways--
            val body = when {
                fails && !executesDespiteError -> ""
                request.method == "PUT" && path == "me/player" -> { handOver(if ("\"pc\"" in sent) "pc" else "phone"); "" }
                request.method == "PUT" && path == "me/player/play" -> { play(sent, request.url.queryParameter("device_id") ?: active); "" }
                request.method == "PUT" -> ""
                path == "me/player/next" -> { move(1); "" }
                path == "me/player/previous" -> { if (!previousRestarts) move(-1); "" }
                request.method == "POST" && path == "me/player/queue" -> { enqueue(request.url.queryParameter("uri")!!); "" }
                path == "me/player" && nothingLoaded -> ""
                path == "me/player" && active == "pc" && !pcReports ->
                    """{"device":${device("pc", "Computer", true)},"is_playing":false,"item":null}"""
                path == "me/player" -> {
                    val type = if (active == "pc") "Computer" else "Smartphone"
                    """{"device":${device(active, type, true)},"is_playing":true,"progress_ms":28000,"item":${song(playing!!)}}"""
                }
                path == "me/player/devices" ->
                    """{"devices":[${device("phone", "Smartphone", active == "phone")},${device("pc", "Computer", active == "pc")}]}"""
                path == "me/player/queue" -> {
                    val upcoming = if (active == "pc") pcQueue.drop(pcIndex + 1) else phoneQueue.drop(phoneIndex + 1)
                    """{"currently_playing":${song(playing!!)},"queue":[${upcoming.joinToString(",", transform = ::song)}]}"""
                }
                else -> null
            }
            val code = when {
                fails -> 502
                body == null -> 404
                body.isEmpty() -> 204
                else -> 200
            }
            return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("Demo")
                .body((body ?: "{}").toResponseBody("application/json".toMediaType())).build()
        }

        private fun handOver(target: String) {
            if (target == active) return
            val song = playing!!
            if (target == "pc") {
                pcQueue = if (pcReports) phoneQueue else listOf(song)
                pcIndex = pcQueue.indexOf(song)
            } else {
                phoneQueue = listOf(song)
                phoneIndex = 0
            }
            active = target
        }

        private fun play(sent: String, target: String) {
            val json = Json.parseToJsonElement(sent).jsonObject
            val offset = json["offset"]?.jsonObject
            val uris = json["uris"]?.jsonArray?.map { it.jsonPrimitive.content }
            if (uris == null && json["context_uri"] == null) return
            playRequests += sent
            nothingLoaded = false
            val songs = uris ?: SONGS
            val index = offset?.get("position")?.jsonPrimitive?.int
                ?: offset?.get("uri")?.jsonPrimitive?.content?.let(songs::indexOf)
                ?: 0
            active = target
            when {
                target == "phone" -> { phoneQueue = songs; phoneIndex = index }
                uris != null && !pcReports -> { pcQueue = listOf(songs[index]); pcIndex = 0 }
                else -> { pcQueue = songs; pcIndex = index }
            }
        }

        private fun enqueue(uri: String) {
            if (active == "pc") pcQueue = pcQueue + uri else phoneQueue = phoneQueue + uri
        }

        private fun move(step: Int) {
            if (active == "pc") {
                pcIndex = (pcIndex + step).coerceIn(pcQueue.indices)
            } else {
                phoneIndex = (phoneIndex + step).coerceIn(phoneQueue.indices)
            }
        }

        private fun device(id: String, type: String, active: Boolean) =
            """{"id":"$id","name":"$id","type":"$type","is_active":$active,"volume_percent":50,"supports_volume":true}"""

        private fun song(uri: String) =
            """{"id":"${uri.last()}","name":"Titel ${uri.last()}","uri":"$uri","type":"track","duration_ms":214000,"artists":[],""" +
                """"album":{"id":"al","name":"Album","images":[{"url":"https://example.com/${uri.last()}"}]}}"""
    }

    private companion object {
        const val SONG_A = "spotify:track:a"
        const val SONG_B = "spotify:track:b"
        const val SONG_C = "spotify:track:c"
        const val SONG_X = "spotify:track:x"
        const val PLAYLIST = "spotify:playlist:p"
        val SONGS = listOf(SONG_A, SONG_B, SONG_C)
        val PC = PlaybackDevice(id = "pc", name = "pc", type = "Computer", isActive = false, volumePercent = 50)
        val PHONE = PlaybackDevice(id = "phone", name = "phone", type = "Smartphone", isActive = false, volumePercent = 50)
    }
}
