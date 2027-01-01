package com.spotify.expressive.domain.transfer

import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Test

/** Auch ungünstige Eingaben in voller erlaubter Größe dürfen niemanden minutenlang warten lassen. */
class SongListSpeedTest {
    private fun filled(pattern: String) = pattern.repeat(MAX_CHARS / pattern.length)

    @Test
    fun `ungünstige Eingaben bleiben schnell`() {
        val inputs = mapOf(
            "Trennlinien vor Text" to filled("=".repeat(290) + " abc\n"),
            "eine Trennlinie aus lauter Strichen" to "-".repeat(MAX_CHARS) + " Seite A",
            "lauter leere Spalten" to filled("a,"),
            "viele Spaltennamen" to filled("Title,Artist,") + "\n" + ("a,b,".repeat(100) + "\n").repeat(200),
            "lauter Anführungszeichen" to filled("\""),
            "Anführungszeichen ohne Ende" to filled("\"abc,def\n"),
            "lauter Leerzeichen" to filled(" ") + "x",
            "lauter Tabulatoren" to filled("\t") + "x",
            "lauter Webadressen" to filled("https://"),
            "lauter Spotify-Adressen" to filled("open.spotify.com/"),
            "lauter Spotify-URIs" to filled("spotify:track:"),
            "lauter Nummern" to filled("1. "),
            "lauter Zeiten" to filled("12:34:"),
            "lauter Klammern" to filled("[("),
            "lauter Bindestriche mit Abstand" to filled("a - "),
            "lauter kurze Zeilen" to filled("a\n"),
            "lauter Songs" to filled("1. Queen - Innuendo (6:31)\n"),
        )
        val tooSlow = inputs.mapNotNull { (name, text) ->
            val started = System.nanoTime()
            val worker = thread(isDaemon = true) { parseSongList(text) }
            worker.join(LIMIT_MS)
            println("$name: ${(System.nanoTime() - started) / 1_000_000} ms")
            name.takeIf { worker.isAlive }
        }
        assertEquals(emptyList<String>(), tooSlow)
    }

    private companion object {
        const val MAX_CHARS = 2_000_000
        const val LIMIT_MS = 15_000L
    }
}
